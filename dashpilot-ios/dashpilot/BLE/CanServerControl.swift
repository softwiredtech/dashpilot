import Foundation
import CoreBluetooth
import Observation

@Observable
final class CanServerControl: DashKitGattListener {

    enum State: Equatable {
        case idle, sending, started, unsupported, failed
    }

    // APP_CMD_WIFI_AP in the firmware's ble_appchan.h
    private static let cmdWifiAp: UInt8 = 0x10
    private static let enable: UInt8 = 1

    private(set) var state: State = .idle

    @ObservationIgnored private let manager: DashKitBleManager

    init(manager: DashKitBleManager) {
        self.manager = manager
    }

    static func isValidPassword(_ password: String) -> Bool {
        let bytes = password.utf8
        return (8...63).contains(bytes.count) && bytes.allSatisfy { (0x20...0x7E).contains($0) }
    }

    static func payload(password: String) -> Data? {
        guard isValidPassword(password) else { return nil }
        return Data([cmdWifiAp, enable]) + Data(password.utf8)
    }

    func start(password: String) {
        guard let payload = Self.payload(password: password) else {
            state = .failed
            return
        }
        guard let peripheral = manager.peripheral, manager.connectionState == .connected else {
            state = .failed
            return
        }
        guard let characteristic = manager.characteristic(
            service: DashKitGatt.appService,
            characteristic: DashKitGatt.appCommandCharacteristic
        ) else {
            state = .unsupported
            return
        }
        state = .sending
        manager.expectWifiModeDrop()
        peripheral.writeValue(payload, for: characteristic, type: .withResponse)
    }

    func reset() {
        state = .idle
    }

    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == DashKitGatt.appCommandCharacteristic else { return }
        let result: State
        if let error {
            print("[CanServerControl] start rejected: \(error.localizedDescription)")
            result = (error as? CBATTError)?.code == .requestNotSupported ? .unsupported : .failed
        } else {
            result = .started
        }
        DispatchQueue.main.async {
            if self.state == .sending { self.state = result }
        }
    }

    // DashKit reboots 200 ms after accepting the command, so the ack can be lost to the drop.
    func onDisconnected() {
        DispatchQueue.main.async {
            if self.state == .sending { self.state = .started }
        }
    }
}
