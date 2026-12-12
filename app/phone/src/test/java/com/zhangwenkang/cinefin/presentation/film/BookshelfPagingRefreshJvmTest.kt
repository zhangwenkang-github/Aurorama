package com.zhangwenkang.cinefin.presentation.film

import android.app.Application
import android.content.Context
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.paging.LoadState
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.film.presentation.library.LibraryViewModel
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidFolder
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusMonitor
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusViewModel
import com.zhangwenkang.cinefin.presentation.selection.MediaBatchViewModel
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.repository.ItemsPagingSource
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogAccessMode
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.repository.UserPolicyAccess
import com.zhangwenkang.cinefin.repository.UserPolicyStore
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = Application::class,
    qualifiers = "w440dp-h900dp",
    shadows = [ShelfHiltViewModelFactoryShadow::class],
)
class BookshelfPagingRefreshJvmTest {
    @get:Rule val compose = createComposeRule()

    private val owner =
        object : ViewModelStoreOwner {
            override val viewModelStore = ViewModelStore()
        }

    @After
    fun clearViewModels() {
        compose.runOnIdle { owner.viewModelStore.clear() }
    }

    @Test
    fun successfulEmptyRefreshReplacesCachedBookEvenWhenCachedCountStillReportsOne() {
        val fixture = openShelf()
        fixture.awaitRefreshStarted()
        compose.onNodeWithText(BOOK_NAME).assertExists()
        compose.onNodeWithText(emptyTitle).assertDoesNotExist()
        compose.onNodeWithText("1-1 / 1").assertExists()
        assertEquals(1, fixture.viewModel.state.value.totalCount)

        fixture.response.complete(Result.success(emptyList()))
        compose.waitUntil(5_000) {
            compose.runOnIdle {
                fixture.paging.loadState.source.refresh is LoadState.NotLoading &&
                    fixture.paging.loadState.source.append.endOfPaginationReached
            }
        }

        compose.onNodeWithText(BOOK_NAME).assertDoesNotExist()
        compose.onNodeWithText(emptyTitle).assertExists()
        compose.onNodeWithText("0 / 1").assertDoesNotExist()
        assertEquals(1, fixture.viewModel.state.value.totalCount)
        assertTrue(fixture.viewModel.retainedItems.value.isEmpty())
    }

    @Test
    fun cachedBookSurvivesANavigationReturnWhileRefreshIsPendingAndWhenRefreshFails() {
        val fixture = openShelf()
        fixture.awaitRefreshStarted()

        compose.onNodeWithText(BOOK_NAME).performClick()
        compose.onNodeWithText(RETURN_LABEL).assertExists().performClick()
        compose.onNodeWithText(BOOK_NAME).assertExists()
        compose.onNodeWithText(emptyTitle).assertDoesNotExist()

        fixture.response.complete(Result.failure(IOException("fixture refresh failed")))
        compose.waitUntil(5_000) {
            compose.runOnIdle { fixture.paging.loadState.source.refresh is LoadState.Error }
        }

        compose.onNodeWithText(BOOK_NAME).assertExists()
        compose.onNodeWithText(emptyTitle).assertDoesNotExist()
    }

    private fun openShelf(): ShelfFixture {
        val fixture = ShelfFixture()
        val downloader = mockk<com.zhangwenkang.cinefin.utils.Downloader>(relaxed = true)
        val reader = mockk<com.zhangwenkang.cinefin.repository.ReaderRepository>(relaxed = true)
        val policy = UserPolicyAccess.unknown(null, null)
        val policyStore =
            mockk<UserPolicyStore> {
                every { access } returns MutableStateFlow(policy)
                every { current() } returns policy
                coEvery { ensureLoaded() } returns policy
            }
        val monitor =
            mockk<DownloadStatusMonitor>(relaxed = true) {
                every { badges } returns MutableStateFlow(emptyMap())
            }
        val viewModels =
            listOf(
                fixture.viewModel,
                ItemWriteViewModel(fixture.repository, policyStore),
                MediaBatchViewModel({ fixture.repository }, downloader, reader),
                DownloadStatusViewModel(monitor),
            )
        val provider =
            ViewModelProvider(
                owner.viewModelStore,
                object : ViewModelProvider.Factory {
                    override fun <T : ViewModel> create(modelClass: Class<T>): T =
                        checkNotNull(
                            modelClass.cast(viewModels.single { modelClass.isInstance(it) })
                        )
                },
            )
        viewModels.forEach { provider[it.javaClass] }

        val detailOpen = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(
                LocalViewModelStoreOwner provides owner,
                LocalOfflineMode provides false,
            ) {
                CinefinTheme {
                    val state by fixture.viewModel.state.collectAsState()
                    fixture.paging = state.items.collectAsLazyPagingItems()
                    if (detailOpen.value) {
                        Button(onClick = { detailOpen.value = false }) { Text(RETURN_LABEL) }
                    } else {
                        LibraryScreen(
                            libraryId = LIBRARY_ID,
                            libraryName = "书库夹具",
                            libraryType = CollectionType.Books,
                            onItemClick = { detailOpen.value = true },
                            navigateBack = {},
                            viewModel = fixture.viewModel,
                            topLevel = true,
                            bookshelfPresentation = true,
                        )
                    }
                }
            }
        }
        return fixture
    }

    private val emptyTitle
        get() = RuntimeEnvironment.getApplication().getString(FilmR.string.library_empty_title)

    private inner class ShelfFixture {
        private val book =
            FindroidFolder(
                id = UUID(0, 2),
                name = BOOK_NAME,
                played = false,
                favorite = false,
                unplayedItemCount = null,
                images = FindroidImages(),
                kind = BaseItemKind.BOOK.name,
            )
        private val reads = AtomicInteger()
        private val refreshStarted = CompletableDeferred<Unit>()
        val response = CompletableDeferred<Result<List<FindroidItem>>>()
        val repository = mockk<JellyfinRepository>(relaxed = true)
        lateinit var paging: LazyPagingItems<FindroidItem>

        val viewModel =
            LibraryViewModel(
                jellyfinRepository = repository,
                appPreferences =
                    AppPreferences(
                        RuntimeEnvironment.getApplication().getSharedPreferences("shelf-paging", 0)
                    ),
                bookCoverProvider = mockk(relaxed = true),
                metadataPreloader = mockk(relaxed = true),
                catalogSession =
                    mockk<MediaCatalogSession> {
                        every { currentScope() } returns
                            MediaCatalogScope(
                                "shelf-test",
                                UUID(0, 3),
                                MediaCatalogAccessMode.Online,
                                1,
                            )
                    },
            )

        init {
            coEvery {
                repository.getItemCount(LIBRARY_ID, BOOK_TYPES, true, null, null, null)
            } returns 1
            coEvery {
                repository.getItems(
                    LIBRARY_ID,
                    BOOK_TYPES,
                    true,
                    any(),
                    any(),
                    0,
                    ItemsPagingSource.INITIAL_LOAD_SIZE,
                    null,
                    null,
                    null,
                )
            } coAnswers
                {
                    if (reads.incrementAndGet() == 1) {
                        listOf(book)
                    } else {
                        refreshStarted.complete(Unit)
                        response.await().getOrThrow()
                    }
                }
            coEvery {
                repository.getItemsPaging(
                    LIBRARY_ID,
                    BOOK_TYPES,
                    true,
                    any(),
                    any(),
                    null,
                    null,
                    null,
                    true,
                )
            } returns
                Pager(
                        PagingConfig(
                            pageSize = ItemsPagingSource.PAGE_SIZE,
                            initialLoadSize = ItemsPagingSource.INITIAL_LOAD_SIZE,
                            enablePlaceholders = false,
                        )
                    ) {
                        ItemsPagingSource(
                            repository,
                            LIBRARY_ID,
                            BOOK_TYPES,
                            true,
                            SortBy.NAME,
                            SortOrder.ASCENDING,
                            refreshFromServer = true,
                        )
                    }
                    .flow
        }

        fun awaitRefreshStarted() {
            compose.waitUntil(5_000) {
                compose.runOnIdle {
                    refreshStarted.isCompleted &&
                        paging.loadState.source.refresh is LoadState.Loading &&
                        viewModel.state.value.totalCount == 1
                }
            }
        }
    }

    private companion object {
        val LIBRARY_ID = UUID(0, 1)
        val BOOK_TYPES = listOf(BaseItemKind.BOOK)
        const val BOOK_NAME = "缓存里的最后一本书"
        const val RETURN_LABEL = "返回书架"
    }
}

// The Compose test activity uses the fixture's ViewModelStore instead of a Hilt component.
@Implements(className = "androidx.hilt.lifecycle.viewmodel.HiltViewModelFactory")
class ShelfHiltViewModelFactoryShadow {
    companion object {
        @Implementation
        @JvmStatic
        @Suppress("UNUSED_PARAMETER")
        fun create(
            context: Context,
            delegateFactory: ViewModelProvider.Factory,
        ): ViewModelProvider.Factory = delegateFactory
    }
}
