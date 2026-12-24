package com.mbios.line.xposed

/**
 * Pure-Kotlin matcher locating edited-message badge tokens inside short WhatsApp
 * metadata TextViews (e.g. "Diedit 20.24", "• Edited", "editado") without matching
 * unrelated words like "credited".
 */
object EditedBadgeMatcher {
    val TOKENS: List<String> = listOf(
        "edited",
        "diedit",
        "editado",
        "تم التعديل",
        "संपादित",
    )

    private val WORD_CHAR_RANGE_MAX_LEN = 36

    data class TokenMatch(val start: Int, val end: Int, val token: String)

    fun findMatch(raw: CharSequence?): TokenMatch? {
        if (raw == null) return null
        val len = raw.length
        if (len < 4 || len > WORD_CHAR_RANGE_MAX_LEN) return null
        val text = raw.toString()
        val lower = text.lowercase()
        for (token in TOKENS) {
            var from = 0
            while (from <= lower.length - token.length) {
                val idx = lower.indexOf(token, from)
                if (idx < 0) break
                val end = idx + token.length
                val leftOk = idx == 0 || !isWordChar(lower[idx - 1])
                val rightOk = end == lower.length || !isWordChar(lower[end])
                if (leftOk && rightOk) {
                    return TokenMatch(start = idx, end = end, token = token)
                }
                from = idx + 1
            }
        }
        return null
    }

    private fun isWordChar(ch: Char): Boolean = ch.isLetterOrDigit() || ch == '_'
}
