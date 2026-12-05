package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangwenkang.cinefin.core.presentation.components.CinefinFilterChip
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.LocalMediaColors
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsDisplayLanguage
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsFontScale
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsLineSpacing

/**
 * 歌词面板（MU-5 W3-R2）。
 *
 * 能力：默认简体中文（[MusicModeViewModel.LyricsUiState.display] 决定）、原文 / 简中 / 繁中 / 日文 / 英文切换、 双语对照、当前行高亮 +
 * 跟随滚动、点击行跳转播放位置。
 *
 * 正文默认靠左，可持久切换居中；原文 18sp、译文 15sp，高亮不改变字号。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSheet(
    state: MusicModeViewModel.LyricsUiState,
    onDismiss: () -> Unit,
    onEditLyrics: () -> Unit,
    onSelectLanguage: (LyricsDisplayLanguage) -> Unit,
    onToggleBilingual: () -> Unit,
    onToggleFollow: () -> Unit,
    onSelectFontScale: (LyricsFontScale) -> Unit,
    onSelectLineSpacing: (LyricsLineSpacing) -> Unit,
    onSelectAlignment: (LyricsAlignment) -> Unit,
    onLineClick: (Long) -> Unit,
) {
    // W25 真机拦下：K60 竖屏下列表区（0.82 屏高）高于 sheet 半展开锚点，打开时歌词行被挤出可视区；
    // 面板本身按 82% 屏高设计，打开即全展开（下滑仍可关闭）。
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.82f)) {
            LyricsHeader(state, onEditLyrics)
            LyricsLanguageBar(
                state = state,
                onSelectLanguage = onSelectLanguage,
                onToggleBilingual = onToggleBilingual,
                onToggleFollow = onToggleFollow,
            )
            LyricsTextSettingsBar(
                settings = state.text,
                onSelectFontScale = onSelectFontScale,
                onSelectLineSpacing = onSelectLineSpacing,
                onSelectAlignment = onSelectAlignment,
            )
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.loading ->
                        CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                    state.rows.isEmpty() ->
                        Text(
                            text = state.message ?: "该曲目暂无歌词",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.align(Alignment.Center).padding(24.dp),
                            textAlign = TextAlign.Center,
                        )
                    else ->
                        LyricsLines(
                            state = state,
                            onLineClick = onLineClick,
                        )
                }
            }
        }
    }
}

@Composable
private fun LyricsHeader(state: MusicModeViewModel.LyricsUiState, onEditLyrics: () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = state.title ?: "歌词",
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
                val source = state.document?.source?.label
                val languages = state.document?.availableLanguages?.joinToString(" / ") { it.label }
                Text(
                    text = listOfNotNull(source?.let { "来源：$it" }, languages).joinToString("　"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            // W25-MUSIC：编辑 / 导入本机覆盖的入口（面板右上角）。
            TextButton(onClick = onEditLyrics) { Text("编辑") }
        }
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun LyricsLanguageBar(
    state: MusicModeViewModel.LyricsUiState,
    onSelectLanguage: (LyricsDisplayLanguage) -> Unit,
    onToggleBilingual: () -> Unit,
    onToggleFollow: () -> Unit,
) {
    LazyRow(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        items(state.languages.size) { index ->
            val language = state.languages[index]
            CinefinFilterChip(
                text = language.label,
                selected = state.display.language == language,
                onClick = { onSelectLanguage(language) },
            )
        }
        item {
            CinefinFilterChip(
                text = "双语对照",
                selected = state.display.bilingual,
                onClick = onToggleBilingual,
            )
        }
        item {
            CinefinFilterChip(
                text = "跟随滚动",
                selected = state.display.follow,
                onClick = onToggleFollow,
            )
        }
    }
    Spacer(modifier = Modifier.height(8.dp))
}

@Composable
private fun LyricsLines(
    state: MusicModeViewModel.LyricsUiState,
    onLineClick: (Long) -> Unit,
) {
    val listState = rememberLazyListState()
    val media = LocalMediaColors.current
    // MUSIC-43：位置每 500ms 采样一次，词级高亮前按 tween(200) 平滑（与歌词页同口径）。
    val wordPositionMs by
        animateFloatAsState(
            targetValue = state.positionMs.toFloat(),
            animationSpec = tween(durationMillis = 200),
            label = "lyricsSheetWordPosition",
        )
    // W24 · B6：上下留半个视口 + centerItem()，当前行进入时即居中
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val verticalPadding = maxHeight / 2
        // 当前行变化 / 重开面板时把高亮行滚到视口中部；"跟随滚动"关闭后不再自动滚。
        LaunchedEffect(
            state.activeIndex,
            state.display.follow,
            state.rows.size,
            state.text,
        ) {
            if (!state.display.follow) return@LaunchedEffect
            listState.centerItem(state.activeIndex)
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = verticalPadding),
            // W79 · #37：行块间距随「行距」档位加减（基准 = 12dp）
            verticalArrangement = Arrangement.spacedBy(state.text.gapDp(12f).dp),
        ) {
            itemsIndexed(state.rows) { index, row ->
                val active = index == state.activeIndex
                val startMs = row.startMs
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(CinefinShapes.Xs)
                            .background(
                                if (active) MaterialTheme.colorScheme.surfaceVariant
                                else MaterialTheme.colorScheme.background
                            )
                            .clickable(enabled = startMs != null) { startMs?.let(onLineClick) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    // W28-MUSIC：有逐字数据时当前行按词递进高亮；无数据回落整行高亮（原行为）。
                    // MUSIC-25/43：高亮色 = media.base，已唱 100% / 未唱 55% alpha；位置经 tween(200) 平滑。
                    val activeWordText =
                        if (active)
                            wordHighlightedText(
                                text = row.mainText,
                                words = row.words,
                                positionMs = wordPositionMs.toLong(),
                                lineEndMs = state.rows.getOrNull(index + 1)?.startMs,
                                idleColor = media.base.copy(alpha = 0.55f),
                                highlightColor = media.base,
                            )
                        else null
                    if (activeWordText != null) {
                        Text(
                            text = activeWordText,
                            style =
                                MaterialTheme.typography.bodyLarge
                                    .copy(fontSize = LYRICS_MAIN_BASE_SP.sp)
                                    .lyricsScaled(state.text),
                            fontWeight = FontWeight.SemiBold,
                            textAlign = lyricsTextAlign(state.text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = row.mainText,
                            style =
                                MaterialTheme.typography.bodyLarge
                                    .copy(fontSize = LYRICS_MAIN_BASE_SP.sp)
                                    .lyricsScaled(state.text),
                            color =
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurface,
                            fontWeight = if (active) FontWeight.SemiBold else null,
                            textAlign = lyricsTextAlign(state.text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    val sub = row.subText
                    if (sub != null) {
                        Text(
                            text = sub,
                            style =
                                MaterialTheme.typography.bodyMedium
                                    .copy(fontSize = LYRICS_TRANSLATION_BASE_SP.sp)
                                    .lyricsScaled(state.text),
                            color =
                                if (active) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = lyricsTextAlign(state.text),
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
