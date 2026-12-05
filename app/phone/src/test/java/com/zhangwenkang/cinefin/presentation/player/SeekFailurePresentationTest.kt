package com.zhangwenkang.cinefin.presentation.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.player.local.domain.SeekConfirmationPolicy
import com.zhangwenkang.cinefin.player.local.domain.SeekFailureReason
import com.zhangwenkang.cinefin.player.local.domain.SeekMediaIdentity
import com.zhangwenkang.cinefin.player.local.domain.SeekState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(
    sdk = [35],
    application = android.app.Application::class,
    qualifiers = "zh-rCN-w840dp-h480dp",
)
class SeekFailurePresentationTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `full screen timeout leaves controls uncovered and retry absent`() {
        var playClicks = 0
        var retryClicks = 0
        compose.setContent {
            CinefinTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Button(
                        onClick = { playClicks++ },
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    ) {
                        Text("播放/暂停")
                    }
                    PlayerSeekFailureOverlay(
                        state = seekFailure(SeekFailureReason.TIMEOUT),
                        showSeekFailure = true,
                        onRetry = { retryClicks++ },
                        modifier =
                            Modifier.align(Alignment.BottomCenter)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }

        compose.onNodeWithText("播放/暂停").assertIsDisplayed().performClick()
        compose.onNodeWithText("定位超时").assertDoesNotExist()
        compose.onNodeWithText("重试").assertDoesNotExist()
        assertEquals(1, playClicks)
        assertEquals(0, retryClicks)
    }

    @Test
    fun `explicit non timeout seek failure keeps its recovery card`() {
        var retries = 0
        val failure = seekFailure(SeekFailureReason.ENGINE_ERROR)
        assertEquals(failure, seekFailureForPresentation(failure, showSeekFailure = true))
        compose.setContent {
            CinefinTheme {
                PlayerSeekFailureOverlay(
                    state = failure,
                    showSeekFailure = true,
                    onRetry = { retries++ },
                )
            }
        }

        compose.onNodeWithText("定位失败").assertIsDisplayed()
        compose.onNodeWithText("重试").assertIsDisplayed().performClick()
        assertEquals(1, retries)
    }

    @Test
    fun `player source error presentation remains independent from hidden seek timeout`() {
        val timeout = seekFailure(SeekFailureReason.TIMEOUT)
        assertNull(seekFailureForPresentation(timeout, showSeekFailure = true))

        val sourceError =
            playbackRecoveryPresentation(
                showPlayerError = true,
                seekFailed = seekFailureForPresentation(timeout, true) != null,
                progressRecovery = false,
            )

        assertTrue(sourceError.forceControlsVisible)
        assertEquals(false, sourceError.canAutoHideControls)
    }

    private fun seekFailure(reason: SeekFailureReason) =
        SeekState.Failed(
            targetMs = 60_000L,
            requestGeneration = 7L,
            sourceEpoch = 2L,
            mediaIdentity = SeekMediaIdentity("item", "source", "fingerprint"),
            reason = reason,
            retryable = true,
            policy =
                SeekConfirmationPolicy(
                    completionTimeoutMs = 30_000L,
                    positionToleranceMs = 1_000L,
                    minimumTargetDisplayMs = 300L,
                ),
        )
}
