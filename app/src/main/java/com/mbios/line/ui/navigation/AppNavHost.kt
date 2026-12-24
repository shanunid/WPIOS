package com.mbios.line.ui.navigation

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.mbios.line.R
import com.mbios.line.data.schema.FeatureCategory
import com.mbios.line.ui.about.AboutScreen
import com.mbios.line.ui.features.FeaturesScreen
import com.mbios.line.ui.home.HomeScreen
import com.mbios.line.ui.onboarding.OnboardingScreen
import com.mbios.line.ui.state.ControllerUiState
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.state.UiEvent
import com.mbios.line.ui.tools.LogViewerScreen
import com.mbios.line.ui.tools.ToolsScreen

@Composable
fun AppNavHost(
    viewModel: ControllerViewModel,
    uiState: ControllerUiState,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val navBackStack by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStack?.destination?.route.orEmpty()

    val startDestination = if (uiState.prefs.onboardingCompleted) Routes.HOME else Routes.ONBOARDING
    val showBottomBar = currentRoute != Routes.ONBOARDING && !currentRoute.startsWith("log_viewer")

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
                is UiEvent.SimpleMessage -> {
                    snackbarHostState.showSnackbar(event.text)
                }
                is UiEvent.ShareIntent -> {
                    runCatching { context.startActivity(event.intent) }
                }
            }
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            if (showBottomBar) {
                NavigationBar {
                    BottomBarDestinations.forEach { dest ->
                        val selected = currentRoute == dest.route ||
                            (dest.route == Routes.FEATURES && currentRoute.startsWith("features"))
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(dest.route) {
                                    popUpTo(Routes.HOME) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = {
                                Icon(
                                    imageVector = dest.icon,
                                    contentDescription = stringResource(dest.labelRes),
                                )
                            },
                            label = { Text(stringResource(dest.labelRes)) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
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
}
