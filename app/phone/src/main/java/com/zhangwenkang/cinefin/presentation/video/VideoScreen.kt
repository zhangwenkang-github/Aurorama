package com.zhangwenkang.cinefin.presentation.video

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.LoadType
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.window.core.layout.WindowSizeClass
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinEmptyState
import com.zhangwenkang.cinefin.core.presentation.components.CinefinPageTopBar
import com.zhangwenkang.cinefin.core.presentation.components.CinefinSleepTimerOptions
import com.zhangwenkang.cinefin.core.presentation.components.CinefinSnackbarHost
import com.zhangwenkang.cinefin.core.presentation.components.DownloadSnackbarDuration
import com.zhangwenkang.cinefin.core.presentation.components.rememberMultiSelectState
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckDialog
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckEnvironment
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckRules
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyCollections
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadRules
import com.zhangwenkang.cinefin.film.presentation.detail.MediaBatchPrecheck
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.player.local.domain.SleepTimerController
import com.zhangwenkang.cinefin.presentation.components.BaseDialog
import com.zhangwenkang.cinefin.presentation.components.ErrorDialog
import com.zhangwenkang.cinefin.presentation.components.LibraryGridSkeleton
import com.zhangwenkang.cinefin.presentation.components.LumenSkeletonOverlay
import com.zhangwenkang.cinefin.presentation.components.MediaLibrarySkeleton
import com.zhangwenkang.cinefin.presentation.components.SearchTopBarAction
import com.zhangwenkang.cinefin.presentation.components.TopBarAction
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusViewModel
import com.zhangwenkang.cinefin.presentation.film.components.Direction
import com.zhangwenkang.cinefin.presentation.film.components.DownloadBadgeInfo
import com.zhangwenkang.cinefin.presentation.film.components.EpisodeDownloadSelectionDialog
import com.zhangwenkang.cinefin.presentation.film.components.ErrorCard
import com.zhangwenkang.cinefin.presentation.film.components.FavoriteChangeEffect
import com.zhangwenkang.cinefin.presentation.film.components.ItemCard
import com.zhangwenkang.cinefin.presentation.film.components.ItemOverflowActionsHost
import com.zhangwenkang.cinefin.presentation.film.components.LibraryEntryCard
import com.zhangwenkang.cinefin.presentation.film.components.videoItemPlaceholderIconRes
import com.zhangwenkang.cinefin.presentation.navigation.libraryTypeLabelRes
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchAction
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchActionBar
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchDeleteDialog
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchEvent
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchMode
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchTopBarActions
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchViewModel
import com.zhangwenkang.cinefin.presentation.selection.batchDownloadTargets
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchActionEnabled
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchCaps
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchEventMessage
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchNeedsEpisodeSelection
import com.zhangwenkang.cinefin.presentation.selection.resolveMediaBatchSelection
import com.zhangwenkang.cinefin.presentation.selection.startVideoQueuePlayback
import com.zhangwenkang.cinefin.presentation.utils.BrowseReturnFrame
import com.zhangwenkang.cinefin.presentation.utils.GridCellsAdaptiveWithMinColumns
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.presentation.utils.ObserveVideoGridScroll
import com.zhangwenkang.cinefin.presentation.utils.browseReturnGridItems
import com.zhangwenkang.cinefin.presentation.utils.navScrollKey
import com.zhangwenkang.cinefin.presentation.utils.navScrollMemory
import com.zhangwenkang.cinefin.presentation.utils.recordPosition
import com.zhangwenkang.cinefin.presentation.utils.rememberGridGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberLazyGridScrollMemoryState
import com.zhangwenkang.cinefin.presentation.utils.rememberPageGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberSafePadding
import com.zhangwenkang.cinefin.presentation.utils.rememberVideoGridScrollTrace
import com.zhangwenkang.cinefin.presentation.utils.resolveBrowseReturnFrame
import com.zhangwenkang.cinefin.repository.UserDataEvents
import com.zhangwenkang.cinefin.settings.domain.models.VideoDisplayMode
import java.util.UUID
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 视频模式页（W53，用户 2026-10-03 确认）：与首页 / 音乐 / 书架同级的顶层入口。
 *
 * 页面数据 = 服务器上 `movies` + `tvshows` 类型的全部库，两种显示方式（「客户端设置 → 媒体库 → 视频显示方式」可切换）：
 * 1. **库卡列表（默认）**：按库分组展示 16:9 `LibraryEntryCard`（封面 / 库名 / 项目数），点进库内容页；
 * 2. **聚合列表**：全部视频库的条目（电影 + 剧集）合并成一个懒加载网格，复用 `ItemCard`。
 *
 * 顶栏复用 `CinefinPageTopBar`：手机 = app 图标入口（开抽屉），平板 = 无抽屉键（W46 形态规则）。
 */
@Composable
fun VideoScreen(
    /** 抽屉入口；null = 当前形态没有抽屉（平板 | 非顶层）。 */
    onOpenDrawer: (() -> Unit)?,
    onItemClick: (FindroidItem) -> Unit,
    /** 临时库视图（W53 追加）：非空 = 侧栏点进来的视频库 id，直显该库条目网格。 */
    temporaryLibraryId: String? = null,
    /** 系统返回键回默认视频页。 */
    onExitTemporaryLibrary: (() -> Unit)? = null,
    /** W60b：下载反馈 Snackbar「查看」→ 下载页。 */
    onOpenDownloads: () -> Unit = {},
    /** W75 #13：顶栏搜索入口（复用媒体库页现有搜索流程，导航由调用方负责）。 */
    onSearchClick: () -> Unit = {},
    viewModel: VideoViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val retainedItems by viewModel.retainedItems.collectAsStateWithLifecycle()
    val retainedItemsForCurrentScope = viewModel.retainedItemsForCurrentScope(retainedItems)
    LaunchedEffect(retainedItems, retainedItemsForCurrentScope) {
        if (retainedItems.isNotEmpty() && retainedItemsForCurrentScope.isEmpty()) {
            viewModel.clearRetainedItems()
        }
    }
    val sleepTimerState by viewModel.sleepTimerState.collectAsStateWithLifecycle()

    val playbackVersion by UserDataEvents.playbackVersion.collectAsStateWithLifecycle()
    LifecycleResumeEffect(temporaryLibraryId, playbackVersion) {
        viewModel.load(temporaryLibraryId)
        onPauseOrDispose {}
    }

    // 临时库视图：返回键先退出临时库（回默认视频页），再按一次才离开（用户 2026-10-03 口径）。
    BackHandler(
        enabled = state.temporaryLibrary != null && onExitTemporaryLibrary != null,
        onBack = { onExitTemporaryLibrary?.invoke() },
    )

    VideoScreenLayout(
        onOpenDrawer = onOpenDrawer,
        state = state,
        onItemClick = onItemClick,
        retainedItems = retainedItemsForCurrentScope,
        onRememberVisibleItems = viewModel::rememberVisibleItems,
        onClearRetainedItems = viewModel::clearRetainedItems,
        onOpenDownloads = onOpenDownloads,
        onRefresh = viewModel::refresh,
        onRetry = { viewModel.load(temporaryLibraryId, force = true) },
        onFamilyPageChange = viewModel::openFamilyPage,
        sleepTimerState = sleepTimerState,
        onSelectSleepMinutes = viewModel::selectSleepTimer,
        onSearchClick = onSearchClick,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoScreenLayout(
    onOpenDrawer: (() -> Unit)?,
    state: VideoState,
    onItemClick: (FindroidItem) -> Unit,
    retainedItems: List<FindroidItem> = emptyList(),
    onRememberVisibleItems: (List<FindroidItem>) -> Unit = {},
    onClearRetainedItems: () -> Unit = {},
    onOpenDownloads: () -> Unit = {},
    onRefresh: () -> Unit = {},
    onRetry: () -> Unit,
    onFamilyPageChange: (Int) -> Unit = {},
    sleepTimerState: SleepTimerController.State = SleepTimerController.State(),
    onSelectSleepMinutes: (Int?) -> Unit = {},
    onSearchClick: () -> Unit = {},
) {
    val safePadding = rememberSafePadding(handleStartInsets = false)
    val pageGutter = rememberPageGutter()
    val gridGutter = rememberGridGutter()
    val paddingStart = safePadding.start + pageGutter
    val paddingEnd = safePadding.end + pageGutter
    val paddingBottom = pageGutter + if (state.familyPage == null) safePadding.bottom else 0.dp
    val contentPadding =
        PaddingValues(
            start = paddingStart,
            top = CinefinSpacing.Space4,
            end = paddingEnd,
            bottom = paddingBottom + CinefinSpacing.Space8,
        )

    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val expanded =
        windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
    // 库卡列宽沿用媒体库总览的四档（D19）：手机 300 / 平板 320 · 380 / 桌面 420dp。
    val cardMinColumnSize =
        when {
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_LARGE_LOWER_BOUND) ->
                420.dp
            expanded -> 380.dp
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
                320.dp
            else -> 300.dp
        }

    var showErrorDialog by rememberSaveable { mutableStateOf(false) }
    var showSleepTimer by rememberSaveable { mutableStateOf(false) }
    val temporaryLibrary = state.temporaryLibrary

    // ---- W58b：聚合网格长按多选 + 批量操作（播放 = 加入播放队列；删除仅本地） ----
    val pagingItems = state.aggregateItems.collectAsLazyPagingItems()
    // W60b：详情页 / 其它入口的收藏变更后刷新聚合网格，卡片收藏角标即时一致。
    val refreshGrid = {
        if (temporaryLibrary?.type == CollectionType.HomeVideos) onRefresh()
        else pagingItems.refresh()
    }
    FavoriteChangeEffect { refreshGrid() }
    val batchViewModel: MediaBatchViewModel = hiltViewModel()
    val downloadStatusViewModel: DownloadStatusViewModel = hiltViewModel()
    val downloadState by batchViewModel.downloadState.collectAsStateWithLifecycle()
    val downloadPreparation by batchViewModel.downloadPreparation.collectAsStateWithLifecycle()
    val downloadBadges by downloadStatusViewModel.badges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val viewLabel = stringResource(CoreR.string.snackbar_view)
    var batchSelection by rememberMultiSelectState()
    var showBatchDeleteDialog by rememberSaveable { mutableStateOf(false) }
    /** W7-T1b：批量「下载」的前置检查快照（null = 不显示提示层）。 */
    var precheck by remember { mutableStateOf<MediaBatchPrecheck?>(null) }
    // 只有聚合网格（含侧栏临时库视图）参与多选；库卡列表不参与。
    val aggregateVisible =
        temporaryLibrary != null ||
            (state.displayMode == VideoDisplayMode.Aggregated && state.libraries.isNotEmpty())
    val selectionMode = aggregateVisible && batchSelection.selectionMode
    val gridState = key(state.familyPage?.number) { rememberLazyGridState() }
    val browseFrame =
        rememberVideoGridBrowseFrame(
            pagingItems,
            retainedItems,
            gridState,
            temporaryLibrary?.id.takeUnless { state.familyPage != null },
            isWaitingForCatalog = state.isLoading,
            hasCatalogError = state.error != null,
        )
    val loadedItems = browseFrame.items
    val loadedIds = loadedItems.map { it.id.toString() }
    val selectionResolution =
        resolveMediaBatchSelection(
            currentItems = loadedItems,
            selectedIds = batchSelection.selectedIds,
        )
    val selectedItems = selectionResolution.items
    val selectedCaps =
        remember(selectedItems, downloadState) {
            selectedItems.map { item ->
                mediaBatchCaps(
                    item = item,
                    downloadedItemIds =
                        downloadState.downloadedItemIds + downloadState.localBookItemIds,
                    activeItemIds = downloadState.activeItemIds,
                )
            }
        }

    LaunchedEffect(loadedIds) { batchSelection = batchSelection.retain(loadedIds.toSet()) }
    LaunchedEffect(aggregateVisible) {
        if (!aggregateVisible) batchSelection = batchSelection.clear()
    }
    LaunchedEffect(batchViewModel) {
        batchViewModel.refreshDownloadState()
        batchViewModel.events.collect { event ->
            mediaBatchEventMessage(context, event)?.let { message ->
                val result =
                    snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel =
                            if (
                                event is MediaBatchEvent.DownloadQueued ||
                                    (event is MediaBatchEvent.DownloadSelectionFinished &&
                                        event.acceptedIds.isNotEmpty())
                            ) {
                                viewLabel
                            } else {
                                null
                            },
                        duration = DownloadSnackbarDuration,
                    )
                if (result == SnackbarResult.ActionPerformed) onOpenDownloads()
            }
            when (event) {
                is MediaBatchEvent.PlayQueue -> context.startVideoQueuePlayback(event.entries)
                is MediaBatchEvent.Updated ->
                    if (event.changed > 0 || event.queued > 0) refreshGrid()
                else -> Unit
            }
            if (event is MediaBatchEvent.PlayQueue || event is MediaBatchEvent.Deleted) {
                batchSelection = batchSelection.clear()
            }
        }
    }

    BackHandler(enabled = selectionMode) { batchSelection = batchSelection.clear() }

    // 2.0.3-F6：视频 tab（聚合库 / 侧栏临时库）的海报也要有 ⋮（编辑元数据 / 删除）。
    // 删除或改名后刷新当前可见的条目范围。
    ItemOverflowActionsHost(
        offlineMode = LocalOfflineMode.current,
        snackbarHostState = snackbarHostState,
        onItemDeleted = { refreshGrid() },
        onMetadataSaved = { refreshGrid() },
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            CinefinPageTopBar(
                // 临时库视图：真实库名 + 类型 + 项目数（库卡总览不出现）。
                title =
                    if (selectionMode) {
                        stringResource(
                            CoreR.string.download_selected_count,
                            batchSelection.selectedCount,
                        )
                    } else {
                        temporaryLibrary?.name ?: stringResource(CoreR.string.title_video)
                    },
                subtitle =
                    if (selectionMode) {
                        null
                    } else if (temporaryLibrary != null) {
                        val library = temporaryLibrary
                        listOfNotNull(
                                stringResource(libraryTypeLabelRes(library.type)),
                                library.itemCount?.let {
                                    stringResource(FilmR.string.library_item_count, it)
                                },
                            )
                            .joinToString(" · ")
                    } else if (state.allLibraries.isNotEmpty()) {
                        stringResource(FilmR.string.library_count, state.allLibraries.size)
                    } else {
                        null
                    },
                onOpenDrawer = if (selectionMode) null else onOpenDrawer,
                modifier = Modifier.padding(start = safePadding.start),
                actions = {
                    if (selectionMode) {
                        MediaBatchTopBarActions(
                            selectedCount = batchSelection.selectedCount,
                            visibleCount = loadedIds.size,
                            onSelectAll = { batchSelection = batchSelection.selectAll(loadedIds) },
                            onSelectNone = {
                                batchSelection = batchSelection.selectNone(loadedIds)
                            },
                            onExit = { batchSelection = batchSelection.clear() },
                        )
                        return@CinefinPageTopBar
                    }
                    // 睡眠定时（W55 正式落地）：与音乐 / 播放器共享同一状态源；激活时点亮。
                    TopBarAction(
                        icon = FilmR.drawable.ic_video_sleep,
                        contentDescription = stringResource(FilmR.string.video_sleep_timer),
                        tint =
                            if (sleepTimerState.active) LocalCinefinColors.current.aurora1
                            else null,
                        onClick = { showSleepTimer = true },
                    )
                    // W75 #13：全页搜索入口——与媒体库页顶栏同款图标，点击进入现有搜索流程。
                    SearchTopBarAction(onClick = onSearchClick)
                },
            )
            Spacer(Modifier.height(CinefinSpacing.Space2))

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = onRefresh,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                if (
                    temporaryLibrary != null ||
                        (state.displayMode == VideoDisplayMode.Aggregated &&
                            state.libraries.isNotEmpty())
                ) {
                    key(state.familyPage?.number) {
                        AggregatedVideoGrid(
                            pagingItems = pagingItems,
                            traceLibraryId = temporaryLibrary?.id,
                            familyPageNumber = state.familyPage?.number,
                            onRememberVisibleItems = onRememberVisibleItems,
                            onClearRetainedItems = onClearRetainedItems,
                            isWaitingForCatalog = state.isLoading,
                            hasCatalogError = state.error != null,
                            gridState = gridState,
                            browseFrame = browseFrame,
                            onItemClick = onItemClick,
                            downloadBadges = downloadBadges,
                            showResumeProgress =
                                temporaryLibrary?.type == CollectionType.HomeVideos,
                            contentPadding = contentPadding,
                            gridGutter = gridGutter,
                            paddingStart = paddingStart,
                            paddingEnd = paddingEnd,
                            selectionMode = selectionMode,
                            selectedIds = batchSelection.selectedIds,
                            onToggleSelection = { item ->
                                batchSelection =
                                    batchSelection
                                        .retain(loadedIds.toSet())
                                        .toggle(item.id.toString())
                            },
                            onLongPressSelection = { item ->
                                batchSelection =
                                    batchSelection
                                        .retain(loadedIds.toSet())
                                        .longPress(item.id.toString())
                            },
                        )
                    }
                } else {
                    VideoLibraryGrid(
                        state = state,
                        expanded = expanded,
                        minColumnSize = cardMinColumnSize,
                        contentPadding = contentPadding,
                        gridGutter = gridGutter,
                        paddingStart = paddingStart,
                        paddingEnd = paddingEnd,
                        onItemClick = onItemClick,
                    )
                }

                // 空态：服务器上确实没有 movies / tvshows 库（拉取失败走下面的 ErrorCard）。
                if (
                    state.loaded &&
                        !state.isLoading &&
                        state.error == null &&
                        state.libraries.isEmpty()
                ) {
                    CinefinEmptyState(
                        title = stringResource(FilmR.string.video_empty_title),
                        message = stringResource(FilmR.string.video_empty_message),
                        modifier =
                            Modifier.align(Alignment.Center).padding(horizontal = paddingStart),
                    )
                }

                if (state.error != null) {
                    ErrorCard(
                        onShowStacktrace = { showErrorDialog = true },
                        onRetryClick = onRetry,
                        modifier =
                            Modifier.fillMaxWidth()
                                .padding(
                                    start = paddingStart,
                                    top = CinefinSpacing.Space4,
                                    end = paddingEnd,
                                ),
                    )
                }

                CinefinSnackbarHost(
                    hostState = snackbarHostState,
                    modifier =
                        Modifier.align(Alignment.BottomCenter).padding(horizontal = paddingStart),
                )
            }

            state.familyPage?.let { page ->
                FamilyVideoPageBar(
                    page = page,
                    enabled = !state.isRefreshing && !selectionMode,
                    sidePaddingStart = paddingStart,
                    sidePaddingEnd = paddingEnd,
                    bottomPadding = safePadding.bottom,
                    onPageChange = onFamilyPageChange,
                )
            }

            if (selectionMode) {
                MediaBatchActionBar(
                    mode = MediaBatchMode.VIDEO,
                    selectedCount = batchSelection.selectedCount,
                    isEnabled = { action -> mediaBatchActionEnabled(action, selectedCaps) },
                    onAction = { action ->
                        when (action) {
                            MediaBatchAction.PLAY -> batchViewModel.playSelected(selectedItems)
                            MediaBatchAction.DOWNLOAD ->
                                if (selectionResolution.isComplete) {
                                    if (mediaBatchNeedsEpisodeSelection(selectedItems)) {
                                        // Show / Season：先走显式剧集候选，不弹本提示层。
                                        batchViewModel.prepareDownloadSelection(
                                            requestedSelectionIds = batchSelection.selectedIds,
                                            sourceItems = selectedItems,
                                        )
                                    } else {
                                        val targets =
                                            batchDownloadTargets(
                                                selectedItems,
                                                batchViewModel.capsOf(selectedItems),
                                            )
                                        if (targets.isEmpty()) {
                                            // 无可入队条目：保持既有 DownloadSkipped 反馈。
                                            batchViewModel.downloadSelected(selectedItems)
                                        } else {
                                            // W7-T1b：先弹前置检查，确认后才入队（只带装得下的子集）。
                                            precheck =
                                                DetailDownloadRules.mediaBatchPrecheck(
                                                    items = targets,
                                                    availableBytes =
                                                        DownloadPrecheckEnvironment.availableBytes(
                                                            context,
                                                            0,
                                                        ),
                                                    title =
                                                        context.getString(
                                                            CoreR.string.detail_action_download
                                                        ),
                                                )
                                        }
                                    }
                                } else {
                                    scope.launch {
                                        snackbarHostState.showSnackbar(
                                            context.getString(
                                                CoreR.string.selection_load_failed,
                                                selectionResolution.issueCount,
                                            )
                                        )
                                    }
                                }
                            MediaBatchAction.MARK_PLAYED ->
                                batchViewModel.markPlayedSelected(selectedItems)
                            MediaBatchAction.FAVORITE ->
                                batchViewModel.favoriteSelected(selectedItems)
                            MediaBatchAction.DELETE -> showBatchDeleteDialog = true
                        }
                    },
                )
            }
        }
    }

    downloadPreparation?.let { preparation ->
        EpisodeDownloadSelectionDialog(
            preparation = preparation,
            downloadedIds = downloadState.downloadedItemIds,
            queuedIds = downloadState.activeItemIds,
            onRetryLoad = batchViewModel::retryDownloadSelection,
            onConfirm = { requestId, ids ->
                batchViewModel.downloadPreparedSelection(requestId, ids)
            },
            onDismiss = batchViewModel::clearDownloadSelection,
        )
    }

    precheck?.let { snapshot ->
        DownloadPrecheckDialog(
            content = snapshot.content,
            space = snapshot.space,
            networkPrompt = DownloadPrecheckEnvironment.networkPrompt(context),
            deferNote =
                if (snapshot.truncated) {
                    stringResource(
                        CoreR.string.download_precheck_batch_items_truncated,
                        snapshot.items.size,
                        DownloadPrecheckRules.formatBytes(snapshot.requiredBytes),
                        snapshot.deferredCount,
                    )
                } else {
                    null
                },
            onConfirm = {
                batchViewModel.downloadSelected(snapshot.items)
                precheck = null
            },
            // 「仅 Wi-Fi 下载」= 同样入队，由 W57 网络策略等待 Wi-Fi / 以太网。
            onWifiOnly = {
                batchViewModel.downloadSelected(snapshot.items)
                precheck = null
            },
            onDismiss = { precheck = null },
        )
    }

    val error = state.error
    if (showErrorDialog && error != null) {
        ErrorDialog(exception = error, onDismissRequest = { showErrorDialog = false })
    }
    if (showSleepTimer) {
        SleepTimerDialog(
            state = sleepTimerState,
            onSelect = { minutes ->
                onSelectSleepMinutes(minutes)
                showSleepTimer = false
            },
            onDismiss = { showSleepTimer = false },
        )
    }
    if (showBatchDeleteDialog) {
        MediaBatchDeleteDialog(
            selectedCount = selectedItems.size,
            onConfirm = {
                batchViewModel.deleteSelected(selectedItems)
                showBatchDeleteDialog = false
            },
            onDismiss = { showBatchDeleteDialog = false },
        )
    }
}

/** 睡眠定时（W55）：与音乐 / 播放器共享状态源与 core 选择组件（预设 + 自定义 1–240 分钟）。 */
@Composable
private fun SleepTimerDialog(
    state: SleepTimerController.State,
    onSelect: (Int?) -> Unit,
    onDismiss: () -> Unit,
) {
    BaseDialog(
        title = stringResource(CoreR.string.sleep_timer_title),
        onDismiss = onDismiss,
        negativeButton = {},
        positiveButton = {
            TextButton(onClick = onDismiss) { Text(text = stringResource(CoreR.string.close)) }
        },
    ) { contentPadding ->
        Column(modifier = Modifier.padding(contentPadding).verticalScroll(rememberScrollState())) {
            CinefinSleepTimerOptions(
                activeMinutes = state.minutes,
                remainingMs = state.remainingMs,
                onSelect = onSelect,
            )
        }
    }
}

/** 库卡列表（默认显示方式）：16:9 大卡 + 库名 + 项目数，点进库内容页。 */
@Composable
private fun VideoLibraryGrid(
    state: VideoState,
    expanded: Boolean,
    minColumnSize: Dp,
    contentPadding: PaddingValues,
    gridGutter: Dp,
    paddingStart: Dp,
    paddingEnd: Dp,
    onItemClick: (FindroidItem) -> Unit,
) {
    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = minColumnSize),
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(gridGutter),
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space6),
        ) {
            itemsIndexed(state.libraries, key = { _, library -> library.id }) { index, library ->
                LibraryEntryCard(
                    item = library,
                    onClick = { onItemClick(library) },
                    index = index,
                )
            }
        }
        // 库列表到达前用大卡骨架占位（与媒体库总览同一过渡语言）。
        LumenSkeletonOverlay(visible = state.isLoading && state.libraries.isEmpty()) {
            MediaLibrarySkeleton(
                gutterStart = paddingStart,
                gutterEnd = paddingEnd,
                columns = if (expanded) 2 else 1,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = CinefinSpacing.Space4)
                        .background(LocalCinefinColors.current.surface),
            )
        }
    }
}

@Composable
private fun rememberVideoGridBrowseFrame(
    pagingItems: LazyPagingItems<FindroidItem>,
    retainedItems: List<FindroidItem>,
    gridState: LazyGridState,
    libraryId: UUID?,
    isWaitingForCatalog: Boolean,
    hasCatalogError: Boolean,
): BrowseReturnFrame<FindroidItem> {
    val liveRows = pagingItems.itemSnapshotList.items
    val owner = LocalLifecycleOwner.current
    val saved =
        remember(owner, libraryId) {
            libraryId?.let { navScrollMemory.lazyPosition(navScrollKey(owner, "video-grid")) }
        }
    var userMoved by remember(gridState, saved) { mutableStateOf(false) }
    LaunchedEffect(gridState, saved) {
        if (saved == null) return@LaunchedEffect
        snapshotFlow { gridState.isScrollInProgress }.first { it }
        userMoved = true
    }

    val currentKeys by
        remember(gridState) {
            derivedStateOf {
                val visible = gridState.layoutInfo.visibleItemsInfo
                val first = visible.firstOrNull { it.index == gridState.firstVisibleItemIndex }
                first?.key to visible.lastOrNull()?.key
            }
        }
    val (startKey, endKey) = if (userMoved) currentKeys else saved?.itemKey to saved?.viewportEndKey
    val prependComplete = pagingItems.loadState.prepend.endOfPaginationReached
    val appendComplete = pagingItems.loadState.append.endOfPaginationReached
    val missingPage =
        remember(liveRows, retainedItems, startKey, endKey, prependComplete, appendComplete) {
            if (liveRows.isEmpty() || startKey == null || endKey == null) return@remember null
            val retainedStart = retainedItems.indexOfFirst { it.id == startKey }
            val retainedEnd = retainedItems.indexOfFirst { it.id == endKey }
            if (retainedStart < 0 || retainedEnd < 0) return@remember null
            val liveStart = retainedItems.indexOfFirst { it.id == liveRows.first().id }
            val liveEnd = retainedItems.indexOfFirst { it.id == liveRows.last().id }
            when {
                !prependComplete &&
                    liveStart > retainedStart &&
                    liveRows.none { it.id == startKey } -> LoadType.PREPEND
                !appendComplete &&
                    liveEnd in 0 until retainedEnd &&
                    liveRows.none { it.id == endKey } -> LoadType.APPEND
                else -> null
            }
        }
    // 缺页期间保留可见海报，同时向 Paging 发出实时网格到达边缘时会发送的加载提示。
    // 直接显示短页会压缩可滚动范围，导致原视口移位。
    LaunchedEffect(
        pagingItems,
        missingPage,
        liveRows.firstOrNull()?.id,
        liveRows.lastOrNull()?.id,
    ) {
        if (pagingItems.itemCount == 0) return@LaunchedEffect
        when (missingPage) {
            LoadType.PREPEND -> pagingItems[0]
            LoadType.APPEND -> pagingItems[pagingItems.itemCount - 1]
            else -> Unit
        }
    }
    return resolveBrowseReturnFrame(
        pagedItems = if (missingPage == null) liveRows else emptyList(),
        retainedItems = retainedItems,
        loading =
            !hasCatalogError &&
                (isWaitingForCatalog || pagingItems.loadState.refresh is LoadState.Loading),
    )
}

/** 聚合列表：全部视频库的条目（电影 + 剧集）合并成一个懒加载网格。 */
@Composable
internal fun AggregatedVideoGrid(
    pagingItems: LazyPagingItems<FindroidItem>,
    traceLibraryId: UUID? = null,
    familyPageNumber: Int? = null,
    retainedItems: List<FindroidItem> = emptyList(),
    onRememberVisibleItems: (List<FindroidItem>) -> Unit = {},
    onClearRetainedItems: () -> Unit = {},
    onItemClick: (FindroidItem) -> Unit,
    downloadBadges: Map<UUID, DownloadBadgeInfo> = emptyMap(),
    /** W83 #36：家庭视频库的条目显示续播进度线；电影 / 剧集聚合页保持原样。 */
    showResumeProgress: Boolean = false,
    contentPadding: PaddingValues,
    gridGutter: Dp,
    paddingStart: Dp,
    paddingEnd: Dp,
    selectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    onToggleSelection: (FindroidItem) -> Unit = {},
    onLongPressSelection: (FindroidItem) -> Unit = {},
    isWaitingForCatalog: Boolean = false,
    hasCatalogError: Boolean = false,
    gridState: LazyGridState = rememberLazyGridState(),
    browseFrame: BrowseReturnFrame<FindroidItem> =
        rememberVideoGridBrowseFrame(
            pagingItems,
            retainedItems,
            gridState,
            traceLibraryId.takeUnless { familyPageNumber != null },
            isWaitingForCatalog,
            hasCatalogError,
        ),
) {
    LaunchedEffect(browseFrame.items, browseFrame.usesRetainedItems) {
        if (!browseFrame.usesRetainedItems && browseFrame.items.isNotEmpty()) {
            onRememberVisibleItems(browseFrame.items)
        }
    }
    val sourceLoadStates = pagingItems.loadState.source
    // 只有当前来源的分页完成且目录刷新成功才以真实空页取代旧海报。
    val confirmedEmpty =
        !isWaitingForCatalog &&
            !hasCatalogError &&
            pagingItems.itemCount == 0 &&
            sourceLoadStates.refresh is LoadState.NotLoading &&
            sourceLoadStates.prepend.endOfPaginationReached &&
            sourceLoadStates.append.endOfPaginationReached
    LaunchedEffect(pagingItems, confirmedEmpty) { if (confirmedEmpty) onClearRetainedItems() }
    // 骨架屏列数与库内容页保持同一量级（骨架只是"格子的节奏"，不追求逐像素一致）。
    val skeletonColumns =
        when (val widthDp = LocalConfiguration.current.screenWidthDp) {
            in 0..599 -> 2
            in 600..839 -> 3
            in 840..1199 -> 4
            else -> if (widthDp >= 1600) 6 else 5
        }
    var showPagingErrorDialog by rememberSaveable { mutableStateOf(false) }
    val trace = rememberVideoGridScrollTrace(traceLibraryId)
    // W75 #5：聚合网格的滚动位置按导航条目记忆——打开条目详情再返回时保持原位置（不置顶）。
    rememberLazyGridScrollMemoryState(
        "video-grid",
        state = gridState,
        positionKey = familyPageNumber?.let { "family-video-page-$it" },
        indexForItem = { key ->
            val itemsForPosition =
                if (browseFrame.usesRetainedItems) browseFrame.items
                else pagingItems.itemSnapshotList.items
            itemsForPosition.indexOfFirst { it.id == key }.takeIf { it >= 0 }
        },
        endOfPaginationReached = {
            pagingItems.loadState.prepend.endOfPaginationReached &&
                pagingItems.loadState.append.endOfPaginationReached
        },
        onRestoreRequest = { index, offset ->
            trace?.event("restore_request", "targetIndex=$index targetOffsetPx=$offset")
        },
    )
    if (trace != null) {
        ObserveVideoGridScroll(trace, gridState, browseFrame.usesRetainedItems) {
            pagingItems.loadState.refresh
        }
    }

    @Composable
    fun VideoItemCard(loadedItem: FindroidItem, modifier: Modifier) {
        ItemCard(
            item = loadedItem,
            direction = Direction.VERTICAL,
            showResumeProgress = showResumeProgress,
            videoPosterChrome = true,
            // W74（#17）：无缩略图（家庭视频等）不再出纯黑卡——常驻「影视域图标 + 域色底」占位。
            placeholderIconRes = videoItemPlaceholderIconRes(loadedItem),
            onClick = {
                if (selectionMode) {
                    onToggleSelection(loadedItem)
                } else {
                    trace?.recordPosition(
                        "open_item",
                        gridState,
                        browseFrame.usesRetainedItems,
                        pagingItems.loadState.refresh,
                        "item=${loadedItem.id.hashCode().toUInt().toString(16)}",
                    )
                    onItemClick(loadedItem)
                }
            },
            modifier = modifier,
            selectionMode = selectionMode,
            selected = loadedItem.id.toString() in selectedIds,
            onLongClick = { onLongPressSelection(loadedItem) },
            downloadBadge = downloadBadges[loadedItem.id] ?: DownloadBadgeInfo(),
        )
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyVerticalGrid(
            columns = GridCellsAdaptiveWithMinColumns(minSize = 176.dp, minColumns = 2),
            modifier = Modifier.fillMaxSize(),
            state = gridState,
            contentPadding = contentPadding,
            horizontalArrangement = Arrangement.spacedBy(gridGutter),
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space6),
        ) {
            browseReturnGridItems(
                pagingItems = pagingItems,
                retainedItems = browseFrame.items,
                showRetainedItems = browseFrame.usesRetainedItems,
            ) { item, _, modifier ->
                VideoItemCard(item, modifier)
            }
        }

        // 视频库都为空（库卡模式仍会显示 0 项目的库卡，聚合模式则给空态）。
        if (
            browseFrame.showEmpty &&
                !hasCatalogError &&
                pagingItems.loadState.refresh !is LoadState.Error
        ) {
            CinefinEmptyState(
                title = stringResource(FilmR.string.video_empty_title),
                message = stringResource(FilmR.string.video_empty_message),
                modifier = Modifier.align(Alignment.Center).padding(horizontal = paddingStart),
            )
        }

        (pagingItems.loadState.refresh as? LoadState.Error)?.let { errorState ->
            ErrorCard(
                onShowStacktrace = { showPagingErrorDialog = true },
                onRetryClick = { pagingItems.retry() },
                modifier =
                    Modifier.fillMaxWidth()
                        .padding(
                            start = paddingStart,
                            top = CinefinSpacing.Space4,
                            end = paddingEnd,
                        ),
            )
            if (showPagingErrorDialog) {
                ErrorDialog(
                    exception = errorState.error,
                    onDismissRequest = { showPagingErrorDialog = false },
                )
            }
        }

        LumenSkeletonOverlay(visible = browseFrame.showSkeleton) {
            LibraryGridSkeleton(
                columns = skeletonColumns,
                tileHeight = 264.dp,
                gutterStart = paddingStart,
                gutterEnd = paddingEnd,
                modifier =
                    Modifier.fillMaxSize()
                        .padding(top = CinefinSpacing.Space4)
                        .background(LocalCinefinColors.current.surface),
            )
        }
    }
}

@PreviewScreenSizes
@Composable
private fun VideoScreenLayoutPreview() {
    CinefinTheme {
        VideoScreenLayout(
            onOpenDrawer = {},
            state = VideoState(libraries = dummyCollections, loaded = true),
            onItemClick = {},
            onRetry = {},
        )
    }
}
