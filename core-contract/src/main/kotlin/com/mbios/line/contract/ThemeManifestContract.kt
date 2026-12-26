package com.mbios.line.contract

import kotlinx.serialization.Serializable
import java.util.Locale

@Serializable
enum class AllowedThemeAssetKind(val extensions: Set<String>, val maxBytes: Int) {
    PNG(setOf("png"), 4 * 1024 * 1024),
    WEBP(setOf("webp"), 4 * 1024 * 1024),
    TTF(setOf("ttf"), 8 * 1024 * 1024),
    OTF(setOf("otf"), 8 * 1024 * 1024),
}

@Serializable
data class ThemeAssetSpec(
    val path: String,
    val kind: AllowedThemeAssetKind,
    val sha256: String,
    val sizeBytes: Long,
)

@Serializable
data class ThemeManifest(
    val schemaVersion: Int = 1,
    val id: String,
    val displayName: String,
    val versionCode: Int,
    val tokens: Map<String, String> = emptyMap(),
    val assets: List<ThemeAssetSpec> = emptyList(),
    val remoteCatalogUrl: String? = null,
)

sealed interface ThemeManifestValidationResult {
    data class Valid(val manifest: ThemeManifest) : ThemeManifestValidationResult
    data class Invalid(val code: ErrorCode, val reason: String) : ThemeManifestValidationResult
}

/**
 * Shared declarative theme manifest contract.
 * Remote catalog server fetching is DISABLED in this release; manifests specifying
 * remoteCatalogUrl are rejected with THEME_REMOTE_DISABLED.
 */
object ThemeManifestContract {
    const val REMOTE_CATALOG_ENABLED: Boolean = false
    const val MAX_MANIFEST_BYTES: Int = 65_536
    const val MAX_ASSETS: Int = 32
    const val MAX_TOKENS: Int = 128

    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{0,63}$")
    private val TOKEN_KEY_REGEX = Regex("^[a-z][a-z0-9_.-]{0,63}$")
    private val HEX_COLOR_REGEX = Regex("^#(?:[0-9A-Fa-f]{6}|[0-9A-Fa-f]{8})$")
    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")
    private val SAFE_ASSET_PATH_REGEX = Regex("^[a-zA-Z0-9][a-zA-Z0-9_-]*(?:/[a-zA-Z0-9][a-zA-Z0-9_-]*)*\\.[a-z0-9]{3,4}$")

    fun validateJson(rawJson: String): ThemeManifestValidationResult {
        if (rawJson.encodeToByteArray().size > MAX_MANIFEST_BYTES) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Manifest exceeds $MAX_MANIFEST_BYTES bytes",
            )
        }
        val manifest = runCatching {
            ConfigMigration.strictJson.decodeFromString(ThemeManifest.serializer(), rawJson)
        }.getOrElse {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Malformed theme manifest JSON",
            )
        }
        return validate(manifest)
    }

    fun validate(manifest: ThemeManifest): ThemeManifestValidationResult {
        if (!REMOTE_CATALOG_ENABLED && !manifest.remoteCatalogUrl.isNullOrBlank()) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_REMOTE_DISABLED,
                "Remote theme catalog server is disabled",
            )
        }
        if (manifest.schemaVersion != 1 || manifest.versionCode <= 0) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Unsupported schemaVersion or versionCode",
            )
        }
        if (!ID_REGEX.matches(manifest.id) ||
            manifest.displayName.isBlank() ||
            manifest.displayName.length > 64 ||
            manifest.displayName.any(Char::isISOControl)
        ) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Invalid theme id or displayName",
            )
        }
        if (manifest.tokens.size > MAX_TOKENS) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_MANIFEST_INVALID,
                "Too many tokens (max $MAX_TOKENS)",
            )
        }
        for ((key, value) in manifest.tokens) {
            if (!TOKEN_KEY_REGEX.matches(key) || !HEX_COLOR_REGEX.matches(value)) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_MANIFEST_INVALID,
                    "Invalid token entry",
                )
            }
        }
        if (manifest.assets.size > MAX_ASSETS) {
            return ThemeManifestValidationResult.Invalid(
                ErrorCode.THEME_ASSET_REJECTED,
                "Too many theme assets (max $MAX_ASSETS)",
            )
        }
        val seenPaths = mutableSetOf<String>()
        for (asset in manifest.assets) {
            if (asset.path.length > 100 || asset.path.contains("..") || asset.path.startsWith("/") || !SAFE_ASSET_PATH_REGEX.matches(asset.path)) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_ZIP_SLIP,
                    "Unsafe theme asset path",
                )
            }
            if (!seenPaths.add(asset.path.lowercase(Locale.ROOT))) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_ASSET_REJECTED,
                    "Duplicate theme asset path",
                )
            }
            val ext = asset.path.substringAfterLast('.', "").lowercase(Locale.ROOT)
            if (ext !in asset.kind.extensions) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_ASSET_REJECTED,
                    "Asset extension does not match allowlisted kind",
                )
            }
            if (asset.sizeBytes <= 0L || asset.sizeBytes > asset.kind.maxBytes.toLong()) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_ASSET_REJECTED,
                    "Asset size out of bounds",
                )
            }
            if (!SHA256_REGEX.matches(asset.sha256)) {
                return ThemeManifestValidationResult.Invalid(
                    ErrorCode.THEME_ASSET_REJECTED,
                    "Asset SHA-256 must be lowercase 64-char hex",
                )
            }
        }
        return ThemeManifestValidationResult.Valid(manifest)
    }
}
