package com.mbios.line.automation

import java.net.URLEncoder

enum class PhoneValidationError {
    EMPTY,
    INVALID_CHARACTERS,
    TOO_SHORT,
    TOO_LONG,
    EMERGENCY_OR_SHORT_CODE,
}

sealed interface E164Result {
    data class Valid(
        val e164: String,
        val digitsOnly: String,
        val waMeUrl: String,
        val premiumOrTollFreeWarning: Boolean,
        val workProfileFallbackRecommended: Boolean,
    ) : E164Result

    data class Invalid(val error: PhoneValidationError, val reason: String) : E164Result
}

/**
 * E.164 normalization and official wa.me intent URL builder for #21 Unsaved number
 * and #22 Message to self.
 */
object E164Normalizer {
    private const val MIN_E164_DIGITS = 7
    private const val MAX_E164_DIGITS = 15
    private const val MAX_PREFILL_TEXT_LENGTH = 1_024

    private val EMERGENCY_CODES = setOf("110", "112", "118", "119", "122", "911", "999", "000", "100", "101", "102")
    private val PREMIUM_OR_TOLL_FREE_PREFIXES = listOf(
        "1900", "1800", "1888", "1877", "1866", "1855", "1844", "1833",
        "62800", "62809",
        "4490", "4491", "4498", "44800",
    )

    fun normalizeAndBuildUrl(
        rawInput: String,
        defaultCountryCode: String = "62",
        prefillText: String? = null,
        hasWorkProfile: Boolean = false,
    ): E164Result {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return E164Result.Invalid(PhoneValidationError.EMPTY, "Phone number is empty")
        }
        // Reject letters or unexpected URI/scheme characters early.
        if (trimmed.any { !isDecimalDigit(it) && it != '+' && it != ' ' && it != '-' && it != '(' && it != ')' && it != '.' }) {
            return E164Result.Invalid(PhoneValidationError.INVALID_CHARACTERS, "Unsupported characters in phone number")
        }
        val plusCount = trimmed.count { it == '+' }
        if (plusCount > 1 || (plusCount == 1 && !trimmed.startsWith('+'))) {
            return E164Result.Invalid(PhoneValidationError.INVALID_CHARACTERS, "Misplaced '+' sign")
        }

        // Normalize Unicode decimal digits (e.g. Arabic-Indic/Devanagari) to ASCII '0'..'9'
        // so emergency checks, trunk stripping, and wa.me URLs work uniformly across all 5 locales.
        var digits = toAsciiDigits(trimmed)
        if (digits.isEmpty()) {
            return E164Result.Invalid(PhoneValidationError.EMPTY, "No digits in phone number")
        }
        if (digits in EMERGENCY_CODES) {
            return E164Result.Invalid(
                PhoneValidationError.EMERGENCY_OR_SHORT_CODE,
                "Emergency or short service codes cannot be messaged via WhatsApp",
            )
        }

        val cleanCc = toAsciiDigits(defaultCountryCode).takeIf { it.isNotEmpty() && !it.startsWith("0") }.orEmpty()
        digits = when {
            trimmed.startsWith("+") -> digits
            digits.startsWith("00") && digits.length > 2 -> digits.substring(2)
            digits.startsWith("0") && cleanCc.isNotEmpty() -> cleanCc + digits.substring(1)
            else -> digits
        }

        if (digits in EMERGENCY_CODES) {
            return E164Result.Invalid(
                PhoneValidationError.EMERGENCY_OR_SHORT_CODE,
                "Emergency or short service codes cannot be messaged via WhatsApp",
            )
        }
        if (digits.length < MIN_E164_DIGITS) {
            return E164Result.Invalid(PhoneValidationError.TOO_SHORT, "Phone number has fewer than $MIN_E164_DIGITS digits")
        }
        if (digits.length > MAX_E164_DIGITS) {
            return E164Result.Invalid(PhoneValidationError.TOO_LONG, "Phone number exceeds E.164 max $MAX_E164_DIGITS digits")
        }
        if (digits.startsWith("0")) {
            return E164Result.Invalid(PhoneValidationError.INVALID_CHARACTERS, "Country calling code cannot start with 0")
        }

        val warning = PREMIUM_OR_TOLL_FREE_PREFIXES.any { digits.startsWith(it) }
        val baseUrl = "https://wa.me/$digits"
        val url = if (!prefillText.isNullOrEmpty()) {
            val safeText = truncateCodePoints(prefillText, MAX_PREFILL_TEXT_LENGTH)
            val encoded = URLEncoder.encode(safeText, Charsets.UTF_8.name()).replace("+", "%20")
            "$baseUrl?text=$encoded"
        } else {
            baseUrl
        }
        return E164Result.Valid(
            e164 = "+$digits",
            digitsOnly = digits,
            waMeUrl = url,
            premiumOrTollFreeWarning = warning,
            workProfileFallbackRecommended = hasWorkProfile,
        )
    }

    private fun isDecimalDigit(ch: Char): Boolean = Character.digit(ch, 10) in 0..9

    private fun toAsciiDigits(raw: String): String {
        val sb = StringBuilder(raw.length)
        for (ch in raw) {
            val d = Character.digit(ch, 10)
            if (d in 0..9) sb.append(('0'.code + d).toChar())
        }
        return sb.toString()
    }

    private fun truncateCodePoints(text: String, maxCodePoints: Int): String =
        if (text.codePointCount(0, text.length) > maxCodePoints) {
            text.substring(0, text.offsetByCodePoints(0, maxCodePoints))
        } else {
            text
        }
}

/**
 * Helper for #22 Message to self using the user's configured E.164 number.
 */
object SelfChatHelper {
    fun buildSelfChatUrl(
        ownPhoneInput: String,
        defaultCountryCode: String = "62",
        draftText: String? = null,
        hasWorkProfile: Boolean = false,
    ): E164Result = E164Normalizer.normalizeAndBuildUrl(
        rawInput = ownPhoneInput,
        defaultCountryCode = defaultCountryCode,
        prefillText = draftText,
        hasWorkProfile = hasWorkProfile,
    )
}
