package com.zhangwenkang.cinefin.music.data

import java.util.UUID
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedAudioArtworkUriTest {
    @Test
    fun `identity and container round trip without credentials`() {
        val uri =
            EmbeddedAudioArtworkUri.build(
                serverId = "server a",
                userId = "user/1",
                itemId = ITEM_ID,
                container = ".FLAC",
            )!!

        assertTrue(EmbeddedAudioArtworkUri.isEmbedded(uri))
        assertEquals(
            EmbeddedAudioArtworkRef(
                serverId = "server a",
                userId = "user/1",
                itemId = ITEM_ID,
                container = "flac",
            ),
            EmbeddedAudioArtworkUri.parse(uri),
        )
        assertFalse(uri.contains("token", ignoreCase = true))
        assertFalse(uri.contains("api_key", ignoreCase = true))
    }

    @Test
    fun `missing identity or unsafe container does not create artwork key`() {
        assertNull(EmbeddedAudioArtworkUri.build(null, "user", ITEM_ID, "flac"))
        assertNull(EmbeddedAudioArtworkUri.build("server", null, ITEM_ID, "flac"))
        assertNull(EmbeddedAudioArtworkUri.build("server", "user", ITEM_ID, "../flac"))
        assertNull(EmbeddedAudioArtworkUri.parse("https://server/Items/1/Images/Primary"))
        val smuggledCredential =
            EmbeddedAudioArtworkUri.build("server", "user", ITEM_ID, "flac")!! + "&token=secret"
        assertNull(EmbeddedAudioArtworkUri.parse(smuggledCredential))
    }

    @Test
    fun `container list follows static stream normalization`() {
        assertEquals("m4a", EmbeddedAudioArtworkUri.normalizeContainer(" m4a ,flac"))
        assertNull(EmbeddedAudioArtworkUri.normalizeContainer("tar.gz"))
    }

    private companion object {
        val ITEM_ID: UUID = UUID.fromString("dd531e3f-d0e8-b794-0a09-569ea297f4b6")
    }
}
