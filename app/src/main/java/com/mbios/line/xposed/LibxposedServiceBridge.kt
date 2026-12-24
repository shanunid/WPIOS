package com.mbios.line.xposed

import android.os.Bundle
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogTag
import io.github.libxposed.service.HookedTarget
import io.github.libxposed.service.HotReloadResult
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

data class RunningTargetInfo(
    val uid: Int,
    val pid: Int,
    val processName: String,
    val stateLabel: String,
    val loadedVersionCode: Long,
)

data class LibxposedStatus(
    val bound: Boolean = false,
    val frameworkName: String = "",
    val frameworkVersion: String = "",
    val frameworkVersionCode: Long = 0L,
    val apiVersion: Int = 0,
    val supportsRemotePrefs: Boolean = false,
    val supportsHotReload: Boolean = false,
    val scopePackages: List<String> = emptyList(),
    val runningTargets: List<RunningTargetInfo> = emptyList(),
    val lastHotReloadStatus: String? = null,
    val lastHotReloadMessage: String? = null,
    val lastError: String? = null,
) {
    val isTargetInScope: Boolean
        get() = TargetVersion.TARGET_PACKAGE in scopePackages

    val isTargetRunning: Boolean
        get() = runningTargets.any { it.processName == TargetVersion.TARGET_PACKAGE }

    val displayLabel: String
        get() = if (bound) {
            "${frameworkName.ifBlank { "libxposed" }} API $apiVersion"
        } else {
            "inactive"
        }
}

/**
 * Controller-side bridge for io.github.libxposed.service (API 101 & 102).
 * Handles RemotePreferences config sync, dynamic scope requests, running target queries,
 * and atomic hot reload requests against Vector / modern LSPosed.
 */
object LibxposedServiceBridge {
    private val registered = AtomicBoolean(false)

    @Volatile
    private var activeService: XposedService? = null

    @Volatile
    private var pendingSyncToken: String = ""

    private val _status = MutableStateFlow(LibxposedStatus())
    val status: StateFlow<LibxposedStatus> = _status.asStateFlow()

    fun register() {
        if (!registered.compareAndSet(false, true)) return
        runCatching {
            XposedServiceHelper.registerListener(object : XposedServiceHelper.OnServiceListener {
                override fun onServiceBind(service: XposedService) {
                    activeService = service
                    val name = runCatching { service.frameworkName }.getOrDefault("libxposed")
                    val api = runCatching { service.apiVersion }.getOrDefault(0)
                    ModuleBridge.updateFromService(active = true, apiVersion = api, frameworkName = name)
                    commitSyncTokenIfReady()
                    refreshStatus()
                    AppLog.i(
                        LogTag.CHANNEL,
                        "libxposed bound framework=$name api=$api",
                    )
                }

                override fun onServiceDied(service: XposedService) {
                    if (activeService === service) {
                        activeService = null
                        ModuleBridge.updateFromService(active = false, apiVersion = 0, frameworkName = "")
                        _status.value = LibxposedStatus()
                        AppLog.w(LogTag.CHANNEL, "libxposed service disconnected")
                    }
                }
            })
        }.onFailure { err ->
            AppLog.w(LogTag.CHANNEL, "libxposed listener registration skipped", throwable = err)
        }
    }

    fun snapshot(): LibxposedStatus = _status.value

    fun refreshStatus(): LibxposedStatus {
        val service = activeService
        if (service == null) {
            val empty = LibxposedStatus()
            _status.value = empty
            return empty
        }
        return runCatching {
            val name = service.frameworkName
            val version = service.frameworkVersion
            val versionCode = service.frameworkVersionCode
            val api = service.getApiVersion()
            val props = service.frameworkProperties
            val remoteCap = (props and XposedService.PROP_CAP_REMOTE) != 0L
            val scope = runCatching { service.scope.toList() }.getOrDefault(emptyList())
            val targets = if (service.getApiVersion() >= XposedService.API_102) {
                runCatching {
                    service.getRunningTargets().map { t ->
                        RunningTargetInfo(
                            uid = t.uid,
                            pid = t.pid,
                            processName = t.processName,
                            stateLabel = t.state.name.lowercase(),
                            loadedVersionCode = t.loadedVersionCode,
                        )
                    }
                }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val next = LibxposedStatus(
                bound = true,
                frameworkName = name,
                frameworkVersion = version,
                frameworkVersionCode = versionCode,
                apiVersion = api,
                supportsRemotePrefs = remoteCap,
                supportsHotReload = api >= XposedService.API_102,
                scopePackages = scope,
                runningTargets = targets,
                lastHotReloadStatus = _status.value.lastHotReloadStatus,
                lastHotReloadMessage = _status.value.lastHotReloadMessage,
            )
            ModuleBridge.updateFromService(active = true, apiVersion = api, frameworkName = name)
            _status.value = next
            next
        }.getOrElse { err ->
            val degraded = _status.value.copy(lastError = err.javaClass.simpleName)
            _status.value = degraded
            degraded
        }
    }

    fun publishSyncToken(token: String) {
        if (token.isBlank()) return
        pendingSyncToken = token
        commitSyncTokenIfReady()
    }

    private fun commitSyncTokenIfReady() {
        val service = activeService ?: return
        val token = pendingSyncToken
        if (token.isBlank()) return
        runCatching {
            val props = service.frameworkProperties
            if ((props and XposedService.PROP_CAP_REMOTE) == 0L) return@runCatching
            val prefs = service.getRemotePreferences(ProviderContract.REMOTE_PREFS_GROUP)
            if (prefs.getString(ProviderContract.REMOTE_KEY_SYNC_TOKEN, null) != token) {
                prefs.edit()
                    .putString(ProviderContract.REMOTE_KEY_SYNC_TOKEN, token)
                    .commit()
            }
        }
    }

    fun writeRemoteConfig(
        configJson: String,
        schemaVersion: Int,
        revision: Long,
        correlationId: String,
    ): Result<Boolean> {
        val service = activeService
            ?: return Result.failure(IllegalStateException("libxposed_service_unbound"))
        return runCatching {
            val props = service.frameworkProperties
            if ((props and XposedService.PROP_CAP_REMOTE) == 0L) {
                return@runCatching false
            }
            val prefs = service.getRemotePreferences(ProviderContract.REMOTE_PREFS_GROUP)
            val editor = prefs.edit()
                .putString(ProviderContract.REMOTE_KEY_CONFIG_JSON, configJson)
                .putInt(ProviderContract.REMOTE_KEY_SCHEMA_VERSION, schemaVersion)
                .putLong(ProviderContract.REMOTE_KEY_CONFIG_REVISION, revision)
                .putString(ProviderContract.REMOTE_KEY_CORRELATION_ID, correlationId)
                .putLong(ProviderContract.REMOTE_KEY_UPDATED_AT, System.currentTimeMillis())
            val token = pendingSyncToken
            if (token.isNotBlank()) {
                editor.putString(ProviderContract.REMOTE_KEY_SYNC_TOKEN, token)
            }
            editor.commit()
        }.onSuccess { ok ->
            if (ok) {
                AppLog.i(
                    LogTag.CHANNEL,
                    "remote_prefs commit ok rev=$revision",
                    correlationId = correlationId,
                )
            }
        }.onFailure { err ->
            AppLog.w(
                LogTag.CHANNEL,
                "remote_prefs commit failed",
                throwable = err,
                correlationId = correlationId,
            )
        }
    }

    fun requestTargetScope(
        packageName: String = TargetVersion.TARGET_PACKAGE,
        onComplete: (approved: Boolean, message: String) -> Unit,
    ) {
        val service = activeService
        if (service == null) {
            onComplete(false, "service_unbound")
            return
        }
        runCatching {
            service.requestScope(
                listOf(packageName),
                object : XposedService.OnScopeEventListener {
                    override fun onScopeRequestApproved(approved: MutableList<String>) {
                        refreshStatus()
                        AppLog.i(LogTag.CHANNEL, "scope approved count=${approved.size}")
                        onComplete(packageName in approved, "approved")
                    }

                    override fun onScopeRequestFailed(message: String) {
                        AppLog.w(LogTag.CHANNEL, "scope request rejected")
                        onComplete(false, message)
                    }
                },
            )
        }.onFailure { err ->
            onComplete(false, err.javaClass.simpleName)
        }
    }

    fun triggerHotReload(
        targetPackage: String = TargetVersion.TARGET_PACKAGE,
        revision: Long,
        correlationId: String,
        onResult: (status: String, message: String?) -> Unit,
    ) {
        val service = activeService
        if (service == null) {
            onResult("unbound", null)
            return
        }
        if (service.getApiVersion() < XposedService.API_102) {
            onResult("unsupported_api_${service.getApiVersion()}", null)
            return
        }
        runCatching {
            val targets: List<HookedTarget> = service.getRunningTargets()
            val target = targets.firstOrNull { it.processName == targetPackage }
            if (target == null) {
                onResult("not_running", null)
                return
            }
            val extras = Bundle().apply {
                putString(ProviderContract.EXTRA_CORRELATION_ID, correlationId)
                putLong(ProviderContract.EXTRA_CONFIG_REVISION, revision)
            }
            service.hotReloadModule(target, extras) { _, result: HotReloadResult ->
                val statusName = result.status.name.lowercase()
                _status.value = _status.value.copy(
                    lastHotReloadStatus = statusName,
                    lastHotReloadMessage = result.message,
                )
                refreshStatus()
                AppLog.i(
                    LogTag.APPLY,
                    "hot_reload finished status=$statusName",
                    correlationId = correlationId,
                )
                onResult(statusName, result.message)
            }
        }.onFailure { err ->
            val msg = err.javaClass.simpleName
            _status.value = _status.value.copy(lastHotReloadStatus = "failed", lastHotReloadMessage = msg)
            onResult("failed", msg)
        }
    }
}
