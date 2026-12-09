package com.zhangwenkang.cinefin.player.local.domain

import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.FindroidSeason
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import java.lang.reflect.Proxy
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistManagerSessionScopeTest {
    @Test
    fun `same uuids after scope switch resolve queue from the new scope`() = runBlocking {
        var scope = "A"
        val requestedSources = mutableListOf<String>()
        val manager =
            PlaylistManager(
                scopedRepository(
                    scope = { scope },
                    onSourceRequested = { sourceScope, itemId ->
                        requestedSources += "$sourceScope:$itemId"
                    },
                )
            )

        val firstSessionStart =
            manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertScopeSource("A", START_ID, firstSessionStart?.mediaSourceUri)
        assertTrue(manager.expandPendingSeriesQueue())
        val firstSessionNext = manager.buildPlayerItemAt(1)
        assertScopeSource("A", NEXT_ID, firstSessionNext?.mediaSourceUri)

        scope = "B"
        val secondSessionStart =
            manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        val secondSessionNext = manager.buildPlayerItemAt(1)

        assertScopeSource("B", START_ID, secondSessionStart?.mediaSourceUri)
        assertScopeSource("B", NEXT_ID, secondSessionNext?.mediaSourceUri)
        assertTrue(
            "new scope must request its own PlaybackInfo for the shared next item",
            "B:$NEXT_ID" in requestedSources,
        )
    }

    @Test
    fun `new playback session clears old queue build failures`() = runBlocking {
        var scope = "A"
        val manager =
            PlaylistManager(
                scopedRepository(
                    scope = { scope },
                    failOldScopeNextSource = { scope == "A" },
                )
            )

        manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        assertNull(
            "scope A failure is the setup for this regression",
            manager.buildPlayerItemAt(1),
        )

        scope = "B"
        manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        val rebuilt = manager.buildPlayerItemAt(1)

        assertScopeSource("B", NEXT_ID, rebuilt?.mediaSourceUri)
    }

    @Test
    fun `stale in flight queue build cannot populate a new session`() = runBlocking {
        var scope = "A"
        var blockNextSource = false
        val nextSourceEntered = CompletableDeferred<Unit>()
        val releaseNextSource = CompletableDeferred<Unit>()
        val manager =
            PlaylistManager(
                scopedRepository(
                    scope = { scope },
                    beforeSource = { itemId ->
                        if (blockNextSource && itemId == NEXT_ID) {
                            nextSourceEntered.complete(Unit)
                            releaseNextSource.await()
                        }
                    },
                )
            )

        manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        blockNextSource = true
        val staleBuild = async(Dispatchers.IO) { manager.buildPlayerItemAt(1) }
        nextSourceEntered.await()

        blockNextSource = false
        scope = "B"
        manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        releaseNextSource.complete(Unit)

        assertNull(
            "a stale builder must not return a player item into the new session",
            staleBuild.await(),
        )
        assertNull(
            "a stale builder must not populate the new session's item cache",
            manager.getPlayerItem(NEXT_ID),
        )
        val current = manager.buildPlayerItemAt(1)
        assertScopeSource("B", NEXT_ID, current?.mediaSourceUri)
    }

    @Test
    fun `a late initial metadata result cannot replace the new queue`() = runBlocking {
        var scope = "A"
        val oldMetadataEntered = CompletableDeferred<Unit>()
        val releaseOldMetadata = CompletableDeferred<Unit>()
        val manager =
            PlaylistManager(
                scopedRepository(
                    scope = { scope },
                    beforeEpisode = { requestScope ->
                        if (requestScope == "A") {
                            oldMetadataEntered.complete(Unit)
                            releaseOldMetadata.await()
                        }
                    },
                )
            )

        val oldStart =
            async(Dispatchers.IO) {
                manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
            }
        oldMetadataEntered.await()
        scope = "B"
        manager.getInitialItem(itemId = START_ID, itemKind = BaseItemKind.EPISODE)
        assertTrue(manager.expandPendingSeriesQueue())
        releaseOldMetadata.complete(Unit)

        assertNull(oldStart.await())
        assertTrue("the new queue must keep both episodes", manager.queueSize == 2)
        assertTrue(manager.findItem(START_ID)?.name == "B episode 1")
    }

    private fun scopedRepository(
        scope: () -> String,
        onSourceRequested: (String, UUID) -> Unit = { _, _ -> },
        beforeSource: suspend (UUID) -> Unit = {},
        beforeEpisode: suspend (String) -> Unit = {},
        failOldScopeNextSource: () -> Boolean = { false },
    ): JellyfinRepository =
        Proxy.newProxyInstance(
            JellyfinRepository::class.java.classLoader,
            arrayOf(JellyfinRepository::class.java),
        ) { proxy, method, args ->
            when (method.name) {
                "getEpisode" -> {
                    val requestScope = scope()
                    runBlocking { beforeEpisode(requestScope) }
                    episode(requestScope, START_ID, indexNumber = 1)
                }
                "getSeasons" -> listOf(season(scope()))
                "getEpisodes" ->
                    listOf(
                        episode(scope(), START_ID, indexNumber = 1),
                        episode(scope(), NEXT_ID, indexNumber = 2),
                    )
                "getMediaSources" -> {
                    val itemId = args!![0] as UUID
                    val requestScope = scope()
                    runBlocking { beforeSource(itemId) }
                    onSourceRequested(requestScope, itemId)
                    if (itemId == NEXT_ID && failOldScopeNextSource()) {
                        throw IllegalStateException("PlaybackInfo failed in old scope")
                    }
                    listOf(source(requestScope, itemId))
                }
                "toString" -> "PlaylistManagerSessionScopeTestRepository"
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args?.firstOrNull()
                else -> error("Unexpected repository call: ${method.name}")
            }
        } as JellyfinRepository

    private fun assertScopeSource(scope: String, itemId: UUID, uri: String?) {
        assertNotNull("expected a PlayerItem for $scope:$itemId", uri)
        assertTrue(
            "expected $scope stream for $itemId, got $uri",
            uri!!.startsWith("https://$scope.example.invalid/$itemId/"),
        )
    }

    private fun episode(scope: String, itemId: UUID, indexNumber: Int): FindroidEpisode =
        FindroidEpisode(
            id = itemId,
            name = "$scope episode $indexNumber",
            originalTitle = null,
            overview = "",
            indexNumber = indexNumber,
            indexNumberEnd = null,
            parentIndexNumber = 1,
            sources = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            runtimeTicks = 0L,
            playbackPositionTicks = 0L,
            premiereDate = null,
            seriesId = SERIES_ID,
            seriesName = "scope fixture",
            seasonId = SEASON_ID,
            seasonName = null,
            communityRating = null,
            people = emptyList(),
            images = FindroidImages(),
            chapters = emptyList(),
            trickplayInfo = null,
        )

    private fun season(scope: String): FindroidSeason =
        FindroidSeason(
            id = SEASON_ID,
            name = "$scope season",
            seriesId = SERIES_ID,
            seriesName = "scope fixture",
            originalTitle = null,
            overview = "",
            sources = emptyList(),
            indexNumber = 1,
            episodes = emptyList(),
            played = false,
            favorite = false,
            canPlay = true,
            canDownload = false,
            unplayedItemCount = 2,
            images = FindroidImages(),
        )

    private fun source(scope: String, itemId: UUID): FindroidSource =
        FindroidSource(
            id = "$scope-source",
            name = "$scope fixture",
            type = FindroidSourceType.REMOTE,
            path = "https://$scope.example.invalid/$itemId/stream",
            size = 1L,
            mediaStreams = emptyList(),
        )

    private companion object {
        val SERIES_ID: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val SEASON_ID: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val START_ID: UUID = UUID.fromString("a8b3563a-7691-5cf8-99ed-3416c976d877")
        val NEXT_ID: UUID = UUID.fromString("347c3038-7ac1-51e1-a500-6d8975699f2b")
    }
}
