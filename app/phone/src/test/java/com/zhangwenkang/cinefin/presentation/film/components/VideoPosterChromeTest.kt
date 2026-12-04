package com.zhangwenkang.cinefin.presentation.film.components

import com.zhangwenkang.cinefin.core.presentation.dummy.dummyCollections
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyEpisode
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.dummy.dummySeason
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyShow
import org.junit.Assert.assertEquals
import org.junit.Test

/** 2.0.5：视频海报的日期、评分与更多菜单位置只在显式启用的视频海报上切换。 */
class VideoPosterChromeTest {

    @Test
    fun `enabled video cards hide the date and put rating and menu on the poster`() {
        listOf(dummyMovie, dummyShow, dummySeason, dummyEpisode).forEach { item ->
            assertEquals(
                VideoPosterChromePolicy(
                    showDateInCaption = false,
                    showRatingOnPoster = true,
                    showMenuOnPoster = true,
                ),
                videoPosterChromePolicy(item = item, enabled = true),
            )
        }
    }

    @Test
    fun `default cards preserve the existing caption layout`() {
        assertEquals(
            VideoPosterChromePolicy.Caption,
            videoPosterChromePolicy(item = dummyMovie, enabled = false),
        )
    }

    @Test
    fun `non video cards keep their existing layout even when the flag is enabled`() {
        assertEquals(
            VideoPosterChromePolicy.Caption,
            videoPosterChromePolicy(item = dummyCollections.first(), enabled = true),
        )
    }
}
