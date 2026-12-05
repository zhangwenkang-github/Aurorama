package com.zhangwenkang.cinefin.presentation.utils

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ScrollMemoryRestoreJvmTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun shortDetailContentCannotReplaceItsSavedReturnOffset() {
        val key = "return-to-show-test"
        val offset = 300
        val expanded = mutableStateOf(false)
        lateinit var scroll: ScrollState
        navScrollMemory.rememberScrollOffset(key, offset)
        try {
            compose.setContent {
                scroll = rememberScrollMemoryState(key)
                Box(Modifier.height(180.dp).verticalScroll(scroll)) {
                    Box(Modifier.height(if (expanded.value) 600.dp else 185.dp))
                }
            }

            compose.runOnIdle {
                assertEquals(offset, navScrollMemory.scrollOffset(key))
                expanded.value = true
            }
            compose.runOnIdle { assertEquals(offset, scroll.value) }
        } finally {
            navScrollMemory.rememberScrollOffset(key, 0)
        }
    }
}
