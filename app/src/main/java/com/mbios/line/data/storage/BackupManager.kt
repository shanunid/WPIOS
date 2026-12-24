package com.mbios.line.data.storage

import android.content.Context
import android.net.Uri
import com.mbios.line.core.ErrorCodes
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.ConfigSchema
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class BackupManager(private val context: Context) {
    fun exportToScopedStorage(config: ConfigSchema): Result<File> = runCatching {
        val dir = File(context.filesDir, "backups").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val file = File(dir, "wpios-config-v${config.schemaVersion}-$stamp.json")
        file.writeText(ConfigSchema.encode(config.normalized()), Charsets.UTF_8)
        AppLog.i(LogTag.CONFIG, "backup exported schemaVersion=${config.schemaVersion} bytes=${file.length()}")
        file
    }

    fun exportToUri(uri: Uri, config: ConfigSchema): Result<Unit> = runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(ConfigSchema.encode(config.normalized()).toByteArray(Charsets.UTF_8))
        } ?: error("Output stream unavailable")
        AppLog.i(LogTag.CONFIG, "backup exported via SAF schemaVersion=${config.schemaVersion}")
    }

    fun importFromUri(uri: Uri): Result<ConfigSchema> = runCatching {
        val raw = context.contentResolver.openInputStream(uri)?.use { input ->
            input.bufferedReader(Charsets.UTF_8).readText()
        } ?: error("Input stream unavailable")
        parseAndMigrate(raw)
    }.onFailure { err ->
        AppLog.e(
            tag = LogTag.CONFIG,
            message = "backup import failed",
            throwable = err,
            code = ErrorCodes.CONFIG_PARSE_ERROR,
        )
    }

    fun listLocalBackups(): List<File> =
        File(context.filesDir, "backups")
            .takeIf(File::exists)
            ?.listFiles { file -> file.extension.equals("json", ignoreCase = true) }
            ?.sortedByDescending(File::lastModified)
            ?: emptyList()

    fun parseAndMigrate(rawJson: String): ConfigSchema {
        val obj = ConfigSchema.jsonCodec.parseToJsonElement(rawJson).jsonObject
        val version = obj["schemaVersion"]?.jsonPrimitive?.intOrNull ?: 1
        val migrated = if (version != ConfigSchema.CURRENT_SCHEMA_VERSION) {
            ConfigSchema.migrate(obj, version)
        } else {
            obj
        }
        return ConfigSchema.decode(migrated.toString())
    }
}
