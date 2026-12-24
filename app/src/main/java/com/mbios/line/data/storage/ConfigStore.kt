package com.mbios.line.data.storage

import android.content.Context
import com.mbios.line.core.ErrorCodes
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File

/**
 * Persists the authoritative ConfigSchema JSON in app-private storage (served by ConfigProvider).
 * Also keeps draft/applied separation so ConfigDiff works accurately across restarts.
 */
class ConfigStore(private val context: Context) {
    private val appliedFile = File(context.filesDir, "applied_config.json")
    private val draftFile = File(context.filesDir, "draft_config.json")

    @Synchronized
    fun readApplied(): ConfigSchema = readFrom(appliedFile)

    @Synchronized
    fun readAppliedJson(): String = ConfigSchema.encode(readApplied())

    @Synchronized
    fun writeApplied(config: ConfigSchema) {
        val encoded = ConfigSchema.encode(config.normalized())
        atomicWrite(appliedFile, encoded)
    }

    @Synchronized
    fun readDraft(): ConfigSchema =
        if (draftFile.exists()) readFrom(draftFile) else readApplied()

    @Synchronized
    fun writeDraft(config: ConfigSchema) {
        val encoded = ConfigSchema.encode(config.normalized())
        atomicWrite(draftFile, encoded)
    }

    @Synchronized
    fun saveRawValidated(rawJson: String): Result<ConfigSchema> = runCatching {
        val parsedElement = ConfigSchema.jsonCodec.parseToJsonElement(rawJson).jsonObject
        val schemaVersion = parsedElement["schemaVersion"]?.jsonPrimitive?.intOrNull
            ?: ConfigSchema.CURRENT_SCHEMA_VERSION
        val migrated = if (schemaVersion < ConfigSchema.CURRENT_SCHEMA_VERSION) {
            ConfigSchema.migrate(parsedElement, schemaVersion)
        } else {
            parsedElement
        }
        val decoded = ConfigSchema.decode(migrated.toString())
        writeApplied(decoded)
        decoded
    }.onFailure { err ->
        AppLog.e(
            tag = LogTag.CONFIG,
            message = "failed to parse/validate incoming config JSON",
            throwable = err,
            code = ErrorCodes.CONFIG_PARSE_ERROR,
        )
    }

    private fun readFrom(file: File): ConfigSchema {
        if (!file.exists()) return ConfigSchema.default()
        val raw = runCatching { file.readText(Charsets.UTF_8) }.getOrNull().orEmpty()
        if (raw.isBlank()) return ConfigSchema.default()
        return runCatching {
            val obj = ConfigSchema.jsonCodec.parseToJsonElement(raw).jsonObject
            val version = obj["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
            val migrated = if (version != ConfigSchema.CURRENT_SCHEMA_VERSION) {
                ConfigSchema.migrate(obj, version)
            } else {
                obj
            }
            ConfigSchema.decode(migrated.toString())
        }.getOrElse { err ->
            AppLog.e(
                tag = LogTag.CONFIG,
                message = "config read failed, falling back to default",
                throwable = err,
                code = ErrorCodes.CONFIG_PARSE_ERROR,
            )
            ConfigSchema.default()
        }
    }

    private fun atomicWrite(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
