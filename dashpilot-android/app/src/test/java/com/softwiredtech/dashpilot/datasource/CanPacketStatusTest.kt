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
        assertEquals(RegenLimitStatus(0xFF, false, 0x56), parseRegenLimitStatus(byteArrayOf(-1, 0, 0x56)))
        assertEquals(RegenLimitStatus(30, true, 0x56), parseRegenLimitStatus(byteArrayOf(30, 1, 0x56)))
        assertEquals(RegenLimitStatus(25, false, 0), parseRegenLimitStatus(byteArrayOf(25)))
        assertEquals(RegenLimitStatus(0, true, 0), parseRegenLimitStatus(byteArrayOf(0, 1)))
        assertEquals(null, parseRegenLimitStatus(byteArrayOf(101, 1, 0x56)))
        assertEquals(null, parseRegenLimitStatus(byteArrayOf()))
    }

    @Test
    fun status_only_packet_has_no_car_frames() {
        val packet = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).putInt(0).put(DASHKIT_STATUS_BUS.toByte()).putInt(DASHKIT_STATUS_REGEN_LIMIT_ID)
            .put(3).put(30).put(1).put(0x56)
        var status: RegenLimitStatus? = null
        val parsed = parseCanPacket(packet.array()) { _, bytes -> status = parseRegenLimitStatus(bytes) }
        assertEquals(0, parsed.count)
        assertEquals(RegenLimitStatus(30, true, VehicleControl.CMD_REGEN_LIMIT_SET), status)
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
