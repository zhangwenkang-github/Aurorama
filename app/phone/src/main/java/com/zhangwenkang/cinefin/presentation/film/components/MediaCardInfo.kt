package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidItem

/**
 * 影视列表卡的海报外信息区：标题、年份、评分与更多菜单共用同一块布局。
 *
 * 评分只读 [cardRatingTextColor]，确保浅色 / 深色主题都在页面表面上达到 AA；[overflow] 由调用方保留原有权限与动作语义。
 */
@Composable
internal fun MediaCardInfo(
    item: FindroidItem,
    modifier: Modifier = Modifier,
    showRating: Boolean = true,
    extraMetaLine: String? = null,
    overflow: (@Composable () -> Unit)? = null,
) {
    val colors = LocalCinefinColors.current
    val rating = communityRatingBadgeText(item, showRating)
    val year = item.productionYearOrNull()
    val episode = item as? FindroidEpisode
    val titleMinHeight =
        if (episode == null) {
            with(LocalDensity.current) { (CinefinType.TitleSmall.lineHeight * 2f).toDp() }
        } else {
            null
        }

    Box(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .padding(end = if (overflow != null) ItemOverflowMenuTouchSize else 0.dp),
            verticalArrangement = Arrangement.spacedBy(CinefinSpacing.Space1),
        ) {
            Text(
                text = episode?.seriesName ?: item.name,
                style = CinefinType.TitleSmall,
                color = colors.onSurface,
                maxLines = if (episode == null) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = titleMinHeight?.let { Modifier.heightIn(min = it) } ?: Modifier,
            )

            if (episode != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text =
                            stringResource(
                                id = CoreR.string.episode_name_extended,
                                episode.parentIndexNumber,
                                episode.indexNumber,
                                episode.name,
                            ),
                        style = CinefinType.BodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    rating?.let { MediaCardRatingText(text = it) }
                }
            } else {
                extraMetaLine
                    ?.takeIf { it.isNotBlank() }
                    ?.let { value ->
                        Text(
                            text = value,
                            style = CinefinType.BodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                if (year != null || rating != null) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        year?.let {
                            Text(
                                text = it.toString(),
                                style = CinefinType.BodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        rating?.let { MediaCardRatingText(text = it) }
                    }
                }
            }
        }

        overflow?.let { menu ->
            Box(
                modifier = Modifier.align(Alignment.TopEnd),
                contentAlignment = Alignment.TopEnd,
            ) {
                menu()
            }
        }
    }
}

@Composable
internal fun MediaCardRatingText(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = CinefinType.LabelSmall,
        color = cardRatingTextColor(LocalCinefinColors.current),
        maxLines = 1,
        overflow = TextOverflow.Clip,
        modifier = modifier,
    )
}
