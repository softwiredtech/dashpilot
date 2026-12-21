package com.softwiredtech.dashpilot.datasource

import android.annotation.SuppressLint
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.util.Log
import com.softwiredtech.dashpilot.ble.FirmwareFeatures
import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.ui.controls.ControlsState
import com.softwiredtech.dashpilot.vehicle.CanFrameDecoder
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flow
import java.util.UUID

@SuppressLint("MissingPermission")
class DashKitDataSource(
    private val manager: DashKitBleManager,
    private val decoder: CanFrameDecoder,
) : IDataSource, GattListener {

    companion object {
        private const val TAG = "DashKitDataSource"
        private val SERVICE_UUID = UUID.fromString("CADA0000-CA00-B1E0-B0D6-C000AA0100A1")
        private val CHAR_UUID = UUID.fromString("CADA0001-CA00-B1E0-B0D6-C000AA0100A1")
        // CAN filter (write): the (bus, id) list the DashKit forwards.
        private val FILTER_UUID = UUID.fromString("CADA0002-CA00-B1E0-B0D6-C000AA0100A1")
    }

    private val _incoming = MutableSharedFlow<CarState>(replay = 1)

    // At most one state per 40 ms. Unlike sample(), which ticks every period even with no data, this waits only
    // after a state went out: with no frames (disconnected, waiting for the DashKit) the collector just suspends.
    override val incomingMessages: Flow<CarState> = flow {
        _incoming.conflate().collect {
            emit(it)
            delay(40)
        }
    }

    private var packTempSeen = false

    override fun connect(address: String) {
        manager.addGattListener(this)
        manager.connect()
    }

    override fun disconnect() {
        manager.removeGattListener(this)
        decoder.destroy()
    }

    override fun onServicesReady(gatt: BluetoothGatt) {
        val service = gatt.getService(SERVICE_UUID)
        if (service == null) {
            Log.e(TAG, "CAN BLE service not found")
            return
        }
        val characteristic = service.getCharacteristic(CHAR_UUID)
        if (characteristic == null) {
            Log.e(TAG, "CAN BLE characteristic not found")
            return
        }
        gatt.setCharacteristicNotification(characteristic, true)
        manager.subscribeWithRetry(gatt, characteristic, TAG, "CAN")
    }

    // Once notifications are on, tell the DashKit which CAN ids this vehicle's
    // decoder reads. Firmware that receives the whole bus forwards exactly those
    // (any id, no manifest change needed); older firmware forwards the ones its
    // hardware filters accept, as before. The DashKit clears the list when the
    // last phone disconnects.
    override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
        if (descriptor.characteristic?.uuid != CHAR_UUID || status != BluetoothGatt.GATT_SUCCESS) return
        val payload = decoder.canFilterPayload()
        if (payload.isEmpty()) {
            // No mapper for this vehicle, or more ids than one write carries.
            Log.w(TAG, "No CAN filter for this vehicle; the DashKit sends its default set")
            return
        }
        Log.d(TAG, "Writing the CAN filter (${payload.size} bytes)")
        manager.writeCommandWithRetry(SERVICE_UUID, FILTER_UUID, payload, TAG, "CAN filter")
    }

    override fun onCharacteristicChanged(
        gatt: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        value: ByteArray
    ) {
        if (manager.gatt !== gatt || characteristic.uuid != CHAR_UUID) return
        parseAndEmit(gatt, value)
    }

    private fun parseAndEmit(gatt: BluetoothGatt, payload: ByteArray) {
        if (payload.isEmpty()) return
        val packet = parseCanPacket(payload, ::onStatusFrame)
        if (packet.count == 0) return
        if (!packTempSeen) packTempSeen = packet.hasPackTempFrame()
        val decoded = decoder.decodePacket(packet) { manager.observeGear(gatt, it) } ?: return
        _incoming.tryEmit(if (packTempSeen) decoded.copy(packTempAvailable = true) else decoded)
    }

    // The firmware is the source of truth for the regen limit. Its report
    // also covers changes from a multi-finger tap on the car screen.
    private fun onStatusFrame(address: Int, data: ByteArray) {
        if (address != DASHKIT_STATUS_REGEN_LIMIT_ID) return
        val status = parseRegenLimitStatus(data) ?: return
        FirmwareFeatures.regenSetOpcode = status.setOpcode
        ControlsState.regenLimit = status.limit
        ControlsState.regenLimitSelectable = status.selectable
    }
}
