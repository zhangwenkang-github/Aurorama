package com.zhangwenkang.cinefin.repository

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import com.zhangwenkang.cinefin.api.JellyfinApi
import com.zhangwenkang.cinefin.database.ServerDatabaseDao
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.network.CertificateTrustStore
import com.zhangwenkang.cinefin.network.ServerCertificateProbe
import com.zhangwenkang.cinefin.network.TrustedCertificate
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import java.lang.reflect.Field
import java.net.InetSocketAddress
import java.net.SocketTimeoutException
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Collections
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.model.api.ItemFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class JellyfinMetadataStopInvalidationHttpTest {
    @Test
    fun `static episode GET timeout propagates before playback stop is involved`() = runBlocking {
        withFixture { fixture ->
            fixture.server.setMode(Route.ITEM, RouteMode.TIMEOUT)

            val failure = runCatching {
                fixture.repository.getEpisode(EPISODE_ID)
            }
                .exceptionOrNull()

            assertTrue(
                "expected a timeout from GET /Items/{id}, got ${failure.describe()}; " +
                    fixture.server.describeSequence(),
                failure.isTimeoutFailure(),
            )
            assertEquals(listOf(Route.ITEM), fixture.server.routes())
        }
    }

    @Test
    fun `user data GET timeout is isolated while the static episode remains usable`() =
        runBlocking {
            withFixture { fixture ->
                fixture.server.setMode(Route.USER_DATA, RouteMode.TIMEOUT)

                val episode = fixture.repository.getEpisode(EPISODE_ID)

                assertEquals(EPISODE_ID, episode.id)
                assertEquals(SEASON_ID, episode.seasonId)
                assertEquals(SERIES_ID, episode.seriesId)
                assertEquals(listOf(Route.ITEM, Route.USER_DATA), fixture.server.routes())
            }
        }

    @Test
    fun `playback stop retains static episode snapshot for original and season reentry reads`() =
        runBlocking {
            withFixture { fixture ->
                val startedAtNanos = System.nanoTime()
                val events = mutableListOf<String>()
                assertEquals(EPISODE_ID, fixture.repository.getEpisode(EPISODE_ID).id)
                events +=
                    "${elapsedMs(startedAtNanos)}ms initial-detail-ready " +
                        "(GET /Items then GET /UserItems)"
                assertEquals(listOf(Route.ITEM, Route.USER_DATA), fixture.server.routes())
                fixture.repository.getItems(filters = listOf(ItemFilter.IS_UNPLAYED))
                assertEquals(
                    listOf(Route.ITEM, Route.USER_DATA, Route.ITEMS),
                    fixture.server.routes(),
                )

                fixture.repository.postPlaybackStop(
                    itemId = EPISODE_ID,
                    positionTicks = 5_000_000_000L,
                    playedPercentage = 50,
                )
                events += "${elapsedMs(startedAtNanos)}ms stopped-returned"
                assertEquals(
                    listOf(Route.ITEM, Route.USER_DATA, Route.ITEMS, Route.STOP),
                    fixture.server.routes(),
                )

                // K60's first visible symptom follows this split: the restored page can retain
                // its old body, while a fresh season-page route has no body to cover a failure.
                fixture.server.setMode(Route.ITEM, RouteMode.TIMEOUT)
                val originalDetailRecovery = runCatching {
                    fixture.repository.getEpisode(EPISODE_ID)
                }
                events +=
                    "${elapsedMs(startedAtNanos)}ms original-detail-read " +
                        originalDetailRecovery.fold({ "success" }, { "failure" })
                val seasonPageReentry = runCatching { fixture.repository.getEpisode(EPISODE_ID) }
                events +=
                    "${elapsedMs(startedAtNanos)}ms season-page-reentry-read " +
                        seasonPageReentry.fold({ "success" }, { "failure" })

                val sequence = fixture.server.describeSequence()
                assertTrue(
                    "playback stop must not discard the still-valid static detail snapshot; " +
                        "original-detail recovery failed with " +
                        "${originalDetailRecovery.exceptionOrNull().describe()}. " +
                        "timeline=${events.joinToString(prefix = "[", postfix = "]")} $sequence",
                    originalDetailRecovery.isSuccess,
                )
                assertTrue(
                    "season-page reentry must reuse the same valid static detail snapshot; " +
                        "reentry failed with ${seasonPageReentry.exceptionOrNull().describe()}. " +
                        "timeline=${events.joinToString(prefix = "[", postfix = "]")} $sequence",
                    seasonPageReentry.isSuccess,
                )
                assertEquals(EPISODE_ID, originalDetailRecovery.getOrThrow().id)
                assertEquals(EPISODE_ID, seasonPageReentry.getOrThrow().id)
                assertEquals(
                    "the static item route should still be fetched only once. $sequence",
                    1,
                    fixture.server.count(Route.ITEM),
                )
                assertEquals(
                    "both post-stop detail reads should fetch only account progress. $sequence",
                    3,
                    fixture.server.count(Route.USER_DATA),
                )
                fixture.repository.getItems(filters = listOf(ItemFilter.IS_UNPLAYED))
                assertEquals(
                    "progress-dependent item lists must refresh after playback stop. $sequence",
                    2,
                    fixture.server.count(Route.ITEMS),
                )
            }
        }

    private suspend fun withFixture(block: suspend (Fixture) -> Unit) {
        val directory = Files.createTempDirectory("jellyfin-stop-snapshot-test").toFile()
        val server = JellyfinHttpFixture().also { it.start() }
        try {
            block(
                Fixture(
                    server = server,
                    repository = repository(server = server, directory = directory),
                )
            )
        } finally {
            server.close()
            directory.deleteRecursively()
        }
    }

    private fun repository(
        server: JellyfinHttpFixture,
        directory: java.io.File,
    ): JellyfinRepositoryImpl {
        val context = mockk<Context>(relaxed = true)
        val manufacturer = setBuildField("MANUFACTURER", "JVM")
        val model = setBuildField("MODEL", "Fixture")
        mockkStatic(Settings.Secure::class)
        every { Settings.Secure.getString(any(), any()) } returns DEVICE_ID
        try {
            val api =
                JellyfinApi(
                        androidContext = context,
                        requestTimeout = API_TIMEOUT_MS,
                        connectTimeout = API_TIMEOUT_MS,
                        socketTimeout = API_TIMEOUT_MS,
                        certificateTrustStore = NoCertificateTrust,
                        certificateProbe = mockk<ServerCertificateProbe>(relaxed = true),
                    )
                    .apply {
                        userId = USER_ID
                        api.update(baseUrl = server.baseUrl, accessToken = TEST_TOKEN)
                    }
            val database =
                mockk<ServerDatabaseDao>(relaxed = true).apply {
                    coEvery { getCompletedSource(EPISODE_ID) } returns null
                    coEvery { getSources(EPISODE_ID) } returns emptyList()
                    coEvery { getUserData(EPISODE_ID, USER_ID) } returns null
                }
            return JellyfinRepositoryImpl(
                context = context,
                jellyfinApi = api,
                database = database,
                appPreferences = testAppPreferences(),
                localLibrary = mockk<LocalLibraryRepository>(relaxed = true),
                metadataSnapshotStore = MetadataSnapshotStore(directory),
            )
        } finally {
            unmockkStatic(Settings.Secure::class)
            setBuildField("MANUFACTURER", manufacturer)
            setBuildField("MODEL", model)
        }
    }

    private fun setBuildField(name: String, value: String?): String? {
        val field = Build::class.java.getField(name)
        field.isAccessible = true
        val unsafeClass = Class.forName("sun.misc.Unsafe")
        val unsafe =
            unsafeClass.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        val base = unsafeClass.getMethod("staticFieldBase", Field::class.java).invoke(unsafe, field)
        val offset =
            unsafeClass.getMethod("staticFieldOffset", Field::class.java).invoke(unsafe, field)
                as Long
        val previous =
            unsafeClass
                .getMethod("getObject", Any::class.java, Long::class.javaPrimitiveType)
                .invoke(unsafe, base, offset) as? String
        unsafeClass
            .getMethod(
                "putObject",
                Any::class.java,
                Long::class.javaPrimitiveType,
                Any::class.java,
            )
            .invoke(unsafe, base, offset, value)
        return previous
    }

    private fun testAppPreferences(): AppPreferences {
        val sharedPreferences = mockk<SharedPreferences>(relaxed = true)
        every { sharedPreferences.getString("pref_current_server", null) } returns SERVER_ID
        return AppPreferences(sharedPreferences)
    }

    private fun Throwable?.isTimeoutFailure(): Boolean =
        generateSequence(this) { it.cause }
            .take(8)
            .any { failure ->
                failure is SocketTimeoutException ||
                    failure.javaClass.simpleName.contains("Timeout", ignoreCase = true) ||
                    failure.message.orEmpty().contains("timed out", ignoreCase = true) ||
                    failure.message.orEmpty().contains("timeout", ignoreCase = true)
            }

    private fun Throwable?.describe(): String =
        this?.let { "${it.javaClass.name}: ${it.message}" } ?: "no failure"

    private fun elapsedMs(startedAtNanos: Long): Long =
        (System.nanoTime() - startedAtNanos) / 1_000_000L

    private data class Fixture(
        val server: JellyfinHttpFixture,
        val repository: JellyfinRepositoryImpl,
    )

    private object NoCertificateTrust : CertificateTrustStore {
        override fun trustedFingerprint(trustKey: String): String? = null

        override fun trustedCertificates(): List<TrustedCertificate> = emptyList()

        override fun trust(trustKey: String, fingerprint: String) = Unit

        override fun clear(trustKey: String) = Unit
    }

    private enum class Route {
        ITEM,
        ITEMS,
        USER_DATA,
        STOP,
        OTHER,
    }

    private enum class RouteMode {
        HEALTHY,
        TIMEOUT,
    }

    private class RecordedRequest(
        val method: String,
        val path: String,
        val route: Route,
        val mode: RouteMode,
        val order: Int,
        val startedAtNanos: Long,
        @Volatile var responseCode: Int? = null,
        @Volatile var responseBytes: Int? = null,
        @Volatile var finishedAtNanos: Long? = null,
    )

    private class JellyfinHttpFixture {
        private val executor = Executors.newCachedThreadPool()
        private val modes = AtomicReference<Map<Route, RouteMode>>(emptyMap())
        private val requestOrder = java.util.concurrent.atomic.AtomicInteger()
        private val httpServer =
            HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
                createContext("/") { exchange -> handle(exchange) }
                executor = this@JellyfinHttpFixture.executor
            }

        val requests = Collections.synchronizedList(mutableListOf<RecordedRequest>())
        val baseUrl: String
            get() = "http://127.0.0.1:${httpServer.address.port}"

        fun start() {
            httpServer.start()
        }

        fun close() {
            httpServer.stop(0)
            executor.shutdownNow()
        }

        fun setMode(route: Route, mode: RouteMode) {
            modes.updateAndGet { current -> current + (route to mode) }
        }

        fun routes(): List<Route> = synchronized(requests) { requests.map { it.route } }

        fun count(route: Route): Int =
            synchronized(requests) { requests.count { it.route == route } }

        fun describeSequence(): String =
            "HTTP sequence=" +
                synchronized(requests) {
                    requests.joinToString(prefix = "[", postfix = "]") { request ->
                        "${request.order}:${request.method} ${request.path} " +
                            "route=${request.route} mode=${request.mode} " +
                            "status=${request.responseCode ?: "open"} " +
                            "bytes=${request.responseBytes ?: "-"} " +
                            "elapsedMs=${request.elapsedMs()}"
                    }
                }

        private fun handle(exchange: HttpExchange) {
            val startedAtNanos = System.nanoTime()
            val path = exchange.requestURI.path
            val route = routeOf(exchange.requestMethod, path)
            val mode = modes.get()[route] ?: RouteMode.HEALTHY
            val request =
                RecordedRequest(
                    method = exchange.requestMethod,
                    path = exchange.requestURI.toString(),
                    route = route,
                    mode = mode,
                    order = requestOrder.incrementAndGet(),
                    startedAtNanos = startedAtNanos,
                )
            requests += request
            try {
                if (mode == RouteMode.TIMEOUT) {
                    Thread.sleep(TIMEOUT_RESPONSE_DELAY_MS)
                }
                val response =
                    when (route) {
                        Route.ITEM -> respondJson(exchange, ITEM_JSON)
                        Route.ITEMS -> respondJson(exchange, ITEMS_JSON)
                        Route.USER_DATA -> respondJson(exchange, USER_DATA_JSON)
                        Route.STOP -> respondNoContent(exchange)
                        Route.OTHER -> respondNotFound(exchange)
                    }
                request.responseCode = response.first
                request.responseBytes = response.second
            } catch (_: Exception) {
                request.responseCode = -1
                exchange.close()
            } finally {
                request.finishedAtNanos = System.nanoTime()
            }
        }

        private fun routeOf(method: String, path: String): Route =
            when {
                method == "GET" && path == "/Items/$EPISODE_ID" -> Route.ITEM
                method == "GET" && path == "/Items" -> Route.ITEMS
                method == "GET" && path == "/UserItems/$EPISODE_ID/UserData" -> Route.USER_DATA
                method == "POST" && path == "/Sessions/Playing/Stopped" -> Route.STOP
                else -> Route.OTHER
            }

        private fun respondJson(exchange: HttpExchange, body: String): Pair<Int, Int> {
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.add("Content-Type", "application/json; charset=utf-8")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
            exchange.close()
            return 200 to bytes.size
        }

        private fun respondNoContent(exchange: HttpExchange): Pair<Int, Int> {
            if (exchange.requestBody != null) exchange.requestBody.close()
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
            return 204 to 0
        }

        private fun respondNotFound(exchange: HttpExchange): Pair<Int, Int> {
            exchange.sendResponseHeaders(404, -1)
            exchange.close()
            return 404 to 0
        }

        private fun RecordedRequest.elapsedMs(): Long =
            ((finishedAtNanos ?: System.nanoTime()) - startedAtNanos) / 1_000_000L
    }

    private companion object {
        const val SERVER_ID = "server-n01-stop-invalidation"
        const val TEST_TOKEN = "n01-test-token"
        const val DEVICE_ID = "n01-test-device"
        const val API_TIMEOUT_MS = 120L
        const val TIMEOUT_RESPONSE_DELAY_MS = 450L
        val USER_ID: UUID = UUID.fromString("22222222-2222-4222-8222-222222222222")
        val SERIES_ID: UUID = UUID.fromString("33333333-3333-4333-8333-333333333333")
        val SEASON_ID: UUID = UUID.fromString("44444444-4444-4444-8444-444444444444")
        val EPISODE_ID: UUID = UUID.fromString("55555555-5555-4555-8555-555555555555")
        val ITEM_JSON =
            """
            {
              "Id": "$EPISODE_ID",
              "Name": "农林 S01E11",
              "Type": "Episode",
              "LocationType": "FileSystem",
              "PlayAccess": "Full",
              "SeriesId": "$SERIES_ID",
              "SeriesName": "农林",
              "SeasonId": "$SEASON_ID",
              "SeasonName": "第一季",
              "ParentId": "$SEASON_ID",
              "ParentIndexNumber": 1,
              "IndexNumber": 11,
              "RunTimeTicks": 14400000000,
              "CanDownload": true
            }
            """
                .trimIndent()
        val USER_DATA_JSON =
            """
            {
              "PlaybackPositionTicks": 0,
              "PlayCount": 0,
              "IsFavorite": false,
              "Played": false,
              "Key": "$EPISODE_ID",
              "ItemId": "$EPISODE_ID"
            }
            """
                .trimIndent()
        val ITEMS_JSON =
            """
            {
              "Items": [$ITEM_JSON],
              "TotalRecordCount": 1,
              "StartIndex": 0
            }
            """
                .trimIndent()
    }
}
