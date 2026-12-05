package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinIconButton
import com.zhangwenkang.cinefin.core.presentation.components.CinefinMoreVertIcon
import com.zhangwenkang.cinefin.core.presentation.components.CinefinProgressVisuals
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinMotion
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.core.presentation.theme.auroraGradientBrush
import com.zhangwenkang.cinefin.music.R
import com.zhangwenkang.cinefin.music.data.MusicPlayMode
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsWindow
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import java.util.UUID
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

/**
 * 全屏播放页工具栏右侧「上下文菜单 ⋮」（W3-T18 · §4.5 单入口原则）。
 *
 * 收纳五键之外的功能：收藏 / 音效 / 桌面歌词 / 睡眠定时。分享占位按设计定稿 **不做**；菜单容器沿用音乐页既有 DropdownMenu
 * 口径（`surfaceContainerHighest` + `Card` 圆角 + 无阴影）。
 */
@Composable
internal fun PlayerContextMenu(
    meta: MusicSong?,
    lyricsOverlayEnabled: Boolean,
    onToggleFavorite: (MusicSong) -> Unit,
    onToggleLyricsOverlay: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEffects: () -> Unit = {},
) {
    val colors = LocalCinefinColors.current
    var expanded by remember { mutableStateOf(false) }
    Box {
        CinefinIconButton(onClick = { expanded = true }) { tint ->
            // 与曲目行尾部「⋮」同一口径（core 共享 24dp 图标，2.0.3 D Bug 6）。
            CinefinMoreVertIcon(contentDescription = "上下文菜单", tint = tint)
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            shape = CinefinShapes.Card,
            containerColor = colors.surfaceContainerHighest,
            tonalElevation = 0.dp,
            shadowElevation = 0.dp,
        ) {
            nowPlayingMenuActions(hasSongMeta = meta != null).forEach { action ->
                when (action) {
                    NowPlayingMenuAction.FAVORITE ->
                        PlayerContextMenuItem(
                            icon =
                                if (meta?.isFavorite == true) CoreR.drawable.ic_bookmark_filled
                                else CoreR.drawable.ic_bookmark,
                            label = if (meta?.isFavorite == true) "取消收藏" else "收藏",
                            onClick = {
                                expanded = false
                                meta?.let(onToggleFavorite)
                            },
                        )
                    NowPlayingMenuAction.EFFECTS ->
                        PlayerContextMenuItem(
                            icon = R.drawable.ic_music_equalizer,
                            label = "音效",
                            onClick = {
                                expanded = false
                                onOpenEffects()
                            },
                        )
                    NowPlayingMenuAction.LYRIC_OVERLAY ->
                        PlayerContextMenuItem(
                            icon = CoreR.drawable.ic_smartphone,
                            label = if (lyricsOverlayEnabled) "关闭桌面歌词" else "桌面歌词",
                            onClick = {
                                expanded = false
                                onToggleLyricsOverlay()
                            },
                        )
                    NowPlayingMenuAction.SLEEP_TIMER ->
                        PlayerContextMenuItem(
                            icon = R.drawable.ic_music_sleep,
                            label = "睡眠定时",
                            onClick = {
                                expanded = false
                                onOpenSleepTimer()
                            },
                        )
                }
            }
        }
    }
}

@Composable
private fun PlayerContextMenuItem(icon: Int, label: String, onClick: () -> Unit) {
    val colors = LocalCinefinColors.current
    DropdownMenuItem(
        text = {
            Text(
                text = label,
                style = CinefinType.BodyMedium,
                color = colors.onSurface,
            )
        },
        leadingIcon = {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        },
        onClick = onClick,
    )
}

/** 封面切歌转场键（MUSIC-41）：itemId 变化即一次 Crossfade，index 决定滑入方向。 */
private data class MusicCoverKey(
    val itemId: UUID,
    val index: Int,
    val thumbnailUri: String?,
    val title: String,
)

/**
 * 大封面（歌曲页仅展示，歌词入口由顶部页签与可点击预览承接）。
 *
 * W5-T3（MUSIC-41）：封面交叉淡化 `Crossfade(250)` + 新封面从切歌反侧滑入 14dp（下一首从右、上一首从左，`SpringControlIn`）；
 * W5-T3（MUSIC-46）：下拉收起时按拖幅 1 → 0.96 缩放、圆角 Card(20) → 32 线性插值——两者都在 `graphicsLayer`
 * 的绘制块里读进度，拖动逐帧只触发绘制，不整页重组。
 */
@Composable
internal fun TrackCover(item: PlayerItem, index: Int, size: Dp, imageUri: String?) {
    val colors = LocalCinefinColors.current
    val reduceMotion = CinefinMotion.reduceMotion()
    val pullProgressProvider: () -> Float = LocalMusicPullProgress.current
    val density = LocalDensity.current
    val slidePx = with(density) { MusicCoverSlideDp.dp.roundToPx() }
    val borderWidthPx = with(density) { 1.dp.toPx() }
    val key =
        remember(item.itemId, index, imageUri, item.name) {
            MusicCoverKey(item.itemId, index, imageUri, item.name)
        }
    Box(
        modifier =
            Modifier.size(size)
                .graphicsLayer {
                    val progress = pullProgressProvider()
                    scaleX = musicPullCoverScale(progress)
                    scaleY = scaleX
                    shape = RoundedCornerShape(musicPullCoverCornerDp(progress).dp)
                    clip = true
                }
                .background(colors.surfaceContainerHigh)
                .drawWithContent {
                    drawContent()
                    val radius = musicPullCoverCornerDp(pullProgressProvider()).dp.toPx()
                    val borderSize =
                        Size(this.size.width - borderWidthPx, this.size.height - borderWidthPx)
                    drawRoundRect(
                        color = colors.glassBorder,
                        topLeft = Offset(borderWidthPx / 2f, borderWidthPx / 2f),
                        size = borderSize,
                        cornerRadius = CornerRadius(radius - borderWidthPx / 2f),
                        style = Stroke(width = borderWidthPx),
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = key,
            transitionSpec = {
                if (reduceMotion) {
                    fadeIn(tween(CinefinMotion.ReducedMotionMillis)) togetherWith
                        fadeOut(tween(CinefinMotion.ReducedMotionMillis))
                } else {
                    val direction = if (targetState.index >= initialState.index) 1 else -1
                    (fadeIn(tween(MusicCoverCrossfadeMillis)) +
                        slideInHorizontally(CinefinMotion.SpringControlInOffset) {
                            direction * slidePx
                        }) togetherWith fadeOut(tween(MusicCoverCrossfadeMillis))
                }
            },
            label = "musicCoverCrossfade",
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) { cover ->
            if (cover.thumbnailUri == null) {
                Text(
                    text = cover.title.take(1),
                    style = CinefinType.DisplayMedium,
                    color = colors.onSurfaceVariant,
                )
            } else {
                AsyncImage(
                    model = cover.thumbnailUri,
                    contentDescription = cover.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}

/** 曲名 / 艺术家切歌转场键（MUSIC-41）。 */
private data class MusicTitleKey(
    val itemId: UUID,
    val title: String,
    val artist: String?,
    val album: String?,
    val transcoded: Boolean,
)

/**
 * 曲名 + 艺术家 / 专辑。
 *
 * W5-T3（MUSIC-41）：切歌时曲名 `fadeIn(150)` + 下滑 8dp 淡入，艺术家行再延迟 `Stagger`(40ms) 淡入。
 */
@Composable
internal fun TrackTitles(
    item: PlayerItem,
    meta: MusicSong?,
    compact: Boolean,
    onOpenArtist: ((String) -> Unit)? = null,
) {
    val reduceMotion = CinefinMotion.reduceMotion()
    val slidePx = with(LocalDensity.current) { MusicTitleSlideDp.dp.roundToPx() }
    val key =
        remember(item.itemId, item.name, meta?.artist, meta?.albumName, item.trackSource) {
            MusicTitleKey(
                itemId = item.itemId,
                title = item.name,
                artist = meta?.artist?.takeIf { it.isNotBlank() },
                album = meta?.albumName?.takeIf { it.isNotBlank() },
                transcoded = item.trackSource?.isTranscoded == true,
            )
        }
    AnimatedContent(
        targetState = key,
        transitionSpec = {
            if (reduceMotion) {
                fadeIn(tween(CinefinMotion.ReducedMotionMillis)) togetherWith
                    fadeOut(tween(CinefinMotion.ReducedMotionMillis))
            } else {
                (fadeIn(tween(MusicTitleFadeMillis)) +
                    slideInVertically(CinefinMotion.SpringControlInOffset) { slidePx }) togetherWith
                    fadeOut(tween(MusicTitleFadeMillis))
            }
        },
        label = "musicTitleChange",
    ) { title ->
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            TrackTitleText(key = title, compact = compact, onOpenArtist = onOpenArtist)
        }
    }
}

@Composable
private fun TrackTitleText(
    key: MusicTitleKey,
    compact: Boolean,
    onOpenArtist: ((String) -> Unit)?,
) {
    val colors = LocalCinefinColors.current
    val reduceMotion = CinefinMotion.reduceMotion()
    // 艺术家 / 副标题比曲名再晚 Stagger(40ms) 淡入（定稿二 §5）
    var subtitleShown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { subtitleShown = true }
    val subtitleAlpha by
        animateFloatAsState(
            targetValue = if (subtitleShown) 1f else 0f,
            animationSpec =
                if (reduceMotion) {
                    tween(CinefinMotion.ReducedMotionMillis)
                } else {
                    tween(MusicTitleFadeMillis, delayMillis = CinefinMotion.Stagger)
                },
            label = "musicArtistStagger",
        )
    Text(
        text = key.title,
        // 设计定稿一 §1：曲名 18sp / 500（紧凑横屏沿用旧档）
        style =
            if (compact) CinefinType.TitleLarge else CinefinType.TitleMedium.copy(fontSize = 18.sp),
        color = colors.onSurface,
        maxLines = if (compact) 1 else 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
    )
    if (compact) {
        val subtitle = listOfNotNull(key.artist, key.album).distinct().joinToString(" · ")
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(CinefinSpacing.Space1))
            Text(
                text = subtitle,
                style = CinefinType.BodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer { alpha = subtitleAlpha },
            )
        }
        return
    }
    if (key.artist != null || key.album != null) {
        Spacer(modifier = Modifier.height(CinefinSpacing.Space1))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            // W3-T18 · §4.5：整行占满可用宽，两段文字各分权重并省略，长标题不再重叠。
            modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = subtitleAlpha },
        ) {
            if (key.artist != null) {
                // 艺术家 15sp / 400，可点击跳艺术家详情（设计定稿一 §1）
                Text(
                    text = key.artist,
                    style = CinefinType.BodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier =
                        Modifier.weight(1f, fill = false)
                            .then(
                                if (onOpenArtist != null) {
                                    Modifier.clip(CinefinShapes.Button)
                                        .clickable { onOpenArtist(key.artist) }
                                        .padding(
                                            horizontal = CinefinSpacing.Space2,
                                            vertical = CinefinSpacing.Space1,
                                        )
                                } else {
                                    Modifier
                                }
                            ),
                )
            }
            if (key.artist != null && key.album != null) {
                Text(
                    text = "·",
                    style = CinefinType.BodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            if (key.album != null) {
                Text(
                    text = key.album,
                    style = CinefinType.BodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
            }
        }
    }
    // W5-T4 / MUSIC-03：非侵入式转码标注（曲目信息区一行小字，不占控件位）
    if (key.transcoded) {
        Spacer(modifier = Modifier.height(CinefinSpacing.Space1))
        Text(
            text = "转码中",
            style = CinefinType.MonoDataSmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer { alpha = subtitleAlpha },
        )
    }
}

/**
 * MUSIC-22 · 48dp 最小触控目标（可视仍 44dp 图标钮口径）。
 *
 * core 的 `CinefinIconButton` 可点区域就是内层 44dp（48dp 只是外层占位），本卡要求主传输三键与次级五键 ≥48dp 且 core
 * 不可改动，故在音乐模块内补这一层：视觉与 core Icon 变体同色阶（透明底 / `aurora1` 图标，按下 `aurora1`@12% 底 + `auroraInk` 图标）。core
 * 侧把 clickable 提到 48dp 后可删除本层。
 */
@Composable
internal fun PlayerIconButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier,
    content: @Composable (tint: Color) -> Unit,
) {
    val colors = LocalCinefinColors.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    // W3-T18 · §4.5：传输 / 功能键统一回极光（不再跟随封面取色）。
    val tint =
        when {
            !enabled -> colors.onSurfaceFaint.copy(alpha = colors.disabledAlpha)
            pressed -> colors.auroraInk
            else -> colors.aurora1
        }
    Box(
        modifier =
            modifier
                .size(48.dp)
                .clip(CinefinShapes.Button)
                .background(
                    if (pressed && enabled) {
                        colors.aurora1.copy(alpha = 0.12f)
                    } else {
                        Color.Transparent
                    }
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    enabled = enabled,
                    onClick = onClick,
                ),
        contentAlignment = Alignment.Center,
    ) {
        content(tint)
    }
}

private val COMPACT_PLAYER_HEIGHT = 620.dp

/** 宽屏分栏阈值（W5 T1 · 设计定稿一 §1：`maxWidth ≥ 840dp`）。 */
private val WIDE_PLAYER_WIDTH = 840.dp

/** 封面边长 = `min(可用宽 × 0.80, 360dp)`（MUSIC-20：占手机宽 78–82%）。 */
internal fun nowPlayingCoverSize(availableWidth: Dp): Dp = minOf(availableWidth * 0.80f, 360.dp)

/** 全屏播放页三种布局（W5 T1）：宽屏分栏 / 横屏手机紧凑两栏 / 常规单列。 */
internal enum class PlayerLayoutMode {
    Wide,
    Compact,
    Regular,
}

/**
 * 布局选择（纯函数）：矮屏（可用高 < 620dp，含 K60 横屏 411dp）一律保留紧凑两栏；否则宽 ≥ 840dp 走宽屏分栏，其余常规单列。
 *
 * 顺序有意如此：横屏手机宽 891dp 已越过 840dp 阈值，但按设计定稿一 §1「横屏手机保留现有紧凑两栏不动」必须先命中矮屏分支。
 */
internal fun playerLayoutMode(width: Dp, height: Dp): PlayerLayoutMode =
    when {
        height < COMPACT_PLAYER_HEIGHT -> PlayerLayoutMode.Compact
        width >= WIDE_PLAYER_WIDTH -> PlayerLayoutMode.Wide
        else -> PlayerLayoutMode.Regular
    }

/** 播放模式图标（C 组）：顺序 / 列表循环 / 单曲循环 / 随机 / 随机（当前居首）。 */
internal fun MusicPlayMode.iconRes(): Int =
    when (this) {
        MusicPlayMode.SEQUENTIAL -> R.drawable.ic_music_sequence
        MusicPlayMode.LIST_LOOP -> CoreR.drawable.ic_repeat
        MusicPlayMode.SINGLE_LOOP -> R.drawable.ic_music_repeat_one
        MusicPlayMode.SHUFFLE -> R.drawable.ic_music_shuffle
        // T5：Cinefin 图标族暂无「随机·当前居首」专用图标，复用随机图标并以 label 区分（交接说明已标注）。
        MusicPlayMode.SHUFFLE_CURRENT_FIRST -> R.drawable.ic_music_shuffle
    }

/** 歌曲页歌词预览：当前行 ±1；点击整块预览切换到歌词栏。 */
@Composable
internal fun LyricsPreview(
    window: LyricsWindow,
    message: String?,
    modifier: Modifier = Modifier,
    onOpenLyrics: (() -> Unit)? = null,
) {
    val colors = LocalCinefinColors.current
    Column(
        modifier =
            modifier
                .then(
                    if (onOpenLyrics != null) {
                        Modifier.clip(CinefinShapes.Button)
                            .clickable(onClick = onOpenLyrics)
                            .semantics { contentDescription = "歌词预览，打开歌词" }
                    } else {
                        Modifier
                    }
                )
                .padding(
                    horizontal = CinefinSpacing.Space4,
                    vertical = CinefinSpacing.Space1,
                ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val current = window.current
        if (current == null) {
            Text(
                text = message ?: "暂无歌词",
                style = CinefinType.BodyMedium,
                color = colors.aurora1,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        } else {
            window.previous?.let { previous ->
                Text(
                    text = previous,
                    style = CinefinType.BodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
            Text(
                text = current,
                style = CinefinType.TitleSmall.copy(fontSize = 17.sp),
                color = colors.aurora1,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            window.next?.let { next ->
                Text(
                    text = next,
                    style = CinefinType.BodySmall,
                    color = colors.onSurfaceVariant.copy(alpha = 0.82f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

/**
 * W5-T8（MUSIC-49）：进度区时间行。
 *
 * 缓冲中在当前位置前叠加 10dp 轻量指示；播放键保持「暂停」语义（缓冲不算暂停）。
 */
@Composable
internal fun PlaybackTimeRow(
    currentText: String,
    totalText: String,
    isBuffering: Boolean,
) {
    val colors = LocalCinefinColors.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (isBuffering) {
                CircularProgressIndicator(
                    modifier = Modifier.size(10.dp),
                    color = colors.onSurfaceVariant,
                    strokeWidth = 1.5.dp,
                )
                Spacer(modifier = Modifier.width(CinefinSpacing.Space1))
            }
            Text(
                text = currentText,
                style = CinefinType.MonoDataSmall,
                color = colors.onSurfaceVariant,
            )
        }
        Text(
            text = totalText,
            style = CinefinType.MonoDataSmall,
            color = colors.onSurfaceVariant,
        )
    }
}

/**
 * 波浪进度条（W5-T3 · MUSIC-21，替换 W24 的细轨道版）。
 *
 * 形态（定稿二 §4）：Canvas 正弦波——播放中振幅 3dp、波长 28dp、相位 1.5 周/s 向右流动；暂停 `tween(Fast)` 压平为直线；拖拽中拇指弹性放大 1 →
 * 1.35（`SpringOvershoot`）并在手指处按 48dp 半径的高斯权重局部隆起。拖拽气泡「正在跳转到 mm:ss」在拇指上方 12dp（玻璃 chip）。 松手 seek
 * 生效，拇指停在落点等真实播放位置追平后用 `SpringSnap` 回实际位；非拖拽位置更新走 `tween(Fast)`；减少动态时振幅恒 0 且不做弹性放大（气泡保留）。
 *
 * 整条 [CinefinProgressVisuals.TouchHeight] 触控带自消费手势（且先于父层下拉收起拿到事件），因此拖进度不会误触发收起 / 翻歌词。
 */
@Composable
internal fun MusicWaveProgressBar(
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    enabled: Boolean,
    isPlaying: Boolean,
    resetKey: Any,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    val reduceMotion = CinefinMotion.reduceMotion()
    val density = LocalDensity.current
    val span = (valueRange.endInclusive - valueRange.start).takeIf { it > 0f } ?: 1f
    val targetFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)
    // 显示位置：只在绘制块里读，逐帧变化不触发重组
    var displayFraction by remember { mutableFloatStateOf(targetFraction) }
    var lastResetKey by remember { mutableStateOf(resetKey) }
    var dragging by remember { mutableStateOf(false) }
    var settleTarget by remember { mutableStateOf<Float?>(null) }
    var barWidthPx by remember { mutableIntStateOf(0) }
    val alpha = if (enabled) 1f else CinefinProgressVisuals.DisabledAlpha

    LaunchedEffect(targetFraction, resetKey, dragging, settleTarget, reduceMotion) {
        if (dragging) return@LaunchedEffect
        val settle = settleTarget
        when {
            settle != null -> {
                // 拇指停在拖拽落点，等真实位置追平再 SpringSnap（定稿二 §4「松手 seek 生效」）
                if (musicSeekSettleReached(settle, targetFraction)) {
                    settleTarget = null
                    animate(
                        initialValue = displayFraction,
                        targetValue = targetFraction,
                        animationSpec = CinefinMotion.SpringSnap,
                    ) { v, _ ->
                        displayFraction = v
                    }
                }
            }
            resetKey != lastResetKey -> {
                // 切歌：thumb 归零后 SpringSnap 微过冲回实际位（定稿二 §5）
                lastResetKey = resetKey
                displayFraction = 0f
                if (reduceMotion) {
                    displayFraction = targetFraction
                } else {
                    animate(
                        initialValue = 0f,
                        targetValue = targetFraction,
                        animationSpec = CinefinMotion.SpringSnap,
                    ) { v, _ ->
                        displayFraction = v
                    }
                }
            }
            else ->
                animate(
                    initialValue = displayFraction,
                    targetValue = targetFraction,
                    animationSpec = tween(CinefinMotion.Fast, easing = CinefinMotion.Standard),
                ) { v, _ ->
                    displayFraction = v
                }
        }
    }
    // 落点等待超时兜底：位置流异常时不至于永远停在拖拽点
    LaunchedEffect(settleTarget) {
        val settle = settleTarget ?: return@LaunchedEffect
        delay(MusicSeekSettleTimeoutMillis)
        if (settleTarget == settle) {
            settleTarget = null
            animate(
                initialValue = displayFraction,
                targetValue = targetFraction,
                animationSpec = CinefinMotion.SpringSnap,
            ) { v, _ ->
                displayFraction = v
            }
        }
    }
    val amplitude by
        animateFloatAsState(
            targetValue = if (isPlaying && !reduceMotion) MusicWaveAmplitudeDp else 0f,
            animationSpec = tween(CinefinMotion.Fast),
            label = "musicWaveAmplitude",
        )
    val thumbScale by
        animateFloatAsState(
            targetValue = if (dragging && !reduceMotion) MusicWaveThumbDragScale else 1f,
            animationSpec = CinefinMotion.SpringOvershoot,
            label = "musicWaveThumb",
        )
    val infinitePhase = rememberInfiniteTransition(label = "musicWavePhase")
    val phaseFraction by
        infinitePhase.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec =
                infiniteRepeatable(
                    animation = tween(musicWavePeriodMillis(), easing = LinearEasing),
                    repeatMode = RepeatMode.Restart,
                ),
            label = "musicWavePhaseValue",
        )
    val wavePhase = if (isPlaying && !reduceMotion) phaseFraction else 0f

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(CinefinProgressVisuals.TouchHeight)
                .semantics {
                    contentDescription = "播放进度"
                    progressBarRangeInfo =
                        ProgressBarRangeInfo(value.coerceIn(valueRange), valueRange)
                    if (enabled) {
                        setProgress { position ->
                            onValueChange(position.coerceIn(valueRange))
                            onValueChangeFinished()
                            true
                        }
                    }
                }
                .onSizeChanged { barWidthPx = it.width }
    ) {
        Canvas(
            modifier =
                Modifier.fillMaxSize().pointerInput(enabled, valueRange, resetKey) {
                    if (!enabled) return@pointerInput
                    val thumbRadiusPx = CinefinProgressVisuals.ThumbRadius.toPx()
                    fun fractionAt(x: Float): Float =
                        musicSeekFraction(x, thumbRadiusPx, size.width - thumbRadiusPx)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        dragging = true
                        settleTarget = null
                        var released = fractionAt(down.position.x)
                        displayFraction = released
                        onValueChange(valueRange.start + released * span)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            released = fractionAt(change.position.x)
                            displayFraction = released
                            onValueChange(valueRange.start + released * span)
                        }
                        dragging = false
                        settleTarget = released
                        onValueChangeFinished()
                    }
                }
        ) {
            val thumbRadiusPx = CinefinProgressVisuals.ThumbRadius.toPx()
            val trackHeightPx = CinefinProgressVisuals.TrackHeight.toPx()
            val centerY = size.height / 2f
            val startX = thumbRadiusPx
            val endX = size.width - thumbRadiusPx
            val thumbX = musicThumbX(size.width, thumbRadiusPx, displayFraction)
            if (endX <= startX) return@Canvas
            // 未播放段：细直线
            drawLine(
                color = colors.onSurface.copy(alpha = 0.12f * alpha),
                start = Offset(startX, centerY),
                end = Offset(endX, centerY),
                strokeWidth = trackHeightPx,
                cap = StrokeCap.Round,
            )
            // 已播放段：正弦波（暂停 / 减少动态时振幅为 0，压平成直线）
            if (thumbX > startX) {
                val densityScale = density.density
                val bulgeCenterDp = if (dragging) (thumbX - startX) / densityScale else null
                val wave = Path()
                wave.moveTo(
                    startX,
                    centerY +
                        musicWaveOffsetDp(
                                distanceDp = 0f,
                                phaseCycles = wavePhase,
                                amplitudeDp = amplitude,
                                bulgeCenterDp = bulgeCenterDp,
                            )
                            .dp
                            .toPx(),
                )
                val stepPx = 2.dp.toPx()
                var x = startX
                while (x < thumbX) {
                    x = (x + stepPx).coerceAtMost(thumbX)
                    val distanceDp = (x - startX) / densityScale
                    wave.lineTo(
                        x,
                        centerY +
                            musicWaveOffsetDp(
                                    distanceDp = distanceDp,
                                    phaseCycles = wavePhase,
                                    amplitudeDp = amplitude,
                                    bulgeCenterDp = bulgeCenterDp,
                                )
                                .dp
                                .toPx(),
                    )
                }
                // W3-T18 · §4.5：进度一律极光渐变（不再跟随封面取色）。
                drawPath(
                    path = wave,
                    brush = auroraGradientBrush(colors, size),
                    alpha = alpha,
                    style = Stroke(width = trackHeightPx, cap = StrokeCap.Round),
                )
            }
            // 发光拖点 + 拇指（拖拽弹性放大）
            val glowRadius = thumbRadiusPx * CinefinProgressVisuals.GlowScale * thumbScale
            drawCircle(
                brush =
                    Brush.radialGradient(
                        colors =
                            listOf(
                                colors.aurora1.copy(
                                    alpha = CinefinProgressVisuals.GlowAlpha * alpha
                                ),
                                Color.Transparent,
                            ),
                        center = Offset(thumbX, centerY),
                        radius = glowRadius,
                    ),
                radius = glowRadius,
                center = Offset(thumbX, centerY),
            )
            drawCircle(
                color = Color.White.copy(alpha = alpha),
                radius = thumbRadiusPx * thumbScale,
                center = Offset(thumbX, centerY),
            )
        }
        if (dragging) {
            // 拖拽气泡：拇指上方 12dp，玻璃 chip（colors.glass + glassBorder + Xs）
            val bubbleGapPx = with(density) { MusicSeekBubbleGapDp.dp.toPx() }
            val thumbRadiusPx = with(density) { CinefinProgressVisuals.ThumbRadius.toPx() }
            Text(
                text = musicSeekBubbleText(value.roundToLong()),
                style = CinefinType.LabelMedium,
                color = colors.onSurface,
                maxLines = 1,
                modifier =
                    Modifier.graphicsLayer {
                            val thumbX =
                                musicThumbX(barWidthPx.toFloat(), thumbRadiusPx, displayFraction)
                            translationX = thumbX - size.width / 2f
                            translationY = -size.height - bubbleGapPx
                        }
                        .clip(CinefinShapes.Xs)
                        .background(colors.glass)
                        .border(1.dp, colors.glassBorder, CinefinShapes.Xs)
                        .padding(
                            horizontal = CinefinSpacing.Space2,
                            vertical = CinefinSpacing.Space1,
                        ),
            )
        }
    }
}

/** Jellyfin runtimeTicks → 毫秒（1 tick = 100 ns）。 */
internal const val TICKS_PER_MS = 10_000L
