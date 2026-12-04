package com.zhangwenkang.cinefin.player.local.domain

import androidx.media3.common.Player
import java.util.UUID

/** 只把 `endedByError=false` 的真实队尾收尾记为可重播，并锁住当时的曲目身份与时间线下标。 */
internal class MusicNaturalEndReplay {
    private var marker: Marker? = null

    fun recordQueueEnd(itemId: UUID, timelineIndex: Int, endedByError: Boolean) {
        marker =
            if (endedByError || timelineIndex < 0) {
                null
            } else {
                Marker(itemId = itemId, timelineIndex = timelineIndex)
            }
    }

    fun consumeReplayIndex(itemId: UUID?, timelineIndex: Int, playbackState: Int): Int? {
        val current = marker ?: return null
        marker = null
        return current.timelineIndex.takeIf {
            playbackState == Player.STATE_ENDED &&
                itemId == current.itemId &&
                timelineIndex == current.timelineIndex
        }
    }

    fun onMediaItemTransition() {
        marker = null
    }

    fun reset() {
        marker = null
    }

    private data class Marker(val itemId: UUID, val timelineIndex: Int)
}
