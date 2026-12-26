package com.mbios.line.ui.state

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mbios.line.WpiosApp
import com.mbios.line.automation.AlarmPermissionState
import com.mbios.line.automation.AutoReplyMatchMode
import com.mbios.line.automation.AutoReplyRule
import com.mbios.line.automation.E164Normalizer
import com.mbios.line.automation.E164Result
import com.mbios.line.automation.SafePatternMatcher
import com.mbios.line.automation.ScheduleCreateResult
import com.mbios.line.automation.security.CredentialSetupResult
import com.mbios.line.automation.security.LockScope
import com.mbios.line.automation.security.RecoveryResult
import com.mbios.line.automation.security.UnlockResult
import com.mbios.line.automation.security.VaultState
import com.mbios.line.contract.ErrorCode
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.TargetVerificationResult
import com.mbios.line.contract.TargetVersion
import com.mbios.line.contract.ThemeMode
import com.mbios.line.contract.WpiosConfig
import com.mbios.line.data.ipc.PublishOutcome
import com.mbios.line.data.log.DiagLogLevel
import com.mbios.line.data.platform.BiometricFlowResult
import com.mbios.line.data.platform.DualProfileProbe
import com.mbios.line.data.platform.LauncherAliasSwitcher
import com.mbios.line.data.platform.LocaleController
import com.mbios.line.data.platform.SavedWallpaperInfo
import com.mbios.line.data.platform.TargetVersionProbe
import com.mbios.line.data.platform.WallpaperTranscodeResult
import com.mbios.line.data.platform.WallpaperTranscoder
import com.mbios.line.data.root.ForceStopResult
import com.mbios.line.data.root.FrameworkFallbackResult
import com.mbios.line.data.root.RootCheckResult
import com.mbios.line.debug.DebugOnboardingBypass
import com.mbios.line.themecatalog.ThemeCatalogResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

class ControllerViewModel(application: Application) : AndroidViewModel(application) {
    private val app: WpiosApp = application as WpiosApp
    private val prefs = app.controllerPrefs
    private val logStore = app.logStore

    private val coordinator = ConfigCommitCoordinator(
        initialConfig = prefs.loadLastVerifiedConfig(),
        publisher = { candidate ->
            withContext(Dispatchers.IO) {
                app.configPublisher.publishAndAwaitAck(candidate)
            }
        },
        onVerifiedAck = { ack, committed ->
            prefs.saveLastVerifiedConfig(committed)
            val healthMap = ConfigCommitCoordinator.indexHookHealth(ack.hookHealthSummary)
            val privacyAlert = ConfigCommitCoordinator.hasPrivacyAlert(ack.hookHealthSummary)
            logStore.record(
                level = DiagLogLevel.INFO,
                category = "ipc",
                message = "Verified ACK rev=${ack.revision} proc=${ack.processName} safeMode=${ack.safeModeActive}",
            )
            _uiState.update { state ->
                state.copy(
                    committedConfig = committed,
                    lastVerifiedAck = ack,
                    lastAckFailure = null,
                    hookHealthByFeature = healthMap,
                    safeModeActive = ack.safeModeActive,
                    hasPrivacyAlert = privacyAlert,
                    gates = state.gates.copy(ackPassed = true),
                    feedback = ControllerFeedback(isError = false, messageKey = "ack_ok"),
                )
            }
        },
        onFailure = { failure ->
            logStore.record(
                level = if (failure.code == ErrorCode.CHANNEL_ACK_TIMEOUT) DiagLogLevel.WARN else DiagLogLevel.ERROR,
                category = "ipc",
                code = failure.code.name,
                message = failure.reason,
            )
            _uiState.update { state ->
                state.copy(
                    lastAckFailure = failure,
                    gates = state.gates.copy(ackPassed = false),
                    feedback = ControllerFeedback(
                        isError = true,
                        errorCode = failure.code,
                        detail = failure.reason,
                    ),
                )
            }
        },
    )

    private val _uiState = MutableStateFlow(initialState())
    val uiState: StateFlow<ControllerUiState> = _uiState.asStateFlow()

    init {
        observeStreams()
        refreshEnvironment()
    }

    private fun initialState(): ControllerUiState {
        val uiPrefs = prefs.loadUiPrefs(LocaleController.resolveActiveLocale(app, prefs))
        val lastConfig = prefs.loadLastVerifiedConfig()
        val vaultDir = File(app.noBackupFilesDir, "vault")
        val hasAppLockFile = File(vaultDir, "vault_app_lock.bin").exists()
        val hasHideChatFile = File(vaultDir, "vault_hide_chat.bin").exists()
        return ControllerUiState(
            onboardingCompleted = uiPrefs.onboardingCompleted,
            committedConfig = lastConfig,
            themeMode = uiPrefs.themeMode,
            reduceMotion = uiPrefs.reduceMotion,
            locale = uiPrefs.locale,
            activeThemeId = uiPrefs.activeThemeId,
            activeAlias = uiPrefs.activeAlias,
            appLockLocked = hasAppLockFile,
            hideChatLocked = hasHideChatFile,
            availableThemes = app.themeCatalog.listAvailableThemes(),
            scheduledMessages = app.schedulerRepository.listAll(),
        )
    }

    private fun observeStreams() {
        viewModelScope.launch {
            app.serviceBridge.status.collect { status ->
                val scopeOk = TargetVersion.PACKAGE_NAME in status.scope
                _uiState.update { state ->
                    state.copy(
                        xposedStatus = status,
                        gates = state.gates.copy(xposedPassed = status.bound && scopeOk),
                    )
                }
            }
        }
        viewModelScope.launch {
            coordinator.committedConfig.collect { cfg ->
                _uiState.update { it.copy(committedConfig = cfg) }
            }
        }
        viewModelScope.launch {
            coordinator.pendingFeatureKeys.collect { pending ->
                _uiState.update { it.copy(pendingFeatureKeys = pending) }
            }
        }
        viewModelScope.launch {
            coordinator.masterPending.collect { pending ->
                _uiState.update { it.copy(masterPendingAck = pending) }
            }
        }
        viewModelScope.launch {
            logStore.entries.collect { entries ->
                _uiState.update { it.copy(logs = entries) }
            }
        }
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            val targetResult = withContext(Dispatchers.IO) {
                TargetVersionProbe.verifyInstalledWhatsApp(app.packageManager)
            }
            val rootResult = withContext(Dispatchers.IO) {
                app.rootBridge.checkRoot()
            }
            val serviceStatus = app.serviceBridge.status.value
            val fallbackFound = if (!serviceStatus.bound && rootResult is RootCheckResult.Granted) {
                withContext(Dispatchers.IO) {
                    app.rootBridge.fallbackFrameworkCheck() is FrameworkFallbackResult.PackageFound
                }
            } else {
                false
            }
            val themes = withContext(Dispatchers.IO) { app.themeCatalog.listAvailableThemes() }
            val activeAlias = LauncherAliasSwitcher.currentlyEnabledAliases(app).firstOrNull()
                ?: _uiState.value.activeAlias
            val appLockState = withContext(Dispatchers.IO) { app.lockCredentialStore.vaultState(LockScope.APP_LOCK) }
            val hideChatState = withContext(Dispatchers.IO) { app.lockCredentialStore.vaultState(LockScope.HIDE_CHAT) }
            val appLockRec = withContext(Dispatchers.IO) { app.lockCredentialStore.getStatusSummary(LockScope.APP_LOCK) }
            val hideChatRec = withContext(Dispatchers.IO) { app.lockCredentialStore.getStatusSummary(LockScope.HIDE_CHAT) }
            val wallpaperInfo = withContext(Dispatchers.IO) {
                WallpaperTranscoder.inspectSavedWallpaper(File(app.noBackupFilesDir, "wallpaper"))
            }
            val (currentUid, profiles) = withContext(Dispatchers.IO) { DualProfileProbe.detectProfiles(app) }
            val targetPassed = targetResult is TargetVerificationResult.Verified
            val rootPassed = rootResult is RootCheckResult.Granted
            val xposedPassed = serviceStatus.bound && (TargetVersion.PACKAGE_NAME in serviceStatus.scope)

            if (targetResult is TargetVerificationResult.Rejected) {
                logStore.record(DiagLogLevel.WARN, "target", targetResult.reason, targetResult.code.name)
            }
            if (rootResult is RootCheckResult.Denied) {
                logStore.record(DiagLogLevel.WARN, "root", rootResult.reason, rootResult.code.name)
            }
            if (serviceStatus.debugCoexistenceWarning) {
                logStore.record(DiagLogLevel.WARN, "xposed", "Debug and release packages coexist on device")
            }

            _uiState.update { state ->
                state.copy(
                    targetVerification = targetResult,
                    rootStatus = rootResult,
                    rootFallbackLspDirFound = fallbackFound,
                    availableThemes = themes,
                    activeThemeId = app.themeCatalog.activeThemeId(),
                    activeAlias = activeAlias,
                    wallpaperSavedInfo = wallpaperInfo,
                    appLockVaultState = appLockState,
                    hideChatVaultState = hideChatState,
                    appLockLocked = app.lockController.isLocked(LockScope.APP_LOCK),
                    hideChatLocked = app.lockController.isLocked(LockScope.HIDE_CHAT),
                    appLockRecoveryQuestion = appLockRec?.recoveryQuestion,
                    hideChatRecoveryQuestion = hideChatRec?.recoveryQuestion,
                    biometricEnabledAppLock = appLockRec?.biometricEnabled == true,
                    biometricEnabledHideChat = hideChatRec?.biometricEnabled == true,
                    biometricFallbackRequiredAppLock = appLockRec?.requireCredentialFallback == true,
                    biometricFallbackRequiredHideChat = hideChatRec?.requireCredentialFallback == true,
                    currentUserId = currentUid,
                    detectedProfiles = profiles,
                    gates = state.gates.copy(
                        targetPassed = targetPassed,
                        rootPassed = rootPassed,
                        xposedPassed = xposedPassed,
                    ),
                )
            }
        }
    }

    fun tryCompleteOnboarding(userRequestedDebugBypass: Boolean) {
        val currentGates = _uiState.value.gates
        val allowed = ConfigCommitCoordinator.canCompleteOnboarding(
            gates = currentGates,
            debugBypassAllowedByVariant = DebugOnboardingBypass.isAvailable,
            userRequestedDebugBypass = userRequestedDebugBypass,
        )
        if (!allowed) {
            logStore.record(DiagLogLevel.WARN, "onboarding", "Fail-closed gate blocked onboarding completion")
            _uiState.update {
                it.copy(feedback = ControllerFeedback(isError = true, messageKey = "onboarding_blocked"))
            }
            return
        }
        val usedStub = !currentGates.allProductionGatesPassed && userRequestedDebugBypass
        if (usedStub) {
            logStore.record(DiagLogLevel.WARN, "onboarding", "Debug-only stub onboarding bypass used (hooks NOT verified)")
        } else {
            prefs.saveOnboardingCompleted(true)
            logStore.record(DiagLogLevel.INFO, "onboarding", "All production onboarding gates verified")
        }
        _uiState.update { state ->
            state.copy(
                onboardingCompleted = true,
                gates = state.gates.copy(debugStubBypassUsed = usedStub),
                feedback = null,
            )
        }
    }

    fun sendLiveAckTest() {
        viewModelScope.launch {
            coordinator.sendLiveAckProbe()
        }
    }

    fun toggleMaster(enabled: Boolean) {
        viewModelScope.launch {
            coordinator.toggleMaster(enabled)
        }
    }

    fun toggleFeature(featureId: FeatureId, enabled: Boolean, forwardLimitAckAccepted: Boolean? = null) {
        viewModelScope.launch {
            coordinator.toggleFeature(featureId, enabled, forwardLimitAckAccepted)
        }
    }

    fun forceStopWhatsApp(userId: Int, userConfirmed: Boolean) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                app.rootBridge.forceStopWhatsApp(userId = userId, userConfirmed = userConfirmed)
            }
            when (result) {
                is ForceStopResult.Stopped -> {
                    logStore.record(DiagLogLevel.INFO, "root", "Force-stop requested for userId=${result.userId}")
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = false, messageKey = "force_stop_done", detail = result.userId.toString()))
                    }
                }
                is ForceStopResult.Rejected -> {
                    logStore.record(DiagLogLevel.ERROR, "root", result.reason, result.code.name)
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, errorCode = result.code, detail = result.reason))
                    }
                }
            }
        }
    }

    fun selectTab(tab: ControllerTab) {
        _uiState.update { it.copy(selectedTab = tab) }
    }

    fun selectFeature(featureId: FeatureId?) {
        _uiState.update { it.copy(selectedFeature = featureId) }
    }

    fun updateFeatureSearch(query: String) {
        _uiState.update { it.copy(featureSearchQuery = query) }
    }

    fun updateFeatureFilter(filter: FeatureFilter) {
        _uiState.update { it.copy(featureFilter = filter) }
    }

    fun selectTool(tool: ToolDestination) {
        _uiState.update { it.copy(selectedTool = tool) }
    }

    fun selectMoreDestination(dest: MoreDestination) {
        _uiState.update { it.copy(moreDestination = dest) }
    }

    fun updateDiagFilter(filter: DiagFilter) {
        _uiState.update { it.copy(diagFilter = filter) }
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedback = null) }
    }

    fun setThemeMode(mode: ThemeMode) {
        prefs.saveThemeMode(mode)
        _uiState.update { it.copy(themeMode = mode) }
        if (_uiState.value.xposedStatus.bound) {
            viewModelScope.launch {
                coordinator.updateConfigField { it.copy(themeMode = mode) }
            }
        }
    }

    fun setReduceMotion(reduce: Boolean) {
        prefs.saveReduceMotion(reduce)
        _uiState.update { it.copy(reduceMotion = reduce) }
    }

    fun onLocaleSelected(locale: SupportedLocale) {
        prefs.saveLocale(locale)
        _uiState.update { it.copy(locale = locale) }
    }

    fun switchLauncherAlias(targetAlias: String) {
        val ok = LauncherAliasSwitcher.switchTo(app, targetAlias)
        if (ok) {
            prefs.saveActiveAlias(targetAlias)
            logStore.record(DiagLogLevel.INFO, "studio", "Switched launcher alias to $targetAlias")
            _uiState.update {
                it.copy(
                    activeAlias = targetAlias,
                    feedback = ControllerFeedback(isError = false, messageKey = "alias_ok"),
                )
            }
        } else {
            logStore.record(DiagLogLevel.WARN, "studio", "Blocked launcher alias switch to $targetAlias")
            _uiState.update {
                it.copy(feedback = ControllerFeedback(isError = true, messageKey = "alias_fail"))
            }
        }
    }

    fun selectLocalTheme(themeId: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { app.themeCatalog.selectTheme(themeId) }
            when (res) {
                is ThemeCatalogResult.Success -> {
                    prefs.saveActiveThemeId(themeId)
                    logStore.record(DiagLogLevel.INFO, "theme", "Activated local theme id=$themeId")
                    _uiState.update {
                        it.copy(
                            activeThemeId = themeId,
                            feedback = ControllerFeedback(isError = false, messageKey = "theme_selected"),
                        )
                    }
                    if (_uiState.value.xposedStatus.bound) {
                        coordinator.updateConfigField { it.copy(activeThemeId = themeId) }
                    }
                }
                is ThemeCatalogResult.Rejected -> {
                    logStore.record(DiagLogLevel.ERROR, "theme", res.reason, res.code.name)
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, errorCode = res.code, detail = res.reason))
                    }
                }
            }
        }
    }

    fun importThemeJsonFromUri(uri: Uri) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val raw = runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        val bytes = WallpaperTranscoder.readBoundedStream(stream, MAX_THEME_JSON_BYTES)
                            ?: return@use null
                        bytes.decodeToString()
                    }
                }.getOrNull() ?: return@withContext ThemeCatalogResult.Rejected(
                    ErrorCode.THEME_MANIFEST_INVALID,
                    "Unable to read JSON file or exceeds 128 KiB",
                )
                app.themeCatalog.importManifestJson(raw, activate = false)
            }
            handleThemeImportResult(outcome)
        }
    }

    fun importThemeZipFromUri(uri: Uri) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val bytes = runCatching {
                    app.contentResolver.openInputStream(uri)?.use { stream ->
                        WallpaperTranscoder.readBoundedStream(stream, MAX_THEME_ZIP_BYTES)
                    }
                }.getOrNull() ?: return@withContext ThemeCatalogResult.Rejected(
                    ErrorCode.THEME_ZIP_BOMB,
                    "Unable to read ZIP file or exceeds 16 MiB",
                )
                app.themeCatalog.importZipBytes(bytes, activate = false)
            }
            handleThemeImportResult(outcome)
        }
    }

    private fun handleThemeImportResult(outcome: ThemeCatalogResult<*>) {
        when (outcome) {
            is ThemeCatalogResult.Success -> {
                val list = app.themeCatalog.listAvailableThemes()
                logStore.record(DiagLogLevel.INFO, "theme", "Imported local theme pack successfully")
                _uiState.update {
                    it.copy(
                        availableThemes = list,
                        feedback = ControllerFeedback(isError = false, messageKey = "theme_imported"),
                    )
                }
            }
            is ThemeCatalogResult.Rejected -> {
                logStore.record(DiagLogLevel.ERROR, "theme", outcome.reason, outcome.code.name)
                _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, errorCode = outcome.code, detail = outcome.reason))
                }
            }
        }
    }

    fun exportActiveThemeZipToUri(uri: Uri) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                val exported = app.themeCatalog.exportThemeZip()
                if (exported is ThemeCatalogResult.Rejected) return@withContext exported
                val bytes = (exported as ThemeCatalogResult.Success).value
                val written = runCatching {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(bytes)
                        out.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
                if (written) {
                    ThemeCatalogResult.Success(bytes.size)
                } else {
                    ThemeCatalogResult.Rejected(ErrorCode.STORAGE_ERROR, "Failed writing exported theme ZIP")
                }
            }
            when (outcome) {
                is ThemeCatalogResult.Success -> {
                    logStore.record(DiagLogLevel.INFO, "theme", "Exported active theme ZIP (${outcome.value} bytes)")
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = false, messageKey = "theme_exported"))
                    }
                }
                is ThemeCatalogResult.Rejected -> {
                    logStore.record(DiagLogLevel.ERROR, "theme", outcome.reason, outcome.code.name)
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, errorCode = outcome.code, detail = outcome.reason))
                    }
                }
            }
        }
    }

    fun deleteImportedTheme(themeId: String) {
        viewModelScope.launch {
            val res = withContext(Dispatchers.IO) { app.themeCatalog.deleteImportedTheme(themeId) }
            when (res) {
                is ThemeCatalogResult.Success -> {
                    val active = app.themeCatalog.activeThemeId()
                    prefs.saveActiveThemeId(active)
                    _uiState.update {
                        it.copy(
                            availableThemes = app.themeCatalog.listAvailableThemes(),
                            activeThemeId = active,
                            feedback = ControllerFeedback(isError = false, messageKey = "theme_deleted"),
                        )
                    }
                }
                is ThemeCatalogResult.Rejected -> {
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, errorCode = res.code, detail = res.reason))
                    }
                }
            }
        }
    }

    fun importWallpaperFromUri(uri: Uri) {
        viewModelScope.launch {
            val outcome = withContext(Dispatchers.IO) {
                when (val transcoded = WallpaperTranscoder.transcodeUriToStaticBytes(app, uri)) {
                    is WallpaperTranscodeResult.Rejected -> null to transcoded.reason
                    is WallpaperTranscodeResult.Transcoded -> {
                        when (val stored = app.wallpaperStore.storeFromBytes(transcoded.pngOrWebpBytes)) {
                            is com.mbios.line.automation.security.WallpaperCopyResult.Stored ->
                                SavedWallpaperInfo(stored.widthPx, stored.heightPx, stored.format) to ""
                            is com.mbios.line.automation.security.WallpaperCopyResult.Rejected ->
                                null to stored.reason
                        }
                    }
                }
            }
            val savedInfo = outcome.first
            if (savedInfo != null) {
                val meta = "${savedInfo.widthPx}:${savedInfo.heightPx}:${savedInfo.format}"
                logStore.record(DiagLogLevel.INFO, "wallpaper", "Wallpaper transcoded & saved ($meta)")
                _uiState.update {
                    it.copy(
                        wallpaperSavedInfo = savedInfo,
                        feedback = ControllerFeedback(isError = false, messageKey = "wallpaper_ok", detail = meta),
                    )
                }
            } else {
                logStore.record(DiagLogLevel.WARN, "wallpaper", outcome.second)
                _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "wallpaper_fail", detail = outcome.second))
                }
            }
        }
    }

    fun clearWallpaper() {
        viewModelScope.launch {
            withContext(Dispatchers.IO) { app.wallpaperStore.clear() }
            logStore.record(DiagLogLevel.INFO, "wallpaper", "Copied wallpaper cleared")
            _uiState.update {
                it.copy(
                    wallpaperSavedInfo = null,
                    feedback = ControllerFeedback(isError = false, messageKey = "wallpaper_removed"),
                )
            }
        }
    }

    fun configureVaultPin(
        scope: LockScope,
        pin: String,
        recoveryQuestion: String,
        recoveryAnswer: String,
    ) {
        viewModelScope.launch {
            val allowed = withContext(Dispatchers.IO) {
                ConfigCommitCoordinator.canModifyVaultCredentials(
                    vaultState = app.lockCredentialStore.vaultState(scope),
                    isLocked = app.lockController.isLocked(scope),
                    recoveryVerified = scope in _uiState.value.recoveryVerifiedScopes,
                )
            }
            if (!allowed) {
                logStore.record(DiagLogLevel.WARN, "vault", "Blocked unauthenticated PIN change for ${scope.name}")
                _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "vault_auth_required"))
                }
                return@launch
            }
            val pinChars = pin.toCharArray()
            val result = withContext(Dispatchers.IO) {
                try {
                    app.lockCredentialStore.configurePin(
                        scope = scope,
                        pinChars = pinChars,
                        recoveryQuestion = recoveryQuestion.ifBlank { null },
                        recoveryAnswer = recoveryAnswer.ifBlank { null },
                        enableBiometric = false,
                    )
                } finally {
                    pinChars.fill('\u0000')
                }
            }
            when (result) {
                CredentialSetupResult.Configured -> {
                    prefs.clearBiometricEnvelope(scope.name)
                    _uiState.update { it.copy(recoveryVerifiedScopes = it.recoveryVerifiedScopes - scope) }
                    logStore.record(DiagLogLevel.INFO, "vault", "PIN configured for ${scope.name}")
                    refreshVaultStateSync()
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = false, messageKey = "vault_configured"))
                    }
                }
                is CredentialSetupResult.Rejected -> {
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, errorCode = ErrorCode.VALIDATION_ERROR, detail = result.reason))
                    }
                }
            }
        }
    }

    fun verifyVaultPin(scope: LockScope, pin: String) {
        viewModelScope.launch {
            val pinChars = pin.toCharArray()
            val result = withContext(Dispatchers.IO) {
                try {
                    app.lockController.unlockWithPin(scope, pinChars)
                } finally {
                    pinChars.fill('\u0000')
                }
            }
            refreshVaultStateSync()
            when (result) {
                UnlockResult.Unlocked -> _uiState.update {
                    it.copy(
                        recoveryVerifiedScopes = it.recoveryVerifiedScopes - scope,
                        feedback = ControllerFeedback(isError = false, messageKey = "vault_unlocked"),
                    )
                }
                is UnlockResult.WrongCredential -> _uiState.update {
                    it.copy(
                        feedback = ControllerFeedback(
                            isError = true,
                            messageKey = "vault_wrong_pin",
                            detail = result.failedAttempts.toString(),
                        ),
                    )
                }
                is UnlockResult.LockedOut -> _uiState.update {
                    val secs = ((result.remainingMs + 999L) / 1000L).coerceAtLeast(1L)
                    it.copy(
                        feedback = ControllerFeedback(
                            isError = true,
                            messageKey = "vault_locked_out",
                            detail = secs.toString(),
                        ),
                    )
                }
                is UnlockResult.BiometricKeyInvalidated -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_invalidated"))
                }
                is UnlockResult.VaultCorrupted -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "vault_corrupted"))
                }
                UnlockResult.NotConfigured -> Unit
            }
        }
    }

    fun verifyRecoveryAnswer(scope: LockScope, rawAnswer: String) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                app.lockCredentialStore.verifyRecoveryAnswer(scope, rawAnswer)
            }
            refreshVaultStateSync()
            when (result) {
                RecoveryResult.VerifiedResetRequired -> {
                    logStore.record(DiagLogLevel.INFO, "vault", "Recovery answer verified for ${scope.name}")
                    _uiState.update {
                        it.copy(
                            recoveryVerifiedScopes = it.recoveryVerifiedScopes + scope,
                            feedback = ControllerFeedback(isError = false, messageKey = "recovery_verified"),
                        )
                    }
                }
                is RecoveryResult.WrongAnswer -> _uiState.update {
                    it.copy(
                        feedback = ControllerFeedback(
                            isError = true,
                            messageKey = "recovery_wrong",
                            detail = result.failedAttempts.toString(),
                        ),
                    )
                }
                is RecoveryResult.LockedOut -> _uiState.update {
                    val secs = ((result.remainingMs + 999L) / 1000L).coerceAtLeast(1L)
                    it.copy(
                        feedback = ControllerFeedback(
                            isError = true,
                            messageKey = "vault_locked_out",
                            detail = secs.toString(),
                        ),
                    )
                }
                is RecoveryResult.VaultCorrupted -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "vault_corrupted"))
                }
                RecoveryResult.NotConfigured -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "recovery_missing"))
                }
            }
        }
    }

    fun handleBiometricEnrollmentResult(scope: LockScope, result: BiometricFlowResult) {
        viewModelScope.launch {
            val allowed = withContext(Dispatchers.IO) {
                app.lockCredentialStore.vaultState(scope) == VaultState.CONFIGURED &&
                    !app.lockController.isLocked(scope)
            }
            if (!allowed && result == BiometricFlowResult.Succeeded) {
                prefs.clearBiometricEnvelope(scope.name)
                logStore.record(DiagLogLevel.WARN, "vault", "Blocked unauthenticated biometric enrollment for ${scope.name}")
                _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "vault_auth_required"))
                }
                return@launch
            }
            when (result) {
                BiometricFlowResult.Succeeded -> {
                    val persisted = withContext(Dispatchers.IO) {
                        app.lockCredentialStore.setBiometricEnabled(scope, true)
                    }
                    if (!persisted) {
                        prefs.clearBiometricEnvelope(scope.name)
                        logStore.record(DiagLogLevel.ERROR, "vault", "Failed persisting biometric flag for ${scope.name}")
                        _uiState.update {
                            it.copy(feedback = ControllerFeedback(isError = true, messageKey = "vault_corrupted"))
                        }
                        return@launch
                    }
                    logStore.record(DiagLogLevel.INFO, "vault", "Biometric CryptoObject bound for ${scope.name}")
                    refreshVaultStateSync()
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = false, messageKey = "bio_enabled"))
                    }
                }
                BiometricFlowResult.KeyInvalidated -> {
                    withContext(Dispatchers.IO) {
                        app.lockController.onBiometricPromptSucceeded(scope, keyValid = false)
                    }
                    refreshVaultStateSync()
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_invalidated"))
                    }
                }
                BiometricFlowResult.Unavailable -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_unavailable"))
                }
                is BiometricFlowResult.Failed -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_failed", detail = result.message))
                }
            }
        }
    }

    fun handleBiometricUnlockResult(scope: LockScope, result: BiometricFlowResult) {
        viewModelScope.launch {
            when (result) {
                BiometricFlowResult.Succeeded -> {
                    val unlockOutcome = withContext(Dispatchers.IO) {
                        app.lockController.onBiometricPromptSucceeded(scope, keyValid = true)
                    }
                    refreshVaultStateSync()
                    val fb = when (unlockOutcome) {
                        UnlockResult.Unlocked ->
                            ControllerFeedback(isError = false, messageKey = "vault_unlocked")
                        is UnlockResult.BiometricKeyInvalidated ->
                            ControllerFeedback(isError = true, messageKey = "bio_invalidated")
                        is UnlockResult.VaultCorrupted ->
                            ControllerFeedback(isError = true, messageKey = "vault_corrupted")
                        UnlockResult.NotConfigured ->
                            ControllerFeedback(isError = true, messageKey = "vault_auth_required")
                        is UnlockResult.WrongCredential ->
                            ControllerFeedback(isError = true, messageKey = "vault_wrong_pin", detail = unlockOutcome.failedAttempts.toString())
                        is UnlockResult.LockedOut ->
                            ControllerFeedback(isError = true, messageKey = "vault_locked_out", detail = (((unlockOutcome.remainingMs + 999L) / 1000L).coerceAtLeast(1L)).toString())
                    }
                    _uiState.update { it.copy(feedback = fb) }
                }
                BiometricFlowResult.KeyInvalidated -> {
                    withContext(Dispatchers.IO) {
                        app.lockController.onBiometricPromptSucceeded(scope, keyValid = false)
                    }
                    refreshVaultStateSync()
                    _uiState.update {
                        it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_invalidated"))
                    }
                }
                BiometricFlowResult.Unavailable -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_unavailable"))
                }
                is BiometricFlowResult.Failed -> _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, messageKey = "bio_failed", detail = result.message))
                }
            }
        }
    }

    fun lockVaultsOnBackground() {
        app.lockController.onAppBackgroundedOrFocusLost()
        _uiState.update { state ->
            state.copy(
                appLockLocked = state.appLockVaultState != VaultState.NOT_CONFIGURED,
                hideChatLocked = state.hideChatVaultState != VaultState.NOT_CONFIGURED,
                recoveryVerifiedScopes = emptySet(),
            )
        }
        viewModelScope.launch { refreshVaultStateSync() }
    }

    fun resetVaultConfirmed(scope: LockScope) {
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                app.lockCredentialStore.resetVaultWhenForgotBoth(scope, confirmedWipe = true)
                prefs.clearBiometricEnvelope(scope.name)
            }
            _uiState.update { it.copy(recoveryVerifiedScopes = it.recoveryVerifiedScopes - scope) }
            logStore.record(DiagLogLevel.WARN, "vault", "User reset local WPIOS vault (${scope.name})")
            refreshVaultStateSync()
        }
    }

    private suspend fun refreshVaultStateSync() {
        val appLockState = withContext(Dispatchers.IO) { app.lockCredentialStore.vaultState(LockScope.APP_LOCK) }
        val hideChatState = withContext(Dispatchers.IO) { app.lockCredentialStore.vaultState(LockScope.HIDE_CHAT) }
        val appLockRec = withContext(Dispatchers.IO) { app.lockCredentialStore.getStatusSummary(LockScope.APP_LOCK) }
        val hideChatRec = withContext(Dispatchers.IO) { app.lockCredentialStore.getStatusSummary(LockScope.HIDE_CHAT) }
        _uiState.update { state ->
            state.copy(
                appLockVaultState = appLockState,
                hideChatVaultState = hideChatState,
                appLockLocked = app.lockController.isLocked(LockScope.APP_LOCK),
                hideChatLocked = app.lockController.isLocked(LockScope.HIDE_CHAT),
                appLockRecoveryQuestion = appLockRec?.recoveryQuestion,
                hideChatRecoveryQuestion = hideChatRec?.recoveryQuestion,
                biometricEnabledAppLock = appLockRec?.biometricEnabled == true,
                biometricEnabledHideChat = hideChatRec?.biometricEnabled == true,
                biometricFallbackRequiredAppLock = appLockRec?.requireCredentialFallback == true,
                biometricFallbackRequiredHideChat = hideChatRec?.requireCredentialFallback == true,
            )
        }
    }

    fun addScheduledMessage(phoneInput: String, delayMinutesText: String): Boolean {
        val delayMin = delayMinutesText.toLongOrNull()?.coerceIn(1L, 10_080L) ?: 10L
        when (val norm = E164Normalizer.normalizeAndBuildUrl(phoneInput)) {
            is E164Result.Invalid -> {
                _uiState.update {
                    it.copy(feedback = ControllerFeedback(isError = true, errorCode = ErrorCode.VALIDATION_ERROR, detail = norm.reason))
                }
                return false
            }
            is E164Result.Valid -> {
                val digest = TargetVersion.sha256Hex(norm.digitsOnly.encodeToByteArray())
                val ref = "local-draft-${UUID.randomUUID().toString().take(8)}"
                val localTime = LocalDateTime.now().plusMinutes(delayMin)
                val res = app.schedulerRepository.scheduleLocal(
                    recipientDigest = digest,
                    encryptedBodyRef = ref,
                    localDateTime = localTime,
                    zoneId = ZoneId.systemDefault(),
                    permissionState = AlarmPermissionState(
                        exactAlarmGranted = false,
                        batteryOptimized = true,
                        directBootUnlocked = true,
                    ),
                )
                return when (res) {
                    is ScheduleCreateResult.Created -> {
                        logStore.record(DiagLogLevel.INFO, "scheduler", "Queued local schedule strategy=${res.item.strategy}")
                        _uiState.update {
                            it.copy(scheduledMessages = app.schedulerRepository.listAll())
                        }
                        true
                    }
                    is ScheduleCreateResult.Rejected -> {
                        _uiState.update {
                            it.copy(feedback = ControllerFeedback(isError = true, errorCode = ErrorCode.VALIDATION_ERROR, detail = res.reason))
                        }
                        false
                    }
                }
            }
        }
    }

    fun cancelScheduledMessage(id: String) {
        app.schedulerRepository.cancel(id)
        _uiState.update { it.copy(scheduledMessages = app.schedulerRepository.listAll()) }
    }

    fun addAutoReplyRule(pattern: String, reply: String): Boolean {
        if (!SafePatternMatcher.isPatternSafe(AutoReplyMatchMode.CONTAINS, pattern) || reply.isBlank()) {
            _uiState.update {
                it.copy(feedback = ControllerFeedback(isError = true, errorCode = ErrorCode.VALIDATION_ERROR, detail = "Invalid pattern or empty reply"))
            }
            return false
        }
        val rule = AutoReplyRule(
            ruleId = UUID.randomUUID().toString().take(8),
            matchMode = AutoReplyMatchMode.CONTAINS,
            pattern = pattern.trim(),
            replyText = reply.trim().take(256),
            cooldownSeconds = _uiState.value.committedConfig.autoReplyCooldownSeconds,
        )
        _uiState.update { it.copy(autoReplyRules = it.autoReplyRules + rule) }
        return true
    }

    fun onLogsCopied() {
        _uiState.update { it.copy(feedback = ControllerFeedback(isError = false, messageKey = "diag_copied")) }
    }

    fun removeAutoReplyRule(ruleId: String) {
        _uiState.update { it.copy(autoReplyRules = it.autoReplyRules.filterNot { r -> r.ruleId == ruleId }) }
    }

    fun exportRedactedLogsToUri(uri: Uri) {
        viewModelScope.launch {
            val content = logStore.exportJsonl()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    app.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.encodeToByteArray())
                        out.flush()
                        true
                    } ?: false
                }.getOrDefault(false)
            }
            _uiState.update {
                it.copy(
                    feedback = if (ok) {
                        ControllerFeedback(isError = false, messageKey = "diag_exported")
                    } else {
                        ControllerFeedback(isError = true, messageKey = "diag_export_failed")
                    },
                )
            }
        }
    }

    fun redactedLogsJsonl(): String = logStore.exportJsonl()

    fun clearLogs() {
        logStore.clear()
    }

    companion object {
        private const val MAX_THEME_JSON_BYTES = 128 * 1024
        private const val MAX_THEME_ZIP_BYTES = 16 * 1024 * 1024
    }
}
