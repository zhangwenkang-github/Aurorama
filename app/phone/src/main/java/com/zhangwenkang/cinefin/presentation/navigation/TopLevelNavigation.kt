package com.zhangwenkang.cinefin.presentation.navigation

/**
 * W56「顶层图标统一回对应主页」：点击落点判定（纯函数，单测覆盖）。
 *
 * 用户 2026-10-04 拍板：任何模式下进入二级界面（音乐全屏播放 / 歌词页、库内容页、 视频 / 书架详情、临时库等）后，再点底栏 / 侧轨对应图标 = 直接回该模式主页；
 * 已在主页时停在原地（不重复导航、不闪烁）。
 */
internal enum class TopLevelTapAction {
    /** 已在入口主页、且页内没有覆盖层：什么都不做。 */
    Stay,
    /** 已在入口主页、但页内有覆盖层（音乐全屏播放 / 歌词页）：只收起覆盖层，不导航。 */
    CollapseOverlay,
    /** 位于二级页或其它入口：走既有顶层导航（弹回入口根页 / 切换入口）。 */
    Navigate,
}

internal fun topLevelTapAction(
    isOnEntryHome: Boolean,
    hasInPageOverlay: Boolean,
): TopLevelTapAction =
    when {
        !isOnEntryHome -> TopLevelTapAction.Navigate
        hasInPageOverlay -> TopLevelTapAction.CollapseOverlay
        else -> TopLevelTapAction.Stay
    }

/** 手机底栏与 Pad 侧轨共享的页面级显示口径。 */
internal enum class MainNavigationPage {
    Home,
    Video,
    Music,
    Bookshelf,
    Independent,
}

/** 主导航只在四个主页面常驻；页内分类切换仍停在对应主页面。独立页面和音乐全屏播放覆盖层都隐藏导航，覆盖层关闭后自然恢复。 */
internal fun mainNavigationVisible(
    page: MainNavigationPage,
    fullscreenMusicPlayerOpen: Boolean,
): Boolean =
    !fullscreenMusicPlayerOpen &&
        when (page) {
            MainNavigationPage.Home,
            MainNavigationPage.Video,
            MainNavigationPage.Music,
            MainNavigationPage.Bookshelf -> true
            MainNavigationPage.Independent -> false
        }

/** 抽屉的三个固定语义分组。 */
internal enum class DrawerSection {
    Browse,
    MyContent,
    AppsAndServices,
}

internal fun drawerSectionOf(key: NavEntryKey): DrawerSection =
    when (key) {
        NavEntryKey.Home,
        NavEntryKey.Video,
        NavEntryKey.Music,
        NavEntryKey.Bookshelf -> DrawerSection.Browse
        NavEntryKey.Favorites,
        NavEntryKey.Media,
        NavEntryKey.Downloads -> DrawerSection.MyContent
        NavEntryKey.Console,
        NavEntryKey.Metadata,
        NavEntryKey.Settings -> DrawerSection.AppsAndServices
    }
