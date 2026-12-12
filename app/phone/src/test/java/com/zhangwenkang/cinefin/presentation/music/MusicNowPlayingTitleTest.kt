package com.zhangwenkang.cinefin.presentation.music

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.music.data.MusicPlayMode
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsRow
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsTextSettings
import com.zhangwenkang.cinefin.music.presentation.MusicModeViewModel
import com.zhangwenkang.cinefin.music.presentation.MusicNowPlayingScreen
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w393dp-h873dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MusicNowPlayingTitleTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `two line title stays above artist and album with large text`() {
        setNowPlaying(title = LONG_TITLE)

        val titleNode = compose.onNodeWithText(LONG_TITLE).assertIsDisplayed()
        val titleLayout = mutableListOf<TextLayoutResult>()
        titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
        assertEquals(2, titleLayout.single().lineCount)

        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        for (metadata in listOf(ARTIST, ALBUM)) {
            val node = compose.onNodeWithText(metadata).assertIsDisplayed()
            assertTrue(
                "$metadata must be below the song title",
                node.fetchSemanticsNode().boundsInRoot.top >= titleBounds.bottom,
            )
        }
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun landscapePhoneSongScrollsAndSeeksWithoutLeavingTrack() {
        assertLandscapeSongScrollsAndSeeks()
    }

    @Test
    @Config(qualifiers = "w1138dp-h711dp-land")
    fun landscapePadSongScrollsAndSeeksWithoutLeavingTrack() {
        assertLandscapeSongScrollsAndSeeks()
    }

    private fun assertLandscapeSongScrollsAndSeeks() {
        val rows = List(30) { LyricsRow(it * 1000L, "原文 $it", "译文 $it") }
        val seeks = mutableListOf<Long>()
        setNowPlaying(
            title = "横屏歌曲",
            lyricsState = MusicModeViewModel.LyricsUiState(rows = rows, activeIndex = 0),
            onSeekLyricLine = { seeks.add(it) },
        )

        compose.onNodeWithText("横屏歌曲").assertIsDisplayed()
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToIndex(25)
        compose.onNodeWithText("译文 25", useUnmergedTree = true).assertIsDisplayed()
        compose.onNodeWithText("原文 25").performClick()
        assertEquals(listOf(25_000L), seeks)
        compose.onNodeWithText("横屏歌曲").assertIsDisplayed()
        compose.onNodeWithContentDescription("上下文菜单").performClick()
        compose.onNodeWithText("歌词显示设置").performClick()
        compose.onNodeWithText("显示设置").assertIsDisplayed()
    }

    @Test fun lyricsHideTimelineOnPortraitPhone() = assertLyricsHideTimeline()

    @Test
    @Config(qualifiers = "w711dp-h1138dp-port")
    fun lyricsHideTimelineOnPortraitPad() = assertLyricsHideTimeline()

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun lyricsHideTimelineOnLandscapePhone() = assertLyricsHideTimeline()

    @Test
    @Config(qualifiers = "w1138dp-h711dp-land")
    fun lyricsHideTimelineOnLandscapePad() = assertLyricsHideTimeline()

    private fun assertLyricsHideTimeline() {
        var plays = 0
        setNowPlaying(
            title = "Timeline",
            lyricsState = scrollingLyrics(),
            onPlayPause = { plays++ },
        )
        val progress = compose.onNodeWithContentDescription("播放进度")
        val elapsed = compose.onNodeWithText("0:00")
        val duration = compose.onNodeWithText("1:00", substring = true)
        val play = compose.onNodeWithContentDescription("播放")
        val progressTop = progress.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        val playTop = play.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top
        elapsed.assertIsDisplayed()
        duration.assertIsDisplayed()

        compose.onNodeWithText("歌词").performClick()
        compose.onNodeWithText("歌词").assertIsSelected()
        progress.assertDoesNotExist()
        elapsed.assertDoesNotExist()
        duration.assertDoesNotExist()
        val list =
            compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
        val lyricsBottom = list.fetchSemanticsNode().boundsInRoot.bottom
        assertTrue(lyricsBottom > progressTop)
        assertEquals(playTop, play.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.top, 1f)
        play.performClick()
        assertEquals(1, plays)
        compose.onNodeWithText("歌曲").performClick()
        progress.assertIsDisplayed()
        elapsed.assertIsDisplayed()
        duration.assertIsDisplayed()
    }

    @Test
    fun `song lyric preview opens lyrics while controls stay shared`() {
        setNowPlaying(
            title = "Preview",
            lyricsState =
                MusicModeViewModel.LyricsUiState(
                    rows = listOf(LyricsRow(startMs = 0L, mainText = "第一句")),
                    activeIndex = 0,
                ),
        )

        compose.onNodeWithContentDescription("歌词预览，打开歌词").performClick()

        compose.onNodeWithText("歌词").assertIsSelected()
        compose.onNodeWithContentDescription("播放队列").assertIsDisplayed()
        compose.onNodeWithContentDescription("上一曲").assertIsDisplayed()
    }

    @Test
    fun `song preview and lyrics page honor explicit center alignment`() {
        val lyric = "潮汐之后的第一句"
        setNowPlaying(
            title = "Alignment",
            lyricsState =
                MusicModeViewModel.LyricsUiState(
                    rows = listOf(LyricsRow(startMs = 0L, mainText = lyric)),
                    activeIndex = 0,
                    text = LyricsTextSettings(alignment = LyricsAlignment.CENTER),
                ),
        )

        fun currentAlignment(): TextAlign {
            val layouts = mutableListOf<TextLayoutResult>()
            compose.onNodeWithText(lyric, useUnmergedTree = true).performSemanticsAction(
                SemanticsActions.GetTextLayoutResult
            ) {
                it(layouts)
            }
            return layouts.single().layoutInput.style.textAlign
        }

        assertEquals(TextAlign.Center, currentAlignment())
        compose.onNodeWithContentDescription("歌词预览，打开歌词").performClick()
        assertEquals(TextAlign.Center, currentAlignment())
    }

    @Test
    fun `desktop display switch lives in lyrics settings opened from the menu`() {
        var toggles = 0
        setNowPlaying(title = "Toolbar", onToggleLyricsOverlay = { toggles++ })
        compose.onNodeWithContentDescription("歌词显示设置").assertDoesNotExist()
        compose.onNodeWithContentDescription("上下文菜单").performClick()
        compose.onNodeWithText("桌面歌词").assertDoesNotExist()
        compose.onNodeWithText("歌词显示设置").performClick()
        compose.onNodeWithText("显示设置").assertIsDisplayed()
        compose.onNodeWithText("桌面显示").assertIsOff().performClick()
        assertEquals(1, toggles)
    }

    @Test
    fun `portrait song title artist and album form a centered block`() {
        val title = "Centered title"
        setNowPlaying(title = title)

        val progress = compose.onNodeWithContentDescription("播放进度").fetchSemanticsNode()
        val titleBounds = compose.onNodeWithText(title).fetchSemanticsNode().boundsInRoot
        val artistBounds = compose.onNodeWithText(ARTIST).fetchSemanticsNode().boundsInRoot
        val albumBounds = compose.onNodeWithText(ALBUM).fetchSemanticsNode().boundsInRoot
        val centerX = progress.boundsInRoot.center.x
        assertEquals(centerX, titleBounds.center.x, 2f)
        assertEquals(centerX, (artistBounds.left + albumBounds.right) / 2f, 2f)
    }

    @Test
    @Config(qualifiers = "w1138dp-h711dp-land")
    fun `Pad shows seven adjacent lyrics beside the track above the controls`() {
        val title = "Pad song"
        setNowPlaying(
            title = title,
            lyricsState =
                MusicModeViewModel.LyricsUiState(
                    rows =
                        List(31) { index ->
                            LyricsRow(startMs = 1000L * index, mainText = "第 ${index + 1} 句")
                        },
                    activeIndex = 15,
                ),
        )

        val titleBounds =
            compose.onNodeWithText(title).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val progressBounds =
            compose
                .onNodeWithContentDescription("播放进度")
                .assertIsDisplayed()
                .fetchSemanticsNode()
                .boundsInRoot
        var previousBottom = 0f
        for (line in 13..19) {
            val bounds =
                compose
                    .onNodeWithText("第 $line 句", useUnmergedTree = true)
                    .assertIsDisplayed()
                    .fetchSemanticsNode()
                    .boundsInRoot
            assertTrue(bounds.left > titleBounds.left)
            assertTrue(bounds.top >= previousBottom)
            assertTrue(bounds.bottom < progressBounds.top)
            previousBottom = bounds.bottom
        }
    }

    @Test
    fun `horizontal swipe reaches matching lyrics tab`() {
        setNowPlaying(title = "Swipe")

        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performTouchInput { swipeLeft() }
        compose.waitForIdle()

        compose.onNodeWithText("歌词").assertIsSelected()
        compose.onNodeWithContentDescription("播放队列").assertIsDisplayed()
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.HorizontalScrollAxisRange))
            .performTouchInput { swipeRight() }
        compose.waitForIdle()
        compose.onNodeWithText("Swipe").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `landscape compact layout keeps a long title and key controls operable with large text`() {
        var actualWidthDp = 0f
        var actualHeightDp = 0f
        var actualFontScale = 0f
        var closeCalls = 0
        var previousCalls = 0
        var playPauseCalls = 0
        var nextCalls = 0
        var playModeCalls = 0
        var effectsCalls = 0
        var queueCalls = 0

        setNowPlaying(
            title = LONG_TITLE,
            onMeasured = { widthDp, heightDp, fontScale ->
                actualWidthDp = widthDp
                actualHeightDp = heightDp
                actualFontScale = fontScale
            },
            onClose = { closeCalls += 1 },
            onPrevious = { previousCalls += 1 },
            onPlayPause = { playPauseCalls += 1 },
            onNext = { nextCalls += 1 },
            onCyclePlayMode = { playModeCalls += 1 },
            onOpenEffects = { effectsCalls += 1 },
            onOpenQueue = { queueCalls += 1 },
        )

        println(
            "M02 landscape fixture: width=${actualWidthDp}dp height=${actualHeightDp}dp " +
                "fontScale=${actualFontScale} titleChars=${LONG_TITLE.length}"
        )
        assertTrue("expected landscape width, actual=${actualWidthDp}dp", actualWidthDp > 840f)
        assertTrue(
            "expected compact short height, actual=${actualHeightDp}dp",
            actualHeightDp < 620f,
        )
        assertEquals(1.3f, actualFontScale, 0.001f)

        compose.onNodeWithText(LONG_TITLE).assertDisplayedAllowingScroll("song title")
        compose.onNodeWithText("$ARTIST · $ALBUM").assertDisplayedAllowingScroll("artist / album")

        compose
            .onNodeWithContentDescription("收起播放器")
            .assertDisplayedAllowingScroll("close")
            .performClick()
        compose
            .onNodeWithContentDescription("上一曲")
            .assertDisplayedAllowingScroll("previous")
            .performClick()
        compose
            .onNodeWithContentDescription("播放")
            .assertDisplayedAllowingScroll("play")
            .performClick()
        compose
            .onNodeWithContentDescription("下一曲")
            .assertDisplayedAllowingScroll("next")
            .performClick()
        compose
            .onNodeWithContentDescription("播放模式：顺序播放，单击切换")
            .assertDisplayedAllowingScroll("play mode")
            .performClick()
        compose
            .onNodeWithContentDescription("上下文菜单")
            .assertDisplayedAllowingScroll("context menu")
            .performClick()
        compose.onNodeWithText("音效").assertDisplayedAllowingScroll("effects").performClick()
        compose
            .onNodeWithContentDescription("播放队列")
            .assertDisplayedAllowingScroll("queue")
            .performClick()
        compose.onNodeWithText("歌词").assertDisplayedAllowingScroll("lyrics").performClick()
        compose.onNodeWithText("歌曲").assertDisplayedAllowingScroll("lyrics page").performClick()
        compose
            .onNodeWithContentDescription("播放队列")
            .assertDisplayedAllowingScroll("queue after lyrics")

        assertEquals(1, closeCalls)
        assertEquals(1, previousCalls)
        assertEquals(1, playPauseCalls)
        assertEquals(1, nextCalls)
        assertEquals(1, playModeCalls)
        assertEquals(1, effectsCalls)
        assertEquals(1, queueCalls)
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `landscape bilingual lyrics wrap and scroll above the shared controls with large text`() {
        val original =
            "A long line of lyrics that continues across the width of the screen. ".repeat(3).trim()
        val translation = "横屏换行之后，译文仍在原文下面。"
        val rows =
            listOf(LyricsRow(0L, original, translation)) +
                (1..10).map { LyricsRow(it * 1000L, "原文 $it", "译文 $it") }
        setNowPlaying(
            title = "双语横屏",
            lyricsState = MusicModeViewModel.LyricsUiState(rows = rows, activeIndex = 0),
        )
        compose.onNodeWithText("歌词").performClick()
        val main = compose.onNodeWithText(original, useUnmergedTree = true).assertIsDisplayed()
        val translated = compose.onNodeWithText(translation, useUnmergedTree = true)
        val layouts = mutableListOf<TextLayoutResult>()
        main.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val layout = layouts.single()
        assertTrue(layout.lineCount > 1)
        assertEquals(original.length, layout.getLineEnd(layout.lineCount - 1))
        val mainBottom = main.fetchSemanticsNode().boundsInRoot.bottom
        translated.assertIsDisplayed()
        val sub = translated.fetchSemanticsNode().boundsInRoot
        assertTrue(sub.top >= mainBottom)
        compose.onNodeWithContentDescription("播放进度").assertDoesNotExist()
        val play = compose.onNodeWithContentDescription("播放").assertIsDisplayed()
        assertTrue(sub.bottom <= play.fetchSemanticsNode().boundsInRoot.top)
        compose
            .onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .performScrollToIndex(rows.lastIndex)
        compose.onNodeWithText("译文 10", useUnmergedTree = true).assertIsDisplayed()
        for (control in listOf("播放模式：顺序播放，单击切换", "上一曲", "播放", "下一曲", "播放队列")) {
            compose.onNodeWithContentDescription(control).assertIsDisplayed().performClick()
        }
    }

    @Test
    fun `manual lyrics position and selected tab survive state restoration`() {
        val restoration = StateRestorationTester(compose)
        setNowPlaying(
            title = "Restoration",
            lyricsState = scrollingLyrics(),
            setContent = restoration::setContent,
        )
        compose.onNodeWithText("歌词").performClick()
        val list =
            compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
        val active = compose.onNodeWithText("原文 20", useUnmergedTree = true)
        active.assertIsDisplayed()
        list.performTouchInput {
            swipe(
                start = Offset(center.x, height * 0.8f),
                end = Offset(center.x, height * 0.15f),
                durationMillis = 420,
            )
        }
        active.assertIsNotDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        compose.onNodeWithText("歌词").assertIsSelected()
        active.assertIsNotDisplayed()
        compose.onNodeWithContentDescription("上下文菜单").performClick()
        compose.onNodeWithText("歌词显示设置").performClick()
        compose.onNodeWithText("继续跟随").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-land")
    fun `landscape song suspends on drag and resumes after a user drags near the current line`() {
        setNowPlaying(title = "Follow", lyricsState = scrollingLyrics())
        val list =
            compose.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
            )
        val active = compose.onNodeWithText("原文 20", useUnmergedTree = true)
        val initialY = active.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y
        list.performTouchInput {
            swipe(
                start = Offset(center.x, height * 0.8f),
                end = Offset(center.x, height * 0.15f),
                durationMillis = 420,
            )
        }
        active.assertIsNotDisplayed()
        list.performScrollToIndex(20)
        list.performTouchInput {
            swipe(start = center, end = center + Offset(0f, -24f), durationMillis = 500)
        }
        compose.mainClock.advanceTimeBy(1000L)
        val resumedY = active.assertIsDisplayed().fetchSemanticsNode().boundsInRoot.center.y
        compose.onNodeWithText("歌曲").assertIsSelected()
        assertEquals(initialY, resumedY, 2f)
    }

    private fun scrollingLyrics() =
        MusicModeViewModel.LyricsUiState(
            rows = List(100) { LyricsRow(it * 1000L, "原文 $it") },
            activeIndex = 20,
        )

    private fun setNowPlaying(
        title: String,
        onMeasured: (widthDp: Float, heightDp: Float, fontScale: Float) -> Unit = { _, _, _ -> },
        onClose: () -> Unit = {},
        onPrevious: () -> Unit = {},
        onPlayPause: () -> Unit = {},
        onNext: () -> Unit = {},
        onCyclePlayMode: () -> Unit = {},
        onOpenEffects: () -> Unit = {},
        onOpenQueue: () -> Unit = {},
        onSeekLyricLine: (Long) -> Unit = {},
        onToggleLyricsOverlay: () -> Unit = {},
        lyricsState: MusicModeViewModel.LyricsUiState = MusicModeViewModel.LyricsUiState(),
        setContent: (@Composable () -> Unit) -> Unit = { compose.setContent(it) },
    ) {
        val itemId = UUID(0L, 1L)
        val track = PlayerItem(title, itemId, "track", 0L)
        val song = MusicSong(itemId, title, ALBUM, ARTIST, null, 10_000_000L, null)

        setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1.3f)
            ) {
                CinefinTheme {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val measuredFontScale = LocalDensity.current.fontScale
                        SideEffect {
                            onMeasured(maxWidth.value, maxHeight.value, measuredFontScale)
                        }
                        MusicNowPlayingScreen(
                            queue = MusicQueue(items = listOf(track), source = QueueSource.MANUAL),
                            lyricsState = lyricsState,
                            isPlaying = false,
                            isRestored = false,
                            positionMs = 0L,
                            durationMs = 60_000L,
                            meta = song,
                            playMode = MusicPlayMode.SEQUENTIAL,
                            lyricsOverlayEnabled = false,
                            onClose = onClose,
                            onPlayPause = onPlayPause,
                            onPrevious = onPrevious,
                            onNext = onNext,
                            onSeek = {},
                            onCyclePlayMode = onCyclePlayMode,
                            onToggleLyricsOverlay = onToggleLyricsOverlay,
                            onOpenEffects = onOpenEffects,
                            onOpenQueue = onOpenQueue,
                            onOpenSleepTimer = {},
                            onOpenArtist = {},
                            onToggleFavorite = {},
                            onSelectLyricsLanguage = {},
                            onToggleLyricsBilingual = {},
                            onToggleLyricsFollow = {},
                            onSelectLyricsFontScale = {},
                            onSelectLyricsLineSpacing = {},
                            onSelectLyricsAlignment = {},
                            onSeekLyricLine = onSeekLyricLine,
                        )
                    }
                }
            }
        }
    }

    private fun SemanticsNodeInteraction.assertDisplayedAllowingScroll(
        label: String
    ): SemanticsNodeInteraction {
        if (runCatching { assertIsDisplayed() }.isFailure) {
            performScrollTo()
        }
        assertIsDisplayed()
        val bounds = fetchSemanticsNode().boundsInRoot
        println("$label bounds=$bounds")
        return this
    }

    private companion object {
        const val LONG_TITLE =
            "A long song title with a second line for the artist spacing test. " +
                "A long song title with a second line for the artist spacing test. " +
                "A long song title with a second line for the artist spacing test. " +
                "A long song title with a second line for the artist spacing test. "
        const val ARTIST = "Test Artist"
        const val ALBUM = "Test Album"
    }
}
