package com.mbios.line

import android.content.Context
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mbios.line.core.LocaleHelper
import com.mbios.line.ui.navigation.AppNavHost
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosTheme

class MainActivity : AppCompatActivity() {
    override fun attachBaseContext(newBase: Context) {
        val cachedTag = (newBase.applicationContext as? ControllerApp)?.cachedLanguageTag ?: "system"
        super.attachBaseContext(LocaleHelper.wrapContext(newBase, cachedTag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val app = application as ControllerApp
        setContent {
            val vm: ControllerViewModel = viewModel(
                factory = ControllerViewModel.Factory(app),
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(Unit) {
                vm.onLaunch()
            }

            val direction = if (LocaleHelper.isRtl(uiState.prefs.languageTag)) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                WpiosTheme(
                    darkTheme = uiState.prefs.darkMode,
                    reduceMotion = uiState.prefs.reduceMotion,
                    accentTheme = uiState.activeAccentTheme,
                ) {
                    AppNavHost(viewModel = vm, uiState = uiState)
                }
            }
        }
    }
}
