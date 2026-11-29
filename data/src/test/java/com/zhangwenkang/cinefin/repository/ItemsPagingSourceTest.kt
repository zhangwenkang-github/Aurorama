package com.zhangwenkang.cinefin.repository

import androidx.paging.PagingConfig
import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidImages
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import io.mockk.coEvery
import io.mockk.mockk
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class ItemsPagingSourceTest {
    @Test
    fun `refresh loads the viewed page and prepend ends at its first row`() = runBlocking {
        val data =
            List(12) { index ->
                FindroidCollection(
                    id = UUID(0, index.toLong()),
                    name = "item $index",
                    type = CollectionType.Movies,
                    images = FindroidImages(),
                )
            }
        val repository = mockk<JellyfinRepository>()
        coEvery {
            repository.getItems(
                null,
                null,
                true,
                SortBy.DATE_ADDED,
                SortOrder.DESCENDING,
                any(),
                any(),
                null,
                null,
                null,
            )
        } answers { data.drop(arg(5)).take(arg(6)) }
        val source =
            ItemsPagingSource(repository, null, null, true, SortBy.DATE_ADDED, SortOrder.DESCENDING)
        val first =
            source.load(PagingSource.LoadParams.Refresh(null, 6, false))
                as PagingSource.LoadResult.Page
        val second =
            source.load(PagingSource.LoadParams.Append(requireNotNull(first.nextKey), 3, false))
                as PagingSource.LoadResult.Page

        val key =
            source.getRefreshKey(
                PagingState(
                    listOf(first, second),
                    7,
                    PagingConfig(3, enablePlaceholders = false),
                    0,
                )
            )
        val refreshed =
            source.load(PagingSource.LoadParams.Refresh(key, 6, false))
                as PagingSource.LoadResult.Page
        val older =
            source.load(
                PagingSource.LoadParams.Prepend(requireNotNull(refreshed.prevKey), 3, false)
            ) as PagingSource.LoadResult.Page

        assertEquals(data.subList(6, 12), refreshed.data)
        assertEquals(data.subList(3, 6), older.data)
    }
}
