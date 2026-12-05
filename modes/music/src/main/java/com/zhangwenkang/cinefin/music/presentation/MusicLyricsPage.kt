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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinFilterChip
import com.zhangwenkang.cinefin.core.presentation.components.CinefinIconButton
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.core.presentation.theme.LocalMediaColors
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsDisplayLanguage
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsFontScale
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsLineSpacing
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsRow
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsTextSettings
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** 点击歌词后的跟随状态变更：清除手动暂停，并在需要时跳过旧当前行的一次居中。 */
internal data class LyricsLineClickFollowOutcome(
    val followPausedByUser: Boolean,
    val suppressCenteringForIndex: Int?,
)

/**
 * 点击歌词时始终清除手动滚动造成的暂停；只有跟随原本开启且点击行不是当前行时，才跳过紧接着的一次旧行居中， 等 seek 更新 activeIndex
 * 后再跟随点击行，避免明显的回弹。跟随关闭时不会在这里强行打开。
 */
internal fun lyricsLineClickFollowOutcome(
    followPausedByUser: Boolean,
    displayFollow: Boolean,
    clickedIndex: Int,
    activeIndex: Int,
): LyricsLineClickFollowOutcome {
    val suppressCentering = followPausedByUser && displayFollow && clickedIndex != activeIndex
    return LyricsLineClickFollowOutcome(
        followPausedByUser = false,
        suppressCenteringForIndex = clickedIndex.takeIf { suppressCentering },
    )
}

/**
 * 全屏歌词页（W23-MUSIC · B 组）。
 *
 * 顶栏与收起动作由全屏播放器统一承载；本组件只显示歌词正文和显示设置入口。语言、双语、跟随、字号、行距与对齐收进底部抽屉。 跟随播放进度高亮当前行并居中滚动；点某一行跳到该行时间戳。
 *
 * 默认正文靠左，用户可持久切换居中；原文 18sp、译文 15sp，高亮只改字重与颜色，不改变字号。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicLyricsPage(
    state: MusicModeViewModel.LyricsUiState,
    entryToken: Long,
    onSelectLanguage: (LyricsDisplayLanguage) -> Unit,
    onToggleBilingual: () -> Unit,
    onToggleFollow: () -> Unit,
    onSelectFontScale: (LyricsFontScale) -> Unit,
    onSelectLineSpacing: (LyricsLineSpacing) -> Unit,
    onSelectAlignment: (LyricsAlignment) -> Unit,
    onLineClick: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalCinefinColors.current
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    var followState by
        remember(entryToken) {
            mutableStateOf(LyricsFollowUiState().onPageEntered(state.display.follow))
        }
    val continueFollow = {
        followState = followState.copy(manualPause = false)
        if (!state.display.follow) onToggleFollow()
    }
    Box(modifier = modifier.fillMaxSize().background(colors.surface)) {
        when {
            state.loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            state.rows.isEmpty() ->
                Text(
                    text = state.message ?: "该曲目暂无歌词",
                    style = CinefinType.BodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier =
                        Modifier.align(Alignment.Center)
                            .padding(horizontal = CinefinSpacing.Space8),
                )
            else ->
                LyricsLines(
                    state = state,
                    followState = followState,
                    onFollowStateChange = { followState = it },
                    onLineClick = onLineClick,
                )
        }
        CinefinIconButton(
            onClick = { settingsOpen = true },
            modifier =
                Modifier.align(Alignment.TopEnd)
                    .padding(top = CinefinSpacing.Space2, end = CinefinSpacing.Space3),
        ) { tint ->
            Icon(
                painter = painterResource(CoreR.drawable.ic_settings),
                contentDescription = "歌词显示设置",
                tint = tint,
                modifier = Modifier.size(22.dp),
            )
        }
        if (settingsOpen) {
            LyricsDisplaySettingsSheet(
                state = state,
                followPausedByUser = followState.manualPause,
                onDismiss = { settingsOpen = false },
                onSelectLanguage = onSelectLanguage,
                onToggleBilingual = onToggleBilingual,
                onToggleFollow = onToggleFollow,
                onContinueFollow = continueFollow,
                onSelectFontScale = onSelectFontScale,
                onSelectLineSpacing = onSelectLineSpacing,
                onSelectAlignment = onSelectAlignment,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsDisplaySettingsSheet(
    state: MusicModeViewModel.LyricsUiState,
    followPausedByUser: Boolean,
    onDismiss: () -> Unit,
    onSelectLanguage: (LyricsDisplayLanguage) -> Unit,
    onToggleBilingual: () -> Unit,
    onToggleFollow: () -> Unit,
    onContinueFollow: () -> Unit,
    onSelectFontScale: (LyricsFontScale) -> Unit,
    onSelectLineSpacing: (LyricsLineSpacing) -> Unit,
    onSelectAlignment: (LyricsAlignment) -> Unit,
) {
    val colors = LocalCinefinColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(bottom = CinefinSpacing.Space5)
        ) {
            Text(
                text = "显示设置",
                style = CinefinType.TitleMedium,
                color = colors.onSurface,
                modifier =
                    Modifier.padding(
                        start = CinefinSpacing.Space5,
                        end = CinefinSpacing.Space5,
                        top = CinefinSpacing.Space2,
                        bottom = CinefinSpacing.Space3,
                    ),
            )
            if (state.languages.isNotEmpty()) {
                Text(
                    text = "语言",
                    style = CinefinType.BodySmall,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = CinefinSpacing.Space5),
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(horizontal = CinefinSpacing.Space5),
                    horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    items(state.languages.size) { index ->
                        val language = state.languages[index]
                        LyricsDisplayChip(
                            label = language.label,
                            selected = state.display.language == language,
                            onClick = { onSelectLanguage(language) },
                        )
                    }
                }
                Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
            }
            Row(
                modifier = Modifier.padding(horizontal = CinefinSpacing.Space5),
                horizontalArrangement = Arrangement.spacedBy(CinefinSpacing.Space2),
            ) {
                LyricsDisplayChip(
                    label = "双语对照",
                    selected = state.display.bilingual,
                    onClick = onToggleBilingual,
                )
                LyricsDisplayChip(
                    label = if (followPausedByUser) "继续跟随" else "跟随滚动",
                    selected = state.display.follow && !followPausedByUser,
                    onClick = if (followPausedByUser) onContinueFollow else onToggleFollow,
                )
            }
            if (followPausedByUser) {
                Text(
                    text = "已手动滚动，跟随已暂停",
                    style = CinefinType.BodySmall,
                    color = colors.onSurfaceVariant,
                    modifier =
                        Modifier.padding(
                            start = CinefinSpacing.Space5,
                            end = CinefinSpacing.Space5,
                            top = CinefinSpacing.Space1,
                        ),
                )
            }
            Spacer(modifier = Modifier.height(CinefinSpacing.Space2))
            LyricsTextSettingsBar(
                settings = state.text,
                onSelectFontScale = onSelectFontScale,
                onSelectLineSpacing = onSelectLineSpacing,
                onSelectAlignment = onSelectAlignment,
            )
        }
    }
}

/** 外观预设 chip = 交互强调，走全 App 统一选中语言（极光）；域媒体色只留给歌词高亮本身。 */
@Composable
private fun LyricsDisplayChip(label: String, selected: Boolean, onClick: () -> Unit) {
    CinefinFilterChip(
        text = label,
        selected = selected,
        onClick = onClick,
        compact = true,
    )
}

@Composable
internal fun LyricsLines(
    state: MusicModeViewModel.LyricsUiState,
    followState: LyricsFollowUiState,
    onFollowStateChange: (LyricsFollowUiState) -> Unit,
    onLineClick: (Long) -> Unit,
) {
    val colors = LocalCinefinColors.current
    val media = LocalMediaColors.current
    // MUSIC-43：播放位置每 POSITION_TICK_MS（500ms）采样一次，直接喂词级高亮会逐词跳变；
    // 这里把位置按 tween(200) 平滑后再交给 LyricsPresenter.wordHighlights 做词内插值（卡拉 OK 扫词）。
    val wordPositionMs by
        animateFloatAsState(
            targetValue = state.positionMs.toFloat(),
            animationSpec = tween(durationMillis = 200),
            label = "lyricsWordPosition",
        )
    val listState = rememberLazyListState()
    val followStateSnapshot = rememberUpdatedState(followState)
    val followStateCallback = rememberUpdatedState(onFollowStateChange)
    val activeIndexState = rememberUpdatedState(state.activeIndex)
    val displayFollowState = rememberUpdatedState(state.display.follow)
    var suppressCenteringForIndex by remember { mutableStateOf<Int?>(null) }
    val nestedScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                // 用户输入本身就足以区分程序化跟随；动画中拖动也必须立刻暂停。
                val origin =
                    if (source == NestedScrollSource.UserInput) {
                        LyricsScrollOrigin.USER
                    } else {
                        LyricsScrollOrigin.PROGRAMMATIC
                    }
                val current = followStateSnapshot.value
                val next = current.onScrollStarted(origin)
                if (next != current) followStateCallback.value(next)
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                val current = followStateSnapshot.value
                val next = current.onScrollStarted(LyricsScrollOrigin.USER)
                if (next != current) followStateCallback.value(next)
                return Velocity.Zero
            }
        }
    }
    // W24 · B6：上下留半个视口，任何一行（含首行）都能滚到正中
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val baseTextStyle = LocalTextStyle.current
        val textMeasurer = rememberTextMeasurer()
        val verticalPadding = maxHeight / 2
        val rowWidthPx =
            with(density) {
                (maxWidth - CinefinSpacing.Space6 * 2f).coerceAtLeast(1.dp).roundToPx()
            }
        val itemSpacingPx =
            with(density) { state.text.gapDp(LYRICS_ROW_GAP_BASE_DP).dp.roundToPx() }
        // 已布局行直接复用真实高度；未布局行用 TextMeasurer 按同一宽度 / 字号 / 行距测量。
        // activeIndex 参与 key：当前行只切字重与颜色，但粗体可能带来轻微行高变化。
        val rowHeights =
            remember(state.rows, state.text, rowWidthPx, density, state.activeIndex) {
                mutableMapOf<Int, Int>()
            }
        fun heightOf(index: Int): Int {
            rowHeights[index]?.let {
                return it
            }
            val row = state.rows.getOrNull(index) ?: return 1
            val height =
                measureLyricsRowHeight(
                    textMeasurer = textMeasurer,
                    row = row,
                    active = index == state.activeIndex,
                    text = state.text,
                    baseStyle = baseTextStyle,
                    widthPx = rowWidthPx,
                    density = density,
                )
            rowHeights[index] = height
            return height
        }
        // 用户主动拖动 / 惯性后暂停跟随；只有再次开启「跟随滚动」才恢复。
        LaunchedEffect(state.display.follow) {
            if (state.display.follow && followStateSnapshot.value.manualPause) {
                followStateCallback.value(followStateSnapshot.value.copy(manualPause = false))
            }
        }
        LaunchedEffect(
            listState,
            state.display.follow,
            followState.manualPause,
        ) {
            if (!state.display.follow || !followState.manualPause) return@LaunchedEffect
            snapshotFlow { listState.isScrollInProgress }
                .collectLatest { scrolling ->
                    if (scrolling) return@collectLatest
                    delay(LYRICS_FOLLOW_RESUME_DELAY_MS)
                    if (listState.isScrollInProgress) return@collectLatest
                    val current = followStateSnapshot.value
                    if (!current.manualPause) return@collectLatest
                    val layout = listState.layoutInfo
                    val activeItem =
                        layout.visibleItemsInfo.firstOrNull { item ->
                            item.index == activeIndexState.value
                        }
                    val activeLineCanResume =
                        activeItem != null &&
                            lyricsLineCanResumeFollow(
                                viewportStart = layout.viewportStartOffset,
                                viewportEnd = layout.viewportEndOffset,
                                itemOffset = activeItem.offset,
                                itemSize = activeItem.size,
                            )
                    val settled =
                        current.onUserScrollSettled(
                            displayFollow = displayFollowState.value,
                            activeLineCanResume = activeLineCanResume,
                            elapsedSinceStopMs = LYRICS_FOLLOW_RESUME_DELAY_MS,
                        )
                    if (settled != current) followStateCallback.value(settled)
                }
        }
        LaunchedEffect(
            state.activeIndex,
            state.display,
            state.document,
            state.rows.size,
            state.text,
            followState.manualPause,
            followState.restoreToken,
        ) {
            if (!state.display.follow || followState.manualPause) return@LaunchedEffect
            val suppressedIndex = suppressCenteringForIndex
            if (suppressedIndex != null) {
                suppressCenteringForIndex = null
                if (state.activeIndex != suppressedIndex) return@LaunchedEffect
            }
            listState.animateToCenteredItem(
                target = state.activeIndex,
                itemSpacingPx = itemSpacingPx,
                heightOf = ::heightOf,
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().nestedScroll(nestedScrollConnection),
            contentPadding =
                PaddingValues(
                    start = CinefinSpacing.Space6,
                    end = CinefinSpacing.Space6,
                    top = verticalPadding,
                    bottom = verticalPadding,
                ),
            // 行块间距随「行距」档位加减（基准 12dp）
            verticalArrangement = Arrangement.spacedBy(state.text.gapDp(LYRICS_ROW_GAP_BASE_DP).dp),
        ) {
            itemsIndexed(state.rows) { index, row ->
                val active = index == state.activeIndex
                val startMs = row.startMs
                // 去掉当前行前的「杠」，只用字重与颜色区分，字号保持一致
                Column(
                    modifier =
                        Modifier.fillMaxWidth()
                            .clip(CinefinShapes.Xs)
                            .semantics { selected = active }
                            .clickable(enabled = startMs != null) {
                                startMs?.let { positionMs ->
                                    val outcome =
                                        lyricsLineClickFollowOutcome(
                                            followPausedByUser = followState.manualPause,
                                            displayFollow = state.display.follow,
                                            clickedIndex = index,
                                            activeIndex = state.activeIndex,
                                        )
                                    followStateCallback.value(
                                        followStateSnapshot.value.copy(
                                            manualPause = outcome.followPausedByUser
                                        )
                                    )
                                    suppressCenteringForIndex = outcome.suppressCenteringForIndex
                                    onLineClick(positionMs)
                                }
                            }
                            .onSizeChanged { size -> rowHeights[index] = size.height }
                            .padding(vertical = LYRICS_ROW_VERTICAL_PADDING)
                ) {
                    // W28-MUSIC：有逐字数据时当前行按词递进高亮；无数据回落整行高亮（原行为）。
                    // MUSIC-25/43：高亮色 = media.base（调色板覆盖后随封面色），已唱 100% / 未唱 55% alpha。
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
                                CinefinType.TitleMedium.copy(
                                        fontSize = lyricsMainTextSizeSp(active = true).sp
                                    )
                                    .lyricsScaled(state.text),
                            fontWeight = FontWeight.SemiBold,
                            textAlign = lyricsTextAlign(state.text),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Text(
                            text = row.mainText,
                            style =
                                CinefinType.TitleMedium.copy(
                                        fontSize = lyricsMainTextSizeSp(active).sp
                                    )
                                    .lyricsScaled(state.text),
                            color =
                                if (active) media.bright
                                else colors.onSurfaceVariant.copy(alpha = 0.4f),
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
                                CinefinType.BodyMedium.copy(
                                        fontSize = lyricsTranslationTextSizeSp(active).sp
                                    )
                                    .lyricsScaled(state.text),
                            color = if (active) media.bright else colors.onSurfaceVariant,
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

/**
 * 按歌词行的实际字体档位 / 可用宽度测量行高。
 *
 * 必须与 [LyricsLines] 的 Column + Text 布局逐项对应：主行样式、双语副行样式及间距、行块上下 padding。远跳只累加这里的真实高度，
 * 不再用上一行或可见行平均值估算。
 */
private fun measureLyricsRowHeight(
    textMeasurer: TextMeasurer,
    row: LyricsRow,
    active: Boolean,
    text: LyricsTextSettings,
    baseStyle: TextStyle,
    widthPx: Int,
    density: Density,
): Int {
    val constraints = Constraints(maxWidth = widthPx.coerceAtLeast(1))
    val mainStyle =
        baseStyle
            .merge(
                CinefinType.TitleMedium.copy(fontSize = lyricsMainTextSizeSp(active).sp)
                    .lyricsScaled(text)
            )
            .let { style -> if (active) style.copy(fontWeight = FontWeight.SemiBold) else style }
    val mainHeight =
        textMeasurer
            .measure(
                text = AnnotatedString(row.mainText),
                style = mainStyle,
                constraints = constraints,
            )
            .size
            .height
    val subText = row.subText
    val subHeight =
        if (subText == null) {
            0
        } else {
            val subStyle =
                baseStyle.merge(
                    CinefinType.BodyMedium.copy(fontSize = lyricsTranslationTextSizeSp(active).sp)
                        .lyricsScaled(text)
                )
            textMeasurer
                .measure(
                    text = AnnotatedString(subText),
                    style = subStyle,
                    constraints = constraints,
                )
                .size
                .height + with(density) { text.gapDp(LYRICS_SUB_GAP_BASE_DP).dp.roundToPx() }
        }
    val rowPadding = with(density) { LYRICS_ROW_VERTICAL_PADDING.roundToPx() * 2 }
    return mainHeight + subHeight + rowPadding
}

internal const val LYRICS_MAIN_BASE_SP = 18f
internal const val LYRICS_TRANSLATION_BASE_SP = 15f
internal const val LYRICS_ROW_GAP_BASE_DP = 12f
internal const val LYRICS_SUB_GAP_BASE_DP = 2f
private val LYRICS_ROW_VERTICAL_PADDING = 2.dp

internal fun lyricsMainTextSizeSp(@Suppress("UNUSED_PARAMETER") active: Boolean): Float =
    LYRICS_MAIN_BASE_SP

internal fun lyricsTranslationTextSizeSp(@Suppress("UNUSED_PARAMETER") active: Boolean): Float =
    LYRICS_TRANSLATION_BASE_SP
