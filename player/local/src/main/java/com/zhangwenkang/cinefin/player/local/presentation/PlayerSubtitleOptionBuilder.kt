package com.zhangwenkang.cinefin.player.local.presentation

import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.player.local.subtitle.SideloadedSubtitleStore
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleOverlayState
import java.util.Locale

internal data class NativeSubtitleTrackUi(
    val id: Int,
    /** MPVPlayer 的 external-filename 注册表或容器轨 ff-index 解析出的稳定源序号。 */
    val sourceIndex: Int?,
    val label: String,
    val language: String,
    val codec: String,
    val selected: Boolean,
    val sideloaded: Boolean,
)

internal fun stableMpvSubtitleSourceIndexes(tracks: List<NativeSubtitleTrackUi>): Map<Int, Int> {
    val candidates = tracks.mapNotNull { track -> track.sourceIndex?.let { track.id to it } }
    val counts = candidates.groupingBy { it.second }.eachCount()
    return candidates.filter { (_, sourceIndex) -> counts[sourceIndex] == 1 }.toMap()
}

/**
 * mpv 字幕单列表的纯映射。
 *
 * 源序号是跨 `track-list` 快照的唯一行身份；原生 sid 只作为动作 id。发现期间原始源行标记“识别中”， 原生轨出现后原位升级为主 /
 * 次双路，不另起一行，也不把未决状态误报成“仅次字幕”。
 */
internal fun buildMpvSubtitleOptions(
    nativeTracks: List<NativeSubtitleTrackUi>,
    sources: List<PlayerSubtitleSource>,
    currentSid: Int?,
    secondaryIndex: Int?,
    secondarySelectable: Boolean,
    pendingSourceIndices: Set<Int>,
    failedSourceIndices: Set<Int>,
): List<PlayerViewModel.SubtitleOption> {
    val stableSourceIndexBySid = stableMpvSubtitleSourceIndexes(nativeTracks)
    val representedSourceIndices = stableSourceIndexBySid.values.toSet()
    val nativeOptions = nativeTracks.map { track ->
        val mappedIndex = stableSourceIndexBySid[track.id]
        val source = sources.firstOrNull { it.index == mappedIndex }
        val textAssignable = source?.isTextBased == true
        val isPrimary = currentSid != null && track.id == currentSid
        val isSecondary = !isPrimary && mappedIndex != null && mappedIndex == secondaryIndex
        PlayerViewModel.SubtitleOption(
            id = mappedIndex ?: track.id,
            identity = mappedIndex?.let(::sourceIdentity) ?: "native:${track.id}",
            label = source?.title?.takeIf { it.isNotBlank() } ?: track.label,
            language = source?.language?.takeIf { it.isNotBlank() } ?: track.language,
            format = source?.formatLabel ?: track.codec.uppercase(Locale.ROOT),
            origin = subtitleOrigin(source, track.sideloaded),
            textAssignable = textAssignable,
            graphic = source?.isGraphic == true,
            sideloaded = track.sideloaded,
            primaryActionId = track.id,
            secondaryActionId = mappedIndex?.takeIf { secondarySelectable && textAssignable },
            assignment =
                when {
                    isPrimary && textAssignable -> PlayerViewModel.SubtitleAssignment.Primary
                    isPrimary -> PlayerViewModel.SubtitleAssignment.Native
                    isSecondary -> PlayerViewModel.SubtitleAssignment.Secondary
                    else -> null
                },
            capability =
                if (textAssignable) {
                    PlayerViewModel.SubtitleTrackCapability.PrimaryAndSecondary
                } else {
                    PlayerViewModel.SubtitleTrackCapability.NativeOnly
                },
        )
    }
    val sourceOnlyOptions =
        sources
            .filter { it.isTextBased && it.index !in representedSourceIndices }
            .map { source ->
                val pending = source.index in pendingSourceIndices
                PlayerViewModel.SubtitleOption(
                    id = source.index,
                    identity = sourceIdentity(source.index),
                    label = source.title,
                    language = source.language,
                    format = source.formatLabel,
                    origin = subtitleOrigin(source, sideloaded = false),
                    textAssignable = true,
                    graphic = false,
                    sideloaded = source.index >= SideloadedSubtitleStore.INDEX_BASE,
                    primaryActionId = null,
                    secondaryActionId = source.index.takeIf { secondarySelectable },
                    assignment =
                        PlayerViewModel.SubtitleAssignment.Secondary.takeIf {
                            source.index == secondaryIndex
                        },
                    capability =
                        when {
                            pending -> PlayerViewModel.SubtitleTrackCapability.Recognizing
                            source.index in failedSourceIndices ->
                                PlayerViewModel.SubtitleTrackCapability.SecondaryOnly
                            else -> PlayerViewModel.SubtitleTrackCapability.SecondaryOnly
                        },
                    recognizing = pending,
                )
            }
    return nativeOptions + sourceOnlyOptions
}

internal fun buildExoSubtitleOptions(
    state: SubtitleOverlayState
): List<PlayerViewModel.SubtitleOption> =
    state.sources.map { source ->
        val primary = source.index == state.primaryIndex
        val textAssignable = source.isTextBased
        PlayerViewModel.SubtitleOption(
            id = source.index,
            identity = sourceIdentity(source.index),
            label = source.title,
            language = source.language,
            format = source.formatLabel,
            origin = subtitleOrigin(source, sideloaded = false),
            textAssignable = textAssignable,
            graphic = source.isGraphic,
            sideloaded = source.index >= SideloadedSubtitleStore.INDEX_BASE,
            primaryActionId = source.index,
            secondaryActionId = source.index.takeIf { textAssignable },
            assignment =
                when {
                    primary && textAssignable -> PlayerViewModel.SubtitleAssignment.Primary
                    primary -> PlayerViewModel.SubtitleAssignment.Native
                    source.index == state.secondaryIndex && textAssignable ->
                        PlayerViewModel.SubtitleAssignment.Secondary
                    else -> null
                },
            capability =
                if (textAssignable) {
                    PlayerViewModel.SubtitleTrackCapability.PrimaryAndSecondary
                } else {
                    PlayerViewModel.SubtitleTrackCapability.NativeOnly
                },
            recognizing =
                state.primaryLoading &&
                    source.index == (state.primarySwitchIndex ?: state.primaryIndex),
        )
    }

private fun sourceIdentity(index: Int): String = "source:$index"

private fun subtitleOrigin(
    source: PlayerSubtitleSource?,
    sideloaded: Boolean,
): PlayerViewModel.SubtitleOrigin =
    when {
        sideloaded || (source?.index ?: -1) >= SideloadedSubtitleStore.INDEX_BASE ->
            PlayerViewModel.SubtitleOrigin.Sideloaded
        source?.isExternal == true -> PlayerViewModel.SubtitleOrigin.External
        else -> PlayerViewModel.SubtitleOrigin.Embedded
    }
