package com.mbios.line.data.channel

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import java.security.MessageDigest

/**
 * Verifies module signing posture.
 * In unified single-APK mode (libxposed API 101/102 embedded inside this APK), reports
 * UNIFIED_MODULE cleanly instead of misleading "companion module not installed" errors.
 * If a legacy standalone companion APK is installed, validates matching SHA-256 certificates.
 */
object SignatureVerifier {
    fun verifyModuleSignature(context: Context): SignatureStatus {
        val pm = context.packageManager
        val controllerDigests = readSigningDigests(pm, context.packageName)
        if (controllerDigests.isEmpty()) {
            AppLog.w(
                tag = LogTag.SIGNATURE,
                message = "controller signing certificate unreadable pkg=${context.packageName}",
                code = ErrorCodes.SIGNATURE_MODULE_MISMATCH,
            )
            return SignatureStatus.UNREADABLE
        }

        val legacyCompanionInstalled = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    ProviderContract.MODULE_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(ProviderContract.MODULE_PACKAGE, 0)
            }
        }.isSuccess

        if (!legacyCompanionInstalled) {
            AppLog.i(
                LogTag.SIGNATURE,
                "unified single-apk module active pkg=${context.packageName}",
            )
            return SignatureStatus.UNIFIED_MODULE
        }

        val moduleDigests = readSigningDigests(pm, ProviderContract.MODULE_PACKAGE)
        if (moduleDigests.isEmpty()) {
            AppLog.e(
                tag = LogTag.SIGNATURE,
                message = "module signing certificate unreadable pkg=${ProviderContract.MODULE_PACKAGE}",
                code = ErrorCodes.SIGNATURE_MODULE_MISMATCH,
            )
            return SignatureStatus.UNREADABLE
        }

        val matches = controllerDigests.intersect(moduleDigests).isNotEmpty()
        return if (matches) {
            AppLog.i(LogTag.SIGNATURE, "module signature verified pkg=${ProviderContract.MODULE_PACKAGE}")
            SignatureStatus.MATCH
        } else {
            AppLog.e(
                tag = LogTag.SIGNATURE,
                message = "module signature mismatch pkg=${ProviderContract.MODULE_PACKAGE}",
                code = ErrorCodes.SIGNATURE_MODULE_MISMATCH,
            )
            SignatureStatus.MISMATCH
        }
    }

    private fun readSigningDigests(pm: PackageManager, packageName: String): Set<String> = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(packageName, PackageManager.GET_SIGNING_CERTIFICATES)
            }
            val signingInfo = info.signingInfo ?: return@runCatching emptySet()
            val certs = if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
            certs.map { sha256Hex(it.toByteArray()) }.toSet()
        } else {
            @Suppress("DEPRECATION")
            val info = pm.getPackageInfo(packageName, PackageManager.GET_SIGNATURES)
            @Suppress("DEPRECATION")
            info.signatures.orEmpty().map { sha256Hex(it.toByteArray()) }.toSet()
        }
    }.getOrDefault(emptySet())

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString(":") { "%02X".format(it) }
}
