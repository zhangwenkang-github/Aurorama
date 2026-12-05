package com.zhangwenkang.cinefin.music.presentation

import com.zhangwenkang.cinefin.music.data.MusicPlaylistKind
import com.zhangwenkang.cinefin.music.data.PlaylistCopySkippedTrack
import java.util.UUID

internal enum class PlaylistCopyDirection(
    val title: String,
    val confirmLabel: String,
) {
    UPLOAD_TO_SERVER(title = "上传到服务器", confirmLabel = "上传"),
    SAVE_LOCALLY(title = "保存为本地歌单", confirmLabel = "保存"),
}

internal fun playlistCopyDirection(sourceKind: MusicPlaylistKind): PlaylistCopyDirection =
    when (sourceKind) {
        MusicPlaylistKind.LOCAL -> PlaylistCopyDirection.UPLOAD_TO_SERVER
        MusicPlaylistKind.SERVER -> PlaylistCopyDirection.SAVE_LOCALLY
    }

internal data class PlaylistCopyScope(
    val serverId: String,
    val userId: UUID,
    val libraryId: UUID?,
)

internal fun playlistCopyScopeMatches(
    prepared: PlaylistCopyScope,
    current: PlaylistCopyScope?,
): Boolean = prepared == current

internal sealed interface PlaylistCopyUiState {
    val sourceName: String
    val direction: PlaylistCopyDirection

    data class Loading(
        override val sourceName: String,
        override val direction: PlaylistCopyDirection,
    ) : PlaylistCopyUiState

    data class Blocked(
        override val sourceName: String,
        override val direction: PlaylistCopyDirection,
        val reason: String,
    ) : PlaylistCopyUiState

    data class Review(
        override val sourceName: String,
        override val direction: PlaylistCopyDirection,
        val name: String,
        val itemCount: Int,
        val skipped: List<PlaylistCopySkippedTrack>,
        val submitting: Boolean = false,
    ) : PlaylistCopyUiState {
        val canConfirm: Boolean
            get() =
                name.isNotBlank() &&
                    !submitting &&
                    (itemCount > 0 || direction == PlaylistCopyDirection.SAVE_LOCALLY)
    }
}

internal data class PlaylistCopyFeedback(val message: String)

internal fun playlistCopySuccessMessage(
    direction: PlaylistCopyDirection,
    sourceName: String,
    targetName: String,
    actualCount: Int,
): String =
    when (direction) {
        PlaylistCopyDirection.UPLOAD_TO_SERVER ->
            "已将「$sourceName」上传为服务器歌单《$targetName》 · $actualCount 首"
        PlaylistCopyDirection.SAVE_LOCALLY ->
            "已将服务器歌单《$sourceName》保存为本地歌单《$targetName》 · $actualCount 首"
    }

internal fun playlistCopyUnconfirmedMessage(
    direction: PlaylistCopyDirection,
    sourceName: String,
    targetName: String,
    requestedCount: Int,
): String =
    when (direction) {
        PlaylistCopyDirection.UPLOAD_TO_SERVER ->
            "已提交服务器歌单《$targetName》，但未回读确认 $requestedCount 首；原歌单未改动"
        PlaylistCopyDirection.SAVE_LOCALLY ->
            "已写入本地歌单《$targetName》，但未回读确认 $requestedCount 首；服务器歌单《$sourceName》未改动"
    }
