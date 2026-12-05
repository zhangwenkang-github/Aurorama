package com.zhangwenkang.cinefin.music.data

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedAudioArtworkLoaderTest {
    @Test
    fun `real range response is authorized on origin and reused from memory`() = runBlocking {
        val body = evidenceFlac()
        val requests = CopyOnWriteArrayList<Request>()
        val loader = loader(body, requests)
        val uri = artworkUri()

        val first = loader.load(uri)
        val second = loader.load(uri)

        assertArrayEquals(expectedJpeg(), first.bytes)
        assertArrayEquals(first.bytes, second.bytes)
        assertEquals(1, requests.size)
        val request = requests.single()
        assertEquals("/Audio/$ITEM_ID/stream.flac", request.url.encodedPath)
        assertEquals("true", request.url.queryParameter("static"))
        assertEquals("MediaBrowser Token=\"$ACCESS_TOKEN\"", request.header("Authorization"))
        assertNotNull(request.header("Range"))
        assertFalse(request.url.toString().contains(ACCESS_TOKEN))

        val cacheKey = loader.cacheKey(uri)!!
        assertTrue(cacheKey.contains(SERVER_ID))
        assertTrue(cacheKey.contains(USER_ID.toString()))
        assertFalse(cacheKey.contains(ACCESS_TOKEN))
    }

    @Test
    fun `account switch cannot reuse previously cached bytes`() {
        val requests = CopyOnWriteArrayList<Request>()
        var userId = USER_ID.toString()
        val loader = loader(evidenceFlac(), requests) { userId }
        val uri = artworkUri()

        runBlocking { loader.load(uri) }
        userId = OTHER_USER_ID.toString()

        assertThrows(IOException::class.java) { runBlocking { loader.load(uri) } }
        assertEquals(1, requests.size)
    }

    @Test
    fun `redirect response is rejected without issuing a second request`() {
        val requests = CopyOnWriteArrayList<Request>()
        val client =
            OkHttpClient.Builder()
                .followRedirects(false)
                .followSslRedirects(false)
                .addInterceptor { chain ->
                    requests += chain.request()
                    Response.Builder()
                        .request(chain.request())
                        .protocol(Protocol.HTTP_1_1)
                        .code(302)
                        .message("Found")
                        .header("Location", "https://storage.example.test/audio.flac")
                        .body(ByteArray(0).toResponseBody())
                        .build()
                }
                .build()
        val loader =
            EmbeddedAudioArtworkLoader(
                currentServerId = { SERVER_ID },
                currentUserId = { USER_ID.toString() },
                currentBaseUrl = { BASE_URL },
                currentAccessToken = { ACCESS_TOKEN },
                httpClient = client,
            )

        assertThrows(IOException::class.java) { runBlocking { loader.load(artworkUri()) } }
        assertEquals(1, requests.size)
    }

    @Test
    fun `truncated response triggers one contiguous follow-up range`() = runBlocking {
        val full = evidenceFlac()
        val truncatedLength = 1_024
        val requests = CopyOnWriteArrayList<Request>()
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val request = chain.request()
                    requests += request
                    val range = request.header("Range")!!.removePrefix("bytes=").split('-')
                    val start = range[0].toInt()
                    val requestedEnd = range[1].toInt()
                    val actualEnd =
                        if (start == 0) {
                            minOf(requestedEnd, full.lastIndex, truncatedLength - 1)
                        } else {
                            minOf(requestedEnd, full.lastIndex)
                        }
                    val bytes = full.copyOfRange(start, actualEnd + 1)
                    Response.Builder()
                        .request(request)
                        .protocol(Protocol.HTTP_1_1)
                        .code(206)
                        .message("Partial Content")
                        .header("Content-Range", "bytes $start-$actualEnd/${full.size}")
                        .body(bytes.toResponseBody("audio/flac".toMediaType()))
                        .build()
                }
                .build()
        val loader =
            EmbeddedAudioArtworkLoader(
                currentServerId = { SERVER_ID },
                currentUserId = { USER_ID.toString() },
                currentBaseUrl = { BASE_URL },
                currentAccessToken = { ACCESS_TOKEN },
                httpClient = client,
            )

        val artwork = loader.load(artworkUri())

        assertArrayEquals(expectedJpeg(), artwork.bytes)
        assertEquals(2, requests.size)
        assertTrue(requests[1].header("Range")!!.startsWith("bytes=$truncatedLength-"))
    }

    @Test
    fun `different cover reads are capped at two concurrent ranges`() = runBlocking {
        val body = evidenceFlac()
        val active = AtomicInteger()
        val maximumActive = AtomicInteger()
        val client =
            OkHttpClient.Builder()
                .addInterceptor { chain ->
                    val current = active.incrementAndGet()
                    maximumActive.updateAndGet { previous -> maxOf(previous, current) }
                    try {
                        Thread.sleep(50)
                        val request = chain.request()
                        Response.Builder()
                            .request(request)
                            .protocol(Protocol.HTTP_1_1)
                            .code(206)
                            .message("Partial Content")
                            .header("Content-Range", "bytes 0-${body.lastIndex}/${body.size}")
                            .body(body.toResponseBody("audio/flac".toMediaType()))
                            .build()
                    } finally {
                        active.decrementAndGet()
                    }
                }
                .build()
        val loader =
            EmbeddedAudioArtworkLoader(
                currentServerId = { SERVER_ID },
                currentUserId = { USER_ID.toString() },
                currentBaseUrl = { BASE_URL },
                currentAccessToken = { ACCESS_TOKEN },
                httpClient = client,
            )

        coroutineScope {
            (1..3)
                .map { index ->
                    async {
                        val itemId =
                            UUID.fromString("00000000-0000-4000-8000-00000000000$index")
                        loader.load(
                            EmbeddedAudioArtworkUri.build(
                                SERVER_ID,
                                USER_ID.toString(),
                                itemId,
                                "flac",
                            )!!
                        )
                    }
                }
                .awaitAll()
        }

        assertTrue(maximumActive.get() <= 2)
    }

    private fun loader(
        body: ByteArray,
        requests: MutableList<Request>,
        currentUserId: () -> String = { USER_ID.toString() },
    ): EmbeddedAudioArtworkLoader {
        val interceptor = Interceptor { chain ->
            val request = chain.request()
            requests += request
            val range = request.header("Range")!!.removePrefix("bytes=").split('-')
            val start = range[0].toInt()
            val requestedEnd = range[1].toInt()
            val actualEnd = minOf(requestedEnd, body.lastIndex)
            val bytes = body.copyOfRange(start, actualEnd + 1)
            Response.Builder()
                .request(request)
                .protocol(Protocol.HTTP_1_1)
                .code(206)
                .message("Partial Content")
                .header("Content-Range", "bytes $start-$actualEnd/${body.size}")
                .body(bytes.toResponseBody("audio/flac".toMediaType()))
                .build()
        }
        return EmbeddedAudioArtworkLoader(
            currentServerId = { SERVER_ID },
            currentUserId = currentUserId,
            currentBaseUrl = { BASE_URL },
            currentAccessToken = { ACCESS_TOKEN },
            httpClient = OkHttpClient.Builder().addInterceptor(interceptor).build(),
        )
    }

    private fun artworkUri(): String =
        EmbeddedAudioArtworkUri.build(SERVER_ID, USER_ID.toString(), ITEM_ID, "flac")!!

    private fun evidenceFlac(): ByteArray {
        val image = expectedJpeg()
        val picture =
            ByteArrayOutputStream()
                .apply {
                    writeU32(3)
                    writeU32("image/jpeg".length)
                    write("image/jpeg".toByteArray())
                    writeU32(0)
                    writeU32(1)
                    writeU32(1)
                    writeU32(24)
                    writeU32(0)
                    writeU32(image.size)
                    write(image)
                }
                .toByteArray()
        val output = ByteArrayOutputStream()
        output.write("fLaC".toByteArray(Charsets.US_ASCII))
        output.writeU32(((0x80 or 6) shl 24) or picture.size)
        output.write(picture)
        return output.toByteArray()
    }

    private fun expectedJpeg(): ByteArray =
        ByteArray(49_067) { index ->
            when (index) {
                0 -> 0xff.toByte()
                1 -> 0xd8.toByte()
                2 -> 0xff.toByte()
                else -> index.toByte()
            }
        }

    private fun ByteArrayOutputStream.writeU32(value: Int) {
        write(value ushr 24)
        write(value ushr 16)
        write(value ushr 8)
        write(value)
    }

    private companion object {
        val ITEM_ID: UUID = UUID.fromString("dd531e3f-d0e8-b794-0a09-569ea297f4b6")
        val USER_ID: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val OTHER_USER_ID: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
        const val SERVER_ID = "server-a"
        const val BASE_URL = "https://server.test"
        const val ACCESS_TOKEN = "secret-token"
    }
}
