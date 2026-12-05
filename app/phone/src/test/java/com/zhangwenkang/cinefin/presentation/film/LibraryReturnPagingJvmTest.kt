package com.zhangwenkang.cinefin.presentation.film

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.unit.dp
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.PagingSource
import androidx.paging.PagingState
import androidx.paging.cachedIn
import androidx.paging.compose.collectAsLazyPagingItems
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.presentation.utils.browseReturnListItems
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(
    sdk = [35],
    application = android.app.Application::class,
    qualifiers = "w440dp-h900dp",
)
class LibraryReturnPagingJvmTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun retainedRowsRenderWhenPagingCollectorHasNoRows() {
        val retained = movie(1, "保留帧")
        compose.setContent {
            val paging = flowOf(PagingData.empty<FindroidItem>()).collectAsLazyPagingItems()
            LazyColumn {
                browseReturnListItems(
                    pagingItems = paging,
                    retainedItems = listOf(retained),
                    showRetainedItems = true,
                ) { item, _, _ ->
                    Text(item.name)
                }
            }
        }

        compose.onNodeWithText("保留帧").assertExists()
    }

    @Test
    fun liveListStillRequestsTheNextPageAtTheLoadedTail() {
        val session = CoroutineScope(Dispatchers.Main + SupervisorJob())
        lateinit var lazyItems: androidx.paging.compose.LazyPagingItems<FindroidItem>
        val pager =
            Pager(
                config =
                    PagingConfig(
                        pageSize = 2,
                        initialLoadSize = 2,
                        prefetchDistance = 1,
                        enablePlaceholders = false,
                    )
            ) {
                TestPagingSource()
            }
        try {
            compose.setContent {
                lazyItems = pager.flow.cachedIn(session).collectAsLazyPagingItems()
                LazyColumn(modifier = Modifier.height(80.dp)) {
                    browseReturnListItems(
                        pagingItems = lazyItems,
                        retainedItems = listOf(movie(99, "旧帧")),
                        showRetainedItems = false,
                    ) { item, _, _ ->
                        Text(item.name)
                    }
                }
            }
            compose.waitUntil(10_000) { compose.runOnIdle { lazyItems.itemCount >= 2 } }
            val loadedBeforeScroll = compose.runOnIdle { lazyItems.itemCount }

            compose.onNode(hasScrollToIndexAction()).performScrollToIndex(loadedBeforeScroll - 1)
            compose.waitUntil(10_000) {
                compose.runOnIdle { lazyItems.itemCount > loadedBeforeScroll }
            }

            assertEquals(true, lazyItems.itemCount > loadedBeforeScroll)
        } finally {
            session.cancel()
        }
    }

    private inner class TestPagingSource : PagingSource<Int, FindroidItem>() {
        override fun getRefreshKey(state: PagingState<Int, FindroidItem>): Int? = null

        override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FindroidItem> {
            val start = params.key ?: 0
            val items =
                (start until (start + params.loadSize).coerceAtMost(20)).map { index ->
                    movie(index + 1, "条目 ${index + 1}")
                }
            return LoadResult.Page(
                data = items,
                prevKey = null,
                nextKey = (start + params.loadSize).takeIf { it < 20 },
            )
        }
    }

    private fun movie(index: Int, name: String): FindroidItem =
        dummyMovie.copy(
            id = UUID(0, index.toLong()),
            name = name,
        )
}
