package com.zhangwenkang.cinefin.player.local.presentation

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.FindroidSegment
import com.zhangwenkang.cinefin.models.FindroidSegmentType
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_EPISODE_NUMBER
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_MEDIA_INFO
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_MEDIA_SOURCE_ID
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_SEASON_NUMBER
import com.zhangwenkang.cinefin.player.core.domain.models.PLAYER_EXTRA_SUBTITLE_SOURCES
import com.zhangwenkang.cinefin.player.core.domain.models.PlaybackMediaIdentity
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerChapter
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerMediaInfo
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.player.core.domain.models.SubtitleAppearance
import com.zhangwenkang.cinefin.player.core.domain.models.SubtitleStyle
import com.zhangwenkang.cinefin.player.core.playback.AutomaticPlaybackRecoveryFailure
import com.zhangwenkang.cinefin.player.core.playback.AutomaticPlaybackRecoveryRequest
import com.zhangwenkang.cinefin.player.core.playback.AutomaticPlaybackRecoveryResult
import com.zhangwenkang.cinefin.player.core.playback.EngineTrack
import com.zhangwenkang.cinefin.player.core.playback.EngineTrackType
import com.zhangwenkang.cinefin.player.core.playback.PlaybackEngine
import com.zhangwenkang.cinefin.player.local.R
import com.zhangwenkang.cinefin.player.local.audio.AudioDelayProcessor
import com.zhangwenkang.cinefin.player.local.diag.PlaybackDiag
import com.zhangwenkang.cinefin.player.local.domain.AutomaticDecodeFallbackGate
import com.zhangwenkang.cinefin.player.local.domain.AutomaticDecodeFallbackInput
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryDecision
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryObservation
import com.zhangwenkang.cinefin.player.local.domain.AutomaticPlaybackRecoveryTracker
import com.zhangwenkang.cinefin.player.local.domain.PlaybackCoordinatorImpl
import com.zhangwenkang.cinefin.player.local.domain.PlaybackPositionWriter
import com.zhangwenkang.cinefin.player.local.domain.PlaybackQueueEntry
import com.zhangwenkang.cinefin.player.local.domain.PlaybackRequestToken
import com.zhangwenkang.cinefin.player.local.domain.PlayerDecodeMode
import com.zhangwenkang.cinefin.player.local.domain.PlayerEndBehavior
import com.zhangwenkang.cinefin.player.local.domain.PlayerExitAction
import com.zhangwenkang.cinefin.player.local.domain.PlayerExplicitExitController
import com.zhangwenkang.cinefin.player.local.domain.PlayerExtraPreferences
import com.zhangwenkang.cinefin.player.local.domain.PlayerItemEndAction
import com.zhangwenkang.cinefin.player.local.domain.PlayerProgressRecoveryPhase
import com.zhangwenkang.cinefin.player.local.domain.PlayerProgressRecoveryRequest
import com.zhangwenkang.cinefin.player.local.domain.PlayerProgressRecoveryStatus
import com.zhangwenkang.cinefin.player.local.domain.PlayerQueueEndAction
import com.zhangwenkang.cinefin.player.local.domain.SeekMediaIdentity
import com.zhangwenkang.cinefin.player.local.domain.SeekState
import com.zhangwenkang.cinefin.player.local.domain.SeriesPlaybackTraceTracker
import com.zhangwenkang.cinefin.player.local.domain.SeriesResolutionTraceLog
import com.zhangwenkang.cinefin.player.local.domain.SleepTimerController
import com.zhangwenkang.cinefin.player.local.domain.TrackSelectionEngine
import com.zhangwenkang.cinefin.player.local.domain.TrickplayTiles
import com.zhangwenkang.cinefin.player.local.domain.isLocalPlaybackSource
import com.zhangwenkang.cinefin.player.local.domain.isTranscodeStreamUri
import com.zhangwenkang.cinefin.player.local.domain.playbackMediaIdentity
import com.zhangwenkang.cinefin.player.local.domain.playerExitAction
import com.zhangwenkang.cinefin.player.local.domain.redactUrlSecrets
import com.zhangwenkang.cinefin.player.local.domain.seekMediaIdentityFor
import com.zhangwenkang.cinefin.player.local.domain.seriesBackendKind
import com.zhangwenkang.cinefin.player.local.domain.shouldReportStopOnPlayerExit
import com.zhangwenkang.cinefin.player.local.domain.shouldStopPlaybackServiceOnExit
import com.zhangwenkang.cinefin.player.local.domain.speedForPlaybackSession
import com.zhangwenkang.cinefin.player.local.engine.EngineSwitchOutcome
import com.zhangwenkang.cinefin.player.local.engine.EngineSwitchSnapshot
import com.zhangwenkang.cinefin.player.local.engine.exo.ExoSubtitleHooks
import com.zhangwenkang.cinefin.player.local.mpv.MPVPlayer
import com.zhangwenkang.cinefin.player.local.mpv.MpvNativeReadPhase
import com.zhangwenkang.cinefin.player.local.session.ErrorPolicy
import com.zhangwenkang.cinefin.player.local.session.PLAYER_ERROR_BACKEND_SWITCH_FAILED
import com.zhangwenkang.cinefin.player.local.session.PLAYER_ERROR_SOURCE_RESOLUTION_FAILED
import com.zhangwenkang.cinefin.player.local.session.PLAYER_ERROR_STARTUP_SOURCE_FAILED
import com.zhangwenkang.cinefin.player.local.session.PlaybackErrorClassification
import com.zhangwenkang.cinefin.player.local.session.PlaybackSessionOwner
import com.zhangwenkang.cinefin.player.local.session.PlayerErrorInfo
import com.zhangwenkang.cinefin.player.local.session.ProgressFallbackSnapshot
import com.zhangwenkang.cinefin.player.local.session.ProgressWatchdog
import com.zhangwenkang.cinefin.player.local.session.RecoveryOwnershipSnapshot
import com.zhangwenkang.cinefin.player.local.session.SourceResolutionIntent
import com.zhangwenkang.cinefin.player.local.session.StartupStateMachine
import com.zhangwenkang.cinefin.player.local.session.WatchdogInput
import com.zhangwenkang.cinefin.player.local.session.recoveryRetains
import com.zhangwenkang.cinefin.player.local.subtitle.PlayerSubtitleController
import com.zhangwenkang.cinefin.player.local.subtitle.ScopedSubtitleSelection
import com.zhangwenkang.cinefin.player.local.subtitle.SideloadedSubtitle
import com.zhangwenkang.cinefin.player.local.subtitle.SideloadedSubtitleStore
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleAppearancePreferences
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleOverlayState
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitlePrimarySwitchFailure
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleSecondaryUnavailableReason
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleSelectionScope
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleSelectionSnapshot
import com.zhangwenkang.cinefin.player.local.subtitle.isMpvPreferredSubtitleCodec
import com.zhangwenkang.cinefin.player.local.subtitle.shouldSuppressSecondaryForMpvPrimarySelection
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.PlaybackSourceAttemptContext
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.settings.domain.Constants
import com.zhangwenkang.cinefin.settings.domain.PlayerDecodeFallback
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.File
import java.util.Locale
import java.util.UUID
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.jellyfin.sdk.model.api.BaseItemKind
import timber.log.Timber

@HiltViewModel
class PlayerViewModel
@Inject
constructor(
    private val application: Application,
    private val repository: JellyfinRepository,
    private val playbackPositionWriter: PlaybackPositionWriter,
    private val appPreferences: AppPreferences,
    private val playerHolder: PlayerHolder,
    private val savedStateHandle: SavedStateHandle,
    /** W55 睡眠定时统一：进程级状态源（音乐 / 视频共用同一计时器）。 */
    private val sleepTimerController: SleepTimerController,
    // Concrete binding avoids a missing TV-module coordinator binding.
    private val playbackCoordinator: PlaybackCoordinatorImpl,
    /** W86-B：当前用户 id 是字幕单片命名空间的权威来源，登录 / 切用户时由 SetupRepository 更新。 */
    private val jellyfinApi: JellyfinApi,
) : ViewModel(), Player.Listener {
    private val playlistManager
        get() = playerHolder.playlistManager

    companion object {
        /** 播放核心取值，与 `AppPreferences.playerBackend` 里存的一致 */
        const val PLAYER_BACKEND_EXOPLAYER = "exoplayer"
        const val PLAYER_BACKEND_MPV = "mpv"

        // Local hardware -> server transcode -> local software.
        const val DECODE_MODE_HARDWARE = "hardware"
        const val DECODE_MODE_SOFTWARE = "software"

        fun confirmedPosition(player: Player?): Long? =
            (player as? MPVPlayer)?.confirmedPosition()
                ?: player?.let {
                    confirmedEnginePosition(
                        it.currentMediaItem,
                        it.currentTimeline.isEmpty,
                        it.playbackState,
                        it.currentPosition,
                    )
                }

        fun confirmedBufferedPosition(player: Player?, currentPositionMs: Long?): Long? =
            currentPositionMs?.let {
                boundedBufferedPosition(it, player?.bufferedPosition ?: C.TIME_UNSET)
            }

        /** 单次队列补片最多新增条数：超大剧集（库里有 370 集的）不一次拉满，避免长时间占用网络与播放器时间线 */
        private const val MAX_QUEUE_FILL_ITEMS = 150

        /** 每条插入之间让出主线程的时间（> 1 帧），保证输入 / 渲染消息有机会执行 */
        private const val QUEUE_FILL_STEP_DELAY_MS = 50L

        /** W20（§1.11）：进度常驻上报间隔。播放中每 5 秒向服务端写一次 UserData 进度 */
        private const val PROGRESS_REPORT_INTERVAL_MS = 5_000L

        /** W20：同一集「停止上报」的去重窗口（自然播完已报过 stop，换集回调不要再报一次） */
        private const val STOP_REPORT_DEDUPE_MS = 15_000L

        private const val PLAYBACK_SESSION_SAMPLE_INTERVAL_MS = 1_000L
        private const val SOURCE_RESOLUTION_OUTER_TIMEOUT_MS = 35_000L

        /** W73（#8）：网络类播放错误的原地重试窗口 / 次数上限（超过则交给错误卡片，不换内核、不重启页面）。 */
        private const val NETWORK_RETRY_WINDOW_MS = 30_000L
        private const val NETWORK_RETRY_MIN_INTERVAL_MS = 3_000L
        private const val NETWORK_RETRY_MAX = 2

        private const val PROGRESS_RECOVERY_OBSERVE_WINDOW_MS = 5_000L
        private const val AUTOMATIC_RECOVERY_SAMPLE_INTERVAL_MS = 250L
    }

    val player: Player
        get() = playerHolder.player

    val existingPlayer: Player?
        get() = playerAccess.existingPlayer()

    /**
     * Compose 依赖更新只允许读取尚未退出 / finalize 的活动实例。
     *
     * 该属性与 retry、player error、segment 共用 [PlayerAccessInvariant]；关闭后绝不触碰 lazy [player] getter。
     */
    val uiPlayer: Player?
        get() = playerAccess.existingPlayer()

    fun createDelayedPlayerEventDispatcher(
        onFallbackToMpv: () -> Unit,
        onRestartWithServerTranscode: () -> Unit,
        onFallbackToSoftware: () -> Unit,
        onFallbackToExoForProgressStall: (String) -> Unit,
    ): PlayerDelayedEventDispatcher =
        PlayerDelayedEventDispatcher(
            playerAccess = playerAccess,
            onFallbackToMpv = onFallbackToMpv,
            onRestartWithServerTranscode = onRestartWithServerTranscode,
            onFallbackToSoftware = onFallbackToSoftware,
            onFallbackToExoForProgressStall = onFallbackToExoForProgressStall,
        )

    private val _uiState =
        MutableStateFlow(
            UiState(
                currentItemTitle = "",
                currentSegment = null,
                currentSkipButtonStringRes = R.string.player_controls_skip_intro,
                currentChapters = emptyList(),
                fileLoaded = false,
            )
        )
    val uiState = _uiState.asStateFlow()

    private val sessionOwner = PlaybackSessionOwner(onSnapshotsChanged = ::publishPlaybackSnapshots)

    /** 唯一投影点：把 [errorPolicy] 的当前错误写进 UI 状态；policy 是错误事实的唯一来源。 */
    private fun publishPlayerError() {
        val error =
            errorPolicy.current?.let { current ->
                // VIDEO-50：只有起播期源失败才按本地 / 在线分流文案与动作。
                if (current.codeName == PLAYER_ERROR_STARTUP_SOURCE_FAILED) {
                    current.copy(isLocalSource = currentPlaybackIsLocalSource())
                } else {
                    current
                }
            }
        _uiState.update { it.copy(playerError = error) }
    }

    /** 出错条目是不是本地媒体库（`local-` 合成源 / SAF content://）；判据与进度回写同一份。 */
    private fun currentPlaybackIsLocalSource(): Boolean {
        val extras = playerHolder.existingPlayer?.currentMediaItem?.mediaMetadata?.extras
        return isLocalPlaybackSource(
            mediaSourceId = extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID),
            sourceUri = extras?.getString(PLAYER_EXTRA_SEEK_SOURCE_URI),
        )
    }

    private var playbackSessionJob: Job? = null
    private var playbackStartupJob: Job? = null

    /** 播放错误的唯一决策者：错误发不发、发哪一种、起播重试预算与失败去重全归它。 */
    private val errorPolicy =
        ErrorPolicy(
            nowMs = SystemClock::elapsedRealtime,
            sourceResolutionMessage = {
                application.getString(R.string.player_source_resolution_failed)
            },
            backendName = { playerBackend },
            progressStalledMessage = {
                application.getString(R.string.player_progress_recovery_generic)
            },
        )
    /** 进度看门狗：terminal / 兜底 / 恢复的判定与分发都归它，VM 只采集输入、执行计划。 */
    private val watchdog = ProgressWatchdog()
    private val explicitExitController = PlayerExplicitExitController()
    private val playbackResourcesGate = PlayerExitFinalizationGate()
    private val playerAccess =
        PlayerAccessInvariant(
            isClosed = { explicitExitController.isExited || playbackResourcesGate.isCompleted },
            existingPlayerProvider = { playerHolder.existingPlayer },
        )
    private val postSuspendCallbackCoordinator =
        PlayerPostSuspendCallbackCoordinator(playerAccess = playerAccess)
    private val subtitlePublicationCoordinator =
        PlayerSubtitlePublicationCoordinator(
            playerAccess = playerAccess,
            publishPanel = ::publishSubtitlePanelState,
            routeSubtitle = { state ->
                applySubtitleRoutingOnly()
                ensureMpvPrimaryContent(state)
            },
        )

    private data class ReopenedProgressSource(
        val player: MPVPlayer,
        val engineSessionKey: String,
        val recoverySessionKey: String,
    )

    private var reopenedProgressSource: ReopenedProgressSource? = null
    private var preparingProgressRetry = false
    private val progressRecoveryOwnership =
        ProgressRecoveryJobOwner(
            scope = viewModelScope,
            currentSeekBinding = { seekSink.state.progressRecoverySeekBinding() },
            requestIsCurrent = ::progressRecoveryRequestIsCurrent,
            executeRetry = ::executeProgressRecoveryRetry,
            observeWindowMs = PROGRESS_RECOVERY_OBSERVE_WINDOW_MS,
            nativeReadPhase = { (playerHolder.existingPlayer as? MPVPlayer)?.nativeReadPhase() },
            onExhausted = ::publishExhaustedPlaybackFailure,
            nextAttempt = watchdog::nextRecoveryAttempt,
            recoveryExhausted = {
                watchdog.progressRecoveryStatus()?.phase == PlayerProgressRecoveryPhase.EXHAUSTED
            },
            releaseRecovery = watchdog::cancelRecovery,
        )
    private val segmentCallbackCoordinator =
        PlayerSegmentCallbackCoordinator(playerAccess = playerAccess)
    private var seriesPlaybackTrace: SeriesPlaybackTraceTracker? = null

    val sleepTimerState = sleepTimerController.state

    /** W55：选择睡眠定时分钟；null = 取消。 */
    fun selectSleepTimer(minutes: Int?) = sleepTimerController.select(minutes)

    // Buffering prevents codec-fallback events from being silently dropped.
    private val eventsChannel = Channel<PlayerEvents>(capacity = Channel.BUFFERED)
    val eventsChannelFlow = eventsChannel.receiveAsFlow()

    private val queueEndCloseChannel = Channel<Unit>(capacity = Channel.CONFLATED)
    val queueEndCloseRequests = queueEndCloseChannel.receiveAsFlow()

    private val automaticDecodeFallbackGate = AutomaticDecodeFallbackGate()
    private val automaticRecoveryRequestsChannel =
        Channel<AutomaticPlaybackRecoveryRequest>(capacity = Channel.BUFFERED)

    /** 自动解码回退请求；app/phone 必须把 token 交回 [recoverAutomatically]。 */
    val automaticRecoveryRequests = automaticRecoveryRequestsChannel.receiveAsFlow()

    private var activeAutomaticRecovery: AutomaticPlaybackRecoveryRequest? = null
    private var activeAutomaticSourceBackend: String? = null

    data class UiState(
        val currentItemTitle: String,
        /** 当前播放条目的 id，供播放页做海报取色等与条目相关的效果 */
        val currentItemId: UUID? = null,
        /** 当前条目的媒体源元数据（§1.8 信息面板；内核侧实测值由面板再合并一层） */
        val currentMediaInfo: PlayerMediaInfo? = null,
        /** 当前播放内核实际读到的流参数；绝不回退 source。 */
        val currentStreamMediaInfo: PlayerMediaInfo? = null,
        val playbackMediaIdentity: PlaybackMediaIdentity? = null,
        val playbackRequestGeneration: Long = 0L,
        val currentSegment: FindroidSegment?,
        val currentSkipButtonStringRes: Int,
        // Trickplay frames are loaded on demand.
        val trickplayIntervalMs: Int = 0,
        val trickplayVersion: Int = 0,
        val currentChapters: List<PlayerChapter>,
        val fileLoaded: Boolean,
        // Segment-chip duration comes from the live preference.
        val skipChipDurationMs: Long = 5_000L,
        val playerError: PlayerErrorInfo? = null,
        /** W86-C：seek 请求的唯一状态；UI 不再根据单次位置采样猜测完成。 */
        val seekState: SeekState = SeekState.Idle,
        /** 播放页 session 的唯一 loading / terminal / play-pause 投影。 */
        val playbackSession: PlaybackSessionUi = PlaybackSessionUi(),
    )

    data class PlaybackSessionUi(
        val pauseWhenReady: Boolean = true,
        val showPlayerError: Boolean = false,
        val showSeekFailure: Boolean = false,
        val loading: Boolean = true,
        val terminal: PlaybackRecovery? = null,
        val progressRecovery: PlaybackProgressRecoveryUi? = null,
        val lastConfirmedPositionMs: Long? = null,
    )

    data class PlaybackProgressRecoveryUi(
        val kind: String,
        val attempt: Int,
        val maxAttempts: Int,
        val exhausted: Boolean,
    )

    data class PlaybackRecovery(
        val kind: String,
        val positionMs: Long,
        val positionSource: PlaybackRetryPositionSource,
        val token: String,
        val cause: String? = null,
    )

    data class PlaybackProgressFallbackHandoff(
        val itemId: UUID,
        val itemKind: String,
        val mediaSourceId: String,
        val positionMs: Long,
    )

    enum class PlaybackRetryPositionSource {
        ENGINE_POSITION,
        PENDING_MPV_SEEK,
        USER_SEEK_TARGET_NEW_REQUEST,
        PERSISTED_RESUME,
        START_ZERO,
    }

    /** W86-C：Activity / 手势只能提交这些意图，不能直接操作底层播放器位置。 */
    sealed interface SeekIntent {
        data class Absolute(val targetMs: Long) : SeekIntent

        data class Fraction(val fraction: Float) : SeekIntent

        data class Relative(val deltaMs: Long) : SeekIntent

        data class MediaItem(
            val index: Int,
            val positionMs: Long = C.TIME_UNSET,
        ) : SeekIntent

        data class AdjacentMediaItem(val forward: Boolean) : SeekIntent
    }

    /** 字幕来源类别：面板行统一显示内嵌 / 外挂 / 侧载。 */
    enum class SubtitleOrigin {
        Embedded,
        External,
        Sideloaded,
    }

    /** 一行轨道当前的落点；图形 / 无映射原生轨只可能是 [Native]。 */
    enum class SubtitleAssignment {
        Primary,
        Secondary,
        Native,
    }

    enum class SubtitleTrackCapability {
        Recognizing,
        PrimaryAndSecondary,
        SecondaryOnly,
        NativeOnly,
    }

    /** 交换主次不可用的原因（面板据此禁用并显示原因）。 */
    enum class SubtitleSwapBlock {
        NoPrimary,
        NoSecondary,
        PrimaryNativeOnly,
        SecondaryNativeOnly,
        SameTrack,
    }

    enum class SubtitlePrimaryUnavailableReason {
        NativeSourceIdentityUnavailable
    }

    /** 字幕面板里的一行轨道选项（两个内核共用同一套 UI） */
    data class SubtitleOption(
        /** 兼容动作身份：稳定源优先用源序号；无法绑定源的 mpv 原生轨才用 sid。 */
        val id: Int,
        /** 跨内核发现阶段共享的稳定行身份；字幕原生轨出现前后不改变。 */
        val identity: String = "track:$id",
        val label: String,
        val language: String,
        val format: String,
        val origin: SubtitleOrigin,
        /** 可交给 Compose / libass 做文本主次分配。 */
        val textAssignable: Boolean,
        /** PGS / VobSub 等图形字幕；只能交给内核原生渲染。 */
        val graphic: Boolean,
        /** W27：本机导入的侧载字幕（面板行尾给「移除」入口）。 */
        val sideloaded: Boolean = false,
        /** 主路动作 id：Exo = 源序号；mpv = 原生 sid；null = 该纯源轨尚未注入 mpv。 */
        val primaryActionId: Int? = null,
        /** 次路动作 id：Exo = 源序号；mpv = 可解析源序号；null = 不可分配。 */
        val secondaryActionId: Int? = null,
        val assignment: SubtitleAssignment? = null,
        val capability: SubtitleTrackCapability = SubtitleTrackCapability.PrimaryAndSecondary,
        /** 已选文本源正在下载 / 解析；能力本身不因此降级。 */
        val recognizing: Boolean = false,
    )

    /**
     * 字幕面板状态。
     *
     * 两个内核最终都汇总成这一份状态：ExoPlayer 走自研字幕管线（Jellyfin 源清单）， mpv 走 mpv 自己的字幕轨（track id），面板 UI 不需要知道区别。
     */
    data class SubtitlePanelState(
        /** 唯一的全部轨道候选；每行只出现一次。 */
        val tracks: List<SubtitleOption> = emptyList(),
        val delayMs: Long = 0L,
        val appearance: SubtitleAppearance = SubtitleAppearance(),
        /** 主字幕是否由自研渲染接管（决定延迟是否即时生效、能否做双语） */
        val managed: Boolean = false,
        /** 当前媒体里存在可用的文字字幕（能调延迟 / 双语） */
        val controllable: Boolean = false,
        val loading: Boolean = false,
        /** 主字幕仅原生 / 无法映射时，次字幕整体不可分配。 */
        val secondaryAssignmentBlocked: Boolean = false,
        /** 选中图形 / 仅原生源无法唯一绑定 Media3 轨时的明确原因。 */
        val primaryUnavailableReason: SubtitlePrimaryUnavailableReason? = null,
        /** 当前 / 最近一次次字幕请求因图形或缺少 DeliveryUrl 被拒绝的明确原因。 */
        val secondaryUnavailableReason: SubtitleSecondaryUnavailableReason? = null,
        /** 主字幕切换失败时保留原轨，并给出可见原因供重试或改选。 */
        val primarySwitchFailure: SubtitlePrimarySwitchFailure? = null,
        /** 仅当主、次都是不同文本轨且动作 id 可解析时为 null。 */
        val swapBlockedReason: SubtitleSwapBlock? = SubtitleSwapBlock.NoPrimary,
        /** ASS/SSA 落在次字幕时的文本降级提示。 */
        val assSecondaryHint: Boolean = false,
        /**
         * 当前主字幕在 Exo 路径下建议改用 mpv 内核（ASS/SSA 特效与 PGS/VobSub 图形字幕）。
         *
         * 只在面板顶部出一条非阻断提示，不影响选轨；mpv 路径恒为 false。
         */
        val mpvSuggestedForPrimary: Boolean = false,
    )

    /** 音轨面板里的一行：轨道信息（编码 / 声道 / 码率） */
    data class AudioOption(
        /** 音频轨道组下标：ExoPlayer 与 mpv 都用同一套下标定位 */
        val id: Int,
        val label: String,
        val caption: String? = null,
        val selected: Boolean = false,
    )

    /** 音轨面板状态（§1.2：音轨延迟 + 轨道描述） */
    data class AudioPanelState(
        val options: List<AudioOption> = emptyList(),
        /** 音轨延迟（毫秒），正 = 声音延后 */
        val delayMs: Long = 0L,
    )

    private var items: MutableList<PlayerItem> = mutableListOf()

    private val seekSink
        get() = playerHolder.seekSink

    /* ---------- W73（#8）：网络类播放错误的原地重试状态 ---------- */

    private data class ExoNetworkRetryBinding(
        val player: ExoPlayer,
        val source: SeekMediaIdentity,
        val sourceEpoch: Long,
        val userSeekGeneration: Long,
    )

    private data class DeferredExoNetworkRetry(
        val binding: ExoNetworkRetryBinding,
        val error: PlaybackException,
        val resume: Boolean,
        val job: Job,
    )

    private var lastExoNetworkError: PlaybackException? = null
    private var lastExoDirectReopen: Pair<SeekMediaIdentity, Long>? = null
    private var deferredExoNetworkRetry: DeferredExoNetworkRetry? = null
    private var lastNetworkErrorMediaId: String? = null
    private var lastNetworkErrorPositionMs: Long? = null
    private var lastNetworkErrorAtMs = 0L
    private var networkRetryAttempts = 0
    private var networkSeekFailure: Pair<PlayerErrorInfo, SeekState.Failed>? = null
    private val automaticSourceReopenBudget = AutomaticSourceReopenBudget()

    /** 字幕/音轨的智能选择引擎：按语言优先级自动选轨，并记住用户的手动选择 */
    private val trackSelectionEngine = TrackSelectionEngine(appPreferences)

    /** 自研字幕管线：延迟 / 双语 / 外观（ExoPlayer 文字字幕由它接管） */
    val subtitleController =
        PlayerSubtitleController(
            viewModelScope,
            appPreferences,
            contentResolver = application.contentResolver,
        )

    /**
     * Exo 引擎的字幕延迟 / 样式出口（W4-T3a-1）。
     *
     * 引擎动词与既有面板入口共用同一份状态，不另立第二套延迟或样式。
     */
    private val exoSubtitleHooks =
        object : ExoSubtitleHooks {
            override fun subtitleDelayMs(): Long = subtitleController.overlayState.value.delayMs

            override fun setSubtitleDelayMs(delayMs: Long) {
                subtitleController.setDelay(delayMs)
            }

            override fun applySubtitleStyle(style: SubtitleStyle) {
                eventsChannel.trySend(PlayerEvents.SubtitleStyleChanged(style))
            }
        }

    private var subtitleOverlayJob: Job? = null

    /**
     * W27 侧载字幕：用户从文件选择器导入的字幕文件按播放条目保存在本机（文件存储，不写服务器）。
     *
     * [sideloads] 是「当前播放条目」的记录快照；换集 / 换片时用 [applySubtitlePipelineForMedia] 重载。
     */
    private val sideloadStore by lazy {
        SideloadedSubtitleStore(File(application.filesDir, "player_subtitles"))
    }

    private var sideloads: List<SideloadedSubtitle> = emptyList()

    private val _subtitlePanelState = MutableStateFlow(SubtitlePanelState())
    val subtitlePanelState = _subtitlePanelState.asStateFlow()
    private var lastSubtitleRoutingTrace: String? = null
    private var nativeSubtitleUnavailableReason: SubtitlePrimaryUnavailableReason? = null

    private val _audioPanelState = MutableStateFlow(AudioPanelState())
    val audioPanelState = _audioPanelState.asStateFlow()

    /** 用户在当前媒体里手动选过轨后，不再自动干预 */
    private var manualTrackSelectionMediaId: String? = null

    /** 后台补全播放队列的任务：重新起播时取消重来，避免两个任务同时插队 */
    private var queueFillJob: Job? = null

    /** W76-B11b：整剧队列的后台枚举（先枚举、再 [fillQueueInBackground] 补进播放器） */
    private var queueExpandJob: Job? = null

    /** 用户是否手动整理过队列（§1.7）：整理过之后不再让后台补片把删掉的条目补回来 */
    private var queueManuallyEdited = false

    var playWhenReady = true

    // Activity 暂停回调只适用于当前播放器，收到后保留用户离开前的播放意图。
    private var activityBackgroundPausePlayer: Player? = null

    /**
     * W68：当前是否有音乐会话正在使用共享播放器实例。
     *
     * 视频播放页（含用户经锁屏 / 通知误入的情况）用它避免打断音乐后台播放：退出时不停服务、不释放实例。
     */
    val isMusicSessionActive: Boolean
        get() = playerHolder.musicSessionActive || playerHolder.isCurrentItemMusic

    /**
     * 起播显式状态机（W2-T3a）：起播窗口 = 相位落在 `RESOLVING` / `PREPARING`，取代旧的 `startupInProgress` 布尔。
     *
     * bug ②（打开视频不自动播）：这个窗口里播放器的 `playWhenReady` 还是默认值 false， 此时若发生 pause / resume（通知权限弹窗、
     * 加载中切后台、切内核重启…），BasePlayerActivity 会把 false 回存再写回， 把随后 `initializePlayer` 里的 `play()`
     * 覆盖成暂停，用户必须手点一次。起播窗口内两边都不动播放状态，保证「打开即播」。
     */
    private val startupStateMachine = StartupStateMachine()

    private var currentMediaItemIndex = savedStateHandle["mediaItemIndex"] ?: 0
    private var playbackPosition: Long = savedStateHandle["position"] ?: 0
    private var currentMediaItemSegments: List<FindroidSegment> = emptyList()

    // Latest known item snapshot used to close outgoing progress.
    private var lastProgressItemId: UUID? = null
    private var lastProgressMediaItem: MediaItem? = null
    private val lastProgressMediaSourceId: String?
        get() =
            lastProgressMediaItem?.mediaMetadata?.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)

    private var lastProgressPositionMs: Long = 0L
    private var lastProgressDurationMs: Long = 0L
    private var lastStopReportedItemId: UUID? = null
    private var lastStopReportedAtMs: Long = 0L

    /** W20（§1.11 Trickplay）：按需加载的预览图（只拉当前拖动位置所在的精灵图） */
    private var trickplayLoader: TrickplayPreviewLoader? = null

    // Segments preferences
    var segmentsSkipButton: Boolean = false
    private var segmentsSkipButtonTypes: Set<String> = emptySet()
    var segmentsSkipButtonDuration: Long = 0L
    var segmentsAutoSkip: Boolean = false
    private var segmentsAutoSkipTypes: Set<String> = emptySet()
    private var segmentsAutoSkipMode: String = "always"

    var playbackSpeed: Float = 1f

    var isInPictureInPictureMode: Boolean = false

    /** 当前播放核心：`exoplayer` 或 `mpv`。换内核要重建 player，由 Activity 重启播放页生效 */
    val playerBackend: String
        get() = playerHolder.backend

    /** 面板展示的“实际生效”回退档位；会话级自动软解不写偏好，但仍要如实显示。 */
    val effectiveDecodeFallbackStage: Int
        get() =
            if (playerHolder.usingAutomaticSoftwareDecode && playerBackend == PLAYER_BACKEND_MPV) {
                PlayerDecodeFallback.STAGE_LOCAL_SOFTWARE
            } else {
                PlayerDecodeFallback.normalize(
                    appPreferences.getValue(appPreferences.playerDecodeFallbackStage)
                )
            }

    init {
        playerHolder.installExoSubtitleHooks(exoSubtitleHooks)
        playbackSessionJob = viewModelScope.launch {
            while (isActive) {
                refreshPlaybackSession()
                delay(PLAYBACK_SESSION_SAMPLE_INTERVAL_MS)
            }
        }
        viewModelScope.launch {
            seekSink.stateFlow.collect { state ->
                _uiState.update { it.copy(seekState = state) }
                refreshPlaybackSession()
            }
        }
        migrateEndBehaviorPreferences()
        segmentsSkipButton = appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButton)
        segmentsSkipButtonTypes =
            appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButtonType)
        segmentsSkipButtonDuration =
            appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButtonDuration)
        segmentsAutoSkip = appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkip)
        segmentsAutoSkipTypes =
            appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkipType)
        segmentsAutoSkipMode =
            appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkipMode)

        publishAudioPanelState()

        // Reporting continues while background playback continues.
        viewModelScope.launch {
            while (isActive) {
                delay(PROGRESS_REPORT_INTERVAL_MS)
                val player = playerHolder.existingPlayer ?: continue
                if (!player.isPlaying) continue
                if (player.currentMediaItem == null) continue
                updatePlaybackProgress()
            }
        }

        // 自研字幕状态变化 → 刷新面板状态，并把「原生文字渲染」的开关同步给播放内核
        subtitleOverlayJob = viewModelScope.launch {
            subtitleController.overlayState.collect { state ->
                subtitlePublicationCoordinator.publish(state)
            }
        }
    }

    private fun refreshPlaybackSession(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        if (!playerAccess.isOpen() || preparingProgressRetry) return
        val active = playerHolder.existingPlayer
        val mediaItem = active?.currentMediaItem
        val currentSourceId =
            mediaItem?.mediaMetadata?.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
        val seekState = _uiState.value.seekState
        val explicitSeek = seekState.explicitSeekFields()
        val enginePositionMs = confirmedPosition(active)
        val sessionKey = currentPlaybackSessionKey(active, mediaItem)
        if (
            active?.isPlaying == true &&
                active.playbackState == Player.STATE_READY &&
                enginePositionMs != null
        ) {
            automaticSourceReopenKey(active, mediaItem)?.let { sourceKey ->
                automaticSourceReopenBudget.noteHealthyProgress(sourceKey, enginePositionMs)
            }
        }
        val sourceResolutionFailed =
            errorPolicy.current?.codeName == PLAYER_ERROR_SOURCE_RESOLUTION_FAILED
        val playWhenReadyIntent =
            if (startupStateMachine.startupInProgress || sourceResolutionFailed) {
                playWhenReady
            } else {
                active?.playWhenReady ?: playWhenReady
            }
        val input =
            PlaybackSessionInput(
                key = sessionKey,
                playWhenReady = playWhenReadyIntent,
                isPlaying = active?.isPlaying == true,
                isBuffering =
                    startupStateMachine.startupInProgress ||
                        active == null ||
                        active.mediaItemCount == 0 ||
                        active.playbackState == Player.STATE_BUFFERING,
                isReady = active?.playbackState == Player.STATE_READY,
                enginePositionMs = enginePositionMs,
                bufferedPositionMs = confirmedBufferedPosition(active, enginePositionMs),
                hasPlayerError = errorPolicy.current != null,
                hasSeekFailure = seekState is SeekState.Failed,
                explicitSeekTargetMs = explicitSeek?.first,
                explicitSeekRequestGeneration = explicitSeek?.second,
                explicitSeekSourceEpoch = explicitSeek?.third,
                persistedResumeMs = persistedResumePositionMs(mediaItem?.mediaId, currentSourceId),
                seekOwnsBuffering = seekSink.seekOwnsBuffering,
                pendingEngineSeekMs = (active as? MPVPlayer)?.pendingRecoverySeekMs(),
                nativeReadPhase = (active as? MPVPlayer)?.nativeReadPhase(),
            )
        val plan =
            watchdog.evaluate(
                WatchdogInput(
                    nowElapsedMs = nowElapsedMs,
                    sessionState = sessionOwner.playbackSessionState,
                    session = input,
                    fallback = progressFallbackSnapshot(mediaItem, sessionKey),
                    recoveryOwnership = progressRecoveryOwnership.snapshot(),
                )
            )
        sessionOwner.updatePlaybackSessionState(plan.newSessionState)
        progressRecoveryOwnership.retainTerminal(plan.retainTerminal, sessionKey)
        if (plan.cancelRecovery) releaseProgressRecoveryJob()
        plan.startRecovery?.let { (request, terminal) -> launchProgressRecovery(request, terminal) }
        _uiState.update {
            it.copy(
                playbackSession =
                    plan.sessionUiBase.copy(
                        progressRecovery = watchdog.progressRecoveryStatus()?.toUi()
                    )
            )
        }
        seriesPlaybackTrace?.observePosition(
            positionMs = plan.newSessionState.lastEnginePositionMs,
            terminalKind = plan.newSessionState.terminal?.kind,
            hasPlayerError = errorPolicy.current != null,
        )
    }

    private fun launchProgressRecovery(
        firstRequest: PlayerProgressRecoveryRequest,
        terminal: PlaybackRecovery,
    ) {
        progressRecoveryOwnership.start(firstRequest, terminal)
    }

    private fun executeProgressRecoveryRetry(
        request: PlayerProgressRecoveryRequest,
        terminal: PlaybackRecovery,
    ): Boolean {
        val active = playerAccess.existingPlayer() ?: return false
        val sourceKey = automaticSourceReopenKey(active, active.currentMediaItem)
        if (
            sourceKey != null &&
                !automaticSourceReopenBudget.claim(sourceKey, request.targetPositionMs)
        ) {
            return false
        }
        retryPlaybackAt(
            position = request.targetPositionMs,
            positionSource = terminal.positionSource,
            progressRequest = request,
        )
        return true
    }

    /** 只释放恢复协程；恢复状态已由 [watchdog] 按计划清掉。 */
    private fun releaseProgressRecoveryJob() {
        progressRecoveryOwnership.releaseJob()
    }

    /** 全量取消：协程与恢复状态一起清（显式退出 / 新起播）。 */
    private fun cancelProgressRecoveryOwnership() {
        progressRecoveryOwnership.cancel()
        reopenedProgressSource = null
    }

    /** 原内核有限重试耗尽时，同一会话在原页提供重试和退出。 */
    private fun publishExhaustedPlaybackFailure(sessionKey: String?) {
        if (sessionOwner.playbackSessionState.key != sessionKey) return
        if (errorPolicy.onPlaybackProgressExhausted() == null) return
        publishPlayerError()
        refreshPlaybackSession()
    }

    private fun progressRecoveryRequestIsCurrent(
        request: PlayerProgressRecoveryRequest,
        expectedSeekBinding: ProgressRecoverySeekBinding?,
    ): Boolean {
        if (!playerAccess.isOpen() || !watchdog.isRecoveryCurrent(request)) {
            return false
        }
        val active = playerHolder.existingPlayer ?: return false
        val mediaItem = active.currentMediaItem ?: return false
        val sessionKey = currentPlaybackSessionKey(active, mediaItem)
        if (sessionKey != request.sessionKey) return false
        val itemId =
            mediaItem.mediaId.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
                ?: return false
        val mediaSourceId =
            mediaItem.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID) ?: return false
        return progressRecoveryRequestIdentityIsCurrent(
            request = request,
            expectedSeekBinding = expectedSeekBinding,
            currentSessionKey = sessionKey,
            currentMediaIdentity = PlaybackMediaIdentity(itemId, mediaSourceId),
            currentSeekState = seekSink.state,
        )
    }

    private fun PlayerProgressRecoveryStatus.toUi() =
        PlaybackProgressRecoveryUi(
            kind = requireNotNull(terminalKind),
            attempt = attempt,
            maxAttempts = maxAttempts,
            exhausted = phase == PlayerProgressRecoveryPhase.EXHAUSTED,
        )

    /** 采集媒体来源原始字段：兜底的身份与源类型判定在看门狗内部完成（session 包不碰 media3）。 */
    private fun progressFallbackSnapshot(
        mediaItem: MediaItem?,
        sessionKey: String?,
    ): ProgressFallbackSnapshot {
        val extras = mediaItem?.mediaMetadata?.extras
        val itemId =
            mediaItem?.mediaId?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
        val mediaSourceId = extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
        val sourceItem =
            mediaItem?.mediaId?.let { mediaId ->
                items.firstOrNull { it.itemId.toString() == mediaId }
            }
        val sourceUri =
            extras?.getString(PLAYER_EXTRA_SEEK_SOURCE_URI)?.takeIf(String::isNotBlank)
                ?: mediaItem?.localConfiguration?.uri?.toString()
                ?: sourceItem?.mediaSourceUri
        return ProgressFallbackSnapshot(
            sessionKey = sessionKey,
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            sourceUri = sourceUri,
            container = sourceItem?.mediaInfo?.container,
            mimeType = mediaItem?.localConfiguration?.mimeType,
            backend = playerBackend,
            autoFallbackEnabled = appPreferences.getValue(appPreferences.playerAutoFallback),
        )
    }

    private fun currentPlaybackSessionKey(player: Player?, mediaItem: MediaItem?): String? {
        val identity = mediaItem?.let(::seekMediaIdentityFromItem) ?: return null
        val engineSessionKey =
            playbackSessionKeyFor(
                identity,
                sessionOwner.playbackSnapshots.generation,
                (player as? MPVPlayer)?.currentSourceEpoch(),
            )
        return reopenedProgressSource
            ?.takeIf { it.player === player && it.engineSessionKey == engineSessionKey }
            ?.recoverySessionKey ?: engineSessionKey
    }

    private fun automaticSourceReopenKey(player: Player, mediaItem: MediaItem?): String? {
        if (player !is MPVPlayer || !player.usesNativeReadDeadline()) return null
        val identity = mediaItem?.let(::seekMediaIdentityFromItem) ?: return null
        val session = playbackSessionKeyFor(identity, sessionOwner.playbackSnapshots.generation)
        // Recovery reopens change mpv's epoch. Only a new user seek gets another budget.
        return "$session|${seekSink.userSeekGeneration}"
    }

    private fun persistedResumePositionMs(
        itemId: String?,
        mediaSourceId: String?,
    ): Long? {
        val currentItemId =
            itemId?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() } ?: return null
        if (
            currentItemId != lastProgressItemId ||
                mediaSourceId != lastProgressMediaSourceId ||
                lastProgressPositionMs <= 0L
        ) {
            return null
        }
        return lastProgressPositionMs
    }

    private fun publishPlaybackSnapshots() {
        val snapshots = sessionOwner.playbackSnapshots
        _uiState.update {
            it.copy(
                currentMediaInfo = snapshots.sourceMediaInfo,
                currentStreamMediaInfo = snapshots.currentStreamMediaInfo,
                playbackMediaIdentity = snapshots.identity,
                playbackRequestGeneration = snapshots.generation,
            )
        }
        refreshPlaybackSession()
    }

    private fun refreshCurrentStreamSnapshot(token: PlaybackRequestToken) {
        if (!playerAccess.isOpen()) return
        val activePlayer = playerAccess.existingPlayer() ?: return
        if (activePlayer !is MPVPlayer) {
            // ExoPlayer.currentTracks 是主线程状态；放到 IO 读取会拿到空 / 旧选中态。
            sessionOwner.applyCurrentStreamSnapshot(
                token,
                runCatching { readKernelMediaInfo(activePlayer) }.getOrNull(),
            )
            return
        }
        viewModelScope.launch {
            val info =
                withContext(Dispatchers.IO) {
                    runCatching { readKernelMediaInfo(activePlayer) }.getOrNull()
                }
            if (!playerAccess.isOpen()) return@launch
            sessionOwner.applyCurrentStreamSnapshot(token, info)
        }
    }

    fun initializePlayer(
        itemId: UUID,
        itemKind: String,
        startFromBeginning: Boolean,
        startPositionMs: Long = 0L,
        playbackSessionId: String,
        queueEntries: List<PlaybackQueueEntry> = emptyList(),
        preferredMediaSourceId: String? = null,
        sourceIntentId: String = UUID.randomUUID().toString(),
    ) {
        if (explicitExitController.isExited) return
        activityBackgroundPausePlayer = null
        cancelDeferredExoNetworkRetry()
        lastExoDirectReopen = null
        lastExoNetworkError = null
        lastNetworkErrorMediaId = null
        automaticSourceReopenBudget.reset()
        automaticDecodeFallbackGate.resetForNewPlayback()
        activeAutomaticRecovery = null
        activeAutomaticSourceBackend = null
        playerHolder.clearSessionOnlyBackend()
        val sourceIntent =
            SourceResolutionIntent(
                itemId = itemId,
                itemKind = itemKind,
                startFromBeginning = startFromBeginning,
                startPositionMs = startPositionMs,
                playbackSessionId = playbackSessionId,
                queueEntries = queueEntries.toList(),
                preferredMediaSourceId = preferredMediaSourceId,
                sourceIntentId = sourceIntentId,
            )
        val sourceAttempt = PlaybackSourceAttemptContext.new(sourceIntent.sourceIntentId)
        sessionOwner.startSourceAttempt(sourceIntent)
        errorPolicy.onNewPlaybackAttempt()
        publishPlayerError()
        seriesPlaybackTrace = null
        playbackStartupJob?.cancel()
        queueExpandJob?.cancel()
        queueFillJob?.cancel()
        cancelProgressRecoveryOwnership()
        // Release any music session before touching the shared player instance.
        playbackCoordinator.onVideoStartRequested()
        // Decode fallback and speed are scoped to the playback session.
        val newSession = prepareDecodeFallback(playbackSessionId)
        val initialPlayer =
            try {
                player
            } catch (error: Throwable) {
                if (error !is Exception && error !is LinkageError) throw error
                Timber.w(error, "无法创建播放内核")
                sessionOwner.failLastSourceIntent()
                reportBackendSwitchFailure()
                return
            }
        if (newSession) {
            playbackSpeed = speedForPlaybackSession(playbackSpeed, isNewSession = true)
            initialPlayer.setPlaybackSpeed(playbackSpeed)
        }
        Timber.d(
            "initializePlayer: itemId=%s kind=%s session=%s fallbackStage=%d",
            itemId,
            itemKind,
            playbackSessionId,
            PlayerDecodeFallback.normalize(
                appPreferences.getValue(appPreferences.playerDecodeFallbackStage)
            ),
        )
        // 打开条目就先声明「要播」的意图：起播窗口内不被 pause/resume 回存覆盖（bug ②）
        val startupGeneration = startupStateMachine.begin(sourceIntent.sourceIntentId)
        playWhenReady = true
        // 新播放页 / 新码率 / 新内核请求：旧 source 与 current 立即失效。
        val initializationGeneration = sessionOwner.resetPlaybackSnapshots()
        val exitGeneration = explicitExitController.generation
        initialPlayer.addListener(this)
        applySavedSubtitlePreferences()
        syncMpvSubtitleMode()
        publishSubtitlePanelState()

        if (startPositionMs > 0L) {
            playbackPosition = startPositionMs
        }

        playbackStartupJob = viewModelScope.launch {
            PlaybackDiag.log(
                "startup begin item=$itemId kind=$itemKind gen=$initializationGeneration"
            )
            val startItem =
                try {
                    runPlaybackStartupRequest {
                        withTimeout(SOURCE_RESOLUTION_OUTER_TIMEOUT_MS) {
                            if (queueEntries.isNotEmpty()) {
                                playlistManager.getInitialItemForQueue(
                                    entries = queueEntries,
                                    preferredItemId = itemId,
                                    preferredMediaSourceId = preferredMediaSourceId,
                                    startFromBeginning = startFromBeginning,
                                    startPositionMs = startPositionMs.takeIf { it > 0L },
                                    sourceAttempt = sourceAttempt,
                                )
                            } else {
                                playlistManager.getInitialItem(
                                    itemId = itemId,
                                    itemKind = BaseItemKind.fromName(itemKind),
                                    mediaSourceIndex = null,
                                    preferredMediaSourceId = preferredMediaSourceId,
                                    startFromBeginning = startFromBeginning,
                                    startPositionMs = startPositionMs.takeIf { it > 0L },
                                    sourceAttempt = sourceAttempt,
                                )
                            }
                        }
                    }
                } catch (e: TimeoutCancellationException) {
                    PlaybackDiag.log(
                        "startup resolution TIMEOUT active=$isActive exitCurrent=${explicitExitController.isCurrent(exitGeneration)}"
                    )
                    if (!isActive || !explicitExitController.isCurrent(exitGeneration)) {
                        return@launch
                    }
                    startupStateMachine.markFailed(startupGeneration)
                    Timber.w("Playback source resolution timed out")
                    null
                } catch (e: CancellationException) {
                    PlaybackDiag.log("startup resolution CANCELLED")
                    // W76-B11b：起播窗口内退出播放页 = 正常取消，不是解析失败。
                    // 旧实现让 CancellationException 落进下面的通用 catch → 给用户弹一句英文 `Job was cancelled`。
                    throw e
                } catch (e: Exception) {
                    PlaybackDiag.log(
                        "startup resolution ERROR ${e.javaClass.simpleName} active=$isActive"
                    )
                    // W76-B11b：协程已被取消时，网络层可能抛出「取消的副产品」而不是 CancellationException
                    // （连接被中断的 IOException 等）。离开播放页时同样不该把它当成解析失败弹提示。
                    if (!isActive || !explicitExitController.isCurrent(exitGeneration)) {
                        return@launch
                    }
                    startupStateMachine.markFailed(startupGeneration)
                    Timber.e(
                        "Playback source resolution failed: %s",
                        e.javaClass.simpleName,
                    )
                    null
                }

            if (startItem == null) {
                PlaybackDiag.log("startup no start item, publish error")
                Timber.e("No start item, stopping player initialization")
                if (explicitExitController.isCurrent(exitGeneration)) {
                    startupStateMachine.markFailed(startupGeneration)
                    sessionOwner.failSourceIntent(sourceIntent)
                    errorPolicy.onStartupResolutionFailed()
                    publishPlayerError()
                    refreshPlaybackSession()
                }
                return@launch
            }
            sessionOwner.clearFailedSourceIntent()
            if (!isCurrentPlaybackStartup(exitGeneration, initializationGeneration)) {
                PlaybackDiag.log(
                    "startup guard#1 REJECT exited=${explicitExitController.isExited} exitGen=${explicitExitController.generation} vs $exitGeneration snapshotGen=${sessionOwner.playbackSnapshots.generation} vs $initializationGeneration"
                )
                Timber.d("Discard stale player initialization after generation advanced")
                return@launch
            }

            if (queueEntries.isEmpty() && BaseItemKind.fromName(itemKind) == BaseItemKind.SERIES) {
                playlistManager.lastSeriesResolutionTraceContext?.let { context ->
                    seriesPlaybackTrace =
                        SeriesPlaybackTraceTracker(
                            traceId = context.traceId,
                            backend = seriesBackendKind(playerBackend),
                            emit = SeriesResolutionTraceLog::emit,
                        )
                }
            }

            val identity =
                PlaybackMediaIdentity(
                    itemId = startItem.itemId,
                    mediaSourceId = startItem.mediaSourceId,
                )
            if (!isCurrentPlaybackStartup(exitGeneration, initializationGeneration)) {
                return@launch
            }
            val sourceToken = sessionOwner.beginMediaSnapshot(identity)
            sessionOwner.applySourceSnapshot(sourceToken, startItem.mediaInfo)

            items = listOfNotNull(startItem).toMutableList()
            currentMediaItemIndex = items.indexOf(startItem)

            val mediaItems = mutableListOf<MediaItem>()
            try {
                for (item in items) {
                    mediaItems.add(item.toMediaItem(application))
                }
            } catch (e: Exception) {
                Timber.e(e)
            }

            val startPosition =
                if (playbackPosition == 0L) {
                    items.getOrNull(currentMediaItemIndex)?.playbackPosition ?: C.TIME_UNSET
                } else {
                    playbackPosition
                }

            if (
                !isActivePlaybackGeneration(exitGeneration) ||
                    sessionOwner.playbackSnapshots.identity != identity ||
                    sessionOwner.playbackSnapshots.generation != sourceToken.generation
            ) {
                // beginMediaSnapshot 自身会推进 generation，不能与起播前代次比较；
                // 只拒绝「起播后又被别的请求换源 / 退出」的过期场景。
                PlaybackDiag.log(
                    "startup guard#3 REJECT exited=${explicitExitController.isExited} " +
                        "snapshotIdentity=${sessionOwner.playbackSnapshots.identity} vs $identity " +
                        "snapshotGen=${sessionOwner.playbackSnapshots.generation} vs ${sourceToken.generation}"
                )
                return@launch
            }
            PlaybackDiag.log(
                "startup setMediaItems+prepare item=${startItem.itemId} startPosition=$startPosition"
            )
            startupStateMachine.markPreparing()
            seekSink.observeSource(mediaItems.firstOrNull())
            player.setMediaItems(mediaItems, 0, startPosition)
            // W74 U2-B（D-F8）：进播放页 / 重建播放器实例时套用保存的循环 / 随机模式。
            // 必须在 setMediaItems 之后：媒体项集齐才会生成 shuffle 顺序，随机档才能真正排到队列上。
            applySavedPlaybackMode()
            player.prepare()
            player.playWhenReady = playWhenReady
            // 相位保持 PREPARING，直到出画面（fileLoaded 置位）才转 READY：起播窗口到那时才结束
            // 起播之后再补全整剧队列（用户反馈：队列面板只显示当前一集）
            fillQueueInBackgroundAfterSeriesExpansion()
        }
    }

    private fun isCurrentPlaybackStartup(
        exitGeneration: Long,
        initializationGeneration: Long,
    ): Boolean =
        isActivePlaybackGeneration(exitGeneration) &&
            sessionOwner.playbackSnapshots.generation == initializationGeneration

    private fun isActivePlaybackGeneration(exitGeneration: Long): Boolean =
        !explicitExitController.isExited && explicitExitController.isCurrent(exitGeneration)

    // Expand series metadata after playback starts, then refill from the new queue size.
    private fun fillQueueInBackgroundAfterSeriesExpansion() {
        if (explicitExitController.isExited) return
        val pending = playlistManager.pendingSeriesQueueExpansion
        if (pending == null) {
            // 电影 / 显式队列播放：队列在起播前就是全的
            fillQueueInBackground()
            return
        }

        queueExpandJob?.cancel()
        val exitGeneration = explicitExitController.generation
        queueExpandJob =
            viewModelScope.launch(Dispatchers.IO) {
                val expanded =
                    try {
                        playlistManager.expandPendingSeriesQueue()
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        // 整剧补不出来不影响已经起播的这一集：保持单条队列，只留痕
                        Timber.w(e, "整剧队列补全失败，保持单条队列（series=%s）", pending.seriesId)
                        false
                    }
                if (expanded && isActive && isActivePlaybackGeneration(exitGeneration)) {
                    fillQueueInBackground()
                }
            }
    }

    fun requestLocalPlayback(play: Boolean) {
        val active = playerAccess.existingPlayer() ?: return
        activityBackgroundPausePlayer = null
        playWhenReady = play
        active.playWhenReady = play
        interruptDeferredExoNetworkRetryOnIntentChange(active, play)
        refreshPlaybackSession()
    }

    // Restore background playback state without overwriting the startup intent window.
    fun restorePlayWhenReady() {
        if (startupStateMachine.startupInProgress) return
        activityBackgroundPausePlayer = null
        if (
            appPreferences.getValue(appPreferences.playerBackgroundAudio) ||
                playerHolder.musicSessionActive
        ) {
            playWhenReady = player.playWhenReady
            return
        }
        player.playWhenReady = playWhenReady
    }

    /** 播放页离开前台时回存播放状态；起播窗口内的值不可信（还是播放器默认值），不回存（bug ②） */
    fun rememberPlayWhenReady(willPauseForBackground: Boolean) {
        if (startupStateMachine.startupInProgress) return
        val activePlayer = player
        playWhenReady = activePlayer.playWhenReady
        activityBackgroundPausePlayer = activePlayer.takeIf {
            willPauseForBackground && playWhenReady
        }
    }

    // Fill the queue off the main thread with bounded insertion batches.
    private fun fillQueueInBackground() {
        if (explicitExitController.isExited) return
        queueFillJob?.cancel()
        val exitGeneration = explicitExitController.generation
        queueFillJob =
            viewModelScope.launch(Dispatchers.IO) {
                val (currentIndex, queueSize) =
                    withContext(Dispatchers.Main) {
                        playlistManager.queueIndex to playlistManager.queueSize
                    }
                if (queueSize <= 1 || currentIndex < 0) return@launch

                var added = 0
                var stoppedAtLimit = false

                for (index in (currentIndex + 1) until queueSize) {
                    if (!isActivePlaybackGeneration(exitGeneration)) return@launch
                    // 用户手动整理过队列（排序 / 删除 / 清空）：不再把条目补回来
                    if (queueManuallyEdited) return@launch
                    if (added >= MAX_QUEUE_FILL_ITEMS) {
                        stoppedAtLimit = true
                        break
                    }
                    val item = playlistManager.buildPlayerItemAt(index) ?: continue
                    if (!isActive) return@launch
                    if (insertQueueItem(item, atFront = false, exitGeneration = exitGeneration))
                        added++
                    delay(QUEUE_FILL_STEP_DELAY_MS)
                }
                if (!stoppedAtLimit) {
                    for (index in (currentIndex - 1) downTo 0) {
                        if (!isActivePlaybackGeneration(exitGeneration)) return@launch
                        if (queueManuallyEdited) return@launch
                        if (added >= MAX_QUEUE_FILL_ITEMS) {
                            stoppedAtLimit = true
                            break
                        }
                        val item = playlistManager.buildPlayerItemAt(index) ?: continue
                        if (!isActive) return@launch
                        if (insertQueueItem(item, atFront = true, exitGeneration = exitGeneration))
                            added++
                        delay(QUEUE_FILL_STEP_DELAY_MS)
                    }
                }

                if (!isActivePlaybackGeneration(exitGeneration)) return@launch
                val total =
                    withContext(Dispatchers.Main) {
                        if (!isActivePlaybackGeneration(exitGeneration)) return@withContext null
                        playerAccess.existingPlayer()?.mediaItemCount
                    } ?: return@launch
                if (stoppedAtLimit) {
                    Timber.w("播放队列补全达上限：本次新增 %d 项（播放器共 %d 项）", added, total)
                } else {
                    Timber.d("播放队列补全完成：本次新增 %d 项（播放器共 %d 项）", added, total)
                }
                // W76-Q6：请求瘦身取证——本次播放页实际打了几次 PlaybackInfo、省掉几次（整剧逐集 = queueSize 次）
                val stats = playlistManager.playbackRequestStats()
                Timber.d(
                    "PlaybackInfo 统计：实际请求 %d 次、复用缓存 %d 次（队列 %d 项）",
                    stats.requests,
                    stats.hits,
                    queueSize,
                )
            }
    }

    // Deduplicate against the live player timeline before inserting on the main thread.
    private suspend fun insertQueueItem(
        item: PlayerItem,
        atFront: Boolean,
        exitGeneration: Long,
    ): Boolean =
        withContext(Dispatchers.Main) {
            if (!isActivePlaybackGeneration(exitGeneration)) return@withContext false
            val activePlayer = playerAccess.existingPlayer() ?: return@withContext false
            val mediaId = item.itemId.toString()
            if (hasMediaItem(activePlayer, mediaId)) return@withContext false
            // 显式给下标：不依赖 BasePlayer 对"无下标 addMediaItem"的封装（mpv 内核上它传过越界值）
            val index = if (atFront) 0 else activePlayer.mediaItemCount
            activePlayer.addMediaItem(index, item.toMediaItem(application))
            rememberQueueItem(item)
            true
        }

    /** 播放器当前时间线里是否已有这个 mediaId。只在主线程调用。 */
    private fun hasMediaItem(activePlayer: Player, mediaId: String): Boolean =
        (0 until activePlayer.mediaItemCount).any {
            activePlayer.getMediaItemAt(it).mediaId == mediaId
        }

    private fun rememberQueueItem(item: PlayerItem) {
        if (items.none { it.itemId == item.itemId }) {
            items.add(item)
        }
    }

    // Attach without replacing media items or releasing an active music session.
    fun attachToExistingSession() {
        activityBackgroundPausePlayer = null
        player.addListener(this)
        seekSink.observeSource(player.currentMediaItem)
        applySavedSubtitlePreferences()
        // W27：接管会话（通知 / 锁屏回前台）时补上侧载字幕；自研管线还没建立才重建，避免覆盖本次会话的手动选轨
        player.currentMediaItem?.mediaId?.let { mediaId ->
            sideloads = runCatching { sideloadStore.list(mediaId) }.getOrDefault(emptyList())
            ensureMpvSideloadsInjected()
            if (
                playerBackend != PLAYER_BACKEND_MPV &&
                    subtitleController.overlayState.value.sources.isEmpty()
            ) {
                applySubtitlePipelineForMedia(
                    mediaId,
                    pipelineSourcesFor(mediaId, currentPlaybackItem()),
                )
            }
        }
        refreshUiStateFromPlayer()
        publishSubtitlePanelState()
    }

    /** 用播放器当前条目刷新 uiState（标题 / 条目 id），不改动任何播放状态 */
    private fun refreshUiStateFromPlayer() {
        val activePlayer = playerAccess.existingPlayer() ?: return
        val mediaItem = activePlayer.currentMediaItem ?: return
        val itemId = runCatching { UUID.fromString(mediaItem.mediaId) }.getOrNull()
        val extras = mediaItem.mediaMetadata.extras
        val mediaSourceId = extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
        val identity = playbackMediaIdentity(itemId, mediaSourceId)
        if (identity == null) {
            sessionOwner.resetPlaybackSnapshots()
        } else {
            val token = sessionOwner.ensureMediaSnapshot(identity)
            @Suppress("DEPRECATION")
            val sourceInfo = extras?.getParcelable(PLAYER_EXTRA_MEDIA_INFO) as? PlayerMediaInfo
            sessionOwner.applySourceSnapshot(token, sourceInfo)
        }
        val season = extras?.getInt(PLAYER_EXTRA_SEASON_NUMBER, -1) ?: -1
        val episode = extras?.getInt(PLAYER_EXTRA_EPISODE_NUMBER, -1) ?: -1
        val name = mediaItem.mediaMetadata.title?.toString().orEmpty()
        val title = if (season >= 0 && episode >= 0) "S$season:E$episode - $name" else name
        _uiState.update {
            it.copy(
                currentItemTitle = title,
                currentItemId = itemId,
            )
        }
    }

    /**
     * 用户明确从视频页返回时唯一允许的收尾入口。后台开关只影响 HOME / 锁屏， 不能覆盖明确的视频退出。
     *
     * @return Activity 是否应停止视频拥有的前台播放服务。音乐会话永远由音乐链路保留。
     */
    fun onExplicitVideoExit(): Boolean {
        if (explicitExitController.begin() == null) return false
        activityBackgroundPausePlayer = null
        cancelPlaybackWork(cancelSessionSampler = true)
        val action =
            playerExitAction(
                musicSessionActive = isMusicSessionActive,
                explicitVideoExit = true,
                backgroundAudioEnabled =
                    appPreferences.getValue(appPreferences.playerBackgroundAudio),
            )
        val completed =
            playbackResourcesGate.run(
                detachVideoOutput = {},
                finalizePlayback = { finalizePlaybackSession(action) },
            )
        return completed &&
            shouldStopPlaybackServiceOnExit(
                musicSessionActive = isMusicSessionActive,
                explicitVideoExit = true,
                backgroundAudioEnabled =
                    appPreferences.getValue(appPreferences.playerBackgroundAudio),
            )
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun releasePlayer() {
        if (playbackResourcesGate.isCompleted) return
        cancelPlaybackWork(cancelSessionSampler = false)
        val action =
            playerExitAction(
                musicSessionActive = isMusicSessionActive,
                explicitVideoExit = explicitExitController.isExited,
                backgroundAudioEnabled =
                    appPreferences.getValue(appPreferences.playerBackgroundAudio),
            )
        playbackResourcesGate.run(
            detachVideoOutput = {},
            finalizePlayback = { finalizePlaybackSession(action) },
        )
    }

    @OptIn(DelicateCoroutinesApi::class)
    private fun finalizePlaybackSession(action: PlayerExitAction) {
        val activePlayer = playerHolder.existingPlayer
        val mediaItem = activePlayer?.currentMediaItem
        val mediaId = mediaItem?.mediaId
        val itemId = mediaId?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
        val sourceId = mediaItem?.mediaMetadata?.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
        val sameSnapshot =
            itemId != null &&
                itemId == lastProgressItemId &&
                (mediaItem == lastProgressMediaItem ||
                    (!sourceId.isNullOrBlank() && sourceId == lastProgressMediaSourceId))
        val session = sessionOwner.playbackSessionState
        val position =
            confirmedPosition(activePlayer)
                ?: session.lastEnginePositionMs?.takeIf {
                    session.key == currentPlaybackSessionKey(activePlayer, mediaItem)
                }
                ?: lastProgressPositionMs.takeIf { sameSnapshot }
        val duration =
            activePlayer?.duration?.takeUnless { it == C.TIME_UNSET }
                ?: lastProgressDurationMs.takeIf { sameSnapshot }
                ?: C.TIME_UNSET
        // Only the page-owned session reports a stop; attached music remains music-owned.
        if (
            action != PlayerExitAction.PRESERVE_MUSIC &&
                action != PlayerExitAction.PRESERVE_BACKGROUND_VIDEO &&
                shouldReportStopOnPlayerExit(playerHolder.isCurrentItemMusic) &&
                itemId != null &&
                position != null &&
                duration != C.TIME_UNSET
        ) {
            markStopReported(itemId)
            GlobalScope.launch(Dispatchers.IO) {
                try {
                    Timber.d("Sending playback stop")
                    repository.postPlaybackStop(
                        itemId,
                        position.times(10000),
                        playedPercentage(position, duration),
                    )
                } catch (e: Exception) {
                    Timber.e(e)
                }
            }
        }

        trickplayLoader = null
        _uiState.update {
            it.copy(trickplayIntervalMs = 0, trickplayVersion = it.trickplayVersion + 1)
        }
        playWhenReady = false
        playbackPosition = 0L
        currentMediaItemIndex = 0
        playbackStartupJob?.cancel()
        playbackStartupJob = null
        startupStateMachine.resetToIdle()
        playerHolder.existingPlayer?.removeListener(this)
        if (
            action != PlayerExitAction.STOP_AND_RELEASE &&
                action != PlayerExitAction.PAUSE_FOREGROUND_ONLY
        ) {
            // Background playback keeps the instance alive; persist only the position.
            position?.let { savedStateHandle["position"] = it }
        } else {
            activePlayer?.playWhenReady = false
            runCatching { activePlayer?.stop() }
            runCatching { activePlayer?.clearMediaItems() }
            playerHolder.release()
        }
    }

    private fun cancelPlaybackWork(cancelSessionSampler: Boolean) {
        cancelDeferredExoNetworkRetry()
        lastExoDirectReopen = null
        subtitleOverlayJob?.cancel()
        subtitleOverlayJob = null
        playbackStartupJob?.cancel()
        playbackStartupJob = null
        queueExpandJob?.cancel()
        queueExpandJob = null
        queueFillJob?.cancel()
        queueFillJob = null
        watchdog.cancelFallback()
        cancelProgressRecoveryOwnership()
        if (cancelSessionSampler) {
            playbackSessionJob?.cancel()
            playbackSessionJob = null
        }
    }

    fun updatePlaybackProgress() {
        if (!playerAccess.isOpen()) return
        val player = playerHolder.existingPlayer ?: return
        val mediaItem = player.currentMediaItem ?: return
        val itemId = runCatching { UUID.fromString(mediaItem.mediaId) }.getOrNull() ?: return
        refreshPlaybackSession()
        val position = sessionOwner.playbackSessionState.lastEnginePositionMs ?: return
        val duration = player.duration
        savedStateHandle["position"] = position
        recordProgressSnapshot(itemId, position, duration)
        viewModelScope.launch(Dispatchers.Main) {
            try {
                repository.postPlaybackProgress(itemId, position.times(10000), !player.isPlaying)
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
        // Persist UserData directly so abrupt exits retain the latest position.
        viewModelScope.launch {
            val extras = mediaItem.mediaMetadata.extras
            playbackPositionWriter.writePosition(
                itemId = itemId,
                positionTicks = position.times(10000),
                mediaSourceId = extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID),
                sourceUri = extras?.getString(PLAYER_EXTRA_SEEK_SOURCE_URI),
            )
        }
    }

    /** 记录「已知的当前条目位置」，供切集 / 退出时给上一条补停止上报（W20） */
    private fun recordProgressSnapshot(itemId: UUID, positionMs: Long, durationMs: Long) {
        lastProgressItemId = itemId
        lastProgressMediaItem = playerHolder.existingPlayer?.currentMediaItem
        lastProgressPositionMs = positionMs
        lastProgressDurationMs = durationMs
    }

    private fun markStopReported(itemId: UUID) {
        lastStopReportedItemId = itemId
        lastStopReportedAtMs = SystemClock.elapsedRealtime()
    }

    /** 已播百分比（0–100）；时长未知时按 0 处理，交给服务端自己的判定 */
    private fun playedPercentage(positionMs: Long, durationMs: Long): Int {
        if (durationMs <= 0L || durationMs == C.TIME_UNSET) return 0
        return ((positionMs.toDouble() / durationMs.toDouble()) * 100).toInt().coerceIn(0, 100)
    }

    // Close the outgoing item from its progress snapshot, with stop deduplication.
    private fun reportOutgoingItemStop() {
        val itemId = lastProgressItemId ?: return
        val currentId =
            playerHolder.existingPlayer?.currentMediaItem?.mediaId?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            }
        if (itemId == currentId) return
        val now = SystemClock.elapsedRealtime()
        if (itemId == lastStopReportedItemId && now - lastStopReportedAtMs < STOP_REPORT_DEDUPE_MS)
            return
        val position = lastProgressPositionMs
        val duration = lastProgressDurationMs
        lastProgressItemId = null
        markStopReported(itemId)
        Timber.d("换集：为上一集补停止上报 itemId=%s position=%d", itemId, position)
        viewModelScope.launch {
            try {
                repository.postPlaybackStop(
                    itemId,
                    position.times(10000),
                    playedPercentage(position, duration),
                )
            } catch (e: Exception) {
                Timber.w(e, "切集：上一集停止上报失败")
            }
        }
    }

    fun updateCurrentSegment(): Boolean {
        if (!playerAccess.isOpen()) return false
        // 页内改过「跳过片头片尾」设置就现读一次（§1.9：不重开播放页也生效）
        refreshSegmentPreferences()
        // 没有片段数据、或两个开关都关：收起按钮直接返回（每秒一次的轮询不该刷日志 / 干活）
        if (currentMediaItemSegments.isEmpty() || (!segmentsSkipButton && !segmentsAutoSkip)) {
            if (_uiState.value.currentSegment != null) {
                _uiState.update { it.copy(currentSegment = null) }
            }
            return true
        }
        viewModelScope.launch(Dispatchers.Main) {
            segmentCallbackCoordinator.runIfActive { activePlayer ->
                val milliSeconds = activePlayer.currentPosition

                // Get current segment, - 100 milliseconds to avoid showing button after segment
                // ends
                val currentSegment = currentMediaItemSegments.find { segment ->
                    milliSeconds in segment.startTicks..<(segment.endTicks - 100L)
                }

                if (currentSegment == null) {
                    // Remove button if not pressed and there is no current segment
                    if (_uiState.value.currentSegment != null) {
                        _uiState.update { it.copy(currentSegment = null) }
                    }
                    return@runIfActive
                }

                Timber.tag("SegmentInfo").d("currentSegment: %s", currentSegment)

                if (
                    segmentsAutoSkip &&
                        segmentsAutoSkipTypes.contains(currentSegment.type.toString()) &&
                        (segmentsAutoSkipMode == Constants.PlayerMediaSegmentsAutoSkip.ALWAYS ||
                            (segmentsAutoSkipMode == Constants.PlayerMediaSegmentsAutoSkip.PIP &&
                                isInPictureInPictureMode))
                ) {
                    // Auto Skip segment
                    skipSegment(currentSegment)
                } else if (segmentsSkipButtonTypes.contains(currentSegment.type.toString())) {
                    // Skip Button segment
                    _uiState.update {
                        it.copy(
                            currentSegment = currentSegment,
                            currentSkipButtonStringRes = getSkipButtonTextStringId(currentSegment),
                        )
                    }
                } else {
                    _uiState.update { it.copy(currentSegment = null) }
                }
            }
        }
        return true
    }

    // Re-evaluate automatic tracks on every callback unless the user selected manually.
    override fun onTracksChanged(tracks: Tracks) {
        if (!playerAccess.isOpen()) return
        val activePlayer = playerAccess.existingPlayer() ?: return
        val retainPositionFor =
            if (activePlayer is ExoPlayer && tracks.isEmpty && _uiState.value.fileLoaded) {
                activePlayer.currentMediaItem?.let(::seekMediaIdentityFromItem)
            } else null
        val currentToken = sessionOwner.advanceCurrentStreamGeneration(retainPositionFor)
        if (activePlayer !is ExoPlayer) {
            // Refresh mpv subtitle and audio panels, then inject pending sideloads.
            ensureMpvSideloadsInjected(tracks)
            publishSubtitlePanelState()
            publishAudioPanelState()
            applyMpvManualSubtitleSelection()
            // 双字幕期间主字幕改由 App 侧 libass 接管：轨道就绪后按实际 sid 补一次内容，
            // 覆盖「次字幕先于轨道列表加载」的顺序。
            ensureMpvPrimaryContent(subtitleController.overlayState.value)
            currentToken?.let(::refreshCurrentStreamSnapshot)
            return
        }
        val mediaId = activePlayer.currentMediaItem?.mediaId ?: return
        if (manualTrackSelectionMediaId != mediaId) {
            // 自动选轨 + 字幕路由：一次算完再设置，避免参数来回变化
            applyAutoSelectAndRoute(tracks)
        } else {
            // 用户手动选过轨：音轨保持现状，只同步字幕路由
            applySubtitleRoutingOnly()
        }
        publishAudioPanelState()
        currentToken?.let(::refreshCurrentStreamSnapshot)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (!playerAccess.isOpen()) return
        val activePlayer = playerAccess.existingPlayer() ?: return
        if (activePlayer.currentMediaItem?.mediaId != mediaItem?.mediaId) {
            Timber.d(
                "ignore stale media item transition: callback=%s active=%s",
                mediaItem?.mediaId,
                activePlayer.currentMediaItem?.mediaId,
            )
            return
        }
        Timber.d("Playing MediaItem: ${mediaItem?.mediaId}")
        val currentSource = activePlayer.currentMediaItem?.let(::seekMediaIdentityFromItem)
        if (lastExoDirectReopen?.first != currentSource) lastExoDirectReopen = null
        deferredExoNetworkRetry?.let { pending ->
            if (
                activePlayer !== pending.binding.player || currentSource != pending.binding.source
            ) {
                cancelDeferredExoNetworkRetry()
            }
        }
        // 条目 / 媒体源一变化先清空旧快照；后续只有同一 identity 的结果能重新填入。
        refreshUiStateFromPlayer()
        refreshPlaybackSession()
        // Preserve session speed across queue transitions on both engines.
        activePlayer.setPlaybackSpeed(playbackSpeed)
        // W20（§1.11）：先把「上一条」的进度收尾（补 stop），再按新条目走后续流程
        reportOutgoingItemStop()
        // mpv 换集后重新对齐字幕开关（off → sid=no；auto / always → 按 slang 重选）
        syncMpvSubtitleMode()
        savedStateHandle["mediaItemIndex"] = activePlayer.currentMediaItemIndex
        viewModelScope.launch {
            if (!playerAccess.isOpen()) return@launch
            val callbackPlayer = playerAccess.existingPlayer() ?: return@launch
            try {
                val item = items.firstOrNull {
                    it.itemId.toString() == callbackPlayer.currentMediaItem?.mediaId
                }
                if (item == null) {
                    // Recover title metadata when the page attached without local queue items.
                    refreshUiStateFromPlayer()
                    // 字幕源清单跟着播放器里的媒体 id 走：能从 PlaylistManager 找回就恢复
                    callbackPlayer.currentMediaItem?.mediaId?.let { mediaId ->
                        val remembered = runCatching {
                            UUID.fromString(mediaId)
                        }
                            .getOrNull()
                            ?.let { playlistManager.getPlayerItem(it) }
                        if (remembered != null) {
                            applySubtitlePipelineForMedia(
                                mediaId,
                                pipelineSourcesFor(mediaId, remembered),
                            )
                        } else {
                            // 找不回原始条目也要把侧载记录挂上（mpv 直接 sub-add / Exo 至少能列出已存文件）
                            applySubtitlePipelineForMedia(
                                mediaId,
                                pipelineSourcesFor(mediaId, null),
                            )
                        }
                    }
                    return@launch
                }
                item.let { item ->
                    // 换集 / 换片：字幕源清单随条目更新并重新自动选字幕
                    applySubtitlePipelineForMedia(
                        item.itemId.toString(),
                        pipelineSourcesFor(item.itemId.toString(), item),
                    )
                    val itemTitle =
                        if (item.parentIndexNumber != null && item.indexNumber != null) {
                            if (item.indexNumberEnd == null) {
                                "S${item.parentIndexNumber}:E${item.indexNumber} - ${item.name}"
                            } else {
                                "S${item.parentIndexNumber}:E${item.indexNumber}-${item.indexNumberEnd} - ${item.name}"
                            }
                        } else {
                            item.name
                        }
                    val identity =
                        PlaybackMediaIdentity(
                            itemId = item.itemId,
                            mediaSourceId = item.mediaSourceId,
                        )
                    val sourceToken = sessionOwner.ensureMediaSnapshot(identity)
                    sessionOwner.applySourceSnapshot(sourceToken, item.mediaInfo)
                    _uiState.update {
                        it.copy(
                            currentItemTitle = itemTitle,
                            currentItemId = item.itemId,
                            currentSegment = null,
                            currentChapters = item.chapters,
                            fileLoaded = false,
                        )
                    }

                    val continueCurrentItem: suspend () -> Unit = continueCurrentItem@{
                        if (
                            !playerAccess.runIfOpen {
                                // W20（§1.11）：Trickplay 改为按需加载——这里只准备加载器，不拉任何图
                                prepareTrickplay(item)
                                playlistManager.setCurrentMediaItemIndex(item.itemId)
                            }
                        ) {
                            return@continueCurrentItem
                        }

                        // W76-B11b：这两个插入没有历史去重（后台补片可能已经插过同一条），会让队列面板出现重复条目
                        var previousItem: PlayerItem? = null
                        if (
                            !postSuspendCallbackCoordinator.run(
                                suspendWork = {
                                    previousItem = playlistManager.getPreviousPlayerItem()
                                },
                                continuation = {
                                    previousItem?.let { itemToInsert ->
                                        if (
                                            !hasMediaItem(
                                                callbackPlayer,
                                                itemToInsert.itemId.toString(),
                                            )
                                        ) {
                                            items.add(
                                                callbackPlayer.currentMediaItemIndex,
                                                itemToInsert,
                                            )
                                            callbackPlayer.addMediaItem(
                                                callbackPlayer.currentMediaItemIndex,
                                                itemToInsert.toMediaItem(application),
                                            )
                                        }
                                    }
                                },
                            )
                        ) {
                            return@continueCurrentItem
                        }

                        var nextItem: PlayerItem? = null
                        if (
                            !postSuspendCallbackCoordinator.run(
                                suspendWork = { nextItem = playlistManager.getNextPlayerItem() },
                                continuation = {
                                    nextItem?.let { itemToInsert ->
                                        if (
                                            !hasMediaItem(
                                                callbackPlayer,
                                                itemToInsert.itemId.toString(),
                                            )
                                        ) {
                                            items.add(
                                                callbackPlayer.currentMediaItemIndex + 1,
                                                itemToInsert,
                                            )
                                            callbackPlayer.addMediaItem(
                                                callbackPlayer.currentMediaItemIndex + 1,
                                                itemToInsert.toMediaItem(application),
                                            )
                                        }
                                    }
                                },
                            )
                        ) {
                            return@continueCurrentItem
                        }

                        Timber.tag("PlayerItems").d(items.map { it.indexNumber }.toString())
                    }
                    if (segmentsSkipButton || segmentsAutoSkip) {
                        if (
                            !postSuspendCallbackCoordinator.run(
                                suspendWork = { repository.postPlaybackStart(item.itemId) },
                                continuation = {},
                            )
                        ) {
                            return@launch
                        }
                        if (!getSegments(item.itemId)) {
                            return@launch
                        }
                        continueCurrentItem()
                    } else if (
                        !postSuspendCallbackCoordinator.run(
                            suspendWork = { repository.postPlaybackStart(item.itemId) },
                            continuation = continueCurrentItem,
                        )
                    ) {
                        return@launch
                    }
                }
            } catch (e: Exception) {
                Timber.e(e)
            }
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playerAccess.isOpen()) return
        val activePlayer = playerAccess.existingPlayer() ?: return
        if (activePlayer.playWhenReady != playWhenReady) {
            Timber.d(
                "ignore stale playWhenReady callback: callback=%s active=%s reason=%d",
                playWhenReady,
                activePlayer.playWhenReady,
                reason,
            )
            return
        }
        interruptDeferredExoNetworkRetryOnIntentChange(activePlayer, playWhenReady)
        val startupInProgress = startupStateMachine.startupInProgress
        if (!startupInProgress) {
            val isActivityBackgroundPause =
                !playWhenReady &&
                    reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST &&
                    activePlayer === activityBackgroundPausePlayer
            if (!isActivityBackgroundPause) this.playWhenReady = playWhenReady
            activityBackgroundPausePlayer = null
        }
        refreshPlaybackSession()
        if (playWhenReady || startupInProgress) return
        // Persist progress immediately on pause.
        if (!PlaybackSessionRules.advancesToNextItem(reason)) {
            updatePlaybackProgress()
            return
        }
        // Report playback stopped for current item and transition to the next one
        // END reason is authoritative even if playbackState is still buffering.
        Timber.d(
            "end of media item: state=${activePlayer.playbackState} repeat=${activePlayer.repeatMode} " +
                "shuffle=${activePlayer.shuffleModeEnabled} index=${activePlayer.currentMediaItemIndex}/" +
                "${activePlayer.mediaItemCount} hasNext=${activePlayer.hasNextMediaItem()}"
        )
        val endOwnership = capturePlayerEndOwnership(activePlayer)
        viewModelScope.launch {
            if (!playerAccess.isOpen()) return@launch
            val callbackPlayer = playerAccess.existingPlayer() ?: return@launch
            if (!playerEndOwnershipMatches(endOwnership, callbackPlayer)) return@launch
            val mediaId = callbackPlayer.currentMediaItem?.mediaId
            val position = sessionOwner.playbackSessionState.lastEnginePositionMs
            val duration = callbackPlayer.duration
            val itemId = mediaId?.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
            val reportPlaybackStop: suspend () -> Unit
            if (itemId != null && position != null) {
                markStopReported(itemId)
                recordProgressSnapshot(itemId, position, duration)
                reportPlaybackStop = {
                    try {
                        repository.postPlaybackStop(
                            itemId,
                            position.times(10000),
                            playedPercentage(position, duration),
                        )
                    } catch (e: Exception) {
                        Timber.e(e)
                    }
                }
            } else {
                reportPlaybackStop = {}
            }
            if (
                !postSuspendCallbackCoordinator.run(
                    suspendWork = reportPlaybackStop,
                    continuation = { advanceAfterItemEnd(endOwnership) },
                )
            ) {
                return@launch
            }
        }
    }

    // Apply loop, shuffle, auto-next and stay-at-end policy after an authoritative end.
    private fun advanceAfterItemEnd(ownership: PlayerEndOwnership) {
        val activePlayer = playerAccess.existingPlayer() ?: return
        if (!playerEndOwnershipMatches(ownership, activePlayer)) {
            Timber.d(
                "ignore stale end continuation: expected=%s/%d callbackPlaying=%s active=%s/%d activePlaying=%s",
                ownership.mediaId,
                ownership.mediaItemIndex,
                ownership.playWhenReady,
                activePlayer.currentMediaItem?.mediaId,
                activePlayer.currentMediaItemIndex,
                activePlayer.playWhenReady,
            )
            return
        }
        val from = activePlayer.currentMediaItemIndex
        val repeatMode = activePlayer.repeatMode
        val autoNext = appPreferences.getValue(PlayerExtraPreferences.autoNextEpisode)
        when (
            PlayerEndBehavior.itemEndAction(
                repeatMode = repeatMode,
                hasNextMediaItem = activePlayer.hasNextMediaItem(),
                autoNextEpisode = autoNext,
            )
        ) {
            PlayerItemEndAction.LOOP_CURRENT -> activePlayer.seekTo(from, 0L)
            PlayerItemEndAction.PLAY_NEXT -> {
                // hasNextMediaItem() 已经把列表循环与随机算进去了：循环/随机在队列末尾会绕回第一集
                activePlayer.seekToNextMediaItem()
            }
            PlayerItemEndAction.STAY_AT_END -> {
                // Auto-next off always stays at the current end frame.
                if (!autoNext) {
                    Timber.d(
                        "stay at end frame: index=$from repeat=$repeatMode autoNext=false (播完停在结束帧)"
                    )
                    return
                }
                when (
                    PlayerEndBehavior.queueEndAction(
                        appPreferences.getValue(PlayerExtraPreferences.stayAtEndOfFrame)
                    )
                ) {
                    PlayerQueueEndAction.STAY_AT_END ->
                        Timber.d("queue end: stay at end frame (停在结束帧)")
                    PlayerQueueEndAction.CLOSE_PLAYER -> {
                        Timber.d("queue end: close player (队列播完)")
                        queueEndCloseChannel.trySend(Unit)
                    }
                }
                return
            }
        }
        Timber.d(
            "advance after item end: from=$from repeat=$repeatMode " +
                "shuffle=${activePlayer.shuffleModeEnabled} -> index=${activePlayer.currentMediaItemIndex}"
        )
        activePlayer.play()
    }

    /** 队列走到尽头时的兜底：单集循环回到本集开头，列表循环/随机回第一集 */
    private fun restartAtQueueEnd(activePlayer: Player) {
        val index =
            if (activePlayer.repeatMode == Player.REPEAT_MODE_ONE) {
                activePlayer.currentMediaItemIndex
            } else {
                0
            }
        activePlayer.seekTo(index, 0L)
        activePlayer.play()
    }

    // Migrate the legacy pause-after-item preference once.
    private fun migrateEndBehaviorPreferences() {
        val prefs = appPreferences.sharedPreferences
        val autoNextKey = PlayerExtraPreferences.autoNextEpisode.backendName
        val legacyKey = PlayerExtraPreferences.pauseAfterCurrentItem.backendName
        if (!prefs.contains(autoNextKey) && prefs.getBoolean(legacyKey, false)) {
            prefs.edit().putBoolean(autoNextKey, false).putBoolean(legacyKey, false).apply()
            Timber.d("W27 迁移：播完暂停 → 关闭自动下一集")
        }
    }

    override fun onRenderedFirstFrame() {
        if (!playerAccess.isOpen()) return
        seriesPlaybackTrace?.recordFirstFrame()
    }

    override fun onPlaybackStateChanged(state: Int) {
        if (!playerAccess.isOpen()) return
        val activePlayer = playerAccess.existingPlayer() ?: return
        if (activePlayer.playbackState != state) {
            Timber.d(
                "ignore stale playback state callback: callback=%d active=%d",
                state,
                activePlayer.playbackState,
            )
            return
        }
        var stateString = "UNKNOWN_STATE             -"
        when (state) {
            ExoPlayer.STATE_IDLE -> {
                stateString = "ExoPlayer.STATE_IDLE      -"
            }
            ExoPlayer.STATE_BUFFERING -> {
                stateString = "ExoPlayer.STATE_BUFFERING -"
            }
            ExoPlayer.STATE_READY -> {
                stateString = "ExoPlayer.STATE_READY     -"
                cancelDeferredExoNetworkRetry()
                // 能进 READY 就说明上一次失败已经恢复，顺手收起错误卡片
                errorPolicy.onPlaybackFileLoaded()
                // 2.0.3-A Bug 11：真的出画面 = 兜底重启生效，复位内核切换熔断器
                playerHolder.backendSwitchCircuitBreaker.reset()
                startupStateMachine.markReady()
                val playerError = errorPolicy.current
                _uiState.update { it.copy(fileLoaded = true, playerError = playerError) }
            }
            ExoPlayer.STATE_ENDED -> {
                stateString = "ExoPlayer.STATE_ENDED     -"
                // Fallback for an end frame that did not trigger the normal transition.
                if (activePlayer.repeatMode == Player.REPEAT_MODE_OFF) {
                    when (
                        PlayerEndBehavior.queueEndAction(
                            appPreferences.getValue(PlayerExtraPreferences.stayAtEndOfFrame)
                        )
                    ) {
                        PlayerQueueEndAction.CLOSE_PLAYER -> queueEndCloseChannel.trySend(Unit)
                        PlayerQueueEndAction.STAY_AT_END ->
                            Timber.d("queue end: stay at end frame (停在结束帧)")
                    }
                } else {
                    restartAtQueueEnd(activePlayer)
                }
            }
        }
        Timber.d("Changed player state to $stateString")
        refreshPlaybackSession()
    }

    // Surface errors only after recovery paths decline ownership.
    override fun onPlayerError(error: PlaybackException) {
        playerAccess.runIfOpen { handlePlayerError(error) }
    }

    private fun handlePlayerError(error: PlaybackException) {
        val pending = deferredExoNetworkRetry
        if (
            pending != null &&
                pending.error !== error &&
                (playerAccess.existingPlayer() as? ExoPlayer)?.playerError === error
        ) {
            cancelDeferredExoNetworkRetry()
        }
        Timber.e(error, "Player error on backend=$playerBackend: ${error.errorCodeName}")
        seriesPlaybackTrace?.recordEngineError(error.errorCodeName)
        // Retry network errors in place instead of restarting the page.
        if (isNetworkOrSourceError(error)) {
            if (handleTransientNetworkError(error)) return
        } else {
            // A handled fallback keeps the error card hidden.
            if (handleCodecFallback(error)) return
        }
        publishUnrecoveredPlayerError(error)
    }

    private fun publishUnrecoveredPlayerError(
        error: PlaybackException,
        notifySeek: Boolean = true,
    ) {
        val failedSeek =
            if (notifySeek && isNetworkOrSourceError(error)) {
                playerAccess.existingPlayer()?.let(seekSink::failOwnedNetworkSeek)
            } else null
        if (notifySeek && failedSeek == null) {
            seekSink.onEngineError(mediaIdentity = seekMediaIdentity(), retryable = true)
        }
        val canSwitchBackend = PlaybackErrorClassification.isCodecCapabilityError(error.errorCode)
        val startupSourceFailed =
            !_uiState.value.fileLoaded && !canSwitchBackend && failedSeek == null
        if (startupSourceFailed) {
            sessionOwner.failLastSourceIntent()
            errorPolicy.onStartupSourceFailed()
        } else {
            errorPolicy.onPlaybackError(
                message =
                    error.message?.takeIf { message -> message.isNotBlank() }
                        ?: error.errorCodeName,
                codeName = error.errorCodeName,
                canSwitchBackend = canSwitchBackend,
            )
        }
        networkSeekFailure = failedSeek?.let { seek -> errorPolicy.current?.let { it to seek } }
        publishPlayerError()
        refreshPlaybackSession()
    }

    // Retry transient network failures in place or reopen a transcode session.
    private fun handleTransientNetworkError(error: PlaybackException): Boolean {
        if (!isNetworkOrSourceError(error)) return false
        if (!playerAccess.isOpen()) return false
        val activePlayer = playerAccess.existingPlayer() ?: return false
        if (activePlayer is ExoPlayer) {
            // A new failed prepare can abort immediately. Only consume the current Exo error once.
            if (activePlayer.playerError !== error || lastExoNetworkError === error) return true
            lastExoNetworkError = error
        }
        val currentMediaItem = activePlayer.currentMediaItem ?: return false
        val mediaId = currentMediaItem.mediaId.takeIf(String::isNotBlank) ?: return false
        val sourceKey = automaticSourceReopenKey(activePlayer, currentMediaItem)
        val nowMs = SystemClock.elapsedRealtime()
        val ownedTarget = seekSink.ownedSeekTargetMs(activePlayer)
        val startupSourcePhase = !_uiState.value.fileLoaded && ownedTarget == null
        if (startupSourcePhase) {
            // 起播期：转码冷启动 30–60s 才回一次错，按 30s 墙钟窗口清零会让预算永远不可达。
            if (!errorPolicy.shouldRetryStartupSource(mediaId)) {
                Timber.w(
                    "起播源错误原地重试已达上限（media=%s attempts=%d），交给错误卡片",
                    mediaId,
                    errorPolicy.startupSourceAttempts,
                )
                return false
            }
        } else {
            val position =
                confirmedPosition(activePlayer)
                    ?: _uiState.value.playbackSession.lastConfirmedPositionMs
            val previousPosition = lastNetworkErrorPositionMs
            val recoveredBetweenFailures =
                ownedTarget == null &&
                    nowMs - lastNetworkErrorAtMs > NETWORK_RETRY_WINDOW_MS &&
                    position != null &&
                    previousPosition != null &&
                    position - previousPosition >= 1_000
            if (mediaId != lastNetworkErrorMediaId || recoveredBetweenFailures) {
                lastNetworkErrorMediaId = mediaId
                networkRetryAttempts = 0
            }
            // mpv 的原生重复通知没有对应的 playerError，沿用时间窗口合并。
            if (
                activePlayer !is ExoPlayer &&
                    networkRetryAttempts > 0 &&
                    nowMs - lastNetworkErrorAtMs < NETWORK_RETRY_MIN_INTERVAL_MS
            ) {
                return true
            }
            lastNetworkErrorAtMs = nowMs
            lastNetworkErrorPositionMs = position
            if (networkRetryAttempts >= NETWORK_RETRY_MAX) {
                Timber.w(
                    "网络错误原地重试已达上限（media=%s attempts=%d），交给错误卡片",
                    mediaId,
                    networkRetryAttempts,
                )
                return false
            }
            networkRetryAttempts++
        }
        val retryAttempt =
            if (startupSourcePhase) errorPolicy.startupSourceAttempts else networkRetryAttempts
        if (!playerAccess.isOpen()) return false
        val position = ownedTarget ?: currentResumePositionMs(activePlayer)
        if (sourceKey != null) {
            if (!automaticSourceReopenBudget.claim(sourceKey, position)) {
                Timber.w("mpv 自动重开源预算已耗尽（media=%s），交给错误卡片", mediaId)
                return false
            }
            // The source error now owns recovery. Retire the previous watchdog deadline.
            cancelProgressRecoveryOwnership()
        }
        if (seekSink.retryOwnedFailedSeek(activePlayer)) return true
        val item = items.firstOrNull { it.itemId.toString() == mediaId }
        val isTranscode = item != null && isTranscodeStreamUri(item.mediaSourceUri)
        val restartTranscodeSession =
            isTranscode && playerBackend == PLAYER_BACKEND_EXOPLAYER && retryAttempt > 1
        val seekLease = seekSink.coordinator.captureRequestLease()
        if (restartTranscodeSession && seekLease != null && ownedTarget != null) {
            if (!playerAccess.isOpen()) return false
            Timber.w(
                "网络错误（%s）第 %d 次：转码流带位置重开会话 target=%d",
                error.errorCodeName,
                retryAttempt,
                position,
            )
            seekSink.restartTranscodeForNetwork(seekLease, "network-retry")
        } else {
            if (
                activePlayer is ExoPlayer &&
                    !startupSourcePhase &&
                    !isTranscode &&
                    ownedTarget == null &&
                    !seekSink.seekOwnsBuffering &&
                    retryDirectExoNetworkError(
                        activePlayer,
                        currentMediaItem,
                        error,
                        retryAttempt,
                        position,
                    )
            ) {
                return true
            }
            reopenAfterNetworkError(activePlayer, error, retryAttempt, position)
        }
        return true
    }

    private fun retryDirectExoNetworkError(
        player: ExoPlayer,
        item: MediaItem,
        error: PlaybackException,
        attempt: Int,
        positionMs: Long,
    ): Boolean {
        when (error.errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE -> Unit
            else -> return false
        }
        val uri = seekSourceUriFromItem(item)
        if (
            (!uri.startsWith("https://", ignoreCase = true) &&
                !uri.startsWith("http://", ignoreCase = true)) ||
                isTranscodeStreamUri(uri) ||
                item.localConfiguration?.mimeType == MimeTypes.APPLICATION_M3U8
        )
            return false
        val binding =
            ExoNetworkRetryBinding(
                player = player,
                source = seekMediaIdentityFromItem(item) ?: return false,
                sourceEpoch = seekSink.coordinator.sourceEpoch,
                userSeekGeneration = seekSink.userSeekGeneration,
            )
        val nowMs = SystemClock.elapsedRealtime()
        val previousReopen = lastExoDirectReopen?.takeIf { it.first == binding.source }?.second
        val waitMs =
            if (attempt == 2 && previousReopen != null) {
                NETWORK_RETRY_MIN_INTERVAL_MS - (nowMs - previousReopen)
            } else 0L
        if (waitMs <= 0L) {
            lastExoDirectReopen = binding.source to nowMs
            reopenAfterNetworkError(player, error, attempt, positionMs)
            return true
        }

        val job = viewModelScope.launch {
            delay(waitMs)
            val pending =
                deferredExoNetworkRetry?.takeIf { it.job === coroutineContext[Job] }
                    ?: return@launch
            deferredExoNetworkRetry = null
            if (
                !pending.ownsCurrentError() ||
                    binding.sourceEpoch != seekSink.coordinator.sourceEpoch
            ) {
                return@launch
            }
            if (
                binding.userSeekGeneration != seekSink.userSeekGeneration ||
                    player.playWhenReady != pending.resume
            ) {
                pending.publishInterruptedError()
                return@launch
            }
            reopenAfterNetworkError(player, error, attempt, positionMs)
        }
        deferredExoNetworkRetry = DeferredExoNetworkRetry(binding, error, player.playWhenReady, job)
        Timber.d("Exo 网络错误等待重开 wait=%dms position=%d", waitMs, positionMs)
        return true
    }

    private fun DeferredExoNetworkRetry.ownsCurrentError(): Boolean {
        val player = binding.player
        return playerAccess.existingPlayer() === player &&
            player.playerError === error &&
            player.currentMediaItem?.let(::seekMediaIdentityFromItem) == binding.source &&
            errorPolicy.current == null
    }

    // The failed open predated any seek accepted during the delay. Only the engine card owns it.
    private fun DeferredExoNetworkRetry.publishInterruptedError() {
        if (ownsCurrentError()) publishUnrecoveredPlayerError(error, notifySeek = false)
    }

    private fun cancelDeferredExoNetworkRetry(): DeferredExoNetworkRetry? {
        val pending = deferredExoNetworkRetry ?: return null
        deferredExoNetworkRetry = null
        pending.job.cancel()
        return pending
    }

    private fun interruptDeferredExoNetworkRetryOnIntentChange(player: Player, resume: Boolean) {
        val pending = deferredExoNetworkRetry ?: return
        if (pending.binding.player !== player || resume == pending.resume) return
        cancelDeferredExoNetworkRetry()
        pending.publishInterruptedError()
    }

    private fun reopenAfterNetworkError(
        player: Player,
        error: PlaybackException,
        attempt: Int,
        positionMs: Long,
    ) {
        Timber.w(
            "网络错误（%s）第 %d 次：原地重试当前内核 position=%d",
            error.errorCodeName,
            attempt,
            positionMs,
        )
        retryPlaybackAt(positionMs, activePlayer = player, resume = player.playWhenReady)
    }

    // Network, IO and unspecified mpv failures use the in-place retry path.
    private fun isNetworkOrSourceError(error: PlaybackException): Boolean =
        PlaybackErrorClassification.isNetworkOrSourceError(error.errorCode)

    /**
     * 明确的解码能力错误只对当前条目请求一次后台换核。
     *
     * 请求不在这里直接切实例：Activity 必须先挂好目标内核的画面输出，成功后还要由 [recoverAutomatically] 以首帧和实际进度确认。网络 / 源错误不会进入本方法。
     */
    private fun handleCodecFallback(error: PlaybackException): Boolean {
        if (!playerAccess.isOpen()) return false
        val active = playerAccess.existingPlayer() ?: return false
        val mediaItem = active.currentMediaItem ?: return false
        val itemId =
            mediaItem.mediaId.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
                ?: return false
        val mediaSourceId =
            mediaItem.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID) ?: return false
        val backend = playerBackend
        if (automaticDecodeFallbackGate.hasPendingFor(itemId, mediaSourceId)) {
            Timber.d("自动恢复请求尚未被宿主消费：吞掉旧内核的重复解码错误 item=%s", itemId)
            return true
        }
        if (
            activeAutomaticRecovery?.itemId == itemId &&
                activeAutomaticRecovery?.mediaSourceId == mediaSourceId &&
                activeAutomaticSourceBackend == backend
        ) {
            Timber.d("自动恢复进行中：吞掉旧内核的重复解码错误 item=%s backend=%s", itemId, backend)
            return true
        }
        val failureKey = "$itemId|$mediaSourceId|$backend"
        if (!errorPolicy.shouldHandleFailure(failureKey)) {
            Timber.d(
                "忽略重复的解码失败上报（%s，%dms 内已处理）",
                failureKey,
                SystemClock.elapsedRealtime() - errorPolicy.lastHandledAtMs,
            )
            return true
        }
        val request =
            automaticDecodeFallbackGate.request(
                AutomaticDecodeFallbackInput(
                    itemId = itemId,
                    mediaSourceId = mediaSourceId,
                    currentBackend = backend,
                    autoFallbackEnabled =
                        appPreferences.getValue(appPreferences.playerAutoFallback),
                    codecCapabilityError = isCodecCapabilityError(error),
                    networkOrSourceError = isNetworkOrSourceError(error),
                    backupSupportsSoftwareDecode =
                        !playerHolder.isSessionOnlyBackendActive &&
                            PlaybackErrorClassification.mpvCanHandleFailure(
                                error,
                                active.currentTracks,
                            ),
                    targetPositionMs =
                        backendSwitchPosition(
                            active,
                            null,
                            _uiState.value.playbackSession.lastConfirmedPositionMs,
                        ),
                    playWhenReady =
                        active.playWhenReady && active.playbackState != Player.STATE_ENDED,
                )
            ) ?: return false

        errorPolicy.markFailureHandled(failureKey)
        errorPolicy.clear()
        publishPlayerError()
        if (automaticRecoveryRequestsChannel.trySend(request).isFailure) {
            Timber.w("自动解码回退请求入队失败 item=%s source=%s", itemId, mediaSourceId)
            return false
        }
        Timber.i(
            "解码能力不足（backend=%s，%s），请求当前条目自动换核一次 item=%s source=%s position=%d playing=%s",
            backend,
            error.errorCodeName,
            itemId,
            mediaSourceId,
            request.targetPositionMs,
            request.playWhenReady,
        )
        return true
    }

    /** 只有"内核解不了这个格式"类错误才值得换内核；网络、DRM、容器损坏等换内核也没用 */
    private fun isCodecCapabilityError(error: PlaybackException): Boolean =
        PlaybackErrorClassification.isCodecCapabilityError(error.errorCode)

    // Keep fallback state for a session restart; clear it when the session id changes.
    private fun prepareDecodeFallback(playbackSessionId: String): Boolean {
        val storedSession = appPreferences.getValue(appPreferences.playerDecodeFallbackSession)
        if (storedSession == playbackSessionId) return false
        if (storedSession.isNotBlank()) {
            Timber.d("播放会话切换（%s → %s），清空解码回退档位", storedSession, playbackSessionId)
        }
        appPreferences.setValue(appPreferences.playerDecodeFallbackSession, playbackSessionId)
        clearDecodeFallback()
        return true
    }

    // User decode changes reset the fallback ladder to local hardware.
    fun clearDecodeFallback() {
        if (
            appPreferences.getValue(appPreferences.playerDecodeFallbackStage) != 0 ||
                appPreferences.getValue(appPreferences.playerDecodeFallbackGuard).isNotBlank()
        ) {
            Timber.d("清空解码回退档位（回到本地硬解）")
        }
        appPreferences.setValue(
            appPreferences.playerDecodeFallbackStage,
            PlayerDecodeFallback.STAGE_NONE,
        )
        appPreferences.setValue(appPreferences.playerDecodeFallbackMediaId, "")
        appPreferences.setValue(appPreferences.playerDecodeFallbackGuard, "")
    }

    // Return the kind of the actual playing item for restart restoration.
    fun currentPlaybackItemKind(): String? {
        val itemId =
            player.currentMediaItem?.mediaId?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            } ?: return null
        return when (playlistManager.findItem(itemId)) {
            is FindroidEpisode -> BaseItemKind.EPISODE.serialName
            is FindroidMovie -> BaseItemKind.MOVIE.serialName
            else -> null
        }
    }

    /**
     * 重启 / 兜底要对准的条目（2.0.3-A Bug 11）。
     *
     * 优先取播放器当前条目；取不到类型（下载条目 / 本地合成源不在播放队列里）或队列已被清空时， 回落到本会话的**起播意图**——否则兜底重启会把空条目写进
     * Intent，重建后播放页直接退出。
     */
    fun currentRestartSpec(): PlaybackRestartSpec? {
        val mediaItem = playerAccess.existingPlayer()?.currentMediaItem
        val kind = if (mediaItem != null) currentPlaybackItemKind() else null
        if (mediaItem != null && kind != null) {
            return PlaybackRestartSpec(
                itemId = mediaItem.mediaId,
                itemKind = kind,
                mediaSourceId =
                    mediaItem.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID),
            )
        }
        return sessionOwner.lastSourceIntent?.let { intent ->
            PlaybackRestartSpec(
                itemId = intent.itemId.toString(),
                itemKind = intent.itemKind,
                mediaSourceId = intent.preferredMediaSourceId,
            )
        }
    }

    /**
     * 内核切换失败后的处置计划（2.0.3-A Bug 11）。
     *
     * 旧实例还在播时一律不重启；只有旧实例确实没了才允许按熔断器结果做一次原地重启。 同时把这次失败记进进程级熔断器，避免「重启 → 再失败 → 再重启」的死循环把播放页钉死。
     */
    fun planBackendSwitchRecovery(
        target: String,
        keptPreviousBackend: Boolean,
        nowMs: Long = SystemClock.elapsedRealtime(),
    ): BackendSwitchRecoveryPlan {
        val spec = currentRestartSpec()
        val key = spec?.itemId ?: "session"
        val breaker = playerHolder.backendSwitchCircuitBreaker
        val circuitClosed = breaker.allows(key, target, nowMs)
        val restart =
            shouldRestartAfterSwitchFailure(keptPreviousBackend, spec != null, circuitClosed)
        // 只在「必须靠重启恢复」的失败上计数：旧实例还能播时的失败不该污染后续兜底额度
        if (!keptPreviousBackend) breaker.recordFailure(key, target, nowMs)
        Timber.w(
            "内核切换失败处置：target=%s keptPrevious=%s restart=%s circuitClosed=%s item=%s",
            target,
            keptPreviousBackend,
            restart,
            circuitClosed,
            key,
        )
        return BackendSwitchRecoveryPlan(restart = restart, target = spec)
    }

    /**
     * 不重建播放页的兜底重启（2.0.3-A Bug 11）：用起播意图（或调用方指定的条目）重新解析源并起播。
     *
     * 取代「`viewModelStore.clear()` + `recreate()`」：不重建窗口、不丢队列、不把条目按裸 id 重写进 Intent，因此不会再把季 /
     * 剧入口降级成单集入口。没有可用意图时返回 false，调用方保持现状。
     */
    fun reloadPlaybackInPlace(
        itemId: UUID? = null,
        itemKind: String? = null,
        mediaSourceId: String? = null,
        positionMs: Long? = null,
    ): Boolean {
        if (explicitExitController.isExited) return false
        val intent = sessionOwner.lastSourceIntent
        val resolvedItemId = itemId ?: intent?.itemId ?: return false
        val resolvedKind = itemKind ?: intent?.itemKind.orEmpty()
        val resumePosition =
            positionMs?.takeIf { it > 0L }
                ?: sessionOwner.playbackSessionState.lastEnginePositionMs
                ?: intent?.startPositionMs
                ?: 0L
        Timber.i(
            "切换失败原地重启：item=%s kind=%s position=%d",
            resolvedItemId,
            resolvedKind,
            resumePosition,
        )
        initializePlayer(
            itemId = resolvedItemId,
            itemKind = resolvedKind,
            startFromBeginning = false,
            startPositionMs = resumePosition,
            playbackSessionId = intent?.playbackSessionId ?: UUID.randomUUID().toString(),
            queueEntries = intent?.queueEntries.orEmpty(),
            preferredMediaSourceId = mediaSourceId ?: intent?.preferredMediaSourceId,
            sourceIntentId = UUID.randomUUID().toString(),
        )
        return true
    }

    /** 用户显式重试 / 内核切换成功后复位熔断器，让下一次失败重新获得兜底机会。 */
    fun resetBackendSwitchCircuitBreaker() {
        playerHolder.backendSwitchCircuitBreaker.reset()
    }

    /**
     * 切换失败且旧实例已经不可用：把失败发布成错误卡片。
     *
     * 这条路径说明既没有旧内核可回滚、也没能原地重启；用户需要一个可见的重试 / 换内核入口， 否则播放页会停在无实例的空白态。
     *
     * 2.0.3-F1（P2-4）：文案必须是「播放内核不可用」，不能复用「无法解析播放地址」——那会把用户引去查网络。
     */
    fun reportBackendSwitchFailure() {
        errorPolicy.onPlaybackError(
            message = application.getString(R.string.player_backend_switch_unavailable),
            codeName = PLAYER_ERROR_BACKEND_SWITCH_FAILED,
            canSwitchBackend = playerHolder.existingPlayer != null,
        )
        publishPlayerError()
        refreshPlaybackSession()
    }

    override fun onCleared() {
        super.onCleared()
        Timber.d("Clearing Player ViewModel")
        playerHolder.installExoSubtitleHooks(null)
        cancelPlaybackWork(cancelSessionSampler = true)
        releasePlayer()
    }

    // ---------- 字幕面板：延迟 / 双语 / 外观（§1.1） ----------

    // Select the primary subtitle track; null explicitly disables it.
    fun selectSubtitlePrimary(id: Int?) {
        val mediaId = player.currentMediaItem?.mediaId
        if (playerBackend == PLAYER_BACKEND_MPV) {
            val mpv = player as? MPVPlayer ?: return
            val sideload = id?.let { sid ->
                sideloads.firstOrNull { mpv.subtitleTrackIdForPath(it.path) == sid }
            }
            if (sideload != null) {
                if (sideload.mediaId != mediaId) return
                if (!sideload.hasEvents) {
                    subtitleController.rejectInvalidPrimaryContent()
                    publishSubtitlePanelState()
                    return
                }
            }
            manualTrackSelectionMediaId = mediaId
            // 次字幕由 Compose 负责；主字幕切到次字幕同一源时立即清掉次字幕，避免同句叠两次。
            val primarySourceIndex = sourceIndexForMpvSubtitleId(id)
            if (
                primarySourceIndex != null &&
                    primarySourceIndex == subtitleController.overlayState.value.secondaryIndex
            ) {
                // 这是「同轨换路」，不是用户关闭次字幕：不写手动关闭语义。
                subtitleController.clearSecondaryForReassignment()
            }
            mpv.setSecondarySubtitle(null)
            if (id == null) subtitleController.selectSecondary(null)
            // 新主字幕映射不到源时，先关闭 Compose 次字幕再切 sid：不能等 track-list 异步回调，
            // 否则新原生主字幕已经可见、旧次字幕还在画。
            if (
                shouldSuppressSecondaryForMpvPrimarySelection(
                    selectedTrackId = id,
                    mappedSourceIndex = primarySourceIndex,
                )
            ) {
                subtitleController.suppressSecondaryForSafety()
            }
            mpv.selectSubtitleTrack(id)
            subtitleController.syncPrimaryIndex(primarySourceIndex, rememberManual = true)
            primarySourceIndex?.let(subtitleController::rememberPrimaryLanguage)
            // 以用户意图先行更新「有原生主字幕」：旧 currentTracks 快照不能把它盖回 false。
            subtitleController.setNativePrimaryActive(id != null)
            if (
                id != null &&
                    primarySourceIndex != null &&
                    subtitleController.overlayState.value.secondaryManaged
            ) {
                // 只有次字幕已激活才预加载：单字幕 mpv 仍走原生，不额外下载 / 解析主字幕。
                // 用户之后开启次字幕时，overlay collector 里的 ensureMpvPrimaryContent() 会补加载。
                subtitleController.ensurePrimaryContentAvailable()
            }
            publishSubtitlePanelState()
            return
        }
        manualTrackSelectionMediaId = mediaId
        subtitleController.selectPrimaryPreservingCurrent(id)
        applySubtitleRoutingOnly()
    }

    // Select the secondary subtitle track; a primary track is reassigned, never duplicated.
    fun selectSubtitleSecondary(id: Int?) {
        if (id != null) {
            assignSubtitleSecondary(id)
            return
        }
        manualTrackSelectionMediaId = player.currentMediaItem?.mediaId
        if (playerBackend == PLAYER_BACKEND_MPV) {
            val mpv = player as? MPVPlayer ?: return
            // mpv 原生 secondary-sid 不使用；次字幕统一走自研层，才能测高 / 80% / 隐藏。
            mpv.setSecondarySubtitle(null)
            subtitleController.syncPrimaryIndex(currentMpvPrimarySourceIndex())
            subtitleController.selectSecondary(null)
            publishSubtitlePanelState()
            return
        }
        subtitleController.selectSecondary(null)
        applySubtitleRoutingOnly()
    }

    /** 单列表「主」chip：Exo 传源序号，mpv 传原生 sid。 */
    fun assignSubtitlePrimary(primaryActionId: Int) {
        selectSubtitlePrimary(primaryActionId)
    }

    /** 单列表「次」chip：两个内核都传 Jellyfin 源序号。 */
    fun assignSubtitleSecondary(secondaryActionId: Int) {
        manualTrackSelectionMediaId = player.currentMediaItem?.mediaId
        if (playerBackend == PLAYER_BACKEND_MPV) {
            val mpv = player as? MPVPlayer ?: return
            if (currentMpvPrimarySourceIndex() == null && currentMpvPrimaryActive()) {
                // 主字幕映射不到源：不能猜测用户选的次字幕是否与它同源。保留原生主字幕，拒绝次字幕。
                subtitleController.suppressSecondaryForSafety()
                publishSubtitlePanelState()
                return
            }
            val source =
                subtitleController.overlayState.value.sources.firstOrNull {
                    it.index == secondaryActionId && it.isTextBased
                } ?: return
            val primarySourceIndex = currentMpvPrimarySourceIndex()
            if (source.index == primarySourceIndex) {
                // 同一条轨从主路移到次路：主路显式清空，但不是“用户关闭字幕”。
                mpv.selectSubtitleTrack(null)
                subtitleController.syncPrimaryIndex(null)
                subtitleController.setNativePrimaryActive(false)
            } else {
                subtitleController.syncPrimaryIndex(primarySourceIndex)
            }
            mpv.setSecondarySubtitle(null)
            subtitleController.assignSecondary(source.index)
            publishSubtitlePanelState()
            return
        }
        subtitleController.assignSecondary(secondaryActionId)
        applySubtitleRoutingOnly()
    }

    /** 关闭主字幕（显式语义：写手动记忆，下次仍保持关闭）。 */
    fun clearSubtitlePrimary() {
        selectSubtitlePrimary(null)
    }

    /** 关闭次字幕（不影响主字幕）。 */
    fun clearSubtitleSecondary() {
        selectSubtitleSecondary(null)
    }

    /** 交换主次。Exo 走源序号互换；mpv 先反查次字幕对应的原生 sid，再把旧主字幕源放到次路。 */
    fun swapSubtitleTracks() {
        manualTrackSelectionMediaId = player.currentMediaItem?.mediaId
        if (playerBackend != PLAYER_BACKEND_MPV) {
            subtitleController.swapPrimarySecondary()
            applySubtitleRoutingOnly()
            return
        }
        val mpv = player as? MPVPlayer ?: return
        val primarySourceIndex = currentMpvPrimarySourceIndex() ?: return
        val secondarySourceIndex = subtitleController.overlayState.value.secondaryIndex ?: return
        if (primarySourceIndex == secondarySourceIndex) return
        val primarySource = subtitleSource(primarySourceIndex)
        val secondarySource = subtitleSource(secondarySourceIndex)
        if (primarySource?.isTextBased != true || secondarySource?.isTextBased != true) return
        val secondaryTrackId = mpvTrackIdForSourceIndex(secondarySourceIndex) ?: return
        mpv.setSecondarySubtitle(null)
        mpv.selectSubtitleTrack(secondaryTrackId)
        subtitleController.syncPrimaryIndex(secondarySourceIndex)
        subtitleController.rememberPrimaryLanguage(secondarySourceIndex)
        subtitleController.setNativePrimaryActive(true)
        subtitleController.assignSecondary(primarySourceIndex)
        publishSubtitlePanelState()
    }

    /** 自动选择入口：清掉本媒体的手动记忆，按模式 / 语言优先级重选主次。 */
    fun autoSelectSubtitleTracks() {
        manualTrackSelectionMediaId = null
        val mpv = if (playerBackend == PLAYER_BACKEND_MPV) player as? MPVPlayer else null
        if (mpv != null) {
            subtitleController.forgetManualSelectionForAuto()
            subtitleController.clearSecondaryForReassignment()
            mpv.setSubtitleAutoSelect(true)
        } else {
            subtitleController.autoSelectAndForgetManual(autoSecondary = true)
            applyAutoSelectAndRoute()
        }
        publishSubtitlePanelState()
    }

    // Import a sideload to app-private storage and select it when supported.
    fun importSideloadedSubtitle(
        displayName: String,
        bytes: ByteArray,
        onResult: (Boolean, String) -> Unit,
    ) {
        if (!playerAccess.isOpen()) return
        val mediaId = currentPlaybackMediaId()
        if (mediaId == null) {
            onResult(false, application.getString(R.string.player_subtitle_sideload_no_media))
            return
        }
        viewModelScope.launch {
            val record =
                withContext(Dispatchers.IO) {
                    runCatching { sideloadStore.import(mediaId, displayName, bytes) }.getOrNull()
                }
            if (record == null) {
                onResult(
                    false,
                    application.getString(R.string.player_subtitle_sideload_unsupported),
                )
                return@launch
            }
            if (!playerAccess.isOpen()) return@launch
            val activePlayer = playerAccess.existingPlayer() ?: return@launch
            if (currentPlaybackMediaId() != mediaId) {
                onResult(true, record.displayName)
                return@launch
            }
            sideloads = sideloadStore.list(mediaId)
            Timber.d("侧载字幕导入：%s（语言=%s）", record.displayName, record.language)
            if (activePlayer is MPVPlayer) {
                refreshMpvSideloadSources(mediaId, activePlayer)
                val sourceIndex =
                    sideloads
                        .indexOfFirst { it.path == record.path }
                        .takeIf { it >= 0 }
                        ?.plus(SideloadedSubtitleStore.INDEX_BASE)
                activePlayer.addSubtitleFile(
                    record.path,
                    select = true,
                    sourceIndex = sourceIndex,
                )
            } else {
                val item = currentPlaybackItem()
                applySubtitlePipelineForMedia(mediaId, pipelineSourcesFor(mediaId, item))
                val index =
                    sideloads
                        .indexOfFirst { it.path == record.path }
                        .takeIf { it >= 0 }
                        ?.plus(SideloadedSubtitleStore.INDEX_BASE)
                if (index != null) {
                    subtitleController.selectPrimaryPreservingCurrent(index)
                }
                applySubtitleRoutingOnly()
            }
            publishSubtitlePanelState()
            onResult(true, record.displayName)
        }
    }

    // Remove a sideload and rebuild the current subtitle pipeline.
    fun removeSideloadedSubtitle(optionId: Int) {
        if (!playerAccess.isOpen()) return
        val mediaId = currentPlaybackMediaId() ?: return
        val record = resolveSideloadedRecord(optionId) ?: return
        if (record.mediaId != mediaId) return
        viewModelScope.launch {
            val removed = withContext(Dispatchers.IO) { sideloadStore.remove(record) }
            if (!removed || !playerAccess.isOpen()) return@launch
            val activePlayer = playerAccess.existingPlayer() ?: return@launch
            if (currentPlaybackMediaId() != mediaId) return@launch
            sideloads = sideloadStore.list(mediaId)
            Timber.d("侧载字幕已移除：%s", record.displayName)
            if (activePlayer is MPVPlayer) {
                refreshMpvSideloadSources(mediaId, activePlayer)
                activePlayer.removeSubtitleFile(record.path)
            } else {
                val item = currentPlaybackItem()
                applySubtitlePipelineForMedia(mediaId, pipelineSourcesFor(mediaId, item))
                applySubtitleRoutingOnly()
            }
            publishSubtitlePanelState()
        }
    }

    private fun refreshMpvSideloadSources(mediaId: String, mpv: MPVPlayer) {
        mpv.updateSideloadSourceIndices(sideloads.map { it.path })
        subtitleController.replaceSideloadSources(mediaId, sideloads.toSubtitleSources())
    }

    private fun resolveSideloadedRecord(optionId: Int): SideloadedSubtitle? =
        if (playerBackend == PLAYER_BACKEND_MPV) {
            val mpv = player as? MPVPlayer
            sideloads.firstOrNull { record -> mpv?.subtitleTrackIdForPath(record.path) == optionId }
                ?: sideloads.getOrNull(optionId - SideloadedSubtitleStore.INDEX_BASE)?.takeIf {
                    optionId >= SideloadedSubtitleStore.INDEX_BASE
                }
        } else {
            if (optionId < SideloadedSubtitleStore.INDEX_BASE) {
                null
            } else {
                sideloads.getOrNull(optionId - SideloadedSubtitleStore.INDEX_BASE)
            }
        }

    // Read debug fields on the thread required by the active backend.
    suspend fun readDebugStats(): PlayerDebugStats {
        if (!playerAccess.isOpen()) return PlayerDebugStats()
        val current = playerAccess.existingPlayer() ?: return PlayerDebugStats()
        val stats =
            if (current is MPVPlayer) {
                withContext(Dispatchers.IO) { readPlayerDebugStats(current) }
            } else {
                readPlayerDebugStats(current)
            }
        return stats.copy(decodeStage = currentDecodeStage().name)
    }

    /** 字幕延迟 ±0.05s；两个内核都立即生效，并写回偏好 */
    fun adjustSubtitleDelay(deltaMs: Long) {
        val current = appPreferences.getValue(appPreferences.playerSubtitleDelayMs)
        val next =
            (current + deltaMs).coerceIn(
                -PlayerSubtitleController.DELAY_LIMIT_MS,
                PlayerSubtitleController.DELAY_LIMIT_MS,
            )
        subtitleController.setDelay(next)
        if (playerBackend == PLAYER_BACKEND_MPV) {
            (player as? MPVPlayer)?.setSubtitleDelay(next)
        }
        publishSubtitlePanelState()
    }

    /** 字幕延迟归零 */
    fun resetSubtitleDelay() {
        subtitleController.setDelay(0L)
        if (playerBackend == PLAYER_BACKEND_MPV) {
            (player as? MPVPlayer)?.setSubtitleDelay(0L)
        }
        publishSubtitlePanelState()
    }

    /** 字幕外观：主 / 次 / 布局即时写偏好并应用到当前内核（自绘层直接读状态，原生层由 Activity 更新） */
    fun updateSubtitleAppearance(appearance: SubtitleAppearance) {
        subtitleController.updateAppearance(appearance)
        if (playerBackend == PLAYER_BACKEND_MPV) {
            (player as? MPVPlayer)?.applySubtitleStyle(appearance.primary, appearance.layout)
        } else {
            eventsChannel.trySend(PlayerEvents.SubtitleStyleChanged(appearance.primary))
        }
        publishSubtitlePanelState()
    }

    /** 起播 / 接管会话时把已保存的延迟与外观应用到当前内核 */
    private fun applySavedSubtitlePreferences() {
        val delayMs = appPreferences.getValue(appPreferences.playerSubtitleDelayMs)
        val appearance = readSubtitleAppearance()
        if (playerBackend == PLAYER_BACKEND_MPV) {
            (player as? MPVPlayer)?.let { mpv ->
                mpv.setSubtitleDelay(delayMs)
                mpv.applySubtitleStyle(appearance.primary, appearance.layout)
            }
        } else {
            eventsChannel.trySend(PlayerEvents.SubtitleStyleChanged(appearance.primary))
        }
    }

    // Restore repeat and shuffle when the backend supports them.
    private fun applySavedPlaybackMode() {
        val savedRepeat = appPreferences.getValue(PlayerExtraPreferences.repeatMode)
        val savedShuffle = appPreferences.getValue(PlayerExtraPreferences.shuffle)
        val shuffleSupported = player.availableCommands.contains(Player.COMMAND_SET_SHUFFLE_MODE)
        player.repeatMode = savedRepeat
        if (shuffleSupported) {
            player.shuffleModeEnabled = savedShuffle
        }
        Timber.i(
            "应用循环 / 随机偏好: repeat=%d shuffle=%b(支持=%b) backend=%s",
            savedRepeat,
            savedShuffle,
            shuffleSupported,
            playerBackend,
        )
    }

    /** W74 U6：设置页改完 seek 步进后（回播放页时）把新值推给内核，通知栏 / 媒体会话的 ± 命令立即生效 */
    fun syncSeekIncrements() {
        playerHolder.applySeekIncrements()
    }

    private fun readSubtitleAppearance(): SubtitleAppearance =
        SubtitleAppearancePreferences.read(appPreferences)

    // Only ExoPlayer uses the app-side primary subtitle pipeline.
    private fun subtitleSourcesForBackend(item: PlayerItem): List<PlayerSubtitleSource> =
        playerSubtitleSourcesForBackend(
            playerBackend,
            item,
            // W27 侧载字幕：Exo 走自研管线（libass 渲染），mpv 侧返回空清单、由 native sub-add 接管
            sideloadSourcesFor(item.itemId.toString()),
        )

    /** 侧载字幕 → 自研管线的字幕源（序号从 [SideloadedSubtitleStore.INDEX_BASE] 起，避开 Jellyfin 的 0..n） */
    private fun sideloadSourcesFor(mediaId: String): List<PlayerSubtitleSource> =
        sideloadStore.list(mediaId).toSubtitleSources()

    private fun List<SideloadedSubtitle>.toSubtitleSources(): List<PlayerSubtitleSource> =
        mapIndexed { position, record ->
            PlayerSubtitleSource(
                index = SideloadedSubtitleStore.INDEX_BASE + position,
                title = record.displayName,
                language = record.language,
                uri = "file://${record.path}",
                codec = record.codec,
                isExternal = true,
            )
        }

    // Rebuild the media-scoped subtitle pipeline and restore the current runtime selection.
    private fun applySubtitlePipelineForMedia(
        mediaId: String,
        sources: List<PlayerSubtitleSource>,
        capturedSelection: SubtitleSelectionSnapshot? = null,
    ) {
        lastSubtitleRoutingTrace = null
        sideloads = runCatching { sideloadStore.list(mediaId) }.getOrDefault(emptyList())
        subtitleController.reset(
            mediaId = mediaId,
            sources = sources,
            selectionScope = subtitleSelectionScope(mediaId),
            // Imported sideloads are the fallback primary, after scoped restore.
            defaultPrimaryIndex =
                SideloadedSubtitleStore.INDEX_BASE.takeIf {
                    playerBackend != PLAYER_BACKEND_MPV && sideloads.isNotEmpty()
                },
            autoSecondary = playerBackend != PLAYER_BACKEND_MPV,
            capturedSelection = capturedSelection,
        )
        val restored = subtitleController.overlayState.value
        val runtimeSelectionApplied =
            capturedSelection != null &&
                capturedSelection.primaryIndex == restored.primaryIndex &&
                capturedSelection.disabledByUser == restored.disabledByUser
        val mpv =
            if (playerBackend == PLAYER_BACKEND_MPV && runtimeSelectionApplied) {
                player as? MPVPlayer
            } else {
                null
            }
        val primaryIndex = capturedSelection?.primaryIndex
        val sideloadPrimaryIndex = primaryIndex?.takeIf { it >= SideloadedSubtitleStore.INDEX_BASE }
        val primarySideload = sideloadPrimaryIndex?.let { index ->
            val sourceUri = sources.firstOrNull { it.index == index }?.uri ?: return@let null
            sideloads.firstOrNull { record -> "file://${record.path}" == sourceUri }
        }
        if (
            mpv != null &&
                sideloadPrimaryIndex != null &&
                primarySideload != null &&
                mpv.needsSubtitleFile(primarySideload.path)
        ) {
            mpv.addSubtitleFile(
                primarySideload.path,
                select = true,
                sourceIndex = sideloadPrimaryIndex,
            )
        }
        ensureMpvSideloadsInjected()
        applyMpvManualSubtitleSelection()
        if (mpv == null) return
        if (primaryIndex == null) {
            mpv.setSubtitleAutoSelect(false)
            subtitleController.setNativePrimaryActive(false)
            return
        }
        val targetPrimaryIndex = primaryIndex

        fun applyExactPrimary(): Boolean {
            val trackId = mpvTrackIdForSourceIndex(targetPrimaryIndex) ?: return false
            if (mpv.currentSubtitleSelection()?.toIntOrNull() != trackId) {
                mpv.selectSubtitleTrack(trackId)
            }
            subtitleController.syncPrimaryIndex(targetPrimaryIndex)
            subtitleController.setNativePrimaryActive(true)
            return true
        }

        if (applyExactPrimary()) return
        val listener =
            object : Player.Listener {
                override fun onTracksChanged(tracks: Tracks) {
                    if (
                        playerHolder.existingPlayer !== mpv ||
                            mpv.currentMediaItem?.mediaId != mediaId
                    ) {
                        mpv.removeListener(this)
                        return
                    }
                    if (applyExactPrimary()) mpv.removeListener(this)
                }
            }
        mpv.addListener(listener)
        if (applyExactPrimary()) {
            mpv.removeListener(listener)
            return
        }
        viewModelScope.launch {
            try {
                delay(8_000L)
                if (
                    playerHolder.existingPlayer === mpv &&
                        mpv.currentMediaItem?.mediaId == mediaId &&
                        mpvTrackIdForSourceIndex(targetPrimaryIndex) == null
                ) {
                    Timber.w(
                        "mpv 未找到切核前字幕源 index=%d，保留新内核自身选择",
                        targetPrimaryIndex,
                    )
                }
            } finally {
                mpv.removeListener(listener)
            }
        }
    }

    // Scope subtitle memory by server, user and item.
    private fun subtitleSelectionScope(mediaId: String): SubtitleSelectionScope? =
        SubtitleSelectionScope.create(
            serverId = appPreferences.getValue(appPreferences.currentServer),
            userId = jellyfinApi.userId?.toString(),
            itemId = mediaId,
        )

    /** 当前条目的字幕源清单：服务器字幕 + 侧载字幕。mpv 只取次字幕，主字幕仍由 native sid 接管。 */
    private fun pipelineSourcesFor(
        mediaId: String,
        item: PlayerItem?,
    ): List<PlayerSubtitleSource> =
        when {
            playerBackend == PLAYER_BACKEND_MPV ->
                item?.subtitleSources.orEmpty() + sideloadSourcesFor(mediaId)
            item != null -> subtitleSourcesForBackend(item)
            else -> sideloadSourcesFor(mediaId)
        }

    // Idempotently inject pending mpv sideloads on track-list changes.
    private fun ensureMpvSideloadsInjected(tracks: Tracks? = null) {
        if (playerBackend != PLAYER_BACKEND_MPV) return
        if (tracks != null && tracks.groups.isEmpty()) return
        val mpv = player as? MPVPlayer ?: return
        val missing = sideloads.filter { mpv.needsSubtitleFile(it.path) }
        if (missing.isEmpty()) return
        missing.forEach { record ->
            val sourceIndex =
                sideloads
                    .indexOfFirst { it.path == record.path }
                    .takeIf { it >= 0 }
                    ?.plus(SideloadedSubtitleStore.INDEX_BASE)
            mpv.addSubtitleFile(record.path, select = false, sourceIndex = sourceIndex)
        }
        Timber.d(
            "mpv 侧载字幕注入：%d 条（媒体 %s）",
            missing.size,
            player.currentMediaItem?.mediaId,
        )
    }

    /** 当前实际播放条目的媒体 id（优先播放器，退回 uiState） */
    private fun currentPlaybackMediaId(): String? =
        player.currentMediaItem?.mediaId?.takeIf { it.isNotBlank() }
            ?: _uiState.value.currentItemId?.toString()

    /** 当前实际播放条目在 ViewModel 清单里的原始 PlayerItem（队列换集 / 通知回前台都可能取不到） */
    private fun currentPlaybackItem(): PlayerItem? {
        val mediaId = player.currentMediaItem?.mediaId ?: return null
        return items.firstOrNull { it.itemId.toString() == mediaId }
    }

    private fun currentDecodeStage(): PlayerDecodeMode.DecodeStage =
        PlayerDecodeMode.decodeStage(
            backend = playerBackend,
            mode = appPreferences.getValue(appPreferences.playerDecodeMode),
            fallbackStage =
                PlayerDecodeFallback.normalize(
                    appPreferences.getValue(appPreferences.playerDecodeFallbackStage)
                ),
        )

    // Apply auto-selection and subtitle routing in one parameter update.
    private fun applyAutoSelectAndRoute(tracks: Tracks = player.currentTracks) {
        if (player !is ExoPlayer) return
        if (player.currentMediaItem == null) return
        val subtitleState = subtitleController.overlayState.value
        val routing = resolveSubtitleRouting(subtitleState)
        val update = runCatching {
            val parameters =
                trackSelectionEngine.parameters(
                    player.trackSelectionParameters,
                    tracks,
                    subtitlesManaged = routing !is SubtitleRouting.Auto,
                )
            applySubtitleRoutingParameters(parameters, routing, tracks)
        }
            .onFailure { Timber.w(it, "自动选择字幕/音轨失败") }
            .getOrNull()
        nativeSubtitleUnavailableReason = update?.nativeUnavailableReason
        traceSubtitleRouting(routing, subtitleState)
        update?.let { player.trackSelectionParameters = it.parameters }
        publishSubtitlePanelState()
    }

    /** 只调整字幕部分（音轨保持现状）：用户手动选过轨之后走这里 */
    private fun applySubtitleRoutingOnly() {
        if (player !is ExoPlayer) return
        if (player.currentMediaItem == null) return
        val subtitleState = subtitleController.overlayState.value
        val routing = resolveSubtitleRouting(subtitleState)
        val update = runCatching {
            applySubtitleRoutingParameters(
                player.trackSelectionParameters,
                routing,
                player.currentTracks,
            )
        }
            .onFailure { Timber.w(it, "字幕渲染路由失败") }
            .getOrNull()
        nativeSubtitleUnavailableReason = update?.nativeUnavailableReason
        traceSubtitleRouting(routing, subtitleState)
        if (routing !is SubtitleRouting.Auto) {
            update?.let { player.trackSelectionParameters = it.parameters }
        }
        publishSubtitlePanelState()
    }

    private fun traceSubtitleRouting(
        routing: SubtitleRouting,
        state: SubtitleOverlayState,
    ) {
        val route =
            when (routing) {
                SubtitleRouting.Managed -> "managed"
                SubtitleRouting.Off -> "off"
                is SubtitleRouting.Native -> "native"
                SubtitleRouting.Auto -> "auto"
            }
        val selected =
            (routing as? SubtitleRouting.Native)?.source
                ?: state.sources.firstOrNull { it.index == state.primaryIndex }
        val signature =
            listOf(
                    route,
                    state.primaryIndex,
                    state.secondaryIndex,
                    state.primaryManaged,
                    state.primaryLoading,
                    state.primarySwitchIndex,
                    state.primaryRenderFailed,
                    nativeSubtitleUnavailableReason,
                    selected?.index,
                    selected?.codec,
                    selected?.isExternal,
                )
                .joinToString("|")
        if (signature == lastSubtitleRoutingTrace) return
        lastSubtitleRoutingTrace = signature
        Timber.d(
            "字幕渲染路由: route=%s primary=%s secondary=%s managed=%b loading=%b renderFailed=%b unavailable=%s sourceIndex=%s codec=%s external=%s",
            route,
            state.primaryIndex,
            state.secondaryIndex,
            state.primaryManaged,
            state.primaryLoading,
            state.primaryRenderFailed,
            nativeSubtitleUnavailableReason,
            selected?.index,
            selected?.codec,
            selected?.isExternal,
        )
    }

    /** 刷新字幕面板状态：两个内核在这里汇总成同一份 UI 数据 */
    private fun publishSubtitlePanelState(
        state: SubtitleOverlayState = subtitleController.overlayState.value
    ) {
        val delayMs = appPreferences.getValue(appPreferences.playerSubtitleDelayMs)
        val appearance = readSubtitleAppearance()

        if (playerBackend == PLAYER_BACKEND_MPV) {
            val mpv = player as? MPVPlayer
            val currentSid = currentMpvPrimaryTrackId()
            val nativeTracks = nativeSubtitleTracks()
            val sourceIndexBySid = stableMpvSubtitleSourceIndexes(nativeTracks)
            // 用同步 `sid` 反推，避免 track-list 回调前面板仍按旧选中轨过滤次字幕候选。
            val primarySourceIndex = currentSid?.let(sourceIndexBySid::get)
            // 映射不到主字幕源时无法排除同源：只要原生主字幕仍选中，就整体禁用次字幕候选。
            val secondarySelectable = primarySourceIndex != null || currentSid == null
            val pendingSourceIndices = buildSet {
                addAll(mpv?.pendingSubtitleSourceIndices().orEmpty())
                if (mpv == null || !mpv.hasObservedTrackList()) {
                    addAll(state.sources.filter { it.isTextBased }.map { it.index })
                }
                if (mpv != null) {
                    sideloads.forEachIndexed { position, record ->
                        if (mpv.isSubtitleFileAttached(record.path)) {
                            add(SideloadedSubtitleStore.INDEX_BASE + position)
                        }
                    }
                }
            }
            val tracks =
                buildMpvSubtitleOptions(
                    nativeTracks = nativeTracks,
                    sources = state.sources,
                    currentSid = currentSid,
                    secondaryIndex = state.secondaryIndex,
                    secondarySelectable = secondarySelectable,
                    pendingSourceIndices = pendingSourceIndices,
                    failedSourceIndices = mpv?.failedSubtitleSourceIndices().orEmpty(),
                )
            val primarySource = subtitleSource(primarySourceIndex, state.sources)
            val secondarySource = subtitleSource(state.secondaryIndex, state.sources)
            val swapBlockedReason =
                when {
                    currentSid == null -> SubtitleSwapBlock.NoPrimary
                    primarySource?.isTextBased != true -> SubtitleSwapBlock.PrimaryNativeOnly
                    state.secondaryIndex == null -> SubtitleSwapBlock.NoSecondary
                    secondarySource?.isTextBased != true -> SubtitleSwapBlock.SecondaryNativeOnly
                    state.secondaryIndex == primarySourceIndex -> SubtitleSwapBlock.SameTrack
                    mpvTrackIdForSourceIndex(state.secondaryIndex) == null ->
                        SubtitleSwapBlock.SecondaryNativeOnly
                    else -> null
                }
            _subtitlePanelState.value =
                SubtitlePanelState(
                    tracks = tracks,
                    delayMs = delayMs,
                    appearance = appearance,
                    managed = false,
                    controllable = tracks.isNotEmpty(),
                    loading = state.loading,
                    secondaryAssignmentBlocked = !secondarySelectable,
                    secondaryUnavailableReason = state.secondaryUnavailableReason,
                    primarySwitchFailure = state.primarySwitchFailure,
                    swapBlockedReason = swapBlockedReason,
                    assSecondaryHint = secondarySource.isAssSecondary(),
                )
            return
        }

        val primarySource = subtitleSource(state.primaryIndex, state.sources)
        val secondarySource = subtitleSource(state.secondaryIndex, state.sources)
        val swapBlockedReason =
            when {
                primarySource == null -> SubtitleSwapBlock.NoPrimary
                !primarySource.isTextBased -> SubtitleSwapBlock.PrimaryNativeOnly
                secondarySource == null -> SubtitleSwapBlock.NoSecondary
                !secondarySource.isTextBased -> SubtitleSwapBlock.SecondaryNativeOnly
                primarySource.index == secondarySource.index -> SubtitleSwapBlock.SameTrack
                else -> null
            }
        _subtitlePanelState.value =
            SubtitlePanelState(
                tracks = buildExoSubtitleOptions(state),
                delayMs = delayMs,
                appearance = appearance,
                managed = state.primaryManaged,
                controllable = state.sources.any { it.isTextBased },
                loading = state.loading,
                primaryUnavailableReason = nativeSubtitleUnavailableReason,
                secondaryUnavailableReason = state.secondaryUnavailableReason,
                primarySwitchFailure = state.primarySwitchFailure,
                swapBlockedReason = swapBlockedReason,
                assSecondaryHint = secondarySource.isAssSecondary(),
                // VIDEO-11：ASS/SSA 与图形字幕在 Exo 路径能力有限，面板顶部给可切换 mpv 的非阻断提示。
                mpvSuggestedForPrimary =
                    primarySource?.let { isMpvPreferredSubtitleCodec(it.codec) } == true,
            )
    }

    private fun subtitleSource(
        index: Int?,
        sources: List<PlayerSubtitleSource> = subtitleController.overlayState.value.sources,
    ): PlayerSubtitleSource? = index?.let { value -> sources.firstOrNull { it.index == value } }

    private fun PlayerSubtitleSource?.isAssSecondary(): Boolean {
        if (this?.isTextBased != true) return false
        return codec.lowercase() in setOf("ass", "ssa")
    }

    /** mpv 字幕轨列表：sid 只负责动作，源身份来自 external-filename / ff-index。 */
    private fun nativeSubtitleTracks(): List<NativeSubtitleTrackUi> {
        val mpv = player as? MPVPlayer ?: return fallbackNativeSubtitleTracks()
        val groupsBySid =
            player.currentTracks.groups
                .filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
                .mapNotNull { group ->
                    val format = group.mediaTrackGroup.getFormat(0)
                    format.id?.toIntOrNull()?.let { it to (group to format) }
                }
                .toMap()
        val entries = mpv.subtitleTrackEntries()
        if (entries.isEmpty()) return fallbackNativeSubtitleTracks()
        return entries.mapNotNull { entry ->
            val (group, format) = groupsBySid[entry.id] ?: return@mapNotNull null
            val sourceIndex = mpv.subtitleSourceIndexForTrack(entry.id)
            if (
                sourceIndex != null &&
                    sourceIndex >= SideloadedSubtitleStore.INDEX_BASE &&
                    sideloads.none { mpv.subtitleTrackIdForPath(it.path) == entry.id }
            )
                return@mapNotNull null
            NativeSubtitleTrackUi(
                id = entry.id,
                sourceIndex = sourceIndex,
                label =
                    entry.title?.takeIf { it.isNotBlank() }
                        ?: format.label?.takeIf { it.isNotBlank() }
                        ?: format.language?.takeIf { it.isNotBlank() }
                        ?: application.getString(R.string.player_subtitle_track_fallback, entry.id),
                language = entry.language ?: format.language.orEmpty(),
                codec =
                    entry.codec?.takeIf { it.isNotBlank() }
                        ?: format.codecs?.takeIf { it.isNotBlank() }
                        ?: format.sampleMimeType?.takeIf {
                            it.isNotBlank() && !it.endsWith("/null")
                        }
                        ?: "",
                selected = group.isSelected,
                sideloaded = sourceIndex?.let { it >= SideloadedSubtitleStore.INDEX_BASE } == true,
            )
        }
    }

    private fun fallbackNativeSubtitleTracks(): List<NativeSubtitleTrackUi> =
        player.currentTracks.groups
            .filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
            .mapNotNull { group ->
                val format = group.mediaTrackGroup.getFormat(0)
                val id = format.id?.toIntOrNull() ?: return@mapNotNull null
                NativeSubtitleTrackUi(
                    id = id,
                    sourceIndex = null,
                    label =
                        format.label?.takeIf { it.isNotBlank() }
                            ?: format.language?.takeIf { it.isNotBlank() }
                            ?: application.getString(R.string.player_subtitle_track_fallback, id),
                    language = format.language.orEmpty(),
                    codec = format.codecs.orEmpty(),
                    selected = group.isSelected,
                    sideloaded = false,
                )
            }

    /** mpv 原生 track id → Jellyfin 字幕源序号；只接受 external-filename / ff-index 的稳定映射。 */
    private fun sourceIndexForMpvSubtitleId(id: Int?): Int? {
        if (id == null) return null
        return stableMpvSubtitleSourceIndexes(nativeSubtitleTracks())[id]
    }

    /** 次字幕源序号 → mpv 原生 sid。 */
    private fun mpvTrackIdForSourceIndex(sourceIndex: Int): Int? {
        return stableMpvSubtitleSourceIndexes(nativeSubtitleTracks())
            .entries
            .singleOrNull { it.value == sourceIndex }
            ?.key
    }

    // Prefer the synchronous mpv sid; fall back to the selected native track snapshot.
    private fun currentMpvPrimaryTrackId(): Int? {
        val raw = (player as? MPVPlayer)?.currentSubtitleSelection()
        raw?.toIntOrNull()?.let {
            return it
        }
        if (raw.equals("no", ignoreCase = true)) return null
        return nativeSubtitleTracks().firstOrNull { it.selected }?.id
    }

    private fun currentMpvPrimarySourceIndex(): Int? =
        currentMpvPrimaryTrackId()?.let { sourceIndexForMpvSubtitleId(it) }

    // Reapply the current item's manual mpv subtitle selection after track discovery.
    private fun applyMpvManualSubtitleSelection() {
        val mpv = player as? MPVPlayer ?: return
        if (!subtitleController.hasManualSelectionForCurrentItem()) return
        val selection = subtitleController.currentManualSelection() ?: return
        if (selection.scope.itemId != currentPlaybackMediaId()) return
        if (selection.primaryIndex == ScopedSubtitleSelection.NO_INDEX) {
            if (currentMpvPrimaryTrackId() != null) {
                mpv.setSubtitleAutoSelect(false)
            }
            subtitleController.setNativePrimaryActive(false)
            return
        }
        val trackId = mpvTrackIdForSourceIndex(selection.primaryIndex) ?: return
        if (currentMpvPrimaryTrackId() != trackId) {
            mpv.selectSubtitleTrack(trackId)
        }
        subtitleController.syncPrimaryIndex(selection.primaryIndex)
        subtitleController.setNativePrimaryActive(true)
    }

    // Load primary mpv text only for dual subtitles and fail closed on unmapped tracks.
    private fun ensureMpvPrimaryContent(state: SubtitleOverlayState) {
        if (player !is MPVPlayer) return
        val nativePrimaryActive = currentMpvPrimaryActive()
        subtitleController.setNativePrimaryActive(nativePrimaryActive)
        if (!state.secondaryManaged) return
        val primarySourceIndex = currentMpvPrimarySourceIndex()
        if (primarySourceIndex == null) {
            subtitleController.syncPrimaryIndex(null)
            if (nativePrimaryActive) {
                // 映射不到主字幕源就无法判断主 / 次是否同源：保留原生主字幕，关闭次字幕，
                // 绝不把同一句同时交给原生主字幕和 Compose 次字幕。
                subtitleController.suppressSecondaryForSafety()
            }
            return
        }
        if (state.primaryIndex != primarySourceIndex) {
            subtitleController.syncPrimaryIndex(primarySourceIndex)
        }
        subtitleController.ensurePrimaryContentAvailable()
    }

    /** mpv 当前是否有选中的原生字幕轨（与能否映射到 Jellyfin 源无关）。 */
    private fun currentMpvPrimaryActive(): Boolean = currentMpvPrimaryTrackId() != null

    // ---------- 音轨面板：延迟 + 轨道描述（§1.2） ----------

    /** 选音轨；复用换轨逻辑（会记住所选语言，跨视频沿用） */
    fun selectAudioTrack(index: Int) {
        switchToTrack(C.TRACK_TYPE_AUDIO, index)
        publishAudioPanelState()
    }

    /** 音轨延迟 ±0.05s；ExoPlayer 与 mpv 都即时生效 */
    fun adjustAudioDelay(deltaMs: Long) {
        val current = appPreferences.getValue(appPreferences.playerAudioDelayMs)
        val next =
            (current + deltaMs).coerceIn(
                -AudioDelayProcessor.MAX_DELAY_MS,
                AudioDelayProcessor.MAX_DELAY_MS,
            )
        setAudioDelay(next)
    }

    /** 音轨延迟归零 */
    fun resetAudioDelay() {
        setAudioDelay(0L)
    }

    private fun setAudioDelay(delayMs: Long) {
        appPreferences.setValue(appPreferences.playerAudioDelayMs, delayMs)
        playerHolder.setAudioDelay(delayMs)
        publishAudioPanelState()
    }

    /** 刷新音轨面板：两个内核汇总成同一份 UI 数据 */
    private fun publishAudioPanelState() {
        val options =
            player.currentTracks.groups
                .filter { it.type == C.TRACK_TYPE_AUDIO && it.isSupported }
                .mapIndexed { index, group ->
                    val format =
                        (0 until group.length)
                            .firstOrNull { group.isTrackSelected(it) }
                            ?.let { group.getTrackFormat(it) } ?: group.mediaTrackGroup.getFormat(0)
                    AudioOption(
                        id = index,
                        label = audioTrackLabel(format, index),
                        caption = audioTrackCaption(format),
                        selected = group.isSelected,
                    )
                }
        _audioPanelState.value =
            AudioPanelState(
                options = options,
                delayMs = appPreferences.getValue(appPreferences.playerAudioDelayMs),
            )
    }

    private fun audioTrackLabel(
        format: Format,
        index: Int,
    ): String =
        format.label?.takeIf { it.isNotBlank() }
            ?: format.language?.takeIf { it.isNotBlank() }?.let { languageDisplayName(it) }
            ?: application.getString(R.string.player_audio_track_index, index + 1)

    /** 轨道描述：编码 · 声道 · 码率（没有码率就显示采样率） */
    private fun audioTrackCaption(format: Format): String {
        val parts = mutableListOf<String>()
        audioCodecLabel(format)?.let { parts += it }
        if (format.channelCount > 0) {
            parts += application.getString(R.string.player_audio_channels, format.channelCount)
        }
        when {
            format.bitrate > 0 ->
                parts += application.getString(R.string.player_audio_bitrate, format.bitrate / 1000)
            format.sampleRate > 0 ->
                parts +=
                    application.getString(
                        R.string.player_audio_sample_rate,
                        format.sampleRate / 1000,
                    )
        }
        return parts.joinToString(" · ")
    }

    /** 音频编码短名：面板里要能一眼看懂 */
    private fun audioCodecLabel(format: Format): String? {
        val mime = format.sampleMimeType.orEmpty()
        val codecs = format.codecs.orEmpty()
        return when {
            mime.contains("eac3", ignoreCase = true) ||
                codecs.startsWith("ec-3", ignoreCase = true) -> "E-AC-3"
            mime.contains("ac3", ignoreCase = true) ||
                codecs.startsWith("ac-3", ignoreCase = true) -> "AC-3"
            mime.contains("opus", ignoreCase = true) -> "Opus"
            mime.contains("aac", ignoreCase = true) ||
                codecs.startsWith("mp4a", ignoreCase = true) -> "AAC"
            mime.contains("flac", ignoreCase = true) -> "FLAC"
            mime.contains("mpeg", ignoreCase = true) ||
                codecs.startsWith("mp3", ignoreCase = true) -> "MP3"
            mime.contains("truehd", ignoreCase = true) -> "TrueHD"
            mime.contains("dts", ignoreCase = true) -> "DTS"
            mime.contains("pcm", ignoreCase = true) -> "PCM"
            codecs.isNotBlank() -> codecs.uppercase()
            else -> null
        }
    }

    /** 语言标签转可读名（jpn → 日语）；识别不出来就原样显示 */
    private fun languageDisplayName(tag: String): String =
        runCatching { Locale.forLanguageTag(tag).getDisplayLanguage(Locale.getDefault()) }
            .getOrNull()
            ?.takeIf { it.isNotBlank() && !it.equals(tag, ignoreCase = true) } ?: tag

    fun switchToTrack(trackType: @C.TrackType Int, index: Int) {
        // 用户手动选择后，本次播放不再自动改轨；同时把语言记为首选，供后续视频沿用
        manualTrackSelectionMediaId = player.currentMediaItem?.mediaId

        // Index -1 equals disable track
        if (index == -1) {
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .clearOverridesOfType(trackType)
                    .setTrackTypeDisabled(trackType, true)
                    .build()
        } else {
            val group =
                player.currentTracks.groups.filter { it.type == trackType && it.isSupported }[index]
            trackSelectionEngine.rememberSelectedLanguage(
                trackType,
                group.mediaTrackGroup.getFormat(0),
            )
            player.trackSelectionParameters =
                player.trackSelectionParameters
                    .buildUpon()
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, 0))
                    .setTrackTypeDisabled(trackType, false)
                    .build()
        }
    }

    fun selectSpeed(speed: Float) {
        player.setPlaybackSpeed(speed)
        playbackSpeed = speed
    }

    fun consumeProgressFallback(requestToken: String): PlaybackProgressFallbackHandoff? {
        if (explicitExitController.isExited) return null
        refreshPlaybackSession()
        val active = playerHolder.existingPlayer ?: return null
        val mediaItem = active.currentMediaItem ?: return null
        val sessionKey = currentPlaybackSessionKey(active, mediaItem) ?: return null
        val itemKind = currentPlaybackItemKind()
        if (itemKind == null) {
            watchdog.cancelFallback()
            return null
        }
        val playWhenReadyIntent =
            if (startupStateMachine.startupInProgress) playWhenReady else active.playWhenReady
        val request =
            watchdog.consumeFallback(
                requestToken = requestToken,
                snapshot = progressFallbackSnapshot(mediaItem, sessionKey),
                playWhenReady = playWhenReadyIntent,
                terminal = sessionOwner.playbackSessionState.terminal,
            ) ?: return null
        return PlaybackProgressFallbackHandoff(
            itemId = request.mediaIdentity.itemId,
            itemKind = itemKind,
            mediaSourceId = request.mediaIdentity.mediaSourceId,
            positionMs = request.positionMs,
        )
    }

    fun cancelProgressFallback() {
        watchdog.cancelFallback()
    }

    fun retryPlayback(terminalToken: String) {
        if (!playerAccess.isOpen()) return
        val terminal = sessionOwner.playbackSessionState.terminal
        if (terminal?.token != terminalToken || sessionOwner.playbackSessionState.retryConsumed) {
            Timber.d("Ignoring stale playback retry terminal=%s", terminalToken)
            return
        }
        val active = playerAccess.existingPlayer()
        val currentKey = currentPlaybackSessionKey(active, active?.currentMediaItem)
        if (
            !PlaybackSessionRules.retrySourceIsCurrent(
                sessionOwner.playbackSessionState,
                currentKey,
            )
        ) {
            return refreshPlaybackSession()
        }
        val consumed =
            PlaybackSessionRules.consumeRetry(sessionOwner.playbackSessionState, terminalToken)
                ?: return
        sessionOwner.updatePlaybackSessionState(consumed)
        automaticSourceReopenBudget.reset()
        Timber.d(
            "Retrying playback terminal=%s backend=$playerBackend from position=%d",
            terminalToken,
            terminal.positionMs,
        )
        retryPlaybackAt(terminal.positionMs, terminal.positionSource)
    }

    fun retryPlayerError() {
        cancelDeferredExoNetworkRetry()
        lastExoDirectReopen = null
        lastNetworkErrorMediaId = null
        automaticSourceReopenBudget.reset()
        // 2.0.3-A Bug 11：用户显式重试 = 重新给内核切换兜底一次机会
        playerHolder.backendSwitchCircuitBreaker.reset()
        val playerError = errorPolicy.current
        val failedSeek = networkSeekFailure?.takeIf { it.first === playerError }?.second
        val player = playerAccess.existingPlayer()
        val retryDuringSeek =
            player is ExoPlayer &&
                playerError != null &&
                player.playerError?.let(::isNetworkOrSourceError) == true &&
                seekSink.ownedSeekTargetMs(player) != null
        if (retryDuringSeek || (failedSeek != null && seekSink.state == failedSeek)) {
            if (player != null && seekSink.retryOwnedFailedSeek(player)) {
                networkSeekFailure = null
                errorPolicy.clear()
                publishPlayerError()
                refreshPlaybackSession()
                return
            }
            if (retryDuringSeek && seekSink.seekOwnsBuffering) {
                // Prepare the idle engine without replacing the seek sink's newer target.
                retryPlaybackAt(0L, activePlayer = player, resume = player.playWhenReady)
                return
            }
        }
        val sourceIntent =
            sessionOwner.failedSourceIntent?.takeIf {
                playerError?.codeName == PLAYER_ERROR_SOURCE_RESOLUTION_FAILED ||
                    playerError?.codeName == PLAYER_ERROR_STARTUP_SOURCE_FAILED ||
                    (playerError?.codeName == PLAYER_ERROR_BACKEND_SWITCH_FAILED &&
                        existingPlayer == null)
            }
        if (sourceIntent != null) {
            if (explicitExitController.isExited) return
            initializePlayer(
                itemId = sourceIntent.itemId,
                itemKind = sourceIntent.itemKind,
                startFromBeginning = sourceIntent.startFromBeginning,
                startPositionMs = sourceIntent.startPositionMs,
                playbackSessionId = sourceIntent.playbackSessionId,
                queueEntries = sourceIntent.queueEntries,
                preferredMediaSourceId = sourceIntent.preferredMediaSourceId,
                sourceIntentId = sourceIntent.sourceIntentId,
            )
            return
        }
        playerAccess.withExistingPlayer { activePlayer ->
            Timber.d("Retrying player error on backend=$playerBackend")
            retryPlaybackAt(
                position = currentResumePositionMs(activePlayer),
                activePlayer = activePlayer,
            )
        }
    }

    private fun retryPlaybackAt(
        position: Long,
        positionSource: PlaybackRetryPositionSource? = null,
        activePlayer: Player? = playerAccess.existingPlayer(),
        resume: Boolean = true,
        progressRequest: PlayerProgressRecoveryRequest? = null,
    ) {
        if (!playerAccess.isOpen()) return
        val active = activePlayer ?: return
        cancelDeferredExoNetworkRetry()
        errorPolicy.clear()
        publishPlayerError()
        // prepare() 可能把内核的条目上下文重置到 0 号条（mpv）；重试必须带上出错条目的序号。
        // 序号在 prepare() 之前取：它描述的是报错时的那一集，不是 prepare 之后的。
        val mediaItemIndex = active.currentMediaItemIndex
        val mpv = active as? MPVPlayer
        val ownedProgressRequest = progressRequest?.takeIf {
            mpv != null &&
                positionSource != PlaybackRetryPositionSource.USER_SEEK_TARGET_NEW_REQUEST
        }
        val sourceBeforePrepare = ownedProgressRequest?.let {
            active.currentMediaItem?.let(::seekMediaIdentityFromItem)
        }
        val generation = sessionOwner.playbackSnapshots.generation
        // mpv's synchronous BUFFERING callback sees the reset epoch and playWhenReady=false.
        // Sample the completed retry, once the same-source reopen and playback intent are in place.
        preparingProgressRetry = sourceBeforePrepare != null
        try {
            active.prepare()
            if (position > 0L) {
                if (positionSource == PlaybackRetryPositionSource.USER_SEEK_TARGET_NEW_REQUEST) {
                    seekSink.requestProgressRecoverySeek(position)
                } else {
                    active.seekTo(mediaItemIndex, position)
                }
            }
            if (resume) active.play() else active.pause()
        } finally {
            preparingProgressRetry = false
        }
        if (
            sourceBeforePrepare != null &&
                mpv != null &&
                ownedProgressRequest != null &&
                watchdog.isRecoveryCurrent(ownedProgressRequest) &&
                playerAccess.existingPlayer() === mpv &&
                sessionOwner.playbackSnapshots.generation == generation &&
                mpv.currentMediaItem?.let(::seekMediaIdentityFromItem) == sourceBeforePrepare
        ) {
            reopenedProgressSource =
                ReopenedProgressSource(
                    player = mpv,
                    engineSessionKey =
                        playbackSessionKeyFor(
                            sourceBeforePrepare,
                            generation,
                            mpv.currentSourceEpoch(),
                        ),
                    recoverySessionKey = ownedProgressRequest.sessionKey,
                )
        }
        refreshPlaybackSession()
    }

    private fun currentResumePositionMs(activePlayer: Player): Long {
        if (!playerAccess.isOpen()) return 0L
        refreshPlaybackSession()
        if (!playerAccess.isOpen()) return 0L
        (activePlayer as? MPVPlayer)?.pendingRecoverySeekMs()?.let {
            return it
        }
        val livePosition =
            confirmedPosition(activePlayer)
                ?: sessionOwner.playbackSessionState.lastEnginePositionMs
                ?: C.TIME_UNSET
        if (livePosition > 0L) return livePosition
        val mediaId =
            activePlayer.currentMediaItem?.mediaId?.let { raw ->
                runCatching { UUID.fromString(raw) }.getOrNull()
            }
        val mediaSourceId =
            activePlayer.currentMediaItem
                ?.mediaMetadata
                ?.extras
                ?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
        return if (
            mediaId != null &&
                mediaId == lastProgressItemId &&
                mediaSourceId == lastProgressMediaSourceId
        ) {
            lastProgressPositionMs
        } else {
            0L
        }
    }

    /**
     * 切换内核（设置面板 / 快捷键的唯一入口）：走 W4-T3a-2 的原地切换管线。
     *
     * 偏好由管线在**成功之后**写入（见 [switchBackendInPlace]），不再单独暴露写偏好的 setter—— 活动实例存在时改偏好会让 `PlayerHolder`
     * 立刻按新偏好重建空实例。
     */
    suspend fun switchBackend(): BackendSwitchResult {
        val next =
            if (playerBackend == PLAYER_BACKEND_MPV) PLAYER_BACKEND_EXOPLAYER
            else PLAYER_BACKEND_MPV
        return switchBackendInPlace(next)
    }

    /** 手动切换：成功后写默认内核；未显式改变设置时，新的播放尝试仍按偏好取内核。 */
    suspend fun switchBackendInPlace(
        target: String,
        positionOverrideMs: Long? = null,
        sessionOnly: Boolean = false,
        onEngineInstalled: ((Player) -> Unit)? = null,
    ): BackendSwitchResult =
        performBackendSwitch(
                target = target,
                positionOverrideMs = positionOverrideMs,
                onEngineInstalled = onEngineInstalled,
                sessionOnly = sessionOnly,
            )
            .result

    private data class BackendSwitchExecution(
        val result: BackendSwitchResult,
        val snapshot: EngineSwitchSnapshot?,
    )

    /**
     * 手动与自动共用的原地切换管线。
     *
     * 快照必须在替换实例前采集，自动路径只在当前播放会话内覆盖内核；只有手动路径在成功后写偏好。
     */
    private suspend fun performBackendSwitch(
        target: String,
        positionOverrideMs: Long?,
        onEngineInstalled: ((Player) -> Unit)?,
        sessionOnly: Boolean,
        forceSoftwareDecode: Boolean = false,
    ): BackendSwitchExecution {
        if (target != PLAYER_BACKEND_EXOPLAYER && target != PLAYER_BACKEND_MPV) {
            return BackendSwitchExecution(
                BackendSwitchResult.Failure("unknown-backend", keptPreviousBackend = true),
                snapshot = null,
            )
        }
        if (!playerAccess.isOpen()) {
            return BackendSwitchExecution(
                BackendSwitchResult.Failure("player-closed", keptPreviousBackend = true),
                snapshot = null,
            )
        }
        val activePlayer =
            playerAccess.existingPlayer()
                ?: return BackendSwitchExecution(
                    BackendSwitchResult.Failure(
                        "no-active-player",
                        keptPreviousBackend = false,
                    ),
                    snapshot = null,
                )
        if (playerBackend == target && playerHolder.currentEngine != null) {
            if (!sessionOnly) {
                appPreferences.setValue(appPreferences.playerBackend, target)
                playerHolder.clearSessionOnlyBackend()
            }
            return BackendSwitchExecution(BackendSwitchResult.Success(target), snapshot = null)
        }

        val snapshot = captureEngineSwitchSnapshot(activePlayer, positionOverrideMs)
        val interruptedRetry = cancelDeferredExoNetworkRetry()
        lastExoDirectReopen = null
        Timber.i(
            "原地切换内核：%s -> %s，位置 %d ms，播放态=%s，音轨=%s，字幕轨=%s",
            playerBackend,
            target,
            snapshot.positionMs,
            snapshot.isPlaying,
            snapshot.audioTrack?.language ?: snapshot.audioTrack?.title,
            snapshot.subtitleTrack?.language ?: snapshot.subtitleTrack?.title,
        )
        val outcome =
            try {
                playerHolder.switchBackendInPlace(
                    target = target,
                    snapshot = snapshot,
                    onEngineInstalled = onEngineInstalled,
                    sessionOnly = sessionOnly,
                    forceSoftwareDecode = forceSoftwareDecode,
                )
            } catch (cancellation: CancellationException) {
                interruptedRetry?.publishInterruptedError()
                throw cancellation
            }
        return when (outcome) {
            is EngineSwitchOutcome.Success -> {
                if (!sessionOnly) {
                    appPreferences.setValue(appPreferences.playerBackend, target)
                }
                rebindAfterBackendSwitch(activePlayer, snapshot)
                Timber.i("原地切换内核成功：%s sessionOnly=%s", target, sessionOnly)
                BackendSwitchExecution(BackendSwitchResult.Success(target), snapshot)
            }
            is EngineSwitchOutcome.Failure -> {
                Timber.w(
                    outcome.cause,
                    "原地切换内核失败：%s（reason=%s rolledBack=%s）",
                    target,
                    outcome.reason,
                    outcome.rolledBack,
                )
                if (outcome.rolledBack) rebindAfterBackendSwitch(activePlayer, snapshot)
                interruptedRetry?.publishInterruptedError()
                BackendSwitchExecution(
                    BackendSwitchResult.Failure(outcome.reason, outcome.rolledBack),
                    snapshot,
                )
            }
        }
    }

    /**
     * 自动解码回退的正式入口。
     *
     * 只消费当前条目的一条待处理请求；切换完成后继续观察目标内核，直到确认首帧 + 实际推进 （或暂停态首帧 + 稳定暂停）、超时、报错或条目已切换。自动切换不写默认内核偏好。
     */
    suspend fun recoverAutomatically(
        requestToken: String,
        onEngineInstalled: (Player) -> Unit,
    ): AutomaticPlaybackRecoveryResult {
        if (!playerAccess.isOpen()) {
            return AutomaticPlaybackRecoveryResult.Failed(
                AutomaticPlaybackRecoveryFailure.PLAYER_CLOSED
            )
        }
        val active =
            playerAccess.existingPlayer()
                ?: return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.PLAYER_CLOSED
                )
        val mediaItem =
            active.currentMediaItem
                ?: return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                    cancelledForItemChange = true,
                )
        val itemId =
            mediaItem.mediaId.let { raw -> runCatching { UUID.fromString(raw) }.getOrNull() }
                ?: return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                    cancelledForItemChange = true,
                )
        val mediaSourceId =
            mediaItem.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
                ?: return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                    cancelledForItemChange = true,
                )
        val identity = PlaybackMediaIdentity(itemId, mediaSourceId)
        val request =
            automaticDecodeFallbackGate.consume(requestToken, identity, autoFallbackEnabled = true)
                ?: return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                    cancelledForItemChange = true,
                )
        if (!appPreferences.getValue(appPreferences.playerAutoFallback)) {
            reportBackendSwitchFailure()
            return AutomaticPlaybackRecoveryResult.Failed(AutomaticPlaybackRecoveryFailure.DISABLED)
        }
        if (playerBackend == request.targetBackend) {
            return AutomaticPlaybackRecoveryResult.Failed(
                AutomaticPlaybackRecoveryFailure.STALE_REQUEST
            )
        }

        activeAutomaticRecovery = request
        activeAutomaticSourceBackend = playerBackend
        var installedPlayer: Player? = null
        var targetFrameCount = 0L
        val frameListener =
            object : Player.Listener {
                override fun onRenderedFirstFrame() {
                    targetFrameCount++
                }
            }
        try {
            val switch =
                performBackendSwitch(
                    target = request.targetBackend,
                    positionOverrideMs = request.targetPositionMs,
                    onEngineInstalled = { installed ->
                        installedPlayer = installed
                        // A fast source may render its only first-frame callback during prepare.
                        installed.addListener(frameListener)
                        onEngineInstalled(installed)
                    },
                    sessionOnly = true,
                    forceSoftwareDecode = true,
                )
            if (activeAutomaticRecovery != request) {
                return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST
                )
            }
            if (switch.result !is BackendSwitchResult.Success) {
                publishAutomaticRecoveryFailureOnce()
                return AutomaticPlaybackRecoveryResult.Failed(
                    AutomaticPlaybackRecoveryFailure.SWITCH_FAILED
                )
            }

            val snapshot =
                switch.snapshot
                    ?: return AutomaticPlaybackRecoveryResult.Failed(
                        AutomaticPlaybackRecoveryFailure.SWITCH_FAILED
                    )
            val tracker =
                AutomaticPlaybackRecoveryTracker(
                    request = request,
                    playWhenReady = snapshot.isPlaying,
                    firstFrameBaseline = 0L,
                    startedAtMs = SystemClock.elapsedRealtime(),
                )

            while (true) {
                delay(AUTOMATIC_RECOVERY_SAMPLE_INTERVAL_MS)
                if (!playerAccess.isOpen()) {
                    return AutomaticPlaybackRecoveryResult.Failed(
                        AutomaticPlaybackRecoveryFailure.PLAYER_CLOSED
                    )
                }
                val current = playerAccess.existingPlayer()
                if (current == null) {
                    return AutomaticPlaybackRecoveryResult.Failed(
                        AutomaticPlaybackRecoveryFailure.PLAYER_CLOSED
                    )
                }
                if (current !== installedPlayer || activeAutomaticRecovery != request) {
                    return AutomaticPlaybackRecoveryResult.Failed(
                        AutomaticPlaybackRecoveryFailure.STALE_REQUEST
                    )
                }
                val currentItem = current.currentMediaItem
                val currentItemId =
                    currentItem?.mediaId?.let { raw ->
                        runCatching { UUID.fromString(raw) }.getOrNull()
                    }
                val currentSourceId =
                    currentItem?.mediaMetadata?.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID)
                val enginePositionMs =
                    if (current is MPVPlayer && !snapshot.isPlaying)
                        current.confirmedPausedPosition()
                    else confirmedPosition(current)
                val observation =
                    AutomaticPlaybackRecoveryObservation(
                        itemId =
                            currentItemId
                                ?: return AutomaticPlaybackRecoveryResult.Failed(
                                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                                    cancelledForItemChange = true,
                                ),
                        mediaSourceId =
                            currentSourceId
                                ?: return AutomaticPlaybackRecoveryResult.Failed(
                                    AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                                    cancelledForItemChange = true,
                                ),
                        backend = playerBackend,
                        enginePositionMs = enginePositionMs,
                        playWhenReady = current.playWhenReady,
                        isReady = current.playbackState == Player.STATE_READY,
                        isBuffering = current.playbackState == Player.STATE_BUFFERING,
                        firstFrameCount = targetFrameCount,
                        hasPlayerError = errorPolicy.current != null,
                    )
                when (tracker.observe(observation, SystemClock.elapsedRealtime())) {
                    AutomaticPlaybackRecoveryDecision.WAITING -> Unit
                    AutomaticPlaybackRecoveryDecision.CONFIRMED -> {
                        return AutomaticPlaybackRecoveryResult.Confirmed(
                            backend = request.targetBackend,
                            itemId = request.itemId,
                            mediaSourceId = request.mediaSourceId,
                            targetPositionMs = request.targetPositionMs,
                            confirmedPositionMs = requireNotNull(enginePositionMs),
                            paused = !snapshot.isPlaying,
                        )
                    }
                    AutomaticPlaybackRecoveryDecision.STALE -> {
                        return AutomaticPlaybackRecoveryResult.Failed(
                            AutomaticPlaybackRecoveryFailure.STALE_REQUEST,
                            cancelledForItemChange = true,
                        )
                    }
                    AutomaticPlaybackRecoveryDecision.INTERRUPTED -> {
                        return AutomaticPlaybackRecoveryResult.Failed(
                            AutomaticPlaybackRecoveryFailure.USER_INTERRUPTED
                        )
                    }
                    AutomaticPlaybackRecoveryDecision.FAILED -> {
                        publishAutomaticRecoveryFailureOnce()
                        return AutomaticPlaybackRecoveryResult.Failed(
                            AutomaticPlaybackRecoveryFailure.PLAYBACK_ERROR
                        )
                    }
                    AutomaticPlaybackRecoveryDecision.TIMED_OUT -> {
                        publishAutomaticRecoveryFailureOnce()
                        return AutomaticPlaybackRecoveryResult.Failed(
                            AutomaticPlaybackRecoveryFailure.CONFIRMATION_TIMEOUT
                        )
                    }
                }
            }
            error("automatic recovery observation ended without a terminal result")
        } finally {
            installedPlayer?.removeListener(frameListener)
            if (activeAutomaticRecovery?.token == request.token) {
                activeAutomaticRecovery = null
                activeAutomaticSourceBackend = null
            }
        }
    }

    private fun publishAutomaticRecoveryFailureOnce() {
        if (!playerAccess.isOpen()) return
        if (errorPolicy.onPlaybackProgressExhausted(canSwitchBackend = true) == null) return
        publishPlayerError()
        refreshPlaybackSession()
    }

    /** 切换前快照（设计定稿 §2 的八项）：位置 / 播放态 / 倍速 / 轨道 / 字幕延迟 / 音频延迟 / 字幕样式 / 比例 + 循环。 */
    private fun captureEngineSwitchSnapshot(
        activePlayer: Player,
        positionOverrideMs: Long?,
    ): EngineSwitchSnapshot {
        val engine = playerHolder.currentEngine
        val appearance = readSubtitleAppearance()
        val subtitleState = subtitleController.overlayState.value
        val primarySubtitleSource =
            subtitleState.primaryIndex?.let { index ->
                subtitleState.sources.firstOrNull { it.index == index }
            }
        val secondarySubtitleSource =
            subtitleState.secondaryIndex?.let { index ->
                subtitleState.sources.firstOrNull { it.index == index }
            }
        return EngineSwitchSnapshot(
            positionMs =
                backendSwitchPosition(
                    activePlayer,
                    positionOverrideMs,
                    _uiState.value.playbackSession.lastConfirmedPositionMs,
                ),
            isPlaying =
                activePlayer.playWhenReady && activePlayer.playbackState != Player.STATE_ENDED,
            playbackRate = activePlayer.playbackParameters.speed,
            repeatMode = activePlayer.repeatMode,
            resizeMode = appPreferences.getValue(appPreferences.playerResizeMode),
            subtitleDelayMs = engine?.getSubtitleDelay() ?: subtitleState.delayMs,
            audioDelayMs =
                engine?.getAudioDelay()
                    ?: appPreferences.getValue(appPreferences.playerAudioDelayMs),
            subtitleStyle = appearance.primary,
            audioTrack = snapshotSelectedTrack(engine, EngineTrackType.AUDIO),
            subtitleTrack = snapshotSelectedTrack(engine, EngineTrackType.SUBTITLE),
            subtitleSelection =
                SubtitleSelectionSnapshot(
                    primaryIndex = subtitleState.primaryIndex,
                    secondaryIndex = subtitleState.secondaryIndex,
                    disabledByUser = subtitleState.disabledByUser,
                    primaryUri = primarySubtitleSource?.uri,
                    secondaryUri = secondarySubtitleSource?.uri,
                ),
            // 「关闭」语义只看自研管线：Exo 由 libass 接管时没有原生文字轨，不能当成用户关了字幕
            subtitlesOff = subtitleState.primaryIndex == null,
        )
    }

    /** 把选中的轨道 id 还原成字段描述（id 只用来在同一会话内查表，不进快照的映射逻辑）。 */
    private fun snapshotSelectedTrack(
        engine: PlaybackEngine?,
        type: EngineTrackType,
    ): EngineTrack? {
        val active = engine ?: return null
        val selectedId = active.selectedTrack(type) ?: return null
        return active.availableTracks(type).firstOrNull { it.id == selectedId }
    }

    /**
     * 切换成功后把上层状态接到新实例：监听、字幕管线、面板投影。
     *
     * 轨道参数只在这个位置下发一次——`addListener` 会立即回放当前状态，`onTracksChanged` 里的路由就是「快照恢复后的首次参数下发」，
     * 不在这里循环反复写（T3a-1 坑位：Exo `selectTrack(SUBTITLE)` 与 `applySubtitleRoutingParameters` 互相打架）。
     */
    private fun rebindAfterBackendSwitch(
        previousPlayer: Player,
        snapshot: EngineSwitchSnapshot,
    ) {
        activityBackgroundPausePlayer = null
        runCatching { previousPlayer.removeListener(this) }
        val activePlayer = playerHolder.existingPlayer ?: return
        // 字幕管线按**新内核**重建：Exo 走源清单渲染、mpv 走 native sid + 侧载 sub-add，两边源清单与注入时机不同。
        activePlayer.currentMediaItem?.mediaId?.let { mediaId ->
            applySubtitlePipelineForMedia(
                mediaId,
                pipelineSourcesFor(mediaId, currentPlaybackItem()),
                snapshot.subtitleSelection,
            )
        }
        activePlayer.addListener(this)
        syncMpvSubtitleMode()
        publishSubtitlePanelState()
        publishAudioPanelState()
        refreshUiStateFromPlayer()
        refreshPlaybackSession()
        // W4-T8d：入组期间切内核后重建 SyncPlay 播放口与漂移档，组态按切前状态恢复（不重新 Join）。
        playerHolder.notifyBackendRebound()
    }

    // Apply a global subtitle mode without overwriting item-specific selection.
    fun setSubtitleMode(mode: String) {
        appPreferences.setValue(appPreferences.subtitleMode, mode)
        Timber.d("Subtitle mode set to %s by settings panel", mode)
        val mpv = if (playerBackend == PLAYER_BACKEND_MPV) player as? MPVPlayer else null
        val appliedToCurrentItem =
            subtitleController.applyGlobalSelection(
                autoSecondary = playerBackend != PLAYER_BACKEND_MPV
            )
        if (!appliedToCurrentItem) {
            if (mpv != null) {
                applyMpvManualSubtitleSelection()
            } else {
                applySubtitleRoutingOnly()
            }
            publishSubtitlePanelState()
            return
        }
        manualTrackSelectionMediaId = null
        if (mpv != null) {
            // mpv 不走 TrackSelectionParameters：把 off / auto / always 翻译成 sid 意图。
            mpv.setSubtitleAutoSelect(mode != Constants.SubtitleMode.OFF)
        } else {
            applyAutoSelectAndRoute()
        }
        publishSubtitlePanelState()
    }

    // Map app subtitle mode to mpv sid=auto/no unless the item has manual selection.
    private fun syncMpvSubtitleMode() {
        val mpv = player as? MPVPlayer ?: return
        if (subtitleController.hasManualSelectionForCurrentItem()) {
            applyMpvManualSubtitleSelection()
            return
        }
        val mode = appPreferences.getValue(appPreferences.subtitleMode)
        mpv.setSubtitleAutoSelect(mode != Constants.SubtitleMode.OFF)
    }

    /** 重读「跳过片头片尾」相关偏好（面板改完即时生效，不必重开播放页） */
    fun refreshSegmentPreferences() {
        segmentsSkipButton = appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButton)
        segmentsSkipButtonTypes =
            appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButtonType)
        segmentsSkipButtonDuration =
            appPreferences.getValue(appPreferences.playerMediaSegmentsSkipButtonDuration)
        segmentsAutoSkip = appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkip)
        segmentsAutoSkipTypes =
            appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkipType)
        segmentsAutoSkipMode =
            appPreferences.getValue(appPreferences.playerMediaSegmentsAutoSkipMode)

        // Expose the live segment-chip duration to the overlay in milliseconds.
        val skipChipDurationMs = segmentsSkipButtonDuration.coerceAtLeast(1L) * 1000L
        if (_uiState.value.skipChipDurationMs != skipChipDurationMs) {
            _uiState.update { it.copy(skipChipDurationMs = skipChipDurationMs) }
        }
    }

    // ---------- 队列管理：拖拽排序 / 删除 / 清空 / 跳转（§1.7） ----------

    // Reorder the live timeline and stop background refill from undoing user edits.
    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val count = player.mediaItemCount
        if (fromIndex == toIndex || fromIndex !in 0 until count || toIndex !in 0 until count) return
        queueManuallyEdited = true
        player.moveMediaItem(fromIndex, toIndex)
        Timber.d("queue move: %d -> %d（共 %d 项）", fromIndex, toIndex, player.mediaItemCount)
    }

    /** 从队列移除一条；正在播放的条目不允许移除（UI 上那一行的删除键禁用） */
    fun removeQueueItem(index: Int) {
        val count = player.mediaItemCount
        if (index !in 0 until count || index == player.currentMediaItemIndex) return
        queueManuallyEdited = true
        player.removeMediaItem(index)
        Timber.d("queue remove: %d（共 %d 项）", index, player.mediaItemCount)
    }

    // Clear pending items while preserving the current playing item.
    fun clearQueue() {
        queueManuallyEdited = true
        queueFillJob?.cancel()
        val before = player.currentMediaItemIndex
        if (before > 0) player.removeMediaItems(0, before)
        val current = player.currentMediaItemIndex
        val count = player.mediaItemCount
        if (count > current + 1) player.removeMediaItems(current + 1, count)
        Timber.d("queue clear: 保留当前条目，队列剩 %d 项", player.mediaItemCount)
    }

    /** 手动收起错误卡片（不改播放状态） */
    fun dismissPlayerError() {
        errorPolicy.clear()
        publishPlayerError()
    }

    private suspend fun getSegments(itemId: UUID): Boolean {
        var loadedSegments: List<FindroidSegment> = emptyList()
        return postSuspendCallbackCoordinator.run(
            suspendWork = {
                loadedSegments =
                    try {
                        repository.getSegments(itemId)
                    } catch (e: Exception) {
                        Timber.e(e)
                        emptyList()
                    }
            },
            continuation = { currentMediaItemSegments = loadedSegments },
        )
    }

    /**
     * W20（§1.11 Trickplay 预加载与失败降级）：换集时只准备**按需加载器**。
     *
     * 不再像旧实现那样把整部片的精灵图一次性拉全并解码常驻内存；真正拉图发生在 用户拖动进度条 / 手势 seek 时（[trickplayFrameAt]），每次只拉当前那张图。 服务器没有
     * trickplay（`trickplayInfo == null`、总张数为 0）或用户关掉开关时， 加载器直接为 null，UI 走"无预览图"降级，不产生任何请求。
     */
    private fun prepareTrickplay(item: PlayerItem) {
        val info = item.trickplayInfo
        if (info == null || !appPreferences.getValue(appPreferences.playerTrickplay)) {
            trickplayLoader = null
            _uiState.update {
                it.copy(trickplayIntervalMs = 0, trickplayVersion = it.trickplayVersion + 1)
            }
            return
        }
        val loader =
            TrickplayPreviewLoader(
                info = info,
                scope = viewModelScope,
                fetchTileSheet = { sheet ->
                    repository.getTrickplayData(item.itemId, info.width, sheet)
                },
                onSheetReady = {
                    _uiState.update { state ->
                        state.copy(trickplayVersion = state.trickplayVersion + 1)
                    }
                },
            )
        trickplayLoader = loader
        Timber.d(
            "Trickplay 按需加载就绪：interval=%dms tiles=%d sheets=%d",
            info.interval,
            TrickplayTiles.tileCount(info),
            TrickplayTiles.sheetCount(info),
        )
        _uiState.update {
            it.copy(
                trickplayIntervalMs = if (loader.available) info.interval else 0,
                trickplayVersion = it.trickplayVersion + 1,
            )
        }
    }

    /**
     * 取 [positionMs] 处的 Trickplay 预览图（W20）。
     *
     * 只读缓存 + 触发后台拉取，不阻塞调用方（拖动 / Composition 都直接调用）； 未命中或拉取失败返回 null，调用方按"没有预览图"处理即可。
     */
    fun trickplayFrameAt(positionMs: Long): Bitmap? = trickplayLoader?.frameAt(positionMs)

    /* ---------- W73（#7）：seek 排队 + 转码会话重开 ---------- */

    private fun seekMediaIdentity(
        mediaItem: MediaItem? = playerHolder.existingPlayer?.currentMediaItem
    ): SeekMediaIdentity? {
        val item = mediaItem ?: return null
        val itemId = item.mediaId.takeIf(String::isNotBlank) ?: return null
        val mediaSourceId =
            item.mediaMetadata.extras?.getString(PLAYER_EXTRA_MEDIA_SOURCE_ID).orEmpty()
        val sourceUri =
            item.mediaMetadata.extras
                ?.getString(PLAYER_EXTRA_SEEK_SOURCE_URI)
                ?.takeIf(String::isNotBlank)
                ?: item.localConfiguration?.uri?.toString()
                ?: item.requestMetadata.mediaUri?.toString().orEmpty()
        if (sourceUri.isBlank()) return null
        return seekMediaIdentityFor(
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            mediaSourceUri = sourceUri,
        )
    }

    /** All in-app seek controls enter the same process-scoped sink used by MediaSession. */
    fun requestSeek(targetMs: Long, source: String, fraction: Float? = null) {
        seekSink.requestSeek(targetMs, source, fraction)
    }

    fun requestSeekRelative(deltaMs: Long, source: String) {
        seekSink.requestSeekRelative(deltaMs, source)
    }

    fun submitSeek(intent: SeekIntent, source: String) {
        seekSink.submit(intent, source)
    }

    fun seekDisplayPositionMs(): Long = seekSink.seekDisplayPositionMs()

    fun retrySeek() {
        if (!playerAccess.isOpen()) return
        automaticSourceReopenBudget.reset()
        val boundError = networkSeekFailure
        if (
            boundError != null &&
                boundError.first === errorPolicy.current &&
                boundError.second == seekSink.state
        ) {
            retryPlayerError()
        } else {
            seekSink.retrySeek()
        }
    }

    fun skipSegment(segment: FindroidSegment) {
        if (shouldSkipToNextEpisode(segment)) {
            seekSink.submit(
                SeekIntent.AdjacentMediaItem(forward = true),
                source = "skip-segment-next",
            )
        } else {
            requestSeek(segment.endTicks, "skip-segment")
        }
        _uiState.update { it.copy(currentSegment = null) }
    }

    // Check if the outro segment's end time is within n milliseconds of the player's total duration
    private fun shouldSkipToNextEpisode(segment: FindroidSegment): Boolean {
        val activePlayer = playerHolder.existingPlayer ?: return false
        return if (segment.type == FindroidSegmentType.OUTRO && activePlayer.hasNextMediaItem()) {
            val segmentEndTimeMillis = segment.endTicks
            val playerDurationMillis = activePlayer.duration
            val thresholdMillis =
                playerDurationMillis -
                    appPreferences.getValue(appPreferences.playerMediaSegmentsNextEpisodeThreshold)

            segmentEndTimeMillis > thresholdMillis
        } else {
            false
        }
    }

    private fun getSkipButtonTextStringId(segment: FindroidSegment): Int {
        return when (shouldSkipToNextEpisode(segment)) {
            true -> R.string.player_controls_next_episode
            false ->
                when (segment.type) {
                    FindroidSegmentType.INTRO -> R.string.player_controls_skip_intro
                    FindroidSegmentType.OUTRO -> R.string.player_controls_skip_outro
                    FindroidSegmentType.RECAP -> R.string.player_controls_skip_recap
                    FindroidSegmentType.COMMERCIAL -> R.string.player_controls_skip_commercial
                    FindroidSegmentType.PREVIEW -> R.string.player_controls_skip_preview
                    else -> R.string.player_controls_skip_unknown
                }
        }
    }

    /**
     * Get chapters of current item
     *
     * @return list of [PlayerChapter]
     */
    private fun getChapters(): List<PlayerChapter> {
        return uiState.value.currentChapters
    }

    /**
     * Get the index of the current chapter
     *
     * @return the index of the current chapter
     */
    private fun getCurrentChapterIndex(): Int? {
        val chapters = getChapters()

        for (i in chapters.indices.reversed()) {
            if (chapters[i].startPosition < player.currentPosition) {
                return i
            }
        }

        return null
    }

    /**
     * Get the index of the next chapter
     *
     * @return the index of the next chapter
     */
    private fun getNextChapterIndex(): Int? {
        val chapters = getChapters()
        val currentChapterIndex = getCurrentChapterIndex() ?: return null

        return minOf(chapters.size - 1, currentChapterIndex + 1)
    }

    /**
     * Get the index of the previous chapter. Only use this for seeking as it will return the
     * current chapter when player position is more than 5 seconds past the start of the chapter
     *
     * @return the index of the previous chapter
     */
    private fun getPreviousChapterIndex(): Int? {
        val chapters = getChapters()
        val currentChapterIndex = getCurrentChapterIndex() ?: return null

        // Return current chapter when more than 5 seconds past chapter start
        if (player.currentPosition > chapters[currentChapterIndex].startPosition + 5000L) {
            return currentChapterIndex
        }

        return maxOf(0, currentChapterIndex - 1)
    }

    fun isLastChapter(): Boolean =
        getChapters().let { chapters -> getCurrentChapterIndex() == chapters.size - 1 }

    /**
     * Seek to chapter
     *
     * @param [chapterIndex] the index of the chapter to seek to
     * @return the [PlayerChapter] which has been sought to
     */
    private fun seekToChapter(chapterIndex: Int): PlayerChapter? {
        return getChapters().getOrNull(chapterIndex)?.also { chapter ->
            requestSeek(chapter.startPosition, "chapter")
        }
    }

    /**
     * Seek to the next chapter
     *
     * @return the [PlayerChapter] which has been sought to
     */
    fun seekToNextChapter(): PlayerChapter? {
        return getNextChapterIndex()?.let { seekToChapter(it) }
    }

    /**
     * Seek to the previous chapter Will seek to start of current chapter if player position is more
     * than 5 seconds past start of chapter
     *
     * @return the [PlayerChapter] which has been sought to
     */
    fun seekToPreviousChapter(): PlayerChapter? {
        return getPreviousChapterIndex()?.let { seekToChapter(it) }
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        super.onIsPlayingChanged(isPlaying)
        if (!playerAccess.isOpen()) return
        eventsChannel.trySend(PlayerEvents.IsPlayingChanged(isPlaying))
        refreshPlaybackSession()
    }
}

internal data class PlayerEndOwnership(
    val player: Player,
    val mediaId: String?,
    val mediaItemIndex: Int,
    val playWhenReady: Boolean,
    val mpvSourceEpoch: Long?,
)

internal fun capturePlayerEndOwnership(player: Player) =
    PlayerEndOwnership(
        player = player,
        mediaId = player.currentMediaItem?.mediaId,
        mediaItemIndex = player.currentMediaItemIndex,
        playWhenReady = player.playWhenReady,
        mpvSourceEpoch = (player as? MPVPlayer)?.currentSourceEpoch(),
    )

internal fun playerEndOwnershipMatches(ownership: PlayerEndOwnership, current: Player): Boolean {
    if (ownership.player !== current) return false
    if (ownership.mediaId != current.currentMediaItem?.mediaId) return false
    if (ownership.mediaItemIndex != current.currentMediaItemIndex) return false
    if (ownership.playWhenReady != current.playWhenReady) return false
    val currentEpoch = (current as? MPVPlayer)?.currentSourceEpoch()
    return ownership.mpvSourceEpoch == null || ownership.mpvSourceEpoch == currentEpoch
}

internal fun SeekState.explicitSeekFields() =
    (this as? SeekState.Seeking)?.let { Triple(it.targetMs, it.requestGeneration, it.sourceEpoch) }
        ?: (this as? SeekState.Failed)?.let {
            Triple(it.targetMs, it.requestGeneration, it.sourceEpoch)
        }

internal data class ProgressRecoverySeekBinding(
    val targetMs: Long,
    val requestGeneration: Long,
    val sourceEpoch: Long,
)

internal fun SeekState.progressRecoverySeekBinding(): ProgressRecoverySeekBinding? =
    when (this) {
        is SeekState.Seeking ->
            ProgressRecoverySeekBinding(targetMs, requestGeneration, sourceEpoch)
        is SeekState.Confirmed ->
            ProgressRecoverySeekBinding(targetMs, requestGeneration, sourceEpoch)
        is SeekState.Failed -> ProgressRecoverySeekBinding(targetMs, requestGeneration, sourceEpoch)
        SeekState.Idle -> null
    }

internal fun progressRecoveryRequestIdentityIsCurrent(
    request: PlayerProgressRecoveryRequest,
    expectedSeekBinding: ProgressRecoverySeekBinding?,
    currentSessionKey: String?,
    currentMediaIdentity: PlaybackMediaIdentity?,
    currentSeekState: SeekState,
): Boolean =
    currentSessionKey == request.sessionKey &&
        currentMediaIdentity == request.mediaIdentity &&
        currentSeekState.progressRecoverySeekBinding() == expectedSeekBinding

internal fun retireConfirmedProgressRecoveryTerminal(
    terminal: PlayerViewModel.PlaybackRecovery?,
    observation: PlayerProgressRecoveryPhase,
): PlayerViewModel.PlaybackRecovery? = terminal.takeUnless {
    observation == PlayerProgressRecoveryPhase.CONFIRMED
}

class PlayerExitFinalizationGate {
    private var completed = false

    val isCompleted: Boolean
        get() = completed

    fun runIfActive(action: () -> Unit): Boolean {
        if (completed) return false
        action()
        return true
    }

    fun run(
        detachVideoOutput: () -> Unit,
        finalizePlayback: () -> Unit,
    ): Boolean {
        if (completed) return false
        completed = true
        detachVideoOutput()
        finalizePlayback()
        return true
    }
}

/**
 * 唯一允许 retry / player error / Compose / segment 读取活动播放器的入口。
 *
 * 关闭后不得触碰 lazy factory，也不得读取 current item / position / lease / seek sink。
 */
class PlayerAccessInvariant(
    private val isClosed: () -> Boolean,
    private val existingPlayerProvider: () -> Player?,
) {
    var existingPlayerAccessCount: Int = 0
        private set

    fun isOpen(): Boolean = !isClosed()

    fun runIfOpen(action: () -> Unit): Boolean {
        if (!isOpen()) return false
        action()
        return true
    }

    fun existingPlayer(): Player? {
        if (!isOpen()) return null
        existingPlayerAccessCount += 1
        return existingPlayerProvider()
    }

    fun withExistingPlayer(action: (Player) -> Unit): Boolean {
        if (!isOpen()) return false
        val activePlayer = existingPlayer() ?: return false
        if (!isOpen()) return false
        action(activePlayer)
        return true
    }
}

class PlayerPostSuspendCallbackCoordinator(private val playerAccess: PlayerAccessInvariant) {
    suspend fun run(
        suspendWork: suspend () -> Unit,
        continuation: suspend () -> Unit,
    ): Boolean {
        if (!playerAccess.isOpen()) return false
        suspendWork()
        if (!playerAccess.isOpen()) return false
        continuation()
        return true
    }
}

class PlayerDelayedEventDispatcher(
    private val playerAccess: PlayerAccessInvariant,
    private val onFallbackToMpv: () -> Unit,
    private val onRestartWithServerTranscode: () -> Unit,
    private val onFallbackToSoftware: () -> Unit,
    private val onFallbackToExoForProgressStall: (String) -> Unit,
) {
    fun dispatch(event: PlayerEvents): Boolean =
        when (event) {
            PlayerEvents.FallbackToMpv -> playerAccess.runIfOpen(onFallbackToMpv)
            PlayerEvents.RestartWithServerTranscode ->
                playerAccess.runIfOpen(onRestartWithServerTranscode)
            PlayerEvents.FallbackToSoftware -> playerAccess.runIfOpen(onFallbackToSoftware)
            is PlayerEvents.FallbackToExoForProgressStall ->
                playerAccess.runIfOpen { onFallbackToExoForProgressStall(event.requestToken) }
            else -> false
        }
}

class PlayerSubtitlePublicationCoordinator(
    private val playerAccess: PlayerAccessInvariant,
    private val publishPanel: (SubtitleOverlayState) -> Unit,
    private val routeSubtitle: (SubtitleOverlayState) -> Unit,
) {
    fun publish(state: SubtitleOverlayState): Boolean = playerAccess.runIfOpen {
        publishPanel(state)
        routeSubtitle(state)
    }
}

class PlayerSegmentCallbackCoordinator(private val playerAccess: PlayerAccessInvariant) {
    fun runIfActive(action: (Player) -> Unit): Boolean = playerAccess.withExistingPlayer(action)
}

/**
 * 起播期（还没出画面）源错误的原地重试预算。
 *
 * 慢启动转码的服务端 30–60s 才出流，media3 自己会先把 IO 错误重试完再上报一次， 两次上报间隔恒大于播放中的 30s 重试窗口。这里只按次数与 mediaId
 * 归属计数、与时钟无关：同一源的第 N 次错误才消耗预算， 换了媒体源（mediaId 变化）或重新出画面（STATE_READY）后重开。
 */
internal class PlayerStartupSourceRetryBudget(private val maxAttempts: Int) {
    var attempts: Int = 0
        private set

    private var mediaId: String? = null

    fun reset() {
        attempts = 0
        mediaId = null
    }

    /** 记录一次起播期源错误；返回 false 表示预算耗尽，应交给错误卡片。 */
    fun shouldRetry(mediaId: String): Boolean {
        if (this.mediaId != mediaId) {
            this.mediaId = mediaId
            attempts = 0
        }
        if (attempts >= maxAttempts) return false
        attempts++
        return true
    }
}

/**
 * 进度恢复协程的唯一持有者；恢复状态本身归 [ProgressWatchdog]。
 *
 * 本类只管协程：起停在跑的重试、按 [nextAttempt] 取下一轮请求、按 [recoveryExhausted] 判耗尽。
 */
internal class ProgressRecoveryJobOwner(
    private val scope: CoroutineScope,
    private val currentSeekBinding: () -> ProgressRecoverySeekBinding?,
    private val requestIsCurrent:
        (PlayerProgressRecoveryRequest, ProgressRecoverySeekBinding?) -> Boolean,
    private val executeRetry:
        (PlayerProgressRecoveryRequest, PlayerViewModel.PlaybackRecovery) -> Boolean,
    private val observeWindowMs: Long,
    private val nativeReadPhase: () -> MpvNativeReadPhase? = { null },
    private val nowElapsedMs: () -> Long = SystemClock::elapsedRealtime,
    /**
     * 重试预算真正耗尽（不是被取消 / 确认恢复）时回调，并交出本次恢复的会话键。
     *
     * 持有方按会话键判定归属：会话已翻页时不得把耗尽算到当前会话头上。
     */
    private val onExhausted: (sessionKey: String?) -> Unit,
    /** 下一轮重试请求；null = 本轮结束，再看 [recoveryExhausted]。 */
    private val nextAttempt: (PlayerProgressRecoveryRequest) -> PlayerProgressRecoveryRequest?,
    /** 重试预算是否已耗尽（恢复状态归看门狗，这里只问不写）。 */
    private val recoveryExhausted: () -> Boolean,
    /** 全量取消时一并清空恢复状态；协程自己判旧 / 外部退出与新起播都走这条。 */
    private val releaseRecovery: () -> Unit,
) {
    private var job: Job? = null
    private var terminal: PlayerViewModel.PlaybackRecovery? = null
    private var sessionKey: String? = null

    val isActive: Boolean
        get() = job?.isActive == true

    val activeTerminal: PlayerViewModel.PlaybackRecovery?
        get() = terminal

    fun start(
        firstRequest: PlayerProgressRecoveryRequest,
        recoveryTerminal: PlayerViewModel.PlaybackRecovery,
    ) {
        job?.cancel()
        terminal = recoveryTerminal
        // 本轮恢复的会话键固定下来：耗尽回调按它归属，不能被下一轮 start() 覆盖。
        val recoverySessionKey = firstRequest.sessionKey
        sessionKey = recoverySessionKey
        job = scope.launch {
            var request: PlayerProgressRecoveryRequest? = firstRequest
            var expectedSeekBinding = currentSeekBinding()
            while (isActive && request != null) {
                val currentRequest = request
                delay(currentRequest.delayMs)
                if (
                    !isActive ||
                        !requestIsCurrent(
                            currentRequest,
                            expectedSeekBinding,
                        )
                ) {
                    cancel()
                    return@launch
                }
                val retryStartedAtMs = nowElapsedMs()
                if (!executeRetry(currentRequest, recoveryTerminal)) {
                    releaseRecovery()
                    onExhausted(recoverySessionKey)
                    break
                }
                expectedSeekBinding = currentSeekBinding()
                var phase: MpvNativeReadPhase? = null
                var deadlineMs = retryStartedAtMs
                do {
                    delay(observeWindowMs)
                    if (!isActive || !requestIsCurrent(currentRequest, expectedSeekBinding)) {
                        cancel()
                        return@launch
                    }
                    val currentPhase = nativeReadPhase() ?: break
                    val now = nowElapsedMs()
                    if (
                        phase == null ||
                            phase == MpvNativeReadPhase.OPENING &&
                                currentPhase == MpvNativeReadPhase.AWAITING_RESTART
                    ) {
                        val phaseStartMs = if (phase == null) retryStartedAtMs else now
                        deadlineMs =
                            phaseStartMs + PlaybackSessionRules.stallTimeoutMs(currentPhase)
                        phase = currentPhase
                    }
                } while (now < deadlineMs)
                request = nextAttempt(currentRequest)
                if (request == null && recoveryExhausted()) {
                    onExhausted(recoverySessionKey)
                }
            }
            if (terminal?.token == recoveryTerminal.token) {
                terminal = null
                sessionKey = null
            }
        }
    }

    fun retainTerminal(
        currentTerminal: PlayerViewModel.PlaybackRecovery?,
        currentSessionKey: String?,
    ) {
        // 恢复状态由看门狗在同一次判定里清空；这里只释放协程。
        if (!recoveryRetains(terminal, sessionKey, currentTerminal, currentSessionKey)) {
            releaseJob()
        }
    }

    /** 恢复 job 的只读现状；看门狗用它判定步骤⑥ 的短路条件。 */
    fun snapshot(): RecoveryOwnershipSnapshot =
        RecoveryOwnershipSnapshot(active = isActive, terminal = terminal, sessionKey = sessionKey)

    /** 只释放协程：恢复状态已由看门狗按计划清掉（观察取消 / retain 释放）。 */
    fun releaseJob() {
        job?.cancel()
        job = null
        terminal = null
        sessionKey = null
    }

    /** 全量取消：协程与恢复状态一起清（协程自判旧、显式退出、新起播）。 */
    fun cancel() {
        releaseJob()
        releaseRecovery()
    }
}

internal fun playbackSessionKeyFor(
    mediaIdentity: SeekMediaIdentity,
    snapshotGeneration: Long,
    engineEpoch: Long? = null,
): String {
    return with(mediaIdentity) {
        "$itemId|$mediaSourceId|$snapshotGeneration|$sourceFingerprint|${engineEpoch ?: "x"}"
    }
}

internal data class PlaybackSessionInput(
    val key: String?,
    val playWhenReady: Boolean,
    val isPlaying: Boolean,
    val isBuffering: Boolean,
    val isReady: Boolean,
    val enginePositionMs: Long?,
    val bufferedPositionMs: Long?,
    val hasPlayerError: Boolean,
    val hasSeekFailure: Boolean,
    val explicitSeekTargetMs: Long? = null,
    val explicitSeekRequestGeneration: Long? = null,
    val explicitSeekSourceEpoch: Long? = null,
    val persistedResumeMs: Long? = null,
    val seekOwnsBuffering: Boolean = false,
    val pendingEngineSeekMs: Long? = null,
    val nativeReadPhase: MpvNativeReadPhase? = null,
)

internal data class PlaybackSessionState(
    val key: String? = null,
    val lastEnginePositionMs: Long? = null,
    val lastBufferedPositionMs: Long? = null,
    val lastProgressAtMs: Long? = null,
    val wasLoading: Boolean = false,
    val nativeReadPhase: MpvNativeReadPhase? = null,
    val terminal: PlayerViewModel.PlaybackRecovery? = null,
    val retryConsumed: Boolean = false,
    val pendingSeekTargetMs: Long? = null,
    val pendingSeekGeneration: Long? = null,
    val pendingSeekBinding: String? = null,
    val recoverySeekBinding: String? = null,
)

internal object PlaybackSessionRules {
    const val STALL_TIMEOUT_MS = 20_000L
    private const val NATIVE_OPEN_TIMEOUT_MS = 30_000L

    // mpv exposes no demuxer progress while opening attachments, including healthy slow reads.
    fun stallTimeoutMs(phase: MpvNativeReadPhase?): Long =
        if (phase == MpvNativeReadPhase.OPENING) NATIVE_OPEN_TIMEOUT_MS else STALL_TIMEOUT_MS

    fun advance(
        state: PlaybackSessionState,
        input: PlaybackSessionInput,
        nowElapsedMs: Long,
    ): PlaybackSessionState {
        val input =
            input.copy(
                enginePositionMs = normalizeEnginePosition(input.enginePositionMs),
                bufferedPositionMs = normalizeEnginePosition(input.bufferedPositionMs),
            )
        val key = input.key ?: return PlaybackSessionState()
        val explicitGeneration = input.explicitSeekRequestGeneration ?: input.explicitSeekTargetMs
        val explicitBinding =
            input.explicitSeekTargetMs?.let {
                "$explicitGeneration|${input.explicitSeekSourceEpoch}|$key"
            }
        val seekBindingChanged =
            explicitBinding != null && explicitBinding != state.recoverySeekBinding
        val sameGeneration = state.pendingSeekGeneration == explicitGeneration
        val pendingTarget =
            when {
                explicitBinding == null -> null
                !sameGeneration -> input.explicitSeekTargetMs
                seekBindingChanged && input.explicitSeekTargetMs != state.pendingSeekTargetMs ->
                    input.explicitSeekTargetMs
                state.pendingSeekBinding == explicitBinding -> input.explicitSeekTargetMs
                else -> null
            }
        val pendingBinding = pendingTarget?.let { explicitBinding }
        var next =
            if (state.key == key) {
                if (seekBindingChanged) {
                    state.copy(
                        lastEnginePositionMs = input.enginePositionMs ?: state.lastEnginePositionMs,
                        lastBufferedPositionMs =
                            input.bufferedPositionMs ?: state.lastBufferedPositionMs,
                        lastProgressAtMs = nowElapsedMs,
                        wasLoading = isLoading(input),
                        terminal = null,
                        retryConsumed = false,
                    )
                } else {
                    state
                }
            } else {
                PlaybackSessionState(
                    key = key,
                    lastEnginePositionMs = input.enginePositionMs,
                    lastBufferedPositionMs = input.bufferedPositionMs,
                    lastProgressAtMs = nowElapsedMs,
                    wasLoading = isLoading(input),
                )
            }
        next =
            next.copy(
                pendingSeekTargetMs = pendingTarget,
                pendingSeekGeneration = explicitGeneration,
                pendingSeekBinding = pendingBinding,
                recoverySeekBinding = explicitBinding,
            )
        if (!input.playWhenReady || input.hasPlayerError || input.hasSeekFailure) {
            return next.copy(
                lastEnginePositionMs = input.enginePositionMs ?: next.lastEnginePositionMs,
                lastBufferedPositionMs = input.bufferedPositionMs ?: next.lastBufferedPositionMs,
                lastProgressAtMs = null,
                wasLoading = isLoading(input),
                nativeReadPhase = null,
                terminal = null,
                retryConsumed = false,
            )
        }
        val loading = isLoading(input)
        val progressed =
            input.enginePositionMs?.let { engine ->
                next.lastEnginePositionMs?.let { engine > it } == true
            } == true || next.wasLoading && !loading && input.isPlaying && input.isReady
        // Let the seek confirmation deadline run before the general stall watchdog can reopen the
        // source.
        val nativeOpened =
            next.nativeReadPhase == MpvNativeReadPhase.OPENING &&
                input.nativeReadPhase == MpvNativeReadPhase.AWAITING_RESTART
        val progressAtMs =
            if (progressed || input.seekOwnsBuffering || nativeOpened) nowElapsedMs
            else next.lastProgressAtMs ?: nowElapsedMs
        next =
            next.copy(
                lastEnginePositionMs = input.enginePositionMs ?: next.lastEnginePositionMs,
                lastBufferedPositionMs = input.bufferedPositionMs ?: next.lastBufferedPositionMs,
                lastProgressAtMs = progressAtMs,
                wasLoading = loading,
                nativeReadPhase = input.nativeReadPhase,
                terminal = if (progressed) null else next.terminal,
                retryConsumed = if (progressed) false else next.retryConsumed,
            )
        if (
            next.terminal == null &&
                nowElapsedMs - progressAtMs >= stallTimeoutMs(input.nativeReadPhase)
        ) {
            val kind =
                if (input.isBuffering) "PLAYBACK_PROGRESS_TIMEOUT" else "PROGRESS_UNCONFIRMED"
            val (positionMs, source) =
                retryPosition(
                    next.pendingSeekTargetMs,
                    input.pendingEngineSeekMs,
                    next.lastEnginePositionMs,
                    input.persistedResumeMs,
                )
            next =
                next.copy(
                    terminal =
                        PlayerViewModel.PlaybackRecovery(
                            kind = kind,
                            positionMs = positionMs,
                            positionSource = source,
                            token = "${next.key}:$nowElapsedMs:$kind",
                        )
                )
        }
        return next
    }

    fun retrySourceIsCurrent(state: PlaybackSessionState, currentSessionKey: String?): Boolean =
        state.key == currentSessionKey

    fun consumeRetry(state: PlaybackSessionState, token: String): PlaybackSessionState? =
        state
            .takeIf { !it.retryConsumed && it.terminal?.token == token }
            ?.copy(retryConsumed = true)

    fun project(
        state: PlaybackSessionState,
        input: PlaybackSessionInput,
        suppressTerminal: Boolean = false,
    ): PlayerViewModel.PlaybackSessionUi {
        val progressTerminal =
            state.terminal?.takeUnless { state.retryConsumed || suppressTerminal }
        val showError = input.hasPlayerError
        val showSeekFailure = !showError && input.hasSeekFailure
        return PlayerViewModel.PlaybackSessionUi(
            pauseWhenReady = input.playWhenReady,
            showPlayerError = showError,
            showSeekFailure = showSeekFailure,
            loading =
                !showError && !showSeekFailure && (progressTerminal != null || isLoading(input)),
            terminal = null,
            lastConfirmedPositionMs = state.lastEnginePositionMs,
        )
    }

    fun advancesToNextItem(reason: Int): Boolean =
        reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM

    private fun isLoading(input: PlaybackSessionInput): Boolean =
        input.playWhenReady &&
            !input.hasPlayerError &&
            !input.hasSeekFailure &&
            (input.isBuffering || !input.isPlaying)

    private fun retryPosition(
        pendingSeekTargetMs: Long?,
        pendingEngineSeekMs: Long?,
        lastConfirmedPositionMs: Long?,
        persistedResumeMs: Long?,
    ): Pair<Long, PlayerViewModel.PlaybackRetryPositionSource> =
        when {
            pendingSeekTargetMs != null ->
                pendingSeekTargetMs.coerceAtLeast(0L) to
                    PlayerViewModel.PlaybackRetryPositionSource.USER_SEEK_TARGET_NEW_REQUEST
            pendingEngineSeekMs != null ->
                pendingEngineSeekMs to PlayerViewModel.PlaybackRetryPositionSource.PENDING_MPV_SEEK
            lastConfirmedPositionMs != null ->
                lastConfirmedPositionMs.coerceAtLeast(0L) to
                    PlayerViewModel.PlaybackRetryPositionSource.ENGINE_POSITION
            persistedResumeMs != null && persistedResumeMs > 0L ->
                persistedResumeMs to PlayerViewModel.PlaybackRetryPositionSource.PERSISTED_RESUME
            else -> 0L to PlayerViewModel.PlaybackRetryPositionSource.START_ZERO
        }
}

internal fun backendSwitchPosition(
    player: Player,
    positionOverrideMs: Long?,
    lastConfirmedPositionMs: Long?,
): Long {
    // ExoPlayer 未就绪时 currentPosition 是待播放位置，切核仍需保留这份意图。
    val pendingExoPosition =
        if (
            player !is MPVPlayer &&
                player.currentMediaItem != null &&
                (player.playbackState == Player.STATE_BUFFERING || player.playerError != null)
        ) {
            normalizeEnginePosition(player.currentPosition)
        } else null
    return positionOverrideMs?.takeIf { it > 0L }
        ?: PlayerViewModel.confirmedPosition(player)
        ?: pendingExoPosition
        ?: lastConfirmedPositionMs
        ?: C.TIME_UNSET
}

internal fun normalizeEnginePosition(positionMs: Long?): Long? = positionMs?.takeIf {
    it >= 0L && it != C.TIME_UNSET
}

internal fun confirmedEnginePosition(
    mediaItem: MediaItem?,
    timelineEmpty: Boolean,
    playbackState: Int,
    currentPositionMs: Long,
): Long? =
    if (
        mediaItem == null ||
            timelineEmpty ||
            (playbackState != Player.STATE_READY && playbackState != Player.STATE_ENDED)
    ) {
        null
    } else {
        normalizeEnginePosition(currentPositionMs)
    }

internal fun boundedBufferedPosition(currentPositionMs: Long?, buffered: Long): Long? =
    currentPositionMs?.let { current ->
        (normalizeEnginePosition(buffered) ?: current).coerceAtLeast(current)
    }

internal fun PlayerItem.toMediaItem(application: Application): MediaItem {
    val streamUrl = mediaSourceUri
    val mediaSubtitles =
        subtitleConfigurationsForNativeFallback(
            item = this,
            fallbackLabel = application.getString(R.string.external),
        )

    Timber.d("Stream url: ${redactUrlSecrets(streamUrl)}")
    return MediaItem.Builder()
        .setMediaId(itemId.toString())
        .setUri(streamUrl)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(name)
                // 缩略图随媒体项一起带走：队列列表显示缩略图、通知显示封面都读它
                .setArtworkUri(thumbnailUri?.let { Uri.parse(it) })
                // 队列面板需要按季分组：把季号/集号随媒体项一起带过去
                .setExtras(
                    Bundle().apply {
                        putInt(PLAYER_EXTRA_SEASON_NUMBER, parentIndexNumber ?: -1)
                        putInt(PLAYER_EXTRA_EPISODE_NUMBER, indexNumber ?: -1)
                        putString(PLAYER_EXTRA_MEDIA_SOURCE_ID, mediaSourceId)
                        putLong(PLAYER_EXTRA_SEEK_SESSION_START_MS, playbackPosition)
                        putString(PLAYER_EXTRA_SEEK_SOURCE_URI, streamUrl)
                        // 信息面板（§1.8）：媒体源元数据随媒体项一起带走
                        mediaInfo?.let { putParcelable(PLAYER_EXTRA_MEDIA_INFO, it) }
                        // mpv 转码场景的 libass 兜底：字幕清单随条目走，容器无内嵌字幕时 sub-add
                        putParcelableArrayList(
                            PLAYER_EXTRA_SUBTITLE_SOURCES,
                            ArrayList(subtitleSources),
                        )
                    }
                )
                .build()
        )
        .setSubtitleConfigurations(mediaSubtitles)
        .build()
}

internal const val NATIVE_SUBTITLE_SOURCE_ID_PREFIX = "cinefin:subtitle-source:"

internal fun nativeSubtitleSourceTrackId(index: Int): String =
    "$NATIVE_SUBTITLE_SOURCE_ID_PREFIX$index"

/** 原生兜底清单：所有可自管文本源都携带 Jellyfin 源序号，原生轨身份因此可反查。 */
internal fun subtitleConfigurationsForNativeFallback(
    item: PlayerItem,
    fallbackLabel: String,
): List<MediaItem.SubtitleConfiguration> =
    item.subtitleSources
        .filter { it.isTextBased }
        .distinctBy { it.index }
        .map { source ->
            MediaItem.SubtitleConfiguration.Builder(Uri.parse(source.uri))
                .setId(nativeSubtitleSourceTrackId(source.index))
                .setLabel(source.title.ifBlank { fallbackLabel })
                .setMimeType(nativeSubtitleMimeType(source.codec))
                .setLanguage(source.language)
                .build()
        }

private fun nativeSubtitleMimeType(codec: String): String =
    when (codec.lowercase()) {
        "subrip",
        "webvtt" -> MimeTypes.APPLICATION_SUBRIP
        "ass",
        "ssa" -> MimeTypes.TEXT_SSA
        else -> MimeTypes.TEXT_UNKNOWN
    }

sealed interface PlayerEvents {
    data class IsPlayingChanged(val isPlaying: Boolean) : PlayerEvents

    /** 当前内核解不了这个片源：静默换 mpv 软解重播（播放页收到后直接重启播放页；保留给 MPV 兜底路径） */
    data object FallbackToMpv : PlayerEvents

    /**
     * 硬解失败的第 2 档：请求服务器解码/转码后重播（W16 回退链：本地硬解 → 服务器转码 → 本地软解）。
     *
     * PlaybackInfo 已经按回退档位强制转码（data 层读 [AppPreferences.playerDecodeFallbackStage]），
     * 播放页只需从当前位置重启、重新拉一次播放信息。
     */
    data object RestartWithServerTranscode : PlayerEvents

    /** 硬解失败的第 3 档：本地软解（mpv hwdec=no）重播 */
    data object FallbackToSoftware : PlayerEvents

    /** mpv remote/HLS 已由既有 20 秒 watchdog 确认无进度：同代次静默切到 ExoPlayer 一次 */
    data class FallbackToExoForProgressStall(val requestToken: String) : PlayerEvents

    /** 字幕外观变化：Activity 用它更新 PlayerView 原生字幕样式（图形字幕 / 兜底路径） */
    data class SubtitleStyleChanged(val style: SubtitleStyle) : PlayerEvents
}

/**
 * 自研字幕覆盖层只服务 ExoPlayer 的文字字幕；mpv 的字幕（含 ASS/SSA 特效）由 mpv 内置 libass 渲染。
 *
 * mpv 下返回空清单 = 自研覆盖层不接管、不叠加文本层，避免两套字幕同时出现。
 */
internal fun playerSubtitleSourcesForBackend(
    backend: String,
    item: PlayerItem,
    /** W27 侧载字幕源（序号 ≥ INDEX_BASE）；mpv 侧不使用（由 native sub-add 接管） */
    sideloaded: List<PlayerSubtitleSource> = emptyList(),
): List<PlayerSubtitleSource> =
    if (backend == PlayerViewModel.PLAYER_BACKEND_MPV) {
        emptyList()
    } else {
        item.subtitleSources + sideloaded
    }

/** 字幕渲染路由：文字轨交给谁渲染 */
internal sealed interface SubtitleRouting {
    /** 自研字幕接管（或正在加载）：禁用内核文字轨 */
    data object Managed : SubtitleRouting

    /** 用户显式关闭字幕 */
    data object Off : SubtitleRouting

    /** 图形字幕 / 不可自管字幕：由内核渲染，尽量匹配到具体轨道 */
    data class Native(val source: PlayerSubtitleSource) : SubtitleRouting

    /** 没有特殊约定：交给语言优先级引擎 */
    data object Auto : SubtitleRouting
}

internal data class SubtitleRoutingUpdate(
    val parameters: TrackSelectionParameters,
    val nativeUnavailableReason: PlayerViewModel.SubtitlePrimaryUnavailableReason? = null,
)

internal fun applySubtitleRoutingParameters(
    parameters: TrackSelectionParameters,
    routing: SubtitleRouting,
    tracks: Tracks,
): SubtitleRoutingUpdate =
    when (routing) {
        SubtitleRouting.Managed,
        SubtitleRouting.Off ->
            SubtitleRoutingUpdate(
                parameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build()
            )
        is SubtitleRouting.Native -> applyNativeSubtitleOverride(parameters, routing.source, tracks)
        SubtitleRouting.Auto -> SubtitleRoutingUpdate(parameters)
    }

private data class MatchedNativeSubtitleTrack(
    val group: TrackGroup,
    val trackIndex: Int,
)

/** Native 只接受可由稳定源 id 唯一证明的轨道；其余情况显式关闭文字轨。 */
private fun applyNativeSubtitleOverride(
    parameters: TrackSelectionParameters,
    source: PlayerSubtitleSource,
    tracks: Tracks,
): SubtitleRoutingUpdate {
    val matched =
        if (source.isGraphic) {
            null
        } else {
            tracks.groups
                .filter { it.type == C.TRACK_TYPE_TEXT && it.isSupported }
                .flatMap { group ->
                    (0 until group.mediaTrackGroup.length).mapNotNull { trackIndex ->
                        val format = group.mediaTrackGroup.getFormat(trackIndex)
                        if (nativeSubtitleSourceIndex(format.id) == source.index) {
                            MatchedNativeSubtitleTrack(group.mediaTrackGroup, trackIndex)
                        } else {
                            null
                        }
                    }
                }
                .singleOrNull()
        }
    if (matched == null) {
        return SubtitleRoutingUpdate(
            parameters =
                parameters
                    .buildUpon()
                    .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                    .build(),
            nativeUnavailableReason =
                PlayerViewModel.SubtitlePrimaryUnavailableReason.NativeSourceIdentityUnavailable,
        )
    }
    return SubtitleRoutingUpdate(
        parameters
            .buildUpon()
            .setOverrideForType(TrackSelectionOverride(matched.group, matched.trackIndex))
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            .build()
    )
}

private fun nativeSubtitleSourceIndex(formatId: String?): Int? {
    val id = formatId?.takeIf { it.startsWith(NATIVE_SUBTITLE_SOURCE_ID_PREFIX) } ?: return null
    val index = id.removePrefix(NATIVE_SUBTITLE_SOURCE_ID_PREFIX).toIntOrNull() ?: return null
    if (index < 0 || nativeSubtitleSourceTrackId(index) != id) return null
    return index
}

/** 当前字幕 overlay 状态到内核渲染路由的唯一判定入口。 */
internal fun resolveSubtitleRouting(state: SubtitleOverlayState): SubtitleRouting {
    if (state.disabledByUser) return SubtitleRouting.Off
    // 主路被「移到次路」清空时不是用户关闭字幕；次路仍由 Compose 渲染，
    // 加载期间必须禁掉内核文字轨；失败后则显式关闭，不能继续留下 Managed-only 空态。
    if (state.primaryIndex == null && state.secondaryIndex != null) {
        return if (state.secondaryManaged || state.loading) {
            SubtitleRouting.Managed
        } else {
            SubtitleRouting.Off
        }
    }
    val selected = state.sources.firstOrNull { it.index == state.primaryIndex }
    if (selected != null) {
        // 已选中的可自管文本轨一律先由 App 接管；即使尚未发布 loading
        // 也不能退回 Auto 让语言引擎挑另一条轨。加载失败后显式回退到
        // 同一源对应的内核轨，保证选中身份确定。
        if (selected.isTextBased && !state.primaryRenderFailed) {
            return SubtitleRouting.Managed
        }
        return SubtitleRouting.Native(selected)
    }
    return SubtitleRouting.Auto
}

/** PlaybackInfo / Jellyfin 条目解析含真实网络，不能继承 viewModelScope 的主线程调度。 */
internal suspend fun <T> runPlaybackStartupRequest(block: suspend () -> T): T =
    withContext(Dispatchers.IO) { block() }

internal fun playbackStartFailureMessage(error: Throwable, fallback: String): String =
    error.localizedMessage?.takeIf { it.isNotBlank() } ?: fallback
