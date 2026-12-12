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
import com.zhangwenkang.cinefin.player.local.domain.SeekState
import com.zhangwenkang.cinefin.player.local.engine.EngineSwitchOutcome
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import io.mockk.verify
import java.io.IOException
import java.net.SocketTimeoutException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerNetworkRecoveryTest {
    private val scope = TestScope()

    @Before
    fun setUp() {
        mockkStatic(ViewModel::viewModelScope)
        every { any<ViewModel>().viewModelScope } returns scope.backgroundScope
        mockkStatic(SystemClock::class)
        every { SystemClock.elapsedRealtime() } answers { 5_000L + scope.testScheduler.currentTime }
    }

    @After
    fun tearDown() {
        unmockkStatic(SystemClock::class)
        unmockkStatic(ViewModel::viewModelScope)
    }

    @Test
    fun exoAllowsDirectStreamToRecoverBeforeSecondReopenAndStopsAtBudget() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        val first = fatalNetworkError()
        fixture.fail(first)
        assertEquals(1, fixture.prepares)

        advanceClock(48L)
        fixture.viewModel.onPlayerError(first)
        assertEquals("Repeated callback must leave the next retry available", 1, fixture.prepares)

        val second = httpReopenError()
        fixture.fail(second)
        assertEquals("Give the origin time to recover before reopening again", 1, fixture.prepares)
        fixture.viewModel.onPlayerError(second)
        advanceClock(2_951L)
        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
        advanceClock(1L)
        assertEquals("A distinct fatal error must still get its second retry", 2, fixture.prepares)
        assertEquals(listOf(1 to 15_000L, 1 to 15_000L), fixture.seeks)
        assertNull(fixture.viewModel.uiState.value.playerError)

        fixture.viewModel.onPlayerError(second)
        assertEquals(2, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)

        advanceClock(1_000L)
        fixture.fail(fatalNetworkError())
        assertEquals(2, fixture.prepares)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun briefReadyDoesNotResetSpacingOrBudgetAndCancelsDelayedWork() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        advanceClock(48L)
        fixture.ready()
        fixture.fail(httpReopenError())
        advanceClock(2_951L)
        assertEquals(1, fixture.prepares)
        fixture.ready()
        advanceClock(1L)
        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun exoRetryKeepsLastPlayingPositionWhenReopenClearsTracks() = scope.runTest {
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
        advanceClock(3_000L)
        assertEquals(listOf(1 to 18_477L, 1 to 18_477L), fixture.seeks)

        fixture.fail(fatalNetworkError())
        assertNotNull(fixture.viewModel.uiState.value.playerError)
        fixture.viewModel.retryPlayerError()
        assertEquals(3, fixture.prepares)
        assertEquals(List(3) { 1 to 18_477L }, fixture.seeks)
    }

    @Test
    fun exoRetryCannotTransferPositionToAnotherSourceOfSameEpisode() = scope.runTest {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.attachSource("source-a")
        fixture.fail(fatalNetworkError())
        // The new source can already be visible when the empty track callback arrives.
        fixture.attachSource("source-b", notifyTransition = false)
        fixture.viewModel.onTracksChanged(Tracks.EMPTY)
        fixture.fail(fatalNetworkError())
        advanceClock(3_000L)
        assertEquals(2, fixture.prepares)
        assertEquals(listOf(1 to 15_000L), fixture.seeks)
    }

    @Test
    fun exoIgnoresErrorThatDoesNotBelongToTheActivePlayer() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.viewModel.onPlayerError(fatalNetworkError())
        assertEquals(0, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
    }

    @Test
    fun exoCoalescesSameErrorWhileOwnedSeekWaitsForItsRetry() = scope.runTest {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        every { fixture.seekSink.ownedSeekTargetMs(player) } returns 27_000L
        every { fixture.seekSink.retryOwnedFailedSeek(player) } returns true
        val first = fatalNetworkError()
        fixture.fail(first)
        advanceClock(1_000L)
        fixture.viewModel.onPlayerError(first)
        verify(exactly = 1) { fixture.seekSink.retryOwnedFailedSeek(player) }
        assertEquals(0, fixture.prepares)

        every { fixture.seekSink.retryOwnedFailedSeek(player) } returns false
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
        assertEquals(listOf(1 to 27_000L), fixture.seeks)
    }

    @Test
    fun mpvKeepsTimeBasedDebounceForNativeCallbacks() = scope.runTest {
        val player = mockk<MPVPlayer>(relaxed = true)
        every { player.usesNativeReadDeadline() } returns false
        every { player.confirmedPosition() } returns 15_000L
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_MPV)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)

        advanceClock(1_000L)
        fixture.fail(fatalNetworkError())
        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)

        advanceClock(2_000L)
        fixture.fail(fatalNetworkError())
        assertEquals(2, fixture.prepares)
    }

    @Test
    fun exoDelayDoesNotReopenAfterPauseThenPlay() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        advanceClock(48L)
        fixture.fail(httpReopenError())

        fixture.viewModel.requestLocalPlayback(false)
        fixture.viewModel.requestLocalPlayback(true)
        advanceClock(3_000L)

        assertEquals(1, fixture.prepares)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun exoDelayDoesNotOverwriteNewUserSeek() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        advanceClock(48L)
        fixture.fail(httpReopenError())

        every { fixture.seekSink.userSeekGeneration } returns 1L
        every { fixture.seekSink.seekOwnsBuffering } returns true
        every { fixture.seekSink.ownedSeekTargetMs(any()) } returns 27_000L
        advanceClock(3_000L)

        assertEquals(1, fixture.prepares)
        assertEquals(listOf(1 to 15_000L), fixture.seeks)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
        verify(exactly = 0) { fixture.seekSink.failOwnedNetworkSeek(any()) }
        verify(exactly = 0) { fixture.seekSink.onEngineError(any(), any()) }

        fixture.viewModel.retryPlayerError()
        assertEquals(2, fixture.prepares)
        assertEquals(
            "The active seek should choose where to land",
            listOf(1 to 15_000L),
            fixture.seeks,
        )
    }

    @Test
    fun pauseDuringDelayLeavesNewSeekFreeToRetryItsOwnFailure() = scope.runTest {
        val player = mockk<ExoPlayer>(relaxed = true)
        val fixture = Session(player, PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        fixture.fail(httpReopenError())
        every { fixture.seekSink.userSeekGeneration } returns 2L
        every { fixture.seekSink.ownedSeekTargetMs(player) } returns 27_000L
        fixture.viewModel.requestLocalPlayback(false)
        advanceClock(3_000L)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
        verify(exactly = 0) { fixture.seekSink.failOwnedNetworkSeek(any()) }
        verify(exactly = 0) { fixture.seekSink.onEngineError(any(), any()) }
        every { fixture.seekSink.retryOwnedFailedSeek(player) } returns true
        fixture.viewModel.retryPlayerError()
        assertNull(fixture.viewModel.uiState.value.playerError)
        assertEquals(1, fixture.prepares)
        assertEquals(listOf(1 to 15_000L), fixture.seeks)
    }

    @Test
    fun exoDelayIsCancelledOnExplicitExit() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        fixture.fail(httpReopenError())
        fixture.viewModel.onExplicitVideoExit()
        advanceClock(3_000L)
        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun exoFailedBackendSwitchDoesNotFailNewSeekOrReopenOldPosition() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        fixture.fail(httpReopenError())
        coEvery { fixture.holder.switchBackendInPlace(any(), any(), any(), any(), any()) } coAnswers
            {
                every { fixture.seekSink.userSeekGeneration } returns 1L
                EngineSwitchOutcome.Failure("rollback", rolledBack = true)
            }
        val result = fixture.viewModel.switchBackend()
        assertEquals(BackendSwitchResult.Failure("rollback", keptPreviousBackend = true), result)
        advanceClock(3_000L)
        assertNotNull(fixture.viewModel.uiState.value.playerError)
        verify(exactly = 0) { fixture.seekSink.failOwnedNetworkSeek(any()) }
        verify(exactly = 0) { fixture.seekSink.onEngineError(any(), any()) }
        assertEquals(1, fixture.prepares)
    }

    @Test
    fun exoDelayDoesNotResumeOldWorkAfterSwitchingAwayAndBack() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.attachSource("source-a", notifyTransition = false)
        fixture.fail(fatalNetworkError())
        advanceClock(48L)
        fixture.fail(httpReopenError())

        fixture.attachSource("source-b")
        fixture.attachSource("source-a")
        advanceClock(3_000L)

        assertEquals(1, fixture.prepares)
        assertNull(fixture.viewModel.uiState.value.playerError)
    }

    @Test
    fun exoDelayDoesNotLoseThirdDistinctFatalError() = scope.runTest {
        val fixture =
            Session(mockk<ExoPlayer>(relaxed = true), PlayerViewModel.PLAYER_BACKEND_EXOPLAYER)
        fixture.fail(fatalNetworkError())
        advanceClock(48L)
        fixture.fail(httpReopenError())
        val third = fatalNetworkError()
        fixture.fail(third)

        assertEquals(third.errorCodeName, fixture.viewModel.uiState.value.playerError?.codeName)
        advanceClock(3_000L)
        assertEquals(1, fixture.prepares)
        assertEquals(third.errorCodeName, fixture.viewModel.uiState.value.playerError?.codeName)
    }

    @Test
    fun exoStartupAndTranscodeKeepImmediateRecovery() = scope.runTest {
        val startup =
            Session(
                mockk<ExoPlayer>(relaxed = true),
                PlayerViewModel.PLAYER_BACKEND_EXOPLAYER,
                alreadyStarted = false,
            )
        startup.fail(fatalNetworkError())
        startup.fail(httpReopenError())
        assertEquals(1, startup.prepares)
        assertNotNull(startup.viewModel.uiState.value.playerError)

        val transcode =
            Session(
                mockk<ExoPlayer>(relaxed = true),
                PlayerViewModel.PLAYER_BACKEND_EXOPLAYER,
                sourceUrl = "https://test.invalid/master.m3u8?startTimeTicks=0",
            )
        transcode.fail(fatalNetworkError())
        transcode.fail(httpReopenError())
        assertEquals(2, transcode.prepares)
    }

    private fun advanceClock(ms: Long) {
        scope.testScheduler.advanceTimeBy(ms)
        scope.testScheduler.runCurrent()
    }

    private fun httpReopenError() =
        ExoPlaybackException.createForSource(
            IOException("Requested range not satisfiable"),
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )

    private fun fatalNetworkError() =
        ExoPlaybackException.createForSource(
            SocketTimeoutException(),
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
        )

    private class Session(
        private val player: Player,
        backend: String,
        alreadyStarted: Boolean = true,
        sourceUrl: String = "https://test.invalid/video.mp4",
    ) {
        private var state = Player.STATE_READY
        private var playerError: PlaybackException? = null
        private var playWhenReady = true
        var prepares = 0
            private set

        val seeks = mutableListOf<Pair<Int, Long>>()
        val holder = mockk<PlayerHolder>(relaxed = true)
        val seekSink = mockk<PlaybackSeekSink>(relaxed = true)
        val viewModel: PlayerViewModel

        init {
            val uri = mockk<Uri>()
            every { uri.toString() } returns sourceUrl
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
            every { player.playWhenReady } answers { playWhenReady }
            every { player.playWhenReady = any() } answers { playWhenReady = firstArg() }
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
            every { holder.currentEngine } returns null
            every { seekSink.ownedSeekTargetMs(player) } returns null
            every { seekSink.failOwnedNetworkSeek(player) } returns null
            every { seekSink.coordinator } returns SeekRequestCoordinator()
            every { seekSink.state } returns SeekState.Idle
            every { seekSink.stateFlow } returns MutableStateFlow<SeekState>(SeekState.Idle)
            every { holder.existingPlayer } returns player
            every { holder.backend } returns backend
            every { holder.player } returns player
            every { holder.seekSink } returns seekSink
            val preferences = mockk<SharedPreferences>(relaxed = true)
            every { preferences.getString(any(), any()) } answers { secondArg() }
            every { preferences.getStringSet(any(), any()) } answers { secondArg() }
            viewModel =
                PlayerViewModel(
                    application =
                        mockk(relaxed = true) {
                            every { filesDir } returns
                                java.io.File("build/tmp/playerNetworkRecovery")
                        },
                    repository = mockk(),
                    playbackPositionWriter = mockk(),
                    appPreferences = AppPreferences(preferences),
                    playerHolder = holder,
                    savedStateHandle = SavedStateHandle(),
                    sleepTimerController = mockk(relaxed = true),
                    playbackCoordinator = mockk(),
                    jellyfinApi = mockk { every { userId } returns null },
                )
            if (alreadyStarted) viewModel.onPlaybackStateChanged(Player.STATE_READY)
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

        fun ready() {
            state = Player.STATE_READY
            playerError = null
            viewModel.onPlaybackStateChanged(state)
        }

        fun fail(error: PlaybackException) {
            state = Player.STATE_IDLE
            playerError = error
            viewModel.onPlayerError(error)
        }
    }
}
