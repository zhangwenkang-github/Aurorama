package com.zhangwenkang.cinefin.music.data

import android.content.Context
import android.content.SharedPreferences
import com.zhangwenkang.cinefin.database.music.MusicStorage
import com.zhangwenkang.cinefin.database.music.StoredQueue
import com.zhangwenkang.cinefin.database.music.StoredQueueItem
import com.zhangwenkang.cinefin.database.music.StoredQueueKind
import com.zhangwenkang.cinefin.database.music.StoredQueueState
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.local.LocalMediaKind
import com.zhangwenkang.cinefin.local.LocalPlayableSource
import com.zhangwenkang.cinefin.local.localItemIdFor
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import com.zhangwenkang.cinefin.player.core.domain.models.RepeatMode
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSourceType
import com.zhangwenkang.cinefin.player.local.domain.MusicPlaybackController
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
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * W9-T5（F4b）契约：队列快照里的 http(s) 流地址只当上个会话的地址提示，恢复 / 起播时按当前解析链重解析。
 *
 * 场景来自 K60 断网实证（`F:\Develop\code_data\qa\w9-t5\`）：快照里是旧主机（jellyfins）的流地址， 恢复后按播放键直接把旧地址交给 ExoPlayer
 * → UnknownHost / BUFFERING 卡死。修复后同一快照必须命中本机已下载文件。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MusicQueueRestoreReparseTest {
    private val mainDispatcher = StandardTestDispatcher()

    @Before
    fun setMainDispatcher() {
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun resetMainDispatcher() {
        Dispatchers.resetMain()
    }

    @Test
    fun `旧快照必须同时匹配服务器路径和账号`() {
        val base = "https://fixture.example/jellyfin"
        val track = "$base/Audio/$downloadedId/universal?UserId=$accountA"
        assertTrue(queueStreamMatches(track, base, accountA, downloadedId))
        assertFalse(queueStreamMatches(track, base, accountB, downloadedId))
        assertFalse(queueStreamMatches(track, base, accountA, missingId))
        assertFalse(
            queueStreamMatches(track, "https://fixture.example/other", accountA, downloadedId)
        )
        assertFalse(
            queueStreamMatches(track, "https://other.example/jellyfin", accountA, downloadedId)
        )
        assertFalse(queueStreamMatches(track.substringBefore('?'), base, accountA, downloadedId))
        assertFalse(queueStreamMatches("$track&UserId=$accountB", base, accountA, downloadedId))
        assertFalse(queueStreamMatches("$track&userid=$accountB", base, accountA, downloadedId))
        assertFalse(queueStreamMatches(track, null, accountA, downloadedId))
    }

    @Test
    fun `其他服务器或账号的快照在下载重解析前丢弃`() = runBlocking {
        val stored = storedQueue()
        val repository = mockk<JellyfinRepository>()
        val session = session(repository)
        val persister = persister(stored, session)
        for (scope in listOf(scope(accountB), scope(accountA).copy(serverId = "other"), null)) {
            every { session.currentScope() } returns scope
            assertNull(persister.load())
        }
        coVerify(exactly = 0) { repository.getMusicQueueDownload(any(), any(), any(), any()) }
        coVerify(exactly = 0) { repository.getDownloadedLocalSource(any()) }
    }

    @Test
    fun `升级后原账号能恢复含下载文件和待播项的旧队列`() = runBlocking {
        val base = "https://fixture.example/jellyfin"
        val stored = storedQueue()
        val current = stored.items[0].copy(mediaSourceUri = localPath)
        val online =
            stored.items[1].copy(
                mediaSourceUri = "$base/Audio/$missingId/universal?UserId=$accountA"
            )
        val upNext = stored.items[2].copy(mediaSourceUri = upNextLocalPath)
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns base
        val persister =
            persister(
                stored.copy(
                    items = listOf(current, online, upNext),
                    state = stored.state.copy(owner = null),
                ),
                session(repository),
            )

        val snapshot = requireNotNull(persister.load())
        assertEquals("server/$accountA", snapshot.queue.owner)
        assertEquals(localPath, snapshot.queue.currentItem?.mediaSourceUri)
        assertEquals(12_000L, snapshot.queue.currentItem?.playbackPosition)
        assertEquals(online.mediaSourceUri, snapshot.queue.items[1].mediaSourceUri)
        assertEquals(upNextLocalPath, snapshot.queue.upNext.single().mediaSourceUri)
        assertEquals(snapshot.queue, persister.prepareForPlayback(snapshot.queue))
    }

    @Test
    fun `离线按保存地址核对旧混合队列 本地续播保留位置`() = runBlocking {
        val base = "https://fixture.example/jellyfin"
        val original = storedQueue()
        val stored =
            original.copy(
                items =
                    listOf(
                        original.items[0].copy(mediaSourceUri = localPath),
                        original.items[1].copy(
                            mediaSourceUri = "$base/Audio/$missingId/universal?UserId=$accountA"
                        ),
                    ),
                state = original.state.copy(owner = null),
            )
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns ""
        coEvery { repository.getMusicQueueBaseUrl("server") } returns base
        val session = session(repository)
        every { session.currentScope() } returns
            scope(accountA).copy(accessMode = MediaCatalogAccessMode.Offline)
        val persister = persister(stored, session)

        val queue = requireNotNull(persister.load()).queue
        assertEquals(2, queue.items.size)
        val playable = requireNotNull(persister.prepareForPlayback(queue))
        assertEquals(localPath, playable.items.single().mediaSourceUri)
        assertEquals(12_000L, playable.currentItem?.playbackPosition)
        assertTrue(playable.preserveStoredSnapshot)
        coVerify(exactly = 0) { repository.getRemoteMusicQueueSources(any()) }
    }

    @Test
    fun `离线续播保留原快照 可在线全量恢复 明确新建队列仍能保存`() =
        runTest(mainDispatcher) {
            val base = "https://fixture.example/jellyfin"
            val original = storedQueue()
            val raw =
                original.copy(
                    items =
                        listOf(
                            original.items[0].copy(mediaSourceUri = localPath),
                            original.items[1].copy(
                                mediaSourceUri = "$base/Audio/$missingId/universal?UserId=$accountA"
                            ),
                        )
                )
            val storage = mockk<MusicStorage>()
            val saved = CompletableDeferred<StoredQueue>()
            coEvery { storage.saveQueue(any()) } coAnswers
                {
                    saved.complete(firstArg())
                    Unit
                }
            val repository = repositoryWithDownloads()
            val session = session(repository)
            every { session.currentScope() } returns
                scope(accountA).copy(accessMode = MediaCatalogAccessMode.Offline)
            val persister = persister(raw, session, storage = storage)
            val restored = requireNotNull(persister.load()).queue
            val offline = requireNotNull(persister.prepareForPlayback(restored))

            persister.persistNow(offline)
            runCurrent()
            coVerify(exactly = 0) { storage.saveQueue(any()) }
            every { session.currentScope() } returns scope(accountA)
            val online =
                requireNotNull(persister.prepareForPlayback(requireNotNull(persister.load()).queue))
            assertEquals(
                raw.items.map { it.mediaSourceUri },
                online.items.map { it.mediaSourceUri },
            )
            assertEquals(12_000L, online.currentItem?.playbackPosition)
            assertFalse(online.preserveStoredSnapshot)

            val newQueue =
                MusicQueue(items = offline.items, source = QueueSource.MANUAL, owner = online.owner)
            persister.persistNow(newQueue)
            runCurrent()
            assertEquals(localPath, saved.await().items.single().mediaSourceUri)
            coVerify(exactly = 1) { storage.saveQueue(any()) }
        }

    @Test
    fun `恢复 B 的主队列和待播不借用 A 下载 起播只查询远端`() = runBlocking {
        val base = "https://fixture.example/jellyfin"
        val stored = storedQueue()
        val bTracks =
            stored.items.map { item ->
                item.copy(mediaSourceUri = "$base/Audio/${item.itemId}/universal?UserId=$accountB")
            }
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns base
        val currentUri = bTracks[0].mediaSourceUri + "&DeviceId=current-device"
        coEvery { repository.getRemoteMusicQueueSources(downloadedId) } returns
            listOf(localSource(downloadedId, localPath), remoteSource)
        every { repository.getMusicStreamUrl(downloadedId, any()) } returns currentUri
        val persister =
            persister(
                stored.copy(items = bTracks, state = stored.state.copy(owner = "server/$accountB")),
                session(repository, accountB),
            )
        val snapshot = requireNotNull(persister.load())
        assertEquals(bTracks[0].mediaSourceUri, snapshot.queue.currentItem?.mediaSourceUri)
        assertEquals(bTracks[2].mediaSourceUri, snapshot.queue.upNext.single().mediaSourceUri)

        val resolver = resolver(repository)
        val ready =
            persister.prepareForPlayback(snapshot.queue) { queue, currentRepository, scope ->
                val fresh =
                    resolver.resolveRestoredItem(queue.items[0], currentRepository, scope)
                        ?: return@prepareForPlayback null
                queue.copy(items = listOf(fresh) + queue.items.drop(1))
            }
        assertEquals(currentUri, ready?.currentItem?.mediaSourceUri)
        assertEquals(remoteSource.id, ready?.currentItem?.mediaSourceId)
        assertEquals(12_000L, ready?.currentItem?.playbackPosition)
        coVerify(exactly = 1) { repository.getRemoteMusicQueueSources(downloadedId) }
        coVerify(exactly = 0) { repository.getDownloadedLocalSource(any()) }
        coVerify(exactly = 0) { repository.getMediaSources(any(), any(), any()) }
    }

    @Test
    fun `普通起播同 ID 时不能将 A 的下载交给 B`() = runBlocking {
        val base = "https://fixture.example/jellyfin"
        val activeUri = "$base/Audio/$downloadedId/universal?UserId=$accountB"
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns base
        every { repository.getUserId() } returns accountB
        coEvery { repository.getRemoteMusicQueueSources(downloadedId) } returns listOf(remoteSource)
        every { repository.getMusicStreamUrl(downloadedId, any()) } returns activeUri
        val clicked = requireNotNull(storedQueue().toSnapshot()).queue.items[0]

        val played = resolver(repository, accountB).toPlayerItem(clicked.toRestoreMusicSong())

        assertEquals(activeUri, played.mediaSourceUri)
        assertEquals(TrackSourceType.SERVER, played.trackSource?.sourceType)
        coVerify(exactly = 1) { repository.getRemoteMusicQueueSources(downloadedId) }
    }

    @Test
    fun `恢复起播保留已校验当前曲目 不把其他账号的远端地址装入时间线`() = runBlocking {
        val base = "https://fixture.example/jellyfin"
        val stored = storedQueue()
        val current = stored.items[0].copy(mediaSourceUri = localPath)
        val foreignMain =
            stored.items[1].copy(
                mediaSourceUri = "$base/Audio/$missingId/universal?UserId=$accountB"
            )
        val sameAccount =
            storedItem(
                position = 2,
                itemId = missingId,
                name = "同账号曲目",
                uri = "$base/Audio/$missingId/universal?UserId=$accountA",
            )
        val foreignUpNext =
            stored.items[2].copy(
                position = 3,
                itemId = missingId.toString(),
                mediaSourceUri = "$base/Audio/$missingId/universal?UserId=$accountB",
            )
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns base
        val persister =
            persister(
                stored.copy(items = listOf(current, foreignMain, sameAccount, foreignUpNext)),
                session(repository),
            )

        val visible = requireNotNull(persister.load()).queue
        val foreign =
            requireNotNull(stored.copy(items = listOf(foreignMain)).toSnapshot())
                .queue
                .items
                .single()
        val ready =
            requireNotNull(
                persister.prepareForPlayback(
                    visible.copy(items = visible.items + foreign, upNext = listOf(foreign))
                )
            )
        assertNull(persister.prepareForPlayback(visible.copy(upNextPlaying = foreign)))
        assertEquals(localPath, ready.currentItem?.mediaSourceUri)
        assertEquals(12_000L, ready.currentItem?.playbackPosition)
        assertTrue(ready.items.any { item -> item.mediaSourceUri == sameAccount.mediaSourceUri })
        assertFalse(
            ready.playbackItems.any { item -> item.mediaSourceUri == foreignMain.mediaSourceUri }
        )
        coVerify(exactly = 0) { repository.getRemoteMusicQueueSources(missingId) }
    }

    @Test
    fun `拦截当前曲目的未知本地路径 并跳过不相关的待播路径`() = runBlocking {
        val repository = repositoryWithDownloads()
        val stored = storedQueue()
        for (position in listOf(0, 2)) {
            val invalidItems =
                stored.items.mapIndexed { index, item ->
                    if (index == position) item.copy(mediaSourceUri = "/unrelated.mp3") else item
                }
            val persister = persister(stored.copy(items = invalidItems), session(repository))
            val restored = persister.load()
            if (position == 0) {
                assertNull(restored)
            } else {
                val queue = requireNotNull(restored).queue
                assertEquals(12_000L, queue.currentItem?.playbackPosition)
                assertTrue(queue.upNext.isEmpty())
            }
        }
    }

    @Test
    fun `点击起播时复核下载源和挂起后的账号`() = runBlocking {
        val repository = repositoryWithDownloads()
        val session = session(repository)
        val persister = persister(storedQueue(), session)
        val queue = requireNotNull(persister.load()).queue
        assertNull(
            persister.prepareForPlayback(queue) { validated, _, _ ->
                every { session.currentScope() } returns scope(accountB)
                validated
            }
        )
        every { session.currentScope() } returns scope(accountA)
        coEvery {
            repository.getMusicQueueDownload(
                upNextDownloadedId,
                "local-$upNextDownloadedId",
                JellyfinOrigin("server", accountA),
                upNextLocalPath,
            )
        } returns null
        val ready = requireNotNull(persister.prepareForPlayback(queue))
        assertEquals(localPath, ready.currentItem?.mediaSourceUri)
        assertTrue(ready.upNext.isEmpty())
    }

    @Test
    fun `旧设备文档必须有同条目的音乐索引和原文档 URI`() = runBlocking {
        val documentUri = "content://fixture/music/123"
        val id = localItemIdFor(documentUri)
        val repository = repositoryWithDownloads()
        every { repository.getBaseUrl() } returns "https://fixture.example"
        val stored = storedQueue()
        val local = storedItem(0, id, "设备音乐", documentUri).copy(mediaSourceId = "local")
        val localOnly = stored.copy(items = listOf(local), state = stored.state.copy(owner = null))
        val library = mockk<LocalLibraryRepository>()
        val persister = persister(localOnly, session(repository), library)

        coEvery { library.playable(id) } returns null
        assertNull(persister.load())
        coEvery { library.playable(id) } returns
            LocalPlayableSource(
                id,
                "设备音乐",
                "content://fixture/music/elsewhere",
                LocalMediaKind.MUSIC,
            )
        assertNull(persister.load())
        coEvery { library.playable(id) } returns
            LocalPlayableSource(id, "设备音乐", documentUri, LocalMediaKind.MUSIC)
        val queue = requireNotNull(persister.load()).queue
        assertEquals(documentUri, queue.currentItem?.mediaSourceUri)

        coEvery { library.playable(id) } throws IOException("文档索引无法读取")
        assertNull(persister.prepareForPlayback(queue))
        coEvery { library.playable(id) } throws CancellationException("视图已关闭")
        val result = runCatching { persister.prepareForPlayback(queue) }
        assertTrue(result.exceptionOrNull() is CancellationException)
    }

    @Test
    fun `下载查询失败时远端仍可恢复 本机路径拒绝起播`() = runBlocking {
        val repository = repositoryWithDownloads()
        val persister = persister(storedQueue(), session(repository))
        val queue = requireNotNull(persister.load()).queue
        coEvery { repository.getMusicQueueDownload(any(), any(), any(), any()) } throws
            IOException("下载表无法读取")

        assertEquals(staleUri, persister.load()?.queue?.currentItem?.mediaSourceUri)
        assertNull(persister.prepareForPlayback(queue))
    }

    private val accountA = UUID.fromString("ad4b9da1-2135-43ed-8a0a-e62fbaec5e21")
    private val accountB = UUID.fromString("baa6a551-cca1-49b2-9068-7dd22a132146")
    private val remoteSource =
        FindroidSource("remote", "远端", FindroidSourceType.REMOTE, "", 0L, emptyList())

    private fun scope(account: UUID) =
        MediaCatalogScope("server", account, MediaCatalogAccessMode.Online, revision = 0L)

    private fun session(repository: JellyfinRepository, account: UUID = accountA) =
        mockk<MediaCatalogSession> {
            every { currentScope() } returns scope(account)
            every { repository() } returns repository
            every { isCurrent(any()) } answers { currentScope() == firstArg<MediaCatalogScope>() }
        }

    private fun persister(
        stored: StoredQueue,
        session: MediaCatalogSession,
        localLibrary: LocalLibraryRepository = mockk(),
        storage: MusicStorage = mockk(),
    ): MusicQueuePersister {
        coEvery { storage.loadQueue() } returns stored
        return MusicQueuePersister(
            store = MusicQueueStore(storage),
            playbackController =
                mockk<MusicPlaybackController> {
                    every { queue } returns MutableStateFlow(null)
                    every { positionMs } returns MutableStateFlow(0L)
                },
            appPreferences = appPreferences(),
            catalogSession = session,
            localLibrary = localLibrary,
        )
    }

    private val downloadedId = UUID.fromString("354cc62f-e51d-ae66-693d-6e12d747e56b")
    private val missingId = UUID.fromString("7a2b1e55-3f5a-4d7e-9a6b-0c1d2e3f4a5b")
    private val upNextDownloadedId = UUID.fromString("c1d2e3f4-a5b6-4c7d-8e9f-0a1b2c3d4e5f")
    private val localPath =
        "/storage/emulated/0/Android/data/io.github.zhangwenkang.aurorama/files/downloads/song.g1"
    private val upNextLocalPath =
        "/storage/emulated/0/Android/data/io.github.zhangwenkang.aurorama/files/downloads/next.g1"

    /** 上个会话的地址：旧主机 + 旧 UserId / DeviceId，当前 jellyfin-test 会话不可用。 */
    private val staleUri =
        "https://jellyfins.zhangwenkang.com/Audio/$downloadedId/universal" +
            "?Container=flac&UserId=$accountA&DeviceId=old-device&EnableRedirection=true"
    private val staleMissingUri =
        "https://jellyfins.zhangwenkang.com/Audio/$missingId/universal" +
            "?Container=mp3&AudioCodec=mp3&AudioBitRate=128000&EnableRedirection=true"

    private fun localSource(sourceId: UUID, path: String) =
        FindroidSource(
            id = "local-$sourceId",
            name = "本地文件",
            type = FindroidSourceType.LOCAL,
            path = path,
            size = 28_367_204L,
            mediaStreams = emptyList(),
            downloadTaskStatus = "COMPLETED",
        )

    private fun storedItem(
        position: Int,
        itemId: UUID,
        name: String,
        uri: String,
        playbackPositionMs: Long = 0L,
        kind: String = StoredQueueKind.MAIN,
    ) =
        StoredQueueItem(
            position = position,
            itemId = itemId.toString(),
            name = name,
            mediaSourceId = "local-$itemId",
            playbackPositionMs = playbackPositionMs,
            mediaSourceUri = uri,
            thumbnailUri = null,
            indexNumber = position + 1,
            kind = kind,
        )

    /** 上个会话留下的快照：当前曲已下载、下一首未下载、接下来播放条目已下载。 */
    private fun storedQueue() =
        StoredQueue(
            items =
                listOf(
                    storedItem(0, downloadedId, "一路生花", staleUri, playbackPositionMs = 12_000L),
                    storedItem(1, missingId, "佛系少女", staleMissingUri),
                    storedItem(
                        position = 2,
                        itemId = upNextDownloadedId,
                        name = "夜曲",
                        uri =
                            "https://jellyfins.zhangwenkang.com/Audio/$upNextDownloadedId/universal",
                        kind = StoredQueueKind.UP_NEXT,
                    ),
                ),
            state =
                StoredQueueState(
                    currentIndex = 0,
                    positionMs = 12_000L,
                    repeatMode = RepeatMode.OFF.name,
                    shuffleEnabled = false,
                    source = QueueSource.MANUAL.name,
                    sourceId = null,
                    savedAt = 5L,
                    owner = "server/$accountA",
                ),
        )

    private fun appPreferences(): AppPreferences {
        val preferences =
            mockk<SharedPreferences>(relaxed = true).also { preferences ->
                every { preferences.getBoolean(any(), any()) } answers { secondArg() }
                every { preferences.getInt(any(), any()) } answers { secondArg() }
                every { preferences.getLong(any(), any()) } answers { secondArg() }
                every { preferences.getFloat(any(), any()) } answers { secondArg() }
                every { preferences.getString(any(), any()) } answers { secondArg() }
            }
        return AppPreferences(preferences)
    }

    private fun resolver(
        repository: JellyfinRepository,
        account: UUID = accountA,
    ) =
        MusicTrackResolver(
            catalogSession = session(repository, account),
            localLibrary = mockk { coEvery { playable(any()) } returns null },
            appPreferences = appPreferences(),
            context = mockk<Context>(relaxed = true),
        )

    private fun repositoryWithDownloads(): JellyfinRepository =
        mockk<JellyfinRepository>().also { repository ->
            every { repository.getBaseUrl() } returns "https://fixture.example/jellyfin"
            coEvery { repository.getMusicQueueBaseUrl(any()) } answers { repository.getBaseUrl() }
            coEvery {
                repository.getMusicQueueDownload(any(), any<JellyfinOrigin>(), any())
            } coAnswers
                {
                    val itemId = firstArg<UUID>()
                    repository.getMusicQueueDownload(
                        itemId,
                        "local-$itemId",
                        secondArg(),
                        thirdArg(),
                    )
                }
            coEvery { repository.getDownloadedLocalSource(downloadedId) } returns
                localSource(downloadedId, localPath)
            coEvery { repository.getDownloadedLocalSource(upNextDownloadedId) } returns
                localSource(upNextDownloadedId, upNextLocalPath)
            coEvery { repository.getDownloadedLocalSource(missingId) } returns null
            coEvery { repository.getMusicQueueDownload(any(), any(), any(), any()) } answers
                {
                    val itemId = firstArg<UUID>()
                    val sourceId = secondArg<String>()
                    val origin = thirdArg<JellyfinOrigin>()
                    val expectedPath = arg<String?>(3)
                    val path =
                        when (itemId) {
                            downloadedId -> localPath
                            upNextDownloadedId -> upNextLocalPath
                            else -> null
                        }
                    if (
                        origin == JellyfinOrigin("server", accountA) &&
                            sourceId == "local-$itemId" &&
                            path != null &&
                            (expectedPath == null || expectedPath == path)
                    ) {
                        localSource(itemId, path)
                    } else {
                        null
                    }
                }
            coEvery { repository.getMediaSources(any(), any(), any()) } throws
                IllegalStateException("恢复已下载曲目不得查 PlaybackInfo")
            coEvery { repository.getMusicStreamUrl(any(), any()) } throws
                IllegalStateException("恢复已下载曲目不得构造流地址")
        }

    /** 恢复入口（`MusicQueuePersister.load`）：断网冷启动后底栏「播放」用的就是这份快照。 */
    @Test
    fun `恢复快照时过期跨服务器地址命中本机已下载文件 未下载条目保留原地址`() = runBlocking {
        val repository = repositoryWithDownloads()
        val persister = persister(storedQueue(), session(repository))

        val snapshot = persister.load()!!

        val current = snapshot.queue.items[0]
        assertEquals(localPath, current.mediaSourceUri)
        assertEquals("local-$downloadedId", current.mediaSourceId)
        assertEquals(TrackSourceType.LOCAL, current.trackSource?.sourceType)
        assertEquals(12_000L, current.playbackPosition)
        // 未下载的曲目不在恢复阶段打网络：保留原地址，交给起播路径重解析
        assertEquals(staleMissingUri, snapshot.queue.items[1].mediaSourceUri)
        // 「接下来播放」条目同样重解析
        assertEquals(upNextLocalPath, snapshot.queue.upNext.single().mediaSourceUri)
        coVerify(exactly = 0) { repository.getMediaSources(any(), any(), any()) }
        coVerify(exactly = 0) { repository.getMusicStreamUrl(any(), any()) }
    }

    /** 按播放键路径：已证明归属的本地曲目复核后直接续播。 */
    @Test
    fun `按播放键起播已校验文件 保留续播位置`() = runBlocking {
        val repository = repositoryWithDownloads()
        val persister = persister(storedQueue(), session(repository))
        val queue = requireNotNull(persister.load()).queue
        val validated = requireNotNull(persister.prepareForPlayback(queue))
        val focus = requireNotNull(validated.currentItem)
        val played =
            requireNotNull(
                resolver(repository).resolveRestoredItem(focus, repository, scope(accountA))
            )

        assertEquals(localPath, played.mediaSourceUri)
        assertEquals(TrackSourceType.LOCAL, played.trackSource?.sourceType)
        assertEquals(12_000L, played.playbackPosition)
        assertEquals(focus.name, played.name)
        coVerify(exactly = 0) { repository.getDownloadedLocalSource(downloadedId) }
        coVerify(exactly = 0) { repository.getRemoteMusicQueueSources(any()) }
    }

    /** tap 路径：点快照 / 降级曲库里的曲目也走同一解析链，命中本地文件即可离线起播。 */
    @Test
    fun `tap 直开快照曲目走同一解析链命中本地文件`() = runBlocking {
        val repository = repositoryWithDownloads()
        val tapped = storedQueue().toSnapshot()!!.queue.items[0]

        val played = resolver(repository).toPlayerItem(tapped.toRestoreMusicSong())

        assertEquals(localPath, played.mediaSourceUri)
        assertEquals(TrackSourceType.LOCAL, played.trackSource?.sourceType)
        coVerify(exactly = 1) {
            repository.getMusicQueueDownload(downloadedId, JellyfinOrigin("server", accountA), null)
        }
        coVerify(exactly = 0) { repository.getDownloadedLocalSource(downloadedId) }
        coVerify(exactly = 0) { repository.getMediaSources(any(), any(), any()) }
    }

    /** 重解析失败（断网且未下载）沿用快照条目，起播不因重解析整体失败。 */
    @Test
    fun `重解析失败沿用快照地址不抛出`() = runBlocking {
        val stale = storedQueue().toSnapshot()!!.queue.items[0]

        val fallback =
            stale.reparsedForPlayback(canReuseSavedAddress = true) {
                throw IllegalStateException("HTTP host unreachable")
            }

        assertEquals(stale, fallback)
        assertNull(
            stale.reparsedForPlayback(canReuseSavedAddress = false) {
                throw IllegalStateException("HTTP host unreachable")
            }
        )
    }

    /** 本地地址（文档 / 文件 / 绝对路径）直接复用，不再解析；http(s) 一律视为需要重解析。 */
    @Test
    fun `本地地址不重解析 服务器流地址重解析`() = runBlocking {
        var resolves = 0
        val local = storedQueue().toSnapshot()!!.queue.items[0].copy(mediaSourceUri = localPath)
        local.reparsedForPlayback(canReuseSavedAddress = false) {
            resolves++
            error("本地地址不得重解析")
        }
        assertEquals(0, resolves)

        assertTrue(isLocalPlaybackUri(localPath))
        assertTrue(isLocalPlaybackUri("content://media/external/audio/media/42"))
        assertTrue(isLocalPlaybackUri("file:///storage/emulated/0/Music/a.flac"))
        assertFalse(isLocalPlaybackUri(staleUri))
        assertFalse(isLocalPlaybackUri(staleMissingUri))
    }

    /** 下载文件的绝对路径在恢复时按本地来源回推（旧实现只认 content://，会误标服务器）。 */
    @Test
    fun `恢复时下载文件绝对路径按本地来源回推`() {
        val restored = restoredTrackSource(localPath)
        assertEquals(TrackSourceType.LOCAL, restored.sourceType)
        assertFalse(restored.isTranscoded)

        val server = restoredTrackSource(staleMissingUri)
        assertEquals(TrackSourceType.SERVER, server.sourceType)
        assertTrue(server.isTranscoded)
    }
}
