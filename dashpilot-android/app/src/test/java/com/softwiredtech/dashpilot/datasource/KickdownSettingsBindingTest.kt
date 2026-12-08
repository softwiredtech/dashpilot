package com.softwiredtech.dashpilot.datasource

import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.KickdownSettings
import com.softwiredtech.dashpilot.datamodel.dash.dashValues
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class KickdownSettingsBindingTest {
    @Test fun defaultsExposeBooleanAndRiveFloatWithEightyPercentThreshold() {
        val values = DashState().dashValues()
        assertEquals(false, values["kickdownEnabled"])
        assertEquals(80f, values["kickdownThreshold"])
    }

    @Test fun disabledKickdownRetainsItsSavedThreshold() {
        val values = DashState(kickdownSettings = KickdownSettings(false, 55)).dashValues()
        assertEquals(false, values["kickdownEnabled"])
        assertEquals(55f, values["kickdownThreshold"])
    }

    @Test fun thresholdMatchesFirmwareBounds() {
        for ((saved, expected) in listOf(0 to 10f, 10 to 10f, 80 to 80f, 95 to 95f, 100 to 95f)) {
            assertEquals(expected, DashState(kickdownSettings = KickdownSettings(true, saved))
                .dashValues()["kickdownThreshold"])
        }
    }

    @Test fun configurationChangesReachCachedDashboardWithoutAnotherVehicleFrame() = runTest {
        val frame = DashState(carState = CarState(egoSpeed = 87f, accelPedalPos = 65f))
        val source = MutableStateFlow(frame)
        val config = MutableStateFlow(KickdownSettings())
        val cache = source.withKickdownSettings(config).cacheForConnection(backgroundScope)
        runCurrent()
        config.value = KickdownSettings(true, 60)
        runCurrent()
        assertEquals(true, cache.value.dashValues()["kickdownEnabled"])
        assertEquals(60f, cache.value.dashValues()["kickdownThreshold"])
        assertEquals(frame.carState, cache.value.carState)
        config.value = KickdownSettings(false, 45)
        runCurrent()
        assertEquals(false, cache.value.dashValues()["kickdownEnabled"])
        assertEquals(45f, cache.value.dashValues()["kickdownThreshold"])
        assertEquals(frame.carState, cache.value.carState)
    }
}
