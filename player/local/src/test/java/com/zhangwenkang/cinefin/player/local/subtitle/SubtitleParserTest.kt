package com.zhangwenkang.cinefin.player.local.subtitle

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SubtitleParserTest {

    @Test
    fun `识别来自字幕内容而不是文件名或声明编码`() {
        assertEquals(
            "ass",
            SubtitleParser.detectCodec(
                """
                [Script Info]
                ScriptType: v4.00+

                [Events]
                Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\i1}你好{\i0}
                """
                    .trimIndent()
            ),
        )
        assertEquals(
            "webvtt",
            SubtitleParser.detectCodec(
                """
                WEBVTT

                00:00:01.000 --> 00:00:02.000
                你好
                """
                    .trimIndent()
            ),
        )
        assertEquals(
            "subrip",
            SubtitleParser.detectCodec(
                """
                1
                00:00:01,000 --> 00:00:02,000
                你好
                """
                    .trimIndent()
            ),
        )
        assertNull(SubtitleParser.detectCodec("这不是字幕"))
    }

    @Test
    fun `错误的声明编码仍按真实内容选择解析器`() {
        val ass =
            """
            [Script Info]
            ScriptType: v4.00+

            [Events]
            Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
            Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\i1}你好{\i0}
            """
                .trimIndent()

        val cues = SubtitleParser.parse(ass, codec = "subrip")

        assertEquals("你好", cues.single().text)
    }
}
