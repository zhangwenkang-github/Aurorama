package com.zhangwenkang.cinefin.player.local.presentation

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerEndOwnershipTest {

    @Test
    fun `same ended item keeps ownership`() {
        val player = player(itemId = "episode-a", index = 0, playWhenReady = false)
        val ownership = capturePlayerEndOwnership(player)

        assertTrue(playerEndOwnershipMatches(ownership, player))
    }

    @Test
    fun `different item or index loses ownership`() {
        val player = player(itemId = "episode-a", index = 0, playWhenReady = false)
        val ownership = capturePlayerEndOwnership(player)

        every { player.currentMediaItem } returns mediaItem("episode-b")
        assertFalse(playerEndOwnershipMatches(ownership, player))

        every { player.currentMediaItem } returns mediaItem("episode-a")
        every { player.currentMediaItemIndex } returns 1
        assertFalse(playerEndOwnershipMatches(ownership, player))
    }

    @Test
    fun `restarted or replaced player loses ownership`() {
        val player = player(itemId = "episode-a", index = 0, playWhenReady = false)
        val ownership = capturePlayerEndOwnership(player)

        every { player.playWhenReady } returns true
        assertFalse(playerEndOwnershipMatches(ownership, player))

        every { player.playWhenReady } returns false
        assertFalse(
            playerEndOwnershipMatches(
                ownership,
                player(itemId = "episode-a", index = 0, playWhenReady = false),
            )
        )
    }

    @Test
    fun `mpv source reopen loses ownership even on the same item`() {
        val player = mockk<MPVPlayer>(relaxed = true)
        every { player.currentMediaItem } returns mediaItem("episode-a")
        every { player.currentMediaItemIndex } returns 0
        every { player.playWhenReady } returns false
        every { player.currentSourceEpoch() } returns 7L
        val ownership = capturePlayerEndOwnership(player)

        every { player.currentSourceEpoch() } returns 8L

        assertFalse(playerEndOwnershipMatches(ownership, player))
    }

    private fun player(
        itemId: String,
        index: Int,
        playWhenReady: Boolean,
    ): Player =
        mockk<Player>(relaxed = true).also { player ->
            every { player.currentMediaItem } returns mediaItem(itemId)
            every { player.currentMediaItemIndex } returns index
            every { player.playWhenReady } returns playWhenReady
        }

    private fun mediaItem(itemId: String): MediaItem =
        MediaItem.Builder().setMediaId(itemId).build()
}
