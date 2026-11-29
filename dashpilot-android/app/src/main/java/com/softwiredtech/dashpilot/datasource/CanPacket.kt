package com.softwiredtech.dashpilot.datasource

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
internal fun parseCanPacket(payload: ByteArray): CanPacket {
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
