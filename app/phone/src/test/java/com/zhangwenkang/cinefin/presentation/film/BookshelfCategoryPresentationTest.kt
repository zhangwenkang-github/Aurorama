package com.zhangwenkang.cinefin.presentation.film

import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.film.presentation.library.LibraryTab
import com.zhangwenkang.cinefin.presentation.film.components.libraryTabCategoryIconRes
import org.junit.Assert.assertEquals
import org.junit.Test

class BookshelfCategoryPresentationTest {
    @Test
    fun `书架分类使用书籍建议类型三个独立图标`() {
        assertEquals(CoreR.drawable.ic_book, libraryTabCategoryIconRes(LibraryTab.Library))
        assertEquals(CoreR.drawable.ic_sparkles, libraryTabCategoryIconRes(LibraryTab.Suggestions))
        assertEquals(CoreR.drawable.ic_view_grid, libraryTabCategoryIconRes(LibraryTab.Genres))
    }

    @Test
    fun `书架内容标题保持二稿层级`() {
        assertEquals("书籍", bookshelfSectionTitle(LibraryTab.Library, libraryName = "书籍"))
        assertEquals(
            "建议阅读",
            bookshelfSectionTitle(LibraryTab.Suggestions, libraryName = "书籍"),
        )
        assertEquals("类型", bookshelfSectionTitle(LibraryTab.Genres, libraryName = "书籍"))
    }
}
