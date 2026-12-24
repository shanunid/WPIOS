package com.mbios.line.xposed

data class HookHealthSnapshot(
    val active: Int = 0,
    val unsupported: Int = 0,
    val skipped: Int = 0,
    val errors: Int = 0,
    val intercepted: Long = 0L,
    val apiVersion: Int = 0,
    val configRevision: Long = 0L,
    val rawSummary: String = "",
) {
    val totalReported: Int get() = active + unsupported + skipped + errors
}

/**
 * Parses compact hook telemetry strings reported by WpiosXposedEntry back to the controller UI.
 */
object HookHealthParser {
    private val TOKEN_RE = Regex("""([a-zA-Z]+)=([0-9]+)""")

    fun parse(reason: String?): HookHealthSnapshot {
        if (reason.isNullOrBlank()) return HookHealthSnapshot()
        val map = mutableMapOf<String, Long>()
        TOKEN_RE.findAll(reason).forEach { match ->
            val key = match.groupValues[1].lowercase()
            val value = match.groupValues[2].toLongOrNull() ?: return@forEach
            map[key] = value
        }
        if (map.isEmpty()) return HookHealthSnapshot(rawSummary = reason)
        return HookHealthSnapshot(
            active = (map["active"] ?: 0L).toInt(),
            unsupported = (map["unsupported"] ?: 0L).toInt(),
            skipped = (map["skipped"] ?: 0L).toInt(),
            errors = (map["errors"] ?: 0L).toInt(),
            intercepted = map["intercepted"] ?: map["blocked"] ?: 0L,
            apiVersion = (map["api"] ?: 0L).toInt(),
            configRevision = map["rev"] ?: 0L,
            rawSummary = reason,
        )
    }
}
