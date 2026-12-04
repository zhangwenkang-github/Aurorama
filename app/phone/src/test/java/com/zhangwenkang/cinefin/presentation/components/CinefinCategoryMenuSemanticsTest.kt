package com.zhangwenkang.cinefin.presentation.components

import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasStateDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zhangwenkang.cinefin.core.R
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCategoryMenu
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCategoryMenuOption
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w360dp-h720dp")
class CinefinCategoryMenuSemanticsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `当前分类图标打开菜单并播报名称勾选与语义`() {
        val context = RuntimeEnvironment.getApplication()
        var selected: String? = null
        compose.setContent {
            CinefinTheme {
                CinefinCategoryMenu(
                    categoryLabel = "Music",
                    selectedId = "songs",
                    options =
                        listOf(
                            CinefinCategoryMenuOption(
                                id = "songs",
                                label = "Songs",
                                iconRes = R.drawable.ic_music,
                            ),
                            CinefinCategoryMenuOption(
                                id = "albums",
                                label = "Albums",
                                iconRes = R.drawable.ic_view_grid,
                            ),
                        ),
                    onSelect = { selected = it },
                )
            }
        }

        compose
            .onNodeWithContentDescription(
                context.getString(
                    R.string.category_menu_current_description,
                    "Music",
                    "Songs",
                )
            )
            .assertIsDisplayed()
            .performClick()
        compose
            .onNodeWithText("Songs")
            .assert(hasStateDescription(context.getString(R.string.category_menu_selected)))
        compose
            .onNodeWithText("Albums")
            .assert(hasStateDescription(context.getString(R.string.category_menu_not_selected)))
            .performClick()
        assertEquals("albums", selected)
    }
}
