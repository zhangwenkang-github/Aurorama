package com.zhangwenkang.cinefin.music.data

import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.local.LocalMediaKind
import com.zhangwenkang.cinefin.local.localItemIdFor
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.isValidShuffleOrder
import com.zhangwenkang.cinefin.player.local.domain.MusicPlaybackController
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogAccessMode
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber

/**
 * 音乐队列自动存档（W21-R2）。
 *
 * App 进程级单例：用户离开音乐页后（音乐仍在后台播放）位置照样持续落盘， 队列结构变化立即保存、播放位置按 [SAVE_INTERVAL_MS] 节流保存，杀进程 /
 * 重启后从最近一次快照恢复。 存档只写不清：音乐被视频抢占（`stop()`）时保留快照，下次进入音乐模式仍可恢复。
 *
 * 快照中的下载文件按保存的媒体源和当前账号核对，未下载的曲目在起播时重新协商。
 */
@Singleton
class MusicQueuePersister
@Inject
constructor(
    private val store: MusicQueueStore,
    private val playbackController: MusicPlaybackController,
    private val appPreferences: AppPreferences,
    private val catalogSession: MediaCatalogSession,
    private val localLibrary: LocalLibraryRepository,
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val saveMutex = Mutex()
    private var started = false

    /** 幂等启动：由音乐 ViewModel 首次进入时调用。 */
    fun start() {
        if (started) return
        started = true
        scope.launch {
            playbackController.queue.collect { queue -> if (queue != null) persist(queue) }
        }
        scope.launch {
            while (isActive) {
                delay(SAVE_INTERVAL_MS)
                playbackController.queue.value?.let { queue -> persist(queue) }
            }
        }
    }

    fun currentOwner(): String? = catalogSession.currentAccountKey()

    /** 读取上次快照；用户在偏好里关闭恢复开关时返回 null。 */
    suspend fun load(): MusicQueueSnapshot? {
        if (!enabled()) return null
        val scope = catalogSession.currentScope() ?: return null
        val snapshot = store.load() ?: return null
        val owner = scope.accountKey
        val queue = snapshot.queue
        if (queue.owner != null && queue.owner != owner) return null
        val repository = catalogSession.repository()
        val legacyBaseUrl =
            if (queue.owner == null) repository.getMusicQueueBaseUrl(scope.serverId) else null
        val restored =
            queue.withValidatedSources { item ->
                item.validateRestoredSource(repository, scope, legacyBaseUrl, queue.owner == null)
            } ?: return null
        if (catalogSession.currentScope() != scope) return null
        return snapshot.copy(queue = restored.copy(owner = owner))
    }

    /** 播放器会同时装载主队列和待播。起播前复核全部地址和当前身份。 */
    internal suspend fun prepareForPlayback(
        queue: MusicQueue,
        requireCurrent: Boolean = true,
        prepare: suspend (MusicQueue, JellyfinRepository, MediaCatalogScope) -> MusicQueue? =
            { validated, _, _ ->
                validated
            },
    ): MusicQueue? {
        val scope = catalogSession.currentScope() ?: return null
        if (queue.owner != scope.accountKey) return null
        val repository = catalogSession.repository()
        val baseUrl = repository.getMusicQueueBaseUrl(scope.serverId)
        val isOnline = scope.accessMode == MediaCatalogAccessMode.Online
        val retainsOnlineItems =
            !isOnline &&
                queue.playbackItems.any { item ->
                    queueStreamMatches(item.mediaSourceUri, baseUrl, scope.userId, item.itemId)
                }
        val validated =
            queue.withValidatedSources(requireCurrent) { item ->
                if (isLocalPlaybackUri(item.mediaSourceUri)) {
                    item.validateRestoredSource(repository, scope)
                } else {
                    item.takeIf {
                        isOnline &&
                            queueStreamMatches(it.mediaSourceUri, baseUrl, scope.userId, it.itemId)
                    }
                }
            } ?: return null
        if (catalogSession.currentScope() != scope) return null
        return prepare(validated, repository, scope)
            ?.takeIf { catalogSession.currentScope() == scope }
            ?.let { queue ->
                queue.copy(
                    preserveStoredSnapshot = queue.preserveStoredSnapshot || retainsOnlineItems
                )
            }
    }

    /** 歌单再次起播前，已恢复的本地条目仍需核对同一账号及本机路径。 */
    internal suspend fun validateLocalForPlayback(item: PlayerItem): PlayerItem? {
        if (!isLocalPlaybackUri(item.mediaSourceUri)) return null
        val scope = catalogSession.currentScope() ?: return null
        return item.validateRestoredSource(catalogSession.repository(), scope)?.takeIf {
            catalogSession.currentScope() == scope
        }
    }

    private suspend fun PlayerItem.validateRestoredSource(
        repository: JellyfinRepository,
        scope: MediaCatalogScope,
        legacyBaseUrl: String? = null,
        legacy: Boolean = false,
    ): PlayerItem? {
        val uri = mediaSourceUri
        val local = isLocalPlaybackUri(uri)
        if (!local) {
            val address = uri.toHttpUrlOrNull() ?: return null
            val users = address.queueUsers()
            if (
                users.isNotEmpty() &&
                    !users.singleOrNull().equals(scope.userId.toString(), ignoreCase = true)
            ) {
                return null
            }
            if (legacy && !queueStreamMatches(uri, legacyBaseUrl, scope.userId, itemId)) return null
        }
        return try {
            if (uri.startsWith("content://", ignoreCase = true)) {
                if (mediaSourceId != LOCAL_MUSIC_SOURCE_ID || localItemIdFor(uri) != itemId) {
                    return null
                }
                val indexed = localLibrary.playable(itemId) ?: return null
                takeIf {
                    indexed.itemId == itemId &&
                        indexed.kind == LocalMediaKind.MUSIC &&
                        indexed.uri == uri
                }
            } else {
                val origin = JellyfinOrigin(scope.serverId, scope.userId)
                val path = uri.takeIf { local }
                val download = repository.getMusicQueueDownload(itemId, mediaSourceId, origin, path)
                download?.let { withRestoredDownload(it) } ?: takeUnless { local }
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (error: Exception) {
            Timber.w(error, "恢复音乐队列时无法核对来源：%s", itemId)
            takeUnless { local }
        }
    }

    /** 恢复态下的队列编辑（拖拽 / 移除）立即落盘。 */
    fun persistNow(queue: MusicQueue) {
        scope.launch { persist(queue) }
    }

    suspend fun clear() = store.clear()

    private suspend fun persist(queue: MusicQueue) {
        if (!enabled() || queue.preserveStoredSnapshot) return
        val liveQueuePresent = playbackController.queue.value != null
        if (!queueCanPersistShuffleSnapshot(queue, liveQueuePresent)) return
        // 活动会话读实时位置；恢复态（播放器未装载）读快照里写回的续播位置，避免编辑队列时把位置清零。
        val positionMs =
            queuePersistPositionMs(
                liveQueuePresent = liveQueuePresent,
                livePositionMs = playbackController.positionMs.value,
                restoredPositionMs = queue.currentItem?.playbackPosition ?: 0L,
            )
        saveMutex.withLock { store.save(queue, positionMs) }
    }

    private fun enabled(): Boolean = appPreferences.getValue(appPreferences.musicResumeQueue)

    private companion object {
        /** 位置落盘节流：最多丢 5 秒播放进度。 */
        const val SAVE_INTERVAL_MS = 5_000L
    }
}

private val MediaCatalogScope.accountKey: String
    get() = "$serverId/$userId"

/** 旧队列的远端地址必须对应当前反代路径、账号及曲目。 */
internal fun queueStreamMatches(
    raw: String,
    baseUrl: String?,
    userId: UUID,
    itemId: UUID,
): Boolean {
    val item = raw.toHttpUrlOrNull() ?: return false
    val base = baseUrl?.toHttpUrlOrNull() ?: return false
    if (item.scheme != base.scheme || item.host != base.host || item.port != base.port) return false
    if (item.username.isNotEmpty() || item.password.isNotEmpty()) return false
    val prefix = base.pathSegments.dropLastWhile { it.isEmpty() }
    val path = item.pathSegments
    if (path.take(prefix.size) != prefix) return false
    val audioPath = path.drop(prefix.size)
    return audioPath.size == 3 &&
        audioPath[0].equals("Audio", ignoreCase = true) &&
        audioPath[1].equals(itemId.toString(), ignoreCase = true) &&
        audioPath[2].equals("universal", ignoreCase = true) &&
        item.queueUsers().singleOrNull().equals(userId.toString(), ignoreCase = true)
}

private fun HttpUrl.queueUsers(): List<String?> = buildList {
    for (index in 0 until querySize) {
        if (queryParameterName(index).equals("UserId", ignoreCase = true)) {
            add(queryParameterValue(index))
        }
    }
}

/**
 * 存档位置取值（W21-R2）：活动会话用播放器实时位置；恢复态用快照里写回的续播位置。
 *
 * 真机回归拦下的 bug：恢复态编辑队列时若照读播放器位置（无会话 = 0），会把保存的位置清零。
 */
internal fun queuePersistPositionMs(
    liveQueuePresent: Boolean,
    livePositionMs: Long,
    restoredPositionMs: Long,
): Long =
    if (liveQueuePresent) {
        livePositionMs.coerceAtLeast(0L)
    } else {
        restoredPositionMs.coerceAtLeast(0L)
    }

/**
 * 活动队列只有在 player 回读完成后才可落盘。`setQueue` 会先发布新自然队列、随后安装 / 回读实际序；若这一过渡态也保存， Persister 可能把旧实际序错配到新条目。
 */
internal fun queueCanPersistShuffleSnapshot(
    queue: MusicQueue,
    liveQueuePresent: Boolean,
): Boolean = !liveQueuePresent || isValidShuffleOrder(queue.shuffleOrder, queue.playbackItems.size)
