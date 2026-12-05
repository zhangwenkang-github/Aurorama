package com.zhangwenkang.cinefin.image

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.decode.ImageSource
import coil3.disk.DiskCache
import coil3.fetch.Fetcher
import coil3.fetch.SourceFetchResult
import coil3.key.Keyer
import coil3.request.Options
import com.zhangwenkang.cinefin.music.data.EmbeddedAudioArtworkLoader
import com.zhangwenkang.cinefin.music.data.EmbeddedAudioArtworkUri
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okio.Buffer
import okio.buffer

internal class EmbeddedAudioArtworkKeyer(private val loader: EmbeddedAudioArtworkLoader) :
    Keyer<Uri> {
    override fun key(data: Uri, options: Options): String? = loader.cacheKey(data.toString())
}

internal class EmbeddedAudioArtworkFetcherFactory(private val loader: EmbeddedAudioArtworkLoader) :
    Fetcher.Factory<Uri> {
    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        val raw = data.toString()
        if (!EmbeddedAudioArtworkUri.isEmbedded(raw)) return null
        return Fetcher {
            withContext(Dispatchers.IO) {
                val key = loader.cacheKey(raw) ?: throw IOException("Artwork session changed")
                val cache = imageLoader.diskCache
                if (cache != null && options.diskCachePolicy.readEnabled) {
                    cache.openSnapshot(key)?.let {
                        return@withContext it.asImage(cache, key)
                    }
                }
                if (!options.networkCachePolicy.readEnabled)
                    throw IOException("Artwork is not cached")
                val image = loader.load(raw)
                if (loader.cacheKey(raw) != key) throw IOException("Artwork session changed")
                if (cache != null && options.diskCachePolicy.writeEnabled) {
                    val editor = cache.openEditor(key)
                    if (editor != null) {
                        try {
                            cache.fileSystem.sink(editor.data).buffer().use {
                                it.write(image.bytes)
                            }
                            editor.commitAndOpenSnapshot()?.let {
                                return@withContext it.asImage(cache, key)
                            }
                        } catch (_: IOException) {
                            runCatching { editor.abort() }
                        }
                    }
                }
                SourceFetchResult(
                    ImageSource(Buffer().write(image.bytes), options.fileSystem),
                    image.mimeType,
                    DataSource.NETWORK,
                )
            }
        }
    }

    private fun DiskCache.Snapshot.asImage(cache: DiskCache, key: String) =
        SourceFetchResult(
            ImageSource(data, cache.fileSystem, diskCacheKey = key, closeable = this),
            mimeType = null,
            dataSource = DataSource.DISK,
        )
}
