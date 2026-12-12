package com.zhangwenkang.cinefin.presentation.film.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.zhangwenkang.cinefin.R as AppR
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.core.presentation.dummy.dummyEpisode
import com.zhangwenkang.cinefin.core.presentation.theme.CinefinTheme
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadConnectionCondition
import com.zhangwenkang.cinefin.models.FindroidItem
import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class, qualifiers = "w360dp-h720dp")
class BatchDownloadDialogJvmTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `确认框汇总真实待入队画质与连接条件且取消不入队`() {
        val context = RuntimeEnvironment.getApplication()
        val scopeName = "雾港来信 · 第 1 季"
        val pending = dummyEpisode.copy(id = UUID.randomUUID(), name = "待入队")
        val downloaded = dummyEpisode.copy(id = UUID.randomUUID(), name = "已下载")
        val queued = dummyEpisode.copy(id = UUID.randomUUID(), name = "队列中")
        var confirmed: List<FindroidItem>? = null
        var dismissed by mutableStateOf(false)

        compose.setContent {
            CinefinTheme {
                if (!dismissed) {
                    BatchDownloadDialog(
                        title = context.getString(AppR.string.batch_download_title_selected),
                        scopeName = scopeName,
                        episodes = listOf(pending, downloaded, queued, pending),
                        downloadedIds = setOf(downloaded.id),
                        queuedIds = setOf(queued.id),
                        explicitItemIds = setOf(pending.id, downloaded.id, queued.id),
                        isLoading = false,
                        loadFailed = false,
                        connectionCondition = DetailDownloadConnectionCondition.WIFI_ONLY,
                        showLimitControl = false,
                        onRetryLoad = {},
                        onConfirm = { confirmed = it },
                        onDismiss = { dismissed = true },
                    )
                }
            }
        }

        compose.onNodeWithText(scopeName).assertIsDisplayed()
        compose
            .onNodeWithText(context.getString(AppR.string.batch_download_pending_value, 1))
            .assertIsDisplayed()
        compose
            .onNodeWithText(
                context.getString(
                    AppR.string.batch_download_quality_original_resolution,
                    "1920 × 1080",
                )
            )
            .assertIsDisplayed()
        compose
            .onNodeWithText(context.getString(AppR.string.batch_download_connection_wifi_only))
            .assertIsDisplayed()

        compose.onNodeWithText(context.getString(CoreR.string.cancel)).performClick()

        compose.onNodeWithText(scopeName).assertDoesNotExist()
        assertTrue(dismissed)
        assertEquals(null, confirmed)
    }

    @Test
    fun `确认只提交去重后的实际待入队条目`() {
        val context = RuntimeEnvironment.getApplication()
        val scopeName = "第 1 季"
        val pending = dummyEpisode.copy(id = UUID.randomUUID())
        val downloaded = dummyEpisode.copy(id = UUID.randomUUID())
        var confirmed by mutableStateOf<List<FindroidItem>?>(null)

        compose.setContent {
            CinefinTheme {
                if (confirmed == null) {
                    BatchDownloadDialog(
                        title = context.getString(AppR.string.batch_download_title_selected),
                        scopeName = scopeName,
                        episodes = listOf(pending, pending, downloaded),
                        downloadedIds = setOf(downloaded.id),
                        queuedIds = emptySet(),
                        explicitItemIds = null,
                        isLoading = false,
                        loadFailed = false,
                        connectionCondition = DetailDownloadConnectionCondition.MOBILE_DATA_ALLOWED,
                        showLimitControl = false,
                        onRetryLoad = {},
                        onConfirm = { confirmed = it },
                        onDismiss = {},
                    )
                }
            }
        }

        compose
            .onNodeWithText(context.getString(CoreR.string.detail_download_batch_confirm))
            .performClick()

        compose.onNodeWithText(scopeName).assertDoesNotExist()
        assertEquals(listOf(pending.id), confirmed?.map { item -> item.id })
    }

    @Test
    fun `连接条件读取当前下载设置`() {
        val context = RuntimeEnvironment.getApplication()
        val preferences =
            context.getSharedPreferences(
                context.packageName + "_preferences",
                android.content.Context.MODE_PRIVATE,
            )
        preferences
            .edit()
            .putBoolean("pref_downloads_mobile_data", false)
            .putBoolean("pref_downloads_roaming", true)
            .commit()

        assertEquals(
            DetailDownloadConnectionCondition.WIFI_ONLY,
            batchDownloadConnectionCondition(context),
        )

        preferences
            .edit()
            .putBoolean("pref_downloads_mobile_data", true)
            .putBoolean("pref_downloads_roaming", true)
            .commit()

        assertEquals(
            DetailDownloadConnectionCondition.MOBILE_DATA_AND_ROAMING_ALLOWED,
            batchDownloadConnectionCondition(context),
        )
    }
}
