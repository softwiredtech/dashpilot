package com.softwiredtech.dashpilot.vehicle

import com.softwiredtech.dashpilot.datamodel.dash.CarState
import org.junit.Assert.assertEquals
import org.junit.Test

// Kotlin indices must match CarState::GESTURE_OFFSET (63) in car_state.h.
class TapGestureBindingTest {
    @Test fun readsGestureSlots() {
        val values = DoubleArray(CarState.FIELD_COUNT)
        values[62] = 1.0
        values[63] = 4.0
        values[64] = 7.0
        val car = CanFrameDecoder.arrayToCarState(values)
        assertEquals(65, CarState.FIELD_COUNT)
        assertEquals(true, car.accelPedalAvailable)
        assertEquals(4, car.gestureFingers)
        assertEquals(7, car.gestureSeq)
    }
}
