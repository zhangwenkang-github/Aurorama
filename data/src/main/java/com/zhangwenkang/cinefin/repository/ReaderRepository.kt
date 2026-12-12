package com.zhangwenkang.cinefin.repository

import java.io.File
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.StateFlow
import okhttp3.OkHttpClient

/**
 * 阅读器数据契约（ARCHITECTURE §5.1）。
 *
 * 服务端进度走 Jellyfin UserData 白名单接口；`locatorJson` 保存 Readium 的精确位置。 本地存储仍是应用私有 JSON 文件（W3-R1 决策
 * D11：Room 迁移待 R2-LYRICS 释放数据库版本后再做，见 READER_PLAN）。
 */
interface ReaderRepository {
    /**
     * 打开书籍用：本地已有直接命中，否则整本下载到应用私有目录。
     *
     * W77-3：`onProgress`（0.0–1.0）只在**确实发生整本下载**时上报，且下载开始前先给一次 `0f`（长度未知的响应也能进「下载中」 状态）；本地已有文件时只给一次
     * `1f` 后立即返回 —— 调用方据此在 Loading 态显示「下载中 xx%」（PDF / 未知格式 / 离线回退 都走这条路径），不会为本地命中的书闪一次「下载中 100%」。
     */
    suspend fun ensureLocalFile(itemId: UUID, onProgress: (Float) -> Unit = {}): File

    /**
     * W77 阅读流式：未下载书籍的远程读取入口（`GET /Items/{id}/Download` + 访问令牌）。
     *
     * 没有登录会话 / 服务器地址时返回 null，调用方按既有「整本下载」路径处理。
     */
    suspend fun remoteBookSource(itemId: UUID): RemoteBookSource?

    /**
     * W77 阅读流式：阅读页远程资产共用的 OkHttp 客户端（已应用应用级 TOFU 自签证书信任）。
     *
     * Readium 自带的 `DefaultHttpClient` 走 `HttpURLConnection` + 系统信任库，拿不到本应用的 TOFU 信任， 因此远程 EPUB
     * 必须复用这里的客户端。调用方应在其基础上派生独立的 `Dispatcher` / `ConnectionPool`（避免「离开阅读页取消在途请求」时误伤其它网络任务）。
     */
    fun readerHttpClient(): OkHttpClient

    /** 显式下载（离线阅读 EB-11）：`onProgress` 为 0.0–1.0。 */
    suspend fun downloadLocalFile(itemId: UUID, onProgress: (Float) -> Unit = {}): File

    /** 书籍整本下载任务表；真源为 `bookDownloadTasks` DAO，进程重建后仍可恢复。 */
    val bookDownloads: StateFlow<List<BookDownloadTask>>

    /**
     * W7-T3（V2-DOWNLOAD-21 书籍侧）：暂停在途整本下载。
     *
     * 取消在途请求但保留 `.part` 与已下载字节；返回 true = 确实暂停了一个活动任务。书籍删除 receipt 不可暂停。
     */
    suspend fun pauseBookDownload(itemId: UUID): Boolean = false

    /** W7-T3（V2-DOWNLOAD-22 书籍侧）：从暂停点继续（Range 续传）；只有 `PAUSED` 任务可继续。 */
    suspend fun resumeBookDownload(
        itemId: UUID,
        title: String? = null,
    ): Boolean = false

    /** W7-T3（V2-DOWNLOAD-23 书籍侧）：失败任务手动重试（重新入队并做残片续传检测）。 */
    suspend fun retryBookDownload(
        itemId: UUID,
        title: String? = null,
    ): Boolean = false

    /**
     * W80（#23）：把整本下载登记为**后台任务**（App 作用域，离开阅读页 / 切换页面都不会取消）。
     *
     * [downloadLocalFile] 为避免出现第二套 Range / 恢复协议，也复用同一持久任务；是否等待完成只影响调用方，执行与文件提交始终由 App 作用域协调器持有。
     */
    suspend fun enqueueBookDownload(
        itemId: UUID,
        title: String? = null,
    ): BookDownloadEnqueueResult

    /**
     * 等待（必要时先入队）某本书的整本下载，`onProgress` 为 0.0–1.0。
     *
     * 若另一入口刚完成并让任务返回 [BookDownloadEnqueueResult.AlreadyDownloaded]，必须在有限 deadline 内返回实际文件。
     */
    suspend fun awaitBookDownload(
        itemId: UUID,
        title: String? = null,
        onProgress: (Float) -> Unit = {},
    ): File

    /** W80（#23）：取消进行中的后台下载任务（没有任务时无操作）。 */
    fun cancelBookDownload(itemId: UUID)

    /**
     * W80b（D2）：取消并把任务**记录**从任务表移除（含已失败的结束态任务）。
     *
     * 下载页删除书籍条目走这里：失败的记录不会自己消失，只取消是不够的。
     */
    fun removeBookDownload(itemId: UUID)

    /** 本地已下载书籍信息；未下载返回 null。 */
    suspend fun localFile(itemId: UUID): LocalBookFile?

    /** 当前来源可用的本地书籍，用于在线书架和搜索的下载状态。 */
    suspend fun listCurrentSourceFiles(): List<LocalBookFile> = listLocalFiles()

    /** 当前来源任务。下载管理应继续使用完整的 [bookDownloads]。 */
    fun currentSourceBookTasks(): List<BookDownloadTask> = bookDownloads.value

    /** 在线路径按已冻结的来源核对文件，供书封生成使用。 */
    suspend fun verifiedLocalBook(itemId: UUID, namespace: MetadataNamespace): File? = null

    /** W34 下载列表：全部已离线书籍（下载页「书籍」层级用）。 */
    suspend fun listLocalFiles(): List<LocalBookFile>

    /**
     * 删除书籍本地文件。完成文件若已带 canonical owner，必须同时传入 [canonicalKey]，防止同 item 多来源时误删。
     *
     * 不传 canonicalKey 的裸 itemId 仅在唯一 owner 时允许；存在多个 owner 时返回
     * [BookDownloadDeleteResult.AmbiguousOwnership]，且不落任何文件 / provenance 副作用。
     */
    suspend fun deleteLocalFile(
        itemId: UUID,
        canonicalKey: String? = null,
    ): BookDownloadDeleteResult

    suspend fun getReadingProgress(itemId: UUID): ReadingProgress?

    /**
     * W6-T10（READER-39）：本机全部阅读进度的快照，按 `updatedAt` 倒序（书架「最近阅读」行）。
     *
     * 只读本地 `reader/progress.json`（不逐本查服务器）：最近阅读是「你在这台设备上读到哪」， 离线与本地导入书同样适用。默认空列表 = 既有实现 / 测试 fake
     * 零改动。
     */
    suspend fun listReadingProgress(limit: Int = 50): List<ReadingProgress> = emptyList()

    suspend fun saveReadingProgress(itemId: UUID, progress: ReadingProgress)

    /** 联网回传待同步进度，返回成功条数（EB-9）。 */
    suspend fun flushPendingProgress(): Int

    /** 待同步进度条数，用于阅读页提示与定时重试。 */
    suspend fun pendingProgressCount(): Int

    suspend fun getBookmarks(itemId: UUID): List<ReaderBookmark>

    suspend fun saveBookmark(bookmark: ReaderBookmark)

    suspend fun deleteBookmark(itemId: UUID, bookmarkId: String)
}

/** W77 阅读流式：远程书籍读取入口。 */
data class RemoteBookSource(
    /** `/Items/{id}/Download`（支持 HTTP Range）。 */
    val url: String,
    /** Jellyfin 访问令牌；注入方式见 `JellyfinAuth`（`Authorization: MediaBrowser Token="…"`）。 */
    val token: String,
)

/** 已下载书籍的本地文件信息。W36：`title` 为下载时落盘的书名（缺省 = 旧数据没有标题侧车）。 */
data class LocalBookFile(val itemId: UUID, val sizeBytes: Long, val title: String? = null)

data class ReadingProgress(
    val itemId: UUID,
    val locatorJson: String = "",
    val progression: Double,
    val positionTicks: Long,
    val updatedAt: Instant,
    val pendingSync: Boolean = false,
    /**
     * 该书目的 Jellyfin `RunTimeTicks` 缓存。
     *
     * 书籍的 runtime 常是 1 秒占位值，离线时拿不到；没有缓存会把 ticks 按默认时间轴换算， 回传后服务端进度会明显偏大（见 READER_PLAN §8 踩坑 4 /
     * 12）。
     */
    val runtimeTicks: Long = 0L,
)
