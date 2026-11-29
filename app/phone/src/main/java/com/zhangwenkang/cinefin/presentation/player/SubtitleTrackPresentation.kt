package com.zhangwenkang.cinefin.presentation.player

import androidx.annotation.StringRes
import com.zhangwenkang.cinefin.player.local.R as PlayerR
import com.zhangwenkang.cinefin.player.local.presentation.PlayerViewModel

internal data class SubtitleTrackRowPresentation(
    @StringRes val badgeRes: Int? = null,
    val showPrimary: Boolean = false,
    val showNative: Boolean = false,
    val showSecondary: Boolean = false,
    @StringRes val noteRes: Int? = null,
)

/**
 * 字幕行的唯一展示判定。
 *
 * 能力只来自 ViewModel 已确认的协议 / 源身份；UI 不再根据按钮 id 缺失猜“仅次字幕”，也不会在解析期间撤掉已确认的主路入口。
 */
internal fun subtitleTrackRowPresentation(
    option: PlayerViewModel.SubtitleOption
): SubtitleTrackRowPresentation {
    val recognizing =
        option.recognizing ||
            option.capability == PlayerViewModel.SubtitleTrackCapability.Recognizing
    val capabilityNote =
        when (option.capability) {
            PlayerViewModel.SubtitleTrackCapability.SecondaryOnly ->
                PlayerR.string.player_subtitle_secondary_only_note
            PlayerViewModel.SubtitleTrackCapability.NativeOnly ->
                when {
                    option.graphic -> PlayerR.string.player_subtitle_graphic_no_secondary
                    else -> PlayerR.string.player_subtitle_secondary_delivery_missing
                }
            else -> null
        }
    return SubtitleTrackRowPresentation(
        badgeRes =
            when {
                recognizing -> PlayerR.string.player_subtitle_recognizing
                option.capability == PlayerViewModel.SubtitleTrackCapability.SecondaryOnly ->
                    PlayerR.string.player_subtitle_secondary_only
                option.capability == PlayerViewModel.SubtitleTrackCapability.NativeOnly ->
                    PlayerR.string.player_subtitle_native_only
                else -> null
            },
        showPrimary =
            option.capability != PlayerViewModel.SubtitleTrackCapability.NativeOnly &&
                option.capability != PlayerViewModel.SubtitleTrackCapability.SecondaryOnly &&
                option.primaryActionId != null,
        showNative =
            option.capability == PlayerViewModel.SubtitleTrackCapability.NativeOnly &&
                option.primaryActionId != null,
        showSecondary =
            option.capability != PlayerViewModel.SubtitleTrackCapability.NativeOnly &&
                option.secondaryActionId != null,
        noteRes = capabilityNote,
    )
}
