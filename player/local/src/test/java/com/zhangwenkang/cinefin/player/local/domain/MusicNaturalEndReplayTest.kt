package com.zhangwenkang.cinefin.player.local.domain

import androidx.media3.common.Player
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MusicNaturalEndReplayTest {
    private val itemId = UUID.fromString("00000000-0000-0000-0000-000000000002")

    @Test
    fun `natural end replays the same item once at its recorded timeline index`() {
        val replay = MusicNaturalEndReplay()
        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)

        assertEquals(
            2,
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            ),
        )
        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            )
        )
    }

    @Test
    fun `error end never arms replay`() {
        val replay = MusicNaturalEndReplay()
        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = true)

        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            )
        )
    }

    @Test
    fun `identity timeline index or playback state mismatch cannot replay another item`() {
        val replay = MusicNaturalEndReplay()
        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)
        assertNull(
            replay.consumeReplayIndex(
                itemId = UUID.randomUUID(),
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            )
        )

        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)
        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 1,
                playbackState = Player.STATE_ENDED,
            )
        )

        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)
        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_READY,
            )
        )
    }

    @Test
    fun `transition and manual stop clear a pending natural end`() {
        val replay = MusicNaturalEndReplay()
        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)
        replay.onMediaItemTransition()
        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            )
        )

        replay.recordQueueEnd(itemId = itemId, timelineIndex = 2, endedByError = false)
        replay.reset()
        assertNull(
            replay.consumeReplayIndex(
                itemId = itemId,
                timelineIndex = 2,
                playbackState = Player.STATE_ENDED,
            )
        )
    }
}
