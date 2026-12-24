package com.mbios.line.ui.state

import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.mbios.line.ControllerApp
import com.mbios.line.core.ErrorCodes
import com.mbios.line.core.LocaleHelper
import com.mbios.line.core.ProviderContract
import com.mbios.line.core.TargetVersion
import com.mbios.line.data.channel.ActiveChannel
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.channel.ModuleStateHub
import com.mbios.line.data.channel.SignatureStatus
import com.mbios.line.data.logging.AppLog
import com.mbios.line.data.logging.LogEntry
import com.mbios.line.data.logging.LogTag
import com.mbios.line.data.root.ModuleEnablement
import com.mbios.line.data.schema.ConfigChange
import com.mbios.line.data.schema.ConfigDiff
import com.mbios.line.data.schema.ConfigSchema
import com.mbios.line.data.schema.FeatureCatalog
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.data.schema.QuickPreset
import com.mbios.line.data.storage.ControllerPrefs
import com.mbios.line.data.storage.LockScope
import com.mbios.line.data.version.TargetVersionReport
import com.mbios.line.xposed.HookHealthSnapshot
import com.mbios.line.xposed.LibxposedServiceBridge
import com.mbios.line.xposed.LibxposedStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import java.util.UUID

sealed interface UiEvent {
    data class ApplyFailedSnackbar(val errorCode: String) : UiEvent
    data class SimpleMessage(val text: String) : UiEvent
    data class ShareIntent(val intent: Intent) : UiEvent
}

data class ControllerUiState(
    val loaded: Boolean = false,
    val prefs: ControllerPrefs = ControllerPrefs(),
    val appliedConfig: ConfigSchema = ConfigSchema.default(),
    val draftConfig: ConfigSchema = ConfigSchema.default(),
    val pendingChanges: List<ConfigChange> = emptyList(),
    val versionReport: TargetVersionReport = TargetVersionReport(
        packageName = TargetVersion.TARGET_PACKAGE,
        expectedVersion = TargetVersion.TARGET_VERSION,
        installedVersion = null,
        matchResult = TargetVersion.MatchResult.NOT_INSTALLED,
        errorCode = ErrorCodes.VERSION_TARGET_NOT_INSTALLED,
    ),
    val applyState: ApplyState = ApplyState.Idle,
    val activeChannel: ActiveChannel = ActiveChannel.PROVIDER,
    val channelReason: String = "initialized",
    val signatureStatus: SignatureStatus = SignatureStatus.UNIFIED_MODULE,
    val moduleEnablement: ModuleEnablement = ModuleEnablement.UNKNOWN,
    val moduleReportedState: String = "unknown",
    val hookHealth: HookHealthSnapshot = HookHealthSnapshot(),
    val libxposedStatus: LibxposedStatus = LibxposedStatus(),
    val hotReloadSupported: Boolean = true,
    val hotReloadRunning: Boolean = false,
    val lsposedManagerInstalled: Boolean = false,
    val hookManagerPackage: String? = null,
    val xposedSelfActive: Boolean = false,
    val xposedApiVersion: Int = 0,
    val installedModuleVersion: String? = null,
    val logEntries: List<LogEntry> = emptyList(),
    val warnErrorCount: Int = 0,
    val errorCount: Int = 0,
    val onboardingStep: Int = 0,
    val rootCheckDenied: Boolean = false,
    val rootChecking: Boolean = false,
    val referenceInstalledVersion: String? = null,
    val selectedFeatureCategory: FeatureCategory = FeatureCategory.INTERFACE,
    val featureSearchQuery: String = "",
    val forceStopCompletedHint: Boolean = false,
    val blockedCheckResults: List<String> = emptyList(),
    val localBackups: List<File> = emptyList(),
    val hideChatAttempts: Int = 0,
    val appLockAttempts: Int = 0,
    val lastStatusSaveCount: Int? = null,
    val activePresetId: String? = null,
) {
    val activeAccentTheme: String
        get() = draftConfig.normalized().interfaceConfig?.activeThemeName ?: "ios_default"

    fun activeCountFor(category: FeatureCategory): Pair<Int, Int> {
        val defs = FeatureCatalog.byCategory(category)
        val enabled = defs.count { it.isEnabled(draftConfig) }
        return enabled to defs.size
    }

    val totalActiveFeatures: Int
        get() = FeatureCatalog.ALL.count { it.isEnabled(draftConfig) }
}

class ControllerViewModel(private val app: ControllerApp) : ViewModel() {
    private val _uiState = MutableStateFlow(ControllerUiState())
    val uiState: StateFlow<ControllerUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<UiEvent>()
    val events: SharedFlow<UiEvent> = _events.asSharedFlow()

    private var launched = false

    init {
        viewModelScope.launch {
            app.prefsStore.prefsFlow.collect { prefs ->
                app.cachedLanguageTag = prefs.languageTag
                _uiState.update { it.copy(prefs = prefs) }
            }
        }
        viewModelScope.launch {
            app.repository.applyState.collect { st ->
                _uiState.update { it.copy(applyState = st) }
            }
        }
        viewModelScope.launch {
            app.repository.activeChannel.collect { ch ->
                _uiState.update { it.copy(activeChannel = ch) }
            }
        }
        viewModelScope.launch {
            app.repository.channelReason.collect { r ->
                _uiState.update { it.copy(channelReason = r) }
            }
        }
        viewModelScope.launch {
            app.repository.signatureStatus.collect { s ->
                _uiState.update { it.copy(signatureStatus = s) }
            }
        }
        viewModelScope.launch {
            app.repository.moduleEnablement.collect { e ->
                _uiState.update { it.copy(moduleEnablement = e) }
            }
        }
        viewModelScope.launch {
            ModuleStateHub.lastState.collect { st ->
                _uiState.update { it.copy(moduleReportedState = st) }
            }
        }
        viewModelScope.launch {
            ModuleStateHub.hookHealth.collect { hh ->
                _uiState.update { it.copy(hookHealth = hh) }
            }
        }
        viewModelScope.launch {
            ModuleStateHub.hotReloadSupported.collect { hr ->
                _uiState.update { it.copy(hotReloadSupported = hr) }
            }
        }
        viewModelScope.launch {
            LibxposedServiceBridge.status.collect { xp ->
                _uiState.update {
                    it.copy(
                        libxposedStatus = xp,
                        xposedSelfActive = xp.bound,
                        xposedApiVersion = xp.apiVersion,
                        hotReloadSupported = xp.supportsHotReload || !xp.bound,
                    )
                }
            }
        }
        viewModelScope.launch {
            AppLog.entries.collect { entries ->
                _uiState.update { it.copy(logEntries = entries) }
            }
        }
        viewModelScope.launch {
            AppLog.warnErrorCount.collect { c ->
                _uiState.update { it.copy(warnErrorCount = c) }
            }
        }
        viewModelScope.launch {
            AppLog.errorCount.collect { c ->
                _uiState.update { it.copy(errorCount = c) }
            }
        }
    }

    fun onLaunch() {
        if (launched) return
        launched = true
        viewModelScope.launch(Dispatchers.IO) {
            app.prefsStore.ensureDarkDefaultMigrated()
            val syncToken = app.prefsStore.getOrCreateInAppSyncToken()
            LibxposedServiceBridge.publishSyncToken(syncToken)
            val prefs = app.prefsStore.snapshot()
            val applied = app.configStore.readApplied()
            val draft = app.configStore.readDraft()
            val version = app.repository.refreshDiagnostics(prefs.rootOptedIn)
            val backups = app.backupManager.listLocalBackups()
            val mgrPkg = app.versionChecker.installedHookManagerPackage()
            val modVer = app.versionChecker.installedModuleVersion()
            val refVer = app.versionChecker.installedReferenceVersion()
            val xp = LibxposedServiceBridge.snapshot()
            _uiState.update {
                it.copy(
                    loaded = true,
                    appliedConfig = applied,
                    draftConfig = draft,
                    pendingChanges = ConfigDiff.compute(applied, draft),
                    versionReport = version,
                    lsposedManagerInstalled = mgrPkg != null,
                    hookManagerPackage = mgrPkg,
                    libxposedStatus = xp,
                    xposedSelfActive = xp.bound,
                    xposedApiVersion = xp.apiVersion,
                    installedModuleVersion = modVer,
                    referenceInstalledVersion = refVer,
                    localBackups = backups,
                    hideChatAttempts = app.lockStore.getFailedAttempts(LockScope.HIDE_CHAT),
                    appLockAttempts = app.lockStore.getFailedAttempts(LockScope.APP_LOCK),
                )
            }
            app.repository.resumePendingApplyIfNeeded()
        }
    }

    fun setOnboardingStep(step: Int) {
        AppLog.i(LogTag.UI, "onboarding step=$step")
        _uiState.update { it.copy(onboardingStep = step) }
    }

    fun requestRootOptIn() {
        _uiState.update { it.copy(rootChecking = true, rootCheckDenied = false) }
        viewModelScope.launch(Dispatchers.IO) {
            val granted = app.rootBridge.requestRootOptIn()
            app.prefsStore.setRootOptedIn(granted)
            val version = app.repository.refreshDiagnostics(granted)
            val refVer = app.versionChecker.installedReferenceVersion()
            _uiState.update {
                it.copy(
                    rootChecking = false,
                    rootCheckDenied = !granted,
                    versionReport = version,
                    referenceInstalledVersion = refVer,
                    onboardingStep = if (granted && it.onboardingStep == 1) 2 else it.onboardingStep,
                )
            }
        }
    }

    fun requestTargetScope() {
        LibxposedServiceBridge.requestTargetScope(TargetVersion.TARGET_PACKAGE) { approved, message ->
            viewModelScope.launch {
                refreshDiagnostics()
                _events.emit(
                    UiEvent.SimpleMessage(
                        if (approved) "Scope enabled: ${TargetVersion.TARGET_PACKAGE}"
                        else "Scope: $message",
                    ),
                )
            }
        }
    }

    fun triggerHotReload() {
        _uiState.update { it.copy(hotReloadRunning = true) }
        val corr = UUID.randomUUID().toString()
        val rev = System.currentTimeMillis()
        LibxposedServiceBridge.triggerHotReload(
            targetPackage = TargetVersion.TARGET_PACKAGE,
            revision = rev,
            correlationId = corr,
        ) { status, message ->
            viewModelScope.launch {
                _uiState.update { it.copy(hotReloadRunning = false) }
                refreshDiagnostics()
                val text = if (message.isNullOrBlank()) "Hot Reload: $status" else "Hot Reload: $status ($message)"
                _events.emit(UiEvent.SimpleMessage(text))
            }
        }
    }

    fun completeOnboarding() {
        AppLog.i(LogTag.UI, "onboarding completed")
        viewModelScope.launch(Dispatchers.IO) {
            app.prefsStore.setOnboardingCompleted(true)
        }
    }

    fun refreshDiagnostics() {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = app.prefsStore.snapshot()
            val report = app.repository.refreshDiagnostics(prefs.rootOptedIn)
            val mgrPkg = app.versionChecker.installedHookManagerPackage()
            val xp = LibxposedServiceBridge.snapshot()
            _uiState.update {
                it.copy(
                    versionReport = report,
                    lsposedManagerInstalled = mgrPkg != null,
                    hookManagerPackage = mgrPkg,
                    libxposedStatus = xp,
                    xposedSelfActive = xp.bound,
                    xposedApiVersion = xp.apiVersion,
                    installedModuleVersion = app.versionChecker.installedModuleVersion(),
                    referenceInstalledVersion = app.versionChecker.installedReferenceVersion(),
                    localBackups = app.backupManager.listLocalBackups(),
                )
            }
        }
    }

    fun applyPreset(preset: QuickPreset) {
        val next = preset.apply(_uiState.value.draftConfig)
        _uiState.update { it.copy(activePresetId = preset.id) }
        updateDraft(next)
        val dark = next.normalized().interfaceConfig?.darkThemeEnabled == true
        viewModelScope.launch(Dispatchers.IO) {
            app.prefsStore.setDarkMode(dark)
        }
        AppLog.i(LogTag.UI, "preset selected id=${preset.id}")
    }

    fun toggleFeature(featureId: String, enabled: Boolean) {
        val definition = FeatureCatalog.findById(featureId) ?: return
        val next = definition.setEnabled(_uiState.value.draftConfig, enabled)
        _uiState.update { it.copy(activePresetId = null) }
        updateDraft(next)
        if (featureId == "module.reduce_motion") {
            viewModelScope.launch(Dispatchers.IO) { app.prefsStore.setReduceMotion(enabled) }
        }
    }

    fun updateDraft(next: ConfigSchema) {
        val normalized = next.normalized()
        val diff = ConfigDiff.compute(_uiState.value.appliedConfig, normalized)
        _uiState.update {
            it.copy(
                draftConfig = normalized,
                pendingChanges = diff,
                forceStopCompletedHint = false,
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            app.configStore.writeDraft(normalized)
        }
    }

    fun setDarkMode(dark: Boolean) {
        updateDraft(
            _uiState.value.draftConfig.copy(
                interfaceConfig = _uiState.value.draftConfig.normalized().interfaceConfig!!.copy(darkThemeEnabled = dark),
            ),
        )
        viewModelScope.launch(Dispatchers.IO) { app.prefsStore.setDarkMode(dark) }
    }

    fun syncConfigFromInAppMenu(rawJson: String, providedToken: String) {
        viewModelScope.launch {
            val expectedToken = withContext(Dispatchers.IO) {
                app.prefsStore.getOrCreateInAppSyncToken()
            }
            val tokenValid = expectedToken.isNotBlank() &&
                providedToken.isNotBlank() &&
                MessageDigest.isEqual(
                    expectedToken.toByteArray(Charsets.UTF_8),
                    providedToken.toByteArray(Charsets.UTF_8),
                )
            if (!tokenValid) {
                AppLog.w(LogTag.CONFIG, "rejected unauthenticated in-app sync payload")
                return@launch
            }
            val parsed = com.mbios.line.xposed.HookConfigReader.parseJsonStrictly(rawJson) ?: run {
                AppLog.w(LogTag.CONFIG, "ignored invalid in-app sync payload")
                return@launch
            }
            val normalized = parsed.normalized()
            updateDraft(normalized)
            val dark = normalized.interfaceConfig?.darkThemeEnabled ?: true
            withContext(Dispatchers.IO) {
                app.prefsStore.setDarkMode(dark)
            }
            AppLog.i(LogTag.CONFIG, "synced config from WhatsApp in-app menu")
            applyPendingConfig()
        }
    }

    fun setLanguage(tag: String) {
        val normalized = LocaleHelper.normalizeTag(tag)
        updateDraft(
            _uiState.value.draftConfig.copy(
                interfaceConfig = _uiState.value.draftConfig.normalized().interfaceConfig!!.copy(languageTag = normalized),
            ),
        )
        app.cachedLanguageTag = normalized
        viewModelScope.launch(Dispatchers.IO) { app.prefsStore.setLanguageTag(normalized) }
        LocaleHelper.applyLanguage(app, normalized)
    }

    fun selectCategory(category: FeatureCategory) {
        _uiState.update { it.copy(selectedFeatureCategory = category) }
    }

    fun setFeatureSearch(query: String) {
        _uiState.update { it.copy(featureSearchQuery = query) }
    }

    fun applyPendingConfig() {
        val draft = _uiState.value.draftConfig
        val hadPendingChanges = _uiState.value.pendingChanges.isNotEmpty()
        viewModelScope.launch {
            val result = app.repository.applyConfig(draft)
            val refreshedApplied = withContext(Dispatchers.IO) { app.configStore.readApplied() }
            _uiState.update {
                it.copy(
                    appliedConfig = refreshedApplied,
                    pendingChanges = ConfigDiff.compute(refreshedApplied, it.draftConfig),
                )
            }
            val appliedOk = result is ApplyState.Applied || result is ApplyState.AppliedRemoteSaved
            // Auto force-stop: a running WhatsApp process keeps the old module
            // code/config until it restarts (device report 2026-12-24: pilot
            // installed but Home unchanged). Restart it ourselves when root is
            // opted in and the apply actually changed something.
            val autoForceStop = appliedOk && hadPendingChanges &&
                draft.normalized().plumbing?.autoForceStopOnApply == true
            var restarted = false
            if (autoForceStop) {
                restarted = withContext(Dispatchers.IO) {
                    val optedIn = app.prefsStore.snapshot().rootOptedIn
                    optedIn && app.rootBridge.forceStopTarget(optedIn)
                }
                if (restarted) {
                    _uiState.update { it.copy(forceStopCompletedHint = true) }
                }
            }
            when (result) {
                is ApplyState.Failed -> _events.emit(UiEvent.ApplyFailedSnackbar(result.errorCode))
                is ApplyState.Applied -> _events.emit(
                    UiEvent.SimpleMessage(
                        if (restarted) "Applied + WhatsApp restarted"
                        else "Applied live (${result.durationMs} ms)",
                    ),
                )
                is ApplyState.AppliedRemoteSaved -> _events.emit(
                    UiEvent.SimpleMessage(
                        if (restarted) "Applied + WhatsApp restarted"
                        else "Synced (${result.durationMs} ms)",
                    ),
                )
                else -> Unit
            }
        }
    }

    fun forceStopTarget() {
        viewModelScope.launch(Dispatchers.IO) {
            val optedIn = app.prefsStore.snapshot().rootOptedIn
            val ok = app.rootBridge.forceStopTarget(optedIn)
            _uiState.update { it.copy(forceStopCompletedHint = ok) }
            if (!ok) {
                _events.emit(UiEvent.ApplyFailedSnackbar(ErrorCodes.ROOT_FORCE_STOP_FAILED))
            }
        }
    }

    fun saveStatusesNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val optedIn = app.prefsStore.snapshot().rootOptedIn
            val count = app.rootBridge.saveWhatsAppStatuses(optedIn)
            _uiState.update { it.copy(lastStatusSaveCount = count.coerceAtLeast(0)) }
            _events.emit(
                UiEvent.SimpleMessage(
                    if (count >= 0) "Saved: $count files -> Pictures/WPIOS Status"
                    else ErrorCodes.ROOT_SHELL_UNAVAILABLE,
                ),
            )
        }
    }

    fun applyHideMediaNow() {
        viewModelScope.launch(Dispatchers.IO) {
            val prefs = app.prefsStore.snapshot()
            val priv = _uiState.value.draftConfig.normalized().privacy!!
            val ok = app.rootBridge.applyGalleryHideNomedia(
                optedIn = prefs.rootOptedIn,
                hide = priv.hideMediaFromGallery == true,
                filter = priv.hideMediaFilter!!,
            )
            _events.emit(UiEvent.SimpleMessage(if (ok) "Gallery .nomedia updated" else ErrorCodes.ROOT_SHELL_UNAVAILABLE))
        }
    }

    fun resetToDefaults() {
        val defaults = ConfigSchema.default()
        _uiState.update { it.copy(activePresetId = null) }
        updateDraft(defaults)
        AppLog.i(LogTag.CONFIG, "draft reset to defaults")
    }

    fun exportBackupLocal() {
        viewModelScope.launch(Dispatchers.IO) {
            app.backupManager.exportToScopedStorage(_uiState.value.draftConfig)
                .onSuccess { file ->
                    _uiState.update { it.copy(localBackups = app.backupManager.listLocalBackups()) }
                    _events.emit(UiEvent.SimpleMessage(file.name))
                }
        }
    }

    fun restoreLocalBackup(file: File) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val raw = file.readText(Charsets.UTF_8)
                ConfigSchema.decode(raw)
            }.onSuccess { cfg ->
                updateDraft(cfg)
                _events.emit(UiEvent.SimpleMessage(file.name))
            }.onFailure {
                _events.emit(UiEvent.ApplyFailedSnackbar(ErrorCodes.CONFIG_PARSE_ERROR))
            }
        }
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            app.backupManager.exportToUri(uri, _uiState.value.draftConfig)
                .onSuccess { _events.emit(UiEvent.SimpleMessage("OK")) }
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            app.backupManager.importFromUri(uri)
                .onSuccess { cfg -> updateDraft(cfg) }
                .onFailure { _events.emit(UiEvent.ApplyFailedSnackbar(ErrorCodes.CONFIG_PARSE_ERROR)) }
        }
    }

    fun exportAndShareLogs(filtered: List<LogEntry>) {
        viewModelScope.launch(Dispatchers.IO) {
            val file = AppLog.exportFiltered(
                filesDir = app.filesDir,
                filteredEntries = filtered,
                targetInstalledVersion = _uiState.value.versionReport.installedVersion,
                modulePackage = app.packageName,
                moduleInstalledVersion = _uiState.value.installedModuleVersion,
            )
            val uri = FileProvider.getUriForFile(app, ProviderContract.FILE_PROVIDER_AUTHORITY, file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/x-ndjson"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            _events.emit(UiEvent.ShareIntent(Intent.createChooser(shareIntent, file.name)))
        }
    }

    fun clearLogs() {
        AppLog.clearAll()
    }

    fun enrollLockCredential(
        scope: LockScope,
        lockType: String,
        credential: String,
        recoveryQuestion: String,
        recoveryAnswer: String,
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            app.lockStore.saveCredential(scope, credential, recoveryQuestion, recoveryAnswer)
            val privacy = _uiState.value.draftConfig.normalized().privacy!!
            val updated = when (scope) {
                LockScope.HIDE_CHAT -> privacy.copy(
                    hideChatEnabled = true,
                    hideChatLockType = lockType,
                    hideChatRecoveryConfigured = true,
                )
                LockScope.APP_LOCK -> privacy.copy(
                    appLockEnabled = true,
                    appLockType = lockType,
                    appLockRecoveryConfigured = true,
                )
            }
            updateDraft(_uiState.value.draftConfig.copy(privacy = updated))
            refreshAttemptCounters()
            AppLog.i(LogTag.CONFIG, "lock enrollment updated scope=${scope.key} state=configured")
        }
    }

    fun verifyLockCredential(scope: LockScope, candidate: String, onResult: (Boolean) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = app.lockStore.verifyCredential(scope, candidate)
            refreshAttemptCounters()
            withContext(Dispatchers.Main) { onResult(ok) }
        }
    }

    fun saveLockWallpaper(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = app.lockStore.saveWallpaperFromPicker(uri)
            if (ok) {
                val privacy = _uiState.value.draftConfig.normalized().privacy!!
                updateDraft(_uiState.value.draftConfig.copy(privacy = privacy.copy(appLockCustomWallpaperSet = true)))
                AppLog.i(LogTag.CONFIG, "lock wallpaper updated state=saved")
            }
        }
    }

    fun runBlockedCheckStub() {
        AppLog.i(LogTag.UI, "who_blocked_me check requested")
        _uiState.update {
            it.copy(blockedCheckResults = listOf("status_pending_module_report"))
        }
    }

    fun launchUnsavedChat(phoneDigits: String) {
        val clean = phoneDigits.filter { it.isDigit() }
        if (clean.isEmpty()) return
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$clean")).apply {
            `package` = TargetVersion.TARGET_PACKAGE
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { app.startActivity(intent) }
    }

    fun launchMessageToSelf() {
        val launch = app.packageManager.getLaunchIntentForPackage(TargetVersion.TARGET_PACKAGE) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(launch) }
    }

    fun openLsposedManager() {
        val pkg = app.versionChecker.installedHookManagerPackage() ?: return
        val launch = app.packageManager.getLaunchIntentForPackage(pkg) ?: return
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { app.startActivity(launch) }
    }

    private fun refreshAttemptCounters() {
        _uiState.update {
            it.copy(
                hideChatAttempts = app.lockStore.getFailedAttempts(LockScope.HIDE_CHAT),
                appLockAttempts = app.lockStore.getFailedAttempts(LockScope.APP_LOCK),
            )
        }
    }

    class Factory(private val app: ControllerApp) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ControllerViewModel(app) as T
    }
}
