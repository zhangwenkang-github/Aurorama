package com.zhangwenkang.cinefin.music.data

import java.util.UUID

internal fun suggestedPlaylistCopyName(
    originalName: String,
    existingNames: Set<String>,
): String {
    val base = originalName.trim().ifEmpty { "歌单" }
    if (base !in existingNames) return base
    var suffix = 2
    while ("$base（$suffix）" in existingNames) suffix++
    return "$base（$suffix）"
}

internal enum class PlaylistCopySkipReason {
    LOCAL_LIBRARY,
    OTHER_SERVER,
    OTHER_ACCOUNT,
    NO_STABLE_IDENTITY,
    NOT_VISIBLE,
}

internal fun PlaylistCopySkipReason.label(): String =
    when (this) {
        PlaylistCopySkipReason.LOCAL_LIBRARY -> "本地媒体库曲目"
        PlaylistCopySkipReason.OTHER_SERVER -> "来自其他服务器"
        PlaylistCopySkipReason.OTHER_ACCOUNT -> "来自其他账户"
        PlaylistCopySkipReason.NO_STABLE_IDENTITY -> "没有稳定曲目身份"
        PlaylistCopySkipReason.NOT_VISIBLE -> "当前账户或音乐库不可见"
    }

internal data class PlaylistCopySkippedTrack(
    val position: Int,
    val displayName: String,
    val artist: String?,
    val reason: PlaylistCopySkipReason,
)

internal data class LocalPlaylistUploadPlan(
    val itemIds: List<UUID>,
    val skipped: List<PlaylistCopySkippedTrack>,
) {
    val uploadableCount: Int
        get() = itemIds.size

    val emptyReason: String?
        get() =
            when {
                uploadableCount > 0 -> null
                skipped.isEmpty() -> "歌单为空，没有可上传曲目"
                skipped.all { it.reason == PlaylistCopySkipReason.LOCAL_LIBRARY } ->
                    "歌单只包含本地媒体库曲目，不能上传到服务器"
                skipped.any { it.reason == PlaylistCopySkipReason.NOT_VISIBLE } -> "当前音乐库中没有可上传的曲目"
                else -> "没有当前服务器和账户可上传的曲目"
            }
}

/**
 * 仅用持久身份和当前账号的可见性结果生成上传批次；标题、路径和 URI 不参与匹配。
 *
 * [visibleItemIds] 由服务器按当前用户与所选音乐库回读；重复项在 [LocalPlaylistUploadPlan.itemIds] 中按原行序保留。
 */
internal fun planLocalPlaylistUpload(
    entries: List<LocalPlaylistEntry>,
    currentServerId: String,
    currentUserId: UUID,
    visibleItemIds: Set<UUID>,
): LocalPlaylistUploadPlan {
    val itemIds = mutableListOf<UUID>()
    val skipped = mutableListOf<PlaylistCopySkippedTrack>()
    entries.forEachIndexed { index, entry ->
        val position = index + 1
        val ref = entry.track.ref
        val reason =
            when (ref) {
                is TrackRef.Local -> PlaylistCopySkipReason.LOCAL_LIBRARY
                is TrackRef.Unresolved -> PlaylistCopySkipReason.NO_STABLE_IDENTITY
                is TrackRef.Server ->
                    when {
                        ref.serverId != currentServerId -> PlaylistCopySkipReason.OTHER_SERVER
                        ref.userId != currentUserId -> PlaylistCopySkipReason.OTHER_ACCOUNT
                        ref.itemId !in visibleItemIds -> PlaylistCopySkipReason.NOT_VISIBLE
                        else -> null
                    }
            }
        if (reason == null) {
            itemIds += (ref as TrackRef.Server).itemId
        } else {
            skipped +=
                PlaylistCopySkippedTrack(
                    position = position,
                    displayName = entry.track.snapshot.displayName,
                    artist = entry.track.snapshot.artist,
                    reason = reason,
                )
        }
    }
    return LocalPlaylistUploadPlan(itemIds = itemIds, skipped = skipped)
}

/**
 * 服务器歌单另存本地前的身份转换。
 *
 * 服务器返回行若携带显式 server/user，必须与本次读取作用域一致；缺失身份只能在服务器可见性读取已确认后补成当前作用域。
 */
internal fun serverPlaylistTracksForLocalCopy(
    songs: List<MusicSong>,
    currentServerId: String,
    currentUserId: UUID,
): List<LocalPlaylistTrack>? {
    if (currentServerId.isBlank()) return null
    val currentUserIdText = currentUserId.toString()
    val valid = songs.all { song ->
        song.source == MusicItemSource.SERVER &&
            (song.serverId == null || song.serverId == currentServerId) &&
            (song.userId == null || song.userId == currentUserIdText)
    }
    if (!valid) return null
    return songs.map { song -> song.toLocalPlaylistTrack(currentServerId, currentUserId) }
}

/** 本地副本创建后必须按持久身份、行序和重复项逐项回读，不能只信任请求数量。 */
internal fun confirmedLocalPlaylistCopyCount(
    entries: List<LocalPlaylistEntry>,
    expectedRefs: List<TrackRef>,
): Int? =
    if (entries.map { it.track.ref } == expectedRefs) {
        expectedRefs.size
    } else {
        null
    }
