package com.zhangwenkang.cinefin.presentation.film

import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovies
import com.zhangwenkang.cinefin.core.presentation.dummy.dummySeason
import com.zhangwenkang.cinefin.film.presentation.library.LibraryViewModel
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.repository.MediaCatalogAccessMode
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.repository.MetadataPreloader
import com.zhangwenkang.cinefin.utils.BookCoverProvider
import io.mockk.every
import io.mockk.mockk
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class LibraryReturnContentTest {
    @Test
    fun `same media scope keeps rendered library rows`() {
        val scope = scope("server-a", USER_A)
        val session = mockk<MediaCatalogSession>()
        every { session.currentScope() } returns scope
        val viewModel = viewModel(session)

        viewModel.rememberVisibleItems(dummyMovies)

        assertEquals(dummyMovies, viewModel.retainedItems.value)
        assertEquals(dummyMovies, viewModel.retainedItemsForCurrentScope(dummyMovies))
    }

    @Test
    fun `different media scope rejects rendered rows without mutating flow during render`() {
        val session = mockk<MediaCatalogSession>()
        every { session.currentScope() } returns scope("server-a", USER_A)
        val viewModel = viewModel(session)
        viewModel.rememberVisibleItems(dummyMovies)

        every { session.currentScope() } returns scope("server-a", USER_B)

        assertTrue(viewModel.retainedItemsForCurrentScope(dummyMovies).isEmpty())
        assertEquals(dummyMovies, viewModel.retainedItems.value)
    }

    @Test
    fun `changing library identity clears retained rows`() {
        val session = mockk<MediaCatalogSession>()
        every { session.currentScope() } returns scope("server-a", USER_A)
        val viewModel = viewModel(session)
        viewModel.setup(dummySeason.seriesId, CollectionType.TvShows)
        viewModel.rememberVisibleItems(dummyMovies)

        viewModel.setup(UUID.randomUUID(), CollectionType.TvShows)

        assertTrue(viewModel.retainedItems.value.isEmpty())
    }

    private fun viewModel(session: MediaCatalogSession): LibraryViewModel =
        LibraryViewModel(
            jellyfinRepository = mockk(relaxed = true),
            appPreferences = mockk(relaxed = true),
            bookCoverProvider = mockk<BookCoverProvider>(relaxed = true),
            metadataPreloader = mockk<MetadataPreloader>(relaxed = true),
            catalogSession = session,
        )

    private fun scope(serverId: String, userId: UUID): MediaCatalogScope =
        MediaCatalogScope(
            serverId = serverId,
            userId = userId,
            accessMode = MediaCatalogAccessMode.Online,
            revision = 1L,
        )

    private companion object {
        val USER_A: UUID = UUID.fromString("11111111-1111-4111-8111-111111111111")
        val USER_B: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
    }
}
