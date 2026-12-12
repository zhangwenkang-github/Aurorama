package com.zhangwenkang.cinefin.presentation.video

import android.content.SharedPreferences
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.paging.LoadState
import androidx.paging.PagingDataEvent
import androidx.paging.PagingDataPresenter
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.film.presentation.library.FamilyVideoPage
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.player.local.domain.SleepTimerController
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.catalog.CatalogFreshness
import com.zhangwenkang.cinefin.repository.catalog.CatalogHomeData
import com.zhangwenkang.cinefin.repository.catalog.CatalogHomeQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemCountQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogItemsPageQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogLibrariesQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogMovieQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogPrincipalContext
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadOutcome
import com.zhangwenkang.cinefin.repository.catalog.CatalogReadPort
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import com.zhangwenkang.cinefin.repository.catalog.CatalogSearchQuery
import com.zhangwenkang.cinefin.repository.catalog.CatalogSnapshot
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.settings.domain.models.VideoDisplayMode
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArraySet
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class VideoViewModelTest {
    private lateinit var mainDispatcher: TestDispatcher
    private var viewModelStore: ViewModelStore? = null
    private var fakePreferences: FakeSharedPreferences? = null

    @Before
    fun setUp() {
        mainDispatcher = StandardTestDispatcher()
        Dispatchers.setMain(mainDispatcher)
    }

    @After
    fun tearDown() {
        try {
            viewModelStore?.clear()
            mainDispatcher.scheduler.runCurrent()
            assertEquals(0, fakePreferences?.listenerCount)
        } finally {
            Dispatchers.resetMain()
        }
    }

    @Test
    fun coldEntryShowsCachedLibrariesBeforeDelayedRefreshAndKeepsThemOnFailure() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.cached = availableLibraries(SCOPE, listOf(library("cached")))
            val gate = CompletableDeferred<Unit>()
            catalog.libraryResult = {
                gate.await()
                throw java.io.IOException("offline")
            }
            val vm = installViewModel(newViewModel(catalog))
            vm.load()
            runCurrent()
            assertEquals(listOf("cached"), vm.state.value.libraries.map { it.name })
            assertFalse(vm.state.value.isLoading)
            gate.complete(Unit)
            advanceUntilIdle()
            assertEquals(listOf("cached"), vm.state.value.libraries.map { it.name })
            assertNull(vm.state.value.error)
            catalog.libraryResult = { availableLibraries(SCOPE, emptyList()) }
            vm.refresh()
            advanceUntilIdle()
            assertTrue(vm.state.value.libraries.isEmpty())
        }

    @Test
    fun recoveredDirectoryReplacesCachedPostersForTheSameLibrary() =
        assertDirectoryRecovery(hasCachedPosters = true)

    @Test
    fun recoveredDirectoryLoadsMissingPostersForTheSameLibrary() =
        assertDirectoryRecovery(hasCachedPosters = false)

    private fun assertDirectoryRecovery(hasCachedPosters: Boolean) =
        runTest(mainDispatcher.scheduler) {
            val mediaLibrary = library("A")
            val libraryResult = availableLibraries(SCOPE, listOf(mediaLibrary))
            val firstRefresh = CompletableDeferred<Unit>()
            val oldPoster = dummyMovie.copy(name = "Cached title")
            val freshPoster = dummyMovie.copy(name = "Fresh title")
            val freshPosterRequests = mutableListOf<CatalogItemsPageQuery>()
            val catalog =
                FakeVideoCatalog(SCOPE).apply {
                    cached = libraryResult
                    this.libraryResult = {
                        firstRefresh.await()
                        throw IOException("HTTP 503")
                    }
                    pageResult = {
                        if (!hasCachedPosters) throw IOException("No cached poster page")
                        availablePage(listOf(oldPoster))
                    }
                }
            val preferences = appPreferences()
            preferences.setValue(preferences.uiVideoDisplayMode, VideoDisplayMode.Aggregated.value)
            val viewModel =
                installViewModel(
                    VideoViewModel(
                        catalog,
                        preferences,
                        MutableStateFlow(SleepTimerController.State()),
                    )
                )
            val presenter = pagingPresenter()
            backgroundScope.launch {
                viewModel.state
                    .map { it.aggregateItems }
                    .distinctUntilChanged()
                    .collectLatest { pages -> pages.collectLatest(presenter::collectFrom) }
            }

            viewModel.load()
            runCurrent()
            val expectedBefore = if (hasCachedPosters) listOf(oldPoster) else emptyList()
            assertEquals(expectedBefore, presenter.snapshot().items)
            assertEquals(hasCachedPosters, viewModel.state.value.loaded)
            if (!hasCachedPosters) {
                assertTrue(viewModel.state.value.isLoading)
                viewModel.load()
                runCurrent()
                assertTrue(viewModel.state.value.isLoading)
            }

            firstRefresh.complete(Unit)
            runCurrent()
            assertFalse(viewModel.state.value.isLoading)
            if (hasCachedPosters) assertNull(viewModel.state.value.error)
            else assertTrue(viewModel.state.value.error is IOException)
            assertEquals(expectedBefore, presenter.snapshot().items)

            val finishRetry = CompletableDeferred<Unit>()
            catalog.libraryResult = {
                finishRetry.await()
                libraryResult
            }
            catalog.pageResult = {
                freshPosterRequests += it
                availablePage(listOf(freshPoster))
            }
            viewModel.refresh()
            runCurrent()
            assertEquals(!hasCachedPosters, viewModel.state.value.isLoading)
            assertEquals(expectedBefore, presenter.snapshot().items)

            finishRetry.complete(Unit)
            runCurrent()
            assertEquals(listOf(mediaLibrary.id), freshPosterRequests.map { it.parentId })
            assertEquals(listOf(freshPoster), presenter.snapshot().items)
        }

    @Test
    fun `video libraries and aggregation use the canonical scope`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { query ->
                assertEquals(SCOPE, query.frozenScope)
                availableLibraries(SCOPE, listOf(library("A")))
            }
            val viewModel = installViewModel(newViewModel(catalog))

            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf("A"), viewModel.state.value.allLibraries.map { it.name })
            assertEquals(true, viewModel.state.value.loaded)
            assertNull(viewModel.state.value.error)
            assertEquals(SCOPE, catalog.lastLibraryQuery?.frozenScope)
        }

    @Test
    fun `fresh same generation read reuses existing libraries and flow`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(library("A"))) }
            val viewModel = installViewModel(newViewModel(catalog))

            viewModel.load()
            advanceUntilIdle()
            val flow = viewModel.state.value.aggregateItems
            viewModel.load()
            advanceUntilIdle()

            assertEquals(2, catalog.libraryCalls)
            assertEquals(listOf("A"), viewModel.state.value.allLibraries.map { it.name })
            assertSame(flow, viewModel.state.value.aggregateItems)
        }

    @Test
    fun `playback invalidation keeps the flow for the same video libraries`() =
        runTest(mainDispatcher.scheduler) {
            var generation = 3L
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = {
                availableLibraries(SCOPE, listOf(library("A")), generation = generation)
            }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()
            val flow = viewModel.state.value.aggregateItems

            generation = 4L
            viewModel.load()
            advanceUntilIdle()

            assertSame(flow, viewModel.state.value.aggregateItems)
            assertEquals(4L, viewModel.loadedCatalogMarker?.contentGeneration)
        }

    @Test
    fun `content generation advance invalidates libraries flow and loaded marker`() =
        runTest(mainDispatcher.scheduler) {
            var generation = 3L
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = {
                availableLibraries(
                    scope = SCOPE,
                    libraries = listOf(library("generation-$generation")),
                    generation = generation,
                )
            }
            val viewModel = installViewModel(newViewModel(catalog))

            viewModel.load()
            advanceUntilIdle()
            val oldFlow = viewModel.state.value.aggregateItems
            assertEquals(listOf("generation-3"), viewModel.state.value.allLibraries.map { it.name })
            assertEquals(
                VideoLoadedMarker(SCOPE, contentGeneration = 3L),
                viewModel.loadedCatalogMarker,
            )

            generation = 4L
            viewModel.load()
            advanceUntilIdle()

            assertEquals(2, catalog.libraryCalls)
            assertEquals(listOf("generation-4"), viewModel.state.value.allLibraries.map { it.name })
            assertEquals(
                VideoLoadedMarker(SCOPE, contentGeneration = 4L),
                viewModel.loadedCatalogMarker,
            )
            assertNotSame(oldFlow, viewModel.state.value.aggregateItems)
        }

    @Test
    fun `scope changes while loading so the old result cannot overwrite new libraries`() =
        runTest(mainDispatcher.scheduler) {
            val oldGate = CompletableDeferred<Unit>()
            val nextScope =
                SCOPE.copy(
                    origin =
                        JellyfinOrigin(
                            serverId = "server-b",
                            userId = UUID.fromString("33333333-3333-4333-8333-333333333333"),
                        ),
                    principalContext = CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT,
                    identityGeneration = 2L,
                )
            val catalog =
                FakeVideoCatalog(SCOPE).apply {
                    libraryResult = { query ->
                        if (query.frozenScope == SCOPE) {
                            oldGate.await()
                            availableLibraries(SCOPE, listOf(library("old")))
                        } else {
                            availableLibraries(nextScope, listOf(library("new")))
                        }
                    }
                }
            val appPreferences = appPreferences()
            val viewModel =
                installViewModel(
                    VideoViewModel(
                        catalogReadPort = catalog,
                        appPreferences = appPreferences,
                        sleepTimerState = MutableStateFlow(SleepTimerController.State()),
                    )
                )

            viewModel.load()
            runCurrent()
            catalog.scope = nextScope
            appPreferences.setValue(appPreferences.mediaCatalogScopeRevision, 1L)
            advanceUntilIdle()
            oldGate.complete(Unit)
            advanceUntilIdle()

            assertEquals(listOf("new"), viewModel.state.value.allLibraries.map { it.name })
            assertEquals(VideoLibrarySource.Offline, viewModel.state.value.source)
        }

    @Test
    fun `temporary scope absence keeps old libraries and loaded marker`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(library("A"))) }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()
            assertEquals(true, viewModel.state.value.loaded)

            catalog.scope = null
            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf("A"), viewModel.state.value.libraries.map { it.name })
            assertEquals(listOf("A"), viewModel.state.value.allLibraries.map { it.name })
            assertEquals(true, viewModel.state.value.loaded)
            assertEquals(false, viewModel.state.value.isLoading)
        }

    @Test
    fun `identity unavailable in the same scope keeps loaded libraries`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(library("A"))) }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()

            catalog.libraryResult = { CatalogReadOutcome.IdentityUnavailable }
            viewModel.load()
            advanceUntilIdle()

            assertEquals(listOf("A"), viewModel.state.value.libraries.map { it.name })
            assertEquals(true, viewModel.state.value.loaded)
            assertEquals(false, viewModel.state.value.isLoading)
            assertTrue(viewModel.state.value.error != null)
        }

    @Test
    fun `rendered rows are retained until the route or scope changes`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(library("A"))) }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()
            viewModel.rememberVisibleItems(listOf(dummyMovie))

            viewModel.load()
            advanceUntilIdle()
            assertEquals(listOf(dummyMovie), viewModel.retainedItems.value)

            val nextScope = SCOPE.copy(identityGeneration = 2L)
            catalog.scope = nextScope
            catalog.libraryResult = { availableLibraries(nextScope, listOf(library("B"))) }
            viewModel.load()
            advanceUntilIdle()

            assertTrue(viewModel.retainedItems.value.isEmpty())
        }

    @Test
    fun `force refresh ignores the removed overview library preference`() =
        runTest(mainDispatcher.scheduler) {
            val selected = library("B")
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(library("A"), selected)) }
            val appPreferences = appPreferences()
            appPreferences.setValue(
                appPreferences.uiVideoDisplayMode,
                VideoDisplayMode.Aggregated.value,
            )
            appPreferences.setValue(appPreferences.uiVideoLibraryId, selected.id.toString())
            val viewModel =
                installViewModel(
                    VideoViewModel(
                        catalogReadPort = catalog,
                        appPreferences = appPreferences,
                        sleepTimerState = MutableStateFlow(SleepTimerController.State()),
                    )
                )

            viewModel.load(force = true)
            advanceUntilIdle()

            assertEquals(true, catalog.lastLibraryQuery?.forceRefresh)
            assertEquals(listOf(library("A"), selected), viewModel.state.value.libraries)
        }

    @Test
    fun `family page changes request only that library window and resume keeps the page`() =
        runTest(mainDispatcher.scheduler) {
            val family = library("Family").copy(type = CollectionType.HomeVideos)
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { availableLibraries(SCOPE, listOf(family)) }
            val countRequests = mutableListOf<CatalogItemCountQuery>()
            val pageRequests = mutableListOf<CatalogItemsPageQuery>()
            catalog.countResult = {
                countRequests += it
                CatalogReadOutcome.Available(
                    CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, 26)
                )
            }
            catalog.pageResult = {
                pageRequests += it
                CatalogReadOutcome.Available(
                    CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, emptyList())
                )
            }
            val viewModel =
                installViewModel(
                    VideoViewModel(
                        catalog,
                        appPreferences(),
                        MutableStateFlow(SleepTimerController.State()),
                    )
                )
            viewModel.load(family.id.toString())
            advanceUntilIdle()
            assertEquals(FamilyVideoPage(1, 3), viewModel.state.value.familyPage)
            viewModel.openFamilyPage(3)
            advanceUntilIdle()
            assertEquals(FamilyVideoPage(3, 3), viewModel.state.value.familyPage)
            viewModel.openFamilyPage(4)
            advanceUntilIdle()
            viewModel.load(family.id.toString(), force = true)
            advanceUntilIdle()
            assertEquals(FamilyVideoPage(3, 3), viewModel.state.value.familyPage)
            assertEquals(listOf(0, 24, 24), pageRequests.map { it.startIndex })
            assertTrue(
                pageRequests.all { it.parentId == family.id && it.limit == 12 && it.recursive }
            )
            assertTrue(
                countRequests.all {
                    it.parentId == family.id &&
                        it.includeTypes == listOf(org.jellyfin.sdk.model.api.BaseItemKind.VIDEO)
                }
            )
        }

    @Test
    fun resumingTheFamilyLibraryKeepsAUserPageRequestInFlight() =
        runTest(mainDispatcher.scheduler) {
            val family = library("Family").copy(type = CollectionType.HomeVideos)
            val targetPage = CompletableDeferred<Unit>()
            val pageRequests = mutableListOf<Int>()
            val catalog =
                FakeVideoCatalog(SCOPE).apply {
                    libraryResult = { availableLibraries(SCOPE, listOf(family)) }
                    countResult = {
                        CatalogReadOutcome.Available(
                            CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, 24)
                        )
                    }
                    pageResult = {
                        pageRequests += it.startIndex
                        if (it.startIndex == 12) targetPage.await()
                        availablePage(listOf(dummyMovie))
                    }
                }
            val viewModel = installViewModel(newViewModel(catalog))
            val libraryId = family.id.toString()
            viewModel.load(libraryId)
            runCurrent()

            viewModel.openFamilyPage(2)
            runCurrent()
            assertEquals(listOf(0, 12), pageRequests)
            assertEquals(FamilyVideoPage(1, 2), viewModel.state.value.familyPage)

            viewModel.load(libraryId)
            runCurrent()
            targetPage.complete(Unit)
            runCurrent()

            assertEquals(FamilyVideoPage(2, 2), viewModel.state.value.familyPage)
            assertEquals(listOf(0, 12), pageRequests)
            assertFalse(viewModel.state.value.isRefreshing)
        }

    @Test
    fun resumingTheFamilyLibraryKeepsAPullRefreshInFlight() =
        runTest(mainDispatcher.scheduler) {
            val family = library("Family").copy(type = CollectionType.HomeVideos)
            val finishRefresh = CompletableDeferred<Unit>()
            val pageRequests = mutableListOf<Int>()
            val oldItem = dummyMovie.copy(name = "Before refresh")
            val freshItem = dummyMovie.copy(name = "After refresh")
            val catalog =
                FakeVideoCatalog(SCOPE).apply {
                    libraryResult = { availableLibraries(SCOPE, listOf(family)) }
                    countResult = {
                        CatalogReadOutcome.Available(
                            CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, 24)
                        )
                    }
                    pageResult = {
                        pageRequests += it.startIndex
                        availablePage(listOf(oldItem))
                    }
                }
            val viewModel = installViewModel(newViewModel(catalog))
            val libraryId = family.id.toString()
            viewModel.load(libraryId)
            runCurrent()
            viewModel.openFamilyPage(2)
            runCurrent()
            catalog.pageResult = {
                pageRequests += it.startIndex
                finishRefresh.await()
                availablePage(listOf(freshItem))
            }

            viewModel.refresh()
            runCurrent()
            viewModel.load(libraryId)
            runCurrent()
            assertTrue(viewModel.state.value.isRefreshing)
            assertEquals(FamilyVideoPage(2, 2), viewModel.state.value.familyPage)
            assertEquals(listOf(oldItem), viewModel.retainedItems.value)

            finishRefresh.complete(Unit)
            runCurrent()
            assertEquals(listOf(0, 12, 12), pageRequests)
            assertEquals(FamilyVideoPage(2, 2), viewModel.state.value.familyPage)
            assertEquals(listOf(freshItem), viewModel.retainedItems.value)
            assertFalse(viewModel.state.value.isRefreshing)
        }

    @Test
    fun familyRefreshRetainsRowsOnFailureAndClearsThemOnServerEmpty() =
        runTest(mainDispatcher.scheduler) {
            val family = library("Family").copy(type = CollectionType.HomeVideos)
            val catalog =
                FakeVideoCatalog(SCOPE).apply {
                    libraryResult = { availableLibraries(SCOPE, listOf(family)) }
                    countResult = {
                        CatalogReadOutcome.Available(
                            CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, 24)
                        )
                    }
                    pageResult = { availablePage(listOf(dummyMovie)) }
                }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load(family.id.toString())
            runCurrent()
            viewModel.openFamilyPage(2)
            runCurrent()

            catalog.pageResult = { throw IOException("HTTP 503") }
            viewModel.refresh()
            runCurrent()
            assertEquals(FamilyVideoPage(2, 2), viewModel.state.value.familyPage)
            assertEquals(listOf(dummyMovie), viewModel.retainedItems.value)
            assertTrue(viewModel.state.value.error is IOException)

            catalog.countResult = {
                CatalogReadOutcome.Available(
                    CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, 0)
                )
            }
            catalog.pageResult = { availablePage(emptyList()) }
            viewModel.refresh()
            runCurrent()

            assertEquals(FamilyVideoPage(1, 1), viewModel.state.value.familyPage)
            assertNull(viewModel.state.value.error)
            assertTrue(viewModel.retainedItems.value.isEmpty())
            val presenter = pagingPresenter()
            presenter.collectFrom(viewModel.state.value.aggregateItems.first())
            assertTrue(presenter.snapshot().items.isEmpty())
            assertTrue(presenter.loadStateFlow.value?.refresh is LoadState.NotLoading)
        }

    @Test
    fun `pull refresh keeps content visible and coalesces duplicate requests`() =
        runTest(mainDispatcher.scheduler) {
            val releaseRefresh = CompletableDeferred<Unit>()
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { query ->
                if (query.forceRefresh) {
                    releaseRefresh.await()
                    availableLibraries(
                        SCOPE,
                        listOf(library("A").copy(name = "A refreshed")),
                    )
                } else {
                    availableLibraries(SCOPE, listOf(library("A")))
                }
            }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()
            val aggregateItems = viewModel.state.value.aggregateItems

            viewModel.refresh()
            runCurrent()
            assertTrue(viewModel.state.value.isRefreshing)
            assertFalse(viewModel.state.value.isLoading)
            assertEquals(listOf("A"), viewModel.state.value.libraries.map { it.name })

            viewModel.refresh()
            runCurrent()
            assertEquals(2, catalog.libraryCalls)

            releaseRefresh.complete(Unit)
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isRefreshing)
            assertEquals(listOf("A refreshed"), viewModel.state.value.libraries.map { it.name })
            assertEquals(true, catalog.lastLibraryQuery?.forceRefresh)
            assertSame(aggregateItems, viewModel.state.value.aggregateItems)
        }

    @Test
    fun `failed pull refresh keeps content and clears indicator`() =
        runTest(mainDispatcher.scheduler) {
            val catalog = FakeVideoCatalog(SCOPE)
            catalog.libraryResult = { query ->
                if (query.forceRefresh) {
                    error("server unavailable")
                } else {
                    availableLibraries(SCOPE, listOf(library("A")))
                }
            }
            val viewModel = installViewModel(newViewModel(catalog))
            viewModel.load()
            advanceUntilIdle()

            viewModel.refresh()
            advanceUntilIdle()

            assertFalse(viewModel.state.value.isRefreshing)
            assertEquals(listOf("A"), viewModel.state.value.libraries.map { it.name })
            assertTrue(viewModel.state.value.error != null)
        }

    private fun appPreferences(): AppPreferences {
        val fake = FakeSharedPreferences()
        fakePreferences = fake
        return AppPreferences(fake)
    }

    private fun newViewModel(catalog: FakeVideoCatalog): VideoViewModel =
        VideoViewModel(
            catalogReadPort = catalog,
            appPreferences = appPreferences(),
            sleepTimerState = MutableStateFlow(SleepTimerController.State()),
        )

    private fun installViewModel(viewModel: VideoViewModel): VideoViewModel {
        val store = ViewModelStore()
        viewModelStore = store
        val provider =
            ViewModelProvider(
                store,
                object : ViewModelProvider.Factory {
                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                        @Suppress("UNCHECKED_CAST")
                        return viewModel as T
                    }
                },
            )
        return provider[VideoViewModel::class.java]
    }

    private fun pagingPresenter(): PagingDataPresenter<FindroidItem> =
        object : PagingDataPresenter<FindroidItem>(Dispatchers.Main) {
            override suspend fun presentPagingDataEvent(event: PagingDataEvent<FindroidItem>) = Unit
        }

    private fun availablePage(items: List<FindroidItem>): CatalogReadOutcome<List<FindroidItem>> =
        CatalogReadOutcome.Available(CatalogSnapshot(SCOPE, 3L, CatalogFreshness.FRESH, 1L, items))

    private fun availableLibraries(
        scope: CatalogScope,
        libraries: List<FindroidCollection>,
        generation: Long = 3L,
    ): CatalogReadOutcome<List<FindroidCollection>> =
        CatalogReadOutcome.Available(
            CatalogSnapshot(
                scope = scope,
                contentGeneration = generation,
                freshness = CatalogFreshness.FRESH,
                observedAtEpochMs = 1L,
                value = libraries,
            )
        )

    private fun library(name: String): FindroidCollection =
        FindroidCollection(
            id = UUID.nameUUIDFromBytes(name.toByteArray()),
            name = name,
            type = CollectionType.Movies,
            images = FindroidImages(),
        )

    private class FakeVideoCatalog(var scope: CatalogScope?) : CatalogReadPort {
        var cached: CatalogReadOutcome<List<FindroidCollection>>? = null

        override suspend fun cachedLibraries(query: CatalogLibrariesQuery) = cached

        var libraryCalls = 0
        var lastLibraryQuery: CatalogLibrariesQuery? = null
        var libraryResult:
            suspend (CatalogLibrariesQuery) -> CatalogReadOutcome<List<FindroidCollection>> =
            {
                CatalogReadOutcome.IdentityUnavailable
            }

        override suspend fun currentScope(): CatalogScope? = scope

        override suspend fun search(
            query: CatalogSearchQuery
        ): CatalogReadOutcome<List<FindroidItem>> = error("search must not run")

        override suspend fun home(query: CatalogHomeQuery): CatalogReadOutcome<CatalogHomeData> =
            error("home must not run")

        override suspend fun libraries(
            query: CatalogLibrariesQuery
        ): CatalogReadOutcome<List<FindroidCollection>> {
            libraryCalls += 1
            lastLibraryQuery = query
            return libraryResult(query)
        }

        var countResult: (CatalogItemCountQuery) -> CatalogReadOutcome<Int> = {
            error("item count must not run")
        }
        var pageResult: suspend (CatalogItemsPageQuery) -> CatalogReadOutcome<List<FindroidItem>> =
            {
                error("items must not run")
            }

        override suspend fun itemCount(query: CatalogItemCountQuery) = countResult(query)

        override suspend fun itemsPage(query: CatalogItemsPageQuery) = pageResult(query)

        override suspend fun movie(query: CatalogMovieQuery): CatalogReadOutcome<FindroidMovie> =
            error("movie must not run")
    }

    private class FakeSharedPreferences : SharedPreferences {
        private val values = mutableMapOf<String, Any?>()
        private val listeners =
            CopyOnWriteArraySet<SharedPreferences.OnSharedPreferenceChangeListener>()

        val listenerCount: Int
            get() = listeners.size

        override fun getAll(): MutableMap<String, *> = values.toMutableMap()

        override fun getString(key: String, defValue: String?): String? =
            values[key] as String? ?: defValue

        override fun getStringSet(
            key: String,
            defValues: MutableSet<String>?,
        ): MutableSet<String>? =
            @Suppress("UNCHECKED_CAST") (values[key] as? Set<String>)?.toMutableSet() ?: defValues

        override fun getInt(key: String, defValue: Int): Int = values[key] as? Int ?: defValue

        override fun getLong(key: String, defValue: Long): Long = values[key] as? Long ?: defValue

        override fun getFloat(key: String, defValue: Float): Float =
            values[key] as? Float ?: defValue

        override fun getBoolean(key: String, defValue: Boolean): Boolean =
            values[key] as? Boolean ?: defValue

        override fun contains(key: String): Boolean = values.containsKey(key)

        override fun edit(): SharedPreferences.Editor = Editor()

        override fun registerOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners += listener
        }

        override fun unregisterOnSharedPreferenceChangeListener(
            listener: SharedPreferences.OnSharedPreferenceChangeListener?
        ) {
            if (listener != null) listeners -= listener
        }

        private inner class Editor : SharedPreferences.Editor {
            private val updates = mutableMapOf<String, Any?>()
            private val removals = mutableSetOf<String>()
            private var clearRequested = false

            override fun putString(key: String, value: String?): SharedPreferences.Editor = apply {
                if (value == null) removals += key else updates[key] = value
            }

            override fun putStringSet(
                key: String,
                values: MutableSet<String>?,
            ): SharedPreferences.Editor = apply {
                if (values == null) removals += key else updates[key] = values.toSet()
            }

            override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply {
                updates[key] = value
            }

            override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply {
                updates[key] = value
            }

            override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply {
                updates[key] = value
            }

            override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply {
                updates[key] = value
            }

            override fun remove(key: String): SharedPreferences.Editor = apply { removals += key }

            override fun clear(): SharedPreferences.Editor = apply { clearRequested = true }

            override fun commit(): Boolean {
                applyChanges()
                return true
            }

            override fun apply() {
                applyChanges()
            }

            private fun applyChanges() {
                val changed = mutableSetOf<String>()
                if (clearRequested) {
                    changed += values.keys
                    values.clear()
                }
                removals.forEach { key ->
                    if (values.remove(key) != null || key in changed) changed += key
                }
                updates.forEach { (key, value) ->
                    if (values[key] != value) changed += key
                    values[key] = value
                }
                changed.forEach { key ->
                    listeners.forEach {
                        it.onSharedPreferenceChanged(this@FakeSharedPreferences, key)
                    }
                }
            }
        }
    }

    private companion object {
        const val SERVER_ID = "server-a"
        val USER_ID: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val SCOPE =
            CatalogScope(
                origin = JellyfinOrigin(SERVER_ID, USER_ID),
                principalContext = CatalogPrincipalContext.ONLINE_ACCOUNT,
                identityGeneration = 1L,
            )
    }
}
