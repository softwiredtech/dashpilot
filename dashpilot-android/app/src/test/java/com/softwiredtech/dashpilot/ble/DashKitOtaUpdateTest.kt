package com.softwiredtech.dashpilot.ble

import com.softwiredtech.dashpilot.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DashKitOtaUpdateTest {
    @Test fun installRequiresParkOnTheConfirmedConnection() {
        assertNull(installBlockReason(sameConnection = true, isParked = true))
        assertEquals(R.string.settings_firmware_shift_to_park, installBlockReason(sameConnection = true, isParked = false))
        assertEquals(R.string.ota_error_disconnected, installBlockReason(sameConnection = false, isParked = true))
        assertEquals(R.string.ota_error_disconnected, installBlockReason(sameConnection = false, isParked = false))
    }

    @Test fun cancelStopsAtTheFinalWriteBeforeTheDeviceAcknowledgesIt() {
        assertTrue(OtaState.Connecting.canCancel)
        assertTrue(OtaState.Uploading(0.99f).canCancel)
        assertFalse(OtaState.Uploading(1f).canCancel)
        assertFalse(OtaState.Rebooting.canCancel)
        assertFalse(OtaState.Error("Disconnected").canCancel)
        assertFalse(OtaState.Idle.canCancel)
    }
}
