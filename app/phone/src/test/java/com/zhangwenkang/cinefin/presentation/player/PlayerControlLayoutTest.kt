package com.zhangwenkang.cinefin.presentation.player

import androidx.media3.common.Player
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinMotion
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 播放页控件分布与流光进度条的回归测试（W11 反馈③④⑧ + W12 终版布局）。
 *
 * 两条约束容易在后续会话里被改回去，所以钉成断言：
 * 1. 进度条下方键行与右上角键行的**顺序**是多轮确认的布局（改顺序即回归）：音轨 · 字幕 · 倍率 · 解码 · 详细信息（W4-T23 删码率键）；2.0.3
 *    起末尾追加「播放顺序」，它是循环 / 随机唯一入口；
 * 2. 2.0.6 P02 起主控制层只留纯图标；宽窗保留原扩展命中框，但不再绘制小字，右侧 1× 徽标也已移除。
 *
 * 2.0.1 定稿 §2 批② 起已播段改用 theme 层 `auroraGradient`（3 色等距，旧的「辅光蓝 <10%」双色渐变退役，对应断言随之删除， 渐变角度几何改由 `core`
 * 的 `AuroraGradientTest` 钉住）。
 */
class PlayerControlLayoutTest {

    @Test
    fun bottomKeys_keepFinalOrder() {
        assertEquals(
            "进度条下方键行顺序：音轨 · 字幕 · 倍率 · 解码 · 详细信息 · 播放顺序",
            listOf(
                PlayerBottomKey.Audio,
                PlayerBottomKey.Subtitle,
                PlayerBottomKey.Speed,
                PlayerBottomKey.Decode,
                PlayerBottomKey.Info,
                PlayerBottomKey.Repeat,
            ),
            PLAYER_BOTTOM_KEY_ORDER,
        )
    }

    @Test
    fun topKeys_keepFinalOrderWithAspectBetweenEpisodesAndSettings() {
        assertEquals(
            "右上角 6 键顺序：画中画 · 睡眠 · 选集 · 画面 · SyncPlay · 设置（画面在选集与设置之间，SyncPlay 在画面之后）",
            listOf(
                PlayerTopKey.Pip,
                PlayerTopKey.Sleep,
                PlayerTopKey.Episode,
                PlayerTopKey.Aspect,
                PlayerTopKey.SyncPlay,
                PlayerTopKey.Settings,
            ),
            PLAYER_TOP_KEY_ORDER,
        )
    }

    @Test
    fun bottomKeys_repeatIsLastSoPlayOrderSitsOnTheRightEnd() {
        // 2.0.3：播放顺序是播放中随手切的控件，落在左下工具行最右端，
        // 不再藏在「播放设置」面板里；设置面板里的重复入口已同时删除
        assertEquals(
            "「播放顺序」必须是左下键表最后一个",
            PlayerBottomKey.Repeat,
            PLAYER_BOTTOM_KEY_ORDER.last(),
        )
        assertEquals(
            "「详细信息」紧随其后之前的位置不变（前 5 键是 W12 终版布局）",
            PlayerBottomKey.Info,
            PLAYER_BOTTOM_KEY_ORDER[PLAYER_BOTTOM_KEY_ORDER.size - 2],
        )
    }

    @Test
    fun repeatKey_activeForEveryNonSequentialMode() {
        assertFalse(
            "顺序播放是默认档，键不高亮",
            playerRepeatActive(repeatMode = Player.REPEAT_MODE_OFF, shuffleEnabled = false),
        )
        assertTrue(
            "列表循环",
            playerRepeatActive(repeatMode = Player.REPEAT_MODE_ALL, shuffleEnabled = false),
        )
        assertTrue(
            "单集循环",
            playerRepeatActive(repeatMode = Player.REPEAT_MODE_ONE, shuffleEnabled = false),
        )
        assertTrue(
            "随机播放（repeatMode 也是 ALL，但不能因此判成未开启）",
            playerRepeatActive(repeatMode = Player.REPEAT_MODE_ALL, shuffleEnabled = true),
        )
    }

    // ---------- 2.0.3 Bug 10：面板打开时控制层整层收起 ----------

    @Test
    fun chrome_visibleOnlyWhenNoPanelIsOpen() {
        assertTrue(
            "控制层可见 + 没有面板：顶栏 / 底栏照常显示",
            playerChromeVisible(controlsVisible = true, panelOpen = false),
        )
        assertFalse(
            "面板打开：控制层整层收起，不让底栏渐变与工具键透过玻璃抽屉",
            playerChromeVisible(controlsVisible = true, panelOpen = true),
        )
        assertFalse(
            "用户手动收起控制层后关掉面板：不把控制层顶出来",
            playerChromeVisible(controlsVisible = false, panelOpen = false),
        )
    }

    @Test
    fun toolRow_fullscreenKeepsExpandedHitTargets() {
        assertTrue(
            "全屏时纯图标仍保留原扩展命中框",
            playerToolKeysExpanded(
                isFullscreen = true,
                widthDp = 411f,
                formFactor = PlayerFormFactor.Phone,
            ),
        )
        assertEquals("左下键行入口恒定齐全（2.0.3 起 6 键）", 6, PLAYER_BOTTOM_KEY_ORDER.size)
    }

    @Test
    fun toolRow_windowedNarrowPhone_usesCompactTargetsButKeepsAllKeys() {
        val expandedHitTargets =
            playerToolKeysExpanded(
                isFullscreen = false,
                widthDp = 411f,
                formFactor = PlayerFormFactor.Phone,
            )

        assertFalse("非全屏窄窗（手机形态 411dp）保留原紧凑命中框", expandedHitTargets)
        assertEquals(
            "窄屏仍保留全部入口（解码不再隐藏）",
            listOf(
                PlayerBottomKey.Audio,
                PlayerBottomKey.Subtitle,
                PlayerBottomKey.Speed,
                PlayerBottomKey.Decode,
                PlayerBottomKey.Info,
                PlayerBottomKey.Repeat,
            ),
            PLAYER_BOTTOM_KEY_ORDER,
        )
    }

    @Test
    fun toolRow_wideNonFullscreenWindow_keepsExpandedHitTargets() {
        // Pad 5 平板横屏 ≈1280dp：即使没点全屏（侧栏展开态）也保留原扩展触摸区
        assertTrue(
            "平板非全屏但宽度充足时保留扩展命中框",
            playerToolKeysExpanded(
                isFullscreen = false,
                widthDp = 1280f,
                formFactor = PlayerFormFactor.Tablet,
            ),
        )
        // 手机形态但窗口足够宽（横屏 / 宽窗口）：走宽度档位兜底，同样全显
        assertTrue(
            "宽度档位兜底：≥600dp 的非全屏窗口也保留扩展命中框",
            playerToolKeysExpanded(
                isFullscreen = false,
                widthDp = 914f,
                formFactor = PlayerFormFactor.Phone,
            ),
        )
    }

    @Test
    fun toolRow_gradingThreshold_isSixHundredDp() {
        assertFalse(
            "599.9dp 仍按非全屏窄窗处理",
            playerToolKeysExpanded(false, 599.9f, PlayerFormFactor.Phone),
        )
        assertTrue(
            "600dp（playerControlSpec / PlayerFormFactor 的同一档位线）起保留扩展命中框",
            playerToolKeysExpanded(false, 600f, PlayerFormFactor.Phone),
        )
    }

    @Test
    fun toolRow_compactNeverExpands() {
        assertFalse(
            "Compact（自由窗口 / 分屏窄宽）无论宽度一律使用紧凑命中框",
            playerToolKeysExpanded(
                isFullscreen = false,
                widthDp = 1280f,
                formFactor = PlayerFormFactor.Freeform,
                isCompact = true,
            ),
        )
    }

    @Test
    fun wideLayout_keepsW12KeySizes() {
        val spec = playerControlSpec(800f)

        assertFalse("宽屏不收尺寸", spec.narrow)
        assertEquals("键框只比图标大一圈（W12 反馈 A）", 44f, spec.toolKeySizeDp, 0.001f)
        assertEquals("键内图标 24dp 网格", 24f, spec.iconSizeDp, 0.001f)
    }

    @Test
    fun narrowLayout_shrinksKeysAndKeepsIconSameWidthAsSpeedKey() {
        // 411dp ≈ Pad 5 手机形态 / K60 竖屏
        val spec = playerControlSpec(411f)

        assertTrue("窄屏收一档", spec.narrow)
        assertEquals(38f, spec.toolKeySizeDp, 0.001f)
        assertEquals("倍率键图标与其它键同宽（W12 反馈 A）", 22f, spec.iconSizeDp, 0.001f)
        assertTrue("窄屏留白也要收一档", spec.toolRowPaddingDp < 20f)
    }

    @Test
    fun thresholdAtSixHundredDp_switchesToNarrowSpec() {
        assertTrue(playerControlSpec(599.9f).narrow)
        assertFalse(playerControlSpec(600f).narrow)
    }

    @Test
    fun bottomRow_fitsPhoneWidthWithoutScrolling() {
        // 411dp 是最窄的常见手机形态（Pad 5 wm 覆盖 / K60 竖屏）。窄屏使用紧凑命中框，
        // 按「6 键 + 全屏键」计算，必须一行放得下（结束时刻另算，超了按分级省解码键）
        val spec = playerControlSpec(411f)
        val used = spec.bottomRowWidthDp(expandedHitTargets = false) + spec.toolRowPaddingDp * 2f

        assertTrue("底栏一行 $used dp 会超出 411dp 手机宽度", used <= 411f)
    }

    @Test
    fun bottomRow_expandedHitTargetsStillFitAtSixHundredDp() {
        // 宽屏虽不再加文字，仍保留 W17 扩展命中框（44 → 56dp），600dp 阈值档仍要一行放得下
        val spec = playerControlSpec(600f)
        val used = spec.bottomRowWidthDp(expandedHitTargets = true) + spec.toolRowPaddingDp * 2f

        assertTrue("保留扩展命中框后底栏一行 $used dp 会超出 600dp", used <= 600f)
        assertTrue(
            "宽窗必须保留更大的原命中框（否则删字会顺带缩小触摸区）",
            spec.bottomRowWidthDp(expandedHitTargets = true) >
                spec.bottomRowWidthDp(expandedHitTargets = false),
        )
    }

    @Test
    fun backKey_closesPanelBeforeLeavingPlayer() {
        assertEquals(
            "面板打开时必须先关面板，而不是退出播放",
            PlayerBackAction.ClosePanel,
            resolvePlayerBack(panelOpen = true, hasParentPanel = false),
        )
    }

    @Test
    fun backKey_subPanelGoesBackToParentPanel() {
        assertEquals(
            "子面板先回上一级（与抽屉返回箭头一致）",
            PlayerBackAction.BackToParentPanel,
            resolvePlayerBack(panelOpen = true, hasParentPanel = true),
        )
    }

    @Test
    fun backKey_withoutPanelFallsThroughToSystem() {
        assertEquals(
            "没有面板时返回键交回系统（真正退出播放页）",
            PlayerBackAction.Ignore,
            resolvePlayerBack(panelOpen = false, hasParentPanel = false),
        )
        assertEquals(
            "没有面板时即使残留上一级标记也不拦截",
            PlayerBackAction.Ignore,
            resolvePlayerBack(panelOpen = false, hasParentPanel = true),
        )
    }

    @Test
    fun backKey_closesSidePanelBeforeLeavingPlayer() {
        assertEquals(
            "覆盖层选集栏打开时要先收栏，不能退出播放页（W12 反馈 C）",
            PlayerBackAction.CloseSidePanel,
            resolvePlayerBack(panelOpen = false, hasParentPanel = false, sidePanelOpen = true),
        )
    }

    @Test
    fun backKey_prefersDrawerPanelOverSidePanel() {
        assertEquals(
            "抽屉面板与选集栏同时开着：先关抽屉面板",
            PlayerBackAction.ClosePanel,
            resolvePlayerBack(panelOpen = true, hasParentPanel = false, sidePanelOpen = true),
        )
    }

    @Test
    fun centerCluster_neverOverlapsLockKey() {
        // 锁定键 = 48dp 键 + 右侧 12dp 留白，固定在画面区右缘垂直居中；
        // 中央簇居中排布，因此不重叠条件是：簇宽 ≤ 画面区宽 − 2×(48+12)
        val lockReserve = 2f * (48f + 12f)
        listOf(280f, 305f, 320f, 360f, 411f, 600f, 800f, 1280f).forEach { width ->
            val cluster = playerCenterSpec(width).totalWidthDp
            assertTrue(
                "画面区 $width dp 时中央簇 $cluster dp 会与右缘锁定键重叠",
                cluster <= width - lockReserve,
            )
        }
    }

    @Test
    fun centerCluster_keepsPlayKeyLargest() {
        listOf(280f, 360f, 420f, 800f).forEach { width ->
            val spec = playerCenterSpec(width)
            assertTrue(
                "画面区 $width dp：主播放键必须仍是簇里最大的键",
                spec.playSizeDp > spec.transportSizeDp,
            )
        }
    }

    // ---------- W67b：结束时间进左下工具行后的键集分级 ----------

    @Test
    fun bottomKeys_narrowPhoneWithEndTime_dropsDecode() {
        // K60 竖屏 411dp：6 键 + 结束时间超预算 → 省「解码」，保证结束时间完整
        val spec = playerControlSpec(411f)
        assertEquals(
            "窄窗保留 音轨 · 字幕 · 倍率 · 详细信息 · 播放顺序 + 结束时间（顺序不变）",
            listOf(
                PlayerBottomKey.Audio,
                PlayerBottomKey.Subtitle,
                PlayerBottomKey.Speed,
                PlayerBottomKey.Info,
                PlayerBottomKey.Repeat,
            ),
            playerBottomKeysForWidth(
                widthDp = 411f,
                expandedHitTargets = false,
                hasEndTime = true,
                spec = spec,
            ),
        )
    }

    @Test
    fun bottomKeys_narrowPhoneWithoutEndTime_keepsAllKeys() {
        // 时长未知 / 直播：结束时间不占位 → 5 键照旧（W17 行为不回归）
        val spec = playerControlSpec(411f)
        assertEquals(
            PLAYER_BOTTOM_KEY_ORDER,
            playerBottomKeysForWidth(
                widthDp = 411f,
                expandedHitTargets = false,
                hasEndTime = false,
                spec = spec,
            ),
        )
    }

    @Test
    fun bottomKeys_wideWindows_keepAllKeys() {
        // K60 全屏横屏（914dp）与 Pad 5 横屏（1137dp）：扩展命中框 + 结束时间仍放得下
        val phoneLandscape = playerControlSpec(914f)
        assertEquals(
            PLAYER_BOTTOM_KEY_ORDER,
            playerBottomKeysForWidth(
                914f,
                expandedHitTargets = true,
                hasEndTime = true,
                spec = phoneLandscape,
            ),
        )
        val tablet = playerControlSpec(1137f)
        assertEquals(
            PLAYER_BOTTOM_KEY_ORDER,
            playerBottomKeysForWidth(
                1137f,
                expandedHitTargets = true,
                hasEndTime = true,
                spec = tablet,
            ),
        )
    }

    @Test
    fun bottomKeys_tierBoundaryFollowsWidthBudget() {
        val spec = playerControlSpec(600f)
        val fullBudget =
            spec.bottomRowWidthDp(expandedHitTargets = true, withEndTime = true) +
                spec.toolRowPaddingDp * 2f
        // 600dp 档按「6 键扩展命中框 + 结束时间」的真实预算判断是否省解码键。
        assertEquals(
            "刚好放得下（含端点）时 6 键齐全",
            PLAYER_BOTTOM_KEY_ORDER,
            playerBottomKeysForWidth(
                fullBudget,
                expandedHitTargets = true,
                hasEndTime = true,
                spec = spec,
            ),
        )
        assertEquals(
            "差 1dp 就退到 5 键（省解码）",
            PLAYER_BOTTOM_KEY_ORDER.filter { it != PlayerBottomKey.Decode },
            playerBottomKeysForWidth(
                fullBudget - 1f,
                expandedHitTargets = true,
                hasEndTime = true,
                spec = spec,
            ),
        )
    }

    @Test
    fun bottomKeyTiers_keepOrderAndOnlyDropDecode() {
        assertEquals("两级档位：全量 / 省解码", 2, PLAYER_BOTTOM_KEY_TIERS.size)
        assertEquals("第一档就是全量键行（顺序不变）", PLAYER_BOTTOM_KEY_ORDER, PLAYER_BOTTOM_KEY_TIERS[0])
        assertEquals(
            "第二档只省「解码」，其余入口与顺序不变",
            listOf(
                PlayerBottomKey.Audio,
                PlayerBottomKey.Subtitle,
                PlayerBottomKey.Speed,
                PlayerBottomKey.Info,
                PlayerBottomKey.Repeat,
            ),
            PLAYER_BOTTOM_KEY_TIERS[1],
        )
    }

    @Test
    fun bottomKeys_degradedTierIsJudgedWithItsOwnWidth() {
        // 2.0.3-F4：降级后必须用「5 键的真实行宽」再判一次——以前（实现与注释不符时）5 键形态会被 6 键预算误判
        val spec = playerControlSpec(411f)
        val fiveKeyBudget =
            spec.bottomRowWidthDp(
                expandedHitTargets = false,
                withEndTime = true,
                keyCount = 5,
            ) + spec.toolRowPaddingDp * 2f
        val sixKeyBudget =
            spec.bottomRowWidthDp(expandedHitTargets = false, withEndTime = true) +
                spec.toolRowPaddingDp * 2f
        val degraded = PLAYER_BOTTOM_KEY_ORDER.filter { it != PlayerBottomKey.Decode }
        assertTrue("前提：6 键预算必须比 5 键预算宽", sixKeyBudget > fiveKeyBudget)

        assertEquals(
            "刚好放得下 5 键（放不下 6 键）的窄窗：停在降级档，不继续隐藏入口",
            degraded,
            playerBottomKeysForWidth(
                fiveKeyBudget,
                expandedHitTargets = false,
                hasEndTime = true,
                spec = spec,
            ),
        )
        assertEquals(
            "连 5 键也差 1dp：同样停在降级档（键行横向滚动兜底）",
            degraded,
            playerBottomKeysForWidth(
                fiveKeyBudget - 1f,
                expandedHitTargets = false,
                hasEndTime = true,
                spec = spec,
            ),
        )
    }

    // ---------- W67b：竖屏内容区收起后的画面区 ----------

    @Test
    fun bottomContentCollapsed_letsVideoFillTheWindow() {
        val expanded =
            PlayerLayoutContext(
                chrome = PlayerChromeLayout.SplitPortrait,
                windowWidthDp = 411,
                windowHeightDp = 914,
            )
        assertTrue("展开态：竖屏有常驻内容区", expanded.hasBottomContent)
        assertEquals(
            "展开态画面区 = max(16:9, 42% 窗口高)",
            maxOf(411 * 9 / 16, 914 * 42 / 100),
            expanded.videoHeightDp,
        )

        val collapsed = expanded.copy(bottomContentExpanded = false)
        assertFalse("收起态：内容区不占位", collapsed.hasBottomContent)
        assertEquals("收起态画面区铺满整窗", 914, collapsed.videoHeightDp)
    }
}

/** 2.0.6 P02：纯图标、唯一倍速入口、右下尾项和同步图标的最小静态契约。 */
class PlayerControlVisualContractTest {
    @Test
    fun speedAccessibilityDescription_keepsCurrentRate() {
        assertEquals(
            "倍速 ${formatSpeed(1.5f)}",
            playerSpeedControlDescription(label = "倍速", speed = 1.5f),
        )
    }

    @Test
    fun bottomBar_keepsSpeedCallbackAndOnlyEndTimeBeforeFullscreen() {
        val source = playerControlOverlaySource().readText(Charsets.UTF_8)
        val bottomBar =
            source
                .substringAfter("private fun PlayerBottomBar(")
                .substringBefore(" * 小窗（Compact）的工具行")

        assertTrue("左下唯一倍速按钮必须仍回调 onSpeed", bottomBar.contains("onClick = onSpeed"))
        assertTrue("结束时刻必须仍在右下", bottomBar.contains("text = endTimeText"))
        assertTrue("全屏按钮必须仍在右下", bottomBar.contains("onClick = onToggleFullscreen"))
        assertFalse("右侧重复的 1× 徽标必须移除", bottomBar.contains("PlayerSpeedBadge"))
        assertFalse("右侧不再输出睡眠文字", bottomBar.contains("player_controls_label_sleep"))
        assertTrue(
            "进度 / 工具区必须从现有底部留白下移 8dp",
            source.contains("private val PLAYER_BOTTOM_CONTROLS_DOWN_SHIFT = 8.dp"),
        )
        assertTrue("折叠下屏使用顶部留白完成同一下移", bottomBar.contains("if (topAligned)"))
    }

    @Test
    fun mainControlButtons_useOutlinedIconOnlyStyle() {
        val source = playerControlOverlaySource().readText(Charsets.UTF_8)
        val iconButton =
            source
                .substringAfter("internal fun PlayerIconButton(")
                .substringBefore("private fun SkipSegmentChip")

        assertTrue("主控制层必须走 iconOnly 分支", iconButton.contains("if (iconOnly)"))
        assertTrue("纯图标仍要深色轮廓", iconButton.contains("OutlinedPlayerIcon("))
        assertFalse("旧工具文字渲染必须删除", iconButton.contains("if (label != null)"))
        assertTrue("主工具调用必须显式选择纯图标", source.contains("iconOnly = true"))
    }

    @Test
    fun requiredToolIcons_keepExistingResources() {
        val source = playerControlOverlaySource().readText(Charsets.UTF_8)

        listOf(
                "CoreR.drawable.ic_speaker",
                "CoreR.drawable.ic_closed_caption",
                "CoreR.drawable.ic_aspect",
                "PlayerR.drawable.ic_player_pip",
                "PlayerR.drawable.ic_player_speed",
                "CoreR.drawable.ic_repeat",
            )
            .forEach { resource -> assertTrue("缺少既定图标资源 $resource", source.contains(resource)) }
    }

    @Test
    fun syncPlay_usesDedicatedVectorAndLoopKeepsRepeatVector() {
        val source = playerControlOverlaySource().readText(Charsets.UTF_8)
        val syncDrawable = playerSyncDrawableSource()

        assertEquals(
            "SyncPlay 顶栏和小窗各用一次专用图标",
            2,
            Regex("""PlayerR\.drawable\.ic_player_sync""").findAll(source).count(),
        )
        assertTrue("循环模式继续使用环形双箭头 ic_repeat", source.contains("CoreR.drawable.ic_repeat"))
        assertTrue(
            "同步图标资源必须包含双人轮廓与播放三角",
            syncDrawable.contains("M7,4.5 A3,3") &&
                syncDrawable.contains("M15.5,14.5 L21,17.25 L15.5,20 Z"),
        )
        assertEquals(
            "同步观看入口仍由原能力开关控制",
            2,
            Regex("""if \(syncPlayAvailable\)""").findAll(source).count(),
        )
    }

    private fun playerControlOverlaySource(): File =
        listOf(
                File(
                    "app/phone/src/main/java/com/zhangwenkang/cinefin/presentation/player/" +
                        "PlayerControlOverlay.kt"
                ),
                File(
                    "src/main/java/com/zhangwenkang/cinefin/presentation/player/" +
                        "PlayerControlOverlay.kt"
                ),
            )
            .firstOrNull(File::isFile) ?: error("无法定位 PlayerControlOverlay.kt")

    private fun playerSyncDrawableSource(): String =
        listOf(
                File("player/local/src/main/res/drawable/ic_player_sync.xml"),
                File("../../player/local/src/main/res/drawable/ic_player_sync.xml"),
            )
            .first(File::isFile)
            .readText(Charsets.UTF_8)
}

/** Robolectric 截图在当前模块返回空画布，因此从动画属性边界钉住回归：过渡里没有位置变换时，所有 alpha 中间帧与完成帧共用同一布局坐标。 */
class PlayerControlChromeMotionTest {
    @Test
    fun chromeLayer_animatesOnlyAlphaWithExistingTiming() {
        val source =
            playerControlOverlaySource()
                .readText(Charsets.UTF_8)
                .substringAfter("internal fun PlayerControlChromeLayer(")
                .substringBefore("fun PlayerControlOverlay(")

        assertTrue("主控制层必须存在", source.isNotBlank())
        assertEquals("入场时长必须保持 200ms", 200, CinefinMotion.Fast)
        assertTrue(
            "入场必须保持 200ms Standard 淡入",
            source.contains("fadeIn(tween(CinefinMotion.Fast, easing = CinefinMotion.Standard))"),
        )
        assertTrue(
            "退场必须保持 150ms Accelerate 淡出",
            source.contains("fadeOut(tween(150, easing = CinefinMotion.Accelerate))"),
        )
        listOf(
                "slideInVertically",
                "slideOutVertically",
                "slideInHorizontally",
                "slideOutHorizontally",
                "scaleIn",
                "scaleOut",
                "translationX",
                "translationY",
            )
            .forEach { positionAnimation ->
                assertFalse(
                    "主控制层只能用 alpha，不能带动画 `$positionAnimation`",
                    source.contains(positionAnimation),
                )
            }
    }

    private fun playerControlOverlaySource(): File =
        listOf(
                File(
                    "app/phone/src/main/java/com/zhangwenkang/cinefin/presentation/player/" +
                        "PlayerControlOverlay.kt"
                ),
                File(
                    "src/main/java/com/zhangwenkang/cinefin/presentation/player/" +
                        "PlayerControlOverlay.kt"
                ),
            )
            .firstOrNull(File::isFile) ?: error("无法定位 PlayerControlOverlay.kt")
}
