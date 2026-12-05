package com.zhangwenkang.cinefin.film.presentation.downloads

import com.zhangwenkang.cinefin.database.DownloadedEpisodeHierarchy
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.utils.CanonicalDownloadAction
import com.zhangwenkang.cinefin.utils.DownloadCanonicalIdentity
import com.zhangwenkang.cinefin.utils.DownloadIndexReconciliationReport
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import com.zhangwenkang.cinefin.utils.DownloadStorageUsage
import com.zhangwenkang.cinefin.utils.DownloadTask
import com.zhangwenkang.cinefin.utils.DownloadTaskGroup
import com.zhangwenkang.cinefin.utils.DownloadTaskRules
import com.zhangwenkang.cinefin.utils.DownloadTaskStatus
import com.zhangwenkang.cinefin.utils.downloadIdentity
import java.util.UUID

/** W34：媒体类型筛选（全部 / 视频 / 音乐 / 书籍）。 */
enum class DownloadMediaFilter {
    ALL,
    VIDEO,
    MUSIC,
    BOOK,
}

/** 删除批次开始时冻结的失败恢复元数据；不依赖刷新后的容器快照。 */
data class DownloadDeletionRecoveryEntry(
    val entryKey: String,
    val canonicalIdentity: DownloadCanonicalIdentity,
)

/** 一次批次结果的最小可见摘要；只用于展示收敛数，不作为删除状态真源。 */
data class DownloadDeletionSummary(
    val containerKey: String?,
    val totalCount: Int,
    val convergedCount: Int,
    val failedCount: Int,
    val supersededCount: Int,
)

internal fun DownloadDeletionRecoveryEntry.toDeletionEntry(): DownloadHierarchyEntry =
    DownloadHierarchyEntry(
        itemId = UUID.fromString(canonicalIdentity.itemId),
        name = "",
        mediaKind = canonicalIdentity.mediaKind,
        status = DownloadTaskStatus.FAILED,
        sourceId = canonicalIdentity.sourceId,
        serverId = canonicalIdentity.serverId,
        userId = canonicalIdentity.userId,
    )

/** W32 下载管理页 UI 状态：进行中 / 已完成 / 失败三组 + 多选 + 存储占用；W34 追加层级容器。 */
data class DownloadManagerState(
    val isLoading: Boolean = true,
    val activeTasks: List<DownloadTask> = emptyList(),
    val failedTasks: List<DownloadTask> = emptyList(),
    val completed: List<CompletedDownload> = emptyList(),
    val activeContainers: List<DownloadHierarchyContainer> = emptyList(),
    val completedContainers: List<DownloadHierarchyContainer> = emptyList(),
    val failedContainers: List<DownloadHierarchyContainer> = emptyList(),
    /** W34：已展开的容器 key（默认全部折叠，用户点开后写入）。 */
    val expandedKeys: Set<String> = emptySet(),
    val mediaFilter: DownloadMediaFilter = DownloadMediaFilter.ALL,
    /**
     * W7-T4：按媒体类型分槽记忆的折叠状态（切换筛选时互换；内存态，不落盘）。
     *
     * 46 口径：类型筛选 chips 即分区载体——不同媒体类型不共享折叠 / 选择 / 排序状态。
     */
    val expandedKeysByFilter: Map<DownloadMediaFilter, Set<String>> = emptyMap(),
    /** W7-T4：按媒体类型分槽记忆的多选状态（切换筛选时互换；内存态，不落盘）。 */
    val selectionByFilter: Map<DownloadMediaFilter, List<String>> = emptyMap(),
    /** W7-T4：按媒体类型分槽的用户排序选择（默认 = 现有分组排序；不落盘）。 */
    val sortModes: Map<DownloadMediaFilter, DownloadSortMode> = emptyMap(),
    /**
     * W7-T5（需求 09）：系统通知总开关 / Android 13+ `POST_NOTIFICATIONS` 是否可用。
     *
     * 默认 true，避免未查询前误报；ViewModel 创建与页面回前台时刷新。
     */
    val notificationsEnabled: Boolean = true,
    /** W7-T5：本会话已点过通知权限引导（进程内，不落盘）。 */
    val notificationPermissionNudgeDismissed: Boolean = false,
    /** W34：书籍离线文件占用（阅读器 `books/`，不在 DownloadManager 目录里）。 */
    val bookStorageBytes: Long = 0L,
    val storage: DownloadStorageUsage = DownloadStorageUsage(0L, 0L, 0L),
    val selectionMode: Boolean = false,
    /** 用户点选顺序即播放计划顺序；同一 key 只出现一次。 */
    val selection: List<String> = emptyList(),
    /** 本机已受理、仍等待任务调用 / 状态落地结果的下载动作。 */
    val pendingActions: Map<String, DownloadPendingAction> = emptyMap(),
    /** DELETE pending 的进程内批次所有权；同一 current key 可被多个批次共同拥有。 */
    val deletionPendingBatches: Map<String, Set<Long>> = emptyMap(),
    /** 删除请求开始时冻结的 key 到 refresh 后当前 logical alias 的进程内映射。 */
    val deletionAliases: Map<String, String> = emptyMap(),
    /** alias 请求 key 对应的 active deletion batches；批次结束只移除自身所有权。 */
    val deletionAliasBatches: Map<String, Set<Long>> = emptyMap(),
    /** canonical refresh 失败时的可见信号；已有页面快照继续保留。 */
    val refreshFailure: DownloadRefreshFailure? = null,
    /** 批次动作失败后的可见终态；下一次选择或动作开始时清除。 */
    val actionFailure: DownloadActionFailure? = null,
    val deletionFailureReason: DownloadDeletionFailureReason? = null,
    /** 本次删除批次开始时的不可变恢复元数据，只保留仍失败的候选。 */
    val deletionRecoveryEntries: List<DownloadDeletionRecoveryEntry> = emptyList(),
    /** 最近一次已收敛批次的结果摘要；仅用于“已收敛 X/N”的用户可见投影。 */
    val deletionSummary: DownloadDeletionSummary? = null,
    /** W9：下载索引对账（dry-run 先行；清理只删 orphanMedia）。 */
    val indexReconciliation: DownloadIndexReconciliationState =
        DownloadIndexReconciliationState.Idle,
) {
    val activeCount: Int
        get() = activeContainers.flatMap { it.descendantEntries() }.distinctBy { it.key }.size

    val completedCount: Int
        get() = completedContainers.size

    val failedCount: Int
        get() = failedContainers.flatMap { it.descendantEntries() }.distinctBy { it.key }.size

    val hasSelection: Boolean
        get() = selection.isNotEmpty()

    /** W7-T4：当前媒体筛选下的用户排序（未选过 = 现有分组排序）。 */
    val sortMode: DownloadSortMode
        get() = sortModes[mediaFilter] ?: DownloadSortMode.DEFAULT

    /** 三组容器合并（钻取详情页按 key 查找 / 批量操作用）。 */
    val allContainers: List<DownloadHierarchyContainer>
        get() = activeContainers + completedContainers + failedContainers

    /** 按容器 key 查找（W59 钻取详情页）：不存在（已删除 / 换筛选）返回 null。 */
    fun containerFor(key: String): DownloadHierarchyContainer? = allContainers.firstOrNull {
        it.key == key
    }

    /** 当前筛选下的容器（按标题 / 更新时间排序由构建器给出）。 */
    fun containersFor(group: DownloadTaskGroup): List<DownloadHierarchyContainer> =
        when (group) {
            DownloadTaskGroup.ACTIVE -> activeContainers
            DownloadTaskGroup.COMPLETED -> completedContainers
            DownloadTaskGroup.FAILED -> failedContainers
        }.filter { container -> mediaFilter.matches(container.mediaKind) }

    val filteredActiveCount: Int
        get() = activeContainers.count { mediaFilter.matches(it.mediaKind) }

    val filteredCompletedCount: Int
        get() = completedContainers.count { mediaFilter.matches(it.mediaKind) }

    val filteredFailedCount: Int
        get() = failedContainers.count { mediaFilter.matches(it.mediaKind) }

    /** W34：当前选中的层级条目（供多选操作栏判断可暂停 / 可重试）。 */
    val selectedEntries: List<DownloadHierarchyEntry>
        get() {
            val byKey =
                (activeContainers + completedContainers + failedContainers)
                    .flatMap { container -> container.descendantEntries() }
                    .distinctBy { it.key }
                    .associateBy { it.key }
            return selection.mapNotNull(byKey::get)
        }

    val selectedTasks: List<DownloadTask>
        get() = selectedEntries.mapNotNull { entry -> entry.task }
}

enum class DownloadPendingAction {
    PLAY,
    PAUSE,
    RESUME,
    RETRY,
    DELETE,
}

enum class DownloadContainerTaskAction {
    PAUSE,
    RESUME,
    RETRY,
}

data class DownloadContainerTaskActionSpec(
    val action: DownloadContainerTaskAction,
    val eligibleTaskKeys: Set<String>,
)

/** 顶层容器动作资格；按容器内真实任务状态计算，而不是复用聚合展示状态。 */
fun DownloadHierarchyContainer.taskActionSpecs(): List<DownloadContainerTaskActionSpec> {
    return DownloadContainerTaskAction.entries.mapNotNull { action ->
        val eligibleTaskKeys =
            allEntries()
                .filter { entry -> entry.supports(action) }
                .map(DownloadHierarchyEntry::key)
                .toSet()
        if (eligibleTaskKeys.isEmpty()) null
        else DownloadContainerTaskActionSpec(action, eligibleTaskKeys)
    }
}

/** 只解析规格声明且当前仍可执行的任务；防止刷新竞态把动作扩散到其他状态。 */
fun DownloadHierarchyContainer.tasksForTaskAction(
    spec: DownloadContainerTaskActionSpec
): List<DownloadTask> =
    allEntries()
        .filter { entry -> entry.key in spec.eligibleTaskKeys && entry.supports(spec.action) }
        .mapNotNull(DownloadHierarchyEntry::task)
        .distinctBy(::taskKey)

private fun DownloadHierarchyEntry.supports(action: DownloadContainerTaskAction): Boolean =
    when (action) {
        DownloadContainerTaskAction.PAUSE ->
            canonicalActions?.contains(CanonicalDownloadAction.PAUSE)
                ?: task?.let(DownloadTaskRules::canPause)
                ?: false
        DownloadContainerTaskAction.RESUME ->
            canonicalActions?.contains(CanonicalDownloadAction.RESUME)
                ?: task?.let(DownloadTaskRules::canResume)
                ?: false
        DownloadContainerTaskAction.RETRY ->
            task?.let { candidate -> DownloadTaskRules.canRetry(candidate.status) } ?: false
    }

enum class DownloadActionFailure {
    PLAY,
    PAUSE,
    RESUME,
    RETRY,
    DELETE,
}

enum class DownloadRefreshFailure {
    CANONICAL_SNAPSHOT
}

enum class DownloadDeletionFailureReason {
    SUPERSEDED
}

fun DownloadManagerState.beginPending(
    action: DownloadPendingAction,
    keys: Collection<String> = selection,
): DownloadManagerState =
    copy(
        pendingActions = pendingActions + keys.associateWith { action },
        actionFailure = null,
        deletionFailureReason = null,
        deletionSummary = null,
    )

internal fun DownloadManagerState.beginDeletionBatch(
    batchId: Long,
    keys: Collection<String>,
): DownloadManagerState =
    beginPending(DownloadPendingAction.DELETE, keys)
        .copy(
            deletionPendingBatches =
                deletionPendingBatches +
                    keys.associateWith { key -> deletionPendingBatches[key].orEmpty() + batchId }
        )

fun DownloadManagerState.finishPending(keys: Set<String>): DownloadManagerState =
    (copy(
            pendingActions = pendingActions - keys,
            deletionPendingBatches = deletionPendingBatches - keys,
            deletionAliasBatches = deletionAliasBatches - keys,
        ))
        .withAliasesOwnedByCurrentKeys()

internal fun DownloadManagerState.finishDeletionBatch(batchId: Long): DownloadManagerState {
    val retainedOwners =
        deletionPendingBatches
            .mapValues { (_, owners) -> owners - batchId }
            .filterValues { owners -> owners.isNotEmpty() }
    val retainedAliasBatches =
        deletionAliasBatches
            .mapValues { (_, owners) -> owners - batchId }
            .filterValues { owners -> owners.isNotEmpty() }
    val completedKeys = deletionPendingBatches.keys - retainedOwners.keys
    return copy(
            pendingActions = pendingActions - completedKeys,
            deletionPendingBatches = retainedOwners,
            deletionAliasBatches = retainedAliasBatches,
        )
        .withAliasesOwnedByCurrentKeys()
}

internal fun DownloadManagerState.resolveDeletionKey(key: String): String =
    deletionAliases[key]?.takeIf { currentKey ->
        currentKey in deletionPendingBatches && deletionAliasBatches[key].orEmpty().isNotEmpty()
    } ?: key

internal fun DownloadManagerState.resolveDeletionResult(
    result: DownloadDeletionResult
): DownloadDeletionResult =
    DownloadDeletionResult(
        succeededKeys = result.succeededKeys.mapTo(linkedSetOf(), ::resolveDeletionKey),
        failedKeys = result.failedKeys.mapTo(linkedSetOf(), ::resolveDeletionKey),
        supersededKeys = result.supersededKeys.mapTo(linkedSetOf(), ::resolveDeletionKey),
    )

fun DownloadManagerState.failPending(
    action: DownloadPendingAction,
    keys: Set<String>,
): DownloadManagerState =
    (copy(
            pendingActions = pendingActions - keys,
            deletionPendingBatches = deletionPendingBatches - keys,
            deletionAliasBatches = deletionAliasBatches - keys,
            actionFailure =
                when (action) {
                    DownloadPendingAction.PLAY -> DownloadActionFailure.PLAY
                    DownloadPendingAction.PAUSE -> DownloadActionFailure.PAUSE
                    DownloadPendingAction.RESUME -> DownloadActionFailure.RESUME
                    DownloadPendingAction.RETRY -> DownloadActionFailure.RETRY
                    DownloadPendingAction.DELETE -> DownloadActionFailure.DELETE
                },
            deletionFailureReason = null,
        ))
        .withAliasesOwnedByCurrentKeys()

private fun DownloadManagerState.withAliasesOwnedByCurrentKeys(): DownloadManagerState {
    val retainedAliases = deletionAliases.filter { (requestKey, currentKey) ->
        currentKey in deletionPendingBatches &&
            deletionAliasBatches[requestKey].orEmpty().isNotEmpty()
    }
    return copy(
        deletionAliases = retainedAliases,
        deletionAliasBatches = deletionAliasBatches.filterKeys { it in retainedAliases },
    )
}

private fun DownloadHierarchyContainer.descendantEntries(): List<DownloadHierarchyEntry> =
    children.flatMap { child ->
        when (child) {
            is DownloadHierarchyLeaf -> listOf(child.entry)
            is DownloadHierarchySubContainer -> child.children.map { it.entry }
        }
    }

private fun DownloadMediaFilter.matches(kind: DownloadMediaKind): Boolean =
    when (this) {
        DownloadMediaFilter.ALL -> true
        DownloadMediaFilter.VIDEO -> kind == DownloadMediaKind.VIDEO
        DownloadMediaFilter.MUSIC -> kind == DownloadMediaKind.MUSIC
        DownloadMediaFilter.BOOK -> kind == DownloadMediaKind.BOOK
    }

/** 已完成条目：source 为 null 表示这是剧集容器（只能点进去，不能在下载页直接删除）。 */
data class CompletedDownload(
    val item: FindroidItem,
    val source: FindroidSource?,
    val sizeBytes: Long,
    /** W34：剧集的节目 / 季归属；非剧集为 null。 */
    val episode: DownloadedEpisodeHierarchy? = null,
) {
    val key: String
        get() = completedKey(item)

    val canDelete: Boolean
        get() = source != null
}

/**
 * W9：下载索引对账对话框状态。
 *
 * [Ready] 是唯一允许清理的状态；[Scanning] / [Failed] 下没有可用报告，UI 不提供删除入口。
 */
sealed interface DownloadIndexReconciliationState {
    data object Idle : DownloadIndexReconciliationState

    data object Scanning : DownloadIndexReconciliationState

    data class Ready(
        val report: DownloadIndexReconciliationReport,
        val deleting: Boolean = false,
    ) : DownloadIndexReconciliationState

    data object Failed : DownloadIndexReconciliationState
}

sealed interface DownloadAction {
    data class ToggleSelection(val key: String) : DownloadAction

    data object ToggleSelectionMode : DownloadAction

    data object ClearSelection : DownloadAction

    /** W34：展开 / 折叠层级容器。 */
    data class ToggleContainer(val key: String) : DownloadAction

    /** W34：媒体类型筛选。 */
    data class SetMediaFilter(val filter: DownloadMediaFilter) : DownloadAction

    /** W7-T4：用户排序（名称 / 下载时间 / 大小 / 默认分组）；只作用于当前页签 + 当前筛选的同级节点。 */
    data class SetSortMode(val mode: DownloadSortMode) : DownloadAction

    /** W34：选中层级里的单个条目。 */
    data class ToggleEntry(val key: String) : DownloadAction

    /** W34：删除层级里的单个条目（任务或已完成 / 离线书籍）。 */
    data class DeleteEntry(val key: String) : DownloadAction

    /** W34：打开层级条目（已完成条目 / 书籍）。 */
    data class OpenEntry(val key: String) : DownloadAction

    /** W34：删除整个层级容器（含下载中 / 已完成子项）。 */
    data class DeleteContainer(val key: String, val entryKeys: Set<String>? = null) : DownloadAction

    /** W36：切换单个已完成条目的「允许离线模式观看」。 */
    data class ToggleOffline(val key: String) : DownloadAction

    /** W36：容器级（节目 / 专辑 / 季）批量切换「允许离线模式观看」。 */
    data class SetContainerOffline(val key: String, val allow: Boolean) : DownloadAction

    /** W59：详情页「全部暂停」——容器内所有可暂停任务。 */
    data class PauseContainer(
        val key: String,
        val eligibleTaskKeys: Set<String>,
    ) : DownloadAction

    /** W59：详情页「全部继续」——容器内所有可继续任务。 */
    data class ResumeContainer(
        val key: String,
        val eligibleTaskKeys: Set<String>,
    ) : DownloadAction

    /** 顶层容器卡片的「重试」——只重试容器内处于失败态的任务。 */
    data class RetryContainer(
        val key: String,
        val eligibleTaskKeys: Set<String>,
    ) : DownloadAction

    /** W59：书籍行可见时触发一次封面懒生成（本地已下载书籍走本地文件，不联网）。 */
    data class EnsureBookCover(val itemId: UUID) : DownloadAction

    /**
     * W7-T3：书籍行暂停 / 继续 / 重试。
     *
     * 书籍走独立 `bookDownloadTasks` 链路，没有 `DownloadTask`，只能按条目 key 路由到 `ReaderRepository`。
     */
    data class PauseBook(val key: String) : DownloadAction

    data class ResumeBook(val key: String) : DownloadAction

    data class RetryBook(val key: String) : DownloadAction

    data object PauseSelected : DownloadAction

    data object ResumeSelected : DownloadAction

    data object RetrySelected : DownloadAction

    data object RetryAllFailures : DownloadAction

    data class SelectKeys(val keys: List<String>) : DownloadAction

    data object DeleteSelected : DownloadAction

    /** 播放当前选中的已完成同类型条目。 */
    data object PlaySelected : DownloadAction

    data class Pause(val task: DownloadTask) : DownloadAction

    data class Resume(val task: DownloadTask) : DownloadAction

    data class Retry(val task: DownloadTask) : DownloadAction

    data class DeleteTask(val task: DownloadTask) : DownloadAction

    data class DeleteCompleted(val download: CompletedDownload) : DownloadAction

    data class Open(val item: FindroidItem) : DownloadAction

    /** W9：下载索引对账 dry-run（对话框随之打开）。 */
    data object ReconcileIndex : DownloadAction

    /** W9：删除对账报告里的孤儿媒体文件（只删 orphanMedia）。 */
    data class DeleteOrphanIndexFiles(val relativePaths: List<String>) : DownloadAction
}

sealed interface DownloadPlaybackRequest {
    data class Music(val itemIds: List<UUID>) : DownloadPlaybackRequest

    data class Video(val items: List<FindroidItem>) : DownloadPlaybackRequest
}

fun taskKey(task: DownloadTask): String = "item:" + task.downloadIdentity().canonicalKey

fun completedKey(item: FindroidItem): String = "completed:${item.id}"
