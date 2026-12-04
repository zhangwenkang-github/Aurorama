package com.zhangwenkang.cinefin.music.data

import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull

/** 服务器曲库快照的完整隔离作用域；null 音乐库表示服务器上的全部音乐库。 */
data class MusicLibraryCacheScope(
    val serverId: String,
    val userId: String,
    val libraryId: UUID?,
)

/**
 * 持久化服务器曲库首屏快照。
 *
 * 快照只保存曲目元数据和现有封面 URL；图片仍由 Coil 的磁盘缓存复用。每次联网读取先占一个请求序号， 只有该作用域最新序号的响应能写回，避免慢网下较早请求晚到后覆盖新结果。
 */
internal class MusicLibrarySnapshotCache(
    private val readSnapshot: (MusicLibraryCacheScope, String, Long) -> String?,
    private val writeSnapshot: (MusicLibraryCacheScope, String, String, Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private data class ScopedKey(val scope: MusicLibraryCacheScope, val logicalKey: String)

    private val memory = ConcurrentHashMap<ScopedKey, MusicLibrary>()
    private val versions = ConcurrentHashMap<ScopedKey, AtomicLong>()
    private val locks = ConcurrentHashMap<ScopedKey, Any>()

    fun read(scope: MusicLibraryCacheScope): MusicLibrary? =
        synchronized(lockFor(scope)) {
            val key = scopedKey(scope)
            memory[key]?.let {
                return@synchronized it
            }
            val raw =
                runCatching { readSnapshot(scope, key.logicalKey, SNAPSHOT_MAX_AGE_MS) }.getOrNull()
                    ?: return@synchronized null
            val library =
                MusicLibrarySnapshotCodec.decode(raw)?.takeIf { snapshot ->
                    snapshot.belongsTo(scope)
                } ?: return@synchronized null
            memory[key] = library
            library
        }

    fun beginRequest(scope: MusicLibraryCacheScope): Long =
        synchronized(lockFor(scope)) { versionFor(scope).incrementAndGet() }

    fun writeIfLatest(
        scope: MusicLibraryCacheScope,
        requestVersion: Long,
        library: MusicLibrary,
    ): Boolean =
        synchronized(lockFor(scope)) {
            val key = scopedKey(scope)
            if (versionFor(scope).get() != requestVersion || !library.belongsTo(scope)) {
                false
            } else {
                memory[key] = library
                runCatching {
                    val raw = MusicLibrarySnapshotCodec.encode(library)
                    writeSnapshot(scope, key.logicalKey, raw, clock())
                }
                true
            }
        }

    private fun scopedKey(scope: MusicLibraryCacheScope): ScopedKey =
        ScopedKey(
            scope = scope,
            logicalKey = "${LOGICAL_KEY_PREFIX}|library=${scope.libraryId ?: "all"}",
        )

    private fun lockFor(scope: MusicLibraryCacheScope): Any {
        val key = scopedKey(scope)
        return locks.computeIfAbsent(key) { Any() }
    }

    private fun versionFor(scope: MusicLibraryCacheScope): AtomicLong {
        val key = scopedKey(scope)
        return versions.computeIfAbsent(key) { AtomicLong() }
    }

    private fun MusicLibrary.belongsTo(scope: MusicLibraryCacheScope): Boolean = songs.all { song ->
        song.serverId == scope.serverId && song.userId == scope.userId
    }

    private companion object {
        const val LOGICAL_KEY_PREFIX = "music-library:v1:all-songs"
        const val SNAPSHOT_MAX_AGE_MS = Long.MAX_VALUE
    }
}

internal object MusicLibrarySnapshotCodec {
    private const val SCHEMA_VERSION = 1

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    fun encode(library: MusicLibrary): String = buildJsonObject {
        put("schemaVersion", JsonPrimitive(SCHEMA_VERSION))
        put(
            "songs",
            buildJsonArray {
                library.songs.forEach { song ->
                    add(
                        buildJsonObject {
                            put("itemId", JsonPrimitive(song.itemId.toString()))
                            put("name", JsonPrimitive(song.name))
                            put("albumName", JsonPrimitive(song.albumName))
                            putOptional("artist", song.artist)
                            putOptional("indexNumber", song.indexNumber)
                            put("runtimeTicks", JsonPrimitive(song.runtimeTicks))
                            putOptional("imageUri", song.imageUri)
                            put("resumePositionMs", JsonPrimitive(song.resumePositionMs))
                            put("isFavorite", JsonPrimitive(song.isFavorite))
                            putOptional("serverId", song.serverId)
                            putOptional("userId", song.userId)
                            putOptional("albumArtist", song.albumArtist)
                            putOptional("discNumber", song.discNumber)
                            putOptional("genre", song.genre)
                            putOptional("year", song.year)
                            putOptional("codec", song.codec)
                            putOptional("bitrate", song.bitrate)
                            putOptional("sampleRate", song.sampleRate)
                            putOptional("bitDepth", song.bitDepth)
                            putOptional("container", song.container)
                            put(
                                "formatUnsupported",
                                JsonPrimitive(song.formatUnsupported),
                            )
                            putOptional("dateAddedMillis", song.dateAddedMillis)
                        }
                    )
                }
            },
        )
    }
        .toString()

    fun decode(raw: String?): MusicLibrary? {
        if (raw.isNullOrBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(raw) as JsonObject
            if (root.int("schemaVersion") != SCHEMA_VERSION) return null
            val songs =
                (root["songs"] as? JsonArray)?.mapNotNull { element ->
                    val value = element as? JsonObject ?: return@mapNotNull null
                    value.toMusicSong()
                } ?: return null
            if (songs.size != (root["songs"] as JsonArray).size) return null
            MusicLibrary(
                songs = songs,
                albums = groupAlbums(songs),
                artists = groupArtists(songs),
            )
        }
            .getOrNull()
    }

    private fun JsonObject.toMusicSong(): MusicSong? = runCatching {
        MusicSong(
            itemId = UUID.fromString(requiredString("itemId")),
            name = requiredString("name"),
            albumName = requiredString("albumName"),
            artist = optionalString("artist"),
            indexNumber = optionalInt("indexNumber"),
            runtimeTicks = this["runtimeTicks"]?.jsonPrimitive?.longOrNull ?: 0L,
            imageUri = optionalString("imageUri"),
            resumePositionMs = this["resumePositionMs"]?.jsonPrimitive?.longOrNull ?: 0L,
            isFavorite = this["isFavorite"]?.jsonPrimitive?.contentOrNull == "true",
            serverId = optionalString("serverId"),
            userId = optionalString("userId"),
            albumArtist = optionalString("albumArtist"),
            discNumber = optionalInt("discNumber"),
            genre = optionalString("genre"),
            year = optionalInt("year"),
            codec = optionalString("codec"),
            bitrate = optionalInt("bitrate"),
            sampleRate = optionalInt("sampleRate"),
            bitDepth = optionalInt("bitDepth"),
            container = optionalString("container"),
            formatUnsupported = this["formatUnsupported"]?.jsonPrimitive?.contentOrNull == "true",
            dateAddedMillis = optionalLong("dateAddedMillis"),
        )
    }
        .getOrNull()

    private fun JsonObject.requiredString(name: String): String =
        optionalString(name) ?: error("missing $name")

    private fun JsonObject.optionalString(name: String): String? =
        this[name]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }

    private fun JsonObject.optionalInt(name: String): Int? = this[name]?.jsonPrimitive?.intOrNull

    private fun JsonObject.optionalLong(name: String): Long? = this[name]?.jsonPrimitive?.longOrNull

    private fun JsonObject.int(name: String): Int? = this[name]?.jsonPrimitive?.intOrNull

    private fun kotlinx.serialization.json.JsonObjectBuilder.putOptional(
        name: String,
        value: String?,
    ) {
        if (value != null) put(name, JsonPrimitive(value))
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putOptional(
        name: String,
        value: Int?,
    ) {
        if (value != null) put(name, JsonPrimitive(value))
    }

    private fun kotlinx.serialization.json.JsonObjectBuilder.putOptional(
        name: String,
        value: Long?,
    ) {
        if (value != null) put(name, JsonPrimitive(value))
    }
}
