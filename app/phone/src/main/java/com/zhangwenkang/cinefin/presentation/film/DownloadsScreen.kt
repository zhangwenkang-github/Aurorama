package com.zhangwenkang.cinefin.presentation.film

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhangwenkang.cinefin.R
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButton
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButtonSize
import com.zhangwenkang.cinefin.core.presentation.components.CinefinButtonVariant
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCard
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCategoryMenu
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCategoryMenuOption
import com.zhangwenkang.cinefin.core.presentation.components.CinefinEmptyState
import com.zhangwenkang.cinefin.core.presentation.components.CinefinFilterChip
import com.zhangwenkang.cinefin.core.presentation.components.CinefinIconButton
import com.zhangwenkang.cinefin.core.presentation.components.CinefinPageTopBar
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadAction
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadActionFailure
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadBookSection
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadBookSectionGroup
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadBookSectionRules
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadDeletionFailureReason
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadDetailRow
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadDrilldownRules
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadFormatRules
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyBuilder
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyContainer
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyEntry
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyLeaf
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchyRow
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadHierarchySubContainer
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadManagerState
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadMediaFilter
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadPendingAction
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadPlaybackRequest
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadSelectionRules
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadSortMode
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadSortRules
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadsViewModel
import com.zhangwenkang.cinefin.film.presentation.downloads.allEntries
import com.zhangwenkang.cinefin.film.presentation.downloads.deletionProjection
import com.zhangwenkang.cinefin.film.presentation.downloads.detailRows
import com.zhangwenkang.cinefin.film.presentation.downloads.shouldShowNotificationPermissionNudge
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadBookSectionHeader
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadConfirmDialog
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadDrilldownHeader
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadGridBlock
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadGridGrouping
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadIndexReconcileDialog
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadLeafCard
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadListMetrics
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadListSkeleton
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadSeasonCard
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadSelectionActionId
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadSelectionActionSpec
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadSidebarVideoRow
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadSortMenu
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadTopLevelCard
import com.zhangwenkang.cinefin.presentation.film.downloads.DownloadTopLevelRow
import com.zhangwenkang.cinefin.presentation.film.downloads.deletionStatusText
import com.zhangwenkang.cinefin.presentation.film.downloads.downloadSelectionActionSpecs
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchEvent
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchViewModel
import com.zhangwenkang.cinefin.presentation.selection.startVideoQueuePlayback
import com.zhangwenkang.cinefin.presentation.utils.rememberPageGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberSafePadding
import com.zhangwenkang.cinefin.utils.DownloadDeleteTraceRuntime
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import com.zhangwenkang.cinefin.utils.DownloadStorageUsage
import com.zhangwenkang.cinefin.utils.DownloadTaskGroup
import com.zhangwenkang.cinefin.utils.DownloadTaskStatus
import com.zhangwenkang.cinefin.utils.safeAttached
import com.zhangwenkang.cinefin.utils.safeDisposed
import java.util.UUID
import kotlinx.serialization.Serializable

@Composable
fun DownloadsScreen(
    /** 抽屉入口；null = 当前形态没有抽屉（手机 Compact，W6-R6N）。 */
    onOpenDrawer: (() -> Unit)?,
    onItemClick: (item: FindroidItem) -> Unit,
    onPlayMusicItemIds: (List<UUID>) -> Unit = {},
    initialTab: DownloadTab = DownloadTab.ACTIVE,
    requestId: Long = 0L,
    viewModel: DownloadsViewModel = hiltViewModel(),
    batchViewModel: MediaBatchViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current

    LaunchedEffect(Unit) { viewModel.start() }
    DisposableEffect(Unit) { onDispose { viewModel.stop() } }
    // W7-T5（需求 09）：从系统设置返回后重查通知权限，已授权则引导条自动消失。
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshNotificationPermission() }
    LaunchedEffect(viewModel) {
        viewModel.playbackRequests.collect { request ->
            when (request) {
                is DownloadPlaybackRequest.Music -> onPlayMusicItemIds(request.itemIds)
                is DownloadPlaybackRequest.Video -> batchViewModel.playSelected(request.items)
            }
        }
    }
    LaunchedEffect(batchViewModel) {
        batchViewModel.events.collect { event ->
            if (event is MediaBatchEvent.PlayQueue) {
                context.startVideoQueuePlayback(event.entries)
            }
        }
    }

    DownloadsScreenLayout(
        onOpenDrawer = onOpenDrawer,
        state = state,
        initialTab = initialTab,
        requestId = requestId,
        onAction = { action ->
            when (action) {
                is DownloadAction.Open -> onItemClick(action.item)
                // W9-T5（F4）：已完成音乐单击 = 本地播放（不发 Items）；其余条目维持既有详情解析。
                is DownloadAction.OpenEntry ->
                    if (!viewModel.playMusicEntry(action.key)) {
                        viewModel.resolveEntryItem(action.key, onItemClick)
                    }
                else -> viewModel.onAction(action)
            }
        },
        onPlayMusicEntry = { key -> viewModel.playMusicEntry(key) },
        onOpenNotificationSettings = {
            viewModel.onNotificationPermissionNudgeOpened()
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                )
            }
        },
    )
}

/** W59 页签顺序 = 用户口径「进行中 → 失败 → 已完成」。 */
@Serializable
enum class DownloadTab {
    ACTIVE,
    FAILED,
    COMPLETED,
}

private sealed interface PendingDelete {
    data class Entry(val key: String, val title: String) : PendingDelete

    data class Container(val key: String, val title: String, val entryKeys: Set<String>) :
        PendingDelete

    data object Selection : PendingDelete
}

@Composable
private fun DownloadsScreenLayout(
    onOpenDrawer: (() -> Unit)?,
    state: DownloadManagerState,
    initialTab: DownloadTab,
    requestId: Long,
    onAction: (DownloadAction) -> Unit,
    onPlayMusicEntry: (String) -> Unit,
    onOpenNotificationSettings: () -> Unit,
) {
    val colors = LocalCinefinColors.current
    val safePadding = rememberSafePadding(handleStartInsets = false)
    val pageGutter = rememberPageGutter()
    val horizontalPadding = safePadding.start + pageGutter
    val compact = LocalConfiguration.current.screenWidthDp < 600
    val split =
        !compact && state.mediaFilter in listOf(DownloadMediaFilter.ALL, DownloadMediaFilter.VIDEO)
    val scrollStates = rememberSaveableStateHolder()
    var tab by rememberSaveable(requestId, initialTab) { mutableStateOf(initialTab) }
    var pendingDelete by remember { mutableStateOf<PendingDelete?>(null) }
    var showIndexReconcile by remember { mutableStateOf(false) }
    var containerKey by rememberSaveable(requestId, initialTab) { mutableStateOf<String?>(null) }
    var seasonKey by rememberSaveable(requestId, initialTab) { mutableStateOf<String?>(null) }
    var entryKey by rememberSaveable(requestId, initialTab) { mutableStateOf<String?>(null) }
    val videoContainers =
        remember(state.activeContainers, state.completedContainers, state.failedContainers) {
            downloadVideoDetails(state.allContainers).associateBy { it.key }
        }
    val visibleContainers = state.containersFor(tab.group)
    val container =
        videoContainers[containerKey]
            ?: visibleContainers.firstOrNull { it.key == containerKey }
            ?: containerKey?.let(state::containerFor)
    val season =
        container?.children?.filterIsInstance<DownloadHierarchySubContainer>()?.firstOrNull {
            it.key == seasonKey
        }
    val entry =
        container?.allEntries()?.firstOrNull { it.key == entryKey }
            ?: container
                ?.takeIf { it.mediaKind == DownloadMediaKind.VIDEO }
                ?.children
                ?.singleOrNull()
                ?.let { (it as? DownloadHierarchyLeaf)?.entry }
    val detailTitle = entry?.name ?: season?.title ?: container?.title
    val selectableKeys =
        when {
            entry != null -> listOf(entry.key)
            season != null -> season.children.map { it.key }
            container != null -> container.allEntries().map { it.key }
            else -> DownloadSelectionRules.keysFor(state, tab.group)
        }
    val allVisibleSelected =
        selectableKeys.isNotEmpty() && state.selection.containsAll(selectableKeys)

    val closeDetail = {
        entryKey = null
        seasonKey = null
        containerKey = null
    }
    val goBack = {
        when {
            state.selectionMode -> onAction(DownloadAction.ClearSelection)
            entryKey != null -> entryKey = null
            seasonKey != null -> seasonKey = null
            else -> closeDetail()
        }
    }
    LaunchedEffect(requestId, initialTab) { onAction(DownloadAction.ClearSelection) }
    LaunchedEffect(
        state.isLoading,
        containerKey,
        container != null,
        seasonKey,
        season != null,
        entryKey,
        entry != null,
    ) {
        if (!state.isLoading) {
            when {
                containerKey != null && container == null -> closeDetail()
                seasonKey != null && season == null -> {
                    entryKey = null
                    seasonKey = null
                }
                entryKey != null && entry == null -> entryKey = null
            }
        }
    }
    BackHandler(enabled = state.selectionMode || containerKey != null, onBack = goBack)

    val requestDeleteEntry: (String, String) -> Unit = { key, title ->
        pendingDelete = PendingDelete.Entry(key, title)
    }
    val requestDeleteContainer: (String, String, Set<String>) -> Unit = { key, title, keys ->
        pendingDelete = PendingDelete.Container(key, title, keys)
    }
    val overview: @Composable () -> Unit = {
        scrollStates.SaveableStateProvider(
            "overview:${tab.name}:${state.mediaFilter.name}:$split"
        ) {
            if (state.isLoading) {
                DownloadListSkeleton(
                    compact = compact || split,
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                )
            } else {
                OverviewList(
                    deletionState = state,
                    containers = visibleContainers,
                    mediaFilter = state.mediaFilter,
                    sortMode = state.sortMode,
                    emptyTitle =
                        stringResource(
                            when (tab) {
                                DownloadTab.ACTIVE -> CoreR.string.download_empty_active
                                DownloadTab.FAILED -> CoreR.string.download_empty_failed
                                DownloadTab.COMPLETED -> CoreR.string.no_downloads
                            }
                        ),
                    emptyIconRes =
                        when (tab) {
                            DownloadTab.ACTIVE -> CoreR.drawable.ic_download
                            DownloadTab.FAILED -> CoreR.drawable.ic_alert_circle
                            DownloadTab.COMPLETED -> CoreR.drawable.ic_check
                        },
                    selectionMode = state.selectionMode,
                    selection = state.selection,
                    pendingActions = state.pendingActions,
                    pageGutter = if (split) pageGutter else horizontalPadding,
                    compact = compact || split,
                    sidebar = split,
                    focusedKey = containerKey.takeIf { split },
                    onAction = onAction,
                    onOpenDetail = { key ->
                        if (containerKey != key) {
                            entryKey = null
                            seasonKey = null
                            containerKey = key
                        }
                    },
                    onRequestDeleteEntry = requestDeleteEntry,
                    onRequestDeleteContainer = requestDeleteContainer,
                )
            }
        }
    }
    Column(modifier = Modifier.fillMaxSize().background(colors.surface)) {
        CinefinPageTopBar(
            title =
                detailTitle?.takeUnless { split } ?: stringResource(CoreR.string.title_download),
            onOpenDrawer = onOpenDrawer.takeIf { detailTitle == null || split },
            onBack = goBack.takeIf { detailTitle != null && !split },
            modifier = Modifier.padding(start = safePadding.start),
            actions = {
                if (state.selectionMode) {
                    CinefinIconButton(
                        onClick = {
                            onAction(
                                DownloadAction.SelectKeys(
                                    if (allVisibleSelected) emptyList() else selectableKeys
                                )
                            )
                        }
                    ) { tint ->
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_check),
                            contentDescription = stringResource(CoreR.string.download_select_all),
                            tint = tint,
                        )
                    }
                    CinefinIconButton(onClick = { onAction(DownloadAction.ClearSelection) }) { tint
                        ->
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_close),
                            contentDescription = stringResource(CoreR.string.cancel),
                            tint = tint,
                        )
                    }
                } else {
                    DownloadSortMenu(
                        selected = state.sortMode,
                        onSelect = { onAction(DownloadAction.SetSortMode(it)) },
                    )
                    CinefinIconButton(
                        onClick = { onAction(DownloadAction.ToggleSelectionMode) },
                        enabled = selectableKeys.isNotEmpty(),
                    ) { tint ->
                        Icon(
                            painter = painterResource(CoreR.drawable.ic_check),
                            contentDescription =
                                stringResource(CoreR.string.download_action_select),
                            tint = tint,
                        )
                    }
                    DownloadMoreMenu(
                        state = state,
                        showRetry = tab == DownloadTab.FAILED && state.failedCount > 0,
                        onRetry = { onAction(DownloadAction.RetryAllFailures) },
                        onReconcile = {
                            onAction(DownloadAction.ReconcileIndex)
                            showIndexReconcile = true
                        },
                    )
                }
            },
        )

        if (container == null || split) {
            if (
                shouldShowNotificationPermissionNudge(
                    activeCount = state.activeCount,
                    notificationsEnabled = state.notificationsEnabled,
                    dismissedThisSession = state.notificationPermissionNudgeDismissed,
                )
            ) {
                NotificationPermissionNudge(
                    onOpenSettings = onOpenNotificationSettings,
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                )
            }
            DownloadFilters(
                tab = tab,
                state = state,
                onTab = { next ->
                    if (next != tab) {
                        tab = next
                        closeDetail()
                    }
                },
                onCategory = { filter ->
                    if (filter != state.mediaFilter) {
                        onAction(DownloadAction.SetMediaFilter(filter))
                        closeDetail()
                    }
                },
                modifier = Modifier.padding(horizontal = horizontalPadding),
            )
            if (state.refreshFailure != null) {
                Text(
                    text = stringResource(CoreR.string.download_failed),
                    style = CinefinType.BodyMedium,
                    color = colors.error,
                    modifier = Modifier.padding(horizontal = horizontalPadding),
                )
            }
        }

        Row(Modifier.weight(1f).fillMaxWidth()) {
            if (split || container == null) {
                Box(if (split) Modifier.weight(0.62f).fillMaxHeight() else Modifier.fillMaxSize()) {
                    overview()
                }
            }
            if (split) {
                VerticalDivider(color = colors.outlineVariant)
            }
            if (container != null) {
                Column(Modifier.weight(1f).fillMaxHeight()) {
                    if (split) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(horizontal = pageGutter),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CinefinIconButton(onClick = goBack) { tint ->
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_arrow_left),
                                    contentDescription = stringResource(CoreR.string.nav_back),
                                    tint = tint,
                                )
                            }
                            Text(
                                text = detailTitle.orEmpty(),
                                style = CinefinType.TitleMedium,
                                color = colors.onSurface,
                            )
                        }
                    }
                    scrollStates.SaveableStateProvider(
                        (entry?.key ?: season?.key ?: container.key) + ":detail:$split"
                    ) {
                        DownloadDetailPane(
                            deletionState = state,
                            container = container,
                            season = season,
                            task = entry,
                            sortMode = state.sortMode,
                            pageGutter = if (split) pageGutter else horizontalPadding,
                            onAction = onAction,
                            onPlayMusicEntry = onPlayMusicEntry,
                            onOpenSeason = { seasonKey = it },
                            onOpenTask = { entryKey = it },
                            onRequestDeleteEntry = requestDeleteEntry,
                            onRequestDeleteContainer = requestDeleteContainer,
                        )
                    }
                }
            } else if (split) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.download_choose_task),
                        style = CinefinType.BodyMedium,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        }

        if (state.selectionMode) {
            SelectionBar(
                state = state,
                group = tab.group,
                pageGutter = horizontalPadding,
                onAction = onAction,
                onRequestDelete = { pendingDelete = PendingDelete.Selection },
            )
        }
    }

    when (val pending = pendingDelete) {
        is PendingDelete.Entry ->
            DownloadConfirmDialog(
                title = pending.title,
                message = stringResource(CoreR.string.delete_download_message),
                confirmText = stringResource(CoreR.string.download_action_delete),
                onConfirm = {
                    onAction(DownloadAction.DeleteEntry(pending.key))
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        is PendingDelete.Container ->
            DownloadConfirmDialog(
                title = pending.title,
                message = stringResource(CoreR.string.download_delete_container_message),
                confirmText = stringResource(CoreR.string.download_action_delete),
                onConfirm = {
                    onAction(DownloadAction.DeleteContainer(pending.key, pending.entryKeys))
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        PendingDelete.Selection ->
            DownloadConfirmDialog(
                title = stringResource(CoreR.string.download_delete_tasks_title),
                message =
                    stringResource(
                        CoreR.string.download_delete_tasks_message,
                        state.selection.size,
                    ),
                confirmText = stringResource(CoreR.string.download_action_delete),
                onConfirm = {
                    onAction(DownloadAction.DeleteSelected)
                    pendingDelete = null
                },
                onDismiss = { pendingDelete = null },
            )
        null -> Unit
    }

    if (showIndexReconcile) {
        DownloadIndexReconcileDialog(
            state = state.indexReconciliation,
            onDelete = { relativePaths ->
                onAction(DownloadAction.DeleteOrphanIndexFiles(relativePaths))
            },
            onRetry = { onAction(DownloadAction.ReconcileIndex) },
            onDismiss = { showIndexReconcile = false },
        )
    }
}

private val DownloadTab.group: DownloadTaskGroup
    get() =
        when (this) {
            DownloadTab.ACTIVE -> DownloadTaskGroup.ACTIVE
            DownloadTab.FAILED -> DownloadTaskGroup.FAILED
            DownloadTab.COMPLETED -> DownloadTaskGroup.COMPLETED
        }

@Composable
private fun DownloadFilters(
    tab: DownloadTab,
    state: DownloadManagerState,
    onTab: (DownloadTab) -> Unit,
    onCategory: (DownloadMediaFilter) -> Unit,
    modifier: Modifier = Modifier,
) {
    val completedCount =
        remember(state.completedContainers) {
            state.completedContainers.flatMap { it.allEntries() }.distinctBy { it.key }.size
        }
    val categories =
        listOf(
            CinefinCategoryMenuOption(
                DownloadMediaFilter.ALL.name,
                stringResource(CoreR.string.download_filter_all),
                CoreR.drawable.ic_view_list,
            ),
            CinefinCategoryMenuOption(
                DownloadMediaFilter.VIDEO.name,
                stringResource(CoreR.string.video),
                CoreR.drawable.ic_film,
            ),
            CinefinCategoryMenuOption(
                DownloadMediaFilter.MUSIC.name,
                stringResource(CoreR.string.title_music),
                CoreR.drawable.ic_music,
            ),
            CinefinCategoryMenuOption(
                DownloadMediaFilter.BOOK.name,
                stringResource(CoreR.string.download_filter_book),
                CoreR.drawable.ic_book,
            ),
        )
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
    ) {
        CinefinCategoryMenu(
            categoryLabel = stringResource(CoreR.string.title_download),
            selectedId = state.mediaFilter.name,
            options = categories,
            onSelect = { onCategory(DownloadMediaFilter.valueOf(it)) },
        )
        Row(
            modifier = Modifier.weight(1f).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
        ) {
            for ((status, label, count) in
                listOf(
                    Triple(
                        DownloadTab.ACTIVE,
                        CoreR.string.download_tasks_active,
                        state.activeCount,
                    ),
                    Triple(
                        DownloadTab.FAILED,
                        CoreR.string.download_tasks_failed,
                        state.failedCount,
                    ),
                    Triple(
                        DownloadTab.COMPLETED,
                        CoreR.string.download_tasks_completed,
                        completedCount,
                    ),
                )) {
                CinefinFilterChip(
                    text = "${stringResource(label)} $count",
                    selected = status == tab,
                    onClick = { onTab(status) },
                    compact = true,
                )
            }
        }
    }
}

@Composable
private fun DownloadMoreMenu(
    state: DownloadManagerState,
    showRetry: Boolean,
    onRetry: () -> Unit,
    onReconcile: () -> Unit,
) {
    val colors = LocalCinefinColors.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        CinefinIconButton(onClick = { expanded = true }) { tint ->
            Icon(
                painter = painterResource(CoreR.drawable.ic_more_vert),
                contentDescription = stringResource(CoreR.string.title_more),
                tint = tint,
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CinefinShapes.Card,
            containerColor = colors.surfaceContainerHighest,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(CoreR.string.download_index_reconcile)) },
                onClick = {
                    expanded = false
                    onReconcile()
                },
            )
            if (showRetry) {
                DropdownMenuItem(
                    text = { Text(stringResource(CoreR.string.download_retry_all_failed)) },
                    onClick = {
                        expanded = false
                        onRetry()
                    },
                )
            }
            StorageSummary(
                storage = state.storage,
                bookStorageBytes = state.bookStorageBytes,
                modifier = Modifier.width(240.dp).padding(CinefinSpacing.Space3),
            )
        }
    }
}

@Composable
private fun DownloadDetailPane(
    deletionState: DownloadManagerState,
    container: DownloadHierarchyContainer,
    season: DownloadHierarchySubContainer?,
    task: DownloadHierarchyEntry?,
    sortMode: DownloadSortMode,
    pageGutter: Dp,
    onAction: (DownloadAction) -> Unit,
    onPlayMusicEntry: (String) -> Unit,
    onOpenSeason: (String) -> Unit,
    onOpenTask: (String) -> Unit,
    onRequestDeleteEntry: (key: String, title: String) -> Unit,
    onRequestDeleteContainer: (key: String, title: String, entryKeys: Set<String>) -> Unit,
) {
    val header =
        remember(container, season) {
            if (season == null) container
            else
                container.copy(
                    key = season.key,
                    title = season.title,
                    detail = season.detail,
                    status = season.status,
                    completedCount = season.completedCount,
                    totalCount = season.totalCount,
                    sizeBytes = season.sizeBytes,
                    imageUri = season.imageUri,
                    children = season.children,
                    downloadedBytes = season.downloadedBytes,
                    totalBytes = season.totalBytes,
                    speedBytesPerSecond = season.speedBytesPerSecond,
                    etaSeconds = season.etaSeconds,
                    overview = season.overview,
                )
        }
    val rows =
        remember(container, season, task, sortMode) {
            when {
                task != null -> listOf(DownloadDetailRow.Item(task.key, task))
                season != null ->
                    DownloadSortRules.sortLeaves(season.children, sortMode).map {
                        DownloadDetailRow.Item(it.key, it.entry)
                    }
                else -> downloadProgramRows(container, sortMode)
            }
        }
    val summary = deletionState.deletionSummary?.takeIf { it.containerKey == header.key }
    LazyColumn(
        state = rememberLazyListState(),
        modifier = Modifier.fillMaxSize().padding(horizontal = pageGutter),
        contentPadding = PaddingValues(top = CinefinSpacing.Space3, bottom = CinefinSpacing.Space8),
        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
    ) {
        if (task == null) {
            item(key = "detail-header") {
                DownloadDrilldownHeader(
                    container = header,
                    deletionProjection = deletionState.deletionProjection(header),
                    deletionSummary = summary,
                    onPauseAll = { onAction(DownloadAction.PauseContainer(container.key, it)) },
                    onResumeAll = { onAction(DownloadAction.ResumeContainer(container.key, it)) },
                    onRequestDelete = {
                        onRequestDeleteContainer(
                            container.key,
                            header.title,
                            header.allEntries().mapTo(mutableSetOf()) { it.key },
                        )
                    },
                )
            }
        }
        items(items = rows, key = { row -> row.key }) { row ->
            when (row) {
                is DownloadDetailRow.Season -> {
                    val seasonDeletion = deletionState.deletionProjection(row.season)
                    val seasonKeys = row.season.children.map { it.key }
                    val toggleSelection = {
                        onAction(
                            DownloadAction.SelectKeys(
                                toggleDownloadKeys(deletionState.selection, seasonKeys)
                            )
                        )
                    }
                    DownloadSeasonCard(
                        season = row.season,
                        deletionProjection = seasonDeletion,
                        deletionSummary = summary?.takeIf { seasonDeletion.failedCount > 0 },
                        selectionMode = deletionState.selectionMode,
                        selected = row.season.children.any { it.key in deletionState.selection },
                        onLongPress = toggleSelection,
                        onClick = {
                            if (deletionState.selectionMode) toggleSelection()
                            else onOpenSeason(row.season.key)
                        },
                    )
                }
                is DownloadDetailRow.Item -> {
                    val entry = row.entry
                    val entryDeletion = deletionState.deletionProjection(listOf(entry))
                    val traceRow =
                        remember(entry.key) { DownloadDeleteTraceRuntime.rowTrace(entry.key) }
                    if (traceRow != null) {
                        DisposableEffect(traceRow) {
                            traceRow.safeAttached()
                            onDispose { traceRow.safeDisposed() }
                        }
                    }
                    val drillDown = task == null && entry.mediaKind == DownloadMediaKind.VIDEO
                    DownloadLeafCard(
                        entry = entry,
                        deletionProjection = entryDeletion,
                        selectionMode = deletionState.selectionMode,
                        selected = entry.key in deletionState.selection,
                        onToggleSelection = { onAction(DownloadAction.ToggleEntry(entry.key)) },
                        onOpen = {
                            if (drillDown) onOpenTask(entry.key)
                            else onAction(DownloadAction.OpenEntry(entry.key))
                        },
                        openTask = drillDown,
                        showTaskStatus = task != null,
                        onPlay = { onPlayMusicEntry(entry.key) },
                        onAction = onAction,
                        onRequestDelete = onRequestDeleteEntry,
                        pendingAction = deletionState.pendingActions[entry.key],
                    )
                    if (
                        task != null &&
                            entry.status == DownloadTaskStatus.COMPLETED &&
                            !deletionState.selectionMode
                    ) {
                        Spacer(Modifier.height(CinefinSpacing.Space3))
                        CinefinButton(
                            text = stringResource(R.string.download_open_task_media),
                            onClick = { onAction(DownloadAction.OpenEntry(entry.key)) },
                            variant = CinefinButtonVariant.Outlined,
                        )
                    }
                }
            }
        }
    }
}

/** 详情保留同节目的不同任务状态；顶层状态筛选仍独立决定显示哪些节目。 */
internal fun downloadVideoDetails(
    containers: List<DownloadHierarchyContainer>
): List<DownloadHierarchyContainer> =
    DownloadHierarchyBuilder.build(
        containers
            .asSequence()
            .filter { it.mediaKind == DownloadMediaKind.VIDEO }
            .flatMap { it.allEntries().asSequence() }
            .distinctBy { it.key }
            .toList()
    )

private fun toggleDownloadKeys(selection: List<String>, targets: List<String>): List<String> =
    if (targets.all { it in selection }) selection - targets.toSet()
    else (selection + targets).distinct()

/** 只有“其他”归组的节目直接列集。混合节目保留单独的“其他”入口。 */
internal fun downloadProgramRows(
    container: DownloadHierarchyContainer,
    sortMode: DownloadSortMode,
): List<DownloadDetailRow> {
    val seasons = container.children.filterIsInstance<DownloadHierarchySubContainer>()
    val unassigned = seasons.singleOrNull()?.takeIf { it.otherGroup }
    if (unassigned == null) return detailRows(container, emptySet(), sortMode)
    return DownloadSortRules.sortLeaves(unassigned.children, sortMode).map {
        DownloadDetailRow.Item(it.key, it.entry)
    }
}

/** 顶层列表：只显示 Show 卡 / 专辑卡 / 电影条目 / 书籍条目（平板折叠顶层项两两并排）。 */
@Composable
private fun OverviewList(
    deletionState: DownloadManagerState,
    containers: List<DownloadHierarchyContainer>,
    mediaFilter: DownloadMediaFilter,
    sortMode: DownloadSortMode,
    emptyTitle: String,
    emptyIconRes: Int,
    selectionMode: Boolean,
    selection: List<String>,
    pendingActions: Map<String, DownloadPendingAction>,
    pageGutter: Dp,
    compact: Boolean,
    sidebar: Boolean,
    focusedKey: String?,
    onAction: (DownloadAction) -> Unit,
    onOpenDetail: (String) -> Unit,
    onRequestDeleteEntry: (key: String, title: String) -> Unit,
    onRequestDeleteContainer: (key: String, title: String, entryKeys: Set<String>) -> Unit,
) {
    if (containers.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxSize().padding(horizontal = pageGutter),
            contentAlignment = Alignment.Center,
        ) {
            CinefinEmptyState(
                title = emptyTitle,
                icon = { tint ->
                    Icon(
                        painter = painterResource(emptyIconRes),
                        contentDescription = null,
                        tint = tint,
                        modifier = Modifier.size(44.dp),
                    )
                },
            )
        }
        return
    }
    val rows =
        remember(containers, sortMode) {
            // W59：顶层排序 进行中 → 失败 → 已完成（同组按最近更新时间，再按标题）；W7-T4 支持用户排序。
            DownloadDrilldownRules.sortForDisplay(containers, sortMode).map { container ->
                DownloadHierarchyRow.ContainerRow(
                    key = container.key,
                    container = container,
                    depth = 0,
                    collapsed = true,
                )
            }
        }

    // W7-T4（需求 44）：书籍筛选下按类型分区（电子书 / 有声书 / 漫画），分区头可折叠。
    if (mediaFilter == DownloadMediaFilter.BOOK) {
        BookSectionList(
            deletionState = deletionState,
            groups =
                remember(containers, sortMode) {
                    DownloadBookSectionRules.group(
                        containers = DownloadDrilldownRules.sortForDisplay(containers, sortMode),
                        sortMode = sortMode,
                    )
                },
            selectionMode = selectionMode,
            selection = selection,
            pendingActions = pendingActions,
            pageGutter = pageGutter,
            onAction = onAction,
            onOpenDetail = onOpenDetail,
            onRequestDeleteEntry = onRequestDeleteEntry,
            onRequestDeleteContainer = onRequestDeleteContainer,
        )
        return
    }
    val contentPadding = PaddingValues(top = CinefinSpacing.Space3, bottom = CinefinSpacing.Space8)
    val listModifier = Modifier.fillMaxSize().padding(horizontal = pageGutter)
    val listState = rememberLazyListState()

    if (compact) {
        LazyColumn(
            state = listState,
            modifier = listModifier,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
        ) {
            items(items = rows, key = { row -> row.key }) { row ->
                OverviewItem(
                    deletionState = deletionState,
                    container = row.container,
                    compact = true,
                    sidebar = sidebar,
                    focused = row.key == focusedKey,
                    selectionMode = selectionMode,
                    selection = selection,
                    pendingActions = pendingActions,
                    onAction = onAction,
                    onOpenDetail = onOpenDetail,
                    onRequestDeleteEntry = onRequestDeleteEntry,
                    onRequestDeleteContainer = onRequestDeleteContainer,
                )
            }
        }
        return
    }

    // 平板（W52 口径保留）：折叠顶层项两两并排；专辑与海报同高取整行高度。
    val blocks = remember(rows) { DownloadGridGrouping.group(rows) }
    LazyColumn(
        state = listState,
        modifier = listModifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
    ) {
        items(items = blocks, key = { block -> block.key }) { block ->
            when (block) {
                is DownloadGridBlock.Pair ->
                    Row(
                        modifier =
                            Modifier.fillMaxWidth()
                                .height(DownloadListMetrics.PosterHeightExpanded),
                        horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space5),
                    ) {
                        OverviewItem(
                            deletionState = deletionState,
                            container = block.first.container,
                            compact = false,
                            selectionMode = selectionMode,
                            selection = selection,
                            pendingActions = pendingActions,
                            onAction = onAction,
                            onOpenDetail = onOpenDetail,
                            onRequestDeleteEntry = onRequestDeleteEntry,
                            onRequestDeleteContainer = onRequestDeleteContainer,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                        OverviewItem(
                            deletionState = deletionState,
                            container = block.second.container,
                            compact = false,
                            selectionMode = selectionMode,
                            selection = selection,
                            pendingActions = pendingActions,
                            onAction = onAction,
                            onOpenDetail = onOpenDetail,
                            onRequestDeleteEntry = onRequestDeleteEntry,
                            onRequestDeleteContainer = onRequestDeleteContainer,
                            modifier = Modifier.weight(1f).fillMaxHeight(),
                        )
                    }
                is DownloadGridBlock.Single ->
                    (block.row as? DownloadHierarchyRow.ContainerRow)?.let { containerRow ->
                        OverviewItem(
                            deletionState = deletionState,
                            container = containerRow.container,
                            compact = false,
                            selectionMode = selectionMode,
                            selection = selection,
                            pendingActions = pendingActions,
                            onAction = onAction,
                            onOpenDetail = onOpenDetail,
                            onRequestDeleteEntry = onRequestDeleteEntry,
                            onRequestDeleteContainer = onRequestDeleteContainer,
                        )
                    }
            }
        }
    }
}

/** W7-T4（需求 44）：书籍区按类型分区渲染；分区折叠状态只在本次页面会话内记忆（不跨媒体类型串）。 */
@Composable
private fun BookSectionList(
    deletionState: DownloadManagerState,
    groups: List<DownloadBookSectionGroup>,
    selectionMode: Boolean,
    selection: List<String>,
    pendingActions: Map<String, DownloadPendingAction>,
    pageGutter: Dp,
    onAction: (DownloadAction) -> Unit,
    onOpenDetail: (String) -> Unit,
    onRequestDeleteEntry: (key: String, title: String) -> Unit,
    onRequestDeleteContainer: (key: String, title: String, entryKeys: Set<String>) -> Unit,
) {
    var collapsedSections by remember { mutableStateOf(emptySet<DownloadBookSection>()) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().padding(horizontal = pageGutter),
        contentPadding = PaddingValues(top = CinefinSpacing.Space3, bottom = CinefinSpacing.Space8),
        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
    ) {
        groups.forEach { group ->
            item(key = "book-section:${group.section.name}") {
                DownloadBookSectionHeader(
                    section = group.section,
                    count = group.containers.size,
                    collapsed = group.section in collapsedSections,
                    onToggle = {
                        collapsedSections =
                            if (group.section in collapsedSections) {
                                collapsedSections - group.section
                            } else {
                                collapsedSections + group.section
                            }
                    },
                )
            }
            if (group.section !in collapsedSections) {
                items(items = group.containers, key = { container -> container.key }) { container ->
                    OverviewItem(
                        deletionState = deletionState,
                        container = container,
                        compact = true,
                        selectionMode = selectionMode,
                        selection = selection,
                        pendingActions = pendingActions,
                        onAction = onAction,
                        onOpenDetail = onOpenDetail,
                        onRequestDeleteEntry = onRequestDeleteEntry,
                        onRequestDeleteContainer = onRequestDeleteContainer,
                    )
                }
            }
        }
    }
}

@Composable
private fun OverviewItem(
    deletionState: DownloadManagerState,
    container: DownloadHierarchyContainer,
    compact: Boolean,
    selectionMode: Boolean,
    selection: List<String>,
    pendingActions: Map<String, DownloadPendingAction>,
    onAction: (DownloadAction) -> Unit,
    onOpenDetail: (String) -> Unit,
    onRequestDeleteEntry: (key: String, title: String) -> Unit,
    onRequestDeleteContainer: (key: String, title: String, entryKeys: Set<String>) -> Unit,
    modifier: Modifier = Modifier,
    focused: Boolean = false,
    sidebar: Boolean = false,
) {
    val drillable = DownloadDrilldownRules.isDrilldown(container)
    val entries = container.allEntries()
    val containerDeletion = deletionState.deletionProjection(container)
    val containerSummary =
        deletionState.deletionSummary?.takeIf { summary -> summary.containerKey == container.key }
    val keys = entries.map { it.key }
    val selected = keys.any { it in selection }
    val toggleSelection = {
        onAction(DownloadAction.SelectKeys(toggleDownloadKeys(selection, keys)))
    }
    val onClick = {
        when {
            selectionMode -> toggleSelection()
            drillable || container.mediaKind == DownloadMediaKind.VIDEO ->
                onOpenDetail(container.key)
            else -> {
                val first = entries.firstOrNull()
                if (first != null) onAction(DownloadAction.OpenEntry(first.key))
            }
        }
    }
    if (sidebar && container.mediaKind == DownloadMediaKind.VIDEO) {
        DownloadSidebarVideoRow(
            container = container,
            selectionMode = selectionMode,
            selected = selected,
            focused = focused,
            deletionProjection = containerDeletion,
            onClick = onClick,
            onLongPress = toggleSelection,
        )
        return
    }
    if (drillable) {
        DownloadTopLevelCard(
            container = container,
            deletionProjection = containerDeletion,
            deletionSummary = containerSummary,
            compact = compact,
            selectionMode = selectionMode,
            selected = selected || focused,
            modifier = modifier,
            onClick = onClick,
            onLongPress = toggleSelection,
            onAction = onAction,
            onRequestDelete = {
                onRequestDeleteContainer(
                    container.key,
                    container.title,
                    entries.mapTo(mutableSetOf()) { it.key },
                )
            },
            pendingAction = entries.firstNotNullOfOrNull { entry -> pendingActions[entry.key] },
        )
    } else {
        DownloadTopLevelRow(
            container = container,
            deletionProjection = containerDeletion,
            deletionSummary = containerSummary,
            selectionMode = selectionMode,
            selected = selected || focused,
            modifier = modifier,
            onClick = onClick,
            onLongPress = toggleSelection,
            onAction = onAction,
            onRequestDelete = onRequestDeleteEntry,
            pendingAction = entries.firstOrNull()?.key?.let(pendingActions::get),
        )
    }
}

/**
 * W7-T5（需求 09）：通知权限引导长条。
 *
 * 复用 Lumen 面板语言（[CinefinCard] + 描边次级按钮），不引入新配色 / 图标；非阻断，只解释与跳转。
 */
@Composable
private fun NotificationPermissionNudge(
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    CinefinCard(
        modifier = modifier.fillMaxWidth(),
        shape = CinefinShapes.Card,
        contentPadding =
            PaddingValues(
                horizontal = CinefinSpacing.Space4,
                vertical = CinefinSpacing.Space3,
            ),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(CoreR.string.download_notification_permission_nudge),
                style = CinefinType.BodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.size(CinefinSpacing.Space3))
            CinefinButton(
                text = stringResource(CoreR.string.download_notification_permission_nudge_action),
                onClick = onOpenSettings,
                variant = CinefinButtonVariant.Outlined,
                size = CinefinButtonSize.Small,
            )
        }
    }
}

@Composable
private fun StorageSummary(
    storage: DownloadStorageUsage,
    bookStorageBytes: Long,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_database),
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.size(CinefinSpacing.Space2))
        Text(
            text =
                stringResource(
                    CoreR.string.download_storage_usage,
                    DownloadFormatRules.formatBytes(storage.usedBytes + bookStorageBytes),
                    DownloadFormatRules.formatBytes(storage.availableBytes),
                ),
            style = CinefinType.BodyMedium,
            color = colors.onSurfaceVariant,
        )
        if (bookStorageBytes > 0L) {
            Spacer(Modifier.size(CinefinSpacing.Space2))
            Text(
                text =
                    stringResource(
                        CoreR.string.download_storage_books_suffix,
                        DownloadFormatRules.formatBytes(bookStorageBytes),
                    ),
                style = CinefinType.BodySmall,
                color = colors.onSurfaceFaint,
            )
        }
    }
}

@Composable
private fun SelectionBar(
    state: DownloadManagerState,
    group: DownloadTaskGroup,
    pageGutter: Dp,
    onAction: (DownloadAction) -> Unit,
    onRequestDelete: () -> Unit,
) {
    val colors = LocalCinefinColors.current
    val actions = downloadSelectionActionSpecs(state, group)
    val selectedDeletion = state.deletionProjection(state.selectedEntries)
    val selectedDeletionText = deletionStatusText(selectedDeletion, state.deletionSummary)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .background(colors.surfaceContainer)
                .navigationBarsPadding()
                .padding(horizontal = pageGutter, vertical = CinefinSpacing.Space2),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text =
                when {
                    state.actionFailure == DownloadActionFailure.DELETE &&
                        state.deletionFailureReason == DownloadDeletionFailureReason.SUPERSEDED ->
                        stringResource(CoreR.string.download_delete_generation_superseded)
                    state.actionFailure == DownloadActionFailure.DELETE &&
                        selectedDeletionText != null -> selectedDeletionText
                    selectedDeletion.deleting -> stringResource(CoreR.string.download_deleting)
                    state.actionFailure != null -> stringResource(CoreR.string.download_failed)
                    else ->
                        stringResource(CoreR.string.download_selected_count, state.selection.size)
                },
            style = CinefinType.BodyMedium,
            color = if (state.actionFailure != null) colors.error else colors.onSurface,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space1)) {
            actions.forEach { action ->
                SelectionActionIcon(
                    pending = action.pending,
                    enabled = action.enabled,
                    description = stringResource(action.label.resourceId),
                    iconRes = action.iconRes,
                    onClick = {
                        val downloadAction = action.toDownloadAction()
                        if (downloadAction == null) onRequestDelete() else onAction(downloadAction)
                    },
                )
            }
        }
    }
}

private fun DownloadSelectionActionSpec.toDownloadAction(): DownloadAction? =
    when (actionId) {
        DownloadSelectionActionId.PLAY_SELECTED -> DownloadAction.PlaySelected
        DownloadSelectionActionId.PAUSE_SELECTED -> DownloadAction.PauseSelected
        DownloadSelectionActionId.RESUME_SELECTED -> DownloadAction.ResumeSelected
        DownloadSelectionActionId.RETRY_SELECTED -> DownloadAction.RetrySelected
        DownloadSelectionActionId.DELETE_SELECTED -> null
    }

@Composable
private fun SelectionActionIcon(
    pending: Boolean,
    enabled: Boolean,
    description: String,
    iconRes: Int,
    onClick: () -> Unit,
) {
    CinefinIconButton(enabled = enabled, onClick = onClick) { tint ->
        if (pending) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = tint,
            )
        } else {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = description,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

@PreviewScreenSizes
@Composable
private fun DownloadsScreenLayoutPreview() {
    CinefinTheme {
        DownloadsScreenLayout(
            onOpenDrawer = {},
            state = DownloadManagerState(isLoading = false),
            initialTab = DownloadTab.ACTIVE,
            requestId = 0L,
            onAction = {},
            onPlayMusicEntry = {},
            onOpenNotificationSettings = {},
        )
    }
}
