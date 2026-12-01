package com.zhangwenkang.cinefin.player.local.presentation

import com.zhangwenkang.cinefin.player.core.domain.models.PlaybackMediaIdentity
import com.zhangwenkang.cinefin.player.core.playback.AutomaticPlaybackRecoveryRequest
import com.zhangwenkang.cinefin.player.local.domain.AutomaticDecodeFallbackGate
import com.zhangwenkang.cinefin.player.local.domain.AutomaticDecodeFallbackInput
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryDecision
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryObservation
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryTracker
import com.zhangwenkang.cinefin.player.local.domain.playerInstanceMatchesPreference
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AutomaticPlaybackRecoveryTest {
    @Test
    fun `decode fallback is requested once for the current item despite repeats and progress`() {
        val gate = AutomaticDecodeFallbackGate { "automatic-1" }
        val input =
            decodeInput(
                itemId = EPISODE_ID,
                mediaSourceId = SOURCE_ID,
                playWhenReady = true,
            )

        val first = requireNotNull(gate.request(input))
        assertEquals(EPISODE_ID, first.itemId)
        assertEquals(SOURCE_ID, first.mediaSourceId)
        assertTrue(gate.hasPendingFor(EPISODE_ID, SOURCE_ID))
        assertNull(gate.request(input.copy(targetPositionMs = input.targetPositionMs + 5_000)))
        assertNull(
            gate.request(input.copy(codecCapabilityError = false, networkOrSourceError = true))
        )
        assertNull(gate.request(input.copy(currentBackend = "mpv", codecCapabilityError = true)))
    }

    @Test
    fun `a new playback item rearms exactly one automatic attempt`() {
        val gate = AutomaticDecodeFallbackGate()
        requireNotNull(gate.request(decodeInput(itemId = EPISODE_ID)))
        assertNull(gate.request(decodeInput(itemId = EPISODE_ID)))

        requireNotNull(gate.request(decodeInput(itemId = NEXT_EPISODE_ID)))
    }

    @Test
    fun `stale request cannot switch the next episode or source`() {
        val gate = AutomaticDecodeFallbackGate { "automatic-stale" }
        val request = requireNotNull(gate.request(decodeInput(itemId = EPISODE_ID)))

        assertNull(
            gate.consume(
                requestToken = request.token,
                currentIdentity = PlaybackMediaIdentity(NEXT_EPISODE_ID, SOURCE_ID),
                autoFallbackEnabled = true,
            )
        )
        assertNull(
            gate.consume(
                requestToken = request.token,
                currentIdentity = PlaybackMediaIdentity(EPISODE_ID, SOURCE_ID),
                autoFallbackEnabled = true,
            )
        )
    }

    @Test
    fun `late old item request cannot discard the next item request`() {
        val gate = AutomaticDecodeFallbackGate()
        val old = requireNotNull(gate.request(decodeInput(itemId = EPISODE_ID)))
        val current = requireNotNull(gate.request(decodeInput(itemId = NEXT_EPISODE_ID)))

        assertNull(
            gate.consume(
                requestToken = old.token,
                currentIdentity = PlaybackMediaIdentity(NEXT_EPISODE_ID, SOURCE_ID),
                autoFallbackEnabled = true,
            )
        )
        assertEquals(
            current,
            gate.consume(
                requestToken = current.token,
                currentIdentity = PlaybackMediaIdentity(NEXT_EPISODE_ID, SOURCE_ID),
                autoFallbackEnabled = true,
            ),
        )
    }

    @Test
    fun `late event from previous episode leaves the current request pending`() {
        val gate = AutomaticDecodeFallbackGate()
        val previous = requireNotNull(gate.request(decodeInput(itemId = EPISODE_ID)))
        val current = requireNotNull(gate.request(decodeInput(itemId = NEXT_EPISODE_ID)))
        val identity = PlaybackMediaIdentity(NEXT_EPISODE_ID, SOURCE_ID)
        assertNull(gate.consume(previous.token, identity, true))
        assertEquals(current, gate.consume(current.token, identity, true))
    }

    @Test
    fun `disabled setting invalidates a queued automatic request`() {
        val gate = AutomaticDecodeFallbackGate { "automatic-disabled" }
        val request = requireNotNull(gate.request(decodeInput(itemId = EPISODE_ID)))

        assertNull(
            gate.consume(
                requestToken = request.token,
                currentIdentity = PlaybackMediaIdentity(EPISODE_ID, SOURCE_ID),
                autoFallbackEnabled = false,
            )
        )
    }

    @Test
    fun `playing recovery requires first frame near target and real progress`() {
        val tracker =
            AutomaticPlaybackRecoveryTracker(
                request = request(playWhenReady = true),
                playWhenReady = true,
                firstFrameBaseline = 4L,
                startedAtMs = 10_000L,
            )

        assertEquals(
            AutomaticPlaybackRecoveryDecision.WAITING,
            tracker.observe(observation(enginePositionMs = 4_000L, frameCount = 5L), 10_100L),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.WAITING,
            tracker.observe(
                observation(enginePositionMs = TARGET_MS - 100L, frameCount = 5L),
                10_500L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.CONFIRMED,
            tracker.observe(
                observation(enginePositionMs = TARGET_MS + 350L, frameCount = 5L),
                11_000L,
            ),
        )
    }

    @Test
    fun `paused recovery requires target frame and remains paused`() {
        val tracker =
            AutomaticPlaybackRecoveryTracker(
                request = request(playWhenReady = false),
                playWhenReady = false,
                firstFrameBaseline = 0L,
                startedAtMs = 20_000L,
            )

        assertEquals(
            AutomaticPlaybackRecoveryDecision.WAITING,
            tracker.observe(
                observation(
                    enginePositionMs = TARGET_MS,
                    frameCount = 1L,
                    playWhenReady = false,
                ),
                20_100L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.CONFIRMED,
            tracker.observe(
                observation(
                    enginePositionMs = TARGET_MS + 40L,
                    frameCount = 1L,
                    playWhenReady = false,
                ),
                20_900L,
            ),
        )
    }

    @Test
    fun `wrong item source backend error or user interruption are never confirmed`() {
        val tracker =
            AutomaticPlaybackRecoveryTracker(
                request = request(playWhenReady = true),
                playWhenReady = true,
                firstFrameBaseline = 0L,
                startedAtMs = 30_000L,
            )

        assertEquals(
            AutomaticPlaybackRecoveryDecision.STALE,
            tracker.observe(
                observation(itemId = NEXT_EPISODE_ID, enginePositionMs = TARGET_MS + 500L),
                30_100L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.STALE,
            tracker.observe(
                observation(mediaSourceId = "source-b", enginePositionMs = TARGET_MS + 500L),
                30_200L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.STALE,
            tracker.observe(
                observation(backend = "exoplayer", enginePositionMs = TARGET_MS + 500L),
                30_300L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.FAILED,
            tracker.observe(
                observation(enginePositionMs = TARGET_MS + 500L, hasPlayerError = true),
                30_400L,
            ),
        )
        assertEquals(
            AutomaticPlaybackRecoveryDecision.INTERRUPTED,
            tracker.observe(
                observation(
                    enginePositionMs = TARGET_MS + 500L,
                    playWhenReady = false,
                ),
                30_500L,
            ),
        )
    }

    @Test
    fun `recovery observation times out without progress`() {
        val tracker =
            AutomaticPlaybackRecoveryTracker(
                request = request(playWhenReady = true),
                playWhenReady = true,
                firstFrameBaseline = 0L,
                startedAtMs = 40_000L,
            )
        val result =
            tracker.observe(
                observation(enginePositionMs = TARGET_MS, frameCount = 1L),
                40_100L,
            ) to
                tracker.observe(
                    observation(enginePositionMs = TARGET_MS, frameCount = 1L),
                    40_000L + AutomaticPlaybackRecoveryTracker.TIMEOUT_MS,
                )

        assertEquals(AutomaticPlaybackRecoveryDecision.WAITING, result.first)
        assertEquals(AutomaticPlaybackRecoveryDecision.TIMED_OUT, result.second)
    }

    @Test
    fun `current playback-only backend override does not make a new session ignore settings`() {
        assertTrue(playerInstanceMatchesPreference("mpv", "mpv", null))
        assertTrue(playerInstanceMatchesPreference("mpv", "exoplayer", "mpv"))
        assertTrue(!playerInstanceMatchesPreference("mpv", "exoplayer", null))
    }

    private fun decodeInput(
        itemId: UUID = EPISODE_ID,
        mediaSourceId: String = SOURCE_ID,
        currentBackend: String = "exoplayer",
        codecCapabilityError: Boolean = true,
        networkOrSourceError: Boolean = false,
        playWhenReady: Boolean = true,
    ): AutomaticDecodeFallbackInput =
        AutomaticDecodeFallbackInput(
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            currentBackend = currentBackend,
            autoFallbackEnabled = true,
            codecCapabilityError = codecCapabilityError,
            networkOrSourceError = networkOrSourceError,
            backupSupportsSoftwareDecode = true,
            targetPositionMs = TARGET_MS,
            playWhenReady = playWhenReady,
        )

    private fun request(playWhenReady: Boolean) =
        AutomaticPlaybackRecoveryRequest(
            token = "automatic-request",
            itemId = EPISODE_ID,
            mediaSourceId = SOURCE_ID,
            targetBackend = "mpv",
            targetPositionMs = TARGET_MS,
            playWhenReady = playWhenReady,
        )

    private fun observation(
        itemId: UUID = EPISODE_ID,
        mediaSourceId: String = SOURCE_ID,
        backend: String = "mpv",
        enginePositionMs: Long?,
        frameCount: Long = 1L,
        playWhenReady: Boolean = true,
        hasPlayerError: Boolean = false,
    ) =
        AutomaticPlaybackRecoveryObservation(
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            backend = backend,
            enginePositionMs = enginePositionMs,
            playWhenReady = playWhenReady,
            isReady = true,
            isBuffering = false,
            firstFrameCount = frameCount,
            hasPlayerError = hasPlayerError,
        )

    private companion object {
        const val TARGET_MS = 100_000L
        const val SOURCE_ID = "source-a"
        val EPISODE_ID: UUID = UUID.fromString("8f1d0a5c-0b3e-4c8e-9d97-2f3a4b5c6d7e")
        val NEXT_EPISODE_ID: UUID = UUID.fromString("9f1d0a5c-0b3e-4c8e-9d97-2f3a4b5c6d7e")
    }
}
