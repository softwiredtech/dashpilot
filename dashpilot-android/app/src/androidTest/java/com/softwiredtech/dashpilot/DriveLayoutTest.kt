package com.softwiredtech.dashpilot

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.ui.HomeScreen
import org.junit.Rule
import org.junit.Test

class DriveLayoutTest {
    @get:Rule val compose = createComposeRule()

    @Test fun largeTextCanScrollToTheLastLandscapeTile() {
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale = 1.8f)) {
                Box(Modifier.size(720.dp, 360.dp)) {
                    HomeScreen(
                        connectionStatus = ConnectionStatus.Disconnected, activeSourceType = null,
                        bleManager = null, dashState = null, pinnedControlId = null,
                        teslaStatus = null, teslaResetPending = null, onEnrollTesla = {},
                        onConnect = { _, _ -> }, onDisconnect = {}, onNext = {}, onBattery = {},
                        onClimate = {}, onDrive = {}, onSettingsClick = {}
                    )
                }
            }
        }
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        compose.onNodeWithText(context.getString(R.string.home_widget_odometer), useUnmergedTree = true)
            .performScrollTo().assertIsDisplayed().assertHeightIsAtLeast(16.dp)
    }
}
