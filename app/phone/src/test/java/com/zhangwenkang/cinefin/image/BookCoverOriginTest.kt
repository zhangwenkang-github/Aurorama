package com.zhangwenkang.cinefin.image

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MetadataNamespace
import com.zhangwenkang.cinefin.repository.ReaderRepository
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.utils.BookCoverProvider
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import com.zhangwenkang.cinefin.utils.DownloadMediaRecord
import com.zhangwenkang.cinefin.utils.DownloadMediaSidecar
import com.zhangwenkang.cinefin.utils.ImageCacheStore
import com.zhangwenkang.cinefin.utils.requireComplete
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.io.File
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookCoverOriginTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val item = UUID.randomUUID()
    private val owner = UUID.randomUUID()
    private val prefs = AppPreferences(context.getSharedPreferences("cover", Context.MODE_PRIVATE))
    private val api = mockk<JellyfinApi>()
    private val repository = mockk<JellyfinRepository>()
    private val readerRepository = mockk<ReaderRepository>()
    private val sidecar = DownloadMediaSidecar(context)

    private fun provider(server: String, user: UUID): BookCoverProvider {
        prefs.setValue(prefs.currentServer, server)
        every { api.userId } returns user
        every { repository.getBaseUrl() } throws java.io.IOException("fixture offline")
        coEvery { readerRepository.verifiedLocalBook(item, any()) } answers
            {
                val scope = secondArg<MetadataNamespace>()
                val provenance = sidecar.allRecords().requireComplete().singleOrNull()?.provenance()
                if (
                    provenance?.serverId == scope.serverId &&
                        provenance.userId.toString() == scope.userId
                ) {
                    File(context.filesDir, "books/$item.book")
                } else {
                    null
                }
            }
        return BookCoverProvider(
            context,
            repository,
            api,
            ImageCacheStore(context, prefs, api),
            readerRepository,
        )
    }

    private fun download() {
        val file = File(context.filesDir, "books/$item.book")
        file.parentFile!!.mkdirs()
        ZipOutputStream(file.outputStream()).use { out ->
            out.putNextEntry(ZipEntry("001.png"))
            val page = Bitmap.createBitmap(48, 64, Bitmap.Config.ARGB_8888)
            page.eraseColor(android.graphics.Color.BLUE)
            assertTrue(page.compress(Bitmap.CompressFormat.PNG, 100, out))
            page.recycle()
            out.closeEntry()
        }
        assertTrue(
            sidecar.replaceBook(
                DownloadMediaRecord(
                    itemId = item.toString(),
                    kind = DownloadMediaKind.BOOK,
                    serverId = "alpha",
                    userId = owner.toString(),
                )
            )
        )
    }

    @Test
    fun sameBookIdCannotImportAnotherServersFile() = runBlocking {
        download()
        val original = provider("alpha", owner).ensureCover(item)
        assertNotNull(original)
        assertNull(provider("beta", owner).ensureCover(item))
        assertNull(provider("beta", owner).cached(item))
        assertEquals(original, provider("alpha", owner).cached(item))
    }

    @Test
    fun anotherAccountAndAnUnknownOriginFallBackToTheRemoteSource() = runBlocking {
        download()
        val anotherAccount = provider("alpha", UUID.randomUUID())
        assertNull(anotherAccount.ensureCover(item))
        assertNull(anotherAccount.cached(item))

        assertTrue(sidecar.removeBook(item))
        val unknownOrigin = provider("alpha", owner)
        assertNull(unknownOrigin.ensureCover(item))
        assertNull(unknownOrigin.cached(item))
        assertTrue(File(context.filesDir, "books/$item.book").isFile)
        verify(exactly = 2) { repository.getBaseUrl() }
    }

    @Test
    fun unverifiedLocalPdfFallsBackWithoutExtractingOrMarkingFailure() = runBlocking {
        download()
        val other = provider("alpha", UUID.randomUUID())
        assertNull(other.ensureCover(item, bookIsPdf = true))
        assertFalse(other.isMarkedFailed(item))
        assertTrue(sidecar.removeBook(item))
        val unknownOrigin = provider("alpha", owner)
        assertNull(unknownOrigin.ensureCover(item, bookIsPdf = true))
        assertFalse(unknownOrigin.isMarkedFailed(item))
        verify(exactly = 0) { repository.getBaseUrl() }
    }

    @Test
    fun oldCoverAndOldFailureMarkerAreIgnored() {
        val target = provider("beta", owner)
        val oldKey = UUID.nameUUIDFromBytes("book-cover-v2|beta|$owner|$item".toByteArray())
        val oldCover = File(context.filesDir, "book_covers/$oldKey.jpg")
        oldCover.parentFile!!.mkdirs()
        oldCover.writeBytes(byteArrayOf(1))
        File(oldCover.parentFile, "$oldKey.fail").writeBytes(byteArrayOf())
        assertNull(target.cached(item))
        assertFalse(target.isMarkedFailed(item))
    }
}
