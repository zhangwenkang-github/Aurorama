package com.zhangwenkang.cinefin.presentation.film

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.zhangwenkang.cinefin.film.presentation.search.SearchAction
import com.zhangwenkang.cinefin.film.presentation.search.SearchCategory
import com.zhangwenkang.cinefin.film.presentation.search.SearchResultRules
import com.zhangwenkang.cinefin.film.presentation.search.SearchViewModel
import com.zhangwenkang.cinefin.local.LocalMediaKind
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.presentation.downloads.DownloadStatusViewModel
import com.zhangwenkang.cinefin.presentation.film.components.FilmSearchBar
import com.zhangwenkang.cinefin.presentation.film.components.ItemOverflowActionsHost
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.utils.DownloadMediaKind
import java.util.UUID

/**
 * W82 #30：独立搜索目的地。
 *
 * 搜索不再复用媒体库页的浮层状态，而是压入自己的返回栈条目：
 * - 系统返回 / 左上 × 关闭 = pop 回进入前的页面；
 * - 点结果进入详情 / 播放 / 阅读 = 详情压在搜索之上，返回先回本页（查询与结果由 ViewModel 保留）。
 */
@Composable
fun SearchScreen(
    onClose: () -> Unit,
    onItemClick: (FindroidItem) -> Unit,
    onPlayLocalVideo: (UUID) -> Unit,
    onOpenLocalBook: (UUID, String, String?) -> Unit,
    /** W1-T08：音乐结果 → 音乐页；[kind] / [title] 用于专辑 / 艺术家 / 歌单结果进对应详情层。 */
    onOpenMusic: (itemId: UUID, kind: String?, title: String?) -> Unit,
    viewModel: SearchViewModel = hiltViewModel(),
    downloadStatusViewModel: DownloadStatusViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val downloadBadges by downloadStatusViewModel.badges.collectAsStateWithLifecycle()

    // 2.0.3-F6：搜索结果里的视频海报同样有 ⋮（编辑元数据 / 删除）；删除 / 改名后按当前 query 重跑搜索。
    ItemOverflowActionsHost(
        offlineMode = LocalOfflineMode.current,
        onItemDeleted = { viewModel.onAction(SearchAction.Retry) },
        onMetadataSaved = { viewModel.onAction(SearchAction.Retry) },
    ) {
        FilmSearchBar(
            state = state,
            libraryName = viewModel.libraryName,
            downloadBadges = downloadBadges,
            expanded = true,
            onExpand = { expanded -> if (!expanded) onClose() },
            onAction = { action ->
                when (action) {
                    is SearchAction.OnItemClick ->
                        if (SearchResultRules.categoryOf(action.item) == SearchCategory.MUSIC) {
                            onOpenMusic(
                                action.item.id,
                                SearchResultRules.serverKindOf(action.item),
                                action.item.name,
                            )
                        } else {
                            onItemClick(action.item)
                        }
                    is SearchAction.OnLocalItemClick ->
                        when (action.hit.entry.kind) {
                            LocalMediaKind.VIDEO -> onPlayLocalVideo(action.hit.entry.itemId)
                            LocalMediaKind.BOOK ->
                                onOpenLocalBook(
                                    action.hit.entry.itemId,
                                    action.hit.entry.displayName,
                                    action.hit.entry.documentUri,
                                )
                            LocalMediaKind.MUSIC -> onOpenMusic(action.hit.entry.itemId, null, null)
                        }
                    is SearchAction.OnDownloadedItemClick -> {
                        val record = action.record
                        val itemId = runCatching { UUID.fromString(record.itemId) }.getOrNull()
                        if (itemId != null) {
                            when (record.kind) {
                                DownloadMediaKind.VIDEO -> onPlayLocalVideo(itemId)
                                DownloadMediaKind.BOOK ->
                                    onOpenLocalBook(
                                        itemId,
                                        record.displayName ?: record.itemId.take(8),
                                        null,
                                    )
                                DownloadMediaKind.MUSIC -> onOpenMusic(itemId, null, null)
                            }
                        }
                    }
                    else -> Unit
                }
                viewModel.onAction(action)
            },
            // 本页是导航目的地根节点，NavHost 的 AnimatedContent 以 fillMaxSize 固定 min=max 约束测量这里；
            // FilmSearchBar 内部会把最小高度放宽为 0（M3 展开态 SearchBar 在固定高度约束下结果区会被压成 0 高）。
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
