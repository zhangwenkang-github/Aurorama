package com.zhangwenkang.cinefin.presentation.utils

internal data class BrowseReturnFrame<T>(
    val items: List<T>,
    val usesRetainedItems: Boolean,
    val showSkeleton: Boolean,
    val showEmpty: Boolean,
)

/**
 * Resolves the first frame after a browse destination re-enters composition.
 *
 * Paging collectors start with no rows even when their ViewModel still owns the previously rendered
 * rows. The retained frame is display-only: the next non-empty paging emission replaces it.
 */
internal fun <T> resolveBrowseReturnFrame(
    pagedItems: List<T>,
    retainedItems: List<T>,
    loading: Boolean,
): BrowseReturnFrame<T> {
    val visibleItems = pagedItems.ifEmpty { retainedItems }
    val usesRetainedItems = pagedItems.isEmpty() && retainedItems.isNotEmpty()
    return BrowseReturnFrame(
        items = visibleItems,
        usesRetainedItems = usesRetainedItems,
        showSkeleton = loading && visibleItems.isEmpty(),
        showEmpty = !loading && visibleItems.isEmpty(),
    )
}
