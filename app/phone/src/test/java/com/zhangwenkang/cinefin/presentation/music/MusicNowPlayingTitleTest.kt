package com.zhangwenkang.cinefin.presentation.music

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.music.data.MusicPlayMode
import com.zhangwenkang.cinefin.music.data.MusicSong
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
            .onNodeWithContentDescription("退出全屏")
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
            .onNodeWithContentDescription("下一首")
            .assertDisplayedAllowingScroll("next")
            .performClick()
        compose
            .onNodeWithContentDescription("播放模式：顺序播放，单击切换")
            .assertDisplayedAllowingScroll("play mode")
            .performClick()
        compose
            .onNodeWithContentDescription("音效")
            .assertDisplayedAllowingScroll("effects")
            .performClick()
        compose
            .onNodeWithContentDescription("队列")
            .assertDisplayedAllowingScroll("queue")
            .performClick()
        compose
            .onNodeWithContentDescription("歌词")
            .assertDisplayedAllowingScroll("lyrics")
            .performClick()
        compose
            .onNodeWithContentDescription("返回全屏播放")
            .assertDisplayedAllowingScroll("lyrics page")
            .performClick()
        compose
            .onNodeWithContentDescription("队列")
            .assertDisplayedAllowingScroll("queue after lyrics")

        assertEquals(1, closeCalls)
        assertEquals(1, previousCalls)
        assertEquals(1, playPauseCalls)
        assertEquals(1, nextCalls)
        assertEquals(1, playModeCalls)
        assertEquals(1, effectsCalls)
        assertEquals(1, queueCalls)
    }

    private fun setNowPlaying(
        title: String,
        onMeasured: (widthDp: Float, heightDp: Float, fontScale: Float) -> Unit = { _, _, _ -> },
        onClose: () -> Unit = {},
        onPrevious: () -> Unit = {},
        onPlayPause: () -> Unit = {},
        onNext: () -> Unit = {},
        onCyclePlayMode: () -> Unit = {},
        onOpenEffects: () -> Unit = {},
        onOpenLyrics: () -> Unit = {},
        onOpenQueue: () -> Unit = {},
    ) {
        val itemId = UUID(0L, 1L)
        val track = PlayerItem(title, itemId, "track", 0L)
        val song = MusicSong(itemId, title, ALBUM, ARTIST, null, 10_000_000L, null)

        compose.setContent {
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
                            lyricsState = MusicModeViewModel.LyricsUiState(),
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
                            onToggleLyricsOverlay = onOpenLyrics,
                            onOpenEffects = onOpenEffects,
                            onOpenQueue = onOpenQueue,
                            onOpenSleepTimer = {},
                            onOpenArtist = {},
                            onJumpQueueItem = {},
                            onMoveQueueItem = { _, _ -> },
                            onRemoveQueueItem = {},
                            onToggleFavorite = {},
                            onSelectLyricsLanguage = {},
                            onToggleLyricsBilingual = {},
                            onToggleLyricsFollow = {},
                            onSelectLyricsFontScale = {},
                            onSelectLyricsLineSpacing = {},
                            onSeekLyricLine = {},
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
