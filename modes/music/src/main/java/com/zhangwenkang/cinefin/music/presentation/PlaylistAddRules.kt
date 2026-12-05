package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSource
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem

/** 加入歌单的终态；只有完成实际写入后才发 Success。 */
internal sealed interface PlaylistWriteFeedback {
    data class Success(val playlistName: String, val addedCount: Int) : PlaylistWriteFeedback

    /** 写请求已被服务端受理，但安全回读无法确认本批完整数量；不得自动重发写请求。 */
    data class SubmittedUnconfirmed(
        val playlistName: String,
        val created: Boolean,
    ) : PlaylistWriteFeedback

    data class Failure(val message: String) : PlaylistWriteFeedback
}

/** 紧凑提示总时长与末段淡出时长；测试钉住“约两秒”。 */
internal const val PlaylistAddNoticeMillis: Long = 2_000L
internal const val PlaylistAddNoticeFadeMillis: Int = 240

/**
 * 点击“将队列加入歌单”时的不可变快照。
 *
 * [MusicQueue.playbackItems] 是播放器实际时间线：主队列已播前缀、当前曲、“接下来播放”和剩余主队列。 用下标生成，不去重，重复出现的同一曲目会各保留一次。
 */
internal fun queuePlaylistItemsAtClick(queue: MusicQueue): List<PlayerItem> = queue.playbackItems

internal fun playlistAddFeedbackMessage(playlistName: String, addedCount: Int): String =
    when {
        addedCount <= 0 -> "已创建《$playlistName》"
        addedCount == 1 -> "已加入《$playlistName》"
        else -> "已将 $addedCount 首加入《$playlistName》"
    }

internal fun playlistWriteUnconfirmedMessage(playlistName: String, created: Boolean): String =
    if (created) {
        "已创建《$playlistName》，数量未确认"
    } else {
        "已提交《$playlistName》，数量未确认"
    }

internal fun queueArtistLabel(artist: String?): String =
    artist?.takeIf { it.isNotBlank() } ?: "未知歌手"

internal fun canCreateServerPlaylistForSongs(
    songs: List<MusicSong>,
    canWrite: Boolean,
    offline: Boolean,
): Boolean =
    canWrite &&
        !offline &&
        songs.isNotEmpty() &&
        songs.all { song -> song.source == MusicItemSource.SERVER }

internal fun playlistPickerRowDetail(playlist: MusicPlaylist): String {
    val source =
        when (playlist.kind) {
            MusicPlaylistKind.LOCAL -> "本地"
            MusicPlaylistKind.SERVER -> "服务器"
        }
    val count = playlist.songCount
    return if (count == null) "${source}歌单" else "$count 首 · $source"
}
