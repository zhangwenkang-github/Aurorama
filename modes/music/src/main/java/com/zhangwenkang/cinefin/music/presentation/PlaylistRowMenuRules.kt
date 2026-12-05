package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind

/** P01：歌单列表行的 ⋮ 菜单项（本地 / 服务器歌单共用同一份）。 */
internal enum class PlaylistRowMenuAction {
    PLAY_ALL,
    UPLOAD_TO_SERVER,
    SAVE_LOCALLY,
    RENAME,
    DELETE,
}

internal fun playlistRowMenuActionLabel(action: PlaylistRowMenuAction): String =
    when (action) {
        PlaylistRowMenuAction.PLAY_ALL -> "全部播放"
        PlaylistRowMenuAction.UPLOAD_TO_SERVER -> "上传到服务器"
        PlaylistRowMenuAction.SAVE_LOCALLY -> "保存为本地歌单"
        PlaylistRowMenuAction.RENAME -> "重命名"
        PlaylistRowMenuAction.DELETE -> "删除"
    }

/**
 * W3-T19：歌单行菜单可见性（纯函数）。
 *
 * 本地与服务器歌单都支持重命名 / 删除；后续新增动作时在这里统一决定，避免 UI 各处各自判断 kind。
 */
internal fun playlistRowMenuActions(kind: MusicPlaylistKind): List<PlaylistRowMenuAction> =
    when (kind) {
        MusicPlaylistKind.LOCAL ->
            listOf(
                PlaylistRowMenuAction.PLAY_ALL,
                PlaylistRowMenuAction.UPLOAD_TO_SERVER,
                PlaylistRowMenuAction.RENAME,
                PlaylistRowMenuAction.DELETE,
            )
        MusicPlaylistKind.SERVER ->
            listOf(
                PlaylistRowMenuAction.PLAY_ALL,
                PlaylistRowMenuAction.SAVE_LOCALLY,
                PlaylistRowMenuAction.RENAME,
                PlaylistRowMenuAction.DELETE,
            )
    }
