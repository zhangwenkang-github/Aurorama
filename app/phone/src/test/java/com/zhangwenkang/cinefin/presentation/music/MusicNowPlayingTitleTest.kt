package com.zhangwenkang.cinefin.presentation.music

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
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
        val itemId = UUID(0L, 1L)
        val title = "A long song title with a second line for the artist spacing test. ".repeat(4)
        val artist = "Test Artist"
        val album = "Test Album"
        val track = PlayerItem(title, itemId, "track", 0L)
        val song = MusicSong(itemId, title, album, artist, null, 10_000_000L, null)

        compose.setContent {
            CompositionLocalProvider(
                LocalDensity provides Density(LocalDensity.current.density, fontScale = 1.3f)
            ) {
                CinefinTheme {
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
                        onClose = {},
                        onPlayPause = {},
                        onPrevious = {},
                        onNext = {},
                        onSeek = {},
                        onCyclePlayMode = {},
                        onToggleLyricsOverlay = {},
                        onOpenEffects = {},
                        onOpenQueue = {},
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

        val titleNode = compose.onNodeWithText(title).assertIsDisplayed()
        val titleLayout = mutableListOf<TextLayoutResult>()
        titleNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(titleLayout) }
        assertEquals(2, titleLayout.single().lineCount)

        val titleBounds = titleNode.fetchSemanticsNode().boundsInRoot
        for (metadata in listOf(artist, album)) {
            val node = compose.onNodeWithText(metadata).assertIsDisplayed()
            assertTrue(
                "$metadata must be below the song title",
                node.fetchSemanticsNode().boundsInRoot.top >= titleBounds.bottom,
            )
        }
    }
}
