package com.mbios.line.themecatalog

import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ThemeManifest
import com.mbios.line.contract.ThemeManifestContract
import com.mbios.line.contract.ThemeManifestValidationResult
import com.mbios.line.contract.WpiosConfig
import kotlinx.serialization.json.Json
import java.io.File
import java.io.InputStream
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

sealed interface ThemeCatalogResult<out T> {
    data class Success<T>(val value: T) : ThemeCatalogResult<T>
    data class Rejected(val code: ErrorCode, val reason: String) : ThemeCatalogResult<Nothing>
}

interface ThemeStorageBackend {
    fun savePack(pack: WpiosThemePack): Boolean
    fun loadPack(themeId: String): WpiosThemePack?
    fun deletePack(themeId: String): Boolean
    fun listPackIds(): List<String>
}

class InMemoryThemeStorageBackend : ThemeStorageBackend {
    private val packs = linkedMapOf<String, WpiosThemePack>()

    @Synchronized
    override fun savePack(pack: WpiosThemePack): Boolean {
        packs[pack.manifest.id] = WpiosThemePack(
            manifest = pack.manifest,
            assets = pack.assets.mapValues { it.value.copyOf() },
        )
        return true
    }

    @Synchronized
    override fun loadPack(themeId: String): WpiosThemePack? {
        val pack = packs[themeId] ?: return null
        return WpiosThemePack(
            manifest = pack.manifest,
            assets = pack.assets.mapValues { it.value.copyOf() },
        )
    }

    @Synchronized
    override fun deletePack(themeId: String): Boolean = packs.remove(themeId) != null

    @Synchronized
    override fun listPackIds(): List<String> = packs.keys.sorted()
}

/**
 * Atomic file-backed local theme store operating strictly inside controller-owned storage.
 * Enforces canonical path containment, symlink rejection, and temp-file atomic rename.
 */
class FileThemeStorageBackend(private val baseDir: File) : ThemeStorageBackend {
    private val json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
    }

    init {
        if (!baseDir.exists()) {
            baseDir.mkdirs()
        }
    }

    @Synchronized
    override fun savePack(pack: WpiosThemePack): Boolean = runCatching {
        if (ThemeManifestContract.validate(pack.manifest) !is ThemeManifestValidationResult.Valid) {
            return false
        }
        val expectedPaths = pack.manifest.assets.map { it.path }.toSet()
        if (pack.assets.keys != expectedPaths) {
            return false
        }
        val encodedManifest = json.encodeToString(ThemeManifest.serializer(), pack.manifest).encodeToByteArray()
        if (encodedManifest.size > ThemeManifestContract.MAX_MANIFEST_BYTES) {
            return false
        }
        for (spec in pack.manifest.assets) {
            if (ThemeZipCodec.validateEntryName(spec.path) != null) return false
            val bytes = pack.assets[spec.path] ?: return false
            if (ThemeAssetValidator.validateAsset(spec, bytes) !is AssetValidationResult.Valid) return false
        }
        val id = pack.manifest.id
        val rootCanonical = baseDir.canonicalFile
        val themeDir = safeChildDir(rootCanonical, id) ?: return false
        val stamp = System.nanoTime()
        val stagingDir = File(rootCanonical, ".staging-$id-$stamp").canonicalFile
        val backupDir = File(rootCanonical, ".backup-$id-$stamp").canonicalFile
        if (!stagingDir.toPath().startsWith(rootCanonical.toPath()) ||
            !backupDir.toPath().startsWith(rootCanonical.toPath())
        ) return false
        if (!stagingDir.mkdirs()) return false
        var movedOldToBackup = false
        var movedNewIntoPlace = false
        try {
            val manifestFile = File(stagingDir, ThemeZipCodec.MANIFEST_ENTRY_NAME)
            writeBytesAtomically(manifestFile, encodedManifest)
            for ((path, bytes) in pack.assets) {
                val target = resolveSafeFile(stagingDir, path) ?: return false
                target.parentFile?.mkdirs()
                writeBytesAtomically(target, bytes)
            }
            if (themeDir.exists()) {
                if (Files.isSymbolicLink(themeDir.toPath())) return false
                moveDir(themeDir, backupDir)
                movedOldToBackup = true
            }
            moveDir(stagingDir, themeDir)
            movedNewIntoPlace = true
            if (movedOldToBackup && backupDir.exists()) {
                backupDir.deleteRecursively()
            }
            true
        } finally {
            if (movedOldToBackup && !movedNewIntoPlace && backupDir.exists() && !themeDir.exists()) {
                runCatching { moveDir(backupDir, themeDir) }
            }
            if (stagingDir.exists()) stagingDir.deleteRecursively()
            if (movedNewIntoPlace && backupDir.exists()) backupDir.deleteRecursively()
        }
    }.getOrDefault(false)

    @Synchronized
    override fun loadPack(themeId: String): WpiosThemePack? = runCatching {
        val rootCanonical = baseDir.canonicalFile
        val themeDir = safeChildDir(rootCanonical, themeId) ?: return null
        if (!themeDir.isDirectory || Files.isSymbolicLink(themeDir.toPath())) return null
        val manifestFile = File(themeDir, ThemeZipCodec.MANIFEST_ENTRY_NAME)
        if (!manifestFile.isFile || Files.isSymbolicLink(manifestFile.toPath())) return null
        if (manifestFile.length() > ThemeManifestContract.MAX_MANIFEST_BYTES.toLong()) return null
        val raw = manifestFile.readText(Charsets.UTF_8)
        val manifest = when (val v = ThemeManifestContract.validateJson(raw)) {
            is ThemeManifestValidationResult.Valid -> v.manifest
            is ThemeManifestValidationResult.Invalid -> return null
        }
        if (manifest.id != themeId) return null
        val assets = linkedMapOf<String, ByteArray>()
        for (spec in manifest.assets) {
            val file = resolveSafeFile(themeDir, spec.path) ?: return null
            if (!file.isFile || Files.isSymbolicLink(file.toPath())) return null
            if (file.length() > spec.kind.maxBytes.toLong()) return null
            val bytes = file.readBytes()
            if (ThemeAssetValidator.validateAsset(spec, bytes) !is AssetValidationResult.Valid) return null
            assets[spec.path] = bytes
        }
        WpiosThemePack(manifest = manifest, assets = assets)
    }.getOrNull()

    @Synchronized
    override fun deletePack(themeId: String): Boolean = runCatching {
        val rootCanonical = baseDir.canonicalFile
        val themeDir = safeChildDir(rootCanonical, themeId) ?: return false
        if (!themeDir.exists() || Files.isSymbolicLink(themeDir.toPath())) return false
        themeDir.deleteRecursively()
    }.getOrDefault(false)

    @Synchronized
    override fun listPackIds(): List<String> = runCatching {
        val rootCanonical = baseDir.canonicalFile
        val children = rootCanonical.listFiles() ?: return emptyList()
        children
            .filter { it.isDirectory && !Files.isSymbolicLink(it.toPath()) && !it.name.startsWith(".") }
            .map { it.name }
            .sorted()
    }.getOrDefault(emptyList())

    private fun safeChildDir(rootCanonical: File, id: String): File? {
        if (!THEME_DIR_ID_REGEX.matches(id)) return null
        val candidate = File(rootCanonical, id)
        if (Files.isSymbolicLink(candidate.toPath())) return null
        val canonical = candidate.canonicalFile
        return if (canonical.toPath().startsWith(rootCanonical.toPath()) && canonical.parentFile == rootCanonical) {
            canonical
        } else {
            null
        }
    }

    private fun resolveSafeFile(rootCanonical: File, relativePath: String): File? {
        val target = File(rootCanonical, relativePath)
        var walk: File? = target
        while (walk != null && walk != rootCanonical) {
            if (Files.isSymbolicLink(walk.toPath())) return null
            walk = walk.parentFile
        }
        val canonical = target.canonicalFile
        return if (canonical.toPath().startsWith(rootCanonical.toPath())) canonical else null
    }

    private fun moveDir(source: File, destination: File) {
        try {
            Files.move(
                source.toPath(),
                destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(source.toPath(), destination.toPath())
        }
    }

    private fun writeBytesAtomically(destination: File, bytes: ByteArray) {
        val parent = destination.parentFile ?: error("Missing parent directory")
        val tmp = File(parent, ".${destination.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(bytes)
            try {
                Files.move(
                    tmp.toPath(),
                    destination.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    companion object {
        private val THEME_DIR_ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    }
}

/**
 * Offline-only local theme catalog repository (Feature #29).
 *
 * Security invariants:
 * - Zero remote HTTP clients, zero network calls, zero INTERNET permission.
 * - `attemptRemoteCatalogSync()` always fails cleanly with ErrorCode.THEME_REMOTE_DISABLED.
 * - Invalid imports never overwrite or disturb the currently active theme.
 * - Intended to be called off the main thread (Dispatchers.IO).
 */
class ThemeCatalogRepository(
    private val storage: ThemeStorageBackend = InMemoryThemeStorageBackend(),
    initialActiveThemeId: String = WpiosConfig.DEFAULT_THEME_ID,
) {
    private var activeThemeId: String =
        if (BundledThemes.byId(initialActiveThemeId) != null || storage.loadPack(initialActiveThemeId) != null) {
            initialActiveThemeId
        } else {
            WpiosConfig.DEFAULT_THEME_ID
        }

    @Synchronized
    fun activeThemeId(): String = activeThemeId

    @Synchronized
    fun activeThemePack(): WpiosThemePack {
        BundledThemes.byId(activeThemeId)?.let { return WpiosThemePack(it, emptyMap()) }
        storage.loadPack(activeThemeId)?.let { return it }
        activeThemeId = WpiosConfig.DEFAULT_THEME_ID
        return WpiosThemePack(BundledThemes.IOS_DARK_DEFAULT, emptyMap())
    }

    @Synchronized
    fun listAvailableThemes(): List<ThemeManifest> {
        val bundled = BundledThemes.ALL
        val bundledIds = bundled.map { it.id }.toSet()
        val imported = storage.listPackIds()
            .filter { it !in bundledIds }
            .mapNotNull { storage.loadPack(it)?.manifest }
        return bundled + imported
    }

    @Synchronized
    fun selectTheme(themeId: String): ThemeCatalogResult<WpiosThemePack> {
        BundledThemes.byId(themeId)?.let { manifest ->
            activeThemeId = manifest.id
            return ThemeCatalogResult.Success(WpiosThemePack(manifest, emptyMap()))
        }
        val imported = storage.loadPack(themeId)
            ?: return ThemeCatalogResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "Theme not found")
        activeThemeId = imported.manifest.id
        return ThemeCatalogResult.Success(imported)
    }

    @Synchronized
    fun importManifestJson(rawJson: String, activate: Boolean = false): ThemeCatalogResult<WpiosThemePack> {
        val validated = when (val res = ThemeManifestContract.validateJson(rawJson)) {
            is ThemeManifestValidationResult.Valid -> res.manifest
            is ThemeManifestValidationResult.Invalid ->
                return ThemeCatalogResult.Rejected(res.code, res.reason)
        }
        if (validated.assets.isNotEmpty()) {
            return ThemeCatalogResult.Rejected(
                ErrorCode.THEME_ASSET_REJECTED,
                "Manifest declares binary assets; import as a validated ZIP pack",
            )
        }
        if (BundledThemes.byId(validated.id) != null) {
            return ThemeCatalogResult.Rejected(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Cannot overwrite bundled theme id",
            )
        }
        val pack = WpiosThemePack(validated, emptyMap())
        if (!storage.savePack(pack)) {
            return ThemeCatalogResult.Rejected(ErrorCode.STORAGE_ERROR, "Failed to persist imported theme")
        }
        if (activate) activeThemeId = validated.id
        return ThemeCatalogResult.Success(pack)
    }

    @Synchronized
    fun importZip(inputStream: InputStream, activate: Boolean = false): ThemeCatalogResult<WpiosThemePack> =
        when (val res = ThemeZipCodec.importFromStream(inputStream)) {
            is ThemeImportResult.Success -> persistValidatedPack(res.pack, activate)
            is ThemeImportResult.Rejected -> ThemeCatalogResult.Rejected(res.code, res.reason)
        }

    @Synchronized
    fun importZipBytes(zipBytes: ByteArray, activate: Boolean = false): ThemeCatalogResult<WpiosThemePack> =
        when (val res = ThemeZipCodec.importFromBytes(zipBytes)) {
            is ThemeImportResult.Success -> persistValidatedPack(res.pack, activate)
            is ThemeImportResult.Rejected -> ThemeCatalogResult.Rejected(res.code, res.reason)
        }

    @Synchronized
    fun exportThemeZip(themeId: String = activeThemeId): ThemeCatalogResult<ByteArray> {
        val pack = BundledThemes.byId(themeId)?.let { WpiosThemePack(it, emptyMap()) }
            ?: storage.loadPack(themeId)
            ?: return ThemeCatalogResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "Theme not found for export")
        return ThemeZipCodec.exportToZipBytes(pack).fold(
            onSuccess = { ThemeCatalogResult.Success(it) },
            onFailure = { err ->
                val code = (err as? ThemePackException)?.code ?: ErrorCode.STORAGE_ERROR
                ThemeCatalogResult.Rejected(code, err.message ?: "Export failed")
            },
        )
    }

    @Synchronized
    fun deleteImportedTheme(themeId: String): ThemeCatalogResult<Unit> {
        if (BundledThemes.byId(themeId) != null) {
            return ThemeCatalogResult.Rejected(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Bundled offline themes cannot be deleted",
            )
        }
        val deleted = storage.deletePack(themeId)
        if (!deleted) {
            return ThemeCatalogResult.Rejected(ErrorCode.THEME_MANIFEST_INVALID, "Imported theme not found")
        }
        if (activeThemeId == themeId) {
            activeThemeId = WpiosConfig.DEFAULT_THEME_ID
        }
        return ThemeCatalogResult.Success(Unit)
    }

    /**
     * Stages validated assets into controlled readable storage for cross-UID consumption
     * so target hooks never rely on ephemeral Photo Picker URIs across reboot.
     */
    @Synchronized
    fun copyActiveThemeAssetsForTarget(targetDir: File): ThemeCatalogResult<List<File>> {
        val pack = activeThemePack()
        val staging = FileThemeStorageBackend(targetDir)
        if (!staging.savePack(pack)) {
            return ThemeCatalogResult.Rejected(ErrorCode.STORAGE_ERROR, "Failed to stage theme assets")
        }
        val rootCanonical = targetDir.canonicalFile
        val themeDir = File(rootCanonical, pack.manifest.id).canonicalFile
        val files = buildList {
            add(File(themeDir, ThemeZipCodec.MANIFEST_ENTRY_NAME))
            pack.assets.keys.sorted().forEach { rel ->
                add(File(themeDir, rel))
            }
        }
        return ThemeCatalogResult.Success(files)
    }

    /**
     * Remote catalog server is intentionally DISABLED / deferred in this release.
     * Always fails closed with zero network activity.
     */
    fun attemptRemoteCatalogSync(): ThemeCatalogResult<Nothing> =
        ThemeCatalogResult.Rejected(
            ErrorCode.THEME_REMOTE_DISABLED,
            "Remote theme catalog server is disabled in this release (offline local themes only).",
        )

    private fun persistValidatedPack(pack: WpiosThemePack, activate: Boolean): ThemeCatalogResult<WpiosThemePack> {
        if (BundledThemes.byId(pack.manifest.id) != null) {
            return ThemeCatalogResult.Rejected(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Cannot overwrite bundled theme id",
            )
        }
        if (!storage.savePack(pack)) {
            return ThemeCatalogResult.Rejected(ErrorCode.STORAGE_ERROR, "Failed to persist theme pack")
        }
        if (activate) {
            activeThemeId = pack.manifest.id
        }
        return ThemeCatalogResult.Success(pack)
    }
}
