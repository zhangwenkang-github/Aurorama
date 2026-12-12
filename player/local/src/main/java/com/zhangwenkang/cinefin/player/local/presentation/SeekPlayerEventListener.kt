package com.zhangwenkang.cinefin.player.local.presentation

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_MEDIA_SOURCE_ID
import com.zhangwenkang.cinefin.player.local.diag.PlaybackDiag
import com.zhangwenkang.cinefin.player.local.domain.SeekEngine
import com.zhangwenkang.cinefin.player.local.domain.SeekFailureReason
import com.zhangwenkang.cinefin.player.local.domain.SeekMediaIdentity
import com.zhangwenkang.cinefin.player.local.domain.SeekRequestCoordinator
import com.zhangwenkang.cinefin.player.local.domain.SeekRequestLease
import com.zhangwenkang.cinefin.player.local.domain.SeekState
import com.zhangwenkang.cinefin.player.local.domain.isSeekRequestReady
import com.zhangwenkang.cinefin.player.local.domain.seekConfirmationPolicyForTarget
import com.zhangwenkang.cinefin.player.local.domain.seekDispatchTargetMs
import com.zhangwenkang.cinefin.player.local.domain.seekDisplayPositionMs
import com.zhangwenkang.cinefin.player.local.domain.seekMediaIdentityFor
import com.zhangwenkang.cinefin.player.local.domain.seekTargetFromFraction
import com.zhangwenkang.cinefin.player.local.domain.shouldRestartTranscodeSession
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import com.zhangwenkang.cinefin.player.local.mpv.MpvSeekEventListener
import com.zhangwenkang.cinefin.player.local.syncplay.SyncPlayTransportGate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

internal const val PLAYER_EXTRA_SEEK_SESSION_START_MS =
    "com.zhangwenkang.cinefin.player.extra.SEEK_SESSION_START_MS"
internal const val PLAYER_EXTRA_SEEK_SOURCE_URI =
    "com.zhangwenkang.cinefin.player.extra.SEEK_SOURCE_URI"

/**
 * MediaSession only sees this facade. Every position-changing command is translated into the same
 * intent vocabulary used by the in-app controls; no seek reaches the delegate before the sink's
 * reducer authorizes an engine dispatch.
 *
 * W5-T10 L8：入组期间的播放 / 暂停也不再直接写引擎，而是与 UI 键同走 [SyncPlayTransportGate]（只发组命令）。
 */
class MediaSessionSeekPlayer(
    player: Player,
    private val submitSeek: (PlayerViewModel.SeekIntent) -> Unit,
    private val transportGate: SyncPlayTransportGate? = null,
) : ForwardingPlayer(player) {
    override fun play() {
        val gate = transportGate
        if (gate != null && gate.ownsTransport.value) {
            gate.requestPlay(true)
        } else {
            super.play()
        }
    }

    override fun pause() {
        val gate = transportGate
        if (gate != null && gate.ownsTransport.value) {
            gate.requestPlay(false)
        } else {
            super.pause()
        }
    }

    override fun seekTo(positionMs: Long) {
        submitSeek(PlayerViewModel.SeekIntent.Absolute(positionMs))
    }

    override fun seekTo(mediaItemIndex: Int, positionMs: Long) {
        submitSeek(PlayerViewModel.SeekIntent.MediaItem(mediaItemIndex, positionMs))
    }

    override fun seekToDefaultPosition() {
        submitSeek(PlayerViewModel.SeekIntent.Absolute(0L))
    }

    override fun seekToDefaultPosition(mediaItemIndex: Int) {
        submitSeek(PlayerViewModel.SeekIntent.MediaItem(mediaItemIndex, C.TIME_UNSET))
    }

    override fun seekBack() {
        submitSeek(PlayerViewModel.SeekIntent.Relative(-wrappedPlayer.seekBackIncrement))
    }

    override fun seekForward() {
        submitSeek(PlayerViewModel.SeekIntent.Relative(wrappedPlayer.seekForwardIncrement))
    }

    override fun seekToPreviousMediaItem() {
        submitSeek(PlayerViewModel.SeekIntent.AdjacentMediaItem(forward = false))
    }

    override fun seekToPrevious() {
        submitSeek(PlayerViewModel.SeekIntent.AdjacentMediaItem(forward = false))
    }

    override fun seekToNextMediaItem() {
        submitSeek(PlayerViewModel.SeekIntent.AdjacentMediaItem(forward = true))
    }

    override fun seekToNext() {
        submitSeek(PlayerViewModel.SeekIntent.AdjacentMediaItem(forward = true))
    }
}

internal data class SeekSessionReplacement(
    val mediaItem: MediaItem,
    val mediaIdentity: SeekMediaIdentity,
)

internal interface SeekSessionBridge {
    suspend fun rebuildForSeek(
        itemId: String,
        mediaSourceId: String,
        targetMs: Long,
    ): SeekSessionReplacement?

    fun onSessionReplaced(replacement: SeekSessionReplacement)
}

/**
 * Process-scoped seek state machine shared by the playback ViewModel and MediaSession.
 *
 * The sink owns source observations, request generations, pending dispatch, deadlines and the Exo
 * HLS restart watchdog. The ViewModel only binds a session-specific rebuild bridge and observes
 * state; destroying or recreating the Activity cannot reset this object.
 */
class PlaybackSeekSink
internal constructor(
    private val scope: CoroutineScope,
    private val engineProvider: () -> SeekEngine,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
    private val deadlineDelay: suspend (Long) -> Unit = { delay(it) },
    private val transcodeDebounceMs: Long = 150L,
    private val pendingRetryMs: Long = 200L,
    private val transcodeWatchdogDelayMs: Long = 2_500L,
    private val mediaIdentityProvider: (MediaItem) -> SeekMediaIdentity? =
        ::seekMediaIdentityFromItem,
    private val mediaSourceUriProvider: (MediaItem) -> String = ::seekSourceUriFromItem,
    private val sessionBridge: SeekSessionBridge? = null,
) {
    private companion object {
        const val TRANSCODE_RESTART_WINDOW_MS = 30_000L
        const val TRANSCODE_RESTART_WINDOW_MAX = 6
        const val TRANSCODE_SEEK_WATCHDOG_TOLERANCE_MS = 8_000L
    }

    private sealed interface PendingSeek {
        data class Absolute(val targetMs: Long) : PendingSeek

        data class Fraction(val fraction: Float) : PendingSeek

        data class Relative(val deltaMs: Long) : PendingSeek
    }

    private data class TranscodeRestartBudgetKey(
        val requestId: Long,
        val targetGeneration: Long,
    )

    private data class ActiveTarget(
        val requestGeneration: Long,
        val intent: PlayerViewModel.SeekIntent,
        val mediaItemIndex: Int,
        val mediaIdentity: SeekMediaIdentity,
        val targetSourceUri: String,
        val transcodeRestartBudgetKey: TranscodeRestartBudgetKey,
        val forceFreshTranscodeSource: Boolean = false,
        val freshSourceRetry: Boolean = false,
        val replacementSourceFingerprint: String? = null,
    )

    private val _state = MutableStateFlow<SeekState>(SeekState.Idle)
    val stateFlow: StateFlow<SeekState> = _state.asStateFlow()

    internal val coordinator = SeekRequestCoordinator()
    val state: SeekState
        get() = coordinator.state

    /** A slow seek owns buffering through its bounded quiet deadlines until confirmation/expiry. */
    internal val seekOwnsBuffering: Boolean
        get() = coordinator.state is SeekState.Seeking

    private var attachedPlayer: Player? = null
    private var activeTarget: ActiveTarget? = null
    private var pendingSeek: PendingSeek? = null
    private var pendingGeneration: Long? = null
    private var pendingSource: String = ""
    private var pendingFlushJob: Job? = null
    private var deadlineJob: Job? = null
    private var transcodeRestartDebounceJob: Job? = null
    private var transcodeRestartPendingLease: SeekRequestLease? = null
    private var transcodeRestartJob: Job? = null
    private var transcodeRestartLease: SeekRequestLease? = null
    private var nextTranscodeRestartTargetGeneration = 0L
    private var transcodeRestartBudgetKey: TranscodeRestartBudgetKey? = null
    private var transcodeRestartWindowStartMs = 0L
    private var transcodeRestartWindowCount = 0
    private var transcodeWatchdogJob: Job? = null

    private val seekEventListener =
        SeekPlayerEventListener(
            coordinator = coordinator,
            engine = engineProvider,
            mediaIdentity = { mediaItem -> mediaIdentity(mediaItem ?: currentMediaItem()) },
            readyPositionMs = {
                attachedPlayer?.takeIf { it.playbackState == Player.STATE_READY }?.currentPosition
            },
            nowElapsedMs = clock,
            onStateChanged = ::publish,
        )

    private val playerListener =
        object : Player.Listener {
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                seekEventListener.onPositionDiscontinuity(oldPosition, newPosition, reason)
                tryFlushPending()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                seekEventListener.onPlaybackStateChanged(playbackState)
                tryFlushPending()
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (mediaItem != null) onSourceTransition(mediaItem)
                tryFlushPending()
            }
        }

    private val mpvListener =
        object : MpvSeekEventListener {
            override fun onMpvSeekAccepted() {
                seekEventListener.onMpvSeekAccepted()
                tryFlushPending()
            }

            override fun onMpvPlaybackRestarted(positionMs: Long) {
                seekEventListener.onMpvPlaybackRestarted(positionMs)
            }
        }

    fun attach(player: Player) {
        if (attachedPlayer === player) {
            mediaIdentity(player.currentMediaItem)?.let(coordinator::ensureSource)
            publish()
            tryFlushPending()
            return
        }
        detachPlayer()
        cancelRequestState()
        attachedPlayer = player
        player.addListener(playerListener)
        (player as? MPVPlayer)?.addSeekEventListener(mpvListener)
        mediaIdentity(player.currentMediaItem)?.let(coordinator::ensureSource)
        publish()
        tryFlushPending()
    }

    fun onPlayerReleased() {
        detachPlayer()
        cancelRequestState()
    }

    fun submit(intent: PlayerViewModel.SeekIntent, source: String = "media-session") {
        when (intent) {
            is PlayerViewModel.SeekIntent.Absolute -> requestSeek(intent.targetMs, source)
            is PlayerViewModel.SeekIntent.Fraction -> requestSeek(0L, source, intent.fraction)
            is PlayerViewModel.SeekIntent.Relative -> requestSeekRelative(intent.deltaMs, source)
            is PlayerViewModel.SeekIntent.MediaItem ->
                requestMediaItemSeek(intent.index, intent.positionMs, source)
            is PlayerViewModel.SeekIntent.AdjacentMediaItem ->
                requestAdjacentMediaItemSeek(intent.forward, source)
        }
    }

    internal var userSeekGeneration = 0L
        private set

    fun requestSeek(targetMs: Long, source: String, fraction: Float? = null) =
        requestSeek(targetMs, source, fraction, userRequested = true)

    internal fun requestProgressRecoverySeek(targetMs: Long) =
        requestSeek(targetMs, "progress-recovery-user-target", null, userRequested = false)

    private fun requestSeek(
        targetMs: Long,
        source: String,
        fraction: Float?,
        userRequested: Boolean,
    ) {
        val player = attachedPlayer ?: return failUnsupported()
        val mediaItem = player.currentMediaItem ?: return failUnsupported()
        val identity = mediaIdentity(mediaItem) ?: return failUnsupported()
        coordinator.ensureSource(identity)
        val duration = player.duration
        val target =
            if (fraction != null && duration > 0L) {
                seekTargetFromFraction(fraction, duration)
            } else {
                targetMs
            }
        resetRequestWork()
        val generation =
            coordinator.beginRequestForTarget(
                targetMs = target,
                durationMs = duration,
                issuedAtMs = clock(),
                engine = engineProvider(),
                targetSourceUri = mediaSourceUri(mediaItem),
            )
        if (userRequested) userSeekGeneration = generation
        activeTarget =
            ActiveTarget(
                requestGeneration = generation,
                intent = PlayerViewModel.SeekIntent.Absolute(target),
                mediaItemIndex = player.currentMediaItemIndex,
                mediaIdentity = identity,
                targetSourceUri = mediaSourceUri(mediaItem),
                transcodeRestartBudgetKey =
                    TranscodeRestartBudgetKey(
                        requestId = generation,
                        targetGeneration = nextTranscodeRestartTargetGeneration(),
                    ),
            )
        publish()
        armDeadline()
        // mpv stores an absolute target during prepare and validates it against the first restart.
        val canSetInitialTarget =
            fraction == null &&
                engineProvider() == SeekEngine.MPV &&
                player.playbackState == Player.STATE_BUFFERING
        if (
            !canSetInitialTarget &&
                !isSeekRequestReady(
                    playerAttached = true,
                    durationMs = duration,
                    playbackState = player.playbackState,
                    currentPositionMs = player.currentPosition,
                )
        ) {
            pendingSeek =
                if (fraction != null) PendingSeek.Fraction(fraction)
                else PendingSeek.Absolute(targetMs.coerceAtLeast(0L))
            pendingGeneration = generation
            pendingSource = source
            schedulePendingFlush()
            return
        }
        executeCurrent(player, source)
    }

    fun requestSeekRelative(deltaMs: Long, source: String) {
        val player = attachedPlayer
        val base =
            seekDisplayPositionMs(
                coordinator.state,
                player?.currentPosition ?: 0L,
                clock(),
            )
        requestSeek(base + deltaMs, source)
    }

    internal fun ownedSeekTargetMs(player: Player): Long? {
        if (player !== attachedPlayer) return null
        val target = activeTarget ?: return null
        if (target.intent !is PlayerViewModel.SeekIntent.Absolute) return null
        val current = coordinator.state
        val identity =
            when (current) {
                is SeekState.Seeking -> current.mediaIdentity
                is SeekState.Failed ->
                    current.mediaIdentity?.takeIf {
                        current.retryable && current.reason != SeekFailureReason.SOURCE_CHANGED
                    }
                else -> null
            } ?: return null
        val ownedFingerprint =
            target.replacementSourceFingerprint ?: target.mediaIdentity.sourceFingerprint
        if (
            identity.itemId != target.mediaIdentity.itemId ||
                identity.mediaSourceId != target.mediaIdentity.mediaSourceId ||
                identity.sourceFingerprint != ownedFingerprint
        )
            return null
        val binding = current.progressRecoverySeekBinding() ?: return null
        return binding.targetMs.takeIf {
            binding.requestGeneration == target.requestGeneration &&
                binding.sourceEpoch == coordinator.sourceEpoch &&
                identity == mediaIdentity(player.currentMediaItem)
        }
    }

    internal fun failOwnedNetworkSeek(player: Player): SeekState.Failed? {
        if (ownedSeekTargetMs(player) == null) return null
        if (state is SeekState.Seeking) {
            failActiveSeek(SeekFailureReason.ENGINE_ERROR, retryable = true)
        }
        return state as? SeekState.Failed
    }

    internal fun retryOwnedFailedSeek(player: Player): Boolean {
        if (coordinator.state !is SeekState.Failed || ownedSeekTargetMs(player) == null)
            return false
        retrySeek(reopenEngine = true)
        return true
    }

    fun retrySeek() = retrySeek(reopenEngine = attachedPlayer?.playbackState == Player.STATE_IDLE)

    private fun retrySeek(reopenEngine: Boolean) {
        val failed = coordinator.state as? SeekState.Failed
        val previousTarget = activeTarget?.takeIf { target ->
            failed != null && target.requestGeneration == failed.requestGeneration
        }
        val player = attachedPlayer ?: return failUnsupported()
        if (
            previousTarget?.intent is PlayerViewModel.SeekIntent.Absolute &&
                ownedSeekTargetMs(player) == null
        )
            return
        val generation = coordinator.retryRequest(clock()) ?: return
        val retry = coordinator.state as? SeekState.Seeking ?: return
        val item = player.currentMediaItem ?: return failUnsupported()
        clearPendingSeek()
        cancelTranscodeWork()
        /*
         * 跨条目意图（换集 / 上下集）必须沿用失败请求的原目标条目与落点：失败后引擎可能仍停在
         * 回退条目上（mpv prepare 失败回退上一集），若从 currentMediaItem 重建，重试会打成
         * 对回退条目的 Absolute seek——目标条目和位置一起丢。仅跨条目意图走原目标；
         * 条目内 Absolute/Relative 维持按当前条目重建（与 prepare 后语义一致）。
         */
        val crossItemIntent =
            previousTarget?.intent?.takeIf {
                it is PlayerViewModel.SeekIntent.MediaItem ||
                    it is PlayerViewModel.SeekIntent.AdjacentMediaItem
            }
        val identity =
            if (crossItemIntent != null) {
                previousTarget!!.mediaIdentity
            } else {
                mediaIdentity(item) ?: return failUnsupported()
            }
        val targetSourceUri =
            if (crossItemIntent != null) previousTarget!!.targetSourceUri else mediaSourceUri(item)
        val mediaItemIndex =
            if (crossItemIntent != null) previousTarget!!.mediaItemIndex
            else player.currentMediaItemIndex
        val replacementTimedOut =
            failed?.reason == SeekFailureReason.TIMEOUT &&
                previousTarget?.replacementSourceFingerprint != null &&
                failed.mediaIdentity?.sourceFingerprint ==
                    previousTarget.replacementSourceFingerprint
        val freshSourceRetry = previousTarget?.freshSourceRetry == true || replacementTimedOut
        activeTarget =
            ActiveTarget(
                requestGeneration = generation,
                intent = crossItemIntent ?: PlayerViewModel.SeekIntent.Absolute(retry.targetMs),
                mediaItemIndex = mediaItemIndex,
                mediaIdentity = identity,
                targetSourceUri = targetSourceUri,
                transcodeRestartBudgetKey =
                    previousTarget?.transcodeRestartBudgetKey
                        ?: TranscodeRestartBudgetKey(
                            requestId = generation,
                            targetGeneration = nextTranscodeRestartTargetGeneration(),
                        ),
                forceFreshTranscodeSource =
                    engineProvider() == SeekEngine.EXOPLAYER &&
                        targetSourceUri.contains(".m3u8", ignoreCase = true) &&
                        freshSourceRetry,
                freshSourceRetry = freshSourceRetry,
            )
        publish()
        armDeadline()
        if (
            reopenEngine ||
                isSeekRequestReady(
                    playerAttached = true,
                    durationMs = player.duration,
                    playbackState = player.playbackState,
                    currentPositionMs = player.currentPosition,
                )
        ) {
            executeCurrent(player, "seek-retry", reopenEngine)
        } else {
            pendingSeek = PendingSeek.Absolute(retry.targetMs)
            pendingGeneration = generation
            pendingSource = "seek-retry"
            schedulePendingFlush()
        }
    }

    fun seekDisplayPositionMs(): Long =
        seekDisplayPositionMs(
            coordinator.state,
            attachedPlayer?.currentPosition ?: 0L,
            clock(),
        )

    fun onEngineError(
        mediaIdentity: SeekMediaIdentity? = mediaIdentity(currentMediaItem()),
        retryable: Boolean = true,
    ): Boolean {
        if (mediaIdentity == null) return false
        val failed =
            coordinator.onEngineError(
                engine = engineProvider(),
                mediaIdentity = mediaIdentity,
                retryable = retryable,
                nowElapsedMs = clock(),
            )
        if (failed) {
            deadlineJob?.cancel()
            clearPendingSeek()
            publish()
        }
        return failed
    }

    fun onSourceTransition(mediaItem: MediaItem) {
        val identity = mediaIdentity(mediaItem) ?: return failUnsupported()
        coordinator.onSourceTransition(identity, clock())
        val state = coordinator.state
        if (
            state is SeekState.Idle ||
                (state as? SeekState.Failed)?.reason == SeekFailureReason.SOURCE_CHANGED
        ) {
            deadlineJob?.cancel()
            clearPendingSeek()
            cancelTranscodeWork()
        }
        publish()
    }

    fun observeSource(mediaItem: MediaItem?) {
        mediaIdentity(mediaItem)?.let(coordinator::observeSource)
        publish()
    }

    fun restartTranscodeForNetwork(lease: SeekRequestLease, source: String) {
        scheduleTranscodeRestart(lease, source)
    }

    private fun requestMediaItemSeek(index: Int, positionMs: Long, source: String) {
        val player = attachedPlayer ?: return failUnsupported()
        if (index !in 0 until player.mediaItemCount) return failUnsupported()
        val currentItem = player.currentMediaItem ?: return failUnsupported()
        val currentIdentity = mediaIdentity(currentItem) ?: return failUnsupported()
        val targetItem = player.getMediaItemAt(index)
        val targetIdentity = mediaIdentity(targetItem) ?: return failUnsupported()
        coordinator.ensureSource(currentIdentity)
        resetRequestWork()
        val targetSourceUri = mediaSourceUri(targetItem)
        val generation =
            coordinator.beginRequestForCrossItemTarget(
                targetMs = 0L,
                durationMs = player.duration,
                issuedAtMs = clock(),
                engine = engineProvider(),
                targetSourceUri = targetSourceUri,
            )
        userSeekGeneration = generation
        activeTarget =
            ActiveTarget(
                requestGeneration = generation,
                intent = PlayerViewModel.SeekIntent.MediaItem(index, positionMs),
                mediaItemIndex = index,
                mediaIdentity = targetIdentity,
                targetSourceUri = targetSourceUri,
                transcodeRestartBudgetKey =
                    TranscodeRestartBudgetKey(
                        requestId = generation,
                        targetGeneration = nextTranscodeRestartTargetGeneration(),
                    ),
            )
        PlaybackDiag.log(
            "requestMediaItemSeek g$generation index=$index positionMs=$positionMs " +
                "current=${currentIdentity.itemId}/${currentIdentity.sourceFingerprint} " +
                "target=${targetIdentity.itemId}/${targetIdentity.sourceFingerprint} " +
                "engine=${engineProvider()} duration=${player.duration}"
        )
        publish()
        executeCurrent(player, source)
    }

    private fun requestAdjacentMediaItemSeek(forward: Boolean, source: String) {
        val player = attachedPlayer ?: return failUnsupported()
        val targetIndex = if (forward) player.nextMediaItemIndex else player.previousMediaItemIndex
        if (targetIndex == C.INDEX_UNSET) return failUnsupported()
        requestMediaItemSeek(targetIndex, 0L, source)
    }

    private fun executeCurrent(player: Player, source: String, reopenEngine: Boolean = false) {
        val target = activeTarget ?: return failUnsupported()
        val current = coordinator.state as? SeekState.Seeking
        if (current == null || current.requestGeneration != target.requestGeneration) return
        val targetMs =
            seekDispatchTargetMs(
                state = coordinator.state,
                requestGeneration = target.requestGeneration,
                durationMs = player.duration,
            ) ?: return
        val lease = markDispatched(target.requestGeneration, target.mediaIdentity) ?: return
        val absoluteExoHlsSeek =
            target.intent is PlayerViewModel.SeekIntent.Absolute &&
                target.targetSourceUri.contains(".m3u8", ignoreCase = true) &&
                engineProvider() == SeekEngine.EXOPLAYER
        val restartTranscode =
            absoluteExoHlsSeek &&
                (target.forceFreshTranscodeSource ||
                    shouldRestartTranscodeSession(
                        isTranscodeStream =
                            target.targetSourceUri.contains(".m3u8", ignoreCase = true),
                        isExoPlayer = engineProvider() == SeekEngine.EXOPLAYER,
                        targetMs = targetMs,
                        currentPositionMs = player.currentPosition,
                        bufferedPositionMs = player.bufferedPosition,
                        sessionStartMs =
                            player.currentMediaItem
                                ?.mediaMetadata
                                ?.extras
                                ?.getLong(PLAYER_EXTRA_SEEK_SESSION_START_MS, 0L) ?: 0L,
                    ))
        if (restartTranscode) {
            scheduleTranscodeRestart(lease, source)
            return
        }
        runCatching {
            when (val intent = target.intent) {
                is PlayerViewModel.SeekIntent.MediaItem ->
                    player.seekTo(intent.index, intent.positionMs)
                is PlayerViewModel.SeekIntent.AdjacentMediaItem ->
                    if (intent.forward) player.seekToNextMediaItem()
                    else player.seekToPreviousMediaItem()
                else ->
                    if (reopenEngine) player.seekTo(target.mediaItemIndex, targetMs)
                    else player.seekTo(targetMs)
            }
            if (reopenEngine) player.prepare()
        }
            .onFailure {
                PlaybackDiag.log(
                    "engine seekTo THREW g${target.requestGeneration}: ${it.javaClass.simpleName}"
                )
                Timber.w(it, "seek 同步拒绝：source=%s target=%d", source, targetMs)
                failActiveSeek(SeekFailureReason.REJECTED, retryable = false)
            }
            .onSuccess {
                PlaybackDiag.log(
                    "engine seekTo OK g${target.requestGeneration} target=$targetMs intent=${target.intent}"
                )
                armTranscodeWatchdog(
                    lease = lease,
                    source = source,
                    enabled =
                        target.intent is PlayerViewModel.SeekIntent.Absolute &&
                            target.targetSourceUri.contains(".m3u8", ignoreCase = true) &&
                            engineProvider() == SeekEngine.EXOPLAYER,
                )
            }
    }

    private fun markDispatched(
        generation: Long,
        expectedMediaIdentity: SeekMediaIdentity,
    ): SeekRequestLease? {
        coordinator.onDispatched(
            requestGeneration = generation,
            engine = engineProvider(),
            expectedMediaIdentity = expectedMediaIdentity,
            nowElapsedMs = clock(),
        )
        publish()
        armDeadline()
        return coordinator.captureRequestLease()
    }

    private fun tryFlushPending() {
        val generation = pendingGeneration ?: return
        val current = coordinator.state as? SeekState.Seeking ?: return
        if (current.requestGeneration != generation) return
        val player = attachedPlayer ?: return
        if (
            !isSeekRequestReady(
                playerAttached = true,
                durationMs = player.duration,
                playbackState = player.playbackState,
                currentPositionMs = player.currentPosition,
            )
        ) {
            return
        }
        val pending = pendingSeek ?: return
        val resolved =
            when (pending) {
                is PendingSeek.Absolute -> pending.targetMs
                is PendingSeek.Fraction -> seekTargetFromFraction(pending.fraction, player.duration)
                is PendingSeek.Relative -> player.currentPosition + pending.deltaMs
            }
        coordinator.onTargetResolved(
            requestGeneration = generation,
            targetMs = resolved,
            durationMs = player.duration,
        )
        activeTarget = activeTarget?.let { target ->
            val previousTargetMs = (target.intent as? PlayerViewModel.SeekIntent.Absolute)?.targetMs
            target.copy(
                intent = PlayerViewModel.SeekIntent.Absolute(resolved),
                transcodeRestartBudgetKey =
                    if (previousTargetMs == resolved) {
                        target.transcodeRestartBudgetKey
                    } else {
                        target.transcodeRestartBudgetKey.copy(
                            targetGeneration = nextTranscodeRestartTargetGeneration()
                        )
                    },
            )
        }
        publish()
        val source = pendingSource
        clearPendingSeek(cancelFlush = false)
        executeCurrent(player, source)
    }

    private fun schedulePendingFlush() {
        pendingFlushJob?.cancel()
        val generation = pendingGeneration ?: return
        pendingFlushJob = scope.launch {
            while (isActive) {
                delay(pendingRetryMs)
                if (pendingGeneration != generation) return@launch
                tryFlushPending()
                if (pendingGeneration == null) return@launch
            }
        }
    }

    private fun armDeadline() {
        deadlineJob?.cancel()
        val seeking = coordinator.state as? SeekState.Seeking ?: return
        val generation = seeking.requestGeneration
        deadlineJob = scope.launch {
            while (isActive) {
                val waiting = coordinator.state as? SeekState.Seeking ?: return@launch
                if (waiting.requestGeneration != generation) return@launch
                val remaining =
                    (waiting.requestedAtMs + waiting.policy.completionTimeoutMs - clock())
                        .coerceAtLeast(1L)
                deadlineDelay(remaining)
                val live = coordinator.state as? SeekState.Seeking ?: return@launch
                if (live.requestGeneration != generation) return@launch
                coordinator.onTick(clock())
                publish()
                val after = coordinator.state as? SeekState.Seeking
                if (after?.requestGeneration == generation) {
                    continue
                }
                if (pendingGeneration == generation) clearPendingSeek()
                cancelTranscodeWork()
                return@launch
            }
        }
    }

    private fun failActiveSeek(
        reason: SeekFailureReason,
        retryable: Boolean,
        lease: SeekRequestLease? = null,
    ) {
        if (lease != null && !coordinator.isCurrent(lease)) return
        coordinator.failCurrent(
            reason = reason,
            retryable = retryable,
            nowElapsedMs = clock(),
            lease = lease,
        )
        deadlineJob?.cancel()
        clearPendingSeek()
        publish()
    }

    private fun failUnsupported() {
        cancelPendingFlush()
        deadlineJob?.cancel()
        cancelTranscodeWork()
        val sourceUri = currentMediaItem()?.let(::mediaSourceUri).orEmpty()
        coordinator.failUnsupported(
            seekConfirmationPolicyForTarget(
                engine = engineProvider(),
                mediaSourceUri = sourceUri,
            )
        )
        publish()
    }

    private fun scheduleTranscodeRestart(lease: SeekRequestLease, source: String) {
        if (!coordinator.isCurrent(lease)) return
        transcodeRestartPendingLease = lease
        transcodeRestartDebounceJob?.cancel()
        transcodeRestartDebounceJob = scope.launch {
            delay(transcodeDebounceMs)
            if (!coordinator.isCurrent(lease)) return@launch
            if (transcodeRestartJob?.isActive == true) return@launch
            val pending = transcodeRestartPendingLease ?: return@launch
            if (pending != lease || !coordinator.isCurrent(pending)) return@launch
            transcodeRestartPendingLease = null
            restartTranscodeSession(lease, source)
        }
    }

    private fun restartTranscodeSession(lease: SeekRequestLease, source: String) {
        if (!coordinator.isCurrent(lease)) return
        val player =
            attachedPlayer
                ?: return failActiveSeek(
                    SeekFailureReason.SESSION_REBUILD_FAILED,
                    retryable = true,
                    lease = lease,
                )
        if (engineProvider() != SeekEngine.EXOPLAYER) return
        val mediaItem =
            player.currentMediaItem
                ?: return failActiveSeek(
                    SeekFailureReason.SESSION_REBUILD_FAILED,
                    retryable = true,
                    lease = lease,
                )
        val bridge =
            sessionBridge
                ?: return failActiveSeek(
                    SeekFailureReason.SESSION_REBUILD_FAILED,
                    retryable = true,
                    lease = lease,
                )
        val mediaId = mediaItem.mediaId
        val index = player.currentMediaItemIndex
        val targetMs = lease.targetMs
        val now = clock()
        val budgetKey =
            activeTarget
                ?.takeIf { it.requestGeneration == lease.requestGeneration }
                ?.transcodeRestartBudgetKey
                ?: TranscodeRestartBudgetKey(
                    requestId = lease.requestGeneration,
                    targetGeneration = nextTranscodeRestartTargetGeneration(),
                )
        if (!consumeTranscodeRestartAttempt(budgetKey, now)) {
            failActiveSeek(
                SeekFailureReason.SESSION_REBUILD_FAILED,
                retryable = true,
                lease = lease,
            )
            return
        }
        transcodeRestartLease = lease
        transcodeRestartJob = scope.launch {
            try {
                val replacement = runCatching {
                    bridge.rebuildForSeek(
                        mediaId,
                        lease.mediaIdentity.mediaSourceId,
                        targetMs,
                    )
                }
                    .onFailure { Timber.e(it, "转码重开会话：重建播放信息异常") }
                    .getOrNull()
                if (!coordinator.isCurrent(lease)) return@launch
                val livePlayer = attachedPlayer
                if (livePlayer == null || livePlayer !== player) return@launch
                if (
                    livePlayer.currentMediaItem?.mediaId != mediaId ||
                        livePlayer.currentMediaItemIndex != index
                ) {
                    return@launch
                }
                if (
                    replacement == null ||
                        replacement.mediaIdentity.mediaSourceId !=
                            lease.mediaIdentity.mediaSourceId ||
                        !coordinator.prepareSourceReplacement(
                            lease,
                            replacement.mediaIdentity,
                        )
                ) {
                    failActiveSeek(
                        SeekFailureReason.SESSION_REBUILD_FAILED,
                        retryable = true,
                        lease = lease,
                    )
                    return@launch
                }
                // The rebuild suspends; use the transport intent that is current at the mutation
                // point instead of replaying the value captured before the network wait.
                val playWhenReady = livePlayer.playWhenReady
                activeTarget =
                    activeTarget
                        ?.takeIf { it.requestGeneration == lease.requestGeneration }
                        ?.copy(
                            replacementSourceFingerprint =
                                replacement.mediaIdentity.sourceFingerprint
                        ) ?: activeTarget
                publish()
                bridge.onSessionReplaced(replacement)
                livePlayer.replaceMediaItem(index, replacement.mediaItem)
                livePlayer.seekTo(index, targetMs)
                livePlayer.prepare()
                if (playWhenReady) livePlayer.play() else livePlayer.pause()
                Timber.d(
                    "转码 seek 重开会话：item=%s target=%d source=%s index=%d attempts=%d",
                    mediaId,
                    targetMs,
                    source,
                    index,
                    transcodeRestartWindowCount,
                )
            } finally {
                if (transcodeRestartLease == lease) {
                    transcodeRestartLease = null
                    val merged = transcodeRestartPendingLease
                    transcodeRestartPendingLease = null
                    if (
                        merged != null &&
                            merged != lease &&
                            coordinator.isCurrent(merged) &&
                            kotlin.math.abs(merged.targetMs - targetMs) > 2_000L
                    ) {
                        scheduleTranscodeRestart(merged, "merged")
                    }
                }
            }
        }
    }

    private fun consumeTranscodeRestartAttempt(
        key: TranscodeRestartBudgetKey,
        nowElapsedMs: Long,
    ): Boolean {
        if (
            key != transcodeRestartBudgetKey ||
                nowElapsedMs - transcodeRestartWindowStartMs > TRANSCODE_RESTART_WINDOW_MS
        ) {
            transcodeRestartBudgetKey = key
            transcodeRestartWindowStartMs = nowElapsedMs
            transcodeRestartWindowCount = 0
        }
        if (transcodeRestartWindowCount >= TRANSCODE_RESTART_WINDOW_MAX) return false
        transcodeRestartWindowCount++
        return true
    }

    private fun nextTranscodeRestartTargetGeneration(): Long {
        nextTranscodeRestartTargetGeneration++
        return nextTranscodeRestartTargetGeneration
    }

    private fun armTranscodeWatchdog(
        lease: SeekRequestLease,
        source: String,
        enabled: Boolean,
    ) {
        transcodeWatchdogJob?.cancel()
        if (!enabled) return
        transcodeWatchdogJob = scope.launch {
            delay(transcodeWatchdogDelayMs)
            if (!coordinator.isCurrent(lease)) return@launch
            val player = attachedPlayer ?: return@launch
            val stalled =
                player.playbackState == Player.STATE_BUFFERING &&
                    kotlin.math.abs(player.currentPosition - lease.targetMs) >
                        TRANSCODE_SEEK_WATCHDOG_TOLERANCE_MS
            if (stalled) {
                Timber.w(
                    "转码 seek 看门狗：target=%d position=%d source=%s",
                    lease.targetMs,
                    player.currentPosition,
                    source,
                )
                scheduleTranscodeRestart(lease, "watchdog")
            }
        }
    }

    private fun resetRequestWork() {
        deadlineJob?.cancel()
        deadlineJob = null
        clearPendingSeek()
        cancelTranscodeWork()
    }

    private fun cancelRequestState() {
        cancelPendingFlush()
        deadlineJob?.cancel()
        deadlineJob = null
        clearPendingSeek(cancelFlush = false)
        cancelTranscodeWork()
        coordinator.cancelCurrent()
        publish()
    }

    private fun clearPendingSeek(cancelFlush: Boolean = true) {
        if (cancelFlush) cancelPendingFlush()
        pendingSeek = null
        pendingGeneration = null
        pendingSource = ""
    }

    private fun cancelPendingFlush() {
        pendingFlushJob?.cancel()
        pendingFlushJob = null
    }

    private fun cancelTranscodeWork() {
        transcodeWatchdogJob?.cancel()
        transcodeWatchdogJob = null
        transcodeRestartDebounceJob?.cancel()
        transcodeRestartDebounceJob = null
        transcodeRestartJob?.cancel()
        transcodeRestartJob = null
        transcodeRestartPendingLease = null
        transcodeRestartLease = null
    }

    private fun detachPlayer() {
        val player = attachedPlayer ?: return
        runCatching { player.removeListener(playerListener) }
        runCatching { (player as? MPVPlayer)?.removeSeekEventListener(mpvListener) }
        attachedPlayer = null
    }

    private fun currentMediaItem(): MediaItem? = attachedPlayer?.currentMediaItem

    private fun mediaIdentity(mediaItem: MediaItem?): SeekMediaIdentity? {
        val item = mediaItem ?: return null
        return mediaIdentityProvider(item)
    }

    private fun publish() {
        val state = coordinator.state
        _state.value =
            if (state is SeekState.Failed && state.reason == SeekFailureReason.TIMEOUT) {
                SeekState.Idle
            } else {
                state
            }
    }

    private fun mediaSourceUri(item: MediaItem): String = mediaSourceUriProvider(item)
}

internal fun seekSourceUriFromItem(item: MediaItem): String =
    item.mediaMetadata.extras?.getString(PLAYER_EXTRA_SEEK_SOURCE_URI)?.takeIf(String::isNotBlank)
        ?: item.localConfiguration?.uri?.toString()
        ?: item.requestMetadata.mediaUri?.toString().orEmpty()

internal fun seekMediaIdentityFromItem(item: MediaItem): SeekMediaIdentity? {
    val itemId = item.mediaId.takeIf(String::isNotBlank) ?: return null
    val sourceUri = seekSourceUriFromItem(item)
    if (sourceUri.isBlank()) return null
    return seekMediaIdentityFor(
        itemId = itemId,
        mediaSourceId =
            item.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID).orEmpty(),
        mediaSourceUri = sourceUri,
    )
}

/**
 * The production translation boundary from Media3 / mpv seek callbacks to the coordinator.
 *
 * ExoPlayer supplies the new position on SEEK discontinuity. mpv supplies a fresh SEEK without a
 * position, followed by PLAYBACK_RESTART with the checked position. No callback is forwarded twice.
 */
class SeekPlayerEventListener(
    private val coordinator: SeekRequestCoordinator,
    private val engine: () -> SeekEngine,
    private val mediaIdentity: (MediaItem?) -> SeekMediaIdentity?,
    private val readyPositionMs: () -> Long?,
    private val nowElapsedMs: () -> Long,
    private val onStateChanged: () -> Unit = {},
) : Player.Listener, MpvSeekEventListener {
    override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
    ) {
        PlaybackDiag.log(
            "event discontinuity reason=$reason old=${oldPosition.mediaItem?.mediaId}@${oldPosition.positionMs} " +
                "new=${newPosition.mediaItem?.mediaId}@${newPosition.positionMs} engine=${engine()}"
        )
        if (engine() != SeekEngine.EXOPLAYER || reason != Player.DISCONTINUITY_REASON_SEEK) {
            return
        }
        if (newPosition.positionMs < 0L) return
        val identity = mediaIdentity(newPosition.mediaItem) ?: return
        val changed =
            coordinator.onSeekAccepted(
                engine = SeekEngine.EXOPLAYER,
                mediaIdentity = identity,
                positionMs = newPosition.positionMs,
            )
        if (!changed) return
        onStateChanged()
        readyPositionMs()?.let { positionMs ->
            complete(identity = identity, positionMs = positionMs)
        }
    }

    override fun onPlaybackStateChanged(state: Int) {
        PlaybackDiag.log("event playbackState=$state engine=${engine()}")
        if (engine() != SeekEngine.EXOPLAYER || state != Player.STATE_READY) return
        val identity = mediaIdentity(null) ?: return
        val positionMs = readyPositionMs() ?: return
        complete(identity = identity, positionMs = positionMs)
    }

    override fun onMpvSeekAccepted() {
        if (engine() != SeekEngine.MPV) return
        val identity = mediaIdentity(null) ?: return
        if (
            coordinator.onSeekAccepted(
                engine = SeekEngine.MPV,
                mediaIdentity = identity,
                positionMs = null,
            )
        ) {
            onStateChanged()
        }
    }

    override fun onMpvPlaybackRestarted(positionMs: Long) {
        if (engine() != SeekEngine.MPV) return
        val identity = mediaIdentity(null) ?: return
        complete(identity = identity, positionMs = positionMs)
    }

    private fun complete(identity: SeekMediaIdentity, positionMs: Long) {
        if (
            coordinator.onPlaybackReady(
                engine = engine(),
                mediaIdentity = identity,
                positionMs = positionMs,
                nowElapsedMs = nowElapsedMs(),
            )
        ) {
            onStateChanged()
        }
    }
}
