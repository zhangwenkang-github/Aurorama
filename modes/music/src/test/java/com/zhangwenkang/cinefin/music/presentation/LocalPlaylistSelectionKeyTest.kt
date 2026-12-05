package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSource
import com.zhangwenkang.cinefin.music.data.MusicSong
import com.zhangwenkang.cinefin.music.data.TrackRef
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class LocalPlaylistSelectionKeyTest {

    @Test
    fun sameItemIdAcrossNamespaces_hasDistinctSelectionKeys() {
        val itemId = UUID.randomUUID()
        val server =
            song(
                itemId = itemId,
                entryId = "server-entry",
                source = MusicItemSource.SERVER,
                ref = TrackRef.Server("server-a", UUID.randomUUID(), itemId),
            )
        val local =
            song(
                itemId = itemId,
                entryId = "local-entry",
                source = MusicItemSource.LOCAL,
                ref = TrackRef.Local(7, itemId),
            )

        assertNotEquals(server.playlistSelectionKey(), local.playlistSelectionKey())
        assertEquals("server-entry", server.playlistSelectionKey())
        assertEquals("local-entry", local.playlistSelectionKey())
    }

    @Test
    fun sameItemIdAndMissingOrDuplicateEntryIds_keepVisibleRowsDistinct() {
        val itemId = UUID.randomUUID()
        val first =
            song(
                itemId = itemId,
                entryId = null,
                rowKey = "server-playlist:test:0:$itemId",
            )
        val second =
            song(
                itemId = itemId,
                entryId = null,
                rowKey = "server-playlist:test:2:$itemId",
            )
        val duplicateEntryFirst =
            first.copy(
                playlistEntryId = "duplicate-entry",
                playlistRowKey = "server-playlist:test:0:duplicate-entry",
            )
        val duplicateEntrySecond =
            second.copy(
                playlistEntryId = "duplicate-entry",
                playlistRowKey = "server-playlist:test:2:duplicate-entry",
            )

        assertNotEquals(first.playlistSelectionKey(), second.playlistSelectionKey())
        assertNotEquals(
            duplicateEntryFirst.playlistSelectionKey(),
            duplicateEntrySecond.playlistSelectionKey(),
        )
    }

    @Test
    fun selectingTwoDuplicatePlaylistRows_projectsExactlyThoseTwoRows() {
        val repeatedId = UUID.randomUUID()
        val otherId = UUID.randomUUID()
        val first =
            song(
                itemId = repeatedId,
                entryId = null,
                rowKey = "server-playlist:test:0:$repeatedId",
            )
        val middle =
            song(
                itemId = otherId,
                entryId = null,
                rowKey = "server-playlist:test:1:$otherId",
            )
        val last =
            song(
                itemId = repeatedId,
                entryId = null,
                rowKey = "server-playlist:test:2:$repeatedId",
            )

        val selected =
            selectedMusicSongs(
                songs = listOf(first, middle, last),
                selectedKeys = setOf(first.playlistSelectionKey(), middle.playlistSelectionKey()),
            )

        assertEquals(listOf(first, middle), selected)
    }

    private fun song(
        itemId: UUID,
        entryId: String?,
        source: MusicItemSource = MusicItemSource.SERVER,
        ref: TrackRef? = null,
        rowKey: String? = null,
    ) =
        MusicSong(
            itemId = itemId,
            name = "Track",
            albumName = "Album",
            artist = null,
            indexNumber = null,
            runtimeTicks = 1,
            imageUri = null,
            source = source,
            playlistEntryId = entryId,
            playlistRowKey = rowKey,
            trackRef = ref,
        )
}
