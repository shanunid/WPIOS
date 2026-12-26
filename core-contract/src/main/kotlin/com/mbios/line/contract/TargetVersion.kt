package com.mbios.line.contract

import java.security.MessageDigest
import java.util.Locale

data class ObservedTargetInfo(
    val packageName: String,
    val versionName: String,
    val longVersionCode: Long,
    val deviceApiLevel: Int,
    /** Lowercase or uppercase SHA-256 hex digests from PackageInfo.signingInfo.signingCertificateHistory. */
    val signingCertSha256List: List<String>,
)

sealed interface TargetVerificationResult {
    data class Verified(val matchedCertSha256: String) : TargetVerificationResult
    data class Rejected(val code: ErrorCode, val reason: String) : TargetVerificationResult
}

/**
 * Target contract verified directly against SRC/WhatsApp.apk via aapt2 and apksigner
 * (docs/preflight.md and docs/rea-evidence.md).
 *
 * WhatsApp uses APK signing key rotation:
 * - API 30-32 sees the legacy Brian Acton certificate.
 * - API 33+ sees the rotated WhatsApp LLC certificate.
 */
object TargetVersion {
    const val PACKAGE_NAME: String = "com.whatsapp"
    const val VERSION_NAME: String = "2.27.1.71"
    const val LONG_VERSION_CODE: Long = 270107149L
    const val MIN_SUPPORTED_API: Int = 30
    const val TARGET_API: Int = 37
    const val KEY_ROTATION_API_LEVEL: Int = 33

    /** CN=Brian Acton, OU=Engineering, O=WhatsApp Inc., L=Santa Clara, ST=California, C=US (API 24-32). */
    const val API_30_TO_32_CERT_SHA256: String =
        "3987d043d10aefaf5a8710b3671418fe57e0e19b653c9df82558feb5ffce5d44"

    /** CN=WhatsApp LLC, O=WhatsApp LLC, L=Menlo Park, ST=California, C=US (API 33-37). */
    const val API_33_PLUS_CERT_SHA256: String =
        "fb920d381bee1b2093f27dc8f13d994da629dc91887d0529b35c9a2dc4f4a6c2"

    val KNOWN_SIGNING_CERTS: Set<String> = setOf(
        API_30_TO_32_CERT_SHA256,
        API_33_PLUS_CERT_SHA256,
    )

    private val SHA256_REGEX = Regex("^[0-9a-f]{64}$")

    fun expectedCertForApi(apiLevel: Int): String? = when {
        apiLevel < MIN_SUPPORTED_API -> null
        apiLevel >= KEY_ROTATION_API_LEVEL -> API_33_PLUS_CERT_SHA256
        else -> API_30_TO_32_CERT_SHA256
    }

    fun normalizeHexDigest(raw: String): String =
        raw.trim().replace(":", "").lowercase(Locale.ROOT)

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val out = CharArray(digest.size * 2)
        val hex = "0123456789abcdef"
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(out)
    }

    fun constantTimeEquals(expected: String, actual: String): Boolean =
        MessageDigest.isEqual(
            expected.encodeToByteArray(),
            actual.encodeToByteArray(),
        )

    fun verify(observed: ObservedTargetInfo): TargetVerificationResult {
        if (observed.packageName != PACKAGE_NAME) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.VERSION_MISMATCH,
                reason = "Unexpected package ${Redaction.redact(observed.packageName)}",
            )
        }
        val expectedCert = expectedCertForApi(observed.deviceApiLevel)
            ?: return TargetVerificationResult.Rejected(
                code = ErrorCode.VERSION_MISMATCH,
                reason = "Unsupported API level ${observed.deviceApiLevel} (< $MIN_SUPPORTED_API)",
            )
        if (observed.versionName != VERSION_NAME || observed.longVersionCode != LONG_VERSION_CODE) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.VERSION_MISMATCH,
                reason = "Expected $VERSION_NAME ($LONG_VERSION_CODE), got ${observed.versionName} (${observed.longVersionCode})",
            )
        }
        if (observed.signingCertSha256List.isEmpty()) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "No signing certificates supplied",
            )
        }
        val normalized = observed.signingCertSha256List.map(::normalizeHexDigest)
        if (normalized.any { !SHA256_REGEX.matches(it) }) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "Signing certificates are malformed",
            )
        }
        // Fail-closed: verify the active signer (last entry in oldest-to-newest signing history
        // or the sole entry from SigningInfo.apkContentsSigners), never an earlier list element.
        val activeSigner = normalized.last()
        if (!constantTimeEquals(expectedCert, activeSigner)) {
            return TargetVerificationResult.Rejected(
                code = ErrorCode.CERT_MISMATCH,
                reason = "Signing cert mismatch for API ${observed.deviceApiLevel}",
            )
        }
        return TargetVerificationResult.Verified(matchedCertSha256 = activeSigner)
    }
}
