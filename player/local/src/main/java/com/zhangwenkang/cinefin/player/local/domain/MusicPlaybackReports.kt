package com.zhangwenkang.cinefin.player.local.domain

import com.zhangwenkang.cinefin.identity.IdentityStateStatus
import com.zhangwenkang.cinefin.identity.IdentityStateStore
import com.zhangwenkang.cinefin.player.core.domain.models.MusicQueue
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.repository.catalog.CatalogPrincipalContext
import com.zhangwenkang.cinefin.repository.catalog.CatalogScope
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/** 控制器与视频接管共用同一个活动曲目。先冻结来源，Stop 时队列可能已被替换或清空。 */
@Singleton
class MusicPlaybackReports
@Inject
constructor(private val session: MediaCatalogSession, private val identity: IdentityStateStore) {
    internal class Track(val id: UUID, val origin: JellyfinOrigin?, val item: PlayerItem?)

    internal var active: Track? = null
        private set

    internal fun activate(id: UUID, queue: MusicQueue?): Track {
        val item = queue?.currentItem?.takeIf { it.itemId == id }
        val scope = eventScope()
        val origin =
            scope?.origin?.takeIf {
                queue?.owner == "${it.serverId}/${it.userId}" ||
                    // 离线冷启没有已发布的 API 身份，仍可凭本机文件归属核对保存账号。
                    (queue?.owner == null &&
                        scope.principalContext == CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT &&
                        item?.isDownload() == true)
            }
        return Track(id, origin, item).also { active = it }
    }

    private fun PlayerItem.isDownload() =
        mediaSourceUri.startsWith("/") || mediaSourceUri.startsWith("file:", true)

    private fun eventScope(): CatalogScope? {
        val snapshot = identity.read()
        if (snapshot.status != IdentityStateStatus.READY || snapshot.identityGeneration <= 0)
            return null
        val selection = snapshot.selection
        val server = selection.serverId ?: return null
        val user =
            runCatching { UUID.fromString(selection.userId ?: return null) }.getOrNull()
                ?: return null
        val context =
            if (selection.offlineMode) CatalogPrincipalContext.SAVED_OFFLINE_ACCOUNT
            else CatalogPrincipalContext.ONLINE_ACCOUNT
        return CatalogScope(JellyfinOrigin(server, user), context, snapshot.identityGeneration)
    }

    internal fun detach(): Track? = active.also { active = null }

    internal suspend fun start(track: Track) =
        report(track) { scope -> if (active === track) postPlaybackStart(track.id, scope) }

    internal suspend fun progress(track: Track, positionMs: Long, paused: Boolean) =
        report(track) { scope ->
            if (active === track)
                postPlaybackProgress(track.id, playbackPositionTicks(positionMs), paused, scope)
        }

    internal suspend fun stop(track: Track, positionMs: Long, durationMs: Long) =
        report(track) { scope ->
            postPlaybackStop(
                track.id,
                playbackPositionTicks(positionMs),
                playbackPercentage(positionMs, durationMs),
                scope,
            )
        }

    private suspend fun report(
        track: Track,
        send: suspend JellyfinRepository.(CatalogScope) -> Unit,
    ) {
        val item = track.item ?: return
        val scope = eventScope() ?: return
        if (track.origin != scope.origin) return
        val repository = session.repository()
        try {
            val uri = item.mediaSourceUri
            when {
                item.isDownload() -> {
                    // 离线清单可点播其他来源的文件。写进度必须额外核对源、路径和账号。
                    repository.getMusicQueueDownload(
                        track.id,
                        item.mediaSourceId,
                        scope.origin,
                        uri,
                    ) ?: return
                }
                !uri.startsWith("https://", true) && !uri.startsWith("http://", true) -> return
            }
            if (eventScope() == scope) repository.send(scope)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (error: Exception) {
            Timber.w(error, "音乐播放状态上报失败")
        }
    }
}
