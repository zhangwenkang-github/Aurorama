package com.zhangwenkang.cinefin.repository

import android.content.Context
import android.content.SharedPreferences
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.models.BookDownloadTaskDto
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.utils.DownloadMediaSidecar
import dagger.hilt.android.EntryPointAccessors
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.api.client.ApiClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderBookSourceIsolationTest {
    @Test
    fun `offline cover requires a matching active account even when the book is readable`() =
        runBlocking {
            withLegacyBook(owners = listOf(FIRST_USER), recordedOwner = FIRST_USER) {
                repository,
                file,
                setSource,
                enableOffline ->
                val scope = MetadataNamespace(SERVER_ID, FIRST_USER.toString())
                enableOffline()
                assertNull(repository.verifiedLocalBook(ITEM_ID, scope))
                setSource(SERVER_ID, SECOND_USER)
                assertNull(repository.verifiedLocalBook(ITEM_ID, scope))
                setSource(SERVER_ID, FIRST_USER)
                assertEquals(file, repository.verifiedLocalBook(ITEM_ID, scope))
            }
        }

    @Test
    fun `another signed in account cannot open the first account book from its server entry`() =
        runBlocking {
            withLegacyBook(owners = listOf(FIRST_USER), recordedOwner = FIRST_USER) {
                repository,
                file,
                setSource,
                _ ->
                assertNull(repository.localFile(ITEM_ID))
                assertTrue(repository.listCurrentSourceFiles().isEmpty())
                assertTrue(
                    runCatching { repository.ensureLocalFile(ITEM_ID) }.exceptionOrNull()
                        is IOException
                )
                setSource("another-server", FIRST_USER)
                assertNull(repository.localFile(ITEM_ID))
                assertTrue(repository.listCurrentSourceFiles().isEmpty())
                setSource(SERVER_ID, FIRST_USER)
                assertEquals(file, repository.ensureLocalFile(ITEM_ID))
                assertEquals(ITEM_ID, repository.listCurrentSourceFiles().single().itemId)
                assertEquals("first account bytes", file.readText())
            }
        }

    @Test
    fun `legacy origin with contradictory completed tasks remains offline only`() = runBlocking {
        withLegacyBook(
            owners = listOf(FIRST_USER, SECOND_USER),
            recordedOwner = SECOND_USER,
        ) { repository, file, _, enableOffline ->
            assertNull(repository.localFile(ITEM_ID))
            assertTrue(repository.listCurrentSourceFiles().isEmpty())
            assertEquals(ITEM_ID, repository.listLocalFiles().single().itemId)
            enableOffline()
            assertEquals(file, repository.ensureLocalFile(ITEM_ID))
            assertEquals(ITEM_ID, repository.listCurrentSourceFiles().single().itemId)
        }
    }

    @Test
    fun `offline access to an existing file needs no download credentials`() = runBlocking {
        withLegacyBook(owners = emptyList(), recordedOwner = null) { repository, file, _, offline ->
            offline()
            assertEquals(file, repository.awaitBookDownload(ITEM_ID, null))
            assertEquals(
                BookDownloadEnqueueResult.AlreadyDownloaded,
                repository.enqueueBookDownload(ITEM_ID, null),
            )
        }
    }

    @Test
    fun `unowned legacy book remains available in offline mode`() = runBlocking {
        withLegacyBook(owners = emptyList(), recordedOwner = null) {
            repository,
            file,
            _,
            enableOffline ->
            assertNull(repository.localFile(ITEM_ID))
            assertTrue(repository.listCurrentSourceFiles().isEmpty())
            assertEquals(ITEM_ID, repository.listLocalFiles().single().itemId)
            enableOffline()
            assertEquals(file, repository.ensureLocalFile(ITEM_ID))
            assertEquals(ITEM_ID, repository.listCurrentSourceFiles().single().itemId)
        }
    }

    private suspend fun withLegacyBook(
        owners: List<UUID>,
        recordedOwner: UUID?,
        test: suspend (ReaderRepository, File, (String, UUID) -> Unit, () -> Unit) -> Unit,
    ) {
        val root = createTempDirectory(prefix = "reader-isolation").toFile()
        mockkStatic(EntryPointAccessors::class)
        try {
            val file =
                File(root, "books/$ITEM_ID.book").apply {
                    checkNotNull(parentFile).mkdirs()
                    writeText("first account bytes")
                }
            if (recordedOwner != null) {
                assertTrue(
                    recordBookDownloadProvenance(
                        DownloadMediaSidecar.forFile(File(root, "download_media.tsv")),
                        BookDownloadOrigin(SERVER_ID, recordedOwner, ITEM_ID, "Local book"),
                    )
                )
            }
            val database = mockk<ServerDatabaseDao>(relaxUnitFun = true)
            coEvery { database.getBookDownloadTasks() } returns owners.map { bookTask(file, it) }
            val entryPoint = mockk<BookDownloadTaskDaoEntryPoint>()
            every { entryPoint.database() } returns database
            val context = mockk<Context>()
            every { context.applicationContext } returns context
            every { context.filesDir } returns root
            every {
                EntryPointAccessors.fromApplication(
                    context,
                    BookDownloadTaskDaoEntryPoint::class.java,
                )
            } returns entryPoint
            var activeServer = SERVER_ID
            var activeUser: UUID? = SECOND_USER
            var offline = false
            val api = mockk<JellyfinApi>(relaxed = true)
            every { api.userId } answers { activeUser }
            val apiClient = mockk<ApiClient>()
            every { api.api } returns apiClient
            every { apiClient.baseUrl } answers { if (offline) null else "https://test.invalid" }
            every { apiClient.accessToken } answers { if (offline) null else "token" }
            val preferences = mockk<SharedPreferences>(relaxed = true)
            val appPreferences = AppPreferences(preferences)
            every { preferences.getString(appPreferences.currentServer.backendName, any()) } answers
                {
                    activeServer
                }
            every { preferences.getBoolean(appPreferences.offlineMode.backendName, false) } answers
                {
                    offline
                }
            val repository = ReaderRepositoryImpl(context, api, appPreferences)
            test(
                repository,
                file,
                { serverId, userId ->
                    activeServer = serverId
                    activeUser = userId
                },
                {
                    offline = true
                    activeUser = null
                },
            )
        } finally {
            unmockkStatic(EntryPointAccessors::class)
            root.deleteRecursively()
        }
    }

    private fun bookTask(file: File, userId: UUID): BookDownloadTaskDto =
        BookDownloadTaskDto(
            canonicalKey =
                canonicalBookDownloadKey(
                    BookDownloadCredentials(SERVER_ID, userId, "https://test.invalid", "token"),
                    ITEM_ID,
                ),
            itemId = ITEM_ID,
            serverId = SERVER_ID,
            userId = userId.toString(),
            title = "Local book",
            targetPath = file.absolutePath,
            downloadedBytes = file.length(),
            totalBytes = file.length(),
            status = BookDownloadStatus.COMPLETED.name,
            taskGeneration = 1L,
            createdAt = 1L,
            updatedAt = 1L,
        )

    private companion object {
        const val SERVER_ID = "reader-test"
        val FIRST_USER: UUID = UUID.fromString("852b83a1-d9e9-46a0-aeb1-3d0a6427c650")
        val SECOND_USER: UUID = UUID.fromString("7a478134-005e-4c97-a22f-f8ec9b59c7f5")
        val ITEM_ID: UUID = UUID.fromString("ca0437c2-f5b6-4a48-8dc1-4d1449b931e2")
    }
}
