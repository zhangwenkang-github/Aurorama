package com.zhangwenkang.cinefin.music.data

import java.net.URLDecoder
import java.net.URLEncoder
import java.util.UUID

/**
 * Token-free, identity-bound model key for artwork embedded in an original audio file.
 *
 * The server/user pair is deliberately part of the key: Coil may persist this value in its disk
 * cache, but a later account must never reuse another account's image.
 */
internal data class EmbeddedAudioArtworkRef(
    val serverId: String,
    val userId: String,
    val itemId: UUID,
    val container: String,
)

object EmbeddedAudioArtworkUri {
    const val PREFIX = "aurorama-audio-artwork://embedded"

    private const val SERVER = "server"
    private const val USER = "user"
    private const val ITEM = "item"
    private const val CONTAINER = "container"
    private val QUERY_KEYS = setOf(SERVER, USER, ITEM, CONTAINER)

    private val CONTAINER_PATTERN = Regex("^[A-Za-z0-9]+$")

    internal fun build(
        serverId: String?,
        userId: String?,
        itemId: UUID,
        container: String?,
    ): String? {
        val server = serverId?.takeIf { it.isNotBlank() } ?: return null
        val user = userId?.takeIf { it.isNotBlank() } ?: return null
        val normalizedContainer = normalizeContainer(container) ?: return null
        return buildString {
            append(PREFIX)
            append('?')
            append(SERVER)
            append('=')
            append(encode(server))
            append('&')
            append(USER)
            append('=')
            append(encode(user))
            append('&')
            append(ITEM)
            append('=')
            append(itemId)
            append('&')
            append(CONTAINER)
            append('=')
            append(encode(normalizedContainer))
        }
    }

    internal fun parse(raw: String): EmbeddedAudioArtworkRef? {
        if (!isEmbedded(raw)) return null
        val query = raw.substringAfter('?', missingDelimiterValue = "")
        if (query.isBlank()) return null

        val values = buildMap {
            query.split('&').forEach { pair ->
                val separator = pair.indexOf('=')
                if (separator <= 0) return@forEach
                val name = decode(pair.substring(0, separator))
                val value = decode(pair.substring(separator + 1))
                if (name.isBlank() || containsKey(name)) return null
                put(name, value)
            }
        }

        if (values.keys != QUERY_KEYS) return null
        val server = values[SERVER]?.takeIf { it.isNotBlank() } ?: return null
        val user = values[USER]?.takeIf { it.isNotBlank() } ?: return null
        val rawItemId = values[ITEM] ?: return null
        val itemId = runCatching { UUID.fromString(rawItemId) }.getOrNull() ?: return null
        val container = normalizeContainer(values[CONTAINER]) ?: return null
        return EmbeddedAudioArtworkRef(
            serverId = server,
            userId = user,
            itemId = itemId,
            container = container,
        )
    }

    fun isEmbedded(raw: String?): Boolean = raw?.startsWith("$PREFIX?") == true

    internal fun normalizeContainer(raw: String?): String? {
        val normalized =
            raw?.substringBefore(',')?.trim()?.removePrefix(".")?.lowercase()?.takeIf {
                it.isNotEmpty()
            } ?: return null
        return normalized.takeIf(CONTAINER_PATTERN::matches)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, Charsets.UTF_8.name())

    private fun decode(value: String): String = runCatching {
        URLDecoder.decode(value, Charsets.UTF_8.name())
    }
        .getOrDefault("")
}
