package com.zhangwenkang.cinefin.player.local.presentation

internal const val AUTOMATIC_SOURCE_REOPEN_MAX = 2
internal const val AUTOMATIC_SOURCE_REOPEN_HEALTHY_PROGRESS_MS = 3_000L

/**
 * One automatic reopen budget for both progress recovery and ordinary source errors on the same
 * media and position. Brief cache or clock jitter must not make a repeatedly failing source look
 * healthy again.
 */
internal class AutomaticSourceReopenBudget(
    private val maxAttempts: Int = AUTOMATIC_SOURCE_REOPEN_MAX,
    private val healthyProgressMs: Long = AUTOMATIC_SOURCE_REOPEN_HEALTHY_PROGRESS_MS,
) {
    var attempts: Int = 0
        private set

    private var sourceKey: String? = null
    private var recoveryPositionMs: Long? = null

    fun claim(sourceKey: String, positionMs: Long): Boolean {
        if (this.sourceKey != sourceKey) reset(sourceKey)
        if (attempts >= maxAttempts) return false
        attempts++
        recoveryPositionMs =
            recoveryPositionMs?.coerceAtMost(positionMs.coerceAtLeast(0L))
                ?: positionMs.coerceAtLeast(0L)
        return true
    }

    fun noteHealthyProgress(sourceKey: String, positionMs: Long): Boolean {
        if (this.sourceKey != sourceKey) {
            reset(sourceKey)
            return false
        }
        val floor = recoveryPositionMs ?: return false
        if (attempts == 0 || positionMs - floor < healthyProgressMs) return false
        reset(sourceKey)
        return true
    }

    fun reset() {
        attempts = 0
        sourceKey = null
        recoveryPositionMs = null
    }

    private fun reset(sourceKey: String) {
        attempts = 0
        this.sourceKey = sourceKey
        recoveryPositionMs = null
    }
}
