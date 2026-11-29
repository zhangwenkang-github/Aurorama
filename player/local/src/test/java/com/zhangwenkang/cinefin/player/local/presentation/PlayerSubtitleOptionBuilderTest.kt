package com.zhangwenkang.cinefin.player.local.presentation

import com.zhangwenkang.cinefin.player.core.domain.models.PlayerSubtitleSource
import com.zhangwenkang.cinefin.player.local.subtitle.SubtitleOverlayState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSubtitleOptionBuilderTest {

    private val source =
        PlayerSubtitleSource(
            index = 4,
            title = "简日双语",
            language = "zh-Hans",
            uri = "https://server/Subtitles/4/Stream.ass",
            codec = "ass",
        )

    @Test
    fun `mpv 发现中用同一源身份从识别中转为稳定双路`() {
        val discovering =
            buildMpvSubtitleOptions(
                nativeTracks = emptyList(),
                sources = listOf(source),
                currentSid = null,
                secondaryIndex = null,
                secondarySelectable = true,
                pendingSourceIndices = setOf(source.index),
                failedSourceIndices = emptySet(),
            )

        val confirmed =
            buildMpvSubtitleOptions(
                nativeTracks =
                    listOf(
                        NativeSubtitleTrackUi(
                            id = 7,
                            sourceIndex = source.index,
                            label = source.title,
                            language = source.language,
                            codec = source.codec,
                            selected = false,
                            sideloaded = false,
                        )
                    ),
                sources = listOf(source),
                currentSid = null,
                secondaryIndex = null,
                secondarySelectable = true,
                pendingSourceIndices = emptySet(),
                failedSourceIndices = emptySet(),
            )

        assertEquals("source:4", discovering.single().identity)
        assertEquals("source:4", confirmed.single().identity)
        assertEquals(4, discovering.single().id)
        assertEquals(4, confirmed.single().id)
        assertEquals(
            PlayerViewModel.SubtitleTrackCapability.Recognizing,
            discovering.single().capability,
        )
        assertEquals(
            PlayerViewModel.SubtitleTrackCapability.PrimaryAndSecondary,
            confirmed.single().capability,
        )
        assertNull(discovering.single().primaryActionId)
        assertEquals(7, confirmed.single().primaryActionId)
    }

    @Test
    fun `只有发现结束且无稳定原生轨时才标成仅次字幕`() {
        val failed =
            buildMpvSubtitleOptions(
                nativeTracks = emptyList(),
                sources = listOf(source),
                currentSid = null,
                secondaryIndex = null,
                secondarySelectable = true,
                pendingSourceIndices = emptySet(),
                failedSourceIndices = setOf(source.index),
            )
        val settled =
            buildMpvSubtitleOptions(
                nativeTracks = emptyList(),
                sources = listOf(source),
                currentSid = null,
                secondaryIndex = null,
                secondarySelectable = true,
                pendingSourceIndices = emptySet(),
                failedSourceIndices = emptySet(),
            )

        assertEquals(
            PlayerViewModel.SubtitleTrackCapability.SecondaryOnly,
            failed.single().capability,
        )
        assertEquals(
            PlayerViewModel.SubtitleTrackCapability.SecondaryOnly,
            settled.single().capability,
        )
        assertEquals(source.index, failed.single().secondaryActionId)
    }

    @Test
    fun `新主字幕解析时旧轨保持而目标轨标记识别中`() {
        val original =
            PlayerSubtitleSource(
                index = 3,
                title = "原主字幕",
                language = "zh-Hans",
                uri = "https://server/Subtitles/3/Stream.srt",
                codec = "subrip",
            )
        val state =
            SubtitleOverlayState(
                sources = listOf(original, source),
                primaryIndex = original.index,
                primarySwitchIndex = source.index,
                primaryLoading = true,
            )

        val options = buildExoSubtitleOptions(state)
        val originalOption = options.single { it.id == original.index }
        val pendingOption = options.single { it.id == source.index }

        assertEquals(
            PlayerViewModel.SubtitleTrackCapability.PrimaryAndSecondary,
            pendingOption.capability,
        )
        assertFalse(originalOption.recognizing)
        assertTrue(pendingOption.recognizing)
        assertEquals(source.index, pendingOption.primaryActionId)
        assertEquals(source.index, pendingOption.secondaryActionId)
    }
}
