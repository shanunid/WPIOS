package com.mbios.line

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mbios.line.core.LocaleHelper
import com.mbios.line.core.ProviderContract
import com.mbios.line.ui.navigation.AppNavHost
import com.mbios.line.ui.state.ControllerViewModel
import com.mbios.line.ui.theme.WpiosTheme

class MainActivity : AppCompatActivity() {
    private val pendingInAppSyncJson = mutableStateOf<String?>(null)

    override fun attachBaseContext(newBase: Context) {
        val cachedTag = (newBase.applicationContext as? ControllerApp)?.cachedLanguageTag ?: "system"
        super.attachBaseContext(LocaleHelper.wrapContext(newBase, cachedTag))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        captureInAppSyncExtra(intent)
        val app = application as ControllerApp
        setContent {
            val vm: ControllerViewModel = viewModel(
                factory = ControllerViewModel.Factory(app),
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()
            val syncPayload by pendingInAppSyncJson
            val effectiveDark = uiState.prefs.darkMode || uiState.activeAccentTheme == "ios_oled_black"

            SideEffect {
                val controller = WindowCompat.getInsetsController(window, window.decorView)
                controller.isAppearanceLightStatusBars = !effectiveDark
                controller.isAppearanceLightNavigationBars = !effectiveDark
            }

            LaunchedEffect(Unit) {
                vm.onLaunch()
            }

            LaunchedEffect(uiState.loaded, syncPayload) {
                val payload = syncPayload
                if (uiState.loaded && !payload.isNullOrBlank()) {
                    pendingInAppSyncJson.value = null
                    vm.syncConfigFromInAppMenu(payload)
                }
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

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureInAppSyncExtra(intent)
    }

    private fun captureInAppSyncExtra(intent: Intent?) {
        val raw = intent?.getStringExtra(ProviderContract.EXTRA_INAPP_CONFIG_JSON)
        if (!raw.isNullOrBlank()) {
            pendingInAppSyncJson.value = raw
            intent.removeExtra(ProviderContract.EXTRA_INAPP_CONFIG_JSON)
        }
    }
}
