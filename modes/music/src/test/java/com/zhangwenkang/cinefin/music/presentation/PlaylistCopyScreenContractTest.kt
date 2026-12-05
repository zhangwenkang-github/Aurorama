package com.zhangwenkang.cinefin.music.presentation

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/** 模块没有 Compose UI 测试设施；用源码契约锁住窄屏换行和复制确认页的关键结构。 */
class PlaylistCopyScreenContractTest {
    @Test
    fun `playlist action rows wrap on narrow screens`() {
        val detailHeader =
            sourceBlock("private fun PlaylistDetailHeader(", "@Composable\nprivate fun AlbumGrid")
        val createAction = sourceBlock("private fun PlaylistCreateAction(", "/**\n * W59")

        assertTrue(detailHeader.contains("FlowRow"))
        assertTrue(detailHeader.contains("copyLabel"))
        assertTrue(createAction.contains("FlowRow"))
    }

    @Test
    fun `copy dialog keeps editable name and scrollable unmatched details`() {
        val dialog =
            sourceBlock(
                "private fun PlaylistCopyDialog(",
                "@Composable\nprivate fun DeleteLocalPlaylistDialog",
            )

        assertTrue(dialog.contains("OutlinedTextField"))
        assertTrue(dialog.contains("LazyColumn"))
        assertTrue(dialog.contains("heightIn(max = 360.dp)"))
        assertTrue(dialog.contains("未匹配曲目"))
        assertTrue(dialog.contains("\"取消\""))
        assertTrue(dialog.contains("\"知道了\""))
    }

    private fun sourceBlock(startMarker: String, endMarker: String): String {
        val source = screenSource().readText().replace("\r\n", "\n")
        val start = source.indexOf(startMarker)
        val end = source.indexOf(endMarker, start)
        assertTrue("Missing source block start: $startMarker", start >= 0)
        assertTrue("Missing source block end: $endMarker", end > start)
        return source.substring(start, end)
    }

    private fun screenSource(): File =
        listOf(
                File(
                    "src/main/java/com/zhangwenkang/cinefin/music/presentation/MusicModeScreen.kt"
                ),
                File(
                    "modes/music/src/main/java/com/zhangwenkang/cinefin/music/presentation/MusicModeScreen.kt"
                ),
            )
            .firstOrNull(File::isFile)
            ?: error("MusicModeScreen.kt not found from ${File(".").absolutePath}")
}
