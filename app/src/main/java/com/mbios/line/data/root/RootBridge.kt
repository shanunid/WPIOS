package com.mbios.line.data.root

import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.topjohnwu.superuser.Shell

enum class ModuleEnablement {
    ENABLED,
    DISABLED,
    UNKNOWN,
}

/**
 * Minimal single-purpose root shell boundary. No call executes without explicit user opt-in.
 */
interface RootBridge {
    fun requestRootOptIn(): Boolean
    fun isModuleEnabled(optedIn: Boolean): ModuleEnablement
    fun getTargetVersion(optedIn: Boolean): String?
    fun triggerModuleReload(optedIn: Boolean, correlationId: String): Boolean
    fun forceStopTarget(optedIn: Boolean): Boolean
    fun copyFallbackConfig(sourcePath: String, optedIn: Boolean, correlationId: String): Boolean
}

class LibsuRootBridge : RootBridge {
    override fun requestRootOptIn(): Boolean {
        val start = System.currentTimeMillis()
        val shell = Shell.getShell()
        val ok = shell.isRoot
        val duration = System.currentTimeMillis() - start
        if (ok) {
            AppLog.i(LogTag.ROOT, "op=requestOptIn exitCode=0 durationMs=$duration")
        } else {
            AppLog.w(
                tag = LogTag.ROOT,
                message = "op=requestOptIn exitCode=1 durationMs=$duration",
                code = ErrorCodes.ONBOARDING_ROOT_DENIED,
            )
        }
        return ok
    }

    override fun isModuleEnabled(optedIn: Boolean): ModuleEnablement {
        if (!requireOptIn("isModuleEnabled", optedIn)) return ModuleEnablement.UNKNOWN
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("isModuleEnabled") ?: return ModuleEnablement.UNKNOWN
        val cmd = "ls /data/adb/modules/zygisk_lsposed /data/adb/lspd/config/modules_config.db 2>/dev/null; " +
            "dumpsys package ${ProviderContract.MODULE_PACKAGE} | grep -E 'enabled=|versionName='"
        val res = shell.newJob().add(cmd).exec()
        val duration = System.currentTimeMillis() - start
        val out = res.out.joinToString("\n")
        return when {
            !res.isSuccess && out.isBlank() -> {
                AppLog.e(
                    tag = LogTag.ROOT,
                    message = "op=isModuleEnabled exitCode=${res.code} durationMs=$duration",
                    code = ErrorCodes.ROOT_LSPOSED_CHECK_FAILED,
                )
                ModuleEnablement.UNKNOWN
            }
            out.contains("enabled=2") || out.contains("enabled=3") || out.contains("enabled=4") -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=disabled")
                ModuleEnablement.DISABLED
            }
            out.contains("versionName=") -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=enabled")
                ModuleEnablement.ENABLED
            }
            else -> {
                AppLog.w(
                    tag = LogTag.ROOT,
                    message = "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=unknown",
                    code = ErrorCodes.ROOT_LSPOSED_CHECK_FAILED,
                )
                ModuleEnablement.UNKNOWN
            }
        }
    }

    override fun getTargetVersion(optedIn: Boolean): String? {
        if (!requireOptIn("getTargetVersion", optedIn)) return null
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("getTargetVersion") ?: return null
        val cmd = "dumpsys package ${TargetVersion.TARGET_PACKAGE} | grep versionName="
        val res = shell.newJob().add(cmd).exec()
        val duration = System.currentTimeMillis() - start
        val version = res.out.firstOrNull()
            ?.substringAfter("versionName=")
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
        if (version == null) {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=getTargetVersion exitCode=${res.code} durationMs=$duration",
                code = ErrorCodes.ROOT_LSPOSED_CHECK_FAILED,
            )
        } else {
            AppLog.i(LogTag.ROOT, "op=getTargetVersion exitCode=${res.code} durationMs=$duration")
        }
        return version
    }

    override fun triggerModuleReload(optedIn: Boolean, correlationId: String): Boolean {
        if (!requireOptIn("triggerModuleReload", optedIn)) return false
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("triggerModuleReload") ?: return false
        val quotedCorrelation = ProviderContract.shellQuote(correlationId)
        val cmd = "am broadcast -a ${ProviderContract.ACTION_CONFIG_UPDATED} " +
            "-p ${ProviderContract.MODULE_PACKAGE} " +
            "--es ${ProviderContract.EXTRA_CORRELATION_ID} $quotedCorrelation"
        val res = shell.newJob().add(cmd).exec()
        val duration = System.currentTimeMillis() - start
        return if (res.isSuccess) {
            AppLog.i(
                tag = LogTag.ROOT,
                message = "op=triggerModuleReload exitCode=${res.code} durationMs=$duration",
                correlationId = correlationId,
            )
            true
        } else {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=triggerModuleReload exitCode=${res.code} durationMs=$duration",
                code = ErrorCodes.ROOT_SHELL_UNAVAILABLE,
                correlationId = correlationId,
            )
            false
        }
    }

    override fun forceStopTarget(optedIn: Boolean): Boolean {
        if (!requireOptIn("forceStopTarget", optedIn)) return false
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("forceStopTarget") ?: return false
        val res = shell.newJob().add("am force-stop ${TargetVersion.TARGET_PACKAGE}").exec()
        val duration = System.currentTimeMillis() - start
        return if (res.isSuccess) {
            AppLog.i(LogTag.ROOT, "op=forceStopTarget exitCode=${res.code} durationMs=$duration")
            true
        } else {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=forceStopTarget exitCode=${res.code} durationMs=$duration",
                code = ErrorCodes.ROOT_FORCE_STOP_FAILED,
            )
            false
        }
    }

    override fun copyFallbackConfig(sourcePath: String, optedIn: Boolean, correlationId: String): Boolean {
        if (!requireOptIn("copyFallbackConfig", optedIn)) return false
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("copyFallbackConfig") ?: return false
        val cmd = ProviderContract.buildRootCopyCommand(sourcePath)
        val res = shell.newJob().add(cmd).exec()
        val duration = System.currentTimeMillis() - start
        return if (res.isSuccess) {
            AppLog.i(
                tag = LogTag.ROOT,
                message = "op=copyFallbackConfig exitCode=${res.code} durationMs=$duration",
                correlationId = correlationId,
            )
            true
        } else {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=copyFallbackConfig exitCode=${res.code} durationMs=$duration",
                code = ErrorCodes.CHANNEL_FALLBACK_ROOT_COPY,
                correlationId = correlationId,
            )
            false
        }
    }

    private fun requireOptIn(op: String, optedIn: Boolean): Boolean {
        if (!optedIn) {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=$op blocked without explicit user opt-in",
                code = ErrorCodes.ROOT_NOT_OPTED_IN,
            )
            return false
        }
        return true
    }

    private fun getAvailableShell(op: String): Shell? {
        val shell = runCatching { Shell.getShell() }.getOrNull()
        if (shell == null || !shell.isRoot) {
            AppLog.e(
                tag = LogTag.ROOT,
                message = "op=$op shell unavailable",
                code = ErrorCodes.ROOT_SHELL_UNAVAILABLE,
            )
            return null
        }
        return shell
    }
}
