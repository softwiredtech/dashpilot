import CoreBluetooth
import Foundation
import Observation
import UIKit

enum OtaState: Equatable {
    case idle
    case connecting
    case uploading(Float)
    case rebooting
    case error(String)

    // DashKit can commit the image as soon as we submit the last chunk.
    var canCancel: Bool {
        switch self {
        case .connecting: return true
        case .uploading(let progress): return progress < 1
        case .idle, .rebooting, .error: return false
        }
    }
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

    private(set) var state: OtaState = .idle {
        didSet { updateBackgroundTask(for: state) }
    }

    @ObservationIgnored
    var onCompleted: (() -> Void)?

    @ObservationIgnored
    var onUploaded: (() -> Void)?

    private let manager: DashKitBleManager

    // The main queue serializes the last write with Cancel and the Park check with Begin.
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
    private var pendingPing: UUID?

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

    // CoreBluetooth invalidates the characteristics on disconnect, even for the same peripheral.
    private var connectedControl: CBCharacteristic? {
        guard manager.connectionState == .connected else { return nil }
        let control = manager.characteristic(
            service: DashKitGatt.otaService,
            characteristic: DashKitGatt.otaControlCharacteristic
        )
        return control?.service?.peripheral?.state == .connected ? control : nil
    }

    func installSession() -> CBCharacteristic? {
        guard state == .idle, manager.connectionState == .connected, manager.parkSignal.isParked else { return nil }
        guard let session = connectedControl else {
            state = .error(Self.rejectedMessage)
            return nil
        }
        return session
    }

    private func validate(_ session: CBCharacteristic) -> Bool {
        guard session === connectedControl else {
            reset(.error(String(localized: "The connection to DashKit was lost. Stay near DashKit and try again.")))
            return false
        }
        guard manager.parkSignal.isParked else {
            reset(.error(String(localized: "Shift to Park to update DashKit.")))
            return false
        }
        return true
    }

    func start(firmware fw: Data, session: CBCharacteristic) {
        guard state == .idle else { return }
        guard !fw.isEmpty else {
            state = .error(String(localized: "The firmware file is empty."))
            return
        }
        manager.addGattListener(self)
        guard validate(session) else { return }
        guard let service = session.service, let peripheral = service.peripheral,
            let status = service.characteristics?.first(where: { $0.uuid == DashKitGatt.otaStatusCharacteristic }),
            let data = service.characteristics?.first(where: { $0.uuid == DashKitGatt.otaDataCharacteristic })
        else {
            reset(.error(Self.rejectedMessage))
            return
        }
        firmware = fw
        firmwareOffset = 0
        self.peripheral = peripheral
        ctrlChar = session
        dataChar = data
        statusChar = status
        let canService = peripheral.services?.first { $0.uuid == DashKitGatt.canService }
        canChar = canService?.characteristics?.first { $0.uuid == DashKitGatt.canCharacteristic }
        controlChar = canService?.characteristics?.first { $0.uuid == DashKitGatt.controlCharacteristic }
        manager.suppressPings = true
        state = .connecting
        peripheral.setNotifyValue(true, for: status)
    }

    func cancel() {
        if state.canCancel { reset() }
    }

    func dismissError() {
        if case .error = state { reset() }
    }

    func dispose() {
        reset()
    }

    private func reset(_ next: OtaState = .idle) {
        manager.removeGattListener(self)
        rebootTimeoutTask?.cancel()
        rebootTimeoutTask = nil
        if canWasNotifying, let peripheral, peripheral.state == .connected, let canChar {
            peripheral.setNotifyValue(true, for: canChar)
        }
        clearTransfer()
        state = next
    }

    private func clearTransfer() {
        manager.suppressPings = false
        uploadFinished = false
        firmware = nil
        peripheral = nil
        ctrlChar = nil
        dataChar = nil
        statusChar = nil
        canChar = nil
        canWasNotifying = false
        controlChar = nil
        pendingPing = nil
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

    private func enterRebooting() {
        clearTransfer()
        state = .rebooting
        onUploaded?()
        let task = DispatchWorkItem { [weak self] in
            guard let self, self.state == .rebooting else { return }
            self.reset(.error(String(localized: "DashKit didn't reconnect after the update. Check that it has power.")))
        }
        rebootTimeoutTask = task
        DispatchQueue.main.asyncAfter(deadline: .now() + Self.rebootTimeout, execute: task)
    }

    // MARK: - DashKitGattListener (called on the manager's BLE queue)

    func onServicesReady(_ peripheral: CBPeripheral) {
        DispatchQueue.main.async { [self] in
            // A reconnect can complete a reboot, but must never start a transfer.
            guard state == .rebooting else { return }
            reset()
            onCompleted?()
        }
    }

    func onNotificationStateUpdated(_ characteristic: CBCharacteristic, error: Error?) {
        DispatchQueue.main.async { [self] in
            guard state == .connecting, characteristic === statusChar else { return }
            guard error == nil, characteristic.isNotifying else {
                reset(.error(Self.rejectedMessage))
                return
            }
            sendBeginCommand()
        }
    }

    func onCharacteristicChanged(_ characteristic: CBCharacteristic, value: Data) {
        guard characteristic.uuid == DashKitGatt.otaStatusCharacteristic else { return }
        DispatchQueue.main.async { [self] in
            guard case .uploading = state, characteristic === statusChar else { return }
            handleStatusNotification(value)
        }
    }

    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?) {
        DispatchQueue.main.async { [self] in
            guard case .uploading = state else { return }
            guard characteristic === ctrlChar || characteristic === dataChar else { return }
            if let error {
                print("[DashKitOta] write failed: \(error.localizedDescription)")
                reset(.error(Self.rejectedMessage))
                return
            }
            if characteristic === dataChar, let fw = firmware, firmwareOffset >= fw.count {
                uploadFinished = true
            }
            sendNextChunk()
        }
    }

    func onDisconnected() {
        DispatchQueue.main.async { [self] in
            // The device can restart before it sends the final status notification.
            if uploadFinished {
                enterRebooting()
            } else if firmware != nil {
                reset(.error(String(localized: "The connection to DashKit was lost. Stay near DashKit and try again.")))
            }
        }
    }

    // MARK: - Upload

    private func sendBeginCommand() {
        guard let fw = firmware, let peripheral, let ctrl = ctrlChar, validate(ctrl) else { return }
        // Keep the gear signal live until the final Park check.
        if let canChar, canChar.isNotifying {
            canWasNotifying = true
            peripheral.setNotifyValue(false, for: canChar)
        }
        let size = fw.count
        let cmd = Data([
            0x01,
            UInt8(size & 0xFF),
            UInt8((size >> 8) & 0xFF),
            UInt8((size >> 16) & 0xFF),
            UInt8((size >> 24) & 0xFF)
        ])
        print("[DashKitOta] sending OTA Begin: \(size) bytes")
        state = .uploading(0)
        firmwareOffset = 0
        lastPingAt = .distantPast
        pendingPing = nil
        peripheral.writeValue(cmd, for: ctrl, type: .withResponse)
    }

    private func sendNextChunk() {
        guard let fw = firmware, let peripheral, let data = dataChar else { return }
        guard firmwareOffset < fw.count else { return }

        if let controlChar, Date().timeIntervalSince(lastPingAt) >= Self.pingInterval {
            lastPingAt = Date()
            let token = UUID()
            pendingPing = token
            let sent = manager.writeOtaPing(peripheral: peripheral, characteristic: controlChar) { [weak self] error in
                guard let self, pendingPing == token else { return }
                pendingPing = nil
                if error == nil { sendNextChunk() }
                else { reset(.error(Self.rejectedMessage)) }
            }
            if !sent { reset(.error(Self.rejectedMessage)) }
            return
        }

        // .withoutResponse reports the true MTU-3 payload; .withResponse
        // reports 512, which turns each chunk into a slow ATT long write.
        let maxLen = peripheral.maximumWriteValueLength(for: .withoutResponse)
        let chunkSize = min(maxLen, fw.count - firmwareOffset)
        let chunk = fw.subdata(in: firmwareOffset..<(firmwareOffset + chunkSize))
        firmwareOffset += chunkSize

        state = .uploading(Float(firmwareOffset) / Float(fw.count))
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
            enterRebooting()
        case 0xFF:
            let errCode = value.count > 1 ? value[1] : 0
            print("[DashKitOta] OTA error from device: 0x\(String(errCode, radix: 16))")
            reset(.error(Self.rejectedMessage))
        default:
            break
        }
    }
}
