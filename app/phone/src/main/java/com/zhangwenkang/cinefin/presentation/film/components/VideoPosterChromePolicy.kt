package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.models.FindroidItem

/** 2.0.5 视频海报覆盖层的视觉起点；后续只按真机边距微调这一处。 */
internal val VideoPosterOverlayInset = 4.dp

/** 菜单 48dp 热区整体从进度线与右下角标区域中让出。 */
internal fun videoPosterOverlayReservedEnd(menuVisible: Boolean) =
    if (menuVisible) ItemOverflowMenuTouchSize + VideoPosterOverlayInset else 0.dp

/**
 * 视频海报的布局开关。
 *
 * [Caption] 保留 2.0.4 的图外日期、评分与菜单；只有视频页、库内、收藏和后续搜索结果显式开启 [enabled] 才切到图上评分/菜单并隐藏日期。
 */
internal data class VideoPosterChromePolicy(
    val showDateInCaption: Boolean,
    val showRatingOnPoster: Boolean,
    val showMenuOnPoster: Boolean,
) {
    fun dateText(year: Int?): Int? = year.takeIf { showDateInCaption }

    companion object {
        val Caption =
            VideoPosterChromePolicy(
                showDateInCaption = true,
                showRatingOnPoster = false,
                showMenuOnPoster = false,
            )
        val VideoPoster =
            VideoPosterChromePolicy(
                showDateInCaption = false,
                showRatingOnPoster = true,
                showMenuOnPoster = true,
            )
    }
}

internal fun videoPosterChromePolicy(
    item: FindroidItem,
    enabled: Boolean,
): VideoPosterChromePolicy =
    if (enabled && supportsItemOverflowActions(item)) {
        VideoPosterChromePolicy.VideoPoster
    } else {
        VideoPosterChromePolicy.Caption
    }
