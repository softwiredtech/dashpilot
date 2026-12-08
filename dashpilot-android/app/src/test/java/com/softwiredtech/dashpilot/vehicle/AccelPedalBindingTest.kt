package com.softwiredtech.dashpilot.vehicle

import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.dashValues
import com.softwiredtech.dashpilot.js.CarStateBridge
import org.junit.Assert.*
import org.junit.Test

class AccelPedalBindingTest {
    @Test fun missingReadingDiffersFromReleasedPedal() {
        val missing = DashState().dashValues()
        assertEquals(0f, missing["accelPedalPos"])
        assertEquals(false, missing["accelPedalAvailable"])
        val released = DashState(carState = CarState(accelPedalAvailable = true)).dashValues()
        assertEquals(0f, released["accelPedalPos"])
        assertEquals(true, released["accelPedalAvailable"])
    }

    @Test fun nativeArrayReachesRiveAndWebBindingsWithoutChangingExistingFields() {
        val values = DoubleArray(CarState.FIELD_COUNT)
        values[1] = 87.0
        values[60] = 65.0
        values[61] = 75.2
        values[62] = 1.0
        val car = CanFrameDecoder.arrayToCarState(values)
        val rive = DashState(carState = car).dashValues()
        assertEquals(87f, rive["egoSpeed"])
        assertEquals(65f, car.ambientLightingBrightness)
        assertEquals(75.2f, rive["accelPedalPos"])
        assertEquals(true, rive["accelPedalAvailable"])
        val web = CarStateBridge()
        web.update(car)
        assertEquals(75.2f, web.getAccelPedalPos(), 0.001f)
        assertTrue(web.isAccelPedalAvailable())
    }

    @Test fun imperialConversionLeavesPedalPercentageUnchanged() {
        val car = CarState(accelPedalPos = 42.4f, accelPedalAvailable = true).toImperial()
        assertEquals(42.4f, car.accelPedalPos, 0.001f)
        assertTrue(car.accelPedalAvailable)
    }
}
