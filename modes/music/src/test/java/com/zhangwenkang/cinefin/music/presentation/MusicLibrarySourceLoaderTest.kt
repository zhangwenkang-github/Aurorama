package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSourceFilter
import com.zhangwenkang.cinefin.music.data.MusicLibrary
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicSong
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicLibrarySourceLoaderTest {

    private val playlist =
        MusicPlaylist(
            id = UUID.fromString("11111111-2222-3333-4444-555555555555"),
            name = "测试播放列表",
            imageUri = null,
            songCount = 7,
        )

    private fun emptyLibrary() = MusicLibrary(emptyList(), emptyList(), emptyList())

    private fun downloadedSong(name: String) =
        MusicSong(
            itemId = UUID.fromString("99999999-8888-4777-8666-555555555555"),
            name = name,
            albumName = "一路生花",
            artist = "测试艺人",
            indexNumber = 1,
            runtimeTicks = 0L,
            imageUri = null,
        )

    @Test
    fun `library failure still publishes an existing playlist summary`() = runBlocking {
        val publishedPlaylists = mutableListOf<List<MusicPlaylist>>()
        val offlineError = IOException("HTTP host unreachable")

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = false,
                loadLibrary = { throw offlineError },
                loadOfflineLibrary = { error("offline library must not be used") },
                loadPlaylists = { listOf(playlist) },
                onLibraryLoaded = {},
                onPlaylistsLoaded = { publishedPlaylists += it },
            )

        assertEquals(listOf(listOf(playlist)), publishedPlaylists)
        assertEquals(listOf(playlist), result.playlists)
        assertEquals(offlineError, result.libraryError)
        assertNull(result.playlistsError)
        assertFalse(
            shouldShowBlockingMusicError(
                errorMessage = offlineError.message,
                hasRenderableContent = listOf(playlist).isNotEmpty(),
            )
        )
    }

    @Test
    fun `playlist summary publishes before a slow library request finishes`() = runBlocking {
        val releaseLibrary = CompletableDeferred<Unit>()
        val playlistPublished = CompletableDeferred<Unit>()

        val load =
            async(start = CoroutineStart.UNDISPATCHED) {
                loadMusicLibrarySources(
                    offline = false,
                    forceServerPlaylistRefresh = false,
                    loadLibrary = {
                        releaseLibrary.await()
                        emptyLibrary()
                    },
                    loadOfflineLibrary = { error("offline library must not be used") },
                    loadPlaylists = { listOf(playlist) },
                    onLibraryLoaded = {},
                    onPlaylistsLoaded = { playlistPublished.complete(Unit) },
                )
            }

        withTimeout(1_000) { playlistPublished.await() }
        assertFalse(load.isCompleted)

        releaseLibrary.complete(Unit)
        assertEquals(listOf(playlist), load.await().playlists)
    }

    @Test
    fun `both sources publish normally when both requests succeed`() = runBlocking {
        val library = emptyLibrary()
        val publishedLibraries = mutableListOf<MusicLibrary>()
        val publishedPlaylists = mutableListOf<List<MusicPlaylist>>()

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = false,
                loadLibrary = { library },
                loadOfflineLibrary = { error("offline library must not be used") },
                loadPlaylists = { listOf(playlist) },
                onLibraryLoaded = { publishedLibraries += it },
                onPlaylistsLoaded = { publishedPlaylists += it },
            )

        assertEquals(listOf(library), publishedLibraries)
        assertEquals(listOf(listOf(playlist)), publishedPlaylists)
        assertEquals(library, result.library)
        assertEquals(listOf(playlist), result.playlists)
        assertNull(result.libraryError)
        assertNull(result.playlistsError)
    }

    @Test
    fun `playlist failure does not discard a successful library`() = runBlocking {
        val library = emptyLibrary()
        val publishedLibraries = mutableListOf<MusicLibrary>()
        val playlistError = IOException("playlist request failed")

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = true,
                loadLibrary = { library },
                loadOfflineLibrary = { error("offline library must not be used") },
                loadPlaylists = { throw playlistError },
                onLibraryLoaded = { publishedLibraries += it },
                onPlaylistsLoaded = { error("failed playlists must not be published") },
            )

        assertEquals(listOf(library), publishedLibraries)
        assertEquals(library, result.library)
        assertNull(result.playlists)
        assertNull(result.libraryError)
        assertEquals(playlistError, result.playlistsError)
    }

    @Test
    fun coldEntryDoesNotShowLoadingBeforeCheckingTheSnapshot() {
        assertFalse(MusicModeViewModel.UiState(tab = MusicTab.SONGS).waitingForMusicTab())
    }

    @Test
    fun `playlist summaries arriving first never publish a zero song count`() {
        val songs = MusicModeViewModel.UiState(tab = MusicTab.SONGS, checkingStartupCache = false)
        val playlistsReady = songs.copy(playlistsLoaded = true, playlists = listOf(playlist))
        assertTrue(songs.waitingForMusicTab())
        assertTrue(playlistsReady.waitingForMusicTab())
        assertFalse(playlistsReady.copy(tab = MusicTab.PLAYLISTS).waitingForMusicTab())
        assertFalse(playlistsReady.copy(libraryLoaded = true).waitingForMusicTab())
        assertFalse(songs.copy(loading = false).waitingForMusicTab())
    }

    @Test
    fun `initial load is cache first and explicit refresh forces playlists`() = runBlocking {
        val requestedRefreshFlags = mutableListOf<Boolean>()

        loadMusicLibrarySources(
            offline = false,
            forceServerPlaylistRefresh = false,
            loadLibrary = { emptyLibrary() },
            loadOfflineLibrary = { error("offline library must not be used") },
            loadPlaylists = { forceRefresh ->
                requestedRefreshFlags += forceRefresh
                listOf(playlist)
            },
            onLibraryLoaded = {},
            onPlaylistsLoaded = {},
        )
        loadMusicLibrarySources(
            offline = false,
            forceServerPlaylistRefresh = true,
            loadLibrary = { emptyLibrary() },
            loadOfflineLibrary = { error("offline library must not be used") },
            loadPlaylists = { forceRefresh ->
                requestedRefreshFlags += forceRefresh
                listOf(playlist)
            },
            onLibraryLoaded = {},
            onPlaylistsLoaded = {},
        )

        assertEquals(listOf(false, true), requestedRefreshFlags)
    }

    @Test
    fun `offline mode only reads the local library`() = runBlocking {
        val localLibrary = emptyLibrary()
        var serverLibraryCalls = 0
        var serverPlaylistCalls = 0
        var cacheCalls = 0

        val result =
            loadMusicLibrarySources(
                offline = true,
                forceServerPlaylistRefresh = true,
                loadCachedLibrary = {
                    cacheCalls += 1
                    error("online cache must not be read in active offline mode")
                },
                loadLibrary = {
                    serverLibraryCalls += 1
                    error("server library must not be requested")
                },
                loadOfflineLibrary = { localLibrary },
                loadPlaylists = {
                    serverPlaylistCalls += 1
                    error("server playlists must not be requested")
                },
                onLibraryLoaded = {},
                onPlaylistsLoaded = {},
            )

        assertEquals(0, serverLibraryCalls)
        assertEquals(0, serverPlaylistCalls)
        assertEquals(0, cacheCalls)
        assertEquals(localLibrary, result.library)
        assertEquals(emptyList<MusicPlaylist>(), result.playlists)
    }

    @Test
    fun `active offline includes downloads and device files regardless of saved filter`() {
        val streamed = downloadedSong("仅服务器")
        val downloaded = downloadedSong("已下载")
        val local = downloadedSong("本机媒体库")

        for (filter in MusicItemSourceFilter.entries) {
            assertEquals(
                listOf(downloaded, local),
                visibleMusicSongs(
                    offline = true,
                    selected = filter,
                    serverSongs = listOf(streamed),
                    downloadedSongs = listOf(downloaded),
                    localSongs = listOf(local),
                ),
            )
        }
        assertEquals(
            listOf(streamed),
            visibleMusicSongs(
                offline = false,
                selected = MusicItemSourceFilter.SERVER,
                serverSongs = listOf(streamed),
                downloadedSongs = listOf(downloaded),
                localSongs = listOf(local),
            ),
        )
    }

    @Test
    fun `cached library publishes before a slow network refresh finishes`() = runBlocking {
        val cached = emptyLibrary()
        val releaseNetwork = CompletableDeferred<Unit>()
        val cachePublished = CompletableDeferred<Unit>()

        val load =
            async(start = CoroutineStart.UNDISPATCHED) {
                loadMusicLibrarySources(
                    offline = false,
                    forceServerPlaylistRefresh = false,
                    loadCachedLibrary = { cached },
                    loadLibrary = {
                        releaseNetwork.await()
                        emptyLibrary()
                    },
                    loadOfflineLibrary = { error("offline library must not be used") },
                    loadPlaylists = { emptyList() },
                    onLibraryLoaded = {},
                    onCachedLibraryLoaded = { cachePublished.complete(Unit) },
                    onPlaylistsLoaded = {},
                )
            }

        withTimeout(1_000) { cachePublished.await() }
        assertFalse(load.isCompleted)

        releaseNetwork.complete(Unit)
        assertTrue(load.await().libraryLoadedFromCache)
    }

    @Test
    fun `failed refresh keeps a valid empty snapshot instead of replacing it with downloads`() =
        runBlocking {
            val cachedEmpty = emptyLibrary()
            val downloaded =
                MusicLibrary(
                    songs = listOf(downloadedSong("已下载曲目")),
                    albums = emptyList(),
                    artists = emptyList(),
                )
            val offlineError = IOException("HTTP host unreachable")
            var offlineCalls = 0

            val result =
                loadMusicLibrarySources(
                    offline = false,
                    forceServerPlaylistRefresh = false,
                    loadCachedLibrary = { cachedEmpty },
                    loadLibrary = { throw offlineError },
                    loadOfflineLibrary = {
                        offlineCalls += 1
                        downloaded
                    },
                    loadPlaylists = { emptyList() },
                    onLibraryLoaded = {},
                    onCachedLibraryLoaded = {},
                    onPlaylistsLoaded = {},
                )

            assertEquals(cachedEmpty, result.cachedLibrary)
            assertTrue(result.libraryLoadedFromCache)
            assertNull(result.library)
            assertFalse(result.libraryFallback)
            assertEquals(0, offlineCalls)
            assertEquals(offlineError, result.libraryError)
        }

    @Test
    fun `hydrated empty library does not turn a cached failure into a blocking empty page`() {
        val state =
            MusicModeViewModel.UiState(
                loading = false,
                libraryLoaded = true,
                loadErrorTitle = "曲库加载失败",
                loadErrorMessage = "网络不可用",
            )

        assertFalse(
            shouldShowBlockingMusicError(
                errorMessage = state.loadErrorMessage,
                hasRenderableContent = state.hasRenderableMusicContent(),
            )
        )
    }

    @Test
    fun `server library failure falls back to the downloaded offline library`() = runBlocking {
        val downloaded =
            MusicLibrary(
                songs = listOf(downloadedSong("一路生花")),
                albums = emptyList(),
                artists = emptyList(),
            )
        val published = mutableListOf<MusicLibrary>()
        val offlineError = IOException("HTTP host unreachable")

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = false,
                loadLibrary = { throw offlineError },
                loadOfflineLibrary = { downloaded },
                loadPlaylists = { emptyList() },
                onLibraryLoaded = { published += it },
                onPlaylistsLoaded = {},
            )

        // 冷启动断网：在线曲库失败 → 已下载音乐必须上屏（songs > 0），错误保留为页面提示。
        assertEquals(emptyList<MusicLibrary>(), published)
        assertEquals(downloaded, result.library)
        assertTrue(result.libraryFallback)
        val library = requireNotNull(result.library)
        assertEquals(1, library.songs.size)
        assertEquals(offlineError, result.libraryError)
        assertFalse(
            shouldShowBlockingMusicError(
                errorMessage = offlineError.message,
                hasRenderableContent = library.songs.isNotEmpty(),
            )
        )
    }

    @Test
    fun `server library failure keeps the error state when nothing is downloaded`() = runBlocking {
        val published = mutableListOf<MusicLibrary>()
        val offlineError = IOException("HTTP host unreachable")

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = false,
                loadLibrary = { throw offlineError },
                loadOfflineLibrary = { emptyLibrary() },
                loadPlaylists = { emptyList() },
                onLibraryLoaded = { published += it },
                onPlaylistsLoaded = {},
            )

        assertEquals(emptyList<MusicLibrary>(), published)
        assertNull(result.library)
        assertFalse(result.libraryFallback)
        assertEquals(offlineError, result.libraryError)
        assertTrue(shouldShowBlockingMusicError(offlineError.message, false))
    }

    @Test
    fun `server library failure ignores a broken offline library read`() = runBlocking {
        val offlineError = IOException("HTTP host unreachable")

        val result =
            loadMusicLibrarySources(
                offline = false,
                forceServerPlaylistRefresh = false,
                loadLibrary = { throw offlineError },
                loadOfflineLibrary = { throw IOException("sidecar unreadable") },
                loadPlaylists = { emptyList() },
                onLibraryLoaded = { error("failed offline read must not publish") },
                onPlaylistsLoaded = {},
            )

        assertNull(result.library)
        assertFalse(result.libraryFallback)
        assertEquals(offlineError, result.libraryError)
    }

    @Test
    fun `load errors block the page only when no content is available`() {
        assertTrue(shouldShowBlockingMusicError("HTTP host unreachable", false))
        assertFalse(shouldShowBlockingMusicError("HTTP host unreachable", true))
        assertFalse(shouldShowBlockingMusicError(null, false))
    }

    @Test
    fun `initial library failure preserves an explicitly saved category`() {
        assertEquals(
            MusicTab.ALBUMS,
            musicTabAfterInitialSourceLoad(
                currentTab = MusicTab.ALBUMS,
                firstLoad = true,
                libraryFailed = true,
                albumCount = 0,
                playlistCount = 1,
                hasSavedTab = true,
            ),
        )
    }

    @Test
    fun `initial library failure opens available playlist summaries`() {
        assertEquals(
            MusicTab.PLAYLISTS,
            musicTabAfterInitialSourceLoad(
                currentTab = MusicTab.ALBUMS,
                firstLoad = true,
                libraryFailed = true,
                albumCount = 0,
                playlistCount = 1,
            ),
        )
        // W5-T24：默认 tab 改「建议」后，首屏降级同样要落到有内容的歌单
        assertEquals(
            MusicTab.PLAYLISTS,
            musicTabAfterInitialSourceLoad(
                currentTab = MusicTab.SUGGESTIONS,
                firstLoad = true,
                libraryFailed = true,
                albumCount = 0,
                playlistCount = 1,
            ),
        )
        assertEquals(
            MusicTab.ALBUMS,
            musicTabAfterInitialSourceLoad(
                currentTab = MusicTab.ALBUMS,
                firstLoad = false,
                libraryFailed = true,
                albumCount = 0,
                playlistCount = 1,
            ),
        )
    }
}
