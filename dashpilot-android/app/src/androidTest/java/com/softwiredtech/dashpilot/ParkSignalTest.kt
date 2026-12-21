package com.softwiredtech.dashpilot

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.softwiredtech.dashpilot.datasource.ParkSignal
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ParkSignalTest {
    @Test fun onlyFreshParkPermitsCommands() {
        var now = 1000L
        val signal = ParkSignal { now }
        assertFalse(signal.isParked)
        signal.observe(1)
        assertTrue(signal.isParked)
        now += 499
        signal.observe(1)
        now += 1
        assertTrue(signal.isParked)
        now += 499
        assertFalse(signal.isParked)
        for (gear in listOf(0, 2, 3, 4, 7)) {
            signal.observe(1)
            signal.observe(gear)
            assertFalse(signal.isParked)
        }
        signal.observe(1)
        signal.clear()
        assertFalse(signal.isParked)
    }
}
