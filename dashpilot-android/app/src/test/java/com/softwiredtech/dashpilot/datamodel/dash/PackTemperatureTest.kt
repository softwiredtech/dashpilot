package com.softwiredtech.dashpilot.datamodel.dash

import com.softwiredtech.dashpilot.ui.formatTemperature
import com.softwiredtech.dashpilot.ui.packTempText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

// 0 °C is a real pack temperature in winter, not "no value".
class PackTemperatureTest {
    private fun isPackTempFrame(bus: Int, address: Int, data: ByteArray) =
        com.softwiredtech.dashpilot.datasource.isPackTempFrame(bus, address, data, 0, data.size)

    private lateinit var savedLocale: Locale

    @Before
    fun setLocale() {
        savedLocale = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(savedLocale)
    }

    @Test
    fun zero_celsius_shows_as_zero_when_received() {
        assertEquals("0°C", packTempText(0f, available = true, imperial = false))
    }

    @Test
    fun missing_pack_temperature_shows_a_dash() {
        assertEquals("—", packTempText(0f, available = false, imperial = false))
    }

    @Test
    fun imperial_converts_zero_celsius_to_32_fahrenheit() {
        val car = CarState(packTMin = 0f, packTMax = 10f, packTempAvailable = true).toImperial()
        assertEquals(32f, car.packTMin, 0.001f)
        assertEquals(50f, car.packTMax, 0.001f)
        assertEquals("32°F", packTempText(car.packTMin, car.packTempAvailable, imperial = true))
    }

    @Test
    fun imperial_keeps_a_missing_pack_temperature_missing() {
        val car = CarState().toImperial()
        assertEquals(0f, car.packTMin, 0f)
        assertFalse(car.packTempAvailable)
    }

    @Test
    fun just_below_zero_has_no_minus_sign() {
        assertEquals("0°C", formatTemperature(-0.25f, imperial = false))
    }

    @Test
    fun setpoint_keeps_half_degrees_and_follows_the_locale() {
        assertEquals("21.5°C", formatTemperature(21.5f, imperial = false, halfDegrees = true))
        Locale.setDefault(Locale.GERMANY)
        assertEquals("21,5°C", formatTemperature(21.5f, imperial = false, halfDegrees = true))
        assertEquals("22°C", formatTemperature(22f, imperial = false, halfDegrees = true))
    }

    @Test
    fun pack_temperature_frame_is_bms_min_max_mux_zero_on_the_vehicle_bus() {
        assertTrue(isPackTempFrame(1, 0x332, byteArrayOf(0x00, 0x50, 0x50, 0x50)))
        // Mux 1 carries cell voltages.
        assertFalse(isPackTempFrame(1, 0x332, byteArrayOf(0x01, 0x50)))
        assertFalse(isPackTempFrame(0, 0x332, byteArrayOf(0x00)))
        assertFalse(isPackTempFrame(1, 0x333, byteArrayOf(0x00)))
        assertFalse(isPackTempFrame(1, 0x332, byteArrayOf()))
    }
}
