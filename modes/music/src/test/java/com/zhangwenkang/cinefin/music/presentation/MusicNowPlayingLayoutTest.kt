package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsTextSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * W5 T1：全屏播放页布局选择与封面尺寸纯函数单测（设计定稿一 §1）。
 *
 * 封面 = `min(宽 × 0.80, 360dp)`（MUSIC-20 需求 78–82% 手机宽）； 布局 = 宽 ≥840dp 分栏、高 <620dp 紧凑两栏（横屏手机 K60
 * 411dp 高）、其余常规单列。M04 另钉住双页签顺序和歌词默认字号 / 对齐。
 */
class MusicNowPlayingLayoutTest {

    @Test
    fun phonePortraitCoverIsEightyPercentOfWidth() {
        // K60 竖屏可用宽 411dp：0.80 × 411 = 328.8dp，占屏宽 80%（需求 78–82%）
        val cover = nowPlayingCoverSize(411.dp)
        assertEquals(328.8f, cover.value, 0.01f)
        assertEquals(80f, cover.value / 411f * 100f, 0.01f)
    }

    @Test
    fun coverCapsAt360DpOnTablets() {
        assertEquals(360.dp, nowPlayingCoverSize(1280.dp))
        assertEquals(360.dp, nowPlayingCoverSize(450.dp))
    }

    @Test
    fun wideScreenUsesSplitLayout() {
        assertEquals(PlayerLayoutMode.Wide, playerLayoutMode(width = 840.dp, height = 800.dp))
        assertEquals(PlayerLayoutMode.Wide, playerLayoutMode(width = 1280.dp, height = 800.dp))
    }

    @Test
    fun landscapePhoneKeepsCompactLayout() {
        assertEquals(PlayerLayoutMode.Compact, playerLayoutMode(width = 891.dp, height = 411.dp))
    }

    @Test
    fun phonePortraitUsesRegularLayout() {
        assertEquals(PlayerLayoutMode.Regular, playerLayoutMode(width = 411.dp, height = 891.dp))
        assertEquals(PlayerLayoutMode.Regular, playerLayoutMode(width = 600.dp, height = 900.dp))
    }

    @Test
    fun songAndLyricsTabsUseStableSongFirstOrder() {
        assertEquals(listOf(NowPlayingTab.SONGS, NowPlayingTab.LYRICS), NowPlayingTab.entries)
        assertEquals(NowPlayingTab.SONGS, NowPlayingTab.fromIndex(-1))
        assertEquals(NowPlayingTab.LYRICS, NowPlayingTab.fromIndex(99))
    }

    @Test
    fun lyricsUseCompactBaseSizesAndKeepHighlightSizeStable() {
        assertEquals(18f, LYRICS_MAIN_BASE_SP, 0f)
        assertEquals(15f, LYRICS_TRANSLATION_BASE_SP, 0f)
        assertEquals(lyricsMainTextSizeSp(active = false), lyricsMainTextSizeSp(active = true), 0f)
        assertEquals(
            lyricsTranslationTextSizeSp(active = false),
            lyricsTranslationTextSizeSp(active = true),
            0f,
        )
        assertEquals(12f, LYRICS_ROW_GAP_BASE_DP, 0f)
        assertEquals(2f, LYRICS_SUB_GAP_BASE_DP, 0f)
    }

    @Test
    fun lyricsDefaultStartAndPersistedCenterMapToTextAlignment() {
        assertEquals(TextAlign.Start, lyricsTextAlign(LyricsTextSettings()))
        assertEquals(
            TextAlign.Center,
            lyricsTextAlign(LyricsTextSettings(alignment = LyricsAlignment.CENTER)),
        )
    }
}
