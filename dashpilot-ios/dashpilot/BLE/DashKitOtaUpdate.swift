import CoreBluetooth
import Foundation
import Observation
import Synchronization
import UIKit

enum OtaState: Equatable {
    case idle
    case connecting
    case uploading(Float)
    case rebooting
    case error(String)
}

/// BLE firmware upload to the DashKit's OTA service (port of the Android
/// `DashKitOtaUpdate`). Protocol:
///   1. enable notifications on the status characteristic (CADA0103),
///   2. write Begin [0x01][size LE32] to the control characteristic (CADA0101),
///   3. stream the binary in write-with-response chunks to CADA0102, paced by
///      the write acks,
///   4. status notifications report acks (0x01), completion/reboot (0x02) or a
///      firmware error (0xFF).
@Observable
final class DashKitOtaUpdate: DashKitGattListener {

    private(set) var state: OtaState = .idle

    @ObservationIgnored
    var onCompleted: (() -> Void)?

    @ObservationIgnored
    var onUploaded: (() -> Void)?

    private let manager: DashKitBleManager

    // Mutated only on the manager's BLE queue (listener callbacks) once the
    // upload is running.
    private var firmware: Data?
    private var firmwareOffset = 0
    private var peripheral: CBPeripheral?
    private var ctrlChar: CBCharacteristic?
    private var dataChar: CBCharacteristic?
    private var statusChar: CBCharacteristic?

    // The CAN stream is paused for the upload — its high-rate notifications
    // compete with the OTA writes for connection-event bandwidth. Resumed on
    // error/cancel; after a successful upload the DashKit reboots and the
    // data source re-subscribes on reconnect.
    private var canChar: CBCharacteristic?
    private var canWasNotifying = false

    private static let pingInterval: TimeInterval = 15
    private var controlChar: CBCharacteristic?
    private var lastPingAt = Date.distantPast
    // Cancel can run on the main thread before the BLE queue receives the response.
    private let pendingPing = Mutex<UUID?>(nil)

    private func takePing(_ id: UUID) -> Bool {
        pendingPing.withLock { current in
            guard current == id else { return false }
            current = nil
            return true
        }
    }

    // Set synchronously on the BLE queue when the device reports completion;
    // `state` is published on main so it can lag the disconnect that follows.
    private var rebooting = false
    private var uploadFinished = false

    /// How long to wait for DashKit to come back after the update. A reboot
    /// takes a few seconds and the manager's reconnect gives up after about
    /// 50 s (3 scans of 15 s plus retry pauses), so past this DashKit is not
    /// coming back on its own. Only touched on main.
    private static let rebootTimeout: TimeInterval = 90
    @ObservationIgnored private var rebootTimeoutTask: DispatchWorkItem?

    /// Extra run time if the app goes to the background mid-upload. iOS only
    /// grants about 30 s, so the UI still asks to keep DashPilot open.
    @ObservationIgnored private var backgroundTask: UIBackgroundTaskIdentifier = .invalid

    /// Shown for any refusal from DashKit's side; the details go to the log.
    private static var rejectedMessage: String {
        String(localized: "DashKit didn't accept the update. Try again.")
    }

    init(manager: DashKitBleManager) {
        self.manager = manager
    }

    func start(firmware fw: Data) {
        guard !fw.isEmpty else {
            setState(.error(String(localized: "The firmware file is empty.")))
            return
        }
        firmware = fw
        firmwareOffset = 0
        rebooting = false
        uploadFinished = false
        manager.suppressPings = true
        setState(.connecting)
        // If already connected the manager replays onServicesReady right away;
        // otherwise kick off a connection.
        manager.addGattListener(self)
        manager.connect()
    }

    func cancel() {
        manager.removeGattListener(self)
        manager.suppressPings = false
        rebooting = false
        uploadFinished = false
        resumeCanNotifications()
        firmware = nil
        peripheral = nil
        ctrlChar = nil
        dataChar = nil
        statusChar = nil
        canChar = nil
        controlChar = nil
        pendingPing.withLock { $0 = nil }
        cancelRebootTimeout()
        setState(.idle)
    }

    private func resumeCanNotifications() {
        if canWasNotifying, let peripheral, let canChar {
            peripheral.setNotifyValue(true, for: canChar)
        }
        canWasNotifying = false
    }

    // Keeps a specific failure from being replaced by the drop that follows.
    private var isError: Bool {
        if case .error = state { return true }
        return false
    }

    private func setState(_ newState: OtaState) {
        DispatchQueue.main.async {
            self.state = newState
            self.updateBackgroundTask(for: newState)
        }
    }

    private func updateBackgroundTask(for state: OtaState) {
        switch state {
        case .connecting, .uploading:
            guard backgroundTask == .invalid else { return }
            backgroundTask = UIApplication.shared.beginBackgroundTask(withName: "DashKit update") { [weak self] in
                self?.endBackgroundTask()
            }
        case .idle, .rebooting, .error:
            endBackgroundTask()
        }
    }

    private func endBackgroundTask() {
        guard backgroundTask != .invalid else { return }
        UIApplication.shared.endBackgroundTask(backgroundTask)
        backgroundTask = .invalid
    }

    // Called on the BLE queue right after `.rebooting` is published; the hop
    // to main keeps the timer behind that state change.
    private func startRebootTimeout() {
        DispatchQueue.main.async { [self] in
            rebootTimeoutTask?.cancel()
            let task = DispatchWorkItem { [weak self] in self?.rebootTimedOut() }
            rebootTimeoutTask = task
            DispatchQueue.main.asyncAfter(deadline: .now() + Self.rebootTimeout, execute: task)
        }
    }

    private func cancelRebootTimeout() {
        DispatchQueue.main.async { [self] in
            rebootTimeoutTask?.cancel()
            rebootTimeoutTask = nil
        }
    }

    private func rebootTimedOut() {
        rebootTimeoutTask = nil
        guard state == .rebooting else { return }
        print("[DashKitOta] DashKit did not reconnect within \(Int(Self.rebootTimeout)) s after the update")
        manager.removeGattListener(self)
        rebooting = false
        uploadFinished = false
        state = .error(String(localized: "DashKit didn't reconnect after the update. Check that it has power."))
    }

    // MARK: - DashKitGattListener (called on the manager's BLE queue)

    func onServicesReady(_ peripheral: CBPeripheral) {
        if rebooting {
            // The DashKit came back on the new firmware: the update is done.
            rebooting = false
            manager.removeGattListener(self)
            cancelRebootTimeout()
            setState(.idle)
            onCompleted?()
            return
        }
        // A reconnect after a failed upload: nothing to send, and pausing the
        // CAN stream here would stop the live data.
        guard firmware != nil else { return }
        guard let service = peripheral.services?.first(where: { $0.uuid == DashKitGatt.otaService }) else {
            print("[DashKitOta] OTA service not found on device")
            setState(.error(Self.rejectedMessage))
            return
        }
        self.peripheral = peripheral
        ctrlChar = service.characteristics?.first { $0.uuid == DashKitGatt.otaControlCharacteristic }
        dataChar = service.characteristics?.first { $0.uuid == DashKitGatt.otaDataCharacteristic }
        statusChar = service.characteristics?.first { $0.uuid == DashKitGatt.otaStatusCharacteristic }
        guard let statusChar, ctrlChar != nil, dataChar != nil else {
            print("[DashKitOta] OTA characteristics not found")
            setState(.error(Self.rejectedMessage))
            return
        }
        let canService = peripheral.services?.first { $0.uuid == DashKitGatt.canService }
        canChar = canService?.characteristics?.first { $0.uuid == DashKitGatt.canCharacteristic }
        controlChar = canService?.characteristics?.first { $0.uuid == DashKitGatt.controlCharacteristic }
        if let canChar, canChar.isNotifying {
            canWasNotifying = true
            peripheral.setNotifyValue(false, for: canChar)
            print("[DashKitOta] paused CAN notifications for the upload")
        }
        peripheral.setNotifyValue(true, for: statusChar)
        print("[DashKitOta] OTA service ready, subscribing to status")
    }

    func onNotificationStateUpdated(_ characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == DashKitGatt.otaStatusCharacteristic else { return }
        if let error {
            print("[DashKitOta] failed to enable OTA notifications: \(error.localizedDescription)")
            setState(.error(Self.rejectedMessage))
            resumeCanNotifications()
            return
        }
        sendBeginCommand()
    }

    func onCharacteristicChanged(_ characteristic: CBCharacteristic, value: Data) {
        guard characteristic.uuid == DashKitGatt.otaStatusCharacteristic else { return }
        handleStatusNotification(value)
    }

    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?) {
        guard
            characteristic.uuid == DashKitGatt.otaControlCharacteristic
                || characteristic.uuid == DashKitGatt.otaDataCharacteristic
        else { return }
        handleWrite(characteristic, error: error)
    }

    private func handleWrite(_ characteristic: CBCharacteristic, error: Error?) {
        if let error {
            print("[DashKitOta] write failed: \(error.localizedDescription)")
            setState(.error(Self.rejectedMessage))
            resumeCanNotifications()
            return
        }
        if characteristic.uuid == DashKitGatt.otaDataCharacteristic,
           let fw = firmware, firmwareOffset >= fw.count {
            uploadFinished = true
        }
        sendNextChunk()
    }

    func onDisconnected() {
        // Rebooting expects this drop; the listener stays registered so the
        // reconnect's onServicesReady can clear the completed state.
        if uploadFinished, !rebooting {
            print("[DashKitOta] link dropped after the last chunk; treating as reboot")
            rebooting = true
            setState(.rebooting)
            startRebootTimeout()
            onUploaded?()
        } else if !rebooting, state != .idle, !isError {
            print("[DashKitOta] disconnected during the update")
            setState(.error(String(localized: "The connection to DashKit was lost. Stay near DashKit and try again.")))
        }
        manager.suppressPings = false
        firmware = nil
        peripheral = nil
        ctrlChar = nil
        dataChar = nil
        statusChar = nil
        canChar = nil
        controlChar = nil
        canWasNotifying = false
        pendingPing.withLock { $0 = nil }
    }

    // MARK: - Upload

    private func sendBeginCommand() {
        guard let fw = firmware, let peripheral, let ctrl = ctrlChar else { return }
        let size = fw.count
        let cmd = Data([
            0x01,
            UInt8(size & 0xFF),
            UInt8((size >> 8) & 0xFF),
            UInt8((size >> 16) & 0xFF),
            UInt8((size >> 24) & 0xFF)
        ])
        print("[DashKitOta] sending OTA Begin: \(size) bytes")
        setState(.uploading(0))
        firmwareOffset = 0
        lastPingAt = .distantPast
        pendingPing.withLock { $0 = nil }
        peripheral.writeValue(cmd, for: ctrl, type: .withResponse)
    }

    private func sendNextChunk() {
        guard let fw = firmware, let peripheral, let data = dataChar else { return }
        guard firmwareOffset < fw.count else { return }

        if let controlChar, Date().timeIntervalSince(lastPingAt) >= Self.pingInterval {
            lastPingAt = Date()
            let id = UUID()
            pendingPing.withLock { $0 = id }
            let ping = VehicleControl.payload(opcode: VehicleControl.cmdPing, value: 1)
            let sent = manager.writeControlOnQueue(ping, peripheral: peripheral, characteristic: controlChar) {
                [weak self] error in
                guard let self, self.takePing(id), self.firmware != nil else { return }
                self.handleWrite(controlChar, error: error)
            }
            if !sent, takePing(id) {
                setState(.error(Self.rejectedMessage))
                resumeCanNotifications()
            }
            return
        }

        // .withoutResponse reports the true MTU-3 payload; .withResponse
        // reports 512, which turns each chunk into a slow ATT long write.
        let maxLen = peripheral.maximumWriteValueLength(for: .withoutResponse)
        let chunkSize = min(maxLen, fw.count - firmwareOffset)
        let chunk = fw.subdata(in: firmwareOffset..<(firmwareOffset + chunkSize))
        firmwareOffset += chunkSize

        setState(.uploading(Float(firmwareOffset) / Float(fw.count)))
        peripheral.writeValue(chunk, for: data, type: .withResponse)
    }

    private func handleStatusNotification(_ value: Data) {
        guard let first = value.first else { return }
        switch first {
        case 0x01:
            if value.count >= 5 {
                let received = UInt32(value[1])
                    | (UInt32(value[2]) << 8)
                    | (UInt32(value[3]) << 16)
                    | (UInt32(value[4]) << 24)
                print("[DashKitOta] device ack: \(received) bytes received")
            }
        case 0x02:
            print("[DashKitOta] OTA complete, device rebooting")
            rebooting = true
            setState(.rebooting)
            startRebootTimeout()
            manager.suppressPings = false
            firmware = nil
            onUploaded?()
        case 0xFF:
            let errCode = value.count > 1 ? value[1] : 0
            print("[DashKitOta] OTA error from device: 0x\(String(errCode, radix: 16))")
            setState(.error(Self.rejectedMessage))
            manager.removeGattListener(self)
            manager.suppressPings = false
            uploadFinished = false
            resumeCanNotifications()
            firmware = nil
        default:
            break
        }
    }
}
