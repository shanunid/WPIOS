package com.mbios.line.data.logging

import android.os.Build
import android.util.Log
import com.mbios.line.BuildConfig
import com.mbios.line.core.BuildMetadata
import com.mbios.line.core.TargetVersion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class LogTag {
    CHANNEL,
    ROOT,
    VERSION,
    SIGNATURE,
    CONFIG,
    BOOT,
    UI,
    APPLY,
}

enum class LogLevel(val priority: Int) {
    VERBOSE(0),
    DEBUG(1),
    INFO(2),
    WARN(3),
    ERROR(4),
}

@Serializable
data class LogEntry(
    val timestamp: Long,
    val level: LogLevel,
    val tag: LogTag,
    val message: String,
    val code: String? = null,
    val correlationId: String? = null,
    val throwableSummary: String? = null,
) {
    fun formatForClipboard(nowMillis: Long = System.currentTimeMillis()): String {
        val ts = formatTimestamp(timestamp, nowMillis)
        val codePart = code?.let { " [$it]" }.orEmpty()
        val corrPart = correlationId?.let { " [$it]" }.orEmpty()
        return "[$ts] [${level.name}] [${tag.name}]$codePart$corrPart $message"
    }

    companion object {
        private val TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS", Locale.US)
        private val DATE_TIME_FMT = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss.SSS", Locale.US)

        fun formatTimestamp(timestamp: Long, nowMillis: Long = System.currentTimeMillis()): String {
            val zone = ZoneId.systemDefault()
            val entryDt = Instant.ofEpochMilli(timestamp).atZone(zone)
            val nowDate = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
            return if (entryDt.toLocalDate() == nowDate) {
                entryDt.format(TIME_FMT)
            } else {
                entryDt.format(DATE_TIME_FMT)
            }
        }
    }
}

object AppLog {
    const val MAX_RING_ENTRIES = 500
    const val FLUSH_ENTRY_THRESHOLD = 20
    const val FLUSH_INTERVAL_MS = 5_000L
    const val ROTATION_BYTES = 512L * 1024L
    const val LOG_DIR_NAME = "logs"
    const val LOG_FILE_NAME = "app.log.jsonl"
    const val ROTATED_FILE_NAME = "app.log.jsonl.1"

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val lock = Any()
    private val buffer = ArrayDeque<LogEntry>(MAX_RING_ENTRIES)
    private val pendingDisk = mutableListOf<LogEntry>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var logDir: File? = null

    @Volatile
    private var minLevel: LogLevel = if (BuildConfig.DEBUG) LogLevel.VERBOSE else LogLevel.INFO

    @Volatile
    private var logcatErrorHook: ((String, String, Throwable?) -> Unit)? = if (BuildConfig.DEBUG) {
        { tag, message, throwable ->
            runCatching { Log.e(tag, message, throwable) }
        }
    } else {
        null
    }

    @Volatile
    private var periodicFlushStarted = false

    private val _entries = MutableStateFlow<List<LogEntry>>(emptyList())
    val entries: StateFlow<List<LogEntry>> = _entries.asStateFlow()

    private val _warnErrorCount = MutableStateFlow(0)
    val warnErrorCount: StateFlow<Int> = _warnErrorCount.asStateFlow()

    private val _errorCount = MutableStateFlow(0)
    val errorCount: StateFlow<Int> = _errorCount.asStateFlow()

    fun init(filesDir: File, debugOverride: Boolean? = null) {
        val dir = File(filesDir, LOG_DIR_NAME).apply { mkdirs() }
        logDir = dir
        val isDebug = debugOverride ?: BuildConfig.DEBUG
        minLevel = if (isDebug) LogLevel.VERBOSE else LogLevel.INFO
        if (!periodicFlushStarted) {
            periodicFlushStarted = true
            scope.launch {
                while (true) {
                    delay(FLUSH_INTERVAL_MS)
                    flushNow()
                }
            }
        }
    }

    fun configureForTest(
        directory: File?,
        minimumLevel: LogLevel = LogLevel.VERBOSE,
        logcatHook: ((String, String, Throwable?) -> Unit)? = null,
    ) {
        synchronized(lock) {
            buffer.clear()
            pendingDisk.clear()
            logDir = directory?.apply { mkdirs() }
            minLevel = minimumLevel
            logcatErrorHook = logcatHook
            publishStateLocked()
        }
    }

    fun loadHistory() {
        val dir = logDir ?: return
        val active = File(dir, LOG_FILE_NAME)
        val rotated = File(dir, ROTATED_FILE_NAME)
        val loaded = mutableListOf<LogEntry>()
        listOf(rotated, active).filter(File::exists).forEach { file ->
            runCatching {
                file.forEachLine { line ->
                    val trimmed = line.trim()
                    if (trimmed.isNotEmpty()) {
                        runCatching { json.decodeFromString<LogEntry>(trimmed) }
                            .getOrNull()
                            ?.let(loaded::add)
                    }
                }
            }
        }
        synchronized(lock) {
            buffer.clear()
            loaded.takeLast(MAX_RING_ENTRIES).forEach { buffer.addLast(it) }
            publishStateLocked()
        }
    }

    fun d(
        tag: LogTag,
        message: String,
        throwable: Throwable? = null,
        code: String? = null,
        correlationId: String? = null,
    ) = record(LogLevel.DEBUG, tag, message, code, correlationId, throwable)

    fun i(
        tag: LogTag,
        message: String,
        throwable: Throwable? = null,
        code: String? = null,
        correlationId: String? = null,
    ) = record(LogLevel.INFO, tag, message, code, correlationId, throwable)

    fun w(
        tag: LogTag,
        message: String,
        throwable: Throwable? = null,
        code: String? = null,
        correlationId: String? = null,
    ) = record(LogLevel.WARN, tag, message, code, correlationId, throwable)

    fun e(
        tag: LogTag,
        message: String,
        throwable: Throwable? = null,
        code: String? = null,
        correlationId: String? = null,
        moduleReason: String? = null,
    ) = record(LogLevel.ERROR, tag, message, code, correlationId, throwable, moduleReason)

    private fun record(
        level: LogLevel,
        tag: LogTag,
        rawMessage: String,
        code: String?,
        correlationId: String?,
        throwable: Throwable?,
        moduleReason: String? = null,
    ) {
        if (level.priority < minLevel.priority) return
        val cleanMessage = LogRedactor.redact(rawMessage)
        val summary = LogRedactor.formatThrowable(throwable)
            ?: moduleReason?.let(LogRedactor::redact)?.takeIf { it.isNotBlank() }

        val entry = LogEntry(
            timestamp = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = cleanMessage,
            code = code,
            correlationId = correlationId,
            throwableSummary = summary,
        )

        val shouldFlush: Boolean
        synchronized(lock) {
            if (buffer.size >= MAX_RING_ENTRIES) {
                buffer.removeFirst()
            }
            buffer.addLast(entry)
            pendingDisk.add(entry)
            shouldFlush = pendingDisk.size >= FLUSH_ENTRY_THRESHOLD
            publishStateLocked()
        }

        if (level == LogLevel.ERROR) {
            logcatErrorHook?.invoke(tag.name, cleanMessage, throwable)
        }

        if (shouldFlush) {
            scope.launch { flushNow() }
        }
    }

    fun flushNow() {
        val dir = logDir ?: return
        val toWrite: List<LogEntry>
        synchronized(lock) {
            if (pendingDisk.isEmpty()) return
            toWrite = pendingDisk.toList()
            pendingDisk.clear()
        }

        runCatching {
            dir.mkdirs()
            val active = File(dir, LOG_FILE_NAME)
            val rotated = File(dir, ROTATED_FILE_NAME)
            val lines = toWrite.joinToString("\n", postfix = "\n") { json.encodeToString(it) }
            val incomingBytes = lines.toByteArray(Charsets.UTF_8).size.toLong()
            if (active.exists() && active.length() + incomingBytes > ROTATION_BYTES) {
                if (rotated.exists()) rotated.delete()
                active.renameTo(rotated)
            }
            active.appendText(lines, Charsets.UTF_8)
        }
    }

    fun clearAll() {
        synchronized(lock) {
            buffer.clear()
            pendingDisk.clear()
            publishStateLocked()
        }
        val dir = logDir ?: return
        runCatching {
            File(dir, LOG_FILE_NAME).writeText("", Charsets.UTF_8)
            File(dir, ROTATED_FILE_NAME).delete()
        }
    }

    fun snapshot(): List<LogEntry> = synchronized(lock) { buffer.toList() }

    fun serializedBufferForTest(): String =
        snapshot().joinToString("\n") { json.encodeToString(it) }

    fun exportFiltered(
        filesDir: File,
        filteredEntries: List<LogEntry>,
        targetInstalledVersion: String?,
        modulePackage: String,
        moduleInstalledVersion: String?,
    ): File {
        flushNow()
        val dir = File(filesDir, LOG_DIR_NAME).apply { mkdirs() }
        val ts = Instant.now().atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss", Locale.US))
        val outFile = File(dir, "export-$ts.jsonl")
        val header = buildJsonObject {
            put("meta", true)
            put("appVersion", BuildMetadata.versionName)
            put("buildType", BuildMetadata.buildType)
            put("deviceModel", Build.MODEL.orEmpty())
            put("androidRelease", Build.VERSION.RELEASE.orEmpty())
            put("targetPackage", TargetVersion.TARGET_PACKAGE)
            put("targetVersion", targetInstalledVersion ?: "unknown")
            put("modulePackage", modulePackage)
            put("moduleVersion", moduleInstalledVersion ?: "unknown")
        }.toString() + "\n"
        val body = filteredEntries.joinToString("\n") { json.encodeToString(it) }
        outFile.writeText(header + body + if (body.isEmpty()) "" else "\n", Charsets.UTF_8)
        return outFile
    }

    private fun publishStateLocked() {
        val newestFirst = buffer.toList().asReversed()
        _entries.value = newestFirst
        _warnErrorCount.value = newestFirst.count { it.level == LogLevel.WARN || it.level == LogLevel.ERROR }
        _errorCount.value = newestFirst.count { it.level == LogLevel.ERROR }
    }
}
