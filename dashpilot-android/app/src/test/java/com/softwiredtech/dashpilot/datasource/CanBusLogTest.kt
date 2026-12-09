package com.softwiredtech.dashpilot.datasource

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class CanBusLogTest {
    @Test fun ignoresTimestampOnlyChangesAndIncludesFirstFrame() {
        val log = CanBusLog()
        repeat(5) { log.append(RawCanFrame(0, 0x118, byteArrayOf(1, 2), it.toLong())) }
        assertEquals(5, log.snapshot().size)
        assertEquals(1, log.snapshot(changesOnly = true).size)
        assertEquals(0L, log.snapshot(changesOnly = true).single().timestampMicros)
    }

    @Test fun comparesPayloadAndLengthIndependentlyForEachBusAndCanId() {
        val log = CanBusLog()
        log.append(RawCanFrame(0, 0x118, byteArrayOf(1)))
        log.append(RawCanFrame(1, 0x118, byteArrayOf(1)))
        log.append(RawCanFrame(0, 0x119, byteArrayOf(1)))
        log.append(RawCanFrame(0, 0x118, byteArrayOf(1)))
        log.append(RawCanFrame(0, 0x118, byteArrayOf(1, 0)))
        assertEquals(5, log.snapshot().size)
        assertEquals(4, log.snapshot(changesOnly = true).size)
        assertEquals("01 00", log.snapshot(changesOnly = true).first().hexData)
    }

    @Test fun returningToAnEarlierValueIsStillAChange() {
        val log = CanBusLog()
        for (value in listOf(1, 2, 1)) log.append(RawCanFrame(0, 0x118, byteArrayOf(value.toByte())))
        assertEquals(listOf("01", "02", "01"), log.snapshot(changesOnly = true).map { it.hexData })
    }

    @Test fun unchangedTrafficDoesNotEvictChangesAndPausedCaptureStaysFrozen() {
        val log = CanBusLog(2)
        log.append(RawCanFrame(0, 0x118, byteArrayOf(1)))
        val paused = log.capture()
        repeat(10) { log.append(RawCanFrame(0, 0x118, byteArrayOf(1))) }
        assertEquals(2, log.snapshot().size)
        assertEquals(0L, log.snapshot(changesOnly = true).single().id)
        log.append(RawCanFrame(0, 0x118, byteArrayOf(2)))
        log.append(RawCanFrame(0, 0x118, byteArrayOf(3)))
        assertEquals(listOf("03", "02"), log.snapshot(changesOnly = true).map { it.hexData })
        assertEquals("01", paused.changes.single().hexData)
        assertEquals(1, paused.all.size)
    }

    @Test fun clearAlsoResetsComparisonBaseline() {
        val log = CanBusLog()
        log.append(RawCanFrame(0, 0x118, byteArrayOf()))
        log.clear()
        assertTrue(log.snapshot(changesOnly = true).isEmpty())
        log.append(RawCanFrame(0, 0x118, byteArrayOf()))
        assertEquals(1, log.snapshot(changesOnly = true).size)
    }

    @Test fun packetPreservesUnsignedTimestampBusIdAndPayload() {
        val payload = ByteBuffer.allocate(14).order(ByteOrder.LITTLE_ENDIAN)
            .put(1).putInt(-1).put(2).putInt(0x1ABCDEFF).put(3).put(byteArrayOf(0, 0x80.toByte(), 0xFF.toByte())).array()
        val frame = parseCanPacket(payload).single()
        assertEquals(4294967295L, frame.timestampMicros)
        assertEquals(2, frame.bus)
        assertEquals(0x1ABCDEFF, frame.address)
        assertArrayEquals(byteArrayOf(0, 0x80.toByte(), 0xFF.toByte()), frame.data)
        assertTrue(parseCanPacket(payload.copyOf(payload.size - 2)).isEmpty())
    }

    @Test fun retainsNewestFramesInNewestFirstOrderWithFixedCapacity() {
        val log = CanBusLog(3)
        repeat(10) { log.append(RawCanFrame(it % 2, it, byteArrayOf(it.toByte()), it.toLong())) }
        val snapshot = log.snapshot()
        assertEquals(listOf(9, 8, 7), snapshot.map { it.address })
        assertEquals(listOf(9L, 8L, 7L), snapshot.map { it.timestampMicros })
        assertEquals(listOf("09", "08", "07"), snapshot.map { it.hexData })
    }

    @Test fun frozenSnapshotIsIndependentOfIncomingBuffersAndLaterMessages() {
        val log = CanBusLog(2)
        val data = byteArrayOf(0x80.toByte(), 0xFF.toByte())
        log.append(RawCanFrame(1, 0x118, data, 42))
        data[0] = 0
        val paused = log.snapshot()
        repeat(4) { log.append(RawCanFrame(0, it, byteArrayOf())) }
        assertEquals("80 FF", paused.single().hexData)
        assertEquals(0x118, paused.single().address)
        assertEquals(2, log.snapshot().size)
        assertTrue(paused.single().line().contains("00000118"))
    }

    @Test fun clearRemovesRetainedFramesAndDoesNotReuseUiKeys() {
        val log = CanBusLog()
        log.append(RawCanFrame(0, 0x118, byteArrayOf()))
        val before = log.snapshot().single().id
        log.clear()
        assertTrue(log.snapshot().isEmpty())
        log.append(RawCanFrame(0, 0x118, byteArrayOf()))
        assertTrue(log.snapshot().single().id > before)
    }
}
