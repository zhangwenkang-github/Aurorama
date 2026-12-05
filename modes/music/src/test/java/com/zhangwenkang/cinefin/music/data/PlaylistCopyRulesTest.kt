package com.zhangwenkang.cinefin.music.data

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistCopyRulesTest {
    private val serverId = "server-a"
    private val userId = UUID.fromString("00000000-0000-0000-0000-000000000601")
    private val songA = UUID.fromString("00000000-0000-0000-0000-000000000602")
    private val songB = UUID.fromString("00000000-0000-0000-0000-000000000603")
    private val hidden = UUID.fromString("00000000-0000-0000-0000-000000000604")

    @Test
    fun suggestedCopyNameUsesEditableFullWidthNumberSuffix() {
        assertEquals("通勤", suggestedPlaylistCopyName(" 通勤 ", emptySet()))
        assertEquals("通勤（2）", suggestedPlaylistCopyName("通勤", setOf("通勤")))
        assertEquals(
            "通勤（3）",
            suggestedPlaylistCopyName("通勤", setOf("通勤", "通勤（2）")),
        )
    }

    @Test
    fun uploadPlanKeepsCurrentScopeOrderAndDuplicates() {
        val entries =
            listOf(
                entry("A", serverTrack(songA)),
                entry("local", localTrack(songB)),
                entry("other-server", serverTrack(songA, serverId = "server-b")),
                entry("other-user", serverTrack(songA, userId = UUID.randomUUID())),
                entry("hidden", serverTrack(hidden)),
                entry("A duplicate", serverTrack(songA)),
            )

        val plan =
            planLocalPlaylistUpload(
                entries = entries,
                currentServerId = serverId,
                currentUserId = userId,
                visibleItemIds = setOf(songA, songB),
            )

        assertEquals(listOf(songA, songA), plan.itemIds)
        assertEquals(listOf(2, 3, 4, 5), plan.skipped.map { it.position })
        assertEquals(
            listOf(
                PlaylistCopySkipReason.LOCAL_LIBRARY,
                PlaylistCopySkipReason.OTHER_SERVER,
                PlaylistCopySkipReason.OTHER_ACCOUNT,
                PlaylistCopySkipReason.NOT_VISIBLE,
            ),
            plan.skipped.map { it.reason },
        )
    }

    @Test
    fun uploadPlanDistinguishesEmptyAndNoMatchingTracks() {
        val empty =
            planLocalPlaylistUpload(
                entries = emptyList(),
                currentServerId = serverId,
                currentUserId = userId,
                visibleItemIds = emptySet(),
            )
        val noMatch =
            planLocalPlaylistUpload(
                entries = listOf(entry("local", localTrack(songA))),
                currentServerId = serverId,
                currentUserId = userId,
                visibleItemIds = emptySet(),
            )

        assertTrue(empty.emptyReason.orEmpty().contains("为空"))
        assertTrue(noMatch.emptyReason.orEmpty().contains("本地媒体库"))
    }

    @Test
    fun serverCopyBuildsCurrentScopeTracksAndRejectsWrongScope() {
        val songs =
            listOf(
                serverSong(songA),
                serverSong(songB),
                serverSong(songA),
            )

        val tracks =
            serverPlaylistTracksForLocalCopy(
                songs = songs,
                currentServerId = serverId,
                currentUserId = userId,
            )

        assertEquals(
            listOf(
                TrackRef.Server(serverId, userId, songA),
                TrackRef.Server(serverId, userId, songB),
                TrackRef.Server(serverId, userId, songA),
            ),
            tracks?.map { it.ref },
        )
        assertNull(
            serverPlaylistTracksForLocalCopy(
                songs = songs + serverSong(songB, serverId = "server-b"),
                currentServerId = serverId,
                currentUserId = userId,
            )
        )
        assertNull(
            serverPlaylistTracksForLocalCopy(
                songs = songs + serverSong(songB, userId = UUID.randomUUID()),
                currentServerId = serverId,
                currentUserId = userId,
            )
        )
    }

    @Test
    fun localCopyReadbackRequiresExactOrderAndDuplicates() {
        val expected =
            listOf(
                TrackRef.Server(serverId, userId, songA),
                TrackRef.Server(serverId, userId, songB),
                TrackRef.Server(serverId, userId, songA),
            )

        assertEquals(
            3,
            confirmedLocalPlaylistCopyCount(
                entries = expected.mapIndexed { index, ref -> entry("$index", track(ref)) },
                expectedRefs = expected,
            ),
        )
        assertNull(
            confirmedLocalPlaylistCopyCount(
                entries =
                    listOf(
                            TrackRef.Server(serverId, userId, songA),
                            TrackRef.Server(serverId, userId, songA),
                            TrackRef.Server(serverId, userId, songB),
                        )
                        .mapIndexed { index, ref -> entry("$index", track(ref)) },
                expectedRefs = expected,
            )
        )
    }

    private fun serverTrack(
        itemId: UUID,
        serverId: String = this.serverId,
        userId: UUID = this.userId,
    ) =
        LocalPlaylistTrack(
            ref = TrackRef.Server(serverId, userId, itemId),
            snapshot = snapshot("Server $itemId"),
        )

    private fun localTrack(itemId: UUID) =
        LocalPlaylistTrack(
            ref = TrackRef.Local(libraryId = 7, itemId = itemId),
            snapshot = snapshot("Local $itemId"),
        )

    private fun track(ref: TrackRef) = LocalPlaylistTrack(ref, snapshot("Track"))

    private fun entry(id: String, track: LocalPlaylistTrack) =
        LocalPlaylistEntry(
            entryId = id,
            playlistId = UUID.fromString("00000000-0000-0000-0000-000000000605"),
            track = track,
        )

    private fun serverSong(
        itemId: UUID,
        serverId: String = this.serverId,
        userId: UUID = this.userId,
    ) =
        MusicSong(
            itemId = itemId,
            name = "Song $itemId",
            albumName = "Album",
            artist = "Artist",
            indexNumber = null,
            runtimeTicks = 1,
            imageUri = null,
            source = MusicItemSource.SERVER,
            serverId = serverId,
            userId = userId.toString(),
        )

    private fun snapshot(name: String) =
        PlaylistTrackSnapshot(
            displayName = name,
            albumName = "Album",
            artist = "Artist",
            imageUri = null,
            mediaSourceUri = null,
            runtimeTicks = 1,
        )
}
