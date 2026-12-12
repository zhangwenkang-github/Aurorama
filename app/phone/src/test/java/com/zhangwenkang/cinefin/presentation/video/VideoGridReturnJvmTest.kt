package com.zhangwenkang.cinefin.presentation.video

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.presentation.utils.navScrollMemory
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.catalog.*
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
    sdk = [35],
    application = android.app.Application::class,
    qualifiers = "w440dp-h900dp",
)
class VideoGridReturnJvmTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun emptyGridOnlyAppearsAfterTheCatalogSucceeds() {
        val waiting = mutableStateOf(false)
        val failed = mutableStateOf(false)
        val completed = LoadState.NotLoading(endOfPaginationReached = true)
        val completedLoadStates = LoadStates(LoadState.NotLoading(false), completed, completed)
        val emptyPaging = PagingData.empty<FindroidItem>(sourceLoadStates = completedLoadStates)
        val catalogPages = MutableStateFlow(emptyPaging)
        val oldMovie = dummyMovie.copy(name = "旧海报", images = FindroidImages())
        var retained by mutableStateOf(emptyList<FindroidItem>())
        lateinit var emptyTitle: String

        compose.setContent {
            CinefinTheme {
                emptyTitle = LocalContext.current.getString(FilmR.string.video_empty_title)
                AggregatedVideoGrid(
                    pagingItems = catalogPages.collectAsLazyPagingItems(),
                    retainedItems = retained,
                    onRememberVisibleItems = { retained = it },
                    onClearRetainedItems = { retained = emptyList() },
                    onItemClick = {},
                    contentPadding = PaddingValues(16.dp),
                    gridGutter = 16.dp,
                    paddingStart = 16.dp,
                    paddingEnd = 16.dp,
                    isWaitingForCatalog = waiting.value,
                    hasCatalogError = failed.value,
                )
            }
        }

        compose.onNodeWithText(emptyTitle).assertExists()
        compose.runOnIdle { waiting.value = true }
        compose.onNodeWithText(emptyTitle).assertDoesNotExist()
        compose.runOnIdle {
            waiting.value = false
            failed.value = true
        }
        compose.onNodeWithText(emptyTitle).assertDoesNotExist()
        compose.runOnIdle { failed.value = false }
        compose.onNodeWithText(emptyTitle).assertExists()

        compose.runOnIdle {
            catalogPages.value = PagingData.from(listOf(oldMovie), completedLoadStates)
        }
        compose.onNodeWithText(oldMovie.name).assertExists()
        compose.runOnIdle {
            waiting.value = true
            catalogPages.value = PagingData.empty(sourceLoadStates = completedLoadStates)
        }
        compose.onNodeWithText(oldMovie.name).assertExists()
        compose.runOnIdle {
            waiting.value = false
            failed.value = true
        }
        compose.onNodeWithText(oldMovie.name).assertExists()
        compose.runOnIdle { failed.value = false }
        compose.onNodeWithText(oldMovie.name).assertDoesNotExist()
        compose.onNodeWithText(emptyTitle).assertExists()
    }

    @Test fun lastRowSurvivesNavigationAndDelayedAppend() = verifyReturn(DuringAppend.Wait)

    @Test
    fun delayedAppendKeepsTheReturnedViewportOnScreen() = verifyReturn(DuringAppend.StableViewport)

    @Test fun partialLayoutIsNotSavedOnSecondNavigation() = verifyReturn(DuringAppend.NavigateAgain)

    @Test fun draggingWhileAppendIsPendingKeepsTheNewViewport() = verifyReturn(DuringAppend.Drag)

    @Test
    fun permanentlyShorterLibraryKeepsItsReachableEnd() = verifyReturn(DuringAppend.RemoveTail)

    @Test fun previousPageIsPrependedWhenRefreshStartsAtTail() = verifyReturn(DuringAppend.Prepend)

    @Test
    fun outgoingAdaptiveGridKeepsTheViewportBeforeNavigation() =
        verifyReturn(DuringAppend.AdaptiveExit)

    private enum class DuringAppend {
        AdaptiveExit,
        Wait,
        StableViewport,
        NavigateAgain,
        Drag,
        RemoveTail,
        Prepend,
    }

    private fun verifyReturn(action: DuringAppend) {
        val session = CoroutineScope(Dispatchers.Main + SupervisorJob())
        val prepend = action == DuringAppend.Prepend
        val catalog =
            LastPageCatalog(removeTail = action == DuringAppend.RemoveTail, prepend = prepend)
        lateinit var source: VideoAggregatePagingSource
        val pager =
            Pager(PagingConfig(30, enablePlaceholders = false)) {
                    VideoAggregatePagingSource(catalog, catalog.scope, listOf(UUID(0, 1))).also {
                        source = it
                    }
                }
                .flow
                .cachedIn(session)
        lateinit var entryKey: String
        lateinit var paging: LazyPagingItems<FindroidItem>
        val target = "高校舰队"
        fun targetTop() =
            compose
                .onAllNodes(androidx.compose.ui.test.hasText(target))
                .fetchSemanticsNodes()
                .firstOrNull()
                ?.boundsInRoot
                ?.top
        fun position() = compose.runOnIdle { navScrollMemory.lazyPosition(entryKey) }
        fun sample(phase: String): String {
            val visible =
                compose
                    .onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Text))
                    .fetchSemanticsNodes()
                    .map { node ->
                        node.config.getOrNull(SemanticsProperties.Text)?.joinToString() to
                            node.boundsInRoot
                    }
            println("$phase visible=$visible")
            val result =
                "$phase items=${paging.itemCount} anchor=${position()} targetY=${targetTop()}"
            println(result)
            return result
        }

        try {
            compose.setContent {
                CinefinTheme {
                    val nav = rememberNavController()
                    var retained by remember { mutableStateOf(emptyList<FindroidItem>()) }
                    val destination by nav.currentBackStackEntryAsState()
                    val adaptive = action == DuringAppend.AdaptiveExit
                    val width =
                        if (adaptive && destination?.destination?.route == "detail") 660.dp
                        else 440.dp
                    NavHost(
                        nav,
                        startDestination = "library",
                        modifier = Modifier.requiredWidth(width),
                    ) {
                        composable("library") { entry ->
                            entryKey = "entry:${entry.id}"
                            paging = pager.collectAsLazyPagingItems()
                            AggregatedVideoGrid(
                                pagingItems = paging,
                                traceLibraryId =
                                    UUID(0, 1).takeUnless { action == DuringAppend.Wait },
                                retainedItems = retained,
                                onRememberVisibleItems = { retained = it },
                                onItemClick = { nav.navigate("detail") },
                                contentPadding = PaddingValues(16.dp),
                                gridGutter = 16.dp,
                                paddingStart = 16.dp,
                                paddingEnd = 16.dp,
                            )
                        }
                        composable("detail") {
                            Button(onClick = { nav.popBackStack() }) { Text("返回") }
                        }
                    }
                }
            }
            compose.waitUntil(20_000) { compose.runOnIdle { paging.itemCount >= 90 } }
            val grid = compose.onNode(hasScrollToIndexAction())
            grid.performScrollToIndex(89)
            sample("first-scroll")
            compose.waitUntil(20_000) { compose.runOnIdle { paging.itemCount == 93 } }
            grid.performScrollToIndex(92)
            compose.waitForIdle()
            val original = position()!!
            val top = checkNotNull(targetTop())
            val before = sample("departure")
            compose.onNodeWithText(target).performClick()
            compose.waitForIdle()
            if (action == DuringAppend.AdaptiveExit) {
                assertEquals("viewport changed while leaving the library", original, position())
            }
            compose.onNodeWithText("返回").performClick()
            compose.waitUntil(20_000) { targetTop() == top }
            sample("returned-cached")
            // Reproduce the catalog invalidation after playback. The new source reads 0/90
            // and then 90/30, with the final response held until the first batch is laid out.
            catalog.returning = true
            // Anchor the refresh in the first page, matching the observed 0/90 request.
            // Compose may otherwise access the last visible cell last and select page two.
            compose.runOnIdle { paging[if (prepend) 92 else original.index] }
            compose.runOnIdle { source.invalidate() }
            compose.waitUntil(20_000) {
                compose.runOnIdle {
                    paging.itemCount == (if (prepend) 3 else 90) && catalog.pageWaiting.isCompleted
                }
            }
            val partial = sample("returned-first-page")
            if (action == DuringAppend.Wait) {
                assertNull(targetTop())
            } else {
                assertEquals("$before | $partial | queries=${catalog.requests}", top, targetTop())
            }
            if (action == DuringAppend.NavigateAgain) {
                compose.onNodeWithText(target).performClick()
                compose.waitForIdle()
                compose.onNodeWithText("返回").performClick()
                compose.waitForIdle()
            }
            if (action == DuringAppend.Drag) {
                grid.performTouchInput { swipeDown() }
                compose.waitForIdle()
            }
            val userPosition = position()
            catalog.releasePage.complete(Unit)
            compose.waitUntil(20_000) {
                compose.runOnIdle {
                    paging.loadState.prepend.endOfPaginationReached &&
                        paging.loadState.append.endOfPaginationReached
                }
            }
            compose.waitForIdle()
            val after = sample("returned-appended")
            val trace = "$before | $partial | $after | queries=${catalog.requests}"
            val expected =
                listOf("0/90", "90/30") +
                    if (prepend) listOf("90/90", "0/90") else listOf("0/90", "90/30")
            assertEquals(trace, expected, catalog.requests.toList())
            when (action) {
                DuringAppend.AdaptiveExit,
                DuringAppend.Prepend,
                DuringAppend.Wait,
                DuringAppend.StableViewport,
                DuringAppend.NavigateAgain -> {
                    assertEquals(trace, original, position())
                    assertEquals(trace, top, targetTop())
                }
                DuringAppend.Drag -> {
                    assertTrue(trace, userPosition!!.index < original.index)
                    assertEquals(trace, userPosition, position())
                    assertNull(trace, targetTop())
                }
                DuringAppend.RemoveTail -> {
                    assertEquals(90, paging.itemCount)
                    assertTrue(trace, position()!!.index < original.index)
                    assertNull(trace, targetTop())
                }
            }
        } finally {
            catalog.releasePage.complete(Unit)
            session.cancel()
        }
    }

    private class LastPageCatalog(private val removeTail: Boolean, private val prepend: Boolean) :
        CatalogReadPort {
        val scope =
            CatalogScope(
                JellyfinOrigin("fixture", UUID(0, 2)),
                CatalogPrincipalContext.ONLINE_ACCOUNT,
                1,
            )
        @Volatile var returning = false
        val pageWaiting = CompletableDeferred<Unit>()
        val releasePage = CompletableDeferred<Unit>()
        val requests = CopyOnWriteArrayList<String>()
        private val rows =
            List(93) { index ->
                dummyMovie.copy(
                    id = UUID(0, (index + 1).toLong()),
                    name = if (index == 91) "高校舰队" else "节目 ${index + 1}",
                    images = FindroidImages(),
                )
            }

        override suspend fun currentScope() = scope

        override suspend fun search(
            query: CatalogSearchQuery
        ): CatalogReadOutcome<List<FindroidItem>> = error("unexpected search")

        override suspend fun itemsPage(
            query: CatalogItemsPageQuery
        ): CatalogReadOutcome<List<FindroidItem>> {
            requests += "${query.startIndex}/${query.limit}"
            println("page returning=$returning ${requests.last()}")
            if (
                returning &&
                    if (prepend) query.startIndex == 0
                    else query.startIndex == 90 && query.limit == 30
            ) {
                pageWaiting.complete(Unit)
                releasePage.await()
            }
            val page =
                if (returning && removeTail && query.startIndex == 90) emptyList()
                else rows.drop(query.startIndex).take(query.limit)
            return CatalogReadOutcome.Available(
                CatalogSnapshot(scope, if (returning) 2L else 1L, CatalogFreshness.FRESH, 0L, page)
            )
        }
    }
}
