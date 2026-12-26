package com.mbios.line.contract

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull

sealed interface MigrationResult {
    data class Success(val config: WpiosConfig, val migratedFromVersion: Int) : MigrationResult
    data class Failure(val code: ErrorCode, val reason: String) : MigrationResult
}

/**
 * Explicit schema migration pipeline (0 -> 1). Rejects negative or unknown future versions
 * rather than silently dropping fields or guessing semantics.
 */
object ConfigMigration {
    // kotlinx-serialization 1.9.0 does not yet provide JsonBuilder.exceptionsWithDebugInfo
    // (introduced in 1.11.0 / Kotlin 2.3.20); callers catch all parse errors and emit fixed
    // payload-free messages so raw JSON input never leaks into logs or UI.
    internal val strictJson: Json = Json {
        ignoreUnknownKeys = false
        encodeDefaults = true
        explicitNulls = false
    }

    fun encodeCanonical(config: WpiosConfig): String =
        strictJson.encodeToString(WpiosConfig.serializer(), config.canonicalized())

    fun migrateFromJson(rawJson: String): MigrationResult {
        if (rawJson.encodeToByteArray().size > ConfigSnapshotContract.MAX_SNAPSHOT_BYTES) {
            return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_OVERSIZED,
                "Config JSON exceeds ${ConfigSnapshotContract.MAX_SNAPSHOT_BYTES} bytes",
            )
        }
        val element = runCatching { strictJson.parseToJsonElement(rawJson) }.getOrElse {
            return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Malformed config JSON",
            )
        }
        val obj = element as? JsonObject
            ?: return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Config JSON root must be an object",
            )
        val versionElement = obj["schemaVersion"]
        val version = if (versionElement == null) {
            0
        } else {
            val primitive = versionElement as? JsonPrimitive
            if (primitive == null || primitive.isString) {
                return MigrationResult.Failure(
                    ErrorCode.SNAPSHOT_PARSE_ERROR,
                    "schemaVersion must be a JSON integer",
                )
            }
            primitive.intOrNull ?: return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "schemaVersion must be a JSON integer",
            )
        }
        return when (version) {
            0 -> migrateV0ToV1(obj)
            WpiosConfig.CURRENT_SCHEMA_VERSION -> {
                val decoded = runCatching {
                    strictJson.decodeFromString(WpiosConfig.serializer(), rawJson)
                }.getOrElse {
                    return MigrationResult.Failure(
                        ErrorCode.SNAPSHOT_PARSE_ERROR,
                        "Config v1 decode failed",
                    )
                }
                val canonical = decoded.canonicalized()
                val issues = canonical.validate()
                if (issues.isNotEmpty()) {
                    MigrationResult.Failure(issues.first().code, issues.first().message)
                } else {
                    MigrationResult.Success(canonical, migratedFromVersion = 1)
                }
            }
            else -> MigrationResult.Failure(
                ErrorCode.SNAPSHOT_SCHEMA_UNSUPPORTED,
                "Unsupported schemaVersion=$version",
            )
        }
    }

    /**
     * Migrates minimal v0 payloads (e.g., masterEnabled toggle only) to canonical v1 defaults
     * while forcing all high-risk flags OFF and rejecting unknown secrets.
     */
    private fun migrateV0ToV1(obj: JsonObject): MigrationResult {
        val allowedLegacyKeys = setOf("schemaVersion", "masterEnabled")
        val disallowed = obj.keys - allowedLegacyKeys
        if (disallowed.isNotEmpty()) {
            return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Unsupported legacy v0 fields present",
            )
        }
        val masterElement = obj["masterEnabled"]
        val master = if (masterElement == null) {
            false
        } else {
            val primitive = masterElement as? JsonPrimitive
            if (primitive == null || primitive.isString) {
                return MigrationResult.Failure(
                    ErrorCode.SNAPSHOT_PARSE_ERROR,
                    "Legacy masterEnabled must be a JSON boolean",
                )
            }
            primitive.booleanOrNull ?: return MigrationResult.Failure(
                ErrorCode.SNAPSHOT_PARSE_ERROR,
                "Legacy masterEnabled must be a JSON boolean",
            )
        }
        val migrated = WpiosConfig.default().copy(
            schemaVersion = WpiosConfig.CURRENT_SCHEMA_VERSION,
            masterEnabled = master,
        ).canonicalized()
        return MigrationResult.Success(migrated, migratedFromVersion = 0)
    }
}
