import Foundation
import CoreBluetooth

/// Streams `CarState` decoded from the raw CAN frames DashKit notifies over
/// BLE. Port of the Android `DashKitDataSource`: subscribes to the CAN
/// characteristic once services are ready and feeds each frame through the
/// native Tesla DBC decoder.
final class DashKitDataSource: IDataSource {

    /// Emit at most one state per interval — the firmware notifies far faster
    /// than the UI needs (Android samples the same stream at 40 ms).
    private static let emitInterval: TimeInterval = 0.04

    private let manager: DashKitBleManager
    private let vehicleType: String
    private let dbcResource: String

    private var continuation: AsyncStream<CarState>.Continuation?
    let incomingMessages: AsyncStream<CarState>

    /// Native VehicleDecoder handle; created on connect, freed on disconnect.
    /// Guarded by `decoderLock`: decode runs on the manager's BLE queue while
    /// disconnect() may destroy the decoder from the main thread.
    private var decoder: UnsafeMutableRawPointer?
    private let decoderLock = NSLock()
    private var lastEmit: TimeInterval = 0
    /// Guarded by `decoderLock`, like the decoder it describes.
    private var packTempSeen = false

    init(manager: DashKitBleManager, vehicleType: String = "dashkit", dbcResource: String = "bus_1_tesla_vehicle") {
        self.manager = manager
        self.vehicleType = vehicleType
        self.dbcResource = dbcResource
        var capturedContinuation: AsyncStream<CarState>.Continuation?
        incomingMessages = AsyncStream(bufferingPolicy: .bufferingNewest(1)) { continuation in
            capturedContinuation = continuation
        }
        self.continuation = capturedContinuation
    }

    /// `address` is unused — DashKit is found by BLE scan, not by IP.
    func connect(address: String) {
        // Both DashKit buses share one DBC (config_dashkit.json /
        // config_juniper.json on Android); the mapper reads buses 0 and 1.
        var dbcContents: [String] = []
        var busIndices: [CInt] = []
        for bus in [0, 1] {
            guard let url = Bundle.main.url(forResource: dbcResource, withExtension: "dbc"),
                  let content = try? String(contentsOf: url) else {
                print("[DashKitDataSource] failed to load \(dbcResource).dbc")
                continue
            }
            dbcContents.append(content)
            busIndices.append(CInt(bus))
        }
        decoder = dbcContents.withCStringArray { dbcPtrs in
            busIndices.withUnsafeBufferPointer { busBuf in
                bridge_create_vehicle_decoder(dbcPtrs, busBuf.baseAddress, Int32(dbcContents.count), vehicleType)
            }
        }

        manager.addGattListener(self)
        manager.connect()
    }

    func disconnect() {
        manager.removeGattListener(self)
        continuation?.finish()
        decoderLock.lock()
        if let decoder {
            bridge_destroy_vehicle_decoder(decoder)
            self.decoder = nil
        }
        decoderLock.unlock()
    }

    // DashKit status frames (can_manager.h in the firmware): state the
    // firmware reports in the CAN stream, on a bus id that no CAN interface has.
    private static let statusBus = 0xDA
    /// data[0]: 0..100 = regen limit in percent, 0xFF = car default.
    /// data[1]: selectable now. data[2]: SET opcode (absent on legacy firmware).
    private static let statusRegenLimitId: UInt32 = 0x7DA

    /// BMS_bmbMinMax on the vehicle bus carries the pack min/max temperatures
    /// on mux 0 (bits 0-1 of byte 0), in both Tesla DBCs. The decoder reports
    /// 0 until then, which is also a real reading, so remember whether one came.
    private static let vehicleBus = 1
    private static let bmsBmbMinMaxId: UInt32 = 0x332

    /// The firmware is the source of truth for the regen limit. Its report
    /// also covers changes from a multi-finger tap on the car screen.
    private func handleStatusFrame(_ addr: UInt32, _ data: [UInt8]) {
        guard addr == Self.statusRegenLimitId, let value = data.first else { return }
        let limit = Int(value)
        guard limit <= 100 || limit == VehicleControl.regenLimitDefault else { return }
        let selectable = data.count >= 2 && data[1] == 1
        let opcode = data.count >= 3 ? Int(data[2]) : 0
        DispatchQueue.main.async { [weak self] in
            guard let self, self.manager.connectionState == .connected else { return }
            FirmwareFeatures.shared.regenSetOpcode = opcode
            if ControlsState.shared.regenLimitSelectable != selectable {
                ControlsState.shared.regenLimitSelectable = selectable
            }
            if ControlsState.shared.regenLimit != limit {
                ControlsState.shared.regenLimit = limit
            }
        }
    }

    // Wire format from firmware (build_ble_packet):
    //   [count : 1]
    //   per frame:
    //     [timestamp_us : LE32]
    //     [bus          : 1]
    //     [addr         : LE32]
    //     [len          : 1]
    //     [data         : len bytes]
    private func parseAndEmit(_ payload: Data) {
        decoderLock.lock()
        defer { decoderLock.unlock() }
        guard let decoder, !payload.isEmpty else { return }
        let bytes = [UInt8](payload)
        let count = Int(bytes[0])
        var offset = 1
        var state = BridgeCarState()
        var decodedAny = false
        for _ in 0..<count {
            guard offset + 4 <= bytes.count else { break }
            // Timestamp is currently unused by the decoder; skip it.
            offset += 4
            guard offset < bytes.count else { break }
            let bus = Int(bytes[offset])
            offset += 1
            guard offset + 4 <= bytes.count else { break }
            let addr = UInt32(bytes[offset])
                | (UInt32(bytes[offset + 1]) << 8)
                | (UInt32(bytes[offset + 2]) << 16)
                | (UInt32(bytes[offset + 3]) << 24)
            offset += 4
            guard offset < bytes.count else { break }
            let len = Int(bytes[offset])
            offset += 1
            guard offset + len <= bytes.count else { break }
            if bus == Self.statusBus {
                handleStatusFrame(addr, Array(bytes[offset..<(offset + len)]))
                offset += len
                continue
            }
            if bus == Self.vehicleBus, addr == Self.bmsBmbMinMaxId, len > 0, bytes[offset] & 0x3 == 0 {
                packTempSeen = true
            }
            bytes[offset..<(offset + len)].withUnsafeBufferPointer { buf in
                bridge_add_can_frame(decoder, Int32(bus), addr, buf.baseAddress, Int32(len))
            }
            decodedAny = true
            offset += len
        }
        guard decodedAny else { return }
        let gear = bridge_finish_can_packet(decoder, &state)
        if gear >= 0 { manager.parkSignal.observe(gear) }

        let now = ProcessInfo.processInfo.systemUptime
        guard now - lastEmit >= Self.emitInterval else { return }
        lastEmit = now
        var carState = CarState(from: state)
        carState.packTempAvailable = packTempSeen
        continuation?.yield(carState)
    }
}

// MARK: - DashKitGattListener

extension DashKitDataSource: DashKitGattListener {

    func onServicesReady(_ peripheral: CBPeripheral) {
        guard let characteristic = peripheral.services?
            .first(where: { $0.uuid == DashKitGatt.canService })?
            .characteristics?
            .first(where: { $0.uuid == DashKitGatt.canCharacteristic }) else {
            print("[DashKitDataSource] CAN BLE characteristic not found")
            return
        }
        // Triggers the system pairing dialog on first connect — the CAN
        // characteristic requires an encrypted link.
        peripheral.setNotifyValue(true, for: characteristic)
        print("[DashKitDataSource] subscribed to CAN notifications")
    }

    func onCharacteristicChanged(_ characteristic: CBCharacteristic, value: Data) {
        guard characteristic.uuid == DashKitGatt.canCharacteristic else { return }
        parseAndEmit(value)
    }

    // Once notifications are on, tell the DashKit which CAN ids this vehicle's
    // decoder reads. Firmware that receives the whole bus forwards exactly those
    // (any id, no manifest change needed); older firmware forwards the ones its
    // hardware filters accept, as before. The DashKit clears the list when the
    // last phone disconnects.
    func onNotificationStateUpdated(_ characteristic: CBCharacteristic, error: Error?) {
        // Looked up through the characteristic itself: this runs on the manager's
        // BLE queue, where the manager's own synchronous accessors would deadlock.
        guard characteristic.uuid == DashKitGatt.canCharacteristic, error == nil,
              characteristic.isNotifying,
              let service = characteristic.service,
              let peripheral = service.peripheral,
              let filter = service.characteristics?
                  .first(where: { $0.uuid == DashKitGatt.filterCharacteristic }) else { return }
        var buffer = [UInt8](repeating: 0, count: 512)
        let capacity = Int32(buffer.count)
        var length = 0
        decoderLock.lock()
        if let decoder {
            length = Int(bridge_can_filter_payload(decoder, &buffer, capacity))
        }
        decoderLock.unlock()
        guard length > 0 else {
            // No mapper for this vehicle, or more ids than one write carries.
            print("[DashKitDataSource] no CAN filter for this vehicle; the DashKit sends its default set")
            return
        }
        print("[DashKitDataSource] writing the CAN filter (\(length) bytes)")
        peripheral.writeValue(Data(buffer[0..<length]), for: filter, type: .withResponse)
    }
}

// MARK: - C string array helper

private extension Array where Element == String {
    func withCStringArray<R>(_ body: (UnsafeMutablePointer<UnsafePointer<CChar>?>) -> R) -> R {
        var cStrings = self.map { strdup($0) }
        defer { cStrings.forEach { free($0) } }
        return cStrings.withUnsafeMutableBufferPointer { buffer in
            let bound = buffer.baseAddress!.withMemoryRebound(to: UnsafePointer<CChar>?.self, capacity: buffer.count) { $0 }
            return body(bound)
        }
    }
}
