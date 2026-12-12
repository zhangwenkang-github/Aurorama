package com.zhangwenkang.cinefin.music.data

import com.zhangwenkang.cinefin.database.music.MusicStorage
import com.zhangwenkang.cinefin.database.music.StoredQueue
import com.zhangwenkang.cinefin.database.music.StoredQueueItem
import com.zhangwenkang.cinefin.database.music.StoredQueueKind
import com.zhangwenkang.cinefin.database.music.StoredQueueState
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.QueueSource
import com.zhangwenkang.cinefin.player.core.domain.models.RepeatMode
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSource
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSourceType
import com.zhangwenkang.cinefin.player.core.domain.models.isValidShuffleOrder
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber

/** 恢复出的队列与播放位置（位置已写回当前曲目的 `playbackPosition`，续播走既有 MU-9 语义）。 */
data class MusicQueueSnapshot(
    val queue: MusicQueue,
    val positionMs: Long,
    val savedAt: Long,
)

/**
 * 音乐队列持久化的域模型入口（W21-R2）。
 *
 * 只负责 `MusicQueue` ↔ `StoredQueue` 的映射，真正的 Room 读写在 data 层 `MusicStorage`。
 */
@Singleton
class MusicQueueStore @Inject constructor(private val storage: MusicStorage) {

    suspend fun save(queue: MusicQueue, positionMs: Long) {
        withContext(Dispatchers.IO) {
            storage.saveQueue(
                queue.toStored(positionMs = positionMs, savedAt = System.currentTimeMillis())
            )
        }
    }

    suspend fun load(): MusicQueueSnapshot? =
        withContext(Dispatchers.IO) { storage.loadQueue()?.toSnapshot() }

    suspend fun clear() = withContext(Dispatchers.IO) { storage.clearQueue() }
}

internal fun MusicQueue.toStored(positionMs: Long, savedAt: Long): StoredQueue = run {
    val mainItems = items.mapIndexedNotNull { index, item ->
        item.toStoredItem(position = index, kind = StoredQueueKind.MAIN)
    }
    // 正在播放的「接下来播放」条目回写成待播队首：进程被杀后曲目不丢（恢复后从主队列锚点续播），
    // 播放位置只写回主队列当前曲目（见 toSnapshot）。
    val upNextItems =
        (listOfNotNull(upNextPlaying) + upNext).mapIndexedNotNull { index, item ->
            item.toStoredItem(position = items.size + index, kind = StoredQueueKind.UP_NEXT)
        }
    val storedItems = mainItems + upNextItems
    // 随机序是「时间线下标」的排列：只有没有接下来播放条目时时间线 == 主队列，序才可复用。
    val canPersistOrder =
        upNextCount == 0 &&
            mainItems.size == items.size &&
            isValidShuffleOrder(shuffleOrder, items.size)
    StoredQueue(
        items = storedItems,
        state =
            StoredQueueState(
                currentIndex = currentIndex,
                positionMs = positionMs.coerceAtLeast(0L),
                repeatMode = repeatMode.name,
                shuffleEnabled = shuffleEnabled,
                source = source.name,
                sourceId = sourceId,
                savedAt = savedAt,
                shuffleOrder = shuffleOrder.takeIf { canPersistOrder }?.joinToString(","),
                shuffleSeed = shuffleSeed.takeIf { canPersistOrder },
                shuffleKeepCurrentFirst = shuffleKeepCurrentFirst && shuffleEnabled,
                owner = owner,
            ),
    )
}

internal fun StoredQueue.toSnapshot(): MusicQueueSnapshot? {
    val ordered = items.sortedBy { item -> item.position }
    // W3-T17：逐项恢复——只有确认损坏（id 非法 / 没有媒体地址）的行才剔除，其余（含「不可用」标记）原样保留。
    val restoredWithOriginalIndex =
        ordered
            .filter { item -> item.kind != StoredQueueKind.UP_NEXT }
            .mapIndexedNotNull { index, item ->
                item.toPlayerItemOrNull()?.let { playerItem -> index to playerItem }
            }
    val restoredItems = restoredWithOriginalIndex.map { (_, playerItem) -> playerItem }
    if (restoredItems.isEmpty()) return null
    val restoredUpNext =
        ordered
            .filter { item -> item.kind == StoredQueueKind.UP_NEXT }
            .mapNotNull { item -> item.toPlayerItemOrNull() }
    val positionMs = state.positionMs.coerceAtLeast(0L)
    // W3-T17：保存的当前曲目若被剔除，就近落到下一个仍可恢复的条目（没有再回退上一个），
    // 不再对原下标做盲 clamp（那会让「续播」悄悄落在另一首无关曲目上）。
    val currentIndex =
        restoredCurrentIndex(
            savedCurrentIndex = state.currentIndex,
            keptOriginalIndices = restoredWithOriginalIndex.map { (index, _) -> index },
        ) ?: return null
    val restoredShuffleOrder =
        decodeShuffleOrder(state.shuffleOrder)?.takeIf { order ->
            restoredUpNext.isEmpty() && isValidShuffleOrder(order, restoredItems.size)
        }
    val restoredShuffleSeed = state.shuffleSeed.takeIf { restoredShuffleOrder != null }
    // 保存位置写回当前曲目：恢复播放时 setQueue 会按 PlayerItem.playbackPosition 续播（与 MU-9 同一条路径）。
    val itemsWithResume = restoredItems.mapIndexed { index, item ->
        if (index == currentIndex) item.copy(playbackPosition = positionMs) else item
    }
    return MusicQueueSnapshot(
        queue =
            MusicQueue(
                items = itemsWithResume,
                currentIndex = currentIndex,
                repeatMode = parseRepeatMode(state.repeatMode),
                shuffleEnabled = state.shuffleEnabled,
                source = parseQueueSource(state.source),
                sourceId = state.sourceId,
                shuffleOrder = restoredShuffleOrder,
                shuffleSeed = restoredShuffleSeed,
                upNext = restoredUpNext,
                shuffleKeepCurrentFirst = state.shuffleKeepCurrentFirst && state.shuffleEnabled,
                owner = state.owner,
            ),
        positionMs = positionMs,
        savedAt = state.savedAt,
    )
}

/**
 * W3-T17：快照恢复时的当前曲目定位（纯函数）。
 *
 * 保存时的当前条目若确认损坏被剔除（[keptOriginalIndices] 里没有它），就近落到**下一个**仍可恢复的条目； 后面没有则回退到**上一个**；一个都不剩才返回
 * null（此时整份快照确实无可用条目，才作废）。
 */
internal fun restoredCurrentIndex(
    savedCurrentIndex: Int,
    keptOriginalIndices: List<Int>,
): Int? {
    if (keptOriginalIndices.isEmpty()) return null
    val exact = keptOriginalIndices.indexOf(savedCurrentIndex)
    if (exact >= 0) return exact
    val next = keptOriginalIndices.indexOfFirst { originalIndex ->
        originalIndex > savedCurrentIndex
    }
    if (next >= 0) return next
    return keptOriginalIndices.lastIndex
}

/**
 * 恢复条目的媒体地址是否可以直接交给播放器（本地文件 / 文档 URI）。
 *
 * http(s) 流地址是上一个会话的产物：主机、`UserId` / `DeviceId` 与协商参数都可能已过期（换服务器 / 换账号 / 断网），
 * 恢复时必须按当前解析链重解析，不能直接信任（W9-T5 F4b）。
 */
internal fun isLocalPlaybackUri(uri: String): Boolean =
    uri.startsWith("content://", ignoreCase = true) ||
        uri.startsWith("file:", ignoreCase = true) ||
        uri.startsWith("/")

/** 保留通过核验的原始顺序，用户指定的当前曲目无法核验时由调用方决定是否放弃。 */
internal suspend fun MusicQueue.withValidatedSources(
    requireCurrent: Boolean = true,
    validate: suspend (PlayerItem) -> PlayerItem?,
): MusicQueue? {
    val validatedMain = items.mapIndexedNotNull { index, item ->
        validate(item)?.let { index to it }
    }
    val nextCurrent = validatedMain.indexOfFirst { (index, _) -> index == currentIndex }
    if (validatedMain.isEmpty() || (requireCurrent && nextCurrent < 0)) return null
    val validatedUpNext = upNext.mapNotNull { item -> validate(item) }
    val validatedPlaying = upNextPlaying?.let { item -> validate(item) }
    if (requireCurrent && upNextPlaying != null && validatedPlaying == null) return null
    val topologyMatches =
        validatedMain.size == items.size &&
            validatedUpNext.size == upNext.size &&
            (upNextPlaying == null || validatedPlaying != null)
    return copy(
        items = validatedMain.map { (_, item) -> item },
        currentIndex = nextCurrent.coerceAtLeast(0),
        upNext = validatedUpNext,
        upNextPlaying = validatedPlaying,
        shuffleOrder = shuffleOrder.takeIf { topologyMatches },
        shuffleSeed = shuffleSeed.takeIf { topologyMatches },
    )
}

internal fun PlayerItem.withRestoredDownload(source: FindroidSource): PlayerItem =
    copy(
        mediaSourceUri = source.path,
        mediaSourceId = source.id,
        trackSource =
            TrackSource(
                id = source.id,
                sourceType = TrackSourceType.LOCAL,
                streamUrl = source.path,
                isTranscoded = false,
            ),
        unavailable = false,
    )

/** 恢复条目 → 起播重解析用的 [MusicSong]（只需要 id / 名称 / 封面与快照续播位置）。 */
internal fun PlayerItem.toRestoreMusicSong(): MusicSong =
    MusicSong(
        itemId = itemId,
        name = name,
        albumName = "",
        artist = artist,
        indexNumber = indexNumber,
        runtimeTicks = 0L,
        imageUri = thumbnailUri,
        resumePositionMs = playbackPosition.coerceAtLeast(0L),
    )

internal suspend fun PlayerItem.reparsedForPlayback(
    canReuseSavedAddress: Boolean,
    resolve: suspend (MusicSong) -> PlayerItem,
): PlayerItem? {
    if (isLocalPlaybackUri(mediaSourceUri)) return this
    val resolved =
        try {
            resolve(toRestoreMusicSong())
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.w(error, "恢复条目重解析失败：%s", name)
            return takeIf { canReuseSavedAddress }
        }
    return resolved.copy(playbackPosition = playbackPosition.coerceAtLeast(0L))
}

internal fun decodeShuffleOrder(raw: String?): List<Int>? {
    if (raw.isNullOrBlank()) return null
    return raw.split(',').map { part -> part.trim().toIntOrNull() ?: return null }
}

private fun PlayerItem.toStoredItem(position: Int, kind: String): StoredQueueItem? {
    // 没有媒体地址的条目无法恢复播放（正常情况下解析过的曲目都有直连或转码地址）。
    if (mediaSourceUri.isBlank()) return null
    return StoredQueueItem(
        position = position,
        itemId = itemId.toString(),
        name = name,
        mediaSourceId = mediaSourceId,
        playbackPositionMs = playbackPosition.coerceAtLeast(0L),
        mediaSourceUri = mediaSourceUri,
        thumbnailUri = thumbnailUri,
        indexNumber = indexNumber,
        artist = artist,
        kind = kind,
        unavailable = unavailable,
    )
}

private fun StoredQueueItem.toPlayerItemOrNull(): PlayerItem? {
    val parsedId = runCatching { UUID.fromString(itemId) }.getOrNull() ?: return null
    if (mediaSourceUri.isBlank()) return null
    return PlayerItem(
        name = name,
        itemId = parsedId,
        mediaSourceId = mediaSourceId,
        playbackPosition = playbackPositionMs.coerceAtLeast(0L),
        mediaSourceUri = mediaSourceUri,
        indexNumber = indexNumber,
        thumbnailUri = thumbnailUri,
        artist = artist,
        trackSource = restoredTrackSource(mediaSourceUri),
        unavailable = unavailable,
    )
}

/**
 * 冷启动恢复队列没有 [TrackSource] 快照，按地址回推最少语义（MUSIC-01/03）： 本地文件 / 文档 URI = LOCAL；`/Audio/{id}/universal`
 * 且带转码参数 = 仍在转码。
 *
 * 只回推「来源类型 + 是否转码」，codec / 码率等保持 null（未知 ≠ 直连证据），避免恢复后 UI 误标。
 */
internal fun restoredTrackSource(uri: String): TrackSource {
    val local = isLocalPlaybackUri(uri)
    val universal = !local && uri.contains(UNIVERSAL_AUDIO_PATH, ignoreCase = true)
    val transcoded =
        universal &&
            (uri.contains("AudioCodec=", ignoreCase = true) ||
                uri.contains("AudioBitRate=", ignoreCase = true))
    return TrackSource(
        id = "",
        sourceType = if (local) TrackSourceType.LOCAL else TrackSourceType.SERVER,
        streamUrl = uri,
        isTranscoded = transcoded,
    )
}

private const val UNIVERSAL_AUDIO_PATH = "/universal"

private fun parseRepeatMode(raw: String): RepeatMode = runCatching {
    RepeatMode.valueOf(raw)
}
    .getOrDefault(RepeatMode.OFF)

private fun parseQueueSource(raw: String): QueueSource = runCatching {
    QueueSource.valueOf(raw)
}
    .getOrDefault(QueueSource.MANUAL)
