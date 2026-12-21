package com.softwiredtech.dashpilot.datasource

// DashKit status frames (can_manager.h in the firmware): state the firmware
// reports in the CAN stream, on a bus id that no CAN interface has.
internal const val DASHKIT_STATUS_BUS = 0xDA
// data[0]: 0..100 = regen limit in percent, 0xFF = car default.
// data[1]: selectable now. data[2]: SET opcode; legacy reports cannot authorize a write.
internal const val DASHKIT_STATUS_REGEN_LIMIT_ID = 0x7DA

internal data class RegenLimitStatus(val limit: Int, val selectable: Boolean, val setOpcode: Int)

internal fun parseRegenLimitStatus(data: ByteArray): RegenLimitStatus? {
    val limit = data.firstOrNull()?.toInt()?.and(0xFF) ?: return null
    if (limit > 100 && limit != 0xFF) return null
    return RegenLimitStatus(limit, data.getOrNull(1)?.toInt() == 1, data.getOrNull(2)?.toInt() ?: 0)
}

// BMS_bmbMinMax on the vehicle bus carries the pack min/max temperatures on
// mux 0 (bits 0-1 of byte 0), in both Tesla DBCs. The decoder reports 0 until
// then, which is also a real reading, so the data source remembers whether one came.
internal const val VEHICLE_BUS = 1
internal const val BMS_BMB_MIN_MAX_ID = 0x332

internal fun isPackTempFrame(bus: Int, address: Int, data: ByteArray, offset: Int, length: Int): Boolean =
    bus == VEHICLE_BUS && address == BMS_BMB_MIN_MAX_ID &&
        length > 0 && (data[offset].toInt() and 0x3) == 0

// True if any frame of the packet carries the pack temperatures.
internal fun CanPacket.hasPackTempFrame(): Boolean {
    var offset = 0
    for (i in 0 until count) {
        if (isPackTempFrame(buses[i], addresses[i], data, offset, lengths[i])) return true
        offset += lengths[i]
    }
    return false
}

// One BLE packet's frames, in the arrays the native decoder takes: frame i is
// buses[i] / addresses[i], its lengths[i] bytes follow the earlier frames' in data.
class CanPacket(
    val buses: IntArray,
    val addresses: IntArray,
    val lengths: IntArray,
    val data: ByteArray,
) {
    val count: Int get() = buses.size
}

// Wire format from firmware (build_ble_packet):
//   [count : 1]
//   per frame:
//     [timestamp_us : LE32]
//     [bus          : 1]
//     [addr         : LE32]
//     [len          : 1]
//     [data         : len bytes]
// DashKit status frames (bus DASHKIT_STATUS_BUS) go to onStatus, not into the
// packet: the decoder only gets car frames.
internal fun parseCanPacket(
    payload: ByteArray,
    onStatus: ((address: Int, data: ByteArray) -> Unit)? = null,
): CanPacket {
    val count = if (payload.isEmpty()) 0 else payload[0].toInt() and 0xFF
    val buses = IntArray(count)
    val addresses = IntArray(count)
    val lengths = IntArray(count)
    val data = ByteArray(payload.size)
    var n = 0
    var dataLen = 0
    var offset = 1
    for (i in 0 until count) {
        if (offset + 4 > payload.size) break
        offset += 4
        if (offset >= payload.size) break
        val bus = payload[offset].toInt() and 0xFF
        offset += 1
        if (offset + 4 > payload.size) break
        val addr = (payload[offset].toInt() and 0xFF) or
            ((payload[offset + 1].toInt() and 0xFF) shl 8) or
            ((payload[offset + 2].toInt() and 0xFF) shl 16) or
            (payload[offset + 3].toInt() shl 24)
        offset += 4
        if (offset >= payload.size) break
        val len = payload[offset].toInt() and 0xFF
        offset += 1
        if (offset + len > payload.size) break
        if (bus == DASHKIT_STATUS_BUS) {
            onStatus?.invoke(addr, payload.copyOfRange(offset, offset + len))
            offset += len
            continue
        }
        buses[n] = bus
        addresses[n] = addr
        lengths[n] = len
        payload.copyInto(data, dataLen, offset, offset + len)
        dataLen += len
        n++
        offset += len
    }
    if (n == count) return CanPacket(buses, addresses, lengths, data)
    return CanPacket(buses.copyOf(n), addresses.copyOf(n), lengths.copyOf(n), data)
}
