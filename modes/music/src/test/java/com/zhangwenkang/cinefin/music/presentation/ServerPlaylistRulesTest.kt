package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSource
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import com.zhangwenkang.cinefin.music.data.MusicSong
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** W8-T4：服务器歌单新建 / 加入的纯规则（名称校验、服务器曲目过滤、行可用性）。 */
class ServerPlaylistRulesTest {

    private fun song(
        id: String,
        source: MusicItemSource,
        entryId: String? = null,
        rowKey: String? = null,
        serverId: String? = null,
        userId: String? = null,
    ): MusicSong =
        MusicSong(
            itemId = UUID.fromString("00000000-0000-0000-0000-00000000000$id"),
            name = "song-$id",
            albumName = "album",
            artist = "artist",
            indexNumber = null,
            runtimeTicks = 0L,
            imageUri = null,
            source = source,
            localUri = "content://local/$id".takeIf { source == MusicItemSource.LOCAL },
            playlistEntryId = entryId,
            playlistRowKey = rowKey,
            serverId = serverId,
            userId = userId,
        )

    private fun playlist(kind: MusicPlaylistKind): MusicPlaylist =
        MusicPlaylist(
            id = UUID.fromString("00000000-0000-0000-0000-000000000900"),
            name = "歌单",
            imageUri = null,
            songCount = null,
            kind = kind,
        )

    @Test
    fun `歌单名去首尾空白后非空才算有效`() {
        assertEquals("通勤歌单", normalizedServerPlaylistName("  通勤歌单 "))
        assertNull(normalizedServerPlaylistName("   "))
        assertNull(normalizedServerPlaylistName(""))
    }

    @Test
    fun `服务器歌单只收服务器来源曲目且保持原序`() {
        val serverA = song("1", MusicItemSource.SERVER)
        val local = song("2", MusicItemSource.LOCAL)
        val serverB = song("3", MusicItemSource.SERVER)

        assertEquals(
            listOf(serverA.itemId, serverB.itemId),
            serverPlaylistItemIds(listOf(serverA, local, serverB)),
        )
        assertTrue(serverPlaylistItemIds(listOf(local)).isEmpty())
    }

    @Test
    fun `服务器歌单行只在待加入曲目全部来自服务器时可点`() {
        val server = playlist(MusicPlaylistKind.SERVER)
        val allServer = listOf(song("1", MusicItemSource.SERVER), song("2", MusicItemSource.SERVER))
        val mixed = allServer + song("3", MusicItemSource.LOCAL)

        assertTrue(canAddToServerPlaylist(server, allServer))
        assertFalse(canAddToServerPlaylist(server, mixed))
        assertFalse(canAddToServerPlaylist(server, emptyList()))
        assertFalse(canAddToServerPlaylist(server, allServer, canWrite = false))
        assertFalse(canAddToServerPlaylist(server, allServer, offline = true))
    }

    @Test
    fun `本地歌单不受服务器来源限制`() {
        val local = playlist(MusicPlaylistKind.LOCAL)
        val mixed = listOf(song("1", MusicItemSource.SERVER), song("2", MusicItemSource.LOCAL))

        assertFalse(canAddToServerPlaylist(local, mixed))
        assertEquals("歌单", playlistAddRowLabel(local))
    }

    @Test
    fun `服务器歌单行文案带纯文本后缀`() {
        assertEquals("歌单 · 服务器", playlistAddRowLabel(playlist(MusicPlaylistKind.SERVER)))
    }

    @Test
    fun `批量加入歌单只要有选中条目就可用`() {
        assertTrue(
            musicBatchActionEnabled(
                MusicBatchAction.ADD_TO_PLAYLIST,
                listOf(SongBatchCaps(downloaded = true, fromLocalLibrary = true)),
                inPlaylist = false,
            )
        )
        assertTrue(
            musicBatchActionEnabled(
                MusicBatchAction.ADD_TO_PLAYLIST,
                listOf(SongBatchCaps()),
                inPlaylist = true,
            )
        )
        assertFalse(
            musicBatchActionEnabled(
                MusicBatchAction.ADD_TO_PLAYLIST,
                emptyList(),
                inPlaylist = true,
            )
        )
    }

    @Test
    fun `server write scope accepts missing ordinary identity but rejects cross scope`() {
        val currentServer = "server-a"
        val currentUser = "00000000-0000-0000-0000-000000000001"
        val missingIdentity = song("1", MusicItemSource.SERVER)
        val sameScope =
            song(
                "2",
                MusicItemSource.SERVER,
                serverId = currentServer,
                userId = currentUser,
            )
        val requested =
            serverPlaylistItemIdsForScope(
                songs = listOf(missingIdentity, sameScope, missingIdentity),
                currentServerId = currentServer,
                currentUserId = currentUser,
            )

        assertEquals(
            listOf(missingIdentity.itemId, sameScope.itemId, missingIdentity.itemId),
            requested,
        )
        assertNull(
            serverPlaylistItemIdsForScope(
                listOf(sameScope.copy(serverId = "server-b")),
                currentServerId = currentServer,
                currentUserId = currentUser,
            )
        )
        assertNull(
            serverPlaylistItemIdsForScope(
                listOf(sameScope.copy(userId = "00000000-0000-0000-0000-000000000002")),
                currentServerId = currentServer,
                currentUserId = currentUser,
            )
        )
        assertNull(
            serverPlaylistItemIdsForScope(
                listOf(sameScope.copy(userId = null)),
                currentServerId = currentServer,
                currentUserId = currentUser,
            )
        )
        assertNull(
            serverPlaylistItemIdsForScope(
                listOf(song("3", MusicItemSource.LOCAL)),
                currentServerId = currentServer,
                currentUserId = currentUser,
            )
        )
    }

    @Test
    fun `server append count is confirmed only by exact ordered readback`() {
        val a = song("4", MusicItemSource.SERVER)
        val b = song("5", MusicItemSource.SERVER)
        val before = listOf(a, b, a)
        val after = before + listOf(a, b)

        assertEquals(
            2,
            confirmedServerPlaylistAppendCount(before, after, listOf(a.itemId, b.itemId)),
        )
        assertNull(
            confirmedServerPlaylistAppendCount(
                before,
                before + listOf(b, a),
                listOf(a.itemId, b.itemId),
            )
        )
        assertNull(
            confirmedServerPlaylistAppendCount(before, before + a, listOf(a.itemId, b.itemId))
        )
        assertNull(
            confirmedServerPlaylistAppendCount(
                listOf(a, b),
                listOf(b, a, a, b),
                listOf(a.itemId, b.itemId),
            )
        )
    }

    @Test
    fun `server readback retries only reads until the exact result appears`() = runBlocking {
        var reads = 0
        val result =
            readServerPlaylistUntilConfirmed(
                attempts = 4,
                delayMillis = 1L,
                read = {
                    reads++
                    if (reads < 3) null else "confirmed"
                },
                isConfirmed = { it == "confirmed" },
            )

        assertEquals("confirmed", result)
        assertEquals(3, reads)
    }

    @Test
    fun `unconfirmed server write copy never claims a count`() {
        assertEquals("已提交《通勤》，数量未确认", playlistWriteUnconfirmedMessage("通勤", created = false))
        assertEquals("已创建《通勤》，数量未确认", playlistWriteUnconfirmedMessage("通勤", created = true))
    }
}
