package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSource
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistAddRulesTest {

    @Test
    fun `queue snapshot keeps played current queued and duplicate items in click order`() {
        val a = UUID.nameUUIDFromBytes("a".toByteArray())
        val b = UUID.nameUUIDFromBytes("b".toByteArray())
        val c = UUID.nameUUIDFromBytes("c".toByteArray())
        val upNextPlaying = item(a, "A current-next")
        val upNextTail = item(b, "B queued")
        val queue =
            MusicQueue(
                items = listOf(item(a, "A played"), item(b, "B current"), item(c, "C tail")),
                currentIndex = 1,
                source = QueueSource.MANUAL,
                upNextPlaying = upNextPlaying,
                upNext = listOf(upNextTail),
            )

        assertEquals(
            listOf("A played", "B current", "A current-next", "B queued", "C tail"),
            queuePlaylistItemsAtClick(queue).map(PlayerItem::name),
        )
        assertEquals(
            listOf(a, b, a, b, c),
            queuePlaylistItemsAtClick(queue).map(PlayerItem::itemId),
        )
    }

    @Test
    fun `queue snapshot for ABA keeps the played first A through current B`() {
        val a = UUID.nameUUIDFromBytes("aba-a".toByteArray())
        val b = UUID.nameUUIDFromBytes("aba-b".toByteArray())
        val queue =
            MusicQueue(
                items = listOf(item(a, "A played"), item(b, "B current"), item(a, "A tail")),
                currentIndex = 1,
                source = QueueSource.PLAYLIST,
                sourceId = "playlist-aba",
            )

        assertEquals(
            listOf("A played", "B current", "A tail"),
            queuePlaylistItemsAtClick(queue).map(PlayerItem::name),
        )
        assertEquals(listOf(a, b, a), queuePlaylistItemsAtClick(queue).map(PlayerItem::itemId))
    }

    @Test
    fun `feedback uses the actual confirmed count`() {
        assertEquals("已将 12 首加入《通勤》", playlistAddFeedbackMessage("通勤", 12))
        assertEquals("已加入《通勤》", playlistAddFeedbackMessage("通勤", 1))
        assertEquals("已创建《通勤》", playlistAddFeedbackMessage("通勤", 0))
        assertEquals(2_000L, PlaylistAddNoticeMillis)
        assertTrue(PlaylistAddNoticeFadeMillis in 1 until PlaylistAddNoticeMillis.toInt())
    }

    @Test
    fun `server creation requires writable online server-only tracks`() {
        val server = song("server", MusicItemSource.SERVER, serverId = "server-a")
        val identityless = server.copy(serverId = null, userId = null)
        val local = song("local", MusicItemSource.LOCAL)

        assertTrue(
            canCreateServerPlaylistForSongs(
                listOf(identityless, identityless),
                canWrite = true,
                offline = false,
            )
        )
        assertFalse(
            canCreateServerPlaylistForSongs(listOf(server, local), canWrite = true, offline = false)
        )
        assertFalse(
            canCreateServerPlaylistForSongs(listOf(server), canWrite = false, offline = false)
        )
        assertFalse(
            canCreateServerPlaylistForSongs(listOf(server), canWrite = true, offline = true)
        )
        assertFalse(canCreateServerPlaylistForSongs(emptyList(), canWrite = true, offline = false))
    }

    @Test
    fun `playlist picker row includes count and source`() {
        assertEquals(
            "12 首 · 本地",
            playlistPickerRowDetail(
                MusicPlaylist(
                    id = UUID.randomUUID(),
                    name = "通勤",
                    imageUri = null,
                    songCount = 12,
                    kind = MusicPlaylistKind.LOCAL,
                )
            ),
        )
        assertEquals(
            "服务器歌单",
            playlistPickerRowDetail(
                MusicPlaylist(
                    id = UUID.randomUUID(),
                    name = "收藏",
                    imageUri = null,
                    songCount = null,
                    kind = MusicPlaylistKind.SERVER,
                )
            ),
        )
    }

    @Test
    fun `queue artist always has readable fallback`() {
        assertEquals("某歌手", queueArtistLabel("某歌手"))
        assertEquals("未知歌手", queueArtistLabel("  "))
        assertEquals("未知歌手", queueArtistLabel(null))
    }

    private fun item(id: UUID, name: String) =
        PlayerItem(
            name = name,
            itemId = id,
            mediaSourceId = "source-$name",
            playbackPosition = 0L,
            mediaSourceUri = "https://example.test/$name",
        )

    private fun song(id: String, source: MusicItemSource, serverId: String? = null) =
        MusicSong(
            itemId = UUID.nameUUIDFromBytes(id.toByteArray()),
            name = id,
            albumName = "album",
            artist = "artist",
            indexNumber = null,
            runtimeTicks = 0L,
            imageUri = null,
            source = source,
            localUri = "content://local/$id".takeIf { source == MusicItemSource.LOCAL },
            serverId = serverId,
            userId =
                "00000000-0000-0000-0000-000000000001".takeIf { source == MusicItemSource.SERVER },
        )
}
