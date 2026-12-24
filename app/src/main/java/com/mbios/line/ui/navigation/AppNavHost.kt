package com.mbios.line.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mbios.line.R
import com.mbios.line.data.channel.ApplyState
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.ui.about.AboutScreen
import com.mbios.line.ui.components.FloatingApplyBar
import com.mbios.line.ui.features.FeaturesScreen
import com.mbios.line.ui.home.HomeScreen
import com.mbios.line.ui.onboarding.OnboardingScreen
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.state.UiEvent
import com.mbios.line.ui.studio.StudioScreen
import com.mbios.line.ui.theme.WpiosTokens
import com.mbios.line.ui.tools.LogViewerScreen
import com.mbios.line.ui.tools.ToolsScreen

@Composable
fun AppNavHost(
    viewModel: ControllerViewModel,
    uiState: ControllerUiState,
) {
    val colors = WpiosTokens.colors
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route.orEmpty()

    val startDestination = if (uiState.prefs.onboardingCompleted) Routes.HOME else Routes.ONBOARDING
    val showChrome = currentRoute != Routes.ONBOARDING && !currentRoute.startsWith("log_viewer")
    val showApplyBar = showChrome && uiState.pendingChanges.isNotEmpty()

    val applyFailedTemplate = stringResource(R.string.snackbar_apply_failed)
    val detailsLabel = stringResource(R.string.action_details)

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is UiEvent.ApplyFailedSnackbar -> {
                    val result = snackbarHostState.showSnackbar(
                        message = applyFailedTemplate.format(event.errorCode),
                        actionLabel = detailsLabel,
                        duration = SnackbarDuration.Long,
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        val tagHint = when {
                            event.errorCode.startsWith("CHANNEL_") -> "CHANNEL"
                            event.errorCode.startsWith("VERSION_") -> "VERSION"
                            event.errorCode.startsWith("SIGNATURE_") -> "SIGNATURE"
                            event.errorCode.startsWith("ROOT_") -> "ROOT"
                            event.errorCode.startsWith("CONFIG_") -> "CONFIG"
                            event.errorCode.startsWith("BOOT_") -> "BOOT"
                            else -> ""
                        }
                        navController.navigate(Routes.logViewer(tag = tagHint, query = event.errorCode))
                    }
                }
                is UiEvent.SimpleMessage -> snackbarHostState.showSnackbar(event.text)
                is UiEvent.ShareIntent -> runCatching { context.startActivity(event.intent) }
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = colors.canvas,
            snackbarHost = {
                Box(modifier = Modifier.padding(bottom = if (showApplyBar) 144.dp else if (showChrome) 88.dp else 10.dp)) {
                    SnackbarHost(snackbarHostState)
                }
            },
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = startDestination,
                enterTransition = { fadeIn() },
                exitTransition = { fadeOut() },
                modifier = Modifier.padding(padding),
            ) {
                composable(Routes.ONBOARDING) {
                    OnboardingScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onDone = {
                            navController.navigate(Routes.HOME) {
                                popUpTo(Routes.ONBOARDING) { inclusive = true }
                            }
                        },
                    )
                }

                composable(Routes.HOME) {
                    HomeScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenCategory = { category ->
                            viewModel.selectCategory(category)
                            navController.navigate(Routes.featuresTab(FeatureCategory.entries.indexOf(category)))
                        },
                        onOpenStudio = {
                            navController.navigate(Routes.STUDIO) {
                                popUpTo(Routes.HOME) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        onOpenLogs = { tag, query ->
                            navController.navigate(Routes.logViewer(tag, query))
                        },
                    )
                }

                composable(Routes.FEATURES) {
                    FeaturesScreen(uiState = uiState, viewModel = viewModel)
                }

                composable(
                    route = Routes.FEATURES_WITH_TAB,
                    arguments = listOf(navArgument("tab") { type = NavType.IntType; defaultValue = 0 }),
                ) { entry ->
                    val tabIdx = entry.arguments?.getInt("tab") ?: 0
                    val category = FeatureCategory.entries.getOrElse(tabIdx) { FeatureCategory.INTERFACE }
                    LaunchedEffect(category) {
                        viewModel.selectCategory(category)
                    }
                    FeaturesScreen(uiState = uiState, viewModel = viewModel)
                }

                composable(Routes.STUDIO) {
                    StudioScreen(uiState = uiState, viewModel = viewModel)
                }

                composable(Routes.TOOLS) {
                    ToolsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenLogViewer = { navController.navigate(Routes.logViewer()) },
                    )
                }

                composable(
                    route = Routes.LOG_VIEWER,
                    arguments = listOf(
                        navArgument("tag") { type = NavType.StringType; defaultValue = "" },
                        navArgument("query") { type = NavType.StringType; defaultValue = "" },
                    ),
                ) { entry ->
                    val initialTag = entry.arguments?.getString("tag").orEmpty()
                    val initialQuery = entry.arguments?.getString("query").orEmpty()
                    LogViewerScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        initialTag = initialTag,
                        initialQuery = initialQuery,
                        onBack = { navController.popBackStack() },
                    )
                }

                composable(Routes.ABOUT) {
                    AboutScreen(
                        uiState = uiState,
                        onOpenLogViewer = { navController.navigate(Routes.logViewer()) },
                    )
                }
            }
        }

        if (showChrome) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FloatingApplyBar(
                    visible = uiState.pendingChanges.isNotEmpty(),
                    pendingCount = uiState.pendingChanges.size,
                    waiting = uiState.applyState is ApplyState.Waiting,
                    canApply = uiState.versionReport.canActivate,
                    labelText = stringResource(R.string.home_pending_title, uiState.pendingChanges.size),
                    applyButtonText = stringResource(R.string.action_apply_short),
                    onApply = { viewModel.applyPendingConfig() },
                    onResetDraft = {
                        navController.navigate(Routes.TOOLS) {
                            popUpTo(Routes.HOME) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    },
                )

                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = colors.card.copy(alpha = 0.96f),
                    border = BorderStroke(0.6.dp, colors.cardBorder),
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(16.dp, RoundedCornerShape(28.dp), clip = false),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BottomBarDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route ||
                                (dest.route == Routes.FEATURES && currentRoute.startsWith("features"))
                            val itemColor = if (selected) colors.accent else colors.inkTertiary
                            val bgColor = if (selected) colors.accentContainer else Color.Transparent
                            Surface(
                                color = bgColor,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(CircleShape)
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        navController.navigate(dest.route) {
                                            popUpTo(Routes.HOME) { saveState = true }
                                            launchSingleTop = true
                                            restoreState = true
                                        }
                                    },
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                    modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp),
                                ) {
                                    Icon(
                                        imageVector = dest.icon,
                                        contentDescription = stringResource(dest.labelRes),
                                        tint = itemColor,
                                        modifier = Modifier.size(20.dp),
                                    )
                                    Text(
                                        text = stringResource(dest.labelRes),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = itemColor,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
