package com.zhangwenkang.cinefin.presentation.player

import com.zhangwenkang.cinefin.player.local.R as PlayerR
import com.zhangwenkang.cinefin.player.local.presentation.PlayerViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleTrackPresentationTest {

    private fun option(
        capability: PlayerViewModel.SubtitleTrackCapability,
        primaryActionId: Int?,
        secondaryActionId: Int?,
        recognizing: Boolean = false,
    ) =
        PlayerViewModel.SubtitleOption(
            id = 4,
            identity = "source:4",
            label = "简日双语",
            language = "zh-Hans",
            format = "ASS",
            origin = PlayerViewModel.SubtitleOrigin.Embedded,
            textAssignable = capability != PlayerViewModel.SubtitleTrackCapability.NativeOnly,
            graphic = false,
            primaryActionId = primaryActionId,
            secondaryActionId = secondaryActionId,
            capability = capability,
            recognizing = recognizing,
        )

    @Test
    fun `解析中标记识别但已确认主字幕不会消失`() {
        val presentation =
            subtitleTrackRowPresentation(
                option(
                    PlayerViewModel.SubtitleTrackCapability.PrimaryAndSecondary,
                    primaryActionId = 4,
                    secondaryActionId = 4,
                    recognizing = true,
                )
            )

        assertEquals(PlayerR.string.player_subtitle_recognizing, presentation.badgeRes)
        assertTrue(presentation.showPrimary)
        assertTrue(presentation.showSecondary)
    }

    @Test
    fun `发现中的源不再提前标成仅次字幕`() {
        val presentation =
            subtitleTrackRowPresentation(
                option(
                    PlayerViewModel.SubtitleTrackCapability.Recognizing,
                    primaryActionId = null,
                    secondaryActionId = 4,
                )
            )

        assertEquals(PlayerR.string.player_subtitle_recognizing, presentation.badgeRes)
        assertFalse(presentation.showPrimary)
        assertTrue(presentation.showSecondary)
        assertNull(presentation.noteRes)
    }

    @Test
    fun `真正仅次字幕显示明确限制`() {
        val presentation =
            subtitleTrackRowPresentation(
                option(
                    PlayerViewModel.SubtitleTrackCapability.SecondaryOnly,
                    primaryActionId = null,
                    secondaryActionId = 4,
                )
            )

        assertEquals(PlayerR.string.player_subtitle_secondary_only, presentation.badgeRes)
        assertEquals(PlayerR.string.player_subtitle_secondary_only_note, presentation.noteRes)
        assertFalse(presentation.showPrimary)
        assertTrue(presentation.showSecondary)
    }
}
