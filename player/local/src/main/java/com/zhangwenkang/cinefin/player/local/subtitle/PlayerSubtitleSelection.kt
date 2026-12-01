package com.zhangwenkang.cinefin.player.local.subtitle

import com.zhangwenkang.cinefin.language.LanguageMatcher
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.settings.domain.Constants
import timber.log.Timber

/** 某条字幕为何不能作为次字幕；用于面板与恢复路径共用同一 fail-closed 原因。 */
enum class SubtitleSecondaryUnavailableReason {
    GraphicOnly,
    DeliveryUrlMissing,
    StaleTrack,
    DownloadFailed,
    InvalidContent,
}

fun PlayerSubtitleSource.secondaryUnavailableReason(): SubtitleSecondaryUnavailableReason? =
    when {
        isGraphic -> SubtitleSecondaryUnavailableReason.GraphicOnly
        !isTextBased -> SubtitleSecondaryUnavailableReason.DeliveryUrlMissing
        else -> null
    }

/** 旧单槽字幕记忆（W74 #14②）：只作为 W86-B 一次性迁移源，新写入不得使用。 */
data class SubtitleManualSelection(
    val mediaId: String,
    val primaryIndex: Int,
    val secondaryIndex: Int,
) {
    fun encode(): String = "$mediaId|$primaryIndex|$secondaryIndex"

    companion object {
        /** 没有可恢复的序号 */
        const val NO_INDEX = -1

        fun decode(raw: String?): SubtitleManualSelection? {
            val parts = raw?.split('|') ?: return null
            if (parts.size != 3) return null
            val mediaId = parts[0].takeIf { it.isNotBlank() } ?: return null
            val primary = parts[1].toIntOrNull() ?: return null
            val secondary = parts[2].toIntOrNull() ?: return null
            return SubtitleManualSelection(mediaId, primary, secondary)
        }
    }
}

/**
 * 单片字幕偏好的隔离命名空间。
 *
 * 规范键严格为 `serverId|userId|itemId` 三段。缺失的 server / user 用 `-` 显式降级； itemId 不接受空值或占位符。任一段含 `|`
 * 时无法无歧义编码，因此拒绝建键而不是猜测。
 */
data class SubtitleSelectionScope(
    val serverId: String,
    val userId: String,
    val itemId: String,
) {
    fun encode(): String = "$serverId|$userId|$itemId"

    companion object {
        const val UNKNOWN = "-"

        fun create(
            serverId: String?,
            userId: String?,
            itemId: String,
        ): SubtitleSelectionScope? {
            val item = itemId.trim()
            if (item.isBlank() || item == UNKNOWN || '|' in item) return null
            val server = canonicalOptional(serverId) ?: return null
            val user = canonicalOptional(userId) ?: return null
            return SubtitleSelectionScope(server, user, item)
        }

        fun decode(raw: String?): SubtitleSelectionScope? {
            val parts = raw?.split('|') ?: return null
            if (parts.size != 3) return null
            val server = parts[0]
            val user = parts[1]
            val item = parts[2]
            if (server != server.trim() || user != user.trim() || item != item.trim()) return null
            if (server.isBlank() || user.isBlank()) return null
            if (item.isBlank() || item == UNKNOWN) return null
            return SubtitleSelectionScope(server, user, item)
        }

        private fun canonicalOptional(value: String?): String? {
            val trimmed = value?.trim()
            if (trimmed.isNullOrEmpty()) return UNKNOWN
            return trimmed.takeIf { '|' !in it }
        }
    }
}

/**
 * 单片主 / 次字幕覆盖。
 *
 * 一行保存一条记录：`serverId|userId|itemId|primaryIndex|secondaryIndex`。 `-1`
 * 表示该路显式关闭；任何负数、缺失段或非法键都令该行整体失效。
 */
data class ScopedSubtitleSelection(
    val scope: SubtitleSelectionScope,
    val primaryIndex: Int,
    val secondaryIndex: Int,
) {
    fun encode(): String = "${scope.encode()}|$primaryIndex|$secondaryIndex"

    companion object {
        const val NO_INDEX = -1

        fun decode(raw: String?): ScopedSubtitleSelection? {
            val parts = raw?.split('|') ?: return null
            if (parts.size != 5) return null
            val scope =
                SubtitleSelectionScope.decode(parts.subList(0, 3).joinToString("|")) ?: return null
            val primary = parts[3].toIntOrNull()?.takeIf { it >= NO_INDEX } ?: return null
            val secondary = parts[4].toIntOrNull()?.takeIf { it >= NO_INDEX } ?: return null
            return ScopedSubtitleSelection(scope, primary, secondary)
        }

        /** 多行集合逐条解析；坏行只丢弃自己，不影响其他记录。 */
        fun decodeAll(raw: String?): List<ScopedSubtitleSelection> =
            raw.orEmpty().lineSequence().mapNotNull(::decode).toList()
    }
}

/** [SubtitleManualSelection] 在当前字幕源清单上的落点 */
data class RestoredSubtitleSelection(
    val primaryIndex: Int?,
    val secondaryIndex: Int?,
    val disabledByUser: Boolean,
    val secondaryUnavailableReason: SubtitleSecondaryUnavailableReason? = null,
)

/**
 * 一次播放会话内的字幕选择快照。
 *
 * 它与持久化的手动选择分开：自动选择通常不写偏好，但切内核仍必须恢复当下实际选中的主 / 副源。索引只在同一媒体的当前源清单内有效。
 */
internal data class SubtitleSelectionSnapshot(
    val primaryIndex: Int?,
    val secondaryIndex: Int?,
    val disabledByUser: Boolean,
    /** 主源文件身份；侧载序号可能随文件集合变化而漂移，恢复时必须同时核对。 */
    val primaryUri: String? = null,
    /** 次源文件身份；规则与 [primaryUri] 相同。 */
    val secondaryUri: String? = null,
)

/** 主 / 次字幕在 Jellyfin 源序号域的当前分配。 */
data class SubtitleTrackPair(
    val primaryIndex: Int? = null,
    val secondaryIndex: Int? = null,
) {
    val hasDistinctTracks: Boolean
        get() = primaryIndex != null && secondaryIndex != null && primaryIndex != secondaryIndex
}

/**
 * 单列表自由分配的纯函数。
 *
 * 主 / 次共用同一组源序号；任何一端分配到另一端的同一轨时，**清空原端**而不是留下同源双份。 这里只处理序号域，图形 / 原生限制与手动记忆写入由调用方负责。
 */
object SubtitleTrackAssignment {
    fun assignPrimary(
        current: SubtitleTrackPair,
        index: Int,
    ): SubtitleTrackPair =
        current.copy(
            primaryIndex = index,
            secondaryIndex = current.secondaryIndex.takeIf { it != index },
        )

    fun assignSecondary(
        current: SubtitleTrackPair,
        index: Int,
    ): SubtitleTrackPair =
        current.copy(
            primaryIndex = current.primaryIndex.takeIf { it != index },
            secondaryIndex = index,
        )

    /** 只有两端都是不同轨时才交换；否则返回 null，调用方据此禁用入口。 */
    fun swap(current: SubtitleTrackPair): SubtitleTrackPair? {
        if (!current.hasDistinctTracks) return null
        return SubtitleTrackPair(
            primaryIndex = current.secondaryIndex,
            secondaryIndex = current.primaryIndex,
        )
    }
}

/** mpv `track-list` 里一条字幕轨的最小映射信息：`id` 是原生 sid，不是 Jellyfin 源序号。 */
data class MpvSubtitleTrackRef(
    val id: Int,
    /** 由 MPVPlayer 的 external-filename 注册表解析出的 Jellyfin 源序号。 */
    val sourceIndex: Int? = null,
    /** 容器内嵌轨的 mpv `ff-index`，与 Jellyfin MediaStream.Index 使用同一 demux 流序号。 */
    val ffIndex: Int? = null,
    val label: String? = null,
    val language: String? = null,
    /** mpv `Format.codecs` / `sampleMimeType`；用于图形 / 文本类型一致性校验。 */
    val codec: String? = null,
)

/**
 * mpv 原生 sid 与 Jellyfin 字幕源序号的双向映射。
 *
 * 主字幕由 mpv `sid` 选择，次字幕由 Compose 按源文件加载；两者绝不能共用一个整数域。 只接受协议或播放器注册表给出的稳定身份： 外部轨使用
 * `external-filename` 对应的 Jellyfin 源，容器轨使用 `ff-index`；标题、语言和 sid 数值都不参与猜测。
 */
object MpvSubtitleTrackMapping {
    fun sourceIndexForTrack(
        track: MpvSubtitleTrackRef,
        sources: List<PlayerSubtitleSource>,
    ): Int? =
        track.sourceIndex?.takeIf { index -> sources.any { it.index == index } }
            ?: track.ffIndex?.takeIf { index -> sources.any { it.index == index } }

    /** 次字幕只接受可解析文本源；图形轨即使能按序号映射，也不能进 Compose 双语层。 */
    fun secondarySourceIndexForTrack(
        track: MpvSubtitleTrackRef,
        sources: List<PlayerSubtitleSource>,
    ): Int? {
        val index = sourceIndexForTrack(track, sources) ?: return null
        return index.takeIf { value -> sources.any { it.index == value && it.isTextBased } }
    }

    /** 把次字幕源序号反查回可选的 mpv 原生轨；映射不到时返回 null。 */
    fun trackForSource(
        sourceIndex: Int,
        tracks: List<MpvSubtitleTrackRef>,
        sources: List<PlayerSubtitleSource>,
    ): MpvSubtitleTrackRef? =
        tracks.filter { sourceIndexForTrack(it, sources) == sourceIndex }.singleOrNull()

    /**
     * mpv 单列表里需要补成“仅次字幕可用”的纯源文本轨。
     *
     * [representedSourceIndices] 必须由调用方用**同一套** native sid 映射得出（包含侧载路径、 唯一标题 / 语言与同序号兜底）；这里不再自行按标题
     * / 语言重算，避免侧载行重复出现。
     */
    fun unmappedTextSources(
        representedSourceIndices: Set<Int>,
        sources: List<PlayerSubtitleSource>,
    ): List<PlayerSubtitleSource> = sources.filter {
        it.isTextBased && it.index !in representedSourceIndices
    }
}

/**
 * 字幕选择逻辑（纯函数，便于单测钉死；W74 #14）。
 *
 * 主 / 次字幕都按用户在设置里给的**语言优先级**挑选；识别不出语言时的兜底策略见 [pickPrimary]。 手动选择另存
 * [SubtitleManualSelection]（同一媒体重启后恢复）与语言偏好（跨视频继承）。
 */
object PlayerSubtitleSelection {

    /** 手动选轨时把该语言提到优先级最前；纯函数供 controller 复用并单测。 */
    fun promotedLanguagePriority(
        current: String,
        language: String,
        isSecondary: Boolean,
    ): String? {
        val tag = language.takeIf { it.isNotBlank() } ?: return null
        val default = if (isSecondary) emptyList() else LanguageMatcher.DEFAULT_SUBTITLE_PRIORITY
        val priority = LanguageMatcher.parsePriority(current, default)
        val base = LanguageMatcher.baseOf(tag)
        val updated = listOf(tag) + priority.filterNot { LanguageMatcher.baseOf(it) == base }
        return LanguageMatcher.priorityToString(updated)
    }

    /**
     * 主字幕：沿用语言优先级；优先级都没命中时按「默认轨兜底」。
     *
     * 兜底是「打开新片没有字幕」的修复点：语言线索缺失时挑一条最像默认轨的字幕， 保证「打开带字幕的片子就有字幕」，同时语言优先级仍然先生效。
     */
    fun pickPrimary(
        mode: String,
        priority: List<String>,
        sources: List<PlayerSubtitleSource>,
    ): PlayerSubtitleSource? {
        if (mode == Constants.SubtitleMode.OFF) return null

        // 主字幕既可由 App 侧文本管线渲染，也可交给内核原生轨（图形字幕 /
        // 没有 DeliveryUrl 的文本轨）。自动选择不能只看见可下载文本源，否则
        // 仅含 PGS/VobSub 的媒体会被静默判成“没有字幕”。
        val candidates = sources
        if (candidates.isEmpty()) return null

        val best =
            candidates
                .filter { source ->
                    LanguageMatcher.priorityIndex(source.language, priority) != null
                }
                .sortedWith(
                    compareBy(
                        { LanguageMatcher.priorityIndex(it.language, priority) },
                        // 同一语言下优先可自管的文本轨；图形 / 仅原生轨仍参与兜底。
                        { if (it.isTextBased) 0 else 1 },
                        // 同一语言下优先完整字幕（非强制字幕）
                        { if (it.isForced) 1 else 0 },
                        { if (it.isDefault) 0 else 1 },
                    )
                )
                .firstOrNull()
        if (best != null) {
            Timber.d("自动选中主字幕（语言命中）: index=${best.index} language=${best.language}")
            return best
        }

        // 没命中偏好语言（识别不出来 / 不在列表里）：默认轨兜底，别再让画面空着
        val fallback =
            candidates
                .sortedWith(
                    compareBy(
                        { if (it.isDefault) 0 else 1 },
                        // 强制字幕（Signs & Songs）只在没有完整字幕时才用
                        { if (it.isForced) 1 else 0 },
                        { it.index },
                    )
                )
                .firstOrNull()
        fallback?.let {
            Timber.d(
                "自动选中主字幕（默认轨兜底）: index=${it.index} language=${it.language} default=${it.isDefault}"
            )
        }
        return fallback
    }

    /**
     * 次字幕（双语）：只在用户设置过次字幕语言（手动选过次字幕 → 语言偏好被记住）时自动选； 永远不与主字幕同源。这条语言偏好是**用户级**的，所以换视频 / 换集后次字幕沿用同一语言。
     */
    fun pickSecondary(
        priority: List<String>,
        sources: List<PlayerSubtitleSource>,
        excludeIndex: Int?,
    ): PlayerSubtitleSource? {
        if (priority.isEmpty()) return null
        val picked =
            sources
                .filter { it.isTextBased && it.index != excludeIndex }
                .filter { source ->
                    LanguageMatcher.priorityIndex(source.language, priority) != null
                }
                .sortedWith(
                    compareBy(
                        { LanguageMatcher.priorityIndex(it.language, priority) },
                        { if (it.isForced) 1 else 0 },
                        { if (it.isDefault) 0 else 1 },
                    )
                )
                .firstOrNull()
        picked?.let { Timber.d("自动选中次字幕（语言记忆）: index=${it.index} language=${it.language}") }
        return picked
    }

    /**
     * 把手动记忆落到当前源清单上。
     *
     * 返回 null = 没有可用的记忆（媒体不同 / 主字幕序号在当前清单里找不到），调用方回落到自动选择； 找不到的**次**字幕只降级成「关」，不影响主字幕恢复。
     */
    fun restore(
        memory: SubtitleManualSelection?,
        mediaId: String,
        sources: List<PlayerSubtitleSource>,
    ): RestoredSubtitleSelection? {
        if (memory == null || memory.mediaId != mediaId) return null
        val primary =
            when {
                memory.primaryIndex == SubtitleManualSelection.NO_INDEX -> null
                sources.any { it.index == memory.primaryIndex } -> memory.primaryIndex
                else -> return null
            }
        val secondaryReason =
            secondaryRestoreReason(
                index = memory.secondaryIndex,
                primary = primary,
                sources = sources,
                noIndex = SubtitleManualSelection.NO_INDEX,
            )
        val secondary =
            memory.secondaryIndex
                .takeIf { it != SubtitleManualSelection.NO_INDEX && it != primary }
                ?.takeIf { secondaryReason == null }
        val primaryExplicitlyOff = memory.primaryIndex == SubtitleManualSelection.NO_INDEX
        return RestoredSubtitleSelection(
            primaryIndex = primary,
            secondaryIndex = secondary,
            disabledByUser =
                primaryExplicitlyOff &&
                    (memory.secondaryIndex == SubtitleManualSelection.NO_INDEX ||
                        secondary == null),
            secondaryUnavailableReason = secondaryReason,
        )
    }

    /** 按完整 server / user / item scope 恢复单片覆盖；scope 不完全相等时不读取。 */
    fun restoreScoped(
        selection: ScopedSubtitleSelection?,
        scope: SubtitleSelectionScope,
        sources: List<PlayerSubtitleSource>,
    ): RestoredSubtitleSelection? {
        if (selection == null || selection.scope != scope) return null
        val primary =
            when {
                selection.primaryIndex == ScopedSubtitleSelection.NO_INDEX -> null
                sources.any { it.index == selection.primaryIndex } -> selection.primaryIndex
                else -> return null
            }
        val secondaryReason =
            secondaryRestoreReason(
                index = selection.secondaryIndex,
                primary = primary,
                sources = sources,
                noIndex = ScopedSubtitleSelection.NO_INDEX,
            )
        val secondary =
            selection.secondaryIndex
                .takeIf { it != ScopedSubtitleSelection.NO_INDEX && it != primary }
                ?.takeIf { secondaryReason == null }
        val primaryExplicitlyOff = selection.primaryIndex == ScopedSubtitleSelection.NO_INDEX
        return RestoredSubtitleSelection(
            primaryIndex = primary,
            secondaryIndex = secondary,
            disabledByUser =
                primaryExplicitlyOff &&
                    (selection.secondaryIndex == ScopedSubtitleSelection.NO_INDEX ||
                        secondary == null),
            secondaryUnavailableReason = secondaryReason,
        )
    }

    /**
     * 把切内核前的运行时选择落回新内核的同一源清单。
     *
     * 非空主索引必须能在当前清单中按原序号和文件身份找到；身份不匹配时返回 null，交给正常自动选择，不能按标题 / 语言猜成另一条轨。失效的次轨可以单独丢弃，但必须保留有效主轨和明确原因。
     */
    internal fun restoreCaptured(
        snapshot: SubtitleSelectionSnapshot?,
        sources: List<PlayerSubtitleSource>,
    ): RestoredSubtitleSelection? {
        if (snapshot == null) return null
        if (snapshot.disabledByUser) {
            return RestoredSubtitleSelection(
                primaryIndex = null,
                secondaryIndex = null,
                disabledByUser = true,
            )
        }
        if (snapshot.primaryIndex == null && snapshot.secondaryIndex == null) return null

        val primaryIndex = snapshot.primaryIndex
        val primary =
            if (primaryIndex == null) {
                null
            } else {
                sources.match(primaryIndex, snapshot.primaryUri) ?: return null
            }
        val secondaryIndex = snapshot.secondaryIndex
        val secondarySource =
            secondaryIndex
                ?.takeIf { it != primary?.index }
                ?.let { index -> sources.match(index, snapshot.secondaryUri) }
        val secondaryReason =
            when {
                secondaryIndex == null || secondaryIndex == primary?.index -> null
                secondarySource == null -> SubtitleSecondaryUnavailableReason.StaleTrack
                else -> secondarySource.secondaryUnavailableReason()
            }
        val secondary = secondarySource?.index?.takeIf { secondaryReason == null }
        if (primary == null && secondary == null) return null
        return RestoredSubtitleSelection(
            primaryIndex = primary?.index,
            secondaryIndex = secondary,
            disabledByUser = false,
            secondaryUnavailableReason = secondaryReason,
        )
    }

    private fun List<PlayerSubtitleSource>.match(
        index: Int,
        uri: String?,
    ): PlayerSubtitleSource? = firstOrNull { source ->
        source.index == index && (uri == null || source.uri == uri)
    }

    private fun secondaryRestoreReason(
        index: Int,
        primary: Int?,
        sources: List<PlayerSubtitleSource>,
        noIndex: Int,
    ): SubtitleSecondaryUnavailableReason? {
        if (index == noIndex || index == primary) return null
        val source =
            sources.firstOrNull { it.index == index }
                ?: return SubtitleSecondaryUnavailableReason.StaleTrack
        return source.secondaryUnavailableReason()
    }
}
