package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.R as FilmR
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w360dp-h720dp")
class VideoPosterInteractionJvmTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `video poster hides date and the menu opens on the first tap without navigation`() {
        val app = RuntimeEnvironment.getApplication()
        val more = app.getString(CoreR.string.title_more)
        val delete = app.getString(FilmR.string.detail_delete_server_confirm)
        val movie =
            dummyMovie.copy(
                name = "V02 海报",
                productionYear = 2026,
                communityRating = 8.2f,
                canDelete = true,
            )
        var openedPoster = false
        var action: ItemOverflowAction? = null

        compose.setContent {
            CinefinTheme {
                ProvideItemOverflowActions(
                    canEditMetadata = false,
                    canDeleteContent = false,
                    capabilitiesKnown = true,
                    offlineMode = false,
                    onRequestCapabilities = {},
                    onAction = { _, selected -> action = selected },
                ) {
                    ItemCard(
                        item = movie,
                        direction = Direction.VERTICAL,
                        onClick = { openedPoster = true },
                        modifier = Modifier.width(180.dp),
                        videoPosterChrome = true,
                    )
                }
            }
        }

        compose.onNodeWithText("2026").assertDoesNotExist()
        compose.onNodeWithContentDescription("★ 8.2").assertIsDisplayed()
        val menuWidth =
            compose.onNodeWithContentDescription(more).fetchSemanticsNode().size.width.toFloat()
        val expectedMenuWidth =
            ItemOverflowMenuTouchSize.value * app.resources.displayMetrics.density
        assertEquals(expectedMenuWidth, menuWidth, 1f)
        compose.onNodeWithContentDescription(more).performClick()
        compose.onNodeWithText(delete).assertIsDisplayed()
        compose.onNodeWithText(delete).performClick()

        assertFalse("点更多或菜单项不得触发海报导航", openedPoster)
        assertEquals(ItemOverflowAction.Delete, action)
    }

    @Test
    fun `video poster keeps the menu hidden while capabilities are unknown`() {
        val more = RuntimeEnvironment.getApplication().getString(CoreR.string.title_more)

        compose.setContent {
            CinefinTheme {
                ProvideItemOverflowActions(
                    canEditMetadata = false,
                    canDeleteContent = false,
                    capabilitiesKnown = false,
                    offlineMode = false,
                    onRequestCapabilities = {},
                    onAction = { _, _ -> },
                ) {
                    ItemCard(
                        item = dummyMovie.copy(canDelete = true),
                        direction = Direction.VERTICAL,
                        onClick = {},
                        modifier = Modifier.width(180.dp),
                        videoPosterChrome = true,
                    )
                }
            }
        }

        compose.onNodeWithContentDescription(more).assertDoesNotExist()
    }

    @Test
    fun `default item card keeps the existing date caption`() {
        compose.setContent {
            CinefinTheme {
                ProvideItemOverflowActions(
                    canEditMetadata = false,
                    canDeleteContent = false,
                    capabilitiesKnown = true,
                    offlineMode = false,
                    onRequestCapabilities = {},
                    onAction = { _, _ -> },
                ) {
                    ItemCard(
                        item = dummyMovie.copy(productionYear = 2026),
                        direction = Direction.VERTICAL,
                        onClick = {},
                        modifier = Modifier.width(180.dp),
                    )
                }
            }
        }

        compose.onNodeWithText("2026").assertIsDisplayed()
    }
}
