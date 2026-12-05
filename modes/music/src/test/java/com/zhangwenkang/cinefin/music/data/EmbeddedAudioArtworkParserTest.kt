package com.zhangwenkang.cinefin.music.data

import java.io.ByteArrayOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbeddedAudioArtworkParserTest {
    @Test
    fun `Town of Windmill FLAC picture block shape returns real bounded bytes`() {
        val jpeg = jpeg(49_067)
        val flac = flacWithPicture(jpeg, pictureType = 3, includeEvidencePadding = true)

        val result =
            EmbeddedAudioArtworkParser.parse(EmbeddedAudioByteRange(0, flac, flac.size.toLong()))

        val artwork = (result as EmbeddedAudioArtworkProbe.Found).artwork
        assertEquals("image/jpeg", artwork.mimeType)
        assertEquals(49_067, artwork.bytes.size)
        assertArrayEquals(jpeg, artwork.bytes)
    }

    @Test
    fun `front cover picture type wins when multiple pictures exist`() {
        val other = png(512, marker = 1)
        val front = jpeg(768, marker = 2)
        val flac =
            concat(
                flacMagic(),
                flacBlock(
                    type = 6,
                    payload = flacPicturePayload(other, pictureType = 1),
                    last = false,
                ),
                flacBlock(
                    type = 6,
                    payload = flacPicturePayload(front, pictureType = 3),
                    last = true,
                ),
            )

        val result =
            EmbeddedAudioArtworkParser.parse(EmbeddedAudioByteRange(0, flac, flac.size.toLong()))

        assertArrayEquals(
            front,
            (result as EmbeddedAudioArtworkProbe.Found).artwork.bytes,
        )
    }

    @Test
    fun `missing corrupt and oversized pictures fail closed`() {
        val noPicture =
            concat(
                flacMagic(),
                flacBlock(type = 0, payload = ByteArray(34), last = true),
            )
        assertEquals(
            EmbeddedAudioArtworkProbe.NotFound,
            EmbeddedAudioArtworkParser.parse(
                EmbeddedAudioByteRange(0, noPicture, noPicture.size.toLong())
            ),
        )

        val corrupt = flacWithRawPicturePayload(ByteArray(8))
        assertEquals(
            EmbeddedAudioArtworkProbe.NotFound,
            EmbeddedAudioArtworkParser.parse(
                EmbeddedAudioByteRange(0, corrupt, corrupt.size.toLong())
            ),
        )

        val oversizedImage = jpeg(64)
        val oversizedPayload =
            ByteArrayOutputStream()
                .apply {
                    writeU32(3)
                    writeU32("image/jpeg".length)
                    write("image/jpeg".toByteArray())
                    writeU32(0)
                    writeU32(1)
                    writeU32(1)
                    writeU32(24)
                    writeU32(0)
                    writeU32(EmbeddedAudioArtworkParser.MAX_ARTWORK_BYTES + 1)
                    write(oversizedImage)
                }
                .toByteArray()
        val oversized =
            concat(
                flacMagic(),
                flacBlock(type = 6, payload = oversizedPayload, last = true),
            )
        assertEquals(
            EmbeddedAudioArtworkProbe.NotFound,
            EmbeddedAudioArtworkParser.parse(
                EmbeddedAudioByteRange(0, oversized, oversized.size.toLong())
            ),
        )
    }

    @Test
    fun `truncated FLAC picture requests only the remaining metadata range`() {
        val full = flacWithPicture(jpeg(4096), pictureType = 3)
        val truncated = full.copyOfRange(0, 1_024)

        val result =
            EmbeddedAudioArtworkParser.parse(
                EmbeddedAudioByteRange(0, truncated, full.size.toLong())
            )

        val need = result as EmbeddedAudioArtworkProbe.NeedRange
        assertEquals(0, need.start)
        assertTrue(need.endInclusive >= 4_096)
        assertTrue(
            need.endInclusive - need.start + 1 <= EmbeddedAudioArtworkParser.MAX_SINGLE_RANGE_BYTES
        )
    }

    @Test
    fun `ID3 APIC picture is parsed`() {
        val image = jpeg(900)
        val mp3 = id3WithApic(image)

        val result =
            EmbeddedAudioArtworkParser.parse(EmbeddedAudioByteRange(0, mp3, mp3.size.toLong()))

        assertArrayEquals(
            image,
            (result as EmbeddedAudioArtworkProbe.Found).artwork.bytes,
        )
    }

    @Test
    fun `MP4 ilst covr data atom is parsed`() {
        val image = png(1_024)
        val m4a = mp4WithCover(image)

        val result =
            EmbeddedAudioArtworkParser.parse(EmbeddedAudioByteRange(0, m4a, m4a.size.toLong()))

        val artwork = (result as EmbeddedAudioArtworkProbe.Found).artwork
        assertEquals("image/png", artwork.mimeType)
        assertArrayEquals(image, artwork.bytes)
    }

    private fun flacWithPicture(
        image: ByteArray,
        pictureType: Int,
        includeEvidencePadding: Boolean = false,
    ): ByteArray =
        concat(
            flacMagic(),
            flacBlock(type = 0, payload = ByteArray(34), last = false),
            flacBlock(type = 4, payload = ByteArray(227), last = false),
            flacBlock(
                type = 6,
                payload = flacPicturePayload(image, pictureType),
                last = !includeEvidencePadding,
            ),
            if (includeEvidencePadding) {
                flacBlock(type = 1, payload = ByteArray(12_773), last = true)
            } else {
                ByteArray(0)
            },
        )

    private fun flacWithRawPicturePayload(payload: ByteArray): ByteArray =
        concat(
            flacMagic(),
            flacBlock(type = 6, payload = payload, last = true),
        )

    private fun flacPicturePayload(
        image: ByteArray,
        pictureType: Int,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        output.writeU32(pictureType)
        output.writeU32("image/jpeg".length)
        output.write("image/jpeg".toByteArray())
        output.writeU32(0)
        output.writeU32(1)
        output.writeU32(1)
        output.writeU32(24)
        output.writeU32(0)
        output.writeU32(image.size)
        output.write(image)
        return output.toByteArray()
    }

    private fun flacMagic(): ByteArray = "fLaC".toByteArray(Charsets.US_ASCII)

    private fun flacBlock(
        type: Int,
        payload: ByteArray,
        last: Boolean,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        val header = ((if (last) 0x80 else 0) or type).shl(24) or payload.size
        output.writeU32(header)
        output.write(payload)
        return output.toByteArray()
    }

    private fun id3WithApic(image: ByteArray): ByteArray {
        val picture = ByteArrayOutputStream()
        picture.write(0)
        picture.write("image/jpeg".toByteArray())
        picture.write(0)
        picture.write(3)
        picture.write(0)
        picture.write(image)
        val frame = picture.toByteArray()

        val frames = ByteArrayOutputStream()
        frames.write("APIC".toByteArray(Charsets.US_ASCII))
        frames.writeU32(frame.size)
        frames.write(byteArrayOf(0, 0))
        frames.write(frame)
        val frameBytes = frames.toByteArray()

        val tag = ByteArrayOutputStream()
        tag.write("ID3".toByteArray(Charsets.US_ASCII))
        tag.write(byteArrayOf(3, 0, 0))
        tag.writeSyncSafe(frameBytes.size)
        tag.write(frameBytes)
        return tag.toByteArray()
    }

    private fun mp4WithCover(image: ByteArray): ByteArray {
        val data = concat(byteArrayOf(0, 0, 0, 13), ByteArray(4), image)
        val cover = atom("covr", atom("data", data))
        val ilst = atom("ilst", cover)
        val meta = atom("meta", concat(ByteArray(4), ilst))
        val udta = atom("udta", meta)
        val moov = atom("moov", udta)
        val ftyp = atom("ftyp", "M4A ".toByteArray(Charsets.US_ASCII) + ByteArray(8))
        return concat(ftyp, moov)
    }

    private fun atom(
        type: String,
        payload: ByteArray,
    ): ByteArray {
        val output = ByteArrayOutputStream()
        output.writeU32(payload.size + 8)
        output.write(type.toByteArray(Charsets.US_ASCII))
        output.write(payload)
        return output.toByteArray()
    }

    private fun jpeg(
        size: Int,
        marker: Int = 0,
    ): ByteArray =
        ByteArray(size) { index ->
            when (index) {
                0 -> 0xff.toByte()
                1 -> 0xd8.toByte()
                2 -> 0xff.toByte()
                size - 1 -> marker.toByte()
                else -> index.toByte()
            }
        }

    private fun png(
        size: Int,
        marker: Int = 0,
    ): ByteArray {
        val signature =
            byteArrayOf(
                0x89.toByte(),
                0x50,
                0x4e,
                0x47,
                0x0d,
                0x0a,
                0x1a,
                0x0a,
            )
        return ByteArray(size) { index ->
            when {
                index < signature.size -> signature[index]
                index == size - 1 -> marker.toByte()
                else -> index.toByte()
            }
        }
    }

    private fun concat(vararg chunks: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        chunks.forEach(output::write)
        return output.toByteArray()
    }

    private fun ByteArrayOutputStream.writeU32(value: Int) {
        write(value ushr 24)
        write(value ushr 16)
        write(value ushr 8)
        write(value)
    }

    private fun ByteArrayOutputStream.writeSyncSafe(value: Int) {
        write((value ushr 21) and 0x7f)
        write((value ushr 14) and 0x7f)
        write((value ushr 7) and 0x7f)
        write(value and 0x7f)
    }
}
