package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment

/** 预览使用歌曲页分给它的空间，只显示完整歌词组。 */
@Composable
internal fun LyricsPreview(
    state: MusicModeViewModel.LyricsUiState,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    val density = LocalDensity.current
    val baseStyle = LocalTextStyle.current
    val textMeasurer = rememberTextMeasurer()
    val textAlign =
        if (state.text.resolveAlignment() == LyricsAlignment.CENTER) TextAlign.Center
        else TextAlign.Start
    val groupGap = state.text.gapDp(8f).dp
    val focus = state.activeIndex.coerceAtLeast(0)
    BoxWithConstraints(
        modifier =
            modifier
                .clickable(onClick = onOpenLyrics)
                .semantics { contentDescription = "歌词预览，打开歌词" }
                .padding(vertical = CinefinSpacing.Space1)
    ) {
        val widthPx = with(density) { maxWidth.roundToPx() }
        val heightPx = with(density) { maxHeight.roundToPx() }
        val gapPx = with(density) { groupGap.roundToPx() }
        val visibleRows =
            remember(
                state.rows,
                focus,
                state.text,
                baseStyle,
                textMeasurer,
                widthPx,
                heightPx,
                gapPx,
            ) {
                fittingLyricsPreviewRange(state.rows.size, focus, heightPx, gapPx) { index ->
                    measureLyricsRowHeight(
                        textMeasurer = textMeasurer,
                        row = state.rows[index],
                        active = index == focus,
                        text = state.text,
                        baseStyle = baseStyle,
                        widthPx = widthPx,
                        density = density,
                    )
                }
            }
        Column(verticalArrangement = Arrangement.spacedBy(groupGap)) {
            if (visibleRows.isEmpty()) {
                Text(
                    text = state.message ?: if (state.rows.isEmpty()) "暂无歌词" else "打开歌词",
                    style = CinefinType.BodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            for (index in visibleRows) {
                val row = state.rows[index]
                val active = index == focus
                Column(modifier = Modifier.padding(vertical = LYRICS_ROW_VERTICAL_PADDING)) {
                    Text(
                        text = row.mainText,
                        style =
                            CinefinType.TitleMedium.copy(fontSize = LYRICS_MAIN_BASE_SP.sp)
                                .lyricsScaled(state.text),
                        color = if (active) colors.aurora1 else colors.onSurfaceVariant,
                        fontWeight = if (active) FontWeight.SemiBold else null,
                        textAlign = textAlign,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    row.subText?.let { translation ->
                        Text(
                            text = translation,
                            style =
                                CinefinType.BodyMedium.copy(
                                        fontSize = LYRICS_TRANSLATION_BASE_SP.sp
                                    )
                                    .lyricsScaled(state.text),
                            color = if (active) colors.aurora1 else colors.onSurfaceVariant,
                            textAlign = textAlign,
                            modifier =
                                Modifier.fillMaxWidth()
                                    .padding(top = state.text.gapDp(LYRICS_SUB_GAP_BASE_DP).dp),
                        )
                    }
                }
            }
        }
    }
}

/** 从当前句向两边扩展，顺序显示相邻且可完整放下的歌词组。 */
internal fun fittingLyricsPreviewRange(
    rowCount: Int,
    activeIndex: Int,
    heightPx: Int,
    gapPx: Int,
    measureRow: (Int) -> Int,
): IntRange {
    if (rowCount == 0 || heightPx <= 0) return IntRange.EMPTY
    val anchor = activeIndex.coerceIn(0, rowCount - 1)
    var remaining = heightPx - measureRow(anchor)
    if (remaining < 0) return IntRange.EMPTY
    var first = anchor
    var last = anchor
    var canAddBefore = first > 0
    var canAddAfter = last < rowCount - 1
    while (canAddBefore || canAddAfter) {
        if (canAddBefore) {
            val needed = measureRow(first - 1) + gapPx
            if (needed <= remaining) {
                remaining -= needed
                first--
                canAddBefore = first > 0
            } else {
                canAddBefore = false
            }
        }
        if (canAddAfter) {
            val needed = measureRow(last + 1) + gapPx
            if (needed <= remaining) {
                remaining -= needed
                last++
                canAddAfter = last < rowCount - 1
            } else {
                canAddAfter = false
            }
        }
    }
    return first..last
}
