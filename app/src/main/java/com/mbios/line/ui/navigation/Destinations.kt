package com.mbios.line.ui.navigation

import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.graphics.vector.ImageVector
import com.mbios.line.R

object Routes {
    const val ONBOARDING = "onboarding"
    const val HOME = "home"
    const val FEATURES = "features"
    const val FEATURES_WITH_TAB = "features/{tab}"
    const val STUDIO = "studio"
    const val TOOLS = "tools"
    const val LOG_VIEWER = "log_viewer?tag={tag}&query={query}"
    const val ABOUT = "about"

    fun featuresTab(tabIndex: Int): String = "features/$tabIndex"

    fun logViewer(tag: String? = null, query: String? = null): String {
        val encodedTag = Uri.encode(tag.orEmpty())
        val encodedQuery = Uri.encode(query.orEmpty())
        return "log_viewer?tag=$encodedTag&query=$encodedQuery"
    }
}

data class TopNavDestination(
    val route: String,
    @StringRes val labelRes: Int,
    val icon: ImageVector,
)

val BottomBarDestinations = listOf(
    TopNavDestination(Routes.HOME, R.string.nav_home, Icons.Rounded.Home),
    TopNavDestination(Routes.FEATURES, R.string.nav_features, Icons.Rounded.Tune),
    TopNavDestination(Routes.STUDIO, R.string.nav_studio, Icons.Rounded.AutoAwesome),
    TopNavDestination(Routes.TOOLS, R.string.nav_tools, Icons.Rounded.Build),
    TopNavDestination(Routes.ABOUT, R.string.nav_about, Icons.Rounded.Info),
)
