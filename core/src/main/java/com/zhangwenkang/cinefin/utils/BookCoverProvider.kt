package com.zhangwenkang.cinefin.utils

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.util.Xml
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.ScratchFile
import com.tom_roush.pdfbox.pdfparser.PDFParser
import com.tom_roush.pdfbox.rendering.PDFRenderer
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.local.LocalThumbnailRules
import com.zhangwenkang.cinefin.network.JellyfinAuth
import com.zhangwenkang.cinefin.network.buildCertificateAwareOkHttpClient
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MetadataNamespace
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import org.xmlpull.v1.XmlPullParser
import timber.log.Timber

/**
 * W59 在线书籍封面自动生成（标准落点，`app:phone` / `modes:film` / `modes:book` 共用）。
 *
 * - **服务器图优先**由调用方判断（[cached] 只在没有服务器图时使用）；
 * - 没有服务器图时懒生成：PDF 首页 / CBZ 第一图 / EPUB 封面；
 * - 下载来源与当前服务器、账号一致时读 `files/books/<itemId>.book`；其余书籍走 `Items/<id>/Download` 的 **HTTP Range**
 *   只读片段（[HttpByteSource]）；
 * - 缓存 `files/book_covers/<账号与条目组合键>.jpg`，失败写 `.fail` 标记（不再重试，UI 回退类型占位图）。
 */
@Singleton
class BookCoverProvider
@Inject
constructor(
    @ApplicationContext private val context: Context,
    private val repository: JellyfinRepository,
    private val jellyfinApi: JellyfinApi,
    private val imageCacheStore: ImageCacheStore,
) {

    private val downloadSidecar = DownloadMediaSidecar(context)
    private val semaphore = Semaphore(BookCoverRules.MAX_CONCURRENT)
    private val failed = ConcurrentHashMap.newKeySet<UUID>()
    /** W77-5：内容层嗅探判定为「远端 PDF」的条目。只在本次进程内记忆（**不落盘**，不写 `.fail`）， 避免同一进程内反复滚动书架时重复嗅探。 */
    private val remotePdfSkipped = ConcurrentHashMap.newKeySet<UUID>()
    private val mutex = Mutex()
    private val inFlight = mutableMapOf<UUID, CompletableDeferred<String?>>()

    private val httpClient: OkHttpClient by lazy {
        buildCertificateAwareOkHttpClient(
            OkHttpClient.Builder()
                .connectTimeout(10, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build(),
            jellyfinApi.certificateTrustStore,
        )
    }

    /** 同步查已生成的封面（Compose 首帧 / 下载页行用）：返回可直接喂给 Coil 的绝对路径。 */
    fun cached(itemId: UUID): String? = scopedKey(itemId)?.let(::cachedFile)

    private fun scopedKey(itemId: UUID): UUID? =
        imageCacheStore.currentNamespaceOrNull()?.let { BookCoverRules.scopedKey(it, itemId) }

    private fun cachedFile(key: UUID): String? =
        BookCoverRules.cacheFile(context.filesDir, key)
            .takeIf { it.isFile && it.length() > 0 }
            ?.absolutePath

    fun isMarkedFailed(itemId: UUID): Boolean = scopedKey(itemId)?.let(::hasFailureMarker) == true

    private fun hasFailureMarker(key: UUID): Boolean {
        if (key in failed) return true
        val marked = BookCoverRules.failureMarker(context.filesDir, key).isFile
        if (marked) failed += key
        return marked
    }

    /**
     * 懒生成（条目可见时调用一次）。
     *
     * 计划（[BookCoverRules.planCover]）：服务器图优先 → 已生成缓存 → 生成 → 失败占位； 生成路径 = 本地已下载书籍优先，其次 HTTP
     * Range；同一条目的并发请求合并为一次生成。
     */
    suspend fun ensureCover(
        itemId: UUID,
        serverImageUrl: String? = null,
        /** W69b：服务器图已确认取不到（404 / 加载失败）时跳过服务器图、直接走生成链路。 */
        serverImageUnavailable: Boolean = false,
        /**
         * W77-5：服务器元数据判定该条目是 PDF（`BookCoverRules.isPdfPath`）。
         *
         * 没有来源可验证的本地副本时直接回退类型占位。PdfBox 解析远端 PDF 会按 256 KB 分块读遍整本。 属于当前账号的已下载 PDF 仍走本地渲染。
         */
        bookIsPdf: Boolean = false,
    ): String? {
        val namespace = imageCacheStore.currentNamespaceOrNull() ?: return null
        val key = BookCoverRules.scopedKey(namespace, itemId)
        val cachedPath = cachedFile(key)
        return when (
            BookCoverRules.planCover(
                serverImageUrl = serverImageUrl,
                generatedPath = cachedPath,
                generationFailed = cachedPath == null && hasFailureMarker(key),
                serverImageUnavailable = serverImageUnavailable,
            )
        ) {
            // 服务器图优先：有服务器图时不需要生成。
            BookCoverRules.CoverSource.SERVER_IMAGE -> null
            BookCoverRules.CoverSource.GENERATED_CACHE -> cachedPath
            BookCoverRules.CoverSource.PLACEHOLDER -> null
            BookCoverRules.CoverSource.GENERATE -> generateOnce(itemId, key, namespace, bookIsPdf)
        }
    }

    private suspend fun generateOnce(
        itemId: UUID,
        key: UUID,
        namespace: MetadataNamespace,
        bookIsPdf: Boolean,
    ): String? {
        val (deferred, owner) =
            mutex.withLock {
                inFlight[key]?.let { it to false }
                    ?: CompletableDeferred<String?>().also { inFlight[key] = it } to true
            }
        if (!owner) return deferred.await()
        return try {
            val result =
                withContext(Dispatchers.IO) {
                    semaphore.withPermit { generate(itemId, key, namespace, bookIsPdf) }
                }
            deferred.complete(result)
            result
        } catch (cancellation: CancellationException) {
            deferred.completeExceptionally(cancellation)
            throw cancellation
        } catch (error: Throwable) {
            deferred.completeExceptionally(error)
            throw error
        } finally {
            mutex.withLock { inFlight.remove(key) }
        }
    }

    // ------------------------------------------------------------ 生成

    private fun generate(
        itemId: UUID,
        key: UUID,
        namespace: MetadataNamespace,
        bookIsPdf: Boolean,
    ): String? {
        if (imageCacheStore.currentNamespaceOrNull() != namespace) return null
        val outcome =
            try {
                extract(itemId, key, namespace, bookIsPdf)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Timber.w(error, "W59 书籍封面生成失败：$itemId")
                ExtractOutcome.Failed
            }
        if (imageCacheStore.currentNamespaceOrNull() != namespace) {
            (outcome as? ExtractOutcome.Cover)?.bitmap?.recycle()
            return null
        }
        val bitmap =
            when (outcome) {
                is ExtractOutcome.Cover -> outcome.bitmap
                // W77-5：远端 PDF 静默跳过——**不写** `.fail`（失败标记只留给真正的失败）。
                ExtractOutcome.Skipped -> {
                    remotePdfSkipped += key
                    return null
                }
                ExtractOutcome.Failed -> null
            }
        if (bitmap == null) {
            markFailed(key)
            return null
        }
        val written = writeCover(key, bitmap)
        bitmap.recycle()
        if (written == null) markFailed(key)
        return written
    }

    private fun extract(
        itemId: UUID,
        key: UUID,
        namespace: MetadataNamespace,
        bookIsPdf: Boolean,
    ): ExtractOutcome {
        val local = verifiedLocalBook(itemId, namespace)
        val isRemote = local == null
        if (isRemote && (bookIsPdf || key in remotePdfSkipped)) return ExtractOutcome.Skipped
        val source =
            local?.let(::FileByteSource)
                ?: openRemoteSource(itemId, namespace)
                ?: return ExtractOutcome.Skipped
        source.use { bytes ->
            val kind = BookCoverRules.detectKind(bytes.readAt(0, PREFIX_BYTES))
            // W77-5 兜底（扩展名判据没拦住：改名 / 命名不符的文件）：远端 PDF 不做封面渲染。
            if (isRemote && kind == BookCoverRules.Kind.PDF) return ExtractOutcome.Skipped
            val bitmap =
                when (kind) {
                    BookCoverRules.Kind.PDF -> pdfCover(bytes)
                    BookCoverRules.Kind.ZIP -> zipCover(bytes)
                    BookCoverRules.Kind.UNKNOWN -> null
                }
            return bitmap?.let { ExtractOutcome.Cover(it) } ?: ExtractOutcome.Failed
        }
    }

    private fun verifiedLocalBook(itemId: UUID, namespace: MetadataNamespace): File? {
        val file = File(context.filesDir, "books/$itemId.book")
        if (!file.isFile || file.length() <= 0L) return null
        val records =
            (downloadSidecar.allRecords() as? DownloadMediaReadResult.Complete)?.records
                ?: return null
        val origin =
            records
                .singleOrNull {
                    it.kind == DownloadMediaKind.BOOK && it.itemId.toUuidOrNull() == itemId
                }
                ?.provenance() ?: return null
        return file.takeIf {
            origin.serverId == namespace.serverId && origin.userId.toString() == namespace.userId
        }
    }

    /** 生成结果：成功出图 / **有意跳过**（远端 PDF，不写 `.fail`）/ 真失败（写 `.fail`）。 */
    private sealed interface ExtractOutcome {
        data class Cover(val bitmap: Bitmap) : ExtractOutcome

        data object Skipped : ExtractOutcome

        data object Failed : ExtractOutcome
    }

    private fun openRemoteSource(itemId: UUID, namespace: MetadataNamespace): ByteSource? {
        if (imageCacheStore.currentNamespaceOrNull() != namespace) return null
        val baseUrl = repository.getBaseUrl().trimEnd('/')
        val token = repository.getAccessToken()
        if (imageCacheStore.currentNamespaceOrNull() != namespace) return null
        val headers = JellyfinAuth.headers(token)
        return HttpByteSource(
            client = httpClient,
            url = "$baseUrl/Items/$itemId/Download",
            headers = headers,
        )
    }

    /** PDF 首页：PdfBox 通过 [PdfBoxRandomAccess] 按需读取，白底渲染后回收。 */
    private fun pdfCover(source: ByteSource): Bitmap? {
        ensurePdfBoxReady()
        val scratchDir = File(context.cacheDir, "book_cover_scratch").apply { mkdirs() }
        val scratch = ScratchFile(scratchDir)
        try {
            val parser = PDFParser(PdfBoxRandomAccess(source), scratch)
            parser.parse()
            val document = parser.getPDDocument() ?: return null
            document.use { doc ->
                if (doc.getNumberOfPages() <= 0) return null
                val page = doc.getPage(0)
                val box = page.getCropBox() ?: page.getMediaBox() ?: return null
                val width = box.getWidth()
                val height = box.getHeight()
                if (width <= 0f || height <= 0f) return null
                val scale = (BookCoverRules.MAX_SIDE_PX / maxOf(width, height)).coerceIn(0.1f, 2f)
                val rendered = PDFRenderer(doc).renderImage(0, scale) ?: return null
                return flattenOnWhite(rendered)
            }
        } finally {
            runCatching { scratch.close() }
        }
    }

    /** 透明底 PDF 渲染结果铺白，避免 JPEG 出黑底。 */
    private fun flattenOnWhite(rendered: Bitmap): Bitmap {
        val flattened =
            Bitmap.createBitmap(rendered.width, rendered.height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(flattened)
        canvas.drawColor(Color.WHITE)
        canvas.drawBitmap(rendered, 0f, 0f, null)
        if (flattened !== rendered) rendered.recycle()
        return flattened
    }

    private fun ensurePdfBoxReady() {
        if (!PDFBoxResourceLoader.isReady()) {
            PDFBoxResourceLoader.init(context.applicationContext)
        }
    }

    /** EPUB / CBZ：只解出封面 / 第一张页图的条目。 */
    private fun zipCover(source: ByteSource): Bitmap? {
        val archive = ZipArchiveReader(source)
        return archive.use { zip ->
            when (BookCoverRules.zipKind(zip.find(EPUB_CONTAINER) != null)) {
                BookCoverRules.ZipKind.EPUB -> epubCover(zip)
                BookCoverRules.ZipKind.CBZ -> cbzCover(zip)
            }
        }
    }

    private fun epubCover(zip: ZipArchiveReader): Bitmap? {
        val opfPath = readEpubOpfPath(zip) ?: return null
        val opfEntry = zip.find(opfPath) ?: return null
        val opf = parseOpf(zip.readBytes(opfEntry, XML_MAX_BYTES))
        val href = EpubCoverRules.selectCoverHref(opf.items, opf.coverMetaId) ?: return null
        val coverPath = EpubCoverRules.resolveHref(opfPath, href)
        val coverEntry =
            zip.find(coverPath)
                ?: zip.entries.firstOrNull { it.name.equals(coverPath, ignoreCase = true) }
                ?: return null
        return decodeThumb(zip.readBytes(coverEntry))
    }

    private fun cbzCover(zip: ZipArchiveReader): Bitmap? {
        val names =
            zip.entries
                .filter { entry ->
                    LocalThumbnailRules.isComicPageImage(entry.name, false) &&
                        entry.uncompressedSize in 1..BookCoverRules.MAX_ENTRY_BYTES
                }
                .map { it.name }
        val first = LocalThumbnailRules.sortedComicPageNames(names).firstOrNull() ?: return null
        val entry = zip.find(first) ?: return null
        return decodeThumb(zip.readBytes(entry))
    }

    private fun readEpubOpfPath(zip: ZipArchiveReader): String? {
        val container = zip.find(EPUB_CONTAINER) ?: return null
        val xml = zip.readBytes(container, XML_MAX_BYTES)
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && parser.name == "rootfile") {
                val path = parser.getAttributeValue(null, "full-path")
                if (!path.isNullOrBlank()) return path
            }
            event = parser.next()
        }
        return null
    }

    private data class OpfManifest(
        val items: List<EpubCoverRules.ManifestItem>,
        val coverMetaId: String?,
    )

    private fun parseOpf(xml: ByteArray): OpfManifest {
        val items = mutableListOf<EpubCoverRules.ManifestItem>()
        var coverMetaId: String? = null
        val parser = Xml.newPullParser()
        parser.setInput(ByteArrayInputStream(xml), null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG) {
                when (parser.name) {
                    "item" -> {
                        val id = parser.getAttributeValue(null, "id")
                        val href = parser.getAttributeValue(null, "href")
                        if (!id.isNullOrBlank() && !href.isNullOrBlank()) {
                            items +=
                                EpubCoverRules.ManifestItem(
                                    id = id,
                                    href = href,
                                    mediaType =
                                        parser.getAttributeValue(null, "media-type").orEmpty(),
                                    properties =
                                        parser.getAttributeValue(null, "properties").orEmpty(),
                                )
                        }
                    }
                    "meta" -> {
                        if (
                            parser
                                .getAttributeValue(null, "name")
                                .equals(
                                    "cover",
                                    ignoreCase = true,
                                )
                        ) {
                            coverMetaId =
                                parser.getAttributeValue(null, "content")?.takeIf {
                                    it.isNotBlank()
                                }
                        }
                    }
                }
            }
            event = parser.next()
        }
        return OpfManifest(items, coverMetaId)
    }

    // ------------------------------------------------------------ 位图 → 磁盘

    /** 解码页图：先按边界采样降尺寸（长边 ≤ 1024），再统一缩到封面口径（长边 ≤ 512）。 */
    private fun decodeThumb(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (
            bounds.outWidth / (sample * 2) >= DECODE_MAX_SIDE_PX &&
                bounds.outHeight / (sample * 2) >= DECODE_MAX_SIDE_PX
        ) {
            sample *= 2
        }
        val decoded =
            BitmapFactory.decodeByteArray(
                bytes,
                0,
                bytes.size,
                BitmapFactory.Options().apply { inSampleSize = sample },
            ) ?: return null
        return scaleToCover(decoded)
    }

    /** 最长边收到 [BookCoverRules.MAX_SIDE_PX]（已在范围内原样返回）。 */
    private fun scaleToCover(bitmap: Bitmap): Bitmap {
        val size =
            LocalThumbnailRules.thumbSize(
                bitmap.width,
                bitmap.height,
                BookCoverRules.MAX_SIDE_PX,
            ) ?: return bitmap
        if (size.first == bitmap.width && size.second == bitmap.height) return bitmap
        val scaled = runCatching {
            Bitmap.createScaledBitmap(bitmap, size.first, size.second, true)
        }
            .getOrDefault(bitmap)
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }

    /** 写 `files/book_covers/<账号与条目组合键>.jpg`（先写 `.tmp` 再改名，避免半截文件被当命中）。 */
    private fun writeCover(itemId: UUID, bitmap: Bitmap): String? = runCatching {
        val dir = BookCoverRules.cacheDir(context.filesDir).apply { mkdirs() }
        val target = BookCoverRules.cacheFile(context.filesDir, itemId)
        val temporary = File(dir, "${target.name}.tmp")
        val encoded =
            FileOutputStream(temporary).use { output ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, BookCoverRules.JPEG_QUALITY, output)
            }
        if (!encoded || temporary.length() <= 0L) {
            temporary.delete()
            return@runCatching null
        }
        if (target.exists()) target.delete()
        if (!temporary.renameTo(target)) {
            temporary.delete()
            return@runCatching null
        }
        runCatching { BookCoverRules.failureMarker(context.filesDir, itemId).delete() }
        target.absolutePath
    }
        .getOrNull()

    private fun markFailed(itemId: UUID) {
        failed += itemId
        runCatching {
            val marker = BookCoverRules.failureMarker(context.filesDir, itemId)
            marker.parentFile?.mkdirs()
            marker.writeBytes(ByteArray(0))
        }
    }

    private companion object {
        const val PREFIX_BYTES = 16
        const val XML_MAX_BYTES = 2L * 1024 * 1024
        const val DECODE_MAX_SIDE_PX = 1024
        const val EPUB_CONTAINER = "META-INF/container.xml"
    }
}
