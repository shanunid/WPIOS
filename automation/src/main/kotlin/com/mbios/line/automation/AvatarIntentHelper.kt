package com.mbios.line.automation

import java.net.URLEncoder

enum class AvatarSourceMode {
    EMOJI_COMPOSED,
    STICKER_COMPOSED,
    EXTERNAL_WEB_SEARCH,
}

enum class AvatarSearchProvider(val baseSearchUrl: String) {
    GOOGLE_IMAGES("https://www.google.com/search?tbm=isch&q="),
    DUCKDUCKGO_IMAGES("https://duckduckgo.com/?iax=images&ia=images&q="),
}

sealed interface AvatarIntentResult {
    data class ExternalHttpsUrl(
        val url: String,
        val privacyNotice: String,
    ) : AvatarIntentResult

    data class LocalComposerSpec(
        val mode: AvatarSourceMode,
        val outputDimensionPx: Int,
    ) : AvatarIntentResult

    data class Rejected(val reason: String) : AvatarIntentResult
}

/**
 * Helper for #35 Profile avatar (emoji, sticker, or HTTPS-only external web search).
 * Rejects intent://, http://, javascript:, data:, file:, and raw URL smuggling.
 */
object AvatarIntentHelper {
    const val PRIVACY_NOTICE: String =
        "This search opens an external HTTPS browser; your query leaves WPIOS."
    const val MAX_QUERY_LENGTH: Int = 128
    const val AVATAR_OUTPUT_PX: Int = 640

    private val FORBIDDEN_SCHEME_REGEX = Regex(
        "(?i)(?:^|[^A-Za-z0-9+.-])(?:intent|javascript|data|file|content|http|https|ftp|market|vbscript)\\s*:",
    )

    fun buildLocalComposer(mode: AvatarSourceMode): AvatarIntentResult =
        if (mode == AvatarSourceMode.EXTERNAL_WEB_SEARCH) {
            AvatarIntentResult.Rejected("Use buildWebSearchIntent for external search")
        } else {
            AvatarIntentResult.LocalComposerSpec(mode = mode, outputDimensionPx = AVATAR_OUTPUT_PX)
        }

    fun buildWebSearchIntent(
        rawQuery: String,
        provider: AvatarSearchProvider = AvatarSearchProvider.DUCKDUCKGO_IMAGES,
    ): AvatarIntentResult {
        val cleaned = rawQuery.trim()
        if (cleaned.isEmpty()) {
            return AvatarIntentResult.Rejected("Search query is empty")
        }
        if (cleaned.length > MAX_QUERY_LENGTH) {
            return AvatarIntentResult.Rejected("Search query exceeds $MAX_QUERY_LENGTH characters")
        }
        if (cleaned.any(Char::isISOControl)) {
            return AvatarIntentResult.Rejected("Search query contains control characters")
        }
        if (FORBIDDEN_SCHEME_REGEX.containsMatchIn(cleaned) || cleaned.startsWith("//")) {
            return AvatarIntentResult.Rejected("Raw URLs or non-HTTPS schemes are not permitted in avatar search")
        }
        val encoded = URLEncoder.encode(cleaned, Charsets.UTF_8.name()).replace("+", "%20")
        val finalUrl = "${provider.baseSearchUrl}$encoded"
        if (!finalUrl.startsWith("https://")) {
            return AvatarIntentResult.Rejected("External search URL must strictly use https://")
        }
        return AvatarIntentResult.ExternalHttpsUrl(
            url = finalUrl,
            privacyNotice = PRIVACY_NOTICE,
        )
    }
}
