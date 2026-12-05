package com.zhangwenkang.cinefin.music.data

import com.zhangwenkang.cinefin.repository.MetadataNamespace
import java.util.UUID
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicRepositoryEmbeddedArtworkProjectionTest {
    @Test
    fun `existing primary image always wins over album and embedded artwork`() {
        val imageUri =
            songDto(
                    imageTag = "primary-tag",
                    albumImageTag = "album-tag",
                    embeddedImage = true,
                )
                .musicArtworkUri(BASE_URL, NAMESPACE, "flac")!!

        assertTrue(imageUri.startsWith("$BASE_URL/Items/$ITEM_ID/Images/Primary"))
        assertFalse(imageUri.startsWith(EmbeddedAudioArtworkUri.PREFIX))
    }

    @Test
    fun `valid album image wins over embedded artwork`() {
        val imageUri =
            songDto(
                    imageTag = null,
                    albumImageTag = "album-tag",
                    embeddedImage = true,
                )
                .musicArtworkUri(BASE_URL, NAMESPACE, "flac")!!

        assertTrue(imageUri.contains("/Items/$ALBUM_ID/Images/Primary"))
        assertFalse(imageUri.startsWith(EmbeddedAudioArtworkUri.PREFIX))
    }

    @Test
    fun `declared embedded stream projects token-free identity bound artwork URI`() {
        val uri =
            songDto(
                    imageTag = null,
                    albumImageTag = null,
                    embeddedImage = true,
                )
                .musicArtworkUri(BASE_URL, NAMESPACE, "flac")!!
        val parsed = EmbeddedAudioArtworkUri.parse(uri)!!

        assertTrue(EmbeddedAudioArtworkUri.isEmbedded(uri))
        assertEquals(SERVER_ID, parsed.serverId)
        assertEquals(USER_ID, parsed.userId)
        assertEquals(ITEM_ID, parsed.itemId)
        assertEquals("flac", parsed.container)
        assertFalse(uri.contains(ACCESS_TOKEN, ignoreCase = true))
    }

    @Test
    fun `song without declared embedded image remains placeholder eligible`() {
        assertNull(
            songDto(
                    imageTag = null,
                    albumImageTag = null,
                    embeddedImage = false,
                )
                .musicArtworkUri(BASE_URL, NAMESPACE, "flac")
        )
    }

    @Test
    fun `missing library identity fails closed instead of creating cross account URI`() {
        assertNull(
            songDto(
                    imageTag = null,
                    albumImageTag = null,
                    embeddedImage = true,
                )
                .musicArtworkUri(BASE_URL, namespace = null, sourceContainer = "flac")
        )
    }

    @Test
    fun `embedded stream without a usable container remains placeholder eligible`() {
        assertNull(
            songDto(
                    imageTag = null,
                    albumImageTag = null,
                    embeddedImage = true,
                )
                .musicArtworkUri(BASE_URL, NAMESPACE, sourceContainer = null)
        )
    }

    private fun songDto(
        imageTag: String?,
        albumImageTag: String?,
        embeddedImage: Boolean,
    ): BaseItemDto =
        BaseItemDto(
            id = ITEM_ID,
            type = BaseItemKind.AUDIO,
            name = "Town of Windmill",
            album = "Test Album",
            albumId = albumImageTag?.let { ALBUM_ID },
            albumPrimaryImageTag = albumImageTag,
            container = "flac",
            imageTags = imageTag?.let { mapOf(ImageType.PRIMARY to it) },
            mediaStreams =
                if (embeddedImage) {
                    listOf(
                        MediaStream(
                            codec = "mjpeg",
                            type = MediaStreamType.EMBEDDED_IMAGE,
                            index = 1,
                            isInterlaced = false,
                            isDefault = false,
                            isForced = false,
                            isHearingImpaired = false,
                            isExternal = false,
                            isTextSubtitleStream = false,
                            supportsExternalStream = false,
                        )
                    )
                } else {
                    emptyList()
                },
        )

    private companion object {
        val ITEM_ID: UUID = UUID.fromString("dd531e3f-d0e8-b794-0a09-569ea297f4b6")
        val ALBUM_ID: UUID = UUID.fromString("819fdcbf-e645-c2b8-c11e-32c155b18461")
        const val SERVER_ID = "server-a"
        const val USER_ID = "22222222-2222-4222-8222-222222222222"
        const val BASE_URL = "https://server.test"
        const val ACCESS_TOKEN = "secret-token"
        val NAMESPACE = MetadataNamespace(serverId = SERVER_ID, userId = USER_ID)
    }
}
