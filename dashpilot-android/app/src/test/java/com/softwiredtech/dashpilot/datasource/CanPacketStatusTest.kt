package com.softwiredtech.dashpilot.datasource

import com.softwiredtech.dashpilot.ble.VehicleControl
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class CanPacketStatusTest {
    @Test
    fun regen_limit_status_frame_goes_to_the_callback_not_the_decoder() {
        val packet = ByteBuffer.allocate(1 + 2 * 10 + 8 + 1)
            .order(ByteOrder.LITTLE_ENDIAN)
            .put(2.toByte())
        // A car frame on bus 1.
        packet.putInt(0).put(1.toByte()).putInt(0x405).put(8.toByte()).put(ByteArray(8))
        // The firmware status frame: regen limit 50 %.
        packet.putInt(0).put(DASHKIT_STATUS_BUS.toByte()).putInt(DASHKIT_STATUS_REGEN_LIMIT_ID)
            .put(1.toByte()).put(50.toByte())

        val status = mutableListOf<Pair<Int, ByteArray>>()
        val parsed = parseCanPacket(packet.array()) { address, data -> status += address to data }

        // Only the car frame reaches the decoder.
        assertEquals(1, parsed.count)
        assertEquals(1, parsed.buses[0])
        assertEquals(0x405, parsed.addresses[0])
        assertEquals(1, status.size)
        assertEquals(DASHKIT_STATUS_REGEN_LIMIT_ID, status[0].first)
        assertEquals(50, status[0].second[0].toInt() and 0xFF)
    }

    @Test
    fun regen_limit_status_tells_if_a_limit_can_be_selected() {
        assertEquals(RegenLimitStatus(0xFF, false), parseRegenLimitStatus(byteArrayOf(-1, 0)))
        assertEquals(RegenLimitStatus(0, true), parseRegenLimitStatus(byteArrayOf(0, 1)))
        // Older firmware sends only the limit. The selection stays enabled.
        assertEquals(RegenLimitStatus(25, true), parseRegenLimitStatus(byteArrayOf(25)))
        assertEquals(null, parseRegenLimitStatus(byteArrayOf()))
    }

    @Test
    fun next_regen_limit_follows_the_firmware_cycle() {
        val default = VehicleControl.REGEN_LIMIT_DEFAULT
        assertEquals(0, VehicleControl.nextRegenLimit(default))
        assertEquals(25, VehicleControl.nextRegenLimit(0))
        assertEquals(50, VehicleControl.nextRegenLimit(25))
        assertEquals(75, VehicleControl.nextRegenLimit(50))
        assertEquals(default, VehicleControl.nextRegenLimit(75))
        // A value that is not a step goes to the next step above it.
        assertEquals(50, VehicleControl.nextRegenLimit(30))
        assertEquals(default, VehicleControl.nextRegenLimit(100))
    }
}
