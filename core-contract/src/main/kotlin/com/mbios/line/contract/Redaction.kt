package com.mbios.line.contract

/**
 * Shared PII and secret redaction utility used by both :hook-engine and :app.
 * Prevents JIDs, phone numbers, content URIs, and auth tokens from entering logs or ACK details.
 */
object Redaction {
    private const val MAX_OUTPUT_LENGTH = 512

    private val JID_REGEX = Regex("(?i)[A-Za-z0-9._+-]+@(?:s\\.whatsapp\\.net|g\\.us|lid|broadcast|newsletter)")
    private val CONTENT_URI_REGEX = Regex("(?i)(content|file)://[^\\s\"'\\]\\)]+")
    private val PHONE_REGEX = Regex("(?<!\\w)\\+?\\d[\\d\\s-]{6,18}\\d(?!\\w)")
    private val SECRET_KV_REGEX = Regex(
        """(?i)(["']?(?:token|secret|password|pin|passcode|recovery|auth|nonce|apikey|api_key)["']?\s*[=:]\s*)(?:"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[^\s,;}"']+)"""
    )

    fun redact(input: String?): String {
        if (input.isNullOrEmpty()) return ""
        var out = input
        out = JID_REGEX.replace(out, "[JID]")
        out = CONTENT_URI_REGEX.replace(out) { match -> "${match.groupValues[1].lowercase(java.util.Locale.ROOT)}://[REDACTED]" }
        out = SECRET_KV_REGEX.replace(out) { match -> "${match.groupValues[1]}[REDACTED]" }
        out = PHONE_REGEX.replace(out) { match ->
            val digits = match.value.count { it.isDigit() }
            if (digits >= 7) "[PHONE]" else match.value
        }
        return if (out.length > MAX_OUTPUT_LENGTH) {
            out.substring(0, MAX_OUTPUT_LENGTH) + "...[TRUNC]"
        } else {
            out
        }
    }
}
