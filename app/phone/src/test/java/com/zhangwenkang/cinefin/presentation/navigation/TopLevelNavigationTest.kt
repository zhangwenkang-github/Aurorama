package com.zhangwenkang.cinefin.presentation.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** W56：顶层图标「回对应主页」落点判定（已在主页不重复导航 / 覆盖层收起 / 二级页回根）。 */
class TopLevelNavigationTest {

    @Test
    fun alreadyOnHomeWithoutOverlayStaysPut() {
        assertEquals(
            TopLevelTapAction.Stay,
            topLevelTapAction(isOnEntryHome = true, hasInPageOverlay = false),
        )
    }

    @Test
    fun alreadyOnHomeWithOverlayCollapsesOverlayOnly() {
        assertEquals(
            TopLevelTapAction.CollapseOverlay,
            topLevelTapAction(isOnEntryHome = true, hasInPageOverlay = true),
        )
    }

    @Test
    fun secondLevelPageNavigatesBackToEntryHome() {
        assertEquals(
            TopLevelTapAction.Navigate,
            topLevelTapAction(isOnEntryHome = false, hasInPageOverlay = false),
        )
    }

    @Test
    fun otherEntryWithStaleOverlayStillNavigates() {
        assertEquals(
            TopLevelTapAction.Navigate,
            topLevelTapAction(isOnEntryHome = false, hasInPageOverlay = true),
        )
    }

    @Test
    fun mainNavigationIsVisibleOnAllFourPrimaryPages() {
        listOf(
                MainNavigationPage.Home,
                MainNavigationPage.Video,
                MainNavigationPage.Music,
                MainNavigationPage.Bookshelf,
            )
            .forEach { page ->
                assertTrue(
                    "$page should keep the shared bottom bar / rail",
                    mainNavigationVisible(page = page, fullscreenMusicPlayerOpen = false),
                )
            }
    }

    @Test
    fun independentDestinationsHideMainNavigation() {
        assertFalse(
            mainNavigationVisible(
                page = MainNavigationPage.Independent,
                fullscreenMusicPlayerOpen = false,
            )
        )
    }

    @Test
    fun fullscreenMusicPlayerHidesNavigationUntilItCloses() {
        assertFalse(
            mainNavigationVisible(
                page = MainNavigationPage.Music,
                fullscreenMusicPlayerOpen = true,
            )
        )
        assertTrue(
            mainNavigationVisible(
                page = MainNavigationPage.Music,
                fullscreenMusicPlayerOpen = false,
            )
        )
    }
}
