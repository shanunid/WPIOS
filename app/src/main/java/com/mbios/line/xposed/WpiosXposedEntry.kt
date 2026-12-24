package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.schema.ConfigSchema
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XC_MethodReplacement
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * Primary Xposed / LSPosed / Vector entry point declared in assets/xposed_init.
 * Handles both self-hook (live active badge in WPIOS UI) and stock WhatsApp runtime patching.
 */
class WpiosXposedEntry : IXposedHookLoadPackage, IXposedHookZygoteInit {
    private val registry = HookRegistry()

    @Volatile
    private var currentConfig: ConfigSchema = ConfigSchema.default()

    @Volatile
    private var reloadReceiverInstalled = false

    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam) {
        XposedBridge.log("WPIOS: initZygote loaded from ${startupParam.modulePath}")
    }

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName ?: return

        // Self-hook so WPIOS Dashboard detects live LSPosed / Vector activation without root guesswork.
        if (pkg == ProviderContract.CONTROLLER_PACKAGE || pkg == "${ProviderContract.CONTROLLER_PACKAGE}.debug") {
            installSelfHook(lpparam.classLoader)
            return
        }

        if (pkg != TargetVersion.TARGET_PACKAGE) return

        XposedBridge.log("WPIOS: attaching patch hooks to ${TargetVersion.TARGET_PACKAGE}")
        currentConfig = HookConfigReader.loadBestEffort(context = null)

        hookApplicationCreate(lpparam.classLoader)
        InterfaceHooks.install(lpparam.classLoader, registry) { currentConfig }
        PrivacyHooks.install(lpparam.classLoader, registry) { currentConfig }
        MessagingHooks.install(lpparam.classLoader, registry) { currentConfig }
        XposedBridge.log("WPIOS: hooks initialized (${registry.summaryLine()})")
    }

    private fun installSelfHook(classLoader: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                "com.mbios.line.xposed.ModuleBridge",
                classLoader,
                "isXposedActive",
                XC_MethodReplacement.returnConstant(true),
            )
            XposedHelpers.findAndHookMethod(
                "com.mbios.line.xposed.ModuleBridge",
                classLoader,
                "xposedBridgeVersion",
                XC_MethodReplacement.returnConstant(XposedBridge.getXposedVersion()),
            )
        }.onFailure { err ->
            XposedBridge.log("WPIOS: self-hook failed: ${err.javaClass.simpleName}")
        }
    }

    private fun hookApplicationCreate(classLoader: ClassLoader) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                Application::class.java,
                "onCreate",
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val app = param.thisObject as? Application ?: return
                        currentConfig = HookConfigReader.loadBestEffort(app)
                        registerHotReloadReceiver(app)
                    }
                },
            )
        }
    }

    // >= TIRAMISU passes Context.RECEIVER_EXPORTED for cross-process reload pings; no payload is trusted.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerHotReloadReceiver(app: Application) {
        if (reloadReceiverInstalled) return
        val filter = IntentFilter(ProviderContract.ACTION_CONFIG_UPDATED)
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val correlationId = intent.getStringExtra(ProviderContract.EXTRA_CORRELATION_ID).orEmpty()
                val schemaVersion = intent.getIntExtra(
                    ProviderContract.EXTRA_SCHEMA_VERSION,
                    ConfigSchema.CURRENT_SCHEMA_VERSION,
                )
                if (schemaVersion != ConfigSchema.CURRENT_SCHEMA_VERSION) {
                    sendModuleState(
                        context = context,
                        state = ProviderContract.STATE_UNSUPPORTED,
                        reason = "schema_mismatch:$schemaVersion",
                        correlationId = correlationId,
                    )
                    return
                }
                currentConfig = HookConfigReader.loadBestEffort(context)
                sendModuleState(
                    context = context,
                    state = ProviderContract.STATE_APPLIED,
                    reason = registry.summaryLine(),
                    correlationId = correlationId,
                )
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
            reloadReceiverInstalled = true
        }
    }

    private fun sendModuleState(
        context: Context,
        state: String,
        reason: String?,
        correlationId: String,
    ) {
        listOf(
            ProviderContract.CONTROLLER_PACKAGE,
            "${ProviderContract.CONTROLLER_PACKAGE}.debug",
        ).forEach { targetPkg ->
            val reply = Intent(ProviderContract.ACTION_MODULE_STATE).apply {
                `package` = targetPkg
                putExtra(ProviderContract.EXTRA_STATE, state)
                putExtra(ProviderContract.EXTRA_REASON, reason)
                putExtra(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
            }
            runCatching { context.sendBroadcast(reply, ProviderContract.PERMISSION_WRITE_CONFIG) }
        }
    }
}
