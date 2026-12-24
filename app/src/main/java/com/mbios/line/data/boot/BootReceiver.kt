package com.mbios.line.data.boot

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mbios.line.ControllerApp
import com.mbios.line.core.ErrorCodes
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.root.ModuleEnablement
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-applies the last known config after reboot ONLY when masterEnabled is on,
 * autoApplyOnBoot is on, root is opted in, AND LSPosed reports the module enabled.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        val app = context.applicationContext as? ControllerApp ?: run {
            pending.finish()
            return
        }
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.registerStateReceiverIfNeeded()
                val prefs = app.prefsStore.snapshot()
                val config = app.configStore.readApplied().normalized()
                if (config.masterEnabled != true || config.plumbing?.autoApplyOnBoot != true) {
                    AppLog.i(LogTag.BOOT, "decision=skip reason=master_off_or_boot_disabled")
                    return@launch
                }
                if (!prefs.rootOptedIn) {
                    AppLog.w(
                        tag = LogTag.BOOT,
                        message = "decision=skip reason=root_not_opted_in",
                        code = ErrorCodes.ROOT_NOT_OPTED_IN,
                    )
                    return@launch
                }
                val enablement = app.rootBridge.isModuleEnabled(optedIn = true)
                if (enablement != ModuleEnablement.ENABLED) {
                    app.prefsStore.setModuleDisabledInLsposed(true)
                    AppLog.w(
                        tag = LogTag.BOOT,
                        message = "decision=skip reason=module_disabled_in_lsposed",
                        code = ErrorCodes.BOOT_MODULE_DISABLED_IN_LSPOSED,
                    )
                    return@launch
                }
                app.prefsStore.setModuleDisabledInLsposed(false)
                AppLog.i(LogTag.BOOT, "decision=apply")
                app.repository.applyConfig(config)
            } finally {
                pending.finish()
            }
        }
    }
}
