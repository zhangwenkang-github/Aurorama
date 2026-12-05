package com.zhangwenkang.cinefin.music.data

import com.zhangwenkang.cinefin.api.MusicDownloadUrl
import com.zhangwenkang.cinefin.network.JellyfinAuth
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.ResponseBody

/**
 * Fetches only bounded byte ranges from the original audio. Successful results are reused in a
 * small in-memory cache before Coil's own memory/disk caches are consulted.
 */
class EmbeddedAudioArtworkLoader(
    private val currentServerId: () -> String?,
    private val currentUserId: () -> String?,
    private val currentBaseUrl: () -> String,
    private val currentAccessToken: () -> String?,
    private val httpClient: OkHttpClient,
    private val ioDispatcher: kotlinx.coroutines.CoroutineDispatcher = Dispatchers.IO,
) {
    private val fetchPermits = Semaphore(MAX_CONCURRENT_FETCHES)
    private val keyMutexes = List(16) { Mutex() }
    private val cacheMutex = Mutex()
    private val memoryCache = LinkedHashMap<String, EmbeddedAudioArtworkBytes>(16, 0.75f, true)
    private var memoryCacheBytes = 0L

    /**
     * Coil cache key. Including the active identity keeps a persisted image from another account
     * unreachable even if stale UI state briefly retains the old URI.
     */
    fun cacheKey(raw: String): String? {
        val ref = EmbeddedAudioArtworkUri.parse(raw) ?: return null
        if (currentServerId() != ref.serverId || currentUserId() != ref.userId) return null
        val origin = currentBaseUrl().toHttpUrlOrNull() ?: return null
        return "embedded-audio-artwork:v1:${origin.newBuilder().query(null).fragment(null).username("").password("").build()}:$raw"
    }

    suspend fun load(raw: String): EmbeddedAudioArtworkBytes {
        val ref = EmbeddedAudioArtworkUri.parse(raw) ?: throw IOException("Invalid artwork URI")
        val server = currentServerId()?.takeIf { it.isNotBlank() }
        val user = currentUserId()?.takeIf { it.isNotBlank() }
        val token = currentAccessToken()?.takeIf { it.isNotBlank() }
        val baseUrl = currentBaseUrl().trimEnd('/').takeIf { it.isNotBlank() }
        if (server != ref.serverId || user != ref.userId || token == null || baseUrl == null) {
            throw IOException("Artwork identity changed")
        }

        val key = cacheKey(raw) ?: throw IOException("Invalid artwork cache key")
        val keyMutex = keyMutexes[(key.hashCode() and Int.MAX_VALUE) % keyMutexes.size]
        return keyMutex.withLock {
            cacheGet(key)?.let {
                return@withLock it
            }
            fetchPermits.withPermit {
                val artwork =
                    withContext(ioDispatcher) { fetchOriginalArtwork(ref, baseUrl, token) }
                if (cacheKey(raw) != key) throw IOException("Artwork session changed")
                cachePut(key, artwork)
                artwork
            }
        }
    }

    private suspend fun fetchOriginalArtwork(
        ref: EmbeddedAudioArtworkRef,
        baseUrl: String,
        token: String,
    ): EmbeddedAudioArtworkBytes {
        val url =
            MusicDownloadUrl.build(baseUrl, ref.itemId, ref.container)
                ?: throw IOException("Unsupported audio container")
        val origin = baseUrl.toHttpUrlOrNull() ?: throw IOException("Invalid server URL")
        val requestedUrl = url.toHttpUrlOrNull() ?: throw IOException("Invalid audio URL")
        if (
            requestedUrl.scheme != origin.scheme ||
                requestedUrl.host != origin.host ||
                requestedUrl.port != origin.port
        ) {
            throw IOException("Audio origin mismatch")
        }

        var downloadedBytes = 0L
        var currentRange =
            fetchRange(requestedUrl, token, 0L, EmbeddedAudioArtworkParser.INITIAL_RANGE_BYTES - 1)
        downloadedBytes += currentRange.bytes.size
        repeat(MAX_RANGE_REQUESTS) {
            when (val probe = EmbeddedAudioArtworkParser.parse(currentRange)) {
                is EmbeddedAudioArtworkProbe.Found -> return probe.artwork
                EmbeddedAudioArtworkProbe.NotFound ->
                    throw IOException("Embedded artwork not found")
                is EmbeddedAudioArtworkProbe.NeedRange -> {
                    if (probe.start < 0 || probe.endInclusive < probe.start) {
                        throw IOException("Invalid embedded artwork range")
                    }
                    val requestedLength = probe.endInclusive - probe.start + 1
                    if (requestedLength > EmbeddedAudioArtworkParser.MAX_SINGLE_RANGE_BYTES) {
                        throw IOException("Embedded artwork range too large")
                    }

                    val nextRange = extendRange(requestedUrl, token, currentRange, probe)
                    downloadedBytes += nextRange.downloadedBytes
                    if (downloadedBytes > EmbeddedAudioArtworkParser.MAX_TOTAL_NETWORK_BYTES) {
                        throw IOException("Embedded artwork read limit exceeded")
                    }
                    currentRange = nextRange.range
                }
            }
        }
        throw IOException("Embedded artwork range limit exceeded")
    }

    private fun extendRange(
        url: okhttp3.HttpUrl,
        token: String,
        current: EmbeddedAudioByteRange,
        requested: EmbeddedAudioArtworkProbe.NeedRange,
    ): ExtendedRange {
        val requestedContainsCurrent =
            requested.start <= current.start && requested.endInclusive >= current.endExclusive - 1
        if (requestedContainsCurrent) {
            val missingStart = current.endExclusive
            if (missingStart > requested.endInclusive) {
                return ExtendedRange(current, downloadedBytes = 0)
            }
            val missing = fetchRange(url, token, missingStart, requested.endInclusive)
            val combined =
                EmbeddedAudioByteRange(
                    start = current.start,
                    bytes = current.bytes + missing.bytes,
                    totalBytes = missing.totalBytes ?: current.totalBytes,
                )
            return ExtendedRange(combined, missing.bytes.size.toLong())
        }

        val contiguous = requested.start == current.endExclusive
        if (contiguous) {
            val missing = fetchRange(url, token, requested.start, requested.endInclusive)
            val combined =
                EmbeddedAudioByteRange(
                    start = current.start,
                    bytes = current.bytes + missing.bytes,
                    totalBytes = missing.totalBytes ?: current.totalBytes,
                )
            return ExtendedRange(combined, missing.bytes.size.toLong())
        }

        val replacement = fetchRange(url, token, requested.start, requested.endInclusive)
        return ExtendedRange(replacement, replacement.bytes.size.toLong())
    }

    private fun fetchRange(
        url: okhttp3.HttpUrl,
        token: String,
        start: Long,
        requestedEndInclusive: Long,
    ): EmbeddedAudioByteRange {
        if (start < 0 || requestedEndInclusive < start) {
            throw IOException("Invalid audio range")
        }
        val request =
            Request.Builder()
                .url(url)
                .header("Range", "bytes=$start-$requestedEndInclusive")
                .apply {
                    JellyfinAuth.headers(token).forEach { (name, value) -> header(name, value) }
                }
                .get()
                .build()

        httpClient.newCall(request).execute().use { response ->
            if (response.isRedirect) throw IOException("Audio redirect rejected")
            if (response.code != 206 && !(response.code == 200 && start == 0L)) {
                throw IOException("Audio range request failed")
            }
            if (
                response.request.url.scheme != url.scheme ||
                    response.request.url.host != url.host ||
                    response.request.url.port != url.port
            ) {
                throw IOException("Audio response origin mismatch")
            }

            val contentRange = parseContentRange(response.header("Content-Range"))
            if (response.code == 206 && contentRange?.start != start) {
                throw IOException("Audio response range mismatch")
            }
            if (response.code == 200 && start != 0L) {
                throw IOException("Server ignored Range header")
            }

            val maxBytes = requestedEndInclusive - start + 1
            if (maxBytes <= 0 || maxBytes > EmbeddedAudioArtworkParser.MAX_SINGLE_RANGE_BYTES) {
                throw IOException("Audio range too large")
            }
            val bytes = response.body.readAtMost(maxBytes)
            if (bytes.isEmpty()) throw IOException("Empty audio range")
            return EmbeddedAudioByteRange(
                start = start,
                bytes = bytes,
                totalBytes = contentRange?.total,
            )
        }
    }

    private suspend fun cacheGet(key: String): EmbeddedAudioArtworkBytes? = cacheMutex.withLock {
        memoryCache[key]
    }

    private suspend fun cachePut(
        key: String,
        artwork: EmbeddedAudioArtworkBytes,
    ) {
        cacheMutex.withLock {
            memoryCache.remove(key)?.let { memoryCacheBytes -= it.bytes.size }
            memoryCache[key] = artwork
            memoryCacheBytes += artwork.bytes.size
            while (
                memoryCache.isNotEmpty() &&
                    (memoryCache.size > MAX_MEMORY_CACHE_ENTRIES ||
                        memoryCacheBytes > MAX_MEMORY_CACHE_BYTES)
            ) {
                val eldest = memoryCache.entries.iterator()
                if (!eldest.hasNext()) break
                val entry = eldest.next()
                eldest.remove()
                memoryCacheBytes -= entry.value.bytes.size
            }
        }
    }

    private fun ResponseBody.readAtMost(limit: Long): ByteArray {
        val input = byteStream()
        val output = java.io.ByteArrayOutputStream(minOf(limit, 64L * 1024L).toInt())
        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
        var remaining = limit
        while (remaining > 0) {
            val read = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
            if (read < 0) break
            output.write(buffer, 0, read)
            remaining -= read
        }
        return output.toByteArray()
    }

    private fun parseContentRange(raw: String?): ContentRange? {
        if (raw == null) return null
        val match = CONTENT_RANGE_PATTERN.matchEntire(raw.trim()) ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].takeUnless { it == "*" }?.toLongOrNull()
        if (start < 0 || end < start || (total != null && end >= total)) return null
        return ContentRange(start, total)
    }

    private data class ContentRange(
        val start: Long,
        val total: Long?,
    )

    private data class ExtendedRange(
        val range: EmbeddedAudioByteRange,
        val downloadedBytes: Long,
    )

    private companion object {
        const val MAX_CONCURRENT_FETCHES = 2
        const val MAX_RANGE_REQUESTS = 4
        const val MAX_MEMORY_CACHE_ENTRIES = 32
        const val MAX_MEMORY_CACHE_BYTES = 6L * 1024L * 1024L
        val CONTENT_RANGE_PATTERN = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""")
    }
}
