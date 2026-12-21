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
import java.util.concurrent.atomic.AtomicReference
import com.softwiredtech.dashpilot.R

sealed class OtaState {
    object Idle : OtaState()
    object Connecting : OtaState()
    data class Uploading(val progress: Float) : OtaState()
    object Rebooting : OtaState()
    data class Error(val message: String) : OtaState()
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

    private var firmware: ByteArray? = null
    private var firmwareOffset = 0
    private var ctrlChar: BluetoothGattCharacteristic? = null
    private var dataChar: BluetoothGattCharacteristic? = null
    private var statusChar: BluetoothGattCharacteristic? = null
    private var controlChar: BluetoothGattCharacteristic? = null
    private var lastPingAt = 0L
    // Cancel can run on the main thread before the BLE callback.
    private val pendingPing = AtomicReference<Any?>(null)
    @Volatile
    private var uploadFinished = false

    private val handler = Handler(Looper.getMainLooper())

    private val rebootTimeoutRunnable = Runnable {
        if (_state.value !is OtaState.Rebooting) return@Runnable
        Log.w(TAG, "DashKit did not reconnect within ${REBOOT_TIMEOUT_MS / 1000} s after the update")
        manager.removeGattListener(this)
        uploadFinished = false
        _state.value = OtaState.Error(manager.context.getString(R.string.ota_error_reboot_timeout))
    }

    private fun enterRebooting() {
        _state.value = OtaState.Rebooting
        handler.removeCallbacks(rebootTimeoutRunnable)
        handler.postDelayed(rebootTimeoutRunnable, REBOOT_TIMEOUT_MS)
    }

    // Any refusal from DashKit's side shows one plain message; the details
    // go to the log.
    private fun failRejected(detail: String) {
        Log.e(TAG, detail)
        _state.value = OtaState.Error(manager.context.getString(R.string.ota_error_rejected))
    }

    fun start(fw: ByteArray) {
        if (fw.isEmpty()) {
            _state.value = OtaState.Error(manager.context.getString(R.string.ota_error_empty))
            return
        }
        firmware = fw
        firmwareOffset = 0
        uploadFinished = false

        manager.suppressPings = true
        manager.addGattListener(this)

        // If already connected, use existing GATT directly
        val g = manager.gatt
        if (g != null && manager.connectionState.value == ConnectionStatus.Connected) {
            setupOtaService(g)
        } else {
            _state.value = OtaState.Connecting
            manager.connect()
        }
    }

    fun cancel() {
        manager.removeGattListener(this)
        manager.suppressPings = false
        firmware = null
        ctrlChar = null
        dataChar = null
        statusChar = null
        controlChar = null
        pendingPing.set(null)
        uploadFinished = false
        handler.removeCallbacks(rebootTimeoutRunnable)
        _state.value = OtaState.Idle
    }

    override fun onServicesReady(gatt: BluetoothGatt) {
        if (_state.value is OtaState.Rebooting) {
            // The DashKit came back on the new firmware: the update is done.
            manager.removeGattListener(this)
            handler.removeCallbacks(rebootTimeoutRunnable)
            _state.value = OtaState.Idle
            return
        }
        // A reconnect after a failed upload: nothing to send.
        if (firmware == null) return
        setupOtaService(gatt)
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

        g.setCharacteristicNotification(statusChar, true)
        val descriptor = statusChar!!.getDescriptor(CCCD_UUID)
        if (descriptor != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                g.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } else {
                @Suppress("DEPRECATION")
                descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                @Suppress("DEPRECATION")
                g.writeDescriptor(descriptor)
            }
        }
        Log.d(TAG, "OTA service ready, subscribed to status")
    }

    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        // Only handle OTA status descriptor
        if (descriptor.characteristic?.uuid != OTA_STATUS_UUID) return
        if (status != BluetoothGatt.GATT_SUCCESS) {
            failRejected("Failed to enable OTA notifications (status $status)")
            return
        }
        sendBeginCommand(gatt)
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (characteristic.uuid != OTA_STATUS_UUID) return
        handleStatusNotification(value)
    }

    override fun onCharacteristicWrite(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        status: Int
    ) {
        if (characteristic.uuid != OTA_CTRL_UUID && characteristic.uuid != OTA_DATA_UUID) return
        handleWrite(gatt, characteristic, status)
    }

    private fun handleWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) {
            failRejected("Write failed (status $status)")
            return
        }
        val fw = firmware
        if (characteristic.uuid == OTA_DATA_UUID && fw != null && firmwareOffset >= fw.size) {
            uploadFinished = true
        }
        sendNextChunk(gatt)
    }

    override fun onDisconnected() {
        val currentState = _state.value
        // Rebooting expects this drop; the listener stays registered so the
        // reconnect's onServicesReady can clear the completed state.
        if (uploadFinished && currentState !is OtaState.Rebooting) {
            Log.d(TAG, "Link dropped after the last chunk; treating as reboot")
            enterRebooting()
            onUploaded?.invoke()
        } else if (currentState !is OtaState.Rebooting && currentState !is OtaState.Idle &&
            currentState !is OtaState.Error
        ) {
            Log.w(TAG, "Disconnected during the update")
            _state.value = OtaState.Error(manager.context.getString(R.string.ota_error_disconnected))
        }
        manager.suppressPings = false
        firmware = null
        ctrlChar = null
        dataChar = null
        statusChar = null
        controlChar = null
        pendingPing.set(null)
    }

    private fun sendBeginCommand(g: BluetoothGatt) {
        val fw = firmware ?: return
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
        pendingPing.set(null)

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
            val id = Any()
            pendingPing.set(id)
            val ping = VehicleControl.payload(VehicleControl.CMD_PING, 1)
            val sent = manager.writeControl(g, control, ping) { status ->
                if (!pendingPing.compareAndSet(id, null) || firmware == null) return@writeControl
                handleWrite(g, control, status)
            }
            if (!sent && pendingPing.compareAndSet(id, null)) {
                failRejected("Could not send the OTA ping")
            }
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
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            g.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            @Suppress("DEPRECATION")
            characteristic.value = value
            characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            @Suppress("DEPRECATION")
            g.writeCharacteristic(characteristic)
        }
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
                manager.suppressPings = false
                firmware = null
                onUploaded?.invoke()
            }
            0xFF -> {
                val errCode = if (value.size > 1) value[1].toInt() and 0xFF else 0
                failRejected("OTA error from device: 0x${errCode.toString(16)}")
                manager.removeGattListener(this)
                manager.suppressPings = false
                uploadFinished = false
                firmware = null
            }
        }
    }
}
