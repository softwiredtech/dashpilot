package com.softwiredtech.dashpilot.jni

class VehicleBridge {
    init {
        System.loadLibrary("bridge")
    }

    // VehicleDecoder
    external fun nativeCreateVehicleDecoder(dbcContents: Array<String>, busIndices: IntArray, vehicleType: String): Long
    // Feeds frames i = 0..n-1 (data[i] is the next lengths[i] bytes of `data`),
    // mapping after each, and returns the resulting CarState array.
    external fun nativeDecodeCanFrames(
        decoderHandle: Long, buses: IntArray, addresses: IntArray, lengths: IntArray, data: ByteArray
    ): DoubleArray
    external fun nativeDestroyVehicleDecoder(decoderHandle: Long)
    // DashKit CAN filter payload: the (bus, id) list this decoder's mapper reads.
    external fun nativeCanFilterPayload(decoderHandle: Long): ByteArray
    // Messages a dash app declared, by DBC name; buses[i] < 0 means every bus. Returns how many resolved.
    external fun nativeSetAppCanMessages(decoderHandle: Long, names: Array<String>, buses: IntArray): Int
    // NaN when the message was not declared or no frame carrying the signal has arrived.
    external fun nativeGetAppCanSignal(decoderHandle: Long, message: String, signal: String): Double
}
