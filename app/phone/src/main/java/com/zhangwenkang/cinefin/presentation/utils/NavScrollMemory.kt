package com.zhangwenkang.cinefin.presentation.utils

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.flowWithLifecycle
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.takeWhile

/**
 * 「导航条目 → 滚动位置」的有界记忆表（W75 #5）。
 *
 * 详情 / 列表页返回时会「回到界面最上面」（#5）有两条已知路径：
 * 1. 目的地的组合被回收后重新创建时，平台侧保存的滚动值没能对上（实测：视频页聚合网格从条目详情返回后 `firstVisibleItemIndex` 回到 0），列表 / 网格就被打回顶部。
 * 2. 恢复发生在**内容就位之前**——骨架屏 / 首屏还没有条目时最大可滚动量不足，恢复出来的偏移被夹到 0， 之后条目补齐也不会回到原位（`rememberSaveable`
 *    里已经没有原值了）。
 *
 * 这里按「导航条目 id」记一份偏移：条目没变（详情页盖住列表、进季再返回）就能落回原位置； 换条目（从库里重新打开同一剧集）是新 id、不会继承旧位置，既有导航语义不变。 表按 LRU
 * 淘汰，条目销毁后残留的记录也会被后续写入顶掉，因此不会无界增长。
 */
internal class NavScrollMemory(private val maxEntries: Int = 24) {
    private val scrollOffsets = LinkedHashMap<String, Int>()
    private val lazyPositions = LinkedHashMap<String, LazyScrollPosition>()

    fun scrollOffset(key: String): Int = scrollOffsets[key] ?: 0

    fun rememberScrollOffset(key: String, offset: Int) {
        touch(scrollOffsets, key, offset)
    }

    fun lazyPosition(key: String): LazyScrollPosition? = lazyPositions[key]

    fun rememberLazyPosition(key: String, position: LazyScrollPosition) {
        touch(lazyPositions, key, position)
    }

    /** 仅供测试：清空记忆，避免用例之间互相影响。 */
    fun clear() {
        scrollOffsets.clear()
        lazyPositions.clear()
    }

    private fun <T> touch(map: LinkedHashMap<String, T>, key: String, value: T) {
        // 先删后插：把 key 挪到最近使用的一端（LRU 淘汰靠这个顺序）。
        map.remove(key)
        map[key] = value
        while (map.size > maxEntries) {
            val oldest = map.keys.firstOrNull() ?: break
            map.remove(oldest)
        }
    }
}

internal data class LazyScrollPosition(
    val index: Int,
    val offset: Int,
    val itemKey: Any? = null,
    val viewportEndKey: Any? = null,
) {
    fun restoreIndex(itemCount: Int, indexForItem: ((Any) -> Int?)?): Int? =
        itemKey?.let { indexForItem?.invoke(it) } ?: index.takeIf { it < itemCount }
}

internal val navScrollMemory = NavScrollMemory()

/** 记忆键（纯函数，单测覆盖）：优先用**导航条目 id**——它在一个目的地被盖住又回来时保持不变， 而「重新导航到同一页面」会拿到新条目，从而不会继承上一次的位置。 */
internal fun navScrollKey(owner: Any?, fallback: String): String =
    if (owner is NavBackStackEntry) "entry:${owner.id}" else fallback

internal fun shouldRestoreLazyPosition(
    currentIndex: Int,
    currentOffset: Int,
    targetIndex: Int,
    targetOffset: Int,
): Boolean =
    currentIndex < targetIndex || (currentIndex == targetIndex && currentOffset < targetOffset)

/** 当前组合所属的导航条目 id（不在 NavHost 里时回落到 [fallbackKey]）。 */
@Composable
private fun rememberNavScrollKey(fallbackKey: String): String {
    val owner = LocalLifecycleOwner.current
    return remember(owner, fallbackKey) { navScrollKey(owner, fallbackKey) }
}

/**
 * 带位置记忆的 [ScrollState]（详情页 Column + verticalScroll 用）。
 *
 * 平台的 [rememberScrollState] 本身是 saveable 的；这里额外加一层「内容就位后再落位」， 覆盖「恢复时内容还没铺开、偏移被夹到 0」这条路径。
 */
@Composable
internal fun rememberScrollMemoryState(fallbackKey: String): ScrollState {
    val key = rememberNavScrollKey(fallbackKey)
    val state = rememberScrollState()
    val target = remember(key) { navScrollMemory.scrollOffset(key) }
    val restoring = remember(key) { mutableStateOf(target > 0) }

    LaunchedEffect(key, state) {
        if (!restoring.value) return@LaunchedEffect
        try {
            // ScrollState uses Int.MAX_VALUE until the first measurement.
            snapshotFlow {
                val max = state.maxValue
                max != Int.MAX_VALUE && (max >= target || state.isScrollInProgress)
            }
                .first { it }
            if (!state.isScrollInProgress && state.maxValue >= target && state.value < target) {
                state.scrollTo(target)
            }
        } finally {
            restoring.value = false
        }
    }

    LaunchedEffect(key, state) {
        snapshotFlow { Triple(state.value, state.maxValue, restoring.value) }
            .collect { (value, max, pending) ->
                if (!pending && max in 1 until Int.MAX_VALUE) {
                    navScrollMemory.rememberScrollOffset(key, value)
                }
            }
    }
    return state
}

@Composable
internal fun rememberLazyScrollMemoryState(
    fallbackKey: String,
    indexForItem: ((Any) -> Int?)? = null,
    positionKey: String? = null,
): LazyListState {
    val state = rememberLazyListState()
    val navKey = rememberNavScrollKey(fallbackKey)
    RememberLazyScrollPosition(
        key = if (positionKey == null) navKey else "$navKey:$positionKey",
        indexForItem = indexForItem,
        itemCount = { state.layoutInfo.totalItemsCount },
        currentPosition = {
            val index = state.firstVisibleItemIndex
            state.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == index }
                ?.let { item ->
                    LazyScrollPosition(index, state.firstVisibleItemScrollOffset, item.key)
                }
        },
        isScrolling = { state.isScrollInProgress },
        scrollToItem = state::scrollToItem,
    )
    return state
}

@Composable
internal fun rememberLazyGridScrollMemoryState(
    fallbackKey: String,
    indexForItem: ((Any) -> Int?)? = null,
    endOfPaginationReached: (() -> Boolean)? = null,
    onRestoreRequest: ((index: Int, offset: Int) -> Unit)? = null,
    positionKey: String? = null,
    state: LazyGridState = rememberLazyGridState(),
): LazyGridState {
    val navKey = rememberNavScrollKey(fallbackKey)
    RememberLazyScrollPosition(
        key = if (positionKey == null) navKey else "$navKey:$positionKey",
        indexForItem = indexForItem,
        endOfPaginationReached = endOfPaginationReached,
        itemCount = { state.layoutInfo.totalItemsCount },
        currentPosition = {
            val index = state.firstVisibleItemIndex
            state.layoutInfo.visibleItemsInfo
                .firstOrNull { it.index == index }
                ?.let { item ->
                    LazyScrollPosition(
                        index,
                        state.firstVisibleItemScrollOffset,
                        item.key,
                        if (endOfPaginationReached != null)
                            state.layoutInfo.visibleItemsInfo.lastOrNull()?.key
                        else null,
                    )
                }
        },
        isScrolling = { state.isScrollInProgress },
        scrollToItem = { index, offset ->
            onRestoreRequest?.invoke(index, offset)
            if (endOfPaginationReached != null) state.requestScrollToItem(index, offset)
            else state.scrollToItem(index, offset)
        },
    )
    return state
}

private data class GridRestoreWindow(
    val target: Int,
    val complete: Boolean,
    val stopRestoring: Boolean,
)

@Composable
private fun RememberLazyScrollPosition(
    key: String,
    indexForItem: ((Any) -> Int?)?,
    itemCount: () -> Int,
    currentPosition: () -> LazyScrollPosition?,
    isScrolling: () -> Boolean,
    endOfPaginationReached: (() -> Boolean)? = null,
    scrollToItem: suspend (Int, Int) -> Unit,
) {
    val saved = remember(key) { navScrollMemory.lazyPosition(key) }
    val currentLookup = rememberUpdatedState(indexForItem)
    val pageEnd = rememberUpdatedState(endOfPaginationReached)
    val protectViewport =
        remember(key) {
            mutableStateOf(saved?.viewportEndKey != null && (saved.index != 0 || saved.offset != 0))
        }

    LaunchedEffect(key) {
        if (saved == null || saved.index == 0 && saved.offset == 0) return@LaunchedEffect
        if (saved.viewportEndKey != null) {
            // A returned destination can first draw its complete cached list, then replace it
            // with a shorter refresh page. The original viewport only fits again after append.
            snapshotFlow {
                val count = itemCount()
                val lookup = currentLookup.value
                val anchor = saved.itemKey?.let { lookup?.invoke(it) }
                val end = lookup?.invoke(saved.viewportEndKey)
                val target = (anchor ?: saved.index).coerceAtMost(count - 1)
                GridRestoreWindow(
                    target,
                    anchor != null && end != null && end < count,
                    isScrolling() ||
                        (count > 0 &&
                            (anchor == null || end == null) &&
                            pageEnd.value?.invoke() == true),
                )
            }
                .takeWhile { window ->
                    if (window.stopRestoring) protectViewport.value = false
                    !window.stopRestoring
                }
                .collect { window ->
                    val current = currentPosition()
                    if (
                        window.target >= 0 &&
                            (window.complete || current == null || current.index < window.target) &&
                            (current?.index != window.target || current.offset != saved.offset)
                    ) {
                        // A partial page may need scrolling to its edge to request the next page.
                        scrollToItem(window.target, saved.offset)
                    }
                }
            return@LaunchedEffect
        }
        val index = snapshotFlow {
            saved.restoreIndex(itemCount(), currentLookup.value)
        }
            .filterNotNull()
            .first()
        val current = currentPosition()
        val keyMatched = saved.itemKey?.let { currentLookup.value?.invoke(it) } == index
        if (
            current == null ||
                (keyMatched &&
                    !isScrolling() &&
                    (current.index != index || current.offset != saved.offset)) ||
                shouldRestoreLazyPosition(current.index, current.offset, index, saved.offset)
        ) {
            scrollToItem(index, saved.offset)
        }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(key, lifecycle) {
        val positions = snapshotFlow {
            if (protectViewport.value) null else currentPosition()
        }
            .filterNotNull()
        // Hiding the navigation rail can widen the outgoing grid during its exit animation.
        // Only the interactive destination owns the viewport to restore on the next visit.
        val activePositions =
            if (endOfPaginationReached != null) {
                positions.flowWithLifecycle(lifecycle, Lifecycle.State.RESUMED)
            } else positions
        activePositions.collect { navScrollMemory.rememberLazyPosition(key, it) }
    }
}
