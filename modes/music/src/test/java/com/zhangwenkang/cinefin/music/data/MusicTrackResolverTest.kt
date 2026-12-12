package com.zhangwenkang.cinefin.music.data

import android.content.Context
import android.content.SharedPreferences
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.local.LocalMediaKind
import com.zhangwenkang.cinefin.local.LocalPlayableSource
import com.zhangwenkang.cinefin.local.localItemIdFor
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSourceType
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogAccessMode
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/** W9-T5（F4）：已下载曲目点击 → 直接走本地文件，不经服务器条目 / 音频流协商。 */
class MusicTrackResolverTest {

    private val itemId = UUID.fromString("354cc62f-e51d-ae66-693d-6e12d747e56b")
    private val localPath =
        "/storage/emulated/0/Android/data/io.github.zhangwenkang.aurorama/files/downloads/song.g1"

    private val origin = JellyfinOrigin("server", UUID.randomUUID())
    private val scope =
        MediaCatalogScope(origin.serverId, origin.userId, MediaCatalogAccessMode.Offline, 0)

    private fun downloadedSong() =
        MusicSong(
            itemId = itemId,
            name = "一路生花",
            albumName = "一路生花",
            artist = "测试艺人",
            indexNumber = 1,
            runtimeTicks = 0L,
            imageUri = null,
        )

    private fun localSource() =
        FindroidSource(
            id = "local-source",
            name = "本地文件",
            type = FindroidSourceType.LOCAL,
            path = localPath,
            size = 28_367_204L,
            mediaStreams = emptyList(),
            downloadTaskStatus = "COMPLETED",
        )

    private fun resolver(
        repository: JellyfinRepository,
        localLibrary: LocalLibraryRepository = mockk { coEvery { playable(any()) } returns null },
    ) =
        MusicTrackResolver(
            catalogSession =
                mockk {
                    every { currentScope() } returns scope
                    every { isCurrent(scope) } returns true
                    every { repository() } returns repository
                },
            localLibrary = localLibrary,
            appPreferences = mockk<AppPreferences>(relaxed = true),
            context = mockk<Context>(relaxed = true),
        )

    @Test
    fun `offline inventory can play its exact permitted file without a signed in account`() =
        runBlocking {
            val repository = mockk<JellyfinRepository>()
            val session = mockk<MediaCatalogSession>()
            every { session.currentScope() } returns null
            every { session.repository() } returns repository
            val storage = mockk<SharedPreferences>(relaxed = true)
            val prefs = AppPreferences(storage)
            every { storage.getBoolean(prefs.offlineMode.backendName, false) } returns true
            val resolver =
                MusicTrackResolver(
                    session,
                    mockk { coEvery { playable(any()) } returns null },
                    prefs,
                    mockk(relaxed = true),
                )
            val song = downloadedSong().copy(offlineSourceId = "local-source")
            coEvery { repository.getOfflineMusicDownload(itemId, "local-source") } returns
                localSource()
            assertEquals(localPath, resolver.toPlayerItem(song).mediaSourceUri)
            coEvery { repository.getOfflineMusicDownload(itemId, "local-source") } returns null
            assertEquals(true, runCatching { resolver.toPlayerItem(song) }.isFailure)
            coVerify(exactly = 0) { repository.getRemoteMusicQueueSources(any()) }
            coVerify(exactly = 0) { repository.getDownloadedLocalSource(any()) }
        }

    @Test
    fun `downloaded song resolves the local file without any server source request`() =
        runBlocking {
            val repository = mockk<JellyfinRepository>()
            coEvery { repository.getMusicQueueDownload(itemId, origin, null) } returns localSource()
            coEvery { repository.getMediaSources(any(), any(), any()) } throws
                IllegalStateException("下载曲目不得再查 PlaybackInfo")
            coEvery { repository.getMusicStreamUrl(any(), any()) } throws
                IllegalStateException("下载曲目不得构造流地址")

            val item = resolver(repository).toPlayerItem(downloadedSong())

            assertEquals(localPath, item.mediaSourceUri)
            assertEquals(TrackSourceType.LOCAL, item.trackSource?.sourceType)
            assertEquals("local-source", item.mediaSourceId)
            coVerify(exactly = 1) { repository.getMusicQueueDownload(itemId, origin, null) }
            coVerify(exactly = 0) { repository.getDownloadedLocalSource(itemId) }
            coVerify(exactly = 0) { repository.getMediaSources(any(), any(), any()) }
            coVerify(exactly = 0) { repository.getMusicStreamUrl(any(), any()) }
            coVerify(exactly = 0) { repository.getItem(any()) }
            coVerify(exactly = 0) { repository.getStreamUrl(any(), any()) }
        }

    @Test
    fun `local synthetic song resolves the exact indexed document`() = runBlocking {
        val repository = mockk<JellyfinRepository>()
        val uri = "content://media/external/audio/media/43"
        val id = localItemIdFor(uri)
        val library = mockk<LocalLibraryRepository>()
        coEvery { library.playable(id) } returns
            LocalPlayableSource(id, "设备音乐", uri, LocalMediaKind.MUSIC)

        val item = resolver(repository, library).toPlayerItem(downloadedSong().copy(itemId = id))

        assertEquals(uri, item.mediaSourceUri)
        assertEquals(TrackSourceType.LOCAL, item.trackSource?.sourceType)
        coVerify(exactly = 0) { repository.getRemoteMusicQueueSources(any()) }
    }

    @Test
    fun `local media library song never asks the repository for sources`() = runBlocking {
        val repository = mockk<JellyfinRepository>()

        val uri = "content://media/external/audio/media/42"
        val id = localItemIdFor(uri)
        val library = mockk<LocalLibraryRepository>()
        coEvery { library.playable(id) } returns
            LocalPlayableSource(id, "设备音乐", uri, LocalMediaKind.MUSIC)

        resolver(repository, library)
            .toPlayerItem(downloadedSong().copy(itemId = id, localUri = uri))

        coVerify(exactly = 0) { repository.getDownloadedLocalSource(any()) }
        coVerify(exactly = 0) { repository.getMediaSources(any(), any(), any()) }
        coVerify(exactly = 0) { repository.getItem(any()) }
    }
}
