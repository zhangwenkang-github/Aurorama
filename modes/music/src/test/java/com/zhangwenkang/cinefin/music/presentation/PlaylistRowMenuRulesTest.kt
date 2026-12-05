package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** P01：歌单行 ⋮ 菜单同时提供全部播放、改名和删除。 */
class PlaylistRowMenuRulesTest {

    @Test
    fun `local playlist exposes play all rename and delete`() {
        assertEquals(
            listOf(
                PlaylistRowMenuAction.PLAY_ALL,
                PlaylistRowMenuAction.RENAME,
                PlaylistRowMenuAction.DELETE,
            ),
            playlistRowMenuActions(MusicPlaylistKind.LOCAL),
        )
    }

    @Test
    fun `server playlist exposes the same actions as local`() {
        assertEquals(
            playlistRowMenuActions(MusicPlaylistKind.LOCAL),
            playlistRowMenuActions(MusicPlaylistKind.SERVER),
        )
    }
}
