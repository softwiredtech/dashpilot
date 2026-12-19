package com.softwiredtech.dashpilot.ble

import com.softwiredtech.dashpilot.datasource.DashKitBleManager

object CanServerClient {

    private const val TAG = "CanServerClient"

    // APP_CMD_WIFI_AP in the firmware's ble_appchan.h
    const val CMD_WIFI_AP: Int = 0x10
    private const val ENABLE: Byte = 1

    fun isValidPassword(password: String): Boolean =
        password.length in 8..63 && password.all { it.code in 0x20..0x7E }

    internal fun buildStartPayload(password: String): ByteArray? {
        if (!isValidPassword(password)) return null
        return byteArrayOf(CMD_WIFI_AP.toByte(), ENABLE) + password.toByteArray(Charsets.US_ASCII)
    }

    fun sendStart(manager: DashKitBleManager, password: String): Boolean {
        val payload = buildStartPayload(password) ?: return false
        val ok = manager.writeCommand(TeslaClient.SERVICE_UUID, TeslaClient.COMMAND_CHAR_UUID, payload, TAG)
        if (ok) manager.expectWifiModeDrop()
        return ok
    }
}
