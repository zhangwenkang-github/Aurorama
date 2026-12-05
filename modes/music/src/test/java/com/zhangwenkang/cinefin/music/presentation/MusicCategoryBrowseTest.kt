package com.zhangwenkang.cinefin.music.presentation

import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class MusicCategoryBrowseTest {
    @Test
    fun `分类菜单保留五类顺序与资源图标`() {
        val entries = musicCategoryMenuEntries()
        assertEquals(
            listOf(
                MusicTab.SUGGESTIONS,
                MusicTab.SONGS,
                MusicTab.ALBUMS,
                MusicTab.ARTISTS,
                MusicTab.PLAYLISTS,
            ),
            entries.map { it.tab },
        )
        assertEquals(listOf("建议", "歌曲", "专辑", "艺术家", "歌单"), entries.map { it.label })
        assertNotEquals(
            entries.first { it.tab == MusicTab.SONGS }.iconRes,
            entries.first { it.tab == MusicTab.ALBUMS }.iconRes,
        )
        assertEquals(
            CoreR.drawable.ic_sparkles,
            entries.first { it.tab == MusicTab.SUGGESTIONS }.iconRes,
        )
    }

    @Test
    fun `歌曲和专辑共用方形封面网格规格`() {
        val phone = musicCoverGridSpec(screenWidthDp = 393)
        val pad = musicCoverGridSpec(screenWidthDp = 800)

        assertEquals(GridCells.Fixed(3), phone.columns)
        assertEquals(GridCells.Adaptive(104.dp), pad.columns)
        assertEquals(16.dp, phone.horizontalPadding)
        assertEquals(12.dp, phone.horizontalGap)
        assertEquals(24.dp, phone.verticalGap)
        assertEquals(1f, phone.artworkAspectRatio)
        assertEquals(phone.horizontalGap, pad.horizontalGap)
        assertEquals(phone.verticalGap, pad.verticalGap)
        assertEquals(phone.artworkAspectRatio, pad.artworkAspectRatio)
    }
}
