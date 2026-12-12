package com.zhangwenkang.cinefin.player.local.presentation

import android.content.SharedPreferences
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlaybackException
import androidx.media3.exoplayer.ExoPlayer
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_MEDIA_SOURCE_ID
import com.zhangwenkang.cinefin.player.local.domain.SeekRequestCoordinator
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.net.SocketTimeoutException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class PlayerNetworkRecoveryTest {
    private var nowMs = 5_000L

    @Before
    fun setUp() {
        val scope = CoroutineScope(Job().apply { cancel() } + Dispatchers.Unconfined)
        mockkStatic(ViewModel::viewModelScope)
        every { any<ViewModel>().viewModelScope } returns scope
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { nowMs }
    }

    @After
    fun tearDown() {
        unmockkStatic(SystemClock::class)
        unmockkStatic(ViewModel::viewModelScope)
    }

    @Test
    fun exoRetriesEachNewFatalErrorWithinWindowAndStopsAtBudget() {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        val first = fatalNetworkError()
        fixture.fail(first)
        assertEquals(1, fixture.prepares)

        nowMs += 1_000
        fixture.viewModel.onPlayerError(first)
        assertEquals("Repeated callback must leave the next retry available", 1, fixture.prepares)

        val second = fatalNetworkError()
        fixture.fail(second)
        assertEquals("A new fatal error must trigger the second recovery", 2, fixture.prepares)
        assertEquals(listOf(1 to 15_000L, 1 to 15_000L), fixture.seeks)
        assertNull(fixture.viewModel.uiState.value.playerError)

        fixture.viewModel.onPlayerError(second)
        assertEquals(2, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)

        nowMs += 1_000
        fixture.fail(fatalNetworkError())
        assertEquals(2, fixture.prepares)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun exoRetryKeepsLastPlayingPositionWhenReopenClearsTracks() {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.attachSource("source-a")
        every { player.currentPosition } returns 18_477L
        fixture.viewModel.onIsPlayingChanged(true)
        val generation = fixture.viewModel.uiState.value.playbackRequestGeneration

        fixture.fail(fatalNetworkError())
        assertEquals(listOf(1 to 18_477L), fixture.seeks)
        fixture.viewModel.onTracksChanged(Tracks.EMPTY)
        assertEquals(generation + 1, fixture.viewModel.uiState.value.playbackRequestGeneration)
        fixture.fail(fatalNetworkError())
        assertEquals(listOf(1 to 18_477L, 1 to 18_477L), fixture.seeks)

        fixture.fail(fatalNetworkError())
        assertNotNull(fixture.viewModel.uiState.value.playerError)
        fixture.viewModel.retryPlayerError()
        assertEquals(3, fixture.prepares)
        assertEquals(List(3) { 1 to 18_477L }, fixture.seeks)
    }

    @Test
    fun exoRetryCannotTransferPositionToAnotherSourceOfSameEpisode() {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.attachSource("source-a")
        fixture.fail(fatalNetworkError())
        // The new source can already be visible when the empty track callback arrives.
        fixture.attachSource("source-b", notifyTransition = false)
        fixture.viewModel.onTracksChanged(Tracks.EMPTY)
        fixture.fail(fatalNetworkError())
        assertEquals(2, fixture.prepares)
        assertEquals(listOf(1 to 15_000L), fixture.seeks)
    }

    @Test
    fun exoIgnoresErrorThatDoesNotBelongToTheActivePlayer() {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.viewModel.onPlayerError(fatalNetworkError())
        assertEquals(0, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
    }

    @Test
    fun exoCoalescesSameErrorWhileOwnedSeekWaitsForItsRetry() {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        every { fixture.seekSink.ownedSeekTargetMs(player) } returns 27_000L
        every { fixture.seekSink.retryOwnedFailedSeek(player) } returns true
        val first = fatalNetworkError()
        fixture.fail(first)
        nowMs += 1_000
        fixture.viewModel.onPlayerError(first)
        verify(exactly = 1) { fixture.seekSink.retryOwnedFailedSeek(player) }
        assertEquals(0, fixture.prepares)

        every { fixture.seekSink.retryOwnedFailedSeek(player) } returns false
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
        assertEquals(listOf(1 to 27_000L), fixture.seeks)
    }

    @Test
    fun mpvKeepsTimeBasedDebounceForNativeCallbacks() {
        val player = mockk<MPVPlayer>(relaxed = true)
        every { player.usesNativeReadDeadline() } returns false
        every { player.confirmedPosition() } returns 15_000L
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_MPV)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)

        nowMs += 1_000
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)

        nowMs += 2_000
        fixture.fail(fatalNetworkError())
        assertEquals(2, fixture.prepares)
    }

    private fun fatalNetworkError() =
        ExoPlaybackException.createForSource(
            SocketTimeoutException(),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )

    private class Session(private val player: Player, backend: String) {
        private var state = Player.STATE_READY
        private var playerError: PlaybackException? = null
        var prepares = 0
            private set

        val seeks = mutableListOf<Pair<Int, Long>>()
        val seekSink = mockk<PlaybackSeekSink>(relaxed = true)
        val viewModel: PlayerViewModel

        init {
            val uri = mockk<Uri>()
            every { uri.toString() } returns "https://test.invalid/video.mp4"
            val mediaItem =
                MediaItem.Builder()
                    .setUri(uri)
                    .setMediaId("11111111-1111-1111-1111-111111111111")
                    .build()
            val timeline = mockk<Timeline>()
            every { timeline.isEmpty } returns false
            every { player.playbackState } answers { state }
            every { player.playerError } answers { playerError }
            every { player.isPlaying } answers { state == Player.STATE_READY }
            every { player.currentMediaItem } returns mediaItem
            every { player.currentMediaItemIndex } returns 1
            every { player.mediaItemCount } returns 2
            every { player.currentPosition } returns 15_000L
            every { player.bufferedPosition } returns 17_000L
            every { player.playWhenReady } returns true
            every { player.currentTracks } returns Tracks.EMPTY
            every { player.currentTimeline } returns timeline
            every { player.prepare() } answers
                {
                    prepares++
                    playerError = null
                    state = Player.STATE_BUFFERING
                }
            every { player.seekTo(any(), any()) } answers
                {
                    seeks += firstArg<Int>() to secondArg<Long>()
                }
            val holder = mockk<PlayerHolder>(relaxed = true)
            every { seekSink.ownedSeekTargetMs(player) } returns null
            every { seekSink.failOwnedNetworkSeek(player) } returns null
            every { seekSink.coordinator } returns SeekRequestCoordinator()
            every { holder.existingPlayer } returns player
            every { holder.backend } returns backend
            every { holder.player } returns player
            every { holder.seekSink } returns seekSink
            val preferences = mockk<SharedPreferences>(relaxed = true)
            every { preferences.getString(any(), any()) } answers { secondArg() }
            every { preferences.getStringSet(any(), any()) } answers { secondArg() }
            viewModel =
                PlayerViewModel(
                    application = mockk(relaxed = true),
                    repository = mockk(),
                    playbackPositionWriter = mockk(),
                    appPreferences = AppPreferences(preferences),
                    playerHolder = holder,
                    savedStateHandle = SavedStateHandle(),
                    sleepTimerController = mockk(relaxed = true),
                    playbackCoordinator = mockk(),
                    jellyfinApi = mockk(),
                )
            viewModel.onPlaybackStateChanged(Player.STATE_READY)
        }

        @Suppress("DEPRECATION")
        fun attachSource(sourceId: String, notifyTransition: Boolean = true) {
            val extras = mockk<Bundle>(relaxed = true)
            every { extras.getParcelable<android.os.Parcelable>(any()) } returns null
            every { extras.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID) } returns sourceId
            val item =
                requireNotNull(player.currentMediaItem)
                    .buildUpon()
                    .setMediaMetadata(MediaMetadata.Builder().setExtras(extras).build())
                    .build()
            every { player.currentMediaItem } returns item
            if (notifyTransition) {
                viewModel.onMediaItemTransition(
                    item,
                    Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
                )
            }
        }

        fun fail(error: PlaybackException) {
            state = Player.STATE_IDLE
            playerError = error
            viewModel.onPlayerError(error)
        }
    }
}
