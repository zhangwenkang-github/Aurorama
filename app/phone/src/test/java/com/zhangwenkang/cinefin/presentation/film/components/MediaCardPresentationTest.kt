package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.ui.graphics.Color
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyMovie
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinThemes
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 2.0.4 影视卡：图外评分、首页隐藏规则、菜单热区与浅深主题文字对比度。 */
class MediaCardPresentationTest {

    @Test
    fun `home hides rating while library cards keep the same rating copy`() {
        val movie = dummyMovie.copy(communityRating = 8.25f)

        assertEquals("★ 8.3", communityRatingBadgeText(movie, showRating = true))
        assertNull(communityRatingBadgeText(movie, showRating = false))
    }

    @Test
    fun `overflow menu touch target is 48dp`() {
        assertEquals(48f, ItemOverflowMenuTouchSize.value, 0f)
    }

    @Test
    fun `video poster overlay starts at 4dp and reserves the full menu target`() {
        assertEquals(4f, VideoPosterOverlayInset.value, 0f)
        assertEquals(0f, videoPosterOverlayReservedEnd(menuVisible = false).value, 0f)
        assertEquals(52f, videoPosterOverlayReservedEnd(menuVisible = true).value, 0f)
    }

    @Test
    fun `video poster chrome keeps the rating available without a date caption`() {
        val movie = dummyMovie.copy(communityRating = 8.25f, productionYear = 2026)
        val policy = videoPosterChromePolicy(item = movie, enabled = true)

        assertEquals("★ 8.3", communityRatingBadgeText(movie, policy.showRatingOnPoster))
        assertNull(policy.dateText(movie.productionYearOrNull()))
    }

    @Test
    fun `card rating text keeps AA contrast on every themed surface`() {
        CinefinThemes.map.forEach { (themeId, palette) ->
            listOf("dark" to palette.dark, "light" to palette.light).forEach { (mode, colors) ->
                val ratio = contrast(cardRatingTextColor(colors), colors.surface)
                assertTrue(
                    "$themeId.$mode rating contrast was $ratio:1",
                    ratio >= 4.5,
                )
            }
        }
    }

    private fun relativeLuminance(color: Color): Double {
        fun channel(value: Float): Double {
            val normalized = value.toDouble()
            return if (normalized <= 0.03928) {
                normalized / 12.92
            } else {
                ((normalized + 0.055) / 1.055).pow(2.4)
            }
        }
        return 0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)
    }

    private fun contrast(foreground: Color, background: Color): Double {
        val foregroundLuminance = relativeLuminance(foreground)
        val backgroundLuminance = relativeLuminance(background)
        val lighter = maxOf(foregroundLuminance, backgroundLuminance)
        val darker = minOf(foregroundLuminance, backgroundLuminance)
        return (lighter + 0.05) / (darker + 0.05)
    }
}
