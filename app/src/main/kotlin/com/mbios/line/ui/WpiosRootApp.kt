package com.mbios.line.ui

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import com.mbios.line.R
import com.mbios.line.automation.security.LockScope
import com.mbios.line.contract.FeatureId
import com.mbios.line.contract.SupportedLocale
import com.mbios.line.contract.ThemeMode
import com.mbios.line.ui.components.BannerTone
import com.mbios.line.ui.components.NoticeBanner
import com.mbios.line.ui.screens.FeaturesScreen
import com.mbios.line.ui.screens.HomeScreen
import com.mbios.line.ui.screens.MoreScreen
import com.mbios.line.ui.screens.OnboardingScreen
import com.mbios.line.ui.screens.StudioScreen
import com.mbios.line.ui.screens.ToolsScreen
import com.mbios.line.ui.state.ControllerTab
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.DiagFilter
import com.mbios.line.ui.state.FeatureFilter
import com.mbios.line.ui.state.MoreDestination
import com.mbios.line.ui.state.ToolDestination
import com.mbios.line.ui.strings.StringLookups
import com.mbios.line.ui.theme.LocalReduceMotion
import com.mbios.line.ui.theme.LocalWpiosColors
import com.mbios.line.ui.theme.WpiosMetrics

@Composable
fun WpiosRootApp(
    state: ControllerUiState,
    onFlagSecureChange: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onTestAck: () -> Unit,
    onCompleteOnboarding: (Boolean) -> Unit,
    onSelectTab: (ControllerTab) -> Unit,
    onToggleMaster: (Boolean) -> Unit,
    onForceStopConfirmed: (Int) -> Unit,
    onFeatureSearchChange: (String) -> Unit,
    onFeatureFilterChange: (FeatureFilter) -> Unit,
    onSelectFeature: (FeatureId?) -> Unit,
    onToggleFeature: (FeatureId, Boolean, Boolean?) -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetReduceMotion: (Boolean) -> Unit,
    onSelectLocale: (SupportedLocale) -> Unit,
    onSwitchAlias: (String) -> Unit,
    onSelectTheme: (String) -> Unit,
    onImportJson: (Uri) -> Unit,
    onImportZip: (Uri) -> Unit,
    onExportZip: (Uri) -> Unit,
    onDeleteTheme: (String) -> Unit,
    onPickWallpaper: (Uri) -> Unit,
    onClearWallpaper: () -> Unit,
    onSelectTool: (ToolDestination) -> Unit,
    onOpenHttpsUrl: (String) -> Unit,
    onAddScheduled: (String, String) -> Boolean,
    onCancelScheduled: (String) -> Unit,
    onAddAutoReply: (String, String) -> Boolean,
    onRemoveAutoReply: (String) -> Unit,
    onConfigureVaultPin: (LockScope, String, String, String) -> Unit,
    onVerifyVaultPin: (LockScope, String) -> Unit,
    onVerifyRecoveryAnswer: (LockScope, String) -> Unit,
    onEnrollBiometric: (LockScope) -> Unit,
    onUnlockBiometric: (LockScope) -> Unit,
    onLockVaultNow: () -> Unit,
    onResetVaultConfirmed: (LockScope) -> Unit,
    onSelectMoreDestination: (MoreDestination) -> Unit,
    onDiagFilterChange: (DiagFilter) -> Unit,
    onExportLogs: (Uri) -> Unit,
    onLogsCopied: () -> Unit,
    onClearLogs: () -> Unit,
    redactedLogsProvider: () -> String,
    onDismissFeedback: () -> Unit,
) {
    val colors = LocalWpiosColors.current
    val reduceMotion = LocalReduceMotion.current

    // Enforce FLAG_SECURE on vault / lock / recovery screens and whenever App Lock is locked.
    val mustSecureWindow = (state.selectedTab == ControllerTab.TOOLS && state.selectedTool == ToolDestination.VAULT) ||
        state.appLockLocked ||
        state.hideChatLocked
    LaunchedEffect(mustSecureWindow) {
        onFlagSecureChange(mustSecureWindow)
    }

    // Predictive-back friendly internal navigation unwinding.
    val canNavigateBackInternally = state.onboardingCompleted && (
        state.selectedFeature != null ||
            (state.selectedTab == ControllerTab.MORE && state.moreDestination != MoreDestination.MENU) ||
            state.selectedTab != ControllerTab.HOME
        )
    BackHandler(enabled = canNavigateBackInternally) {
        when {
            state.selectedFeature != null -> onSelectFeature(null)
            state.selectedTab == ControllerTab.MORE && state.moreDestination != MoreDestination.MENU ->
                onSelectMoreDestination(MoreDestination.MENU)
            state.selectedTab != ControllerTab.HOME -> onSelectTab(ControllerTab.HOME)
        }
    }

    if (!state.onboardingCompleted) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .windowInsetsPadding(WindowInsets.safeDrawing),
            containerColor = colors.background,
        ) { innerPadding ->
            OnboardingScreen(
                state = state,
                onRefresh = onRefresh,
                onTestAck = onTestAck,
                onComplete = onCompleteOnboarding,
                modifier = Modifier.padding(innerPadding),
            )
        }
        return
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        val isExpanded = maxWidth >= WpiosMetrics.ExpandedBreakpoint
        val navItems = listOf(
            NavItem(ControllerTab.HOME, R.string.nav_home, R.drawable.ic_nav_home),
            NavItem(ControllerTab.FEATURES, R.string.nav_features, R.drawable.ic_nav_features),
            NavItem(ControllerTab.STUDIO, R.string.nav_studio, R.drawable.ic_nav_studio),
            NavItem(ControllerTab.TOOLS, R.string.nav_tools, R.drawable.ic_nav_tools),
            NavItem(ControllerTab.MORE, R.string.nav_more, R.drawable.ic_nav_more),
        )

        val renderContent: @Composable (Modifier) -> Unit = { contentModifier ->
            Column(modifier = contentModifier) {
                state.feedback?.let { fb ->
                    val textRes = fb.errorCode?.let { StringLookups.errorMessage(it) }
                        ?: StringLookups.feedbackMessage(fb.messageKey)
                    val bodyText = when {
                        textRes != null && fb.messageKey == "force_stop_done" ->
                            stringResource(textRes, fb.detail.toIntOrNull() ?: 0)
                        textRes != null && fb.messageKey == "wallpaper_ok" -> {
                            val parts = fb.detail.split(":")
                            stringResource(
                                textRes,
                                parts.getOrNull(0)?.toIntOrNull() ?: 0,
                                parts.getOrNull(1)?.toIntOrNull() ?: 0,
                                parts.getOrNull(2).orEmpty(),
                            )
                        }
                        textRes != null && (fb.messageKey == "vault_wrong_pin" || fb.messageKey == "recovery_wrong" || fb.messageKey == "vault_locked_out") ->
                            stringResource(textRes, fb.detail.toIntOrNull() ?: 1)
                        textRes != null -> stringResource(textRes)
                        else -> fb.detail
                    }
                    NoticeBanner(
                        title = fb.errorCode?.let { com.mbios.line.data.platform.BidiUtils.isolateLtr(it.name) }
                            ?: stringResource(if (fb.isError) R.string.state_failed else R.string.state_verified),
                        body = bodyText,
                        tone = if (fb.isError) BannerTone.DANGER else BannerTone.POSITIVE,
                        iconRes = if (fb.isError) R.drawable.ic_error else R.drawable.ic_check_circle,
                        modifier = Modifier.padding(horizontal = WpiosMetrics.Space16, vertical = WpiosMetrics.Space8),
                        action = {
                            TextButton(
                                onClick = onDismissFeedback,
                                modifier = Modifier.heightIn(min = WpiosMetrics.MinTouchTarget),
                            ) {
                                Text(stringResource(R.string.action_close))
                            }
                        },
                    )
                }

                Crossfade(
                    targetState = state.selectedTab,
                    animationSpec = tween(durationMillis = if (reduceMotion) 0 else 180),
                    label = "tab_crossfade",
                ) { tab ->
                    when (tab) {
                        ControllerTab.HOME -> HomeScreen(
                            state = state,
                            onRefresh = onRefresh,
                            onToggleMaster = onToggleMaster,
                            onTestAck = onTestAck,
                            onForceStopConfirmed = onForceStopConfirmed,
                        )
                        ControllerTab.FEATURES -> FeaturesScreen(
                            state = state,
                            isExpandedWidth = isExpanded,
                            onSearchChange = onFeatureSearchChange,
                            onFilterChange = onFeatureFilterChange,
                            onSelectFeature = onSelectFeature,
                            onToggleFeature = onToggleFeature,
                        )
                        ControllerTab.STUDIO -> StudioScreen(
                            state = state,
                            onSetThemeMode = onSetThemeMode,
                            onSetReduceMotion = onSetReduceMotion,
                            onSelectLocale = onSelectLocale,
                            onSwitchAlias = onSwitchAlias,
                            onSelectTheme = onSelectTheme,
                            onImportJson = onImportJson,
                            onImportZip = onImportZip,
                            onExportZip = onExportZip,
                            onDeleteTheme = onDeleteTheme,
                            onPickWallpaper = onPickWallpaper,
                            onClearWallpaper = onClearWallpaper,
                        )
                        ControllerTab.TOOLS -> ToolsScreen(
                            state = state,
                            isExpandedWidth = isExpanded,
                            onSelectTool = onSelectTool,
                            onOpenHttpsUrl = onOpenHttpsUrl,
                            onAddScheduled = onAddScheduled,
                            onCancelScheduled = onCancelScheduled,
                            onAddAutoReply = onAddAutoReply,
                            onRemoveAutoReply = onRemoveAutoReply,
                            onConfigureVaultPin = onConfigureVaultPin,
                            onVerifyVaultPin = onVerifyVaultPin,
                            onVerifyRecoveryAnswer = onVerifyRecoveryAnswer,
                            onEnrollBiometric = onEnrollBiometric,
                            onUnlockBiometric = onUnlockBiometric,
                            onLockVaultNow = onLockVaultNow,
                            onResetVaultConfirmed = onResetVaultConfirmed,
                        )
                        ControllerTab.MORE -> MoreScreen(
                            state = state,
                            isExpandedWidth = isExpanded,
                            onSelectDestination = onSelectMoreDestination,
                            onDiagFilterChange = onDiagFilterChange,
                            onExportLogs = onExportLogs,
                            onLogsCopied = onLogsCopied,
                            onClearLogs = onClearLogs,
                            redactedLogsProvider = redactedLogsProvider,
                            onOpenHttpsUrl = onOpenHttpsUrl,
                        )
                    }
                }
            }
        }

        if (isExpanded) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = colors.surface,
                    modifier = Modifier.fillMaxHeight(),
                ) {
                    navItems.forEach { item ->
                        NavigationRailItem(
                            selected = state.selectedTab == item.tab,
                            onClick = { onSelectTab(item.tab) },
                            icon = {
                                Icon(
                                    painter = painterResource(item.iconRes),
                                    contentDescription = stringResource(item.labelRes),
                                )
                            },
                            label = { Text(stringResource(item.labelRes)) },
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    renderContent(Modifier.fillMaxSize())
                }
            }
        } else {
            Scaffold(
                containerColor = colors.background,
                bottomBar = {
                    NavigationBar(
                        containerColor = colors.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        navItems.forEach { item ->
                            NavigationBarItem(
                                selected = state.selectedTab == item.tab,
                                onClick = { onSelectTab(item.tab) },
                                icon = {
                                    Icon(
                                        painter = painterResource(item.iconRes),
                                        contentDescription = stringResource(item.labelRes),
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                            )
                        }
                    }
                },
            ) { innerPadding ->
                renderContent(
                    Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                )
            }
        }
    }
}

private data class NavItem(
    val tab: ControllerTab,
    val labelRes: Int,
    val iconRes: Int,
)
