package com.zhangwenkang.cinefin.repository

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import timber.log.Timber

class ItemsPagingSource(
    private val jellyfinRepository: JellyfinRepository,
    private val parentId: UUID?,
    private val includeTypes: List<BaseItemKind>?,
    private val recursive: Boolean,
    private val sortBy: SortBy,
    private val sortOrder: SortOrder,
    private val filters: List<ItemFilter>? = null,
    private val genres: List<String>? = null,
    private val studios: List<String>? = null,
    private val refreshFromServer: Boolean = false,
) : PagingSource<Int, FindroidItem>() {

    companion object {
        /** 库内容页分页页片大小（预取下一页 / 计数门槛共用同一常量）。 */
        const val PAGE_SIZE = 10

        /** 首屏一次取多少条（与 Paging `initialLoadSize` 一致：下一页的 `startIndex` = 30）。 */
        const val INITIAL_LOAD_SIZE = PAGE_SIZE * 3
    }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, FindroidItem> {
        val boundary = params.key ?: 0
        val position =
            if (params is LoadParams.Prepend) (boundary - params.loadSize).coerceAtLeast(0)
            else boundary
        val loadSize = if (params is LoadParams.Prepend) boundary - position else params.loadSize

        Timber.d("Retrieving position: $position")

        return try {
            suspend fun loadItems() =
                jellyfinRepository.getItems(
                    parentId = parentId,
                    includeTypes = includeTypes,
                    recursive = recursive,
                    sortBy = sortBy,
                    sortOrder = sortOrder,
                    startIndex = position,
                    limit = loadSize,
                    filters = filters,
                    genres = genres,
                    studios = studios,
                )
            val items =
                if (refreshFromServer && params is LoadParams.Refresh)
                    refreshBrowsePage { loadItems() }
                else loadItems()
            LoadResult.Page(
                data = items,
                prevKey = position.takeIf { it > 0 },
                nextKey = (position + items.size).takeIf { items.size == loadSize },
            )
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (e: Exception) {
            LoadResult.Error(e)
        }
    }

    override fun getRefreshKey(state: PagingState<Int, FindroidItem>): Int? =
        state.anchorPosition?.let { state.closestPageToPosition(it)?.prevKey }
}
