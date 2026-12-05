package com.zhangwenkang.cinefin.player.local.subtitle

import android.content.ContentResolver
import android.net.Uri
import com.zhangwenkang.cinefin.language.LanguageMatcher
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.player.core.domain.models.SubtitleAppearance
import com.zhangwenkang.cinefin.player.core.domain.models.SubtitleLayout
import com.zhangwenkang.cinefin.player.core.domain.models.SubtitleStyle
import com.zhangwenkang.cinefin.player.local.domain.PlayerExtraPreferences
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.settings.domain.Constants
import com.zhangwenkang.cinefin.settings.domain.models.Preference
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

enum class SubtitlePrimarySwitchFailure {
    DownloadFailed,
    InvalidContent,
}

/** 字幕面板与自研渲染层共用的状态 */
data class SubtitleOverlayState(
    /** 当前媒体的全部字幕源（面板的轨道列表） */
    val sources: List<PlayerSubtitleSource> = emptyList(),
    /** 主字幕源序号；null = 未选中（关闭，或没有可自管的字幕） */
    val primaryIndex: Int? = null,
    /** 次字幕源序号；null = 关闭 */
    val secondaryIndex: Int? = null,
    /** 主字幕的完整 cue 列表（渲染层按播放位置自己取当前句） */
    val primaryCues: List<SubtitleCue> = emptyList(),
    /**
     * 主字幕的原始 ASS/SSA 脚本（libass 渲染用；W16）。
     *
     * 非空 = 这条字幕是 ASS/SSA 源，特效（定位 / 字体 / 动画）交给 libass 还原； null = SRT / WebVTT 等纯文本源，由渲染层用 cue 现场生成
     * ASS（同样走 libass）， 生成失败或 libass 不可用时再退回 [primaryCues] 文本渲染。
     */
    val primaryAssScript: String? = null,
    /** 次字幕的完整 cue 列表 */
    val secondaryCues: List<SubtitleCue> = emptyList(),
    val delayMs: Long = 0L,
    /** 主字幕外观（libass / Compose / 内核原生单字幕统一使用） */
    val primaryStyle: SubtitleStyle = SubtitleStyle(),
    /** 次字幕外观（Compose 文本层使用） */
    val secondaryStyle: SubtitleStyle =
        SubtitleStyle(sizePercent = SubtitleStyle.SECONDARY_DEFAULT_SIZE_PERCENT),
    /** 主/次共享布局：间距与底部位置 */
    val layout: SubtitleLayout = SubtitleLayout(),
    /** 主字幕是否由自研渲染接管；false = 交给播放内核原生渲染（或没有字幕） */
    val primaryManaged: Boolean = false,
    /**
     * 主字幕源是否有可交给 App 侧 libass 的文本内容。
     *
     * mpv 双字幕据此决定「接管主字幕」还是「保留原生 + 百分比兜底」：图形字幕没有文本，不能隐藏原生轨。
     */
    val primaryTextRenderable: Boolean = false,
    /** 文本主字幕已尝试加载但拿不到可用内容：mpv 双字幕不能再隐藏原生轨，否则会整条字幕消失。 */
    val primaryRenderFailed: Boolean = false,
    /**
     * mpv 当前是否选中了原生字幕轨（包括映射不到 Jellyfin 源的情况）。
     *
     * 与 [primaryIndex] 是两件事：映射失败时 [primaryIndex] 为 null，但原生主字幕仍会渲染，双字幕必须为它预留空间； `sid=no`
     * 时才是真的没有主字幕。
     */
    val nativePrimaryActive: Boolean = false,
    /** 次字幕是否存在（次字幕只走自研渲染） */
    val secondaryManaged: Boolean = false,
    /** 最近一次选择 / 恢复不能落到次字幕的明确原因 */
    val secondaryUnavailableReason: SubtitleSecondaryUnavailableReason? = null,
    /** 用户切主字幕失败；失败时 [primaryIndex] 与内容仍是切换前的有效轨。 */
    val primarySwitchFailure: SubtitlePrimarySwitchFailure? = null,
    /** 正在识别的新主字幕源；当前主字幕在成功前保持不变。 */
    val primarySwitchIndex: Int? = null,
    /** 正在下载 / 解析字幕 */
    val loading: Boolean = false,
    /** 主字幕正在加载：路由层据此在「加载中」就禁用内核文字轨，避免闪一下原生字幕 */
    val primaryLoading: Boolean = false,
    /** 用户在当前媒体里显式关掉了字幕 */
    val disabledByUser: Boolean = false,
)

/**
 * 选择 mpv 主字幕时的安全路由（纯函数，便于单测）。
 *
 * - [selectedTrackId] 为 null：用户关闭主字幕，不抑制次字幕；
 * - 新主字幕能映射到 Jellyfin 源（[mappedSourceIndex] 非 null）：走 App 侧接管，不抑制；
 * - 新主字幕已选中但映射不到源：无法判断主 / 次是否同源，必须**立即**抑制次字幕， 不能等 `track-list` 异步回调（那段时间新原生主字幕已经可见、旧 Compose
 *   次字幕还在绘制）。
 */
fun shouldSuppressSecondaryForMpvPrimarySelection(
    selectedTrackId: Int?,
    mappedSourceIndex: Int?,
): Boolean = selectedTrackId != null && mappedSourceIndex == null

/**
 * 自研字幕管线：下载字幕文件 → 解析成 cue → 交给 Compose 覆盖层渲染。
 *
 * 为什么要有它（而不是直接用 Media3 的 SubtitleView）：
 * 1. Media3 没有字幕时间偏移 API，「延迟 ±0.05s 且立即生效」做不到；
 * 2. 一个 Player 同一时刻只能选一条文字轨，「双语次字幕」做不到；
 * 3. 字号 / 颜色 / 背景 / 描边 / 位置需要统一的面板入口，自绘最直接。
 *
 * 只处理文本字幕；图形字幕（PGS 等）与拿不到文件地址的字幕继续走播放内核原生渲染， 由 ViewModel 决定切换（见
 * `PlayerViewModel.applySubtitleRouting`）。
 */
class PlayerSubtitleController(
    private val scope: CoroutineScope,
    private val appPreferences: AppPreferences,
    /**
     * 本地媒体库字幕（VIDEO-48）：SAF `content://` 文档走 ContentResolver 读，树授权已覆盖读权限。
     *
     * null = 未装配（纯 JVM 单测 / 无本地库场景），`content://` 源按加载失败处理。
     */
    private val contentResolver: ContentResolver? = null,
    private val contentLoader: (suspend (PlayerSubtitleSource) -> String)? = null,
) {
    companion object {
        /** 延迟步长 0.05s（VIDEO-12），可调范围 ±10s */
        const val DELAY_STEP_MS = 50L
        const val DELAY_LIMIT_MS = 10_000L
    }

    private val _overlayState = MutableStateFlow(SubtitleOverlayState())
    val overlayState: StateFlow<SubtitleOverlayState> = _overlayState.asStateFlow()

    private var sources: List<PlayerSubtitleSource> = emptyList()
    private var primaryIndex: Int? = null
    private var secondaryIndex: Int? = null
    private var primaryCues: List<SubtitleCue> = emptyList()
    private var primaryAssScript: String? = null
    private var secondaryCues: List<SubtitleCue> = emptyList()
    private var primaryManaged = false
    private var primaryRenderFailed = false
    private var nativePrimaryActive = false
    /** 已为哪个主字幕序号发起过加载：在 publish() 唤醒 collector 前占位，避免同一源并发两次 loadSubtitle。 */
    private var primaryLoadStartedForIndex: Int? = null
    private var secondaryManaged = false
    private var secondaryUnavailableReason: SubtitleSecondaryUnavailableReason? = null
    private var primarySwitchFailure: SubtitlePrimarySwitchFailure? = null
    private var pendingPrimarySwitchIndex: Int? = null
    private var primaryLoading = false
    private var secondaryLoading = false
    private val loading: Boolean
        get() = primaryLoading || secondaryLoading

    private var disabledByUser = false

    private var delayMs = appPreferences.getValue(appPreferences.playerSubtitleDelayMs)
    private var appearance = SubtitleAppearancePreferences.read(appPreferences)

    /** 已下载 / 解析的字幕缓存：`媒体 id:源序号` → 内容（按媒体隔离，避免跨集串字幕） */
    private val subtitleCache = mutableMapOf<String, LoadedSubtitle>()

    /** 一次下载的产物：cue 列表（文本 / 双语） + ASS 原文（libass） */
    private data class LoadedSubtitle(
        val cues: List<SubtitleCue>,
        val assScript: String?,
        val failure: SubtitleSecondaryUnavailableReason? = null,
    )

    private var mediaId: String = ""
    private var selectionScope: SubtitleSelectionScope? = null
    private var manualSelectionActive = false

    private var primaryLoadJob: Job? = null
    private var secondaryLoadJob: Job? = null

    init {
        publish()
    }

    val currentPrimarySource: PlayerSubtitleSource?
        get() = sources.firstOrNull { it.index == primaryIndex }

    /**
     * 换集 / 换片时调用：替换源清单并按语言偏好重新自动选择。
     *
     * [mediaId] 用于隔离解析缓存——不同集的字幕源序号可能重复（每集都有「字幕 3」）， 只按序号缓存会把上一集的字幕串到下一集。
     */
    internal fun reset(
        mediaId: String,
        sources: List<PlayerSubtitleSource>,
        selectionScope: SubtitleSelectionScope? = null,
        /** 无有效手动覆盖时才采用的默认主字幕；已有主 / 次或显式关闭时不得覆盖。 */
        defaultPrimaryIndex: Int? = null,
        /** mpv 继续由原生 `sid` 自动选主字幕；次字幕只在用户选择 / 手动记忆时加载。 */
        autoSecondary: Boolean = true,
        /** 同一次播放内切内核前的运行时选择；优先于持久化与自动选择，但不会写入手动记忆。 */
        capturedSelection: SubtitleSelectionSnapshot? = null,
    ) {
        primaryLoadJob?.cancel()
        secondaryLoadJob?.cancel()
        subtitleCache.clear()
        this.mediaId = mediaId
        this.selectionScope =
            selectionScope
                ?: SubtitleSelectionScope.create(
                    serverId = null,
                    userId = null,
                    itemId = mediaId,
                )
        this.sources = sources
        primaryIndex = null
        secondaryIndex = null
        primaryCues = emptyList()
        primaryAssScript = null
        secondaryCues = emptyList()
        primaryManaged = false
        primaryRenderFailed = false
        nativePrimaryActive = false
        primaryLoadStartedForIndex = null
        secondaryManaged = false
        secondaryUnavailableReason = null
        primarySwitchFailure = null
        pendingPrimarySwitchIndex = null
        primaryLoading = false
        secondaryLoading = false
        disabledByUser = false
        manualSelectionActive = false
        migrateLegacySelectionIfMatching()
        /* W86-B：有效单片覆盖先于全局模式 / 语言；没有记录或序号在当前清单失效才自动选择。 */
        val persisted =
            this.selectionScope?.let { scope ->
                PlayerSubtitleSelection.restoreScoped(
                    selection = readScopedSelection(scope),
                    scope = scope,
                    sources = sources,
                )
            }
        val captured = PlayerSubtitleSelection.restoreCaptured(capturedSelection, sources)
        val restored = captured ?: persisted
        manualSelectionActive =
            persisted != null &&
                (captured == null ||
                    (captured.primaryIndex == persisted.primaryIndex &&
                        captured.secondaryIndex == persisted.secondaryIndex &&
                        captured.disabledByUser == persisted.disabledByUser))
        if (restored == null) {
            autoSelect(autoSecondary = autoSecondary)
            defaultPrimaryIndex?.let(::applyDefaultPrimary)
        } else {
            disabledByUser = restored.disabledByUser
            applyPrimary(restored.primaryIndex, persist = false)
            applySecondary(restored.secondaryIndex, persist = false)
            secondaryUnavailableReason = restored.secondaryUnavailableReason
            publish()
        }
    }

    internal fun replaceSideloadSources(mediaId: String, remaining: List<PlayerSubtitleSource>) {
        if (this.mediaId != mediaId) return
        val base = SideloadedSubtitleStore.INDEX_BASE
        val previous = sources
        fun remap(index: Int?): Int? {
            if (index == null || index < base) return index
            val uri = previous.firstOrNull { it.index == index }?.uri ?: return null
            return remaining.firstOrNull { it.uri == uri }?.index
        }

        sources = previous.filter { it.index < base } + remaining
        val primary = remap(primaryIndex)
        val secondary = remap(secondaryIndex)
        val changed = primary != primaryIndex || secondary != secondaryIndex
        // A parsed file and an in-flight switch both belong to the original file at that index.
        previous
            .filter { it.index >= base && remap(it.index) != it.index }
            .forEach { subtitleCache.remove(subtitleCacheKey(it)) }
        if (
            primary != primaryIndex || remap(pendingPrimarySwitchIndex) != pendingPrimarySwitchIndex
        ) {
            applyPrimary(primary, persist = false)
        }
        if (secondary != secondaryIndex) applySecondary(secondary, persist = false)
        if (changed && manualSelectionActive) rememberManualSelection()
        publish()
    }

    /** 手动选主字幕；null = 关闭 */
    fun selectPrimary(index: Int?) {
        primarySwitchFailure = null
        pendingPrimarySwitchIndex = null
        if (index != null) {
            val source = sources.firstOrNull { it.index == index } ?: return
            if (source.isTextBased) {
                assignPrimary(index)
                return
            }
            // 图形字幕没有可交给自研层的文本：保留在源序号上，由路由交给内核原生渲染。
            disabledByUser = false
            if (secondaryIndex == index) {
                applySecondary(null, persist = false)
            }
            applyPrimary(index, persist = false)
            rememberManualSelection()
            publish()
            return
        }
        disabledByUser = sources.isNotEmpty()
        applyPrimary(null, persist = false)
        applySecondary(null, persist = false)
        rememberManualSelection()
        publish()
    }

    /**
     * 用户切主字幕的事务式入口：新源下载并解析成功后才替换当前主字幕。
     *
     * 失败只发布 [SubtitleOverlayState.primarySwitchFailure]，保留原主字幕内容和播放路由。
     */
    fun selectPrimaryPreservingCurrent(index: Int?) {
        if (index == null) {
            selectPrimary(null)
            return
        }
        val source = sources.firstOrNull { it.index == index } ?: return
        if (primaryIndex == index) {
            // A default or restored primary can still be loading when import selects it again.
            // Only a pending switch to another track should be cancelled by reselecting this one.
            if (pendingPrimarySwitchIndex != null) {
                primaryLoadJob?.cancel()
                primaryLoadJob = null
                primaryLoadStartedForIndex = null
                pendingPrimarySwitchIndex = null
                primaryLoading = false
            }
            if (source.isTextBased && !primaryManaged && primaryLoadJob?.isActive != true) {
                applyPrimary(index, persist = false)
            }
            primarySwitchFailure = null
            publish()
            return
        }
        if (!source.isTextBased) {
            selectPrimary(index)
            return
        }

        primaryLoadJob?.cancel()
        primaryLoadStartedForIndex = null
        pendingPrimarySwitchIndex = index
        primarySwitchFailure = null
        primaryLoading = true
        publish()
        primaryLoadJob =
            loadSubtitle(source, isPrimary = true) { loaded ->
                primaryLoading = false
                if (pendingPrimarySwitchIndex != source.index) return@loadSubtitle
                pendingPrimarySwitchIndex = null
                val failure =
                    when {
                        loaded.failure == SubtitleSecondaryUnavailableReason.DownloadFailed ->
                            SubtitlePrimarySwitchFailure.DownloadFailed
                        loaded.failure != null ||
                            (loaded.cues.isEmpty() && loaded.assScript == null) ->
                            SubtitlePrimarySwitchFailure.InvalidContent
                        else -> null
                    }
                if (failure != null) {
                    primarySwitchFailure = failure
                    publish()
                    return@loadSubtitle
                }
                if (secondaryIndex == source.index) {
                    applySecondary(null, persist = false)
                }
                disabledByUser = false
                primaryIndex = source.index
                primaryCues = loaded.cues
                primaryAssScript = loaded.assScript
                primaryManaged = true
                primaryRenderFailed = false
                rememberLanguage(appPreferences.preferredSubtitleLanguages, source, false)
                rememberManualSelection()
                publish()
            }
    }

    internal fun rejectInvalidPrimaryContent() {
        primarySwitchFailure = SubtitlePrimarySwitchFailure.InvalidContent
        publish()
    }

    /** 手动选次字幕；null = 关闭 */
    fun selectSecondary(index: Int?) {
        if (index != null) {
            assignSecondary(index)
            return
        }
        applySecondary(index, persist = true)
        rememberManualSelection()
        publish()
    }

    /**
     * 把一条文本轨分配到主路。
     *
     * 若它当前在次路，只清空次路，不经过「用户显式关闭」语义，避免把 [disabledByUser] 写脏。
     */
    fun assignPrimary(index: Int) {
        val source = sources.firstOrNull { it.index == index && it.isTextBased } ?: return
        val next =
            SubtitleTrackAssignment.assignPrimary(
                SubtitleTrackPair(primaryIndex, secondaryIndex),
                source.index,
            )
        disabledByUser = false
        if (next.secondaryIndex == null && secondaryIndex != null) {
            applySecondary(null, persist = false)
        }
        applyPrimary(next.primaryIndex, persist = true)
        rememberManualSelection()
        publish()
    }

    /**
     * 把一条文本轨分配到次路。
     *
     * 若它当前在主路，清空主路并保持「非用户关闭」状态；次路渲染会由路由层抑制内核文字轨。
     */
    fun assignSecondary(index: Int) {
        val source =
            sources.firstOrNull { it.index == index }
                ?: run {
                    secondaryUnavailableReason = SubtitleSecondaryUnavailableReason.StaleTrack
                    publish()
                    return
                }
        source.secondaryUnavailableReason()?.let { reason ->
            secondaryUnavailableReason = reason
            publish()
            return
        }
        val next =
            SubtitleTrackAssignment.assignSecondary(
                SubtitleTrackPair(primaryIndex, secondaryIndex),
                source.index,
            )
        disabledByUser = false
        secondaryUnavailableReason = null
        if (next.primaryIndex == null && primaryIndex != null) {
            applyPrimary(null, persist = false)
        }
        applySecondary(next.secondaryIndex, persist = true)
        rememberManualSelection()
        publish()
    }

    /** 主 / 次互换：调用方先确认两边都是不同文本轨。 */
    fun swapPrimarySecondary() {
        val next =
            SubtitleTrackAssignment.swap(SubtitleTrackPair(primaryIndex, secondaryIndex)) ?: return
        val primarySource = sources.firstOrNull { it.index == next.primaryIndex }
        val secondarySource = sources.firstOrNull { it.index == next.secondaryIndex }
        if (primarySource?.isTextBased != true || secondarySource?.isTextBased != true) return
        disabledByUser = false
        secondaryUnavailableReason = null
        applyPrimary(next.primaryIndex, persist = true)
        applySecondary(next.secondaryIndex, persist = true)
        rememberManualSelection()
        publish()
    }

    /** 「自动选择」入口：丢掉本媒体的手动记忆，按当前模式 / 语言优先级重新挑选。 */
    fun autoSelectAndForgetManual(autoSecondary: Boolean = true) {
        disabledByUser = false
        manualSelectionActive = false
        removeManualSelectionForCurrentItem()
        autoSelect(autoSecondary = autoSecondary)
    }

    /**
     * 应用已写入偏好的全局模式 / 语言。
     *
     * 有效单片覆盖优先：存在时保持当前选择与 scoped 记录不变并返回 false。无覆盖时才按全局规则更新有效状态； 这里只更新当前 overlay，不写单片机记录，避免“全局
     * off”被伪装成用户关闭当前片。
     */
    fun applyGlobalSelection(autoSecondary: Boolean = true): Boolean {
        if (hasManualSelectionForCurrentItem()) {
            publish()
            return false
        }
        val mode = appPreferences.getValue(appPreferences.subtitleMode)
        disabledByUser = mode == Constants.SubtitleMode.OFF && sources.isNotEmpty()
        autoSelect(autoSecondary = autoSecondary && mode != Constants.SubtitleMode.OFF)
        return true
    }

    /** 只丢掉手动记忆与关闭态，让内核自己重选（mpv `sid=auto` 用，避免预加载主字幕文件）。 */
    fun forgetManualSelectionForAuto() {
        disabledByUser = false
        manualSelectionActive = false
        removeManualSelectionForCurrentItem()
        publish()
    }

    /** 当前片是否有有效 / 显式关闭的手动覆盖；供 mpv 在轨道就绪后恢复原生 sid。 */
    fun hasManualSelectionForCurrentItem(): Boolean =
        manualSelectionActive && selectionScope?.let { readScopedSelection(it) != null } == true

    /** 当前片的手动覆盖快照；无 scope 或无记录时为 null。 */
    fun currentManualSelection(): ScopedSubtitleSelection? =
        selectionScope?.let(::readScopedSelection)

    /** 用户手动把一条 mpv 源选为主字幕：像 Exo 一样记住主语言，供下一集自动选轨。 */
    fun rememberPrimaryLanguage(index: Int) {
        val source = sources.firstOrNull { it.index == index && !it.isGraphic } ?: return
        rememberLanguage(appPreferences.preferredSubtitleLanguages, source, isSecondary = false)
    }

    /**
     * 主字幕要占用当前次字幕轨时，清掉次路但不写手动记忆 / 不标记用户关闭。
     *
     * 供 mpv 主字幕切 `sid` 前使用；写入记忆由调用方在同步主字幕源序号后统一完成。
     */
    fun clearSecondaryForReassignment() {
        if (secondaryIndex == null && !secondaryManaged && !secondaryLoading) return
        applySecondary(null, persist = false)
        publish()
    }

    /**
     * 仅因渲染安全临时关闭次字幕（mpv 主字幕无法映射到源，无法判断是否同源）。
     *
     * 不写手动选择记忆：问题解除后用户仍能按原记忆恢复次字幕。
     */
    fun suppressSecondaryForSafety() {
        if (secondaryIndex == null && !secondaryManaged && !secondaryLoading) return
        applySecondary(null, persist = false)
        publish()
    }

    /**
     * mpv 主字幕仍由原生 `sid` 选择；把对应源序号同步进来。
     *
     * 序号变化时丢掉上一条主字幕的内容：渲染层可能在双字幕期间用这份内容接管主字幕，留着旧源会画出与 `sid` 不一致的另一句。真正需要内容时由
     * [ensurePrimaryContentAvailable] 按需加载，单字幕原生路径不额外下载。
     */
    fun syncPrimaryIndex(
        index: Int?,
        rememberManual: Boolean = false,
    ) {
        pendingPrimarySwitchIndex = null
        if (rememberManual || primaryIndex != index) primarySwitchFailure = null
        if (primaryIndex == index) {
            if (rememberManual) rememberManualSelection()
            return
        }
        primaryIndex = index
        primaryLoadJob?.cancel()
        primaryLoadJob = null
        primaryCues = emptyList()
        primaryAssScript = null
        primaryManaged = false
        primaryRenderFailed = false
        primaryLoading = false
        primaryLoadStartedForIndex = null
        // 立刻让覆盖层丢掉上一条主字幕：切轨期间宁可短暂空一帧，也不能继续画旧轨的内容。
        if (rememberManual) rememberManualSelection()
        publish()
    }

    /**
     * 同步「mpv 是否选中了原生主字幕」。
     *
     * 由 ViewModel 从实际轨道状态得出，与 [syncPrimaryIndex] 的映射结果相互独立：映射失败时原生主字幕仍然存在，
     * 渲染层需要据此走保守预留，而不是把它当成「没有主字幕」。
     */
    fun setNativePrimaryActive(active: Boolean) {
        if (nativePrimaryActive == active) return
        nativePrimaryActive = active
        publish()
    }

    /**
     * mpv 双字幕：主字幕改由 App 侧 libass 渲染时，按当前主字幕序号补加载文本内容。
     *
     * 只写渲染状态（cue / ASS / [SubtitleOverlayState.primaryManaged]），不改变选择、不写语言记忆、不触发自动选择；
     * 单字幕仍由内核原生渲染时不会走到这里。图形字幕没有可交给 libass 的文本，保持原生兜底。
     */
    fun ensurePrimaryContentAvailable() {
        // 同一主字幕源加载失败后不再重试：渲染层会恢复 mpv 原生轨，避免「缓存空结果 → 同步回调 → publish」
        // 在每个 overlay 状态上循环空转。换轨时 syncPrimaryIndex() 会重置失败态，重试只发生在换源之后。
        if (primaryManaged || primaryRenderFailed || primaryLoadJob?.isActive == true) return
        val source = sources.firstOrNull { it.index == primaryIndex } ?: return
        if (!source.isTextBased) return
        // publish() 会唤醒同一个 collector；先按序号占位，避免它在 primaryLoadJob 赋值前再次进入并重复下载。
        if (primaryLoadStartedForIndex == source.index) return
        primaryLoadStartedForIndex = source.index
        // 先发布加载态：面板与路由需要知道主字幕仍在准备；接管与否由 primaryTextRenderable 决定，不依赖加载时机。
        primaryLoading = true
        publish()
        primaryLoadJob =
            loadSubtitle(source, isPrimary = true) { loaded ->
                primaryLoading = false
                primaryLoadStartedForIndex = null
                if (primaryIndex == source.index) {
                    primaryCues = loaded.cues
                    primaryAssScript = loaded.assScript
                    primaryManaged = loaded.assScript != null || loaded.cues.isNotEmpty()
                    primaryRenderFailed = !primaryManaged
                }
                publish()
            }
    }

    /** 从偏好重新读延迟 / 外观（设置页改动后调用） */
    fun refreshFromPreferences() {
        delayMs = appPreferences.getValue(appPreferences.playerSubtitleDelayMs)
        appearance = SubtitleAppearancePreferences.read(appPreferences)
        publish()
    }

    fun adjustDelay(deltaMs: Long) {
        setDelay(this.delayMs + deltaMs)
    }

    fun setDelay(delayMs: Long) {
        this.delayMs = delayMs.coerceIn(-DELAY_LIMIT_MS, DELAY_LIMIT_MS)
        appPreferences.setValue(appPreferences.playerSubtitleDelayMs, this.delayMs)
        publish()
    }

    /** 主 / 次 / 布局一次性更新并自动保存（面板每次改动即时调用） */
    fun updateAppearance(appearance: SubtitleAppearance) {
        this.appearance = appearance
        SubtitleAppearancePreferences.write(appPreferences, appearance)
        publish()
    }

    // ---------- 内部：选择与加载 ----------

    private fun autoSelect(autoSecondary: Boolean = true) {
        val primary =
            PlayerSubtitleSelection.pickPrimary(
                mode = appPreferences.getValue(appPreferences.subtitleMode),
                priority =
                    LanguageMatcher.parsePriority(
                        appPreferences.getValue(appPreferences.preferredSubtitleLanguages),
                        LanguageMatcher.DEFAULT_SUBTITLE_PRIORITY,
                    ),
                sources = sources,
            )
        applyPrimary(primary?.index, persist = false)
        val secondary =
            if (autoSecondary) {
                pickSecondary(excludeIndex = primary?.index)
            } else {
                null
            }
        applySecondary(secondary?.index, persist = false)
        publish()
    }

    /** 默认候选只影响本次播放的有效主轨，不写入手动覆盖。 */
    private fun applyDefaultPrimary(index: Int) {
        val source = sources.firstOrNull { it.index == index } ?: return
        disabledByUser = false
        val primary =
            if (source.isTextBased) {
                SubtitleTrackAssignment.assignPrimary(
                        SubtitleTrackPair(primaryIndex, secondaryIndex),
                        index,
                    )
                    .primaryIndex
            } else {
                index
            }
        if (secondaryIndex == index) {
            applySecondary(null, persist = false)
        }
        applyPrimary(primary, persist = false)
        publish()
    }

    /** 次字幕：只在用户设置过次字幕语言时自动选；永远不与主字幕同源 */
    private fun pickSecondary(excludeIndex: Int?): PlayerSubtitleSource? {
        val raw = appPreferences.getValue(appPreferences.secondarySubtitleLanguages)
        val priority = LanguageMatcher.parsePriority(raw, emptyList())
        return PlayerSubtitleSelection.pickSecondary(
            priority = priority,
            sources = sources,
            excludeIndex = excludeIndex,
        )
    }

    /** 写入手动选择记忆（切码率 / 换内核重启后由 [reset] 恢复） */
    private fun rememberManualSelection() {
        val scope = selectionScope ?: return
        manualSelectionActive = true
        val selection =
            ScopedSubtitleSelection(
                scope = scope,
                primaryIndex = primaryIndex ?: ScopedSubtitleSelection.NO_INDEX,
                secondaryIndex = secondaryIndex ?: ScopedSubtitleSelection.NO_INDEX,
            )
        val existing =
            ScopedSubtitleSelection.decodeAll(
                    appPreferences.getValue(PlayerExtraPreferences.subtitleManualSelectionsV2)
                )
                .filterNot { it.scope == scope }
        appPreferences.setValue(
            PlayerExtraPreferences.subtitleManualSelectionsV2,
            (existing + selection).joinToString("\n") { it.encode() },
        )
    }

    private fun readScopedSelection(scope: SubtitleSelectionScope): ScopedSubtitleSelection? =
        ScopedSubtitleSelection.decodeAll(
                appPreferences.getValue(PlayerExtraPreferences.subtitleManualSelectionsV2)
            )
            .lastOrNull { it.scope == scope }

    private fun removeManualSelectionForCurrentItem() {
        val scope = selectionScope ?: return
        val remaining =
            ScopedSubtitleSelection.decodeAll(
                    appPreferences.getValue(PlayerExtraPreferences.subtitleManualSelectionsV2)
                )
                .filterNot { it.scope == scope }
        appPreferences.setValue(
            PlayerExtraPreferences.subtitleManualSelectionsV2,
            remaining.joinToString("\n") { it.encode() },
        )
    }

    /**
     * 旧键只保存 itemId；只有当前 item 命中时才写入当前 server / user 命名空间。
     *
     * V2 已有同 scope 记录时以新记录为准，旧键仅清除，避免旧值复活覆盖新选择。
     */
    private fun migrateLegacySelectionIfMatching() {
        val scope = selectionScope ?: return
        val legacy =
            SubtitleManualSelection.decode(
                appPreferences.getValue(PlayerExtraPreferences.subtitleManualSelection)
            ) ?: return
        if (legacy.mediaId != scope.itemId) return
        if (readScopedSelection(scope) == null) {
            val migrated =
                ScopedSubtitleSelection(
                    scope = scope,
                    primaryIndex = legacy.primaryIndex,
                    secondaryIndex = legacy.secondaryIndex,
                )
            val existing =
                ScopedSubtitleSelection.decodeAll(
                        appPreferences.getValue(PlayerExtraPreferences.subtitleManualSelectionsV2)
                    )
                    .filterNot { it.scope == scope }
            appPreferences.setValue(
                PlayerExtraPreferences.subtitleManualSelectionsV2,
                (existing + migrated).joinToString("\n") { it.encode() },
            )
        }
        appPreferences.setValue(PlayerExtraPreferences.subtitleManualSelection, "")
    }

    private fun applyPrimary(
        index: Int?,
        persist: Boolean,
    ) {
        pendingPrimarySwitchIndex = null
        primarySwitchFailure = null
        primaryIndex = index
        primaryLoadJob?.cancel()
        primaryLoadJob = null
        primaryLoadStartedForIndex = null

        val source = sources.firstOrNull { it.index == index }
        if (index == null || source == null || !source.isTextBased) {
            primaryCues = emptyList()
            primaryAssScript = null
            primaryManaged = false
            primaryRenderFailed = false
            primaryLoading = false
            return
        }
        if (persist) {
            rememberLanguage(appPreferences.preferredSubtitleLanguages, source, isSecondary = false)
        }
        // 换源时先把旧 cue 清掉，避免短暂显示上一条字幕的内容
        primaryCues = emptyList()
        primaryAssScript = null
        primaryManaged = false
        primaryRenderFailed = false
        primaryLoadJob =
            loadSubtitle(source, isPrimary = true) { loaded ->
                if (primaryIndex == source.index) {
                    primaryCues = loaded.cues
                    // ASS/SSA 原文直接给 libass；SRT 等由渲染层现场生成 ASS（同样走 libass）
                    primaryAssScript = loaded.assScript
                    primaryManaged = loaded.assScript != null || loaded.cues.isNotEmpty()
                    primaryRenderFailed = !primaryManaged
                    publish()
                }
            }
    }

    private fun applySecondary(
        index: Int?,
        persist: Boolean,
    ) {
        secondaryIndex = index
        secondaryLoadJob?.cancel()
        secondaryLoadJob = null

        val source = sources.firstOrNull { it.index == index }
        if (index == null) {
            secondaryCues = emptyList()
            secondaryManaged = false
            secondaryLoading = false
            secondaryUnavailableReason = null
            return
        }
        if (source == null) {
            secondaryCues = emptyList()
            secondaryManaged = false
            secondaryLoading = false
            secondaryUnavailableReason = SubtitleSecondaryUnavailableReason.StaleTrack
            return
        }
        source.secondaryUnavailableReason()?.let { reason ->
            secondaryCues = emptyList()
            secondaryManaged = false
            secondaryLoading = false
            secondaryUnavailableReason = reason
            return
        }
        secondaryUnavailableReason = null
        if (persist) {
            rememberLanguage(appPreferences.secondarySubtitleLanguages, source, isSecondary = true)
        }
        secondaryCues = emptyList()
        secondaryManaged = false
        secondaryLoadJob =
            loadSubtitle(source, isPrimary = false) { loaded ->
                if (secondaryIndex == source.index) {
                    secondaryCues = loaded.cues
                    val reason =
                        loaded.failure
                            ?: SubtitleSecondaryUnavailableReason.InvalidContent.takeIf {
                                loaded.cues.isEmpty()
                            }
                    secondaryManaged = reason == null && loaded.cues.isNotEmpty()
                    secondaryUnavailableReason = reason
                    if (reason != null) {
                        subtitleCache.remove(subtitleCacheKey(source))
                    }
                    publish()
                }
            }
    }

    /** 把选中的语言提到优先级列表最前，下一集 / 下一个视频自动沿用 */
    private fun rememberLanguage(
        preference: Preference<String>,
        source: PlayerSubtitleSource,
        isSecondary: Boolean,
    ) {
        if (!appPreferences.getValue(appPreferences.rememberTrackSelection)) return
        val updated =
            PlayerSubtitleSelection.promotedLanguagePriority(
                current = appPreferences.getValue(preference),
                language = source.language,
                isSecondary = isSecondary,
            ) ?: return
        appPreferences.setValue(preference, updated)
    }

    /** 下载 + 解析（cue 列表 + ASS 原文）；命中缓存直接回调，返回 null 表示没有异步任务 */
    private fun loadSubtitle(
        source: PlayerSubtitleSource,
        isPrimary: Boolean,
        onReady: (LoadedSubtitle) -> Unit,
    ): Job? {
        val cacheKey = subtitleCacheKey(source)
        val cached = subtitleCache[cacheKey]
        if (cached != null) {
            onReady(cached)
            return null
        }
        if (isPrimary) primaryLoading = true else secondaryLoading = true
        return scope.launch {
            val loaded = withContext(Dispatchers.IO) { loadSubtitleContent(source) }
            if (loaded.failure == null && (loaded.cues.isNotEmpty() || loaded.assScript != null)) {
                subtitleCache[cacheKey] = loaded
            }
            if (isPrimary) primaryLoading = false else secondaryLoading = false
            Timber.d(
                "字幕解析完成: index=%d, cues=%d, ass=%b, failure=%s",
                source.index,
                loaded.cues.size,
                loaded.assScript != null,
                loaded.failure,
            )
            onReady(loaded)
        }
    }

    private fun subtitleCacheKey(source: PlayerSubtitleSource): String = "$mediaId:${source.index}"

    private suspend fun loadSubtitleContent(source: PlayerSubtitleSource): LoadedSubtitle {
        val content =
            try {
                contentLoader?.invoke(source)
                    ?: retryOnce(
                        delayMs = SUBTITLE_DOWNLOAD_RETRY_DELAY_MS,
                        label = "字幕下载（index=${source.index}）",
                    ) {
                        download(source.uri)
                    }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                // 不打印完整地址：Jellyfin 的 DeliveryUrl 里带 ApiKey
                Timber.w(failure, "字幕加载失败（index=%d）", source.index)
                return LoadedSubtitle(
                    cues = emptyList(),
                    assScript = null,
                    failure = SubtitleSecondaryUnavailableReason.DownloadFailed,
                )
            }

        val cues =
            try {
                SubtitleParser.parse(content, source.codec)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Throwable) {
                Timber.w(failure, "字幕解析失败（index=%d）", source.index)
                return LoadedSubtitle(
                    cues = emptyList(),
                    assScript = null,
                    failure = SubtitleSecondaryUnavailableReason.InvalidContent,
                )
            }
        return LoadedSubtitle(
            cues = cues,
            assScript = assScriptOf(content, source.codec, cues),
        )
    }

    /**
     * ASS / SSA 源直接透传原始脚本（特效交给 libass）；SRT / WebVTT 返回 null， 由渲染层按当前画面尺寸生成 ASS（见
     * `PlayerSubtitleOverlay` / [AssSubtitleScript]）。
     */
    private fun assScriptOf(
        content: String,
        codec: String,
        cues: List<SubtitleCue>,
    ): String? =
        when (SubtitleParser.detectCodec(content) ?: codec.lowercase()) {
            "ass",
            "ssa" ->
                if (cues.isNotEmpty() || SubtitleParser.hasAssEvent(content))
                    AssSubtitleScript.normalize(content)
                else null
            else -> null
        }

    private fun publish() {
        _overlayState.value =
            SubtitleOverlayState(
                sources = sources,
                primaryIndex = primaryIndex,
                secondaryIndex = secondaryIndex,
                primaryCues = primaryCues,
                primaryAssScript = primaryAssScript,
                secondaryCues = secondaryCues,
                delayMs = delayMs,
                primaryStyle = appearance.primary,
                secondaryStyle = appearance.secondary,
                layout = appearance.layout,
                primaryManaged = primaryManaged,
                primaryTextRenderable =
                    sources.firstOrNull { it.index == primaryIndex }?.isTextBased == true,
                primaryRenderFailed = primaryRenderFailed,
                nativePrimaryActive = nativePrimaryActive,
                secondaryManaged = secondaryManaged,
                secondaryUnavailableReason = secondaryUnavailableReason,
                primarySwitchFailure = primarySwitchFailure,
                primarySwitchIndex = pendingPrimarySwitchIndex,
                loading = loading,
                primaryLoading = primaryLoading,
                disabledByUser = disabledByUser,
            )
    }

    // ---------- 文件下载与解码 ----------

    /**
     * 读取字幕内容。
     *
     * W27：除 Jellyfin 的 HTTP 地址外，本机侧载字幕用 `file://` 地址（导入时已复制到 App 私有目录）， 不能强转
     * HttpURLConnection，需要单独走文件读取。
     *
     * VIDEO-48：本地媒体库的外挂字幕留在用户目录里（SAF `content://`，不拷贝），走 ContentResolver 读。
     */
    private fun download(uri: String): String {
        if (uri.startsWith("content:", ignoreCase = true)) {
            val resolver =
                contentResolver
                    ?: throw IllegalStateException("content:// 字幕需要 ContentResolver（未装配）")
            val bytes =
                resolver.openInputStream(Uri.parse(uri))?.use { it.readBytes() }
                    ?: throw IllegalStateException("SAF 字幕文件打不开：授权失效或文件已移走")
            return decodeText(bytes)
        }
        if (uri.startsWith("file:")) {
            return decodeText(File(URI(uri)).readBytes())
        }
        val connection =
            (URL(uri).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                requestMethod = "GET"
            }
        try {
            if (connection.responseCode !in 200..299) {
                throw IllegalStateException("HTTP ${connection.responseCode}")
            }
            return decodeText(connection.inputStream.use { it.readBytes() })
        } finally {
            connection.disconnect()
        }
    }

    /**
     * 字幕文件编码识别：先看 BOM，再严格试 UTF-8，失败退回 GB18030。
     *
     * 老中文字幕常用 GBK/GB18030，直接按 UTF-8 读会整段乱码；这里先严格解码， 一旦有非法字节就交给 GB18030（GBK 的超集，能覆盖绝大多数中文老字幕）。
     */
    private fun decodeText(bytes: ByteArray): String {
        if (
            bytes.size >= 3 &&
                bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() &&
                bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        return try {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            String(bytes, Charset.forName("GB18030"))
        }
    }
}
