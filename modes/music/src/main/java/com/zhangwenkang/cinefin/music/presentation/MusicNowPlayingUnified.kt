package com.zhangwenkang.cinefin.music.presentation

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinMotion
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.music.data.MusicPlayMode
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsDisplayLanguage
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsFontScale
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsLineSpacing
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import kotlin.math.roundToLong
import kotlinx.coroutines.launch

/** 全屏播放器的两个固定栏位；切歌不会改变当前栏。 */
internal enum class NowPlayingTab(val label: String) {
    SONGS("歌曲"),
    LYRICS("歌词");

    companion object {
        fun fromIndex(index: Int): NowPlayingTab = entries[index.coerceIn(0, entries.lastIndex)]
    }
}

internal fun nowPlayingTabIndex(tab: NowPlayingTab): Int = tab.ordinal

/**
 * 统一全屏播放器：顶栏双页签、横滑内容、共享进度和单排五键控制。
 *
 * 页签状态只由 Pager 保存，不绑定当前曲目；切歌时停留在歌曲或歌词栏。
 */
@Composable
fun MusicNowPlayingScreen(
    queue: MusicQueue,
    lyricsState: MusicModeViewModel.LyricsUiState,
    isPlaying: Boolean,
    isBuffering: Boolean = false,
    isRestored: Boolean,
    positionMs: Long,
    durationMs: Long,
    meta: MusicSong?,
    playMode: MusicPlayMode,
    lyricsOverlayEnabled: Boolean,
    onClose: () -> Unit,
    onPlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleLyricsOverlay: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenArtist: (String) -> Unit,
    onToggleFavorite: (MusicSong) -> Unit,
    onSelectLyricsLanguage: (LyricsDisplayLanguage) -> Unit,
    onToggleLyricsBilingual: () -> Unit,
    onToggleLyricsFollow: () -> Unit,
    onSelectLyricsFontScale: (LyricsFontScale) -> Unit,
    onSelectLyricsLineSpacing: (LyricsLineSpacing) -> Unit,
    onSelectLyricsAlignment: (LyricsAlignment) -> Unit,
    onSeekLyricLine: (Long) -> Unit,
) {
    val item = queue.currentItem ?: return
    val colors = LocalCinefinColors.current
    val reduceMotion = CinefinMotion.reduceMotion()
    val pagerState = rememberPagerState(pageCount = { NowPlayingTab.entries.size })
    val selectedTab by remember {
        derivedStateOf { NowPlayingTab.fromIndex(pagerState.currentPage) }
    }
    val scope = rememberCoroutineScope()
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var songFollow by
        key(item.itemId) {
            rememberSaveable(stateSaver = lyricsFollowSaver) {
                mutableStateOf(LyricsFollowUiState())
            }
        }
    var lyricsFollow by
        key(item.itemId) {
            rememberSaveable(stateSaver = lyricsFollowSaver) {
                mutableStateOf(LyricsFollowUiState())
            }
        }
    fun updateFollow(tab: NowPlayingTab, state: LyricsFollowUiState) {
        when (tab) {
            NowPlayingTab.SONGS -> songFollow = state
            NowPlayingTab.LYRICS -> lyricsFollow = state
        }
    }

    val activeFollow = if (selectedTab == NowPlayingTab.SONGS) songFollow else lyricsFollow
    val lyricsPageState =
        lyricsState.copy(
            text =
                lyricsState.text.withAlignment(
                    lyricsState.text.resolveAlignment(LyricsAlignment.CENTER)
                )
        )
    val totalMs = durationMs.takeIf { it > 0L } ?: (meta?.runtimeTicks?.div(TICKS_PER_MS) ?: 0L)
    val currentMs = if (isRestored) item.playbackPosition else positionMs
    var dragValue by remember(item.itemId, selectedTab) { mutableStateOf<Float?>(null) }

    val fullLyrics: @Composable (NowPlayingTab, LyricsFollowUiState) -> Unit = { tab, follow ->
        key(item.itemId) {
            MusicLyricsPage(
                state = lyricsPageState,
                followState = follow,
                onFollowStateChange = { updateFollow(tab, it) },
                onLineClick = onSeekLyricLine,
            )
        }
    }

    fun selectTab(tab: NowPlayingTab) {
        val target = nowPlayingTabIndex(tab)
        if (pagerState.currentPage == target) return
        scope.launch {
            if (reduceMotion) {
                pagerState.scrollToPage(target)
            } else {
                pagerState.animateScrollToPage(target)
            }
        }
    }

    BackHandler(onBack = onClose)

    Box(modifier = Modifier.fillMaxSize().background(colors.surface).safeDrawingPadding()) {
        Column(modifier = Modifier.fillMaxSize()) {
            NowPlayingTopBar(
                selectedTab = selectedTab,
                meta = meta,
                onSelectTab = ::selectTab,
                onClose = onClose,
                onOpenLyricsSettings = { settingsOpen = true },
                onToggleFavorite = onToggleFavorite,
                onOpenEffects = onOpenEffects,
                onOpenSleepTimer = onOpenSleepTimer,
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { page ->
                when (NowPlayingTab.fromIndex(page)) {
                    NowPlayingTab.SONGS ->
                        SongTabContent(
                            queue = queue,
                            lyricsState = lyricsPageState,
                            meta = meta,
                            onOpenArtist = onOpenArtist,
                            onOpenLyrics = { selectTab(NowPlayingTab.LYRICS) },
                            landscapeLyrics =
                                if (landscape) {
                                    { fullLyrics(NowPlayingTab.SONGS, songFollow) }
                                } else {
                                    null
                                },
                        )
                    NowPlayingTab.LYRICS -> fullLyrics(NowPlayingTab.LYRICS, lyricsFollow)
                }
            }
            SharedPlaybackControls(
                showProgress = selectedTab == NowPlayingTab.SONGS,
                value = dragValue ?: currentMs.toFloat(),
                valueRange = 0f..totalMs.coerceAtLeast(1L).toFloat(),
                enabled = totalMs > 0L && !isRestored,
                isBuffering = isBuffering,
                isPlaying = isPlaying,
                playMode = playMode,
                currentText = formatPositionMs(dragValue?.roundToLong() ?: currentMs),
                totalText = if (totalMs > 0L) formatPositionMs(totalMs) else "--:--",
                resetKey = item.itemId,
                onSeekChange = { dragValue = it },
                onSeekFinished = {
                    dragValue?.let { onSeek(it.roundToLong()) }
                    dragValue = null
                },
                onCyclePlayMode = onCyclePlayMode,
                onPrevious = onPrevious,
                onPlayPause = onPlayPause,
                onNext = onNext,
                onOpenQueue = onOpenQueue,
            )
        }
        if (settingsOpen) {
            LyricsDisplaySettingsSheet(
                state = lyricsPageState,
                followPausedByUser = lyricsPageState.display.follow && activeFollow.manualPause,
                lyricsOverlayEnabled = lyricsOverlayEnabled,
                onToggleLyricsOverlay = onToggleLyricsOverlay,
                onDismiss = { settingsOpen = false },
                onSelectLanguage = onSelectLyricsLanguage,
                onToggleBilingual = onToggleLyricsBilingual,
                onToggleFollow = {
                    if (!lyricsPageState.display.follow) {
                        updateFollow(selectedTab, activeFollow.copy(manualPause = false))
                    }
                    onToggleLyricsFollow()
                },
                onContinueFollow = {
                    updateFollow(selectedTab, activeFollow.copy(manualPause = false))
                },
                onSelectFontScale = onSelectLyricsFontScale,
                onSelectLineSpacing = onSelectLyricsLineSpacing,
                onSelectAlignment = onSelectLyricsAlignment,
            )
        }
    }
}

private val lyricsFollowSaver =
    Saver<LyricsFollowUiState, Boolean>(
        save = { it.manualPause },
        restore = { LyricsFollowUiState(manualPause = it) },
    )

@Composable
private fun NowPlayingTopBar(
    selectedTab: NowPlayingTab,
    meta: MusicSong?,
    onSelectTab: (NowPlayingTab) -> Unit,
    onClose: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onToggleFavorite: (MusicSong) -> Unit,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .height(NOW_PLAYING_TOP_BAR_HEIGHT)
                .padding(horizontal = CinefinSpacing.Space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.width(48.dp)) {
            PlayerIconButton(onClick = onClose) { tint ->
                Icon(
                    painter = painterResource(CoreR.drawable.ic_chevron_down),
                    contentDescription = "收起播放器",
                    tint = tint,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
            NowPlayingTabBar(selectedTab = selectedTab, onSelectTab = onSelectTab)
        }
        Box(modifier = Modifier.width(48.dp), contentAlignment = Alignment.CenterEnd) {
            PlayerContextMenu(
                meta = meta,
                onToggleFavorite = onToggleFavorite,
                onOpenLyricsSettings = onOpenLyricsSettings,
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenEffects = onOpenEffects,
            )
        }
    }
}

@Composable
private fun NowPlayingTabBar(selectedTab: NowPlayingTab, onSelectTab: (NowPlayingTab) -> Unit) {
    val colors = LocalCinefinColors.current
    Row(modifier = Modifier.widthIn(max = 160.dp).fillMaxWidth()) {
        NowPlayingTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Box(
                modifier =
                    Modifier.weight(1f)
                        .height(48.dp)
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    style = CinefinType.LabelLarge,
                    color = if (selected) colors.aurora1 else colors.onSurfaceVariant,
                    fontWeight = if (selected) FontWeight.SemiBold else null,
                    maxLines = 1,
                )
                if (selected) {
                    Spacer(
                        modifier =
                            Modifier.align(Alignment.BottomCenter)
                                .padding(bottom = CinefinSpacing.Space1)
                                .size(width = 28.dp, height = 2.dp)
                                .background(colors.aurora1, CircleShape)
                    )
                }
            }
        }
    }
}

@Composable
private fun SongTabContent(
    queue: MusicQueue,
    lyricsState: MusicModeViewModel.LyricsUiState,
    meta: MusicSong?,
    onOpenArtist: (String) -> Unit,
    onOpenLyrics: () -> Unit,
    landscapeLyrics: (@Composable () -> Unit)?,
) {
    val item = queue.currentItem ?: return
    BoxWithConstraints(
        modifier =
            Modifier.fillMaxSize()
                .padding(horizontal = CinefinSpacing.Space5, vertical = CinefinSpacing.Space2)
    ) {
        val layout = playerLayoutMode(maxWidth, maxHeight)
        if (landscapeLyrics == null) {
            Column(
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .widthIn(max = NOW_PLAYING_PORTRAIT_CONTENT_MAX)
                        .fillMaxSize()
            ) {
                TrackTitles(
                    item = item,
                    meta = meta,
                    compact = false,
                    onOpenArtist = onOpenArtist,
                    centered = true,
                )
                Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
                BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val cover = minOf(maxWidth, maxHeight * 0.76f, NOW_PLAYING_REGULAR_COVER_MAX)
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        TrackCover(
                            item = item,
                            index = queue.currentIndex,
                            size = cover,
                            imageUri = meta?.imageUri ?: item.thumbnailUri,
                        )
                        Spacer(modifier = Modifier.height(CinefinSpacing.Space3))
                        LyricsPreview(
                            state = lyricsState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            onOpenLyrics = onOpenLyrics,
                        )
                    }
                }
            }
        } else {
            val compact = layout != PlayerLayoutMode.Wide
            val trackWidth =
                minOf(
                    maxWidth * if (compact) 0.36f else 0.34f,
                    if (compact) NOW_PLAYING_COMPACT_COVER_MAX else NOW_PLAYING_WIDE_COVER_MAX,
                )
            Row(
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .widthIn(max = NOW_PLAYING_WIDE_CONTENT_MAX)
                        .fillMaxSize(),
                horizontalArrangement =
                    Arrangement.spacedBy(
                        if (compact) CinefinSpacing.Space5 else CinefinSpacing.Space8
                    ),
            ) {
                Column(modifier = Modifier.width(trackWidth).fillMaxHeight()) {
                    TrackTitles(
                        item = item,
                        meta = meta,
                        compact = compact,
                        onOpenArtist = onOpenArtist,
                    )
                    Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
                    BoxWithConstraints(modifier = Modifier.weight(1f).fillMaxWidth()) {
                        TrackCover(
                            item = item,
                            index = queue.currentIndex,
                            size = minOf(maxWidth, maxHeight),
                            imageUri = meta?.imageUri ?: item.thumbnailUri,
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) { landscapeLyrics() }
            }
        }
    }
}

@Composable
private fun SharedPlaybackControls(
    showProgress: Boolean,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    isBuffering: Boolean,
    isPlaying: Boolean,
    playMode: MusicPlayMode,
    currentText: String,
    totalText: String,
    resetKey: Any,
    onSeekChange: (Float) -> Unit,
    onSeekFinished: () -> Unit,
    onCyclePlayMode: () -> Unit,
    onPrevious: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    start = CinefinSpacing.Space4,
                    end = CinefinSpacing.Space4,
                    top = CinefinSpacing.Space1,
                    bottom = CinefinSpacing.Space2,
                )
    ) {
        if (showProgress) {
            val progress: @Composable (Modifier) -> Unit = { modifier ->
                MusicWaveProgressBar(
                    value = value,
                    valueRange = valueRange,
                    enabled = enabled,
                    isPlaying = isPlaying,
                    resetKey = resetKey,
                    onValueChange = onSeekChange,
                    onValueChangeFinished = onSeekFinished,
                    modifier = modifier,
                )
            }
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                if (maxWidth >= NOW_PLAYING_INLINE_TIME_MIN_WIDTH) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        progress(Modifier.weight(1f))
                        PlaybackTimeRow(currentText, totalText, isBuffering, inline = true)
                    }
                } else {
                    Column {
                        progress(Modifier.fillMaxWidth())
                        PlaybackTimeRow(currentText, totalText, isBuffering)
                    }
                }
            }
        }
        Row(
            modifier =
                Modifier.align(Alignment.CenterHorizontally)
                    .widthIn(max = NOW_PLAYING_CONTROLS_MAX_WIDTH)
                    .fillMaxWidth()
                    .height(NOW_PLAYING_CONTROL_ROW_HEIGHT),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            nowPlayingControlActions().forEach { action ->
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    when (action) {
                        NowPlayingControlAction.PLAY_MODE ->
                            PlayerIconButton(onClick = onCyclePlayMode) { tint ->
                                Icon(
                                    painter = painterResource(playMode.iconRes()),
                                    contentDescription = "播放模式：${playMode.label}，单击切换",
                                    tint = tint,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                        NowPlayingControlAction.PREVIOUS ->
                            PlayerIconButton(onClick = onPrevious) { tint ->
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_skip_back),
                                    contentDescription = "上一曲",
                                    tint = tint,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        NowPlayingControlAction.PLAY_PAUSE ->
                            OutlinedPlayPauseButton(
                                isPlaying = isPlaying,
                                onClick = onPlayPause,
                            )
                        NowPlayingControlAction.NEXT ->
                            PlayerIconButton(onClick = onNext) { tint ->
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_skip_forward),
                                    contentDescription = "下一曲",
                                    tint = tint,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        NowPlayingControlAction.QUEUE ->
                            PlayerIconButton(onClick = onOpenQueue) { tint ->
                                Icon(
                                    painter = painterResource(CoreR.drawable.ic_playlist),
                                    contentDescription = "播放队列",
                                    tint = tint,
                                    modifier = Modifier.size(24.dp),
                                )
                            }
                    }
                }
            }
        }
    }
}

@Composable
private fun OutlinedPlayPauseButton(isPlaying: Boolean, onClick: () -> Unit) {
    val colors = LocalCinefinColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pulse = rememberPlayPulseScale(isPlaying)
    Box(
        modifier =
            Modifier.size(NOW_PLAYING_PRIMARY_BUTTON_SIZE)
                .graphicsLayer {
                    scaleX = pulse.value
                    scaleY = pulse.value
                }
                .clip(CircleShape)
                .background(if (pressed) colors.aurora1.copy(alpha = 0.12f) else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (pressed) colors.auroraInk else colors.aurora1,
                    shape = CircleShape,
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onClick,
                )
                .semantics { contentDescription = if (isPlaying) "暂停" else "播放" },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter =
                painterResource(if (isPlaying) CoreR.drawable.ic_pause else CoreR.drawable.ic_play),
            contentDescription = null,
            tint = if (pressed) colors.auroraInk else colors.aurora1,
            modifier = Modifier.size(28.dp),
        )
    }
}

private val NOW_PLAYING_TOP_BAR_HEIGHT = 56.dp
private val NOW_PLAYING_CONTROL_ROW_HEIGHT = 56.dp
private val NOW_PLAYING_CONTROLS_MAX_WIDTH = 500.dp
private val NOW_PLAYING_INLINE_TIME_MIN_WIDTH = 720.dp
private val NOW_PLAYING_PRIMARY_BUTTON_SIZE = 52.dp
private val NOW_PLAYING_COMPACT_COVER_MAX = 220.dp
private val NOW_PLAYING_WIDE_COVER_MAX = 360.dp
private val NOW_PLAYING_REGULAR_COVER_MAX = 360.dp
private val NOW_PLAYING_WIDE_CONTENT_MAX = 920.dp
private val NOW_PLAYING_PORTRAIT_CONTENT_MAX = 520.dp
