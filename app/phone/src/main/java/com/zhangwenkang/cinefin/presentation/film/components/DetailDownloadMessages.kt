package com.zhangwenkang.cinefin.presentation.film.components

import android.content.Context
import com.zhangwenkang.cinefin.core.R as CoreR
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadConnectionCondition
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadEvent
import com.zhangwenkang.cinefin.film.presentation.detail.DetailDownloadRules
import com.zhangwenkang.cinefin.settings.domain.AppPreferences

/** W51：详情页下载事件 → Snackbar 文案（三态「已加入下载队列 / 已在队列 / 已下载」+ 批量 / 失败）。 */
internal fun downloadEventMessage(context: Context, event: DetailDownloadEvent): String =
    when (event) {
        DetailDownloadEvent.AddedToQueue -> context.getString(CoreR.string.detail_download_added)
        DetailDownloadEvent.AlreadyQueued ->
            context.getString(CoreR.string.detail_download_already_queued)
        DetailDownloadEvent.AlreadyDownloaded ->
            context.getString(CoreR.string.detail_download_already_downloaded)
        is DetailDownloadEvent.BatchAdded ->
            context.getString(CoreR.string.detail_download_batch_added, event.added)
        is DetailDownloadEvent.BatchSkipped ->
            when {
                event.downloaded > 0 && event.queued > 0 ->
                    context.getString(CoreR.string.detail_download_batch_none_mixed)
                event.downloaded > 0 ->
                    context.getString(CoreR.string.detail_download_batch_none_downloaded)
                event.queued > 0 ->
                    context.getString(CoreR.string.detail_download_batch_none_queued)
                else -> context.getString(CoreR.string.detail_download_batch_empty)
            }
        is DetailDownloadEvent.Failed ->
            event.reason?.asString(context.resources)
                ?: context.getString(CoreR.string.detail_download_failed)
    }

/**
 * W60b：该事件是否附带「查看」动作（跳下载页）。
 *
 * 失败事件不给动作——失败时引导用户去下载页没有意义，先把失败信息读完整。
 */
internal fun DetailDownloadEvent.showsViewAction(): Boolean = this !is DetailDownloadEvent.Failed

/** 从确认框打开当下的下载设置读取连接条件，不新增偏好键，也不以当前网络替代设置。 */
internal fun batchDownloadConnectionCondition(context: Context): DetailDownloadConnectionCondition {
    val preferences =
        AppPreferences(
            context.getSharedPreferences(
                context.packageName + "_preferences",
                Context.MODE_PRIVATE,
            )
        )
    return DetailDownloadRules.connectionCondition(
        allowMobileData = preferences.getValue(preferences.downloadOverMobileData),
        allowRoaming = preferences.getValue(preferences.downloadWhenRoaming),
    )
}
