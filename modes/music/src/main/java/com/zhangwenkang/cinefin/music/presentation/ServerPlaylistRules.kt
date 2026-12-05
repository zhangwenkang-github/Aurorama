package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicItemSource
import com.zhangwenkang.cinefin.music.data.MusicPlaylist
import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import com.zhangwenkang.cinefin.music.data.MusicSong
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** W8-T4：服务器歌单名去首尾空白；全空白视为无效（不写服务器）。 */
internal fun normalizedServerPlaylistName(raw: String): String? =
    raw.trim().takeIf(String::isNotEmpty)

/** W8-T4：可写入服务器歌单的曲目 id（本地媒体库曲目没有服务器身份，不参与服务器写）。 */
internal fun serverPlaylistItemIds(songs: List<MusicSong>): List<UUID> =
    songs.filter { it.source == MusicItemSource.SERVER }.map(MusicSong::itemId)

/**
 * 写入前把普通列表模型补齐到当前服务器 / 账号作用域。
 *
 * 普通列表模型的 serverId / userId 常为 null；两者同时缺失时允许由服务器可见性回读确认。只存在其中一个、 或显式值不属于当前作用域时 fail closed。
 */
internal fun serverPlaylistItemIdsForScope(
    songs: List<MusicSong>,
    currentServerId: String?,
    currentUserId: String?,
): List<UUID>? {
    val serverId = currentServerId?.takeIf(String::isNotBlank) ?: return null
    val userId = currentUserId?.takeIf(String::isNotBlank) ?: return null
    val valid = songs.all { song ->
        if (song.source != MusicItemSource.SERVER) return@all false
        val songServerId = song.serverId?.takeIf(String::isNotBlank)
        val songUserId = song.userId?.takeIf(String::isNotBlank)
        when {
            songServerId == null && songUserId == null -> true
            songServerId == null || songUserId == null -> false
            else -> songServerId == serverId && songUserId == userId
        }
    }
    return if (valid) songs.map(MusicSong::itemId) else null
}

/**
 * 只认完整、保序的追加回读。
 *
 * Jellyfin 的 create 只返回歌单 id，add 是空响应，因此请求数组长度不能作为成功数量。旧前缀必须原样存在， 尾部必须逐项等于本批请求（含重复项），否则不报确定数量。
 */
internal fun confirmedServerPlaylistAppendCount(
    before: List<MusicSong>,
    after: List<MusicSong>,
    requestedItemIds: List<UUID>,
): Int? {
    if (requestedItemIds.isEmpty()) return null
    val beforeIds = before.map(MusicSong::itemId)
    val afterIds = after.map(MusicSong::itemId)
    if (afterIds.size != beforeIds.size + requestedItemIds.size) return null
    if (afterIds.take(beforeIds.size) != beforeIds) return null
    if (afterIds.subList(beforeIds.size, afterIds.size) != requestedItemIds) return null
    return requestedItemIds.size
}

/** 写成功后只重试只读回读；写请求本身仍只发送一次。 */
internal suspend fun <T> readServerPlaylistUntilConfirmed(
    attempts: Int,
    delayMillis: Long,
    read: suspend () -> T?,
    isConfirmed: (T) -> Boolean,
): T? {
    require(attempts > 0)
    repeat(attempts) { attempt ->
        val value =
            try {
                read()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        if (value != null && isConfirmed(value)) return value
        if (attempt < attempts - 1 && delayMillis > 0L) delay(delayMillis)
    }
    return null
}

/**
 * W8-T4：「加入歌单」里服务器歌单行是否可点。
 *
 * 服务器歌单只能收服务器曲目；混入本地媒体库曲目时整行禁用（不做部分写入）。
 */
internal fun canAddToServerPlaylist(
    playlist: MusicPlaylist,
    songs: List<MusicSong>,
    canWrite: Boolean = true,
    offline: Boolean = false,
): Boolean =
    playlist.kind == MusicPlaylistKind.SERVER &&
        canWrite &&
        !offline &&
        songs.isNotEmpty() &&
        songs.all { it.source == MusicItemSource.SERVER }

/** W8-T4：「加入歌单」对话框里的行文案（服务器歌单纯文本后缀，不新增组件）。 */
internal fun playlistAddRowLabel(playlist: MusicPlaylist): String =
    if (playlist.kind == MusicPlaylistKind.SERVER) {
        "${playlist.name} · 服务器"
    } else {
        playlist.name
    }
