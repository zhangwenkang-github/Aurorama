package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.ui.graphics.Color
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinColors
import java.util.Locale

/**
 * W75 #12：社区评分的唯一展示口径（电影 / 剧集详情信息行与单集页头图元信息共用）。
 *
 * 有评分 → 「★ x.x」（一位小数，固定 `.` 作小数点）；无评分（null）→ 返回 null，调用方不渲染评分元素。
 */
fun communityRatingText(rating: Float?): String? = rating?.let {
    String.format(Locale.US, "★ %.1f", it)
}

/** 海报外评分文字统一走 `auroraInk`，在页面表面上保持至少 4.5:1 的对比度。 */
internal fun cardRatingTextColor(colors: CinefinColors): Color = colors.auroraInk
