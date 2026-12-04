package com.zhangwenkang.cinefin.presentation.film.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.presentation.components.CinefinSelectIndicator
import com.zhangwenkang.cinefin.core.presentation.components.cinefinClickable
import com.zhangwenkang.cinefin.core.presentation.components.cinefinSelectable
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyEpisode
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.models.FindroidItem

/**
 * 栅格条目卡：宽度由栅格列决定（不再固定 150 / 260 / 184dp），版式随方向切换。
 *
 * Lumen 双层嵌套外壳 + 图上只留状态 / 进度；默认布局把标题、年份、评分与更多菜单放在海报外。 视频页、库内、收藏和后续搜索显式传 [videoPosterChrome]
 * 时，日期移到详情，评分与菜单改到图上。
 *
 * [width] 只给**无界宽度的横排行**（LazyRow）用：那种场景下 `fillMaxWidth` 拿不到列宽， 卡片会按各自海报的固有尺寸排布，出现「一大一小」（W11
 * 反馈⑨季列表）。栅格 / 列表保持传 null 即可。
 */
@Composable
fun ItemCard(
    item: FindroidItem,
    direction: Direction,
    onClick: (FindroidItem) -> Unit,
    modifier: Modifier = Modifier,
    index: Int = 0,
    width: Dp? = null,
    /** W58b：多选态 = 左上角 20dp 勾选指示（§8.4「已选圆点」）。 */
    selectionMode: Boolean = false,
    selected: Boolean = false,
    /** W58b：长按进入多选；null = 该卡不参与多选（既有调用零改动）。 */
    onLongClick: (() -> Unit)? = null,
    /** W59：书籍封面自动生成结果（本地绝对路径）；null = 用服务器图 / 占位（既有调用零改动）。 */
    imageOverride: String? = null,
    /** W59：无图时的类型占位图标（书籍库传 `ic_book`）；null = 保持原有空白底。 */
    @DrawableRes placeholderIconRes: Int? = null,
    /** W60b：下载状态角标（下载中 / 暂停 / 失败 / 已下载）；默认无角标，既有调用零改动。 */
    downloadBadge: DownloadBadgeInfo = DownloadBadgeInfo(),
    /** W69b：服务器图加载失败回调（书籍库 / 书架据此触发本地生成回落）。 */
    onServerImageFailed: (() -> Unit)? = null,
    /** W83 #36：家庭视频库显式开启续播进度线；默认 false = 横版卡仍沿用既有原始进度口径。 */
    showResumeProgress: Boolean = false,
    /** W6-T10 书架增强：标题下的附加信息行（`作者 · 42%` / `未读`）；null = 不显示额外行（既有调用零改动）。 */
    extraMetaLine: String? = null,
    /** 2.0.3-C：首页视频卡不显示评分；默认 true = 既有行为。 */
    showRating: Boolean = true,
    /** 2.0.5：只在明确为视频浏览入口时启用图上评分/菜单，并隐藏图外日期；首页与其他既有海报保持默认。 */
    videoPosterChrome: Boolean = false,
    /** 书架 B01：二稿的图下间距比视频卡更紧，其他入口保持既有 12dp。 */
    captionTopSpacing: Dp = CinefinSpacing.Space3,
) {
    val colors = LocalCinefinColors.current
    WarnMissingOverflowHost(item)
    val interactionSource = remember { MutableInteractionSource() }
    val hovered by interactionSource.collectIsHoveredAsState()
    val pressed by interactionSource.collectIsPressedAsState()
    val overflowVisible = rememberItemOverflowMenuVisible(item)
    val chrome = videoPosterChromePolicy(item = item, enabled = videoPosterChrome)
    val overlayMenuVisible = chrome.showMenuOnPoster && overflowVisible

    Column(
        modifier =
            modifier
                .then(if (width != null) Modifier.width(width) else Modifier.fillMaxWidth())
                .lumenEntrance(index)
                .then(
                    if (onLongClick != null) {
                        Modifier.cinefinSelectable(
                            selected = selected,
                            interactionSource = interactionSource,
                            onClick = { onClick(item) },
                            onLongPress = onLongClick,
                        )
                    } else {
                        Modifier.cinefinClickable(interactionSource = interactionSource) {
                            onClick(item)
                        }
                    }
                )
    ) {
        LumenCardFrame(
            modifier = Modifier.fillMaxWidth(),
            shape =
                if (direction == Direction.HORIZONTAL) CinefinShapes.Card else CinefinShapes.Poster,
            emphasized = hovered || pressed,
            container = colors.surfaceContainerHigh,
        ) {
            ItemPoster(
                item = item,
                direction = direction,
                modifier = Modifier.fillMaxWidth(),
                imageOverride = imageOverride,
                placeholderIconRes = placeholderIconRes,
                onServerImageFailed = onServerImageFailed,
            )
            if (selectionMode) {
                CinefinSelectIndicator(
                    selected = selected,
                    modifier = Modifier.align(Alignment.TopStart).padding(CinefinSpacing.Space3),
                )
            }
            if (chrome.showRatingOnPoster && showRating && !selectionMode) {
                VideoPosterRating(
                    item = item,
                    modifier =
                        Modifier.align(Alignment.TopStart)
                            .padding(
                                start = VideoPosterOverlayInset,
                                top = VideoPosterOverlayInset,
                            ),
                )
            }
            CardBadgeOverlay(
                item = item,
                downloadBadge = downloadBadge,
                cornerPadding = CinefinSpacing.Space3,
                bottomEndExtraBottom = videoPosterOverlayReservedEnd(overlayMenuVisible),
            )
            if (direction == Direction.HORIZONTAL || showResumeProgress) {
                val verticalInsets =
                    if (direction == Direction.HORIZONTAL) CinefinSpacing.Space3 else 0.dp
                val reservedMenuEnd = videoPosterOverlayReservedEnd(overlayMenuVisible)
                ProgressBar(
                    item = item,
                    modifier =
                        Modifier.align(Alignment.BottomStart)
                            .padding(
                                start = verticalInsets,
                                end =
                                    if (direction == Direction.HORIZONTAL) {
                                        reservedMenuEnd.coerceAtLeast(CinefinSpacing.Space3)
                                    } else {
                                        reservedMenuEnd
                                    },
                                bottom = verticalInsets,
                            ),
                    fractionOverride =
                        if (showResumeProgress) item.homeVideoResumeFraction() else null,
                )
            }
            if (overlayMenuVisible) {
                ItemOverflowMenu(
                    item = item,
                    modifier = Modifier.align(Alignment.BottomEnd).padding(VideoPosterOverlayInset),
                    onImage = true,
                    contrastOutline = true,
                )
            }
        }
        MediaCardInfo(
            item = item,
            showRating = showRating && !chrome.showRatingOnPoster,
            showYear = chrome.showDateInCaption,
            extraMetaLine = extraMetaLine,
            overflow =
                if (!chrome.showMenuOnPoster && overflowVisible) {
                    {
                        ItemOverflowMenu(
                            item = item,
                            onImage = false,
                        )
                    }
                } else {
                    null
                },
            modifier = Modifier.padding(top = captionTopSpacing),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemCardPreviewMovie() {
    CinefinTheme {
        ItemCard(
            item = dummyMovie,
            direction = Direction.HORIZONTAL,
            onClick = {},
            modifier = Modifier.width(260.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemCardPreviewMovieVertical() {
    CinefinTheme {
        ItemCard(
            item = dummyMovie,
            direction = Direction.VERTICAL,
            onClick = {},
            modifier = Modifier.width(150.dp),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ItemCardPreviewEpisode() {
    CinefinTheme {
        ItemCard(
            item = dummyEpisode,
            direction = Direction.HORIZONTAL,
            onClick = {},
            modifier = Modifier.width(260.dp),
        )
    }
}
