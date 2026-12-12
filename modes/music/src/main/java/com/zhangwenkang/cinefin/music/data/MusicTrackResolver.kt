package com.zhangwenkang.cinefin.music.data

import android.content.Context
import android.net.Uri
import com.zhangwenkang.cinefin.api.MusicStreamRequest
import com.zhangwenkang.cinefin.local.LocalLibraryRepository
import com.zhangwenkang.cinefin.local.LocalMediaExtensions
import com.zhangwenkang.cinefin.local.LocalMediaKind
import com.zhangwenkang.cinefin.local.localItemIdFor
import com.zhangwenkang.cinefin.models.FindroidSource
import com.zhangwenkang.cinefin.models.FindroidSourceType
import com.zhangwenkang.cinefin.player.core.domain.models.PlayerItem
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSource
import com.zhangwenkang.cinefin.player.core.domain.models.TrackSourceType
import com.zhangwenkang.cinefin.player.core.playback.AudioCodec
import com.zhangwenkang.cinefin.player.core.playback.MusicAudioDecision
import com.zhangwenkang.cinefin.player.core.playback.MusicAudioNegotiation
import com.zhangwenkang.cinefin.player.local.capabilities.DeviceCapabilitiesProbe
import com.zhangwenkang.cinefin.repository.JellyfinOrigin
import com.zhangwenkang.cinefin.repository.JellyfinRepository
import com.zhangwenkang.cinefin.repository.MediaCatalogScope
import com.zhangwenkang.cinefin.repository.MediaCatalogSession
import com.zhangwenkang.cinefin.settings.domain.AppPreferences
import com.zhangwenkang.cinefin.settings.domain.MusicStreamingQuality
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.sdk.model.api.MediaStreamType
import timber.log.Timber

internal const val LOCAL_MUSIC_SOURCE_ID = "local"

/**
 * 音乐曲目 → [PlayerItem] 的解析（W1 R2；W5-T4 改为 `/Audio/{itemId}/universal` 协商）。
 *
 * 三条路径：
 * 1. 本地媒体库曲目（SAF `content://`）→ 直连本地文件；
 * 2. 已下载 / 合成 LOCAL 源 → 直连本地路径（离线可播，不经过服务器协商）；
 * 3. 服务器曲目 → 按设备音频解码能力 + 音质偏好决定直连 / 转码，再用 [MusicStreamRequest] 拼 `/Audio/{itemId}/universal`。
 *
 * 下载文件归属按当前账号核对，远端协商走独立的音乐源查询。
 */
@Singleton
class MusicTrackResolver
@Inject
constructor(
    private val catalogSession: MediaCatalogSession,
    private val localLibrary: LocalLibraryRepository,
    private val appPreferences: AppPreferences,
    @ApplicationContext private val context: Context,
) {

    /** 单曲解析（W3-R3b）：起播只需要被点的那一首，先解析它就能立刻出声， 其余曲目由调用方随后按需补齐——避免"点歌曲页任意一首要先串行解析整份列表"。 */
    suspend fun toPlayerItem(song: MusicSong): PlayerItem = song.resolve()

    /** 起播前本地曲目已经验证，远端地址按当前账号重新协商。 */
    internal suspend fun resolveRestoredItem(
        item: PlayerItem,
        currentRepository: JellyfinRepository,
        scope: MediaCatalogScope,
    ): PlayerItem? {
        if (isLocalPlaybackUri(item.mediaSourceUri)) return item
        val canReuseSavedAddress =
            queueStreamMatches(
                item.mediaSourceUri,
                currentRepository.getBaseUrl(),
                scope.userId,
                item.itemId,
            )
        return item.reparsedForPlayback(canReuseSavedAddress) { song ->
            resolveRemote(song, currentRepository)
        }
    }

    /** 远端协商只接受服务器媒体源。 */
    private suspend fun resolveRemote(
        song: MusicSong,
        currentRepository: JellyfinRepository,
    ): PlayerItem {
        val source =
            currentRepository.getRemoteMusicQueueSources(song.itemId).firstOrNull {
                it.type == FindroidSourceType.REMOTE
            } ?: error("曲目「${song.name}」没有可用的远端媒体源")
        return song.serverPlayerItem(source, currentRepository)
    }

    private suspend fun MusicSong.resolve(): PlayerItem {
        if (offlineSourceId != null && appPreferences.getValue(appPreferences.offlineMode)) {
            val source =
                catalogSession.repository().getOfflineMusicDownload(itemId, offlineSourceId)
                    ?: error("离线曲目已不可用")
            check(appPreferences.getValue(appPreferences.offlineMode)) { "已退出离线模式" }
            return localPlayerItem(source.path, mediaSourceId = source.id)
        }
        val indexed = localLibrary.playable(itemId)
        if (
            indexed?.kind == LocalMediaKind.MUSIC &&
                indexed.itemId == itemId &&
                indexed.uri.startsWith("content://", ignoreCase = true) &&
                localItemIdFor(indexed.uri) == itemId &&
                (localUri == null || localUri == indexed.uri)
        ) {
            return localPlayerItem(indexed.uri).withLocalReadability()
        }
        check(localUri?.startsWith("content://", ignoreCase = true) != true) { "本地音乐文档已不在当前索引中" }
        val scope = catalogSession.currentScope() ?: error("无法确认音乐来源账号")
        val repository = catalogSession.repository()
        val origin = JellyfinOrigin(scope.serverId, scope.userId)
        val downloaded = repository.getMusicQueueDownload(itemId, origin, expectedPath = localUri)
        check(localUri == null || downloaded != null) { "无法确认音乐文件来源" }
        check(catalogSession.isCurrent(scope)) { "音乐来源账号已切换" }
        val item =
            if (downloaded == null) {
                resolveRemote(this, repository)
            } else {
                localPlayerItem(downloaded.path, mediaSourceId = downloaded.id)
            }
        check(catalogSession.isCurrent(scope)) { "音乐来源账号已切换" }
        return item
    }

    /**
     * W5-T8（MUSIC-49）：本地 `content://` 源不可读时标记「不可用」而不是抛错。
     *
     * 条目仍进队列（保留显示快照与手动移除入口），播放链会跳过它；非 `content://` 源不做本地探测。
     */
    private suspend fun PlayerItem.withLocalReadability(): PlayerItem {
        if (!mediaSourceUri.startsWith("content://", ignoreCase = true)) return this
        val readable =
            withContext(Dispatchers.IO) {
                runCatching {
                        context.contentResolver
                            .openAssetFileDescriptor(Uri.parse(mediaSourceUri), "r")
                            ?.use { true } ?: false
                    }
                    .getOrDefault(false)
            }
        if (readable) return this
        Timber.w("本地曲目不可读，标记不可用：%s", name)
        return copy(unavailable = true)
    }

    private fun MusicSong.localPlayerItem(
        uri: String,
        mediaSourceId: String = LOCAL_MUSIC_SOURCE_ID,
    ): PlayerItem =
        PlayerItem(
            name = name,
            itemId = itemId,
            mediaSourceId = mediaSourceId,
            playbackPosition = resumePositionMs,
            mediaSourceUri = uri,
            thumbnailUri = imageUri,
            artist = artist,
            trackSource =
                TrackSource(
                    id = itemId.toString(),
                    sourceType = TrackSourceType.LOCAL,
                    streamUrl = uri,
                    duration = runtimeTicks / TICKS_PER_MS,
                    bitrate = bitrate,
                    codec = codec ?: container ?: LocalMediaExtensions.musicCodecOf(name),
                    container = container,
                    sampleRate = sampleRate,
                    bitDepth = bitDepth,
                    coverArtUrl = imageUri,
                    isTranscoded = false,
                ),
        )

    private fun MusicSong.serverPlayerItem(
        source: FindroidSource,
        streamRepository: JellyfinRepository,
    ): PlayerItem {
        val audioStream = source.mediaStreams.firstOrNull { it.type == MediaStreamType.AUDIO }
        val sourceCodec = audioStream?.codec?.takeIf { it.isNotBlank() } ?: codec
        val sourceBitrate = audioStream?.bitRate ?: bitrate ?: source.bitrate
        val sourceContainer = source.container ?: container ?: sourceCodec
        val preference = appPreferences.getValue(appPreferences.musicStreamingQuality)
        val supportedAudioCodecs = DeviceCapabilitiesProbe.probe(context).supportedAudioCodecs()
        val decision =
            MusicAudioNegotiation.decide(
                sourceCodec = sourceCodec,
                sourceBitrateBps = sourceBitrate,
                supportedAudioCodecs = supportedAudioCodecs,
                bitrateCeilingBps = MusicStreamingQuality.bitrateCeilingBps(preference),
                allowTranscoding = MusicStreamingQuality.transcodingEnabled(preference),
            )
        val ceiling = MusicStreamingQuality.bitrateCeilingBps(preference).takeIf { it > 0L }
        val request =
            when (decision) {
                MusicAudioDecision.DirectPlay ->
                    MusicStreamRequest(
                        directPlayContainers =
                            directPlayContainers(
                                supported = supportedAudioCodecs,
                                forceTranscode = false,
                                sourceContainer = sourceContainer,
                            ),
                        maxStreamingBitrate = ceiling,
                        enableRedirection = true,
                    )
                is MusicAudioDecision.Transcode ->
                    MusicStreamRequest(
                        directPlayContainers =
                            directPlayContainers(
                                supported = supportedAudioCodecs,
                                forceTranscode = true,
                                sourceContainer = sourceContainer,
                            ),
                        audioCodec = decision.audioCodec,
                        transcodingContainer = MusicAudioNegotiation.TRANSCODE_CONTAINER,
                        transcodingProtocol = TRANSCODING_PROTOCOL,
                        maxStreamingBitrate = ceiling ?: decision.audioBitRateBps.toLong(),
                        audioBitRate = decision.audioBitRateBps,
                        enableRedirection = true,
                    )
            }
        val streamUrl =
            streamRepository.getMusicStreamUrl(itemId, request)
                ?: error("曲目「$name」无法构造播放地址（服务器地址无效）")
        Timber.d(
            "音乐协商 item=%s codec=%s bitrate=%s pref=%s containers=%s decision=%s",
            itemId,
            sourceCodec,
            sourceBitrate,
            preference,
            request.directPlayContainers,
            decision,
        )
        return PlayerItem(
            name = name,
            itemId = itemId,
            mediaSourceId = source.id,
            // W2：服务器 UserData.playbackPositionTicks 换算出的续播位置（0 = 从头播放）
            playbackPosition = resumePositionMs,
            mediaSourceUri = streamUrl,
            thumbnailUri = imageUri,
            artist = artist,
            trackSource =
                TrackSource(
                    id = source.id.ifBlank { itemId.toString() },
                    sourceType = TrackSourceType.SERVER,
                    streamUrl = streamUrl,
                    duration = runtimeTicks / TICKS_PER_MS,
                    bitrate = sourceBitrate,
                    codec = sourceCodec,
                    container = sourceContainer,
                    sampleRate = audioStream?.sampleRate ?: sampleRate,
                    bitDepth = audioStream?.bitDepth ?: bitDepth,
                    channelCount = audioStream?.channels,
                    coverArtUrl = imageUri,
                    lyricsRef = "Audio/$itemId/Lyrics",
                    isTranscoded = decision is MusicAudioDecision.Transcode,
                ),
        )
    }

    /**
     * `Container` 直连容器表。
     *
     * 转码时剔除源容器，让服务端判定「不能直连」；剔除后为空时退回转码目标容器，避免发出空 `Container`。 设备能力探测失败（空集）时用默认音乐容器表，把判定交给服务端。
     */
    private fun directPlayContainers(
        supported: Set<AudioCodec>,
        forceTranscode: Boolean,
        sourceContainer: String?,
    ): List<String> {
        val base =
            if (supported.isEmpty()) DEFAULT_AUDIO_CONTAINERS
            else MusicAudioNegotiation.directPlayContainers(supported)
        if (!forceTranscode) return base
        val filtered = base.filterNot { container ->
            container.equals(sourceContainer, ignoreCase = true)
        }
        return filtered.ifEmpty { listOf(MusicAudioNegotiation.TRANSCODE_CONTAINER) }
    }

    private companion object {
        const val TICKS_PER_MS = 10_000L

        /** 转码协议：渐进式 HTTP（ExoPlayer 直接按字节流播，不依赖 HLS）。 */
        const val TRANSCODING_PROTOCOL = "http"

        /** 能力探测失败时的直连容器表（与 `AudioCodec.container` 同源，顺序稳定）。 */
        val DEFAULT_AUDIO_CONTAINERS: List<String> =
            MusicAudioNegotiation.directPlayContainers(AudioCodec.entries.toSet())
    }
}
