package com.mbios.line.themecatalog

import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeManifestContract
import com.mbios.line.contract.ThemeManifestValidationResult
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.charset.CodingErrorAction
import java.nio.file.Path
import java.nio.file.Paths
import java.text.Normalizer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class WpiosThemePack(
    val manifest: ThemeManifest,
    val assets: Map<String, ByteArray>,
)

sealed interface ThemeImportResult {
    data class Success(val pack: WpiosThemePack) : ThemeImportResult
    data class Rejected(val code: ErrorCode, val reason: String) : ThemeImportResult
}

/**
 * Pure-JVM hardened ZIP importer/exporter for local declarative WPIOS theme packs.
 *
 * Security controls:
 * - Reads bounded archive size (MAX_ZIP_BYTES = 16 MiB) off main thread.
 * - Parses Central Directory directly to block ZIP64, encrypted entries, multi-disk archives,
 *   Unix symlinks/special files, duplicate entries, and CD-vs-local-header smuggling.
 * - Enforces NFC/NFKC normalization, bidi/control/backslash rejection, canonical root boundary,
 *   and strict allowlist (`manifest.json` + allowlisted `.png`/`.webp`/`.ttf`/`.otf` matching
 *   manifest 1:1 with zero stray files).
 * - Counts real streamed uncompressed bytes (ignores untrusted header sizes) with byte & ratio caps.
 * - Verifies magic bytes, pixel OOM caps, font table integrity, and SHA-256 digests.
 */
object ThemeZipCodec {
    const val MANIFEST_ENTRY_NAME: String = "manifest.json"
    const val MAX_ZIP_BYTES: Int = 16 * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED_BYTES: Long = 24L * 1024L * 1024L
    const val MAX_ZIP_ENTRIES: Int = ThemeManifestContract.MAX_ASSETS + 1
    const val MAX_COMPRESSION_RATIO: Double = 100.0
    private const val MIN_BYTES_FOR_RATIO_CHECK: Long = 4096L
    private const val MAX_ENTRY_NAME_LENGTH: Int = 100
    private const val UNIX_FILE_TYPE_MASK: Int = 0xF000
    private const val UNIX_REGULAR_FILE: Int = 0x8000
    private const val EOCD_SIG: Long = 0x06054B50L
    private const val CD_SIG: Long = 0x02014B50L
    private const val LFH_SIG: Long = 0x04034B50L
    private const val DD_SIG: Long = 0x08074B50L
    private const val GP_FLAG_ENCRYPTED: Int = 0x01
    private const val GP_FLAG_DATA_DESCRIPTOR: Int = 0x08
    private const val GP_FLAG_STRONG_ENCRYPTION: Int = 0x40
    private const val GP_FLAG_MASKED_HEADER: Int = 0x2000

    private val ALLOWED_ENTRY_REGEX = Regex(
        "^(?:manifest\\.json|[a-zA-Z0-9][a-zA-Z0-9_-]*(?:/[a-zA-Z0-9][a-zA-Z0-9_-]*)*\\.(?:png|webp|ttf|otf))$",
    )
    private val VIRTUAL_ROOT: Path = Paths.get("wpios-theme-root").toAbsolutePath().normalize()
    private val exportJson: Json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
    }

    private data class CentralDirectoryRecord(
        val name: String,
        val canonicalKey: String,
        val compressionMethod: Int,
        val crc32: Long,
        val compressedSize: Long,
        val uncompressedSize: Long,
        val localOffset: Long,
        val entryEndOffset: Long,
    )

    fun importFromStream(inputStream: InputStream): ThemeImportResult {
        val bounded = readBounded(inputStream, MAX_ZIP_BYTES)
            ?: return ThemeImportResult.Rejected(
                ErrorCode.THEME_ZIP_BOMB,
                "ZIP archive exceeds $MAX_ZIP_BYTES bytes",
            )
        return importFromBytes(bounded)
    }

    fun importFromBytes(zipBytes: ByteArray): ThemeImportResult {
        if (zipBytes.size < 22) {
            return ThemeImportResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "ZIP archive truncated")
        }
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return ThemeImportResult.Rejected(
                ErrorCode.THEME_ZIP_BOMB,
                "ZIP archive exceeds $MAX_ZIP_BYTES bytes",
            )
        }

        val cdRecords = when (val parsed = parseCentralDirectory(zipBytes)) {
            is CdParseResult.Ok -> parsed.records
            is CdParseResult.Err -> return ThemeImportResult.Rejected(parsed.code, parsed.reason)
        }
        if (cdRecords.isEmpty()) {
            return ThemeImportResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "ZIP archive is empty")
        }

        val extracted = linkedMapOf<String, ByteArray>()
        var totalInflated = 0L

        val streamResult = runCatching {
            ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
                var index = 0
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (index >= cdRecords.size) {
                        return ThemeImportResult.Rejected(
                            ErrorCode.THEME_ZIP_SLIP,
                            "ZIP local header count exceeds central directory",
                        )
                    }
                    val cd = cdRecords[index]
                    index++
                    if (entry.isDirectory || entry.name != cd.name) {
                        return ThemeImportResult.Rejected(
                            ErrorCode.THEME_ZIP_SLIP,
                            "ZIP local entry does not match central directory",
                        )
                    }
                    val entryCap = when {
                        cd.name == MANIFEST_ENTRY_NAME -> ThemeManifestContract.MAX_MANIFEST_BYTES.toLong()
                        cd.name.endsWith(".png") || cd.name.endsWith(".webp") -> 4L * 1024L * 1024L
                        else -> 8L * 1024L * 1024L
                    }
                    val crc = CRC32()
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(8192)
                    var entryBytes = 0L

                    while (true) {
                        val read = zis.read(buffer)
                        if (read < 0) break
                        if (read == 0) continue
                        entryBytes += read
                        totalInflated += read
                        if (entryBytes > entryCap || totalInflated > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            return ThemeImportResult.Rejected(
                                ErrorCode.THEME_ZIP_BOMB,
                                "ZIP uncompressed size cap exceeded",
                            )
                        }
                        if (entryBytes > MIN_BYTES_FOR_RATIO_CHECK) {
                            if (cd.compressedSize <= 0L ||
                                entryBytes.toDouble() / cd.compressedSize.toDouble() > MAX_COMPRESSION_RATIO
                            ) {
                                return ThemeImportResult.Rejected(
                                    ErrorCode.THEME_ZIP_BOMB,
                                    "ZIP compression ratio exceeded safe cap",
                                )
                            }
                        }
                        crc.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                    }
                    if (entryBytes > 0L && cd.compressedSize <= 0L) {
                        return ThemeImportResult.Rejected(
                            ErrorCode.THEME_ZIP_BOMB,
                            "ZIP entry claims zero compressed size with non-empty payload",
                        )
                    }
                    if (entryBytes != cd.uncompressedSize || crc.value != cd.crc32) {
                        return ThemeImportResult.Rejected(
                            ErrorCode.THEME_ASSET_REJECTED,
                            "ZIP entry size or CRC mismatch",
                        )
                    }
                    extracted[cd.name] = out.toByteArray()
                    zis.closeEntry()
                }
                if (index != cdRecords.size) {
                    return ThemeImportResult.Rejected(
                        ErrorCode.THEME_ZIP_SLIP,
                        "ZIP central directory contains unread entries",
                    )
                }
            }
        }
        if (streamResult.isFailure) {
            return ThemeImportResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "Malformed ZIP stream")
        }

        val manifestBytes = extracted[MANIFEST_ENTRY_NAME]
            ?: return ThemeImportResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "Missing manifest.json")
        val manifestJson = decodeStrictUtf8(manifestBytes)
            ?: return ThemeImportResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "manifest.json is not valid UTF-8")
        val manifestValidation = ThemeManifestContract.validateJson(manifestJson)
        val manifest = when (manifestValidation) {
            is ThemeManifestValidationResult.Valid -> manifestValidation.manifest
            is ThemeManifestValidationResult.Invalid ->
                return ThemeImportResult.Rejected(manifestValidation.code, manifestValidation.reason)
        }

        val expectedPaths = manifest.assets.map { it.path }.toSet()
        val actualAssetPaths = extracted.keys - MANIFEST_ENTRY_NAME
        if (actualAssetPaths != expectedPaths) {
            return ThemeImportResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "ZIP entries must match manifest assets 1:1 (no missing or unreferenced files)",
            )
        }

        val verifiedAssets = linkedMapOf<String, ByteArray>()
        for (spec in manifest.assets) {
            val assetBytes = extracted[spec.path]
                ?: return ThemeImportResult.Rejected(ErrorCode.THEME_ASSET_REJECTED, "Missing declared asset")
            when (val res = ThemeAssetValidator.validateAsset(spec, assetBytes)) {
                is AssetValidationResult.Valid -> verifiedAssets[spec.path] = assetBytes
                is AssetValidationResult.Rejected -> return ThemeImportResult.Rejected(res.code, res.reason)
            }
        }
        return ThemeImportResult.Success(WpiosThemePack(manifest = manifest, assets = verifiedAssets))
    }

    fun exportToZipBytes(pack: WpiosThemePack): Result<ByteArray> {
        val manifestResult = ThemeManifestContract.validate(pack.manifest)
        val manifest = when (manifestResult) {
            is ThemeManifestValidationResult.Valid -> manifestResult.manifest
            is ThemeManifestValidationResult.Invalid ->
                return Result.failure(ThemePackException(manifestResult.code, manifestResult.reason))
        }
        val expectedPaths = manifest.assets.map { it.path }.toSet()
        if (pack.assets.keys != expectedPaths) {
            return Result.failure(
                ThemePackException(
                    ErrorCode.THEME_ASSET_REJECTED,
                    "Export asset map must match manifest assets 1:1",
                ),
            )
        }
        for (spec in manifest.assets) {
            val entryCheck = validateEntryName(spec.path)
            if (entryCheck != null) {
                return Result.failure(ThemePackException(entryCheck.first, entryCheck.second))
            }
            val bytes = pack.assets[spec.path]
                ?: return Result.failure(ThemePackException(ErrorCode.THEME_ASSET_REJECTED, "Missing asset bytes"))
            when (val res = ThemeAssetValidator.validateAsset(spec, bytes)) {
                is AssetValidationResult.Valid -> Unit
                is AssetValidationResult.Rejected ->
                    return Result.failure(ThemePackException(res.code, res.reason))
            }
        }
        val manifestBytes = exportJson.encodeToString(ThemeManifest.serializer(), manifest).encodeToByteArray()
        if (manifestBytes.size > ThemeManifestContract.MAX_MANIFEST_BYTES) {
            return Result.failure(
                ThemePackException(ErrorCode.THEME_MANIFEST_INVALID, "Encoded manifest exceeds byte cap"),
            )
        }
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zos ->
            writeZipEntry(zos, MANIFEST_ENTRY_NAME, manifestBytes)
            for (spec in manifest.assets.sortedBy { it.path }) {
                writeZipEntry(zos, spec.path, pack.assets.getValue(spec.path))
            }
        }
        val zipBytes = out.toByteArray()
        if (zipBytes.size > MAX_ZIP_BYTES) {
            return Result.failure(ThemePackException(ErrorCode.THEME_ZIP_BOMB, "Exported ZIP exceeds byte cap"))
        }
        return Result.success(zipBytes)
    }

    /**
     * Validates a ZIP entry path against traversal, Unicode normalization spoofing, bidi overrides,
     * backslashes, colons, non-allowlisted extensions, and virtual-root escape.
     * Returns null when valid, or (ErrorCode, reason) when rejected.
     */
    internal fun validateEntryName(rawName: String): Pair<ErrorCode, String>? {
        if (rawName.isEmpty() || rawName.length > MAX_ENTRY_NAME_LENGTH) {
            return ErrorCode.THEME_ZIP_SLIP to "Invalid ZIP entry name length"
        }
        if (rawName != rawName.trim()) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry name contains leading/trailing whitespace"
        }
        if (rawName.any { c ->
                c.isISOControl() || c == '\\' || c == ':' || c == '\u0000' ||
                    c in '\u202A'..'\u202E' || c in '\u2066'..'\u2069' ||
                    c == '\u200E' || c == '\u200F' || c == '\u061C'
            }
        ) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry name contains forbidden characters"
        }
        val nfc = Normalizer.normalize(rawName, Normalizer.Form.NFC)
        val nfkc = Normalizer.normalize(rawName, Normalizer.Form.NFKC)
        if (rawName != nfc || rawName != nfkc) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry name is not Unicode NFC/NFKC canonical"
        }
        if (rawName.startsWith("/") || rawName.endsWith("/") || rawName.contains("//") || rawName.contains("..")) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry path traversal rejected"
        }
        val segments = rawName.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." }) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry contains invalid path segment"
        }
        val resolved = runCatching { VIRTUAL_ROOT.resolve(rawName).normalize() }.getOrNull()
            ?: return ErrorCode.THEME_ZIP_SLIP to "ZIP entry path failed canonicalization"
        if (!resolved.startsWith(VIRTUAL_ROOT)) {
            return ErrorCode.THEME_ZIP_SLIP to "ZIP entry escapes virtual root"
        }
        if (!ALLOWED_ENTRY_REGEX.matches(rawName)) {
            return ErrorCode.THEME_ASSET_REJECTED to "ZIP entry extension or filename not allowlisted"
        }
        return null
    }

    private sealed interface CdParseResult {
        data class Ok(val records: List<CentralDirectoryRecord>) : CdParseResult
        data class Err(val code: ErrorCode, val reason: String) : CdParseResult
    }

    private fun parseCentralDirectory(zipBytes: ByteArray): CdParseResult {
        val minOffset = maxOf(0, zipBytes.size - 22 - 65_535)
        var eocdOffset = -1
        for (i in zipBytes.size - 22 downTo minOffset) {
            if (readU32LE(zipBytes, i) == EOCD_SIG) {
                val commentLen = readU16LE(zipBytes, i + 20)
                if (i + 22 + commentLen == zipBytes.size) {
                    eocdOffset = i
                    break
                }
            }
        }
        if (eocdOffset < 0) {
            return CdParseResult.Err(ErrorCode.THEME_MANIFEST_INVALID, "ZIP EOCD record not found")
        }

        val diskNo = readU16LE(zipBytes, eocdOffset + 4)
        val cdDiskNo = readU16LE(zipBytes, eocdOffset + 6)
        val diskEntries = readU16LE(zipBytes, eocdOffset + 8)
        val totalEntries = readU16LE(zipBytes, eocdOffset + 10)
        val cdSize = readU32LE(zipBytes, eocdOffset + 12)
        val cdOffset = readU32LE(zipBytes, eocdOffset + 16)

        if (diskNo != 0 || cdDiskNo != 0 || diskEntries != totalEntries) {
            return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Multi-disk ZIP archives are rejected")
        }
        if (totalEntries == 0xFFFF || cdSize == 0xFFFFFFFFL || cdOffset == 0xFFFFFFFFL) {
            return CdParseResult.Err(ErrorCode.THEME_ZIP_BOMB, "ZIP64 archives are rejected")
        }
        if (totalEntries > MAX_ZIP_ENTRIES) {
            return CdParseResult.Err(ErrorCode.THEME_ZIP_BOMB, "ZIP entry count exceeds $MAX_ZIP_ENTRIES")
        }
        if (cdOffset + cdSize != eocdOffset.toLong()) {
            return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP central directory bounds mismatch EOCD")
        }

        val records = mutableListOf<CentralDirectoryRecord>()
        val seenKeys = mutableSetOf<String>()
        var cursor = cdOffset.toInt()
        val cdEnd = (cdOffset + cdSize).toInt()

        for (i in 0 until totalEntries) {
            if (cdEnd - cursor < 46) {
                return CdParseResult.Err(ErrorCode.THEME_MANIFEST_INVALID, "Truncated ZIP central directory entry")
            }
            if (readU32LE(zipBytes, cursor) != CD_SIG) {
                return CdParseResult.Err(ErrorCode.THEME_MANIFEST_INVALID, "Invalid ZIP central directory signature")
            }
            val gpFlag = readU16LE(zipBytes, cursor + 8)
            val method = readU16LE(zipBytes, cursor + 10)
            val crc32 = readU32LE(zipBytes, cursor + 16)
            val compressedSize = readU32LE(zipBytes, cursor + 20)
            val uncompressedSize = readU32LE(zipBytes, cursor + 24)
            val nameLen = readU16LE(zipBytes, cursor + 28)
            val extraLen = readU16LE(zipBytes, cursor + 30)
            val commentLen = readU16LE(zipBytes, cursor + 32)
            val externalAttrs = readU32LE(zipBytes, cursor + 38)
            val localOffset = readU32LE(zipBytes, cursor + 42)

            if ((gpFlag and (GP_FLAG_ENCRYPTED or GP_FLAG_STRONG_ENCRYPTION or GP_FLAG_MASKED_HEADER)) != 0) {
                return CdParseResult.Err(ErrorCode.THEME_ASSET_REJECTED, "Encrypted or masked ZIP entries are rejected")
            }
            if (method != ZipEntry.STORED && method != ZipEntry.DEFLATED) {
                return CdParseResult.Err(ErrorCode.THEME_ASSET_REJECTED, "Unsupported ZIP compression method")
            }
            if (method == ZipEntry.STORED && compressedSize != uncompressedSize) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "STORED ZIP entry compressed and uncompressed sizes differ")
            }
            val unixMode = ((externalAttrs ushr 16) and 0xFFFFL).toInt()
            val fileType = unixMode and UNIX_FILE_TYPE_MASK
            // Reject symlinks/directories/special files even if creatorOs is spoofed as non-Unix.
            if (fileType != 0 && fileType != UNIX_REGULAR_FILE) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP symlinks and special file entries are rejected")
            }
            if ((externalAttrs and 0x10L) != 0L) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP directory entries are rejected")
            }

            val nextCursor = cursor + 46 + nameLen + extraLen + commentLen
            if (nextCursor > cdEnd) {
                return CdParseResult.Err(ErrorCode.THEME_MANIFEST_INVALID, "ZIP central directory entry overflows bounds")
            }
            val rawNameBytes = zipBytes.copyOfRange(cursor + 46, cursor + 46 + nameLen)
            val entryName = decodeStrictUtf8(rawNameBytes)
                ?: return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP entry name is not valid UTF-8")
            val nameError = validateEntryName(entryName)
            if (nameError != null) {
                return CdParseResult.Err(nameError.first, nameError.second)
            }
            val canonicalKey = Normalizer.normalize(entryName, Normalizer.Form.NFKC).lowercase(Locale.ROOT)
            if (!seenKeys.add(canonicalKey)) {
                return CdParseResult.Err(ErrorCode.THEME_ASSET_REJECTED, "Duplicate ZIP entry detected")
            }

            // Cross-check local file header signature & exact filename bytes to block CD/LFH differentials.
            if (localOffset > cdOffset || cdOffset - localOffset < 30L) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Invalid ZIP local header offset")
            }
            val lfh = localOffset.toInt()
            if (readU32LE(zipBytes, lfh) != LFH_SIG) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Invalid ZIP local file header signature")
            }
            val lfhFlag = readU16LE(zipBytes, lfh + 6)
            val lfhMethod = readU16LE(zipBytes, lfh + 8)
            val lfhCrc32 = readU32LE(zipBytes, lfh + 14)
            val lfhCompressedSize = readU32LE(zipBytes, lfh + 18)
            val lfhUncompressedSize = readU32LE(zipBytes, lfh + 22)
            val lfhNameLen = readU16LE(zipBytes, lfh + 26)
            val lfhExtraLen = readU16LE(zipBytes, lfh + 28)
            if ((lfhFlag and (GP_FLAG_ENCRYPTED or GP_FLAG_STRONG_ENCRYPTION or GP_FLAG_MASKED_HEADER)) != 0 ||
                lfhMethod != method ||
                (lfhFlag and GP_FLAG_DATA_DESCRIPTOR) != (gpFlag and GP_FLAG_DATA_DESCRIPTOR)
            ) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP local header flags/method disagree with central directory")
            }
            val lfhDataStart = lfh.toLong() + 30L + lfhNameLen.toLong() + lfhExtraLen.toLong()
            if (lfhDataStart > cdOffset || lfhNameLen != nameLen) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP local header filename length mismatch")
            }
            val lfhNameBytes = zipBytes.copyOfRange(lfh + 30, lfh + 30 + lfhNameLen)
            if (!rawNameBytes.contentEquals(lfhNameBytes)) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP local header filename bytes mismatch central directory")
            }
            if (compressedSize > cdOffset - lfhDataStart) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_BOMB, "ZIP compressedSize exceeds archive bounds")
            }
            val hasDataDescriptor = (lfhFlag and GP_FLAG_DATA_DESCRIPTOR) != 0
            val entryEndOffset: Long
            if (!hasDataDescriptor) {
                if (lfhCrc32 != crc32 || lfhCompressedSize != compressedSize || lfhUncompressedSize != uncompressedSize) {
                    return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "ZIP local header size/CRC disagrees with central directory")
                }
                entryEndOffset = lfhDataStart + compressedSize
            } else {
                val ddOffset = lfhDataStart + compressedSize
                val remainingForDd = cdOffset - ddOffset
                entryEndOffset = when {
                    remainingForDd >= 16L &&
                        readU32LE(zipBytes, ddOffset.toInt()) == DD_SIG &&
                        readU32LE(zipBytes, ddOffset.toInt() + 4) == crc32 &&
                        readU32LE(zipBytes, ddOffset.toInt() + 8) == compressedSize &&
                        readU32LE(zipBytes, ddOffset.toInt() + 12) == uncompressedSize -> ddOffset + 16L
                    remainingForDd >= 12L &&
                        readU32LE(zipBytes, ddOffset.toInt()) == crc32 &&
                        readU32LE(zipBytes, ddOffset.toInt() + 4) == compressedSize &&
                        readU32LE(zipBytes, ddOffset.toInt() + 8) == uncompressedSize -> ddOffset + 12L
                    else -> return CdParseResult.Err(
                        ErrorCode.THEME_ZIP_SLIP,
                        "ZIP data descriptor missing or mismatches central directory",
                    )
                }
            }

            records += CentralDirectoryRecord(
                name = entryName,
                canonicalKey = canonicalKey,
                compressionMethod = method,
                crc32 = crc32,
                compressedSize = compressedSize,
                uncompressedSize = uncompressedSize,
                localOffset = localOffset,
                entryEndOffset = entryEndOffset,
            )
            cursor = nextCursor
        }
        if (cursor != cdEnd) {
            return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Unexpected trailing bytes in ZIP central directory")
        }
        // Sort by localOffset so ZipInputStream order matches even when tools sort CD alphabetically,
        // and verify exact contiguous non-overlapping spans from byte 0 through cdOffset.
        val ordered = records.sortedBy { it.localOffset }
        if (ordered.isNotEmpty()) {
            if (ordered.first().localOffset != 0L) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Unexpected bytes preceding first ZIP local entry")
            }
            for (i in 0 until ordered.size - 1) {
                if (ordered[i].entryEndOffset != ordered[i + 1].localOffset) {
                    return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Overlapping or gapped ZIP local entries")
                }
            }
            if (ordered.last().entryEndOffset != cdOffset) {
                return CdParseResult.Err(ErrorCode.THEME_ZIP_SLIP, "Unexpected trailing bytes before ZIP central directory")
            }
        }
        return CdParseResult.Ok(ordered)
    }

    private fun writeZipEntry(zos: ZipOutputStream, name: String, data: ByteArray) {
        val entry = ZipEntry(name).apply {
            time = 0L
        }
        zos.putNextEntry(entry)
        zos.write(data)
        zos.closeEntry()
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        var total = 0
        while (true) {
            val read = stream.read(buf)
            if (read < 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun decodeStrictUtf8(bytes: ByteArray): String? = runCatching {
        Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(bytes))
            .toString()
    }.getOrNull()

    private fun readU16LE(bytes: ByteArray, offset: Int): Int =
        (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

    private fun readU32LE(bytes: ByteArray, offset: Int): Long =
        (bytes[offset].toLong() and 0xFFL) or
            ((bytes[offset + 1].toLong() and 0xFFL) shl 8) or
            ((bytes[offset + 2].toLong() and 0xFFL) shl 16) or
            ((bytes[offset + 3].toLong() and 0xFFL) shl 24)
}

class ThemePackException(val code: ErrorCode, override val message: String) : Exception(message)
