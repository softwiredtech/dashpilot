package com.softwiredtech.dashpilot.datasource

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GattSessionTest {
    private val gatt = Any()
    private val session = GattSession(gatt)
    private val responses = mutableListOf<Int>()

    @Test
    fun successConsumesTheUserResponseBeforeAPingFails() {
        assertTrue(session.writeControl(gatt, { responses.add(it) }) { true })
        session.completeControl(gatt, 0)
        assertTrue(session.writeControl(gatt, {}) { true })
        session.completeControl(gatt, 1)
        assertEquals(listOf(0), responses)
    }

    @Test
    fun busyAndRejectedWritesNeverRunLater() {
        var attempts = 0
        assertTrue(session.writeControl(gatt, {}) { true })
        assertFalse(session.writeControl(gatt, { responses.add(it) }) {
            attempts++
            true
        })
        session.completeControl(gatt, 1)
        assertFalse(session.writeControl(gatt, { responses.add(it) }) {
            attempts++
            false
        })
        assertTrue(session.writeControl(gatt, {}) { true })
        session.completeControl(gatt, 1)
        assertEquals(1, attempts)
        assertTrue(responses.isEmpty())
    }

    @Test
    fun oldSessionCannotSendOrConsumeTheCurrentResponse() {
        val old = Any()
        assertFalse(session.writeControl(old, {}) { error("Stale write") })
        assertTrue(session.writeControl(gatt, { responses.add(it) }) { true })
        session.completeControl(old, 1)
        session.completeControl(gatt, 2)
        session.completeControl(gatt, 3)
        assertEquals(listOf(2), responses)
    }

    @Test
    fun immediateResponseCanStartTheNextWrite() {
        val ping: (Int) -> Unit = {
            assertTrue(session.writeControl(gatt, { status -> responses.add(status) }) { true })
        }
        assertTrue(session.writeControl(gatt, ping) {
            session.completeControl(gatt, 0)
            true
        })
        session.completeControl(gatt, 1)
        assertEquals(listOf(1), responses)
    }
}
