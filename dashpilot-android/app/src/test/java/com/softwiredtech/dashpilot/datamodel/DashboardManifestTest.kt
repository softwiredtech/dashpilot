package com.softwiredtech.dashpilot.datamodel

import com.softwiredtech.dashpilot.datamodel.dash.CanMessageRef
import com.softwiredtech.dashpilot.datamodel.dash.DashboardManifest
import com.softwiredtech.dashpilot.datamodel.dash.ManifestParseException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class DashboardManifestTest {
    @Test
    fun canMessagesAcceptNamesAndBusPinnedEntries() {
        val manifest = DashboardManifest.parse(
            """{"manifestVersion":1,"id":"x","settings":[],
               "canMessages":["DI_torque",{"message":"BMS_status","bus":1},{"message":"UI_range"}]}"""
        )
        assertEquals(
            listOf(CanMessageRef("DI_torque"), CanMessageRef("BMS_status", 1), CanMessageRef("UI_range")),
            manifest.canMessages
        )
    }

    @Test
    fun canMessagesDefaultToNone() {
        val manifest = DashboardManifest.parse("""{"manifestVersion":1,"id":"x","settings":[]}""")
        assertEquals(emptyList<CanMessageRef>(), manifest.canMessages)
    }

    @Test
    fun canMessageWithoutANameIsRejected() {
        assertThrows(ManifestParseException::class.java) {
            DashboardManifest.parse("""{"manifestVersion":1,"id":"x","settings":[],"canMessages":[{"bus":1}]}""")
        }
    }
}
