package com.zhangwenkang.cinefin.music.data.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPresenterTest {

    private val bilingual =
        LyricsDocumentBuilder.build(
            listOf(
                LyricLine(28_440, "夜に駆ける"),
                LyricLine(28_440, "奔向黑夜"),
                LyricLine(40_000, "brave shine"),
                LyricLine(40_000, "勇敢的光芒"),
            ),
            LyricsSource.SERVER,
        )

    @Test
    fun `defaults to simplified chinese when translation exists`() {
        val display = LyricsPresenter.defaultDisplay(bilingual)

        assertEquals(LyricsDisplayLanguage.SIMPLIFIED_CHINESE, display.language)
        assertEquals(false, display.bilingual)
        assertEquals(true, display.follow)
    }

    @Test
    fun `falls back to original when no chinese exists`() {
        val japaneseOnly =
            LyricsDocumentBuilder.build(listOf(LyricLine(1_000, "夜に駆ける")), LyricsSource.SERVER)

        assertEquals(
            LyricsDisplayLanguage.ORIGINAL,
            LyricsPresenter.defaultDisplay(japaneseOnly).language,
        )
        assertEquals(
            listOf(LyricsDisplayLanguage.JAPANESE, LyricsDisplayLanguage.ORIGINAL),
            LyricsPresenter.displayLanguages(japaneseOnly),
        )
    }

    @Test
    fun `new song keeps the previous language and follow setting`() {
        val previous =
            LyricsDisplayState(
                language = LyricsDisplayLanguage.JAPANESE,
                bilingual = true,
                follow = false,
            )

        val display =
            LyricsPresenter.displayForNewDocument(
                document = bilingual,
                previous = previous,
                bilingual = true,
            )

        assertEquals(LyricsDisplayLanguage.JAPANESE, display.language)
        assertTrue(display.bilingual)
        assertFalse(display.follow)
    }

    @Test
    fun `new song falls back when the previous language is absent but keeps follow`() {
        val chineseOnly =
            LyricsDocumentBuilder.build(
                listOf(LyricLine(1_000, "时针一直倒数着")),
                LyricsSource.SERVER,
            )
        val previous =
            LyricsDisplayState(
                language = LyricsDisplayLanguage.JAPANESE,
                bilingual = false,
                follow = false,
            )

        val display =
            LyricsPresenter.displayForNewDocument(
                document = chineseOnly,
                previous = previous,
                bilingual = false,
            )

        assertEquals(LyricsDisplayLanguage.SIMPLIFIED_CHINESE, display.language)
        assertFalse(display.bilingual)
        assertFalse(display.follow)
    }

    @Test
    fun `lists languages by priority with original last`() {
        assertEquals(
            listOf(
                LyricsDisplayLanguage.SIMPLIFIED_CHINESE,
                LyricsDisplayLanguage.JAPANESE,
                LyricsDisplayLanguage.ENGLISH,
                LyricsDisplayLanguage.ORIGINAL,
            ),
            LyricsPresenter.displayLanguages(bilingual),
        )
    }

    @Test
    fun `renders selected language as main line`() {
        val display = LyricsPresenter.defaultDisplay(bilingual)
        val rows = LyricsPresenter.rows(bilingual, display)

        assertEquals(listOf("奔向黑夜", "勇敢的光芒"), rows.map { it.mainText })
        assertNull(rows.first().subText)
    }

    @Test
    fun `renders bilingual rows with original above translation`() {
        val display = LyricsPresenter.defaultDisplay(bilingual, bilingual = true)
        val rows = LyricsPresenter.rows(bilingual, display)

        assertEquals("夜に駆ける", rows.first().mainText)
        assertEquals("奔向黑夜", rows.first().subText)
    }

    @Test
    fun `bilingual on but no translation falls back to the main line only`() {
        // W79 · #35：单语歌词（无译文）开双语对照时不出空副行 —— 全部行 subText = null
        val chineseOnly =
            LyricsDocumentBuilder.build(
                listOf(LyricLine(1_000, "时针一直倒数着"), LyricLine(5_000, "剩下的狂欢")),
                LyricsSource.SERVER,
            )
        val display = LyricsPresenter.defaultDisplay(chineseOnly, bilingual = true)
        val rows = LyricsPresenter.rows(chineseOnly, display)

        assertEquals(true, display.bilingual)
        assertEquals(listOf("时针一直倒数着", "剩下的狂欢"), rows.map { it.mainText })
        assertTrue(rows.all { it.subText == null })
    }

    @Test
    fun `lyrics window shows previous current and next`() {
        val rows =
            listOf(
                LyricsRow(startMs = 0L, mainText = "一"),
                LyricsRow(startMs = 1_000L, mainText = "二"),
                LyricsRow(startMs = 2_000L, mainText = "三"),
            )

        assertEquals(
            LyricsWindow(previous = null, current = "一", next = "二"),
            LyricsPresenter.window(rows, 0),
        )
        assertEquals(
            LyricsWindow(previous = "一", current = "二", next = "三"),
            LyricsPresenter.window(rows, 1),
        )
        assertEquals(
            LyricsWindow(previous = "二", current = "三", next = null),
            LyricsPresenter.window(rows, 2),
        )
        assertEquals(LyricsWindow(null, null, null), LyricsPresenter.window(emptyList(), 0))
        // 越界索引收敛到最近一行，空歌词全 null
        assertEquals(
            LyricsWindow(previous = "二", current = "三", next = null),
            LyricsPresenter.window(rows, 99),
        )
    }

    @Test
    fun `switches to japanese original on demand`() {
        val display =
            LyricsPresenter.defaultDisplay(bilingual)
                .copy(language = LyricsDisplayLanguage.JAPANESE)
        val rows = LyricsPresenter.rows(bilingual, display)

        assertEquals(listOf("夜に駆ける", "brave shine"), rows.map { it.mainText })
    }

    @Test
    fun `prefers translation when both sides look chinese`() {
        // 日文原文若全是汉字会被判成中文；简体中文显示必须取译文侧
        val document =
            LyricsDocumentBuilder.build(
                listOf(
                    LyricLine(1_000, "日本"),
                    LyricLine(1_000, "日本的翻译"),
                ),
                LyricsSource.SERVER,
            )
        val display = LyricsPresenter.defaultDisplay(document)

        assertEquals(LyricsDisplayLanguage.SIMPLIFIED_CHINESE, display.language)
        assertEquals("日本的翻译", LyricsPresenter.rows(document, display).single().mainText)
    }

    @Test
    fun `maps playback position to active row`() {
        val document =
            LyricsDocumentBuilder.build(
                listOf(
                    LyricLine(0, "第一句"),
                    LyricLine(5_000, "第二句"),
                    LyricLine(10_000, "第三句"),
                ),
                LyricsSource.SERVER,
            )
        val rows = LyricsPresenter.rows(document, LyricsPresenter.defaultDisplay(document))

        assertEquals(0, LyricsPresenter.activeIndex(rows, -1))
        assertEquals(0, LyricsPresenter.activeIndex(rows, 4_999))
        assertEquals(1, LyricsPresenter.activeIndex(rows, 5_000))
        assertEquals(2, LyricsPresenter.activeIndex(rows, 99_999))
        assertEquals(-1, LyricsPresenter.activeIndex(emptyList(), 1_000))
    }

    @Test
    fun `renders word data on rows and falls back when absent`() {
        val words = listOf(LyricWord(1_000L, "逐"), LyricWord(1_500L, "字"))
        val document =
            LyricsDocumentBuilder.build(
                listOf(
                    LyricLine(1_000L, "逐字", words = words),
                    LyricLine(3_000L, "整行"),
                ),
                LyricsSource.LOCAL_OVERRIDE,
            )
        val rows = LyricsPresenter.rows(document, LyricsPresenter.defaultDisplay(document))

        assertEquals(words, rows.first().words)
        assertTrue(rows[1].words.isEmpty())
    }

    @Test
    fun `word highlights advance within the line`() {
        val words = listOf(LyricWord(1_000L, "逐"), LyricWord(2_000L, "字"), LyricWord(3_000L, "高"))

        assertEquals(
            listOf(0f, 0f, 0f),
            LyricsPresenter.wordHighlights(words, 1_000L, lineEndMs = 4_000L).map { it.progress },
        )
        assertEquals(
            listOf(1f, 0.5f, 0f),
            LyricsPresenter.wordHighlights(words, 2_500L, lineEndMs = 4_000L).map { it.progress },
        )
        assertEquals(
            listOf(1f, 1f, 1f),
            LyricsPresenter.wordHighlights(words, 9_000L, lineEndMs = 4_000L).map { it.progress },
        )
        // 末词没有下一词 / 行尾时用 DEFAULT_WORD_MS 兜底
        assertEquals(
            0f,
            LyricsPresenter.wordHighlights(words.takeLast(1), 3_000L).single().progress,
        )
        assertEquals(
            1f,
            LyricsPresenter.wordHighlights(words.takeLast(1), 3_500L).single().progress,
        )
        assertTrue(LyricsPresenter.wordHighlights(emptyList(), 1_000L).isEmpty())
    }

    @Test
    fun `active word index follows position`() {
        val words = listOf(LyricWord(1_000L, "逐"), LyricWord(2_000L, "字"))

        assertEquals(-1, LyricsPresenter.activeWordIndex(words, 999L))
        assertEquals(0, LyricsPresenter.activeWordIndex(words, 1_000L))
        assertEquals(1, LyricsPresenter.activeWordIndex(words, 5_000L))
        assertEquals(-1, LyricsPresenter.activeWordIndex(emptyList(), 1_000L))
    }
}
