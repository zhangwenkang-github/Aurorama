package com.zhangwenkang.cinefin.presentation.player

import io.mockk.every
import io.mockk.mockk
import io.mockk.spyk
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerCompactErrorTest {
    companion object {
        init {
            System.setProperty(
                "slf4j.provider",
                "org.slf4j.helpers.NOP_FallbackServiceProvider",
            )
        }
    }

    @Test
    fun terminalErrorCanReceiveTapsAboveTheCompactBar() {
        val container = compactContainer(errorVisible = true)
        assertTrue(container.shouldHandle(160f, 320f))
        assertTrue(container.shouldHandle(50f, 400f))
    }

    @Test
    fun terminalErrorCanBeUsedAfterControlsWereLocked() {
        val container = compactContainer(errorVisible = true)
        container.locked = true
        assertTrue(container.shouldHandle(160f, 320f))
    }

    @Test
    fun normalCompactBarReceivesTouchesAndPictureKeepsItsGestures() {
        val container = compactContainer(errorVisible = false)
        assertFalse(container.shouldHandle(160f, 320f))
        assertTrue(container.shouldHandle(160f, 640f - 96f))
    }

    private fun compactContainer(errorVisible: Boolean): PlayerOverlayContainer {
        // 复用容器真实的触摸判定，只替换 JVM 单测没有 Android 窗口提供的尺寸。
        val container = spyk(mockk<PlayerOverlayContainer>())
        every { container.width } returns 320
        every { container.height } returns 640
        container.chrome = PlayerChromeLayout.Compact
        container.compactBarHeightPx = 96f
        container.controlsVisible = true
        container.errorVisible = errorVisible
        return container
    }
}
