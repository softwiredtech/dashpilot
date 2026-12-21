package com.softwiredtech.dashpilot.ble

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CanServerClientTest {
    @Test
    fun builds_start_payload() {
        assertArrayEquals(
            byteArrayOf(0x10, 1) + "hunter22".toByteArray(),
            CanServerClient.buildStartPayload("hunter22"),
        )
    }

    @Test
    fun rejects_passwords_the_firmware_would_refuse() {
        assertNull(CanServerClient.buildStartPayload("short77"))
        assertNull(CanServerClient.buildStartPayload("a".repeat(64)))
        assertNull(CanServerClient.buildStartPayload("jelszó-árvíz"))
    }
}
