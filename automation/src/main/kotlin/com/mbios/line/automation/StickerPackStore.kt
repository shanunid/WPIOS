package com.mbios.line.automation

import java.util.Locale

/**
 * Third-party sticker pack validation contract for #34 Sticker Manager.
 *
 * Manifest action, provider authorities, and column names match verified entries in
 * docs/rea-evidence.md (WA 2.27.1.71 AndroidManifest.xml + classes11.dex).
 * Note: exact byte-cap integer literals (`102400`/`512000`) were absent as string literals in
 * WA DEX; byte limits below follow the published official WhatsApp third-party sticker spec
 * and must be confirmed on live import (Gate B).
 */
object WaStickerContract {
    const val ACTION_ENABLE_STICKER_PACK: String = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    const val PROVIDER_WHITELIST_CHECK: String = "com.whatsapp.provider.sticker_whitelist_check"
    const val PROVIDER_SUBMISSION: String = "com.whatsapp.provider.sticker_pack_submission"
    const val PROVIDER_COMMAND: String = "com.whatsapp.provider.sticker_command"

    const val COL_PACK_ID: String = "sticker_pack_id"
    const val COL_PACK_NAME: String = "sticker_pack_name"
    const val COL_PACK_PUBLISHER: String = "sticker_pack_publisher"
    const val COL_PACK_ICON: String = "sticker_pack_icon"
    const val COL_IMAGE_DATA_VERSION: String = "image_data_version"
    const val COL_AVOID_CACHE: String = "avoid_cache"
    const val COL_ANDROID_PLAY_STORE_LINK: String = "android_play_store_link"
    const val COL_ANIMATED_STICKER_PACK: String = "animated_sticker_pack"
    const val COL_STICKER_FILE_NAME: String = "sticker_file_name"
    const val COL_EMOJIS: String = "emojis"
    const val COL_ACCESSIBILITY_TEXT: String = "accessibility_text"

    const val STICKER_DIMENSION_PX: Int = 512
    const val TRAY_ICON_DIMENSION_PX: Int = 96
    const val MAX_STATIC_STICKER_BYTES: Int = 100 * 1024
    const val MAX_ANIMATED_STICKER_BYTES: Int = 500 * 1024
    const val MAX_TRAY_ICON_BYTES: Int = 50 * 1024
    const val MIN_STICKERS_PER_PACK: Int = 3
    const val MAX_STICKERS_PER_PACK: Int = 30
    const val MAX_EMOJIS_PER_STICKER: Int = 3
}

data class WebpHeaderInfo(
    val width: Int,
    val height: Int,
    val isAnimated: Boolean,
    val formatTag: String,
)

/**
 * Pure JVM RIFF/WEBP magic-byte and dimension parser (RFC 9649 subset).
 * Never trusts file extensions alone.
 */
object WebpHeaderParser {
    fun parse(bytes: ByteArray): WebpHeaderInfo? {
        if (bytes.size < 20) return null
        if (!matchesAscii(bytes, 0, "RIFF") || !matchesAscii(bytes, 8, "WEBP")) return null
        val riffPayloadSize = readU32LE(bytes, 4)
        val containerEnd = 8L + riffPayloadSize
        // Require exact RIFF container bounds (allowing a single pad byte if odd) to block trailing polyglots.
        val exactMatch = bytes.size.toLong() == containerEnd ||
            ((riffPayloadSize and 1L) == 1L && bytes.size.toLong() == containerEnd + 1L)
        if (riffPayloadSize < 12L || !exactMatch) return null

        val chunkTag = String(bytes, 12, 4, Charsets.US_ASCII)
        val chunkSize = readU32LE(bytes, 16)
        val firstChunkPaddedEnd = 20L + chunkSize + (chunkSize and 1L)
        if (chunkSize <= 0L || firstChunkPaddedEnd > bytes.size.toLong()) return null

        return when (chunkTag) {
            "VP8X" -> {
                if (chunkSize != 10L || bytes.size < 38) return null
                val flags = bytes[20].toInt() and 0xFF
                val isAnimated = (flags and 0x02) != 0
                val width = 1 + readU24LE(bytes, 24)
                val height = 1 + readU24LE(bytes, 27)
                // Walk subsequent chunks to verify container integrity and real image/animation payload.
                var offset = 30L
                var hasAnim = false
                var hasAnmf = false
                var hasImageChunk = false
                while (offset < containerEnd) {
                    if (offset + 8L > containerEnd || offset + 8L > bytes.size.toLong()) return null
                    val tag = String(bytes, offset.toInt(), 4, Charsets.US_ASCII)
                    val size = readU32LE(bytes, offset.toInt() + 4)
                    val nextOffset = offset + 8L + size + (size and 1L)
                    if (size < 0L || nextOffset > bytes.size.toLong() || offset + 8L + size > containerEnd) {
                        return null
                    }
                    when (tag) {
                        "ANIM" -> if (size >= 6L) hasAnim = true
                        "ANMF" -> if (size >= 16L) hasAnmf = true
                        "VP8L", "VP8 " -> if (size >= 5L) hasImageChunk = true
                    }
                    offset = nextOffset
                }
                if (isAnimated && (!hasAnim || !hasAnmf)) return null
                if (!isAnimated && !hasImageChunk) return null
                WebpHeaderInfo(width, height, isAnimated, "VP8X")
            }
            "VP8L" -> {
                if (chunkSize < 5L || bytes.size < 25) return null
                if ((bytes[20].toInt() and 0xFF) != 0x2F) return null
                val bits = readU32LE(bytes, 21).toInt()
                val width = 1 + (bits and 0x3FFF)
                val height = 1 + ((bits ushr 14) and 0x3FFF)
                WebpHeaderInfo(width, height, isAnimated = false, formatTag = "VP8L")
            }
            "VP8 " -> {
                if (chunkSize < 10L || bytes.size < 30) return null
                // RFC 6386 Section 9.1: frame_type bit 0 must be 0 (keyframe) before start code 9D 01 2A.
                if ((bytes[20].toInt() and 0x01) != 0) return null
                if ((bytes[23].toInt() and 0xFF) != 0x9D ||
                    (bytes[24].toInt() and 0xFF) != 0x01 ||
                    (bytes[25].toInt() and 0xFF) != 0x2A
                ) {
                    return null
                }
                val width = readU16LE(bytes, 26) and 0x3FFF
                val height = readU16LE(bytes, 28) and 0x3FFF
                if (width <= 0 || height <= 0) return null
                WebpHeaderInfo(width, height, isAnimated = false, formatTag = "VP8 ")
            }
            else -> null
        }
    }

    private fun matchesAscii(bytes: ByteArray, offset: Int, text: String): Boolean {
        for (i in text.indices) {
            if (bytes[offset + i].toInt().toChar() != text[i]) return false
        }
        return true
    }

    private fun readU16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU24LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or
            ((bytes[offset + 1].toInt() and 0xFF) shl 8) or
            ((bytes[offset + 2].toInt() and 0xFF) shl 16)

    private fun readU32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
}

data class StickerAssetInput(
    val fileName: String,
    val bytes: ByteArray,
    val emojis: List<String>,
    val accessibilityText: String = "",
)

data class StickerPackInput(
    val packId: String,
    val name: String,
    val publisher: String,
    val imageDataVersion: String,
    val trayIconFileName: String,
    val trayIconBytes: ByteArray,
    val animatedPack: Boolean,
    val stickers: List<StickerAssetInput>,
)

sealed interface StickerPackValidationResult {
    data class Valid(val summary: String) : StickerPackValidationResult
    data class Invalid(val errors: List<String>) : StickerPackValidationResult
}

/**
 * Validated in-memory sticker pack registry & spec validator (#34).
 */
class StickerPackStore {
    private val packs = linkedMapOf<String, StickerPackInput>()

    @Synchronized
    fun register(pack: StickerPackInput): StickerPackValidationResult {
        if (!packs.containsKey(pack.packId) && packs.size >= MAX_REGISTERED_PACKS) {
            return StickerPackValidationResult.Invalid(
                listOf("Maximum registered sticker packs ($MAX_REGISTERED_PACKS) reached"),
            )
        }
        val result = validate(pack)
        if (result is StickerPackValidationResult.Valid) {
            // Defensively copy byte arrays so caller mutation after register() cannot invalidate stored assets.
            packs[pack.packId] = pack.copy(
                trayIconBytes = pack.trayIconBytes.copyOf(),
                stickers = pack.stickers.map { it.copy(bytes = it.bytes.copyOf(), emojis = it.emojis.toList()) },
            )
        }
        return result
    }

    @Synchronized
    fun listPackIds(): List<String> = packs.keys.toList()

    @Synchronized
    fun remove(packId: String): Boolean = packs.remove(packId) != null

    fun validate(pack: StickerPackInput): StickerPackValidationResult {
        val errors = mutableListOf<String>()
        if (!SAFE_ID_REGEX.matches(pack.packId)) {
            errors += "Invalid sticker_pack_id"
        }
        if (pack.name.isBlank() || pack.name.length > 128 || pack.name.any(Char::isISOControl)) {
            errors += "Invalid sticker_pack_name"
        }
        if (pack.publisher.isBlank() || pack.publisher.length > 128 || pack.publisher.any(Char::isISOControl)) {
            errors += "Invalid sticker_pack_publisher"
        }
        if (!SAFE_VERSION_REGEX.matches(pack.imageDataVersion)) {
            errors += "Invalid image_data_version"
        }
        if (!SAFE_WEBP_NAME_REGEX.matches(pack.trayIconFileName)) {
            errors += "Unsafe tray icon filename"
        }
        if (pack.trayIconBytes.size > WaStickerContract.MAX_TRAY_ICON_BYTES) {
            errors += "Tray icon exceeds ${WaStickerContract.MAX_TRAY_ICON_BYTES} bytes"
        }
        val trayHeader = WebpHeaderParser.parse(pack.trayIconBytes)
        if (trayHeader == null) {
            errors += "Tray icon is not a valid WEBP file"
        } else {
            if (trayHeader.width != WaStickerContract.TRAY_ICON_DIMENSION_PX ||
                trayHeader.height != WaStickerContract.TRAY_ICON_DIMENSION_PX
            ) {
                errors += "Tray icon must be ${WaStickerContract.TRAY_ICON_DIMENSION_PX}x${WaStickerContract.TRAY_ICON_DIMENSION_PX}"
            }
            if (trayHeader.isAnimated) {
                errors += "Tray icon must be static (non-animated)"
            }
        }
        if (pack.stickers.size !in WaStickerContract.MIN_STICKERS_PER_PACK..WaStickerContract.MAX_STICKERS_PER_PACK) {
            errors += "Sticker count must be ${WaStickerContract.MIN_STICKERS_PER_PACK}..${WaStickerContract.MAX_STICKERS_PER_PACK}"
        }
        val seenFiles = mutableSetOf<String>()
        if (SAFE_WEBP_NAME_REGEX.matches(pack.trayIconFileName)) {
            seenFiles.add(pack.trayIconFileName.lowercase(Locale.ROOT))
        }
        for ((index, sticker) in pack.stickers.withIndex()) {
            if (!SAFE_WEBP_NAME_REGEX.matches(sticker.fileName)) {
                errors += "Sticker #$index has unsafe filename"
                continue
            }
            if (!seenFiles.add(sticker.fileName.lowercase(Locale.ROOT))) {
                errors += "Duplicate sticker or tray filename: ${sticker.fileName}"
            }
            if (sticker.emojis.size > WaStickerContract.MAX_EMOJIS_PER_STICKER) {
                errors += "Sticker ${sticker.fileName} exceeds ${WaStickerContract.MAX_EMOJIS_PER_STICKER} emojis"
            }
            if (sticker.emojis.any { it.isBlank() || it.length > MAX_EMOJI_STRING_LEN || it.any(Char::isISOControl) }) {
                errors += "Sticker ${sticker.fileName} contains invalid emoji entry"
            }
            if (sticker.accessibilityText.length > MAX_ACCESSIBILITY_TEXT_LEN ||
                sticker.accessibilityText.any(Char::isISOControl)
            ) {
                errors += "Sticker ${sticker.fileName} has invalid accessibility_text"
            }
            val header = WebpHeaderParser.parse(sticker.bytes)
            if (header == null) {
                errors += "Sticker ${sticker.fileName} failed WEBP magic-byte verification"
                continue
            }
            if (header.width != WaStickerContract.STICKER_DIMENSION_PX ||
                header.height != WaStickerContract.STICKER_DIMENSION_PX
            ) {
                errors += "Sticker ${sticker.fileName} must be ${WaStickerContract.STICKER_DIMENSION_PX}x${WaStickerContract.STICKER_DIMENSION_PX}"
            }
            if (pack.animatedPack != header.isAnimated) {
                errors += "Sticker ${sticker.fileName} animation flag mismatches animated_sticker_pack=${pack.animatedPack}"
            }
            val maxBytes = if (pack.animatedPack) {
                WaStickerContract.MAX_ANIMATED_STICKER_BYTES
            } else {
                WaStickerContract.MAX_STATIC_STICKER_BYTES
            }
            if (sticker.bytes.size > maxBytes) {
                errors += "Sticker ${sticker.fileName} exceeds $maxBytes bytes"
            }
        }
        return if (errors.isEmpty()) {
            StickerPackValidationResult.Valid(
                "Valid ${if (pack.animatedPack) "animated" else "static"} pack (${pack.stickers.size} stickers)",
            )
        } else {
            StickerPackValidationResult.Invalid(errors)
        }
    }

    companion object {
        private const val MAX_REGISTERED_PACKS = 64
        private const val MAX_EMOJI_STRING_LEN = 32
        private const val MAX_ACCESSIBILITY_TEXT_LEN = 256
        private val SAFE_ID_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9._-]{0,63}$")
        private val SAFE_VERSION_REGEX = Regex("^[0-9]{1,8}$")
        private val SAFE_WEBP_NAME_REGEX = Regex("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}\\.webp$")
    }
}
