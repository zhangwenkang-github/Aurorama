package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.R as FilmR
import com.zhangwenkang.cinefin.film.presentation.library.LibraryTab
import com.zhangwenkang.cinefin.film.presentation.library.LibraryToolbarSpec
import com.zhangwenkang.cinefin.film.presentation.library.LibraryViewMode
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w360dp-h720dp")
class LibraryBrowseToolsSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `书架布局排序与漏斗筛选保留独立语义入口`() {
        val context = RuntimeEnvironment.getApplication()
        var viewModeChanged = false
        var sortClicked = false
        var filterClicked = false
        compose.setContent {
            CinefinTheme {
                LibraryTabsRow(
                    tabs =
                        listOf(
                            LibraryTab.Library,
                            LibraryTab.Suggestions,
                            LibraryTab.Genres,
                        ),
                    selected = LibraryTab.Library,
                    libraryName = "书籍",
                    countText = "12",
                    viewMode = LibraryViewMode.Grid,
                    spec =
                        LibraryToolbarSpec(
                            showViewMode = true,
                            showSort = true,
                            showFilter = true,
                        ),
                    filterActive = true,
                    singleCategoryMenu = true,
                    onSelectTab = {},
                    onViewModeChange = { viewModeChanged = true },
                    onSortClick = { sortClicked = true },
                    onFilterClick = { filterClicked = true },
                )
            }
        }

        compose
            .onNodeWithContentDescription(context.getString(FilmR.string.library_view_list))
            .performClick()
        compose
            .onNodeWithContentDescription(context.getString(FilmR.string.library_sort))
            .performClick()
        compose
            .onNodeWithContentDescription(context.getString(FilmR.string.library_filter))
            .performClick()

        assertTrue(viewModeChanged)
        assertTrue(sortClicked)
        assertTrue(filterClicked)
    }
}
