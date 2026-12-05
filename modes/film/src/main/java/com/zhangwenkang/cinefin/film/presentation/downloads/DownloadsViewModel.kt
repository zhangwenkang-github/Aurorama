package com.zhangwenkang.cinefin.film.presentation.downloads

import android.app.NotificationManager
import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.zhangwenkang.cinefin.database.DownloadedEpisodeHierarchy
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidFolder
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.FindroidShow
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.repository.BookAudioRules
import com.zhangwenkang.cinefin.repository.BookDownloadDeleteResult
import com.zhangwenkang.cinefin.repository.BookDownloadStatus
import com.zhangwenkang.cinefin.repository.BookDownloadTask
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.LocalBookFile
import com.zhangwenkang.cinefin.repository.MusicTrackMetadata
import com.zhangwenkang.cinefin.repository.ReaderRepository
import com.zhangwenkang.cinefin.utils.BookCoverProvider
import com.zhangwenkang.cinefin.utils.CanonicalActiveTask
import com.zhangwenkang.cinefin.utils.CanonicalActiveTaskRefresh
import com.zhangwenkang.cinefin.utils.CanonicalActiveTaskSnapshotSource
import com.zhangwenkang.cinefin.utils.DownloadControlPlaneRules
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceError
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceEvent
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceHandle
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceIdentity
import com.zhangwenkang.cinefin.utils.DownloadDeleteTracePhase
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceRefresh
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceRequest
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceResult
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceRoot
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceRuntime
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceTrigger
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import com.zhangwenkang.cinefin.utils.DownloadMediaRecord
import com.zhangwenkang.cinefin.utils.DownloadStorageUsage
import com.zhangwenkang.cinefin.utils.DownloadTask
import com.zhangwenkang.cinefin.utils.DownloadTaskGroup
import com.zhangwenkang.cinefin.utils.DownloadTaskRules
import com.zhangwenkang.cinefin.utils.DownloadTaskStatus
import com.zhangwenkang.cinefin.utils.Downloader
import com.zhangwenkang.cinefin.utils.ImageCacheRules
import com.zhangwenkang.cinefin.utils.ImageCacheStore
import com.zhangwenkang.cinefin.utils.OfflineMediaRepository
import com.zhangwenkang.cinefin.utils.canonicalIdentity
import com.zhangwenkang.cinefin.utils.downloadIdentity
import com.zhangwenkang.cinefin.utils.offlineBookDisplayName
import com.zhangwenkang.cinefin.utils.safeFail
import com.zhangwenkang.cinefin.utils.safePendingCleared
import com.zhangwenkang.cinefin.utils.safePublish
import com.zhangwenkang.cinefin.utils.safeRecord
import com.zhangwenkang.cinefin.utils.withDownloadDeleteTrace
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import timber.log.Timber

/**
 * W7-T5（需求 09）：通知权限引导「每会话一次」的进程内开关。
 *
 * 不落盘：进程重启视为新会话；用户点过「去开启」后，离开下载页再回来也不重复提示。
 */
internal object DownloadNotificationNudgeSession {
    @Volatile private var dismissed = false

    fun isDismissed(): Boolean = dismissed

    fun dismiss() {
        dismissed = true
    }

    internal fun resetForTest() {
        dismissed = false
    }
}

/** W7-T5：有进行中任务、通知不可用、且本会话未提示过时，才在下载页顶部给引导。 */
fun shouldShowNotificationPermissionNudge(
    activeCount: Int,
    notificationsEnabled: Boolean,
    dismissedThisSession: Boolean,
): Boolean = activeCount > 0 && !notificationsEnabled && !dismissedThisSession

/** 书籍任务到下载页的纯投影规则；key 保留 canonical owner，内部 superseded 永不进入 UI。 */
internal object BookDownloadProjectionRules {

    fun visibleTasks(tasks: List<BookDownloadTask>): List<BookDownloadTask> =
        tasks.filterNot(BookDownloadTask::isSupersededDeleteRecord)

    /** 活动队列 = PENDING / RUNNING / PAUSED（与主引擎 `DownloadTaskRules.isActiveQueueStatus` 同口径）。 */
    fun activeTasks(tasks: List<BookDownloadTask>): List<BookDownloadTask> =
        visibleTasks(tasks).filter { it.isActive }

    fun failedTasks(tasks: List<BookDownloadTask>): List<BookDownloadTask> =
        visibleTasks(tasks).filter { it.status == BookDownloadStatus.FAILED }

    /** 只有唯一 canonical owner 才能作为裸 itemId 的默认删除目标。 */
    fun ownerFor(tasks: List<BookDownloadTask>, itemId: UUID): BookDownloadTask? =
        visibleTasks(tasks)
            .filter { it.itemId == itemId }
            .distinctBy(BookDownloadTask::canonicalKey)
            .singleOrNull()

    fun completedEntry(
        file: LocalBookFile,
        serverName: String?,
        owner: BookDownloadTask?,
        imageUri: String?,
        allowOffline: Boolean,
        /** 只有识别为有声书时才非 0（V2-DOWNLOAD-34）；电子书为 0，界面不显示时长。 */
        runtimeTicks: Long = 0L,
        /** W7-T4：服务器原始扩展名（格式徽标）；未知不显示。 */
        bookContainer: String? = null,
        /** W7-T4：书籍类型分区；识别不了由构建器归电子书。 */
        bookSection: DownloadBookSection? = null,
    ): DownloadHierarchyEntry =
        DownloadHierarchyEntry(
            itemId = file.itemId,
            name =
                offlineBookDisplayName(
                    serverName = serverName,
                    sidecarTitle = file.title,
                    itemId = file.itemId,
                ),
            mediaKind = DownloadMediaKind.BOOK,
            status = DownloadTaskStatus.COMPLETED,
            sizeBytes = file.sizeBytes,
            imageUri = imageUri,
            runtimeTicks = runtimeTicks,
            bookContainer = bookContainer,
            bookSection = bookSection,
            serverId = owner?.serverId,
            userId = owner?.userId?.toString(),
            allowOffline = allowOffline,
        )

    fun activeEntry(
        task: BookDownloadTask,
        serverName: String?,
        imageUri: String?,
        allowOffline: Boolean,
        runtimeTicks: Long = 0L,
        /** W7-T4：服务器原始扩展名（格式徽标）；未知不显示。 */
        bookContainer: String? = null,
        /** W7-T4：书籍类型分区；识别不了由构建器归电子书。 */
        bookSection: DownloadBookSection? = null,
    ): DownloadHierarchyEntry {
        val entryStatus = task.status.toDownloadTaskStatus()
        return DownloadHierarchyEntry(
            itemId = task.itemId,
            name =
                offlineBookDisplayName(
                    serverName = serverName,
                    sidecarTitle = task.title,
                    itemId = task.itemId,
                ),
            mediaKind = DownloadMediaKind.BOOK,
            status = entryStatus,
            sizeBytes = task.totalBytes,
            downloadedBytes = task.downloadedBytes,
            totalBytes = task.totalBytes,
            updatedAt = task.updatedAtEpochMillis,
            imageUri = imageUri,
            runtimeTicks = runtimeTicks,
            bookContainer = bookContainer,
            bookSection = bookSection,
            bookDetail = task.error,
            serverId = task.serverId,
            userId = task.userId?.toString(),
            allowOffline = allowOffline,
        )
    }

    /** 书籍任务态 → 下载页 6 态投影；DELETING 书籍链路没有，删除走 FAILED + receipt。 */
    fun BookDownloadStatus.toDownloadTaskStatus(): DownloadTaskStatus =
        when (this) {
            BookDownloadStatus.PENDING -> DownloadTaskStatus.PENDING
            BookDownloadStatus.RUNNING -> DownloadTaskStatus.RUNNING
            BookDownloadStatus.PAUSED -> DownloadTaskStatus.PAUSED
            BookDownloadStatus.COMPLETED -> DownloadTaskStatus.COMPLETED
            BookDownloadStatus.FAILED -> DownloadTaskStatus.FAILED
        }
}

/**
 * W32 下载管理页 ViewModel。
 *
 * 数据来源：Downloader（进行中 / 暂停 / 失败任务 + 存储占用）+ JellyfinRepository（已完成条目）。页面可见时每 500ms 对账一次 （W7-T5 需求
 * 25），进程重启后由 DownloadManager 中的任务与 sources 表持久化状态恢复列表。
 *
 * W34：把任务与已完成条目归一化成 [DownloadHierarchyEntry]，交给纯函数 [DownloadHierarchyBuilder] 组织成「视频：节目 → 季 → 剧集 /
 * 音乐：专辑 → 曲目 / 书籍：封面卡片」的层级容器。
 */
@HiltViewModel
class DownloadsViewModel
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val downloader: Downloader,
    private val repository: JellyfinRepository,
    private val readerRepository: ReaderRepository,
    private val offlineMediaRepository: OfflineMediaRepository,
    /** W59：书籍封面自动生成（下载页书籍条目 / 书架共用）。 */
    private val bookCoverProvider: BookCoverProvider,
    /** W66：本地图片缓存（`files/images/<id>/primary` + `.meta`，与 worker 同一落点与判定规则）。 */
    private val imageCacheStore: ImageCacheStore,
) : ViewModel() {

    private val _state =
        MutableStateFlow(
            DownloadManagerState(
                notificationsEnabled = areNotificationsEnabled(),
                notificationPermissionNudgeDismissed =
                    DownloadNotificationNudgeSession.isDismissed(),
            )
        )
    val state = _state.asStateFlow()

    private val _playbackRequests =
        MutableSharedFlow<DownloadPlaybackRequest>(extraBufferCapacity = 1)
    val playbackRequests = _playbackRequests.asSharedFlow()

    private val deletionBatchStartLock = Any()
    private var nextDeletionBatchId = 0L

    /** 本地 JVM action test 注入确定性作用域；生产保持 ViewModel 生命周期。 */
    internal var actionScopeOverride: CoroutineScope? = null

    /** 包内测试屏障：确认 queue / book 事件已到达 ingress，不改变生产语义。 */
    internal var externalRefreshIngressObserverForTest: (() -> Unit)? = null

    /** 包内测试屏障：remote mapping 已完成，但最终发布锁检查尚未开始。 */
    @Volatile internal var remoteMappingCompleteObserverForTest: (() -> Unit)? = null

    /** 包内测试屏障：一次 remote 结果已经通过最终锁并发布，pending 补跑尚未开始。 */
    @Volatile internal var remotePublishObserverForTest: (() -> Unit)? = null

    /** 本地 JVM 测试可放大轮询间隔，避免精确 single-flight 计数与真实 1.5s 轮询混时。 */
    @Volatile internal var pollIntervalMsOverrideForTest: Long? = null

    private fun actionScope(): CoroutineScope = actionScopeOverride ?: viewModelScope

    private data class TracedDelete(
        val root: DownloadDeleteTraceRoot = DownloadDeleteTraceRoot.Empty,
        val handlesByKey: Map<String, DownloadDeleteTraceHandle> = emptyMap(),
    )

    private fun startDeleteTrace(entries: List<DownloadHierarchyEntry>): TracedDelete {
        val requests = entries.distinctBy(DownloadHierarchyEntry::key).map(::deleteTraceRequest)
        val root = DownloadDeleteTraceRuntime.start(requests)
        return TracedDelete(
            root = root,
            handlesByKey = root.handles.associateBy(DownloadDeleteTraceHandle::stableKey),
        )
    }

    private fun startDeleteTraceForTask(task: DownloadTask): TracedDelete {
        val entry = _state.value.findEntry(taskKey(task))
        return startDeleteTrace(
            listOf(
                entry
                    ?: DownloadHierarchyEntry(
                        itemId = task.itemId,
                        name = task.name,
                        mediaKind = task.mediaKind,
                        status = task.status,
                        sourceId = task.sourceId,
                        serverId = task.serverId,
                        userId = task.userId,
                        task = task,
                    )
            )
        )
    }

    private fun deleteTraceRequest(entry: DownloadHierarchyEntry): DownloadDeleteTraceRequest =
        DownloadDeleteTraceRequest(
            stableKey = entry.key,
            sourceId = entry.task?.sourceId ?: entry.sourceId,
            identity = {
                DownloadDeleteTraceIdentity(
                    mediaKind = entry.mediaKind,
                    serverId = entry.serverId ?: entry.task?.serverId,
                    userId = entry.userId ?: entry.task?.userId,
                    itemId = entry.itemId.toString(),
                    sourceId = entry.task?.sourceId ?: entry.sourceId,
                )
            },
        )

    private fun recordPendingProjection(
        trace: TracedDelete,
        keys: Collection<String>,
    ) {
        val state = _state.value
        keys.forEach { key ->
            val visible =
                state.pendingActions[key] == DownloadPendingAction.DELETE ||
                    key in state.deletionPendingBatches ||
                    state.findEntry(key)?.status == DownloadTaskStatus.DELETING
            trace.handlesByKey[key].safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D2_PENDING_PROJECTED,
                    result =
                        if (visible) {
                            DownloadDeleteTraceResult.VISIBLE
                        } else {
                            DownloadDeleteTraceResult.FAILED
                        },
                )
            )
        }
    }

    private fun finishTracePending(trace: TracedDelete) {
        trace.handlesByKey.values.forEach(DownloadDeleteTraceHandle::safePendingCleared)
    }

    private fun DownloadManagerState.canonicalDeleteTraceKeys(): Set<String> =
        allContainers().flatMap(::descendantEntries).mapTo(linkedSetOf()) { it.key }

    private fun DownloadManagerState.applySelectionRefresh(
        result: DownloadSelectionRefreshResult
    ): DownloadManagerState {
        val migrated = result.migratedEntries
        val migratedOwners = linkedMapOf<String, MutableSet<Long>>()
        deletionPendingBatches.forEach { (key, owners) ->
            val currentKey = migrated[key]?.key ?: key
            migratedOwners.getOrPut(currentKey) { linkedSetOf() }.addAll(owners)
        }
        val activeAliases = linkedMapOf<String, String>()
        val activeAliasBatches = linkedMapOf<String, Set<Long>>()
        deletionAliases.forEach { (requestKey, aliasKey) ->
            val currentKey = migrated[aliasKey]?.key ?: aliasKey
            val owners =
                deletionAliasBatches[requestKey]
                    .orEmpty()
                    .intersect(migratedOwners[currentKey].orEmpty())
            if (owners.isNotEmpty()) {
                activeAliases[requestKey] = currentKey
                activeAliasBatches[requestKey] = owners
            }
        }
        val migratedAliases = linkedMapOf<String, String>()
        val migratedAliasBatches = linkedMapOf<String, Set<Long>>()
        migrated.forEach { (requestKey, entry) ->
            val owners =
                deletionPendingBatches[requestKey]
                    .orEmpty()
                    .intersect(migratedOwners[entry.key].orEmpty())
            if (owners.isNotEmpty()) {
                migratedAliases[requestKey] = entry.key
                migratedAliasBatches[requestKey] = owners
            }
        }
        val awaitingSelection = selectionMode && selection.isEmpty()
        return copy(
                selection = result.selection,
                selectionMode = awaitingSelection || result.selection.isNotEmpty(),
                pendingActions = pendingActions.mapKeys { (key, _) -> migrated[key]?.key ?: key },
                deletionPendingBatches = migratedOwners.mapValues { (_, owners) -> owners.toSet() },
                deletionAliases = activeAliases + migratedAliases,
                deletionAliasBatches = activeAliasBatches + migratedAliasBatches,
                actionFailure =
                    if (result.ambiguousIntentKeys.isNotEmpty()) {
                        DownloadActionFailure.DELETE
                    } else {
                        actionFailure
                    },
                deletionFailureReason =
                    if (result.ambiguousIntentKeys.isNotEmpty()) {
                        null
                    } else {
                        deletionFailureReason
                    },
                deletionRecoveryEntries =
                    deletionRecoveryEntries.map { entry ->
                        val target = migrated[entry.entryKey]
                        if (target == null) {
                            entry
                        } else {
                            DownloadDeletionRecoveryEntry(
                                entryKey = target.key,
                                canonicalIdentity = target.canonicalIdentity,
                            )
                        }
                    },
                deletionSummary = deletionSummary,
            )
            .withCurrentSelectionSlot()
    }

    private var sessionJob: Job? = null
    private var pollingJob: Job? = null
    private var queueChangesJob: Job? = null
    private var bookDownloadsJob: Job? = null
    private var canonicalRefreshJob: Job? = null
    private var externalRefreshRequestsJob: Job? = null
    @Volatile private var externalRefreshRequests: Channel<Unit>? = null
    private var remoteRefreshJob: Job? = null
    private val remoteRefreshLock = Any()
    private var pendingRemoteSnapshot: LocalDownloadSnapshot? = null
    private var remoteSnapshotSequence: Long? = null
    private val localRefreshMutex = Mutex()
    @Volatile private var nextLocalSnapshotSequence = 0L
    @Volatile private var localSnapshotToken: String? = null
    private val cachedBookMetadata = mutableMapOf<UUID, BookMetadata>()
    /** W59：服务器主图 URL 会话级缓存（只在本地图缺失时查询，避免逐条打接口）。 */
    private val remoteImageCache = mutableMapOf<UUID, String?>()
    /** W59：点击打开时按需解析的条目缓存（书籍没有 `sources` 行）。 */
    private val resolvedItemCache = mutableMapOf<UUID, FindroidItem>()
    /** W66：已完成一次「缺图 / 过期图后台补齐」决策的条目（避免 1.5s 轮询重复尝试）。 */
    private val artworkBackfillAttempted = mutableSetOf<UUID>()
    private var artworkBackfillJob: Job? = null
    private var completedMediaRecords: List<DownloadMediaRecord> = emptyList()
    @Volatile private var lastAppliedCanonicalEpoch = 0L

    /** 页面进入：立即刷新 + 启动轮询；重复调用无副作用。 */
    fun start() {
        refreshNotificationPermission()
        if (sessionJob != null) return
        val session = SupervisorJob(actionScope().coroutineContext[Job])
        sessionJob = session
        val scope = CoroutineScope(actionScope().coroutineContext + session)
        val refreshRequests = Channel<Unit>(Channel.CONFLATED)
        externalRefreshRequests = refreshRequests
        externalRefreshRequestsJob = scope.launch {
            for (ignored in refreshRequests) {
                refresh(
                    showLoading = false,
                    trigger = DownloadDeleteTraceTrigger.QUEUE,
                )
            }
        }
        queueChangesJob = scope.launch {
            downloader.queueChanges.collect { requestExternalRefresh() }
        }
        bookDownloadsJob = scope.launch {
            readerRepository.bookDownloads.drop(1).collect { requestExternalRefresh() }
        }
        canonicalRefreshJob =
            (downloader as? CanonicalActiveTaskSnapshotSource)?.canonicalRefreshEvents?.let { events
                ->
                scope.launch {
                    events.collect { refresh -> applyPublishedCanonicalRefresh(refresh) }
                }
            }
        scope.launch {
            refresh(
                showLoading = true,
                trigger = DownloadDeleteTraceTrigger.EXPLICIT,
            )
        }
        pollingJob = scope.launch {
            while (isActive) {
                delay(pollIntervalMsOverrideForTest ?: POLL_INTERVAL_MS)
                refresh(
                    showLoading = false,
                    trigger = DownloadDeleteTraceTrigger.POLL,
                )
            }
        }
    }

    /** 页面离开：停止轮询（下载任务本身不受影响）。 */
    fun stop() {
        pollingJob?.cancel()
        pollingJob = null
        queueChangesJob?.cancel()
        queueChangesJob = null
        bookDownloadsJob?.cancel()
        bookDownloadsJob = null
        canonicalRefreshJob?.cancel()
        canonicalRefreshJob = null
        externalRefreshRequests?.close()
        externalRefreshRequests = null
        externalRefreshRequestsJob?.cancel()
        externalRefreshRequestsJob = null
        val pendingRemoteJob =
            synchronized(remoteRefreshLock) {
                pendingRemoteSnapshot = null
                remoteSnapshotSequence = null
                remoteRefreshJob.also { remoteRefreshJob = null }
            }
        pendingRemoteJob?.cancel()
        artworkBackfillJob?.cancel()
        artworkBackfillJob = null
        sessionJob?.cancel()
        sessionJob = null
    }

    /** W7-T5（需求 09）：页面回前台时重查通知权限（用户可能刚从系统设置返回）。 */
    fun refreshNotificationPermission() {
        val enabled = areNotificationsEnabled()
        val dismissed = DownloadNotificationNudgeSession.isDismissed()
        _state.update { current ->
            if (
                current.notificationsEnabled == enabled &&
                    current.notificationPermissionNudgeDismissed == dismissed
            ) {
                current
            } else {
                current.copy(
                    notificationsEnabled = enabled,
                    notificationPermissionNudgeDismissed = dismissed,
                )
            }
        }
    }

    /** W7-T5：点「去开启」后本会话不再提示（系统设置返回仍未授权时也不重复打扰）。 */
    fun onNotificationPermissionNudgeOpened() {
        DownloadNotificationNudgeSession.dismiss()
        _state.update { it.copy(notificationPermissionNudgeDismissed = true) }
    }

    private fun areNotificationsEnabled(): Boolean = runCatching {
        context.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() ?: true
    }
        .getOrDefault(true)

    private fun requestExternalRefresh() {
        if (sessionJob == null) return
        if (externalRefreshRequests?.trySend(Unit)?.isSuccess == true) {
            externalRefreshIngressObserverForTest?.invoke()
        }
    }

    /** 包内测试屏障：remote job 及其 mapping / 最终发布路径均已结束。 */
    internal fun isRemoteRefreshIdleForTest(): Boolean =
        synchronized(remoteRefreshLock) {
            remoteRefreshJob == null && pendingRemoteSnapshot == null
        }

    /** 包内测试屏障：确认最近一次本地 refresh 已完整发布 snapshot。 */
    internal fun localSnapshotSequenceForTest(): Long = nextLocalSnapshotSequence

    /** W34：层级条目对应的媒体条目（用于打开详情 / 阅读器）。 */
    fun itemForEntry(key: String): FindroidItem? {
        val entry = _state.value.findEntry(key) ?: return null
        return _state.value.completed.firstOrNull { it.item.id == entry.itemId }?.item
    }

    /**
     * W59：按需解析条目对象并回调（下载页点击完成条目 / 书籍行）。
     *
     * 书籍走阅读器离线链路、没有 `sources` 行，[itemForEntry] 找不到；这里优先用已完成缓存， 未命中时拉取一次条目并缓存（仅用户点击时触发，不参与轮询）。
     *
     * W9-T5（F4）：已完成音乐不走本方法（见 [playMusicEntry]），避免离线起播前先去解析服务器条目。
     */
    fun resolveEntryItem(key: String, onReady: (FindroidItem) -> Unit) {
        val entry = _state.value.findEntry(key) ?: return
        _state.value.completed
            .firstOrNull { it.item.id == entry.itemId }
            ?.item
            ?.let {
                onReady(it)
                return
            }
        resolvedItemCache[entry.itemId]?.let {
            onReady(it)
            return
        }
        viewModelScope.launch {
            val item =
                runCatchingCancellable { repository.getItem(entry.itemId) }.getOrNull()
                    ?: return@launch
            resolvedItemCache[entry.itemId] = item
            onReady(item)
        }
    }

    /**
     * W9-T5（F4）：下载页「已完成」分组里的音乐条目单击 = 直接本地播放。
     *
     * 复用多选播放入口同一条 [DownloadPlaybackRequest.Music] 通道（页面收集后进 `MusicItemRoute`，由音乐线解析本地文件）；
     * 不解析条目详情、不发 `Items` 请求，离线断网也能立刻起播。返回 false = 不是「已完成音乐」叶子，调用方维持原有详情行为。
     */
    fun playMusicEntry(key: String): Boolean {
        val entry = _state.value.findEntry(key)
        val request = musicPlaybackRequest(entry) ?: return false
        actionScope().launch {
            try {
                _playbackRequests.emit(request)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                Timber.w(error, "已完成音乐起播请求失败：%s", entry?.itemId)
            }
        }
        return true
    }

    fun onAction(action: DownloadAction) {
        when (action) {
            is DownloadAction.ToggleSelection -> toggleSelection(action.key)
            is DownloadAction.ToggleEntry -> toggleSelection(action.key)
            is DownloadAction.ToggleContainer ->
                _state.update { current ->
                    val expanded =
                        if (action.key in current.expandedKeys) {
                            current.expandedKeys - action.key
                        } else {
                            current.expandedKeys + action.key
                        }
                    current.copy(expandedKeys = expanded).withCurrentExpandedSlot()
                }
            is DownloadAction.SetMediaFilter ->
                _state.update { it.switchMediaFilter(action.filter) }
            is DownloadAction.SetSortMode ->
                _state.update { current ->
                    current.copy(
                        sortModes = current.sortModes + (current.mediaFilter to action.mode)
                    )
                }
            is DownloadAction.DeleteContainer -> deleteContainer(action.key, action.entryKeys)
            is DownloadAction.DeleteEntry -> deleteEntry(action.key)
            is DownloadAction.ToggleOffline -> setOfflineAllowed(action.key)
            is DownloadAction.SetContainerOffline -> setContainerOffline(action.key, action.allow)
            is DownloadAction.PauseContainer ->
                runForContainerTasks(
                    action.key,
                    DownloadPendingAction.PAUSE,
                    DownloadContainerTaskAction.PAUSE,
                    action.eligibleTaskKeys,
                ) {
                    downloader.pauseTask(it)
                }
            is DownloadAction.ResumeContainer ->
                runForContainerTasks(
                    action.key,
                    DownloadPendingAction.RESUME,
                    DownloadContainerTaskAction.RESUME,
                    action.eligibleTaskKeys,
                ) {
                    downloader.resumeTask(it)
                }
            is DownloadAction.RetryContainer ->
                runForContainerTasks(
                    action.key,
                    DownloadPendingAction.RETRY,
                    DownloadContainerTaskAction.RETRY,
                    action.eligibleTaskKeys,
                ) {
                    downloader.retryTask(it)
                }
            is DownloadAction.EnsureBookCover -> ensureBookCover(action.itemId)
            DownloadAction.ToggleSelectionMode -> toggleSelectionMode()
            DownloadAction.ClearSelection -> clearSelection()
            DownloadAction.PauseSelected ->
                runForSelectedTasks(
                    DownloadPendingAction.PAUSE,
                    DownloadTaskRules::canPause,
                ) {
                    downloader.pauseTask(it)
                }
            DownloadAction.ResumeSelected ->
                runForSelectedTasks(
                    DownloadPendingAction.RESUME,
                    DownloadTaskRules::canResume,
                ) {
                    downloader.resumeTask(it)
                }
            DownloadAction.RetrySelected -> retrySelected()
            DownloadAction.RetryAllFailures -> retryAllFailures()
            DownloadAction.PlaySelected -> playSelected()
            is DownloadAction.SelectKeys ->
                _state.update { current ->
                    current
                        .copy(
                            selectionMode = action.keys.isNotEmpty(),
                            selection = action.keys,
                            actionFailure = null,
                            deletionFailureReason = null,
                            deletionRecoveryEntries = emptyList(),
                            deletionSummary = null,
                        )
                        .withCurrentSelectionSlot()
                }
            DownloadAction.DeleteSelected -> deleteSelected()
            is DownloadAction.Pause ->
                runForTask(action.task, DownloadPendingAction.PAUSE) { downloader.pauseTask(it) }
            is DownloadAction.Resume ->
                runForTask(action.task, DownloadPendingAction.RESUME) { downloader.resumeTask(it) }
            is DownloadAction.Retry ->
                runForTask(action.task, DownloadPendingAction.RETRY) { downloader.retryTask(it) }
            is DownloadAction.PauseBook ->
                runBookEntryAction(action.key, DownloadPendingAction.PAUSE) { itemId ->
                    readerRepository.pauseBookDownload(itemId)
                }
            is DownloadAction.ResumeBook ->
                runBookEntryAction(action.key, DownloadPendingAction.RESUME) { itemId ->
                    readerRepository.resumeBookDownload(itemId)
                }
            is DownloadAction.RetryBook ->
                runBookEntryAction(action.key, DownloadPendingAction.RETRY) { itemId ->
                    readerRepository.retryBookDownload(itemId)
                }
            is DownloadAction.DeleteTask ->
                runForTask(action.task, DownloadPendingAction.DELETE) { downloader.deleteTask(it) }
            is DownloadAction.DeleteCompleted -> runCompletedDeletion(action.download)
            is DownloadAction.Open -> Unit
            is DownloadAction.OpenEntry -> Unit
            DownloadAction.ReconcileIndex -> reconcileDownloadIndex()
            is DownloadAction.DeleteOrphanIndexFiles -> deleteOrphanIndexFiles(action.relativePaths)
        }
    }

    /** W9：下载索引对账 dry-run；失败时对话框显示重试入口，绝不把空快照当结果。 */
    private fun reconcileDownloadIndex() {
        val current = _state.value.indexReconciliation
        if (
            current is DownloadIndexReconciliationState.Scanning ||
                current is DownloadIndexReconciliationState.Ready && current.deleting
        ) {
            return
        }
        _state.update { it.copy(indexReconciliation = DownloadIndexReconciliationState.Scanning) }
        actionScope().launch {
            val next = scanDownloadIndex()
            _state.update { it.copy(indexReconciliation = next) }
        }
    }

    private suspend fun scanDownloadIndex(): DownloadIndexReconciliationState =
        try {
            DownloadIndexReconciliationState.Ready(downloader.reconcileDownloadIndex())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.w(error, "下载索引对账失败")
            DownloadIndexReconciliationState.Failed
        }

    /** W9：只删 orphanMedia；删除后立即重新对账，仍失败的条目会留在新报告里，已删除的消失。 */
    private fun deleteOrphanIndexFiles(relativePaths: List<String>) {
        val ready = _state.value.indexReconciliation as? DownloadIndexReconciliationState.Ready
        if (ready == null || ready.deleting || relativePaths.isEmpty()) return
        _state.update { it.copy(indexReconciliation = ready.copy(deleting = true)) }
        actionScope().launch {
            val outcome =
                try {
                    downloader.deleteOrphanDownloadIndexFiles(relativePaths)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "删除孤儿媒体文件失败")
                    null
                }
            val next = scanDownloadIndex()
            if (outcome != null && outcome.deletedCount > 0) requestExternalRefresh()
            _state.update { it.copy(indexReconciliation = next) }
        }
    }

    /**
     * W7-T3：书籍行暂停 / 继续 / 重试。
     *
     * 书籍没有 `DownloadTask`（独立 `bookDownloadTasks` 链路），按条目 key 解析 itemId 后交给 `ReaderRepository`；
     * 操作失败与批量动作同一套 pending / failure 反馈，便于下载页显示「操作失败」。
     */
    private fun runBookEntryAction(
        key: String,
        pendingAction: DownloadPendingAction,
        block: suspend (UUID) -> Boolean,
    ) {
        val entry = _state.value.findEntry(key) ?: return
        _state.update { current -> current.beginPending(pendingAction, setOf(key)) }
        actionScope().launch {
            try {
                val accepted = block(entry.itemId)
                if (!accepted) {
                    _state.update { current -> current.failPending(pendingAction, setOf(key)) }
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(pendingAction, setOf(key), error)
            } finally {
                _state.update { current -> current.finishPending(setOf(key)) }
            }
        }
    }

    /** W36：切换单个层级条目的「允许离线模式观看」。 */
    private fun setOfflineAllowed(key: String) {
        viewModelScope.launch {
            val entry = _state.value.findEntry(key) ?: return@launch
            offlineMediaRepository.setAllowOffline(entry.itemId, !entry.allowOffline)
            refresh(showLoading = false)
        }
    }

    /** W36：容器级批量切换（节目 / 季 / 专辑 / 书籍容器）——对容器内全部条目生效。 */
    private fun setContainerOffline(key: String, allow: Boolean) {
        viewModelScope.launch {
            val container =
                _state.value.allContainers().firstOrNull { it.key == key } ?: return@launch
            container.descendantItemIds().forEach { itemId ->
                runCatchingCancellable {
                    offlineMediaRepository.setAllowOffline(itemId, allow)
                }
                    .onFailure { Timber.w(it, "切换离线开关失败：$itemId") }
            }
            refresh(showLoading = false)
        }
    }

    private fun DownloadHierarchyContainer.descendantItemIds(): List<UUID> =
        children.flatMap { child ->
            when (child) {
                is DownloadHierarchyLeaf -> listOf(child.entry.itemId)
                is DownloadHierarchySubContainer -> child.children.map { it.entry.itemId }
            }
        }

    /** W34：删除层级里的单个条目（任务 / 已完成媒体 / 阅读器离线书籍）。 */
    private fun deleteEntry(key: String) {
        val tracedEntry = _state.value.findEntry(key) ?: return
        val trace = startDeleteTrace(listOf(tracedEntry))
        _state.update { it.beginPending(DownloadPendingAction.DELETE, setOf(key)) }
        recordPendingProjection(trace, setOf(key))
        actionScope().launch {
            try {
                val entry = _state.value.findEntry(key) ?: return@launch
                withDownloadDeleteTrace(trace.root) {
                    when {
                        entry.task != null -> downloader.deleteTask(entry.task)
                        entry.mediaKind == DownloadMediaKind.BOOK -> {
                            // 完成书籍的本地文件没有自己的 owner；只有唯一 book task 时才能安全补齐 canonical。
                            val canonicalKey =
                                entry.canonicalIdentity.canonicalKey.takeIf {
                                    entry.serverId != null && entry.userId != null
                                }
                            val result =
                                readerRepository.deleteLocalFile(
                                    itemId = entry.itemId,
                                    canonicalKey = canonicalKey,
                                )
                            if (result != BookDownloadDeleteResult.Deleted) {
                                _state.update { current ->
                                    current.failPending(DownloadPendingAction.DELETE, setOf(key))
                                }
                            }
                        }
                        else -> {
                            val completed =
                                _state.value.completed.firstOrNull { it.item.id == entry.itemId }
                            completed?.source?.let { downloader.deleteItem(completed.item, it) }
                        }
                    }
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.DELETE, setOf(key), error)
            } finally {
                _state.update { it.finishPending(setOf(key)) }
                finishTracePending(trace)
            }
        }
    }

    private fun toggleSelectionMode() {
        _state.update { current ->
            if (current.selectionMode) {
                current
                    .copy(
                        selectionMode = false,
                        selection = emptyList(),
                        actionFailure = null,
                        deletionFailureReason = null,
                        deletionRecoveryEntries = emptyList(),
                        deletionSummary = null,
                    )
                    .withCurrentSelectionSlot()
            } else {
                current.copy(
                    selectionMode = true,
                    actionFailure = null,
                    deletionFailureReason = null,
                    deletionRecoveryEntries = emptyList(),
                    deletionSummary = null,
                )
            }
        }
    }

    private fun toggleSelection(key: String) {
        _state.update { current ->
            val selection = DownloadSelectionRules.toggleSelection(current, key)
            current
                .copy(
                    selection = selection,
                    selectionMode = selection.isNotEmpty(),
                    actionFailure = null,
                    deletionFailureReason = null,
                    deletionRecoveryEntries = emptyList(),
                    deletionSummary = null,
                )
                .withCurrentSelectionSlot()
        }
    }

    private fun clearSelection() {
        _state.update {
            it.copy(
                    selection = emptyList(),
                    selectionMode = false,
                    actionFailure = null,
                    deletionFailureReason = null,
                    deletionRecoveryEntries = emptyList(),
                    deletionSummary = null,
                )
                .withCurrentSelectionSlot()
        }
    }

    private fun playSelected() {
        val current = _state.value
        if (!DownloadSelectionRules.canStartSelectionAction(current)) return
        val plan = DownloadSelectionRules.playbackPlan(current) ?: return
        val keys = current.selectedEntries.map { it.key }.toSet()
        _state.update { it.beginPending(DownloadPendingAction.PLAY, keys) }
        viewModelScope.launch {
            try {
                val request =
                    when (plan) {
                        is DownloadPlaybackPlan.Music -> DownloadPlaybackRequest.Music(plan.itemIds)
                        is DownloadPlaybackPlan.Video -> {
                            val byId = _state.value.completed.associateBy { it.item.id }
                            val items = plan.itemIds.mapNotNull { byId[it]?.item }
                            if (items.size != plan.itemIds.size) return@launch
                            DownloadPlaybackRequest.Video(items)
                        }
                    }
                _playbackRequests.emit(request)
                clearSelection()
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.PLAY, keys, error)
            } finally {
                _state.update { it.finishPending(keys) }
            }
        }
    }

    private fun runForTask(
        task: DownloadTask,
        pendingAction: DownloadPendingAction,
        block: suspend (DownloadTask) -> Any?,
    ) {
        val key = taskKey(task)
        val trace =
            if (pendingAction == DownloadPendingAction.DELETE) {
                startDeleteTraceForTask(task)
            } else {
                TracedDelete()
            }
        _state.update { it.beginPending(pendingAction, setOf(key)) }
        if (pendingAction == DownloadPendingAction.DELETE) {
            recordPendingProjection(trace, setOf(key))
        }
        (if (pendingAction == DownloadPendingAction.DELETE) actionScope() else viewModelScope)
            .launch {
                try {
                    withDownloadDeleteTrace(trace.root) { block(task) }
                    refresh(showLoading = false)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    if (pendingAction == DownloadPendingAction.DELETE) {
                        failSelectionAction(DownloadPendingAction.DELETE, setOf(key), error)
                    } else {
                        throw error
                    }
                } finally {
                    _state.update { it.finishPending(setOf(key)) }
                    if (pendingAction == DownloadPendingAction.DELETE) {
                        finishTracePending(trace)
                    }
                }
            }
    }

    private fun runForSelectedTasks(
        pendingAction: DownloadPendingAction,
        predicate: (DownloadTask) -> Boolean = { true },
        block: suspend (DownloadTask) -> Any?,
    ) {
        if (!DownloadSelectionRules.canStartSelectionAction(_state.value)) return
        val selected = _state.value.selectedTasks.filter(predicate)
        val keys = selected.map(::taskKey).toSet()
        _state.update { it.beginPending(pendingAction, keys) }
        actionScope().launch {
            try {
                for (task in selected) {
                    block(task)
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(pendingAction, keys, error)
            } finally {
                _state.update { it.finishPending(keys) }
            }
        }
    }

    /** 失败页「重试全部失败」：目标与全选失败使用同一纯函数集合。 */
    private fun retryAllFailures() {
        if (!DownloadSelectionRules.canStartSelectionAction(_state.value)) return
        val selectableKeys = DownloadSelectionRules.keysFor(_state.value, DownloadTaskGroup.FAILED)
        val entries =
            _state.value.allContainers
                .flatMap { container ->
                    container.children.flatMap { child ->
                        when (child) {
                            is DownloadHierarchyLeaf -> listOf(child.entry)
                            is DownloadHierarchySubContainer -> child.children.map { it.entry }
                        }
                    }
                }
                .filter { it.key in selectableKeys }
        val tasks =
            entries
                .mapNotNull { it.task }
                .filter { DownloadTaskRules.canRetry(it.status) }
                .distinctBy { it.downloadIdentity() }
        val books =
            entries
                .filter { entry ->
                    entry.mediaKind == DownloadMediaKind.BOOK &&
                        entry.status == DownloadTaskStatus.FAILED
                }
                .distinctBy { it.key }
        val keys = selectableKeys.toSet()
        _state.update { it.beginPending(DownloadPendingAction.RETRY, keys) }
        clearSelection()
        viewModelScope.launch {
            try {
                for (task in tasks) {
                    downloader.retryTask(task)
                }
                for (book in books) {
                    readerRepository.enqueueBookDownload(book.itemId, book.name)
                }
                refresh(showLoading = false)
            } finally {
                _state.update { it.finishPending(keys) }
            }
        }
    }

    private fun retrySelected() {
        if (!DownloadSelectionRules.canStartSelectionAction(_state.value)) return
        val tasks =
            _state.value
                .selectedTasks()
                .filter { DownloadTaskRules.canRetry(it.status) }
                .distinctBy { it.downloadIdentity() }
        val books = DownloadSelectionRules.retryableBookEntries(_state.value)
        if (tasks.isEmpty() && books.isEmpty()) return
        val keys = tasks.map(::taskKey).toSet() + books.map { it.key }
        _state.update { it.beginPending(DownloadPendingAction.RETRY, keys) }
        viewModelScope.launch {
            try {
                for (task in tasks) {
                    downloader.retryTask(task)
                }
                for (book in books) {
                    readerRepository.enqueueBookDownload(book.itemId, book.name)
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.RETRY, keys, error)
            } finally {
                _state.update { it.finishPending(keys) }
            }
        }
    }

    private fun runCompletedDeletion(download: CompletedDownload) {
        val key =
            _state.value
                .allContainers()
                .flatMap(::descendantEntries)
                .firstOrNull { entry ->
                    entry.itemId == download.item.id &&
                        (entry.sourceId == null ||
                            download.source?.id == null ||
                            entry.sourceId == download.source.id)
                }
                ?.key ?: itemKey(download.item.id)
        val trace =
            startDeleteTrace(
                listOfNotNull(
                    _state.value.allContainers().flatMap(::descendantEntries).firstOrNull {
                        it.key == key
                    }
                )
            )
        _state.update { it.beginPending(DownloadPendingAction.DELETE, setOf(key)) }
        recordPendingProjection(trace, setOf(key))
        actionScope().launch {
            try {
                withDownloadDeleteTrace(trace.root) {
                    download.source?.let { downloader.deleteItem(download.item, it) }
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.DELETE, setOf(key), error)
            } finally {
                _state.update { it.finishPending(setOf(key)) }
                finishTracePending(trace)
            }
        }
    }

    /** W59 详情页「全部暂停 / 全部继续」：对容器内所有可操作任务逐个执行。 */
    private fun runForContainerTasks(
        containerKey: String,
        pendingAction: DownloadPendingAction,
        taskAction: DownloadContainerTaskAction,
        eligibleTaskKeys: Set<String>,
        block: suspend (DownloadTask) -> Any?,
    ) {
        val tasks =
            _state.value
                .containerFor(containerKey)
                ?.tasksForTaskAction(DownloadContainerTaskActionSpec(taskAction, eligibleTaskKeys))
                .orEmpty()
        if (tasks.isEmpty()) return
        val keys = tasks.map(::taskKey).toSet()
        _state.update { it.beginPending(pendingAction, keys) }
        viewModelScope.launch {
            try {
                for (task in tasks) {
                    block(task)
                }
                refresh(showLoading = false)
            } finally {
                _state.update { it.finishPending(keys) }
            }
        }
    }

    /** W59：书籍行可见时懒生成封面（已下载书籍走本地文件；成功后刷新列表出图）。 */
    private fun ensureBookCover(itemId: UUID) {
        if (bookCoverProvider.cached(itemId) != null) return
        viewModelScope.launch {
            if (bookCoverProvider.ensureCover(itemId) != null) {
                refresh(showLoading = false)
            }
        }
    }

    private fun deleteSelected() {
        val batch =
            synchronized(deletionBatchStartLock) {
                val current = _state.value
                if (!DownloadSelectionRules.canStartSelectionAction(current)) {
                    null
                } else {
                    val entries = DownloadSelectionRules.deletionEntries(current)
                    if (entries.isEmpty()) {
                        null
                    } else {
                        val trace = startDeleteTrace(entries)
                        val batchId = ++nextDeletionBatchId
                        _state.update { DownloadSelectionRules.beginDeletion(it, entries, batchId) }
                        Triple(batchId, entries, trace)
                    }
                }
            } ?: return
        val (batchId, entries, trace) = batch
        val keys = entries.map { it.key }.toSet()
        recordPendingProjection(trace, keys)
        actionScope().launch {
            try {
                val result = withDownloadDeleteTrace(trace.root) { deleteEntries(entries) }
                _state.update { DownloadSelectionRules.completeDeletion(it, result) }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.DELETE, keys, error)
            } finally {
                _state.update { it.finishDeletionBatch(batchId) }
                finishTracePending(trace)
            }
        }
    }

    private suspend fun failSelectionAction(
        action: DownloadPendingAction,
        keys: Set<String>,
        error: Exception,
    ) {
        Timber.e(error, "下载批次动作失败：%s", action)
        _state.update { it.failPending(action, keys) }
        refresh(showLoading = false)
    }

    /** 删除一组层级条目：优先走任务删除，其次走已完成条目删除。 */
    private suspend fun deleteEntries(
        entries: List<DownloadHierarchyEntry>
    ): DownloadDeletionResult {
        val candidates = DownloadDeletionRules.candidates(entries, completedMediaRecords)
        if (candidates.isEmpty()) {
            return DownloadDeletionResult(failedKeys = entries.mapTo(linkedSetOf()) { it.key })
        }
        val result = downloader.deleteDownloads(candidates.map { it.request })
        val succeeded =
            candidates
                .filter { it.canonicalKey in result.succeededKeys }
                .mapTo(linkedSetOf()) { it.entryKey }
        val failed =
            candidates
                .filter { it.canonicalKey in result.failedKeys }
                .mapTo(linkedSetOf()) { it.entryKey }
        val superseded =
            candidates
                .filter { it.canonicalKey in result.supersededKeys }
                .mapTo(linkedSetOf()) { it.entryKey }
        val unaccounted =
            candidates
                .filter {
                    it.canonicalKey !in result.succeededKeys &&
                        it.canonicalKey !in result.failedKeys &&
                        it.canonicalKey !in result.supersededKeys
                }
                .mapTo(linkedSetOf()) { it.entryKey }
        return DownloadDeletionResult(
            succeededKeys = succeeded,
            failedKeys = failed + unaccounted,
            supersededKeys = superseded,
        )
    }

    /** W34：删除容器 = 删除容器内所有可删条目（进行中 / 失败任务 + 单个已完成条目）。 */
    private fun deleteContainer(containerKey: String, entryKeys: Set<String>?) {
        val batch =
            synchronized(deletionBatchStartLock) {
                val current = _state.value
                val entries =
                    if (entryKeys == null) {
                        current.containerFor(containerKey)?.allEntries().orEmpty()
                    } else {
                        current.allContainers
                            .filter { it.key == containerKey }
                            .flatMap { it.allEntries() }
                            .filter { it.key in entryKeys }
                            .distinctBy { it.key }
                    }
                val keys = entries.mapTo(linkedSetOf()) { it.key }
                val overlapsPending = keys.any { key -> key in current.pendingActions }
                val hasNonDeletionPending =
                    current.pendingActions.values.any { pending ->
                        pending != DownloadPendingAction.DELETE
                    }
                if (entries.isEmpty() || overlapsPending || hasNonDeletionPending) {
                    null
                } else {
                    val trace = startDeleteTrace(entries)
                    val batchId = ++nextDeletionBatchId
                    _state.update { DownloadSelectionRules.beginDeletion(it, entries, batchId) }
                    Triple(batchId, entries, trace)
                }
            } ?: return
        val (batchId, entries, trace) = batch
        val keys = entries.map { it.key }.toSet()
        recordPendingProjection(trace, keys)
        actionScope().launch {
            try {
                val result = withDownloadDeleteTrace(trace.root) { deleteEntries(entries) }
                _state.update {
                    val resolved = it.resolveDeletionResult(result)
                    it.copy(
                        expandedKeys =
                            if (
                                keys.isNotEmpty() &&
                                    keys.all { key ->
                                        it.resolveDeletionKey(key) in resolved.succeededKeys
                                    }
                            ) {
                                it.expandedKeys - containerKey
                            } else it.expandedKeys,
                        actionFailure =
                            if (resolved.retainedKeys.isNotEmpty()) {
                                DownloadActionFailure.DELETE
                            } else {
                                it.actionFailure
                            },
                        deletionFailureReason =
                            if (resolved.supersededKeys.isNotEmpty()) {
                                DownloadDeletionFailureReason.SUPERSEDED
                            } else {
                                it.deletionFailureReason
                            },
                        deletionRecoveryEntries =
                            it.deletionRecoveryEntries.filterNot { entry ->
                                entry.entryKey in resolved.succeededKeys
                            },
                        deletionSummary = resolved.toSummary(containerKey),
                    )
                }
                refresh(showLoading = false)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                failSelectionAction(DownloadPendingAction.DELETE, keys, error)
            } finally {
                _state.update { it.finishDeletionBatch(batchId) }
                finishTracePending(trace)
            }
        }
    }

    /** 本地 artwork 的可见 URI 与文件 revision；remote mapping 只能消费该冻结值。 */
    private data class ArtworkRevision(
        val uri: String,
        val sizeBytes: Long,
        val lastModifiedMillis: Long,
    )

    private data class LocalArtworkSnapshot(
        val localImage: ArtworkRevision? = null,
        val generatedCover: ArtworkRevision? = null,
    )

    private data class LocalDownloadSnapshot(
        val sequence: Long,
        val token: String,
        val activeEngineTasks: List<DownloadTask>,
        val canonicalActiveTasks: List<CanonicalActiveTask>,
        val failedEngineTasks: List<DownloadTask>,
        val completedMediaRecords: List<DownloadMediaRecord>,
        val episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>,
        val bookFiles: List<LocalBookFile>,
        val completedBookIds: Set<UUID>,
        val bookTasks: List<BookDownloadTask>,
        val runningBookTasks: List<BookDownloadTask>,
        val failedBookTasks: List<BookDownloadTask>,
        val offlineAllowMap: Map<UUID, Boolean>,
        val storage: DownloadStorageUsage,
        val bookStorageBytes: Long,
        val artworkById: Map<UUID, LocalArtworkSnapshot>,
        val traceRefresh: DownloadDeleteTraceRefresh?,
    )

    private suspend fun refresh(
        showLoading: Boolean,
        trigger: DownloadDeleteTraceTrigger = DownloadDeleteTraceTrigger.EXPLICIT,
    ) {
        val traceRefresh = DownloadDeleteTraceRuntime.beginCanonicalRefresh(trigger)
        try {
            val snapshot = localRefreshMutex.withLock {
                refreshLocal(
                    showLoading = showLoading,
                    traceRefresh = traceRefresh,
                )
            }
            enqueueRemoteRefresh(snapshot)
        } catch (cancellation: CancellationException) {
            traceRefresh.safeFail(DownloadDeleteTraceError.CANCELLED)
            throw cancellation
        } catch (error: Exception) {
            traceRefresh.safeFail(DownloadDeleteTraceError.UNKNOWN)
            Timber.e(error, "下载页刷新失败")
            _state.update {
                it.copy(
                    isLoading = false,
                    refreshFailure = DownloadRefreshFailure.CANONICAL_SNAPSHOT,
                )
            }
        }
    }

    private suspend fun applyPublishedCanonicalRefresh(refresh: CanonicalActiveTaskRefresh) {
        if (refresh.snapshot.samplingEpochMs <= lastAppliedCanonicalEpoch) return
        var traceRefresh: DownloadDeleteTraceRefresh? = null
        try {
            val snapshot = localRefreshMutex.withLock {
                if (refresh.snapshot.samplingEpochMs <= lastAppliedCanonicalEpoch) {
                    return@withLock null
                }
                traceRefresh =
                    DownloadDeleteTraceRuntime.beginCanonicalRefresh(
                        DownloadDeleteTraceTrigger.QUEUE
                    )
                refreshLocal(
                    showLoading = false,
                    traceRefresh = traceRefresh,
                    canonicalRefreshOverride = refresh,
                )
            }
            if (snapshot != null) {
                enqueueRemoteRefresh(snapshot)
            }
        } catch (cancellation: CancellationException) {
            traceRefresh?.safeFail(DownloadDeleteTraceError.CANCELLED)
            throw cancellation
        } catch (error: Exception) {
            traceRefresh?.safeFail(DownloadDeleteTraceError.UNKNOWN)
            Timber.e(error, "应用 canonical 下载快照失败")
            _state.update {
                it.copy(
                    isLoading = false,
                    refreshFailure = DownloadRefreshFailure.CANONICAL_SNAPSHOT,
                )
            }
        }
    }

    private suspend fun refreshLocal(
        showLoading: Boolean,
        traceRefresh: DownloadDeleteTraceRefresh?,
        canonicalRefreshOverride: CanonicalActiveTaskRefresh? = null,
    ): LocalDownloadSnapshot {
        if (showLoading && _state.value.activeTasks.isEmpty() && _state.value.completed.isEmpty()) {
            _state.update { it.copy(isLoading = true) }
        }

        // W34：每个数据源单独兜底——曲库 / 书籍元数据拉取失败时不能把下载任务整页清空。
        // W36：「允许离线模式观看」开关状态（sources / 书籍偏好），供条目行与容器开关显示。
        val loadedOfflineAllowMap = loadOfflineAllowMap()
        val canonicalSnapshotSource = downloader as? CanonicalActiveTaskSnapshotSource
        val canonicalRefresh =
            canonicalRefreshOverride ?: canonicalSnapshotSource?.refreshCanonicalActiveTaskRefresh()
        val hasCanonicalSource = canonicalSnapshotSource != null
        // 非 canonical 历史入口仍读 raw tasks；生产 DownloaderImpl 只消费已发布 refresh。
        val tasks =
            if (hasCanonicalSource) {
                checkNotNull(canonicalRefresh).tasks
            } else {
                try {
                    downloader.refreshDownloadTasks()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "刷新下载任务失败")
                    emptyList()
                }
            }
        completedMediaRecords =
            if (hasCanonicalSource) {
                checkNotNull(canonicalRefresh).completedMediaRecords
            } else {
                runCatchingCancellable { downloader.downloadedMediaRecords() }
                    .onFailure { Timber.w(it, "读取已完成下载快照失败") }
                    .getOrElse { emptyList() }
            }
        val completedCanonicalKeys =
            completedMediaRecords.mapTo(mutableSetOf()) { record ->
                record.canonicalIdentity().canonicalKey
            }
        val canonicalSnapshot =
            if (hasCanonicalSource) {
                checkNotNull(canonicalRefresh).snapshot
            } else {
                DownloadControlPlaneRules.canonicalActiveTaskSnapshot(
                    tasks = tasks,
                    downloadedCanonicalKeys = completedCanonicalKeys,
                    samplingEpochMs = System.currentTimeMillis(),
                )
            }
        val activeEngineTasks = canonicalSnapshot.activeTasks
        val failedEngineTasks = DownloadControlPlaneRules.retryableFailureIntents(tasks)
        val episodeHierarchy = loadEpisodeHierarchy()
        val bookFiles = loadBookFiles()
        val completedBookIds = bookFiles.map { it.itemId }.toSet()
        // W80（#23）：书籍整本下载任务（书架批量 / 阅读页「下载」共用）——进行中 / 失败的条目
        // 与下载引擎任务一起进「未完成 / 失败」分组，书籍下载不再"点了看不见"。
        val bookTasks =
            BookDownloadProjectionRules.visibleTasks(readerRepository.bookDownloads.value)
        val runningBookTasks = BookDownloadProjectionRules.activeTasks(bookTasks)
        val failedBookTasks = BookDownloadProjectionRules.failedTasks(bookTasks)
        val storage = runCatchingCancellable {
            downloader.getStorageUsage()
        }
            .getOrElse { DownloadStorageUsage(0L, 0L, 0L) }
        val bookStorageBytes = bookFiles.sumOf { it.sizeBytes }
        val artworkIds = buildSet {
            tasks.forEach { task -> add(task.itemId) }
            completedMediaRecords.mapNotNullTo(this) { record ->
                runCatching { UUID.fromString(record.itemId) }.getOrNull()
            }
            episodeHierarchy.values.forEach { episode ->
                add(episode.episodeId)
                add(episode.seriesId)
                add(episode.seasonId)
            }
            bookFiles.forEach { file -> add(file.itemId) }
            bookTasks.forEach { task -> add(task.itemId) }
            _state.value.completed.forEach { download ->
                add(download.item.id)
                download.episode?.let { episode ->
                    add(episode.seriesId)
                    add(episode.seasonId)
                }
            }
        }
        val generatedCoverIds = buildSet {
            bookFiles.forEach { file -> add(file.itemId) }
            bookTasks.forEach { task -> add(task.itemId) }
        }
        val artworkById = loadArtworkSnapshot(artworkIds, generatedCoverIds)

        // ——— W63 阶段 1：本地数据（Room / 文件）先上屏，首帧不等待任何服务器接口 ———
        val localActiveEntries =
            canonicalSnapshot.tasks.map { canonicalTask ->
                canonicalTask.toHierarchyEntry(
                    episodeHierarchy = episodeHierarchy,
                    musicById = emptyMap(),
                    offlineAllowMap = loadedOfflineAllowMap,
                    artworkById = artworkById,
                    allowRemoteImages = false,
                )
            }
        val localFailedEntries = failedEngineTasks.map { task ->
            task.toHierarchyEntry(
                episodeHierarchy = episodeHierarchy,
                musicById = emptyMap(),
                offlineAllowMap = loadedOfflineAllowMap,
                artworkById = artworkById,
                allowRemoteImages = false,
            )
        }
        val localBookEntries = bookFiles.map { file ->
            file.toBookEntry(
                serverMetadata = null,
                owner = BookDownloadProjectionRules.ownerFor(bookTasks, file.itemId),
                offlineAllowMap = loadedOfflineAllowMap,
                artwork = artworkById[file.itemId],
            )
        }
        val localRunningBookEntries = runningBookTasks.map { task ->
            task.toActiveBookEntry(
                serverName = null,
                offlineAllowMap = loadedOfflineAllowMap,
                artwork = artworkById[task.itemId],
            )
        }
        val localFailedBookEntries = failedBookTasks.map { task ->
            task.toActiveBookEntry(
                serverName = null,
                offlineAllowMap = loadedOfflineAllowMap,
                artwork = artworkById[task.itemId],
            )
        }
        val localEntries =
            localActiveEntries +
                localFailedEntries +
                localBookEntries +
                localRunningBookEntries +
                localFailedBookEntries
        val localKeys = localEntries.map { it.key }.toSet()
        val snapshotToken =
            downloadSnapshotToken(
                tasks = tasks,
                completedCanonicalKeys = completedCanonicalKeys,
                bookTasks = bookTasks,
                bookFiles = bookFiles,
                completedBookIds = completedBookIds,
                completedMediaRecords = completedMediaRecords,
                episodeHierarchy = episodeHierarchy,
                offlineAllowMap = loadedOfflineAllowMap,
                storage = storage,
                bookStorageBytes = bookStorageBytes,
                artworkById = artworkById,
            )
        currentCoroutineContext().ensureActive()
        var canonicalKeys: Set<String> = emptySet()
        _state.update { current ->
            val refreshed =
                current.copy(
                    isLoading = false,
                    refreshFailure = null,
                    activeTasks = activeEngineTasks,
                    failedTasks = failedEngineTasks,
                    activeContainers =
                        DownloadHierarchyBuilder.build(
                            localActiveEntries + localRunningBookEntries
                        ),
                    failedContainers =
                        DownloadHierarchyBuilder.build(localFailedEntries + localFailedBookEntries),
                    bookStorageBytes = bookStorageBytes,
                    storage = storage,
                )
            val selectionRefresh =
                DownloadSelectionRules.reconcileAfterRefresh(
                    state = refreshed,
                    validKeys = localKeys,
                    currentEntries = localEntries,
                )
            refreshed.applySelectionRefresh(selectionRefresh).also { published ->
                canonicalKeys = published.canonicalDeleteTraceKeys()
            }
        }
        traceRefresh.safePublish(canonicalKeys)
        lastAppliedCanonicalEpoch =
            maxOf(lastAppliedCanonicalEpoch, canonicalSnapshot.samplingEpochMs)
        localSnapshotToken = snapshotToken
        return LocalDownloadSnapshot(
            sequence = ++nextLocalSnapshotSequence,
            token = snapshotToken,
            activeEngineTasks = activeEngineTasks,
            canonicalActiveTasks = canonicalSnapshot.tasks,
            failedEngineTasks = failedEngineTasks,
            completedMediaRecords = completedMediaRecords,
            episodeHierarchy = episodeHierarchy,
            bookFiles = bookFiles,
            completedBookIds = completedBookIds,
            bookTasks = bookTasks,
            runningBookTasks = runningBookTasks,
            failedBookTasks = failedBookTasks,
            offlineAllowMap = loadedOfflineAllowMap,
            storage = storage,
            bookStorageBytes = bookStorageBytes,
            artworkById = artworkById,
            traceRefresh = traceRefresh,
        )
    }

    private fun enqueueRemoteRefresh(snapshot: LocalDownloadSnapshot) {
        val session = sessionJob ?: return
        var jobToStart: Job? = null
        synchronized(remoteRefreshLock) {
            if (sessionJob !== session || !session.isActive) return
            if (remoteRefreshJob != null) {
                val pending = pendingRemoteSnapshot
                val latestSequence =
                    maxOf(
                        pending?.sequence ?: Long.MIN_VALUE,
                        remoteSnapshotSequence ?: Long.MIN_VALUE,
                    )
                if (snapshot.sequence > latestSequence) {
                    pendingRemoteSnapshot = snapshot
                }
                return
            }
            val scope = CoroutineScope(actionScope().coroutineContext + session)
            val job =
                scope.launch(start = CoroutineStart.LAZY) {
                    runRemoteRefreshLoop(session, snapshot)
                }
            remoteRefreshJob = job
            remoteSnapshotSequence = snapshot.sequence
            job.invokeOnCompletion {
                synchronized(remoteRefreshLock) {
                    if (remoteRefreshJob === job) {
                        remoteRefreshJob = null
                        remoteSnapshotSequence = null
                    }
                }
            }
            jobToStart = job
        }
        jobToStart?.start()
    }

    private suspend fun runRemoteRefreshLoop(session: Job, initial: LocalDownloadSnapshot) {
        val runningJob = currentCoroutineContext()[Job]
        var snapshot: LocalDownloadSnapshot? = initial
        while (snapshot != null) {
            try {
                refreshRemote(snapshot)
            } catch (cancellation: CancellationException) {
                snapshot.traceRefresh.safeFail(DownloadDeleteTraceError.CANCELLED)
                throw cancellation
            } catch (error: Exception) {
                snapshot.traceRefresh.safeFail(DownloadDeleteTraceError.UNKNOWN)
                Timber.e(error, "下载页远程元数据刷新失败")
                _state.update { it.copy(isLoading = false) }
            }
            snapshot =
                synchronized(remoteRefreshLock) {
                    if (sessionJob !== session || !session.isActive) {
                        pendingRemoteSnapshot = null
                        remoteSnapshotSequence = null
                        null
                    } else {
                        pendingRemoteSnapshot.also {
                            pendingRemoteSnapshot = null
                            remoteSnapshotSequence = it?.sequence
                            if (it == null && remoteRefreshJob === runningJob) {
                                remoteRefreshJob = null
                            }
                        }
                    }
                }
        }
    }

    private suspend fun refreshRemote(snapshot: LocalDownloadSnapshot) {
        if (localSnapshotToken != snapshot.token) return

        // ——— W63 阶段 2：服务器元数据异步补齐（已完成条目 / 曲库 / 书籍名与封面 / 远程兜底图） ———
        val completed = runCatchingCancellable {
            loadCompleted(snapshot.episodeHierarchy)
        }
            .getOrElse { emptyList() }
        val musicById = loadMusicLibrary()
        val bookMetadata =
            resolveBookMetadata(
                snapshot.completedBookIds + snapshot.runningBookTasks.map { it.itemId }
            )

        val activeEntries =
            snapshot.canonicalActiveTasks.mapBounded(REMOTE_PREFETCH_CONCURRENCY) { task ->
                task.toHierarchyEntry(
                    episodeHierarchy = snapshot.episodeHierarchy,
                    musicById = musicById,
                    offlineAllowMap = snapshot.offlineAllowMap,
                    artworkById = snapshot.artworkById,
                    // W66：阶段 2 不再拉远程兜底图；缺图走阶段 3 本地补齐。
                    allowRemoteImages = false,
                )
            }
        val failedEntries =
            snapshot.failedEngineTasks.mapBounded(REMOTE_PREFETCH_CONCURRENCY) { task ->
                task.toHierarchyEntry(
                    episodeHierarchy = snapshot.episodeHierarchy,
                    musicById = musicById,
                    offlineAllowMap = snapshot.offlineAllowMap,
                    artworkById = snapshot.artworkById,
                    allowRemoteImages = false,
                )
            }
        val completedEntries =
            completed
                .mapBounded(REMOTE_PREFETCH_CONCURRENCY) { download ->
                    download.toHierarchyEntry(
                        musicById = musicById,
                        bookMetadata = bookMetadata,
                        bookFiles = snapshot.bookFiles,
                        completedMediaRecords = snapshot.completedMediaRecords,
                        offlineAllowMap = snapshot.offlineAllowMap,
                        artworkById = snapshot.artworkById,
                        allowRemoteImages = false,
                    )
                }
                .filterNotNull()
        val bookEntries =
            snapshot.bookFiles
                .filter { file -> snapshot.completedBookIds.contains(file.itemId) }
                .map { file ->
                    file.toBookEntry(
                        serverMetadata = bookMetadata[file.itemId],
                        owner =
                            BookDownloadProjectionRules.ownerFor(snapshot.bookTasks, file.itemId),
                        offlineAllowMap = snapshot.offlineAllowMap,
                        artwork = snapshot.artworkById[file.itemId],
                    )
                }
        val runningBookEntries =
            snapshot.runningBookTasks.map { task ->
                task.toActiveBookEntry(
                    serverName = bookMetadata[task.itemId]?.name,
                    offlineAllowMap = snapshot.offlineAllowMap,
                    artwork = snapshot.artworkById[task.itemId],
                    runtimeTicks = bookMetadata[task.itemId]?.runtimeTicks ?: 0L,
                    bookContainer = bookMetadata[task.itemId]?.container,
                    bookSection = bookMetadata[task.itemId]?.section,
                )
            }
        val failedBookEntries =
            snapshot.failedBookTasks.map { task ->
                task.toActiveBookEntry(
                    serverName = bookMetadata[task.itemId]?.name,
                    offlineAllowMap = snapshot.offlineAllowMap,
                    artwork = snapshot.artworkById[task.itemId],
                    runtimeTicks = bookMetadata[task.itemId]?.runtimeTicks ?: 0L,
                    bookContainer = bookMetadata[task.itemId]?.container,
                    bookSection = bookMetadata[task.itemId]?.section,
                )
            }
        val remoteEntries =
            activeEntries +
                failedEntries +
                completedEntries +
                bookEntries +
                runningBookEntries +
                failedBookEntries
        val validKeys = remoteEntries.map { it.key }.toSet()
        remoteMappingCompleteObserverForTest?.invoke()

        val published = localRefreshMutex.withLock {
            if (sessionJob?.isActive != true || localSnapshotToken != snapshot.token) {
                false
            } else {
                _state.update { current ->
                    val refreshed =
                        current.copy(
                            isLoading = false,
                            activeTasks = snapshot.activeEngineTasks,
                            failedTasks = snapshot.failedEngineTasks,
                            completed = completed,
                            activeContainers =
                                DownloadHierarchyBuilder.build(activeEntries + runningBookEntries),
                            completedContainers =
                                DownloadHierarchyBuilder.build(completedEntries + bookEntries),
                            failedContainers =
                                DownloadHierarchyBuilder.build(failedEntries + failedBookEntries),
                            bookStorageBytes = snapshot.bookStorageBytes,
                            storage = snapshot.storage,
                        )
                    val selectionRefresh =
                        DownloadSelectionRules.reconcileAfterRefresh(
                            state = refreshed,
                            validKeys = validKeys,
                            currentEntries = remoteEntries,
                        )
                    refreshed.applySelectionRefresh(selectionRefresh)
                }
                true
            }
        }
        if (!published) return

        snapshot.traceRefresh.safePublish(validKeys)
        remotePublishObserverForTest?.invoke()

        // ——— W66 阶段 3：缺图 / 过期图后台补齐（并发上限 4；完成后自动刷新一次，无需重进页面） ———
        scheduleArtworkBackfill(
            tasks = snapshot.activeEngineTasks + snapshot.failedEngineTasks,
            completed = completed,
            episodeHierarchy = snapshot.episodeHierarchy,
            musicById = musicById,
            bookIds = snapshot.completedBookIds,
        )
    }

    private fun downloadSnapshotToken(
        tasks: List<DownloadTask>,
        completedCanonicalKeys: Set<String>,
        completedMediaRecords: List<DownloadMediaRecord>,
        bookTasks: List<BookDownloadTask>,
        bookFiles: List<LocalBookFile>,
        completedBookIds: Set<UUID>,
        episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>,
        offlineAllowMap: Map<UUID, Boolean>,
        storage: DownloadStorageUsage,
        bookStorageBytes: Long,
        artworkById: Map<UUID, LocalArtworkSnapshot>,
    ): String {
        val taskRows =
            tasks
                .map { task ->
                    stableFingerprint(
                        task.downloadIdentity().canonicalKey,
                        task.itemId,
                        task.sourceId,
                        task.name,
                        task.path,
                        task.downloadId,
                        task.status,
                        task.failureReason,
                        task.failureDetail,
                        task.downloadedBytes,
                        task.totalBytes,
                        task.progress,
                        task.updatedAt,
                        task.mediaKind,
                        task.seriesId,
                        task.seasonId,
                        task.seriesName,
                        task.seasonName,
                        task.episodeIndex,
                        task.seasonIndex,
                        task.albumName,
                        task.artist,
                        task.speedBytesPerSecond,
                        task.etaSeconds,
                        task.retryCount,
                        task.nextRetryAt,
                        task.taskGeneration,
                        task.serverId,
                        task.userId,
                        task.intentPhase,
                    )
                }
                .sorted()
        val completedMediaRows =
            completedMediaRecords
                .map { record ->
                    stableFingerprint(
                        record.itemId,
                        record.kind,
                        record.albumName,
                        record.artist,
                        record.trackIndex,
                        record.serverId,
                        record.userId,
                        record.sourceId,
                        record.displayName,
                    )
                }
                .sorted()
        val bookTaskRows =
            bookTasks
                .map { task ->
                    stableFingerprint(
                        task.canonicalKey,
                        task.itemId,
                        task.title,
                        task.downloadedBytes,
                        task.totalBytes,
                        task.progress,
                        task.status,
                        task.error,
                        task.failureReason,
                        task.taskGeneration,
                        task.serverId,
                        task.userId,
                        task.targetPath,
                        task.resumeValidator,
                        task.createdAtEpochMillis,
                        task.updatedAtEpochMillis,
                    )
                }
                .sorted()
        val bookFileRows =
            bookFiles
                .map { file ->
                    stableFingerprint(
                        file.itemId,
                        file.sizeBytes,
                        file.title,
                    )
                }
                .sorted()
        val episodeHierarchyRows =
            episodeHierarchy.values
                .map { episode ->
                    stableFingerprint(
                        episode.episodeId,
                        episode.seasonId,
                        episode.seriesId,
                        episode.episodeName,
                        episode.episodeIndex,
                        episode.runtimeTicks,
                        episode.seriesName,
                        episode.seasonName,
                        episode.seasonIndex,
                        episode.seriesOverview,
                        episode.seasonOverview,
                    )
                }
                .sorted()
        val offlineAllowRows =
            offlineAllowMap
                .map { (itemId, allowOffline) -> stableFingerprint(itemId, allowOffline) }
                .sorted()
        val artworkRows =
            artworkById
                .map { (itemId, artwork) ->
                    stableFingerprint(
                        itemId,
                        artwork.localImage?.uri,
                        artwork.localImage?.sizeBytes,
                        artwork.localImage?.lastModifiedMillis,
                        artwork.generatedCover?.uri,
                        artwork.generatedCover?.sizeBytes,
                        artwork.generatedCover?.lastModifiedMillis,
                    )
                }
                .sorted()
        return stableFingerprint(
            "tasks",
            stableFingerprint(*taskRows.toTypedArray()),
            "completedCanonicalKeys",
            stableFingerprint(*completedCanonicalKeys.sorted().toTypedArray()),
            "completedMediaRecords",
            stableFingerprint(*completedMediaRows.toTypedArray()),
            "bookTasks",
            stableFingerprint(*bookTaskRows.toTypedArray()),
            "completedBookIds",
            stableFingerprint(*completedBookIds.map(UUID::toString).sorted().toTypedArray()),
            "bookFiles",
            stableFingerprint(*bookFileRows.toTypedArray()),
            "episodeHierarchy",
            stableFingerprint(*episodeHierarchyRows.toTypedArray()),
            "offlineAllowMap",
            stableFingerprint(*offlineAllowRows.toTypedArray()),
            "storage",
            stableFingerprint(storage.usedBytes, storage.availableBytes, storage.totalBytes),
            "bookStorageBytes",
            stableFingerprint(bookStorageBytes),
            "artwork",
            stableFingerprint(*artworkRows.toTypedArray()),
        )
    }

    private fun stableFingerprint(vararg values: Any?): String = buildString {
        values.forEach { value ->
            if (value == null) {
                append("n;")
            } else {
                val text = value.toString()
                append('v')
                append(text.length)
                append(':')
                append(text)
                append(';')
            }
        }
    }

    private suspend fun <T> runCatchingCancellable(block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Result.failure(error)
        }

    private suspend fun loadCompleted(
        episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>
    ): List<CompletedDownload> {
        return repository.getDownloads().mapNotNull { item ->
            val localSources = item.sources.filter { it.type == FindroidSourceType.LOCAL }
            val completedSource = localSources.firstOrNull { source ->
                !source.path.endsWith(".download") &&
                    (source.downloadTaskStatus == DownloadTaskStatus.COMPLETED.name ||
                        source.downloadTaskStatus == null)
            }
            // 只有进行中 / 失败 source 的电影不放进「已完成」。
            if (localSources.isNotEmpty() && completedSource == null) return@mapNotNull null
            // W34：剧集由 getCompletedEpisodeHierarchy() 单独提供（带节目 / 季归属）；
            // 空的剧集容器（show，无 LOCAL source）跳过，避免出现重复的节目卡片。
            if (item is FindroidShow && completedSource == null) {
                return@mapNotNull null
            }
            CompletedDownload(
                item = item,
                source = completedSource,
                sizeBytes = completedSource?.let { source -> File(source.path).length() } ?: 0L,
                episode = episodeHierarchy[item.id],
            )
        }
    }

    /**
     * W34：本地剧集的节目 / 季归属（纯本地查询，离线也能组织层级）。
     *
     * W59：改用「有来源即纳入」的口径——进行中 / 暂停 / 失败任务也有归属，Show 卡与详情页 才能在下载中就被正确分组（旧口径只认完成文件，进行中剧集会被当成电影平条）。
     */
    private suspend fun loadEpisodeHierarchy(): Map<UUID, DownloadedEpisodeHierarchy> =
        runCatchingCancellable {
            repository.getEpisodeHierarchyWithSources().associateBy { it.episodeId }
        }
        .getOrElse { emptyMap() }

    /** W34：主库曲目快照（专辑 / 艺人 / 封面）。 */
    private suspend fun loadMusicLibrary(): Map<UUID, MusicTrackMetadata> = runCatchingCancellable {
        repository.getMusicTrackMetadata()
    }
        .getOrElse { emptyMap() }

    private suspend fun loadBookFiles(): List<LocalBookFile> = runCatchingCancellable {
        readerRepository.listLocalFiles()
    }
        .onFailure { Timber.w(it, "下载页书籍离线列表读取失败") }
        .getOrElse { emptyList() }

    /** W36：离线开关状态（视频 / 音乐在 sources 表，书籍在偏好里）；失败按「全部允许」。 */
    private suspend fun loadOfflineAllowMap(): Map<UUID, Boolean> = runCatchingCancellable {
        offlineMediaRepository.listEntries().associate { it.itemId to it.allowOffline }
    }
        .onFailure { Timber.w(it, "读取离线开关状态失败") }
        .getOrElse { emptyMap() }

    /** 一次性冻结 artwork 的可见 URI 与文件 revision，供 local / remote 两个阶段共用。 */
    private fun loadArtworkSnapshot(
        ids: Set<UUID>,
        generatedCoverIds: Set<UUID>,
    ): Map<UUID, LocalArtworkSnapshot> = ids.associateWith { itemId ->
        LocalArtworkSnapshot(
            localImage = imageCacheStore.cachedImageFile(itemId).toArtworkRevision(),
            generatedCover =
                if (itemId in generatedCoverIds) {
                    bookCoverProvider.cached(itemId)?.let(::File).toArtworkRevision()
                } else {
                    null
                },
        )
    }

    private fun File?.toArtworkRevision(): ArtworkRevision? {
        if (this == null || !isFile || length() <= 0L) return null
        return ArtworkRevision(
            uri = absoluteFile.normalize().path,
            sizeBytes = length(),
            lastModifiedMillis = lastModified(),
        )
    }

    /** 书籍元数据（名字 / 封面）：会话级缓存，离线拿不到时给占位名。 */
    private suspend fun resolveBookMetadata(bookIds: Set<UUID>): Map<UUID, BookMetadata> {
        if (bookIds.isEmpty()) return emptyMap()
        for (id in bookIds) {
            if (cachedBookMetadata.containsKey(id)) continue
            val item = runCatchingCancellable { repository.getItem(id) }.getOrNull()
            val name = item?.name?.takeIf { it.isNotBlank() }
            val imageUrl = runCatchingCancellable { repository.getPrimaryImageUrl(id) }.getOrNull()
            // 有声书识别只用已取回的条目字段（类型 / 原始路径扩展名），不额外发请求；识别不了就不带时长。
            val mediaKind = (item as? FindroidFolder)?.kind ?: (item as? FindroidMovie)?.kind
            val container = BookAudioRules.containerFromPath((item as? FindroidFolder)?.sourcePath)
            val runtimeTicks =
                BookAudioRules.displayRuntimeTicks(
                    runtimeTicks = item?.runtimeTicks ?: 0L,
                    mediaKind = mediaKind,
                    container = container,
                )
            // W7-T4：格式徽标（扩展名）与类型分区同源，只认服务器已取回字段。
            val formatContainer =
                DownloadBookFormatRules.containerOf((item as? FindroidFolder)?.sourcePath)
            if (name != null || imageUrl != null || runtimeTicks > 0L || formatContainer != null) {
                cachedBookMetadata[id] =
                    BookMetadata(
                        name = name,
                        imageUrl = imageUrl,
                        runtimeTicks = runtimeTicks,
                        container = formatContainer,
                        section = DownloadBookFormatRules.section(mediaKind, formatContainer),
                    )
            }
        }
        return cachedBookMetadata.filterKeys { it in bookIds }
    }

    private fun Map<UUID, LocalArtworkSnapshot>.localImageUri(itemId: UUID?): String? =
        itemId?.let {
            this[it]?.localImage?.uri
        }

    private suspend fun CanonicalActiveTask.toHierarchyEntry(
        episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>,
        musicById: Map<UUID, MusicTrackMetadata>,
        offlineAllowMap: Map<UUID, Boolean>,
        artworkById: Map<UUID, LocalArtworkSnapshot>,
        allowRemoteImages: Boolean = true,
    ): DownloadHierarchyEntry =
        task.toHierarchyEntry(
            episodeHierarchy = episodeHierarchy,
            musicById = musicById,
            offlineAllowMap = offlineAllowMap,
            artworkById = artworkById,
            allowRemoteImages = allowRemoteImages,
            canonicalTask = this,
        )

    private suspend fun DownloadTask.toHierarchyEntry(
        episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>,
        musicById: Map<UUID, MusicTrackMetadata>,
        offlineAllowMap: Map<UUID, Boolean>,
        artworkById: Map<UUID, LocalArtworkSnapshot>,
        allowRemoteImages: Boolean = true,
        canonicalTask: CanonicalActiveTask? = null,
    ): DownloadHierarchyEntry {
        val episode = episodeHierarchy[itemId]
        val resolvedSeriesId = episode?.seriesId ?: seriesId
        val resolvedSeasonId = episode?.seasonId ?: seasonId
        val song = musicById[itemId]
        val isMusic = mediaKind == DownloadMediaKind.MUSIC || song != null
        return DownloadHierarchyEntry(
            itemId = itemId,
            name = name,
            mediaKind =
                when {
                    isMusic -> DownloadMediaKind.MUSIC
                    mediaKind == DownloadMediaKind.BOOK -> DownloadMediaKind.BOOK
                    else -> DownloadMediaKind.VIDEO
                },
            status = status,
            sourceId = sourceId,
            serverId = serverId,
            userId = userId,
            task = this,
            downloadId = downloadId,
            sizeBytes =
                if (status == DownloadTaskStatus.COMPLETED) {
                    canonicalTask?.downloadedBytes ?: downloadedBytes
                } else {
                    canonicalTask?.totalBytes ?: totalBytes
                },
            downloadedBytes = canonicalTask?.downloadedBytes ?: downloadedBytes,
            totalBytes = canonicalTask?.totalBytes ?: totalBytes,
            updatedAt = updatedAt,
            seriesId = resolvedSeriesId,
            seasonId = resolvedSeasonId,
            seriesName = episode?.seriesName ?: seriesName,
            seasonName = episode?.seasonName ?: seasonName,
            seriesOverview = episode?.seriesOverview,
            seasonOverview = episode?.seasonOverview,
            runtimeTicks = episode?.runtimeTicks ?: 0L,
            episodeIndex = episode?.episodeIndex ?: episodeIndex,
            seasonIndex = episode?.seasonIndex ?: seasonIndex,
            albumName = song?.albumName ?: albumName,
            artist = song?.artist ?: artist,
            trackIndex = song?.indexNumber ?: 0,
            imageUri =
                when {
                    // W66：只认本地缓存图；缺图 → 类型图标占位（后台补齐后再显示，不拉远程慢图）。
                    song != null -> artworkById[itemId]?.localImage?.uri
                    mediaKind == DownloadMediaKind.BOOK ->
                        artworkById[itemId]?.localImage?.uri
                            ?: artworkById[itemId]?.generatedCover?.uri
                    else ->
                        videoImageUri(
                            isEpisode = resolvedSeriesId != null,
                            itemId = itemId,
                            artworkById = artworkById,
                            allowRemote = allowRemoteImages,
                        )
                },
            showImageUri =
                DownloadArtworkRules.videoArtwork(
                    DownloadArtworkRules.Level.SHOW,
                    artworkById.localImageUri(resolvedSeriesId),
                    remotePrimaryImageIfAllowed(
                        localImageUri = artworkById.localImageUri(resolvedSeriesId),
                        allowRemote = allowRemoteImages,
                        itemId = resolvedSeriesId,
                    ),
                ),
            seasonImageUri =
                DownloadArtworkRules.videoArtwork(
                    DownloadArtworkRules.Level.SEASON,
                    artworkById.localImageUri(resolvedSeasonId),
                    remotePrimaryImageIfAllowed(
                        localImageUri = artworkById.localImageUri(resolvedSeasonId),
                        allowRemote = allowRemoteImages,
                        itemId = resolvedSeasonId,
                    ),
                ),
            allowOffline = offlineAllowMap[itemId] ?: true,
            canonicalActions = canonicalTask?.actionCapabilities,
        )
    }

    private suspend fun CompletedDownload.toHierarchyEntry(
        musicById: Map<UUID, MusicTrackMetadata>,
        bookMetadata: Map<UUID, BookMetadata>,
        bookFiles: List<LocalBookFile>,
        completedMediaRecords: List<DownloadMediaRecord>,
        offlineAllowMap: Map<UUID, Boolean>,
        artworkById: Map<UUID, LocalArtworkSnapshot>,
        allowRemoteImages: Boolean = true,
    ): DownloadHierarchyEntry {
        val song = musicById[item.id]
        val book = bookFiles.firstOrNull { it.itemId == item.id }
        val mediaKind =
            when {
                song != null -> DownloadMediaKind.MUSIC
                book != null -> DownloadMediaKind.BOOK
                else -> DownloadMediaKind.VIDEO
            }
        val mediaRecord = completedMediaRecords.firstOrNull { record ->
            record.itemId == item.id.toString() &&
                (source?.id == null || record.sourceId == source.id) &&
                record.kind == mediaKind
        }
        return DownloadHierarchyEntry(
            itemId = item.id,
            name = item.name,
            mediaKind = mediaKind,
            status = DownloadTaskStatus.COMPLETED,
            sourceId = source?.id,
            serverId = mediaRecord?.serverId,
            userId = mediaRecord?.userId,
            sizeBytes = sizeBytes,
            updatedAt = 0L,
            seriesId = episode?.seriesId,
            seasonId = episode?.seasonId,
            seriesName = episode?.seriesName,
            seasonName = episode?.seasonName,
            seriesOverview = episode?.seriesOverview,
            seasonOverview = episode?.seasonOverview,
            episodeIndex = episode?.episodeIndex ?: 0,
            seasonIndex = episode?.seasonIndex ?: 0,
            imageUri =
                when {
                    // W66：只认本地缓存图（音乐曲目图同样由后台补齐落盘）。
                    song != null -> artworkById[item.id]?.localImage?.uri
                    mediaKind == DownloadMediaKind.BOOK ->
                        artworkById[item.id]?.localImage?.uri
                            ?: artworkById[item.id]?.generatedCover?.uri
                    else ->
                        DownloadArtworkRules.videoArtwork(
                            if (episode != null) DownloadArtworkRules.Level.EPISODE
                            else DownloadArtworkRules.Level.MOVIE,
                            artworkById[item.id]?.localImage?.uri,
                            remotePrimaryImageIfAllowed(
                                localImageUri = artworkById[item.id]?.localImage?.uri,
                                allowRemote = allowRemoteImages,
                                itemId = item.id,
                            ),
                        )
                },
            showImageUri =
                DownloadArtworkRules.videoArtwork(
                    DownloadArtworkRules.Level.SHOW,
                    artworkById.localImageUri(episode?.seriesId),
                    remotePrimaryImageIfAllowed(
                        localImageUri = artworkById.localImageUri(episode?.seriesId),
                        allowRemote = allowRemoteImages,
                        itemId = episode?.seriesId,
                    ),
                ),
            seasonImageUri =
                DownloadArtworkRules.videoArtwork(
                    DownloadArtworkRules.Level.SEASON,
                    artworkById.localImageUri(episode?.seasonId),
                    remotePrimaryImageIfAllowed(
                        localImageUri = artworkById.localImageUri(episode?.seasonId),
                        allowRemote = allowRemoteImages,
                        itemId = episode?.seasonId,
                    ),
                ),
            runtimeTicks =
                when (item) {
                    is FindroidEpisode -> item.runtimeTicks
                    is FindroidMovie -> item.runtimeTicks
                    else -> 0L
                },
            // W7-T4：书籍格式徽标与类型分区（服务器元数据缺失时保持 null / 电子书回落）。
            bookContainer = bookMetadata[item.id]?.container,
            bookSection =
                if (mediaKind == DownloadMediaKind.BOOK) bookMetadata[item.id]?.section else null,
            albumName = song?.albumName,
            artist = song?.artist,
            trackIndex = song?.indexNumber ?: 0,
            allowOffline = offlineAllowMap[item.id] ?: true,
        )
    }

    /** W59 视频条目封面（严格同级，本地优先）： 电影 = 自身主图；剧集 = **自身缩略图（帧图）**——季 / 节目海报一律不作为回退（缺图即类型占位，防串图）。 */
    private suspend fun videoImageUri(
        isEpisode: Boolean,
        itemId: UUID,
        artworkById: Map<UUID, LocalArtworkSnapshot>,
        allowRemote: Boolean = true,
    ): String? {
        val local = artworkById[itemId]?.localImage?.uri
        return DownloadArtworkRules.videoArtwork(
            level =
                if (isEpisode) DownloadArtworkRules.Level.EPISODE
                else DownloadArtworkRules.Level.MOVIE,
            ownLocal = local,
            // W63：本地图已存在时不再打服务器接口；首帧阶段完全不请求远程。
            ownRemote = if (allowRemote && local == null) remotePrimaryImage(itemId) else null,
        )
    }

    /** W63：本地图存在或本阶段不允许远程兜底时返回 null（避免无谓的服务器往返）。 */
    private suspend fun remotePrimaryImageIfAllowed(
        localImageUri: String?,
        allowRemote: Boolean,
        itemId: UUID?,
    ): String? {
        if (!allowRemote || itemId == null) return null
        if (localImageUri != null) return null
        return remotePrimaryImage(itemId)
    }

    /** W59：服务器主图 URL（会话级缓存；只在本地图缺失时调用，避免逐条打接口）。 */
    private suspend fun remotePrimaryImage(itemId: UUID?): String? {
        if (itemId == null) return null
        remoteImageCache[itemId]?.let {
            return it
        }
        if (remoteImageCache.containsKey(itemId)) return null
        val url = runCatchingCancellable { repository.getPrimaryImageUrl(itemId) }.getOrNull()
        remoteImageCache[itemId] = url
        return url
    }

    /** 层级容器内的全部条目（含子容器）。 */
    private fun descendantEntries(
        container: DownloadHierarchyContainer
    ): List<DownloadHierarchyEntry> =
        container.children.flatMap { child ->
            when (child) {
                is DownloadHierarchyLeaf -> listOf(child.entry)
                is DownloadHierarchySubContainer -> child.children.map { it.entry }
            }
        }

    private fun DownloadManagerState.selectedEntries(): List<DownloadHierarchyEntry> =
        allContainers()
            .flatMap { container -> descendantEntries(container) }
            .filter { it.key in selection }
            .distinctBy { it.key }

    private fun DownloadManagerState.findEntry(key: String): DownloadHierarchyEntry? =
        allContainers()
            .flatMap { container -> descendantEntries(container) }
            .firstOrNull { it.key == key }

    private fun DownloadManagerState.selectedTasks(): List<DownloadTask> =
        selectedEntries().mapNotNull { it.task }

    private fun DownloadManagerState.allContainers(): List<DownloadHierarchyContainer> =
        activeContainers + completedContainers + failedContainers

    /** W63：本地书籍文件 → 层级条目（服务器名 / 封面可缺失，缺失时用侧车标题与生成封面）。 */
    private fun LocalBookFile.toBookEntry(
        serverMetadata: BookMetadata?,
        owner: BookDownloadTask?,
        offlineAllowMap: Map<UUID, Boolean>,
        artwork: LocalArtworkSnapshot?,
    ): DownloadHierarchyEntry =
        BookDownloadProjectionRules.completedEntry(
            file = this,
            serverName = serverMetadata?.name,
            owner = owner,
            imageUri = artwork?.localImage?.uri ?: artwork?.generatedCover?.uri,
            allowOffline = offlineAllowMap[itemId] ?: true,
            runtimeTicks = serverMetadata?.runtimeTicks ?: 0L,
            bookContainer = serverMetadata?.container,
            bookSection = serverMetadata?.section,
        )

    /**
     * W80（#23）：进行中 / 失败的**书籍整本下载任务** → 下载页条目（与已完成书籍同一种 BOOK 形态）。
     *
     * 完成态仍由 [LocalBookFile.toBookEntry]（列出 `files/books` 下的 `.book` 文件）负责， 避免"任务已完成但文件未落盘"的空窗。
     */
    private fun BookDownloadTask.toActiveBookEntry(
        serverName: String?,
        offlineAllowMap: Map<UUID, Boolean>,
        artwork: LocalArtworkSnapshot?,
        runtimeTicks: Long = 0L,
        bookContainer: String? = null,
        bookSection: DownloadBookSection? = null,
    ): DownloadHierarchyEntry =
        BookDownloadProjectionRules.activeEntry(
            task = this,
            serverName = serverName,
            imageUri = artwork?.generatedCover?.uri,
            allowOffline = offlineAllowMap[itemId] ?: true,
            runtimeTicks = runtimeTicks,
            bookContainer = bookContainer,
            bookSection = bookSection,
        )

    /** W63：带并发上限的 map（服务器元数据补齐阶段用，避免一次性打出几十个请求）。 */
    private suspend fun <T, R> List<T>.mapBounded(
        concurrency: Int,
        block: suspend (T) -> R,
    ): List<R> {
        if (isEmpty()) return emptyList()
        val semaphore = Semaphore(concurrency.coerceAtLeast(1))
        return coroutineScope {
            map { item -> async { semaphore.withPermit { block(item) } } }.awaitAll()
        }
    }

    // ---- W66：下载页缩略图本地缓存补齐 / 过期替换 ----

    /** 补齐候选：条目自身 + 剧集的节目 / 季海报（音乐条目直接用歌曲主图 URL）。 */
    private data class ArtworkCandidate(val itemId: UUID, val knownUrl: String?)

    /**
     * 打开下载页后对「缺图 / 元数据缺失 / URL 变化 / 超 TTL」条目后台补齐一次（每个条目本 ViewModel 会话只尝试一次）。
     *
     * 补齐在独立协程里跑（不阻塞 1.5s 轮询）；完成后若确有图被落盘 / 替换，重扫一轮让 UI 从类型占位切到本地图。
     */
    private fun scheduleArtworkBackfill(
        tasks: List<DownloadTask>,
        completed: List<CompletedDownload>,
        episodeHierarchy: Map<UUID, DownloadedEpisodeHierarchy>,
        musicById: Map<UUID, MusicTrackMetadata>,
        bookIds: Set<UUID>,
    ) {
        if (artworkBackfillJob?.isActive == true) return
        val session = sessionJob?.takeIf { it.isActive } ?: return
        val ids = linkedSetOf<UUID>()
        tasks.forEach { task ->
            ids.add(task.itemId)
            episodeHierarchy[task.itemId]?.let { episode ->
                ids.add(episode.seriesId)
                ids.add(episode.seasonId)
            }
        }
        completed.forEach { entry ->
            ids.add(entry.item.id)
            entry.episode?.let { episode ->
                ids.add(episode.seriesId)
                ids.add(episode.seasonId)
            }
        }
        val candidates =
            ids.filter { id -> id !in bookIds && id !in artworkBackfillAttempted }
                .map { id -> ArtworkCandidate(itemId = id, knownUrl = musicById[id]?.imageUri) }
        if (candidates.isEmpty()) return
        artworkBackfillAttempted.addAll(candidates.map { candidate -> candidate.itemId })
        val scope = CoroutineScope(actionScope().coroutineContext + session)
        val job =
            scope.launch(start = CoroutineStart.LAZY) {
                val changed = backfillArtwork(candidates)
                if (changed && sessionJob === session && session.isActive) {
                    refresh(showLoading = false)
                }
            }
        artworkBackfillJob = job
        job.invokeOnCompletion {
            if (artworkBackfillJob === job) {
                artworkBackfillJob = null
            }
        }
        job.start()
    }

    /** 并发上限 4 的补齐：先本地判定，需要重拉才联网（URL 未知时补一次查询），原子替换后写 `.meta`。 */
    private suspend fun backfillArtwork(candidates: List<ArtworkCandidate>): Boolean {
        val now = System.currentTimeMillis()
        val results =
            candidates.mapBounded(REMOTE_PREFETCH_CONCURRENCY) { candidate ->
                val decision =
                    imageCacheStore.decide(
                        itemId = candidate.itemId,
                        currentSourceUrl = candidate.knownUrl,
                        nowMillis = now,
                    )
                if (!ImageCacheRules.shouldRefetch(decision)) return@mapBounded false
                val url =
                    candidate.knownUrl?.takeIf { value -> value.isNotBlank() }
                        ?: remotePrimaryImage(candidate.itemId)
                if (url.isNullOrBlank()) return@mapBounded false
                runCatchingCancellable {
                    imageCacheStore.fetch(itemId = candidate.itemId, url = url)
                }
                    .getOrElse { error ->
                        Timber.w(error, "下载页缩略图补齐失败（%s）", candidate.itemId)
                        ImageCacheStore.FetchOutcome(changed = false, transientFailure = true)
                    }
                    .changed
            }
        return results.any { changed -> changed }
    }

    private data class BookMetadata(
        val name: String?,
        val imageUrl: String?,
        /** V2-DOWNLOAD-34：只有识别为有声书时才带时长；电子书为 0。 */
        val runtimeTicks: Long = 0L,
        /** W7-T4：服务器原始扩展名（小写、无点）；未知不显示格式徽标。 */
        val container: String? = null,
        /** W7-T4：书籍类型分区（电子书 / 有声书 / 漫画）。 */
        val section: DownloadBookSection = DownloadBookSection.EBOOK,
    )

    override fun onCleared() {
        super.onCleared()
        stop()
    }

    private companion object {
        /** W7-T5（需求 25）：下载页可见期间进度刷新 ≤500ms（原 1500ms）。 */
        const val POLL_INTERVAL_MS = 500L

        /** W63：服务器元数据补齐阶段的并发上限。 */
        const val REMOTE_PREFETCH_CONCURRENCY = 4
    }
}

/**
 * W9-T5（F4）：叶子条目单击的播放判定（纯函数，单测钉死）。
 *
 * 只有「已完成音乐」直接起播本地文件；视频 / 书籍 / 进行中条目返回 null，调用方维持既有详情路径。
 */
internal fun musicPlaybackRequest(entry: DownloadHierarchyEntry?): DownloadPlaybackRequest.Music? =
    entry
        ?.takeIf { candidate ->
            candidate.mediaKind == DownloadMediaKind.MUSIC &&
                candidate.status == DownloadTaskStatus.COMPLETED
        }
        ?.let { candidate -> DownloadPlaybackRequest.Music(listOf(candidate.itemId)) }
