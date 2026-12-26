package com.mbios.line.themecatalog

import com.mbios.line.contract.AllowedThemeAssetKind
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.ThemeAssetSpec
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.CRC32

sealed interface AssetValidationResult {
    data class Valid(
        val kind: AllowedThemeAssetKind,
        val widthPx: Int? = null,
        val heightPx: Int? = null,
        val tableCount: Int? = null,
    ) : AssetValidationResult

    data class Rejected(val code: ErrorCode, val reason: String) : AssetValidationResult
}

/**
 * Strict allowlist validator for declarative theme assets (static PNG, static WebP, TTF, OTF).
 *
 * Designed to run off the main thread. Rejects unknown types, animated variants, header-only
 * stubs, oversized pixel dimensions (OOM protection), malformed font tables, SHA-256 mismatches,
 * and trailing polyglot payloads.
 */
object ThemeAssetValidator {
    const val MAX_IMAGE_WIDTH_PX: Int = 4096
    const val MAX_IMAGE_HEIGHT_PX: Int = 4096
    const val MAX_IMAGE_PIXELS: Long = 16L * 1024L * 1024L
    const val MAX_FONT_TABLES: Int = 64
    private const val HEAD_MAGIC_NUMBER: Int = 0x5F0F3CF5

    private val PNG_SIGNATURE = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
    )
    private val REQUIRED_COMMON_FONT_TABLES = setOf("head", "hhea", "maxp", "cmap", "name")
    private val REQUIRED_TTF_TABLES = setOf("loca", "glyf")
    private val ALLOWED_OTF_OUTLINE_TABLES = setOf("CFF ", "CFF2")

    fun validateAsset(spec: ThemeAssetSpec, bytes: ByteArray): AssetValidationResult {
        if (bytes.isEmpty() || bytes.size.toLong() > spec.kind.maxBytes.toLong()) {
            return AssetValidationResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Asset size out of bounds for ${spec.kind}",
            )
        }
        if (bytes.size.toLong() != spec.sizeBytes) {
            return AssetValidationResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Declared asset size does not match actual byte length",
            )
        }
        val actualSha = TargetVersion.sha256Hex(bytes)
        if (!TargetVersion.constantTimeEquals(spec.sha256, actualSha)) {
            return AssetValidationResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Asset SHA-256 digest mismatch",
            )
        }
        return validateByKind(spec.kind, bytes)
    }

    fun validateByKind(kind: AllowedThemeAssetKind, bytes: ByteArray): AssetValidationResult {
        if (bytes.isEmpty() || bytes.size.toLong() > kind.maxBytes.toLong()) {
            return AssetValidationResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Asset byte length out of bounds for $kind",
            )
        }
        return when (kind) {
            AllowedThemeAssetKind.PNG -> validateStaticPng(bytes)
            AllowedThemeAssetKind.WEBP -> validateStaticWebp(bytes)
            AllowedThemeAssetKind.TTF -> validateFont(bytes, AllowedThemeAssetKind.TTF)
            AllowedThemeAssetKind.OTF -> validateFont(bytes, AllowedThemeAssetKind.OTF)
        }
    }

    fun validateStaticPng(bytes: ByteArray): AssetValidationResult {
        if (bytes.size < 33) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "PNG truncated")
        }
        for (i in PNG_SIGNATURE.indices) {
            if (bytes[i] != PNG_SIGNATURE[i]) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid PNG magic bytes")
            }
        }
        var offset = 8
        var chunkIndex = 0
        var width = 0
        var height = 0
        var sawIdat = false
        var hasNonEmptyIdat = false
        var sawIend = false

        while (offset < bytes.size) {
            if (bytes.size - offset < 12) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Truncated PNG chunk header")
            }
            val length = readU32BE(bytes, offset)
            if (length < 0L || length > (bytes.size - offset - 12).toLong()) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid PNG chunk length")
            }
            val typeBytes = bytes.copyOfRange(offset + 4, offset + 8)
            if (!typeBytes.all { b -> val c = b.toInt() and 0xFF; c in 'A'.code..'Z'.code || c in 'a'.code..'z'.code }) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid PNG chunk type")
            }
            val type = String(typeBytes, Charsets.US_ASCII)
            val dataOffset = offset + 8
            val dataLen = length.toInt()
            val expectedCrc = readU32BE(bytes, dataOffset + dataLen)
            val actualCrc = CRC32().apply {
                update(bytes, offset + 4, 4 + dataLen)
            }.value
            if (actualCrc != expectedCrc) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "PNG chunk CRC32 mismatch")
            }

            if (chunkIndex == 0) {
                if (type != "IHDR" || dataLen != 13) {
                    return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "PNG must start with 13-byte IHDR")
                }
                val w = readU32BE(bytes, dataOffset)
                val h = readU32BE(bytes, dataOffset + 4)
                if (!isValidImageDimensions(w, h)) {
                    return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "PNG dimensions exceed OOM cap")
                }
                val bitDepth = bytes[dataOffset + 8].toInt() and 0xFF
                val colorType = bytes[dataOffset + 9].toInt() and 0xFF
                val compression = bytes[dataOffset + 10].toInt() and 0xFF
                val filter = bytes[dataOffset + 11].toInt() and 0xFF
                val interlace = bytes[dataOffset + 12].toInt() and 0xFF
                val validBitDepth = when (colorType) {
                    0 -> bitDepth in setOf(1, 2, 4, 8, 16)
                    2, 4, 6 -> bitDepth in setOf(8, 16)
                    3 -> bitDepth in setOf(1, 2, 4, 8)
                    else -> false
                }
                if (!validBitDepth || compression != 0 || filter != 0 || interlace !in 0..1) {
                    return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid PNG IHDR fields")
                }
                width = w.toInt()
                height = h.toInt()
            } else {
                when (type) {
                    "IHDR" -> return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Duplicate PNG IHDR")
                    "acTL", "fcTL", "fdAT" ->
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Animated APNG rejected")
                    "IDAT" -> {
                        sawIdat = true
                        if (dataLen > 0) hasNonEmptyIdat = true
                    }
                    "IEND" -> {
                        if (dataLen != 0) {
                            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Non-empty PNG IEND")
                        }
                        sawIend = true
                        offset = dataOffset + dataLen + 4
                        break
                    }
                }
            }
            offset = dataOffset + dataLen + 4
            chunkIndex++
        }

        if (!sawIend || !sawIdat || !hasNonEmptyIdat) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "PNG missing IDAT or IEND")
        }
        if (offset != bytes.size) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Trailing polyglot bytes after PNG IEND")
        }
        return AssetValidationResult.Valid(AllowedThemeAssetKind.PNG, widthPx = width, heightPx = height)
    }

    fun validateStaticWebp(bytes: ByteArray): AssetValidationResult {
        if (bytes.size < 20) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP truncated")
        }
        if (ascii4(bytes, 0) != "RIFF" || ascii4(bytes, 8) != "WEBP") {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid WebP RIFF magic bytes")
        }
        val riffSize = readU32LE(bytes, 4)
        if (riffSize != (bytes.size - 8).toLong()) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP RIFF size mismatch or trailing data")
        }

        var offset = 12
        var vp8xWidth: Int? = null
        var vp8xHeight: Int? = null
        var imageWidth: Int? = null
        var imageHeight: Int? = null
        var sawBitstream = false

        while (offset < bytes.size) {
            if (bytes.size - offset < 8) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Truncated WebP chunk header")
            }
            val chunkId = ascii4(bytes, offset)
            val chunkSize = readU32LE(bytes, offset + 4)
            val payloadStart = offset + 8
            val remaining = (bytes.size - payloadStart).toLong()
            if (chunkSize < 0L || chunkSize > remaining) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid WebP chunk size")
            }
            val pad = (chunkSize and 1L).toInt()
            if (chunkSize + pad > remaining) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Truncated WebP chunk padding")
            }
            if (pad == 1 && bytes[payloadStart + chunkSize.toInt()] != 0.toByte()) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Non-zero WebP padding byte")
            }

            when (chunkId) {
                "ANIM", "ANMF" ->
                    return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Animated WebP rejected")

                "VP8X" -> {
                    if (offset != 12 || chunkSize != 10L || vp8xWidth != null || sawBitstream) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid or duplicate WebP VP8X header")
                    }
                    val flags = bytes[payloadStart].toInt() and 0xFF
                    if ((flags and 0x02) != 0) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Animated WebP flag rejected")
                    }
                    val w = readU24LE(bytes, payloadStart + 4) + 1L
                    val h = readU24LE(bytes, payloadStart + 7) + 1L
                    if (!isValidImageDimensions(w, h)) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP dimensions exceed OOM cap")
                    }
                    vp8xWidth = w.toInt()
                    vp8xHeight = h.toInt()
                }

                "VP8L" -> {
                    if (sawBitstream) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Duplicate WebP bitstream chunk")
                    }
                    if (chunkSize < 5L || bytes[payloadStart] != 0x2F.toByte()) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Malformed WebP VP8L chunk")
                    }
                    val bits = readU32LE(bytes, payloadStart + 1)
                    val w = (bits and 0x3FFFL) + 1L
                    val h = ((bits ushr 14) and 0x3FFFL) + 1L
                    if (!isValidImageDimensions(w, h)) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP VP8L dimensions exceed OOM cap")
                    }
                    imageWidth = w.toInt()
                    imageHeight = h.toInt()
                    sawBitstream = true
                }

                "VP8 " -> {
                    if (sawBitstream) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Duplicate WebP bitstream chunk")
                    }
                    if (chunkSize < 10L) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Malformed WebP VP8 chunk")
                    }
                    // Frame tag bit 0 MUST be 0 (keyframe) per RFC 6386.
                    if ((bytes[payloadStart].toInt() and 0x01) != 0) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP VP8 interframe rejected")
                    }
                    if ((bytes[payloadStart + 3].toInt() and 0xFF) != 0x9D ||
                        (bytes[payloadStart + 4].toInt() and 0xFF) != 0x01 ||
                        (bytes[payloadStart + 5].toInt() and 0xFF) != 0x2A
                    ) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid WebP VP8 keyframe sync bytes")
                    }
                    val w = readU16LE(bytes, payloadStart + 6).toLong() and 0x3FFFL
                    val h = readU16LE(bytes, payloadStart + 8).toLong() and 0x3FFFL
                    if (!isValidImageDimensions(w, h)) {
                        return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP VP8 dimensions exceed OOM cap")
                    }
                    imageWidth = w.toInt()
                    imageHeight = h.toInt()
                    sawBitstream = true
                }
            }
            offset = payloadStart + chunkSize.toInt() + pad
        }

        if (!sawBitstream || imageWidth == null || imageHeight == null) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP missing image bitstream chunk")
        }
        if (vp8xWidth != null && vp8xHeight != null && (vp8xWidth != imageWidth || vp8xHeight != imageHeight)) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "WebP VP8X dimensions disagree with bitstream")
        }
        return AssetValidationResult.Valid(
            AllowedThemeAssetKind.WEBP,
            widthPx = imageWidth,
            heightPx = imageHeight,
        )
    }

    fun validateFont(bytes: ByteArray, expectedKind: AllowedThemeAssetKind): AssetValidationResult {
        if (expectedKind != AllowedThemeAssetKind.TTF && expectedKind != AllowedThemeAssetKind.OTF) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Unsupported font kind")
        }
        if (bytes.size < 12) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Font file truncated")
        }
        val sfntVersion = readU32BE(bytes, 0)
        val kindOk = when (expectedKind) {
            AllowedThemeAssetKind.TTF -> sfntVersion == 0x00010000L || sfntVersion == 0x74727565L
            AllowedThemeAssetKind.OTF -> sfntVersion == 0x4F54544FL
            else -> false
        }
        if (!kindOk) {
            return AssetValidationResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Font sfnt magic does not match $expectedKind",
            )
        }
        val numTables = readU16BE(bytes, 4)
        if (numTables !in 1..MAX_FONT_TABLES) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Font table count out of bounds")
        }
        val headerEnd = 12L + numTables.toLong() * 16L
        if (headerEnd > bytes.size.toLong()) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Font table directory truncated")
        }

        val seenTags = mutableSetOf<String>()
        val tableLengths = mutableMapOf<String, Long>()
        val intervals = mutableListOf<LongRange>()
        var headRange: LongRange? = null
        var maxTableEnd = headerEnd

        for (i in 0 until numTables) {
            val recOffset = 12 + i * 16
            val tagBytes = bytes.copyOfRange(recOffset, recOffset + 4)
            if (!tagBytes.all { b -> val c = b.toInt() and 0xFF; c in 0x20..0x7E }) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Non-ASCII font table tag")
            }
            val tag = String(tagBytes, Charsets.US_ASCII)
            if (!seenTags.add(tag)) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Duplicate font table tag")
            }
            val tableOffset = readU32BE(bytes, recOffset + 8)
            val tableLength = readU32BE(bytes, recOffset + 12)
            if (tableOffset < headerEnd || tableLength <= 0L || tableOffset > bytes.size.toLong() - tableLength) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Font table bounds invalid")
            }
            val endExclusive = tableOffset + tableLength
            intervals += tableOffset until endExclusive
            tableLengths[tag] = tableLength
            if (endExclusive > maxTableEnd) maxTableEnd = endExclusive
            if (tag == "head") {
                headRange = tableOffset until endExclusive
            }
        }

        // Reject overlapping table payloads (common parser-differential / polyglot trick).
        val sortedIntervals = intervals.sortedBy { it.first }
        for (i in 1 until sortedIntervals.size) {
            if (sortedIntervals[i].first <= sortedIntervals[i - 1].last) {
                return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Overlapping font table intervals")
            }
        }

        // Reject trailing polyglot bytes past 4-byte SFNT alignment padding.
        val alignedEnd = (maxTableEnd + 3L) and 3L.inv()
        if (bytes.size.toLong() > alignedEnd) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Trailing polyglot bytes after font tables")
        }

        if (!seenTags.containsAll(REQUIRED_COMMON_FONT_TABLES)) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Missing required SFNT core tables")
        }
        val outlineOk = when (expectedKind) {
            AllowedThemeAssetKind.TTF -> seenTags.containsAll(REQUIRED_TTF_TABLES)
            AllowedThemeAssetKind.OTF -> ALLOWED_OTF_OUTLINE_TABLES.any { it in seenTags }
            else -> false
        }
        if (!outlineOk) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Missing required outline tables for $expectedKind")
        }

        // Validate SFNT core table minimum sizes & 'head' magicNumber (0x5F0F3CF5).
        if ((tableLengths["hhea"] ?: 0L) < 36L ||
            (tableLengths["maxp"] ?: 0L) < 6L ||
            (tableLengths["cmap"] ?: 0L) < 4L ||
            (tableLengths["name"] ?: 0L) < 6L
        ) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Truncated SFNT core table")
        }
        val head = headRange
            ?: return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Missing head table")
        val headLen = head.last - head.first + 1L
        if (headLen < 54L) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Truncated font head table")
        }
        val headMagic = ByteBuffer.wrap(bytes, head.first.toInt() + 12, 4).order(ByteOrder.BIG_ENDIAN).int
        if (headMagic != HEAD_MAGIC_NUMBER) {
            return AssetValidationResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Invalid font head magic number")
        }

        return AssetValidationResult.Valid(expectedKind, tableCount = numTables)
    }

    private fun isValidImageDimensions(width: Long, height: Long): Boolean =
        width in 1L..MAX_IMAGE_WIDTH_PX.toLong() &&
            height in 1L..MAX_IMAGE_HEIGHT_PX.toLong() &&
            width * height <= MAX_IMAGE_PIXELS

    private fun ascii4(bytes: ByteArray, offset: Int): String =
        String(bytes, offset, 4, Charsets.US_ASCII)

    private fun readU16BE(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun readU16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU24LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16)

    private fun readU32BE(bytes: ByteArray, offset: Int): Long =
        ((bytes[offset].toLong() and 0xFFL) shl 24) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 8) or
            (bytes[offset + 3].toLong() and 0xFFL)

    private fun readU32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
}
