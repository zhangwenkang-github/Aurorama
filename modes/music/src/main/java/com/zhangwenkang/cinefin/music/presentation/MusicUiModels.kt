package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicAlbum
import com.zhangwenkang.cinefin.music.data.MusicArtist
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.TrackRef
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import com.zhangwenkang.cinefin.player.local.domain.MusicPlaybackFailure

/** 曲库浏览的五个维度（MU-2；W3-T14 对齐官方 Tab 序列：建议 / 歌曲 / 专辑 / 艺术家 / 歌单）。 */
enum class MusicTab {
    /** W3-T14：建议（最近添加 / 最常播放 / 收藏三段）。 */
    SUGGESTIONS,
    SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS;

    companion object {
        fun fromStoredValue(raw: String?): MusicTab =
            entries.firstOrNull { tab -> tab.name == raw } ?: SUGGESTIONS
    }
}

/** 多选 key：优先使用歌单可见行身份，再使用持久 entryId / 媒体身份。 */
fun MusicSong.playlistSelectionKey(): String =
    playlistRowKey
        ?: playlistEntryId
        ?: when (val ref = trackRef) {
            is TrackRef.Server -> "server:${ref.serverId}:${ref.userId}:${ref.itemId}"
            is TrackRef.Local -> "local:${ref.libraryId}:${ref.itemId}"
            is TrackRef.Unresolved -> "unresolved:${ref.placeholderKey}"
            null -> itemId.toString()
        }

/** 批量动作与 UI 行共用的选择投影；重复媒体按各自行键只命中一次。 */
internal fun selectedMusicSongs(
    songs: List<MusicSong>,
    selectedKeys: Set<String>,
): List<MusicSong> = songs.filter { song -> song.playlistSelectionKey() in selectedKeys }

/**
 * W5-T8（MUSIC-48）：播放失败 snackbar 文案。
 *
 * 非阻塞：只告知「哪首失败 + 已跳下一首 / 已停止」，不提供重试按钮（重试由控制器自动做一次）。
 */
fun musicPlaybackFailureMessage(failure: MusicPlaybackFailure): String {
    val title = failure.name.ifBlank { "当前曲目" }
    return if (failure.skippedToNext) {
        "「$title」播放失败，已跳到下一首"
    } else {
        "「$title」播放失败，已停止播放"
    }
}

/** 本地 / 服务器歌单 id 可能同形，列表 key 必须带来源类别。 */
fun MusicPlaylist.stableKey(): String = "${kind.name}:$id"

/**
 * 曲目列表详情（专辑 / 艺术家 / 歌单三种来源）。
 *
 * [songs] 是"以哪一份列表为播放上下文"的唯一依据：W3-T17 起点歌会把「该曲到列表尾」追加到队尾并起播， [source] / [sourceId] 记录新队列来源（MU-3
 * 的"继续播放"语义）。
 */
sealed interface MusicDetail {
    val title: String
    val songs: List<MusicSong>
    val source: QueueSource
    val sourceId: String?

    data class Album(val album: MusicAlbum) : MusicDetail {
        override val title: String
            get() = album.name

        override val songs: List<MusicSong>
            get() = album.songs

        override val source: QueueSource
            get() = QueueSource.ALBUM

        override val sourceId: String
            get() = album.key
    }

    data class Artist(val artist: MusicArtist) : MusicDetail {
        override val title: String
            get() = artist.name

        override val songs: List<MusicSong>
            get() = artist.songs

        override val source: QueueSource
            get() = QueueSource.ARTIST

        override val sourceId: String
            get() = artist.key
    }

    data class Playlist(
        val playlist: MusicPlaylist,
        override val songs: List<MusicSong>,
        val loading: Boolean = false,
    ) : MusicDetail {
        override val title: String
            get() = playlist.name

        override val source: QueueSource
            get() = QueueSource.PLAYLIST

        override val sourceId: String
            get() = playlist.id.toString()
    }

    /** 服务端收藏（W21-R2；顶栏「收藏」入口，写入走 UserData 白名单）。 */
    data class Favorites(
        override val songs: List<MusicSong>,
        val loading: Boolean = false,
    ) : MusicDetail {
        override val title: String
            get() = "收藏"

        override val source: QueueSource
            get() = QueueSource.FAVORITES

        override val sourceId: String?
            get() = null
    }

    /** 本地最近播放（W21-R2；按播放时间倒序）。 */
    data class Recent(override val songs: List<MusicSong>) : MusicDetail {
        override val title: String
            get() = "最近播放"

        override val source: QueueSource
            get() = QueueSource.MANUAL

        override val sourceId: String?
            get() = null
    }
}
