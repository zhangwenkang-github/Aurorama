package com.zhangwenkang.cinefin

import android.content.Context
import android.content.Intent
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.navigation.NavDestination
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.NavOptions
import androidx.navigation.NavOptionsBuilder
import androidx.navigation.Navigator
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.toRoute
import androidx.window.core.layout.WindowSizeClass
import com.zhangwenkang.cinefin.book.presentation.reader.ReaderActivity
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.components.CinefinBottomTab
import com.zhangwenkang.cinefin.core.presentation.components.CinefinCountBadge
import com.zhangwenkang.cinefin.core.presentation.components.CinefinDrawerGroup
import com.zhangwenkang.cinefin.core.presentation.components.CinefinModalDrawer
import com.zhangwenkang.cinefin.core.presentation.components.CinefinNavItem
import com.zhangwenkang.cinefin.core.presentation.components.CinefinNavigationItem
import com.zhangwenkang.cinefin.core.presentation.components.CinefinRailGroupDivider
import com.zhangwenkang.cinefin.core.presentation.components.CinefinRailSectionDivider
import com.zhangwenkang.cinefin.core.presentation.components.cinefinClickable
import com.zhangwenkang.cinefin.core.presentation.components.rememberCinefinDrawerState
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinNavigationMotion
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinShapes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinSpacing
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinThemes
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinType
import com.zhangwenkang.cinefin.core.presentation.theme.LocalCinefinColors
import com.zhangwenkang.cinefin.core.presentation.theme.rememberReduceMotionEnabled
import com.zhangwenkang.cinefin.core.presentation.utils.cinefinSafeStart
import com.zhangwenkang.cinefin.film.presentation.downloads.DownloadBadgeViewModel
import com.zhangwenkang.cinefin.models.CollectionType
import com.zhangwenkang.cinefin.models.FindroidBoxSet
import com.zhangwenkang.cinefin.models.FindroidCollection
import com.zhangwenkang.cinefin.models.FindroidEpisode
import com.zhangwenkang.cinefin.models.FindroidFolder
import com.zhangwenkang.cinefin.models.FindroidItem
import com.zhangwenkang.cinefin.models.FindroidMovie
import com.zhangwenkang.cinefin.models.FindroidSeason
import com.zhangwenkang.cinefin.models.FindroidShow
import com.zhangwenkang.cinefin.models.SortBy
import com.zhangwenkang.cinefin.models.SortOrder
import com.zhangwenkang.cinefin.music.presentation.MusicDomainTheme
import com.zhangwenkang.cinefin.music.presentation.MusicItemRoute
import com.zhangwenkang.cinefin.music.presentation.MusicModeRoute
import com.zhangwenkang.cinefin.music.presentation.MusicModeScreen
import com.zhangwenkang.cinefin.presentation.components.SearchTopBarAction
import com.zhangwenkang.cinefin.presentation.console.WebConsoleScreen
import com.zhangwenkang.cinefin.presentation.film.BookshelfScreen
import com.zhangwenkang.cinefin.presentation.film.CollectionScreen
import com.zhangwenkang.cinefin.presentation.film.DownloadTab
import com.zhangwenkang.cinefin.presentation.film.DownloadsScreen
import com.zhangwenkang.cinefin.presentation.film.EpisodeScreen
import com.zhangwenkang.cinefin.presentation.film.FavoritesScreen
import com.zhangwenkang.cinefin.presentation.film.HomeScreen
import com.zhangwenkang.cinefin.presentation.film.LibraryScreen
import com.zhangwenkang.cinefin.presentation.film.MediaScreen
import com.zhangwenkang.cinefin.presentation.film.MovieScreen
import com.zhangwenkang.cinefin.presentation.film.PersonScreen
import com.zhangwenkang.cinefin.presentation.film.SearchScreen
import com.zhangwenkang.cinefin.presentation.film.SeasonScreen
import com.zhangwenkang.cinefin.presentation.film.ShowScreen
import com.zhangwenkang.cinefin.presentation.local.LocalLibraryDetailScreen
import com.zhangwenkang.cinefin.presentation.local.iconRes
import com.zhangwenkang.cinefin.presentation.navigation.CinefinDrawerHeader
import com.zhangwenkang.cinefin.presentation.navigation.DrawerSection
import com.zhangwenkang.cinefin.presentation.navigation.DrawerViewModel
import com.zhangwenkang.cinefin.presentation.navigation.MEDIA_GROUP_DEFAULT_EXPANDED
import com.zhangwenkang.cinefin.presentation.navigation.MainNavigationPage
import com.zhangwenkang.cinefin.presentation.navigation.NavEntryKey
import com.zhangwenkang.cinefin.presentation.navigation.RAIL_COLLAPSED_WIDTH_DP
import com.zhangwenkang.cinefin.presentation.navigation.RAIL_LIBRARY_COUNT_GAP_DP
import com.zhangwenkang.cinefin.presentation.navigation.RAIL_LOCAL_SUBGROUP_EXTRA_ROWS
import com.zhangwenkang.cinefin.presentation.navigation.RAIL_ROW_HEIGHT_DP
import com.zhangwenkang.cinefin.presentation.navigation.SidebarLocalLibrary
import com.zhangwenkang.cinefin.presentation.navigation.TemporaryLibraryKind
import com.zhangwenkang.cinefin.presentation.navigation.TopLevelTapAction
import com.zhangwenkang.cinefin.presentation.navigation.VideoEntryPoint
import com.zhangwenkang.cinefin.presentation.navigation.VideoLibrarySurface
import com.zhangwenkang.cinefin.presentation.navigation.bottomNavKeys
import com.zhangwenkang.cinefin.presentation.navigation.drawerLibraryLabelWidthDp
import com.zhangwenkang.cinefin.presentation.navigation.drawerSectionOf
import com.zhangwenkang.cinefin.presentation.navigation.drawerWidthDp
import com.zhangwenkang.cinefin.presentation.navigation.homeViewAllRoute
import com.zhangwenkang.cinefin.presentation.navigation.libraryChildCountVisible
import com.zhangwenkang.cinefin.presentation.navigation.libraryEntryRoute
import com.zhangwenkang.cinefin.presentation.navigation.libraryIconRes
import com.zhangwenkang.cinefin.presentation.navigation.libraryTypeLabelRes
import com.zhangwenkang.cinefin.presentation.navigation.mainNavigationVisible
import com.zhangwenkang.cinefin.presentation.navigation.navEntryKeys
import com.zhangwenkang.cinefin.presentation.navigation.navIcon
import com.zhangwenkang.cinefin.presentation.navigation.railDefaultExpandedFor
import com.zhangwenkang.cinefin.presentation.navigation.railExpandedWidthDp
import com.zhangwenkang.cinefin.presentation.navigation.railGroupBreaks
import com.zhangwenkang.cinefin.presentation.navigation.railLibraryLabelWidthDp
import com.zhangwenkang.cinefin.presentation.navigation.railMediaSubGroupMaxRows
import com.zhangwenkang.cinefin.presentation.navigation.resolveVideoLibrarySurface
import com.zhangwenkang.cinefin.presentation.navigation.topLevelTapAction
import com.zhangwenkang.cinefin.presentation.navigation.visibleRailKeys
import com.zhangwenkang.cinefin.presentation.navigation.visibleServerLibraries
import com.zhangwenkang.cinefin.presentation.offline.OfflineHomeScreen
import com.zhangwenkang.cinefin.presentation.offline.OfflineLibraryScreen
import com.zhangwenkang.cinefin.presentation.offline.OfflineModeViewModel
import com.zhangwenkang.cinefin.presentation.offline.OfflineShelfScreen
import com.zhangwenkang.cinefin.presentation.offline.StartDestinationKind
import com.zhangwenkang.cinefin.presentation.offline.resolveStartDestinationKind
import com.zhangwenkang.cinefin.presentation.settings.AboutScreen
import com.zhangwenkang.cinefin.presentation.settings.SettingsFileEditScreen
import com.zhangwenkang.cinefin.presentation.settings.SettingsScreen
import com.zhangwenkang.cinefin.presentation.setup.addresses.ServerAddressesScreen
import com.zhangwenkang.cinefin.presentation.setup.addserver.AddServerScreen
import com.zhangwenkang.cinefin.presentation.setup.login.LoginScreen
import com.zhangwenkang.cinefin.presentation.setup.servers.ServersScreen
import com.zhangwenkang.cinefin.presentation.setup.users.UsersScreen
import com.zhangwenkang.cinefin.presentation.setup.welcome.WelcomeScreen
import com.zhangwenkang.cinefin.presentation.theme.AppThemePresentation
import com.zhangwenkang.cinefin.presentation.update.UpdateRoute
import com.zhangwenkang.cinefin.presentation.update.UpdateScreen
import com.zhangwenkang.cinefin.presentation.utils.LocalOfflineMode
import com.zhangwenkang.cinefin.presentation.video.VideoScreen
import com.zhangwenkang.cinefin.presentation.video.pickVideoLibraries
import com.zhangwenkang.cinefin.repository.SearchScope
import com.zhangwenkang.cinefin.setup.domain.OfflineExitDestination
import com.zhangwenkang.cinefin.setup.domain.resolveOfflineExitPlan
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import org.jellyfin.sdk.model.api.BaseItemKind

@Serializable data object WelcomeRoute

@Serializable data object ServersRoute

@Serializable data object AddServerRoute

@Serializable data class ServerAddressesRoute(val serverId: String)

@Serializable data object UsersRoute

@Serializable data class LoginRoute(val username: String? = null)

@Serializable data object HomeRoute

/** 视频模式页（W53）：与首页 / 音乐 / 书架同级的顶层入口。 */
@Serializable data object VideoRoute

@Serializable data object MediaRoute

/** W82 #30：独立搜索目的地；关闭 / 返回 = pop 回进入前的页面。 W88-A：`initialScope` 只记录本次进入值，页内当前值由该目的地 ViewModel 保存。 */
@Serializable
data class SearchRoute(
    val initialScope: String = SearchScope.ALL.name,
    val libraryId: String? = null,
    val libraryName: String? = null,
)

internal enum class SearchEntry {
    HOME,
    VIDEO,
    MEDIA,
    MUSIC,
    BOOKS,
    VIDEO_LIBRARY,
    MUSIC_LIBRARY,
    BOOK_LIBRARY,
    MIXED_LIBRARY,
}

internal fun defaultSearchScope(entry: SearchEntry): SearchScope =
    when (entry) {
        SearchEntry.HOME,
        SearchEntry.MEDIA,
        SearchEntry.MIXED_LIBRARY -> SearchScope.ALL
        SearchEntry.VIDEO,
        SearchEntry.VIDEO_LIBRARY -> SearchScope.VIDEO
        SearchEntry.MUSIC,
        SearchEntry.MUSIC_LIBRARY -> SearchScope.MUSIC
        SearchEntry.BOOKS,
        SearchEntry.BOOK_LIBRARY -> SearchScope.BOOK
    }

internal fun searchScopeForLibraryType(type: CollectionType): SearchScope =
    when (type) {
        CollectionType.Movies,
        CollectionType.TvShows,
        CollectionType.HomeVideos -> SearchScope.VIDEO
        CollectionType.Music -> SearchScope.MUSIC
        CollectionType.Books -> SearchScope.BOOK
        else -> SearchScope.ALL
    }

internal fun searchRoute(scope: SearchScope): SearchRoute = SearchRoute(initialScope = scope.name)

internal fun librarySearchRoute(id: String, name: String, type: CollectionType): SearchRoute =
    SearchRoute(
        initialScope = searchScopeForLibraryType(type).name,
        libraryId = id,
        libraryName = name,
    )

@Serializable
data class DownloadsRoute(
    val initialTab: DownloadTab = DownloadTab.ACTIVE,
    val requestId: Long = 0L,
)

internal fun downloadsTopLevelEntryIsHome(
    current: DownloadsRoute?,
    target: DownloadsRoute,
): Boolean {
    current ?: return false
    return current == target && target.initialTab == DownloadTab.ACTIVE && target.requestId == 0L
}

/** 顶部「书架」Tab 的独立目的地：页面自己解析书籍库，不依赖抽屉是否打开过（见 BookshelfScreen）。 */
@Serializable data object BookshelfRoute

/**
 * 控制台后台路径（jellyfin-web 的 hash 路由）：`/dashboard` 控制台、`/metadata` 媒体资料管理器。
 *
 * 两类入口共用 [ConsoleRoute] 这一个目的地，只靠 [ConsoleRoute.path] 参数区分，因此路径常量必须 是唯一来源（默认值 / 侧柜条目 / 选中态判定都读这里）。
 */
internal const val ConsolePathDashboard = "/dashboard"

internal const val ConsolePathMetadata = "/metadata"

/**
 * 服务器 Web 控制台。
 *
 * [path] 决定进后台的哪一页：[ConsolePathDashboard] 是控制台，[ConsolePathMetadata] 是媒体资料管理器， `/details?id=…`
 * 用来把图书之类的条目交给服务器自带的阅读器。
 */
@Serializable data class ConsoleRoute(val path: String = ConsolePathDashboard)

@Serializable
data class LibraryRoute(
    val libraryId: String,
    val libraryName: String,
    val libraryType: CollectionType,
    /**
     * W54-D（红线申报）：首页「全部」入口的初始排序参数（`SortBy.name` / `SortOrder.name`）。
     *
     * null = 按用户全局排序偏好进入（侧栏 / 媒体库卡等既有入口不变）；非空 = 本次进入的默认排序， 不写回偏好，用户改排序后才落全局键。
     */
    val sortBy: String? = null,
    val sortOrder: String? = null,
)

/**
 * 临时库视图（W53 追加，用户 2026-10-03 确认）：侧栏 / 抽屉点某个服务器媒体库 → 对应模式页（[kind]）直显该库数据，不写偏好。
 *
 * 返回键 / 「返回默认 ×」= 回到该模式页的**默认库**（入口根页），再按一次才离开页面；点其它底栏 / 侧栏入口同样回默认。
 */
@Serializable
data class TemporaryLibraryRoute(
    val libraryId: String,
    val libraryName: String,
    val kind: TemporaryLibraryKind,
    /** [CollectionType.type]（顶栏类型文案用）。 */
    val libraryType: String,
)

@Serializable data class CollectionRoute(val collectionId: String, val collectionName: String)

@Serializable data object FavoritesRoute

/** W37：本地媒体库详情（本地库总览卡进入）。 */
@Serializable data class LocalLibraryRoute(val libraryId: Long)

internal data class LocalLibraryQaSemantics(
    val mainNavigationScreenTag: String,
    val mediaGroupTag: String,
    val localLibraryItemTag: String,
    val localLibraryScreenTag: String,
    val clickableRole: Role,
)

internal fun localLibraryQaSemantics(
    isPadRail: Boolean,
    isDebugBuild: Boolean,
): LocalLibraryQaSemantics? =
    if (isPadRail && isDebugBuild) {
        LocalLibraryQaSemantics(
            mainNavigationScreenTag = "aurorama.qa.main_navigation.screen",
            mediaGroupTag = "aurorama.qa.media_group.nav_item",
            localLibraryItemTag = "aurorama.qa.local_library.nav_item",
            localLibraryScreenTag = "aurorama.qa.local_library.screen",
            clickableRole = Role.Button,
        )
    } else {
        null
    }

@Serializable data class MovieRoute(val movieId: String)

@Serializable data class ShowRoute(val showId: String)

@Serializable data class EpisodeRoute(val episodeId: String)

@Serializable data class SeasonRoute(val seasonId: String)

@Serializable data class PersonRoute(val personId: String)

@Serializable data class SettingsRoute(val indexes: IntArray)

/**
 * MainActivity extra（W2-T13 / 需求 #2）：从播放页「全部播放设置 →」跳到设置页时携带的分类路径首项 （设置页分类的 `nameStringResource`）；0
 * / 缺省表示无请求。
 */
const val EXTRA_OPEN_SETTINGS_CATEGORY = "com.zhangwenkang.cinefin.extra.OPEN_SETTINGS_CATEGORY"

@Serializable data class SettingsFileEditRoute(val filePath: String)

@Serializable data object AboutRoute

data class TabBarItem(
    @param:StringRes val title: Int,
    @param:DrawableRes val icon: Int,
    val route: Any,
    val enabled: Boolean = true,
)

val homeTab =
    TabBarItem(title = CoreR.string.title_home, icon = CoreR.drawable.ic_home, route = HomeRoute)
val mediaTab =
    TabBarItem(
        title = CoreR.string.title_media,
        icon = CoreR.drawable.ic_library,
        route = MediaRoute,
    )
val downloadsTab =
    TabBarItem(
        title = CoreR.string.title_download,
        icon = CoreR.drawable.ic_download,
        route = DownloadsRoute(),
    )

@Composable
fun NavigationRoot(
    navController: NavHostController,
    hasServers: Boolean,
    hasCurrentServer: Boolean,
    hasCurrentUser: Boolean,
    /** W5-T1 返修：主界面已解析好的 App 主题结论（音乐域跟随全局四变体）。默认值只服务预览 / 测试。 */
    appTheme: AppThemePresentation =
        AppThemePresentation(CinefinThemes.AURORA, darkTheme = true, dynamicColor = false),
    /** W68：锁屏 / 通知点击音乐条目的请求——导航到音乐 Tab 并展开全屏播放覆盖层。 */
    openMusicNowPlayingRequest: Boolean = false,
    /** 请求已消费回调（MainActivity 清标记，避免重组时重复触发）。 */
    onOpenMusicNowPlayingHandled: () -> Unit = {},
) {
    val isOfflineMode = LocalOfflineMode.current
    val offlineModeViewModel: OfflineModeViewModel = hiltViewModel()
    // 音乐域与全局主题同源：同一份结论传给音乐页，不在模块内自建映射
    val musicTheme =
        remember(appTheme) {
            MusicDomainTheme(
                themeId = appTheme.themeId,
                darkTheme = appTheme.darkTheme,
                dynamicColor = appTheme.dynamicColor,
            )
        }

    // W36 导航门控（纯函数见 OfflineNavigation.kt，单测覆盖）：离线模式优先落离线首页。
    // 只在首次组合时决定：之后进入 / 退出离线模式由显式导航与页面内容分流处理，避免切换时重建导航图。
    val startDestination = remember {
        when (
            resolveStartDestinationKind(
                isOfflineMode = isOfflineMode,
                hasServers = hasServers,
                hasCurrentServer = hasCurrentServer,
                hasCurrentUser = hasCurrentUser,
            )
        ) {
            StartDestinationKind.OFFLINE_HOME,
            StartDestinationKind.HOME -> HomeRoute
            StartDestinationKind.USERS -> UsersRoute
            StartDestinationKind.SERVERS -> ServersRoute
            StartDestinationKind.WELCOME -> WelcomeRoute
        }
    }

    /** W36：欢迎 / 服务器 / 用户 / 登录页的「离线模式」入口——不依赖任何服务器会话，直接进离线首页。 */
    val enterOfflineMode: () -> Unit = {
        offlineModeViewModel.enterOfflineMode()
        navController.safeNavigate(HomeRoute) {
            popUpTo(0)
            launchSingleTop = true
        }
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()

    // W56：「顶层图标统一回对应主页」——音乐全屏播放 / 歌词页 / 专辑等详情都在音乐页内（不在导航栈里），
    // 点顶层「音乐」图标时用递增信号让它们收起；音乐页把「页内二级层是否打开」回报回来，用于区分
    // 「已在主页（不重复导航 / 只收二级层）」与「在二级页 / 其它入口（走既有顶层导航）」。
    var musicOverlayReselectSignal by remember { mutableIntStateOf(0) }
    var musicInnerPageOpen by remember { mutableStateOf(false) }
    // W3-T18 · §4.5：全屏播放页打开时隐藏 App 底栏 / 侧轨（音乐页回报，返回即恢复）。
    var musicFullscreenPlayerOpen by remember { mutableStateOf(false) }

    val currentDestination = navBackStackEntry?.destination
    // 主导航：手机底部 4 tab / 平板侧轨；抽屉继续承载全量入口（库列表 / 控制台 / 服务器）
    val drawerState = rememberCinefinDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    // 顶层页面允许手势拉出抽屉；详情页等保留全宽与返回手势。
    // 统一目的地（D18）：凡是侧柜（底部 Tab / 侧轨 / 抽屉）里能点到的目标都按顶层页面处理——
    // 手机选择后关闭抽屉，平板切换内容区、侧轨常驻，不再出现"某些条目把侧轨顶掉"。
    // 控制台 / 媒体资料管理器也在这份列表里，但只对管理员可见（W5-R3I）。
    // 带参路由（Library / Settings / Console）的 destination.route 是「类名 + 参数模板」，
    // 不能用 ::class.qualifiedName 比较（踩坑 28）；统一用 isRoute 按序列化器哈希匹配。
    // 控制台 / 元数据管理器**不在**这份集合里（W6-R6N，用户反馈 2）：这两个页面只保留控制台
    // 自己的侧栏，app 侧轨 / 底部 Tab 与边缘抽屉手势都要让位给 WebView。
    val fullscreenMusicPlayerOpen =
        musicFullscreenPlayerOpen &&
            (currentDestination.isRoute<MusicModeRoute>() ||
                currentDestination.isRoute<MusicItemRoute>())
    val mainNavigationPage =
        when {
            currentDestination.isRoute<HomeRoute>() -> MainNavigationPage.Home
            currentDestination.isRoute<VideoRoute>() -> MainNavigationPage.Video
            currentDestination.isRoute<MusicModeRoute>() -> MainNavigationPage.Music
            currentDestination.isRoute<BookshelfRoute>() -> MainNavigationPage.Bookshelf
            else -> MainNavigationPage.Independent
        }
    val showNavigation =
        mainNavigationVisible(
            page = mainNavigationPage,
            fullscreenMusicPlayerOpen = fullscreenMusicPlayerOpen,
        ) && (mainNavigationPage != MainNavigationPage.Music || !musicInnerPageOpen)
    val context = LocalContext.current
    val settingsRoute = remember {
        SettingsRoute(indexes = intArrayOf(CoreR.string.title_settings))
    }

    val drawerViewModel: DrawerViewModel = hiltViewModel()
    val drawerData by drawerViewModel.state.collectAsStateWithLifecycle()

    // W51：下载入口角标 = 活动任务数（下载中 + 排队 + 暂停，0 隐藏）；前台可见期间只读快照。
    val downloadBadgeViewModel: DownloadBadgeViewModel = hiltViewModel()
    val downloadActiveCount by downloadBadgeViewModel.activeCount.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                downloadBadgeViewModel.refresh()
                delay(DownloadBadgePollIntervalMs)
            }
        }
    }
    // 抽屉数据要在冷启动就绪：书架 Tab 的跳转与选中态都读这份库列表（只在打开抽屉时加载会让
    // 冷启动点「书架」拿到空列表）。打开抽屉时再刷新一次，保证服务器端新建的库能及时出现。
    // 离线下 / 切回在线时库列表要跟着刷新（W6-R6N：离线开关不再重启 Activity）。
    LaunchedEffect(isOfflineMode) { drawerViewModel.load() }
    LaunchedEffect(drawerState.isOpen) {
        if (drawerState.isOpen) {
            drawerViewModel.load()
        }
    }
    // W53B：本地库不属于服务器数据——导航变化（进出本地库详情 / 媒体库页新建后离开）时只读刷新一次本地库行，
    // 让侧轨 / 抽屉的「本地媒体库」子分组跟着建立 / 删除 /「在媒体库显示」开关变化。
    // W73 #16：同一时机顺手刷新服务器库行（仓库元数据缓存 TTL 去重），侧栏与媒体页 / 视频页保持同一集合。
    LaunchedEffect(navBackStackEntry) {
        drawerViewModel.refreshLocalLibraries()
        drawerViewModel.refreshServerLibraries()
        // W75 #2：账号切换（同进程内）后重新判定管理员能力——「控制台 / 资料管理」首开抽屉即在。
        drawerViewModel.refreshAccount()
    }

    // 形态分级（§4.4）：Compact 底部 tab；Medium 起侧轨（W70 起 ≥600dp 默认展开）
    val windowSizeClass = currentWindowAdaptiveInfo().windowSizeClass
    val compactNavigation =
        !windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
    val qaSemantics =
        localLibraryQaSemantics(
            isPadRail = !compactNavigation,
            isDebugBuild = BuildConfig.DEBUG,
        )
    // W65（用户 2026-10-04 拍板，全部按推荐）：侧栏宽度自适应——屏宽取窗口配置（旋转 / 分屏即时生效），
    // 宽度计算是纯函数（NavigationIa.kt + 单测）：侧轨展开 clamp(30%, 200, 240)dp、手机抽屉 clamp(55%, 208, 280)dp；
    // 折叠轨恒定 72dp。
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    // W70（用户 2026-10-04 复验「平板侧柜看不到本地媒体库」）：W46 起平板导航本就「走常显侧轨」，
    // 但默认展开值一直挂在 1200dp——Pad 5（711dp）开机即折叠 72dp，库列表（含「本地媒体库」子分组）
    // 完全不可见。改为平板（≥600dp）默认展开、保留手动折叠；手机（<600dp）形态不受影响。
    val railDefaultExpanded = railDefaultExpandedFor(screenWidthDp)
    var railExpanded by
        rememberSaveable(railDefaultExpanded) { mutableStateOf(railDefaultExpanded) }
    val adaptiveRailWidthDp = railExpandedWidthDp(screenWidthDp)
    val adaptiveDrawerWidthDp = drawerWidthDp(screenWidthDp)
    val drawerLabelWidthDp = drawerLibraryLabelWidthDp(adaptiveDrawerWidthDp)
    // 「媒体库」二级分组默认**收起**（W8-R3 用户反馈 4，覆盖 W7-R3 的默认展开）：抽屉与侧轨共用，
    // 展开后才显示服务器的库列表——先给出「首页 / 音乐 / 书架 / 媒体库」四条一级入口。
    var mediaGroupExpanded by rememberSaveable { mutableStateOf(MEDIA_GROUP_DEFAULT_EXPANDED) }

    LaunchedEffect(showNavigation) {
        // 控制台类页面不渲染侧柜（D22 ②），抽屉在这里让位；手机 Compact 自 W7-R3 起恢复抽屉，不再收回。
        if (!showNavigation && drawerState.isOpen) {
            drawerState.close()
        }
    }
    LaunchedEffect(compactNavigation) {
        // 跨窗口形态时先收起旧覆盖层。
        if (!compactNavigation && drawerState.isOpen) {
            drawerState.close()
        }
    }

    // 离线首帧不能等待 drawerViewModel.load() 异步清空；服务器库在这里同步按来源过滤。
    val navigationLibraries = visibleServerLibraries(drawerData.libraries, isOfflineMode)
    val booksLibrary = navigationLibraries.firstOrNull { it.type == CollectionType.Books }
    val currentLibrary =
        if (currentDestination.isRoute<LibraryRoute>()) {
            runCatching { navBackStackEntry?.toRoute<LibraryRoute>() }.getOrNull()
        } else {
            null
        }
    // W53B：本地库详情（侧栏「本地媒体库」子项 / 媒体库页本地库卡的共同落点）——侧栏子项按它高亮。
    val currentLocalLibraryId =
        if (currentDestination.isRoute<LocalLibraryRoute>()) {
            runCatching { navBackStackEntry?.toRoute<LocalLibraryRoute>() }.getOrNull()?.libraryId
        } else {
            null
        }
    // 临时库视图（W53 追加）：侧栏点服务器媒体库 → 模式页直显该库；选中态按 kind 落到对应入口。
    val temporaryLibrary =
        if (currentDestination.isRoute<TemporaryLibraryRoute>()) {
            runCatching { navBackStackEntry?.toRoute<TemporaryLibraryRoute>() }.getOrNull()
        } else {
            null
        }
    // 控制台 / 媒体资料管理器共用 ConsoleRoute 目的地，选中态要靠 path 参数区分（否则两条入口
    // 会同时高亮，见踩坑 28 的同类问题）。
    val consolePath =
        if (currentDestination.isRoute<ConsoleRoute>()) {
            runCatching { navBackStackEntry?.toRoute<ConsoleRoute>() }.getOrNull()?.path
        } else {
            null
        }

    val homeSelected = currentDestination.isRoute<HomeRoute>()
    val videoSelected =
        currentDestination.isRoute<VideoRoute>() ||
            temporaryLibrary?.kind == TemporaryLibraryKind.Video
    val musicSelected =
        currentDestination.isRoute<MusicModeRoute>() ||
            currentDestination.isRoute<MusicItemRoute>() ||
            temporaryLibrary?.kind == TemporaryLibraryKind.Music
    val mediaSelected = currentDestination.isRoute<MediaRoute>()
    val downloadsSelected = currentDestination.isRoute<DownloadsRoute>()
    val settingsSelected = currentDestination.isRoute<SettingsRoute>()
    val booksSelected =
        currentDestination.isRoute<BookshelfRoute>() ||
            (booksLibrary != null && currentLibrary?.libraryId == booksLibrary.id.toString()) ||
            temporaryLibrary?.kind == TemporaryLibraryKind.Books
    val favoritesSelected = currentDestination.isRoute<FavoritesRoute>()

    // 四主页面的顶栏按钮在手机和平板上打开同一抽屉。
    val openPrimaryDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val openDrawer = openPrimaryDrawer.takeIf { compactNavigation }
    val closeDrawer: () -> Unit = { scope.launch { drawerState.close() } }
    // 顶层入口（底栏 / 侧轨 / 抽屉）：**落点 = 该入口的根页**（W53 Bug A 修复）。
    // `saveState + restoreState` 会按目的地 id 把「离开时整栈」恢复回来（例如 视频 → 某个库内容页），
    // 用户点底栏「视频」时会停在库内容页，看着像"切不回来"；这里恢复后统一把根页之上的子页面弹掉——
    // 根页自身的滚动 / 状态仍由 saveState 保留（踩坑 30 的结论不变）。
    // W56（用户 2026-10-04 拍板）：已在入口主页时停在原地（不重复导航、不闪烁）；音乐主页的
    // 全屏播放 / 歌词页是页面内覆盖层，用 [musicOverlayReselectSignal] 让它收起。
    val navigateTopLevel: (Any) -> Unit = { route ->
        closeDrawer()
        val isOnEntryHome =
            when (route) {
                HomeRoute -> currentDestination.isRoute<HomeRoute>()
                VideoRoute -> currentDestination.isRoute<VideoRoute>()
                MediaRoute -> currentDestination.isRoute<MediaRoute>()
                MusicModeRoute -> currentDestination.isRoute<MusicModeRoute>()
                BookshelfRoute -> currentDestination.isRoute<BookshelfRoute>()
                FavoritesRoute -> currentDestination.isRoute<FavoritesRoute>()
                is DownloadsRoute ->
                    currentDestination.isRoute<DownloadsRoute>() &&
                        downloadsTopLevelEntryIsHome(
                            current =
                                runCatching { navBackStackEntry?.toRoute<DownloadsRoute>() }
                                    .getOrNull(),
                            target = route,
                        )
                // 设置子页 = 同一目的地的不同参数（indexes），只有根参数才算「已在主页」。
                is SettingsRoute ->
                    currentDestination.isRoute<SettingsRoute>() &&
                        runCatching { navBackStackEntry?.toRoute<SettingsRoute>() }
                            .getOrNull()
                            ?.indexes
                            ?.toList() == route.indexes.toList()
                else -> false
            }
        when (
            topLevelTapAction(
                isOnEntryHome = isOnEntryHome,
                hasInPageOverlay = route == MusicModeRoute && musicInnerPageOpen,
            )
        ) {
            TopLevelTapAction.Stay -> Unit
            TopLevelTapAction.CollapseOverlay -> musicOverlayReselectSignal++
            TopLevelTapAction.Navigate -> {
                // 从二级页 / 其它入口回音乐主页时，恢复出来的覆盖层同样收起（回主页 = 关闭覆盖层）。
                if (route == MusicModeRoute) {
                    musicOverlayReselectSignal++
                }
                navController.safeNavigate(route) {
                    popUpTo(navController.graph.startDestinationId) { saveState = true }
                    launchSingleTop = true
                    // 下载页的参数就是一次命令；普通入口不得恢复上次 FAILED / requestId。
                    restoreState = route !is DownloadsRoute
                }
                // 带子页面（库内容 / 专辑详情等）时弹回根页；已在根页的情况上面已提前返回。
                navController.popBackStack(route, inclusive = false)
            }
        }
    }

    // W82 #30：全页搜索改为独立目的地。入口页原样留在返回栈，关闭 / 系统返回 = pop 回入口页；
    // 搜索结果详情压在搜索之上，返回先回搜索结果（查询与结果由 SearchRoute 的 ViewModel 保留）。
    // 不 popUpTo / 不 saveState-restore，避免首页 / 跨 Tab / 详情入口被重写成媒体库路径。
    val openSearch: (SearchScope) -> Unit = { scope ->
        navController.safeNavigate(searchRoute(scope)) { launchSingleTop = true }
    }
    val openLibrarySearch: (String, String, CollectionType) -> Unit = { id, name, type ->
        navController.safeNavigate(librarySearchRoute(id, name, type)) { launchSingleTop = true }
    }
    val openHomeSearch = { openSearch(defaultSearchScope(SearchEntry.HOME)) }
    val openVideoSearch = { openSearch(defaultSearchScope(SearchEntry.VIDEO)) }
    val openMediaSearch = { openSearch(defaultSearchScope(SearchEntry.MEDIA)) }
    val openMusicSearch = { openSearch(defaultSearchScope(SearchEntry.MUSIC)) }
    val openBooksSearch = { openSearch(defaultSearchScope(SearchEntry.BOOKS)) }

    // W68：锁屏 / 通知点击音乐条目（MediaSession sessionActivity / 通知内容 Intent）→ 音乐 Tab + 全屏播放覆盖层。
    // 与 W52 下载通知同模式：NavHost 尚未组合时 currentBackStackEntry 为 null，等它就绪后再导航（冷启动路径）。
    var musicOpenNowPlayingSignal by remember { mutableIntStateOf(0) }
    LaunchedEffect(openMusicNowPlayingRequest) {
        if (!openMusicNowPlayingRequest) return@LaunchedEffect
        snapshotFlow { navController.currentBackStackEntry }.filterNotNull().first()
        navigateTopLevel(MusicModeRoute)
        musicOpenNowPlayingSignal++
        onOpenMusicNowPlayingHandled()
    }

    // 控制台两类入口不能用统一入口的 saveState / restoreState：popUpTo(saveState) + restoreState 是按
    // 目的地 id 恢复保存的条目，而两个入口共用 ConsoleRoute 目的地 id——点「媒体资料管理器」会把上一次
    // 保存的 `/dashboard` 条目恢复出来（args 被覆盖，见踩坑 30）。这里按 path 重新建条目。
    val navigateConsole: (String) -> Unit = { path ->
        closeDrawer()
        navController.safeNavigate(ConsoleRoute(path)) {
            popUpTo(navController.graph.startDestinationId)
            launchSingleTop = true
        }
    }
    val openLibrary: (FindroidCollection) -> Unit = { library ->
        closeDrawer()
        // W53 Bug B2：库入口是「同一目的地 + 不同参数」（书籍 / 书籍3、音乐 / 音乐测试），不能走统一入口的
        // saveState / restoreState——按目的地 id 恢复旧条目会把新参数顶掉（踩坑 30 同类），真机表现为
        // 「点 书籍3 页面仍是 书籍」。这里 popUpTo(start) 不回存、不恢复，保证按点击的库新建条目。
        navController.safeNavigate(
            libraryEntryRoute(
                libraryId = library.id.toString(),
                libraryName = library.name,
                libraryType = library.type,
            )
        ) {
            popUpTo(navController.graph.startDestinationId)
            launchSingleTop = true
        }
    }
    // W53B：侧栏「本地媒体库」子分组点一行 → 该本地库详情（既有 LocalLibraryRoute，与媒体库页本地库卡同落点）。
    // 本地库详情是独立目的地（不在模式页里做临时覆盖），返回键 / 切其它入口都自然回到各自默认页面。
    val openLocalLibrary: (SidebarLocalLibrary) -> Unit = { library ->
        closeDrawer()
        // launchSingleTop：已在同一个本地库详情时再点（平板侧轨常显）不重复入栈。
        navController.safeNavigate(LocalLibraryRoute(library.id)) { launchSingleTop = true }
    }
    // 离线视频唯一落点：底栏 Video（经 VideoRoute）、恢复的 VideoRoute 与临时视频库都复用 D21 目录。
    val offlineVideoDirectory: @Composable ((() -> Unit)?) -> Unit = { onOpenDrawer ->
        OfflineLibraryScreen(
            onOpenDrawer = onOpenDrawer,
            onPlayVideo = { itemId, isEpisode ->
                val intent = Intent(context, PlayerActivity::class.java)
                intent.putExtra("itemId", itemId.toString())
                intent.putExtra(
                    "itemKind",
                    if (isEpisode) BaseItemKind.EPISODE.serialName
                    else BaseItemKind.MOVIE.serialName,
                )
                context.startActivity(intent)
            },
            onOpenBook = { itemId, title ->
                openReader(context = context, itemId = itemId.toString(), title = title)
            },
            onOpenLocalLibrary = { libraryId ->
                navController.safeNavigate(LocalLibraryRoute(libraryId))
            },
            onLocalLibrariesChanged = drawerViewModel::refreshLocalLibraries,
        )
    }
    // 临时库视图（W53 追加）：返回键 / 「返回默认 ×」= 回到该模式页的**默认库**（入口根页）——
    // 用「导航到默认入口 + popUpTo 临时条目 inclusive」替换当前条目，再按一次返回才会离开页面。
    val exitTemporaryLibrary: (Any) -> Unit = { defaultRoute ->
        navController.safeNavigate(defaultRoute) {
            popUpTo<TemporaryLibraryRoute> { inclusive = true }
            launchSingleTop = true
        }
    }

    fun chromeItem(
        @DrawableRes res: Int,
        label: String,
        neutral: Boolean = false,
        badge: (@Composable () -> Unit)? = null,
    ) = CinefinNavItem(label = label, neutral = neutral, icon = navIcon(res), badge = badge)

    val sidebarVisibility = drawerData.sidebarVisibility
    // 「服务器上实际存在什么库」的唯一来源是抽屉数据里的库列表；库列表未就绪时入口保持可见，
    // 由页面自己显示空态——避免把网络故障误判成「服务器没有音乐库 / 书籍库」（见 NavigationIa.kt）。
    val navKeys =
        navEntryKeys(
            isAdministrator = drawerData.isAdministrator,
            librariesLoaded = navigationLibraries.isNotEmpty(),
            // W73 #16：与视频页 `pickVideoLibraries` 同口径（movies / tvshows / homevideos / 混合）。
            hasVideoLibrary = pickVideoLibraries(navigationLibraries).isNotEmpty(),
            hasMusicLibrary = navigationLibraries.any { it.type == CollectionType.Music },
            hasBooksLibrary = navigationLibraries.any { it.type == CollectionType.Books },
        )
    val consoleSpecByPath = consoleEntrySpecs(drawerData.isAdministrator).associateBy { it.path }

    // W51：下载角标（活动任务数 > 0 才渲染；99+ 收敛在组件内）。
    val downloadBadge: (@Composable () -> Unit)? =
        if (downloadActiveCount > 0) {
            {
                CinefinCountBadge(
                    count = downloadActiveCount,
                    contentDescription =
                        stringResource(CoreR.string.download_active_badge, downloadActiveCount),
                )
            }
        } else {
            null
        }

    // 顶层 IA（W6-R6N）：首页 / 媒体库 / 音乐 / 书架 /（管理员：服务器控制台 / 元数据管理器）/ 客户端设置。
    // 「媒体库」是二级分组，子项 = 服务器实际返回的全部库（同名多库按服务器顺序逐条列出）。
    val chromeDestinations = navKeys.mapNotNull { key ->
        when (key) {
            NavEntryKey.Home ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_home,
                            stringResource(CoreR.string.title_home),
                            neutral = true,
                        ),
                    selected = homeSelected,
                    bottom = true,
                ) {
                    navigateTopLevel(HomeRoute)
                }
            NavEntryKey.Video ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_film,
                            stringResource(CoreR.string.title_video),
                        ),
                    selected = videoSelected,
                    bottom = true,
                ) {
                    navigateTopLevel(VideoRoute)
                }
            NavEntryKey.Media ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_library,
                            stringResource(CoreR.string.title_media),
                        ),
                    selected = mediaSelected,
                    bottom = true,
                ) {
                    navigateTopLevel(MediaRoute)
                }
            NavEntryKey.Music ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_music,
                            stringResource(CoreR.string.title_music),
                        ),
                    selected = musicSelected,
                    bottom = true,
                ) {
                    navigateTopLevel(MusicModeRoute)
                }
            NavEntryKey.Bookshelf ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_book,
                            stringResource(CoreR.string.title_book_shelf),
                        ),
                    selected = booksSelected,
                    bottom = true,
                ) {
                    // 书架 = 独立目的地：页面自己解析书籍库，没有书库时显示空态，
                    // 不再依赖抽屉数据是否加载完、也不会回退到媒体库总览。
                    navigateTopLevel(BookshelfRoute)
                }
            NavEntryKey.Favorites ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_bookmark,
                            stringResource(CoreR.string.title_my_favorites),
                        ),
                    selected = favoritesSelected,
                    bottom = false,
                ) {
                    // W60b：侧栏一级「我的收藏」（跨库汇总，不占手机底部 Tab）。
                    navigateTopLevel(FavoritesRoute)
                }
            NavEntryKey.Downloads ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_download,
                            stringResource(CoreR.string.title_download),
                            badge = downloadBadge,
                        ),
                    selected = downloadsSelected,
                    bottom = false,
                ) {
                    navigateTopLevel(DownloadsRoute())
                }
            NavEntryKey.Console,
            NavEntryKey.Metadata -> {
                // 控制台 / 媒体资料管理器（W5-R3I）：只对管理员展示、不进手机底部 Tab，
                // 两类入口共用 ConsoleRoute，选中态按 path 判定。
                val path =
                    if (key == NavEntryKey.Metadata) ConsolePathMetadata else ConsolePathDashboard
                val spec = consoleSpecByPath[path] ?: return@mapNotNull null
                ChromeDestination(
                    key = key,
                    item = chromeItem(spec.iconRes, stringResource(spec.titleRes)),
                    selected = consoleEntrySelected(consolePath, spec.path),
                    bottom = false,
                ) {
                    navigateConsole(spec.path)
                }
            }
            NavEntryKey.Settings ->
                ChromeDestination(
                    key = key,
                    item =
                        chromeItem(
                            CoreR.drawable.ic_settings,
                            stringResource(CoreR.string.title_settings),
                            neutral = true,
                        ),
                    selected = settingsSelected,
                    bottom = false,
                ) {
                    navigateTopLevel(settingsRoute)
                }
        }
    }
    val chromeByKey = chromeDestinations.associateBy { it.key }
    // 手机底部 Tab 固定顺序（W53 用户 2026-10-03 确认）：首页 / 视频 / 音乐 / 书架；
    // 「媒体库」移出底栏，仍保留在侧栏 / 抽屉。顺序与侧轨排序解耦（bottomNavKeys 单一来源）。
    val bottomItems = bottomNavKeys.mapNotNull { chromeByKey[it] }
    // 侧栏 = 同一份列表按「客户端设置 → 侧栏显示」过滤（客户端设置常驻，见 NavigationIa.kt）。
    val railKeys = visibleRailKeys(navKeys, sidebarVisibility)
    val railDestinations = railKeys.mapNotNull { chromeByKey[it] }
    // W42：分组之间的空隙 / 细分隔线，以及固定在底部的「客户端设置」区。
    val railBreaks = railGroupBreaks(railKeys)
    val railPinnedTail = if (railKeys.lastOrNull() == NavEntryKey.Settings) 1 else 0

    // 抽屉按「浏览 / 我的内容 / 应用与服务」组织；服务器库与本地库入口挂在「媒体库」行下，默认收起。
    // 行尾箭头独立控制展开，整行只负责进入媒体库总览；拍平索引与动作列表保持同源。
    val hasMediaChildren =
        navigationLibraries.isNotEmpty() || drawerData.localLibraries.isNotEmpty()
    val libraryChildrenVisible = mediaGroupExpanded && hasMediaChildren
    val drawerDestinationByKey = railDestinations.associateBy { it.key }
    val drawerKeysBySection =
        railDestinations.map { it.key }.groupBy { key -> drawerSectionOf(key) }
    val drawerEntryOrder =
        linkedMapOf(
            DrawerSection.Browse to drawerKeysBySection[DrawerSection.Browse].orEmpty(),
            DrawerSection.MyContent to drawerKeysBySection[DrawerSection.MyContent].orEmpty(),
            DrawerSection.AppsAndServices to
                drawerKeysBySection[DrawerSection.AppsAndServices].orEmpty(),
        )
    val drawerEntries: List<DrawerEntry> = buildList {
        for ((section, keys) in drawerEntryOrder) {
            for (key in keys) {
                val destination = drawerDestinationByKey[key] ?: continue
                add(
                    DrawerEntry(
                        item = destination.item,
                        selected = destination.selected,
                        onClick = destination.onClick,
                        section = section,
                    )
                )
                if (key != NavEntryKey.Media || !hasMediaChildren) continue

                val parentIndex = lastIndex
                this[parentIndex] =
                    this[parentIndex].copy(
                        item =
                            CinefinNavItem(
                                label = destination.item.label,
                                neutral = destination.item.neutral,
                                icon = destination.item.icon,
                                trailing = {
                                    Box(
                                        modifier =
                                            Modifier.size(44.dp)
                                                .clip(CinefinShapes.Button)
                                                .clickable {
                                                    mediaGroupExpanded = !mediaGroupExpanded
                                                },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter =
                                                painterResource(
                                                    if (mediaGroupExpanded) {
                                                        CoreR.drawable.ic_chevron_up
                                                    } else {
                                                        CoreR.drawable.ic_chevron_down
                                                    }
                                                ),
                                            contentDescription =
                                                stringResource(
                                                    if (mediaGroupExpanded) {
                                                        CoreR.string.nav_collapse
                                                    } else {
                                                        CoreR.string.nav_expand
                                                    }
                                                ),
                                            tint = LocalCinefinColors.current.onSurfaceFaint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                },
                            )
                    )

                if (!libraryChildrenVisible) continue

                for (library in navigationLibraries) {
                    add(
                        DrawerEntry(
                            item =
                                CinefinNavItem(
                                    label = library.name,
                                    icon = navIcon(libraryIconRes(library.type)),
                                    nested = true,
                                    trailing =
                                        adaptiveLibraryCountTrailing(
                                            name = library.name,
                                            count = library.itemCount,
                                            labelWidthDp = drawerLabelWidthDp,
                                        ),
                                ),
                            selected = currentLibrary?.libraryId == library.id.toString(),
                            onClick = { openLibrary(library) },
                            section = section,
                        )
                    )
                }
                for (library in drawerData.localLibraries) {
                    add(
                        DrawerEntry(
                            item =
                                CinefinNavItem(
                                    label = library.name,
                                    icon = navIcon(library.type.iconRes()),
                                    nested = true,
                                    trailing =
                                        adaptiveLibraryCountTrailing(
                                            name = library.name,
                                            count = library.itemCount,
                                            labelWidthDp = drawerLabelWidthDp,
                                        ),
                                ),
                            selected = currentLocalLibraryId == library.id,
                            onClick = { openLocalLibrary(library) },
                            section = section,
                        )
                    )
                }
            }
        }
    }
    val drawerSectionTitles =
        linkedMapOf(
            DrawerSection.Browse to stringResource(CoreR.string.drawer_section_browse),
            DrawerSection.MyContent to stringResource(CoreR.string.drawer_section_my_content),
            DrawerSection.AppsAndServices to
                stringResource(CoreR.string.drawer_section_apps_services),
        )
    val drawerGroups = drawerSectionTitles.mapNotNull { (section, title) ->
        val items = drawerEntries.filter { it.section == section }.map { it.item }
        items.takeIf { it.isNotEmpty() }?.let { CinefinDrawerGroup(title = title, items = it) }
    }
    val drawerSelectedIndex = drawerEntries.indexOfFirst { it.selected }

    // W3-T1 导航动效定稿：120ms opacity + 8dp 位移；Reduce Motion 时退化为 ≤50ms 淡入、无位移。
    // NavHost 的 slide 由 EnterTransition 内部用 graphicsLayer/IntOffset 完成，不改尺寸、不触发布局重排。
    val reduceMotion = rememberReduceMotionEnabled()
    val navTransitionMillis =
        if (reduceMotion) CinefinNavigationMotion.ReducedMotionMillis
        else CinefinNavigationMotion.PageTransitionMillis
    val navTranslatePx =
        if (reduceMotion) 0
        else with(LocalDensity.current) { CinefinNavigationMotion.PageTransitionOffset.roundToPx() }
    val host: @Composable () -> Unit = {
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                fadeIn(animationSpec = tween(navTransitionMillis)) +
                    slideIntoContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.Start,
                        animationSpec = tween(navTransitionMillis),
                        initialOffset = { navTranslatePx },
                    )
            },
            exitTransition = { fadeOut(animationSpec = tween(navTransitionMillis)) },
            popEnterTransition = { fadeIn(animationSpec = tween(navTransitionMillis)) },
            popExitTransition = {
                fadeOut(animationSpec = tween(navTransitionMillis)) +
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(navTransitionMillis),
                        targetOffset = { navTranslatePx },
                    )
            },
            predictivePopEnterTransition = { fadeIn(animationSpec = tween(navTransitionMillis)) },
            predictivePopExitTransition = {
                fadeOut(animationSpec = tween(navTransitionMillis)) +
                    slideOutOfContainer(
                        towards = AnimatedContentTransitionScope.SlideDirection.End,
                        animationSpec = tween(navTransitionMillis),
                        targetOffset = { navTranslatePx },
                    )
            },
        ) {
            composable<WelcomeRoute> {
                WelcomeScreen(
                    onContinueClick = { navController.safeNavigate(ServersRoute) },
                    onOfflineClick = enterOfflineMode,
                )
            }
            composable<ServersRoute> {
                ServersScreen(
                    navigateToUsers = { navController.safeNavigate(UsersRoute) },
                    navigateToAddresses = { serverId ->
                        navController.safeNavigate(ServerAddressesRoute(serverId))
                    },
                    onAddClick = { navController.safeNavigate(AddServerRoute) },
                    onBackClick = { navController.safePopBackStack() },
                    showBack = navController.previousBackStackEntry != null,
                    onOfflineClick = enterOfflineMode,
                )
            }
            composable<AddServerRoute> {
                AddServerScreen(
                    onSuccess = { navController.safeNavigate(UsersRoute) },
                    onBackClick = { navController.safePopBackStack() },
                )
            }
            composable<ServerAddressesRoute> { backStackEntry ->
                val route: ServerAddressesRoute = backStackEntry.toRoute()

                ServerAddressesScreen(
                    serverId = route.serverId,
                    navigateBack = { navController.safePopBackStack() },
                )
            }
            composable<UsersRoute> {
                UsersScreen(
                    navigateToHome = { navigateHomeAfterAuthentication(navController) },
                    onChangeServerClick = {
                        navController.safeNavigate(ServersRoute) {
                            popUpTo(ServersRoute) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onAddClick = { navController.safeNavigate(LoginRoute()) },
                    onBackClick = { navController.safePopBackStack() },
                    onPublicUserClick = { _ ->
                        // W85：登录页不预选任何用户；公开用户列表只负责进入登录。
                        navController.safeNavigate(LoginRoute())
                    },
                    onSavedUserReLoginClick = { username ->
                        navController.safeNavigate(LoginRoute(username = username))
                    },
                    showBack = navController.previousBackStackEntry != null,
                    onOfflineClick = enterOfflineMode,
                )
            }
            composable<LoginRoute> { backStackEntry ->
                LoginScreen(
                    prefilledUsername = backStackEntry.toRoute<LoginRoute>().username,
                    onSuccess = {
                        // W36：登录成功自动退出离线模式，回到在线首页。
                        offlineModeViewModel.exitOfflineMode()
                        navigateHomeAfterAuthentication(navController)
                    },
                    onChangeServerClick = {
                        navController.safeNavigate(ServersRoute) {
                            popUpTo(ServersRoute) { inclusive = false }
                            launchSingleTop = true
                        }
                    },
                    onBackClick = { navController.safePopBackStack() },
                    onOfflineClick = enterOfflineMode,
                )
            }
            composable<HomeRoute> {
                if (isOfflineMode) {
                    // W36 离线首页：已下载内容入口 + 空态 + 网络恢复提示（W37 本地文件库入口占位）。
                    OfflineHomeScreen(
                        onOpenDrawer = openPrimaryDrawer,
                        onOpenVideos = { navigateTopLevel(MediaRoute) },
                        onOpenMusic = { navigateTopLevel(MusicModeRoute) },
                        onOpenBooks = { navigateTopLevel(BookshelfRoute) },
                        onExitOffline =
                            if (hasCurrentUser) {
                                { offlineModeViewModel.exitOfflineMode() }
                            } else {
                                null
                            },
                        onOpenLogin =
                            if (hasServers) {
                                {
                                    navController.safeNavigate(UsersRoute) {
                                        launchSingleTop = true
                                    }
                                }
                            } else {
                                null
                            },
                    )
                } else {
                    HomeScreen(
                        onOpenDrawer = openPrimaryDrawer,
                        onSearchClick = openHomeSearch,
                        onItemClick = { item ->
                            navigateToItem(
                                navController = navController,
                                item = item,
                                context = context,
                            )
                        },
                        // W54-D 修 bug ①：首页「最新 · <库名>」的「全部」→ 该库内容页，
                        // 默认「最近添加」排序（不写偏好；用户改排序才会落全局键）。
                        onLibraryClick = { library ->
                            navController.safeNavigate(
                                homeViewAllRoute(
                                    libraryId = library.id.toString(),
                                    libraryName = library.name,
                                    libraryType = library.type,
                                )
                            ) {
                                popUpTo(navController.graph.startDestinationId)
                                launchSingleTop = true
                            }
                        },
                        onOpenLocalLibrary = { libraryId ->
                            navController.safeNavigate(LocalLibraryRoute(libraryId))
                        },
                    )
                }
            }
            composable<VideoRoute> {
                when (
                    resolveVideoLibrarySurface(
                        VideoEntryPoint.VideoRouteRestore,
                        isOfflineMode,
                    )
                ) {
                    VideoLibrarySurface.OfflineDownloads -> offlineVideoDirectory(openPrimaryDrawer)
                    // 视频模式页（W53）：影视域页面，条目点击复用统一详情分发。
                    VideoLibrarySurface.OnlineLibraries ->
                        VideoScreen(
                            onOpenDrawer = openPrimaryDrawer,
                            onItemClick = { item ->
                                navigateToItem(
                                    navController = navController,
                                    item = item,
                                    context = context,
                                )
                            },
                            onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                            onSearchClick = openVideoSearch,
                        )
                }
            }
            composable<MediaRoute> {
                if (isOfflineMode) {
                    // W36 离线媒体库：只展示已下载媒体，点条目直接走本地文件。
                    offlineVideoDirectory(openDrawer)
                } else {

                    MediaScreen(
                        onOpenDrawer = openDrawer,
                        onItemClick = { item ->
                            navigateToItem(
                                navController = navController,
                                item = item,
                                context = context,
                            )
                        },
                        onOpenLocalLibrary = { libraryId ->
                            navController.safeNavigate(LocalLibraryRoute(libraryId))
                        },
                        // W70：本地库新建 / 删除 / 开关后刷新侧栏「本地媒体库」子分组。
                        onLocalLibrariesChanged = drawerViewModel::refreshLocalLibraries,
                        onSearchClick = openMediaSearch,
                    )
                }
            }
            composable<SearchRoute> {
                SearchScreen(
                    onClose = { navController.safePopBackStack() },
                    onItemClick = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    onPlayLocalVideo = { itemId ->
                        val intent = Intent(context, PlayerActivity::class.java)
                        intent.putExtra("itemId", itemId.toString())
                        intent.putExtra("itemKind", BaseItemKind.MOVIE.serialName)
                        context.startActivity(intent)
                    },
                    onOpenLocalBook = { itemId, title, documentUri ->
                        openReader(
                            context = context,
                            itemId = itemId.toString(),
                            title = title,
                            localUri = documentUri,
                        )
                    },
                    onOpenMusic = { itemId, kind, title ->
                        navController.safeNavigate(
                            MusicItemRoute(
                                itemId = itemId.toString(),
                                kind = kind,
                                title = title,
                            )
                        )
                    },
                )
            }
            composable<LocalLibraryRoute> { backStackEntry ->
                val route: LocalLibraryRoute = backStackEntry.toRoute()
                Box(
                    modifier =
                        Modifier.fillMaxSize()
                            .localLibraryQaTestTag(qaSemantics?.localLibraryScreenTag)
                ) {
                    LocalLibraryDetailScreen(
                        libraryId = route.libraryId,
                        onBack = { navController.safePopBackStack() },
                        // W53B：库级设置（「在媒体库显示」开关 / 重命名 / 条目数）变化后刷新侧栏「本地媒体库」子分组。
                        onLocalLibrariesChanged = drawerViewModel::refreshLocalLibraries,
                        onPlayVideo = { itemId ->
                            val intent = Intent(context, PlayerActivity::class.java)
                            intent.putExtra("itemId", itemId.toString())
                            intent.putExtra("itemKind", BaseItemKind.MOVIE.serialName)
                            context.startActivity(intent)
                        },
                        onOpenBook = { itemId, title, documentUri ->
                            openReader(
                                context = context,
                                itemId = itemId.toString(),
                                title = title,
                                localUri = documentUri,
                            )
                        },
                        onMusicStarted = { navigateTopLevel(MusicModeRoute) },
                    )
                }
            }
            composable<BookshelfRoute> {
                if (isOfflineMode) {
                    // W36 离线书架：已下载书籍，点击直接进本机阅读器。
                    OfflineShelfScreen(
                        onOpenDrawer = openDrawer,
                        onOpenBook = { itemId, title ->
                            openReader(context = context, itemId = itemId.toString(), title = title)
                        },
                    )
                } else {
                    BookshelfScreen(
                        onOpenDrawer = openPrimaryDrawer,
                        onItemClick = { item ->
                            navigateToItem(
                                navController = navController,
                                item = item,
                                context = context,
                            )
                        },
                        navigateBack = { navController.safePopBackStack() },
                        onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                        onSearchClick = openBooksSearch,
                        // W6-T7：导入 EPUB / TXT → 本地阅读器（不拷贝源文件）。
                        onOpenLocalBook = { localUri, title ->
                            openLocalReader(context, localUri, title)
                        },
                    )
                }
            }
            composable<DownloadsRoute> { backStackEntry ->
                val route = backStackEntry.toRoute<DownloadsRoute>()

                DownloadsScreen(
                    onOpenDrawer = openDrawer,
                    onItemClick = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    onPlayMusicItemIds = { itemIds ->
                        itemIds.firstOrNull()?.let { first ->
                            navController.safeNavigate(
                                MusicItemRoute(
                                    itemId = first.toString(),
                                    queueItemIds = itemIds.joinToString(","),
                                )
                            )
                        }
                    },
                    initialTab = route.initialTab,
                    requestId = route.requestId,
                )
            }
            composable<MusicModeRoute> {
                MusicModeScreen(
                    theme = musicTheme,
                    onOpenDrawer = openPrimaryDrawer,
                    // W56：顶层「音乐」图标再点 = 回音乐主页（先收起全屏播放 / 歌词覆盖层，再退页内详情）。
                    reselectSignal = musicOverlayReselectSignal,
                    // W68：锁屏 / 通知点击音乐条目 → 直接展开全屏播放覆盖层（与点迷你条一致）。
                    openNowPlayingSignal = musicOpenNowPlayingSignal,
                    onInnerPageOpenChange = { musicInnerPageOpen = it },
                    onFullscreenPlayerOpenChange = { musicFullscreenPlayerOpen = it },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                    onSearchClick = openMusicSearch,
                )
            }
            composable<MusicItemRoute> { backStackEntry ->
                val route: MusicItemRoute = backStackEntry.toRoute()
                MusicModeScreen(
                    theme = musicTheme,
                    onOpenDrawer = openDrawer,
                    initialSongId = route.itemId,
                    initialItemKind = route.kind,
                    initialItemTitle = route.title,
                    initialQueueItemIds = route.queueItemIds,
                    // W1-T08：搜索结果打开的音乐页——详情层返回直接回搜索结果页（查询与结果由搜索页保留）。
                    onExitRoute = { navController.safePopBackStack() },
                    onFullscreenPlayerOpenChange = { musicFullscreenPlayerOpen = it },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                    onSearchClick = openMusicSearch,
                )
            }
            composable<TemporaryLibraryRoute> { backStackEntry ->
                // 临时库视图（W53 追加）：侧栏点服务器库 → 对应模式页直显该库；不写偏好。
                // 系统返回键回到该模式页的默认库。
                val route: TemporaryLibraryRoute = backStackEntry.toRoute()
                when (route.kind) {
                    TemporaryLibraryKind.Video ->
                        when (
                            resolveVideoLibrarySurface(
                                VideoEntryPoint.TemporaryVideoRoute,
                                isOfflineMode,
                            )
                        ) {
                            VideoLibrarySurface.OfflineDownloads ->
                                offlineVideoDirectory(openDrawer)
                            VideoLibrarySurface.OnlineLibraries ->
                                VideoScreen(
                                    onOpenDrawer = openDrawer,
                                    onItemClick = { item ->
                                        navigateToItem(
                                            navController = navController,
                                            item = item,
                                            context = context,
                                        )
                                    },
                                    temporaryLibraryId = route.libraryId,
                                    onExitTemporaryLibrary = { exitTemporaryLibrary(VideoRoute) },
                                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                                    onSearchClick = {
                                        openLibrarySearch(
                                            route.libraryId,
                                            route.libraryName,
                                            CollectionType.fromString(route.libraryType),
                                        )
                                    },
                                )
                        }
                    TemporaryLibraryKind.Music ->
                        MusicModeScreen(
                            theme = musicTheme,
                            onOpenDrawer = openDrawer,
                            // libraryId 由 SavedStateHandle 进 ViewModel（按该库加载），name 只用于顶栏标题。
                            libraryName = route.libraryName,
                            libraryTypeLabel =
                                stringResource(
                                    libraryTypeLabelRes(
                                        CollectionType.fromString(route.libraryType)
                                    )
                                ),
                            onExitTemporaryLibrary = { exitTemporaryLibrary(MusicModeRoute) },
                            onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                            onSearchClick = {
                                openLibrarySearch(
                                    route.libraryId,
                                    route.libraryName,
                                    CollectionType.Music,
                                )
                            },
                        )
                    TemporaryLibraryKind.Books ->
                        BookshelfScreen(
                            onOpenDrawer = openDrawer,
                            onItemClick = { item ->
                                navigateToItem(
                                    navController = navController,
                                    item = item,
                                    context = context,
                                )
                            },
                            navigateBack = { navController.safePopBackStack() },
                            temporaryLibraryId = route.libraryId,
                            onExitTemporaryLibrary = { exitTemporaryLibrary(BookshelfRoute) },
                            onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                            onSearchClick = {
                                openLibrarySearch(
                                    route.libraryId,
                                    route.libraryName,
                                    CollectionType.Books,
                                )
                            },
                            // W6-T7：导入 EPUB / TXT → 本地阅读器（不拷贝源文件）。
                            onOpenLocalBook = { localUri, title ->
                                openLocalReader(context, localUri, title)
                            },
                        )
                }
            }
            composable<ConsoleRoute> { backStackEntry ->
                val route: ConsoleRoute = backStackEntry.toRoute()
                // 控制台页不渲染 app 侧轨 / 底栏（D22 ②，避免与 jellyfin-web 自己的侧栏打架），
                // 但要给一个**可见**的回 app 入口（W7-R3 用户反馈 4）：右下角 A 风格悬浮胶囊。
                // 系统返回键的既有行为不变：控制台内先退网页历史，退无可退再离开控制台（踩坑 31）。
                Box(modifier = Modifier.fillMaxSize()) {
                    WebConsoleScreen(
                        initialPath = route.path,
                        onBack = { navController.safePopBackStack() },
                    )
                    ConsoleBackToAppPill(
                        onClick = { navigateHome(navController) },
                        modifier =
                            Modifier.align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(
                                    end = CinefinSpacing.Space4,
                                    bottom = CinefinSpacing.Space4,
                                ),
                    )
                }
            }
            composable<LibraryRoute> { backStackEntry ->
                val route: LibraryRoute = backStackEntry.toRoute()
                if (route.libraryType == CollectionType.Music) {
                    // 首页「最新」进入音乐具体库时，仍以源库作为搜索范围。
                    MusicModeScreen(
                        theme = musicTheme,
                        onOpenDrawer = openDrawer,
                        onSearchClick = {
                            openLibrarySearch(
                                route.libraryId,
                                route.libraryName,
                                CollectionType.Music,
                            )
                        },
                    )
                } else {
                    // 库内容页按域确立内容域：书籍库属阅读域，影视类库属影视域

                    LibraryScreen(
                        libraryId = UUID.fromString(route.libraryId),
                        libraryName = route.libraryName,
                        libraryType = route.libraryType,
                        // W54-D：首页「全部」入口带「最近添加」初始排序；其余入口为 null（沿用偏好）。
                        initialSortBy =
                            route.sortBy?.let { name ->
                                SortBy.entries.firstOrNull { it.name == name }
                            },
                        initialSortOrder =
                            route.sortOrder?.let { name ->
                                SortOrder.entries.firstOrNull { it.name == name }
                            },
                        onItemClick = { item ->
                            navigateToItem(
                                navController = navController,
                                item = item,
                                context = context,
                            )
                        },
                        navigateBack = { navController.safePopBackStack() },
                        onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                        // W75 #13：库内容页（二级）顶栏搜索入口——与视频页 / 音乐 / 书架同一套流程。
                        topBarActions = {
                            SearchTopBarAction(
                                onClick = {
                                    openLibrarySearch(
                                        route.libraryId,
                                        route.libraryName,
                                        route.libraryType,
                                    )
                                }
                            )
                        },
                    )
                }
            }
            composable<CollectionRoute> { backStackEntry ->
                val route: CollectionRoute = backStackEntry.toRoute()

                CollectionScreen(
                    collectionId = UUID.fromString(route.collectionId),
                    collectionName = route.collectionName,
                    onItemClick = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    navigateBack = { navController.safePopBackStack() },
                )
            }
            composable<FavoritesRoute> {
                FavoritesScreen(
                    onOpenDrawer = openDrawer,
                    onItemClick = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                )
            }
            composable<MovieRoute> { backStackEntry ->
                val route: MovieRoute = backStackEntry.toRoute()
                MovieScreen(
                    movieId = UUID.fromString(route.movieId),
                    navigateBack = { navController.safePopBackStack() },
                    navigateToPerson = { personId ->
                        navController.safeNavigate(PersonRoute(personId.toString()))
                    },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                )
            }
            composable<ShowRoute> { backStackEntry ->
                val route: ShowRoute = backStackEntry.toRoute()
                ShowScreen(
                    showId = UUID.fromString(route.showId),
                    navigateBack = { navController.safePopBackStack() },
                    navigateToItem = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    navigateToPerson = { personId ->
                        navController.safeNavigate(PersonRoute(personId.toString()))
                    },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                )
            }
            composable<SeasonRoute> { backStackEntry ->
                val route: SeasonRoute = backStackEntry.toRoute()
                SeasonScreen(
                    seasonId = UUID.fromString(route.seasonId),
                    navigateBack = { navController.safePopBackStack() },
                    navigateToItem = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                    navigateToSeries = { seriesId ->
                        navController.safeNavigate(ShowRoute(showId = seriesId.toString())) {
                            popUpTo(ShowRoute(showId = seriesId.toString()))
                            launchSingleTop = true
                        }
                    },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                )
            }
            composable<EpisodeRoute> { backStackEntry ->
                val route: EpisodeRoute = backStackEntry.toRoute()
                EpisodeScreen(
                    episodeId = UUID.fromString(route.episodeId),
                    navigateBack = { navController.safePopBackStack() },
                    navigateToPerson = { personId ->
                        navController.safeNavigate(PersonRoute(personId.toString()))
                    },
                    navigateToSeason = { seasonId ->
                        navController.safeNavigate(SeasonRoute(seasonId = seasonId.toString())) {
                            popUpTo(SeasonRoute(seasonId = seasonId.toString()))
                            launchSingleTop = true
                        }
                    },
                    onOpenDownloads = { navigateTopLevel(DownloadsRoute()) },
                )
            }
            composable<PersonRoute> { backStackEntry ->
                val route: PersonRoute = backStackEntry.toRoute()

                PersonScreen(
                    personId = UUID.fromString(route.personId),
                    navigateBack = { navController.safePopBackStack() },
                    navigateHome = { navigateHome(navController) },
                    navigateToItem = { item ->
                        navigateToItem(
                            navController = navController,
                            item = item,
                            context = context,
                        )
                    },
                )
            }
            composable<SettingsRoute> { backStackEntry ->
                val route: SettingsRoute = backStackEntry.toRoute()

                SettingsScreen(
                    indexes = route.indexes,
                    navigateToSettings = { indexes ->
                        navController.safeNavigate(SettingsRoute(indexes = indexes))
                    },
                    navigateToSettingsFileEdit = { filePath ->
                        navController.safeNavigate(SettingsFileEditRoute(filePath = filePath))
                    },
                    navigateToServers = { navController.safeNavigate(ServersRoute) },
                    navigateToUsers = { navController.safeNavigate(UsersRoute) },
                    navigateToUpdate = { navController.safeNavigate(UpdateRoute) },
                    onOpenOfflineIdentity = { hasCurrentUser ->
                        if (hasCurrentUser) {
                            navController.safeNavigate(UsersRoute)
                        } else {
                            val plan =
                                resolveOfflineExitPlan(
                                    hasServers = hasServers,
                                    hasCurrentServer = hasCurrentServer,
                                    hasCurrentUser = false,
                                )
                            if (plan.clearOfflineMode) {
                                offlineModeViewModel.exitOfflineMode()
                            }
                            when (plan.destination) {
                                OfflineExitDestination.LOGIN ->
                                    navController.safeNavigate(
                                        LoginRoute(username = plan.loginUsername)
                                    ) {
                                        popUpTo(0)
                                        launchSingleTop = true
                                    }
                                OfflineExitDestination.SERVERS ->
                                    navController.safeNavigate(ServersRoute) {
                                        popUpTo(0)
                                        launchSingleTop = true
                                    }
                                OfflineExitDestination.WELCOME ->
                                    navController.safeNavigate(WelcomeRoute) {
                                        popUpTo(0)
                                        launchSingleTop = true
                                    }
                                OfflineExitDestination.HOME ->
                                    navController.safeNavigate(HomeRoute) {
                                        popUpTo(0)
                                        launchSingleTop = true
                                    }
                            }
                        }
                    },
                    navigateToAbout = { navController.safeNavigate(AboutRoute) },
                    navigateBack = { navController.safePopBackStack() },
                    // W42：平板形态没有底栏，「隐藏底栏」开关需要置灰并给出说明。
                    compactForm = compactNavigation,
                )
            }
            composable<SettingsFileEditRoute> { backStackEntry ->
                val route: SettingsFileEditRoute = backStackEntry.toRoute()

                SettingsFileEditScreen(
                    filePath = route.filePath,
                    navigateBack = { navController.safePopBackStack() },
                )
            }
            composable<AboutRoute> {
                AboutScreen(navigateBack = { navController.safePopBackStack() })
            }
            composable<UpdateRoute> {
                UpdateScreen(navigateBack = { navController.safePopBackStack() })
            }
        }
    }

    CinefinModalDrawer(
        drawerState = drawerState,
        // 手机主页面还可用边缘手势，平板可用主页面顶栏按钮。
        gesturesEnabled = showNavigation && compactNavigation,
        header = {
            CinefinDrawerHeader(
                userName = drawerData.userName,
                serverName = drawerData.serverName,
                serverAddress = drawerData.serverAddress,
                onOpenServers = { navigateTopLevel(ServersRoute) },
            )
        },
        groups = drawerGroups,
        selectedIndex = drawerSelectedIndex,
        onSelect = { index -> drawerEntries.getOrNull(index)?.onClick?.invoke() },
        drawerWidth = adaptiveDrawerWidthDp.dp,
        modifier = Modifier.localLibraryQaTestTagsAsResourceId(qaSemantics != null),
    ) {
        // 手机旋转会在底栏与侧轨之间切换。导航宿主始终位于同一组合位置，保留详情与播放会话。
        Column(modifier = Modifier.fillMaxSize()) {
            Row(modifier = Modifier.fillMaxWidth().weight(1f)) {
                if (!compactNavigation && showNavigation) {
                    CinefinSideNavigation(
                        destinations = railDestinations,
                        mediaLibraries = navigationLibraries,
                        // W53B：本地库只读本机索引，离线模式也列出（与服务器库分开的子分组）。
                        localLibraries = drawerData.localLibraries,
                        currentLibraryId = currentLibrary?.libraryId,
                        currentLocalLibraryId = currentLocalLibraryId,
                        mediaGroupExpanded = mediaGroupExpanded,
                        onToggleMediaGroup = { mediaGroupExpanded = !mediaGroupExpanded },
                        onOpenLibrary = openLibrary,
                        onOpenLocalLibrary = openLocalLibrary,
                        expandedWidthDp = adaptiveRailWidthDp,
                        expanded = railExpanded,
                        onToggleExpanded = { railExpanded = !railExpanded },
                        groupBreaks = railBreaks,
                        pinnedTailCount = railPinnedTail,
                        qaSemantics = qaSemantics,
                    )
                }
                Box(modifier = Modifier.weight(1f)) { host() }
            }
            if (compactNavigation && showNavigation && !drawerData.hideBottomBar) {

                // 手势条安全区也要跟着底栏一起铺满底色，否则系统导航区会露出外层主题的石板色
                // （真机表现为底栏下缘露出一条外层底色）。
                // W3-T2：底栏改 K1 悬浮玻璃条——安全区仍铺页面底色，玻璃条本体四周内缩 12dp / 8dp。
                Box(
                    modifier =
                        Modifier.fillMaxWidth()
                            .background(LocalCinefinColors.current.surface)
                            .navigationBarsPadding()
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    CinefinBottomTab(
                        items = bottomItems.map { it.item },
                        selectedIndex = bottomItems.indexOfFirst { it.selected },
                        onSelect = { index -> bottomItems.getOrNull(index)?.onClick?.invoke() },
                    )
                }
            }
        }
    }
}

/**
 * 控制台页的悬浮「返回极光幕」胶囊（W7-R3 用户反馈 4）。
 *
 * 容器底色 + 1dp 发丝线 + 品牌图标；无投影（§5.3 无投影规则）。点击回主界面， 系统返回键的「控制台内先退网页历史」行为保持不变（踩坑 31）。
 */
@Composable
private fun ConsoleBackToAppPill(onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = LocalCinefinColors.current
    Row(
        modifier =
            modifier
                .clip(CinefinShapes.Full)
                .background(colors.surfaceContainer.copy(alpha = 0.94f))
                .border(1.dp, colors.outline, CinefinShapes.Full)
                .cinefinClickable(onClick = onClick)
                .defaultMinSize(minHeight = 44.dp)
                .padding(horizontal = CinefinSpacing.Space4, vertical = CinefinSpacing.Space2),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(CoreR.drawable.ic_logo),
            contentDescription = null,
            tint = Color.Unspecified,
            modifier = Modifier.size(18.dp),
        )
        Spacer(Modifier.width(CinefinSpacing.Space2))
        Text(
            text = stringResource(CoreR.string.console_back_to_app),
            style = CinefinType.NavLabel,
            color = colors.onSurface,
            maxLines = 1,
        )
    }
}

private data class ChromeDestination(
    val key: NavEntryKey,
    val item: CinefinNavItem,
    val selected: Boolean,
    val bottom: Boolean,
    val onClick: () -> Unit,
)

private data class DrawerEntry(
    val item: CinefinNavItem,
    val selected: Boolean,
    val onClick: () -> Unit,
    val section: DrawerSection,
)

private fun Modifier.localLibraryQaTestTagsAsResourceId(enabled: Boolean): Modifier =
    if (enabled) {
        semantics { testTagsAsResourceId = true }
    } else {
        this
    }

private fun Modifier.localLibraryQaTestTag(tag: String?): Modifier =
    if (tag == null) {
        this
    } else {
        semantics { testTag = tag }
    }

private fun Modifier.localLibraryQaNavigationItem(tag: String?, role: Role?): Modifier =
    if (tag == null || role == null) {
        this
    } else {
        semantics {
            testTag = tag
            this.role = role
        }
    }

/**
 * 平板侧导航（§8.6）：logo 38dp + 条目 48dp（二级子项 44dp）/ 圆角 14dp；折叠恒定 [RAIL_COLLAPSED_WIDTH_DP]（72dp）， 展开宽 W65
 * 起自适应（[railExpandedWidthDp]，Pad 5 ≈ 213dp）。
 *
 * IA（W6-R6N）：「媒体库」是二级分组，子项是服务器实际返回的库（同名多库逐条列出）。 折叠轨（72dp）只显示一级图标，展开后子项才出现——避免 72dp 宽出现半截库名。
 */
@Composable
private fun CinefinSideNavigation(
    destinations: List<ChromeDestination>,
    mediaLibraries: List<FindroidCollection>,
    localLibraries: List<SidebarLocalLibrary>,
    currentLibraryId: String?,
    currentLocalLibraryId: Long?,
    mediaGroupExpanded: Boolean,
    onToggleMediaGroup: () -> Unit,
    onOpenLibrary: (FindroidCollection) -> Unit,
    onOpenLocalLibrary: (SidebarLocalLibrary) -> Unit,
    /** W65：展开态宽度（dp，`railExpandedWidthDp(屏宽dp)` 的结果）。 */
    expandedWidthDp: Float,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    groupBreaks: Set<Int> = emptySet(),
    pinnedTailCount: Int = 0,
    qaSemantics: LocalLibraryQaSemantics? = null,
) {
    val colors = LocalCinefinColors.current
    // W65：二级库子项的「项目数」让位判定按当前展开宽实时计算（不再固定 168dp 尺寸链）。
    val railLabelWidthDp = railLibraryLabelWidthDp(expandedWidthDp)
    Column(
        modifier =
            // W42：折叠 72dp；W46 展开 168dp；W65：展开改自适应（clamp(30%, 200, 240)dp），折叠轨不变。
            // W3-T2（K1）：底色 = 页面底 bg1 实底（不做实时 blur），只留右缘 1dp glassBorder 发丝线。
            // 2.0.2 D1：贴左缘的侧轨自吃 `safeDrawing` Start——横屏 ROT270（挖孔落到左侧）时条目不再压进挖孔；
            // 底色铺在 inset 外层，挖孔一条窄带仍是侧轨底，不会露页面色。内容页统一 `handleStartInsets = false`，不会双层避让。
            Modifier.fillMaxHeight()
                .background(colors.surface)
                .cinefinSafeStart()
                .width((if (expanded) expandedWidthDp else RAIL_COLLAPSED_WIDTH_DP).dp)
                .drawBehind {
                    val stroke = 1.dp.toPx()
                    drawRect(
                        color = colors.glassBorder,
                        topLeft = Offset(size.width - stroke, 0f),
                        size = Size(stroke, size.height),
                    )
                }
                .localLibraryQaTestTag(qaSemantics?.mainNavigationScreenTag)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().height(72.dp).padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_logo),
                contentDescription = null,
                tint = Color.Unspecified,
                modifier = Modifier.size(38.dp),
            )
            if (expanded) {
                Spacer(Modifier.width(CinefinSpacing.Space3))
                Text(
                    text = stringResource(CoreR.string.app_name),
                    style = CinefinType.TitleMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                )
            }
        }
        // W80（B12）：导航列可用高度交给 BoxWithConstraints 量出来，好让「媒体库」子分组限高（顶层条目优先占位），
        // 横屏展开时「下载」不会再被子库列表挤出可视区。
        BoxWithConstraints(modifier = Modifier.fillMaxWidth().weight(1f)) {
            val navAvailableDp = maxHeight.value.toInt()
            val railTopLevelRows = destinations.size - pinnedTailCount.coerceAtLeast(0)
            val mediaSubGroupRows =
                mediaLibraries.size +
                    localLibraries.size +
                    if (localLibraries.isNotEmpty()) RAIL_LOCAL_SUBGROUP_EXTRA_ROWS else 0
            val mediaSubGroupMaxRows =
                railMediaSubGroupMaxRows(
                    availableHeightDp = navAvailableDp,
                    topLevelRows = railTopLevelRows,
                    subRows = mediaSubGroupRows,
                )
            val mediaSubGroupMaxHeight = (mediaSubGroupMaxRows * RAIL_ROW_HEIGHT_DP).dp
            Column(
                modifier =
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            horizontal = if (expanded) 10.dp else 12.dp,
                            vertical = CinefinSpacing.Space3,
                        ),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                destinations.forEachIndexed { index, destination ->
                    // 末尾条目（客户端设置）固定到底部设置区（W42），不参与导航区排序。
                    if (pinnedTailCount > 0 && index >= destinations.size - pinnedTailCount) {
                        return@forEachIndexed
                    }
                    if (index > 0 && groupBreaks.contains(index - 1)) {
                        CinefinRailGroupDivider(expanded = expanded)
                    }
                    if (destination.key != NavEntryKey.Media) {
                        CinefinNavigationItem(
                            item = destination.item,
                            selected = destination.selected,
                            expanded = expanded,
                            onClick = destination.onClick,
                        )
                        return@forEachIndexed
                    }

                    CinefinNavigationItem(
                        item = destination.item,
                        // 进入某个库时父项保持高亮（子项另有高亮），与「书架 → 书籍库」的既有行为一致。
                        selected =
                            destination.selected ||
                                currentLibraryId != null ||
                                currentLocalLibraryId != null,
                        expanded = expanded,
                        onClick = destination.onClick,
                        modifier =
                            Modifier.localLibraryQaNavigationItem(
                                qaSemantics?.mediaGroupTag,
                                qaSemantics?.clickableRole,
                            ),
                        trailing =
                            if (
                                (mediaLibraries.isNotEmpty() || localLibraries.isNotEmpty()) &&
                                    expanded
                            ) {
                                {
                                    Box(
                                        modifier =
                                            Modifier.size(44.dp)
                                                .clip(CinefinShapes.Button)
                                                .clickable(onClick = onToggleMediaGroup),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            painter =
                                                painterResource(
                                                    if (mediaGroupExpanded) {
                                                        CoreR.drawable.ic_chevron_up
                                                    } else {
                                                        CoreR.drawable.ic_chevron_down
                                                    }
                                                ),
                                            contentDescription =
                                                stringResource(
                                                    if (mediaGroupExpanded) {
                                                        CoreR.string.nav_collapse
                                                    } else {
                                                        CoreR.string.nav_expand
                                                    }
                                                ),
                                            tint = colors.onSurfaceFaint,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                    )
                    if (
                        mediaGroupExpanded &&
                            expanded &&
                            (mediaLibraries.isNotEmpty() || localLibraries.isNotEmpty())
                    ) {
                        // W80（B12）：子库列表限高 + 自带滚动 —— 顶层条目（下载等）永远留在可视区。
                        Column(
                            modifier =
                                Modifier.fillMaxWidth()
                                    .heightIn(max = mediaSubGroupMaxHeight)
                                    .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            mediaLibraries.forEach { library ->
                                CinefinNavigationItem(
                                    item =
                                        CinefinNavItem(
                                            label = library.name,
                                            icon = navIcon(libraryIconRes(library.type)),
                                        ),
                                    selected = currentLibraryId == library.id.toString(),
                                    expanded = true,
                                    compact = true,
                                    onClick = { onOpenLibrary(library) },
                                    // 侧轨的 trailing 走组件参数（`CinefinNavigationItem(trailing = …)`），
                                    // 与抽屉用的 `CinefinNavItem.trailing` 是两个槽位（W53 Bug B 配套）；
                                    // W53B 起按「完整名称优先」实测宽度决定是否显示项目数（W65 起按当前展开宽实时计算）。
                                    trailing =
                                        adaptiveLibraryCountTrailing(
                                            name = library.name,
                                            count = library.itemCount,
                                            labelWidthDp = railLabelWidthDp,
                                        ),
                                    modifier = Modifier.padding(start = CinefinSpacing.Space4),
                                )
                            }
                            // W53B：服务器库之后 =「本地媒体库」子分组（分隔线 + 标题 + 每库一行）。
                            if (localLibraries.isNotEmpty()) {
                                CinefinRailGroupDivider(expanded = expanded)
                                RailSubgroupTitle(text = LocalMediaGroupTitle)
                                localLibraries.forEach { library ->
                                    CinefinNavigationItem(
                                        item =
                                            CinefinNavItem(
                                                label = library.name,
                                                icon = navIcon(library.type.iconRes()),
                                            ),
                                        selected = currentLocalLibraryId == library.id,
                                        expanded = true,
                                        compact = true,
                                        onClick = { onOpenLocalLibrary(library) },
                                        trailing =
                                            adaptiveLibraryCountTrailing(
                                                name = library.name,
                                                count = library.itemCount,
                                                labelWidthDp = railLabelWidthDp,
                                            ),
                                        modifier =
                                            Modifier.padding(start = CinefinSpacing.Space4)
                                                .localLibraryQaNavigationItem(
                                                    qaSemantics?.localLibraryItemTag,
                                                    qaSemantics?.clickableRole,
                                                ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // 底部设置区（W42）：「客户端设置」用发丝线与导航区分隔并常驻（它自己的可见性开关不能被关掉，
        // 见 NavigationIa.visibleRailKeys）。
        if (pinnedTailCount > 0 && destinations.size >= pinnedTailCount) {
            CinefinRailSectionDivider()
            destinations.takeLast(pinnedTailCount).forEach { destination ->
                CinefinNavigationItem(
                    item = destination.item,
                    selected = destination.selected,
                    expanded = expanded,
                    onClick = destination.onClick,
                    modifier =
                        Modifier.padding(
                            start = if (expanded) 10.dp else 12.dp,
                            end = if (expanded) 10.dp else 12.dp,
                            top = 4.dp,
                            bottom = 4.dp,
                        ),
                )
            }
        }
        Row(
            modifier =
                Modifier.fillMaxWidth()
                    .height(56.dp)
                    .clickable(onClick = onToggleExpanded)
                    .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = if (expanded) Arrangement.Start else Arrangement.Center,
        ) {
            Icon(
                painter = painterResource(CoreR.drawable.ic_arrow_right),
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp).rotate(if (expanded) 180f else 0f),
            )
            if (expanded) {
                Spacer(Modifier.width(CinefinSpacing.Space3))
                Text(
                    text = stringResource(CoreR.string.nav_collapse),
                    style = CinefinType.NavLabel,
                    color = colors.onSurfaceVariant,
                )
            }
        }
    }
}

// 切换身份后，活跃首页和曾离开的标签页都必须使用新账号的 ViewModel。
private fun navigateHomeAfterAuthentication(navController: NavHostController) {
    if (navController.currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED)
        return
    navController.graph.forEach { destination -> navController.clearBackStack(destination.id) }
    navController.navigate(HomeRoute) { popUpTo(navController.graph.id) { inclusive = true } }
}

private fun navigateHome(navController: NavHostController) {
    navController.safeNavigate(HomeRoute) {
        popUpTo(navController.graph.startDestinationId)
        launchSingleTop = true
    }
}

/**
 * 侧栏 / 抽屉里媒体库子项的「项目数」尾标（W53 Bug B 配套）。
 *
 * 服务器上同类型多库很常见（书籍 / 书籍3、音乐 / 音乐测试），光看名字不好区分——名称右侧补一行项目数 （服务器没返回 `ChildCount` 时整条不显示，不占位）。
 */
@Composable
private fun LibraryChildCount(count: Int) {
    Text(
        text = stringResource(CoreR.string.nav_library_item_count, count),
        style = CinefinType.BodySmall,
        color = LocalCinefinColors.current.onSurfaceFaint,
        maxLines = 1,
    )
}

/** `trailing` 槽位的可选内容：[count] 为空时返回 null（条目不显示尾标）。 */
private fun libraryChildCountTrailing(count: Int?): (@Composable () -> Unit)? =
    count?.let { value ->
        { LibraryChildCount(value) }
    }

/**
 * 库子项的「项目数」尾标（W53B，W65 起侧轨与抽屉共用）：先用 [rememberTextMeasurer] 量出「库名 / 项目数」的实际宽度， 再按
 * [libraryChildCountVisible] 的「完整名称优先」规则决定是否显示项目数 —— 放不下时省略项目数（不把库名截断成「音乐测…」）。
 *
 * [labelWidthDp] 由调用方按当前容器实时给出：侧轨 = [railLibraryLabelWidthDp]（展开宽函数的结果），抽屉 =
 * [drawerLibraryLabelWidthDp]（抽屉宽函数的结果）。
 */
@Composable
private fun adaptiveLibraryCountTrailing(
    name: String,
    count: Int?,
    labelWidthDp: Float,
): (@Composable () -> Unit)? {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val countText =
        if (count != null) stringResource(CoreR.string.nav_library_item_count, count) else null
    val nameWidthDp =
        with(density) {
            measurer
                .measure(name, style = CinefinType.NavLabel, maxLines = 1)
                .size
                .width
                .toDp()
                .value
        }
    val countWidthDp =
        countText?.let { text ->
            with(density) {
                measurer
                    .measure(text, style = CinefinType.BodySmall, maxLines = 1)
                    .size
                    .width
                    .toDp()
                    .value
            }
        } ?: 0f
    val show =
        count != null &&
            libraryChildCountVisible(
                labelWidthDp = labelWidthDp,
                nameWidthDp = nameWidthDp,
                countWidthDp = countWidthDp,
                gapDp = RAIL_LIBRARY_COUNT_GAP_DP,
            )
    return if (show) libraryChildCountTrailing(count) else null
}

/** 侧轨二级子分组标题（W53B）：复用抽屉分组标题的字阶与颜色（`LabelSmall` + 三级文字）， 不新增配色 / 字体 / 位图；只在展开态出现（折叠轨本来就不画子项）。 */
@Composable
private fun RailSubgroupTitle(text: String) {
    val colors = LocalCinefinColors.current
    Text(
        text = text,
        style = CinefinType.LabelSmall,
        color = colors.onSurfaceFaint,
        maxLines = 1,
        modifier =
            Modifier.fillMaxWidth()
                .padding(
                    start = 14.dp,
                    top = CinefinSpacing.Space2,
                    bottom = CinefinSpacing.Space1,
                ),
    )
}

/**
 * 打开本机阅读器（EB-10 入口改造）。
 *
 * `ReaderActivity` 是独立 Activity（Readium 导航器是 Fragment 体系，暂时不塞进 NavHost）， `exported=false` + 显式
 * Intent：入口只对 App 内可达。PDF / CBZ 由 W4 补齐前， 非 EPUB 书会在阅读页给出「打不开这本书」的说明与重试。
 */
private fun openReader(
    context: Context,
    itemId: String,
    title: String,
    /** W37：本地媒体库书籍的 SAF 文档 URI（非空时阅读器直接读用户文件夹，不拷贝源文件）。 */
    localUri: String? = null,
) {
    context.startActivity(
        Intent(context, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_ITEM_ID, itemId)
            putExtra(ReaderActivity.EXTRA_TITLE, title)
            if (localUri != null) putExtra(ReaderActivity.EXTRA_LOCAL_URI, localUri)
        }
    )
}

/**
 * W6-T7：书架「导入书籍」落点——只有 SAF 文档 URI，没有服务器 itemId。
 *
 * 阅读器侧 `EXTRA_LOCAL_URI` 优先于 itemId，进度 / 书签 / 批注按源 URI 的 `localItemIdFor` 绑定。
 */
private fun openLocalReader(context: Context, localUri: String, title: String) {
    context.startActivity(
        Intent(context, ReaderActivity::class.java).apply {
            putExtra(ReaderActivity.EXTRA_TITLE, title)
            putExtra(ReaderActivity.EXTRA_LOCAL_URI, localUri)
        }
    )
}

private fun navigateToItem(
    navController: NavHostController,
    item: FindroidItem,
    context: Context,
) {
    when (item) {
        is FindroidBoxSet ->
            navController.safeNavigate(
                CollectionRoute(collectionId = item.id.toString(), collectionName = item.name)
            )
        is FindroidMovie -> navController.safeNavigate(MovieRoute(movieId = item.id.toString()))
        is FindroidShow -> navController.safeNavigate(ShowRoute(showId = item.id.toString()))
        is FindroidSeason -> navController.safeNavigate(SeasonRoute(seasonId = item.id.toString()))
        is FindroidEpisode ->
            navController.safeNavigate(EpisodeRoute(episodeId = item.id.toString()))
        is FindroidCollection ->
            navController.safeNavigate(
                libraryEntryRoute(
                    libraryId = item.id.toString(),
                    libraryName = item.name,
                    libraryType = item.type,
                )
            )
        is FindroidFolder ->
            // 图书（EPUB）进本机阅读器；其余文件夹按目录继续往下浏览。
            // `kind` 存的是 Jellyfin `BaseItemKind` 的枚举常量名（BOOK），与 JSON 名（Book）大小写不同，
            // 原 `== "Book"` 永不命中，会退化成文件夹下钻（W3 R3 修正）。
            if (item.kind?.equals("BOOK", ignoreCase = true) == true) {
                openReader(context = context, itemId = item.id.toString(), title = item.name)
            } else {
                navController.safeNavigate(
                    LibraryRoute(
                        libraryId = item.id.toString(),
                        libraryName = item.name,
                        libraryType = CollectionType.Folders,
                    )
                )
            }
        else -> Unit
    }
}

private fun <T : Any> NavHostController.safeNavigate(
    route: T,
    navOptions: NavOptions? = null,
    navigatorExtras: Navigator.Extras? = null,
) {
    if (this.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        this.navigate(route, navOptions, navigatorExtras)
    }
}

private fun <T : Any> NavHostController.safeNavigate(
    route: T,
    builder: NavOptionsBuilder.() -> Unit,
) {
    if (this.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        this.navigate(route, builder)
    }
}

private fun NavHostController.safePopBackStack(): Boolean {
    return if (this.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
        this.popBackStack()
    } else {
        false
    }
}

/**
 * 判断当前目的地是否为给定路由。
 *
 * `NavDestination.route` 对 data object 是 qualifiedName，对带参路由是「类名 + /{arg}」模板， 直接与
 * `::class.qualifiedName` 比较会恒为 false（踩坑 28）。`hasRoute` 用路由类的序列化器 哈希与 `composable<T>` 注册的目的地 id
 * 比对，带参 / 默认值路由都能命中。
 */
private inline fun <reified T : Any> NavDestination?.isRoute(): Boolean =
    this?.hasRoute<T>() == true

/** 侧柜控制台入口的纯描述（标题 / 图标 / 后台路径）：把「门控 + 列表构造」从 Composable 里拆出来， 便于单测覆盖（见 `ConsoleEntrySpecTest`）。 */
internal data class ConsoleEntrySpec(
    @param:StringRes val titleRes: Int,
    @param:DrawableRes val iconRes: Int,
    val path: String,
)

/**
 * 控制台 / 媒体资料管理器入口（W5-R3I 恢复 D18 删除的入口）。
 *
 * 历史实现（`20c4fe3^`）用 `DrawerViewModel.isAdministrator` 门控：非管理员（含管理员状态读取失败） 一律不给入口，避免把服务端管理页面暴露给普通账号。
 */
internal fun consoleEntrySpecs(isAdministrator: Boolean): List<ConsoleEntrySpec> =
    if (!isAdministrator) {
        emptyList()
    } else {
        listOf(
            ConsoleEntrySpec(
                titleRes = CoreR.string.title_console,
                iconRes = CoreR.drawable.ic_globe,
                path = ConsolePathDashboard,
            ),
            ConsoleEntrySpec(
                titleRes = CoreR.string.title_metadata_manager,
                iconRes = CoreR.drawable.ic_database,
                path = ConsolePathMetadata,
            ),
        )
    }

/**
 * 控制台两类入口的选中态：同一个 [ConsoleRoute] 目的地只能靠 path 参数区分。
 *
 * `currentPath = null` 表示**当前不在控制台目的地**（[currentPath] 只在 `ConsoleRoute` 上取值）—— 这种情况两条入口都不能高亮（W7-R3
 * 用户反馈 5：旧实现把 null 回退成 `/dashboard`， 退出控制台后「服务器控制台」仍显示选中）。
 */
internal fun consoleEntrySelected(currentPath: String?, entryPath: String): Boolean =
    currentPath != null && currentPath == entryPath

/** W51：下载角标轮询间隔（只读 Room 快照，不触发对账 / 引擎唤醒）。 */
private const val DownloadBadgePollIntervalMs = 2_000L

/** 侧栏「本地媒体库」子分组标题（W53B）：与本地库界面既有文案一致，侧轨 / 抽屉共用一份字面量。 */
private const val LocalMediaGroupTitle = "本地媒体库"
