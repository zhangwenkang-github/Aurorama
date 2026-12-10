package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsAlignment
import com.zhangwenkang.cinefin.music.data.lyrics.LyricsTextSettings
import org.junit.Assert.assertEquals
import org.junit.Test

/** M05 的布局断点、完整歌词预览、字号与对齐。 */
class MusicNowPlayingLayoutTest {
    @Test
    fun previewUsesActualSpaceAndKeepsLyricsInOrder() {
        val heights = listOf(18, 42, 18, 30, 18)
        assertEquals(2..3, fittingLyricsPreviewRange(5, 2, 67, 8, heights::get))
        assertEquals(0..4, fittingLyricsPreviewRange(5, 2, 158, 8, heights::get))
        assertEquals(IntRange.EMPTY, fittingLyricsPreviewRange(5, 2, 17, 8, heights::get))
    }

    @Test
    fun wideScreenUsesSplitLayout() {
        assertEquals(PlayerLayoutMode.Wide, playerLayoutMode(width = 840.dp, height = 800.dp))
        assertEquals(PlayerLayoutMode.Wide, playerLayoutMode(width = 1090.dp, height = 510.dp))
    }

    @Test
    fun landscapePhoneKeepsCompactLayout() {
        assertEquals(PlayerLayoutMode.Compact, playerLayoutMode(width = 891.dp, height = 411.dp))
    }

    @Test
    fun phonePortraitUsesRegularLayout() {
        assertEquals(PlayerLayoutMode.Regular, playerLayoutMode(width = 411.dp, height = 891.dp))
        assertEquals(PlayerLayoutMode.Regular, playerLayoutMode(width = 393.dp, height = 500.dp))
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
