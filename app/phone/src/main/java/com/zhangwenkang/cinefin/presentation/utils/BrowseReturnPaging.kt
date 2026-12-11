package com.zhangwenkang.cinefin.presentation.utils

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemKey
import com.zhangwenkang.cinefin.models.FindroidItem

/**
 * Keeps the live Paging row access unchanged while allowing a retained frame only when Paging has
 * no rows at all. Reading [LazyPagingItems] by index in live mode is what drives prefetch hints.
 */
internal fun LazyListScope.browseReturnListItems(
    pagingItems: LazyPagingItems<FindroidItem>,
    retainedItems: List<FindroidItem>,
    showRetainedItems: Boolean,
    itemContent: @Composable (FindroidItem, Int, Modifier) -> Unit,
) {
    if (showRetainedItems) {
        items(
            count = retainedItems.size,
            key = { index -> retainedItems[index].id },
        ) { index ->
            itemContent(retainedItems[index], index, Modifier.animateItem())
        }
    } else {
        items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
            pagingItems[index]?.let { item -> itemContent(item, index, Modifier.animateItem()) }
        }
    }
}

internal fun LazyGridScope.browseReturnGridItems(
    pagingItems: LazyPagingItems<FindroidItem>,
    retainedItems: List<FindroidItem>,
    showRetainedItems: Boolean,
    itemContent: @Composable (FindroidItem, Int, Modifier) -> Unit,
) {
    if (showRetainedItems) {
        items(
            count = retainedItems.size,
            key = { index -> retainedItems[index].id },
        ) { index ->
            itemContent(retainedItems[index], index, Modifier.animateItem())
        }
    } else {
        items(count = pagingItems.itemCount, key = pagingItems.itemKey { it.id }) { index ->
            pagingItems[index]?.let { item -> itemContent(item, index, Modifier.animateItem()) }
        }
    }
}
