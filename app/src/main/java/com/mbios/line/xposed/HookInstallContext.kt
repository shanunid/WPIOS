package com.mbios.line.xposed

import android.util.Log
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Executable

/**
 * Safe, hot-reload-aware hook installer wrapping libxposed API 101/102 XposedInterface.
 * Tracks every HookHandle so API 102 hot reload can cleanly unhook or replace hooks.
 */
class HookInstallContext(
    private val xposed: XposedInterface,
    val registry: HookRegistry,
    val repliedTracker: RepliedJidTracker,
    private val configSupplier: () -> com.mbios.line.data.schema.ConfigSchema,
    private val revisionSupplier: () -> Long = { 0L },
    private val syncTokenSupplier: () -> String = { "" },
    private val configUpdater: ((android.content.Context, com.mbios.line.data.schema.ConfigSchema) -> Unit)? = null,
    private val overrideResetter: ((android.content.Context) -> Unit)? = null,
) {
    private val installedHandles = mutableListOf<XposedInterface.HookHandle>()

    fun config(): com.mbios.line.data.schema.ConfigSchema = configSupplier()

    fun revision(): Long = revisionSupplier()

    fun syncToken(): String = syncTokenSupplier()

    fun updateConfigFromInApp(
        context: android.content.Context,
        next: com.mbios.line.data.schema.ConfigSchema,
    ) {
        val normalized = next.normalized()
        configUpdater?.invoke(context, normalized)
    }

    fun resetInAppOverrides(context: android.content.Context) {
        overrideResetter?.invoke(context)
    }

    fun apiVersion(): Int = xposed.getApiVersion()

    fun logInfo(msg: String) {
        runCatching { xposed.log(Log.INFO, TAG, msg) }
    }

    fun logWarn(msg: String, tr: Throwable? = null) {
        runCatching {
            if (tr != null) xposed.log(Log.WARN, TAG, msg, tr)
            else xposed.log(Log.WARN, TAG, msg)
        }
    }

    @Synchronized
    fun hookExecutable(
        hookId: String,
        executable: Executable,
        priority: Int = XposedInterface.PRIORITY_DEFAULT,
        hooker: XposedInterface.Hooker,
    ): XposedInterface.HookHandle? {
        return runCatching {
            val builder = xposed.hook(executable)
                .setPriority(priority)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            if (xposed.getApiVersion() >= XposedInterface.API_102) {
                builder.setId(hookId)
            }
            val handle = builder.intercept(hooker)
            installedHandles.add(handle)
            handle
        }.onFailure { err ->
            registry.record(hookId, HookStatus.ERROR, err.javaClass.simpleName)
            logWarn("hook failed id=$hookId err=${err.javaClass.simpleName}", err)
        }.getOrNull()
    }

    @Synchronized
    fun unhookAll() {
        installedHandles.forEach { handle ->
            runCatching { handle.unhook() }
        }
        installedHandles.clear()
    }

    @Synchronized
    fun handleCount(): Int = installedHandles.size

    companion object {
        const val TAG = "WPIOS"
    }
}
