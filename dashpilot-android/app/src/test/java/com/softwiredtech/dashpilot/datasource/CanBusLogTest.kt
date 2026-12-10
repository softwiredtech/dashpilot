package com.softwiredtech.dashpilot.datasource

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class CanBusLogTest {
    @Test fun recordsOnlyWhileOpenAndRestoresSubscriptionsOnStop() {
        val log = CanBusLog()
        var loads = 0
        var requested = emptySet<CanBusId>()
        log.catalogProvider = { loads++; "" }
        log.subscriptionWriter = { requested = it; true }
        val frame = RawCanFrame(0, 921, byteArrayOf(1))
        log.append(frame)
        assertTrue(log.capture().all.isEmpty())
        log.start()
        log.append(frame)
        assertSame(frame.data, log.capture().all.single().frame.data)
        assertTrue(log.subscribe(setOf(CanBusId(1, 0x123))))
        log.subscriptionWriter = { false }
        assertFalse(log.subscribe(setOf(CanBusId(0, 0x234))))
        log.subscriptionWriter = { requested = it; true }
        log.refreshSubscriptions()
        assertEquals(setOf(CanBusId(1, 0x123)), requested)
        log.stop()
        log.append(frame)
        assertTrue(requested.isEmpty())
        assertTrue(log.capture().all.isEmpty())
        assertFalse(log.subscribe(setOf(CanBusId(1, 0x123))))
        log.start()
        assertEquals(1, loads)
    }

    @Test fun boundsBothHistoriesAndFiltersFrozenFrames() {
        val log = CanBusLog(2)
        val catalog = log.start()
        log.append(RawCanFrame(0, 921, byteArrayOf(1), 1))
        repeat(5) { log.append(RawCanFrame(0, 921, byteArrayOf(1), 2)) }
        val frozen = log.capture()
        assertEquals(2, frozen.all.size)
        assertEquals(1, frozen.changes.size)
        for (value in listOf(2, 1)) log.append(RawCanFrame(0, 921, byteArrayOf(value.toByte())))
        assertEquals(2, log.capture().changes.size)
        assertEquals(1, frozen.lines("0x399", true, catalog).size)
        assertTrue(frozen.lines("0x123", false, catalog).isEmpty())
        log.clear()
        assertTrue(log.capture().all.isEmpty())
    }

    @Test fun retainsUnsignedDeviceTimestamp() {
        val packet = ByteBuffer.allocate(12).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).putInt(-1).put(2).putInt(0x399).put(1).put(0x20).array()
        val frame = parseCanPacket(packet).single()
        assertEquals(4294967295L, frame.timestampMicros)
        assertEquals(2, frame.bus)
        assertEquals(0x20.toByte(), frame.data.single())
        assertTrue(parseCanPacket(packet.copyOf(packet.size - 1)).isEmpty())
    }
}
