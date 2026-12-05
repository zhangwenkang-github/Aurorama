package com.zhangwenkang.cinefin.music.data

data class EmbeddedAudioArtworkBytes(
    val bytes: ByteArray,
    val mimeType: String,
)

internal data class EmbeddedAudioByteRange(
    val start: Long,
    val bytes: ByteArray,
    val totalBytes: Long?,
) {
    val endExclusive: Long
        get() = start + bytes.size
}

internal sealed interface EmbeddedAudioArtworkProbe {
    data class Found(val artwork: EmbeddedAudioArtworkBytes) : EmbeddedAudioArtworkProbe

    data class NeedRange(
        val start: Long,
        val endInclusive: Long,
    ) : EmbeddedAudioArtworkProbe

    data object NotFound : EmbeddedAudioArtworkProbe
}

/**
 * Parses a bounded slice of the original audio container. FLAC and ID3 appear at the start; MP4
 * metadata may be at either end, so the parser can request one precise follow-up range.
 */
internal object EmbeddedAudioArtworkParser {
    const val INITIAL_RANGE_BYTES = 512L * 1024L
    const val MAX_SINGLE_RANGE_BYTES = 3L * 1024L * 1024L
    const val MAX_TOTAL_NETWORK_BYTES = 4L * 1024L * 1024L
    const val MAX_ARTWORK_BYTES = 3 * 1024 * 1024

    private const val MP4_TAIL_RANGE_BYTES = 512L * 1024L
    private const val MAX_METADATA_BYTES = 4L * 1024L * 1024L
    private const val MAX_FLAC_BLOCKS = 64
    private const val MAX_ID3_FRAMES = 512
    private val NotFound = EmbeddedAudioArtworkProbe.NotFound

    fun parse(range: EmbeddedAudioByteRange): EmbeddedAudioArtworkProbe {
        if (range.start == 0L) {
            return when {
                range.startsWith(FLAC_MAGIC) -> parseFlac(range)
                range.startsWith(ID3_MAGIC) -> parseId3(range)
                else -> parseMp4(range)
            }
        }
        return parseMp4(range)
    }

    private fun parseFlac(range: EmbeddedAudioByteRange): EmbeddedAudioArtworkProbe {
        var offset = 4L
        var best: Pair<Int, EmbeddedAudioArtworkBytes>? = null

        repeat(MAX_FLAC_BLOCKS) {
            val header = range.readU32(offset) ?: return NotFound
            val isLast = header and 0x8000_0000L != 0L
            val blockType = ((header ushr 24) and 0x7fL).toInt()
            val blockLength = header and 0x00ff_ffffL
            val dataStart = offset + 4
            val blockEnd = dataStart + blockLength
            if (blockEnd < dataStart || blockEnd > MAX_METADATA_BYTES) return NotFound
            if (blockEnd > range.endExclusive) {
                return contiguousNeed(range, blockEnd) ?: NotFound
            }

            if (blockType == FLAC_PICTURE_BLOCK) {
                when (val picture = parseFlacPicture(range, dataStart, blockEnd)) {
                    is EmbeddedAudioArtworkProbe.Found -> {
                        val candidate = picture.artwork
                        val rank = range.pictureRank(dataStart)
                        val previousBest = best
                        if (previousBest == null || rank < previousBest.first) {
                            best = rank to candidate
                        }
                    }
                    is EmbeddedAudioArtworkProbe.NeedRange -> return picture
                    EmbeddedAudioArtworkProbe.NotFound -> Unit
                }
            }

            if (isLast) {
                return best?.let { EmbeddedAudioArtworkProbe.Found(it.second) }
                    ?: EmbeddedAudioArtworkProbe.NotFound
            }
            offset = blockEnd
        }
        return best?.let { EmbeddedAudioArtworkProbe.Found(it.second) }
            ?: EmbeddedAudioArtworkProbe.NotFound
    }

    private fun parseFlacPicture(
        range: EmbeddedAudioByteRange,
        blockStart: Long,
        blockEnd: Long,
    ): EmbeddedAudioArtworkProbe {
        var offset = blockStart
        range.readU32(offset) ?: return NotFound
        offset += 4

        val mimeLength = range.readU32(offset) ?: return NotFound
        if (mimeLength !in 1L..64L) return NotFound
        offset += 4
        if (offset + mimeLength > blockEnd) return NotFound
        val declaredMime = range.readAscii(offset, mimeLength.toInt()) ?: return NotFound
        offset += mimeLength

        val descriptionLength = range.readU32(offset) ?: return NotFound
        offset += 4
        if (offset + descriptionLength > blockEnd) return NotFound
        offset += descriptionLength

        // Width, height, color depth and palette size are informational for Coil.
        if (offset + 16 > blockEnd) return NotFound
        offset += 16

        val imageLength = range.readU32(offset) ?: return NotFound
        offset += 4
        if (imageLength <= 0 || imageLength > MAX_ARTWORK_BYTES) return NotFound
        val imageEnd = offset + imageLength
        if (imageEnd < offset || imageEnd > blockEnd) return NotFound
        if (imageEnd > range.endExclusive) {
            return contiguousNeed(range, imageEnd) ?: NotFound
        }

        val image = range.readBytes(offset, imageLength.toInt()) ?: return NotFound
        val detectedMime = detectImageMime(image) ?: return NotFound
        val normalizedDeclared = normalizeImageMime(declaredMime)
        val mime =
            if (normalizedDeclared == null || normalizedDeclared != detectedMime) {
                detectedMime
            } else {
                normalizedDeclared
            }
        return EmbeddedAudioArtworkProbe.Found(
            EmbeddedAudioArtworkBytes(bytes = image, mimeType = mime)
        )
    }

    private fun parseId3(range: EmbeddedAudioByteRange): EmbeddedAudioArtworkProbe {
        if (range.bytes.size < 10) {
            return contiguousNeed(range, 10) ?: NotFound
        }
        val majorVersion = range.bytes[3].toInt() and 0xff
        val revision = range.bytes[4].toInt() and 0xff
        if (majorVersion !in 3..4 || revision == 0xff) return NotFound

        val tagSize = syncSafeLong(range.bytes, 6) ?: return NotFound
        val tagEnd = 10L + tagSize
        if (tagEnd > MAX_METADATA_BYTES) return NotFound
        if (tagEnd > range.endExclusive) {
            return contiguousNeed(range, tagEnd) ?: NotFound
        }

        val flags = range.bytes[5].toInt() and 0xff
        var offset = 10L
        if (flags and 0x40 != 0) {
            if (offset + 4 > tagEnd) return NotFound
            val extendedSize =
                if (majorVersion == 4) {
                    range.syncSafeU32(offset) ?: return NotFound
                } else {
                    range.readU32(offset)?.plus(4) ?: return NotFound
                }
            offset += extendedSize
            if (offset > tagEnd) return NotFound
        }

        var best: Pair<Int, EmbeddedAudioArtworkBytes>? = null
        repeat(MAX_ID3_FRAMES) {
            if (offset == tagEnd) {
                return best?.let { EmbeddedAudioArtworkProbe.Found(it.second) }
                    ?: EmbeddedAudioArtworkProbe.NotFound
            }
            if (offset + 10 > tagEnd) return NotFound
            val frameId = range.readAscii(offset, 4) ?: return NotFound
            if (frameId.all { it == '\u0000' }) {
                return best?.let { EmbeddedAudioArtworkProbe.Found(it.second) }
                    ?: EmbeddedAudioArtworkProbe.NotFound
            }
            val frameSize =
                if (majorVersion == 4) {
                    range.syncSafeU32(offset + 4) ?: return NotFound
                } else {
                    range.readU32(offset + 4) ?: return NotFound
                }
            val frameStart = offset + 10
            val frameEnd = frameStart + frameSize
            if (frameEnd < frameStart || frameEnd > tagEnd) return NotFound

            if (frameId == "APIC") {
                parseId3Apic(range, frameStart, frameEnd)?.let { (rank, artwork) ->
                    val previousBest = best
                    if (previousBest == null || rank < previousBest.first) {
                        best = rank to artwork
                    }
                }
            }
            offset = frameEnd
        }
        return best?.let { EmbeddedAudioArtworkProbe.Found(it.second) }
            ?: EmbeddedAudioArtworkProbe.NotFound
    }

    private fun parseId3Apic(
        range: EmbeddedAudioByteRange,
        frameStart: Long,
        frameEnd: Long,
    ): Pair<Int, EmbeddedAudioArtworkBytes>? {
        if (frameStart >= frameEnd) return null
        val encoding = range.byteAt(frameStart)?.toInt()?.and(0xff) ?: return null
        val mimeEnd = range.indexOf(0, frameStart + 1, frameEnd) ?: return null
        if (mimeEnd - (frameStart + 1) !in 1L..64L) return null
        val declaredMime =
            range.readAscii(frameStart + 1, (mimeEnd - frameStart - 1).toInt()) ?: return null
        val pictureTypeOffset = mimeEnd + 1
        if (pictureTypeOffset >= frameEnd) return null
        val pictureType = range.byteAt(pictureTypeOffset)?.toInt()?.and(0xff) ?: return null
        val descriptionStart = pictureTypeOffset + 1
        val imageStart =
            when (encoding) {
                0,
                3 -> range.indexOf(0, descriptionStart, frameEnd)?.plus(1)
                1,
                2 -> range.indexOfUtf16Terminator(descriptionStart, frameEnd)
                else -> null
            } ?: return null
        if (imageStart >= frameEnd) return null
        val imageLength = frameEnd - imageStart
        if (imageLength <= 0 || imageLength > MAX_ARTWORK_BYTES) return null
        val image = range.readBytes(imageStart, imageLength.toInt()) ?: return null
        val detectedMime = detectImageMime(image) ?: return null
        val normalizedDeclared = normalizeImageMime(declaredMime)
        val mime =
            if (normalizedDeclared == null || normalizedDeclared != detectedMime) {
                detectedMime
            } else {
                normalizedDeclared
            }
        return pictureRank(pictureType) to EmbeddedAudioArtworkBytes(bytes = image, mimeType = mime)
    }

    private fun parseMp4(range: EmbeddedAudioByteRange): EmbeddedAudioArtworkProbe {
        if (range.start == 0L) {
            var offset = 0L
            while (offset + MP4_ATOM_HEADER_BYTES <= range.endExclusive) {
                val atom = range.readAtom(offset, range.endExclusive) ?: return NotFound
                if (atom.type == MP4_MOOV) {
                    return parseMp4Container(range, atom)
                }
                if (atom.end > range.endExclusive) {
                    return mp4TailNeed(range)
                }
                offset = atom.end
            }
            return mp4TailNeed(range)
        }

        val marker = range.indexOfAscii(MP4_MOOV, 0, range.bytes.size)
        if (marker >= 4) {
            val atomStart = range.start + marker - 4
            val atom = range.readAtom(atomStart, range.endExclusive) ?: return NotFound
            if (atom.type == MP4_MOOV) {
                return parseMp4Container(range, atom)
            }
        }
        return NotFound
    }

    private fun parseMp4Container(
        range: EmbeddedAudioByteRange,
        atom: Mp4Atom,
    ): EmbeddedAudioArtworkProbe {
        if (atom.end > range.endExclusive) {
            return exactNeed(range, atom.start, atom.end)
        }
        var offset = atom.payloadStart
        while (offset + MP4_ATOM_HEADER_BYTES <= atom.end) {
            val child = range.readAtom(offset, atom.end) ?: return NotFound
            when (child.type) {
                MP4_MOOV,
                MP4_UDTA,
                MP4_ILST -> {
                    when (val nested = parseMp4Container(range, child)) {
                        is EmbeddedAudioArtworkProbe.Found,
                        is EmbeddedAudioArtworkProbe.NeedRange -> return nested
                        EmbeddedAudioArtworkProbe.NotFound -> Unit
                    }
                }
                MP4_META -> {
                    val metaAtom = child.copy(payloadStart = child.payloadStart + 4)
                    when (val nested = parseMp4Container(range, metaAtom)) {
                        is EmbeddedAudioArtworkProbe.Found,
                        is EmbeddedAudioArtworkProbe.NeedRange -> return nested
                        EmbeddedAudioArtworkProbe.NotFound -> Unit
                    }
                }
                MP4_COVR -> {
                    when (val cover = parseMp4Cover(range, child)) {
                        is EmbeddedAudioArtworkProbe.Found,
                        is EmbeddedAudioArtworkProbe.NeedRange -> return cover
                        EmbeddedAudioArtworkProbe.NotFound -> Unit
                    }
                }
            }
            if (child.end <= offset || child.end > atom.end) return NotFound
            offset = child.end
        }
        return NotFound
    }

    private fun parseMp4Cover(
        range: EmbeddedAudioByteRange,
        cover: Mp4Atom,
    ): EmbeddedAudioArtworkProbe {
        if (cover.payloadStart >= cover.end) return NotFound

        val directLength = cover.end - cover.payloadStart
        if (directLength in 1..MAX_ARTWORK_BYTES) {
            val direct = range.readBytes(cover.payloadStart, directLength.toInt())
            if (direct != null) {
                detectImageMime(direct)?.let {
                    return EmbeddedAudioArtworkProbe.Found(EmbeddedAudioArtworkBytes(direct, it))
                }
            }
        }

        var offset = cover.payloadStart
        while (offset + MP4_ATOM_HEADER_BYTES <= cover.end) {
            val child = range.readAtom(offset, cover.end) ?: return NotFound
            if (child.type == MP4_DATA) {
                val payloadLength = child.end - child.payloadStart
                if (payloadLength > 8 && payloadLength - 8 <= MAX_ARTWORK_BYTES) {
                    val image = range.readBytes(child.payloadStart + 8, (payloadLength - 8).toInt())
                    if (image != null) {
                        detectImageMime(image)?.let {
                            return EmbeddedAudioArtworkProbe.Found(
                                EmbeddedAudioArtworkBytes(image, it)
                            )
                        }
                    }
                }
            }
            if (child.end <= offset || child.end > cover.end) return NotFound
            offset = child.end
        }
        return NotFound
    }

    private fun mp4TailNeed(range: EmbeddedAudioByteRange): EmbeddedAudioArtworkProbe {
        val total = range.totalBytes ?: return NotFound
        if (total <= range.endExclusive || total <= 0) return NotFound
        val start = (total - MP4_TAIL_RANGE_BYTES).coerceAtLeast(0)
        if (start >= total) return NotFound
        return EmbeddedAudioArtworkProbe.NeedRange(start = start, endInclusive = total - 1)
    }

    private fun contiguousNeed(
        range: EmbeddedAudioByteRange,
        endExclusive: Long,
    ): EmbeddedAudioArtworkProbe? {
        if (endExclusive <= range.start) return null
        if (endExclusive - range.start > MAX_SINGLE_RANGE_BYTES) return null
        val end =
            (endExclusive - 1).let { requested ->
                range.totalBytes?.let { total -> minOf(requested, total - 1) } ?: requested
            }
        if (end < range.start) return null
        return EmbeddedAudioArtworkProbe.NeedRange(range.start, end)
    }

    private fun exactNeed(
        range: EmbeddedAudioByteRange,
        start: Long,
        endExclusive: Long,
    ): EmbeddedAudioArtworkProbe {
        if (start < 0 || endExclusive <= start) return NotFound
        if (endExclusive - start > MAX_SINGLE_RANGE_BYTES) return NotFound
        val clampedEnd =
            range.totalBytes?.let { total -> minOf(endExclusive, total) } ?: endExclusive
        if (clampedEnd <= start) return NotFound
        return EmbeddedAudioArtworkProbe.NeedRange(start, clampedEnd - 1)
    }

    private fun EmbeddedAudioByteRange.pictureRank(dataStart: Long): Int {
        val raw = readU32(dataStart)?.toInt() ?: return Int.MAX_VALUE
        return pictureRank(raw)
    }

    private fun pictureRank(pictureType: Int): Int =
        when (pictureType) {
            3 -> 0
            0 -> 1
            else -> 2
        }

    private fun synchronizedId3Size(value: Long): Boolean = value and 0x7f80_7f80L == 0L

    private fun normalizeImageMime(raw: String): String? =
        when (raw.trim().lowercase()) {
            "image/jpeg",
            "image/jpg",
            "jpg",
            "jpeg" -> "image/jpeg"
            "image/png",
            "png" -> "image/png"
            "image/webp",
            "webp" -> "image/webp"
            "image/gif",
            "gif" -> "image/gif"
            else -> null
        }

    private fun EmbeddedAudioByteRange.startsWith(magic: ByteArray): Boolean {
        if (start != 0L || bytes.size < magic.size) return false
        return magic.indices.all { bytes[it] == magic[it] }
    }

    private fun EmbeddedAudioByteRange.byteAt(offset: Long): Byte? {
        val index = relativeIndex(offset, 1) ?: return null
        return bytes[index]
    }

    private fun EmbeddedAudioByteRange.readU32(offset: Long): Long? {
        val index = relativeIndex(offset, 4) ?: return null
        return ((bytes[index].toLong() and 0xffL) shl 24) or
            ((bytes[index + 1].toLong() and 0xffL) shl 16) or
            ((bytes[index + 2].toLong() and 0xffL) shl 8) or
            (bytes[index + 3].toLong() and 0xffL)
    }

    private fun EmbeddedAudioByteRange.readU64(offset: Long): Long? {
        val index = relativeIndex(offset, 8) ?: return null
        if ((bytes[index].toInt() and 0x80) != 0) return null
        var value = 0L
        repeat(8) { value = (value shl 8) or (bytes[index + it].toLong() and 0xffL) }
        return value.takeIf { it >= 0 }
    }

    private fun EmbeddedAudioByteRange.syncSafeU32(offset: Long): Long? {
        val value = readU32(offset) ?: return null
        if (!synchronizedId3Size(value)) return null
        return syncSafeLong(bytes, relativeIndex(offset, 4) ?: return null)
    }

    private fun EmbeddedAudioByteRange.readAscii(
        offset: Long,
        length: Int,
    ): String? {
        val bytes = readBytes(offset, length) ?: return null
        val result = StringBuilder(length)
        bytes.forEach { byte ->
            val value = byte.toInt() and 0xff
            if (value !in 0x20..0x7e) return null
            result.append(value.toChar())
        }
        return result.toString()
    }

    private fun EmbeddedAudioByteRange.readBytes(
        offset: Long,
        length: Int,
    ): ByteArray? {
        if (length < 0) return null
        val index = relativeIndex(offset, length) ?: return null
        return bytes.copyOfRange(index, index + length)
    }

    private fun EmbeddedAudioByteRange.relativeIndex(
        offset: Long,
        length: Int,
    ): Int? {
        if (offset < start || length < 0) return null
        val relative = offset - start
        if (relative > Int.MAX_VALUE) return null
        val index = relative.toInt()
        if (index > bytes.size || length > bytes.size - index) return null
        return index
    }

    private fun EmbeddedAudioByteRange.indexOf(
        value: Int,
        fromInclusive: Long,
        toExclusive: Long,
    ): Long? {
        if (fromInclusive < start || toExclusive > endExclusive || fromInclusive >= toExclusive) {
            return null
        }
        val from = (fromInclusive - start).toInt()
        val to = (toExclusive - start).toInt()
        for (index in from until to) {
            if ((bytes[index].toInt() and 0xff) == value) return start + index
        }
        return null
    }

    private fun EmbeddedAudioByteRange.indexOfUtf16Terminator(
        fromInclusive: Long,
        toExclusive: Long,
    ): Long? {
        if (fromInclusive < start || toExclusive > endExclusive) return null
        val from = (fromInclusive - start).toInt()
        val to = (toExclusive - start).toInt()
        var index = from
        while (index + 1 < to) {
            if (bytes[index] == 0.toByte() && bytes[index + 1] == 0.toByte()) {
                return start + index + 2
            }
            index += 2
        }
        return null
    }

    private fun EmbeddedAudioByteRange.indexOfAscii(
        value: String,
        fromInclusive: Int,
        toExclusive: Int,
    ): Int {
        val needle = value.toByteArray(Charsets.US_ASCII)
        if (needle.isEmpty() || toExclusive - fromInclusive < needle.size) return -1
        for (index in fromInclusive..(toExclusive - needle.size)) {
            if (needle.indices.all { bytes[index + it] == needle[it] }) return index
        }
        return -1
    }

    private fun EmbeddedAudioByteRange.readAtom(
        start: Long,
        limit: Long,
    ): Mp4Atom? {
        val size32 = readU32(start) ?: return null
        val type = readAscii(start + 4, 4) ?: return null
        val headerSize =
            when (size32) {
                0L -> MP4_ATOM_HEADER_BYTES.toLong()
                1L -> MP4_EXTENDED_ATOM_HEADER_BYTES.toLong()
                else -> MP4_ATOM_HEADER_BYTES.toLong()
            }
        val size =
            when (size32) {
                0L -> limit - start
                1L -> readU64(start + 8) ?: return null
                else -> size32
            }
        if (size < headerSize || size <= 0) return null
        val end = runCatching { Math.addExact(start, size) }.getOrNull() ?: return null
        return Mp4Atom(
            start = start,
            end = end,
            payloadStart = start + headerSize,
            type = type,
        )
    }

    private data class Mp4Atom(
        val start: Long,
        val end: Long,
        val payloadStart: Long,
        val type: String,
    )

    private fun syncSafeLong(bytes: ByteArray, offset: Int): Long? {
        if (offset < 0 || offset + 4 > bytes.size) return null
        var value = 0L
        repeat(4) {
            val current = bytes[offset + it].toInt() and 0xff
            if (current and 0x80 != 0) return null
            value = (value shl 7) or current.toLong()
        }
        return value
    }

    private fun detectImageMime(bytes: ByteArray): String? =
        when {
            bytes.size >= 3 &&
                bytes[0] == 0xff.toByte() &&
                bytes[1] == 0xd8.toByte() &&
                bytes[2] == 0xff.toByte() -> "image/jpeg"
            bytes.size >= 4 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4e.toByte() &&
                bytes[3] == 0x47.toByte() -> "image/png"
            bytes.size >= 12 &&
                bytes.copyOfRange(0, 4).contentEquals(RIFF_MAGIC) &&
                bytes.copyOfRange(8, 12).contentEquals(WEBP_MAGIC) -> "image/webp"
            bytes.size >= 6 && bytes.copyOfRange(0, 3).contentEquals(GIF_MAGIC) -> "image/gif"
            else -> null
        }

    private const val FLAC_PICTURE_BLOCK = 6
    private const val MP4_ATOM_HEADER_BYTES = 8
    private const val MP4_EXTENDED_ATOM_HEADER_BYTES = 16
    private const val MP4_MOOV = "moov"
    private const val MP4_UDTA = "udta"
    private const val MP4_META = "meta"
    private const val MP4_ILST = "ilst"
    private const val MP4_COVR = "covr"
    private const val MP4_DATA = "data"

    private val FLAC_MAGIC =
        byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte())
    private val ID3_MAGIC = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte())
    private val RIFF_MAGIC =
        byteArrayOf('R'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte(), 'F'.code.toByte())
    private val WEBP_MAGIC =
        byteArrayOf('W'.code.toByte(), 'E'.code.toByte(), 'B'.code.toByte(), 'P'.code.toByte())
    private val GIF_MAGIC = byteArrayOf('G'.code.toByte(), 'I'.code.toByte(), 'F'.code.toByte())
}
