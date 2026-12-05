package com.zhangwenkang.cinefin.music.presentation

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinIconButton
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinMotion
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.music.data.MusicPlayMode
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsDisplayLanguage
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsFontScale
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsLineSpacing
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsPresenter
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
    var lyricsEntryToken by rememberSaveable { mutableLongStateOf(0L) }
    val totalMs = durationMs.takeIf { it > 0L } ?: (meta?.runtimeTicks?.div(TICKS_PER_MS) ?: 0L)
    val currentMs = if (isRestored) item.playbackPosition else positionMs
    var dragValue by remember(item.itemId) { mutableStateOf<Float?>(null) }

    LaunchedEffect(selectedTab) { if (selectedTab == NowPlayingTab.LYRICS) lyricsEntryToken += 1L }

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
                lyricsOverlayEnabled = lyricsOverlayEnabled,
                onSelectTab = ::selectTab,
                onClose = onClose,
                onToggleFavorite = onToggleFavorite,
                onToggleLyricsOverlay = onToggleLyricsOverlay,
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
                            lyricsState = lyricsState,
                            meta = meta,
                            onOpenArtist = onOpenArtist,
                            onOpenLyrics = { selectTab(NowPlayingTab.LYRICS) },
                        )
                    NowPlayingTab.LYRICS ->
                        MusicLyricsPage(
                            state = lyricsState,
                            entryToken = lyricsEntryToken,
                            onSelectLanguage = onSelectLyricsLanguage,
                            onToggleBilingual = onToggleLyricsBilingual,
                            onToggleFollow = onToggleLyricsFollow,
                            onSelectFontScale = onSelectLyricsFontScale,
                            onSelectLineSpacing = onSelectLyricsLineSpacing,
                            onSelectAlignment = onSelectLyricsAlignment,
                            onLineClick = onSeekLyricLine,
                        )
                }
            }
            SharedPlaybackControls(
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
    }
}

@Composable
private fun NowPlayingTopBar(
    selectedTab: NowPlayingTab,
    meta: MusicSong?,
    lyricsOverlayEnabled: Boolean,
    onSelectTab: (NowPlayingTab) -> Unit,
    onClose: () -> Unit,
    onToggleFavorite: (MusicSong) -> Unit,
    onToggleLyricsOverlay: () -> Unit,
    onOpenEffects: () -> Unit,
    onOpenSleepTimer: () -> Unit,
) {
    Box(
        modifier =
            Modifier.fillMaxWidth()
                .height(NOW_PLAYING_TOP_BAR_HEIGHT)
                .padding(horizontal = CinefinSpacing.Space2)
    ) {
        NowPlayingTabBar(
            selectedTab = selectedTab,
            onSelectTab = onSelectTab,
            modifier = Modifier.align(Alignment.Center),
        )
        Row(
            modifier = Modifier.align(Alignment.CenterEnd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PlayerContextMenu(
                meta = meta,
                lyricsOverlayEnabled = lyricsOverlayEnabled,
                onToggleFavorite = onToggleFavorite,
                onToggleLyricsOverlay = onToggleLyricsOverlay,
                onOpenSleepTimer = onOpenSleepTimer,
                onOpenEffects = onOpenEffects,
            )
            CinefinIconButton(onClick = onClose) { tint ->
                Icon(
                    painter = painterResource(CoreR.drawable.ic_chevron_down),
                    contentDescription = "收起播放器",
                    tint = tint,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Composable
private fun NowPlayingTabBar(
    selectedTab: NowPlayingTab,
    onSelectTab: (NowPlayingTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    Row(
        modifier =
            modifier
                .clip(CinefinShapes.Button)
                .background(colors.surfaceContainerHigh)
                .padding(2.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        NowPlayingTab.entries.forEach { tab ->
            val selected = tab == selectedTab
            Box(
                modifier =
                    Modifier.widthIn(min = 68.dp)
                        .height(48.dp)
                        .clip(CinefinShapes.Button)
                        .background(
                            if (selected) colors.surfaceContainerHighest else Color.Transparent
                        )
                        .selectable(
                            selected = selected,
                            role = Role.Tab,
                            onClick = { onSelectTab(tab) },
                        )
                        .padding(horizontal = CinefinSpacing.Space3),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tab.label,
                    style = CinefinType.LabelLarge,
                    color = if (selected) colors.aurora1 else colors.onSurfaceVariant,
                    maxLines = 1,
                )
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
) {
    val item = queue.currentItem ?: return
    val lyricsWindow = LyricsPresenter.window(lyricsState.rows, lyricsState.activeIndex)
    BoxWithConstraints(
        modifier =
            Modifier.fillMaxSize()
                .padding(horizontal = CinefinSpacing.Space5, vertical = CinefinSpacing.Space2)
    ) {
        when (playerLayoutMode(maxWidth, maxHeight)) {
            PlayerLayoutMode.Compact -> {
                val cover =
                    minOf(maxWidth * 0.30f, maxHeight * 0.82f, NOW_PLAYING_COMPACT_COVER_MAX)
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TrackCover(
                        item = item,
                        index = queue.currentIndex,
                        size = cover,
                        imageUri = meta?.imageUri ?: item.thumbnailUri,
                    )
                    Spacer(modifier = Modifier.width(CinefinSpacing.Space5))
                    Column(
                        modifier =
                            Modifier.weight(1f).fillMaxSize().verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        TrackTitles(
                            item = item,
                            meta = meta,
                            compact = true,
                            onOpenArtist = onOpenArtist,
                        )
                        Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
                        LyricsPreview(
                            window = lyricsWindow,
                            message = lyricsState.message,
                            modifier = Modifier.fillMaxWidth(),
                            onOpenLyrics = onOpenLyrics,
                        )
                    }
                }
            }
            PlayerLayoutMode.Wide -> {
                val cover = minOf(maxWidth * 0.34f, maxHeight * 0.72f, NOW_PLAYING_WIDE_COVER_MAX)
                Row(
                    modifier =
                        Modifier.widthIn(max = NOW_PLAYING_WIDE_CONTENT_MAX)
                            .fillMaxWidth()
                            .fillMaxHeight()
                            .align(Alignment.Center),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    TrackCover(
                        item = item,
                        index = queue.currentIndex,
                        size = cover,
                        imageUri = meta?.imageUri ?: item.thumbnailUri,
                    )
                    Spacer(modifier = Modifier.width(CinefinSpacing.Space8))
                    Column(
                        modifier =
                            Modifier.weight(1f)
                                .heightIn(max = this@BoxWithConstraints.maxHeight)
                                .verticalScroll(rememberScrollState()),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        TrackTitles(
                            item = item,
                            meta = meta,
                            compact = false,
                            onOpenArtist = onOpenArtist,
                        )
                        Spacer(modifier = Modifier.height(CinefinSpacing.Space4))
                        LyricsPreview(
                            window = lyricsWindow,
                            message = lyricsState.message,
                            modifier = Modifier.fillMaxWidth(),
                            onOpenLyrics = onOpenLyrics,
                        )
                    }
                }
            }
            PlayerLayoutMode.Regular -> {
                val cover =
                    minOf(
                        nowPlayingCoverSize(maxWidth),
                        maxHeight * 0.62f,
                        NOW_PLAYING_REGULAR_COVER_MAX,
                    )
                Column(
                    modifier =
                        Modifier.fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .heightIn(min = maxHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    TrackCover(
                        item = item,
                        index = queue.currentIndex,
                        size = cover,
                        imageUri = meta?.imageUri ?: item.thumbnailUri,
                    )
                    Spacer(modifier = Modifier.height(CinefinSpacing.Space4))
                    TrackTitles(
                        item = item,
                        meta = meta,
                        compact = false,
                        onOpenArtist = onOpenArtist,
                    )
                    Spacer(modifier = Modifier.height(CinefinSpacing.Space4))
                    LyricsPreview(
                        window = lyricsWindow,
                        message = lyricsState.message,
                        modifier = Modifier.fillMaxWidth(),
                        onOpenLyrics = onOpenLyrics,
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedPlaybackControls(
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
        MusicWaveProgressBar(
            value = value,
            valueRange = valueRange,
            enabled = enabled,
            isPlaying = isPlaying,
            resetKey = resetKey,
            onValueChange = onSeekChange,
            onValueChangeFinished = onSeekFinished,
            modifier = Modifier.fillMaxWidth(),
        )
        PlaybackTimeRow(
            currentText = currentText,
            totalText = totalText,
            isBuffering = isBuffering,
        )
        Row(
            modifier = Modifier.fillMaxWidth().height(NOW_PLAYING_CONTROL_ROW_HEIGHT),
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
private val NOW_PLAYING_PRIMARY_BUTTON_SIZE = 52.dp
private val NOW_PLAYING_COMPACT_COVER_MAX = 180.dp
private val NOW_PLAYING_WIDE_COVER_MAX = 360.dp
private val NOW_PLAYING_REGULAR_COVER_MAX = 360.dp
private val NOW_PLAYING_WIDE_CONTENT_MAX = 920.dp
