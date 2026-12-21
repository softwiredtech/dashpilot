import Foundation
import CoreBluetooth
import Observation
import UIKit

// BLE callbacks update the deadline before the UI receives a dashboard snapshot.
@Observable
final class ParkSignal {
    @ObservationIgnored private let lock = NSLock()
    @ObservationIgnored private var deadline: TimeInterval = 0
    private var visible = false
    @ObservationIgnored private var expiry: DispatchWorkItem?

    var isFresh: Bool { lock.withLock { ProcessInfo.processInfo.systemUptime < deadline } }
    var isParked: Bool { visible && isFresh }

    func observe(_ gear: Int32) {
        let now = ProcessInfo.processInfo.systemUptime
        let changed = lock.withLock {
            let wasParked = deadline > now
            deadline = gear == 1 ? now + 0.5 : 0
            return wasParked != (gear == 1)
        }
        if changed { DispatchQueue.main.async { [weak self] in self?.refresh() } }
    }

    private func refresh() {
        let remaining = lock.withLock { deadline - ProcessInfo.processInfo.systemUptime }
        expiry?.cancel()
        expiry = nil
        visible = remaining > 0
        if visible {
            let timer = DispatchWorkItem { [weak self] in self?.refresh() }
            expiry = timer
            DispatchQueue.main.asyncAfter(deadline: .now() + remaining, execute: timer)
        }
    }
}

/// Fan-out abstraction for GATT events, mirroring the Android `GattListener`.
/// The data source, firmware-version reader and OTA updater each register one.
protocol DashKitGattListener: AnyObject {
    func onServicesReady(_ peripheral: CBPeripheral)
    func onCharacteristicChanged(_ characteristic: CBCharacteristic, value: Data)
    func onCharacteristicRead(_ characteristic: CBCharacteristic, value: Data?, error: Error?)
    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?)
    /// Notify subscription armed/disarmed (Android's onDescriptorWrite).
    func onNotificationStateUpdated(_ characteristic: CBCharacteristic, error: Error?)
    func onDisconnected()
}

extension DashKitGattListener {
    func onServicesReady(_ peripheral: CBPeripheral) {}
    func onCharacteristicChanged(_ characteristic: CBCharacteristic, value: Data) {}
    func onCharacteristicRead(_ characteristic: CBCharacteristic, value: Data?, error: Error?) {}
    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?) {}
    func onNotificationStateUpdated(_ characteristic: CBCharacteristic, error: Error?) {}
    func onDisconnected() {}
}

/// DashKit GATT identifiers, shared by the data source, control writer and OTA
/// updater. Values match the firmware and the Android app.
enum DashKitGatt {
    static let deviceName = "DashKit"
    static let canService = CBUUID(string: "CADA0000-CA00-B1E0-B0D6-C000AA0100A1")
    /// Batched raw CAN frames (notify).
    static let canCharacteristic = CBUUID(string: "CADA0001-CA00-B1E0-B0D6-C000AA0100A1")
    /// CAN filter (write): the (bus, id) list the DashKit forwards.
    static let filterCharacteristic = CBUUID(string: "CADA0002-CA00-B1E0-B0D6-C000AA0100A1")
    /// Vehicle control commands (write): [opcode][value_lo][value_hi].
    static let controlCharacteristic = CBUUID(string: "CADA0004-CA00-B1E0-B0D6-C000AA0100A1")
    /// Installed firmware version (read, ASCII).
    static let versionCharacteristic = CBUUID(string: "CADA0005-CA00-B1E0-B0D6-C000AA0100A1")

    static let otaService = CBUUID(string: "CADA0100-CA00-B1E0-B0D6-C000AA0100A1")
    static let otaControlCharacteristic = CBUUID(string: "CADA0101-CA00-B1E0-B0D6-C000AA0100A1")
    static let otaDataCharacteristic = CBUUID(string: "CADA0102-CA00-B1E0-B0D6-C000AA0100A1")
    static let otaStatusCharacteristic = CBUUID(string: "CADA0103-CA00-B1E0-B0D6-C000AA0100A1")

    static let appService = CBUUID(string: "CADA0200-CA00-B1E0-B0D6-C000AA0100A1")
    static let appCommandCharacteristic = CBUUID(string: "CADA0201-CA00-B1E0-B0D6-C000AA0100A1")
}

/// Causes of a DashKit error the person can fix, so screens can offer the
/// matching action instead of a dead-end message.
enum DashKitBleIssue: Equatable {
    /// Bluetooth access is denied or restricted for DashPilot.
    case unauthorized
    /// Bluetooth is turned off.
    case poweredOff
    /// DashKit refuses this phone's pairing.
    case pairingRejected
}

/// CoreBluetooth port of the Android `DashKitBleManager`: scans for the
/// advertised "DashKit" name, connects, discovers services and fans GATT events
/// out to registered listeners. Handles retry with timeouts while connecting
/// and auto-reconnects after an unexpected drop (typically a DashKit reboot).
///
/// Pairing differs from Android: DashKit's characteristics require an encrypted
/// link, and iOS bonds transparently (system pairing dialog) on the first
/// access to a protected characteristic — there is no explicit bond step.
@Observable
final class DashKitBleManager: NSObject {

    // A connection attempt is one scan + connect cycle. Retry a few times with
    // a pause in between (DashKit may be mid-reboot, or the previous link may
    // still be tearing down) before surfacing an error.
    private static let maxAttempts = 3
    private static let scanTimeout: TimeInterval = 15
    private static let connectTimeout: TimeInterval = 10
    private static let retryDelay: TimeInterval = 2

    // A drop this soon after reaching .connected is a setup failure, not a
    // mid-session loss: encryption is only initiated when the data source
    // subscribes (service discovery runs unencrypted), so a refused pairing or
    // a stale bond shows up as repeated drops just after .connected.
    private static let quickDropWindow: TimeInterval = 15
    private static let maxQuickDrops = 3

    /// Matches PAIRING_WINDOW_S in the firmware.
    private static let pairingWindow: TimeInterval = 120

    /// Keepalive interval; the firmware drops the link after 60 s without a
    /// ping (KEEPALIVE_TIMEOUT_S), so this allows a few missed writes.
    private static let pingInterval: TimeInterval = 15

    private static let wifiModeDropWindow: TimeInterval = 10

    /// UI-facing state, mirrored from `state` on the main queue.
    private(set) var connectionState: ConnectionStatus = .disconnected
    let parkSignal = ParkSignal()

    /// Invoked on the main queue after every state change (the
    /// ConnectionViewModel uses this to surface BLE errors).
    @ObservationIgnored var onStateChange: ((ConnectionStatus) -> Void)?

    /// Fixable cause of the current `.error` state, if there is one.
    private(set) var issue: DashKitBleIssue?

    /// End of the pairing window this phone opened. DashKit drops this phone
    /// for the window, so settings use this to keep the note on screen.
    private(set) var pairingWindowEndsAt: Date?

    /// Authoritative state; only touched on `queue`.
    private var state: ConnectionStatus = .disconnected

    private var central: CBCentralManager?
    private(set) var peripheral: CBPeripheral?

    /// Serial queue all CoreBluetooth callbacks and state mutations run on.
    private let queue = DispatchQueue(label: "dashkit.ble")

    private var listeners: [DashKitGattListener] = []
    private let listenersLock = NSLock()

    // Set only when the app itself tears down the link (disconnect()). Any
    // other drop after a healthy connection is treated as transient and
    // triggers an automatic reconnect.
    private var userInitiatedDisconnect = false

    // True while a connect() intent is pending central power-on: CoreBluetooth
    // reports .poweredOn asynchronously and scans started earlier are dropped.
    private var scanPendingPowerOn = false

    // Scan+connect cycles used so far for the current connection intent.
    private var attemptCount = 0

    // Consecutive drops shortly after reaching .connected (see quickDropWindow).
    // iOS cannot delete a bond programmatically, so after maxQuickDrops the
    // manager stops reconnecting and surfaces instructions instead of flapping.
    private var quickDropCount = 0
    private var connectedAt: TimeInterval = 0

    // Set when this phone asks DashKit to open its pairing window. The firmware
    // drops us to free the single connection slot for the new device; until the
    // window ends we must not auto-reconnect and steal the slot back.
    private var pairingWindowUntil: TimeInterval = 0

    /// Called after sending the enter-pairing command: the upcoming disconnect
    /// is expected, and auto-reconnect stays paused for the window duration.
    func expectPairingWindowDrop() {
        queue.async { [self] in
            pairingWindowUntil = ProcessInfo.processInfo.systemUptime + Self.pairingWindow
        }
        DispatchQueue.main.async {
            self.pairingWindowEndsAt = Date().addingTimeInterval(Self.pairingWindow)
        }
    }

    // DashKit is rebooting into WiFi mode with BLE off; a reconnect scan would only time out.
    private var wifiModeDropUntil: TimeInterval = 0

    func expectWifiModeDrop() {
        queue.async { [self] in
            wifiModeDropUntil = ProcessInfo.processInfo.systemUptime + Self.wifiModeDropWindow
        }
    }

    private var scanTimeoutTask: DispatchWorkItem?
    private var connectTimeoutTask: DispatchWorkItem?
    private var retryTask: DispatchWorkItem?
    private var pingTask: DispatchWorkItem?

    var suppressPings = false

    /// Keepalive foreground gate. Suspension alone stops pings too late (and
    /// never under the debugger), so it's explicit. Accessed on `queue`.
    private var appInForeground = true

    override init() {
        super.init()
        NotificationCenter.default.addObserver(
            forName: UIApplication.didEnterBackgroundNotification,
            object: nil, queue: .main
        ) { [weak self] _ in
            guard let self else { return }
            self.queue.async {
                self.appInForeground = false
                self.pingTask?.cancel()
                self.pingTask = nil
            }
        }
        NotificationCenter.default.addObserver(
            forName: UIApplication.willEnterForegroundNotification,
            object: nil, queue: .main
        ) { [weak self] _ in
            guard let self else { return }
            self.queue.async {
                self.appInForeground = true
                if self.state == .connected { self.schedulePing() }
            }
        }
    }

    func addGattListener(_ listener: DashKitGattListener) {
        listenersLock.lock()
        listeners.append(listener)
        listenersLock.unlock()
        // If already connected with services discovered, notify immediately.
        queue.async { [self] in
            if let p = peripheral, state == .connected {
                listener.onServicesReady(p)
            }
        }
    }

    func removeGattListener(_ listener: DashKitGattListener) {
        listenersLock.lock()
        listeners.removeAll { $0 === listener }
        listenersLock.unlock()
    }

    private func forEachListener(_ action: (DashKitGattListener) -> Void) {
        listenersLock.lock()
        let snapshot = listeners
        listenersLock.unlock()
        snapshot.forEach(action)
    }

    func connect() {
        queue.async { [self] in
            if state == .connected || state == .connecting { return }
            setState(.connecting)
            attemptCount = 0
            quickDropCount = 0
            userInitiatedDisconnect = false
            if central == nil {
                central = CBCentralManager(delegate: self, queue: queue)
                scanPendingPowerOn = true  // scan starts in centralManagerDidUpdateState
            } else {
                startScan()
            }
        }
    }

    func disconnect() {
        queue.async { [self] in
            userInitiatedDisconnect = true
            cancelScheduled()
            stopScan()
            scanPendingPowerOn = false
            if let p = peripheral {
                central?.cancelPeripheralConnection(p)
            }
            peripheral = nil
            setState(.disconnected)
            forEachListener { $0.onDisconnected() }
        }
    }

    // CoreBluetooth returns responses in write order, without the payload.
    // Keep one slot per write, including pings. Never queue the commands for replay.
    @ObservationIgnored private var canNotifications: CBCharacteristic?
    @ObservationIgnored private var controlCharacteristic: CBCharacteristic?
    @ObservationIgnored private var controlResponses: [(Error?) -> Void] = []

    /// Call from outside the BLE queue. Only user commands need a refusal callback.
    func writeControl(_ payload: Data, requiresPark: Bool, onRefused: (() -> Void)?) -> Bool {
        queue.sync {
            guard let peripheral, let controlCharacteristic, !requiresPark || parkSignal.isFresh else { return false }
            return writeControlOnQueue(payload, peripheral: peripheral, characteristic: controlCharacteristic) {
                [weak self] error in
                guard error != nil, let onRefused else { return }
                DispatchQueue.main.async { [weak self] in
                    guard let self, self.queue.sync(execute: { self.controlCharacteristic === controlCharacteristic })
                    else { return }
                    onRefused()
                }
            }
        }
    }

    // Call only from outside the BLE queue. Each connection has new characteristics.
    func characteristic(service: CBUUID, characteristic: CBUUID) -> CBCharacteristic? {
        queue.sync {
            guard state == .connected, let peripheral, peripheral.state == .connected else { return nil }
            return peripheral.services?.first { $0.uuid == service }?
                .characteristics?.first { $0.uuid == characteristic }
        }
    }

    var otaControl: CBCharacteristic? {
        characteristic(service: DashKitGatt.otaService, characteristic: DashKitGatt.otaControlCharacteristic)
    }

    func writeOtaPing(peripheral: CBPeripheral, characteristic: CBCharacteristic,
                      completion: @escaping (Error?) -> Void) -> Bool {
        let ping = VehicleControl.payload(opcode: VehicleControl.cmdPing, value: 1)
        return queue.sync {
            writeControlOnQueue(ping, peripheral: peripheral, characteristic: characteristic) { error in
                DispatchQueue.main.async { completion(error) }
            }
        }
    }

    private func writeControlOnQueue(
        _ payload: Data, peripheral: CBPeripheral, characteristic: CBCharacteristic,
        completion: @escaping (Error?) -> Void
    ) -> Bool {
        dispatchPrecondition(condition: .onQueue(queue))
        guard peripheral === self.peripheral, characteristic === controlCharacteristic else { return false }
        controlResponses.append(completion)
        peripheral.writeValue(payload, for: characteristic, type: .withResponse)
        return true
    }

    // MARK: - Internals (all on `queue`)

    private func setState(_ newState: ConnectionStatus, issue: DashKitBleIssue? = nil) {
        if newState != .connected {
            parkSignal.observe(0)
            canNotifications = nil
            controlCharacteristic = nil
            controlResponses.removeAll()
        }
        state = newState
        // @Observable mutation observed by SwiftUI — hop to the main queue.
        DispatchQueue.main.async {
            self.issue = issue
            self.connectionState = newState
            self.onStateChange?(newState)
        }
    }

    private func cancelScheduled() {
        scanTimeoutTask?.cancel()
        connectTimeoutTask?.cancel()
        retryTask?.cancel()
        pingTask?.cancel()
        scanTimeoutTask = nil
        connectTimeoutTask = nil
        retryTask = nil
        pingTask = nil
    }

    // Keepalive: pings now (the firmware only arms its timeout once the first
    // ping arrives), then reschedules while .connected. The write hops off
    // `queue` because VehicleControl.send uses queue.sync.
    private func schedulePing() {
        pingTask?.cancel()
        if !suppressPings {
            DispatchQueue.global().async { [weak self] in
                guard let self else { return }
                VehicleControl.sendPing(self)
            }
        }
        pingTask = schedule(after: Self.pingInterval) { [weak self] in
            guard let self, self.state == .connected else { return }
            self.schedulePing()
        }
    }

    private func schedule(after delay: TimeInterval, _ block: @escaping () -> Void) -> DispatchWorkItem {
        let task = DispatchWorkItem(block: block)
        queue.asyncAfter(deadline: .now() + delay, execute: task)
        return task
    }

    // Retry after a short pause while attempts remain, otherwise publish an
    // error so the UI leaves "Connecting…" instead of hanging forever.
    private func retryOrFail(_ errorMessage: String) {
        if userInitiatedDisconnect { return }
        if attemptCount < Self.maxAttempts {
            retryTask = schedule(after: Self.retryDelay) { [weak self] in
                guard let self, !self.userInitiatedDisconnect else { return }
                self.startScan()
            }
            return
        }
        print("[DashKitBleManager] \(errorMessage) (after \(attemptCount) attempts)")
        setState(.error(errorMessage))
        forEachListener { $0.onDisconnected() }
    }

    private func startScan() {
        guard let central else { return }
        guard central.state == .poweredOn else {
            scanPendingPowerOn = true
            return
        }
        // DashKit does not advertise its service UUID, so scan unfiltered and
        // match on the advertised local name (like the Android name filter).
        central.scanForPeripherals(withServices: nil, options: nil)
        attemptCount += 1
        print("[DashKitBleManager] scan started (attempt \(attemptCount)/\(Self.maxAttempts))")
        scanTimeoutTask?.cancel()
        scanTimeoutTask = schedule(after: Self.scanTimeout) { [weak self] in
            guard let self, let central = self.central, central.isScanning else { return }
            print("[DashKitBleManager] scan timed out without finding DashKit")
            self.stopScan()
            self.retryOrFail(String(localized: "DashKit not found"))
        }
    }

    private func stopScan() {
        scanTimeoutTask?.cancel()
        scanTimeoutTask = nil
        if central?.isScanning == true {
            central?.stopScan()
        }
    }
}

// MARK: - CBCentralManagerDelegate

extension DashKitBleManager: CBCentralManagerDelegate {

    func centralManagerDidUpdateState(_ central: CBCentralManager) {
        switch central.state {
        case .poweredOn:
            if scanPendingPowerOn {
                scanPendingPowerOn = false
                // Bluetooth was turned on (or allowed) after the error was
                // shown: pick the connection up again without a retry tap.
                if case .error = state {
                    attemptCount = 0
                    setState(.connecting)
                }
                startScan()
            }
        case .unauthorized:
            setState(.error(String(localized: "Bluetooth access is off for DashPilot. Allow it in Settings to connect to DashKit.")),
                     issue: .unauthorized)
        case .poweredOff:
            if state == .connecting {
                setState(.error(String(localized: "Bluetooth is off. Turn on Bluetooth in Control Center or Settings.")),
                         issue: .poweredOff)
            }
        default:
            break
        }
    }

    func centralManager(_ central: CBCentralManager,
                        didDiscover discovered: CBPeripheral,
                        advertisementData: [String: Any],
                        rssi RSSI: NSNumber) {
        let name = (advertisementData[CBAdvertisementDataLocalNameKey] as? String) ?? discovered.name
        guard name == DashKitGatt.deviceName else { return }
        // Duplicate advertisements can be delivered after stopScan(); never
        // issue a second connect while one attempt or a live connection exists.
        guard peripheral == nil else { return }
        print("[DashKitBleManager] found DashKit, connecting")
        stopScan()
        peripheral = discovered
        discovered.delegate = self
        central.connect(discovered, options: nil)
        connectTimeoutTask?.cancel()
        connectTimeoutTask = schedule(after: Self.connectTimeout) { [weak self] in
            guard let self, let pending = self.peripheral,
                  self.state == .connecting else { return }
            print("[DashKitBleManager] connect attempt timed out")
            self.central?.cancelPeripheralConnection(pending)
            self.peripheral = nil
            self.retryOrFail(String(localized: "Could not connect to DashKit"))
        }
    }

    func centralManager(_ central: CBCentralManager, didConnect connected: CBPeripheral) {
        guard connected === peripheral else { return }
        connectTimeoutTask?.cancel()
        connectTimeoutTask = nil
        print("[DashKitBleManager] connected, discovering services")
        connected.discoverServices([DashKitGatt.canService, DashKitGatt.otaService, DashKitGatt.appService])
    }

    func centralManager(_ central: CBCentralManager,
                        didFailToConnect failed: CBPeripheral,
                        error: Error?) {
        guard failed === peripheral else { return }
        connectTimeoutTask?.cancel()
        connectTimeoutTask = nil
        peripheral = nil
        print("[DashKitBleManager] connect failed: \(error?.localizedDescription ?? "unknown")")
        retryOrFail(String(localized: "Could not connect to DashKit"))
    }

    func centralManager(_ central: CBCentralManager,
                        didDisconnectPeripheral dropped: CBPeripheral,
                        error: Error?) {
        guard dropped === peripheral else { return }
        connectTimeoutTask?.cancel()
        connectTimeoutTask = nil
        let reachedConnected = state == .connected
        peripheral = nil
        if userInitiatedDisconnect {
            setState(.disconnected)
            forEachListener { $0.onDisconnected() }
            return
        }
        if !reachedConnected {
            // Link dropped before setup completed: DashKit refused/tore down a
            // pairing, the previous link was still clearing, or the connect
            // attempt itself failed. Retry a few times before surfacing an
            // error.
            print("[DashKitBleManager] link dropped before setup completed")
            retryOrFail(String(localized: "Could not connect to DashKit"))
            return
        }
        if ProcessInfo.processInfo.systemUptime < pairingWindowUntil {
            // We asked DashKit to open its pairing window and it dropped us to
            // free the only connection slot for the new device. Don't fight for
            // it — stay disconnected; foregrounding the app (or a manual retry)
            // reconnects once the window is over.
            print("[DashKitBleManager] dropped for pairing window; auto-reconnect paused")
            setState(.disconnected)
            forEachListener { $0.onDisconnected() }
            return
        }
        if ProcessInfo.processInfo.systemUptime < wifiModeDropUntil {
            print("[DashKitBleManager] dropped for WiFi mode; auto-reconnect paused")
            wifiModeDropUntil = 0
            setState(.disconnected)
            forEachListener { $0.onDisconnected() }
            return
        }
        if !appInForeground {
            // Likely our own keepalive eviction; reconnecting from the
            // background would squat on the slot without pinging.
            // Foregrounding restores the session.
            print("[DashKitBleManager] dropped while backgrounded; reconnect deferred to foreground")
            setState(.disconnected)
            forEachListener { $0.onDisconnected() }
            return
        }
        let quickDrop = ProcessInfo.processInfo.systemUptime - connectedAt < Self.quickDropWindow
        quickDropCount = quickDrop ? quickDropCount + 1 : 0
        if quickDrop && quickDropCount >= Self.maxQuickDrops {
            // Every reconnect completes service discovery (unencrypted) and
            // then dies when the subscription forces encryption: DashKit is
            // rejecting this phone's pairing. iOS cannot delete a bond
            // programmatically, so stop flapping and tell the user what to do.
            print("[DashKitBleManager] repeated drops right after connect; giving up")
            setState(.error(String(localized: "DashKit rejected this phone's pairing. If DashKit is paired with another phone, open \"Pair a new device\" in its DashPilot settings and try again. If this phone was paired before, forget \"DashKit\" in Settings > Bluetooth first.")),
                     issue: .pairingRejected)
            forEachListener { $0.onDisconnected() }
            return
        }
        // Unexpected drop after a healthy connection (typically a DashKit
        // reboot). The pairing survives the reboot, so restart the scan: it
        // reconnects, re-discovers services and the data source re-subscribes
        // via onServicesReady.
        print("[DashKitBleManager] link dropped after connect; auto-reconnecting")
        setState(.connecting)
        forEachListener { $0.onDisconnected() }
        attemptCount = 0  // fresh retry budget for the reconnect
        startScan()
    }
}

// MARK: - CBPeripheralDelegate

extension DashKitBleManager: CBPeripheralDelegate {

    func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
        if let error {
            print("[DashKitBleManager] service discovery failed: \(error.localizedDescription)")
            setState(.error(String(localized: "Service discovery failed")))
            return
        }
        let services = peripheral.services ?? []
        guard !services.isEmpty else {
            setState(.error(String(localized: "Service discovery failed")))
            return
        }
        for service in services {
            peripheral.discoverCharacteristics(nil, for: service)
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didDiscoverCharacteristicsFor service: CBService,
                    error: Error?) {
        // Wait until every service has reported its characteristics before
        // declaring the connection ready.
        let services = peripheral.services ?? []
        guard services.allSatisfy({ $0.characteristics != nil }) else { return }
        guard peripheral === self.peripheral, state != .connected else { return }
        let can = services.first { $0.uuid == DashKitGatt.canService }?.characteristics
        canNotifications = can?.first { $0.uuid == DashKitGatt.canCharacteristic }
        controlCharacteristic = can?.first { $0.uuid == DashKitGatt.controlCharacteristic }
        print("[DashKitBleManager] discovered \(services.count) services; connected")
        attemptCount = 0
        connectedAt = ProcessInfo.processInfo.systemUptime
        setState(.connected)
        forEachListener { $0.onServicesReady(peripheral) }
        schedulePing()
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didUpdateValueFor characteristic: CBCharacteristic,
                    error: Error?) {
        guard peripheral === self.peripheral else { return }
        if characteristic.uuid == DashKitGatt.canCharacteristic && characteristic !== canNotifications { return }
        if characteristic.properties.contains(.notify), error == nil, let value = characteristic.value {
            forEachListener { $0.onCharacteristicChanged(characteristic, value: value) }
        }
        // Reads land here too (CoreBluetooth shares the callback).
        if !characteristic.properties.contains(.notify) || error != nil {
            forEachListener { $0.onCharacteristicRead(characteristic, value: characteristic.value, error: error) }
        }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didWriteValueFor characteristic: CBCharacteristic,
                    error: Error?) {
        if characteristic.uuid == DashKitGatt.controlCharacteristic {
            guard peripheral === self.peripheral, characteristic === controlCharacteristic,
                !controlResponses.isEmpty
            else { return }
            let completion = controlResponses.removeFirst()
            completion(error)
            return
        }
        forEachListener { $0.onCharacteristicWrite(characteristic, error: error) }
    }

    func peripheral(_ peripheral: CBPeripheral,
                    didUpdateNotificationStateFor characteristic: CBCharacteristic,
                    error: Error?) {
        forEachListener { $0.onNotificationStateUpdated(characteristic, error: error) }
    }
}
