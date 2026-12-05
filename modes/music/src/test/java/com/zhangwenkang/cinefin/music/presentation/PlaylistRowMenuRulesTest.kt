package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import org.junit.Assert.assertEquals
import org.junit.Test

/** P01/P02：歌单行 ⋮ 菜单提供播放入口、来源指定的复制入口、改名和删除。 */
class PlaylistRowMenuRulesTest {

    @Test
    fun `local playlist exposes upload before rename and delete`() {
        assertEquals(
            listOf(
                PlaylistRowMenuAction.PLAY_ALL,
                PlaylistRowMenuAction.UPLOAD_TO_SERVER,
                PlaylistRowMenuAction.RENAME,
                PlaylistRowMenuAction.DELETE,
            ),
            playlistRowMenuActions(MusicPlaylistKind.LOCAL),
        )
    }

    @Test
    fun `server playlist exposes save locally before rename and delete`() {
        assertEquals(
            listOf(
                PlaylistRowMenuAction.PLAY_ALL,
                PlaylistRowMenuAction.SAVE_LOCALLY,
                PlaylistRowMenuAction.RENAME,
                PlaylistRowMenuAction.DELETE,
            ),
            playlistRowMenuActions(MusicPlaylistKind.SERVER),
        )
    }

    @Test
    fun `copy action labels follow source and destination`() {
        assertEquals(
            "上传到服务器",
            playlistRowMenuActionLabel(PlaylistRowMenuAction.UPLOAD_TO_SERVER),
        )
        assertEquals(
            "保存为本地歌单",
            playlistRowMenuActionLabel(PlaylistRowMenuAction.SAVE_LOCALLY),
        )
    }
}
