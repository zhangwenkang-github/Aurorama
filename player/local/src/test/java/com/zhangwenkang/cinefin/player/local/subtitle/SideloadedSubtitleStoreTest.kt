package com.zhangwenkang.cinefin.player.local.subtitle

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SideloadedSubtitleStoreTest {

    @get:Rule val tempFolder = TemporaryFolder()

    private fun store(): SideloadedSubtitleStore =
        SideloadedSubtitleStore(File(tempFolder.root, "subs"))

    private fun srt(text: String = "1\n00:00:01,000 --> 00:00:02,000\n你好\n"): ByteArray =
        text.toByteArray(Charsets.UTF_8)

    @Test
    fun eventlessAssIsRejectedBeforeDiskChangesAndKeepsExistingTrackOrder() {
        val store = store()
        val emptyAss = "[Script Info]\n[Events]\nComment: unavailable".toByteArray()
        assertNull(store.import("media-1", "empty.ass", emptyAss))
        assertFalse(File(tempFolder.root, "subs").exists())

        val drawing =
            "[Script Info]\n[Events]\nDialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,{\\p1}m 0 0 l 10 0 10 10{\\p0}"
        val existing =
            requireNotNull(store.import("media-1", "z-drawing.ssa", drawing.toByteArray()))
        assertEquals(drawing, File(existing.path).readText())
        assertNull(store.import("media-1", "a-empty.ass", emptyAss))
        assertEquals(listOf(existing), store.list("media-1"))
        assertEquals(listOf(existing.fileName), File(existing.path).parentFile!!.list()!!.toList())
    }

    @Test
    fun `导入 SRT 按媒体保存并可列出`() {
        val store = store()

        val record = store.import("media-1", "Movie.zh-Hans.srt", srt())

        assertNotNull(record)
        assertEquals("media-1", record!!.mediaId)
        assertEquals("subrip", record.codec)
        assertEquals("zh-Hans", record.language)
        assertEquals(listOf(record.path), store.list("media-1").map { it.path })
        assertTrue(File(record.path).exists())
        // 侧载记录按媒体隔离：另一个条目看不到
        assertEquals(0, store.list("media-2").size)
    }

    @Test
    fun `ASS 与 VTT 的编码由真实内容识别`() {
        val store = store()

        val ass =
            store.import(
                "media-1",
                "特效.txt",
                srt(
                    """
                    [Script Info]
                    ScriptType: v4.00+

                    [Events]
                    Format: Layer, Start, End, Style, Name, MarginL, MarginR, MarginV, Effect, Text
                    Dialogue: 0,0:00:01.00,0:00:02.00,Default,,0,0,0,,你好
                    """
                        .trimIndent()
                ),
            )
        val vtt =
            store.import(
                "media-1",
                "WebVTT.vtt",
                srt("WEBVTT\n\n00:00:01.000 --> 00:00:02.000\n你好\n"),
            )

        assertEquals("ass", ass?.codec)
        assertTrue(ass?.path?.endsWith(".ass") == true)
        assertEquals("webvtt", vtt?.codec)
    }

    @Test
    fun `扩展名不能证明支持且错误内容被拒绝`() {
        val store = store()

        assertNull(store.import("media-1", "伪装.srt", srt("这不是字幕")))
        assertNull(
            store.import("media-1", "empty.srt", srt("1\n00:00:01,000 --> 00:00:02,000\n\n"))
        )
        assertNull(store.import("media-1", "empty.vtt", srt("WEBVTT\n")))
        assertNull(store.import("media-1", "字幕.srt", ByteArray(0)))
        assertEquals(0, store.list("media-1").size)
    }

    @Test
    fun `有效内容不因扩展名未知被拒绝`() {
        val store = store()

        val record = store.import("media-1", "字幕.txt", srt())

        assertNotNull(record)
        assertEquals("subrip", record!!.codec)
        assertTrue(record.path.endsWith(".srt"))
    }

    @Test
    fun `同名文件重复导入不覆盖并保留两份`() {
        val store = store()

        val firstBytes = srt("1\n00:00:01,000 --> 00:00:02,000\nfirst")
        val secondBytes = srt("1\n00:00:01,000 --> 00:00:02,000\nsecond")
        val first = store.import("media-1", "Movie.srt", firstBytes)
        val second = store.import("media-1", "Movie.srt", secondBytes)

        assertNotNull(first)
        assertNotNull(second)
        assertFalse(first!!.path == second!!.path)
        assertEquals(2, store.list("media-1").size)
        assertTrue(firstBytes.contentEquals(File(first.path).readBytes()))
        assertTrue(secondBytes.contentEquals(File(second.path).readBytes()))
    }

    @Test
    fun `移除只删除一份并清理记录`() {
        val store = store()
        val first = store.import("media-1", "Movie.srt", srt())!!
        val second = store.import("media-1", "Other.ass", srt())!!

        assertTrue(store.remove(first))

        assertEquals(listOf(second.path), store.list("media-1").map { it.path })
        assertFalse(File(first.path).exists())
        assertTrue(File(second.path).exists())
    }
}
