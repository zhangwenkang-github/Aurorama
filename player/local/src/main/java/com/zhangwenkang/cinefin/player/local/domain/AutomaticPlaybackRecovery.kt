package com.zhangwenkang.cinefin.player.local.domain

import com.zhangwenkang.cinefin.player.core.domain.models.PlaybackMediaIdentity
import com.zhangwenkang.cinefin.player.core.playback.AutomaticPlaybackRecoveryRequest
import com.zhangwenkang.cinefin.settings.domain.PlayerDecodeFallback
import java.util.UUID

internal data class AutomaticDecodeFallbackInput(
    val itemId: UUID,
    val mediaSourceId: String,
    val currentBackend: String,
    val autoFallbackEnabled: Boolean,
    val codecCapabilityError: Boolean,
    val networkOrSourceError: Boolean,
    val backupSupportsSoftwareDecode: Boolean,
    val targetPositionMs: Long,
    val playWhenReady: Boolean,
)

/**
 * 当前播放条目的一次性自动换核门禁。
 *
 * 已发起后不再因推进、重复错误、切换失败或目标内核软解失败重新布防；新条目或用户开始一次新的播放尝试才清零。
 */
internal class AutomaticDecodeFallbackGate(
    private val tokenFactory: () -> String = { "automatic-recovery:${UUID.randomUUID()}" }
) {
    private var currentItemId: UUID? = null
    private var attemptedForCurrentItem = false
    private var pending: AutomaticPlaybackRecoveryRequest? = null

    fun request(input: AutomaticDecodeFallbackInput): AutomaticPlaybackRecoveryRequest? {
        if (currentItemId != input.itemId) {
            currentItemId = input.itemId
            attemptedForCurrentItem = false
            pending = null
        }
        if (attemptedForCurrentItem) return null

        val targetBackend =
            PlayerDecodeFallback.automaticBackendTarget(
                autoFallbackEnabled = input.autoFallbackEnabled,
                currentBackend = input.currentBackend,
                codecCapabilityError = input.codecCapabilityError,
                networkOrSourceError = input.networkOrSourceError,
                alreadyAttemptedForCurrentItem = false,
                backupSupportsSoftwareDecode = input.backupSupportsSoftwareDecode,
            ) ?: return null

        attemptedForCurrentItem = true
        return AutomaticPlaybackRecoveryRequest(
                token = tokenFactory(),
                itemId = input.itemId,
                mediaSourceId = input.mediaSourceId,
                targetBackend = targetBackend,
                targetPositionMs = input.targetPositionMs.coerceAtLeast(0L),
                playWhenReady = input.playWhenReady,
            )
            .also { pending = it }
    }

    fun consume(
        requestToken: String,
        currentIdentity: PlaybackMediaIdentity,
        autoFallbackEnabled: Boolean,
    ): AutomaticPlaybackRecoveryRequest? {
        val request = pending ?: return null
        if (request.token != requestToken) return null
        if (!autoFallbackEnabled) {
            pending = null
            return null
        }
        if (
            request.itemId != currentIdentity.itemId ||
                request.mediaSourceId != currentIdentity.mediaSourceId
        ) {
            pending = null
            return null
        }
        pending = null
        return request
    }

    fun hasPendingFor(itemId: UUID, mediaSourceId: String): Boolean =
        pending?.let { it.itemId == itemId && it.mediaSourceId == mediaSourceId } == true

    fun resetForNewPlayback() {
        currentItemId = null
        attemptedForCurrentItem = false
        pending = null
    }
}

internal data class AutomaticPlaybackRecoveryObservation(
    val itemId: UUID,
    val mediaSourceId: String,
    val backend: String,
    val enginePositionMs: Long?,
    val playWhenReady: Boolean,
    val isReady: Boolean,
    val isBuffering: Boolean,
    val firstFrameCount: Long,
    val hasPlayerError: Boolean,
)

internal enum class AutomaticPlaybackRecoveryDecision {
    WAITING,
    CONFIRMED,
    STALE,
    INTERRUPTED,
    FAILED,
    TIMED_OUT,
}

/**
 * 自动换核后的恢复确认。
 *
 * 播放恢复必须同时具备“目标附近首帧”和后续真实位置推进；暂停恢复必须同时具备“目标附近首帧” 和一段稳定暂停窗口。缓存增长、旧内核回调或仅收到 restart 都不算确认。
 */
internal class AutomaticPlaybackRecoveryTracker(
    private val request: AutomaticPlaybackRecoveryRequest,
    private val playWhenReady: Boolean,
    private val firstFrameBaseline: Long,
    private val startedAtMs: Long,
    private val timeoutMs: Long = TIMEOUT_MS,
) {
    private var progressAnchorMs: Long? = null
    private var pausedStableSinceMs: Long? = null

    fun observe(
        observation: AutomaticPlaybackRecoveryObservation,
        nowElapsedMs: Long,
    ): AutomaticPlaybackRecoveryDecision {
        if (
            observation.itemId != request.itemId ||
                observation.mediaSourceId != request.mediaSourceId ||
                observation.backend != request.targetBackend
        ) {
            return AutomaticPlaybackRecoveryDecision.STALE
        }
        if (observation.hasPlayerError) return AutomaticPlaybackRecoveryDecision.FAILED
        if (observation.playWhenReady != playWhenReady) {
            return AutomaticPlaybackRecoveryDecision.INTERRUPTED
        }

        val positionMs = observation.enginePositionMs
        val firstFrameObserved = observation.firstFrameCount > firstFrameBaseline
        val targetReached =
            positionMs != null &&
                kotlin.math.abs(positionMs - request.targetPositionMs) <= POSITION_TOLERANCE_MS
        val frameReady =
            firstFrameObserved && targetReached && observation.isReady && !observation.isBuffering

        if (frameReady) {
            if (playWhenReady) {
                val anchor = progressAnchorMs
                if (anchor == null) {
                    progressAnchorMs = requireNotNull(positionMs)
                } else if (positionMs - anchor >= MIN_PROGRESS_MS) {
                    return AutomaticPlaybackRecoveryDecision.CONFIRMED
                }
            } else {
                val stableSince = pausedStableSinceMs
                val anchor = progressAnchorMs
                if (
                    stableSince == null ||
                        anchor == null ||
                        kotlin.math.abs(requireNotNull(positionMs) - anchor) > 100L
                ) {
                    progressAnchorMs = positionMs
                    pausedStableSinceMs = nowElapsedMs
                } else if (nowElapsedMs - stableSince >= PAUSED_STABLE_MS) {
                    return AutomaticPlaybackRecoveryDecision.CONFIRMED
                }
            }
        } else {
            progressAnchorMs = null
            pausedStableSinceMs = null
        }

        if (nowElapsedMs - startedAtMs >= timeoutMs) {
            return AutomaticPlaybackRecoveryDecision.TIMED_OUT
        }
        return AutomaticPlaybackRecoveryDecision.WAITING
    }

    companion object {
        const val TIMEOUT_MS = 20_000L

        private const val POSITION_TOLERANCE_MS = 2_000L
        private const val MIN_PROGRESS_MS = 300L
        private const val PAUSED_STABLE_MS = 600L
    }
}

/** 新播放会话只能按设置选择内核；进程内临时自动内核只服务当前播放会话。 */
internal fun playerInstanceMatchesPreference(
    instanceBackend: String?,
    preferredBackend: String,
    sessionOnlyBackend: String?,
): Boolean =
    instanceBackend == preferredBackend ||
        (sessionOnlyBackend != null && instanceBackend == sessionOnlyBackend)
