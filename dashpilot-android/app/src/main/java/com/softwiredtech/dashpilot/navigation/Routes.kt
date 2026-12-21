package com.softwiredtech.dashpilot.navigation

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.Serializable

@Serializable
object OnboardingRoute

@Serializable
object SetupRoute

@Serializable
object SettingsRoute

/**
 * The Settings tab to show next (0 = General, 1 = DashKit). Set it before
 * navigating to [SettingsRoute]; SettingsScreen applies and clears it.
 */
object SettingsTabRequest {
    var tab by mutableStateOf<Int?>(null)
}

@Serializable
object TeslaEnrollRoute

@Serializable
object ThemePickerRoute

@Serializable
object AutomationsRoute

@Serializable
object BatteryRoute

@Serializable
object ClimateRoute

@Serializable
object ControlsRoute

@Serializable
data class DashboardRoute(
    val dashboardType: String,
    val dashboardUrl: String
)

@Serializable
data class DashboardPreviewRoute(val dashboardType: String, val dashboardUrl: String)
