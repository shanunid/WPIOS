package com.mbios.line.themecatalog

import com.mbios.line.contract.AllowedThemeAssetKind
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.ThemeAssetSpec
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeManifestContract
import com.mbios.line.contract.ThemeManifestValidationResult
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.util.zip.CRC32
import java.util.zip.ZipEntry

class ThemeCatalogSystemTest {
    private val json = Json { encodeDefaults = true; explicitNulls = false }

    @Test
    fun bundledThemesAreValidAndRemoteSyncIsDisabled() {
        assertEquals(3, BundledThemes.ALL.size)
        for (manifest in BundledThemes.ALL) {
            val res = ThemeManifestContract.validate(manifest)
            assertTrue("Expected ${manifest.id} valid", res is ThemeManifestValidationResult.Valid)
            assertTrue(manifest.remoteCatalogUrl == null)
        }

        val repo = ThemeCatalogRepository()
        assertEquals("ios-dark-default", repo.activeThemeId())
        val remote = repo.attemptRemoteCatalogSync()
        assertTrue(remote is ThemeCatalogResult.Rejected)
        assertEquals(ErrorCode.THEME_REMOTE_DISABLED, (remote as ThemeCatalogResult.Rejected).code)
        assertFalse(ThemeManifestContract.REMOTE_CATALOG_ENABLED)
    }

    @Test
    fun validLocalZipRoundTripWithPngWebpTtfAndOtf() {
        val png = makeMinimalPng(width = 64, height = 64)
        val webp = makeMinimalWebp(width = 128, height = 128, animated = false)
        val ttf = makeMinimalFont(isOtf = false)
        val otf = makeMinimalFont(isOtf = true)

        val assets = linkedMapOf(
            "images/bg.png" to png,
            "images/bubble.webp" to webp,
            "fonts/body.ttf" to ttf,
            "fonts/heading.otf" to otf,
        )
        val manifest = ThemeManifest(
            schemaVersion = 1,
            id = "clean-local-pack",
            displayName = "Clean Local Pack",
            versionCode = 2,
            tokens = mapOf("accent" to "#FF0A84FF", "background" to "#FF000000"),
            assets = listOf(
                assetSpec("images/bg.png", AllowedThemeAssetKind.PNG, png),
                assetSpec("images/bubble.webp", AllowedThemeAssetKind.WEBP, webp),
                assetSpec("fonts/body.ttf", AllowedThemeAssetKind.TTF, ttf),
                assetSpec("fonts/heading.otf", AllowedThemeAssetKind.OTF, otf),
            ),
        )
        val pack = WpiosThemePack(manifest, assets)

        val tempDir = Files.createTempDirectory("wpios-theme-test").toFile()
        try {
            val repo = ThemeCatalogRepository(FileThemeStorageBackend(tempDir))
            val zipBytes = ThemeZipCodec.exportToZipBytes(pack).getOrThrow()
            val imported = repo.importZipBytes(zipBytes, activate = true)
            assertTrue("Expected success, got $imported", imported is ThemeCatalogResult.Success)
            assertEquals("clean-local-pack", repo.activeThemeId())

            val reExported = repo.exportThemeZip("clean-local-pack")
            assertTrue(reExported is ThemeCatalogResult.Success)

            val stagedDir = Files.createTempDirectory("wpios-theme-stage").toFile()
            try {
                val staged = repo.copyActiveThemeAssetsForTarget(stagedDir)
                assertTrue(staged is ThemeCatalogResult.Success)
                assertEquals(5, (staged as ThemeCatalogResult.Success).value.size)
            } finally {
                stagedDir.deleteRecursively()
            }
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rejectsZipSlipUnicodeNormalizationBidiAndSymlinks() {
        val repo = ThemeCatalogRepository()
        val initialActive = repo.activeThemeId()

        val traversalNames = listOf(
            "../evil.png",
            "/abs.png",
            "images\\evil.png",
            "images/\u202Egp.png",
            "images/caf\u0065\u0301.png", // NFD non-canonical
            "images/\uFF41.png", // NFKC non-canonical fullwidth 'a'
            "images/script.dex",
            "images/lib.so",
            "images/icon.svg",
            "images/page.html",
            "images/cfg.xml",
            "images/run.sh",
            "images/app.apk",
            "images/mod.jar",
            "images/bin.wasm",
        )
        for (name in traversalNames) {
            val err = ThemeZipCodec.validateEntryName(name)
            assertNotNull("Expected rejection for '$name'", err)
        }

        // Raw ZIP with '../evil.png'
        val zipSlip = buildRawZip(
            listOf(RawEntry("../evil.png", makeMinimalPng(8, 8))),
        )
        val slipRes = repo.importZipBytes(zipSlip, activate = true)
        assertTrue(slipRes is ThemeCatalogResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_SLIP, (slipRes as ThemeCatalogResult.Rejected).code)
        assertEquals(initialActive, repo.activeThemeId())

        // Raw ZIP with Unix symlink external attribute (0120777 << 16)
        val symlinkZip = buildRawZip(
            listOf(
                RawEntry(
                    name = "images/link.png",
                    data = makeMinimalPng(8, 8),
                    versionMadeBy = (3 shl 8) or 20,
                    externalAttrs = 0xA1FF0000L,
                ),
            ),
        )
        val symRes = repo.importZipBytes(symlinkZip, activate = true)
        assertTrue(symRes is ThemeCatalogResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_SLIP, (symRes as ThemeCatalogResult.Rejected).code)
        assertEquals(initialActive, repo.activeThemeId())
    }

    @Test
    fun rejectsDuplicateEntriesCentralLocalMismatchAndZipBombs() {
        val png = makeMinimalPng(4, 4)
        val dupZip = buildRawZip(
            listOf(
                RawEntry("images/a.png", png),
                RawEntry("images/A.png", png),
            ),
        )
        val dupRes = ThemeZipCodec.importFromBytes(dupZip)
        assertTrue(dupRes is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ASSET_REJECTED, (dupRes as ThemeImportResult.Rejected).code)

        // CD/LFH filename smuggling mismatch
        val mismatchZip = buildRawZip(
            listOf(RawEntry("images/a.png", png, localNameOverride = "images/b.png")),
        )
        val mismatchRes = ThemeZipCodec.importFromBytes(mismatchZip)
        assertTrue(mismatchRes is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_SLIP, (mismatchRes as ThemeImportResult.Rejected).code)

        // Zip bomb: 1 MiB of zeros compresses > 100x under DEFLATE
        val zeros = ByteArray(1_048_576)
        val manifestJson = json.encodeToString(
            ThemeManifest.serializer(),
            ThemeManifest(
                id = "bomb-pack",
                displayName = "Bomb",
                versionCode = 1,
                assets = listOf(assetSpec("images/bomb.png", AllowedThemeAssetKind.PNG, zeros)),
            ),
        ).encodeToByteArray()
        val bombZip = buildRawZip(
            listOf(
                RawEntry("manifest.json", manifestJson, method = ZipEntry.DEFLATED),
                RawEntry("images/bomb.png", zeros, method = ZipEntry.DEFLATED),
            ),
        )
        val bombRes = ThemeZipCodec.importFromBytes(bombZip)
        assertTrue(bombRes is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_BOMB, (bombRes as ThemeImportResult.Rejected).code)

        // Oversized stream rejected before parsing
        val oversized = ByteArray(ThemeZipCodec.MAX_ZIP_BYTES + 1)
        val streamRes = ThemeZipCodec.importFromStream(ByteArrayInputStream(oversized))
        assertTrue(streamRes is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_BOMB, (streamRes as ThemeImportResult.Rejected).code)

        // Forged huge cd.compressedSize must NOT bypass compression ratio or bounds checks
        val forgedHugeCd = buildRawZip(
            listOf(
                RawEntry("manifest.json", manifestJson, method = ZipEntry.DEFLATED),
                RawEntry("images/bomb.png", zeros, method = ZipEntry.DEFLATED, cdCompressedSizeOverride = 0xFFFFFFFEL),
            ),
        )
        val forgedHugeRes = ThemeZipCodec.importFromBytes(forgedHugeCd)
        assertTrue(forgedHugeRes is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_BOMB, (forgedHugeRes as ThemeImportResult.Rejected).code)

        // Forged slightly-inflated cd.compressedSize disagreeing with LFH must also fail
        val forgedMismatchCd = buildRawZip(
            listOf(
                RawEntry("manifest.json", manifestJson, method = ZipEntry.DEFLATED),
                RawEntry("images/bomb.png", zeros, method = ZipEntry.DEFLATED, cdCompressedSizeOverride = 12_000L),
            ),
        )
        assertTrue(ThemeZipCodec.importFromBytes(forgedMismatchCd) is ThemeImportResult.Rejected)

        // Prepended junk before first LFH rejected
        val prepended = buildRawZip(
            listOf(RawEntry("manifest.json", manifestJson, method = ZipEntry.STORED)),
            prependBytes = "SFX!".encodeToByteArray(),
        )
        assertTrue(ThemeZipCodec.importFromBytes(prepended) is ThemeImportResult.Rejected)
        assertEquals(ErrorCode.THEME_ZIP_SLIP, (ThemeZipCodec.importFromBytes(prepended) as ThemeImportResult.Rejected).code)

        // Valid ZIP with CD order reversed vs LFH order still imports cleanly
        val smallPng = makeMinimalPng(4, 4)
        val validManifestJson = json.encodeToString(
            ThemeManifest.serializer(),
            ThemeManifest(
                id = "reordered-cd",
                displayName = "Reordered CD",
                versionCode = 1,
                assets = listOf(assetSpec("images/a.png", AllowedThemeAssetKind.PNG, smallPng)),
            ),
        ).encodeToByteArray()
        val reordered = buildRawZip(
            listOf(
                RawEntry("images/a.png", smallPng, method = ZipEntry.STORED),
                RawEntry("manifest.json", validManifestJson, method = ZipEntry.DEFLATED),
            ),
            reverseCdOrder = true,
        )
        assertTrue(ThemeZipCodec.importFromBytes(reordered) is ThemeImportResult.Success)
    }

    @Test
    fun rejectsMagicByteSpoofPolyglotsAnimatedImagesOomDimsAndCorruptFonts() {
        val dexSpoof = "dex\n035\u0000".encodeToByteArray() + ByteArray(64)
        assertTrue(ThemeAssetValidator.validateByKind(AllowedThemeAssetKind.PNG, dexSpoof) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateByKind(AllowedThemeAssetKind.WEBP, dexSpoof) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateByKind(AllowedThemeAssetKind.TTF, dexSpoof) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateByKind(AllowedThemeAssetKind.OTF, dexSpoof) is AssetValidationResult.Rejected)

        // PNG + trailing ZIP polyglot
        val pngPolyglot = makeMinimalPng(8, 8) + "PK\u0003\u0004evil".encodeToByteArray()
        assertTrue(ThemeAssetValidator.validateStaticPng(pngPolyglot) is AssetValidationResult.Rejected)

        // APNG animated PNG (acTL & fcTL) rejected, plus CRC32, colorType/bitDepth, empty IDAT
        val apng = makeMinimalPng(8, 8, includeActl = true)
        assertTrue(ThemeAssetValidator.validateStaticPng(apng) is AssetValidationResult.Rejected)
        val fctlPng = makeMinimalPng(8, 8, includeFctl = true)
        assertTrue(ThemeAssetValidator.validateStaticPng(fctlPng) is AssetValidationResult.Rejected)
        val badCrcPng = makeMinimalPng(8, 8).also { it[it.lastIndex] = (it[it.lastIndex].toInt() xor 0xFF).toByte() }
        assertTrue(ThemeAssetValidator.validateStaticPng(badCrcPng) is AssetValidationResult.Rejected)
        val badColorDepthPng = makeMinimalPng(8, 8, bitDepth = 16, colorType = 3)
        assertTrue(ThemeAssetValidator.validateStaticPng(badColorDepthPng) is AssetValidationResult.Rejected)
        val emptyIdatPng = makeMinimalPng(8, 8, idatBytes = ByteArray(0))
        assertTrue(ThemeAssetValidator.validateStaticPng(emptyIdatPng) is AssetValidationResult.Rejected)

        // Oversized PNG dimensions (OOM guard)
        val hugePng = makeMinimalPng(width = 8192, height = 8192)
        assertTrue(ThemeAssetValidator.validateStaticPng(hugePng) is AssetValidationResult.Rejected)

        // Animated WebP, WebP polyglot, duplicate bitstream, and VP8 interframe rejected
        assertTrue(ThemeAssetValidator.validateStaticWebp(makeMinimalWebp(32, 32, animated = true)) is AssetValidationResult.Rejected)
        assertTrue(
            ThemeAssetValidator.validateStaticWebp(makeMinimalWebp(32, 32, animated = false) + "PK\u0003\u0004".encodeToByteArray())
                is AssetValidationResult.Rejected,
        )
        assertTrue(
            ThemeAssetValidator.validateStaticWebp(makeDuplicateBitstreamWebp(32, 32))
                is AssetValidationResult.Rejected,
        )
        assertTrue(
            ThemeAssetValidator.validateStaticWebp(makeVp8Webp(32, 32, isKeyframe = false))
                is AssetValidationResult.Rejected,
        )
        assertTrue(
            ThemeAssetValidator.validateStaticWebp(makeVp8Webp(32, 32, isKeyframe = true))
                is AssetValidationResult.Valid,
        )

        // Font kind confusion (OTF passed as TTF), trailing bytes, bad head magic, and truncated hhea
        val otf = makeMinimalFont(isOtf = true)
        val ttf = makeMinimalFont(isOtf = false)
        assertTrue(ThemeAssetValidator.validateFont(otf, AllowedThemeAssetKind.TTF) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateFont(ttf, AllowedThemeAssetKind.OTF) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateFont(ttf + ByteArray(8), AllowedThemeAssetKind.TTF) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateFont(makeMinimalFont(isOtf = false, corruptHeadMagic = true), AllowedThemeAssetKind.TTF) is AssetValidationResult.Rejected)
        assertTrue(ThemeAssetValidator.validateFont(makeMinimalFont(isOtf = false, hheaSize = 8), AllowedThemeAssetKind.TTF) is AssetValidationResult.Rejected)

        // Direct FileThemeStorageBackend.savePack rejects mismatched/invalid packs
        val tempDir = Files.createTempDirectory("wpios-savepack-guard").toFile()
        try {
            val backend = FileThemeStorageBackend(tempDir)
            val invalidPack = WpiosThemePack(
                manifest = ThemeManifest(
                    id = "invalid-direct",
                    displayName = "Invalid Direct",
                    versionCode = 1,
                    assets = listOf(assetSpec("images/a.png", AllowedThemeAssetKind.PNG, makeMinimalPng(4, 4))),
                ),
                assets = mapOf("images/a.png" to dexSpoof),
            )
            assertFalse(backend.savePack(invalidPack))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun rejectsUnknownSchemaFieldsRemoteUrlAndRetainsActiveThemeOnFailure() {
        val repo = ThemeCatalogRepository()
        assertTrue(repo.selectTheme("ios-light-default") is ThemeCatalogResult.Success)
        assertEquals("ios-light-default", repo.activeThemeId())

        val unknownField = """{"schemaVersion":1,"id":"x","displayName":"X","versionCode":1,"evilField":true}"""
        val unknownRes = repo.importManifestJson(unknownField, activate = true)
        assertTrue(unknownRes is ThemeCatalogResult.Rejected)
        assertEquals(ErrorCode.THEME_MANIFEST_INVALID, (unknownRes as ThemeCatalogResult.Rejected).code)
        assertEquals("ios-light-default", repo.activeThemeId())

        val remoteField = """{"schemaVersion":1,"id":"r","displayName":"R","versionCode":1,"remoteCatalogUrl":"https://example.com/index.json"}"""
        val remoteRes = repo.importManifestJson(remoteField, activate = true)
        assertTrue(remoteRes is ThemeCatalogResult.Rejected)
        assertEquals(ErrorCode.THEME_REMOTE_DISABLED, (remoteRes as ThemeCatalogResult.Rejected).code)
        assertEquals("ios-light-default", repo.activeThemeId())

        // Cannot overwrite bundled theme ID
        val overwriteBundled = """{"schemaVersion":1,"id":"ios-dark-default","displayName":"Fake","versionCode":99}"""
        assertTrue(repo.importManifestJson(overwriteBundled, activate = true) is ThemeCatalogResult.Rejected)
        assertEquals("ios-light-default", repo.activeThemeId())
    }

    @Test
    fun themeCatalogMainSourcesContainZeroActiveNetworkClientsOrInternetRefs() {
        val mainDir = File("src/main")
        assertTrue("Expected theme-catalog/src/main directory", mainDir.isDirectory)
        val bannedTokens = listOf(
            "java.net.",
            "javax.net.",
            "okhttp3.",
            "retrofit2.",
            "io.ktor.",
            "HttpURLConnection",
            "URLConnection",
            "DownloadManager",
            "android.permission.INTERNET",
            "WebView",
        )
        val files = mainDir.walkTopDown().filter { it.isFile && (it.extension == "kt" || it.extension == "xml") }.toList()
        assertTrue(files.isNotEmpty())
        for (file in files) {
            val text = file.readText(Charsets.UTF_8)
            for (token in bannedTokens) {
                assertFalse("Forbidden network token '$token' in ${file.path}", text.contains(token))
            }
        }
    }

    private fun assetSpec(path: String, kind: AllowedThemeAssetKind, bytes: ByteArray) = ThemeAssetSpec(
        path = path,
        kind = kind,
        sha256 = TargetVersion.sha256Hex(bytes),
        sizeBytes = bytes.size.toLong(),
    )

    private fun makeMinimalPng(
        width: Int,
        height: Int,
        includeActl: Boolean = false,
        includeFctl: Boolean = false,
        bitDepth: Int = 8,
        colorType: Int = 2,
        idatBytes: ByteArray = byteArrayOf(0x78, 0x9C.toByte(), 0x03, 0x00, 0x00, 0x00, 0x00, 0x01),
    ): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        val ihdr = ByteBuffer.allocate(13).order(ByteOrder.BIG_ENDIAN).apply {
            putInt(width)
            putInt(height)
            put(bitDepth.toByte())
            put(colorType.toByte())
            put(0) // compression
            put(0) // filter
            put(0) // interlace
        }.array()
        writePngChunk(out, "IHDR", ihdr)
        if (includeActl) {
            writePngChunk(out, "acTL", ByteArray(8))
        }
        if (includeFctl) {
            writePngChunk(out, "fcTL", ByteArray(26))
        }
        writePngChunk(out, "IDAT", idatBytes)
        writePngChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val lenBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(data.size).array()
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        val crc = CRC32().apply {
            update(typeBytes)
            update(data)
        }.value.toInt()
        val crcBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(crc).array()
        out.write(lenBytes)
        out.write(typeBytes)
        out.write(data)
        out.write(crcBytes)
    }

    private fun makeMinimalWebp(width: Int, height: Int, animated: Boolean): ByteArray {
        val payload = if (animated) {
            ByteArray(38).also { p ->
                "ANIM".encodeToByteArray().copyInto(p, 0)
                writeU32LE(p, 4, 6L)
                "ANMF".encodeToByteArray().copyInto(p, 14)
                writeU32LE(p, 18, 16L)
            }
        } else {
            // VP8L chunk with exact encoded width/height
            val bits = ((width - 1).toLong() and 0x3FFFL) or (((height - 1).toLong() and 0x3FFFL) shl 14)
            ByteArray(14).also { p ->
                "VP8L".encodeToByteArray().copyInto(p, 0)
                writeU32LE(p, 4, 6L)
                p[8] = 0x2F
                writeU32LE(p, 9, bits)
            }
        }
        val bytes = ByteArray(30 + payload.size)
        "RIFF".encodeToByteArray().copyInto(bytes, 0)
        writeU32LE(bytes, 4, (bytes.size - 8).toLong())
        "WEBP".encodeToByteArray().copyInto(bytes, 8)
        "VP8X".encodeToByteArray().copyInto(bytes, 12)
        writeU32LE(bytes, 16, 10L)
        bytes[20] = if (animated) 0x02 else 0x00
        writeU24LE(bytes, 24, width - 1)
        writeU24LE(bytes, 27, height - 1)
        payload.copyInto(bytes, 30)
        return bytes
    }

    private fun makeDuplicateBitstreamWebp(width: Int, height: Int): ByteArray {
        val bits = ((width - 1).toLong() and 0x3FFFL) or (((height - 1).toLong() and 0x3FFFL) shl 14)
        val vp8l = ByteArray(14).also { p ->
            "VP8L".encodeToByteArray().copyInto(p, 0)
            writeU32LE(p, 4, 6L)
            p[8] = 0x2F
            writeU32LE(p, 9, bits)
        }
        val bytes = ByteArray(12 + vp8l.size * 2)
        "RIFF".encodeToByteArray().copyInto(bytes, 0)
        writeU32LE(bytes, 4, (bytes.size - 8).toLong())
        "WEBP".encodeToByteArray().copyInto(bytes, 8)
        vp8l.copyInto(bytes, 12)
        vp8l.copyInto(bytes, 12 + vp8l.size)
        return bytes
    }

    private fun makeVp8Webp(width: Int, height: Int, isKeyframe: Boolean): ByteArray {
        val vp8 = ByteArray(18).also { p ->
            "VP8 ".encodeToByteArray().copyInto(p, 0)
            writeU32LE(p, 4, 10L)
            p[8] = if (isKeyframe) 0x00 else 0x01
            p[11] = 0x9D.toByte()
            p[12] = 0x01
            p[13] = 0x2A
            p[14] = (width and 0xFF).toByte()
            p[15] = ((width ushr 8) and 0x3F).toByte()
            p[16] = (height and 0xFF).toByte()
            p[17] = ((height ushr 8) and 0x3F).toByte()
        }
        val bytes = ByteArray(12 + vp8.size)
        "RIFF".encodeToByteArray().copyInto(bytes, 0)
        writeU32LE(bytes, 4, (bytes.size - 8).toLong())
        "WEBP".encodeToByteArray().copyInto(bytes, 8)
        vp8.copyInto(bytes, 12)
        return bytes
    }

    private fun makeMinimalFont(
        isOtf: Boolean,
        corruptHeadMagic: Boolean = false,
        hheaSize: Int = 36,
    ): ByteArray {
        val headData = ByteArray(54).also { h ->
            val magic = if (corruptHeadMagic) 0x12345678 else 0x5F0F3CF5
            ByteBuffer.wrap(h, 12, 4).order(ByteOrder.BIG_ENDIAN).putInt(magic)
        }
        val tables = linkedMapOf(
            "cmap" to ByteArray(8),
            "head" to headData,
            "hhea" to ByteArray(hheaSize),
            "maxp" to ByteArray(8),
            "name" to ByteArray(8),
        )
        if (isOtf) {
            tables["CFF "] = ByteArray(8)
        } else {
            tables["glyf"] = ByteArray(8)
            tables["loca"] = ByteArray(8)
        }
        val sorted = tables.toSortedMap()
        val headerSize = 12 + sorted.size * 16
        val body = ByteArrayOutputStream()
        val dir = ByteBuffer.allocate(headerSize).order(ByteOrder.BIG_ENDIAN)
        dir.putInt(if (isOtf) 0x4F54544F else 0x00010000)
        dir.putShort(sorted.size.toShort())
        dir.putShort(0)
        dir.putShort(0)
        dir.putShort(0)

        var cursor = headerSize
        for ((tag, data) in sorted) {
            dir.put(tag.toByteArray(Charsets.US_ASCII))
            dir.putInt(0) // checksum placeholder for synthetic fixture
            dir.putInt(cursor)
            dir.putInt(data.size)
            body.write(data)
            val pad = (4 - (data.size % 4)) % 4
            repeat(pad) { body.write(0) }
            cursor += data.size + pad
        }
        return dir.array() + body.toByteArray()
    }

    private data class RawEntry(
        val name: String,
        val data: ByteArray,
        val method: Int = ZipEntry.STORED,
        val versionMadeBy: Int = 20,
        val externalAttrs: Long = 0L,
        val localNameOverride: String? = null,
        val cdCompressedSizeOverride: Long? = null,
    )

    private fun buildRawZip(
        entries: List<RawEntry>,
        prependBytes: ByteArray = ByteArray(0),
        reverseCdOrder: Boolean = false,
    ): ByteArray {
        val out = ByteArrayOutputStream()
        if (prependBytes.isNotEmpty()) out.write(prependBytes)
        val cdEntries = mutableListOf<ByteArray>()
        for (e in entries) {
            val cdNameBytes = e.name.toByteArray(Charsets.UTF_8)
            val lfhNameBytes = (e.localNameOverride ?: e.name).toByteArray(Charsets.UTF_8)
            val crc = CRC32().apply { update(e.data) }.value
            val compressed = if (e.method == ZipEntry.DEFLATED) {
                val deflater = java.util.zip.Deflater(java.util.zip.Deflater.BEST_COMPRESSION, true)
                deflater.setInput(e.data)
                deflater.finish()
                val buf = ByteArray(1024)
                val compOut = ByteArrayOutputStream()
                while (!deflater.finished()) {
                    val n = deflater.deflate(buf)
                    if (n > 0) compOut.write(buf, 0, n)
                }
                deflater.end()
                compOut.toByteArray()
            } else {
                e.data
            }
            val localOffset = out.size()
            out.write(le32(0x04034B50L))
            out.write(le16(20))
            out.write(le16(0))
            out.write(le16(e.method))
            out.write(le16(0))
            out.write(le16(0))
            out.write(le32(crc))
            out.write(le32(compressed.size.toLong()))
            out.write(le32(e.data.size.toLong()))
            out.write(le16(lfhNameBytes.size))
            out.write(le16(0))
            out.write(lfhNameBytes)
            out.write(compressed)

            val cdRec = ByteArrayOutputStream()
            cdRec.write(le32(0x02014B50L))
            cdRec.write(le16(e.versionMadeBy))
            cdRec.write(le16(20))
            cdRec.write(le16(0))
            cdRec.write(le16(e.method))
            cdRec.write(le16(0))
            cdRec.write(le16(0))
            cdRec.write(le32(crc))
            cdRec.write(le32(e.cdCompressedSizeOverride ?: compressed.size.toLong()))
            cdRec.write(le32(e.data.size.toLong()))
            cdRec.write(le16(cdNameBytes.size))
            cdRec.write(le16(0))
            cdRec.write(le16(0))
            cdRec.write(le16(0))
            cdRec.write(le16(0))
            cdRec.write(le32(e.externalAttrs))
            cdRec.write(le32(localOffset.toLong()))
            cdRec.write(cdNameBytes)
            cdEntries += cdRec.toByteArray()
        }
        val cdOffset = out.size()
        val cd = ByteArrayOutputStream()
        for (rec in if (reverseCdOrder) cdEntries.asReversed() else cdEntries) {
            cd.write(rec)
        }
        val cdBytes = cd.toByteArray()
        out.write(cdBytes)
        out.write(le32(0x06054B50L))
        out.write(le16(0))
        out.write(le16(0))
        out.write(le16(entries.size))
        out.write(le16(entries.size))
        out.write(le32(cdBytes.size.toLong()))
        out.write(le32(cdOffset.toLong()))
        out.write(le16(0))
        return out.toByteArray()
    }

    private fun le16(v: Int): ByteArray = byteArrayOf((v and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte())
    private fun le32(v: Long): ByteArray = byteArrayOf(
        (v and 0xFFL).toByte(),
        ((v ushr 8) and 0xFFL).toByte(),
        ((v ushr 16) and 0xFFL).toByte(),
        ((v ushr 24) and 0xFFL).toByte(),
    )

    private fun writeU24LE(buf: ByteArray, offset: Int, value: Int) {
        buf[offset] = (value and 0xFF).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFF).toByte()
    }

    private fun writeU32LE(buf: ByteArray, offset: Int, value: Long) {
        buf[offset] = (value and 0xFFL).toByte()
        buf[offset + 1] = ((value ushr 8) and 0xFFL).toByte()
        buf[offset + 2] = ((value ushr 16) and 0xFFL).toByte()
        buf[offset + 3] = ((value ushr 24) and 0xFFL).toByte()
    }
}
