package com.mbios.line.data.log

import com.mbios.line.contract.Redaction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class DiagLogLevel {
    INFO,
    WARN,
    ERROR,
}

@Serializable
data class RedactedLogEntry(
    val timestampEpochMs: Long,
    val level: DiagLogLevel,
    val category: String,
    val code: String? = null,
    val message: String,
)

/**
 * Bounded local-only diagnostic ring buffer (zero outbound telemetry).
 * Every message, category, and code passes through [Redaction.redact] on write AND export.
 */
class RedactedLogStore(
    private val maxEntries: Int = DEFAULT_MAX_ENTRIES,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val buffer = ArrayDeque<RedactedLogEntry>(maxEntries)
    private val _entries = MutableStateFlow<List<RedactedLogEntry>>(emptyList())
    val entries: StateFlow<List<RedactedLogEntry>> = _entries.asStateFlow()

    private val json = Json {
        encodeDefaults = true
        explicitNulls = false
    }

    @Synchronized
    fun record(
        level: DiagLogLevel,
        category: String,
        message: String,
        code: String? = null,
    ) {
        val safeEntry = RedactedLogEntry(
            timestampEpochMs = clockMs(),
            level = level,
            category = Redaction.redact(category).take(MAX_CATEGORY_LEN),
            code = code?.let { Redaction.redact(it).take(MAX_CODE_LEN) },
            message = Redaction.redact(message),
        )
        if (buffer.size >= maxEntries) {
            buffer.removeFirst()
        }
        buffer.addLast(safeEntry)
        _entries.value = buffer.toList().asReversed()
    }

    @Synchronized
    fun clear() {
        buffer.clear()
        _entries.value = emptyList()
    }

    @Synchronized
    fun exportJsonl(): String = buffer.joinToString(separator = "\n") { entry ->
        val reRedacted = entry.copy(
            category = Redaction.redact(entry.category),
            code = entry.code?.let { Redaction.redact(it) },
            message = Redaction.redact(entry.message),
        )
        json.encodeToString(RedactedLogEntry.serializer(), reRedacted)
    }

    companion object {
        const val DEFAULT_MAX_ENTRIES: Int = 250
        private const val MAX_CATEGORY_LEN: Int = 40
        private const val MAX_CODE_LEN: Int = 64
    }
}
