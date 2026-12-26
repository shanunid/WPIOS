package com.mbios.line.data.root

import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.TargetVersion
import com.topjohnwu.superuser.Shell

data class ShellCommandResult(
    val exitCode: Int,
    val stdoutLines: List<String>,
)

interface RootShellExecutor {
    fun isRootGranted(): Boolean
    fun exec(command: String): ShellCommandResult
}

/**
 * Default libsu 6.0.0 executor strictly confined to :app (com.mbios.line's UID).
 */
object LibsuShellExecutor : RootShellExecutor {
    override fun isRootGranted(): Boolean = runCatching {
        val cached = Shell.isAppGrantedRoot()
        if (cached != null) cached else Shell.getShell().isRoot
    }.getOrDefault(false)

    override fun exec(command: String): ShellCommandResult {
        val result = Shell.cmd(command).exec()
        return ShellCommandResult(
            exitCode = result.code,
            stdoutLines = result.out.orEmpty(),
        )
    }
}

sealed interface RootCheckResult {
    data object Granted : RootCheckResult
    data class Denied(val code: ErrorCode, val reason: String) : RootCheckResult
}

sealed interface FrameworkFallbackResult {
    data class PackageFound(val detail: String) : FrameworkFallbackResult
    data class Unavailable(val code: ErrorCode, val reason: String) : FrameworkFallbackResult
}

sealed interface ForceStopResult {
    data class Stopped(val userId: Int, val commandExecuted: String) : ForceStopResult
    data class Rejected(val code: ErrorCode, val reason: String) : ForceStopResult
}

/**
 * Narrow root bridge strictly for:
 * 1. Checking root grant status (Magisk / KernelSU / APatch).
 * 2. Secondary fallback framework presence check (XposedService is always primary).
 * 3. User-confirmed force-stop of com.whatsapp for a validated integer userId.
 *
 * Zero raw user-supplied shell argument interpolation and zero root-hiding/exploit code.
 */
class RootBridge(
    private val executor: RootShellExecutor = LibsuShellExecutor,
) {
    fun checkRoot(): RootCheckResult = if (executor.isRootGranted()) {
        RootCheckResult.Granted
    } else {
        RootCheckResult.Denied(
            ErrorCode.ROOT_NOT_GRANTED,
            "Root access not granted",
        )
    }

    /**
     * Secondary read-only hint when XposedService has not yet bound.
     * Never overrides a live XposedService connection status.
     */
    fun fallbackFrameworkCheck(): FrameworkFallbackResult {
        if (!executor.isRootGranted()) {
            return FrameworkFallbackResult.Unavailable(
                ErrorCode.ROOT_NOT_GRANTED,
                "Root required for fallback framework probe",
            )
        }
        val result = runCatching {
            executor.exec("test -d /data/adb/lspd && echo lsp_dir_present")
        }.getOrElse {
            return FrameworkFallbackResult.Unavailable(
                ErrorCode.ROOT_LSPOSED_CHECK_FAILED,
                "Fallback framework probe failed",
            )
        }
        return if (result.exitCode == 0 && result.stdoutLines.any { it.trim() == "lsp_dir_present" }) {
            FrameworkFallbackResult.PackageFound("lsposed_dir_detected_fallback")
        } else {
            FrameworkFallbackResult.Unavailable(
                ErrorCode.ROOT_LSPOSED_CHECK_FAILED,
                "Xposed daemon directory not confirmed via root fallback",
            )
        }
    }

    /**
     * Stops com.whatsapp only after explicit user confirmation (warn user about active calls/backups).
     */
    fun forceStopWhatsApp(userId: Int, userConfirmed: Boolean): ForceStopResult {
        if (!userConfirmed) {
            return ForceStopResult.Rejected(
                ErrorCode.FORCE_STOP_CONFIRMATION_REQUIRED,
                "Explicit user confirmation required before force-stopping WhatsApp",
            )
        }
        if (userId !in MIN_USER_ID..MAX_USER_ID) {
            return ForceStopResult.Rejected(
                ErrorCode.FORCE_STOP_INVALID_USER,
                "userId out of valid range $MIN_USER_ID..$MAX_USER_ID",
            )
        }
        if (!executor.isRootGranted()) {
            return ForceStopResult.Rejected(
                ErrorCode.ROOT_NOT_GRANTED,
                "Root access not granted",
            )
        }
        val safeCommand = "am force-stop --user $userId ${TargetVersion.PACKAGE_NAME}"
        val result = runCatching { executor.exec(safeCommand) }.getOrElse {
            return ForceStopResult.Rejected(
                ErrorCode.FORCE_STOP_FAILED,
                "Failed executing force-stop command",
            )
        }
        return if (result.exitCode == 0) {
            ForceStopResult.Stopped(userId = userId, commandExecuted = safeCommand)
        } else {
            ForceStopResult.Rejected(
                ErrorCode.FORCE_STOP_FAILED,
                "force-stop exited with code ${result.exitCode}",
            )
        }
    }

    companion object {
        const val MIN_USER_ID: Int = 0
        const val MAX_USER_ID: Int = 999
    }
}
