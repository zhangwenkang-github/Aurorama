package com.zhangwenkang.cinefin.presentation.film.components

import com.zhangwenkang.cinefin.core.presentation.dummy.dummyCollections
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyEpisode
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.dummy.dummySeason
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyShow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 2.0.3-C：海报 / 详情页 ⋮ 菜单的可见性口径。
 *
 * 影视删除动作使用服务端条目权限，编辑元数据使用当前账户管理员权限。
 */
class ItemOverflowActionsTest {

    @Test
    fun `movie and episode gate delete on the server item flag`() {
        assertEquals(
            listOf(ItemOverflowAction.EditMetadata, ItemOverflowAction.Delete),
            itemOverflowActions(
                item = dummyMovie.copy(canDelete = true),
                canEditMetadata = true,
                offlineMode = false,
            ),
        )
        assertEquals(
            emptyList<ItemOverflowAction>(),
            itemOverflowActions(
                item = dummyMovie.copy(canDelete = false),
                canEditMetadata = false,
                offlineMode = false,
            ),
        )
        assertEquals(
            listOf(ItemOverflowAction.Delete),
            itemOverflowActions(
                item = dummyEpisode.copy(canDelete = true),
                canEditMetadata = false,
                offlineMode = false,
            ),
        )
    }

    @Test
    fun `show and season gate delete on the server item flag`() {
        assertEquals(
            listOf(ItemOverflowAction.EditMetadata, ItemOverflowAction.Delete),
            itemOverflowActions(
                item = dummyShow.copy(canDelete = true),
                canEditMetadata = true,
                offlineMode = false,
            ),
        )
        assertEquals(
            listOf(ItemOverflowAction.EditMetadata),
            itemOverflowActions(
                item = dummyShow,
                canEditMetadata = true,
                offlineMode = false,
            ),
        )
        assertEquals(
            listOf(ItemOverflowAction.Delete),
            itemOverflowActions(
                item = dummySeason.copy(canDelete = true),
                canEditMetadata = false,
                offlineMode = false,
            ),
        )
    }

    @Test
    fun `offline mode hides every action`() {
        assertTrue(
            itemOverflowActions(
                    item = dummyMovie.copy(canDelete = true),
                    canEditMetadata = true,
                    offlineMode = true,
                )
                .isEmpty()
        )
        assertTrue(
            itemOverflowActions(
                    item = dummySeason.copy(canDelete = true),
                    canEditMetadata = true,
                    offlineMode = true,
                )
                .isEmpty()
        )
    }

    @Test
    fun `non video items never show the menu`() {
        val collection = dummyCollections.first()
        assertFalse(supportsItemOverflowActions(collection))
        assertTrue(
            itemOverflowActions(
                    item = collection,
                    canEditMetadata = true,
                    offlineMode = false,
                )
                .isEmpty()
        )
    }

    @Test
    fun `every video type supports the menu`() {
        assertTrue(supportsItemOverflowActions(dummyMovie))
        assertTrue(supportsItemOverflowActions(dummyShow))
        assertTrue(supportsItemOverflowActions(dummySeason))
        assertTrue(supportsItemOverflowActions(dummyEpisode))
    }

    @Test
    fun `edit metadata is listed before delete`() {
        val actions =
            itemOverflowActions(
                item = dummyEpisode.copy(canDelete = true),
                canEditMetadata = true,
                offlineMode = false,
            )
        assertEquals(ItemOverflowAction.EditMetadata, actions.first())
        assertEquals(ItemOverflowAction.Delete, actions.last())
    }
}
