package com.zhangwenkang.cinefin.image

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import coil3.ImageLoader
import coil3.decode.BitmapFactoryDecoder
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.request.CachePolicy
import coil3.request.ErrorResult
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import com.zhangwenkang.cinefin.music.data.EmbeddedAudioArtworkLoader
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.UUID
import javax.imageio.ImageIO
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Path.Companion.toOkioPath
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EmbeddedAudioArtworkCoilTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `song URI decodes embedded artwork and reuses disk only for the same account`() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val audio = flacWithCover()
            var reads = 0
            var account = UUID.randomUUID().toString()
            val uri =
                "aurorama-audio-artwork://embedded?server=test&user=$account&item=${UUID.randomUUID()}&container=flac"
            val http =
                OkHttpClient.Builder()
                    .addInterceptor { chain ->
                        reads++
                        assertTrue(chain.request().header("Range")!!.startsWith("bytes=0-"))
                        Response.Builder()
                            .request(chain.request())
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Range", "bytes 0-${audio.lastIndex}/${audio.size}")
                            .body(audio.toResponseBody())
                            .build()
                    }
                    .build()
            val artwork =
                EmbeddedAudioArtworkLoader(
                    { "test" },
                    { account },
                    { "https://test.invalid" },
                    { "fixture" },
                    http,
                )
            val disk = DiskCache.Builder().directory(temp.newFolder().toOkioPath()).build()
            val loader =
                ImageLoader.Builder(context)
                    .components {
                        // Robolectric lacks the Android ImageDecoder file binding.
                        add(BitmapFactoryDecoder.Factory())
                        add(EmbeddedAudioArtworkKeyer(artwork))
                        add(EmbeddedAudioArtworkFetcherFactory(artwork))
                    }
                    .diskCache(disk)
                    .build()
            try {
                val request =
                    ImageRequest.Builder(context)
                        .data(uri)
                        .size(8, 8)
                        .memoryCachePolicy(CachePolicy.DISABLED)
                        .build()
                val result = loader.execute(request)
                if (result is ErrorResult)
                    throw AssertionError("Coil did not decode the source URI", result.throwable)
                assertEquals(8, (result as SuccessResult).image.width)
                val offline = request.newBuilder().networkCachePolicy(CachePolicy.DISABLED).build()
                assertEquals(DataSource.DISK, (loader.execute(offline) as SuccessResult).dataSource)
                account = UUID.randomUUID().toString()
                assertTrue(loader.execute(offline) is ErrorResult)
                assertEquals(1, reads)
            } finally {
                loader.shutdown()
                disk.shutdown()
            }
        }

    private fun flacWithCover(): ByteArray {
        val jpg =
            ByteArrayOutputStream()
                .also { ImageIO.write(BufferedImage(8, 8, BufferedImage.TYPE_INT_RGB), "jpg", it) }
                .toByteArray()
        val block =
            ByteArrayOutputStream()
                .also { output ->
                    DataOutputStream(output).use {
                        it.writeInt(3)
                        it.writeInt(10)
                        it.writeBytes("image/jpeg")
                        it.writeInt(0)
                        repeat(4) { _ -> it.writeInt(0) }
                        it.writeInt(jpg.size)
                        it.write(jpg)
                    }
                }
                .toByteArray()
        return ByteArrayOutputStream()
            .also {
                it.write("fLaC".toByteArray())
                it.write(byteArrayOf(0, 0, 0, 34))
                it.write(ByteArray(34))
                it.write(
                    byteArrayOf(
                        0x86.toByte(),
                        (block.size ushr 16).toByte(),
                        (block.size ushr 8).toByte(),
                        block.size.toByte(),
                    )
                )
                it.write(block)
            }
            .toByteArray()
    }
}
