package com.mbios.line.xposed

import android.annotation.SuppressLint
import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.os.Build
import android.util.Log
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.schema.ConfigSchema
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface

/**
 * Modern libxposed API 101/102 module entry point declared in META-INF/xposed/java_init.list.
 * Supports:
 * - Zero-restart live config updates via framework RemotePreferences listener
 * - Revision-merged in-WhatsApp quick-control overrides (via injected Home/Settings menu)
 * - Content-free reload ping & correlated telemetry ACK
 * - API 102 atomic hot reload (onHotReloading / onHotReloaded)
 * - Verified stock WhatsApp 2.27.1.71 interface & privacy hooks
 */
class WpiosXposedEntry : XposedModule() {
    private val registry = HookRegistry()
    private val repliedTracker = RepliedJidTracker()

    @Volatile
    private var currentConfig: ConfigSchema = ConfigSchema.default()

    @Volatile
    private var currentRevision: Long = 0L

    @Volatile
    private var syncToken: String = ""

    @Volatile
    private var remoteConfigPair: Pair<ConfigSchema, Long>? = null

    @Volatile
    private var inAppOverridePair: Pair<ConfigSchema, Long>? = null

    @Volatile
    private var installContext: HookInstallContext? = null

    @Volatile
    private var remotePrefs: SharedPreferences? = null

    @Volatile
    private var targetClassLoader: ClassLoader? = null

    @Volatile
    private var hostApp: Application? = null

    @Volatile
    private var reloadReceiver: BroadcastReceiver? = null

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { prefs, key ->
        if (key == ProviderContract.REMOTE_KEY_SYNC_TOKEN || key == null) {
            runCatching {
                syncToken = prefs.getString(ProviderContract.REMOTE_KEY_SYNC_TOKEN, "").orEmpty()
            }
        }
        if (key == ProviderContract.REMOTE_KEY_CONFIG_JSON ||
            key == ProviderContract.REMOTE_KEY_CONFIG_REVISION ||
            key == null
        ) {
            refreshConfigFromRemotePrefs(prefs)
        }
    }

    override fun onModuleLoaded(param: XposedModuleInterface.ModuleLoadedParam) {
        log(
            Log.INFO,
            HookInstallContext.TAG,
            "loaded fw=$frameworkName fwVer=$frameworkVersion api=${getApiVersion()} proc=${param.processName}",
        )
    }

    override fun onPackageReady(param: XposedModuleInterface.PackageReadyParam) {
        val pkg = param.packageName
        if (pkg != TargetVersion.TARGET_PACKAGE) return
        targetClassLoader = param.classLoader
        attachRemotePreferences()
        installAllHooks(param.classLoader)
        hookApplicationCreate()
    }

    override fun onHotReloading(param: XposedModuleInterface.HotReloadingParam): Boolean {
        runCatching {
            remotePrefs?.unregisterOnSharedPreferenceChangeListener(prefsListener)
        }
        runCatching {
            val app = hostApp
            val recv = reloadReceiver
            if (app != null && recv != null) {
                app.unregisterReceiver(recv)
            }
        }
        reloadReceiver = null
        // Remove views injected by this generation and restore stock views.
        runCatching { IosHomePilot.cleanupAll() }
        runCatching { WpiosInAppSettings.cleanupAll() }
        param.setSavedInstanceState("rev=$currentRevision")
        repliedTracker.clear()
        log(Log.INFO, HookInstallContext.TAG, "hotReloading ready rev=$currentRevision")
        return true
    }

    override fun onHotReloaded(param: XposedModuleInterface.HotReloadedParam) {
        param.oldHookHandles.forEach { handle ->
            runCatching { handle.unhook() }
        }
        val saved = param.savedInstanceState as? String
        log(Log.INFO, HookInstallContext.TAG, "hotReloaded state=${saved.orEmpty()}")
        val app = resolveCurrentApplication()
        if (app != null) {
            hostApp = app
            targetClassLoader = app.classLoader
            inAppOverridePair = HookConfigReader.readInAppOverride(app)
        }
        attachRemotePreferences()
        recomputeEffectiveConfig("hotReload")
        val cl = targetClassLoader ?: Thread.currentThread().contextClassLoader
        if (cl != null) {
            installAllHooks(cl)
        }
        if (app != null) {
            registerHotReloadReceiver(app)
        }
    }

    @SuppressLint("PrivateApi", "DiscouragedPrivateApi")
    private fun resolveCurrentApplication(): Application? = runCatching {
        val at = Class.forName("android.app.ActivityThread")
        val method = at.getDeclaredMethod("currentApplication").apply { isAccessible = true }
        method.invoke(null) as? Application
    }.getOrNull()

    private fun attachRemotePreferences() {
        runCatching {
            val prefs = getRemotePreferences(ProviderContract.REMOTE_PREFS_GROUP)
            remotePrefs = prefs
            prefs.registerOnSharedPreferenceChangeListener(prefsListener)
            refreshConfigFromRemotePrefs(prefs)
        }.onFailure { err ->
            log(
                Log.WARN,
                HookInstallContext.TAG,
                "remotePrefs unavailable (${err.javaClass.simpleName}); using fallback defaults",
            )
            remoteConfigPair = HookConfigReader.loadBestEffort(context = hostApp, remotePrefs = null) to 0L
            recomputeEffectiveConfig("fallback")
        }
    }

    private fun refreshConfigFromRemotePrefs(prefs: SharedPreferences) {
        runCatching {
            val token = prefs.getString(ProviderContract.REMOTE_KEY_SYNC_TOKEN, null)
            if (!token.isNullOrBlank()) syncToken = token
        }
        val loaded = HookConfigReader.readFromRemotePrefs(prefs) ?: return
        remoteConfigPair = loaded
        recomputeEffectiveConfig("remotePrefs")
    }

    private fun recomputeEffectiveConfig(source: String) {
        val selected = HookConfigReader.selectEffectiveConfig(
            remote = remoteConfigPair,
            inAppOverride = inAppOverridePair,
        )
        currentConfig = selected.first
        currentRevision = selected.second
        log(
            Log.INFO,
            HookInstallContext.TAG,
            "config effective source=$source rev=$currentRevision master=${selected.first.masterEnabled}",
        )
    }

    private fun applyInAppOverride(context: Context, next: ConfigSchema) {
        val rev = System.currentTimeMillis()
        val normalized = next.normalized()
        inAppOverridePair = normalized to rev
        HookConfigReader.writeInAppOverride(context, normalized, rev)
        recomputeEffectiveConfig("inAppMenu")
    }

    private fun resetInAppOverrides(context: Context) {
        inAppOverridePair = null
        HookConfigReader.clearInAppOverride(context)
        recomputeEffectiveConfig("inAppReset")
    }

    private fun installAllHooks(classLoader: ClassLoader) {
        installContext?.unhookAll()
        registry.clear()
        val ctx = HookInstallContext(
            xposed = this,
            registry = registry,
            repliedTracker = repliedTracker,
            configSupplier = { currentConfig },
            revisionSupplier = { currentRevision },
            syncTokenSupplier = { syncToken },
            configUpdater = { context, next -> applyInAppOverride(context, next) },
            overrideResetter = { context -> resetInAppOverrides(context) },
        )
        installContext = ctx
        InterfaceHooks.install(classLoader, ctx)
        PrivacyHooks.install(classLoader, ctx)
        MessagingHooks.install(classLoader, ctx)
        log(
            Log.INFO,
            HookInstallContext.TAG,
            "hooks installed (${registry.summaryLine(getApiVersion(), currentRevision)}) handles=${ctx.handleCount()}",
        )
    }

    private fun hookApplicationCreate() {
        val onCreate = SignatureScanner.findDeclaredMethodOrNull(Application::class.java, "onCreate")
            ?: return
        val ctx = installContext ?: return
        ctx.hookExecutable(
            hookId = "core.app_create",
            executable = onCreate,
            hooker = XposedInterface.Hooker { chain ->
                val res = chain.proceed()
                val app = chain.thisObject as? Application ?: return@Hooker res
                hostApp = app
                inAppOverridePair = HookConfigReader.readInAppOverride(app)
                if (remotePrefs == null && remoteConfigPair == null) {
                    remoteConfigPair = HookConfigReader.loadBestEffort(app, remotePrefs = null) to 0L
                }
                recomputeEffectiveConfig("appCreate")
                registerHotReloadReceiver(app)
                res
            },
        )
    }

    // >= TIRAMISU passes RECEIVER_EXPORTED for content-free reload ping intents; config is always read from RemotePreferences.
    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private fun registerHotReloadReceiver(app: Application) {
        if (reloadReceiver != null) return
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
                val prefs = remotePrefs
                if (prefs != null) {
                    refreshConfigFromRemotePrefs(prefs)
                } else {
                    remoteConfigPair = HookConfigReader.loadBestEffort(context, remotePrefs = null) to 0L
                    recomputeEffectiveConfig("pingFallback")
                }
                sendModuleState(
                    context = context,
                    state = ProviderContract.STATE_APPLIED,
                    reason = registry.summaryLine(getApiVersion(), currentRevision),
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
            reloadReceiver = receiver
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
            runCatching { context.sendBroadcast(reply) }
        }
    }
}
