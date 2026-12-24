package com.mbios.line.data.root

import android.os.Environment
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.schema.HideMediaFilter
import com.mbios.line.xposed.LibxposedServiceBridge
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
    fun isModuleEnabled(
        optedIn: Boolean,
        modulePackage: String = ProviderContract.UNIFIED_MODULE_PACKAGE,
    ): ModuleEnablement
    fun getTargetVersion(optedIn: Boolean): String?
    fun triggerModuleReload(optedIn: Boolean, correlationId: String): Boolean
    fun forceStopTarget(optedIn: Boolean): Boolean
    fun copyFallbackConfig(sourcePath: String, optedIn: Boolean, correlationId: String): Boolean
    fun applyGalleryHideNomedia(optedIn: Boolean, hide: Boolean, filter: HideMediaFilter): Boolean = false
    fun saveWhatsAppStatuses(optedIn: Boolean): Int = -1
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

    override fun isModuleEnabled(
        optedIn: Boolean,
        modulePackage: String,
    ): ModuleEnablement {
        // Prefer live libxposed service truth (Vector / LSPosed API 101/102) without shell probing.
        val live = LibxposedServiceBridge.snapshot()
        if (live.bound) {
            return if (live.isTargetInScope) {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled source=libxposed_service state=enabled api=${live.apiVersion}")
                ModuleEnablement.ENABLED
            } else {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled source=libxposed_service state=disabled_scope_missing")
                ModuleEnablement.DISABLED
            }
        }

        if (!requireOptIn("isModuleEnabled", optedIn)) return ModuleEnablement.UNKNOWN
        val start = System.currentTimeMillis()
        val shell = getAvailableShell("isModuleEnabled") ?: return ModuleEnablement.UNKNOWN
        val pkg = ProviderContract.shellQuote(modulePackage)
        val cmd = buildString {
            append("FW=none; ")
            append("if [ -d /data/adb/modules/vector ] || [ -d /data/adb/vector ]; then FW=vector; ")
            append("elif [ -d /data/adb/modules/zygisk_lsposed ] || [ -f /data/adb/lspd/config/modules_config.db ]; then FW=lsposed; fi; ")
            append("echo FW=\$FW; ")
            append("pm path ")
            append(pkg)
            append(" 2>/dev/null | head -n 1 || true; ")
            append("dumpsys package ")
            append(pkg)
            append(" 2>/dev/null | grep -E 'enabled=|versionName=' | head -n 4 || true; ")
            append("if command -v sqlite3 >/dev/null 2>&1 && [ -f /data/adb/lspd/config/modules_config.db ]; then ")
            append("sqlite3 /data/adb/lspd/config/modules_config.db ")
            append("\"SELECT enabled FROM modules WHERE module_pkg_name='")
            append(modulePackage.replace("'", ""))
            append("' LIMIT 1;\" 2>/dev/null | sed 's/^/DB_ENABLED=/' || true; ")
            append("fi")
        }
        val res = shell.newJob().add(cmd).exec()
        val duration = System.currentTimeMillis() - start
        val out = res.out.joinToString("\n")
        val dbEnabled = Regex("DB_ENABLED=([01])").find(out)?.groupValues?.get(1)
        val hasFramework = out.contains("FW=vector") || out.contains("FW=lsposed")
        val pkgInstalled = out.contains("package:") || out.contains("versionName=")
        return when {
            dbEnabled == "1" -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=enabled")
                ModuleEnablement.ENABLED
            }
            dbEnabled == "0" -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=disabled")
                ModuleEnablement.DISABLED
            }
            !res.isSuccess && out.isBlank() -> {
                AppLog.e(
                    tag = LogTag.ROOT,
                    message = "op=isModuleEnabled exitCode=${res.code} durationMs=$duration",
                    code = ErrorCodes.ROOT_LSPOSED_CHECK_FAILED,
                )
                ModuleEnablement.UNKNOWN
            }
            hasFramework && pkgInstalled && !out.contains("enabled=2") && !out.contains("enabled=3") -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=enabled_hint")
                ModuleEnablement.ENABLED
            }
            hasFramework -> {
                AppLog.i(LogTag.ROOT, "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=unknown")
                ModuleEnablement.UNKNOWN
            }
            else -> {
                AppLog.w(
                    tag = LogTag.ROOT,
                    message = "op=isModuleEnabled exitCode=${res.code} durationMs=$duration state=no_framework",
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
        val cmd = "dumpsys package ${TargetVersion.TARGET_PACKAGE} | grep versionName= | head -n 1"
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
            "-p ${TargetVersion.TARGET_PACKAGE} " +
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

    override fun applyGalleryHideNomedia(
        optedIn: Boolean,
        hide: Boolean,
        filter: HideMediaFilter,
    ): Boolean {
        if (!requireOptIn("applyGalleryHideNomedia", optedIn)) return false
        val shell = getAvailableShell("applyGalleryHideNomedia") ?: return false
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath
        val base = "$storageRoot/Android/media/${TargetVersion.TARGET_PACKAGE}/WhatsApp/Media"
        val folders = buildList {
            if (filter.images == true) add("WhatsApp Images")
            if (filter.videos == true) add("WhatsApp Video")
            if (filter.gifs == true) add("WhatsApp Animated Gifs")
            if (filter.audio == true) add("WhatsApp Audio")
            if (filter.documents == true) add("WhatsApp Documents")
        }
        if (folders.isEmpty()) return true
        val script = folders.joinToString(" ; ") { folder ->
            val target = ProviderContract.shellQuote("$base/$folder/.nomedia")
            val dir = ProviderContract.shellQuote("$base/$folder")
            if (hide) "mkdir -p $dir && touch $target" else "rm -f $target"
        }
        val res = shell.newJob().add(script).exec()
        AppLog.i(LogTag.ROOT, "op=applyGalleryHideNomedia hide=$hide count=${folders.size} exitCode=${res.code}")
        return res.isSuccess
    }

    override fun saveWhatsAppStatuses(optedIn: Boolean): Int {
        if (!requireOptIn("saveWhatsAppStatuses", optedIn)) return -1
        val shell = getAvailableShell("saveWhatsAppStatuses") ?: return -1
        val storageRoot = Environment.getExternalStorageDirectory().absolutePath
        val src = "$storageRoot/Android/media/${TargetVersion.TARGET_PACKAGE}/WhatsApp/Media/.Statuses"
        val dst = "$storageRoot/Pictures/WPIOS Status"
        val cmd = "mkdir -p ${ProviderContract.shellQuote(dst)} && " +
            "if [ -d ${ProviderContract.shellQuote(src)} ]; then " +
            "cp -n ${ProviderContract.shellQuote(src)}/* ${ProviderContract.shellQuote(dst)}/ 2>/dev/null || true; " +
            "ls -1 ${ProviderContract.shellQuote(dst)} 2>/dev/null | wc -l; " +
            "else echo 0; fi"
        val res = shell.newJob().add(cmd).exec()
        val count = res.out.lastOrNull()?.trim()?.toIntOrNull() ?: 0
        AppLog.i(LogTag.ROOT, "op=saveWhatsAppStatuses count=$count exitCode=${res.code}")
        return if (res.isSuccess) count else -1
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
