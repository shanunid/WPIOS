package com.mbios.line.data.version

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag

data class TargetVersionReport(
    val packageName: String,
    val expectedVersion: String,
    val installedVersion: String?,
    val matchResult: TargetVersion.MatchResult,
    val errorCode: String? = null,
) {
    val canActivate: Boolean get() = matchResult == TargetVersion.MatchResult.MATCH
}

class TargetVersionChecker(private val context: Context) {
    fun inspect(logAttempt: Boolean = true): TargetVersionReport {
        val pm = context.packageManager
        val info = try {
            getPackageInfoCompat(pm, TargetVersion.TARGET_PACKAGE)
        } catch (_: PackageManager.NameNotFoundException) {
            if (logAttempt) {
                AppLog.e(
                    tag = LogTag.VERSION,
                    message = "installed=missing expected=${TargetVersion.TARGET_VERSION} pkg=${TargetVersion.TARGET_PACKAGE}",
                    code = ErrorCodes.VERSION_TARGET_NOT_INSTALLED,
                )
            }
            return TargetVersionReport(
                packageName = TargetVersion.TARGET_PACKAGE,
                expectedVersion = TargetVersion.TARGET_VERSION,
                installedVersion = null,
                matchResult = TargetVersion.MatchResult.NOT_INSTALLED,
                errorCode = ErrorCodes.VERSION_TARGET_NOT_INSTALLED,
            )
        } catch (err: Exception) {
            if (logAttempt) {
                AppLog.e(
                    tag = LogTag.VERSION,
                    message = "installed=unreadable expected=${TargetVersion.TARGET_VERSION} pkg=${TargetVersion.TARGET_PACKAGE}",
                    throwable = err,
                    code = ErrorCodes.VERSION_TARGET_UNREADABLE,
                )
            }
            return TargetVersionReport(
                packageName = TargetVersion.TARGET_PACKAGE,
                expectedVersion = TargetVersion.TARGET_VERSION,
                installedVersion = null,
                matchResult = TargetVersion.MatchResult.UNREADABLE,
                errorCode = ErrorCodes.VERSION_TARGET_UNREADABLE,
            )
        }

        val installed = info.versionName
        val match = TargetVersion.compare(installed, TargetVersion.TARGET_VERSION)
        val errCode = when (match) {
            TargetVersion.MatchResult.MATCH -> null
            TargetVersion.MatchResult.MISMATCH -> ErrorCodes.VERSION_TARGET_MISMATCH
            TargetVersion.MatchResult.NOT_INSTALLED -> ErrorCodes.VERSION_TARGET_NOT_INSTALLED
            TargetVersion.MatchResult.UNREADABLE -> ErrorCodes.VERSION_TARGET_UNREADABLE
        }

        if (logAttempt) {
            if (match == TargetVersion.MatchResult.MATCH) {
                AppLog.i(
                    tag = LogTag.VERSION,
                    message = "installed=${installed.orEmpty()} expected=${TargetVersion.TARGET_VERSION}",
                )
            } else {
                AppLog.e(
                    tag = LogTag.VERSION,
                    message = "installed=${installed ?: "unreadable"} expected=${TargetVersion.TARGET_VERSION}",
                    code = errCode,
                )
            }
        }

        return TargetVersionReport(
            packageName = TargetVersion.TARGET_PACKAGE,
            expectedVersion = TargetVersion.TARGET_VERSION,
            installedVersion = installed,
            matchResult = match,
            errorCode = errCode,
        )
    }

    /**
     * In unified single-APK mode, returns the installed versionName of this module package itself.
     */
    fun installedModuleVersion(): String? = runCatching {
        getPackageInfoCompat(context.packageManager, context.packageName).versionName
    }.getOrNull()

    fun installedReferenceVersion(): String? = runCatching {
        getPackageInfoCompat(context.packageManager, TargetVersion.REFERENCE_PACKAGE).versionName
    }.getOrNull()

    fun installedHookManagerPackage(): String? {
        val pm = context.packageManager
        return TargetVersion.HOOK_MANAGER_PACKAGES.firstOrNull { pkg ->
            runCatching { getPackageInfoCompat(pm, pkg) }.isSuccess
        }
    }

    fun isLsposedManagerInstalled(): Boolean = installedHookManagerPackage() != null

    private fun getPackageInfoCompat(pm: PackageManager, pkg: String) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0)
        }
}
