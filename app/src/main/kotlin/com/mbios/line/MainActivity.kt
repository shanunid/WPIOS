package com.mbios.line

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mbios.line.automation.security.LockScope
import com.mbios.line.data.platform.BiometricUnlockHelper
import com.mbios.line.data.platform.LauncherAliasSwitcher
import com.mbios.line.data.platform.LocaleController
import com.mbios.line.data.platform.SafeExternalIntentHelper
import com.mbios.line.ui.WpiosRootApp
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosTheme
import java.io.File

/**
 * Adaptive single-activity Compose controller extending FragmentActivity so
 * BiometricPrompt.CryptoObject works cleanly across API 30-37.
 */
class MainActivity : FragmentActivity() {
    private val viewModel: ControllerViewModel by viewModels()
    private var systemReduceMotion by mutableStateOf(false)

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleController.wrapContextForPreApi33(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val vaultDir = File(application.noBackupFilesDir, "vault")
        if (File(vaultDir, "vault_app_lock.bin").exists() || File(vaultDir, "vault_hide_chat.bin").exists()) {
            applyFlagSecure(true)
        }
        systemReduceMotion = LocaleController.isSystemReduceMotionEnabled(this)
        LauncherAliasSwitcher.ensureHealthy(this)
        val app = application as WpiosApp

        setContent {
            val state by viewModel.uiState.collectAsStateWithLifecycle()
            val effectiveReduceMotion = state.reduceMotion || systemReduceMotion

            WpiosTheme(
                themeMode = state.themeMode,
                reduceMotion = effectiveReduceMotion,
            ) {
                WpiosRootApp(
                    state = state,
                    onFlagSecureChange = { secure -> applyFlagSecure(secure) },
                    onRefresh = viewModel::refreshEnvironment,
                    onTestAck = viewModel::sendLiveAckTest,
                    onCompleteOnboarding = viewModel::tryCompleteOnboarding,
                    onSelectTab = viewModel::selectTab,
                    onToggleMaster = viewModel::toggleMaster,
                    onForceStopConfirmed = { userId -> viewModel.forceStopWhatsApp(userId, userConfirmed = true) },
                    onFeatureSearchChange = viewModel::updateFeatureSearch,
                    onFeatureFilterChange = viewModel::updateFeatureFilter,
                    onSelectFeature = viewModel::selectFeature,
                    onToggleFeature = viewModel::toggleFeature,
                    onSetThemeMode = viewModel::setThemeMode,
                    onSetReduceMotion = viewModel::setReduceMotion,
                    onSelectLocale = { locale ->
                        viewModel.onLocaleSelected(locale)
                        LocaleController.applyLocale(this, locale, app.controllerPrefs)
                    },
                    onSwitchAlias = viewModel::switchLauncherAlias,
                    onSelectTheme = viewModel::selectLocalTheme,
                    onImportJson = viewModel::importThemeJsonFromUri,
                    onImportZip = viewModel::importThemeZipFromUri,
                    onExportZip = viewModel::exportActiveThemeZipToUri,
                    onDeleteTheme = viewModel::deleteImportedTheme,
                    onPickWallpaper = viewModel::importWallpaperFromUri,
                    onClearWallpaper = viewModel::clearWallpaper,
                    onSelectTool = viewModel::selectTool,
                    onOpenHttpsUrl = { url -> SafeExternalIntentHelper.openHttpsUrl(this, url) },
                    onAddScheduled = viewModel::addScheduledMessage,
                    onCancelScheduled = viewModel::cancelScheduledMessage,
                    onAddAutoReply = viewModel::addAutoReplyRule,
                    onRemoveAutoReply = viewModel::removeAutoReplyRule,
                    onConfigureVaultPin = viewModel::configureVaultPin,
                    onVerifyVaultPin = viewModel::verifyVaultPin,
                    onVerifyRecoveryAnswer = viewModel::verifyRecoveryAnswer,
                    onEnrollBiometric = { scope -> launchBiometricEnroll(app, scope) },
                    onUnlockBiometric = { scope -> launchBiometricUnlock(app, scope) },
                    onLockVaultNow = viewModel::lockVaultsOnBackground,
                    onResetVaultConfirmed = viewModel::resetVaultConfirmed,
                    onSelectMoreDestination = viewModel::selectMoreDestination,
                    onDiagFilterChange = viewModel::updateDiagFilter,
                    onExportLogs = viewModel::exportRedactedLogsToUri,
                    onLogsCopied = viewModel::onLogsCopied,
                    onClearLogs = viewModel::clearLogs,
                    redactedLogsProvider = viewModel::redactedLogsJsonl,
                    onDismissFeedback = viewModel::clearFeedback,
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        systemReduceMotion = LocaleController.isSystemReduceMotionEnabled(this)
    }

    override fun onStop() {
        super.onStop()
        viewModel.lockVaultsOnBackground()
    }

    override fun onMultiWindowModeChanged(isInMultiWindowMode: Boolean, newConfig: Configuration) {
        super.onMultiWindowModeChanged(isInMultiWindowMode, newConfig)
        viewModel.lockVaultsOnBackground()
    }

    private fun applyFlagSecure(secure: Boolean) {
        if (secure) {
            window.setFlags(
                WindowManager.LayoutParams.FLAG_SECURE,
                WindowManager.LayoutParams.FLAG_SECURE,
            )
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    private fun launchBiometricEnroll(app: WpiosApp, scope: LockScope) {
        val state = viewModel.uiState.value
        if (state.vaultStateFor(scope) != com.mbios.line.automation.security.VaultState.CONFIGURED ||
            state.isVaultLocked(scope)
        ) {
            viewModel.handleBiometricEnrollmentResult(
                scope,
                com.mbios.line.data.platform.BiometricFlowResult.Succeeded,
            )
            return
        }
        BiometricUnlockHelper.launchEnrollment(
            activity = this,
            scope = scope,
            title = getString(R.string.tool_vault_bio_title),
            subtitle = getString(R.string.tool_vault_bio_subtitle),
            negativeButtonText = getString(R.string.action_cancel),
            vaultCipher = app.vaultCipher,
            prefs = app.controllerPrefs,
            onResult = { result -> viewModel.handleBiometricEnrollmentResult(scope, result) },
        )
    }

    private fun launchBiometricUnlock(app: WpiosApp, scope: LockScope) {
        BiometricUnlockHelper.launchUnlock(
            activity = this,
            scope = scope,
            title = getString(R.string.tool_vault_bio_title),
            subtitle = getString(R.string.tool_vault_bio_subtitle),
            negativeButtonText = getString(R.string.action_cancel),
            vaultCipher = app.vaultCipher,
            prefs = app.controllerPrefs,
            onResult = { result -> viewModel.handleBiometricUnlockResult(scope, result) },
        )
    }
}
