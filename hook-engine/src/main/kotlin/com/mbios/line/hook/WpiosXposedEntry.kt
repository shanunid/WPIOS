package com.mbios.line.hook

import android.app.Application
import android.app.Instrumentation
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Build
import com.mbios.line.contract.ConfigAckPayload
import com.mbios.line.contract.ConfigSnapshotContract
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.ObservedTargetInfo
import com.mbios.line.contract.Redaction
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.hook.media.MediaHookModules
import com.mbios.line.hook.notif.VaultAndNotifHookModules
import com.mbios.line.hook.privacy.PrivacyHookModules
import com.mbios.line.hook.ui.UiHookModules
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedModule
import io.github.libxposed.api.XposedModuleInterface.HotReloadedParam
import io.github.libxposed.api.XposedModuleInterface.HotReloadingParam
import io.github.libxposed.api.XposedModuleInterface.ModuleLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageLoadedParam
import io.github.libxposed.api.XposedModuleInterface.PackageReadyParam
import java.io.File
import java.lang.ref.WeakReference
import java.lang.reflect.Executable
import java.util.concurrent.atomic.AtomicBoolean

/**
 * libxposed API 102 module entry point (listed in META-INF/xposed/java_init.list).
 *
 * Invariants:
 * - Parameterless public constructor with zero initialization work.
 * - Fails closed on WhatsApp version/code/cert mismatch (disables all hooks).
 * - Never retains Activity references or performs network/root/dynamic-code operations.
 * - Zero fabricated WhatsApp hook targets: all 27 registered hook modules (#1-#17, #18-#19,
 *   #20, #23, #30-#33, #36-#37) remain evidence-gated and return UNVERIFIED_ANCHOR until
 *   concrete interceptors are implemented against verified inner anchors in docs/rea-evidence.md.
 */
public class WpiosXposedEntry : XposedModule() {
    @Volatile
    private var currentProcessName: String = ""

    @Volatile
    private var modulePkgName: String = ""

    private val bootstrapInstalled = AtomicBoolean(false)
    private val runtimeInitialized = AtomicBoolean(false)

    private val anchorResolver = AnchorResolver()
    private val configReader = ConfigReader()
    private val rateLimiter = RateLimiter(capacity = 30, refillTokens = 10, refillPeriodMs = 1_000L)
    private val registry = HookRegistry(
        modules = PrivacyHookModules.createAll() +
            UiHookModules.createAll() +
            MediaHookModules.createAll() +
            VaultAndNotifHookModules.createAll(),
    )

    private class DelegatingCrashCounterStore(
        @Volatile var delegate: CrashCounterStore,
    ) : CrashCounterStore {
        override fun load(): CrashGuardState = delegate.load()
        override fun save(state: CrashGuardState) = delegate.save(state)
    }

    private val crashCounterStore = DelegatingCrashCounterStore(InMemoryCrashCounterStore())
    private val bootLoopGuard = BootLoopGuard(crashCounterStore)

    @Volatile
    private var healthReporter: HookHealthReporter = HookHealthReporter()

    @Volatile
    private var hotReloadController: HotReloadController = HotReloadController(bootLoopGuard, configReader)

    @Volatile
    private var ackSender: AckSender? = null

    @Volatile
    private var bootstrapHandle: XposedInterface.HookHandle? = null

    @Volatile
    private var lastApplicationRef: WeakReference<Application>? = null

    @Volatile
    private var lastClassLoaderRef: WeakReference<ClassLoader>? = null

    @Volatile
    private var observedTargetInfo: ObservedTargetInfo? = null

    @Volatile
    private var remotePrefsRef: SharedPreferences? = null

    @Volatile
    private var prefsChangeListener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    private val hookLogger = object : HookLogger {
        override fun log(level: Int, tag: String, message: String, error: Throwable?) {
            val safeMsg = Redaction.redact(message)
            if (error != null) {
                this@WpiosXposedEntry.log(level, tag, safeMsg, error)
            } else {
                this@WpiosXposedEntry.log(level, tag, safeMsg)
            }
        }
    }

    override fun onModuleLoaded(param: ModuleLoadedParam) {
        if (param.isSystemServer) return
        currentProcessName = param.processName
        modulePkgName = runCatching { moduleApplicationInfo.packageName }.getOrDefault("")
        healthReporter = HookHealthReporter(logger = hookLogger)
        hotReloadController = HotReloadController(bootLoopGuard, configReader)
        if (modulePkgName.isNotBlank()) {
            ackSender = AckSender(modulePkgName, hookLogger)
        }
    }

    override fun onPackageLoaded(param: PackageLoadedParam) {
        if (!param.isFirstPackage || param.packageName != TargetVersion.PACKAGE_NAME) return
        if (!bootstrapInstalled.compareAndSet(false, true)) return

        // Use public Android SDK Instrumentation.callApplicationOnCreate instead of private
        // ActivityThread reflection to obtain Application context cleanly.
        runCatching {
            val method = Instrumentation::class.java.getDeclaredMethod(
                "callApplicationOnCreate",
                Application::class.java,
            )
            bootstrapHandle = hook(method)
                .setId("wpios.bootstrap.app_create")
                .setPriority(XposedInterface.PRIORITY_DEFAULT)
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept { chain ->
                    val result = chain.proceed()
                    val app = chain.getArg(0) as? Application
                    if (app != null &&
                        app.packageName == TargetVersion.PACKAGE_NAME &&
                        runtimeInitialized.compareAndSet(false, true)
                    ) {
                        runCatching { bootstrapHandle?.unhook() }
                        bootstrapHandle = null
                        val resolvedLoader = app.classLoader ?: param.defaultClassLoader
                        lastApplicationRef = WeakReference(app)
                        lastClassLoaderRef = WeakReference(resolvedLoader)
                        runCatching { initializeForApplication(app, resolvedLoader) }
                            .onFailure { err ->
                                runCatching { bootLoopGuard.recordCrash() }
                                hookLogger.log(HookLogger.LEVEL_ERROR, TAG, "Runtime init failed", err)
                            }
                    }
                    result
                }
        }.onFailure { err ->
            bootstrapInstalled.set(false)
            hookLogger.log(HookLogger.LEVEL_ERROR, TAG, "Bootstrap hook failed", err)
        }
    }

    override fun onPackageReady(param: PackageReadyParam) {
        if (!param.isFirstPackage || param.packageName != TargetVersion.PACKAGE_NAME) return
        if (!runtimeInitialized.get()) {
            hookLogger.log(
                HookLogger.LEVEL_WARN,
                TAG,
                "Package ready before Application.onCreate capture; awaiting bootstrap callback",
            )
        }
    }

    override fun onHotReloading(param: HotReloadingParam): Boolean {
        val state = hotReloadController.prepareReload() ?: return false
        param.setSavedInstanceState(state)
        unregisterRemotePrefsListener()
        ackSender?.shutdown()
        return true
    }

    override fun onHotReloaded(param: HotReloadedParam) {
        val oldAdapters = param.oldHookHandles.map { LibxposedHandleAdapter(it) }
        val registryAdapters = registry.allHandlesSnapshot()
        registry.uninstallAll()
        anchorResolver.reset()
        val unhooked = hotReloadController.completeReload(
            savedState = param.savedInstanceState,
            oldHandles = oldAdapters + registryAdapters,
        )
        bootstrapHandle = null
        bootstrapInstalled.set(false)
        runtimeInitialized.set(false)
        val existingApp = lastApplicationRef?.get()
        val existingLoader = lastClassLoaderRef?.get() ?: existingApp?.classLoader
        if (existingApp != null && existingLoader != null) {
            if (modulePkgName.isNotBlank()) {
                ackSender = AckSender(modulePkgName, hookLogger)
            }
            runtimeInitialized.set(true)
            runCatching { initializeForApplication(existingApp, existingLoader) }
                .onFailure { err ->
                    runCatching { bootLoopGuard.recordCrash() }
                    hookLogger.log(HookLogger.LEVEL_ERROR, TAG, "Hot reload re-init failed", err)
                }
        } else {
            // Note: on cross-generation hot reload, Application.onCreate() has already run;
            // Steps 6.4/6.5 hook modules should replace hooks atomically via oldHandle.replaceHook().
            hookLogger.log(
                HookLogger.LEVEL_WARN,
                TAG,
                "Hot reload gen=${hotReloadController.currentGeneration()} unhooked=$unhooked (awaiting hook replacement / next cold start)",
            )
        }
    }

    private fun initializeForApplication(app: Application, classLoader: ClassLoader) {
        hotReloadController.beginTransaction()
        try {
            val guardFile = File(app.noBackupFilesDir, GUARD_FILENAME)
            crashCounterStore.delegate = FileCrashCounterStore(guardFile)

            val observed = readObservedTargetInfo(app)
            if (observed == null) {
                healthReporter.reportGlobalSafeMode(
                    ErrorCode.VERSION_MISMATCH,
                    "Unable to read target PackageInfo for ${TargetVersion.PACKAGE_NAME}",
                )
                return
            }
            val verification = TargetVersion.verify(observed)
            if (verification is TargetVerificationResult.Rejected) {
                healthReporter.reportGlobalSafeMode(verification.code, verification.reason)
                dispatchAckIfPossible(
                    app = app,
                    observed = observed,
                    safeModeActive = true,
                )
                return
            }

            val prefs = runCatching {
                getRemotePreferences(ConfigSnapshotContract.REMOTE_PREFS_GROUP)
            }.getOrNull()
            if (prefs != null) {
                observedTargetInfo = observed
                registerRemotePrefsListener(prefs)
            }
            val configOutcome = configReader.readFromPreferences(prefs)
            val activeConfig = when (configOutcome) {
                is ConfigReadOutcome.Accepted -> configOutcome.envelope.config
                is ConfigReadOutcome.Fallback -> {
                    hookLogger.log(
                        HookLogger.LEVEL_WARN,
                        TAG,
                        "Cold-start config fallback (${configOutcome.errorCode}): ${configOutcome.reason}",
                    )
                    healthReporter.reportGlobalSafeMode(configOutcome.errorCode, configOutcome.reason)
                    configOutcome.config
                }
            }

            val safeMode = bootLoopGuard.isSafeModeActive()
            if (safeMode) {
                healthReporter.reportGlobalSafeMode(
                    ErrorCode.HOOK_SAFE_MODE_ACTIVE,
                    "BootLoopGuard latched safe mode",
                )
            }

            val context = HookInstallContext(
                config = activeConfig,
                processName = currentProcessName.ifBlank { observed.packageName },
                classLookup = ReflectiveClassLookup(classLoader),
                anchorResolver = anchorResolver,
                healthReporter = healthReporter,
                rateLimiter = rateLimiter,
                logger = hookLogger,
            )
            registry.installAll(context = context, safeModeActive = safeMode)
            dispatchAckIfPossible(
                app = app,
                observed = observed,
                safeModeActive = safeMode,
            )
        } finally {
            hotReloadController.endTransaction()
        }
    }

    private fun registerRemotePrefsListener(prefs: SharedPreferences) {
        unregisterRemotePrefsListener()
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { changedPrefs, key ->
            if (key != null && key != ConfigSnapshotContract.SNAPSHOT_PREFS_KEY) return@OnSharedPreferenceChangeListener
            val app = lastApplicationRef?.get() ?: return@OnSharedPreferenceChangeListener
            val classLoader = lastClassLoaderRef?.get() ?: app.classLoader
            val observed = observedTargetInfo ?: readObservedTargetInfo(app) ?: return@OnSharedPreferenceChangeListener
            val verification = TargetVersion.verify(observed)
            if (verification is TargetVerificationResult.Rejected) {
                healthReporter.reportGlobalSafeMode(verification.code, verification.reason)
                return@OnSharedPreferenceChangeListener
            }
            when (val outcome = configReader.readFromPreferences(changedPrefs)) {
                is ConfigReadOutcome.Accepted -> {
                    val safeMode = bootLoopGuard.isSafeModeActive()
                    hookLogger.log(
                        HookLogger.LEVEL_INFO,
                        TAG,
                        "Remote config update accepted rev=${outcome.envelope.revision} safeMode=$safeMode",
                    )
                    if (classLoader != null) {
                        val context = HookInstallContext(
                            config = outcome.envelope.config,
                            processName = currentProcessName.ifBlank { observed.packageName },
                            classLookup = ReflectiveClassLookup(classLoader),
                            anchorResolver = anchorResolver,
                            healthReporter = healthReporter,
                            rateLimiter = rateLimiter,
                            logger = hookLogger,
                        )
                        registry.uninstallAll()
                        registry.installAll(context = context, safeModeActive = safeMode)
                    }
                    dispatchAckIfPossible(app = app, observed = observed, safeModeActive = safeMode)
                }
                is ConfigReadOutcome.Fallback -> {
                    hookLogger.log(
                        HookLogger.LEVEL_WARN,
                        TAG,
                        "Remote config update rejected (${outcome.errorCode}): ${outcome.reason}",
                    )
                }
            }
        }
        remotePrefsRef = prefs
        prefsChangeListener = listener
        runCatching {
            prefs.registerOnSharedPreferenceChangeListener(listener)
            hookLogger.log(HookLogger.LEVEL_INFO, TAG, "Registered RemotePreferences change listener")
        }.onFailure { err ->
            hookLogger.log(HookLogger.LEVEL_WARN, TAG, "Failed registering RemotePreferences listener", err)
        }
    }

    private fun unregisterRemotePrefsListener() {
        val prefs = remotePrefsRef
        val listener = prefsChangeListener
        if (prefs != null && listener != null) {
            runCatching { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        }
        remotePrefsRef = null
        prefsChangeListener = null
    }

    private fun dispatchAckIfPossible(
        app: Application,
        observed: ObservedTargetInfo,
        safeModeActive: Boolean,
    ) {
        val envelope = configReader.lastAcceptedEnvelope() ?: return
        val sender = ackSender ?: return
        val ack = ConfigAckPayload(
            revision = envelope.revision,
            nonce = envelope.nonce,
            appliedHash = envelope.payloadHash,
            processName = currentProcessName.ifBlank { observed.packageName },
            targetVersionName = observed.versionName,
            targetVersionCode = observed.longVersionCode,
            safeModeActive = safeModeActive,
            hookHealthSummary = healthReporter.snapshotEntries(),
            reportedAtEpochMs = System.currentTimeMillis(),
        )
        sender.sendAsync(app, ack)
    }

    private fun readObservedTargetInfo(app: Application): ObservedTargetInfo? = runCatching {
        val pm = app.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(
                TargetVersion.PACKAGE_NAME,
                PackageManager.PackageInfoFlags.of(flags.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(TargetVersion.PACKAGE_NAME, flags)
        }
        val signingInfo = pkgInfo.signingInfo
        val activeSigners = if (signingInfo == null || signingInfo.hasMultipleSigners()) {
            emptyList()
        } else {
            // apkContentsSigners holds the exact OS-verified active signer for this API level
            // (legacy key on API 30-32, rotated v3.1 key on API 33+).
            val apkSigners = signingInfo.apkContentsSigners
            if (apkSigners != null && apkSigners.size == 1) {
                listOf(TargetVersion.sha256Hex(apkSigners[0].toByteArray()))
            } else {
                emptyList()
            }
        }
        ObservedTargetInfo(
            packageName = pkgInfo.packageName,
            versionName = pkgInfo.versionName.orEmpty(),
            longVersionCode = pkgInfo.longVersionCode,
            deviceApiLevel = Build.VERSION.SDK_INT,
            signingCertSha256List = activeSigners,
        )
    }.getOrNull()

    private class LibxposedHandleAdapter(
        private val handle: XposedInterface.HookHandle,
    ) : HookHandleAdapter {
        override val executableKey: String = handle.executable.toGenericString()
        override fun unhook() {
            handle.unhook()
        }
    }

    private class ReflectiveClassLookup(
        private val classLoader: ClassLoader,
    ) : ClassLookup {
        override fun findClass(name: String): Class<*>? =
            runCatching { classLoader.loadClass(name) }.getOrNull()

        override fun declaredExecutables(className: String): List<ExecutableDescriptor> {
            val clazz = findClass(className) ?: return emptyList()
            val methods: List<Executable> = runCatching { clazz.declaredMethods.toList() }.getOrDefault(emptyList())
            val ctors: List<Executable> = runCatching { clazz.declaredConstructors.toList() }.getOrDefault(emptyList())
            val allExecs: List<Executable> = methods + ctors
            return allExecs.mapNotNull { exec ->
                // Guard per executable so one unresolvable type/signature on an obfuscated WA
                // class never aborts discovery of verified sibling methods.
                runCatching {
                    val declName = exec.declaringClass.name
                    val mName = if (exec is java.lang.reflect.Method) exec.name else "<init>"
                    val retName = if (exec is java.lang.reflect.Method) exec.returnType.name else "void"
                    val paramNames = exec.parameterTypes.map(Class<*>::getName)
                    val isStaticFlag = java.lang.reflect.Modifier.isStatic(exec.modifiers)
                    val sigKey = runCatching { exec.toGenericString() }.getOrElse { exec.toString() }
                    object : ExecutableDescriptor {
                        override val signatureKey: String = sigKey
                        override val declaringClassName: String = declName
                        override val methodName: String = mName
                        override val returnTypeName: String = retName
                        override val parameterTypeNames: List<String> = paramNames
                        override val isStatic: Boolean = isStaticFlag
                    }
                }.getOrNull()
            }
        }
    }

    companion object {
        private const val TAG = "WpiosXposedEntry"
        private const val GUARD_FILENAME = "wpios_bootloop_guard.state"
    }
}
