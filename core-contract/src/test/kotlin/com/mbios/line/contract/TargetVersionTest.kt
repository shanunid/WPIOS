package com.mbios.line.contract

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TargetVersionTest {
    @Test
    fun verifiesLegacyCertOnApi30To32() {
        for (api in 30..32) {
            val result = TargetVersion.verify(
                ObservedTargetInfo(
                    packageName = TargetVersion.PACKAGE_NAME,
                    versionName = TargetVersion.VERSION_NAME,
                    longVersionCode = TargetVersion.LONG_VERSION_CODE,
                    deviceApiLevel = api,
                    signingCertSha256List = listOf(TargetVersion.API_30_TO_32_CERT_SHA256.uppercase()),
                ),
            )
            assertTrue("Expected Verified on API $api", result is TargetVerificationResult.Verified)
            assertEquals(
                TargetVersion.API_30_TO_32_CERT_SHA256,
                (result as TargetVerificationResult.Verified).matchedCertSha256,
            )
        }
    }

    @Test
    fun verifiesRotatedCertOnApi33To37WithHistory() {
        val result = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = listOf(
                    TargetVersion.API_30_TO_32_CERT_SHA256,
                    TargetVersion.API_33_PLUS_CERT_SHA256,
                ),
            ),
        )
        assertTrue(result is TargetVerificationResult.Verified)
        assertEquals(
            TargetVersion.API_33_PLUS_CERT_SHA256,
            (result as TargetVerificationResult.Verified).matchedCertSha256,
        )
    }

    @Test
    fun rejectsWrongEpochCertVersionCodeOrApiBelow30() {
        val wrongEpoch = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = listOf(TargetVersion.API_30_TO_32_CERT_SHA256),
            ),
        )
        assertEquals(ErrorCode.CERT_MISMATCH, (wrongEpoch as TargetVerificationResult.Rejected).code)

        val wrongVersion = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = "2.27.1.72",
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = listOf(TargetVersion.API_33_PLUS_CERT_SHA256),
            ),
        )
        assertEquals(ErrorCode.VERSION_MISMATCH, (wrongVersion as TargetVerificationResult.Rejected).code)

        val lowApi = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 29,
                signingCertSha256List = listOf(TargetVersion.API_30_TO_32_CERT_SHA256),
            ),
        )
        assertEquals(ErrorCode.VERSION_MISMATCH, (lowApi as TargetVerificationResult.Rejected).code)

        val emptyCert = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = emptyList(),
            ),
        )
        assertEquals(ErrorCode.CERT_MISMATCH, (emptyCert as TargetVerificationResult.Rejected).code)

        // Reject if an attacker cert appears as the active (last) signer even if valid cert appeared earlier.
        val trailingAttacker = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = listOf(
                    TargetVersion.API_33_PLUS_CERT_SHA256,
                    "0".repeat(64),
                ),
            ),
        )
        assertEquals(ErrorCode.CERT_MISMATCH, (trailingAttacker as TargetVerificationResult.Rejected).code)

        // Reject if any cert entry is malformed (must not silently filter garbage away).
        val malformedEntry = TargetVersion.verify(
            ObservedTargetInfo(
                packageName = TargetVersion.PACKAGE_NAME,
                versionName = TargetVersion.VERSION_NAME,
                longVersionCode = TargetVersion.LONG_VERSION_CODE,
                deviceApiLevel = 37,
                signingCertSha256List = listOf(
                    "not-a-valid-digest",
                    TargetVersion.API_33_PLUS_CERT_SHA256,
                ),
            ),
        )
        assertEquals(ErrorCode.CERT_MISMATCH, (malformedEntry as TargetVerificationResult.Rejected).code)
    }
}
