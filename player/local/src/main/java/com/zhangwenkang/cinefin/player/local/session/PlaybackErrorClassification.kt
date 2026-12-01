package com.zhangwenkang.cinefin.player.local.session

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.PlaybackException
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlaybackException

/**
 * 播放错误码分类（VIDEO-04 / L5 回退链口径）。
 *
 * 从 `PlayerViewModel` 提出成纯函数：回退链是否接管只由错误码决定，单测直接喂 [PlaybackException.ERROR_CODE_*] 钉住口径，避免判定被悄悄改宽。
 */
internal object PlaybackErrorClassification {

    private val mpvSoftwareFormats =
        setOf(
            "video/avc",
            "video/hevc",
            "video/mp4v-es",
            "video/mpeg2",
            "video/x-vnd.on2.vp8",
            "video/x-vnd.on2.vp9",
            "video/av01",
            "video/mjpeg",
            "video/x-motion-jpeg",
            "audio/mp4a-latm",
            "audio/mpeg",
            "audio/ac3",
            "audio/eac3",
            "audio/flac",
            "audio/opus",
            "audio/vorbis",
            "audio/alac",
            "audio/vnd.dts",
            "audio/vnd.dts.hd",
        )

    internal fun mpvCanDecode(format: Format): Boolean =
        format.drmInitData == null &&
            format.cryptoType == C.CRYPTO_TYPE_NONE &&
            format.sampleMimeType in mpvSoftwareFormats

    fun mpvCanHandleFailure(error: PlaybackException, tracks: Tracks): Boolean {
        if (!isCodecCapabilityError(error.errorCode)) return false
        (error as? ExoPlaybackException)?.rendererFormat?.let {
            return mpvCanDecode(it)
        }
        val selected =
            tracks.groups
                .filter { it.type == C.TRACK_TYPE_VIDEO || it.type == C.TRACK_TYPE_AUDIO }
                .flatMap { group ->
                    (0 until group.length).filter(group::isTrackSelected).map(group::getTrackFormat)
                }
        return selected.isNotEmpty() && selected.all(::mpvCanDecode)
    }

    /** 只有「内核解不了这个格式」类错误才值得换内核；网络、DRM、容器损坏等换内核也没用。 */
    fun isCodecCapabilityError(errorCode: Int): Boolean =
        when (errorCode) {
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES,
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> true
            else -> false
        }

    /** 网络 / IO / 未分类：走原地重试，换内核救不了。 */
    fun isNetworkOrSourceError(errorCode: Int): Boolean =
        when (errorCode) {
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
            PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
            PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED,
            PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED,
            PlaybackException.ERROR_CODE_UNSPECIFIED -> true
            else -> false
        }
}
