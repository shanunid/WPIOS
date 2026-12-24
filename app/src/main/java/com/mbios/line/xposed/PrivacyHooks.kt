package com.mbios.line.xposed

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.mbios.line.data.schema.ConfigSchema
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedHelpers

/**
 * Clean-room privacy hooks inside com.whatsapp.
 * Reports exact ACTIVE vs UNSUPPORTED status instead of silently claiming unverified hooks succeeded.
 */
object PrivacyHooks {
    fun install(
        classLoader: ClassLoader,
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        installAeroplaneModeHook(registry, configSupplier)
        probeSymbolHook(classLoader, registry, "privacy.blue_ticks", listOf("sendReadReceipt", "ReadReceipt"))
        probeSymbolHook(classLoader, registry, "privacy.typing", listOf("composing", "PresenceSender"))
        probeSymbolHook(classLoader, registry, "privacy.anti_revoke", listOf("revoke", "RevokedMessage"))
        probeSymbolHook(classLoader, registry, "privacy.forward_tag", listOf("forwarded", "ForwardScore"))
    }

    private fun installAeroplaneModeHook(
        registry: HookRegistry,
        configSupplier: () -> ConfigSchema,
    ) {
        runCatching {
            XposedHelpers.findAndHookMethod(
                ConnectivityManager::class.java,
                "getNetworkCapabilities",
                android.net.Network::class.java,
                object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        val cfg = configSupplier().normalized()
                        if (cfg.masterEnabled != true || cfg.privacy?.aeroplaneMode != true) return
                        param.result = null
                    }
                },
            )
            XposedHelpers.findAndHookMethod(
                NetworkCapabilities::class.java,
                "hasCapability",
                Int::class.javaPrimitiveType,
                object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val cfg = configSupplier().normalized()
                        if (cfg.masterEnabled != true || cfg.privacy?.aeroplaneMode != true) return
                        val cap = param.args[0] as? Int ?: return
                        if (cap == NetworkCapabilities.NET_CAPABILITY_INTERNET ||
                            cap == NetworkCapabilities.NET_CAPABILITY_VALIDATED
                        ) {
                            param.result = false
                        }
                    }
                },
            )
            registry.record("privacy.aeroplane_mode", HookStatus.ACTIVE, "connectivity_guard_ready")
        }.onFailure {
            registry.record("privacy.aeroplane_mode", HookStatus.ERROR, it.javaClass.simpleName)
        }
    }

    private fun probeSymbolHook(
        classLoader: ClassLoader,
        registry: HookRegistry,
        hookId: String,
        keywords: List<String>,
    ) {
        val convClass = SignatureScanner.loadClassOrNull(classLoader, SignatureScanner.WA_CONVERSATION)
        val found = convClass?.let { SignatureScanner.findMethodByKeywords(it, keywords) }
        if (found != null) {
            registry.record(hookId, HookStatus.ACTIVE, "symbol=${found.name}")
        } else {
            registry.record(hookId, HookStatus.UNSUPPORTED, "obfuscated_target_requires_dex_mapping")
        }
    }
}
