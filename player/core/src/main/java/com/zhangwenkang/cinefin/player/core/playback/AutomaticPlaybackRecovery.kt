package com.zhangwenkang.cinefin.player.core.playback

import java.util.UUID

/**
 * 当前条目的一次自动解码回退请求。
 *
 * token 只在 PlayerViewModel 内有效；app/phone 只把它原样交回 `recoverAutomatically`。
 */
data class AutomaticPlaybackRecoveryRequest(
    val token: String,
    val itemId: UUID,
    val mediaSourceId: String,
    val targetBackend: String,
    val targetPositionMs: Long,
    val playWhenReady: Boolean,
)

enum class AutomaticPlaybackRecoveryFailure {
    STALE_REQUEST,
    DISABLED,
    PLAYER_CLOSED,
    SWITCH_FAILED,
    CONFIRMATION_TIMEOUT,
    PLAYBACK_ERROR,
    USER_INTERRUPTED,
}

sealed interface AutomaticPlaybackRecoveryResult {
    data class Confirmed(
        val backend: String,
        val itemId: UUID,
        val mediaSourceId: String,
        val targetPositionMs: Long,
        val confirmedPositionMs: Long,
        val paused: Boolean,
    ) : AutomaticPlaybackRecoveryResult

    data class Failed(
        val reason: AutomaticPlaybackRecoveryFailure,
        val cancelledForItemChange: Boolean = false,
    ) : AutomaticPlaybackRecoveryResult
}
