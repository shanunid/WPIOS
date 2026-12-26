package com.mbios.line.data.ipc

import android.content.pm.PackageManager
import com.mbios.line.contract.TargetVersion
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Primary XposedService lifecycle holder (never relies solely on fragile root-CLI probing).
 * Also checks debug/release coexistence so users never leave both scopes active in LSPosed.
 */
class XposedServiceBridge(
    private val appPackageName: String,
    private val packageManager: PackageManager,
) : RemotePrefsGateway {
    @Volatile
    private var service: XposedService? = null

    private val _status = MutableStateFlow(XposedServiceStatus())
    val status: StateFlow<XposedServiceStatus> = _status.asStateFlow()

    private val listener = object : XposedServiceHelper.OnServiceListener {
        override fun onServiceBind(service: XposedService) {
            this@XposedServiceBridge.service = service
            val props = runCatching { service.frameworkProperties }.getOrDefault(0L)
            val remoteCapable = (props and XposedService.PROP_CAP_REMOTE) != 0L
            val scope = runCatching { service.scope.orEmpty() }.getOrDefault(emptyList())
            val frameworkName = runCatching { service.frameworkName.orEmpty() }.getOrDefault("")
            val apiVersion = runCatching { service.apiVersion }.getOrDefault(0)
            _status.value = XposedServiceStatus(
                bound = true,
                frameworkName = frameworkName,
                apiVersion = apiVersion,
                supportsRemotePrefs = remoteCapable,
                scope = scope,
                debugCoexistenceWarning = detectCoexistenceWarning(),
            )
        }

        override fun onServiceDied(service: XposedService) {
            if (this@XposedServiceBridge.service === service) {
                this@XposedServiceBridge.service = null
            }
            _status.value = XposedServiceStatus(
                bound = false,
                debugCoexistenceWarning = detectCoexistenceWarning(),
            )
        }
    }

    fun register() {
        XposedServiceHelper.registerListener(listener)
    }

    override val isBound: Boolean
        get() = service != null

    override val supportsRemotePrefs: Boolean
        get() = _status.value.supportsRemotePrefs

    override fun writeSnapshotJson(group: String, key: String, value: String): Boolean {
        val current = service ?: return false
        if (!supportsRemotePrefs) return false
        return runCatching {
            val prefs = current.getRemotePreferences(group) ?: return false
            prefs.edit().putString(key, value).apply()
            true
        }.getOrDefault(false)
    }

    fun isTargetInScope(): Boolean =
        TargetVersion.PACKAGE_NAME in _status.value.scope

    private fun detectCoexistenceWarning(): Boolean {
        val counterpartPkg = if (appPackageName.endsWith(".debug")) {
            appPackageName.removeSuffix(".debug")
        } else {
            "$appPackageName.debug"
        }
        return runCatching {
            packageManager.getPackageInfo(counterpartPkg, 0)
            true
        }.getOrDefault(false)
    }
}
