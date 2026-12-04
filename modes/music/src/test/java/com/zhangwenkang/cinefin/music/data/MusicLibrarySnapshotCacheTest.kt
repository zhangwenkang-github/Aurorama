package com.zhangwenkang.cinefin.music.data

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibrarySnapshotCacheTest {
    private val scopeA =
        MusicLibraryCacheScope(
            serverId = "server-a",
            userId = "user-a",
            libraryId = UUID.fromString("11111111-1111-4111-8111-111111111111"),
        )
    private val scopeAOtherLibrary =
        scopeA.copy(libraryId = UUID.fromString("22222222-2222-4222-8222-222222222222"))
    private val scopeAOtherUser = scopeA.copy(userId = "user-b")
    private val scopeB = scopeA.copy(serverId = "server-b")

    private class Harness {
        var now = 1_700_000_000_000L
        val snapshots = mutableMapOf<Pair<MusicLibraryCacheScope, String>, Pair<String, Long>>()

        val cache =
            MusicLibrarySnapshotCache(
                readSnapshot = { scope, key, maxAgeMs ->
                    snapshots[scope to key]?.let { (raw, savedAt) ->
                        raw.takeIf { now >= savedAt && now - savedAt < maxAgeMs }
                    }
                },
                writeSnapshot = { scope, key, raw, savedAt ->
                    snapshots[scope to key] = raw to savedAt
                },
                clock = { now },
            )
    }

    @Test
    fun `snapshot is isolated by server account and music library`() {
        val harness = Harness()

        val latest = harness.cache.beginRequest(scopeA)
        assertTrue(harness.cache.writeIfLatest(scopeA, latest, library("同名专辑")))

        assertEquals("同名专辑", harness.cache.read(scopeA)?.songs?.single()?.albumName)
        assertNull(harness.cache.read(scopeAOtherLibrary))
        assertNull(harness.cache.read(scopeAOtherUser))
        assertNull(harness.cache.read(scopeB))
    }

    @Test
    fun `valid empty library is cached and remains distinguishable from a miss`() {
        val harness = Harness()
        val empty = MusicLibrary(emptyList(), emptyList(), emptyList())

        val request = harness.cache.beginRequest(scopeA)
        assertTrue(harness.cache.writeIfLatest(scopeA, request, empty))

        assertNotNull(harness.cache.read(scopeA))
        assertEquals(empty, harness.cache.read(scopeA))
    }

    @Test
    fun `a successful empty result replaces an older non empty snapshot`() {
        val harness = Harness()
        val first = harness.cache.beginRequest(scopeA)
        assertTrue(harness.cache.writeIfLatest(scopeA, first, library("旧专辑")))

        val second = harness.cache.beginRequest(scopeA)
        assertTrue(
            harness.cache.writeIfLatest(
                scopeA,
                second,
                MusicLibrary(emptyList(), emptyList(), emptyList()),
            )
        )

        assertNotNull(harness.cache.read(scopeA))
        assertEquals(emptyList<MusicSong>(), harness.cache.read(scopeA)?.songs)
    }

    @Test
    fun `persisted snapshot is available after a cold cache instance starts`() {
        val harness = Harness()
        val request = harness.cache.beginRequest(scopeA)
        assertTrue(harness.cache.writeIfLatest(scopeA, request, library("冷启动专辑")))

        val reopened =
            MusicLibrarySnapshotCache(
                readSnapshot = { scope, key, maxAgeMs ->
                    harness.snapshots[scope to key]?.let { (raw, savedAt) ->
                        raw.takeIf { harness.now >= savedAt && harness.now - savedAt < maxAgeMs }
                    }
                },
                writeSnapshot = { scope, key, raw, savedAt ->
                    harness.snapshots[scope to key] = raw to savedAt
                },
                clock = { harness.now },
            )

        assertEquals("冷启动专辑", reopened.read(scopeA)?.songs?.single()?.albumName)
    }

    @Test
    fun `late older request cannot overwrite the latest snapshot`() {
        val harness = Harness()
        val older = harness.cache.beginRequest(scopeA)
        val newer = harness.cache.beginRequest(scopeA)

        assertTrue(harness.cache.writeIfLatest(scopeA, newer, library("新结果")))
        assertFalse(harness.cache.writeIfLatest(scopeA, older, library("旧结果")))

        assertEquals("新结果", harness.cache.read(scopeA)?.songs?.single()?.albumName)
    }

    @Test
    fun `a response with another account identity cannot poison the current snapshot`() {
        val harness = Harness()
        val request = harness.cache.beginRequest(scopeA)

        assertFalse(
            harness.cache.writeIfLatest(
                scopeA,
                request,
                library("错账号", serverId = "server-a", userId = "user-b"),
            )
        )
        assertNull(harness.cache.read(scopeA))
    }

    @Test
    fun `snapshot round trip keeps cover uri and derives browse groups`() {
        val source =
            library(
                album = "一路生花",
                imageUri = "https://server-a.example/Items/1/Images/Primary?tag=cover-1",
            )

        val raw = MusicLibrarySnapshotCodec.encode(source)
        val decoded = MusicLibrarySnapshotCodec.decode(raw)

        assertEquals(source.songs.single().imageUri, decoded?.songs?.single()?.imageUri)
        assertEquals(source.albums, decoded?.albums)
        assertEquals(source.artists, decoded?.artists)
    }

    @Test
    fun `unknown snapshot schema is ignored without crashing`() {
        assertNull(MusicLibrarySnapshotCodec.decode("""{"schemaVersion":2,"songs":[]}"""))
        assertNull(MusicLibrarySnapshotCodec.decode("""{"schemaVersion":1,"songs":"broken"}"""))
        assertNull(MusicLibrarySnapshotCodec.decode("not-json"))
    }

    private fun library(
        album: String,
        imageUri: String? = null,
        serverId: String = scopeA.serverId,
        userId: String = scopeA.userId,
    ): MusicLibrary {
        val song =
            MusicSong(
                itemId = UUID.fromString("33333333-3333-4333-8333-333333333333"),
                name = "歌曲一",
                albumName = album,
                artist = "测试艺人",
                indexNumber = 1,
                runtimeTicks = 10_000_000L,
                imageUri = imageUri,
                serverId = serverId,
                userId = userId,
            )
        val songs = listOf(song)
        return MusicLibrary(
            songs = songs,
            albums = groupAlbums(songs),
            artists = groupArtists(songs),
        )
    }
}
