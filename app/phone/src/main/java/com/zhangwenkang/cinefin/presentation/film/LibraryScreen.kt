package com.zhangwenkang.cinefin.presentation.film

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.CombinedLoadStates
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.filter
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinEmptyState
import com.zhangwenkang.cinefin.core.presentation.components.CinefinPageTopBar
import com.zhangwenkang.cinefin.core.presentation.components.CinefinSnackbarHost
import com.zhangwenkang.cinefin.core.presentation.components.DownloadSnackbarDuration
import com.zhangwenkang.cinefin.core.presentation.components.rememberMultiSelectState
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckDialog
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckEnvironment
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloadPrecheckRules
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovies
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadRules
import com.zhangwenkang.cinefin.film.presentation.detail.MediaBatchPrecheck
import com.zhangwenkang.cinefin.film.presentation.library.LibraryAction
import com.zhangwenkang.cinefin.film.presentation.library.LibraryState
import com.zhangwenkang.cinefin.film.presentation.library.LibraryTab
import com.zhangwenkang.cinefin.film.presentation.library.LibraryViewMode
import com.zhangwenkang.cinefin.film.presentation.library.LibraryViewModel
import com.zhangwenkang.cinefin.film.presentation.library.libraryCountText
import com.zhangwenkang.cinefin.film.presentation.library.libraryFilterLabelRes
import com.zhangwenkang.cinefin.film.presentation.library.libraryTabs
import com.zhangwenkang.cinefin.film.presentation.library.libraryToolbarSpec
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.models.bookSourcePath
import com.zhangwenkang.cinefin.presentation.components.ErrorDialog
import com.zhangwenkang.cinefin.presentation.components.LibraryGridSkeleton
import com.zhangwenkang.cinefin.presentation.components.LumenSkeletonOverlay
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusViewModel
import com.zhangwenkang.cinefin.presentation.film.components.Direction
import com.zhangwenkang.cinefin.presentation.film.components.DownloadBadgeInfo
import com.zhangwenkang.cinefin.presentation.film.components.ErrorCard
import com.zhangwenkang.cinefin.presentation.film.components.FavoriteChangeEffect
import com.zhangwenkang.cinefin.presentation.film.components.ItemCard
import com.zhangwenkang.cinefin.presentation.film.components.ItemOverflowActionsHost
import com.zhangwenkang.cinefin.presentation.film.components.LibraryActiveChipRow
import com.zhangwenkang.cinefin.presentation.film.components.LibraryFilterPanel
import com.zhangwenkang.cinefin.presentation.film.components.LibraryListRow
import com.zhangwenkang.cinefin.presentation.film.components.LibraryTabsRow
import com.zhangwenkang.cinefin.presentation.film.components.LibraryTagTile
import com.zhangwenkang.cinefin.presentation.film.components.SortByPanel
import com.zhangwenkang.cinefin.presentation.navigation.libraryIconRes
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
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchMode
import com.zhangwenkang.cinefin.presentation.selection.mediaBatchNeedsEpisodeSelection
import com.zhangwenkang.cinefin.presentation.selection.resolveMediaBatchSelection
import com.zhangwenkang.cinefin.presentation.selection.startVideoQueuePlayback
import com.zhangwenkang.cinefin.presentation.utils.GridCellsAdaptiveWithMinColumns
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.presentation.utils.browseReturnGridItems
import com.zhangwenkang.cinefin.presentation.utils.browseReturnListItems
import com.zhangwenkang.cinefin.presentation.utils.rememberGridGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberLazyGridScrollMemoryState
import com.zhangwenkang.cinefin.presentation.utils.rememberLazyScrollMemoryState
import com.zhangwenkang.cinefin.presentation.utils.rememberPageGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberSafePadding
import com.zhangwenkang.cinefin.presentation.utils.resolveBrowseReturnFrame
import com.zhangwenkang.cinefin.presentation.video.FamilyVideoPageBar
import com.zhangwenkang.cinefin.repository.UserDataEvents
import com.zhangwenkang.cinefin.utils.BookCoverRules
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** W69b：进入页面时预取详情的卡片数（只取前几张可见卡，避免放大请求量）。 */
private const val DETAIL_PREFETCH_COUNT = 6

/** 2.0.2 D3：内容流首个 header 项（书架「最近阅读 / 本地书籍」）的固定 key，跨刷新保持身份。 */
private const val LIBRARY_HEADER_ITEM_KEY = "library-header-item"

internal fun bookshelfSectionTitle(tab: LibraryTab, libraryName: String): String =
    when (tab) {
        LibraryTab.Library -> libraryName
        LibraryTab.Suggestions -> "建议阅读"
        LibraryTab.Genres -> "类型"
        else -> libraryName
    }

@Composable
private fun LibrarySectionHeading(text: String) {
    val colors = LocalCinefinColors.current
    Text(
        text = text,
        style = CinefinType.HeadlineSmall,
        color = colors.onSurface,
        modifier = Modifier.padding(top = CinefinSpacing.Space1),
    )
}

/**
 * 库内容页（视频库 / 书籍库 / 书架共用同一份实现，W54-B 扩展头部）。
 *
 * 2.0.2 D2 头部收敛为两行：顶栏 + 标签行（`CinefinLibraryTabs` + 行尾弱化计数 + 排序 / 视图切换 / 筛选，生效筛选 chips 一行横滑）； 内容区 =
 * 分页网格（库名 tab）或单发请求的条目 / 分类网格（建议 / 即将播出 / 类型 / 制片发行商 / 剧集），整块内容支持下拉刷新（真实重取）。 W6-T10 书架增强的
 * [headerContent] 自 2.0.2 D3 起是内容流首项（随滚动离开），不再是页面级固定区。
 */
@Composable
fun LibraryScreen(
    libraryId: UUID,
    libraryName: String,
    libraryType: CollectionType,
    onItemClick: (item: FindroidItem) -> Unit,
    navigateBack: () -> Unit,
    viewModel: LibraryViewModel = hiltViewModel(),
    /** 顶层模式（书架 Tab 落点，W8-R3）：顶栏显示侧栏入口 +「书架」，**不显示返回箭头与库名**； false = 二级库内容页（从媒体库点库卡进入）：返回箭头 + 库名。 */
    topLevel: Boolean = false,
    /** 书架 B01：分类收成单个当前图标，并使用三列书封 / 书架标题层级；视频库保持现版。 */
    bookshelfPresentation: Boolean = false,
    /** 侧栏入口（仅顶层模式使用）。 */
    onOpenDrawer: (() -> Unit)? = null,
    specificLibrary: Boolean = false,
    /** 顶层页顶栏动作（W54-C 追加）：书架页注入「库选择 / 收藏」，排在「返回默认 ×」之后。 视频页与书架页共用同一顶栏组件，动作区由调用方注入，避免在库内容页里堆分支。 */
    topBarActions: @Composable RowScope.() -> Unit = {},
    /** W54-D：首页「全部」入口带「最近添加」初始排序；null = 沿用全局排序偏好（既有入口不变）。 */
    initialSortBy: SortBy? = null,
    initialSortOrder: SortOrder? = null,
    /** W60b：下载反馈 Snackbar「查看」→ 下载页。 */
    onOpenDownloads: () -> Unit = {},
    /** W6-T10 书架增强：条目附加信息行（`作者 · 42%` / `未读`）；null = 沿用原有元信息。 */
    shelfMetaLine: (FindroidItem) -> String? = { null },
    /** W6-T10 书架增强：从书架页隐藏的服务器条目（本地标记，不动服务器数据）。 */
    hiddenItemIds: Set<UUID> = emptySet(),
    /**
     * W6-T10 书架增强 / 2.0.2 D3：内容流首个 header 项（最近阅读 / 本地书籍），随滚动离开；null = 无（空列表零占位）。
     *
     * 入参 = 该项自带的左右页边距：网格 / 列表已带页边距时传 `PaddingValues(0.dp)`，页面级占位态传安全区 + pageGutter。
     */
    headerContent: (@Composable (horizontalPadding: PaddingValues) -> Unit)? = null,
    /** W6-T10 书架增强：长按条目（书架页 = 移出书架 / 详情）；null = 沿用多选长按。 */
    onItemLongPress: ((FindroidItem) -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val retainedItems by viewModel.retainedItems.collectAsStateWithLifecycle()
    val retainedItemsForCurrentScope = viewModel.retainedItemsForCurrentScope(retainedItems)
    LaunchedEffect(retainedItems, retainedItemsForCurrentScope) {
        if (retainedItems.isNotEmpty() && retainedItemsForCurrentScope.isEmpty()) {
            viewModel.clearRetainedItems()
        }
    }
    // W59：书籍封面自动生成结果（itemId → 本地绝对路径）。
    val bookCovers by viewModel.bookCovers.collectAsStateWithLifecycle()

    LaunchedEffect(libraryId, libraryType, initialSortBy, initialSortOrder) {
        viewModel.setup(
            parentId = libraryId,
            libraryType = libraryType,
            initialSortBy = initialSortBy,
            initialSortOrder = initialSortOrder,
            bookshelfEntry = bookshelfPresentation,
        )
        // W69：缓存优先——ViewModel 自己判断"已有一份分页列表且 TTL 内"就直接复用，
        // 进入页面 / 从详情返回都不会重建 Pager（列表不闪空、骨架不盖海报）。
        viewModel.loadItems()
    }

    // 2.0.3-C：库海报的 ⋮（编辑元数据 / 删除）；删除或改名后重取当前列表。
    ItemOverflowActionsHost(
        offlineMode = LocalOfflineMode.current,
        onItemDeleted = { viewModel.loadItems() },
        onMetadataSaved = { viewModel.loadItems() },
    ) {
        LibraryScreenLayout(
            libraryName = libraryName,
            libraryType = libraryType,
            topLevel = topLevel,
            bookshelfPresentation = bookshelfPresentation,
            onOpenDrawer = onOpenDrawer,
            specificLibrary = specificLibrary,
            topBarActions = topBarActions,
            state = state,
            retainedItems = retainedItemsForCurrentScope,
            bookCovers = bookCovers,
            onRequestBookCover = viewModel::requestBookCover,
            onRequestBookCoverFallback = viewModel::requestBookCoverFallback,
            onPrefetchItem = viewModel::prefetchItemDetail,
            onOpenDownloads = onOpenDownloads,
            onRememberVisibleItems = viewModel::rememberVisibleItems,
            onClearRetainedItems = viewModel::clearRetainedItems,
            shelfMetaLine = shelfMetaLine,
            hiddenItemIds = hiddenItemIds,
            headerContent = headerContent,
            onItemLongPress = onItemLongPress,
            onFamilyPageChange = viewModel::openFamilyPage,
            onRefreshFamilyPage = { viewModel.loadItems(force = true) },
            onAction = { action ->
                when (action) {
                    is LibraryAction.OnItemClick -> onItemClick(action.item)
                    is LibraryAction.OnBackClick -> navigateBack()
                    else -> Unit
                }
                viewModel.onAction(action)
            },
        )
    }
}

/**
 * 库内容页版式：顶栏 + 头部标签行（详见 [LibraryTabsRow]）+ 内容区（网格 / 列表 / 分类 / 空态 / 骨架）。
 *
 * 手法与数值见 `UI_PLAN.md` D19：竖版海报至少 176dp 宽（手机仍是 2 列但每张更大）、横版卡 300dp、 方形专辑 200dp；列距保持 16 / 26dp
 * 的既有栅格，行距 24dp，底部留白 32dp。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryScreenLayout(
    libraryName: String,
    libraryType: CollectionType,
    topLevel: Boolean,
    bookshelfPresentation: Boolean,
    onOpenDrawer: (() -> Unit)?,
    specificLibrary: Boolean = false,
    topBarActions: @Composable RowScope.() -> Unit = {},
    state: LibraryState,
    retainedItems: List<FindroidItem> = emptyList(),
    /** W59：书籍封面自动生成结果（itemId → 本地绝对路径）。 */
    bookCovers: Map<UUID, String> = emptyMap(),
    /** W77-5：第三个参数 = 服务器元数据判定该书是 PDF（未下载时远端封面直接占位）。 */
    onRequestBookCover: (UUID, String?, Boolean) -> Unit = { _, _, _ -> },
    /** W69b：服务器图加载失败 → 忽略 URL 走本地生成（书籍卡回落）；W77-5：远端 PDF 直接占位。 */
    onRequestBookCoverFallback: (UUID, Boolean) -> Unit = { _, _ -> },
    /** W69b：可见条目详情预取（前几张卡）。 */
    onPrefetchItem: (FindroidItem) -> Unit = {},
    /** W60b：下载反馈 Snackbar「查看」→ 下载页。 */
    onOpenDownloads: () -> Unit = {},
    onRememberVisibleItems: (List<FindroidItem>) -> Unit = {},
    onClearRetainedItems: () -> Unit = {},
    /** W6-T10 书架增强：条目附加信息行（见 [LibraryScreen]）。 */
    shelfMetaLine: (FindroidItem) -> String? = { null },
    /** W6-T10 书架增强：书架页隐藏的服务器条目（见 [LibraryScreen]）。 */
    hiddenItemIds: Set<UUID> = emptySet(),
    /** W6-T10 书架增强 / 2.0.2 D3：内容流首个 header 项（见 [LibraryScreen]）。 */
    headerContent: (@Composable (horizontalPadding: PaddingValues) -> Unit)? = null,
    /** W6-T10 书架增强：长按条目覆盖（见 [LibraryScreen]）。 */
    onItemLongPress: ((FindroidItem) -> Unit)? = null,
    onAction: (LibraryAction) -> Unit,
    onFamilyPageChange: (Int) -> Unit = {},
    onRefreshFamilyPage: () -> Unit = {},
) {
    val safePadding = rememberSafePadding()
    val familyPage = state.familyPage.takeIf { state.tab == LibraryTab.Library }
    val pageGutter = rememberPageGutter()
    val gridGutter = rememberGridGutter()

    val paddingStart = safePadding.start + pageGutter
    val paddingEnd = safePadding.end + pageGutter
    val paddingBottom = pageGutter + if (familyPage == null) safePadding.bottom else 0.dp
    val contentPadding =
        PaddingValues(
            start = paddingStart,
            end = paddingEnd,
            bottom = paddingBottom + CinefinSpacing.Space8,
        )

    /**
     * 按库类型换版式：
     * - 音乐：方形专辑封面（1:1），一屏能看到更多张
     * - 家庭视频 / 播放列表：横版卡片，符合「一段影像 / 一串列表」的直觉
     * - 电影 / 剧集 / 图书 / 混合：竖版海报
     */
    val direction =
        when (libraryType) {
            CollectionType.HomeVideos,
            CollectionType.Playlists -> Direction.HORIZONTAL
            CollectionType.Music -> Direction.SQUARE
            else -> Direction.VERTICAL
        }
    val minColumnSize =
        when (libraryType) {
            CollectionType.Music -> 200.dp
            CollectionType.HomeVideos,
            CollectionType.Playlists -> 300.dp
            else -> 176.dp
        }
    val effectiveMinColumnSize = if (bookshelfPresentation) 128.dp else minColumnSize
    val effectiveMinColumns = if (bookshelfPresentation) 3 else 2
    // 骨架屏列数：与真实栅格的窗口分级保持同一量级（骨架只是"格子的节奏"，不追求逐像素一致）
    val skeletonColumns =
        when (val widthDp = LocalConfiguration.current.screenWidthDp) {
            in 0..599 -> if (bookshelfPresentation) 3 else 2
            in 600..839 -> 3
            in 840..1199 -> 4
            else -> if (widthDp >= 1600) 6 else 5
        }

    // W6-T10：书架页「移出」= 本地隐藏标记——在分页流上直接过滤，库计数与服务器数据都不动。
    val pagedItems =
        remember(state.items, hiddenItemIds) {
            if (hiddenItemIds.isEmpty()) state.items
            else state.items.map { paging -> paging.filter { item -> item.id !in hiddenItemIds } }
        }
    val items = pagedItems.collectAsLazyPagingItems()
    val refreshItems = { if (familyPage == null) items.refresh() else onRefreshFamilyPage() }
    val pagedSnapshotItems = items.itemSnapshotList.items.filterNotNull()
    val sourceLoadStates = items.loadState.source
    // Paging 的初始状态也可能为空。只有当前分页源刷新成功且两端都已结束，才确认书架为空。
    val bookshelfEmptyAfterRefresh =
        bookshelfPresentation &&
            state.tab == LibraryTab.Library &&
            state.startupCacheChecked &&
            !state.isLoading &&
            state.error == null &&
            pagedSnapshotItems.isEmpty() &&
            sourceLoadStates.refresh is LoadState.NotLoading &&
            sourceLoadStates.prepend.endOfPaginationReached &&
            sourceLoadStates.append.endOfPaginationReached
    val browseFrame =
        resolveBrowseReturnFrame(
            pagedItems = pagedSnapshotItems,
            retainedItems = if (bookshelfEmptyAfterRefresh) emptyList() else retainedItems,
            loading = items.loadState.refresh is LoadState.Loading,
        )
    val displayItems = browseFrame.items
    LaunchedEffect(pagedSnapshotItems) {
        if (pagedSnapshotItems.isNotEmpty()) onRememberVisibleItems(pagedSnapshotItems)
    }
    val clearRetainedItems =
        if (bookshelfPresentation) bookshelfEmptyAfterRefresh
        else state.tab == LibraryTab.Library && state.totalCount == 0 && !state.isLoading
    LaunchedEffect(items, clearRetainedItems) { if (clearRetainedItems) onClearRetainedItems() }
    // W69：TTL 外重进页面时 ViewModel 只发静默重取信号——刷新保留已上屏的条目与海报，不闪空。
    LaunchedEffect(state.refreshSignal) { if (state.refreshSignal > 0) items.refresh() }
    val playbackVersion by UserDataEvents.playbackVersion.collectAsStateWithLifecycle()
    var handledPlaybackVersion by rememberSaveable { mutableIntStateOf(playbackVersion) }
    LaunchedEffect(playbackVersion) {
        if (handledPlaybackVersion != playbackVersion) {
            handledPlaybackVersion = playbackVersion
            refreshItems()
        }
    }
    // W69b：服务器图 404 / 取图失败 → 书籍卡回落本地生成（同一 BookCoverProvider 链路）。
    // W77-5：远端（未下载）PDF 不做生成，直接类型占位。
    val coverFallback: (FindroidItem) -> Unit = { item ->
        onRequestBookCoverFallback(item.id, BookCoverRules.isPdfPath(item.bookSourcePath))
    }
    val tabs = remember(libraryType, state.tabs) { state.tabs.ifEmpty { libraryTabs(libraryType) } }
    val toolbarSpec = remember(state.tab) { libraryToolbarSpec(state.tab) }

    // ---- W58b：长按多选 + 批量操作（视频库 / 书籍库共用；删除仅本地） ----
    val batchMode = mediaBatchMode(libraryType)
    val batchViewModel: MediaBatchViewModel = hiltViewModel()
    val downloadStatusViewModel: DownloadStatusViewModel = hiltViewModel()
    val downloadState by batchViewModel.downloadState.collectAsStateWithLifecycle()
    val downloadBadges by downloadStatusViewModel.badges.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val viewLabel = stringResource(CoreR.string.snackbar_view)
    var batchSelection by rememberMultiSelectState()
    var showBatchDeleteDialog by rememberSaveable { mutableStateOf(false) }
    /** W7-T1b：批量「下载」的前置检查快照（null = 不显示提示层）。 */
    var precheck by remember { mutableStateOf<MediaBatchPrecheck?>(null) }
    val selectionMode = batchMode != MediaBatchMode.NONE && batchSelection.selectionMode
    // 「已加载条目」快照：分页只取已加载部分（不拉全库），翻页 / 刷新后由 retain 求交集。
    val loadedItems = displayItems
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
                    // 书籍走阅读器离线链路，已下载状态与下载引擎分开存；这里合并成一个判定集合。
                    downloadedItemIds =
                        downloadState.downloadedItemIds + downloadState.localBookItemIds,
                    activeItemIds = downloadState.activeItemIds,
                )
            }
        }

    LaunchedEffect(loadedIds) { batchSelection = batchSelection.retain(loadedIds.toSet()) }
    // 切 tab / 换排序 / 换筛选 = 换了一份列表：退出多选，避免选中集合与视图不一致。
    LaunchedEffect(
        state.tab,
        state.filter,
        state.genre,
        state.studio,
        state.sortBy,
        state.sortOrder,
    ) {
        batchSelection = batchSelection.clear()
    }
    LaunchedEffect(batchViewModel) {
        batchViewModel.refreshDownloadState()
        batchViewModel.events.collect { event ->
            mediaBatchEventMessage(context, event)?.let { message ->
                val result =
                    snackbarHostState.showSnackbar(
                        message = message,
                        actionLabel =
                            if (event is MediaBatchEvent.DownloadQueued) viewLabel else null,
                        duration = DownloadSnackbarDuration,
                    )
                if (result == SnackbarResult.ActionPerformed) onOpenDownloads()
            }
            when (event) {
                is MediaBatchEvent.PlayQueue -> context.startVideoQueuePlayback(event.entries)
                // 标记已看 / 已读 / 收藏后重取一次已加载页，让卡片上的状态跟着走。
                is MediaBatchEvent.Updated ->
                    if (event.changed > 0 || event.queued > 0) refreshItems()
                else -> Unit
            }
            if (event is MediaBatchEvent.PlayQueue || event is MediaBatchEvent.Deleted) {
                batchSelection = batchSelection.clear()
            }
        }
    }

    // W60b：详情页 / 其它入口的收藏变更后刷新已加载页，卡片收藏角标即时一致。
    FavoriteChangeEffect { refreshItems() }

    BackHandler(enabled = selectionMode) { batchSelection = batchSelection.clear() }

    var showSortPanel by remember { mutableStateOf(false) }
    var showFilterPanel by remember { mutableStateOf(false) }
    var showTabErrorDialog by rememberSaveable { mutableStateOf(false) }

    val isTagTab = state.tab == LibraryTab.Genres || state.tab == LibraryTab.Studios
    val tabItems = state.tabItems
    // W75 #5：库内容列表 / 网格的滚动位置按导航条目记忆——打开条目详情再返回时保持原位置（不置顶）。
    val itemIndex: (Any) -> Int? = { key ->
        displayItems
            .indexOfFirst { it.id == key }
            .takeIf { it >= 0 }
            ?.plus(if (headerContent == null) 0 else 1)
    }
    val familyPositionKey = familyPage?.number?.let { "family-library-page-$it" }
    val libraryListState =
        key(familyPositionKey) {
            rememberLazyScrollMemoryState(
                "library-list:$libraryName",
                itemIndex,
                positionKey = familyPositionKey,
            )
        }
    val libraryGridState =
        key(familyPositionKey) {
            rememberLazyGridScrollMemoryState(
                "library-grid:$libraryName",
                itemIndex,
                positionKey = familyPositionKey,
            )
        }

    @Composable
    fun LibraryListItemContent(item: FindroidItem, index: Int, modifier: Modifier) {
        val cover = bookCovers[item.id]
        LaunchedEffect(item.id) {
            if (libraryType == CollectionType.Books) {
                onRequestBookCover(
                    item.id,
                    item.images.primary?.toString(),
                    BookCoverRules.isPdfPath(item.bookSourcePath),
                )
            }
            if (index < DETAIL_PREFETCH_COUNT) onPrefetchItem(item)
        }
        LibraryListRow(
            item = item,
            onClick = {
                if (selectionMode) {
                    batchSelection =
                        batchSelection.retain(loadedIds.toSet()).toggle(item.id.toString())
                } else {
                    onAction(LibraryAction.OnItemClick(item))
                }
            },
            modifier = modifier,
            selectionMode = selectionMode,
            selected = batchSelection.isSelected(item.id.toString()),
            imageOverride = BookCoverRules.coverOverride(item.images.primary?.toString(), cover),
            placeholderIconRes = libraryIconRes(libraryType),
            onServerImageFailed = { if (libraryType == CollectionType.Books) coverFallback(item) },
            metaLineOverride = shelfMetaLine(item),
            onLongClick =
                if (onItemLongPress != null) {
                    { onItemLongPress(item) }
                } else if (batchMode != MediaBatchMode.NONE) {
                    {
                        batchSelection =
                            batchSelection.retain(loadedIds.toSet()).longPress(item.id.toString())
                    }
                } else {
                    null
                },
        )
    }

    @Composable
    fun LibraryGridItemContent(item: FindroidItem, index: Int, modifier: Modifier) {
        val cover = bookCovers[item.id]
        LaunchedEffect(item.id) {
            if (libraryType == CollectionType.Books) {
                onRequestBookCover(
                    item.id,
                    item.images.primary?.toString(),
                    BookCoverRules.isPdfPath(item.bookSourcePath),
                )
            }
            if (index < DETAIL_PREFETCH_COUNT) onPrefetchItem(item)
        }
        ItemCard(
            item = item,
            direction = direction,
            showResumeProgress = libraryType == CollectionType.HomeVideos,
            videoPosterChrome = true,
            onClick = {
                if (selectionMode) {
                    batchSelection =
                        batchSelection.retain(loadedIds.toSet()).toggle(item.id.toString())
                } else {
                    onAction(LibraryAction.OnItemClick(item))
                }
            },
            modifier = modifier,
            selectionMode = selectionMode,
            selected = batchSelection.isSelected(item.id.toString()),
            imageOverride = BookCoverRules.coverOverride(item.images.primary?.toString(), cover),
            placeholderIconRes = libraryIconRes(libraryType),
            onServerImageFailed = { if (libraryType == CollectionType.Books) coverFallback(item) },
            extraMetaLine = shelfMetaLine(item),
            captionTopSpacing =
                if (bookshelfPresentation) CinefinSpacing.Space2 else CinefinSpacing.Space3,
            onLongClick =
                if (onItemLongPress != null) {
                    { onItemLongPress(item) }
                } else if (batchMode != MediaBatchMode.NONE) {
                    {
                        batchSelection =
                            batchSelection.retain(loadedIds.toSet()).longPress(item.id.toString())
                    }
                } else {
                    null
                },
            downloadBadge = downloadBadges[item.id] ?: DownloadBadgeInfo(),
        )
    }

    val countText =
        when {
            bookshelfEmptyAfterRefresh -> ""
            state.tab == LibraryTab.Library ->
                libraryCountText(
                    loadedCount = displayItems.size,
                    totalCount = state.totalCount,
                    familyPage = familyPage,
                )
            else -> libraryCountText(loadedCount = tabItems.size, totalCount = tabItems.size)
        }

    // 生效中的筛选：funnel 选中的常用筛选 + 从分类 tab 点进来的库内过滤（点一下即清除）
    val activeChips = mutableListOf<Pair<String, () -> Unit>>()
    state.filter?.let { filter ->
        activeChips +=
            stringResource(libraryFilterLabelRes(libraryType, filter)) to
                {
                    onAction(LibraryAction.SelectFilter(null))
                }
    }
    state.genre?.let { genre -> activeChips += genre to { onAction(LibraryAction.ClearTag) } }
    state.studio?.let { studio -> activeChips += studio to { onAction(LibraryAction.ClearTag) } }

    // 顶栏（W8-R3 统一）：顶层 = 侧栏入口 +「书架」；二级 = 返回键 + 库名。
    // W54-B：计数移入工具行（「1-94 / 94」），顶栏副题只保留临时库视图的类型前缀。
    Column(modifier = Modifier.fillMaxSize()) {
        CinefinPageTopBar(
            title =
                if (selectionMode) {
                    stringResource(
                        CoreR.string.download_selected_count,
                        batchSelection.selectedCount,
                    )
                } else if (topLevel && !specificLibrary) {
                    stringResource(CoreR.string.title_book_shelf)
                } else {
                    libraryName
                },
            subtitle =
                if (selectionMode) null
                else if (specificLibrary) stringResource(libraryTypeLabelRes(libraryType))
                else null,
            onOpenDrawer = if (topLevel && !selectionMode) onOpenDrawer else null,
            onBack =
                if (topLevel || selectionMode) null else ({ onAction(LibraryAction.OnBackClick) }),
            modifier = Modifier.padding(start = safePadding.start),
            actions = {
                if (selectionMode) {
                    MediaBatchTopBarActions(
                        selectedCount = batchSelection.selectedCount,
                        visibleCount = loadedIds.size,
                        onSelectAll = { batchSelection = batchSelection.selectAll(loadedIds) },
                        onSelectNone = { batchSelection = batchSelection.selectNone(loadedIds) },
                        onExit = { batchSelection = batchSelection.clear() },
                    )
                    return@CinefinPageTopBar
                }
                topBarActions()
            },
        )

        // 多选态隐藏标签行 / 筛选 chips：选中作用域就是当前列表，避免中途换列表。
        if (!selectionMode) {
            Spacer(Modifier.height(CinefinSpacing.Space3))

            LibraryTabsRow(
                tabs = tabs,
                selected = state.tab,
                libraryName = libraryName,
                countText = countText,
                viewMode = state.viewMode,
                spec = toolbarSpec,
                filterActive = state.filter != null,
                singleCategoryMenu = bookshelfPresentation,
                onSelectTab = { onAction(LibraryAction.SelectTab(it)) },
                onViewModeChange = { onAction(LibraryAction.SelectViewMode(it)) },
                onSortClick = { showSortPanel = true },
                onFilterClick = { showFilterPanel = true },
                modifier = Modifier.padding(start = paddingStart, end = paddingEnd),
            )

            // 生效中的筛选 chips：保留一行横滑 compact（为空时不占高度）。
            if (activeChips.isNotEmpty()) {
                Spacer(Modifier.height(CinefinSpacing.Space1))
                LibraryActiveChipRow(
                    chips = activeChips,
                    modifier = Modifier.padding(start = paddingStart, end = paddingEnd),
                )
            }

            // 2.0.2 D2：头部与内容区间距统一 Space5。
            Spacer(Modifier.height(CinefinSpacing.Space5))
        }

        // W54-B：库内容页统一下拉刷新——分页列表走 LazyPagingItems.refresh()（真实重发请求），
        // 计数与当前 tab 由 ViewModel 重取。
        PullToRefreshBox(
            isRefreshing = state.refreshing,
            onRefresh = {
                // W69：先同步失效会话缓存（ViewModel.refresh 内），再让 Paging 重取——
                // 保证下拉刷新拿到的是服务器新值，而不是缓存里的旧页片。
                onAction(LibraryAction.Refresh)
                if (familyPage == null) items.refresh()
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
            when {
                state.tabError != null -> {
                    ErrorCard(
                        onShowStacktrace = { showTabErrorDialog = true },
                        onRetryClick = { onAction(LibraryAction.SelectTab(state.tab)) },
                        modifier =
                            Modifier.align(Alignment.TopCenter)
                                .padding(horizontal = paddingStart)
                                .padding(top = CinefinSpacing.Space2),
                    )
                }
                state.tab == LibraryTab.Library && state.viewMode == LibraryViewMode.List -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        state = libraryListState,
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
                    ) {
                        // 2.0.2 D3：书架增强头部入流——作为首项随内容滚走，空列表时不插该项。
                        headerContent?.let { header ->
                            item(key = LIBRARY_HEADER_ITEM_KEY) { header(PaddingValues(0.dp)) }
                        }
                        if (bookshelfPresentation) {
                            item(key = "bookshelf-heading-${state.tab.name}") {
                                LibrarySectionHeading(
                                    text = bookshelfSectionTitle(state.tab, libraryName)
                                )
                            }
                        }
                        browseReturnListItems(
                            pagingItems = items,
                            retainedItems = displayItems,
                            showRetainedItems = browseFrame.usesRetainedItems,
                        ) { item, index, modifier ->
                            LibraryListItemContent(item, index, modifier)
                        }
                    }
                }
                state.tab == LibraryTab.Library -> {
                    LazyVerticalGrid(
                        columns =
                            GridCellsAdaptiveWithMinColumns(
                                minSize = effectiveMinColumnSize,
                                minColumns = effectiveMinColumns,
                            ),
                        modifier = Modifier.fillMaxSize(),
                        state = libraryGridState,
                        contentPadding = contentPadding,
                        horizontalArrangement = Arrangement.spacedBy(gridGutter),
                        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space6),
                    ) {
                        // 2.0.2 D3：书架增强头部入流——span 满行、随网格滚走，空列表时不插该项。
                        headerContent?.let { header ->
                            item(
                                key = LIBRARY_HEADER_ITEM_KEY,
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                header(PaddingValues(0.dp))
                            }
                        }
                        if (bookshelfPresentation) {
                            item(
                                key = "bookshelf-heading-${state.tab.name}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                LibrarySectionHeading(
                                    text = bookshelfSectionTitle(state.tab, libraryName)
                                )
                            }
                        }
                        browseReturnGridItems(
                            pagingItems = items,
                            retainedItems = displayItems,
                            showRetainedItems = browseFrame.usesRetainedItems,
                        ) { item, index, modifier ->
                            LibraryGridItemContent(item, index, modifier)
                        }
                    }
                }
                isTagTab -> {
                    LazyVerticalGrid(
                        columns = GridCellsAdaptiveWithMinColumns(minSize = 160.dp, minColumns = 2),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        horizontalArrangement = Arrangement.spacedBy(gridGutter),
                        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
                    ) {
                        headerContent?.let { header ->
                            item(
                                key = LIBRARY_HEADER_ITEM_KEY,
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                header(PaddingValues(0.dp))
                            }
                        }
                        if (bookshelfPresentation) {
                            item(
                                key = "bookshelf-heading-${state.tab.name}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                LibrarySectionHeading(
                                    text = bookshelfSectionTitle(state.tab, libraryName)
                                )
                            }
                        }
                        items(count = state.tags.size, key = { index -> state.tags[index].id }) {
                            index ->
                            val tag = state.tags[index]
                            LibraryTagTile(
                                tag = tag,
                                onClick = { onAction(LibraryAction.SelectTag(tag)) },
                                modifier = Modifier.animateItem(),
                            )
                        }
                    }
                }
                state.viewMode == LibraryViewMode.List -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
                    ) {
                        headerContent?.let { header ->
                            item(key = LIBRARY_HEADER_ITEM_KEY) { header(PaddingValues(0.dp)) }
                        }
                        if (bookshelfPresentation) {
                            item(key = "bookshelf-heading-${state.tab.name}") {
                                LibrarySectionHeading(
                                    text = bookshelfSectionTitle(state.tab, libraryName)
                                )
                            }
                        }
                        items(count = tabItems.size, key = { index -> tabItems[index].id }) { index
                            ->
                            val item = tabItems[index]
                            // W69b：Tab 列表也预取前几张卡片的详情（与库 tab 同口径）。
                            LaunchedEffect(item.id) {
                                if (index < DETAIL_PREFETCH_COUNT) onPrefetchItem(item)
                            }
                            LibraryListRow(
                                item = item,
                                onClick = { onAction(LibraryAction.OnItemClick(item)) },
                                modifier = Modifier.animateItem(),
                                // W74（#17）：列表形态同样露域色占位，不出现黑条。
                                placeholderIconRes = libraryIconRes(libraryType),
                                onServerImageFailed = {
                                    if (libraryType == CollectionType.Books) coverFallback(item)
                                },
                                // W6-T10：书架条目附加信息（作者 · 进度）。
                                metaLineOverride = shelfMetaLine(item),
                                downloadBadge = downloadBadges[item.id] ?: DownloadBadgeInfo(),
                            )
                        }
                    }
                }
                else -> {
                    LazyVerticalGrid(
                        columns =
                            GridCellsAdaptiveWithMinColumns(
                                minSize = effectiveMinColumnSize,
                                minColumns = effectiveMinColumns,
                            ),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = contentPadding,
                        horizontalArrangement = Arrangement.spacedBy(gridGutter),
                        verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space6),
                    ) {
                        headerContent?.let { header ->
                            item(
                                key = LIBRARY_HEADER_ITEM_KEY,
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                header(PaddingValues(0.dp))
                            }
                        }
                        if (bookshelfPresentation) {
                            item(
                                key = "bookshelf-heading-${state.tab.name}",
                                span = { GridItemSpan(maxLineSpan) },
                            ) {
                                LibrarySectionHeading(
                                    text = bookshelfSectionTitle(state.tab, libraryName)
                                )
                            }
                        }
                        items(count = tabItems.size, key = { index -> tabItems[index].id }) { index
                            ->
                            val item = tabItems[index]
                            // W69b：Tab 网格也预取前几张卡片的详情（与库 tab 同口径）。
                            LaunchedEffect(item.id) {
                                if (index < DETAIL_PREFETCH_COUNT) onPrefetchItem(item)
                            }
                            ItemCard(
                                item = item,
                                direction = direction,
                                showResumeProgress = libraryType == CollectionType.HomeVideos,
                                videoPosterChrome = true,
                                onClick = { onAction(LibraryAction.OnItemClick(item)) },
                                modifier = Modifier.animateItem(),
                                // W74（#17）：同库 tab 网格——无缩略图条目露出域色占位。
                                placeholderIconRes = libraryIconRes(libraryType),
                                onServerImageFailed = {
                                    if (libraryType == CollectionType.Books) coverFallback(item)
                                },
                                // W6-T10：书架条目附加信息（作者 · 进度）。
                                extraMetaLine = shelfMetaLine(item),
                                captionTopSpacing =
                                    if (bookshelfPresentation) CinefinSpacing.Space2
                                    else CinefinSpacing.Space3,
                                downloadBadge = downloadBadges[item.id] ?: DownloadBadgeInfo(),
                            )
                        }
                    }
                }
            }

            if (
                !(bookshelfPresentation &&
                    browseFrame.usesRetainedItems &&
                    items.loadState.refresh is LoadState.Error)
            )
                ErrorGroup(
                    loadStates = items.loadState,
                    onRefresh = { refreshItems() },
                    modifier =
                        Modifier.align(Alignment.TopCenter)
                            .padding(horizontal = paddingStart)
                            .padding(top = CinefinSpacing.Space2),
                )

            // 空库不再是一块空白：加载完成且 0 条时给空态（书架解析到空壳书库时也走这里）
            val isEmpty =
                when {
                    isTagTab -> !state.tabLoading && state.tabError == null && state.tags.isEmpty()
                    state.tab == LibraryTab.Library ->
                        !state.isLoading &&
                            browseFrame.showEmpty &&
                            (!bookshelfPresentation || state.startupCacheChecked)
                    else -> !state.tabLoading && state.tabError == null && tabItems.isEmpty()
                }
            if (isEmpty) {
                CinefinEmptyState(
                    title =
                        if (state.tab == LibraryTab.Library) {
                            stringResource(FilmR.string.library_empty_title)
                        } else {
                            stringResource(FilmR.string.library_tab_empty_title)
                        },
                    message =
                        if (state.tab == LibraryTab.Library) {
                            stringResource(FilmR.string.library_empty_message)
                        } else {
                            stringResource(FilmR.string.library_tab_empty_message)
                        },
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = paddingStart),
                )
            }

            // 内容加载过渡（W6-VIS D24）：数据到达前铺同版式的骨架格，避免"黑板直出"
            val showSkeleton =
                when {
                    isTagTab -> state.tabLoading
                    state.tab == LibraryTab.Library ->
                        browseFrame.showSkeleton &&
                            (!bookshelfPresentation || state.startupCacheChecked)
                    else -> state.tabLoading
                }
            LumenSkeletonOverlay(visible = showSkeleton) {
                LibraryGridSkeleton(
                    columns = skeletonColumns,
                    tileHeight =
                        when (direction) {
                            Direction.HORIZONTAL -> 170.dp
                            Direction.SQUARE -> 200.dp
                            else -> 264.dp
                        },
                    gutterStart = paddingStart,
                    gutterEnd = paddingEnd,
                    modifier =
                        Modifier.fillMaxSize()
                            .padding(top = CinefinSpacing.Space4)
                            .background(LocalCinefinColors.current.surface),
                )
            }
        }

        familyPage?.let { page ->
            FamilyVideoPageBar(
                page = page,
                enabled = !state.isLoading && !selectionMode,
                sidePaddingStart = paddingStart,
                sidePaddingEnd = paddingEnd,
                bottomPadding = safePadding.bottom,
                onPageChange = onFamilyPageChange,
            )
        }
        CinefinSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.padding(horizontal = paddingStart),
        )

        if (selectionMode) {
            MediaBatchActionBar(
                mode = batchMode,
                selectedCount = batchSelection.selectedCount,
                isEnabled = { action -> mediaBatchActionEnabled(action, selectedCaps) },
                onAction = { action ->
                    when (action) {
                        MediaBatchAction.PLAY -> batchViewModel.playSelected(selectedItems)
                        MediaBatchAction.DOWNLOAD ->
                            if (selectionResolution.isComplete) {
                                if (mediaBatchNeedsEpisodeSelection(selectedItems)) {
                                    // Show / Season：库网格没有剧集候选入口，保持既有提示路径。
                                    batchViewModel.downloadSelected(selectedItems)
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
                        MediaBatchAction.FAVORITE -> batchViewModel.favoriteSelected(selectedItems)
                        MediaBatchAction.DELETE -> showBatchDeleteDialog = true
                    }
                },
            )
        }
    }

    if (showSortPanel) {
        SortByPanel(
            currentSortBy = state.sortBy,
            currentSortOrder = state.sortOrder,
            onUpdate = { sortBy, sortOrder ->
                onAction(LibraryAction.ChangeSorting(sortBy, sortOrder))
            },
            onDismissRequest = { showSortPanel = false },
        )
    }

    if (showFilterPanel) {
        LibraryFilterPanel(
            libraryType = libraryType,
            selected = state.filter,
            onSelect = { filter ->
                onAction(LibraryAction.SelectFilter(filter))
                showFilterPanel = false
            },
            onDismissRequest = { showFilterPanel = false },
        )
    }

    if (showTabErrorDialog) {
        state.tabError?.let { error ->
            ErrorDialog(exception = error, onDismissRequest = { showTabErrorDialog = false })
        }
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
}

@Composable
private fun ErrorGroup(
    loadStates: CombinedLoadStates,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showErrorDialog by rememberSaveable { mutableStateOf(false) }

    val loadStateError =
        when {
            loadStates.refresh is LoadState.Error -> {
                loadStates.refresh as LoadState.Error
            }
            loadStates.prepend is LoadState.Error -> {
                loadStates.prepend as LoadState.Error
            }
            loadStates.append is LoadState.Error -> {
                loadStates.append as LoadState.Error
            }
            else -> null
        }

    loadStateError?.let {
        ErrorCard(
            onShowStacktrace = { showErrorDialog = true },
            onRetryClick = onRefresh,
            modifier = modifier,
        )
        if (showErrorDialog) {
            ErrorDialog(exception = it.error, onDismissRequest = { showErrorDialog = false })
        }
    }
}

@PreviewScreenSizes
@Composable
private fun LibraryScreenLayoutPreview() {
    val items: Flow<PagingData<FindroidItem>> = flowOf(PagingData.from(dummyMovies))
    CinefinTheme {
        LibraryScreenLayout(
            libraryName = "Movies",
            libraryType = CollectionType.Movies,
            topLevel = false,
            bookshelfPresentation = false,
            onOpenDrawer = null,
            state = LibraryState(items = items, tabs = libraryTabs(CollectionType.Movies)),
            onAction = {},
        )
    }
}
