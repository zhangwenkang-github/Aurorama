package com.zhangwenkang.cinefin.music.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 全屏播放器共享五键与 ⋮ 菜单的单入口划分（纯函数）。 */
class MusicNowPlayingActionsRulesTest {

    @Test
    fun `shared row keeps five controls in design order`() {
        assertEquals(
            listOf(
                NowPlayingControlAction.PLAY_MODE,
                NowPlayingControlAction.PREVIOUS,
                NowPlayingControlAction.PLAY_PAUSE,
                NowPlayingControlAction.NEXT,
                NowPlayingControlAction.QUEUE,
            ),
            nowPlayingControlActions(),
        )
    }

    @Test
    fun `menu only carries actions that are not in the bottom row`() {
        val actions = nowPlayingMenuActions(hasSongMeta = true)

        assertEquals(
            listOf(
                NowPlayingMenuAction.FAVORITE,
                NowPlayingMenuAction.EFFECTS,
                NowPlayingMenuAction.LYRICS_SETTINGS,
                NowPlayingMenuAction.SLEEP_TIMER,
            ),
            actions,
        )
    }

    @Test
    fun `menu hides favorite without song metadata`() {
        val actions = nowPlayingMenuActions(hasSongMeta = false)

        assertEquals(
            listOf(
                NowPlayingMenuAction.EFFECTS,
                NowPlayingMenuAction.LYRICS_SETTINGS,
                NowPlayingMenuAction.SLEEP_TIMER,
            ),
            actions,
        )
    }

    @Test
    fun `effects lives in menu and lyrics has no control-row entry`() {
        val actions = nowPlayingMenuActions(hasSongMeta = true)

        assertTrue(NowPlayingMenuAction.EFFECTS in actions)
        assertEquals(5, NowPlayingControlAction.entries.size)
        assertFalse(NowPlayingControlAction.entries.any { it.name.contains("LYRICS") })
    }
}
