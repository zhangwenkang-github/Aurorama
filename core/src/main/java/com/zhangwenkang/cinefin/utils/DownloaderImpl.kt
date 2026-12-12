package com.zhangwenkang.cinefin.utils

import android.app.DownloadManager
import android.content.Context
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ForegroundInfo
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.database.DownloadedEpisodeHierarchy
import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.models.DownloadDeleteBatchDto
import com.zhangwenkang.cinefin.models.DownloadDeleteReceiptDto
import com.zhangwenkang.cinefin.models.DownloadIntentDto
import com.zhangwenkang.cinefin.models.DownloadIntentStatus
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidEpisodeDto
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.FindroidMovieDto
import com.zhangwenkang.cinefin.models.FindroidSeason
import com.zhangwenkang.cinefin.models.FindroidSegment
import com.zhangwenkang.cinefin.models.FindroidShow
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceDto
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.models.FindroidSources
import com.zhangwenkang.cinefin.models.FindroidTrickplayInfo
import com.zhangwenkang.cinefin.models.UiText
import com.zhangwenkang.cinefin.models.toFindroidEpisodeDto
import com.zhangwenkang.cinefin.models.toFindroidMediaStreamDto
import com.zhangwenkang.cinefin.models.toFindroidMovieDto
import com.zhangwenkang.cinefin.models.toFindroidSeasonDto
import com.zhangwenkang.cinefin.models.toFindroidSegmentsDto
import com.zhangwenkang.cinefin.models.toFindroidShowDto
import com.zhangwenkang.cinefin.models.toFindroidSource
import com.zhangwenkang.cinefin.models.toFindroidTrickplayInfo
import com.zhangwenkang.cinefin.models.toFindroidTrickplayInfoDto
import com.zhangwenkang.cinefin.models.toFindroidUserDataDto
import com.zhangwenkang.cinefin.repository.BookDownloadDeleteResult
import com.zhangwenkang.cinefin.repository.BookDownloadStatus
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinOriginCredentials
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.OriginScopedJellyfinRepository
import com.zhangwenkang.cinefin.repository.ReaderRepository
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.work.DownloadEngineWorker
import com.zhangwenkang.cinefin.work.DownloadIntentWorker
import com.zhangwenkang.cinefin.work.ImagesDownloaderWorker
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.coroutineContext
import kotlin.math.ceil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import timber.log.Timber

private data class FrozenDownloadOrigin(
    val serverId: String?,
    val userId: String?,
)

private data class DownloadOriginAnchor(
    val itemId: UUID,
    val sourceId: String?,
    val generation: Long,
    val serverId: String,
    val userId: UUID,
)

private data class PersistedDownloadIdentity(
    val kind: DownloadMediaKind,
    val origin: FrozenDownloadOrigin,
)

private sealed interface PersistedOriginResolution {
    data object MissingLegacy : PersistedOriginResolution

    data class UniqueComplete(val identity: PersistedDownloadIdentity) : PersistedOriginResolution

    data class Ambiguous(val matchingRecordCount: Int) : PersistedOriginResolution

    data class FailClosed(val detail: String) : PersistedOriginResolution
}

private sealed interface PendingIntentResolution {
    val key: DownloadIntentResolutionKey

    data class Sidecar(
        val record: DownloadMediaRecord,
        override val key: DownloadIntentResolutionKey,
        val usesRoomFence: Boolean,
    ) : PendingIntentResolution

    data class Legacy(
        val intent: DownloadIntentDto,
        override val key: DownloadIntentResolutionKey,
    ) : PendingIntentResolution
}

private data class ResolvedSidecarIntent(
    val record: DownloadMediaRecord,
    val itemId: UUID,
    val item: FindroidItem,
    val sourceId: String,
    val origin: FrozenDownloadOrigin,
)

private data class DownloadIntentSourceFence(
    val itemId: UUID,
    val generation: Long,
)

private const val INTENT_RESOLUTION_TIMEOUT_DETAIL = "解析下载意图超时（15 秒）"
private const val INTENT_RESOLUTION_FAILURE_DETAIL = "解析下载意图失败，请重试"

internal data class DownloadTransferRequest(
    val url: String,
    val token: String?,
    val baseUrl: String?,
    val target: File,
    val existingBytes: Long,
    val validator: String?,
    val expectedTotalBytes: Long,
    val speedLimitBytesPerSecond: Long,
    val onProgress:
        suspend (
            downloadedBytes: Long,
            totalBytes: Long,
            validator: String?,
            resumed: Boolean,
        ) -> Unit,
)

internal fun interface DownloadTransfer {
    suspend fun download(request: DownloadTransferRequest): DownloadAttemptResult
}

private class HttpDownloadTransfer(private val engine: DownloadHttpEngine) : DownloadTransfer {
    override suspend fun download(request: DownloadTransferRequest): DownloadAttemptResult =
        engine.download(
            url = request.url,
            token = request.token,
            baseUrl = request.baseUrl,
            target = request.target,
            existingBytes = request.existingBytes,
            validator = request.validator,
            expectedTotalBytes = request.expectedTotalBytes,
            speedLimitBytesPerSecond = request.speedLimitBytesPerSecond,
            onProgress = request.onProgress,
        )
}

internal interface DownloadWorkGateway {
    suspend fun uniqueWorkInfos(name: String): List<WorkInfo>

    fun enqueueUnique(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest,
    )

    fun cancelUnique(name: String)

    fun enqueue(request: OneTimeWorkRequest)
}

internal interface DownloadImageFinalizationScheduler {
    suspend fun schedule(item: FindroidItem, sourceId: String, generation: Long)

    suspend fun scheduleParent(
        item: FindroidItem,
        owner: ImageDownloadParentOwner,
    )

    suspend fun cancelParent(owner: ImageDownloadParentOwner)
}

private class WorkManagerDownloadWorkGateway(private val workManager: WorkManager) :
    DownloadWorkGateway {
    override suspend fun uniqueWorkInfos(name: String): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWorkFlow(name).first()

    override fun enqueueUnique(
        name: String,
        policy: ExistingWorkPolicy,
        request: OneTimeWorkRequest,
    ) {
        workManager.enqueueUniqueWork(name, policy, request)
    }

    override fun cancelUnique(name: String) {
        workManager.cancelUniqueWork(name)
    }

    override fun enqueue(request: OneTimeWorkRequest) {
        workManager.enqueue(request)
    }
}

internal class WorkManagerImageFinalizationScheduler(private val workGateway: DownloadWorkGateway) :
    DownloadImageFinalizationScheduler {
    private val scheduled = ConcurrentHashMap.newKeySet<String>()

    override suspend fun schedule(item: FindroidItem, sourceId: String, generation: Long) {
        val finalizationKey = "$sourceId|$generation"
        if (!scheduled.add(finalizationKey)) return
        val workName = ImageDownloadWorkRules.uniqueWorkName(sourceId)
        val alreadyScheduled =
            withContext(Dispatchers.IO) {
                runCatching { workGateway.uniqueWorkInfos(workName) }
                    .getOrNull()
                    ?.any { finalizationKey in it.tags }
            }
        if (alreadyScheduled == true) return
        val request =
            OneTimeWorkRequestBuilder<ImagesDownloaderWorker>()
                .addTag(finalizationKey)
                .setInputData(
                    workDataOf(
                        ImagesDownloaderWorker.KEY_ITEM_ID to item.id.toString(),
                        ImagesDownloaderWorker.KEY_SOURCE_ID to sourceId,
                        ImagesDownloaderWorker.KEY_GENERATION to generation,
                    )
                )
                .build()
        try {
            workGateway.enqueueUnique(
                workName,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        } catch (error: Exception) {
            scheduled.remove(finalizationKey)
            throw error
        }
    }

    override suspend fun scheduleParent(
        item: FindroidItem,
        owner: ImageDownloadParentOwner,
    ) {
        val request =
            OneTimeWorkRequestBuilder<ImagesDownloaderWorker>()
                .addTag(ImageDownloadWorkRules.parentTag(owner))
                .setInputData(
                    workDataOf(
                        ImagesDownloaderWorker.KEY_ITEM_ID to item.id.toString(),
                        ImagesDownloaderWorker.KEY_PARENT_KIND to owner.kind.name,
                        ImagesDownloaderWorker.KEY_SERVER_ID to owner.serverId,
                        ImagesDownloaderWorker.KEY_USER_ID to owner.userId,
                    )
                )
                .build()
        workGateway.enqueueUnique(
            ImageDownloadWorkRules.parentWorkName(owner),
            ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    override suspend fun cancelParent(owner: ImageDownloadParentOwner) {
        workGateway.cancelUnique(ImageDownloadWorkRules.parentWorkName(owner))
    }
}

internal interface DownloadEngineForegroundGate : Downloader {
    /**
     * Samples the canonical queue once and returns foreground metadata only when this worker has
     * work that it can claim immediately.
     */
    suspend fun foregroundInfoForRunnableWork(): ForegroundInfo?

    /**
     * Runs one worker queue pass while allowing the first actual claim to promote the worker to
     * foreground before its transfer starts.
     */
    suspend fun runQueueWithForegroundActivation(
        foregroundPublishedAtStart: Boolean,
        setForeground: suspend (ForegroundInfo) -> Unit,
    ): DownloadQueueOutcome = runQueue()
}

/**
 * W50 自研下载引擎门面。
 *
 * 与旧 DownloadManager 实现的差异：
 * - 传输层：OkHttp + HTTP Range 真断点续传（暂停保留残片、恢复从残片继续、服务器忽略 Range 时安全重下）；
 * - 前台服务：由 [DownloadEngineWorker]（WorkManager 长时 worker）通过 `setForeground` 托管，规避 Android 14+
 *   后台启动前台服务限制，并复用 WorkManager 的重启 / 网络约束持久化；
 * - 队列：Room `sources` 为单一数据源，进程内并发数读偏好 `pref_download_concurrency`（1–8，默认 2）；
 * - 限速：每次任务启动时读取偏好 `pref_download_speed_limit_mbps`（0–100 MB/s，0 = 不限速），运行中的任务不打断；
 * - 失败：分类 + 指数退避自动重试（网络类无限、服务器类限次、空间 / 鉴权不自动）；
 * - 兼容：旧 DownloadManager 进行中任务（engineVersion = 0）不做无缝接管，首次启动标记「需重下」； 已完成的完整文件继续按路径识别。
 */
class DownloaderImpl
private constructor(
    private val context: Context,
    private val database: ServerDatabaseDao,
    private val jellyfinRepository: JellyfinRepository,
    private val readerRepository: ReaderRepository,
    private val appPreferences: AppPreferences,
    private val imageCacheStore: ImageCacheStore,
    private val workManager: WorkManager,
    httpClient: OkHttpClient,
    private val notifications: DownloadNotificationGateway,
    private val registerNetworkCallback: (ConnectivityManager.NetworkCallback) -> Unit,
    private val externalStorageState: (File) -> String,
    private val availableBytes: (File) -> Long,
    workGatewayOverride: DownloadWorkGateway?,
    downloadTransferOverride: DownloadTransfer?,
    imageFinalizationSchedulerOverride: DownloadImageFinalizationScheduler?,
    private val intentResolutionDispatcher: CoroutineDispatcher,
    private val intentResolutionDeadlineScheduler: DownloadIntentDeadlineScheduler,
    private val intentResolutionTimeoutMs: Long,
) : Downloader, CanonicalActiveTaskSnapshotSource, DownloadEngineForegroundGate {
    constructor(
        context: Context,
        database: ServerDatabaseDao,
        jellyfinRepository: JellyfinRepository,
        readerRepository: ReaderRepository,
        appPreferences: AppPreferences,
        imageCacheStore: ImageCacheStore,
        workManager: WorkManager,
        httpClient: OkHttpClient,
    ) : this(
        context = context,
        database = database,
        jellyfinRepository = jellyfinRepository,
        readerRepository = readerRepository,
        appPreferences = appPreferences,
        imageCacheStore = imageCacheStore,
        workManager = workManager,
        httpClient = httpClient,
        notifications = DownloadNotifications(context),
        registerNetworkCallback = { callback ->
            context
                .getSystemService(ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(callback)
        },
        externalStorageState = { file -> Environment.getExternalStorageState(file) },
        availableBytes = { directory -> StatFs(directory.path).availableBytes },
        workGatewayOverride = null,
        downloadTransferOverride = null,
        imageFinalizationSchedulerOverride = null,
        intentResolutionDispatcher = Dispatchers.IO,
        intentResolutionDeadlineScheduler = CoroutineDownloadIntentDeadlineScheduler,
        intentResolutionTimeoutMs = DEFAULT_INTENT_RESOLUTION_TIMEOUT_MS,
    )

    private data class ForegroundNotificationRequest(
        val version: Long,
        val refresh: CanonicalActiveTaskRefresh,
    )

    private val workGateway =
        workGatewayOverride ?: WorkManagerDownloadWorkGateway(workManager = workManager)
    private val downloadTransfer =
        downloadTransferOverride ?: HttpDownloadTransfer(DownloadHttpEngine(httpClient))
    private val imageFinalizationScheduler =
        imageFinalizationSchedulerOverride ?: WorkManagerImageFinalizationScheduler(workGateway)
    private val sidecar = DownloadMediaSidecar(context)
    private val intentMutations =
        DownloadIntentMutations(
            beginCancellation = database::beginDownloadIntentCancellation,
            beginDeletion = database::beginDownloadIntentDeletion,
        )
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val canonicalSnapshotOwner = CanonicalActiveTaskSnapshotOwner()
    private val canonicalRefreshEventsState =
        MutableStateFlow(CanonicalActiveTaskRefresh.empty(samplingEpochMs = 0L))
    override val canonicalRefreshEvents: StateFlow<CanonicalActiveTaskRefresh> =
        canonicalRefreshEventsState.asStateFlow()
    private var latestPublishedCanonicalRefresh =
        CanonicalActiveTaskRefresh.empty(samplingEpochMs = 0L)
    /**
     * One transaction orders epoch selection, StateFlow publication and notification scheduling.
     */
    private val foregroundNotificationStateLock = Any()
    private val foregroundNotificationRequests =
        Channel<ForegroundNotificationRequest>(Channel.CONFLATED)
    @Volatile private var lastNotificationAt = 0L
    private var lastRenderedNotificationEpoch = 0L
    private var foregroundInfoAwaitingAck = false
    private var pendingForegroundInfoEpoch = 0L
    private var foregroundNotificationDirty = false
    private var foregroundNotificationRequestVersion = 0L
    private var lastScheduledNotificationEpoch = 0L
    private var foregroundNotificationTrailingJob: Job? = null
    private var foregroundNotificationTrailingVersion = 0L
    private var foregroundNotificationTrailingRetries = 0
    @Volatile
    internal var canonicalRefreshLoadedObserverForTest:
        (suspend (CanonicalActiveTaskRefresh) -> Unit)? =
        null
    private val foregroundNotificationPublisher = scope.launch {
        publishForegroundNotificationChanges()
    }
    private val intentResolutionCoordinator =
        DownloadIntentResolutionCoordinator(
            maxConcurrency = INTENT_RESOLVE_CONCURRENCY,
            timeoutMs = intentResolutionTimeoutMs,
            deadlineScheduler = intentResolutionDeadlineScheduler,
        )
    private val intentProcessorRunning = AtomicBoolean(false)
    private val intentProcessorRequested = AtomicBoolean(false)
    private val intentProcessorJob = AtomicReference<Job?>(null)
    /** W63：批量入队的节目 / 季快照缓存（同剧 N 集只解析一次，避免逐集两次网络往返）。 */
    private val showSnapshotCache =
        ConcurrentHashMap<SnapshotCacheKey, CachedSnapshot<FindroidShow>>()
    private val seasonSnapshotCache =
        ConcurrentHashMap<SnapshotCacheKey, CachedSnapshot<FindroidSeason>>()

    /** W84：音乐接收意图批量门面；完整来源以 sidecar 为真源，Room 仅作 legacy 兼容行。 */
    private val batchInbox =
        DownloadBatchInbox(
            store =
                object : DownloadIntentStore {
                    override suspend fun existingCanonicalKeys(
                        requests: List<DownloadMusicIntentRequest>
                    ): Set<String> =
                        withContext(Dispatchers.IO) {
                            val receivedIntents =
                                database
                                    .getDownloadIntents()
                                    .filter {
                                        it.status == DownloadIntentStatus.RECEIVED.name ||
                                            it.status == DownloadIntentStatus.RESOLVING.name
                                    }
                                    .associateBy(DownloadIntentDto::itemId)
                            requests
                                .filter { request ->
                                    val intent = receivedIntents[request.itemId]
                                    val requestAnchor =
                                        downloadOriginAnchor(
                                            itemId = request.itemId,
                                            sourceId = null,
                                            generation = intent?.taskGeneration ?: 0L,
                                            serverId = request.serverId,
                                            userId = request.userId,
                                        )
                                    val intentAnchor = intent?.downloadOriginAnchor()
                                    if (requestAnchor == null) {
                                        intent != null && intentAnchor == null
                                    } else {
                                        intentAnchor != null &&
                                            intentAnchor.itemId == requestAnchor.itemId &&
                                            intentAnchor.serverId == requestAnchor.serverId &&
                                            intentAnchor.userId == requestAnchor.userId
                                    }
                                }
                                .mapTo(mutableSetOf()) { it.acceptanceKey }
                        }

                    override suspend fun saveAll(requests: List<DownloadMusicIntentRequest>) =
                        withContext(Dispatchers.IO) {
                            val now = System.currentTimeMillis()
                            val placeholders = requests.map { request ->
                                DownloadMediaRecord(
                                    itemId = request.itemId.toString(),
                                    kind = DownloadMediaKind.MUSIC,
                                    albumName = request.albumName,
                                    artist = request.artist,
                                    trackIndex = request.trackIndex,
                                    serverId = request.serverId,
                                    userId = request.userId,
                                    sourceId = null,
                                    displayName = request.name,
                                    placement = request.placement,
                                )
                            }
                            check(sidecar.putAll(placeholders)) { "下载意图 sidecar 持久化失败" }
                            try {
                                database.saveDownloadIntents(
                                    intents =
                                        requests.map { request ->
                                            DownloadIntentDto(
                                                itemId = request.itemId,
                                                name = request.name,
                                                albumName = request.albumName,
                                                artist = request.artist,
                                                trackIndex = request.trackIndex,
                                                status = DownloadIntentStatus.RECEIVED.name,
                                                createdAt = now,
                                                updatedAt = now,
                                                taskGeneration = 0L,
                                                originServerId = request.serverId,
                                                originUserId = request.userId,
                                            )
                                        },
                                    supersedableItemIds =
                                        requests.mapTo(mutableSetOf()) { it.itemId },
                                    legacyFailureDetail = LEGACY_PROVENANCE_UNAVAILABLE,
                                )
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (failure: Exception) {
                                placeholders.forEach { sidecar.remove(it.canonicalIdentity()) }
                                throw failure
                            }
                            val persisted =
                                database.getDownloadIntents().associateBy(DownloadIntentDto::itemId)
                            val unconfirmed =
                                requests
                                    .associateBy(DownloadMusicIntentRequest::itemId)
                                    .values
                                    .filter { request ->
                                        val status = persisted[request.itemId]?.status
                                        val intentAnchor =
                                            persisted[request.itemId]?.downloadOriginAnchor()
                                        val requestAnchor =
                                            downloadOriginAnchor(
                                                itemId = request.itemId,
                                                sourceId = null,
                                                generation =
                                                    persisted[request.itemId]?.taskGeneration ?: 0L,
                                                serverId = request.serverId,
                                                userId = request.userId,
                                            )
                                        !(status == DownloadIntentStatus.RECEIVED.name ||
                                            status == DownloadIntentStatus.RESOLVING.name) ||
                                            if (requestAnchor == null) {
                                                intentAnchor != null
                                            } else {
                                                intentAnchor != requestAnchor
                                            }
                                    }
                            check(unconfirmed.isEmpty()) {
                                unconfirmed.joinToString(
                                    prefix = "下载意图 Room 接管未生效：",
                                    separator = "; ",
                                ) { request ->
                                    val persistedIntent = persisted[request.itemId]
                                    "${request.itemId} status=${persistedIntent?.status} " +
                                        "generation=${persistedIntent?.taskGeneration} " +
                                        "anchor=${persistedIntent?.originServerId}/" +
                                        persistedIntent?.originUserId
                                }
                            }
                        }
                }
        )
    /** W63：队列活动集变化信号（入队 / 完成 / 失败 / 删除），侧栏角标即时刷新。 */
    private val _queueChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 8)
    override val queueChanges: SharedFlow<Unit> = _queueChanges.asSharedFlow()

    /** W63：队列活动集变化（尽力投递；无收集者时不阻塞）。 */
    private fun notifyQueueChanged() {
        _queueChanges.tryEmit(Unit)
    }

    override suspend fun refreshCanonicalActiveTaskRefresh(): CanonicalActiveTaskRefresh =
        refreshCanonicalActiveTaskRefreshInternal(scheduleNotification = true)

    private suspend fun refreshCanonicalActiveTaskRefreshInternal(
        scheduleNotification: Boolean
    ): CanonicalActiveTaskRefresh {
        val sampledRefresh = canonicalSnapshotOwner.refresh { samplingEpochMs ->
            canonicalRefreshAt(samplingEpochMs)
        }
        canonicalRefreshLoadedObserverForTest?.invoke(sampledRefresh)
        synchronized(foregroundNotificationStateLock) {
            if (
                sampledRefresh.snapshot.samplingEpochMs <=
                    latestPublishedCanonicalRefresh.snapshot.samplingEpochMs
            ) {
                return latestPublishedCanonicalRefresh
            }
            latestPublishedCanonicalRefresh = sampledRefresh
            canonicalRefreshEventsState.value = sampledRefresh
            if (scheduleNotification) {
                foregroundNotificationDirty = true
                beginForegroundNotificationRequestLocked(sampledRefresh)
            }
            return sampledRefresh
        }
    }

    override fun latestCanonicalActiveTaskRefresh(): CanonicalActiveTaskRefresh =
        synchronized(foregroundNotificationStateLock) { latestPublishedCanonicalRefresh }

    /** sourceId → 运行中的下载协程。 */
    private val activeJobs = ConcurrentHashMap<String, Job>()

    /** 活跃 worker 内的单 claim pump；每个空槽变化都重新领取，而不是等待整批任务结束。 */
    private val queuePump = DownloadQueuePump()

    /** 设置真源变化会唤醒 app-scope pump；降低上限时由 pump 自动暂停最新启动的任务。 */
    private val downloadConcurrencyListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == appPreferences.downloadConcurrency.backendName) {
                queuePump.kick()
                scope.launch { ensureEngineRunning(forceStart = true) }
            }
        }

    /** 同 source 生命周期命令串行，并以代次 claim/fence 封锁迟到副作用。 */
    private val lifecycleControl = DownloadSourceControl()

    /** 同 item 的 source 插入、删除和共享快照清理串行，避免迟到清理破坏新 source。 */
    private val itemMutationLocks = Array(64) { Mutex() }

    /** 父级快照变更与父图任务调度共享 app-scope 串行边界，消除最后子项删除竞态。 */
    private val parentImageMutationLock = Mutex()

    /**
     * W76-Q7：入队方与运行中 worker 之间的「退出交接」状态（保护 [queueKickRequested] / [engineWorkerQuiesced]）。
     *
     * 见 [runQueue] 尾部与 [kickRunningEngineWorker]：两侧都在同一把锁内做决定，消除「新任务落库在 worker
     * 判定队列为空与退出之间」导致的静默漏调度。
     */
    private val queueKickLock = Any()

    /** 入队方请求运行中的 worker 退出前再确认一次队列。 */
    private var queueKickRequested = false

    /** 运行中的 worker 已判定队列为空、正准备退出（此刻起它不会再领取新任务）。 */
    private var engineWorkerQuiesced = false

    /** sourceId → 内存运行态（速度 / ETA / 最新字节数）。 */
    private val runtime = MutableStateFlow<Map<String, TaskRuntime>>(emptyMap())

    /** 同时下载数（引擎并发上限；读「设置 → 下载 → 同时下载数」偏好）。 */
    private val maxConcurrentTasks: Int
        get() =
            DownloadTaskRules.coerceConcurrency(
                appPreferences.getValue(appPreferences.downloadConcurrency)
            )

    /**
     * 网络恢复回调（W50）：把「网络类失败 + 退避等待」的任务立即唤醒。
     *
     * 退避封顶 30 分钟，但网络恢复属于用户可感知的明确事件：进程存活时不等退避，直接清退避 + 强制调度； 进程已死时仍由 WorkManager 的 CONNECTED 延迟任务兜底。
     */
    private val networkCallback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                scope.launch { wakeNetworkBlockedTasks() }
            }
        }

    init {
        runCatching {
            appPreferences.sharedPreferences.registerOnSharedPreferenceChangeListener(
                downloadConcurrencyListener
            )
        }
            .onFailure { Timber.w(it, "注册下载并发设置监听失败") }
        runCatching { registerNetworkCallback(networkCallback) }
            .onFailure { Timber.w(it, "注册下载网络回调失败") }
    }

    // ---------------------------------------------------------------------------------------------
    // 入队 / 调度
    // ---------------------------------------------------------------------------------------------

    override suspend fun downloadItem(
        item: FindroidItem,
        sourceId: String,
        storageIndex: Int,
    ): Pair<Long, UiText?> =
        downloadItem(
            item = item,
            sourceId = sourceId,
            storageIndex = storageIndex,
            albumName = null,
            artist = null,
            trackIndex = 0,
            placement = DownloadPlacement.LEGACY,
        )

    override suspend fun downloadItem(
        item: FindroidItem,
        sourceId: String,
        storageIndex: Int,
        placement: DownloadPlacement,
    ): Pair<Long, UiText?> =
        downloadItem(
            item = item,
            sourceId = sourceId,
            storageIndex = storageIndex,
            albumName = null,
            artist = null,
            trackIndex = 0,
            placement = placement,
        )

    override suspend fun downloadItem(
        item: FindroidItem,
        sourceId: String,
        storageIndex: Int,
        albumName: String?,
        artist: String?,
        trackIndex: Int,
    ): Pair<Long, UiText?> =
        downloadItem(
            item = item,
            sourceId = sourceId,
            storageIndex = storageIndex,
            albumName = albumName,
            artist = artist,
            trackIndex = trackIndex,
            placement = DownloadPlacement.LEGACY,
        )

    override suspend fun downloadItem(
        item: FindroidItem,
        sourceId: String,
        storageIndex: Int,
        albumName: String?,
        artist: String?,
        trackIndex: Int,
        placement: DownloadPlacement,
    ): Pair<Long, UiText?> =
        enqueueItem(
            item = item,
            sourceId = sourceId,
            storageIndex = storageIndex,
            albumName = albumName,
            artist = artist,
            trackIndex = trackIndex,
            origin = freezeDownloadOrigin(),
            placement = placement,
        )

    /** 在任何 suspend / IO 调度前冻结来源，避免入队途中切号污染下载 provenance。 */
    private fun freezeDownloadOrigin() =
        FrozenDownloadOrigin(
            serverId = appPreferences.getValue(appPreferences.currentServer),
            userId = runCatching { jellyfinRepository.getUserId().toString() }.getOrNull(),
        )

    private fun FrozenDownloadOrigin.toJellyfinOriginOrNull(): JellyfinOrigin? {
        val server = serverId?.takeIf(String::isNotBlank) ?: return null
        val user = userId?.toUuidOrNull() ?: return null
        return JellyfinOrigin(serverId = server, userId = user)
    }

    private fun originScopedRepository(): OriginScopedJellyfinRepository =
        jellyfinRepository as? OriginScopedJellyfinRepository
            ?: error("JellyfinRepository 未提供 origin-scoped 下载恢复能力")

    private fun downloadOriginForSource(source: FindroidSourceDto): FrozenDownloadOrigin? {
        if (source.downloadOriginAnchor() == null) return null
        return when (val resolution = persistedOriginForSource(source)) {
            PersistedOriginResolution.MissingLegacy -> null
            is PersistedOriginResolution.UniqueComplete -> resolution.identity.origin
            is PersistedOriginResolution.Ambiguous ->
                error(
                    "下载 sidecar 来源身份歧义：${source.itemId}/${source.id}/" +
                        resolution.matchingRecordCount
                )
            is PersistedOriginResolution.FailClosed ->
                throw DownloadHttpException(
                    DownloadFailureReason.SERVER_ERROR,
                    "下载任务不可证明来源身份：${source.id}/${resolution.detail}",
                )
        }
    }

    private fun frozenOriginForSource(
        item: FindroidItem,
        persistedOrigin: PersistedOriginResolution,
    ): FrozenDownloadOrigin? {
        val expectedKind =
            if ((item as? FindroidMovie)?.kind.equals("AUDIO", ignoreCase = true)) {
                DownloadMediaKind.MUSIC
            } else {
                DownloadMediaKind.VIDEO
            }
        return when (persistedOrigin) {
            PersistedOriginResolution.MissingLegacy -> null
            is PersistedOriginResolution.UniqueComplete ->
                persistedOrigin.identity.origin.takeIf {
                    persistedOrigin.identity.kind == expectedKind
                } ?: error("下载 sidecar 媒体类型不匹配：${item.id}")
            is PersistedOriginResolution.Ambiguous ->
                error("下载 sidecar 来源身份歧义：${item.id}/" + persistedOrigin.matchingRecordCount)
            is PersistedOriginResolution.FailClosed ->
                error("下载 sidecar 不可证明来源身份：${persistedOrigin.detail}")
        }
    }

    private suspend fun enqueueItem(
        item: FindroidItem,
        sourceId: String,
        storageIndex: Int,
        albumName: String?,
        artist: String?,
        trackIndex: Int,
        origin: FrozenDownloadOrigin,
        placement: DownloadPlacement,
        intentFence: DownloadIntentSourceFence? = null,
    ): Pair<Long, UiText?> =
        withContext(Dispatchers.IO) {
            val handle = downloadTaskHandle(sourceId)
            val storageLocation = context.getExternalFilesDirs(null).getOrNull(storageIndex)
            if (
                storageLocation == null ||
                    externalStorageState(storageLocation) != Environment.MEDIA_MOUNTED
            ) {
                return@withContext Pair(
                    -1L,
                    UiText.StringResource(CoreR.string.storage_unavailable),
                )
            }

            lifecycleControl.withSourceOperation(sourceId) {
                val existing = database.getSource(sourceId)
                val requestedOrigin = origin.toJellyfinOriginOrNull()
                val existingStatus = existing?.taskStatus.toTaskStatus()
                if (
                    existingStatus == DownloadTaskStatus.PENDING ||
                        existingStatus == DownloadTaskStatus.RUNNING ||
                        existingStatus == DownloadTaskStatus.PAUSED
                ) {
                    val existingAnchor = existing?.downloadOriginAnchor()
                    check(
                        requestedOrigin != null &&
                            existingAnchor != null &&
                            existingAnchor.serverId == requestedOrigin.serverId &&
                            existingAnchor.userId == requestedOrigin.userId
                    ) {
                        "sourceId 已被其他 namespace 占用或原来源锚不完整：$sourceId"
                    }
                    if (intentFence != null) {
                        val finalized =
                            itemMutationLock(item.id).withLock {
                                confirmAndPublishIntentSource(
                                    intentFence,
                                    sourceAlreadyPresent = true,
                                )
                            }
                        if (!finalized) return@withSourceOperation Pair(-1L, null)
                    }
                    // 幂等：同一来源已在队列 / 下载中 / 暂停，不重置进度。
                    notifyQueueChanged()
                    ensureEngineRunning(forceStart = true)
                    return@withSourceOperation Pair(existing?.downloadId ?: handle, null)
                }
                // W7-F1：已完成记录的 path 就是完成提交时 rename 后的最终文件；文件仍在 = 已下载，
                // 不再重下（否则会走到 rename 撞已存在文件 → FILE_ERROR）。文件已被手动删除则落到
                // 下方重新入队，正确表达「记录还在但文件没了」。无需 ensureEngineRunning：没有待调度工作。
                if (
                    existingStatus == DownloadTaskStatus.COMPLETED &&
                        existing != null &&
                        File(existing.path).isFile
                ) {
                    if (intentFence != null) {
                        val finalized =
                            itemMutationLock(item.id).withLock {
                                confirmAndPublishIntentSource(
                                    intentFence,
                                    sourceAlreadyPresent = true,
                                )
                            }
                        if (!finalized) return@withSourceOperation Pair(-1L, null)
                    }
                    notifyQueueChanged()
                    return@withSourceOperation Pair(existing.downloadId ?: handle, null)
                }

                val taskGeneration =
                    lifecycleControl.nextEnqueueGeneration(
                        sourceId,
                        existing?.taskGeneration ?: 0L,
                    )
                val partialPath =
                    DownloadCompletionCommitRules.downloadTargetFiles(
                            directory = File(storageLocation, "downloads"),
                            itemId = item.id.toString(),
                            sourceId = sourceId,
                            generation = taskGeneration,
                        )
                        .first
                        .path
                val partial = File(partialPath)
                val existingBytes = if (partial.isFile) partial.length() else 0L
                val sourceMetadata =
                    (item as? FindroidSources)?.sources?.firstOrNull { source ->
                        source.id == sourceId
                    }

                val committed =
                    itemMutationLock(item.id).withLock {
                        if (
                            intentFence != null &&
                                database.confirmDownloadIntentResolutionIfCurrent(
                                    itemId = intentFence.itemId,
                                    taskGeneration = intentFence.generation,
                                    updatedAt = System.currentTimeMillis(),
                                ) <= 0
                        ) {
                            return@withLock false
                        }
                        // W51b 竞态修复：条目快照必须先于队列行落库。
                        //
                        // 批量入队（整剧 / 全季）时引擎往往已在运行：若先插入 PENDING 队列行，再写快照（剧集要拉
                        // show / season，两次网络往返），引擎会在快照落库前抢到该行 → findItem 读不到条目 →
                        // FILE_ERROR「任务对应的媒体条目缺失」。真机批量入队 12 集时 11 集命中该竞态。
                        runCatching {
                            persistItemSnapshot(
                                item = item,
                                origin = origin,
                                completionOrigin = null,
                            )
                        }
                            .onFailure { Timber.w(it, "写入下载条目快照失败 ${item.id}") }

                        val mediaKind =
                            if ((item as? FindroidMovie)?.kind.equals("AUDIO", ignoreCase = true)) {
                                DownloadMediaKind.MUSIC
                            } else {
                                DownloadMediaKind.VIDEO
                            }
                        val sidecarRecord =
                            DownloadMediaRecord(
                                itemId = item.id.toString(),
                                kind = mediaKind,
                                albumName = albumName,
                                artist = artist,
                                trackIndex = trackIndex,
                                serverId = origin.serverId,
                                userId = origin.userId,
                                sourceId = sourceId,
                                displayName = item.name,
                                placement = placement,
                            )
                        check(sidecar.put(sidecarRecord)) {
                            "下载 sidecar 持久化失败：${item.id}/$sourceId"
                        }
                        check(
                            sidecar.allRecords().requireComplete().any {
                                it.itemId == item.id.toString() &&
                                    it.sourceId == sourceId &&
                                    it.serverId == origin.serverId &&
                                    it.userId == origin.userId &&
                                    it.placement == placement
                            }
                        ) {
                            "下载 sidecar 写入后不可验证：${item.id}/$sourceId"
                        }

                        val sourceDto =
                            FindroidSourceDto(
                                id = sourceId,
                                itemId = item.id,
                                name = item.name,
                                type = FindroidSourceType.LOCAL,
                                path = partialPath,
                                downloadId = handle,
                                taskStatus = DownloadTaskStatus.PENDING.name,
                                failureReason = null,
                                updatedAt = System.currentTimeMillis(),
                                downloadedBytes = existingBytes,
                                retryCount = 0,
                                nextRetryAt = 0L,
                                engineVersion = ENGINE_VERSION,
                                allowOffline = existing?.allowOffline ?: true,
                                bitrate = sourceMetadata?.bitrate,
                                container = sourceMetadata?.container,
                                taskGeneration = taskGeneration,
                                originServerId = requestedOrigin?.serverId,
                                originUserId = requestedOrigin?.userId?.toString(),
                            )
                        try {
                            database.insertSource(sourceDto)
                        } catch (failure: Exception) {
                            if (
                                !sidecar.replaceResolvedWithPending(
                                    pending = sidecarRecord.copy(sourceId = null),
                                    failedSourceId = sourceId,
                                )
                            ) {
                                failure.addSuppressed(
                                    IllegalStateException(
                                        "Room insertSource 失败后无法补偿下载 pending：" +
                                            "${item.id}/$sourceId"
                                    )
                                )
                            }
                            throw failure
                        }
                        if (
                            intentFence != null &&
                                database.markDownloadIntentSourceCreatedIfCurrent(
                                    itemId = intentFence.itemId,
                                    taskGeneration = intentFence.generation,
                                    updatedAt = System.currentTimeMillis(),
                                ) <= 0
                        ) {
                            error("下载 source 已创建但 intent generation 终态提交失败：${item.id}")
                        }
                        startImagesDownloader(item, sourceId, sourceDto.taskGeneration)
                        true
                    }
                if (!committed) return@withSourceOperation Pair(-1L, null)
                // W9-T1（W7-F7）：行已落库，必须把该代次回写内存；否则同进程「删除 → 再入队」后 claim 会拿
                // forget 保留的旧代次与 DB 新代次比对而永久拒绝。
                lifecycleControl.adoptGeneration(sourceId, taskGeneration)
                notifyQueueChanged()
                ensureEngineRunning(forceStart = true)
                Pair(handle, null)
            }
        }

    private suspend fun confirmAndPublishIntentSource(
        fence: DownloadIntentSourceFence,
        sourceAlreadyPresent: Boolean,
    ): Boolean {
        if (
            database.confirmDownloadIntentResolutionIfCurrent(
                itemId = fence.itemId,
                taskGeneration = fence.generation,
                updatedAt = System.currentTimeMillis(),
            ) <= 0
        ) {
            return false
        }
        if (sourceAlreadyPresent) {
            return database.markDownloadIntentSourceCreatedIfCurrent(
                itemId = fence.itemId,
                taskGeneration = fence.generation,
                updatedAt = System.currentTimeMillis(),
            ) > 0
        }
        return true
    }

    /**
     * W63：批量入队。同剧的节目 / 季快照在批内只解析一次（[persistItemSnapshot] 的缓存）， 逐条入队逻辑沿用 [downloadItem]（幂等命中活动任务 /
     * 已下载时不重复入队）。
     */
    override suspend fun enqueueItems(
        items: List<FindroidItem>,
        storageIndex: Int,
    ): DownloadBatchResult =
        enqueueItems(
            items = items,
            storageIndex = storageIndex,
            placement = DownloadPlacement.LEGACY,
        )

    override suspend fun enqueueItems(
        items: List<FindroidItem>,
        storageIndex: Int,
        placement: DownloadPlacement,
    ): DownloadBatchResult {
        val origin = freezeDownloadOrigin()
        return withContext(Dispatchers.IO) {
            val added = mutableListOf<UUID>()
            var lastError: UiText? = null
            for (item in items) {
                coroutineContext.ensureActive()
                val sourceId = item.sources.firstOrNull()?.id ?: continue
                val result = runCatching {
                    enqueueItem(
                        item = item,
                        sourceId = sourceId,
                        storageIndex = storageIndex,
                        albumName = null,
                        artist = null,
                        trackIndex = 0,
                        origin = origin,
                        placement = placement,
                    )
                }
                    .onFailure { Timber.w(it, "批量入队失败 ${item.id}") }
                    .getOrNull()
                if (result == null || result.first == -1L) {
                    lastError = result?.second ?: lastError
                    continue
                }
                added += item.id
            }
            DownloadBatchResult(addedIds = added.distinct(), lastError = lastError)
        }
    }

    override suspend fun receiveMusicBatch(
        requests: List<DownloadMusicIntentRequest>
    ): DownloadBatchReceipt {
        return withContext(Dispatchers.IO) {
            val startedAt = System.nanoTime()
            val scopedRequests = requests.map { request ->
                val serverId = request.serverId?.takeIf(String::isNotBlank)
                val userId = request.userId?.takeIf(String::isNotBlank)
                if (serverId != null && userId != null) {
                    request.copy(sourceId = null)
                } else if (serverId == null && userId == null) {
                    request.copy(sourceId = null)
                } else {
                    // 只有一段不能证明 namespace；不从 current origin 补齐另一半。
                    request.copy(serverId = null, userId = null, sourceId = null)
                }
            }
            val receipt = batchInbox.accept(scopedRequests)
            Timber.i(
                "下载批次已受理：requested=%d accepted=%d duplicate=%d durationMs=%d",
                scopedRequests.size,
                receipt.acceptedRequests.size,
                receipt.alreadyAcceptedCount,
                (System.nanoTime() - startedAt) / 1_000_000L,
            )
            val sidecarNeedsProcessing =
                when (val snapshot = sidecar.allRecords()) {
                    DownloadMediaReadResult.Missing -> false
                    is DownloadMediaReadResult.Complete ->
                        snapshot.records.any {
                            it.kind == DownloadMediaKind.MUSIC && it.sourceId.isNullOrBlank()
                        }
                    is DownloadMediaReadResult.Unreadable -> true
                    is DownloadMediaReadResult.Corrupt -> true
                }
            if (receipt.acceptedRequests.isNotEmpty() || sidecarNeedsProcessing) {
                notifyQueueChanged()
                launchReceivedIntentProcessor()
            }
            receipt
        }
    }

    /**
     * 后台解析已受理意图。
     *
     * 唯一持久工作链是无前台的 [DownloadIntentWorker]；进程内快路径复用同一个有界反馈入口以保留即时进度。 页面协程退出、切后台或进程重启都不影响已落库的意图； 成功写入
     * sources 后才删除意图行，因此中途失败 / 被杀时可从持久化快照继续。该路径绝不直接启动 Engine。
     */
    private fun launchReceivedIntentProcessor() {
        enqueueIntentWork()
        intentProcessorRequested.set(true)
        if (!intentProcessorRunning.compareAndSet(false, true)) return
        // LAZY + 先发布 Job 再启动：finally 里的续跑轮不会把新 Job 覆盖成旧 Job。
        val job =
            scope.launch(intentResolutionDispatcher, start = CoroutineStart.LAZY) {
                try {
                    do {
                        intentProcessorRequested.set(false)
                        runIntentProcessorPass(
                            block = {
                                do {
                                    val outcome = processReceivedIntents()
                                } while (outcome.hasPendingIntents)
                            },
                            onFailure = { Timber.w(it, "处理已受理下载意图失败") },
                        )
                    } while (intentProcessorRequested.get())
                } finally {
                    intentProcessorRunning.set(false)
                    if (intentProcessorRequested.get()) launchReceivedIntentProcessor()
                }
            }
        intentProcessorJob.set(job)
        job.start()
    }

    /**
     * 等待后台意图处理器彻底静默，包括处理期间被追加的续跑轮。
     *
     * [launchReceivedIntentProcessor] 对生产路径仍是 fire-and-forget；本入口把同一个 Job 暴露成可在不改变生产时序的前提下等待的完成信号。
     *
     * 启动恢复与测试若要断言「恢复已观测到 sidecar 状态」，必须 await 本函数而不是墙钟等待；恢复链路上的 sidecar 读取与 fail-closed 判定都在该 Job
     * 内完成。
     */
    internal suspend fun awaitIntentProcessingIdle() {
        while (intentProcessorRunning.get() || intentProcessorRequested.get()) {
            val job = intentProcessorJob.get()
            if (job == null || job.isCompleted) {
                yield()
            } else {
                job.join()
            }
        }
    }

    override suspend fun runIntentQueue(): DownloadIntentQueueOutcome {
        val outcome = processReceivedIntents()
        if (outcome.hasPendingIntents) {
            enqueueIntentWork(policy = ExistingWorkPolicy.APPEND_OR_REPLACE)
        }
        return outcome
    }

    private suspend fun processReceivedIntents(): DownloadIntentQueueOutcome {
        val snapshot = withContext(intentResolutionDispatcher) { sidecar.allRecords() }
        val records =
            when (snapshot) {
                DownloadMediaReadResult.Missing -> emptyList()
                is DownloadMediaReadResult.Complete -> snapshot.records
                is DownloadMediaReadResult.Unreadable -> {
                    Timber.w(snapshot.error, "下载 sidecar 不可读，保留 pending 等待重试")
                    if (failReceivedIntentsWithUnavailableProvenance() > 0) {
                        notifyQueueChanged()
                    }
                    return DownloadIntentQueueOutcome(
                        processedIntents = 0,
                        hasPendingIntents = false,
                    )
                }
                is DownloadMediaReadResult.Corrupt -> {
                    Timber.w(
                        "下载 sidecar 损坏，保留 pending 等待修复：%s",
                        snapshot.invalidLineNumbers.joinToString(),
                    )
                    if (failReceivedIntentsWithUnavailableProvenance() > 0) {
                        notifyQueueChanged()
                    }
                    return DownloadIntentQueueOutcome(
                        processedIntents = 0,
                        hasPendingIntents = false,
                    )
                }
            }
        val roomIntents =
            withContext(intentResolutionDispatcher) {
                database.getDownloadIntents().associateBy(DownloadIntentDto::itemId)
            }
        val recoveredRecords = reconcileResolvingIntentCrashWindows(records, roomIntents)
        val recoveredSnapshot =
            when (val recovered = sidecar.allRecords()) {
                DownloadMediaReadResult.Missing -> DownloadMediaReadResult.Complete(emptyList())
                else -> recovered
            }
        val exactPendingRecords =
            roomIntents.values
                .mapNotNull { intent ->
                    resolveExactSidecar(
                            recoveredSnapshot,
                            intent.downloadOriginAnchor(),
                            intent.taskGeneration,
                        )
                        ?.takeIf { it.kind == DownloadMediaKind.MUSIC }
                }
                .distinctBy(DownloadMediaRecord::canonicalIdentity)
        val exactPendingItemIds = exactPendingRecords.mapTo(mutableSetOf()) { it.itemId }
        val legacyPending =
            withContext(intentResolutionDispatcher) {
                database.getReceivedDownloadIntents().filterNot {
                    it.itemId.toString() in exactPendingItemIds
                }
            }
        val toSidecarWork: (DownloadMediaRecord) -> PendingIntentResolution.Sidecar = { record ->
            val itemId = checkNotNull(record.itemId.toUuidOrNull())
            PendingIntentResolution.Sidecar(
                record = record,
                key =
                    DownloadIntentResolutionKey(
                        logicalKey = record.canonicalIdentity().canonicalKey,
                        generation = roomIntents[itemId]?.taskGeneration ?: 0L,
                    ),
                usesRoomFence = true,
            )
        }
        val (eligiblePendingRecords, unassignablePendingRecords) =
            exactPendingRecords.partition { record ->
                val itemId = checkNotNull(record.itemId.toUuidOrNull())
                val roomIntent = roomIntents[itemId]
                roomIntent != null &&
                    (roomIntent.status == DownloadIntentStatus.RECEIVED.name ||
                        roomIntent.status == DownloadIntentStatus.RESOLVING.name ||
                        (roomIntent.status == DownloadIntentStatus.FAILED.name &&
                            roomIntent.failureDetail == LEGACY_PROVENANCE_UNAVAILABLE))
            }
        // 可执行项优先；普通 FAILED / 不可接管项不得占据有界批次头部。无 Room 行仍是崩溃恢复候选，
        // legacy provenance FAILED 保留既有 takeover，显式 retry 则把普通失败恢复为 RECEIVED。
        val eligibleWork =
            eligiblePendingRecords.map(toSidecarWork) +
                legacyPending.map { intent ->
                    PendingIntentResolution.Legacy(
                        intent = intent,
                        key =
                            DownloadIntentResolutionKey(
                                logicalKey = "legacy|${DownloadMediaKind.MUSIC}|${intent.itemId}",
                                generation = intent.taskGeneration,
                            ),
                    )
                }
        // 无 eligible 时只做一次有界观测，让 tombstone / stale generation 走既有 Superseded
        // 分支产生一致性通知；这些项不参与 hasPendingIntents，绝不能形成续链。
        val allWork = eligibleWork.ifEmpty { unassignablePendingRecords.map(toSidecarWork) }
        val work = allWork.take(INTENT_RESOLVE_BATCH_SIZE)
        val hasMoreEligibleWork = eligibleWork.size > INTENT_RESOLVE_BATCH_SIZE
        val processedCount = java.util.concurrent.atomic.AtomicInteger()
        intentResolutionCoordinator.run(
            items = work,
            keyOf = PendingIntentResolution::key,
            begin = { pending -> beginPendingIntentResolution(pending) },
            resolve = { pending -> resolvePendingIntent(pending) },
            onResult = { pending, outcome ->
                processedCount.incrementAndGet()
                when (outcome) {
                    is DownloadIntentResolutionOutcome.Resolved ->
                        completeResolvedIntent(pending, outcome.value)
                    DownloadIntentResolutionOutcome.TimedOut ->
                        failPendingIntent(
                            pending,
                            DownloadFailureReason.NETWORK_UNAVAILABLE,
                            INTENT_RESOLUTION_TIMEOUT_DETAIL,
                        )
                    is DownloadIntentResolutionOutcome.Failed ->
                        failPendingIntent(
                            pending,
                            DownloadFailureReason.SERVER_ERROR,
                            INTENT_RESOLUTION_FAILURE_DETAIL,
                        )
                    DownloadIntentResolutionOutcome.Superseded,
                    DownloadIntentResolutionOutcome.Duplicate -> Unit
                }
            },
        )
        val remainingPendingItemIds =
            withContext(intentResolutionDispatcher) {
                val remainingSnapshot = sidecar.allRecords()
                when (remainingSnapshot) {
                    DownloadMediaReadResult.Missing -> emptySet()
                    is DownloadMediaReadResult.Complete -> {
                        database
                            .getDownloadIntents()
                            .mapNotNull { intent ->
                                resolveExactSidecar(
                                        remainingSnapshot,
                                        intent.downloadOriginAnchor(),
                                        intent.taskGeneration,
                                    )
                                    ?.takeIf { it.kind == DownloadMediaKind.MUSIC }
                                    ?.itemId
                            }
                            .toMutableSet()
                    }
                    is DownloadMediaReadResult.Unreadable -> {
                        Timber.w(
                            remainingSnapshot.error,
                            "下载 sidecar 二次读取失败，保留 intent 等待重试",
                        )
                        emptySet()
                    }
                    is DownloadMediaReadResult.Corrupt -> {
                        Timber.w(
                            "下载 sidecar 二次读取损坏，保留 intent 等待修复：%s",
                            remainingSnapshot.invalidLineNumbers.joinToString(),
                        )
                        emptySet()
                    }
                }
            }
        val latestSnapshot = sidecar.allRecords()
        if (
            latestSnapshot is DownloadMediaReadResult.Unreadable ||
                latestSnapshot is DownloadMediaReadResult.Corrupt ||
                (latestSnapshot == DownloadMediaReadResult.Missing &&
                    snapshot != DownloadMediaReadResult.Missing)
        ) {
            Timber.w("下载 sidecar 在 intent 清理前失效，保留 pending 等待重试")
            return DownloadIntentQueueOutcome(
                processedIntents = processedCount.get(),
                hasPendingIntents = hasMoreEligibleWork,
            )
        }
        withContext(intentResolutionDispatcher) {
            database.getDownloadIntents().forEach { intent ->
                // 只收尾轮首已观测到的同代成功项。RECEIVED 可能是重试的新代或尚未进入有界批次。
                val completedSameGeneration =
                    intent.status == DownloadIntentStatus.SOURCE_CREATED.name &&
                        roomIntents[intent.itemId]?.taskGeneration == intent.taskGeneration &&
                        intent.itemId.toString() !in remainingPendingItemIds
                if (completedSameGeneration) {
                    database.deleteDownloadIntentIfCurrent(
                        intent.itemId,
                        intent.taskGeneration,
                    )
                }
            }
        }
        if (processedCount.get() > 0) {
            notifyQueueChanged()
            Timber.i("已受理下载意图后台解析完成：%d 项", processedCount.get())
        }
        return DownloadIntentQueueOutcome(
            processedIntents = processedCount.get(),
            hasPendingIntents = hasMoreEligibleWork,
        )
    }

    /**
     * 修复 sidecar 已冻结、source 是否已落库而 Room 仍停在 RESOLVING 的非事务窗口。
     *
     * item mutation lock 会等待正在提交的 resolver；拿到后重新读取四项事实，避免把活跃解析误判为崩溃。 本函数只允许 item lock，绝不在锁内获取
     * source-operation，以维持全文件统一锁序。
     */
    private suspend fun reconcileResolvingIntentCrashWindows(
        records: List<DownloadMediaRecord>,
        intents: Map<UUID, DownloadIntentDto>,
    ): List<DownloadMediaRecord> {
        fun recordsFor(itemId: UUID): List<DownloadMediaRecord> = records.filter {
            it.kind == DownloadMediaKind.MUSIC && it.itemId == itemId.toString()
        }

        val candidates =
            intents.values.filter { intent ->
                intent.status == DownloadIntentStatus.RESOLVING.name &&
                    recordsFor(intent.itemId).none { it.sourceId.isNullOrBlank() } &&
                    recordsFor(intent.itemId).any { !it.sourceId.isNullOrBlank() }
            }
        if (candidates.isEmpty()) return records

        var changed = false
        withContext(intentResolutionDispatcher) {
            candidates.forEach { candidate ->
                itemMutationLock(candidate.itemId).withLock {
                    val current = database.getDownloadIntent(candidate.itemId)
                    if (
                        current?.taskGeneration != candidate.taskGeneration ||
                            current.status != DownloadIntentStatus.RESOLVING.name
                    ) {
                        return@withLock
                    }
                    val latestRecords =
                        when (val snapshot = sidecar.allRecords()) {
                            DownloadMediaReadResult.Missing -> return@withLock
                            is DownloadMediaReadResult.Complete -> snapshot.records
                            is DownloadMediaReadResult.Unreadable ->
                                throw IllegalStateException(
                                    "下载意图 reconciliation 时 sidecar 不可读",
                                    snapshot.error,
                                )
                            is DownloadMediaReadResult.Corrupt ->
                                error(
                                    "下载意图 reconciliation 时 sidecar 损坏：" +
                                        snapshot.invalidLineNumbers.joinToString()
                                )
                        }
                    val latestForItem = latestRecords.filter {
                        it.kind == DownloadMediaKind.MUSIC &&
                            it.itemId == candidate.itemId.toString()
                    }
                    if (latestForItem.any { it.sourceId.isNullOrBlank() }) return@withLock
                    val resolved =
                        latestForItem
                            .filter { !it.sourceId.isNullOrBlank() }
                            .distinctBy { it.canonicalIdentity() }
                    if (resolved.size != 1) {
                        if (
                            database.failDownloadIntentResolutionIfCurrent(
                                itemId = candidate.itemId,
                                taskGeneration = candidate.taskGeneration,
                                failureReason = DownloadFailureReason.SERVER_ERROR.name,
                                failureDetail = INTENT_RECONCILIATION_FAILED,
                                updatedAt = System.currentTimeMillis(),
                            ) > 0
                        ) {
                            changed = true
                        }
                        return@withLock
                    }

                    val resolvedRecord = resolved.single()
                    val sourceId = checkNotNull(resolvedRecord.sourceId)
                    val source =
                        database.getSource(sourceId)?.takeIf { it.itemId == candidate.itemId }
                    val exactSourceRecord = source?.let { persistedSource ->
                        resolveExactSidecar(
                            DownloadMediaReadResult.Complete(latestRecords),
                            persistedSource.downloadOriginAnchor(),
                            persistedSource.taskGeneration,
                        )
                    }
                    if (source != null && exactSourceRecord != null) {
                        if (
                            database.markDownloadIntentSourceCreatedIfCurrent(
                                itemId = candidate.itemId,
                                taskGeneration = candidate.taskGeneration,
                                updatedAt = System.currentTimeMillis(),
                            ) > 0
                        ) {
                            changed = true
                        }
                        return@withLock
                    }

                    val pendingAnchor = current.downloadOriginAnchor()?.copy(sourceId = sourceId)
                    val recoverableAsPending =
                        source == null &&
                            resolveExactSidecar(
                                DownloadMediaReadResult.Complete(latestRecords),
                                pendingAnchor,
                                candidate.taskGeneration,
                            ) == resolvedRecord
                    if (!recoverableAsPending) {
                        if (
                            database.failDownloadIntentResolutionIfCurrent(
                                itemId = candidate.itemId,
                                taskGeneration = candidate.taskGeneration,
                                failureReason = DownloadFailureReason.SERVER_ERROR.name,
                                failureDetail = INTENT_RECONCILIATION_FAILED,
                                updatedAt = System.currentTimeMillis(),
                            ) > 0
                        ) {
                            changed = true
                        }
                        return@withLock
                    }

                    val repaired =
                        sidecar.replaceResolvedWithPending(
                            pending = resolvedRecord.copy(sourceId = null),
                            failedSourceId = sourceId,
                        )
                    if (!repaired) {
                        if (
                            database.failDownloadIntentResolutionIfCurrent(
                                itemId = candidate.itemId,
                                taskGeneration = candidate.taskGeneration,
                                failureReason = DownloadFailureReason.SERVER_ERROR.name,
                                failureDetail = INTENT_RECONCILIATION_FAILED,
                                updatedAt = System.currentTimeMillis(),
                            ) > 0
                        ) {
                            changed = true
                        }
                        return@withLock
                    }
                    check(
                        database.requeueDownloadIntentResolutionIfCurrent(
                            itemId = candidate.itemId,
                            taskGeneration = candidate.taskGeneration,
                            updatedAt = System.currentTimeMillis(),
                        ) > 0
                    ) {
                        "下载意图已修复 sidecar 但无法 CAS 回 RECEIVED：${candidate.itemId}"
                    }
                    changed = true
                }
            }
        }
        if (!changed) return records
        notifyQueueChanged()
        return when (val snapshot = sidecar.allRecords()) {
            DownloadMediaReadResult.Missing -> emptyList()
            is DownloadMediaReadResult.Complete -> snapshot.records
            is DownloadMediaReadResult.Unreadable ->
                throw IllegalStateException("下载意图 reconciliation 后 sidecar 不可读", snapshot.error)
            is DownloadMediaReadResult.Corrupt ->
                error(
                    "下载意图 reconciliation 后 sidecar 损坏：" + snapshot.invalidLineNumbers.joinToString()
                )
        }
    }

    private suspend fun failReceivedIntentsWithUnavailableProvenance(): Int =
        withContext(intentResolutionDispatcher) {
            database.getReceivedDownloadIntents().count { intent ->
                val resolving =
                    database.beginDownloadIntentResolutionIfCurrent(
                        itemId = intent.itemId,
                        taskGeneration = intent.taskGeneration,
                        updatedAt = System.currentTimeMillis(),
                    ) > 0
                if (!resolving) {
                    false
                } else {
                    val failed =
                        database.failDownloadIntentResolutionIfCurrent(
                            itemId = intent.itemId,
                            taskGeneration = intent.taskGeneration,
                            failureReason = DownloadFailureReason.CANCELLED.name,
                            failureDetail = LEGACY_PROVENANCE_UNAVAILABLE,
                            updatedAt = System.currentTimeMillis(),
                        ) > 0
                    if (failed) cleanupUnknownSourceForLegacyIntent(intent)
                    failed
                }
            }
        }

    private suspend fun beginPendingIntentResolution(pending: PendingIntentResolution): Boolean =
        withContext(intentResolutionDispatcher) {
            val begun =
                when (pending) {
                    is PendingIntentResolution.Sidecar ->
                        database.beginDownloadIntentResolutionIfCurrent(
                            itemId = checkNotNull(pending.record.itemId.toUuidOrNull()),
                            taskGeneration = pending.key.generation,
                            updatedAt = System.currentTimeMillis(),
                        ) > 0
                    is PendingIntentResolution.Legacy -> {
                        database.beginDownloadIntentResolutionIfCurrent(
                            itemId = pending.intent.itemId,
                            taskGeneration = pending.intent.taskGeneration,
                            updatedAt = System.currentTimeMillis(),
                        ) > 0
                    }
                }
            if (begun) notifyQueueChanged()
            begun
        }

    private suspend fun resolvePendingIntent(
        pending: PendingIntentResolution
    ): ResolvedSidecarIntent? =
        when (pending) {
            is PendingIntentResolution.Sidecar ->
                resolveSidecarMedia(pending.record, pending.key.generation)
            is PendingIntentResolution.Legacy -> null
        }

    private suspend fun resolveSidecarMedia(
        record: DownloadMediaRecord,
        generation: Long,
    ): ResolvedSidecarIntent {
        val itemId = checkNotNull(record.itemId.toUuidOrNull())
        val intent =
            withContext(intentResolutionDispatcher) { database.getDownloadIntent(itemId) }
                ?: error("下载意图在解析期间消失：$itemId")
        check(
            intent.taskGeneration == generation &&
                intent.status == DownloadIntentStatus.RESOLVING.name
        ) {
            "下载意图解析代次或状态已变化：$itemId"
        }
        val anchor = intent.downloadOriginAnchor() ?: error("下载意图来源锚不完整：$itemId")
        if (resolveExactSidecar(sidecar.allRecords(), anchor, generation) != record) {
            error("下载意图 sidecar 已变化或来源不精确：$itemId")
        }
        val origin = JellyfinOrigin(anchor.serverId, anchor.userId)
        val originRepository = originScopedRepository()
        val item =
            originRepository.getItemForOrigin(itemId, origin)
                ?: error("冻结来源中下载条目不存在：${origin.serverId}/${origin.userId}")
        val mediaSources = originRepository.getMediaSourcesForOrigin(itemId, origin)
        val frozenSource =
            when {
                record.sourceId != null -> mediaSources.singleOrNull { it.id == record.sourceId }
                else -> mediaSources.singleOrNull()
            }
                ?: error(
                    "冻结来源媒体源缺失或歧义：${origin.serverId}/${origin.userId}/" +
                        "${record.sourceId ?: "implicit"}"
                )
        if (resolveExactSidecar(sidecar.allRecords(), anchor, generation) != record) {
            error("下载意图 sidecar 在 resolver 返回后发生变化：$itemId")
        }
        return ResolvedSidecarIntent(
            record = record,
            itemId = itemId,
            item = item,
            sourceId = frozenSource.id,
            origin = FrozenDownloadOrigin(origin.serverId, origin.userId.toString()),
        )
    }

    private suspend fun completeResolvedIntent(
        pending: PendingIntentResolution,
        resolved: ResolvedSidecarIntent?,
    ) {
        if (pending !is PendingIntentResolution.Sidecar || resolved == null) {
            failPendingIntent(
                pending,
                DownloadFailureReason.CANCELLED,
                LEGACY_PROVENANCE_UNAVAILABLE,
            )
            return
        }
        try {
            if (!sidecarContains(resolved.record)) {
                failPendingIntent(
                    pending,
                    DownloadFailureReason.CANCELLED,
                    INTENT_RESOLUTION_FAILURE_DETAIL,
                )
                return
            }
            val (handle, queueError) =
                enqueueItem(
                    item = resolved.item,
                    sourceId = resolved.sourceId,
                    storageIndex = 0,
                    albumName = resolved.record.albumName,
                    artist = resolved.record.artist,
                    trackIndex = resolved.record.trackIndex,
                    origin = resolved.origin,
                    placement = resolved.record.placement,
                    intentFence =
                        pending.takeIf(PendingIntentResolution.Sidecar::usesRoomFence)?.let {
                            DownloadIntentSourceFence(
                                itemId = resolved.itemId,
                                generation = it.key.generation,
                            )
                        },
                )
            if (handle == -1L) {
                error("加入下载队列失败：${queueError ?: "未知错误"}")
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Timber.w(failure, "解析 sidecar 下载意图失败：%s", resolved.itemId)
            failPendingIntent(
                pending,
                DownloadFailureReason.SERVER_ERROR,
                INTENT_RESOLUTION_FAILURE_DETAIL,
            )
        }
    }

    private suspend fun failPendingIntent(
        pending: PendingIntentResolution,
        reason: DownloadFailureReason,
        detail: String,
    ) {
        if (pending is PendingIntentResolution.Sidecar && !pending.usesRoomFence) return
        val intent =
            when (pending) {
                is PendingIntentResolution.Sidecar ->
                    pending.record.itemId.toUuidOrNull()?.let { itemId ->
                        withContext(intentResolutionDispatcher) {
                            database.getDownloadIntent(itemId)
                        }
                    }
                is PendingIntentResolution.Legacy -> pending.intent
            } ?: return
        if (intent.taskGeneration != pending.key.generation) return
        val failed =
            withContext(intentResolutionDispatcher) {
                database.failDownloadIntentResolutionIfCurrent(
                    itemId = intent.itemId,
                    taskGeneration = intent.taskGeneration,
                    failureReason = reason.name,
                    failureDetail = detail,
                    updatedAt = System.currentTimeMillis(),
                )
            }
        if (failed > 0 && pending is PendingIntentResolution.Legacy) {
            withContext(intentResolutionDispatcher) { cleanupUnknownSourceForLegacyIntent(intent) }
        }
        if (failed > 0) notifyQueueChanged()
    }

    /**
     * 完整 sidecar 是受理快照，但不能单独证明 legacy Room 行已完成 takeover。
     *
     * 冷启动先复用 DAO 的完整 namespace 条件更新推进 generation；Room 异常直接向上抛出，避免在旧 FAILED 代次尚未收口时创建 source。这里不回写
     * sidecar，防止与删除栅栏竞争后复活 pending。
     */
    private suspend fun acceptCompleteSidecarIntentInRoom(
        record: DownloadMediaRecord
    ): DownloadIntentDto? =
        withContext(intentResolutionDispatcher) {
            val itemId = record.itemId.toUuidOrNull() ?: return@withContext null
            if (
                FrozenDownloadOrigin(record.serverId, record.userId).toJellyfinOriginOrNull() ==
                    null
            ) {
                return@withContext null
            }
            val current = database.getDownloadIntent(itemId)
            if (
                current?.status == DownloadIntentStatus.RECEIVED.name ||
                    current?.status == DownloadIntentStatus.RESOLVING.name
            ) {
                return@withContext current
            }
            if (
                current != null &&
                    (current.status != DownloadIntentStatus.FAILED.name ||
                        current.failureDetail != LEGACY_PROVENANCE_UNAVAILABLE)
            ) {
                return@withContext null
            }
            val now = System.currentTimeMillis()
            database.saveDownloadIntents(
                intents =
                    listOf(
                        DownloadIntentDto(
                            itemId = itemId,
                            name = record.displayName.orEmpty(),
                            albumName = record.albumName,
                            artist = record.artist,
                            trackIndex = record.trackIndex,
                            status = DownloadIntentStatus.RECEIVED.name,
                            createdAt = now,
                            updatedAt = now,
                            taskGeneration = 0L,
                        )
                    ),
                supersedableItemIds = setOf(itemId),
                legacyFailureDetail = LEGACY_PROVENANCE_UNAVAILABLE,
            )
            database.getDownloadIntent(itemId)?.takeIf {
                it.status == DownloadIntentStatus.RECEIVED.name ||
                    it.status == DownloadIntentStatus.RESOLVING.name
            }
        }

    private fun sidecarContains(record: DownloadMediaRecord): Boolean =
        when (val snapshot = sidecar.allRecords()) {
            DownloadMediaReadResult.Missing -> false
            is DownloadMediaReadResult.Complete -> record in snapshot.records
            is DownloadMediaReadResult.Unreadable ->
                throw IllegalStateException(
                    "下载 sidecar 不可读，拒绝继续解析",
                    snapshot.error,
                )
            is DownloadMediaReadResult.Corrupt ->
                error("下载 sidecar 内容损坏，拒绝继续解析：行 " + snapshot.invalidLineNumbers.joinToString())
        }

    private suspend fun cleanupUnknownSourceForLegacyIntent(intent: DownloadIntentDto) {
        val currentIntent = database.getDownloadIntent(intent.itemId)
        if (
            currentIntent?.taskGeneration != intent.taskGeneration ||
                currentIntent.status != DownloadIntentStatus.FAILED.name ||
                currentIntent.failureDetail != LEGACY_PROVENANCE_UNAVAILABLE
        ) {
            return
        }
        val itemId = intent.itemId
        val records =
            when (val snapshot = sidecar.allRecords()) {
                DownloadMediaReadResult.Missing -> return
                is DownloadMediaReadResult.Complete -> snapshot.records
                is DownloadMediaReadResult.Unreadable -> {
                    Timber.w(snapshot.error, "legacy 下载意图 sidecar 不可读，保留来源不明的 source")
                    return
                }
                is DownloadMediaReadResult.Corrupt -> {
                    Timber.w(
                        "legacy 下载意图 sidecar 损坏，保留来源不明的 source：行 %s",
                        snapshot.invalidLineNumbers.joinToString(),
                    )
                    return
                }
            }
        val exactIncomplete =
            database.getSources(itemId).mapNotNull { source ->
                val status = source.taskStatus.toTaskStatus()
                if (
                    source.type != FindroidSourceType.LOCAL ||
                        (status != DownloadTaskStatus.PENDING &&
                            status != DownloadTaskStatus.RUNNING)
                ) {
                    return@mapNotNull null
                }
                val matching = records.filter {
                    it.itemId == itemId.toString() &&
                        it.kind == DownloadMediaKind.MUSIC &&
                        it.sourceId == source.id
                }
                if (matching.isEmpty()) return@mapNotNull null
                val completeOrigins =
                    matching
                        .mapNotNull { record ->
                            record.provenance()?.takeIf {
                                it.itemId == itemId && it.mediaSourceId == source.id
                            }
                        }
                        .distinct()
                if (completeOrigins.isNotEmpty()) return@mapNotNull null
                source to matching
            }
        if (exactIncomplete.size == 1) {
            val (source, matching) = exactIncomplete.single()
            val record = matching.singleOrNull()
            if (record != null && record.provenance() == null) {
                if (!deleteTaskAtGeneration(source.id, source.taskGeneration)) {
                    Timber.w(
                        "legacy 下载意图的未知 source 删除未确认，保留 tombstone 待重试：%s",
                        source.id,
                    )
                }
                return
            }
        }
        exactIncomplete.forEach { (source, _) ->
            lifecycleControl.withSourceOperation(source.id) {
                val current = database.getSource(source.id) ?: return@withSourceOperation
                if (
                    current.taskGeneration != source.taskGeneration ||
                        current.itemId != itemId ||
                        current.type != FindroidSourceType.LOCAL
                ) {
                    return@withSourceOperation
                }
                cancelTaskAtGeneration(source.id, current.taskGeneration)
            }
        }
    }

    private suspend fun isReceivedIntentCurrent(intent: DownloadIntentDto): Boolean {
        val current = database.getDownloadIntent(intent.itemId) ?: return false
        return current.status == DownloadIntentStatus.RECEIVED.name &&
            current.taskGeneration == intent.taskGeneration
    }

    override suspend fun runQueue(): DownloadQueueOutcome = runQueueInternal()

    override suspend fun runQueueWithForegroundActivation(
        foregroundPublishedAtStart: Boolean,
        setForeground: suspend (ForegroundInfo) -> Unit,
    ): DownloadQueueOutcome =
        runQueueInternal(
            foregroundPublishedAtStart = foregroundPublishedAtStart,
            activateForegroundBeforeClaimedExecution = { claimedSources ->
                activateForegroundBeforeClaimedExecution(
                    claimedSources = claimedSources,
                    setForeground = setForeground,
                )
            },
        )

    private suspend fun runQueueInternal(
        foregroundPublishedAtStart: Boolean = false,
        activateForegroundBeforeClaimedExecution: (suspend (List<FindroidSourceDto>) -> Unit)? =
            null,
    ): DownloadQueueOutcome {
        acknowledgeForegroundInfoPublished()
        var foregroundPublished = foregroundPublishedAtStart
        // W76-Q7：新一轮 worker 开始 → 复位调度交接状态（上一轮遗留的 kick / 静默标记作废）。
        synchronized(queueKickLock) {
            engineWorkerQuiesced = false
            queueKickRequested = false
        }
        var ran = 0
        while (true) {
            var claimedThisRound = 0
            val ranBefore = ran
            ran +=
                queuePump.run(
                    maxConcurrentTasks = { maxConcurrentTasks },
                    claim = { limit ->
                        val claimedSources = claimRunnableTasks(limit)
                        claimedThisRound += claimedSources.size
                        if (claimedSources.isNotEmpty() && !foregroundPublished) {
                            activateForegroundBeforeClaimedExecution?.let { activate ->
                                activate(claimedSources)
                                foregroundPublished = true
                            }
                        }
                        claimedSources
                    },
                    key = FindroidSourceDto::id,
                    execute = ::executeTask,
                    pause = ::pauseTaskById,
                )
            val pendingSources =
                withContext(Dispatchers.IO) {
                    database.getPendingSources().filter { source ->
                        val status = source.taskStatus.toTaskStatus()
                        source.engineVersion >= ENGINE_VERSION &&
                            (status == DownloadTaskStatus.PENDING ||
                                (status == DownloadTaskStatus.RUNNING &&
                                    !activeJobs.containsKey(source.id)))
                    }
                }
            if (pendingSources.isNotEmpty()) {
                // 任务级指数退避：按最近一个 nextRetryAt 安排下一次唤醒（带 CONNECTED 约束）。
                val now = System.currentTimeMillis()
                enqueueEngineWork(
                    delayMs =
                        pendingRequeueDelayMs(
                            pendingSources = pendingSources,
                            ranThisRound = ran - ranBefore,
                            claimedThisRound = claimedThisRound,
                            now = now,
                        )
                )
                return DownloadQueueOutcome(
                    ranTasks = ran,
                    hasPendingTasks = true,
                    shouldRetry = true,
                )
            }
            /*
             * W76-Q7：退出前的原子交接。竞态——新任务落库 PENDING 恰好发生在「claim 空」与「worker 真正结束」
             * 之间时，入队方会观察到本 worker 仍 RUNNING → 走 REUSE_RUNNING 分支并置 queueKickRequested 而不另起
             * worker；本处在锁内消费该标记：有则再跑一轮（新任务由下一轮 claim 领取），无则声明「本轮静默退出」
             * （期间如有入队方观察到静默，它会自行补一个 worker）。由此窗口被两侧夹死。
             */
            val retry =
                synchronized(queueKickLock) {
                    if (queueKickRequested) {
                        queueKickRequested = false
                        true
                    } else {
                        engineWorkerQuiesced = true
                        false
                    }
                }
            if (!retry)
                return DownloadQueueOutcome(
                    ranTasks = ran,
                    hasPendingTasks = false,
                    shouldRetry = false,
                )
        }
    }

    /**
     * 待处理行存在时的重排延迟。
     *
     * 两类行必须区分：「未到 nextRetryAt」的行只需等到点；「已到点却 claim 被拒绝」的行若按 0 延迟重排 worker，就会形成 `执行 0，待处理 true`
     * 的高频自旋（W7-F7 约 8.7 次/秒、CPU 满载）。后者统一退避 [CLAIM_REJECTION_MIN_DELAY_MS]， 并逐行打出拒绝原因，避免静默空转。
     */
    private suspend fun pendingRequeueDelayMs(
        pendingSources: List<FindroidSourceDto>,
        ranThisRound: Int,
        claimedThisRound: Int,
        now: Long,
    ): Long {
        val retryDelayMs = (pendingSources.minOf { it.nextRetryAt } - now).coerceAtLeast(0L)
        if (ranThisRound > 0 || claimedThisRound > 0) return retryDelayMs
        val claimable = pendingSources.filter { source -> source.nextRetryAt <= now }
        if (claimable.isEmpty()) return retryDelayMs
        claimable.forEach { source ->
            Timber.w(
                "下载引擎本轮未领取到任务，%d ms 后退避重试：%s（%s）",
                CLAIM_REJECTION_MIN_DELAY_MS,
                source.id,
                lifecycleControl.claimRejectionReason(source.id, source.taskGeneration)
                    ?: "DB 条件更新拒绝",
            )
        }
        return maxOf(retryDelayMs, CLAIM_REJECTION_MIN_DELAY_MS)
    }

    private suspend fun activateForegroundBeforeClaimedExecution(
        claimedSources: List<FindroidSourceDto>,
        setForeground: suspend (ForegroundInfo) -> Unit,
    ) {
        try {
            val foregroundInfo =
                foregroundInfoForRunnableWork()
                    ?: error("claimed download work lost its runnable foreground snapshot")
            setForeground(foregroundInfo)
            acknowledgeForegroundInfoPublished()
        } catch (failure: Exception) {
            runCatching { restoreClaimedSourcesAfterForegroundFailure(claimedSources) }
                .onFailure(failure::addSuppressed)
            throw failure
        }
    }

    private suspend fun restoreClaimedSourcesAfterForegroundFailure(
        claimedSources: List<FindroidSourceDto>
    ) =
        withContext(NonCancellable + Dispatchers.IO) {
            val now = System.currentTimeMillis()
            var restorationFailure: Exception? = null
            claimedSources.forEach { source ->
                try {
                    lifecycleControl.withSourceOperation(source.id) {
                        val current = database.getSource(source.id)
                        if (
                            current != null &&
                                current.taskGeneration == source.taskGeneration &&
                                current.taskStatus.toTaskStatus() == DownloadTaskStatus.RUNNING
                        ) {
                            database.setSourceTaskStatusIfCurrent(
                                id = source.id,
                                generation = source.taskGeneration,
                                status = DownloadTaskStatus.PENDING.name,
                                failureReason = null,
                                updatedAt = now,
                            )
                        }
                    }
                } catch (failure: Exception) {
                    restorationFailure = restorationFailure ?: failure
                    Timber.w(
                        failure,
                        "恢复前台激活失败后的 PENDING 状态时异常：${source.id}",
                    )
                } finally {
                    lifecycleControl.releaseClaim(source.id, source.taskGeneration)
                }
            }
            notifyQueueChanged()
            restorationFailure?.let { throw it }
        }

    /** 领取可立即运行的 PENDING 任务并标记 RUNNING（受并发上限约束）。 */
    private suspend fun claimRunnableTasks(limit: Int): List<FindroidSourceDto> {
        if (limit <= 0) return emptyList()
        val now = System.currentTimeMillis()
        return withContext(Dispatchers.IO) {
            val candidates =
                database
                    .getPendingSources()
                    .filter { it.engineVersion >= ENGINE_VERSION }
                    .filter { source ->
                        val status = source.taskStatus.toTaskStatus()
                        // 进程中断后残留的 RUNNING（没有活动协程）同样可领取，实现自愈恢复。
                        status == DownloadTaskStatus.PENDING ||
                            (status == DownloadTaskStatus.RUNNING &&
                                !activeJobs.containsKey(source.id))
                    }
                    .filter { it.nextRetryAt <= now }
                    .filter { !activeJobs.containsKey(it.id) }
                    .sortedBy { it.updatedAt }
            val claimed = mutableListOf<FindroidSourceDto>()
            for (source in candidates) {
                var claimedSource = source
                // 选择与更新之间可能被删除抢占；只有真正条件更新成功的行才能执行。
                if (
                    lifecycleControl.claim(source.id, source.taskGeneration) {
                        val claimed =
                            database.claimSourceRunning(source.id, source.taskGeneration, now) > 0
                        if (claimed) {
                            claimedSource =
                                runCatching { normalizeLegacyTarget(source) }
                                    .onFailure { Timber.w(it, "迁移旧代次下载目标失败：${source.id}") }
                                    .getOrDefault(source)
                        }
                        claimed
                    }
                ) {
                    claimed += claimedSource
                }
                if (claimed.size >= limit) break
            }
            claimed
        }
    }

    private suspend fun normalizeLegacyTarget(source: FindroidSourceDto): FindroidSourceDto {
        val persisted = File(source.path)
        val finalFile = DownloadCompletionCommitRules.finalFile(persisted)
        val partial =
            if (persisted.path.endsWith(".download")) persisted
            else File(finalFile.path + ".download")
        if (partial.path == persisted.path && !finalFile.exists()) return source
        val parent = persisted.parentFile ?: return source
        val expected =
            DownloadCompletionCommitRules.downloadTargetFiles(
                directory = parent,
                itemId = source.itemId.toString(),
                sourceId = source.id,
                generation = source.taskGeneration,
            )
        if (
            persisted.canonicalPath == expected.first.canonicalPath ||
                persisted.canonicalPath == expected.second.canonicalPath
        ) {
            return source
        }
        if (
            DownloadCompletionCommitRules.hasInterruptedFinalization(
                partial = partial,
                finalFile = finalFile,
                sourceId = source.id,
                generation = source.taskGeneration,
            )
        ) {
            return source
        }
        val migrated =
            when {
                expected.first.isFile -> expected.first
                !partial.isFile -> expected.first
                partial.renameTo(expected.first) -> expected.first
                else -> return source
            }
        database.setSourcePath(source.id, migrated.path)
        return source.copy(path = migrated.path)
    }

    /**
     * 确保有一个下载引擎 worker 在运行。
     *
     * - 唯一工作链上已有 **运行中** 的 worker：直接复用（它会继续领取任务）；
     * - 只有「排队中」（等待退避 / 网络）的 worker：普通调用不打扰；用户动作（新下载 / 继续 / 重试）用 [forceStart] 取消延迟任务并立即唤醒；
     * - 链上已无未完成工作：入队即时 worker。
     */
    private suspend fun ensureEngineRunning(forceStart: Boolean = false) {
        if (!hasRunnableEngineSource()) return
        val infos =
            withContext(Dispatchers.IO) {
                runCatching { workGateway.uniqueWorkInfos(DOWNLOAD_ENGINE_WORK_NAME) }.getOrNull()
            }
        if (infos == null) {
            enqueueEngineWork(delayMs = 0L)
            return
        }
        val hasRunning = infos.any { it.state == WorkInfo.State.RUNNING }
        val hasUnfinished = infos.any { !it.state.isFinished }
        when (DownloadEngineScheduleRules.decide(hasRunning, hasUnfinished, forceStart)) {
            EngineScheduleDecision.REUSE_RUNNING ->
                // W76-Q7：运行中的 worker 会继续领取，但要置一次 kick——它在退出前会再确认一次队列，
                // 避免「新任务恰好落库在它判定空与退出之间」被漏掉。
                kickRunningEngineWorker()
            EngineScheduleDecision.ENQUEUE_NOW -> enqueueEngineWork(delayMs = 0L)
            EngineScheduleDecision.RESTART_NOW ->
                enqueueEngineWork(delayMs = 0L, policy = ExistingWorkPolicy.REPLACE)
            EngineScheduleDecision.WAIT -> Unit
        }
    }

    private suspend fun hasRunnableEngineSource(): Boolean =
        withContext(Dispatchers.IO) {
            database.getPendingSources().any { source ->
                val status = source.taskStatus.toTaskStatus()
                source.engineVersion >= ENGINE_VERSION &&
                    (status == DownloadTaskStatus.PENDING ||
                        (status == DownloadTaskStatus.RUNNING &&
                            !activeJobs.containsKey(source.id)))
            }
        }

    /**
     * W76-Q7：与运行中的引擎 worker 做一次「退出交接」。
     *
     * 若 worker 尚未决定退出 → 置 `queueKickRequested`，让它在本轮结束前再跑一轮； 若 worker 已声明静默退出（即将返回）→ 由本调用补一个即时
     * worker，接管这次入队。
     */
    private fun kickRunningEngineWorker() {
        val scheduleFresh =
            synchronized(queueKickLock) {
                if (engineWorkerQuiesced) {
                    engineWorkerQuiesced = false
                    true
                } else {
                    queueKickRequested = true
                    false
                }
            }
        queuePump.kick()
        if (scheduleFresh) enqueueEngineWork(delayMs = 0L)
    }

    private fun enqueueEngineWork(
        delayMs: Long,
        policy: ExistingWorkPolicy = ExistingWorkPolicy.APPEND_OR_REPLACE,
    ) {
        val builder =
            OneTimeWorkRequestBuilder<DownloadEngineWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
        if (delayMs > 0L) {
            builder.setInitialDelay(delayMs, TimeUnit.MILLISECONDS)
        }
        workGateway.enqueueUnique(
            DOWNLOAD_ENGINE_WORK_NAME,
            policy,
            builder.build(),
        )
    }

    private fun enqueueIntentWork(policy: ExistingWorkPolicy = ExistingWorkPolicy.KEEP) {
        val request =
            OneTimeWorkRequestBuilder<DownloadIntentWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
        workGateway.enqueueUnique(
            DOWNLOAD_INTENT_WORK_NAME,
            policy,
            request,
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 单任务执行
    // ---------------------------------------------------------------------------------------------

    private suspend fun executeTask(source: FindroidSourceDto) {
        val job = coroutineContext[Job]
        if (job != null) {
            val running = activeJobs.putIfAbsent(source.id, job)
            if (running != null && running !== job) return
        }
        val meter = DownloadSpeedMeter()
        var lastPersistAt = 0L
        try {
            if (!workerAccepts(source, DownloadLifecycleTransition.PROGRESS)) return
            val persistedOrigin = persistedOriginForSource(source)
            val persistedTarget = File(source.path)
            val finalFile = DownloadCompletionCommitRules.finalFile(persistedTarget)
            val target =
                if (persistedTarget.path.endsWith(".download")) persistedTarget
                else File(finalFile.path + ".download")
            if (
                DownloadCompletionCommitRules.hasInterruptedFinalization(
                    partial = target,
                    finalFile = finalFile,
                    sourceId = source.id,
                    generation = source.taskGeneration,
                )
            ) {
                val item =
                    findItem(source.itemId, source.id, persistedOrigin)
                        ?: throw DownloadHttpException(
                            DownloadFailureReason.FILE_ERROR,
                            "恢复完成副作用时媒体条目缺失",
                        )
                val mediaSource = resolveRemoteSource(item, source.id, persistedOrigin)
                recoverInterruptedCompletion(
                    source,
                    target,
                    finalFile,
                    item,
                    mediaSource,
                    persistedOrigin,
                )
                return
            }
            val item =
                findItem(source.itemId, source.id, persistedOrigin)
                    ?: throw DownloadHttpException(
                        DownloadFailureReason.FILE_ERROR,
                        "任务对应的媒体条目缺失",
                    )
            val mediaSource = resolveRemoteSource(item, source.id, persistedOrigin)
            val fileExists = target.isFile
            val offset =
                DownloadTaskRules.initialOffset(
                    downloadedBytes = source.downloadedBytes,
                    fileExists = fileExists,
                    fileLength = if (fileExists) target.length() else 0L,
                )
            if (!networkPolicyAllows()) {
                throw DownloadHttpException(
                    DownloadFailureReason.NETWORK_UNAVAILABLE,
                    "当前网络不允许下载（移动数据 / 漫游开关）",
                )
            }

            val totalBytes = mediaSource.size.takeIf { it > 0L } ?: source.totalBytes
            val requiredBytes = (totalBytes - offset).coerceAtLeast(0L)
            if (totalBytes > 0L && requiredBytes > 0L) {
                // W76-B9：首次下载（新装 / 清数据）时 downloads 目录尚不存在，
                // StatFs(不存在路径) 会抛 IllegalArgumentException；先建父目录，必要时回落 filesDir。
                val statDirectory = DownloadStorageRules.resolveStatPath(target, context.filesDir)
                val available = availableBytes(statDirectory)
                if (available < requiredBytes) {
                    throw DownloadHttpException(
                        DownloadFailureReason.STORAGE_INSUFFICIENT,
                        "存储空间不足：需要 ${Formatter.formatFileSize(context, requiredBytes)}，可用 ${Formatter.formatFileSize(context, available)}",
                    )
                }
            }

            val activated =
                lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
                    runtime.update {
                        it +
                            (source.id to
                                TaskRuntime(
                                    name = itemName(item, source.name),
                                    downloadedBytes = offset,
                                    totalBytes = totalBytes,
                                    speedBytesPerSecond = 0L,
                                    etaSeconds = null,
                                    validator = source.resumeValidator,
                                ))
                    }
                }
            if (activated == null) {
                throw CancellationException("下载 claim 已被新代次取代")
            }
            updateForegroundNotificationNow()

            // W57 限速：每次任务启动时读取偏好；运行中的任务不打断（新任务 / 重试立即生效）。
            val speedLimitBytesPerSecond =
                DownloadSpeedLimitRules.bytesPerSecond(
                    appPreferences.getValue(appPreferences.downloadSpeedLimitMbps)
                )
            val revalidatedOrigin = persistedOriginForSource(source)
            if (revalidatedOrigin != persistedOrigin) {
                throw DownloadHttpException(
                    DownloadFailureReason.SERVER_ERROR,
                    "下载 sidecar 在解析与 transfer 之间发生变化：${source.id}",
                )
            }
            val transferCredentials =
                credentialsForSource(source.itemId, source.id, persistedOrigin)
            val result =
                downloadTransfer.download(
                    DownloadTransferRequest(
                        url = mediaSource.path,
                        token = transferCredentials.accessToken,
                        baseUrl = transferCredentials.baseUrl,
                        target = target,
                        existingBytes = offset,
                        validator = source.resumeValidator,
                        expectedTotalBytes = totalBytes,
                        speedLimitBytesPerSecond = speedLimitBytesPerSecond,
                        onProgress = { downloaded, total, validator, _ ->
                            val accepted =
                                lifecycleControl.withCurrentClaim(
                                    source.id,
                                    source.taskGeneration,
                                ) {
                                    meter.onProgress(downloaded)
                                    val eta = meter.etaSeconds(total, downloaded)
                                    runtime.update {
                                        it +
                                            (source.id to
                                                TaskRuntime(
                                                    name = itemName(item, source.name),
                                                    downloadedBytes = downloaded,
                                                    totalBytes = total,
                                                    speedBytesPerSecond =
                                                        meter.speedBytesPerSecond(),
                                                    etaSeconds = eta,
                                                    validator = validator,
                                                ))
                                    }
                                    val now = System.currentTimeMillis()
                                    if (now - lastPersistAt >= PERSIST_INTERVAL_MS) {
                                        lastPersistAt = now
                                        runCatching {
                                            database.setSourceProgressIfCurrent(
                                                source.id,
                                                source.taskGeneration,
                                                downloaded,
                                                total,
                                                now,
                                            )
                                        }
                                            .onFailure { Timber.w(it, "持久化下载进度失败 ${source.id}") }
                                        updateForegroundNotificationNow()
                                    }
                                }
                            if (accepted == null) {
                                throw CancellationException("下载 claim 已被取消、删除或恢复")
                            }
                        },
                    )
                )
            completeTask(source, item, mediaSource, target, result, persistedOrigin)
        } catch (cancellation: CancellationException) {
            // 取消（暂停 / 删除 / worker 停止）：清理写库需要 NonCancellable，否则会被立刻再次取消。
            withContext(NonCancellable) { handleTaskCancellation(source) }
        } catch (http: DownloadHttpException) {
            handleTaskFailure(source, http)
        } catch (error: Exception) {
            // W76-Q2：先按异常类型判定到具体原因；真未知才落 UNKNOWN。B9 留痕保留（release 无 Timber 时
            // 至少 logcat 可查 cause），但不再一律收成 UNKNOWN。
            val reason = DownloadFailureClassifier.classify(error)
            Timber.w(error, "下载任务异常（%s）：%s", reason, source.id)
            handleTaskFailure(
                source,
                DownloadHttpException(reason, error.message, error),
            )
        } finally {
            if (job != null) activeJobs.remove(source.id, job)
            try {
                withContext(NonCancellable) {
                    lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
                        runtime.update { it - source.id }
                        lastNotificationAt = 0L
                        updateForegroundNotificationNow()
                    }
                }
            } finally {
                lifecycleControl.releaseClaim(source.id, source.taskGeneration)
            }
        }
    }

    private suspend fun workerAccepts(
        source: FindroidSourceDto,
        transition: DownloadLifecycleTransition,
    ): Boolean {
        val persisted = database.getSource(source.id) ?: return false
        val status = persisted.taskStatus.toTaskStatus() ?: return false
        return DownloadLifecycleRules.accepts(
            claim =
                DownloadLifecycleRules.claim(
                    sourceId = source.id,
                    runningGeneration = source.taskGeneration,
                ),
            current =
                DownloadLifecycleState(
                    status = status,
                    generation = persisted.taskGeneration,
                ),
            transition = transition,
        )
    }

    private fun hasInterruptedFinalization(source: FindroidSourceDto): Boolean {
        val persistedTarget = File(source.path)
        val finalFile = DownloadCompletionCommitRules.finalFile(persistedTarget)
        val partial =
            if (persistedTarget.path.endsWith(".download")) persistedTarget
            else File(finalFile.path + ".download")
        return DownloadCompletionCommitRules.hasInterruptedFinalization(
            partial = partial,
            finalFile = finalFile,
            sourceId = source.id,
            generation = source.taskGeneration,
        )
    }

    private suspend fun recoverInterruptedCompletion(
        source: FindroidSourceDto,
        partial: File,
        finalFile: File,
        item: FindroidItem,
        mediaSource: FindroidSource,
        persistedOrigin: PersistedOriginResolution,
    ) {
        val now = System.currentTimeMillis()
        val downloadedBytes = finalFile.length()
        val totalBytes = source.totalBytes.takeIf { it > 0L } ?: downloadedBytes
        lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
            val commit =
                DownloadCompletionCommitRules.commitFinalized(
                    partial = partial,
                    finalFile = finalFile,
                    canStart = { workerAccepts(source, DownloadLifecycleTransition.COMPLETION) },
                    publishPath = {
                        database.publishSourcePathIfCurrent(
                            id = source.id,
                            generation = source.taskGeneration,
                            path = finalFile.path,
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            validator = source.resumeValidator,
                            updatedAt = now,
                        )
                    },
                    onFinalized = {
                        completeCommittedEffects(
                            source = source,
                            item = item,
                            mediaSource = mediaSource,
                            finalFile = finalFile,
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            persistedOrigin = persistedOrigin,
                        )
                    },
                    completeState = {
                        database.completeSourceIfCurrent(
                            id = source.id,
                            generation = source.taskGeneration,
                            path = finalFile.path,
                            downloadedBytes = downloadedBytes,
                            totalBytes = totalBytes,
                            validator = source.resumeValidator,
                            updatedAt = now,
                        )
                    },
                    sourceId = source.id,
                    generation = source.taskGeneration,
                )
            if (commit == DownloadCompletionCommit.COMMITTED) {
                publishCompleted(source, finalFile, downloadedBytes, totalBytes)
            }
            if (commit == DownloadCompletionCommit.RENAME_FAILED) {
                val updated =
                    database.setSourceTaskStatusIfCurrent(
                        source.id,
                        source.taskGeneration,
                        DownloadTaskStatus.FAILED.name,
                        DownloadFailureReason.FILE_ERROR.name,
                        now,
                    )
                if (updated > 0) notifyQueueChanged()
            }
        }
    }

    /**
     * 在线完成与 witness 恢复共用的提交后集合。
     *
     * 每项都按同一 source/generation 执行；外置流使用确定性 id、元数据写入可覆盖、图片工作按代次去重。全部成功才允许删除 witness 并发布完成通知。
     */
    private suspend fun completeCommittedEffects(
        source: FindroidSourceDto,
        item: FindroidItem,
        mediaSource: FindroidSource,
        finalFile: File,
        downloadedBytes: Long,
        totalBytes: Long,
        persistedOrigin: PersistedOriginResolution,
    ) {
        val frozenOrigin = frozenOriginForSource(item, persistedOrigin)
        val completionOrigin =
            frozenOrigin?.toJellyfinOriginOrNull()
                ?: if (frozenOrigin == null) {
                    null
                } else {
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载 sidecar 来源身份不完整：${item.id}/${source.id}",
                    )
                }
        val finalization =
            withContext(NonCancellable) {
                DownloadPostCommitRules.finalize(
                    listOf(
                        DownloadPostCommitTask(DownloadPostCommitEffect.SNAPSHOT) {
                            persistItemSnapshot(
                                item,
                                frozenOrigin,
                                completionOrigin,
                            )
                        },
                        DownloadPostCommitTask(DownloadPostCommitEffect.MEDIA_STREAMS) {
                            persistDownloadedMediaStreams(mediaSource, finalFile.path) { mediaStream
                                ->
                                database.insertMediaStream(mediaStream)
                            }
                        },
                        DownloadPostCommitTask(DownloadPostCommitEffect.EXTERNAL_STREAMS) {
                            downloadExternalMediaStreams(
                                item = item,
                                source = mediaSource,
                                storageIndex = storageIndexFor(source.path),
                                generation = source.taskGeneration,
                                persistedOrigin = persistedOrigin,
                            )
                        },
                        DownloadPostCommitTask(DownloadPostCommitEffect.SEGMENTS) {
                            segmentsForCompletion(item.id, completionOrigin).forEach {
                                database.insertSegment(it.toFindroidSegmentsDto(item.id))
                            }
                        },
                        DownloadPostCommitTask(DownloadPostCommitEffect.TRICKPLAY) {
                            if (item is FindroidSources) {
                                item.trickplayInfo?.get(mediaSource.id)?.let { trickplay ->
                                    downloadTrickplayData(
                                        item.id,
                                        mediaSource.id,
                                        trickplay,
                                        completionOrigin,
                                    )
                                }
                            }
                        },
                        DownloadPostCommitTask(DownloadPostCommitEffect.IMAGES) {
                            startImagesDownloader(item, source.id, source.taskGeneration)
                        },
                    )
                )
            }
        if (!finalization.isComplete) {
            deferPostCommitFinalization(source, finalization)
            throw DownloadPostCommitIncompleteException(finalization)
        }

        Timber.i("下载完成：%s（%d 字节）", source.name, downloadedBytes)
    }

    private suspend fun publishCompleted(
        source: FindroidSourceDto,
        finalFile: File,
        downloadedBytes: Long,
        totalBytes: Long,
    ) {
        notifyQueueChanged()
        if (appPreferences.getValue(appPreferences.downloadCompleteNotification)) {
            notifications.notifyCompleted(
                buildTask(
                    source.copy(path = finalFile.path),
                    status = DownloadTaskStatus.COMPLETED,
                    downloadedBytes = downloadedBytes,
                    totalBytes = totalBytes,
                )
            )
        }
    }

    private suspend fun deferPostCommitFinalization(
        source: FindroidSourceDto,
        result: DownloadPostCommitResult,
    ) {
        val failure = result.failures.first()
        val now = System.currentTimeMillis()
        val reason =
            DownloadFailureClassifier.classify(failure.error).let {
                if (it == DownloadFailureReason.NETWORK_UNAVAILABLE) it
                else DownloadFailureReason.SERVER_ERROR
            }
        val retryCount = (database.getSource(source.id)?.retryCount ?: source.retryCount) + 1
        val delayMs = DownloadTaskRules.backoffDelayMs(retryCount)
        val updated =
            database.setSourceTaskStatusIfCurrent(
                source.id,
                source.taskGeneration,
                DownloadTaskStatus.PENDING.name,
                reason.name,
                now,
            )
        if (updated <= 0) return
        database.setSourceRetryIfCurrent(
            source.id,
            source.taskGeneration,
            retryCount,
            now + delayMs,
            now,
        )
        notifyQueueChanged()
        Timber.w(
            failure.error,
            "下载提交后副作用未完成（%s，第 %d 项，第 %d 次，%d ms 后重试）：%s",
            failure.effect,
            result.failures.size,
            retryCount,
            delayMs,
            source.name,
        )
    }

    private suspend fun writeFailureIfCurrent(
        sourceId: String,
        generation: Long,
        status: String,
        reason: String,
        now: Long,
    ): Int =
        database.setSourceTaskStatusIfCurrent(
            id = sourceId,
            generation = generation,
            status = status,
            failureReason = reason,
            updatedAt = now,
        )

    private suspend fun completeTask(
        source: FindroidSourceDto,
        item: FindroidItem,
        mediaSource: FindroidSource,
        partial: File,
        result: DownloadAttemptResult,
        persistedOrigin: PersistedOriginResolution,
    ) {
        val finalFile = DownloadCompletionCommitRules.finalFile(partial)
        val now = System.currentTimeMillis()
        lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
            if (!workerAccepts(source, DownloadLifecycleTransition.COMPLETION)) {
                return@withCurrentClaim
            }
            val commit =
                DownloadCompletionCommitRules.commitFinalized(
                    partial = partial,
                    finalFile = finalFile,
                    canStart = { true },
                    publishPath = {
                        database.publishSourcePathIfCurrent(
                            id = source.id,
                            generation = source.taskGeneration,
                            path = finalFile.path,
                            downloadedBytes = result.downloadedBytes,
                            totalBytes = result.totalBytes,
                            validator = result.validator,
                            updatedAt = now,
                        )
                    },
                    onFinalized = {
                        completeCommittedEffects(
                            source = source,
                            item = item,
                            mediaSource = mediaSource,
                            finalFile = finalFile,
                            downloadedBytes = result.downloadedBytes,
                            totalBytes = result.totalBytes,
                            persistedOrigin = persistedOrigin,
                        )
                    },
                    completeState = {
                        database.completeSourceIfCurrent(
                            id = source.id,
                            generation = source.taskGeneration,
                            path = finalFile.path,
                            downloadedBytes = result.downloadedBytes,
                            totalBytes = result.totalBytes,
                            validator = result.validator,
                            updatedAt = now,
                        )
                    },
                    sourceId = source.id,
                    generation = source.taskGeneration,
                )
            if (commit == DownloadCompletionCommit.COMMITTED) {
                publishCompleted(source, finalFile, result.downloadedBytes, result.totalBytes)
            }
            if (commit != DownloadCompletionCommit.RENAME_FAILED) return@withCurrentClaim
            val updated =
                database.setSourceTaskStatusIfCurrent(
                    source.id,
                    source.taskGeneration,
                    DownloadTaskStatus.FAILED.name,
                    DownloadFailureReason.FILE_ERROR.name,
                    now,
                )
            if (updated > 0) {
                notifyQueueChanged()
                notifications.notifyFailed(
                    buildTask(
                        source,
                        status = DownloadTaskStatus.FAILED,
                        failureReason = DownloadFailureReason.FILE_ERROR,
                        downloadedBytes = result.downloadedBytes,
                        totalBytes = result.totalBytes,
                    )
                )
            }
        }
    }

    private suspend fun handleTaskCancellation(source: FindroidSourceDto) {
        lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
            handleCurrentTaskCancellation(source)
        }
    }

    private suspend fun handleCurrentTaskCancellation(source: FindroidSourceDto) {
        val now = System.currentTimeMillis()
        val persisted = database.getSource(source.id)
        val status = persisted?.taskStatus.toTaskStatus()
        val bytes =
            runtime.value[source.id]?.downloadedBytes
                ?: persisted?.downloadedBytes
                ?: partialFileSize(source.path)
        if (
            status == DownloadTaskStatus.PAUSED ||
                status == DownloadTaskStatus.FAILED ||
                status == DownloadTaskStatus.COMPLETED ||
                status == DownloadTaskStatus.DELETING
        ) {
            return
        }
        // 进程 / worker 中断：保留残片，回到等待调度，由下次 worker 续传。
        runCatching {
            database.setSourceProgressIfCurrent(
                source.id,
                source.taskGeneration,
                bytes,
                persisted?.totalBytes ?: 0L,
                now,
            )
            database.setSourceTaskStatusIfCurrent(
                source.id,
                source.taskGeneration,
                DownloadTaskStatus.PENDING.name,
                null,
                now,
            )
        }
    }

    private suspend fun handleTaskFailure(
        source: FindroidSourceDto,
        failure: DownloadHttpException,
    ) {
        lifecycleControl.withCurrentClaim(source.id, source.taskGeneration) {
            if (workerAccepts(source, DownloadLifecycleTransition.FAILURE)) {
                handleCurrentTaskFailure(source, failure)
            }
        }
    }

    private suspend fun handleCurrentTaskFailure(
        source: FindroidSourceDto,
        failure: DownloadHttpException,
    ) {
        val now = System.currentTimeMillis()
        val reason = failure.reason
        val retryCount = (database.getSource(source.id)?.retryCount ?: source.retryCount) + 1
        val retryable =
            DownloadTaskRules.isAutoRetryEligible(
                status = DownloadTaskStatus.FAILED,
                failureReason = reason,
                retryCount = retryCount,
            )
        if (reason == DownloadFailureReason.CANNOT_RESUME) {
            // 残片不可续：清掉残片，下一次从头安全重下。
            deletePartialArtifacts(source.path)
            runCatching {
                database.setSourceProgressIfCurrent(
                    source.id,
                    source.taskGeneration,
                    0L,
                    source.totalBytes,
                    now,
                )
            }
        }
        if (retryable) {
            /*
             * 断网时不用长退避：下一次 worker 直接带 CONNECTED 约束等待网络恢复，恢复即续传；
             * 仅在「网络可用但仍失败」（超时 / 服务端错误 / 计费策略拦截）时叠加指数退避。
             */
            val offline =
                reason == DownloadFailureReason.NETWORK_UNAVAILABLE && !hasValidatedInternet()
            val delayMs = if (offline) 0L else DownloadTaskRules.backoffDelayMs(retryCount)
            if (
                writeFailureIfCurrent(
                    source.id,
                    source.taskGeneration,
                    DownloadTaskStatus.PENDING.name,
                    reason.name,
                    now,
                ) <= 0
            ) {
                return
            }
            database.setSourceRetryIfCurrent(
                source.id,
                source.taskGeneration,
                retryCount,
                now + delayMs,
                now,
            )
            Timber.i(
                failure,
                "下载失败将自动重试（%s，第 %d 次，%d ms 后）：%s",
                reason,
                retryCount,
                delayMs,
                source.name,
            )
        } else {
            val updated =
                writeFailureIfCurrent(
                    source.id,
                    source.taskGeneration,
                    DownloadTaskStatus.FAILED.name,
                    reason.name,
                    now,
                )
            if (updated <= 0) return
            database.setSourceRetryIfCurrent(
                source.id,
                source.taskGeneration,
                retryCount,
                0L,
                now,
            )
            // W63：进入终态失败——角标即时去掉该活动任务。
            notifyQueueChanged()
            Timber.w(failure, "下载失败（%s）：%s", reason, source.name)
            notifications.notifyFailed(
                buildTask(
                    source,
                    status = DownloadTaskStatus.FAILED,
                    failureReason = reason,
                    downloadedBytes =
                        runtime.value[source.id]?.downloadedBytes ?: source.downloadedBytes,
                    totalBytes = runtime.value[source.id]?.totalBytes ?: source.totalBytes,
                )
            )
        }
    }

    // ---------------------------------------------------------------------------------------------
    // 暂停 / 恢复 / 重试 / 删除
    // ---------------------------------------------------------------------------------------------

    override suspend fun pauseTask(task: DownloadTask): Boolean =
        pauseTaskAtGeneration(task.sourceId, task.taskGeneration)

    override suspend fun pauseTaskById(sourceId: String): Boolean =
        withContext(Dispatchers.IO) {
            val source = database.getSource(sourceId) ?: return@withContext false
            pauseTaskAtGeneration(sourceId, source.taskGeneration)
        }

    private suspend fun pauseTaskAtGeneration(
        sourceId: String,
        expectedGeneration: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val paused =
                lifecycleControl.withCommand(sourceId, expectedGeneration) {
                    val row =
                        database.beginSourcePause(
                            sourceId,
                            expectedGeneration,
                            System.currentTimeMillis(),
                        )
                    DownloadSourceCommandResult(row, row?.taskGeneration)
                } ?: return@withContext false

            val bytes =
                runtime.value[sourceId]?.downloadedBytes
                    ?: paused.downloadedBytes.takeIf { it > 0L }
                    ?: partialFileSize(paused.path)
            val job = activeJobs[sourceId]
            job?.cancel(CancellationException("用户暂停下载"))
            job?.join()
            lifecycleControl.withCurrentGeneration(sourceId, paused.taskGeneration) {
                database.setSourceProgressIfCurrent(
                    sourceId,
                    paused.taskGeneration,
                    bytes,
                    paused.totalBytes,
                    System.currentTimeMillis(),
                )
                runtime.update { it - sourceId }
                updateForegroundNotificationNow()
                notifyQueueChanged()
            }
            true
        }

    override suspend fun resumeTask(task: DownloadTask): Pair<Long, UiText?> =
        withContext(Dispatchers.IO) {
            val source = database.getSource(task.sourceId) ?: return@withContext Pair(-1L, null)
            when (
                DownloadLifecycleRules.resumeDecision(
                    source.taskStatus.toTaskStatus() ?: return@withContext Pair(-1L, null)
                )
            ) {
                DownloadResumeDecision.REUSE -> {
                    val sameOrImmediate =
                        source.taskGeneration == task.taskGeneration ||
                            source.taskGeneration ==
                                DownloadLifecycleRules.nextGeneration(task.taskGeneration)
                    return@withContext if (sameOrImmediate) {
                        Pair(source.downloadId ?: downloadTaskHandle(source.id), null)
                    } else {
                        Pair(-1L, null)
                    }
                }
                DownloadResumeDecision.REJECT -> return@withContext Pair(-1L, null)
                DownloadResumeDecision.RESUME -> Unit
            }
            val resumed =
                lifecycleControl.withCommand(task.sourceId, task.taskGeneration) {
                    val row =
                        database.beginSourceResume(
                            task.sourceId,
                            task.taskGeneration,
                            System.currentTimeMillis(),
                        )
                    DownloadSourceCommandResult(row, row?.taskGeneration)
                } ?: return@withContext Pair(-1L, null)
            lifecycleControl.withCurrentGeneration(task.sourceId, resumed.taskGeneration) {
                queuePump.kick()
                ensureEngineRunning(forceStart = true)
                updateForegroundNotificationNow()
                notifyQueueChanged()
            }
            Pair(resumed.downloadId ?: downloadTaskHandle(resumed.id), null)
        }

    override suspend fun resumeTaskById(sourceId: String): Boolean {
        val task =
            refreshDownloadTasks().firstOrNull { candidate -> candidate.sourceId == sourceId }
                ?: return false
        return resumeTask(task).first >= 0L
    }

    override suspend fun retryTask(task: DownloadTask): Pair<Long, UiText?> =
        withContext(Dispatchers.IO) {
            if (task.sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
                val now = System.currentTimeMillis()
                return@withContext itemMutationLock(task.itemId).withLock {
                    if (
                        database.retryDownloadIntent(
                            task.itemId,
                            task.taskGeneration,
                            now,
                        ) > 0
                    ) {
                        launchReceivedIntentProcessor()
                        notifyQueueChanged()
                        Pair(downloadTaskHandle(task.sourceId), null)
                    } else {
                        Pair(-1L, null)
                    }
                }
            }
            val current = database.getSource(task.sourceId) ?: return@withContext Pair(-1L, null)
            val status = current.taskStatus.toTaskStatus()
            if (status == DownloadTaskStatus.PENDING || status == DownloadTaskStatus.RUNNING) {
                val sameOrImmediate =
                    current.taskGeneration == task.taskGeneration ||
                        current.taskGeneration ==
                            DownloadLifecycleRules.nextGeneration(task.taskGeneration)
                return@withContext if (sameOrImmediate) {
                    currentRetryHandle(task.sourceId)
                } else {
                    Pair(-1L, null)
                }
            }
            if (status != DownloadTaskStatus.FAILED) {
                return@withContext Pair(-1L, null)
            }
            val retried =
                lifecycleControl.withCommand(task.sourceId, task.taskGeneration) {
                    val now = System.currentTimeMillis()
                    val latest = database.getSource(task.sourceId)
                    if (latest != null && hasInterruptedFinalization(latest)) {
                        val updated =
                            database.setSourceTaskStatusIfCurrent(
                                task.sourceId,
                                task.taskGeneration,
                                DownloadTaskStatus.PENDING.name,
                                null,
                                now,
                            )
                        if (updated > 0) {
                            database.setSourceRetryIfCurrent(
                                task.sourceId,
                                task.taskGeneration,
                                0,
                                0L,
                                now,
                            )
                        }
                        DownloadSourceCommandResult(
                            latest
                                .copy(
                                    taskStatus = DownloadTaskStatus.PENDING.name,
                                    failureReason = null,
                                    retryCount = 0,
                                    nextRetryAt = 0L,
                                    updatedAt = now,
                                )
                                .takeIf { updated > 0 },
                            latest.taskGeneration.takeIf { updated > 0 },
                        )
                    } else {
                        val row =
                            database.beginSourceRetry(
                                task.sourceId,
                                task.taskGeneration,
                                now,
                            )
                        DownloadSourceCommandResult(row, row?.taskGeneration)
                    }
                } ?: return@withContext Pair(-1L, null)
            lifecycleControl.withCurrentGeneration(task.sourceId, retried.taskGeneration) {
                ensureEngineRunning(forceStart = true)
                notifyQueueChanged()
            }
            Pair(retried.downloadId ?: downloadTaskHandle(retried.id), null)
        }

    /** stale UI 显示 FAILED、但实际 worker 已 PENDING/RUNNING 时，重试是幂等复用而不是打断 worker。 */
    private suspend fun currentRetryHandle(sourceId: String): Pair<Long, UiText?> {
        val current = database.getSource(sourceId) ?: return Pair(-1L, null)
        val status = current.taskStatus.toTaskStatus()
        return if (status == DownloadTaskStatus.PENDING || status == DownloadTaskStatus.RUNNING) {
            ensureEngineRunning(forceStart = true)
            Pair(current.downloadId ?: downloadTaskHandle(current.id), null)
        } else {
            Pair(-1L, null)
        }
    }

    override suspend fun deleteTask(task: DownloadTask): Boolean =
        if (task.sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
            deleteIntentAtGeneration(task.itemId, task.taskGeneration)
        } else {
            deleteTaskAtGeneration(task.sourceId, task.taskGeneration)
        }

    override suspend fun cancelTask(task: DownloadTask): Boolean =
        if (task.sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
            cancelIntentAtGeneration(task.itemId, task.taskGeneration)
        } else {
            cancelTaskAtGeneration(task.sourceId, task.taskGeneration)
        }

    override suspend fun cancelTaskById(sourceId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
                val itemId = sourceId.removePrefix(INTENT_SOURCE_PREFIX).let(UUID::fromString)
                val current = database.getDownloadIntent(itemId) ?: return@withContext true
                return@withContext cancelIntentAtGeneration(itemId, current.taskGeneration)
            }
            val source = database.getSource(sourceId) ?: return@withContext false
            cancelTaskAtGeneration(sourceId, source.taskGeneration)
        }

    private suspend fun cancelIntentAtGeneration(
        itemId: UUID,
        expectedGeneration: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val mutation =
                itemMutationLock(itemId).withLock {
                    val cancelled =
                        intentMutations.cancel(
                            itemId,
                            expectedGeneration,
                            System.currentTimeMillis(),
                        ) ?: return@withLock null
                    // 代次 CAS 成功后立即冻结旧代 source 所有权；锁外不得重新按 itemId 枚举。
                    cancelled to
                        database.getSources(itemId).map { source ->
                            DownloadIntentSourceSnapshot(
                                id = source.id,
                                generation = source.taskGeneration,
                            )
                        }
                } ?: return@withContext false
            val (cancelled, sources) = mutation
            notifyQueueChanged()
            // source-operation 必须在 item lock 外获取；CAS 已推进代次，迟到 resolver 不能再插 source。
            val sourcesCancelled = cancelIntentSources(sources)
            cancelled.status == "FAILED" && sourcesCancelled
        }

    /**
     * intent cancel 只处理 item lock 内冻结的 source 快照。
     *
     * 每个 child 都尝试取消；拒绝或异常均保留为未确认失败，不能把父 intent 的 CAS 成功当成完整取消。
     */
    private suspend fun cancelIntentSources(sources: List<DownloadIntentSourceSnapshot>): Boolean {
        var allConfirmed = true
        sources
            .distinctBy { it.id }
            .forEach { source ->
                try {
                    if (!cancelTaskAtGeneration(source.id, source.generation)) {
                        allConfirmed = false
                        Timber.w(
                            "下载意图的旧 source 取消未确认：%s/%d",
                            source.id,
                            source.generation,
                        )
                    }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    allConfirmed = false
                    Timber.w(error, "下载意图的旧 source 取消失败：%s", source.id)
                }
            }
        return allConfirmed
    }

    private suspend fun cancelTaskAtGeneration(
        sourceId: String,
        expectedGeneration: Long,
    ): Boolean =
        withContext(Dispatchers.IO) {
            val cancelled =
                lifecycleControl.withCommand(sourceId, expectedGeneration) {
                    val row =
                        database.beginSourceCancellation(
                            sourceId,
                            expectedGeneration,
                            System.currentTimeMillis(),
                        )
                    DownloadSourceCommandResult(row, row?.taskGeneration)
                } ?: return@withContext false

            val job = activeJobs[sourceId]
            job?.cancel(CancellationException("用户取消下载"))
            job?.join()
            lifecycleControl.withCurrentGeneration(sourceId, cancelled.taskGeneration) {
                runtime.update { it - sourceId }
                updateForegroundNotificationNow()
                notifyQueueChanged()
            }
            cancelled.taskStatus.toTaskStatus() == DownloadTaskStatus.FAILED
        }

    override suspend fun deleteTaskById(sourceId: String): Boolean =
        withContext(Dispatchers.IO) {
            if (sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
                val itemId = sourceId.removePrefix(INTENT_SOURCE_PREFIX).let(UUID::fromString)
                val current = database.getDownloadIntent(itemId) ?: return@withContext true
                return@withContext deleteIntentAtGeneration(itemId, current.taskGeneration)
            }
            lifecycleControl.withSourceOperation(sourceId) {
                val existing = database.getSource(sourceId) ?: return@withSourceOperation true
                deleteTaskAtGenerationSerialized(sourceId, existing.taskGeneration)
            }
        }

    private suspend fun deleteIntentAtGeneration(
        itemId: UUID,
        expectedGeneration: Long,
        resumeOwnedGeneration: Boolean = false,
        intentOwnershipToken: String? = null,
        beforeDeleteFence: suspend (Long) -> Unit = {},
    ): Boolean =
        withContext(Dispatchers.IO) {
            val mutation =
                itemMutationLock(itemId).withLock {
                    val current = database.getDownloadIntent(itemId) ?: return@withLock null
                    val ownedDeletionCommitted =
                        resumeOwnedGeneration &&
                            intentOwnershipToken != null &&
                            current.taskGeneration == expectedGeneration &&
                            current.status == DownloadIntentStatus.FAILED.name &&
                            current.failureReason == DownloadFailureReason.CANCELLED.name &&
                            current.failureDetail ==
                                intentDeletionCasOwnershipDetail(
                                    expectedGeneration,
                                    intentOwnershipToken,
                                )
                    val ownedBeforeFence =
                        resumeOwnedGeneration &&
                            intentOwnershipToken != null &&
                            expectedGeneration == current.taskGeneration + 1L
                    if (
                        if (resumeOwnedGeneration) {
                            !ownedDeletionCommitted && !ownedBeforeFence
                        } else {
                            current.taskGeneration != expectedGeneration
                        }
                    ) {
                        return@withLock null
                    }
                    val cancelled =
                        if (ownedDeletionCommitted) {
                            current
                        } else {
                            beforeDeleteFence(current.taskGeneration + 1L)
                            intentMutations.delete(
                                itemId,
                                current.taskGeneration,
                                System.currentTimeMillis(),
                                intentOwnershipToken?.let { token ->
                                    intentDeletionCasOwnershipDetail(
                                        current.taskGeneration + 1L,
                                        token,
                                    )
                                },
                            ) ?: return@withLock null
                        }
                    // delete 与 cancel 共用同一快照边界：旧操作只能处理旧代已存在的 child。
                    cancelled to
                        database.getSources(itemId).map { source ->
                            DownloadIntentSourceSnapshot(
                                id = source.id,
                                generation = source.taskGeneration,
                            )
                        }
                } ?: return@withContext false
            val (cancelled, sources) = mutation
            try {
                val result =
                    DownloadIntentDeletionRules.deleteAllOrReport(
                        sourceIds = sources.map { source -> source.id },
                        deleteSource = { childSourceId ->
                            val frozen =
                                sources.firstOrNull { source -> source.id == childSourceId }
                                    ?: return@deleteAllOrReport false
                            deleteTaskAtGeneration(frozen.id, frozen.generation)
                        },
                        deleteIntent = {
                            val pendingIdentities =
                                sidecar
                                    .allRecords()
                                    .requireComplete()
                                    .filter {
                                        it.kind == DownloadMediaKind.MUSIC &&
                                            it.itemId == itemId.toString() &&
                                            it.sourceId.isNullOrBlank()
                                    }
                                    .map { it.canonicalIdentity() }
                                    .distinct()
                            var removalsConfirmed = true
                            pendingIdentities.forEach { identity ->
                                if (!sidecar.remove(identity)) {
                                    removalsConfirmed = false
                                }
                            }
                            val identitiesAbsent =
                                sidecar.allRecords().requireComplete().none {
                                    it.canonicalIdentity() in pendingIdentities
                                }
                            removalsConfirmed &&
                                identitiesAbsent &&
                                (database.deleteDownloadIntentIfCurrent(
                                    itemId = itemId,
                                    taskGeneration = cancelled.taskGeneration,
                                ) > 0 || database.getDownloadIntent(itemId) == null)
                        },
                    )
                result.confirmed
            } finally {
                notifyQueueChanged()
            }
        }

    private suspend fun deleteTaskAtGeneration(
        sourceId: String,
        expectedGeneration: Long,
    ): Boolean =
        lifecycleControl.withSourceOperation(sourceId) {
            deleteTaskAtGenerationSerialized(sourceId, expectedGeneration)
        }

    private suspend fun deleteTaskAtGenerationSerialized(
        sourceId: String,
        expectedGeneration: Long,
        knownItem: FindroidItem? = null,
        beforeDeleteFence: suspend (Long) -> Unit = {},
    ): Boolean =
        withContext(Dispatchers.IO) {
            val current = database.getSource(sourceId) ?: return@withContext true
            if (current.taskGeneration != expectedGeneration) {
                currentDownloadDeleteTraceHandle(sourceId)
                    .safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D3_ROOM_DELETING_COMMITTED,
                            result = DownloadDeleteTraceResult.SUPERSEDED,
                            error = DownloadDeleteTraceError.CAS,
                            sourceId = sourceId,
                            generation = expectedGeneration,
                        )
                    )
                return@withContext false
            }
            val resumeAlreadyDeleting =
                current.taskStatus.toTaskStatus() == DownloadTaskStatus.DELETING
            val source =
                if (resumeAlreadyDeleting) {
                    lifecycleControl.withPersistedGeneration(sourceId, expectedGeneration) {
                        current
                    }
                } else {
                    lifecycleControl.withCommand(sourceId, expectedGeneration) {
                        beforeDeleteFence(expectedGeneration + 1L)
                        val row =
                            database.beginSourceDeletion(
                                sourceId,
                                expectedGeneration,
                                System.currentTimeMillis(),
                            )
                        DownloadSourceCommandResult(row, row?.taskGeneration)
                    }
                }
                    ?: run {
                        currentDownloadDeleteTraceHandle(sourceId)
                            .safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D3_ROOM_DELETING_COMMITTED,
                                    result = DownloadDeleteTraceResult.SUPERSEDED,
                                    error = DownloadDeleteTraceError.CAS,
                                    sourceId = sourceId,
                                    generation = expectedGeneration,
                                )
                            )
                        return@withContext false
                    }

            val trace = currentDownloadDeleteTraceHandle(sourceId)
            trace.safeBindSource(sourceId, source.taskGeneration)
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase =
                        if (resumeAlreadyDeleting) {
                            DownloadDeleteTracePhase.D3_RESUME_ALREADY_DELETING
                        } else {
                            DownloadDeleteTracePhase.D3_ROOM_DELETING_COMMITTED
                        },
                    result =
                        if (resumeAlreadyDeleting) {
                            DownloadDeleteTraceResult.RESUMED
                        } else {
                            DownloadDeleteTraceResult.COMMITTED
                        },
                    sourceId = source.id,
                    generation = source.taskGeneration,
                )
            )

            val job = activeJobs[sourceId]
            if (job == null) {
                trace.safeRecord(
                    DownloadDeleteTraceEvent(
                        phase = DownloadDeleteTracePhase.D4_JOIN_END,
                        result = DownloadDeleteTraceResult.SKIPPED,
                        sourceId = source.id,
                        generation = source.taskGeneration,
                    )
                )
            } else {
                trace.safeRecord(
                    DownloadDeleteTraceEvent(
                        phase = DownloadDeleteTracePhase.D4_CANCEL_BEGIN,
                        result = DownloadDeleteTraceResult.STARTED,
                        sourceId = source.id,
                        generation = source.taskGeneration,
                    )
                )
                job.cancel(CancellationException("用户取消下载"))
                trace.safeRecord(
                    DownloadDeleteTraceEvent(
                        phase = DownloadDeleteTracePhase.D4_JOIN_BEGIN,
                        result = DownloadDeleteTraceResult.STARTED,
                        sourceId = source.id,
                        generation = source.taskGeneration,
                    )
                )
                try {
                    job.join()
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D4_JOIN_END,
                            result = DownloadDeleteTraceResult.DONE,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                } catch (cancellation: CancellationException) {
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D4_JOIN_END,
                            result = DownloadDeleteTraceResult.FAILED,
                            error = DownloadDeleteTraceError.CANCELLED,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                    throw cancellation
                }
            }
            val artifactGeneration =
                DownloadCompletionCommitRules.sourceArtifactGeneration(
                    path = source.path,
                    itemId = source.itemId.toString(),
                    sourceId = source.id,
                )
            val claimGeneration =
                if (current.taskStatus.toTaskStatus() == DownloadTaskStatus.DELETING) {
                    expectedGeneration - 1L
                } else {
                    expectedGeneration
                }
            val cleanupSucceeded =
                lifecycleControl.withCurrentGeneration(sourceId, source.taskGeneration) {
                    val fenced = database.getSource(sourceId)
                    if (
                        fenced == null ||
                            fenced.taskGeneration != source.taskGeneration ||
                            fenced.itemId != source.itemId ||
                            fenced.type != source.type ||
                            fenced.path != source.path
                    ) {
                        return@withCurrentGeneration false
                    }
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                            result = DownloadDeleteTraceResult.STARTED,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                    workGateway.cancelUnique(ImageDownloadWorkRules.uniqueWorkName(sourceId))
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                            result = DownloadDeleteTraceResult.STARTED,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                            category = DownloadDeleteTraceCategory.RESOLVE,
                        )
                    )
                    val artifactScan = artifactGeneration?.let { generation ->
                        File(source.path).parentFile?.let { directory ->
                            DownloadCompletionCommitRules.sourceArtifactScan(
                                directory = directory,
                                itemId = source.itemId.toString(),
                                sourceId = source.id,
                                artifactGeneration = generation,
                                claimGeneration = claimGeneration,
                            )
                        }
                    }
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                            result =
                                if (artifactScan?.unprovenWitnesses?.isNotEmpty() == true) {
                                    DownloadDeleteTraceResult.FAILED
                                } else {
                                    DownloadDeleteTraceResult.DONE
                                },
                            error =
                                if (artifactScan?.unprovenWitnesses?.isNotEmpty() == true) {
                                    DownloadDeleteTraceError.UNKNOWN
                                } else {
                                    DownloadDeleteTraceError.NONE
                                },
                            sourceId = source.id,
                            generation = source.taskGeneration,
                            category = DownloadDeleteTraceCategory.RESOLVE,
                            count = artifactScan?.unprovenWitnesses?.size,
                        )
                    )
                    if (artifactScan?.unprovenWitnesses?.isNotEmpty() == true) {
                        Timber.w(
                            "下载删除发现无法证明的精确 witness，保留 DELETING：%s",
                            artifactScan.unprovenWitnesses.joinToString { it.path },
                        )
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_END,
                                result = DownloadDeleteTraceResult.FAILED,
                                error = DownloadDeleteTraceError.UNKNOWN,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                            )
                        )
                        return@withCurrentGeneration false
                    }
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                            result = DownloadDeleteTraceResult.STARTED,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                            category = DownloadDeleteTraceCategory.PARTIAL,
                        )
                    )
                    if (!deletePartialArtifacts(source.path)) {
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                                result = DownloadDeleteTraceResult.FAILED,
                                error = DownloadDeleteTraceError.IO,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                                category = DownloadDeleteTraceCategory.PARTIAL,
                            )
                        )
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_END,
                                result = DownloadDeleteTraceResult.FAILED,
                                error = DownloadDeleteTraceError.IO,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                            )
                        )
                        error("下载残片删除未确认：${source.path}")
                    }
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                            result = DownloadDeleteTraceResult.DONE,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                            category = DownloadDeleteTraceCategory.PARTIAL,
                        )
                    )
                    val item =
                        knownItem
                            ?: run {
                                trace.safeRecord(
                                    DownloadDeleteTraceEvent(
                                        phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                                        result = DownloadDeleteTraceResult.STARTED,
                                        sourceId = source.id,
                                        generation = source.taskGeneration,
                                        category = DownloadDeleteTraceCategory.SIDECAR,
                                    )
                                )
                                if (!removeExactUnprovableSidecarForSource(source)) {
                                    trace.safeRecord(
                                        DownloadDeleteTraceEvent(
                                            phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                                            result = DownloadDeleteTraceResult.FAILED,
                                            error = DownloadDeleteTraceError.IO,
                                            sourceId = source.id,
                                            generation = source.taskGeneration,
                                            category = DownloadDeleteTraceCategory.SIDECAR,
                                        )
                                    )
                                    trace.safeRecord(
                                        DownloadDeleteTraceEvent(
                                            phase = DownloadDeleteTracePhase.D5_FS_END,
                                            result = DownloadDeleteTraceResult.FAILED,
                                            error = DownloadDeleteTraceError.IO,
                                            sourceId = source.id,
                                            generation = source.taskGeneration,
                                        )
                                    )
                                    return@withCurrentGeneration false
                                }
                                trace.safeRecord(
                                    DownloadDeleteTraceEvent(
                                        phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                                        result = DownloadDeleteTraceResult.DONE,
                                        sourceId = source.id,
                                        generation = source.taskGeneration,
                                        category = DownloadDeleteTraceCategory.SIDECAR,
                                    )
                                )
                                if (source.downloadOriginAnchor() == null) {
                                    null
                                } else {
                                    findItem(
                                        source.itemId,
                                        source.id,
                                        persistedOriginForSource(source),
                                    )
                                }
                            }
                    if (item != null) {
                        deleteItem(
                            item,
                            source.toFindroidSource(database),
                            source.taskGeneration,
                            artifactGeneration,
                            claimGeneration,
                        )
                    } else {
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                                result = DownloadDeleteTraceResult.STARTED,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                                category = DownloadDeleteTraceCategory.FINAL,
                            )
                        )
                        if (
                            !deleteSourceCompletionArtifacts(
                                source,
                                artifactGeneration,
                                claimGeneration,
                            ) ||
                                !deletePartialSidecar(source.path) ||
                                !removeSidecarForSource(
                                    itemId = source.itemId,
                                    sourceId = source.id,
                                ) ||
                                database.getSource(sourceId)?.taskGeneration !=
                                    source.taskGeneration
                        ) {
                            return@withCurrentGeneration false
                        }
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                                result = DownloadDeleteTraceResult.DONE,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                                category = DownloadDeleteTraceCategory.FINAL,
                            )
                        )
                        database.deleteMediaStreamsBySourceId(sourceId)
                        database.deleteSource(sourceId)
                        if (database.getSource(sourceId) == null) {
                            trace.safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D6_SOURCE_MEDIA_ROWS_REMOVED,
                                    result = DownloadDeleteTraceResult.REMOVED,
                                    sourceId = source.id,
                                    generation = source.taskGeneration,
                                )
                            )
                        }
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_END,
                                result = DownloadDeleteTraceResult.DONE,
                                sourceId = source.id,
                                generation = source.taskGeneration,
                            )
                        )
                    }
                    if (database.getSource(sourceId) != null) {
                        return@withCurrentGeneration false
                    }
                    runtime.update { it - sourceId }
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D7_RUNTIME_REMOVED,
                            result = DownloadDeleteTraceResult.REMOVED,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                    val notificationDecision = updateForegroundNotificationNow()
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D7_NOTIFICATION_DECISION,
                            result = notificationDecision,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                    notifyQueueChanged()
                    trace.safeRecord(
                        DownloadDeleteTraceEvent(
                            phase = DownloadDeleteTracePhase.D7_QUEUE_SIGNAL,
                            result = DownloadDeleteTraceResult.DONE,
                            sourceId = source.id,
                            generation = source.taskGeneration,
                        )
                    )
                    true
                } ?: false
            if (cleanupSucceeded) {
                lifecycleControl.forget(sourceId, source.taskGeneration)
            }
            cleanupSucceeded
        }

    override suspend fun deleteDownloads(
        requests: List<DownloadDeleteRequest>
    ): DownloadDeleteBatchResult =
        withContext(Dispatchers.IO) {
            val prepared = requests.map { request ->
                if (
                    request.mediaKind == DownloadMediaKind.BOOK ||
                        request.expectedGeneration != null
                ) {
                    request
                } else {
                    request.copy(
                        expectedGeneration =
                            request.sourceId?.takeIf(String::isNotBlank)?.let { sourceId ->
                                if (sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
                                    val itemId =
                                        sourceId
                                            .removePrefix(INTENT_SOURCE_PREFIX)
                                            .let(UUID::fromString)
                                    database.getDownloadIntent(itemId)?.taskGeneration
                                } else {
                                    database.getSource(sourceId)?.taskGeneration
                                }
                            }
                    )
                }
            }
            deleteBatchProcessor.deleteAll(prepared)
        }

    override suspend fun resumePendingDeleteBatches(): Int =
        withContext(Dispatchers.IO) {
            deleteBatchProcessor.resumeIncomplete().sumOf { result ->
                result.receipts.count { it.outcome == DownloadDeleteOutcome.SUCCEEDED }
            }
        }

    private val deleteBatchProcessor: DownloadDeleteBatchProcessor by lazy {
        val store =
            object : DownloadDeleteBatchStore {
                override suspend fun begin(
                    batchId: String,
                    requests: List<DownloadDeleteRequest>,
                    createdAtMs: Long,
                ) {
                    database.beginDownloadDeleteBatch(
                        batch =
                            DownloadDeleteBatchDto(
                                id = batchId,
                                requestedCount = requests.size,
                                createdAt = createdAtMs,
                            ),
                        pendingReceipts =
                            requests.mapIndexed { ordinal, request ->
                                DownloadDeleteReceiptDto(
                                    batchId = batchId,
                                    canonicalKey = DownloadDeletionIdentity.canonicalKey(request),
                                    itemId = request.itemId,
                                    sourceId = request.sourceId,
                                    serverId = request.serverId,
                                    userId = request.userId,
                                    ordinal = ordinal,
                                    mediaKind = request.mediaKind.name,
                                    outcome = DownloadDeleteOutcome.PENDING.name,
                                    detail = null,
                                    updatedAt = createdAtMs,
                                    verifiedGeneration = request.expectedGeneration,
                                )
                            },
                    )
                }

                override suspend fun record(receipt: DownloadDeleteReceipt) {
                    database.insertDownloadDeleteReceipt(
                        DownloadDeleteReceiptDto(
                            batchId = receipt.batchId,
                            canonicalKey = receipt.canonicalKey,
                            itemId = receipt.itemId,
                            sourceId = receipt.sourceId,
                            serverId = receipt.serverId,
                            userId = receipt.userId,
                            ordinal = receipt.ordinal,
                            mediaKind = receipt.mediaKind.name,
                            outcome = receipt.outcome.name,
                            detail = receipt.detail,
                            updatedAt = receipt.updatedAtMs,
                            verifiedGeneration = receipt.expectedGeneration,
                        )
                    )
                }

                override suspend fun finish(batchId: String, completedAtMs: Long) {
                    database.finishDownloadDeleteBatch(batchId, completedAtMs)
                }

                override suspend fun incomplete(): List<DownloadDeleteBatchSnapshot> =
                    database.getIncompleteDownloadDeleteBatches().map { batch ->
                        DownloadDeleteBatchSnapshot(
                            batchId = batch.id,
                            receipts =
                                database.getDownloadDeleteReceipts(batch.id).map { receipt ->
                                    DownloadDeleteReceipt(
                                        batchId = receipt.batchId,
                                        canonicalKey = receipt.canonicalKey,
                                        itemId = receipt.itemId,
                                        sourceId = receipt.sourceId,
                                        mediaKind =
                                            DownloadMediaKind.entries.first {
                                                it.name == receipt.mediaKind
                                            },
                                        serverId = receipt.serverId,
                                        userId = receipt.userId,
                                        ordinal = receipt.ordinal,
                                        outcome =
                                            DownloadDeleteOutcome.entries.first {
                                                it.name == receipt.outcome
                                            },
                                        detail = receipt.detail,
                                        updatedAtMs = receipt.updatedAt,
                                        expectedGeneration = receipt.verifiedGeneration,
                                    )
                                },
                        )
                    }
            }
        DownloadDeleteBatchProcessor(store = store, delete = ::deleteDownloadRequest)
    }

    private suspend fun deleteDownloadRequest(
        request: DownloadDeleteRequest,
        resumed: Boolean,
        claimGeneration: suspend (DownloadDeleteOwnedGeneration, Long) -> Unit,
    ): DownloadDeleteAttempt =
        when (request.mediaKind) {
            DownloadMediaKind.BOOK -> {
                val canonicalKey =
                    if (!request.serverId.isNullOrBlank() && !request.userId.isNullOrBlank()) {
                        DownloadCanonicalIdentity.of(
                                mediaKind = DownloadMediaKind.BOOK,
                                itemId = request.itemId.toString(),
                                serverId = request.serverId,
                                userId = request.userId,
                                sourceId = null,
                            )
                            .canonicalKey
                    } else {
                        null
                    }
                when (readerRepository.deleteLocalFile(request.itemId, canonicalKey)) {
                    BookDownloadDeleteResult.Deleted ->
                        DownloadDeleteAttempt(outcome = DownloadDeleteOutcome.SUCCEEDED)
                    BookDownloadDeleteResult.AlreadySuperseded ->
                        DownloadDeleteAttempt(outcome = DownloadDeleteOutcome.SUPERSEDED)
                    BookDownloadDeleteResult.CleanupFailed ->
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.FAILED,
                            detail = "书籍文件清理失败",
                        )
                    BookDownloadDeleteResult.AmbiguousOwnership ->
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.FAILED,
                            detail = "书籍下载归属不明确",
                        )
                    BookDownloadDeleteResult.OwnershipUnavailable ->
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.FAILED,
                            detail = "书籍下载归属不可用",
                        )
                }
            }
            DownloadMediaKind.MUSIC,
            DownloadMediaKind.VIDEO -> {
                val sourceId = request.sourceId?.takeIf(String::isNotBlank) ?: error("下载来源缺失")
                if (sourceId.startsWith(INTENT_SOURCE_PREFIX)) {
                    deleteIntentForReceipt(sourceId, request, resumed, claimGeneration)
                } else {
                    deleteSourceForReceipt(sourceId, request, resumed, claimGeneration)
                }
            }
        }

    private suspend fun deleteIntentForReceipt(
        sourceId: String,
        request: DownloadDeleteRequest,
        resumed: Boolean,
        claimGeneration: suspend (DownloadDeleteOwnedGeneration, Long) -> Unit,
    ): DownloadDeleteAttempt {
        val itemId = sourceId.removePrefix(INTENT_SOURCE_PREFIX).let(UUID::fromString)
        val current =
            database.getDownloadIntent(itemId)
                ?: return DownloadDeleteAttempt(outcome = DownloadDeleteOutcome.SUCCEEDED)
        if (current.itemId != request.itemId) {
            return DownloadDeleteAttempt(
                outcome = DownloadDeleteOutcome.SUPERSEDED,
                detail = "下载意图身份已被替换",
                expectedGeneration = request.expectedGeneration,
            )
        }
        val expectedGeneration =
            request.expectedGeneration
                ?: if (resumed) {
                    return DownloadDeleteAttempt(
                        outcome = DownloadDeleteOutcome.SUPERSEDED,
                        detail = "下载意图缺少可验证的删除代次",
                    )
                } else {
                    current.taskGeneration
                }
        val ownership = request.expectedGenerationOwnership
        val ownershipToken = request.ownershipToken
        val sameGeneration = current.taskGeneration == expectedGeneration
        val ownedDeletionCommitted =
            ownership == DownloadDeleteOwnedGeneration.INTENT &&
                ownershipToken != null &&
                sameGeneration &&
                current.status == DownloadIntentStatus.FAILED.name &&
                current.failureReason == DownloadFailureReason.CANCELLED.name &&
                current.failureDetail ==
                    intentDeletionCasOwnershipDetail(expectedGeneration, ownershipToken)
        val ownedBeforeFence =
            ownership == DownloadDeleteOwnedGeneration.INTENT &&
                expectedGeneration == current.taskGeneration + 1L
        val validResume =
            when (ownership) {
                DownloadDeleteOwnedGeneration.INTENT -> ownedDeletionCommitted || ownedBeforeFence
                DownloadDeleteOwnedGeneration.SOURCE -> false
                null -> sameGeneration
            }
        if (resumed && !validResume) {
            return DownloadDeleteAttempt(
                outcome = DownloadDeleteOutcome.SUPERSEDED,
                detail =
                    if (ownership == DownloadDeleteOwnedGeneration.SOURCE) {
                        "删除所有权类型不匹配"
                    } else {
                        "下载意图删除代次不归该 receipt 所有或已被新代替换"
                    },
                expectedGeneration = expectedGeneration,
            )
        }
        if (!resumed && !sameGeneration) {
            return DownloadDeleteAttempt(
                outcome = DownloadDeleteOutcome.SUPERSEDED,
                detail = "下载意图删除代次已被替换",
                expectedGeneration = expectedGeneration,
            )
        }
        val deletionGeneration =
            if (ownedDeletionCommitted || ownedBeforeFence) {
                expectedGeneration
            } else {
                expectedGeneration + 1L
            }
        return try {
            if (
                deleteIntentAtGeneration(
                    itemId = itemId,
                    expectedGeneration = expectedGeneration,
                    resumeOwnedGeneration = ownership == DownloadDeleteOwnedGeneration.INTENT,
                    intentOwnershipToken = ownershipToken,
                    beforeDeleteFence = { generation ->
                        claimGeneration(DownloadDeleteOwnedGeneration.INTENT, generation)
                    },
                )
            ) {
                DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.SUCCEEDED,
                    expectedGeneration = deletionGeneration,
                )
            } else {
                DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.FAILED,
                    detail = "下载意图删除未确认",
                    expectedGeneration =
                        database.getDownloadIntent(itemId)?.taskGeneration ?: deletionGeneration,
                )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            DownloadDeleteAttempt(
                outcome = DownloadDeleteOutcome.FAILED,
                detail = error.message?.takeIf(String::isNotBlank) ?: error::class.simpleName,
                expectedGeneration =
                    database.getDownloadIntent(itemId)?.taskGeneration ?: deletionGeneration,
            )
        }
    }

    private suspend fun deleteSourceForReceipt(
        sourceId: String,
        request: DownloadDeleteRequest,
        resumed: Boolean,
        claimGeneration: suspend (DownloadDeleteOwnedGeneration, Long) -> Unit,
    ): DownloadDeleteAttempt =
        lifecycleControl.withSourceOperation(sourceId) {
            if (
                request.expectedGenerationOwnership != null &&
                    request.expectedGenerationOwnership != DownloadDeleteOwnedGeneration.SOURCE
            ) {
                return@withSourceOperation DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.SUPERSEDED,
                    detail = "删除所有权类型不匹配",
                    expectedGeneration = request.expectedGeneration,
                )
            }
            val current =
                database.getSource(sourceId)
                    ?: return@withSourceOperation DownloadDeleteAttempt(
                        outcome = DownloadDeleteOutcome.SUCCEEDED
                    )
            if (current.itemId != request.itemId) {
                return@withSourceOperation DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.SUPERSEDED,
                    detail = "下载来源身份已被替换",
                    expectedGeneration = request.expectedGeneration,
                )
            }
            val requestedGeneration = request.expectedGeneration
            val currentStatus = current.taskStatus.toTaskStatus()
            val sameDeletingGeneration =
                requestedGeneration == current.taskGeneration &&
                    currentStatus == DownloadTaskStatus.DELETING
            val ownedBeforeFence =
                request.expectedGenerationOwnership == DownloadDeleteOwnedGeneration.SOURCE &&
                    requestedGeneration == current.taskGeneration + 1L &&
                    currentStatus != DownloadTaskStatus.DELETING
            val validResume = sameDeletingGeneration || ownedBeforeFence
            if (
                resumed &&
                    (requestedGeneration == null || requestedGeneration <= 0L || !validResume)
            ) {
                val detail =
                    if (requestedGeneration == null) {
                        if (currentStatus == DownloadTaskStatus.DELETING) {
                            "缺少可验证的删除代次，等待启动扫描"
                        } else {
                            "当前 source 已不是待删除代次"
                        }
                    } else {
                        "删除代次不归该 receipt 所有或已被新代替换"
                    }
                return@withSourceOperation DownloadDeleteAttempt(
                    outcome =
                        if (
                            requestedGeneration == null &&
                                currentStatus == DownloadTaskStatus.DELETING
                        ) {
                            DownloadDeleteOutcome.FAILED
                        } else {
                            DownloadDeleteOutcome.SUPERSEDED
                        },
                    detail = detail,
                    expectedGeneration = requestedGeneration,
                )
            }
            if (
                !resumed &&
                    requestedGeneration != null &&
                    current.taskGeneration != requestedGeneration
            ) {
                return@withSourceOperation DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.SUPERSEDED,
                    detail = "删除代次已被新入队替换",
                    expectedGeneration = requestedGeneration,
                )
            }
            val deletionGeneration =
                if (currentStatus == DownloadTaskStatus.DELETING) {
                    current.taskGeneration
                } else {
                    current.taskGeneration + 1L
                }
            try {
                if (
                    deleteTaskAtGenerationSerialized(
                        sourceId = sourceId,
                        expectedGeneration = current.taskGeneration,
                        beforeDeleteFence = { generation ->
                            claimGeneration(DownloadDeleteOwnedGeneration.SOURCE, generation)
                        },
                    )
                ) {
                    DownloadDeleteAttempt(
                        outcome = DownloadDeleteOutcome.SUCCEEDED,
                        expectedGeneration = deletionGeneration,
                    )
                } else {
                    val persisted = database.getSource(sourceId)
                    if (persisted == null) {
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.SUCCEEDED,
                            expectedGeneration = deletionGeneration,
                        )
                    } else if (persisted.taskGeneration != deletionGeneration) {
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.SUPERSEDED,
                            detail = "删除代次已被新入队替换",
                            expectedGeneration = deletionGeneration,
                        )
                    } else {
                        DownloadDeleteAttempt(
                            outcome = DownloadDeleteOutcome.FAILED,
                            detail = "删除未确认",
                            expectedGeneration = deletionGeneration,
                        )
                    }
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Exception) {
                DownloadDeleteAttempt(
                    outcome = DownloadDeleteOutcome.FAILED,
                    detail = error.message?.takeIf(String::isNotBlank) ?: error::class.simpleName,
                    expectedGeneration =
                        database.getSource(sourceId)?.taskGeneration ?: deletionGeneration,
                )
            }
        }

    override suspend fun cancelDownload(item: FindroidItem, downloadId: Long) {
        val source = findSourceByHandle(downloadId) ?: return
        cancelTaskById(source.id)
    }

    override suspend fun deleteItem(item: FindroidItem, source: FindroidSource) {
        withContext(Dispatchers.IO) {
            lifecycleControl.withSourceOperation(source.id) {
                val current = database.getSource(source.id) ?: error("下载来源不存在或已清理：${source.id}")
                val persisted =
                    when (val resolution = persistedOriginForSource(current)) {
                        PersistedOriginResolution.MissingLegacy ->
                            error("下载来源缺少完整持久身份：${source.id}")
                        is PersistedOriginResolution.UniqueComplete -> resolution.identity
                        is PersistedOriginResolution.Ambiguous ->
                            error("下载来源持久身份歧义：${source.id}/" + resolution.matchingRecordCount)
                        is PersistedOriginResolution.FailClosed ->
                            error("下载来源持久身份不可证明：${source.id}/${resolution.detail}")
                    }
                val expectedKind =
                    when (item) {
                        is FindroidMovie ->
                            when {
                                item.kind.equals("AUDIO", ignoreCase = true) ->
                                    DownloadMediaKind.MUSIC
                                item.kind.isNullOrBlank() -> null
                                else -> DownloadMediaKind.VIDEO
                            }
                        is FindroidEpisode -> DownloadMediaKind.VIDEO
                        else -> null
                    }
                if (
                    current.itemId != item.id ||
                        current.type != FindroidSourceType.LOCAL ||
                        source.type != FindroidSourceType.LOCAL ||
                        current.path != source.path ||
                        current.taskGeneration <= 0L ||
                        (expectedKind != null && persisted.kind != expectedKind)
                ) {
                    error("下载来源身份与当前代次不匹配：${source.id}")
                }
                if (
                    !deleteTaskAtGenerationSerialized(
                        source.id,
                        current.taskGeneration,
                        knownItem = item,
                    )
                ) {
                    error("下载来源删除未确认：${source.id}")
                }
            }
        }
    }

    private suspend fun deleteItem(
        item: FindroidItem,
        source: FindroidSource,
        expectedGeneration: Long,
        artifactGeneration: Long?,
        claimGeneration: Long,
    ): Boolean =
        itemMutationLock(item.id).withLock {
            if (database.getSource(source.id)?.taskGeneration != expectedGeneration) {
                return@withLock false
            }
            deleteItemUnderItemLock(
                item,
                source,
                expectedGeneration,
                artifactGeneration,
                claimGeneration,
            )
            true
        }

    private suspend fun deleteItemUnderItemLock(
        item: FindroidItem,
        source: FindroidSource,
        expectedGeneration: Long,
        artifactGeneration: Long?,
        claimGeneration: Long,
    ) {
        val current = checkNotNull(database.getSource(source.id))
        val trace = currentDownloadDeleteTraceHandle(source.id)
        val parentOrigin = downloadOriginForSource(current)
        val mediaStreams = database.getMediaStreamsBySourceId(source.id)
        val files = buildList {
            if (artifactGeneration != null) {
                File(source.path).parentFile?.let { directory ->
                    addAll(
                        DownloadCompletionCommitRules.sourceArtifacts(
                            directory = directory,
                            itemId = item.id.toString(),
                            sourceId = source.id,
                            artifactGeneration = artifactGeneration,
                            claimGeneration = claimGeneration,
                        )
                    )
                }
            }
            mediaStreams.mapTo(this) { stream -> File(stream.path) }
        }
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.MEDIA_STREAM_FILE,
                count = files.size,
            )
        )
        for (file in files) {
            if (file.exists() && !file.delete()) {
                trace.safeRecord(
                    DownloadDeleteTraceEvent(
                        phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                        result = DownloadDeleteTraceResult.FAILED,
                        error = DownloadDeleteTraceError.IO,
                        sourceId = source.id,
                        generation = expectedGeneration,
                        category = DownloadDeleteTraceCategory.MEDIA_STREAM_FILE,
                        count = files.size,
                    )
                )
                trace.safeRecord(
                    DownloadDeleteTraceEvent(
                        phase = DownloadDeleteTracePhase.D5_FS_END,
                        result = DownloadDeleteTraceResult.FAILED,
                        error = DownloadDeleteTraceError.IO,
                        sourceId = source.id,
                        generation = expectedGeneration,
                    )
                )
                error("无法删除下载文件：${file.path}")
            }
        }
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.MEDIA_STREAM_FILE,
                count = files.size,
            )
        )
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_PRE_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.SIDECAR,
            )
        )
        if (!deletePartialSidecar(source.path)) {
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                    result = DownloadDeleteTraceResult.FAILED,
                    error = DownloadDeleteTraceError.IO,
                    sourceId = source.id,
                    generation = expectedGeneration,
                    category = DownloadDeleteTraceCategory.SIDECAR,
                )
            )
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D5_FS_END,
                    result = DownloadDeleteTraceResult.FAILED,
                    error = DownloadDeleteTraceError.IO,
                    sourceId = source.id,
                    generation = expectedGeneration,
                )
            )
            error("无法删除下载断点信息：${source.path}")
        }
        if (!removeSidecarForSource(itemId = item.id, sourceId = source.id)) {
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                    result = DownloadDeleteTraceResult.FAILED,
                    error = DownloadDeleteTraceError.IO,
                    sourceId = source.id,
                    generation = expectedGeneration,
                    category = DownloadDeleteTraceCategory.SIDECAR,
                )
            )
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D5_FS_END,
                    result = DownloadDeleteTraceResult.FAILED,
                    error = DownloadDeleteTraceError.IO,
                    sourceId = source.id,
                    generation = expectedGeneration,
                )
            )
            error("无法删除下载来源侧车：${source.id}")
        }
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_PRE_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.SIDECAR,
            )
        )

        database.deleteMediaStreamsBySourceId(source.id)
        database.deleteSource(source.id)
        if (database.getSource(source.id) == null) {
            trace.safeRecord(
                DownloadDeleteTraceEvent(
                    phase = DownloadDeleteTracePhase.D6_SOURCE_MEDIA_ROWS_REMOVED,
                    result = DownloadDeleteTraceResult.REMOVED,
                    sourceId = source.id,
                    generation = expectedGeneration,
                )
            )
        }
        if (database.getSources(item.id).isNotEmpty()) return

        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.HIERARCHY,
            )
        )
        when (item) {
            is FindroidMovie -> database.deleteMovie(item.id)
            is FindroidEpisode -> {
                parentImageMutationLock.withLock {
                    database.deleteEpisode(item.id)
                    val remainingEpisodes = database.getEpisodesBySeasonId(item.seasonId)
                    if (remainingEpisodes.isEmpty()) {
                        database.deleteSeason(item.seasonId)
                        cancelParentImagesDownloader(
                            kind = ImageDownloadParentKind.SEASON,
                            itemId = item.seasonId,
                            origin = parentOrigin,
                        )
                        database.deleteUserData(item.seasonId)
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                                result = DownloadDeleteTraceResult.STARTED,
                                sourceId = source.id,
                                generation = expectedGeneration,
                                category = DownloadDeleteTraceCategory.TRICKPLAY,
                            )
                        )
                        File(context.filesDir, "trickplay/${item.seasonId}").deleteRecursively()
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                                result = DownloadDeleteTraceResult.DONE,
                                sourceId = source.id,
                                generation = expectedGeneration,
                                category = DownloadDeleteTraceCategory.TRICKPLAY,
                            )
                        )
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                                result = DownloadDeleteTraceResult.STARTED,
                                sourceId = source.id,
                                generation = expectedGeneration,
                                category = DownloadDeleteTraceCategory.IMAGES,
                            )
                        )
                        File(context.filesDir, "images/${item.seasonId}").deleteRecursively()
                        trace.safeRecord(
                            DownloadDeleteTraceEvent(
                                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                                result = DownloadDeleteTraceResult.DONE,
                                sourceId = source.id,
                                generation = expectedGeneration,
                                category = DownloadDeleteTraceCategory.IMAGES,
                            )
                        )
                        val remainingSeasons = database.getSeasonsByShowId(item.seriesId)
                        if (remainingSeasons.isEmpty()) {
                            database.deleteShow(item.seriesId)
                            cancelParentImagesDownloader(
                                kind = ImageDownloadParentKind.SHOW,
                                itemId = item.seriesId,
                                origin = parentOrigin,
                            )
                            database.deleteUserData(item.seriesId)
                            trace.safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                                    result = DownloadDeleteTraceResult.STARTED,
                                    sourceId = source.id,
                                    generation = expectedGeneration,
                                    category = DownloadDeleteTraceCategory.TRICKPLAY,
                                )
                            )
                            File(context.filesDir, "trickplay/${item.seriesId}").deleteRecursively()
                            trace.safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                                    result = DownloadDeleteTraceResult.DONE,
                                    sourceId = source.id,
                                    generation = expectedGeneration,
                                    category = DownloadDeleteTraceCategory.TRICKPLAY,
                                )
                            )
                            trace.safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                                    result = DownloadDeleteTraceResult.STARTED,
                                    sourceId = source.id,
                                    generation = expectedGeneration,
                                    category = DownloadDeleteTraceCategory.IMAGES,
                                )
                            )
                            File(context.filesDir, "images/${item.seriesId}").deleteRecursively()
                            trace.safeRecord(
                                DownloadDeleteTraceEvent(
                                    phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                                    result = DownloadDeleteTraceResult.DONE,
                                    sourceId = source.id,
                                    generation = expectedGeneration,
                                    category = DownloadDeleteTraceCategory.IMAGES,
                                )
                            )
                        }
                    }
                }
            }
        }
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.HIERARCHY,
            )
        )
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D6_HIERARCHY_ROWS_REMOVED,
                result = DownloadDeleteTraceResult.REMOVED,
                sourceId = source.id,
                generation = expectedGeneration,
            )
        )

        database.deleteUserData(item.id)
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.TRICKPLAY,
            )
        )
        File(context.filesDir, "trickplay/${item.id}").deleteRecursively()
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.TRICKPLAY,
            )
        )
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.IMAGES,
            )
        )
        File(context.filesDir, "images/${item.id}").deleteRecursively()
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.IMAGES,
            )
        )
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_BEGIN,
                result = DownloadDeleteTraceResult.STARTED,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.IMAGE_CACHE,
            )
        )
        imageCacheStore.delete(item.id)
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_POST_ROW_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
                category = DownloadDeleteTraceCategory.IMAGE_CACHE,
            )
        )
        trace.safeRecord(
            DownloadDeleteTraceEvent(
                phase = DownloadDeleteTracePhase.D5_FS_END,
                result = DownloadDeleteTraceResult.DONE,
                sourceId = source.id,
                generation = expectedGeneration,
            )
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 查询 / 对账
    // ---------------------------------------------------------------------------------------------

    override suspend fun getProgress(downloadId: Long?): Pair<Int, Int> {
        if (downloadId == null) return DownloadManager.STATUS_FAILED to -1
        val source = findSourceByHandle(downloadId) ?: return DownloadManager.STATUS_FAILED to -1
        val status = source.taskStatus.toTaskStatus() ?: return DownloadManager.STATUS_FAILED to -1
        val taskRuntime = runtime.value[source.id]
        val downloaded = taskRuntime?.downloadedBytes ?: source.downloadedBytes
        val total = taskRuntime?.totalBytes ?: source.totalBytes
        val progress =
            when {
                status == DownloadTaskStatus.COMPLETED -> 100
                total > 0L -> (downloaded * 100L / total).coerceIn(0L, 100L).toInt()
                else -> -1
            }
        return status.toDownloadManagerStatus() to progress
    }

    override suspend fun refreshDownloadTasks(): List<DownloadTask> =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val sidecarSnapshot = sidecar.allRecords()
            val episodeHierarchy = runCatching {
                // W59：进行中 / 已完成的剧集都要带归属（Show → 季 → 剧集钻取分组）。
                database.getEpisodeHierarchyWithSources().associateBy { it.episodeId }
            }
                .getOrElse { emptyMap() }
            val intents = database.getDownloadIntents()
            val intentsByItemId = intents.associateBy(DownloadIntentDto::itemId)
            val tasks = mutableListOf<DownloadTask>()

            for (source in database.getPendingSources()) {
                // 有运行中的协程就是 RUNNING（持久化状态在进程中断时会被恢复逻辑降级为 PENDING）。
                val status =
                    if (activeJobs.containsKey(source.id)) {
                        DownloadTaskStatus.RUNNING
                    } else {
                        DownloadTaskRules.resolveStatus(
                            persistedStatus = source.taskStatus,
                            pathIsPartial = source.path.endsWith(".download"),
                        )
                    }
                val intentPhase =
                    if (status == DownloadTaskStatus.PENDING) {
                        intentsByItemId[source.itemId]?.status.toDownloadIntentPhase()
                    } else {
                        null
                    }
                val runtimeState = runtime.value[source.id]
                val downloaded =
                    runtimeState?.downloadedBytes
                        ?: source.downloadedBytes.takeIf { it > 0L }
                        ?: partialFileSize(source.path)
                val total = runtimeState?.totalBytes ?: source.totalBytes
                val anchor = source.downloadOriginAnchor()
                val record =
                    resolveExactSidecar(
                        snapshot = sidecarSnapshot,
                        anchor = anchor,
                        expectedGeneration = source.taskGeneration,
                    )
                val hierarchy: DownloadedEpisodeHierarchy? = episodeHierarchy[source.itemId]
                tasks +=
                    DownloadTask(
                        itemId = source.itemId,
                        sourceId = source.id,
                        name = runtimeState?.name ?: itemNameFor(source.itemId, source.name),
                        path = source.path,
                        downloadId = source.downloadId ?: downloadTaskHandle(source.id),
                        status = status,
                        failureReason = source.failureReason?.toFailureReason(),
                        downloadedBytes = downloaded,
                        totalBytes = total,
                        updatedAt = source.updatedAt.takeIf { it > 0L } ?: now,
                        mediaKind = record?.kind ?: DownloadMediaKind.VIDEO,
                        seriesId = hierarchy?.seriesId,
                        seasonId = hierarchy?.seasonId,
                        seriesName = hierarchy?.seriesName,
                        seasonName = hierarchy?.seasonName,
                        episodeIndex = hierarchy?.episodeIndex ?: 0,
                        seasonIndex = hierarchy?.seasonIndex ?: 0,
                        albumName = record?.albumName,
                        artist = record?.artist,
                        speedBytesPerSecond = runtimeState?.speedBytesPerSecond ?: 0L,
                        etaSeconds = runtimeState?.etaSeconds,
                        retryCount = source.retryCount,
                        nextRetryAt = source.nextRetryAt,
                        taskGeneration = source.taskGeneration,
                        serverId = anchor?.serverId,
                        userId = anchor?.userId?.toString(),
                        intentPhase = intentPhase,
                        placement = record?.placement ?: DownloadPlacement.LEGACY,
                    )
            }

            val sourceItemIds = tasks.mapTo(mutableSetOf()) { it.itemId }
            tasks +=
                intents
                    .asSequence()
                    .filterNot { it.itemId in sourceItemIds }
                    .map { intent ->
                        val anchor = intent.downloadOriginAnchor()
                        val pendingRecord =
                            resolveExactSidecar(
                                snapshot = sidecarSnapshot,
                                anchor = anchor,
                                expectedGeneration = intent.taskGeneration,
                            )
                        DownloadTask(
                            itemId = intent.itemId,
                            sourceId = intentSourceId(intent.itemId),
                            name = intent.name,
                            path = "",
                            downloadId = null,
                            status =
                                if (intent.status == DownloadIntentStatus.FAILED.name) {
                                    DownloadTaskStatus.FAILED
                                } else {
                                    DownloadTaskStatus.PENDING
                                },
                            failureReason = intent.failureReason.toFailureReason(),
                            failureDetail =
                                intent.failureDetail.takeUnless(::isInternalIntentDeletionDetail),
                            downloadedBytes = 0L,
                            totalBytes = 0L,
                            updatedAt = intent.updatedAt,
                            mediaKind = DownloadMediaKind.MUSIC,
                            albumName = intent.albumName,
                            artist = intent.artist,
                            retryCount = 0,
                            nextRetryAt = 0L,
                            taskGeneration = intent.taskGeneration,
                            serverId = anchor?.serverId,
                            userId = anchor?.userId?.toString(),
                            intentPhase = intent.status.toDownloadIntentPhase(),
                            placement = pendingRecord?.placement ?: DownloadPlacement.LEGACY,
                        )
                    }
                    .toList()

            val downloadedItemIds = database.getDownloadedItemIds().toSet()
            tasks.removeAll { task ->
                task.status != DownloadTaskStatus.FAILED && task.itemId in downloadedItemIds
            }

            if (DownloadControlPlaneRules.hasRunnableEngineTasks(tasks)) {
                ensureEngineRunning()
            }
            if (
                tasks.any { task ->
                    task.sourceId.startsWith(INTENT_SOURCE_PREFIX) &&
                        task.status == DownloadTaskStatus.PENDING
                }
            ) {
                launchReceivedIntentProcessor()
            }
            tasks.sortedByDescending { it.updatedAt }
        }

    private fun String?.toDownloadIntentPhase(): DownloadIntentPhase? =
        when (this) {
            DownloadIntentStatus.RECEIVED.name -> DownloadIntentPhase.QUEUED
            DownloadIntentStatus.RESOLVING.name -> DownloadIntentPhase.RESOLVING
            DownloadIntentStatus.SOURCE_CREATED.name -> DownloadIntentPhase.SOURCE_PENDING
            else -> null
        }

    override suspend fun recoverOnStartup(): Int =
        withContext(Dispatchers.IO) {
            var recovered =
                try {
                    resumePendingDeleteBatches()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "恢复未完成删除批次失败")
                    0
                }
            val now = System.currentTimeMillis()
            for (source in database.getAllSources()) {
                val status = source.taskStatus.toTaskStatus()
                if (status != DownloadTaskStatus.COMPLETED && status != DownloadTaskStatus.FAILED) {
                    continue
                }
                if (!hasInterruptedFinalization(source)) continue
                if (
                    database.setSourceTaskStatusIfCurrent(
                        source.id,
                        source.taskGeneration,
                        DownloadTaskStatus.PENDING.name,
                        null,
                        now,
                    ) > 0
                ) {
                    database.setSourceRetryIfCurrent(
                        source.id,
                        source.taskGeneration,
                        source.retryCount,
                        0L,
                        now,
                    )
                    recovered += 1
                }
            }
            for (source in database.getPendingSources()) {
                val status = source.taskStatus.toTaskStatus()
                val pathIsPartial = source.path.endsWith(".download")
                if (status == DownloadTaskStatus.DELETING) {
                    if (deleteTaskAtGeneration(source.id, source.taskGeneration)) {
                        recovered += 1
                    }
                    continue
                }
                if (
                    DownloadTaskRules.requiresRedownloadAfterEngineUpgrade(
                        engineVersion = source.engineVersion,
                        downloadId = source.downloadId,
                        status = status,
                        pathIsPartial = pathIsPartial,
                    )
                ) {
                    // 旧 DownloadManager 进行中任务：不做无缝接管，提示需重下。
                    database.setSourceTaskStatus(
                        source.id,
                        DownloadTaskStatus.FAILED.name,
                        DownloadFailureReason.CANCELLED.name,
                        now,
                    )
                    database.setSourceRetry(source.id, 0, 0L, now)
                    recovered += 1
                    continue
                }
                if (
                    source.engineVersion >= ENGINE_VERSION &&
                        (status == DownloadTaskStatus.RUNNING ||
                            status == DownloadTaskStatus.PENDING) &&
                        status != DownloadTaskStatus.COMPLETED
                ) {
                    val bytes =
                        source.downloadedBytes.takeIf { it > 0L } ?: partialFileSize(source.path)
                    if (
                        database.setSourceProgressIfCurrent(
                            source.id,
                            source.taskGeneration,
                            bytes,
                            source.totalBytes,
                            now,
                        ) <= 0 ||
                            database.setSourceTaskStatusIfCurrent(
                                source.id,
                                source.taskGeneration,
                                DownloadTaskStatus.PENDING.name,
                                null,
                                now,
                            ) <= 0
                    ) {
                        continue
                    }
                    // 启动恢复 = 新会话：清掉历史退避时间，立即尝试一次（网络未恢复时由 CONNECTED 约束等待）。
                    database.setSourceRetryIfCurrent(
                        source.id,
                        source.taskGeneration,
                        source.retryCount,
                        0L,
                        now,
                    )
                    recovered += 1
                }
            }
            if (recovered > 0) {
                try {
                    resumePendingDeleteBatches()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "对账已删除来源的 receipt 失败")
                }
                ensureEngineRunning(forceStart = true)
            }
            val hasIntentRecovery =
                database.getDownloadIntents().any {
                    it.status == DownloadIntentStatus.RECEIVED.name ||
                        it.status == DownloadIntentStatus.RESOLVING.name ||
                        it.status == DownloadIntentStatus.SOURCE_CREATED.name
                }
            val hasSidecarIntent =
                when (val snapshot = sidecar.allRecords()) {
                    DownloadMediaReadResult.Missing -> false
                    is DownloadMediaReadResult.Complete ->
                        snapshot.records.any {
                            it.kind == DownloadMediaKind.MUSIC &&
                                it.sourceId.isNullOrBlank() &&
                                it.itemId.toUuidOrNull() != null
                        }
                    is DownloadMediaReadResult.Unreadable -> true
                    is DownloadMediaReadResult.Corrupt -> true
                }
            if (hasIntentRecovery || hasSidecarIntent) {
                launchReceivedIntentProcessor()
            }
            recovered
        }

    override suspend fun retryNetworkFailures(): Int =
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            var retried = 0
            for (source in database.getPendingSources()) {
                if (source.taskStatus.toTaskStatus() != DownloadTaskStatus.FAILED) continue
                val reason = source.failureReason?.toFailureReason()
                if (
                    !DownloadTaskRules.isAutoRetryEligible(
                        DownloadTaskStatus.FAILED,
                        reason,
                        source.retryCount,
                    )
                ) {
                    continue
                }
                val transitioned =
                    lifecycleControl.withCommand(source.id, source.taskGeneration) {
                        val current =
                            database.beginSourceRetry(
                                source.id,
                                source.taskGeneration,
                                now,
                            )
                        DownloadSourceCommandResult(current != null, current?.taskGeneration)
                    } ?: false
                if (transitioned) retried += 1
            }
            if (retried > 0) ensureEngineRunning(forceStart = true)
            retried
        }

    override suspend fun getStorageUsage(): DownloadStorageUsage =
        withContext(Dispatchers.IO) {
            val locations = context.getExternalFilesDirs(null).filterNotNull()
            val usedBytes =
                locations
                    .map { File(it, "downloads") }
                    .distinct()
                    .sumOf { dir ->
                        dir.listFiles()?.filter { it.isFile }?.sumOf { it.length() } ?: 0L
                    }
            val stats = StatFs(locations.firstOrNull()?.path ?: context.filesDir.path)
            DownloadStorageUsage(
                usedBytes = usedBytes,
                availableBytes = stats.availableBytes,
                totalBytes = stats.totalBytes,
            )
        }

    override suspend fun reconcileDownloadIndex(): DownloadIndexReconciliationReport =
        withContext(Dispatchers.IO) {
            // 读取失败必须抛出：空快照会把整目录当成孤儿。
            val rows = database.getAllSources()
            DownloadIndexReconciler.merge(
                downloadRootDirectories().map { root ->
                    DownloadIndexReconciler.reconcile(
                        files = downloadIndexFiles(root),
                        rows = downloadIndexRows(rows, root),
                    )
                }
            )
        }

    override suspend fun deleteOrphanDownloadIndexFiles(
        relativePaths: List<String>
    ): DownloadIndexDeletionOutcome =
        withContext(Dispatchers.IO) {
            val requested = relativePaths.toSet()
            if (requested.isEmpty()) return@withContext DownloadIndexDeletionOutcome()
            // 没有行快照就判定不了孤儿：宁可这次不清理，也不盲删。
            val rows = runCatching {
                database.getAllSources()
            }
                .getOrElse { error ->
                    Timber.w(error, "读取下载行快照失败，跳过孤儿媒体清理")
                    return@withContext DownloadIndexDeletionOutcome(failedCount = 1)
                }
            var deletedCount = 0
            var deletedBytes = 0L
            var failedCount = 0
            downloadRootDirectories().forEach { root ->
                val report =
                    DownloadIndexReconciler.reconcile(
                        files = downloadIndexFiles(root),
                        rows = downloadIndexRows(rows, root),
                    )
                val outcome = DownloadIndexReconciler.deleteOrphans(root, report, requested)
                deletedCount += outcome.deletedCount
                deletedBytes += outcome.deletedBytes
                failedCount += outcome.failedCount
            }
            if (deletedCount > 0) notifyQueueChanged()
            DownloadIndexDeletionOutcome(
                deletedCount = deletedCount,
                deletedBytes = deletedBytes,
                failedCount = failedCount,
            )
        }

    private fun downloadRootDirectories(): List<File> =
        context
            .getExternalFilesDirs(null)
            .filterNotNull()
            .map { File(it, "downloads") }
            .distinctBy { it.path }
            .filter { it.isDirectory }

    private fun downloadIndexFiles(root: File): List<DownloadIndexFileEntry> =
        root
            .listFiles()
            ?.filter { it.isFile }
            ?.map { file -> DownloadIndexFileEntry(file.name, file.length()) }
            .orEmpty()

    private fun downloadIndexRows(
        rows: List<FindroidSourceDto>,
        root: File,
    ): List<DownloadIndexRowEntry> = rows.mapNotNull { row ->
        DownloadIndexReconciler.relativize(root.path, row.path)?.let(::DownloadIndexRowEntry)
    }

    override fun mediaSidecar(): DownloadMediaSidecar = sidecar

    override suspend fun downloadedItemIds(): Set<UUID> =
        withContext(Dispatchers.IO) {
            runCatching { database.getDownloadedItemIds().toSet() }.getOrElse { emptySet() }
        }

    override suspend fun downloadedMediaRecords(): List<DownloadMediaRecord> =
        withContext(Dispatchers.IO) {
            val completedLocalSources =
                database
                    .getAllSources()
                    .asSequence()
                    .filter { source ->
                        source.type == FindroidSourceType.LOCAL &&
                            DownloadTaskRules.resolveStatus(
                                persistedStatus = source.taskStatus,
                                pathIsPartial = source.path.endsWith(".download"),
                            ) == DownloadTaskStatus.COMPLETED
                    }
                    .map { source -> DownloadedMediaSource(source.itemId, source.id) }
                    .toSet()
            DownloadedMediaRecordRules.completedRecords(
                    records =
                        when (val snapshot = sidecar.allRecords()) {
                            DownloadMediaReadResult.Missing -> emptyList()
                            is DownloadMediaReadResult.Complete -> snapshot.records
                            is DownloadMediaReadResult.Unreadable -> {
                                Timber.w(
                                    snapshot.error,
                                    "读取已完成媒体记录时 sidecar 不可读，保留来源未知",
                                )
                                emptyList()
                            }
                            is DownloadMediaReadResult.Corrupt -> {
                                Timber.w(
                                    "读取已完成媒体记录时 sidecar 损坏，保留来源未知：行 %s",
                                    snapshot.invalidLineNumbers.joinToString(),
                                )
                                emptyList()
                            }
                        },
                    completedLocalSources = completedLocalSources,
                    bookFileSize = { itemId ->
                        File(context.filesDir, "books/$itemId.book").takeIf { it.isFile }?.length()
                            ?: 0L
                    },
                )
                .map { record ->
                    if (!record.displayName.isNullOrBlank()) {
                        record
                    } else {
                        val itemId = record.itemId.toUuidOrNull() ?: return@map record
                        record.copy(displayName = downloadDisplayName(itemId))
                    }
                }
        }

    private suspend fun downloadDisplayName(itemId: UUID): String? =
        runCatching { database.getMovie(itemId)?.name }.getOrNull()
            ?: runCatching { database.getEpisode(itemId)?.name }.getOrNull()
            ?: runCatching { database.getShow(itemId)?.name }.getOrNull()

    override suspend fun activeItemIds(): Set<UUID> =
        withContext(Dispatchers.IO) {
            runCatching {
                val sourceIds =
                    database.getPendingSources().mapNotNull { source ->
                        val status =
                            if (activeJobs.containsKey(source.id)) {
                                DownloadTaskStatus.RUNNING
                            } else {
                                DownloadTaskRules.resolveStatus(
                                    persistedStatus = source.taskStatus,
                                    pathIsPartial = source.path.endsWith(".download"),
                                )
                            }
                        source.itemId.takeIf { DownloadTaskRules.isActiveQueueStatus(status) }
                    }
                val receivedIntentIds = database.getReceivedDownloadIntents().map { it.itemId }
                val runningBookIds =
                    readerRepository.bookDownloads.value
                        .filter { it.status == BookDownloadStatus.RUNNING }
                        .map { it.itemId }
                val downloadedItemIds = database.getDownloadedItemIds().toSet()
                (sourceIds + receivedIntentIds + runningBookIds).filterNotTo(mutableSetOf()) {
                    it in downloadedItemIds
                }
            }
                .getOrElse { emptySet() }
        }

    override suspend fun foregroundInfo(): ForegroundInfo =
        checkNotNull(foregroundInfoForRunnableWork()) {
            "empty canonical queue cannot start a download foreground notification"
        }

    override suspend fun foregroundInfoForRunnableWork(): ForegroundInfo? {
        val requestVersionAtBuildStart =
            synchronized(foregroundNotificationStateLock) {
                foregroundInfoAwaitingAck = true
                pendingForegroundInfoEpoch = 0L
                foregroundNotificationRequestVersion
            }
        val now = System.currentTimeMillis()
        val latestRefresh = latestCanonicalActiveTaskRefresh()
        val refresh =
            latestRefresh.takeIf { candidate ->
                candidate.snapshot.samplingEpochMs > 0L &&
                    candidate.snapshot.hasRunnableForegroundWork(now)
            } ?: refreshCanonicalActiveTaskRefreshInternal(scheduleNotification = false)
        val snapshot = refresh.snapshot
        if (!snapshot.hasRunnableForegroundWork(now)) {
            synchronized(foregroundNotificationStateLock) {
                foregroundInfoAwaitingAck = false
                pendingForegroundInfoEpoch = 0L
                lastRenderedNotificationEpoch =
                    maxOf(lastRenderedNotificationEpoch, snapshot.samplingEpochMs)
            }
            return null
        }
        synchronized(foregroundNotificationStateLock) {
            pendingForegroundInfoEpoch = snapshot.samplingEpochMs
            if (requestVersionAtBuildStart == foregroundNotificationRequestVersion) {
                foregroundNotificationDirty = false
            }
        }
        val aggregate = aggregateDownloadNotification(snapshot)
        val notification = notifications.buildForeground(aggregate)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                DownloadNotifications.FOREGROUND_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(DownloadNotifications.FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun CanonicalActiveTaskSnapshot.hasRunnableForegroundWork(now: Long): Boolean =
        activeTasks.any { task ->
            !task.sourceId.startsWith(INTENT_SOURCE_PREFIX) &&
                task.nextRetryAt <= now &&
                (task.status == DownloadTaskStatus.PENDING ||
                    task.status == DownloadTaskStatus.RUNNING)
        }

    // ---------------------------------------------------------------------------------------------
    // 附属内容（外部字幕流 / 分段 / Trickplay / 图片缓存）
    // ---------------------------------------------------------------------------------------------

    private suspend fun downloadExternalMediaStreams(
        item: FindroidItem,
        source: FindroidSource,
        storageIndex: Int,
        generation: Long,
        persistedOrigin: PersistedOriginResolution,
    ) {
        val storageLocation = context.getExternalFilesDirs(null).getOrNull(storageIndex) ?: return
        val transferCredentials = credentialsForSource(item.id, source.id, persistedOrigin)
        val existing = database.getMediaStreamsBySourceId(source.id).associateBy { it.id }
        val failures = mutableListOf<Exception>()
        for ((ordinal, mediaStream) in
            source.mediaStreams.filter { it.isExternal && it.path != null }.withIndex()) {
            val id =
                DownloadPostCommitRules.externalMediaStreamId(
                    sourceId = source.id,
                    generation = generation,
                    streamIndex = mediaStream.index,
                    ordinal = ordinal,
                )
            val target = File(storageLocation, "downloads/${item.id}.${source.id}.$id")
            if (existing[id]?.path == target.path && target.isFile) continue
            try {
                val partial = File(target.path + ".download")
                database.insertMediaStream(
                    mediaStream.toFindroidMediaStreamDto(id, source.id, target.path)
                )
                downloadTransfer.download(
                    DownloadTransferRequest(
                        url = mediaStream.path!!,
                        token = transferCredentials.accessToken,
                        baseUrl = transferCredentials.baseUrl,
                        target = partial,
                        existingBytes = 0L,
                        validator = null,
                        expectedTotalBytes = 0L,
                        speedLimitBytesPerSecond =
                            DownloadSpeedLimitRules.bytesPerSecond(
                                appPreferences.getValue(appPreferences.downloadSpeedLimitMbps)
                            ),
                        onProgress = { _, _, _, _ -> },
                    )
                )
                if (target.exists()) target.delete()
                if (partial.renameTo(target)) {
                    database.setMediaStreamPath(id, target.path)
                } else {
                    database.deleteMediaStream(id)
                }
            } catch (error: Exception) {
                failures += error
                Timber.w(error, "下载外部媒体流失败 ${item.id}（${mediaStream.title}）")
            }
        }
        if (failures.isNotEmpty()) {
            val first = failures.first()
            failures.drop(1).forEach(first::addSuppressed)
            throw first
        }
        val currentIds =
            source.mediaStreams
                .filter { it.isExternal && it.path != null }
                .withIndex()
                .mapTo(mutableSetOf()) { (ordinal, mediaStream) ->
                    DownloadPostCommitRules.externalMediaStreamId(
                        sourceId = source.id,
                        generation = generation,
                        streamIndex = mediaStream.index,
                        ordinal = ordinal,
                    )
                }
        database
            .getMediaStreamsBySourceId(source.id)
            .filter { it.isExternal && it.id !in currentIds }
            .forEach { stale ->
                runCatching {
                    val staleFile = File(stale.path)
                    if (!staleFile.exists() || staleFile.delete()) {
                        database.deleteMediaStream(stale.id)
                    }
                }
                    .onFailure { Timber.w(it, "清理旧代外置媒体流失败：${stale.id}") }
            }
    }

    private suspend fun downloadTrickplayData(
        itemId: UUID,
        sourceId: String,
        trickplayInfo: FindroidTrickplayInfo,
        origin: JellyfinOrigin?,
    ) {
        val maxIndex =
            ceil(
                    trickplayInfo.thumbnailCount
                        .toDouble()
                        .div(trickplayInfo.tileWidth * trickplayInfo.tileHeight)
                )
                .toInt()
        val byteArrays = mutableListOf<ByteArray>()
        for (i in 0..maxIndex) {
            val byteArray =
                if (origin == null) {
                    jellyfinRepository.getTrickplayData(itemId, trickplayInfo.width, i)
                } else {
                    originScopedRepository()
                        .getTrickplayDataForOrigin(itemId, trickplayInfo.width, i, origin)
                        ?: throw DownloadHttpException(
                            DownloadFailureReason.SERVER_ERROR,
                            "冻结来源缺少 Trickplay 帧：${origin.serverId}/$itemId/$i",
                        )
                }
            if (byteArray != null) {
                byteArrays.add(byteArray)
            }
        }
        val basePath = "trickplay/$itemId/$sourceId"
        database.insertTrickplayInfo(trickplayInfo.toFindroidTrickplayInfoDto(sourceId))
        File(context.filesDir, basePath).mkdirs()
        for ((i, byteArray) in byteArrays.withIndex()) {
            File(context.filesDir, "$basePath/$i").writeBytes(byteArray)
        }
    }

    private suspend fun startImagesDownloader(
        item: FindroidItem,
        sourceId: String,
        generation: Long,
    ) {
        imageFinalizationScheduler.schedule(item, sourceId, generation)
    }

    private suspend fun startParentImagesDownloader(
        item: FindroidItem,
        origin: FrozenDownloadOrigin,
    ) {
        val kind =
            when (item) {
                is FindroidShow -> ImageDownloadParentKind.SHOW
                is FindroidSeason -> ImageDownloadParentKind.SEASON
                else -> {
                    Timber.w("父级图片跳过：仅节目 / 季可建立父图 owner（%s）", item.id)
                    return
                }
            }
        val serverId = origin.serverId?.takeIf(String::isNotBlank)
        val userId = origin.userId?.takeIf(String::isNotBlank)
        if (serverId == null || userId == null) {
            Timber.w("父级图片跳过：缺少真实 server/user namespace（%s）", item.id)
            return
        }
        imageFinalizationScheduler.scheduleParent(
            item,
            ImageDownloadParentOwner(
                kind = kind,
                itemId = item.id,
                serverId = serverId,
                userId = userId,
            ),
        )
    }

    private suspend fun cancelParentImagesDownloader(
        kind: ImageDownloadParentKind,
        itemId: UUID,
        origin: FrozenDownloadOrigin?,
    ) {
        if (origin == null) {
            Timber.w("父级图片取消跳过：缺少可证明的完整来源（%s）", itemId)
            return
        }
        val serverId = origin.serverId?.takeIf(String::isNotBlank)
        val userId = origin.userId?.takeIf(String::isNotBlank)
        if (serverId == null || userId == null) {
            // key 无法重建时不做猜测；持久父快照已在调用前删除，worker 的存在性 fence 仍会拒绝写入。
            Timber.w("父级图片取消跳过：缺少真实 server/user namespace（%s）", itemId)
            return
        }
        imageFinalizationScheduler.cancelParent(
            ImageDownloadParentOwner(
                kind = kind,
                itemId = itemId,
                serverId = serverId,
                userId = userId,
            )
        )
    }

    // ---------------------------------------------------------------------------------------------
    // 辅助
    // ---------------------------------------------------------------------------------------------

    private suspend fun persistItemSnapshot(
        item: FindroidItem,
        origin: FrozenDownloadOrigin?,
        completionOrigin: JellyfinOrigin?,
    ) {
        val serverId = origin?.serverId?.takeIf(String::isNotBlank)
        val userId =
            origin?.userId?.takeIf(String::isNotBlank)?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            }
        if (serverId == null || userId == null) {
            Timber.w("跳过下载快照：缺少可证明的完整持久身份（%s）", item.id)
            return
        }
        when (item) {
            is FindroidMovie -> database.insertMovie(item.toFindroidMovieDto(serverId))
            is FindroidEpisode -> {
                // W63：整剧 / 全季批量入队时，同剧的节目 / 季快照只解析一次（批内缓存 + 首次并发拉取）。
                val showCacheKey =
                    SnapshotCacheKey(
                        serverId = completionOrigin?.serverId,
                        userId = completionOrigin?.userId?.toString(),
                        itemId = item.seriesId,
                    )
                val seasonCacheKey =
                    SnapshotCacheKey(
                        serverId = completionOrigin?.serverId,
                        userId = completionOrigin?.userId?.toString(),
                        itemId = item.seasonId,
                    )
                val cachedShow = showSnapshotCache[showCacheKey]?.takeIf { it.isFresh() }?.value
                val cachedSeason =
                    seasonSnapshotCache[seasonCacheKey]?.takeIf { it.isFresh() }?.value
                val resolved =
                    if (cachedShow != null && cachedSeason != null) {
                        cachedShow to cachedSeason
                    } else {
                        coroutineScope {
                            val showDeferred =
                                if (cachedShow != null) null
                                else async { showForCompletion(item.seriesId, completionOrigin) }
                            val seasonDeferred =
                                if (cachedSeason != null) null
                                else async { seasonForCompletion(item.seasonId, completionOrigin) }
                            (cachedShow ?: showDeferred!!.await()) to
                                (cachedSeason ?: seasonDeferred!!.await())
                        }
                    }
                val show = resolved.first
                val season = resolved.second
                val now = System.currentTimeMillis()
                if (cachedShow == null) {
                    showSnapshotCache[showCacheKey] = CachedSnapshot(show, now)
                }
                if (cachedSeason == null) {
                    seasonSnapshotCache[seasonCacheKey] = CachedSnapshot(season, now)
                }
                parentImageMutationLock.withLock {
                    database.insertShow(show.toFindroidShowDto(serverId))
                    database.insertSeason(season.toFindroidSeasonDto())
                    database.insertEpisode(item.toFindroidEpisodeDto(serverId))
                    startParentImagesDownloader(show, origin)
                    startParentImagesDownloader(season, origin)
                }
            }
        }
        database.insertUserData(item.toFindroidUserDataDto(userId))
    }

    private suspend fun resolveRemoteSource(
        item: FindroidItem,
        sourceId: String,
        persistedOrigin: PersistedOriginResolution,
    ): FindroidSource {
        val origin =
            when (val resolution = persistedOrigin) {
                PersistedOriginResolution.MissingLegacy ->
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载来源缺少可信 origin anchor：${item.id}/$sourceId",
                    )
                is PersistedOriginResolution.UniqueComplete ->
                    resolution.identity.origin.toJellyfinOriginOrNull()
                        ?: throw DownloadHttpException(
                            DownloadFailureReason.SERVER_ERROR,
                            "下载 sidecar 来源身份不完整：${item.id}/$sourceId",
                        )
                is PersistedOriginResolution.Ambiguous ->
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载 sidecar 来源身份歧义：${item.id}/$sourceId/" + resolution.matchingRecordCount,
                    )
                is PersistedOriginResolution.FailClosed ->
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载 sidecar 不可证明来源身份：${resolution.detail}",
                    )
            }
        val sources = runCatching {
            originScopedRepository().getMediaSourcesForOrigin(item.id, origin)
        }
            .getOrElse { error ->
                // W76-Q2：先按异常类型判定（网络类 → NETWORK_UNAVAILABLE 等）；非传输层异常仍归服务器错误
                // （保持「取媒体来源失败 = 服务器交互失败」的既有口径）。
                val classified = DownloadFailureClassifier.classify(error)
                val reason =
                    if (classified == DownloadFailureReason.UNKNOWN) {
                        DownloadFailureReason.SERVER_ERROR
                    } else {
                        classified
                    }
                throw DownloadHttpException(reason, error.message, error)
            }
        return sources.singleOrNull { it.id == sourceId }
            ?: throw DownloadHttpException(
                DownloadFailureReason.SERVER_ERROR,
                "服务器未返回该媒体来源（sourceId=$sourceId）",
            )
    }

    private suspend fun segmentsForCompletion(
        itemId: UUID,
        origin: JellyfinOrigin?,
    ): List<FindroidSegment> =
        if (origin == null) {
            jellyfinRepository.getSegments(itemId)
        } else {
            originScopedRepository().getSegmentsForOrigin(itemId, origin)
        }

    private suspend fun showForCompletion(
        itemId: UUID,
        origin: JellyfinOrigin?,
    ): FindroidShow =
        if (origin == null) {
            jellyfinRepository.getShow(itemId)
        } else {
            originScopedRepository().getShowForOrigin(itemId, origin)
        }

    private suspend fun seasonForCompletion(
        itemId: UUID,
        origin: JellyfinOrigin?,
    ): FindroidSeason =
        if (origin == null) {
            jellyfinRepository.getSeason(itemId)
        } else {
            originScopedRepository().getSeasonForOrigin(itemId, origin)
        }

    private suspend fun credentialsForSource(
        itemId: UUID,
        sourceId: String,
        persistedOrigin: PersistedOriginResolution,
    ): JellyfinOriginCredentials {
        return when (val resolution = persistedOrigin) {
            PersistedOriginResolution.MissingLegacy ->
                throw DownloadHttpException(
                    DownloadFailureReason.SERVER_ERROR,
                    "下载来源缺少可信 origin anchor：$itemId/$sourceId",
                )
            is PersistedOriginResolution.UniqueComplete -> {
                val origin =
                    resolution.identity.origin.toJellyfinOriginOrNull()
                        ?: throw DownloadHttpException(
                            DownloadFailureReason.SERVER_ERROR,
                            "下载 sidecar 来源身份不完整：$itemId/$sourceId",
                        )
                originScopedRepository().credentialsForOrigin(origin)
            }
            is PersistedOriginResolution.Ambiguous ->
                throw DownloadHttpException(
                    DownloadFailureReason.SERVER_ERROR,
                    "下载 sidecar 来源身份歧义：$itemId/$sourceId/" + resolution.matchingRecordCount,
                )
            is PersistedOriginResolution.FailClosed ->
                throw DownloadHttpException(
                    DownloadFailureReason.SERVER_ERROR,
                    "下载 sidecar 不可证明来源身份：${resolution.detail}",
                )
        }
    }

    private fun persistedOriginForSource(
        source: FindroidSourceDto,
        snapshot: DownloadMediaReadResult = sidecar.allRecords(),
    ): PersistedOriginResolution {
        val anchor =
            source.downloadOriginAnchor()
                ?: return PersistedOriginResolution.FailClosed("source origin anchor 缺失或不完整")
        if (snapshot is DownloadMediaReadResult.Unreadable) {
            return PersistedOriginResolution.FailClosed(
                "sidecar 不可读：${snapshot.error.message.orEmpty()}"
            )
        }
        if (snapshot is DownloadMediaReadResult.Corrupt) {
            return PersistedOriginResolution.FailClosed(
                "sidecar 损坏行：${snapshot.invalidLineNumbers.joinToString()}"
            )
        }
        val record =
            resolveExactSidecar(snapshot, anchor, source.taskGeneration)
                ?: return PersistedOriginResolution.FailClosed("缺少唯一 exact sidecar")
        return PersistedOriginResolution.UniqueComplete(
            PersistedDownloadIdentity(
                kind = record.kind,
                origin = FrozenDownloadOrigin(anchor.serverId, anchor.userId.toString()),
            )
        )
    }

    private suspend fun findItem(
        itemId: UUID,
        sourceId: String,
        persistedOrigin: PersistedOriginResolution,
    ): FindroidItem? {
        val persisted =
            when (val resolution = persistedOrigin) {
                PersistedOriginResolution.MissingLegacy -> return null
                is PersistedOriginResolution.UniqueComplete -> resolution.identity
                is PersistedOriginResolution.Ambiguous ->
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载 sidecar 来源身份歧义：$itemId/$sourceId/" + resolution.matchingRecordCount,
                    )
                is PersistedOriginResolution.FailClosed ->
                    throw DownloadHttpException(
                        DownloadFailureReason.SERVER_ERROR,
                        "下载 sidecar 不可证明来源身份：${resolution.detail}",
                    )
            }
        val userId = UUID.fromString(checkNotNull(persisted.origin.userId))
        val movie = runCatching { database.getMovie(itemId) }.getOrNull()
        if (movie != null) {
            return hydrateDownloadMovie(movie, persisted.kind, userId)
        }
        val episode = runCatching { database.getEpisode(itemId) }.getOrNull()
        if (episode != null) {
            return hydrateDownloadEpisode(episode, userId)
        }
        return null
    }

    private suspend fun hydrateDownloadMovie(
        movie: FindroidMovieDto,
        kind: DownloadMediaKind,
        userId: UUID,
    ): FindroidMovie {
        val userData = database.getUserDataOrCreateNew(movie.id, userId)
        val sources =
            database.getSources(movie.id).map { source -> source.toFindroidSource(database) }
        val trickplayInfo =
            sources
                .mapNotNull { source ->
                    database.getTrickplayInfo(source.id)?.toFindroidTrickplayInfo()?.let { info ->
                        source.id to info
                    }
                }
                .toMap()
        return FindroidMovie(
            id = movie.id,
            name = movie.name,
            originalTitle = movie.originalTitle,
            overview = movie.overview,
            sources = sources,
            played = userData.played,
            favorite = userData.favorite,
            canPlay = true,
            canDownload = false,
            runtimeTicks = movie.runtimeTicks,
            playbackPositionTicks = userData.playbackPositionTicks,
            premiereDate = movie.premiereDate,
            people = emptyList(),
            genres = emptyList(),
            communityRating = movie.communityRating,
            officialRating = movie.officialRating,
            status = movie.status,
            productionYear = movie.productionYear,
            endDate = movie.endDate,
            trailer = null,
            images = FindroidImages(),
            chapters = movie.chapters.orEmpty(),
            trickplayInfo = trickplayInfo,
            kind = if (kind == DownloadMediaKind.MUSIC) "AUDIO" else null,
        )
    }

    private suspend fun hydrateDownloadEpisode(
        episode: FindroidEpisodeDto,
        userId: UUID,
    ): FindroidEpisode {
        val userData = database.getUserDataOrCreateNew(episode.id, userId)
        val sources =
            database.getSources(episode.id).map { source -> source.toFindroidSource(database) }
        val trickplayInfo =
            sources
                .mapNotNull { source ->
                    database.getTrickplayInfo(source.id)?.toFindroidTrickplayInfo()?.let { info ->
                        source.id to info
                    }
                }
                .toMap()
        return FindroidEpisode(
            id = episode.id,
            name = episode.name,
            originalTitle = null,
            overview = episode.overview,
            indexNumber = episode.indexNumber,
            indexNumberEnd = episode.indexNumberEnd,
            parentIndexNumber = episode.parentIndexNumber,
            sources = sources,
            played = userData.played,
            favorite = userData.favorite,
            canPlay = true,
            canDownload = false,
            runtimeTicks = episode.runtimeTicks,
            playbackPositionTicks = userData.playbackPositionTicks,
            premiereDate = episode.premiereDate,
            seriesId = episode.seriesId,
            seriesName = episode.seriesName,
            seasonId = episode.seasonId,
            seasonName = null,
            communityRating = episode.communityRating,
            people = emptyList(),
            images = FindroidImages(),
            chapters = episode.chapters.orEmpty(),
            trickplayInfo = trickplayInfo,
        )
    }

    private suspend fun itemNameFor(itemId: UUID, fallback: String): String {
        runCatching { database.getMovie(itemId).name }
            .getOrNull()
            ?.let { if (it.isNotBlank()) return it }
        runCatching { database.getEpisode(itemId).name }
            .getOrNull()
            ?.let { if (it.isNotBlank()) return it }
        return fallback
    }

    private fun itemName(item: FindroidItem, fallback: String): String =
        item.name.takeIf { it.isNotBlank() } ?: fallback

    private fun storageIndexFor(path: String): Int {
        val index =
            context.getExternalFilesDirs(null).filterNotNull().indexOfFirst {
                path.startsWith(it.path)
            }
        return if (index >= 0) index else 0
    }

    private fun itemMutationLock(itemId: UUID): Mutex =
        itemMutationLocks[(itemId.hashCode() and Int.MAX_VALUE) % itemMutationLocks.size]

    private fun removeSidecarForSource(itemId: UUID, sourceId: String): Boolean =
        when (val snapshot = sidecar.allRecords()) {
            DownloadMediaReadResult.Missing -> true
            is DownloadMediaReadResult.Complete -> {
                val matching =
                    snapshot.records.filter {
                        it.itemId == itemId.toString() && it.sourceId == sourceId
                    }
                matching.all { record -> sidecar.remove(record.canonicalIdentity()) } &&
                    sidecarMatchesNone(itemId, sourceId)
            }
            is DownloadMediaReadResult.Unreadable -> {
                Timber.w(snapshot.error, "删除下载来源时 sidecar 不可读，保留 tombstone 等待重试")
                false
            }
            is DownloadMediaReadResult.Corrupt -> {
                Timber.w(
                    "删除下载来源时 sidecar 损坏，保留 tombstone 等待修复：行 %s",
                    snapshot.invalidLineNumbers.joinToString(),
                )
                false
            }
        }

    /**
     * 已落到 DELETING 的 source 若没有任何可证明 provenance，允许按 item/source 精确移除这些未知记录。
     *
     * 只要存在一条完整记录就不能走这里；完整唯一来源继续由正常 findItem 路径处理，完整冲突仍失败关闭。
     */
    private fun removeExactUnprovableSidecarForSource(source: FindroidSourceDto): Boolean =
        when (val snapshot = sidecar.allRecords()) {
            DownloadMediaReadResult.Missing -> true
            is DownloadMediaReadResult.Complete -> {
                val matching =
                    snapshot.records.filter {
                        it.itemId == source.itemId.toString() && it.sourceId == source.id
                    }
                if (matching.isEmpty() || matching.any { it.provenance() != null }) {
                    true
                } else {
                    matching.all { record -> sidecar.remove(record.canonicalIdentity()) } &&
                        sidecarMatchesNone(source.itemId, source.id)
                }
            }
            is DownloadMediaReadResult.Unreadable -> {
                Timber.w(snapshot.error, "删除未知来源时 sidecar 不可读，保留 tombstone 等待重试")
                false
            }
            is DownloadMediaReadResult.Corrupt -> {
                Timber.w(
                    "删除未知来源时 sidecar 损坏，保留 tombstone 等待修复：行 %s",
                    snapshot.invalidLineNumbers.joinToString(),
                )
                false
            }
        }

    private fun sidecarMatchesNone(itemId: UUID, sourceId: String): Boolean =
        when (val snapshot = sidecar.allRecords()) {
            DownloadMediaReadResult.Missing -> true
            is DownloadMediaReadResult.Complete ->
                snapshot.records.none { it.itemId == itemId.toString() && it.sourceId == sourceId }
            is DownloadMediaReadResult.Unreadable,
            is DownloadMediaReadResult.Corrupt -> false
        }

    private fun deleteSourceCompletionArtifacts(
        source: FindroidSourceDto,
        artifactGeneration: Long?,
        claimGeneration: Long,
    ): Boolean {
        if (artifactGeneration == null) return true
        val parent = File(source.path).parentFile ?: return deleteCompletionArtifacts(source.path)
        return DownloadCompletionCommitRules.sourceArtifacts(
                directory = parent,
                itemId = source.itemId.toString(),
                sourceId = source.id,
                artifactGeneration = artifactGeneration,
                claimGeneration = claimGeneration,
            )
            .all { artifact -> !artifact.exists() || artifact.delete() }
    }

    private suspend fun findSourceByHandle(handle: Long): FindroidSourceDto? =
        withContext(Dispatchers.IO) {
            database.getAllSources().firstOrNull { downloadTaskHandle(it.id) == handle }
        }

    private fun buildTask(
        source: FindroidSourceDto,
        status: DownloadTaskStatus,
        failureReason: DownloadFailureReason? = null,
        downloadedBytes: Long = source.downloadedBytes,
        totalBytes: Long = source.totalBytes,
        sidecarSnapshot: DownloadMediaReadResult = sidecar.allRecords(),
    ): DownloadTask {
        val runtimeState = runtime.value[source.id]
        val anchor = source.downloadOriginAnchor()
        val record = resolveExactSidecar(sidecarSnapshot, anchor, source.taskGeneration)
        return DownloadTask(
            itemId = source.itemId,
            sourceId = source.id,
            name = runtimeState?.name ?: source.name,
            path = source.path,
            downloadId = source.downloadId ?: downloadTaskHandle(source.id),
            status = status,
            failureReason = failureReason ?: source.failureReason?.toFailureReason(),
            downloadedBytes = downloadedBytes,
            totalBytes = totalBytes,
            updatedAt = System.currentTimeMillis(),
            speedBytesPerSecond = runtimeState?.speedBytesPerSecond ?: 0L,
            etaSeconds = runtimeState?.etaSeconds,
            retryCount = source.retryCount,
            nextRetryAt = source.nextRetryAt,
            taskGeneration = source.taskGeneration,
            mediaKind = record?.kind ?: DownloadMediaKind.VIDEO,
            albumName = record?.albumName,
            artist = record?.artist,
            serverId = anchor?.serverId,
            userId = anchor?.userId?.toString(),
            placement = record?.placement ?: DownloadPlacement.LEGACY,
        )
    }

    private fun FindroidSourceDto.downloadOriginAnchor(): DownloadOriginAnchor? =
        downloadOriginAnchor(
            itemId = itemId,
            sourceId = id.takeIf(String::isNotBlank),
            generation = taskGeneration,
            serverId = originServerId,
            userId = originUserId,
        )

    private fun DownloadIntentDto.downloadOriginAnchor(): DownloadOriginAnchor? =
        downloadOriginAnchor(
            itemId = itemId,
            sourceId = null,
            generation = taskGeneration,
            serverId = originServerId,
            userId = originUserId,
        )

    private fun downloadOriginAnchor(
        itemId: UUID,
        sourceId: String?,
        generation: Long,
        serverId: String?,
        userId: String?,
    ): DownloadOriginAnchor? =
        DownloadOriginAnchor(
            itemId = itemId,
            sourceId = sourceId,
            generation = generation,
            serverId = serverId?.takeIf(String::isNotBlank) ?: return null,
            userId = userId?.toUuidOrNull() ?: return null,
        )

    private fun resolveExactSidecar(
        snapshot: DownloadMediaReadResult,
        anchor: DownloadOriginAnchor?,
        expectedGeneration: Long,
    ): DownloadMediaRecord? {
        if (
            anchor == null ||
                anchor.generation != expectedGeneration ||
                snapshot !is DownloadMediaReadResult.Complete
        ) {
            return null
        }
        return snapshot.records.singleOrNull { record ->
            record.itemId.toUuidOrNull() == anchor.itemId &&
                if (anchor.sourceId == null) {
                    record.kind == DownloadMediaKind.MUSIC && record.sourceId.isNullOrBlank()
                } else {
                    record.sourceId == anchor.sourceId
                } &&
                record.serverId == anchor.serverId &&
                record.userId?.toUuidOrNull() == anchor.userId
        }
    }

    private suspend fun canonicalRefreshAt(samplingEpochMs: Long): CanonicalActiveTaskRefresh {
        val tasks = refreshDownloadTasks()
        val completedMediaRecords = downloadedMediaRecords()
        val completedCanonicalKeys =
            completedMediaRecords.mapTo(mutableSetOf()) { record ->
                record.canonicalIdentity().canonicalKey
            }
        return CanonicalActiveTaskRefresh(
            tasks = tasks,
            completedMediaRecords = completedMediaRecords,
            snapshot =
                DownloadControlPlaneRules.canonicalActiveTaskSnapshot(
                    tasks = tasks,
                    downloadedCanonicalKeys = completedCanonicalKeys,
                    samplingEpochMs = samplingEpochMs,
                ),
        )
    }

    /**
     * WorkManager acknowledges the exact [foregroundInfo] value by returning from setForeground and
     * entering [runQueue]. Until then asynchronous renders remain gated.
     */
    fun acknowledgeForegroundInfoPublished() {
        synchronized(foregroundNotificationStateLock) {
            val latestRefresh = latestPublishedCanonicalRefresh
            val latestEpoch = latestRefresh.snapshot.samplingEpochMs
            if (foregroundInfoAwaitingAck) {
                foregroundInfoAwaitingAck = false
                val builtEpoch = pendingForegroundInfoEpoch
                pendingForegroundInfoEpoch = 0L
                lastRenderedNotificationEpoch = maxOf(lastRenderedNotificationEpoch, builtEpoch)
                if (foregroundNotificationDirty || latestEpoch > builtEpoch) {
                    foregroundNotificationDirty = true
                    beginForegroundNotificationRequestLocked(latestRefresh)
                }
            }
        }
    }

    private fun updateForegroundNotificationNow(): DownloadDeleteTraceResult {
        val now = System.currentTimeMillis()
        val result =
            if (now - lastNotificationAt < NOTIFICATION_INTERVAL_MS) {
                DownloadDeleteTraceResult.THROTTLED
            } else {
                lastNotificationAt = now
                DownloadDeleteTraceResult.SCHEDULED
            }
        scope.launch {
            for (attempt in 1..NOTIFICATION_RETRY_ATTEMPTS) {
                try {
                    refreshCanonicalActiveTaskRefreshInternal(scheduleNotification = true)
                    return@launch
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "刷新 canonical 下载快照失败 attempt=$attempt")
                    if (attempt < NOTIFICATION_RETRY_ATTEMPTS) {
                        delay(notificationRetryDelayMs(attempt))
                    }
                }
            }
        }
        return result
    }

    private suspend fun publishForegroundNotificationChanges() {
        for (request in foregroundNotificationRequests) {
            for (attempt in 1..NOTIFICATION_RETRY_ATTEMPTS) {
                if (!isForegroundNotificationRequestCurrent(request.version)) {
                    break
                }
                try {
                    publishForegroundNotification(request)
                    break
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (error: Exception) {
                    Timber.w(error, "刷新下载前台通知失败")
                    if (attempt == NOTIFICATION_RETRY_ATTEMPTS) {
                        scheduleForegroundNotificationRetry(request)
                    } else {
                        delay(notificationRetryDelayMs(attempt))
                    }
                }
            }
        }
    }

    private suspend fun publishForegroundNotification(request: ForegroundNotificationRequest) {
        if (!isForegroundNotificationRequestCurrent(request.version)) {
            return
        }
        val waitMs =
            (lastNotificationAt + NOTIFICATION_INTERVAL_MS - System.currentTimeMillis())
                .coerceAtLeast(0L)
        if (waitMs > 0L) delay(waitMs)

        if (!isForegroundNotificationRequestCurrent(request.version)) {
            return
        }
        val snapshot = request.refresh.snapshot
        val aggregate = aggregateDownloadNotification(snapshot)
        synchronized(foregroundNotificationStateLock) {
            if (
                request.version != foregroundNotificationRequestVersion ||
                    !foregroundNotificationDirty ||
                    foregroundInfoAwaitingAck ||
                    request.refresh.snapshot.samplingEpochMs !=
                        latestPublishedCanonicalRefresh.snapshot.samplingEpochMs
            ) {
                return
            }
            if (aggregate.activeCount == 0) {
                lastRenderedNotificationEpoch =
                    maxOf(lastRenderedNotificationEpoch, snapshot.samplingEpochMs)
                lastNotificationAt = System.currentTimeMillis()
                foregroundNotificationDirty = false
                return
            }
            if (snapshot.samplingEpochMs <= lastRenderedNotificationEpoch) {
                foregroundNotificationDirty = false
                return
            }

            notifications.notifyForeground(aggregate)
            lastRenderedNotificationEpoch =
                maxOf(lastRenderedNotificationEpoch, snapshot.samplingEpochMs)
            lastNotificationAt = System.currentTimeMillis()
            foregroundNotificationDirty = false
        }
    }

    private fun isForegroundNotificationRequestCurrent(requestVersion: Long): Boolean =
        synchronized(foregroundNotificationStateLock) {
            requestVersion == foregroundNotificationRequestVersion &&
                foregroundNotificationDirty &&
                !foregroundInfoAwaitingAck &&
                latestPublishedCanonicalRefresh.snapshot.samplingEpochMs ==
                    lastScheduledNotificationEpoch
        }

    private fun beginForegroundNotificationRequestLocked(refresh: CanonicalActiveTaskRefresh) {
        if (refresh.snapshot.samplingEpochMs < lastScheduledNotificationEpoch) {
            return
        }
        lastScheduledNotificationEpoch =
            maxOf(lastScheduledNotificationEpoch, refresh.snapshot.samplingEpochMs)
        val requestVersion = ++foregroundNotificationRequestVersion
        foregroundNotificationTrailingJob?.cancel()
        foregroundNotificationTrailingJob = null
        foregroundNotificationTrailingVersion = 0L
        foregroundNotificationTrailingRetries = 0
        val request = ForegroundNotificationRequest(requestVersion, refresh)
        foregroundNotificationRequests.trySend(request)
    }

    private fun scheduleForegroundNotificationRetry(request: ForegroundNotificationRequest) {
        val requestVersion = request.version
        synchronized(foregroundNotificationStateLock) {
            if (
                requestVersion != foregroundNotificationRequestVersion ||
                    !foregroundNotificationDirty ||
                    foregroundInfoAwaitingAck
            ) {
                return
            }
            if (foregroundNotificationTrailingVersion != requestVersion) {
                foregroundNotificationTrailingJob?.cancel()
                foregroundNotificationTrailingJob = null
                foregroundNotificationTrailingVersion = requestVersion
                foregroundNotificationTrailingRetries = 0
            }
            if (
                foregroundNotificationTrailingRetries >= NOTIFICATION_TRAILING_RETRY_LIMIT ||
                    foregroundNotificationTrailingJob?.isActive == true
            ) {
                return
            }
            foregroundNotificationTrailingRetries += 1
            foregroundNotificationTrailingJob = scope.launch {
                val trailingJob = coroutineContext[Job]
                try {
                    delay(NOTIFICATION_RETRY_MAX_BACKOFF_MS)
                    synchronized(foregroundNotificationStateLock) {
                        if (foregroundNotificationTrailingJob === trailingJob) {
                            foregroundNotificationTrailingJob = null
                        }
                        val current =
                            requestVersion == foregroundNotificationRequestVersion &&
                                foregroundNotificationTrailingVersion == requestVersion &&
                                foregroundNotificationDirty &&
                                !foregroundInfoAwaitingAck
                        if (current) {
                            foregroundNotificationRequests.trySend(request)
                        }
                    }
                } finally {
                    synchronized(foregroundNotificationStateLock) {
                        if (foregroundNotificationTrailingJob === trailingJob) {
                            foregroundNotificationTrailingJob = null
                        }
                    }
                }
            }
        }
    }

    private fun notificationRetryDelayMs(attempt: Int): Long =
        (NOTIFICATION_RETRY_BASE_BACKOFF_MS shl (attempt - 1).coerceIn(0, 3)).coerceAtMost(
            NOTIFICATION_RETRY_MAX_BACKOFF_MS
        )

    private fun networkPolicyAllows(): Boolean {
        val manager =
            runCatching { context.getSystemService(ConnectivityManager::class.java) }.getOrNull()
                ?: return true
        val capabilities = runCatching {
            manager.activeNetwork?.let { network -> manager.getNetworkCapabilities(network) }
        }
            .getOrNull()
        if (capabilities == null) {
            // 无法判定（网络切换瞬间 / 系统未返回能力）：放行，交给传输层失败分类处理，避免误拦。
            Timber.d("下载网络策略：无法读取活动网络能力，默认允许")
            return true
        }
        // W57：「仅 Wi-Fi 下载」不再看系统计费标记——Wi-Fi / 以太网直接允许（修复家庭 Wi-Fi 被判计费时永远等待）。
        val wifiOrEthernet =
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
        // 漫游只对蜂窝网络有意义（Wi-Fi 不因“无 NOT_ROAMING 能力”被误拦）。
        val cellular = capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
        val roaming =
            cellular && !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_ROAMING)
        return when (
            DownloadNetworkRules.decide(
                isWifiOrEthernet = wifiOrEthernet,
                isCellular = cellular,
                isRoaming = roaming,
                allowMobileData = appPreferences.getValue(appPreferences.downloadOverMobileData),
                allowRoaming = appPreferences.getValue(appPreferences.downloadWhenRoaming),
            )
        ) {
            DownloadNetworkDecision.ALLOW -> true
            DownloadNetworkDecision.WAIT_FOR_MOBILE_DATA -> {
                Timber.i("下载网络策略：非 Wi-Fi / 以太网且未允许移动数据，等待")
                false
            }
            DownloadNetworkDecision.WAIT_FOR_ROAMING -> {
                Timber.i("下载网络策略：蜂窝漫游且未允许，等待")
                false
            }
        }
    }

    /** 当前是否有「已验证可用」的网络（断网退避判定用）。 */
    private fun hasValidatedInternet(): Boolean {
        val manager = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val capabilities =
            runCatching {
                manager.activeNetwork?.let { network -> manager.getNetworkCapabilities(network) }
            }
                .getOrNull() ?: return false
        return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    /** 网络恢复：清掉网络类任务的退避时间并立即唤醒队列。 */
    private suspend fun wakeNetworkBlockedTasks() {
        val now = System.currentTimeMillis()
        val blocked =
            withContext(Dispatchers.IO) {
                database.getPendingSources().filter { source ->
                    source.taskStatus.toTaskStatus() == DownloadTaskStatus.PENDING &&
                        source.failureReason.toFailureReason() ==
                            DownloadFailureReason.NETWORK_UNAVAILABLE
                }
            }
        if (blocked.isEmpty()) return
        for (source in blocked) {
            database.setSourceRetryIfCurrent(
                source.id,
                source.taskGeneration,
                source.retryCount,
                0L,
                now,
            )
        }
        ensureEngineRunning(forceStart = true)
        Timber.i("网络恢复：唤醒 %d 个等待网络的下载任务", blocked.size)
    }

    private data class TaskRuntime(
        val name: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val speedBytesPerSecond: Long,
        val etaSeconds: Long?,
        val validator: String?,
    )

    private data class SnapshotCacheKey(
        val serverId: String?,
        val userId: String?,
        val itemId: UUID,
    )

    /** W63：节目 / 季快照缓存条目（TTL 内同剧批量入队只网络拉取一次）。 */
    private data class CachedSnapshot<T>(val value: T, val savedAt: Long) {
        fun isFresh(): Boolean = System.currentTimeMillis() - savedAt <= SNAPSHOT_TTL_MS
    }

    internal companion object {
        fun createForTest(
            context: Context,
            database: ServerDatabaseDao,
            jellyfinRepository: JellyfinRepository,
            readerRepository: ReaderRepository,
            appPreferences: AppPreferences,
            imageCacheStore: ImageCacheStore,
            workManager: WorkManager,
            httpClient: OkHttpClient,
            notifications: DownloadNotificationGateway,
            registerNetworkCallback: (ConnectivityManager.NetworkCallback) -> Unit,
            externalStorageState: (File) -> String = { Environment.getExternalStorageState(it) },
            availableBytes: (File) -> Long = { directory -> StatFs(directory.path).availableBytes },
            workGateway: DownloadWorkGateway? = null,
            downloadTransfer: DownloadTransfer? = null,
            imageFinalizationScheduler: DownloadImageFinalizationScheduler? = null,
            intentResolutionDispatcher: CoroutineDispatcher = Dispatchers.IO,
            intentResolutionDeadlineScheduler: DownloadIntentDeadlineScheduler =
                CoroutineDownloadIntentDeadlineScheduler,
            intentResolutionTimeoutMs: Long = DEFAULT_INTENT_RESOLUTION_TIMEOUT_MS,
        ): DownloaderImpl =
            DownloaderImpl(
                context = context,
                database = database,
                jellyfinRepository = jellyfinRepository,
                readerRepository = readerRepository,
                appPreferences = appPreferences,
                imageCacheStore = imageCacheStore,
                workManager = workManager,
                httpClient = httpClient,
                notifications = notifications,
                registerNetworkCallback = registerNetworkCallback,
                externalStorageState = externalStorageState,
                availableBytes = availableBytes,
                workGatewayOverride = workGateway,
                downloadTransferOverride = downloadTransfer,
                imageFinalizationSchedulerOverride = imageFinalizationScheduler,
                intentResolutionDispatcher = intentResolutionDispatcher,
                intentResolutionDeadlineScheduler = intentResolutionDeadlineScheduler,
                intentResolutionTimeoutMs = intentResolutionTimeoutMs,
            )

        /** 自研引擎写入 sources 行的版本标记（旧 DownloadManager 行为 0）。 */
        const val ENGINE_VERSION = 1

        /** 进度落库 / 通知刷新间隔。 */
        const val PERSIST_INTERVAL_MS = 1_000L
        const val NOTIFICATION_INTERVAL_MS = 1_000L
        const val NOTIFICATION_RETRY_ATTEMPTS = 4
        const val NOTIFICATION_TRAILING_RETRY_LIMIT = 1
        const val NOTIFICATION_RECOVERY_MAX_ATTEMPTS =
            NOTIFICATION_RETRY_ATTEMPTS * (NOTIFICATION_TRAILING_RETRY_LIMIT + 1)
        const val NOTIFICATION_RETRY_BASE_BACKOFF_MS = 100L
        const val NOTIFICATION_RETRY_MAX_BACKOFF_MS = 1_000L

        /** W9-T1（W7-F7）：本轮 0 领取时的最小重排退避，杜绝 0 延迟重排 worker 的高频自旋。 */
        const val CLAIM_REJECTION_MIN_DELAY_MS = 1_000L

        /** W63：节目 / 季快照缓存有效期。 */
        const val SNAPSHOT_TTL_MS = 10 * 60 * 1_000L

        /** W84/W90-A2：持久化接收意图的后台解析并发与单轮快照上限。 */
        const val INTENT_RESOLVE_CONCURRENCY = 6
        const val INTENT_RESOLVE_BATCH_SIZE = 64
        const val DEFAULT_INTENT_RESOLUTION_TIMEOUT_MS = 15_000L

        const val LEGACY_PROVENANCE_UNAVAILABLE = "下载来源不可证明，请重新下载"
        const val INTENT_RECONCILIATION_FAILED = "下载来源恢复失败，请重试"
    }
}

/** W50 唯一下载引擎任务名。 */
internal const val DOWNLOAD_ENGINE_WORK_NAME = "downloadEngine"

/** W90-A2：无前台 intent 解析唯一工作链。 */
internal const val DOWNLOAD_INTENT_WORK_NAME = "downloadIntent"

/** sourceId → 稳定的 UI 句柄（替代旧 DownloadManager id 语义，不持久化数值）。 */
internal fun downloadTaskHandle(sourceId: String): Long =
    sourceId.hashCode().toLong() and 0xFFFFFFFFL

internal const val INTENT_SOURCE_PREFIX = "intent:"

internal fun intentSourceId(itemId: UUID): String = "$INTENT_SOURCE_PREFIX$itemId"

private data class DownloadIntentSourceSnapshot(
    val id: String,
    val generation: Long,
)

internal class DownloadIntentMutations(
    private val beginCancellation: suspend (UUID, Long, Long) -> DownloadIntentDto?,
    private val beginDeletion: suspend (UUID, Long, Long, String?) -> DownloadIntentDto?,
) {
    suspend fun cancel(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
    ): DownloadIntentDto? = beginCancellation(itemId, expectedGeneration, updatedAt)

    suspend fun delete(
        itemId: UUID,
        expectedGeneration: Long,
        updatedAt: Long,
        failureDetail: String?,
    ): DownloadIntentDto? = beginDeletion(itemId, expectedGeneration, updatedAt, failureDetail)
}

/** 自研引擎状态 → DownloadManager 常量（旧 UI 轮询兼容；仅常量映射，不调用系统下载器）。 */
internal fun DownloadTaskStatus.toDownloadManagerStatus(): Int =
    when (this) {
        DownloadTaskStatus.PENDING -> DownloadManager.STATUS_PENDING
        DownloadTaskStatus.RUNNING -> DownloadManager.STATUS_RUNNING
        DownloadTaskStatus.PAUSED -> DownloadManager.STATUS_PAUSED
        DownloadTaskStatus.COMPLETED -> DownloadManager.STATUS_SUCCESSFUL
        DownloadTaskStatus.FAILED -> DownloadManager.STATUS_FAILED
        DownloadTaskStatus.DELETING -> DownloadManager.STATUS_FAILED
    }
