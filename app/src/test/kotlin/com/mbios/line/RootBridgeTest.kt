package com.mbios.line

import com.mbios.line.contract.ErrorCode
import com.mbios.line.data.root.ForceStopResult
import com.mbios.line.data.root.FrameworkFallbackResult
import com.mbios.line.data.root.RootBridge
import com.mbios.line.data.root.RootCheckResult
import com.mbios.line.data.root.RootShellExecutor
import com.mbios.line.data.root.ShellCommandResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RootBridgeTest {
    private class FakeShell(
        private val granted: Boolean,
        private val result: ShellCommandResult = ShellCommandResult(0, emptyList()),
    ) : RootShellExecutor {
        val commands = mutableListOf<String>()
        override fun isRootGranted(): Boolean = granted
        override fun exec(command: String): ShellCommandResult {
            commands += command
            return result
        }
    }

    @Test
    fun rejectsUnconfirmedAndOutOfRangeForceStop() {
        val shell = FakeShell(granted = true)
        val bridge = RootBridge(shell)

        val unconfirmed = bridge.forceStopWhatsApp(userId = 0, userConfirmed = false) as ForceStopResult.Rejected
        assertEquals(ErrorCode.FORCE_STOP_CONFIRMATION_REQUIRED, unconfirmed.code)
        assertTrue(shell.commands.isEmpty())

        val negUser = bridge.forceStopWhatsApp(userId = -1, userConfirmed = true) as ForceStopResult.Rejected
        assertEquals(ErrorCode.FORCE_STOP_INVALID_USER, negUser.code)

        val highUser = bridge.forceStopWhatsApp(userId = 1000, userConfirmed = true) as ForceStopResult.Rejected
        assertEquals(ErrorCode.FORCE_STOP_INVALID_USER, highUser.code)
    }

    @Test
    fun executesFixedCommandForConfirmedValidUser() {
        val shell = FakeShell(granted = true)
        val bridge = RootBridge(shell)

        val stopped = bridge.forceStopWhatsApp(userId = 10, userConfirmed = true) as ForceStopResult.Stopped
        assertEquals("am force-stop --user 10 com.whatsapp", stopped.commandExecuted)
        assertEquals(listOf("am force-stop --user 10 com.whatsapp"), shell.commands)
    }

    @Test
    fun reportsDeniedRootAndFailedFallback() {
        val deniedBridge = RootBridge(FakeShell(granted = false))
        assertEquals(ErrorCode.ROOT_NOT_GRANTED, (deniedBridge.checkRoot() as RootCheckResult.Denied).code)
        assertEquals(
            ErrorCode.ROOT_NOT_GRANTED,
            (deniedBridge.fallbackFrameworkCheck() as FrameworkFallbackResult.Unavailable).code,
        )

        val missingDaemon = RootBridge(FakeShell(granted = true, ShellCommandResult(1, emptyList())))
        assertEquals(
            ErrorCode.ROOT_LSPOSED_CHECK_FAILED,
            (missingDaemon.fallbackFrameworkCheck() as FrameworkFallbackResult.Unavailable).code,
        )

        val presentDaemon = RootBridge(FakeShell(granted = true, ShellCommandResult(0, listOf("lsp_dir_present"))))
        assertTrue(presentDaemon.fallbackFrameworkCheck() is FrameworkFallbackResult.PackageFound)
    }
}
