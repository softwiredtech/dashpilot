package com.softwiredtech.dashpilot.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.datasource.GattListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.UUID
import com.softwiredtech.dashpilot.R

sealed class OtaState {
    object Idle : OtaState()
    object Connecting : OtaState()
    data class Uploading(val progress: Float) : OtaState()
    object Rebooting : OtaState()
    data class Error(val message: String) : OtaState()

    // DashKit can commit the image as soon as we submit the last chunk.
    val canCancel: Boolean get() = this == Connecting || (this is Uploading && progress < 1f)
}

internal fun installBlockReason(sameConnection: Boolean, isParked: Boolean): Int? = when {
    !sameConnection -> R.string.ota_error_disconnected
    !isParked -> R.string.settings_firmware_shift_to_park
    else -> null
}

@SuppressLint("MissingPermission")
class DashKitOtaUpdate(
    private val manager: DashKitBleManager
) : GattListener {

    companion object {
        private const val TAG = "DashKitOta"
        private val OTA_SERVICE_UUID = UUID.fromString("CADA0100-CA00-B1E0-B0D6-C000AA0100A1")
        private val OTA_CTRL_UUID = UUID.fromString("CADA0101-CA00-B1E0-B0D6-C000AA0100A1")
        private val OTA_DATA_UUID = UUID.fromString("CADA0102-CA00-B1E0-B0D6-C000AA0100A1")
        private val OTA_STATUS_UUID = UUID.fromString("CADA0103-CA00-B1E0-B0D6-C000AA0100A1")
        private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private const val PING_INTERVAL_MS = 15_000L

        // How long to wait for DashKit to come back after the update. A
        // reboot takes a few seconds and the manager's reconnect gives up
        // after about 50 s (3 scans of 15 s plus retry pauses), so past this
        // DashKit is not coming back on its own.
        private const val REBOOT_TIMEOUT_MS = 90_000L
    }

    private val _state = MutableStateFlow<OtaState>(OtaState.Idle)
    val state: StateFlow<OtaState> = _state

    var onUploaded: (() -> Unit)? = null

    private var activeGatt: BluetoothGatt? = null
    private var firmware: ByteArray? = null
    private var firmwareOffset = 0
    private var ctrlChar: BluetoothGattCharacteristic? = null
    private var dataChar: BluetoothGattCharacteristic? = null
    private var statusChar: BluetoothGattCharacteristic? = null
    private var controlChar: BluetoothGattCharacteristic? = null
    private var lastPingAt = 0L
    private var pendingPing: Any? = null
    private var uploadFinished = false

    private val handler = Handler(Looper.getMainLooper())

    private val rebootTimeoutRunnable = Runnable {
        synchronized(this) {
            if (_state.value !is OtaState.Rebooting) return@Runnable
            Log.w(TAG, "DashKit did not reconnect within ${REBOOT_TIMEOUT_MS / 1000} s after the update")
            fail(R.string.ota_error_reboot_timeout)
        }
    }

    private fun enterRebooting() {
        clearTransfer()
        _state.value = OtaState.Rebooting
        handler.postDelayed(rebootTimeoutRunnable, REBOOT_TIMEOUT_MS)
        onUploaded?.invoke()
    }

    private fun failRejected(detail: String) {
        Log.e(TAG, detail)
        fail(R.string.ota_error_rejected)
    }

    private fun fail(message: Int) {
        reset(OtaState.Error(manager.context.getString(message)))
    }

    private fun blockReason(session: BluetoothGatt): Int? = installBlockReason(
        sameConnection = manager.connectionState.value == ConnectionStatus.Connected && manager.gatt === session,
        isParked = manager.parkSignal.isParked
    )

    fun installSession(): BluetoothGatt? = manager.gatt?.takeIf { blockReason(it) == null }

    // GATT callbacks and the main thread must agree on when the last write becomes irreversible.
    @Synchronized
    fun start(fw: ByteArray, session: BluetoothGatt) {
        if (_state.value != OtaState.Idle) return
        if (fw.isEmpty()) return fail(R.string.ota_error_empty)
        blockReason(session)?.let { return fail(it) }
        activeGatt = session
        firmware = fw
        firmwareOffset = 0
        _state.value = OtaState.Connecting
        manager.suppressPings = true
        manager.addGattListener(this)
        // The listener also gets a service replay. Only this path can start a transfer.
        blockReason(session)?.let { return fail(it) }
        setupOtaService(session)
    }

    @Synchronized
    fun cancel() {
        if (_state.value.canCancel) reset()
    }

    @Synchronized
    fun dismissError() {
        if (_state.value is OtaState.Error) reset()
    }

    @Synchronized
    fun dispose() = reset()

    private fun reset(next: OtaState = OtaState.Idle) {
        manager.removeGattListener(this)
        handler.removeCallbacks(rebootTimeoutRunnable)
        clearTransfer()
        _state.value = next
    }

    private fun clearTransfer() {
        manager.suppressPings = false
        activeGatt = null
        firmware = null
        ctrlChar = null
        dataChar = null
        statusChar = null
        controlChar = null
        pendingPing = null
        uploadFinished = false
    }

    @Synchronized
    override fun onServicesReady(gatt: BluetoothGatt) {
        if (_state.value == OtaState.Rebooting && gatt === manager.gatt) reset()
    }

    private fun setupOtaService(g: BluetoothGatt) {
        val service = g.getService(OTA_SERVICE_UUID)
        if (service == null) {
            failRejected("OTA service not found on device")
            return
        }

        ctrlChar = service.getCharacteristic(OTA_CTRL_UUID)
        dataChar = service.getCharacteristic(OTA_DATA_UUID)
        statusChar = service.getCharacteristic(OTA_STATUS_UUID)

        if (ctrlChar == null || dataChar == null || statusChar == null) {
            failRejected("OTA characteristics not found")
            return
        }
        controlChar = g.getService(VehicleControl.SERVICE_UUID)
            ?.getCharacteristic(VehicleControl.CONTROL_CHAR_UUID)

        val descriptor = statusChar?.getDescriptor(CCCD_UUID)
        if (descriptor == null || !g.setCharacteristicNotification(statusChar, true)) {
            return failRejected("Cannot enable OTA notifications")
        }
        val queued = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            @Suppress("DEPRECATION")
            g.writeDescriptor(descriptor)
        }
        if (!queued) failRejected("Cannot queue the OTA descriptor write")
    }

    @Synchronized
    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        if (gatt !== activeGatt || descriptor.characteristic !== statusChar || _state.value != OtaState.Connecting) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            failRejected("Failed to enable OTA notifications (status $status)")
            return
        }
        sendBeginCommand(gatt)
    }

    @Synchronized
    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (gatt !== activeGatt || characteristic !== statusChar || _state.value !is OtaState.Uploading) return
        handleStatusNotification(value)
    }

    @Synchronized
    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        if (gatt !== activeGatt || _state.value !is OtaState.Uploading) return
        if (characteristic !== ctrlChar && characteristic !== dataChar) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            failRejected("Write failed (status $status)")
            return
        }
        val fw = firmware
        if (characteristic === dataChar && fw != null && firmwareOffset >= fw.size) {
            uploadFinished = true
        }
        sendNextChunk(gatt)
    }

    @Synchronized
    override fun onDisconnected() {
        // The device can restart before it sends the final status notification.
        if (uploadFinished) enterRebooting()
        else if (activeGatt != null) fail(R.string.ota_error_disconnected)
    }

    private fun sendBeginCommand(g: BluetoothGatt) {
        val fw = firmware ?: return
        blockReason(g)?.let { return fail(it) }
        val size = fw.size
        val cmd = byteArrayOf(
            0x01,
            (size and 0xFF).toByte(),
            ((size shr 8) and 0xFF).toByte(),
            ((size shr 16) and 0xFF).toByte(),
            ((size shr 24) and 0xFF).toByte()
        )
        Log.d(TAG, "Sending OTA Begin: ${fw.size} bytes")
        _state.value = OtaState.Uploading(0f)
        firmwareOffset = 0
        lastPingAt = 0L
        pendingPing = null

        val ctrl = ctrlChar ?: return
        write(g, ctrl, cmd)
    }

    private fun sendNextChunk(g: BluetoothGatt) {
        val fw = firmware ?: return
        if (firmwareOffset >= fw.size) return

        val control = controlChar
        val now = System.currentTimeMillis()
        if (control != null && now - lastPingAt >= PING_INTERVAL_MS) {
            lastPingAt = now
            val token = Any()
            pendingPing = token
            val sent = manager.writeControl(g, control, VehicleControl.payload(VehicleControl.CMD_PING, 1)) { status ->
                synchronized(this) {
                    if (pendingPing !== token || activeGatt !== g) return@writeControl
                    pendingPing = null
                    if (status == BluetoothGatt.GATT_SUCCESS) sendNextChunk(g)
                    else failRejected("OTA ping failed (status $status)")
                }
            }
            if (!sent) failRejected("Cannot send the OTA ping")
            return
        }

        val chunkSize = minOf(manager.mtu - 3, fw.size - firmwareOffset)
        val chunk = fw.copyOfRange(firmwareOffset, firmwareOffset + chunkSize)
        firmwareOffset += chunkSize

        val progress = firmwareOffset.toFloat() / fw.size.toFloat()
        _state.value = OtaState.Uploading(progress)

        val data = dataChar ?: return
        write(g, data, chunk)
    }

    private fun write(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
        val queued = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = value
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(characteristic)
        }
        if (!queued) failRejected("Cannot queue the OTA write")
    }

    private fun handleStatusNotification(value: ByteArray) {
        if (value.isEmpty()) return
        when (value[0].toInt() and 0xFF) {
            0x01 -> {
                if (value.size >= 5) {
                    val received = (value[1].toInt() and 0xFF) or
                            ((value[2].toInt() and 0xFF) shl 8) or
                            ((value[3].toInt() and 0xFF) shl 16) or
                            ((value[4].toInt() and 0xFF) shl 24)
                    Log.d(TAG, "Device ack: $received bytes received")
                }
            }
            0x02 -> {
                Log.d(TAG, "OTA complete, device rebooting")
                enterRebooting()
            }
            0xFF -> {
                val errCode = if (value.size > 1) value[1].toInt() and 0xFF else 0
                failRejected("OTA error from device: 0x${errCode.toString(16)}")
            }
        }
    }
}
