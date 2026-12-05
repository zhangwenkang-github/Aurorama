package com.zhangwenkang.cinefin.presentation.film

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.view.ViewTreeObserver
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.PreviewScreenSizes
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import com.zhangwenkang.cinefin.PlayerActivity
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinSnackbarHost
import com.zhangwenkang.cinefin.core.presentation.components.DownloadSnackbarDuration
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloaderAction
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloaderEvent
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloaderState
import com.zhangwenkang.cinefin.core.presentation.downloader.DownloaderViewModel
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyVideoMetadata
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.presentation.detail.DetailWriteEvent
import com.zhangwenkang.cinefin.film.presentation.movie.MovieAction
import com.zhangwenkang.cinefin.film.presentation.movie.MovieState
import com.zhangwenkang.cinefin.film.presentation.movie.MovieViewModel
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.VideoMetadata
import com.zhangwenkang.cinefin.models.isDownloaded
import com.zhangwenkang.cinefin.player.local.domain.PlayerMediaInfoFormat
import com.zhangwenkang.cinefin.presentation.components.DetailSkeleton
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusViewModel
import com.zhangwenkang.cinefin.presentation.film.components.ActorsRow
import com.zhangwenkang.cinefin.presentation.film.components.DeleteServerFileDialog
import com.zhangwenkang.cinefin.presentation.film.components.DetailBodyMode
import com.zhangwenkang.cinefin.presentation.film.components.DetailHero
import com.zhangwenkang.cinefin.presentation.film.components.DetailLoadError
import com.zhangwenkang.cinefin.presentation.film.components.DownloadBadgeInfo
import com.zhangwenkang.cinefin.presentation.film.components.DownloadBadgeState
import com.zhangwenkang.cinefin.presentation.film.components.EditMetadataDialog
import com.zhangwenkang.cinefin.presentation.film.components.ExtraInfoText
import com.zhangwenkang.cinefin.presentation.film.components.InfoText
import com.zhangwenkang.cinefin.presentation.film.components.ItemButtonsBar
import com.zhangwenkang.cinefin.presentation.film.components.ItemOverflowAction
import com.zhangwenkang.cinefin.presentation.film.components.ItemTopBar
import com.zhangwenkang.cinefin.presentation.film.components.LumenInfoTable
import com.zhangwenkang.cinefin.presentation.film.components.OverviewText
import com.zhangwenkang.cinefin.presentation.film.components.ProvideItemOverflowActions
import com.zhangwenkang.cinefin.presentation.film.components.VideoMetadataBar
import com.zhangwenkang.cinefin.presentation.film.components.communityRatingText
import com.zhangwenkang.cinefin.presentation.film.components.detailBodyMode
import com.zhangwenkang.cinefin.presentation.film.components.detailEyebrow
import com.zhangwenkang.cinefin.presentation.film.components.detailTypeEyebrow
import com.zhangwenkang.cinefin.presentation.film.components.detailWriteEventMessage
import com.zhangwenkang.cinefin.presentation.film.components.metaLine
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.presentation.utils.rememberPageGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberSafePadding
import com.zhangwenkang.cinefin.presentation.utils.rememberScrollMemoryState
import com.zhangwenkang.cinefin.repository.ItemMetadataSnapshot
import com.zhangwenkang.cinefin.utils.ObserveAsEvents
import java.util.UUID
import kotlinx.coroutines.launch
import org.jellyfin.sdk.model.api.BaseItemKind

@Composable
fun MovieScreen(
    movieId: UUID,
    navigateBack: () -> Unit,
    navigateHome: () -> Unit,
    navigateToPerson: (personId: UUID) -> Unit,
    /** W60b：下载反馈 Snackbar「查看」→ 下载页。 */
    onOpenDownloads: () -> Unit = {},
    viewModel: MovieViewModel = hiltViewModel(),
    downloaderViewModel: DownloaderViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val isOfflineMode = LocalOfflineMode.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val viewLabel = stringResource(CoreR.string.snackbar_view)

    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloaderState by downloaderViewModel.state.collectAsStateWithLifecycle()
    val downloadStatusViewModel: DownloadStatusViewModel = hiltViewModel()
    val downloadBadges by downloadStatusViewModel.badges.collectAsStateWithLifecycle()
    val canEditMetadata by viewModel.canEditMetadata.collectAsStateWithLifecycle()
    val canEditMetadataKnown by viewModel.canEditMetadataKnown.collectAsStateWithLifecycle()
    val metadataSnapshot by viewModel.metadataSnapshot.collectAsStateWithLifecycle()
    val metadataSnapshotLoading by viewModel.metadataSnapshotLoading.collectAsStateWithLifecycle()
    val metadataSaving by viewModel.metadataSaving.collectAsStateWithLifecycle()
    var editMetadataDialogOpen by remember { mutableStateOf(false) }
    var editMetadataRequested by remember { mutableStateOf(false) }

    var displayedMovie by rememberSaveable { mutableStateOf<String?>(null) }
    val restoring = remember(movieId, viewModel) { displayedMovie == movieId.toString() }
    if (state.movie?.id == movieId) SideEffect { displayedMovie = movieId.toString() }

    if (restoring && state.movie == null && state.error == null && !state.snapshotLookupFinished) {
        val view = LocalView.current
        DisposableEffect(view) {
            // Let the restored window draw as soon as the local lookup completes, including a miss.
            val listener = ViewTreeObserver.OnPreDrawListener { false }
            view.viewTreeObserver.addOnPreDrawListener(listener)
            onDispose {
                view.viewTreeObserver.removeOnPreDrawListener(listener)
                view.invalidate()
            }
        }
    }

    LifecycleResumeEffect(movieId) {
        viewModel.loadMovie(movieId = movieId, restoring = restoring)
        viewModel.refreshPermissionState()
        onPauseOrDispose {}
    }

    LaunchedEffect(state.movie) { state.movie?.let { movie -> downloaderViewModel.update(movie) } }

    ObserveAsEvents(downloaderViewModel.events) { event ->
        when (event) {
            is DownloaderEvent.Queued -> {
                // W60b：入队成功即反馈（「已加入下载队列」+「查看」跳下载页）。
                scope.launch {
                    val result =
                        snackbarHostState.showSnackbar(
                            message = context.getString(CoreR.string.detail_download_added),
                            actionLabel = viewLabel,
                            duration = DownloadSnackbarDuration,
                        )
                    if (result == SnackbarResult.ActionPerformed) onOpenDownloads()
                }
            }
            is DownloaderEvent.Successful -> {
                viewModel.loadMovie(movieId = movieId)
            }
            is DownloaderEvent.Deleted -> {
                if (isOfflineMode) {
                    navigateBack()
                } else {
                    viewModel.loadMovie(movieId = movieId)
                }
            }
        }
    }

    // W8-T1：收藏 / 已看写失败（权限拒绝）或已排队待同步都必须让用户看到。
    LaunchedEffect(Unit) {
        viewModel.writeEvents.collect { event ->
            detailWriteEventMessage(context, event)?.let { message ->
                snackbarHostState.showSnackbar(message = message)
            }
        }
    }

    // W8-T5：删除服务器文件成功后关闭详情页；权限拒绝 / 失败走同一条 Snackbar 通道。
    LaunchedEffect(Unit) {
        viewModel.deleteEvents.collect { event ->
            if (event == DetailWriteEvent.Confirmed) {
                navigateBack()
            } else {
                detailWriteEventMessage(context, event)?.let { message ->
                    snackbarHostState.showSnackbar(message = message)
                }
            }
        }
    }

    // W8-T6：编辑元数据成功关闭对话框（详情由 VM 重载）；失败 / 权限拒绝走同一条 Snackbar 通道。
    LaunchedEffect(Unit) {
        viewModel.metadataEvents.collect { event ->
            if (event == DetailWriteEvent.Confirmed) editMetadataDialogOpen = false
            detailWriteEventMessage(context, event)?.let { message ->
                snackbarHostState.showSnackbar(message = message)
            }
        }
    }

    // W8-T6：快照读取完成后才展示对话框（取不到也展示，字段禁用）。
    LaunchedEffect(editMetadataRequested, metadataSnapshotLoading) {
        if (editMetadataRequested && !metadataSnapshotLoading) {
            editMetadataDialogOpen = true
            editMetadataRequested = false
        }
    }

    MovieScreenLayout(
        state = state,
        scrollKey = "movie:$movieId",
        downloaderState = downloaderState,
        downloadBadges = downloadBadges,
        snackbarHostState = snackbarHostState,
        onAction = { action ->
            when (action) {
                is MovieAction.Play -> {
                    val intent = Intent(context, PlayerActivity::class.java)
                    intent.putExtra("itemId", movieId.toString())
                    intent.putExtra("itemKind", BaseItemKind.MOVIE.serialName)
                    intent.putExtra("startFromBeginning", action.startFromBeginning)
                    context.startActivity(intent)
                }
                is MovieAction.PlayTrailer -> {
                    try {
                        uriHandler.openUri(action.trailer)
                    } catch (e: IllegalArgumentException) {
                        Toast.makeText(context, e.localizedMessage, Toast.LENGTH_SHORT).show()
                    }
                }
                is MovieAction.OnBackClick -> navigateBack()
                is MovieAction.OnHomeClick -> navigateHome()
                is MovieAction.NavigateToPerson -> navigateToPerson(action.personId)
                else -> Unit
            }
            viewModel.onAction(action)
        },
        onDownloaderAction = { action -> downloaderViewModel.onAction(action) },
        onRetry = { viewModel.loadMovie(movieId = movieId) },
        offlineMode = isOfflineMode,
        onDeleteConfirmed = { viewModel.deleteItem() },
        canEditMetadata = canEditMetadata,
        canEditMetadataKnown = canEditMetadataKnown,
        editMetadataSnapshot = metadataSnapshot,
        editMetadataDialogOpen = editMetadataDialogOpen,
        editMetadataSaving = metadataSaving,
        onEditMetadataClick = {
            editMetadataRequested = true
            viewModel.loadMetadataSnapshot()
        },
        onSaveMetadata = { name, overview, sortName ->
            viewModel.saveMetadata(name = name, overview = overview, sortName = sortName)
        },
        onDismissEditMetadata = { editMetadataDialogOpen = false },
    )
}

/**
 * 电影详情（Lumen）：沉浸头图 + 海报 + 大标题 + 主行动全部压在图上，正文只留"剧情简介"。
 *
 * 平板（≥840dp）右侧再挂一张制作信息表，主栏不再堆"标签: 值"长句；手机把同样的信息留在正文里， 用间距与字阶分层（不画分隔线框死）。
 */
@Composable
private fun MovieScreenLayout(
    state: MovieState,
    scrollKey: String = "movie:preview",
    downloaderState: DownloaderState,
    downloadBadges: Map<UUID, DownloadBadgeInfo> = emptyMap(),
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onAction: (MovieAction) -> Unit,
    onDownloaderAction: (DownloaderAction) -> Unit,
    onRetry: () -> Unit = {},
    offlineMode: Boolean = false,
    onDeleteConfirmed: () -> Unit = {},
    canEditMetadata: Boolean = false,
    canEditMetadataKnown: Boolean = false,
    editMetadataSnapshot: ItemMetadataSnapshot? = null,
    editMetadataDialogOpen: Boolean = false,
    editMetadataSaving: Boolean = false,
    onEditMetadataClick: () -> Unit = {},
    onSaveMetadata: (name: String, overview: String?, sortName: String?) -> Unit = { _, _, _ -> },
    onDismissEditMetadata: () -> Unit = {},
) {
    val safePadding = rememberSafePadding()
    val gutter = rememberPageGutter()

    val paddingStart = safePadding.start + gutter
    val paddingEnd = safePadding.end + gutter
    val paddingBottom = safePadding.bottom + gutter

    val expanded =
        currentWindowAdaptiveInfo()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)

    val scrollState = rememberScrollMemoryState(scrollKey)
    val bodyMode = detailBodyMode(hasContent = state.movie != null, hasError = state.error != null)
    var deleteServerDialogOpen by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        state.movie
            ?.takeIf { bodyMode != DetailBodyMode.Error }
            ?.let { movie ->
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(scrollState)) {
                    // 2.0.3-C：详情页 ⋮（编辑元数据 / 删除）——动作沿用本页既有对话框与 ViewModel 事件流。
                    ProvideItemOverflowActions(
                        canEditMetadata = canEditMetadata,
                        // 权限快照就绪前不猜测入口；电影/单集的服务端 canDelete 与账号编辑权都确认后再显示。
                        capabilitiesKnown = canEditMetadataKnown,
                        offlineMode = offlineMode,
                        onAction = { _, action ->
                            when (action) {
                                ItemOverflowAction.EditMetadata -> onEditMetadataClick()
                                ItemOverflowAction.Delete -> deleteServerDialogOpen = true
                            }
                        },
                    ) {
                        DetailHero(
                            item = movie,
                            scrollState = scrollState,
                            eyebrow = movie.detailEyebrow(),
                            title = movie.name,
                            originalTitle = movie.originalTitle,
                            meta = movie.metaLine(),
                            downloadBadge =
                                downloadBadges[movie.id]
                                    ?: if (movie.isDownloaded()) {
                                        DownloadBadgeInfo(DownloadBadgeState.DOWNLOADED)
                                    } else {
                                        DownloadBadgeInfo()
                                    },
                            heroEyebrow = movie.detailTypeEyebrow(),
                        ) { heroLayout ->
                            ItemButtonsBar(
                                item = movie,
                                downloaderState = downloaderState,
                                onPlayClick = { startFromBeginning ->
                                    onAction(
                                        MovieAction.Play(startFromBeginning = startFromBeginning)
                                    )
                                },
                                onMarkAsPlayedClick = {
                                    when (movie.played) {
                                        true -> onAction(MovieAction.UnmarkAsPlayed)
                                        false -> onAction(MovieAction.MarkAsPlayed)
                                    }
                                },
                                onMarkAsFavoriteClick = {
                                    when (movie.favorite) {
                                        true -> onAction(MovieAction.UnmarkAsFavorite)
                                        false -> onAction(MovieAction.MarkAsFavorite)
                                    }
                                },
                                onTrailerClick = { uri -> onAction(MovieAction.PlayTrailer(uri)) },
                                onDownloadClick = { storageIndex ->
                                    onDownloaderAction(
                                        DownloaderAction.Download(movie, storageIndex)
                                    )
                                },
                                onDownloadCancelClick = {
                                    onDownloaderAction(DownloaderAction.CancelDownload(movie))
                                },
                                onDownloadDeleteClick = {
                                    onDownloaderAction(DownloaderAction.DeleteDownload(movie))
                                },
                                modifier = Modifier.fillMaxWidth(),
                                heroLayout = heroLayout,
                            )
                        }
                    }

                    Column(modifier = Modifier.padding(start = paddingStart, end = paddingEnd)) {
                        Spacer(Modifier.height(CinefinSpacing.Space8))
                        if (expanded) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space10)
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement =
                                        Arrangement.spacedBy(CinefinSpacing.Space4),
                                ) {
                                    OverviewText(text = movie.overview, maxCollapsedLines = 6)
                                    state.videoMetadata?.let { videoMetadata ->
                                        VideoMetadataBar(videoMetadata = videoMetadata)
                                    }
                                }
                                LumenInfoTable(
                                    rows = movieInfoRows(movie = movie, state = state),
                                    modifier = Modifier.width(360.dp),
                                )
                            }
                        } else {
                            OverviewText(text = movie.overview, maxCollapsedLines = 4)
                            Spacer(Modifier.height(CinefinSpacing.Space6))
                            InfoText(
                                genres = movie.genres,
                                director = state.director,
                                writers = state.writers,
                                rating = movie.communityRating,
                            )
                            state.videoMetadata?.let { videoMetadata ->
                                Spacer(Modifier.height(CinefinSpacing.Space4))
                                VideoMetadataBar(videoMetadata = videoMetadata)
                            }
                            if (state.displayExtraInfo && state.videoMetadata != null) {
                                Spacer(Modifier.height(CinefinSpacing.Space6))
                                ExtraInfoText(videoMetadata = state.videoMetadata!!)
                            }
                        }
                        Spacer(Modifier.height(CinefinSpacing.Space8))
                    }

                    if (state.actors.isNotEmpty()) {
                        ActorsRow(
                            actors = state.actors,
                            onActorClick = { personId ->
                                onAction(MovieAction.NavigateToPerson(personId))
                            },
                            contentPadding = PaddingValues(start = paddingStart, end = paddingEnd),
                        )
                    }
                    Spacer(Modifier.height(paddingBottom))
                }
            }
            ?: run {
                if (bodyMode == DetailBodyMode.Error) {
                    state.error?.let { error ->
                        DetailLoadError(
                            exception = error,
                            onRetryClick = onRetry,
                            modifier =
                                Modifier.fillMaxSize()
                                    .padding(
                                        start = paddingStart,
                                        top = 88.dp,
                                        end = paddingEnd,
                                        bottom = paddingBottom,
                                    ),
                        )
                    }
                } else {
                    // 加载过渡（W6-VIS D24）：先用骨架屏占位，数据到达后内容淡入，不再"黑板 + 转圈"
                    DetailSkeleton(
                        gutterStart = paddingStart,
                        gutterEnd = paddingEnd,
                        modifier = Modifier.fillMaxSize().padding(top = 72.dp),
                    )
                }
            }

        ItemTopBar(
            hasBackButton = true,
            hasHomeButton = true,
            onBackClick = { onAction(MovieAction.OnBackClick) },
            onHomeClick = { onAction(MovieAction.OnHomeClick) },
        )

        if (deleteServerDialogOpen) {
            state.movie?.let { movie ->
                DeleteServerFileDialog(
                    itemName = movie.name,
                    onDelete = {
                        deleteServerDialogOpen = false
                        onDeleteConfirmed()
                    },
                    onDismiss = { deleteServerDialogOpen = false },
                )
            }
        }

        if (editMetadataDialogOpen) {
            EditMetadataDialog(
                snapshot = editMetadataSnapshot,
                saving = editMetadataSaving,
                onSave = onSaveMetadata,
                onDismiss = onDismissEditMetadata,
            )
        }

        CinefinSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = paddingBottom),
        )
    }
}

/** 制作信息表内容：导演 / 编剧 / 类型 + 文件层信息（有元数据时才出现）。 */
@Composable
private fun movieInfoRows(movie: FindroidMovie, state: MovieState): List<Pair<String, String>> {
    val context = LocalContext.current
    return buildList {
        state.director?.let { add(stringResource(CoreR.string.director) to it.name) }
        if (state.writers.isNotEmpty()) {
            add(
                stringResource(CoreR.string.writers) to
                    state.writers.joinToString(" / ") { writer -> writer.name }
            )
        }
        if (movie.genres.isNotEmpty()) {
            add(stringResource(CoreR.string.genres) to movie.genres.joinToString(" / "))
        }
        communityRatingText(movie.communityRating)?.let { ratingText ->
            add(stringResource(CoreR.string.rating) to ratingText)
        }
        state.videoMetadata?.let { videoMetadata -> addAll(fileInfoRows(context, videoMetadata)) }
    }
}

/** 文件层信息：体积 / 视频 / 音轨 / 字幕。 */
@Composable
private fun fileInfoRows(
    context: Context,
    videoMetadata: VideoMetadata,
): List<Pair<String, String>> {
    return buildList {
        if (videoMetadata.size > 0) {
            add(
                stringResource(CoreR.string.size) to
                    Formatter.formatFileSize(context, videoMetadata.size)
            )
        }
        add(
            stringResource(CoreR.string.video) to
                listOf(
                        PlayerMediaInfoFormat.resolution(
                            videoMetadata.width,
                            videoMetadata.height,
                        ),
                        PlayerMediaInfoFormat.codec(videoMetadata.videoCodec),
                        PlayerMediaInfoFormat.bitrate(videoMetadata.videoBitrate),
                        PlayerMediaInfoFormat.frameRate(videoMetadata.frameRate),
                    )
                    .joinToString(" · ")
        )
        if (videoMetadata.audioTracks.isNotEmpty()) {
            add(stringResource(CoreR.string.audio) to videoMetadata.audioTracks.joinToString(" / "))
        }
        if (videoMetadata.subtitleTracks.isNotEmpty()) {
            add(
                stringResource(CoreR.string.subtitle) to
                    videoMetadata.subtitleTracks.joinToString(" / ")
            )
        }
    }
}

@PreviewScreenSizes
@Composable
private fun MovieScreenLayoutPreview() {
    CinefinTheme {
        MovieScreenLayout(
            state = MovieState(movie = dummyMovie, videoMetadata = dummyVideoMetadata),
            downloaderState = DownloaderState(),
            onAction = {},
            onDownloaderAction = {},
        )
    }
}
