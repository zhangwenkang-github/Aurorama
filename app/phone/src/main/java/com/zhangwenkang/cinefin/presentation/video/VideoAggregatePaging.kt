package com.zhangwenkang.cinefin.presentation.video

import androidx.paging.PagingSource
import androidx.paging.PagingState
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.repository.catalog.*
import com.zhangwenkang.cinefin.repository.refreshBrowsePage
import java.util.UUID
import kotlinx.coroutines.CancellationException
import org.jellyfin.sdk.model.api.BaseItemKind

/** 视频模式页的库门控（W53；W73 #16 扩到全部「视频类」库）。 */
internal fun pickVideoLibraries(libraries: List<FindroidCollection>): List<FindroidCollection> =
    libraries.filter {
        it.type == CollectionType.Movies ||
            it.type == CollectionType.TvShows ||
            it.type == CollectionType.HomeVideos ||
            it.type == CollectionType.Mixed
    }

/** 聚合列表的条目类型：电影 + 剧集 + 家庭视频（`Video`）。 */
internal val VIDEO_AGGREGATE_TYPES: List<BaseItemKind> =
    listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.VIDEO)

/**
 * 聚合列表游标：[libraryIndex] = 当前库在视频库列表里的下标，[startIndex] = 该库内的偏移。 [contentGeneration] binds every page
 * in one aggregate traversal to one catalog fence.
 */
internal data class VideoAggregateCursor(
    val libraryIndex: Int,
    val startIndex: Int,
    val contentGeneration: Long? = null,
    val loadedCount: Int = 0,
    val previousPage: VideoAggregateCursor? = null,
)

internal fun advanceVideoAggregateCursor(
    cursor: VideoAggregateCursor,
    fetched: Int,
    requested: Int,
): VideoAggregateCursor =
    if (fetched < requested) {
        cursor.copy(libraryIndex = cursor.libraryIndex + 1, startIndex = 0)
    } else {
        cursor.copy(startIndex = cursor.startIndex + fetched)
    }

internal fun isVideoAggregateFinished(cursor: VideoAggregateCursor, libraryCount: Int): Boolean =
    cursor.libraryIndex >= libraryCount

internal class CatalogIdentityChangedException : IllegalStateException("catalog scope changed")

internal class ContentGenerationChangedException :
    IllegalStateException("catalog content generation changed")

/**
 * 按库顺序拼接每个视频库的「电影 + 剧集 + 家庭视频」。
 *
 * 同一 [load] 与后续 append 都绑定同一冻结 scope 和 content generation；任何漂移都返回
 * [PagingSource.LoadResult.Error]，绝不把两代页面拼接上屏。
 */
internal class VideoAggregatePagingSource(
    private val catalogReadPort: CatalogReadPort,
    private val frozenScope: CatalogScope,
    private val libraryIds: List<UUID>,
    private val refreshFromServer: Boolean = false,
) : PagingSource<VideoAggregateCursor, FindroidItem>() {

    // 混合库或重叠库可能返回同一条目。每个分页实例只发布一个位置，重试或 prepend 仍可重读该位置。
    private val positionsById = mutableMapOf<UUID, Int>()

    override suspend fun load(
        params: LoadParams<VideoAggregateCursor>
    ): LoadResult<VideoAggregateCursor, FindroidItem> =
        if (refreshFromServer && params is LoadParams.Refresh)
            refreshBrowsePage { loadPage(params) }
        else loadPage(params)

    private suspend fun loadPage(
        params: LoadParams<VideoAggregateCursor>
    ): LoadResult<VideoAggregateCursor, FindroidItem> {
        val key = params.key
        val prependEnd = key.takeIf { params is LoadParams.Prepend }
        // A prepend retraces the previous page boundary, including any library crossed in that
        // page.
        val start =
            if (prependEnd != null) {
                requireNotNull(prependEnd.previousPage)
                    .copy(contentGeneration = prependEnd.contentGeneration)
            } else {
                key ?: VideoAggregateCursor(libraryIndex = 0, startIndex = 0)
            }
        val loadSize = prependEnd?.let { it.loadedCount - start.loadedCount } ?: params.loadSize
        var cursor = start
        val items = mutableListOf<FindroidItem>()
        try {
            while (items.size < loadSize && !isVideoAggregateFinished(cursor, libraryIds.size)) {
                if (catalogReadPort.currentScope() != frozenScope) {
                    throw CatalogIdentityChangedException()
                }
                val limit = loadSize - items.size
                val outcome =
                    catalogReadPort.itemsPage(
                        CatalogItemsPageQuery(
                            frozenScope = frozenScope,
                            parentId = libraryIds[cursor.libraryIndex],
                            includeTypes = VIDEO_AGGREGATE_TYPES,
                            recursive = true,
                            sortBy = SortBy.DATE_ADDED,
                            sortOrder = SortOrder.DESCENDING,
                            startIndex = cursor.startIndex,
                            limit = limit,
                            filters = null,
                            genres = null,
                            studios = null,
                        )
                    )
                if (catalogReadPort.currentScope() != frozenScope) {
                    throw CatalogIdentityChangedException()
                }
                val snapshot =
                    when (outcome) {
                        CatalogReadOutcome.IdentityUnavailable ->
                            throw CatalogIdentityChangedException()
                        is CatalogReadOutcome.Available -> outcome.snapshot
                    }
                if (snapshot.scope != frozenScope) {
                    throw CatalogIdentityChangedException()
                }
                val establishedGeneration = cursor.contentGeneration
                if (
                    establishedGeneration != null &&
                        establishedGeneration != snapshot.contentGeneration
                ) {
                    throw ContentGenerationChangedException()
                }
                val page = snapshot.value
                items += page
                cursor =
                    advanceVideoAggregateCursor(
                        cursor = cursor.copy(contentGeneration = snapshot.contentGeneration),
                        fetched = page.size,
                        requested = limit,
                    )
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            return LoadResult.Error(error)
        }
        val pageStart = start.copy(contentGeneration = cursor.contentGeneration)
        val next =
            prependEnd
                ?: cursor
                    .takeUnless { isVideoAggregateFinished(it, libraryIds.size) }
                    ?.copy(loadedCount = start.loadedCount + items.size, previousPage = pageStart)
        val uniqueItems =
            synchronized(positionsById) {
                items.filterIndexed { index, item ->
                    val position = start.loadedCount + index
                    positionsById.getOrPut(item.id) { position } == position
                }
            }
        return LoadResult.Page(
            data = uniqueItems,
            prevKey = pageStart.takeIf { it.previousPage != null },
            nextKey = next,
        )
    }

    override fun getRefreshKey(
        state: PagingState<VideoAggregateCursor, FindroidItem>
    ): VideoAggregateCursor? =
        state.anchorPosition?.let { anchor ->
            state.closestPageToPosition(anchor)?.prevKey?.copy(contentGeneration = null)
        }
}
