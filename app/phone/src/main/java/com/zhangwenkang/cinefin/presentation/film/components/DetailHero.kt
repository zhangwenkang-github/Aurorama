package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import com.zhangwenkang.cinefin.core.presentation.components.cinefinClickable
import com.zhangwenkang.cinefin.core.presentation.components.navSelectedContent
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.presentation.utils.rememberPageGutter
import com.zhangwenkang.cinefin.presentation.utils.rememberSafePadding
import kotlin.math.floor

/**
 * W66 视频详情页统一头图（用户 2026-10-04 拍板：统一到「节目页」版式）。
 *
 * 电影 / 节目 / 季 / 剧集四页共用同一套结构：
 * - 竖屏（<840dp）：海报（[detailHeroPosterWidthDp]，96–120dp 随宽度自适应）+ 眉标 / 标题 / 元信息 + 动作排，全部在头图内底排；
 * - 平板（≥840dp）：海报 216dp（与既有 Show / Movie expanded 一致），动作排放在头图下方独立底板；
 * - 头图高度收敛为 [detailHeroMinHeightDp]（≥840dp 400dp / 竖屏 300dp，内容更高时由内容撑高）。
 */
@Composable
fun DetailHero(
    item: FindroidItem,
    scrollState: ScrollState,
    eyebrow: String?,
    title: String,
    originalTitle: String? = null,
    meta: String? = null,
    /** W66b：竖屏眉标（只留类型，去掉与元信息重复的年份）；默认与 [eyebrow] 相同。 */
    heroEyebrow: String? = eyebrow,
    downloadBadge: DownloadBadgeInfo = DownloadBadgeInfo(),
    /** W76-Q1：眉标点击（剧集页「前往所属季」入口）。默认 null = 与 W66 一致的纯文本眉标，既有页面零变化； 非空时眉标追加 `›` 并整块可点。 */
    onEyebrowClick: (() -> Unit)? = null,
    /** W66b：`heroLayout = true` 时页面把动作排换成 hero 键布局（`ItemButtonsBar(heroLayout = ...)`）。 */
    actions: @Composable ColumnScope.(heroLayout: Boolean) -> Unit,
) {
    val expanded = rememberDetailHeroExpanded()
    if (expanded) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ItemHeader(
                item = item,
                scrollState = scrollState,
                height = detailHeroMinHeight(expanded = true),
            ) {
                DetailHeroExpandedForeground(
                    item = item,
                    eyebrow = eyebrow,
                    title = title,
                    originalTitle = originalTitle,
                    meta = meta,
                    downloadBadge = downloadBadge,
                    onEyebrowClick = onEyebrowClick,
                )
            }
            DetailHeroExpandedActions(actions)
        }
    } else {
        DetailHeroCompactForeground(
            item = item,
            scrollState = scrollState,
            heroEyebrow = heroEyebrow,
            title = title,
            originalTitle = originalTitle,
            meta = meta,
            downloadBadge = downloadBadge,
            onEyebrowClick = onEyebrowClick,
            actions = actions,
        )
    }
}

/** [DetailHero] 的 LazyListState 版本（季详情页用 LazyColumn，滚动视差需要同一列表状态）。 */
@Composable
fun DetailHero(
    item: FindroidItem,
    lazyListState: LazyListState,
    eyebrow: String?,
    title: String,
    originalTitle: String? = null,
    meta: String? = null,
    /** W66b：竖屏眉标（只留类型，去掉与元信息重复的年份）；默认与 [eyebrow] 相同。 */
    heroEyebrow: String? = eyebrow,
    downloadBadge: DownloadBadgeInfo = DownloadBadgeInfo(),
    /** W76-Q1：眉标点击（剧集页「前往所属季」入口）；默认 null = 纯文本眉标。 */
    onEyebrowClick: (() -> Unit)? = null,
    /** W66b：`heroLayout = true` 时页面把动作排换成 hero 键布局（`ItemButtonsBar(heroLayout = ...)`）。 */
    actions: @Composable ColumnScope.(heroLayout: Boolean) -> Unit,
) {
    val expanded = rememberDetailHeroExpanded()
    if (expanded) {
        Column(modifier = Modifier.fillMaxWidth()) {
            ItemHeader(
                item = item,
                lazyListState = lazyListState,
                height = detailHeroMinHeight(expanded = true),
            ) {
                DetailHeroExpandedForeground(
                    item = item,
                    eyebrow = eyebrow,
                    title = title,
                    originalTitle = originalTitle,
                    meta = meta,
                    downloadBadge = downloadBadge,
                    onEyebrowClick = onEyebrowClick,
                )
            }
            DetailHeroExpandedActions(actions)
        }
    } else {
        DetailHeroCompactForeground(
            item = item,
            lazyListState = lazyListState,
            heroEyebrow = heroEyebrow,
            title = title,
            originalTitle = originalTitle,
            meta = meta,
            downloadBadge = downloadBadge,
            onEyebrowClick = onEyebrowClick,
            actions = actions,
        )
    }
}

/** 平板（≥840dp）头图：海报 216dp + 标题列；动作排移到头图之后的独立底板。 */
@Composable
private fun BoxScope.DetailHeroExpandedForeground(
    item: FindroidItem,
    eyebrow: String?,
    title: String,
    originalTitle: String?,
    meta: String?,
    downloadBadge: DownloadBadgeInfo,
    onEyebrowClick: (() -> Unit)?,
) {
    val safePadding = rememberSafePadding()
    val gutter = rememberPageGutter()
    val paddingStart = safePadding.start + gutter
    val paddingEnd = safePadding.end + gutter

    Row(
        modifier =
            Modifier.align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(
                    start = paddingStart,
                    end = paddingEnd,
                    bottom = CinefinSpacing.Space6,
                ),
        horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space6),
        verticalAlignment = Alignment.Bottom,
    ) {
        DetailPoster(
            item = item,
            width = DetailHeroPosterExpandedWidth,
            downloadBadge = downloadBadge,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
        ) {
            DetailHeroTitleColumn(
                eyebrow = eyebrow,
                title = title,
                originalTitle = originalTitle,
                meta = meta,
                expanded = true,
                onEyebrowClick = onEyebrowClick,
            )
        }
    }
}

/**
 * 平板详情动作底板：与头图分离，避免播放 / 下载 / 收藏 / 更多覆盖背景。
 *
 * [heroLayout=false] 保留宽屏动作排的实心播放主键；窄宽度下 [ItemButtonsBar] 的 FlowRow 自行换行。
 */
@Composable
private fun DetailHeroExpandedActions(
    actions: @Composable ColumnScope.(heroLayout: Boolean) -> Unit
) {
    val colors = LocalCinefinColors.current
    val safePadding = rememberSafePadding()
    val gutter = rememberPageGutter()
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .background(colors.surface)
                .padding(
                    start = safePadding.start + gutter,
                    end = safePadding.end + gutter,
                    top = CinefinSpacing.Space3,
                    bottom = CinefinSpacing.Space4,
                )
    ) {
        actions(false)
    }
}

/**
 * W66b 竖屏 hero（<840dp，用户 2026-10-04 复验拍板）： backdrop 整宽
 * [DetailHeroCompactBackdropHeight]（底部渐变到页面底色）→ 海报居中、半压 backdrop 下缘 → 居中标题块（类型眉标 → 标题 → 原题 → 元信息）→
 * hero 动作区（`heroLayout = true`）。
 */
@Composable
private fun DetailHeroCompactForeground(
    item: FindroidItem,
    scrollState: ScrollState? = null,
    lazyListState: LazyListState? = null,
    heroEyebrow: String?,
    title: String,
    originalTitle: String?,
    meta: String?,
    downloadBadge: DownloadBadgeInfo,
    onEyebrowClick: (() -> Unit)?,
    actions: @Composable ColumnScope.(heroLayout: Boolean) -> Unit,
) {
    val safePadding = rememberSafePadding()
    val gutter = rememberPageGutter()
    val paddingStart = safePadding.start + gutter
    val paddingEnd = safePadding.end + gutter
    val colors = LocalCinefinColors.current
    val posterWidth = detailHeroPosterWidthDp(LocalConfiguration.current.screenWidthDp.toFloat()).dp
    // 海报中心落在 backdrop 底缘（半压）：列表顶部留白 = backdrop 高 − 海报高一半。
    val contentTopPadding = DetailHeroCompactBackdropHeight - posterWidth * 1.5f / 2f

    Box(modifier = Modifier.fillMaxWidth()) {
        when {
            scrollState != null ->
                HeroBackdropLayer(
                    item = item,
                    scrollState = scrollState,
                    height = DetailHeroCompactBackdropHeight,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
            lazyListState != null ->
                HeroBackdropLayer(
                    item = item,
                    lazyListState = lazyListState,
                    height = DetailHeroCompactBackdropHeight,
                    modifier = Modifier.align(Alignment.TopCenter),
                )
        }
        Column(
            modifier =
                Modifier.align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(top = contentTopPadding, start = paddingStart, end = paddingEnd),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space3),
        ) {
            DetailPoster(item = item, width = posterWidth, downloadBadge = downloadBadge)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
            ) {
                heroEyebrow
                    ?.takeIf { it.isNotBlank() }
                    ?.let { value ->
                        HeroEyebrow(
                            text = value,
                            textAlign = TextAlign.Center,
                            onClick = onEyebrowClick,
                        )
                    }
                Text(
                    text = title,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    textAlign = TextAlign.Center,
                    style = CinefinType.HeadlineMedium.lumenTextShadow(LumenTextShadow.Title),
                    color = colors.onSurface,
                )
                originalTitle
                    ?.takeIf { it.isNotBlank() && it != title }
                    ?.let { value ->
                        Text(
                            text = value,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            style = CinefinType.BodyMedium.lumenTextShadow(LumenTextShadow.Meta),
                            color = colors.onSurfaceVariant,
                        )
                    }
                meta
                    ?.takeIf { it.isNotBlank() }
                    ?.let { value ->
                        Text(
                            text = value,
                            overflow = TextOverflow.Ellipsis,
                            maxLines = 1,
                            textAlign = TextAlign.Center,
                            style = CinefinType.LabelMedium.lumenTextShadow(LumenTextShadow.Meta),
                            color = colors.onSurfaceVariant,
                        )
                    }
            }
            Spacer(Modifier.height(CinefinSpacing.Space1))
            actions(true)
            Spacer(Modifier.height(CinefinSpacing.Space5))
        }
    }
}

@Composable
private fun DetailHeroTitleColumn(
    eyebrow: String?,
    title: String,
    originalTitle: String?,
    meta: String?,
    expanded: Boolean,
    onEyebrowClick: (() -> Unit)? = null,
) {
    val colors = LocalCinefinColors.current
    eyebrow
        ?.takeIf { it.isNotBlank() }
        ?.let { value ->
            HeroEyebrow(
                text = value,
                textAlign = TextAlign.Start,
                onClick = onEyebrowClick,
            )
        }
    Text(
        text = title,
        overflow = TextOverflow.Ellipsis,
        maxLines = 3,
        style =
            (if (expanded) CinefinType.DisplaySmall else CinefinType.HeadlineMedium)
                .lumenTextShadow(LumenTextShadow.Title),
        color = colors.onSurface,
    )
    originalTitle
        ?.takeIf { it.isNotBlank() && it != title }
        ?.let { value ->
            Text(
                text = value,
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                style = CinefinType.BodyMedium.lumenTextShadow(LumenTextShadow.Meta),
                color = colors.onSurfaceVariant,
            )
        }
    meta
        ?.takeIf { it.isNotBlank() }
        ?.let { value ->
            Text(
                text = value,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = CinefinType.LabelMedium.lumenTextShadow(LumenTextShadow.Meta),
                color = colors.onSurfaceVariant,
            )
        }
}

/**
 * W76-Q1：头图眉标。
 *
 * [onClick] 为空 = 与 W66 完全一致的纯文本（电影 / 节目 / 季页不变）；非空时整块可点并追加 `›` 提示可深入 ——剧集页据此回到所属季。
 *
 * 2.0.2 §D5 批②：眉标属文字强调位，归 `navSelectedContent`（深色主题 = `aurora1`，浅色主题 = `auroraInk`），域媒体色退出。
 */
@Composable
private fun HeroEyebrow(
    text: String,
    textAlign: TextAlign,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val style = CinefinType.LabelLarge.lumenTextShadow(LumenTextShadow.Meta)
    val color = navSelectedContent(LocalCinefinColors.current)
    if (onClick == null) {
        Text(text = text, style = style, color = color, textAlign = textAlign, modifier = modifier)
        return
    }
    Text(
        text = heroEyebrowLabel(text = text, clickable = true),
        style = style,
        color = color,
        textAlign = textAlign,
        modifier =
            modifier
                .clip(CinefinShapes.Button)
                .cinefinClickable(onClick = onClick)
                // 眉标只有一行高，向内补一点内边距把命中区放大（视觉仅多出两侧留白）。
                .padding(horizontal = CinefinSpacing.Space1, vertical = CinefinSpacing.Space1),
    )
}

/** W76-Q1：眉标文案（纯函数，便于单测）——可点时追加 `›` 提示可深入，否则保持 W66 原文案（既有页面零变化）。 */
internal fun heroEyebrowLabel(text: String, clickable: Boolean): String =
    if (clickable) "$text \u203A" else text

/** 平板头图海报宽（与既有 Show / Movie expanded 一致）。 */
internal val DetailHeroPosterExpandedWidth = 216.dp

/** W66b：竖屏 hero 的 backdrop 高度（用户口径 240–280dp，取 260dp）。 */
internal val DetailHeroCompactBackdropHeight = 260.dp

/**
 * 竖屏 hero 海报宽（纯函数，单测覆盖）：随屏宽自适应，夹取 120–140dp（约 130dp）。
 *
 * K60 411dp ≈ 131.5dp（居中、半压 backdrop 下缘）；窄机 360dp → 下限 120dp。
 */
internal fun detailHeroPosterWidthDp(screenWidthDp: Float): Float =
    (screenWidthDp * 0.32f).coerceIn(120f, 140f)

/** 平板头图基准高度（纯函数）：400dp；实际由 [ItemHeader] 的 `heightIn(min)` 保证不裁切。 */
internal fun detailHeroMinHeightDp(expanded: Boolean): Float = if (expanded) 400f else 300f

/**
 * 2.0.3-F3：详情动作排单行键宽（纯函数，单测覆盖）。
 *
 * 按实测可用宽度均分：`(可用宽 − 间距×(n−1)) / n`，上限 [preferredDp]、下限 [minimumDp]（再窄就折行，不再压缩触控目标）。 结果向下取整到整 dp，避免
 * dp→px 舍入后又多出 1dp 导致 ⋮ 被挤到第二行。
 */
internal fun detailActionKeySizeDp(
    availableWidthDp: Float,
    keyCount: Int,
    preferredDp: Float = 48f,
    minimumDp: Float = 40f,
    gapDp: Float = 8f,
): Float {
    if (keyCount <= 0) return preferredDp
    val fitted = (availableWidthDp - gapDp * (keyCount - 1)) / keyCount
    return floor(fitted.coerceAtMost(preferredDp)).coerceAtLeast(minimumDp)
}

internal enum class DetailBodyMode {
    Content,
    Error,
    Loading,
}

internal fun detailBodyMode(hasContent: Boolean, hasError: Boolean): DetailBodyMode =
    when {
        hasContent -> DetailBodyMode.Content
        hasError -> DetailBodyMode.Error
        else -> DetailBodyMode.Loading
    }

/** 与 [detailHeroMinHeightDp] 同源的 Dp 包装。 */
private fun detailHeroMinHeight(expanded: Boolean) = detailHeroMinHeightDp(expanded).dp

/** 平板断点 = 840dp（与四页既有 `WIDTH_DP_EXPANDED_LOWER_BOUND` 判定一致）。 */
@Composable
private fun rememberDetailHeroExpanded(): Boolean =
    currentWindowAdaptiveInfo()
        .windowSizeClass
        .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)
