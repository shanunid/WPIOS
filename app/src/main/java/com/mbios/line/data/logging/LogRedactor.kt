package com.mbios.line.data.logging

/**
 * Redacts secrets, credentials, media paths, message bodies, and raw config assignments
 * before any entry enters AppLog memory or disk storage.
 * Package names, versions, correlation IDs, error codes, and "key: old -> new" diffs are preserved.
 */
object LogRedactor {
    const val PLACEHOLDER = "<REDACTED>"

    private val SECRET_VALUE_KEYS = setOf(
        "password", "passwd", "pwd", "pin", "pattern", "secret", "token", "apikey",
        "api_key", "keypass", "storepass", "credential", "recovery", "recoveryanswer",
        "recoveryquestion", "wallpaper", "wallpaperpath", "message", "messagebody",
        "replytext", "replytemplate", "phonenumber", "phone", "contact", "contactname",
        "biometric", "salt", "hash",
    )

    private val CONFIG_DIFF_LINE = Regex(
        """^[a-zA-Z0-9_.]+\s*:\s*[^={}\[\]\n]+\s*(?:→|->)\s*[^={}\[\]\n]+$"""
    )

    private val JSON_BLOCK = Regex("""\{[^{}]*(?:\{[^{}]*\}[^{}]*)*\}""")
    private val ASSIGNMENT_PATTERN = Regex("""([A-Za-z_][A-Za-z0-9_.]*)\s*=\s*("[^"]*"|'[^']*'|[^\s,;}\]]+)""")
    private val COLON_SECRET_PATTERN = Regex("""(?i)\b(password|passwd|pin|pattern|secret|token|credential|recovery|recoveryAnswer|wallpaper|wallpaperPath|messageBody|replyText|phone|contact)\s*[:]\s*("[^"]*"|'[^']*'|[^\s,;}\]]+)""")
    private val SECRET_PROSE_PATTERN = Regex("""(?i)\b(secret|pin|pattern|password|token)\s+([^\s,;]+)""")
    private val WALLPAPER_PATH_PATTERN = Regex("""(?:/data/|/storage/|content://)[^\s,;]*wallpaper[^\s,;]*""", RegexOption.IGNORE_CASE)

    private val SAFE_ASSIGNMENT_KEYS = setOf(
        "installed", "expected", "method", "code", "durationms", "duration_ms", "duration",
        "exitcode", "exit_code", "op", "operation", "state", "count", "changed", "fields",
        "version", "schemaversion", "schema_version", "from", "to", "channel", "pkg",
        "package", "target", "module", "hotreload", "step", "decision", "correlationid",
        "attempt", "attempts", "size", "bytes", "ok", "status", "reason", "level",
    )

    fun redact(raw: String): String {
        if (raw.isEmpty()) return raw
        val trimmed = raw.trim()
        if (CONFIG_DIFF_LINE.matches(trimmed) && !containsSecretKey(trimmed)) {
            return raw
        }

        var result = WALLPAPER_PATH_PATTERN.replace(raw, PLACEHOLDER)
        result = JSON_BLOCK.replace(result, PLACEHOLDER)
        result = COLON_SECRET_PATTERN.replace(result) { match ->
            "${match.groupValues[1]}: $PLACEHOLDER"
        }
        result = ASSIGNMENT_PATTERN.replace(result) { match ->
            val key = match.groupValues[1]
            val lowerKey = key.lowercase()
            when {
                lowerKey in SAFE_ASSIGNMENT_KEYS -> match.value
                lowerKey in SECRET_VALUE_KEYS -> "$key=$PLACEHOLDER"
                looksLikeConfigValueKey(key) -> "$key=$PLACEHOLDER"
                else -> "$key=$PLACEHOLDER"
            }
        }
        result = SECRET_PROSE_PATTERN.replace(result) { match ->
            val label = match.groupValues[1]
            val value = match.groupValues[2]
            if (value == PLACEHOLDER || value.startsWith(PLACEHOLDER)) {
                match.value
            } else {
                "$label $PLACEHOLDER"
            }
        }
        return result
    }

    private fun containsSecretKey(text: String): Boolean {
        val prefix = text.substringBefore(':').lowercase()
        return SECRET_VALUE_KEYS.any { secret -> prefix.contains(secret) }
    }

    private fun looksLikeConfigValueKey(key: String): Boolean {
        val lower = key.lowercase()
        return lower.startsWith("hide") ||
            lower.startsWith("anti") ||
            lower.startsWith("disable") ||
            lower.startsWith("enable") ||
            lower.startsWith("master") ||
            lower.startsWith("auto") ||
            lower.contains("tick") ||
            lower.contains("blur") ||
            lower.contains("lock") ||
            lower.contains("theme") ||
            lower.contains("status")
    }

    fun formatThrowable(throwable: Throwable?): String? {
        if (throwable == null) return null
        val lines = throwable.stackTraceToString()
            .lineSequence()
            .take(8)
            .map(::redact)
            .toList()
        return lines.joinToString("\n").takeIf { it.isNotBlank() }
    }
}
