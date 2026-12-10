package com.softwiredtech.dashpilot.datasource

import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.KickdownSettings
import com.softwiredtech.dashpilot.datamodel.dash.dashValues
import org.junit.Assert.assertEquals
import org.junit.Test

class KickdownSettingsBindingTest {
    @Test fun exposesSavedSettingsAndClampsThreshold() {
        assertEquals(80f, DashState().dashValues()["kickdownThreshold"])
        for ((settings, expected) in listOf(
            KickdownSettings(false, 55) to 55f,
            KickdownSettings(true, 0) to 10f,
            KickdownSettings(true, 100) to 95f
        )) {
            val values = DashState(kickdownSettings = settings).dashValues()
            assertEquals(settings.enabled, values["kickdownEnabled"])
            assertEquals(expected, values["kickdownThreshold"])
        }
    }
}
