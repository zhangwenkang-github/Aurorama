package com.zhangwenkang.cinefin.presentation.player

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PlayerControlChromeTransitionTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun chromeDrawingStateCoversExitCompletion() {
        compose.mainClock.autoAdvance = false
        var controlsVisible by mutableStateOf(true)
        var drawing = true
        var stateSnapshot = ""

        compose.setContent {
            val transition = rememberPlayerChromeTransition(controlsVisible)
            val currentDrawing = transition.isDrawing
            val currentSnapshot =
                "current=${transition.currentState} target=${transition.targetState} " +
                    "idle=${transition.isIdle}"
            SideEffect {
                drawing = currentDrawing
                stateSnapshot = currentSnapshot
            }
            PlayerControlChromeLayer(visibleState = transition) {
                Box(Modifier.size(8.dp).testTag("chrome"))
            }
        }
        compose.mainClock.advanceTimeByFrame()
        assertTrue("初始可见时宿主可绘制", drawing)
        compose.onNodeWithTag("chrome").assertExists()

        compose.runOnIdle { controlsVisible = false }
        compose.mainClock.advanceTimeByFrame()
        assertTrue("退场启动时宿主不得提前隐藏", drawing)
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("150ms 退场中主控件仍在绘制", drawing)
        compose.onNodeWithTag("chrome").assertExists()

        repeat(16) { compose.mainClock.advanceTimeByFrame() }
        assertFalse("退场完成后宿主才可隐藏；$stateSnapshot", drawing)
        compose.onNodeWithTag("chrome").assertDoesNotExist()
    }

    @Test
    fun newVisibleTargetRestoresDrawing() {
        val transition = MutableTransitionState(false)

        assertFalse("稳态隐藏允许宿主退出合成", transition.isDrawing)

        transition.targetState = true

        assertTrue("出现新显示目标后宿主立即恢复可绘制", transition.isDrawing)
    }

    @Test
    fun chromeReversalDuringExitKeepsDrawing() {
        compose.mainClock.autoAdvance = false
        var controlsVisible by mutableStateOf(true)
        var drawing = true

        compose.setContent {
            val transition = rememberPlayerChromeTransition(controlsVisible)
            val currentDrawing = transition.isDrawing
            SideEffect { drawing = currentDrawing }
            PlayerControlChromeLayer(visibleState = transition) {
                Box(Modifier.size(8.dp).testTag("chrome"))
            }
        }
        compose.mainClock.advanceTimeByFrame()

        compose.runOnIdle { controlsVisible = false }
        compose.mainClock.advanceTimeByFrame()
        repeat(4) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("退场中主控件仍在绘制", drawing)

        compose.runOnUiThread { controlsVisible = true }
        repeat(2) { compose.mainClock.advanceTimeByFrame() }
        assertTrue("退场中快速反转仍保持宿主可绘制", drawing)
        compose.onNodeWithTag("chrome").assertExists()
    }

    @Test
    fun hostVisibilityUnionsIndependentLayersWithoutTouchVisible() {
        val hidden =
            PlayerOverlayRegions(
                controlsVisible = false,
                chromeDrawing = false,
                panelOpen = false,
                locked = false,
                errorVisible = false,
                buffering = false,
                centerLoadingKeyVisible = false,
                skipChipVisible = false,
                debugOverlayVisible = false,
            )
        assertFalse("所有绘制层都结束时宿主可隐藏", hidden.shouldKeepComposition(false))
        assertFalse(
            "逻辑触摸可见性不能替代真实绘制状态",
            hidden.copy(controlsVisible = true).shouldKeepComposition(false),
        )

        listOf(
                "主控件退场" to hidden.copy(chromeDrawing = true),
                "面板" to hidden.copy(panelOpen = true),
                "锁屏" to hidden.copy(locked = true),
                "错误" to hidden.copy(errorVisible = true),
                "缓冲" to hidden.copy(buffering = true),
                "中心加载键" to hidden.copy(centerLoadingKeyVisible = true),
                "跳过片头" to hidden.copy(skipChipVisible = true),
                "Debug" to hidden.copy(debugOverlayVisible = true),
            )
            .forEach { (name, regions) ->
                assertTrue("$name 是独立绘制层", regions.shouldKeepComposition(false))
            }
        assertTrue("侧栏、竖向内容、折叠和 Compact 保持合成", hidden.shouldKeepComposition(true))
    }

    @Test
    fun centerBufferingKeepsSingleClickableLoadingKey() {
        compose.setContent {
            CinefinTheme {
                Box {
                    PlayerCenterPlayAction(
                        isPlaying = false,
                        buffering = true,
                        size = 70.dp,
                        onClick = {},
                    )
                    PlayerPlayKey(
                        isPlaying = false,
                        onClick = {},
                        size = 70.dp,
                        buffering = true,
                    )
                }
            }
        }

        compose.onAllNodes(hasClickAction()).assertCountEquals(1)
    }

    @Test
    fun centerLoadingKeyIsVisibleUntilFailurePanelOrLockIntercepts() {
        assertTrue(
            playerCenterLoadingKeyVisible(
                loading = true,
                locked = false,
                panelOpen = false,
                playerErrorVisible = false,
                seekFailureVisible = false,
            )
        )
        assertFalse(
            playerCenterLoadingKeyVisible(
                loading = false,
                locked = false,
                panelOpen = false,
                playerErrorVisible = false,
                seekFailureVisible = false,
            )
        )
        assertFalse(
            playerCenterLoadingKeyVisible(
                loading = true,
                locked = true,
                panelOpen = false,
                playerErrorVisible = false,
                seekFailureVisible = false,
            )
        )
        assertFalse(
            playerCenterLoadingKeyVisible(
                loading = true,
                locked = false,
                panelOpen = true,
                playerErrorVisible = false,
                seekFailureVisible = false,
            )
        )
        assertFalse(
            playerCenterLoadingKeyVisible(
                loading = true,
                locked = false,
                panelOpen = false,
                playerErrorVisible = true,
                seekFailureVisible = false,
            )
        )
        assertFalse(
            playerCenterLoadingKeyVisible(
                loading = true,
                locked = false,
                panelOpen = false,
                playerErrorVisible = false,
                seekFailureVisible = true,
            )
        )
    }
}
