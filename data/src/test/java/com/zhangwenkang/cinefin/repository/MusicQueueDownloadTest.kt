package com.zhangwenkang.cinefin.repository

import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.models.FindroidSourceDto
import com.zhangwenkang.cinefin.models.FindroidSourceType
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class MusicQueueDownloadTest {
    @get:Rule val files = TemporaryFolder()

    private val itemId = UUID.fromString("d8390ffc-17fb-4b75-9ea2-cfbabcf15e80")
    private val origin =
        JellyfinOrigin("server-a", UUID.fromString("73eecf32-6ecb-432a-8854-debc8d78bba2"))
    private val dao = mockk<ServerDatabaseDao>()

    @Test
    fun verifiesCompletedFileAndEquivalentFileUri() = runBlocking {
        val local = files.newFile("track with spaces.flac").apply { writeText("media") }
        val source = storedSource(local)
        coEvery { dao.getSource(source.id) } returns source
        coEvery { dao.getMediaStreamsBySourceId(source.id) } returns emptyList()

        assertEquals(local.path, dao.findMusicQueueDownload(itemId, source.id, origin, null)?.path)
        assertEquals(
            local.path,
            dao.findMusicQueueDownload(itemId, source.id, origin, local.toURI().toString())?.path,
        )
        val replacement = files.newFile("replacement.flac").apply { writeText("media") }
        assertNull(dao.findMusicQueueDownload(itemId, source.id, origin, replacement.path))
        coVerify(exactly = 0) { dao.getSources(any()) }
    }

    @Test
    fun rejectsIncorrectOrUnknownOriginAndMismatchedSource() = runBlocking {
        val local = files.newFile("source.flac").apply { writeText("media") }
        val source = storedSource(local)
        val rejected =
            listOf(
                source.copy(originServerId = "server-b"),
                source.copy(originUserId = UUID.randomUUID().toString()),
                source.copy(originServerId = null),
                source.copy(originUserId = null),
                source.copy(itemId = UUID.randomUUID()),
                source.copy(id = "another-source"),
                source.copy(type = FindroidSourceType.REMOTE),
            )
        for (untrusted in rejected) {
            coEvery { dao.getSource(source.id) } returns untrusted
            assertNull(dao.findMusicQueueDownload(itemId, source.id, origin, local.path))
        }
        coVerify(exactly = 0) { dao.getMediaStreamsBySourceId(any()) }
    }

    @Test
    fun rejectsMissingEmptyPartialAndIncompleteFiles() = runBlocking {
        val partial = files.newFile("track.download").apply { writeText("partial") }
        val full = files.newFile("track.flac").apply { writeText("media") }
        val source = storedSource(full)
        val rejected =
            listOf(
                storedSource(File(files.root, "missing.flac")),
                storedSource(files.newFile("empty.flac")),
                storedSource(partial),
                source.copy(totalBytes = full.length() + 1L),
                source.copy(taskStatus = "FAILED"),
                source.copy(path = "content://fixture/track"),
            )
        coEvery { dao.getMediaStreamsBySourceId(source.id) } returns emptyList()
        for (untrusted in rejected) {
            coEvery { dao.getSource(source.id) } returns untrusted
            assertNull(dao.findMusicQueueDownload(itemId, source.id, origin, null))
        }
    }

    @Test
    fun offlineInventoryChecksTheSelectedSourceAndCurrentPermission() = runBlocking {
        val file = files.newFile("offline.flac").apply { writeText("music") }
        val source = storedSource(file).copy(originServerId = null, originUserId = null)
        coEvery { dao.getMediaStreamsBySourceId(source.id) } returns emptyList()
        coEvery { dao.getSource(source.id) } returns source
        assertEquals(file.path, dao.findOfflineMusicDownload(itemId, source.id)?.path)
        assertNull(dao.findOfflineMusicDownload(UUID.randomUUID(), source.id))
        coEvery { dao.getSource(source.id) } returns source.copy(allowOffline = false)
        assertNull(dao.findOfflineMusicDownload(itemId, source.id))
        coEvery { dao.getSource(source.id) } returns source.copy(taskStatus = "FAILED")
        assertNull(dao.findOfflineMusicDownload(itemId, source.id))
        coVerify(exactly = 0) { dao.getSources(any()) }
    }

    @Test
    fun normalPlaybackSelectsTheCurrentAccountFileAmongMatchingItemIds() = runBlocking {
        val local = files.newFile("account-a.flac").apply { writeText("media A") }
        val foreign = files.newFile("account-b.flac").apply { writeText("media B") }
        val current = storedSource(local)
        val other =
            storedSource(foreign)
                .copy(id = "other-source", originUserId = UUID.randomUUID().toString())
        coEvery { dao.getSources(itemId) } returns listOf(other, current)
        coEvery { dao.getMediaStreamsBySourceId(current.id) } returns emptyList()

        assertEquals(local.path, dao.findMusicQueueDownload(itemId, origin)?.path)
        assertNull(dao.findMusicQueueDownload(itemId, origin, foreign.path))
        coVerify(exactly = 0) { dao.getMediaStreamsBySourceId(other.id) }
    }

    private fun storedSource(file: File): FindroidSourceDto =
        FindroidSourceDto(
            id = "music-source",
            itemId = itemId,
            path = file.path,
            name = file.name,
            type = FindroidSourceType.LOCAL,
            taskStatus = "COMPLETED",
            totalBytes = file.length(),
            originServerId = origin.serverId,
            originUserId = origin.userId.toString(),
        )
}
