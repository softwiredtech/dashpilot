import Foundation
import CoreBluetooth
import Observation
import UIKit

@Observable
final class ConnectionViewModel {
    private let controls: ControlsState

    // A preview streams its own Demo drive, never into the live controls.
    init(controls: ControlsState = .shared) {
        self.controls = controls
    }

    /// UserDefaults key for the "onboarding was finished or skipped" flag
    /// (iOS stand-in for the Android bond-state check — iOS cannot ask
    /// whether the DashKit is already paired).
    static let onboardingCompletedKey = "dashkitOnboardingCompleted"

    /// Set at launch while onboarding has not been completed yet (or when the
    /// user replays onboarding from Settings).
    /// The app root observes it to present the onboarding cover; dismissing
    /// the cover clears it.
    var onboardingRequested = false

    private(set) var connectionStatus: ConnectionStatus = .disconnected

    /// Fixable cause of the current DashKit error (Bluetooth access denied,
    /// Bluetooth off, pairing rejected), so screens can offer the matching
    /// action next to the message.
    var connectionIssue: DashKitBleIssue? {
        guard case .error = connectionStatus else { return nil }
        return bleManager?.issue
    }

    /// Most recent state of the session, replayed to new subscribers so a view
    /// opened mid-session renders immediately.
    private(set) var latestDashState: DashState?

    /// Live per-view subscriptions. AsyncStream is single-consumer and dies
    /// with its consuming task, so every view gets its own stream and the pump
    /// fans out to all of them (the Android equivalent is a shared Flow).
    @ObservationIgnored
    private var dashSubscribers: [UUID: AsyncStream<DashState>.Continuation] = [:]

    /// Live BLE manager while a DashKit session is active. Views use it to
    /// send control commands and the settings screen for firmware/OTA access.
    private(set) var bleManager: DashKitBleManager?

    private(set) var firmwareUpdateManager: FirmwareUpdateManager?

    /// Source of the current (or last) session; stays set after a DashKit
    /// error so foregrounding retries the same source, like Android.
    private(set) var activeSourceType: DataSourceType?

    private var dataSource: (any IDataSource)?
    private var connectTask: Task<Void, Never>?
    private var startupDiscoveryStarted = false

    // MARK: - Home Assistant webhooks

    private(set) var haHooks: [HomeAssistantWebhooks.Hook] = HomeAssistantWebhooks.list()

    /// Result of the last webhook call, shown briefly.
    private(set) var haMessage: String?
    @ObservationIgnored private var haMessageTask: Task<Void, Never>?

    func reloadHaWebhooks() {
        haHooks = HomeAssistantWebhooks.list()
    }

    func addHaWebhook(label: String, url: String) -> Bool {
        let ok = HomeAssistantWebhooks.add(label: label, url: url) != nil
        reloadHaWebhooks()
        return ok
    }

    func updateHaWebhook(id: String, label: String, url: String) -> Bool {
        let ok = HomeAssistantWebhooks.update(id: id, label: label, url: url)
        reloadHaWebhooks()
        return ok
    }

    /// Deletes a webhook and every tap bound to it.
    func deleteHaWebhook(id: String) {
        HomeAssistantWebhooks.delete(id: id)
        reloadHaWebhooks()
        let controlId = HomeAssistantWebhooks.controlId(id)
        let raw = UserDefaults.standard.string(forKey: "finger_actions") ?? ""
        let kept = MultiTouchSection.parseFingerActions(raw).filter { $0.controlId != controlId }
        UserDefaults.standard.set(MultiTouchSection.serializeFingerActions(kept), forKey: "finger_actions")
    }

    func showHaResult(_ result: HomeAssistantWebhooks.Result) {
        haMessage = result.message
        haMessageTask?.cancel()
        haMessageTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(2.5))
            guard !Task.isCancelled else { return }
            self?.haMessage = nil
        }
    }

    private func haHookId(forFingers fingers: Int) -> String? {
        let raw = UserDefaults.standard.string(forKey: "finger_actions") ?? ""
        let binding = MultiTouchSection.parseFingerActions(raw).first { $0.fingerCount == fingers }
        return HomeAssistantWebhooks.hookId(of: binding?.controlId)
    }

    /// Returns a stream of `DashState` updates for one view. Each caller gets
    /// an independent stream, so one view leaving (its task being cancelled)
    /// tears down only its own subscription — not the pipeline feeding the
    /// other views. Subscriptions survive reconnects; the stream ends when the
    /// consuming task is cancelled.
    func dashStateStream() -> AsyncStream<DashState> {
        AsyncStream(bufferingPolicy: .bufferingNewest(1)) { continuation in
            let id = UUID()
            dashSubscribers[id] = continuation
            if let latest = latestDashState {
                continuation.yield(latest)
            }
            continuation.onTermination = { [weak self] _ in
                Task { @MainActor in
                    self?.dashSubscribers.removeValue(forKey: id)
                }
            }
        }
    }

    /// True when a new connection may start (mirrors Android: connect is
    /// allowed from Disconnected and Error).
    private var canStartConnection: Bool {
        switch connectionStatus {
        case .disconnected, .error: return true
        case .connecting, .connected: return false
        }
    }

    // MARK: - Startup discovery / warm launch

    /// Launch routing. Until onboarding is completed it is shown without
    /// touching Bluetooth: its pairing page explains why Bluetooth is needed
    /// and its "Pair device" CTA starts the first connection, which is when
    /// iOS asks for access. After that, a nearby DashKit is auto-connected
    /// with a brief scan (port of the Android startup discovery).
    func startupAutoConnect() {
        guard !startupDiscoveryStarted else { return }
        startupDiscoveryStarted = true
        guard connectionStatus == .disconnected else { return }

        guard UserDefaults.standard.bool(forKey: Self.onboardingCompletedKey) else {
            onboardingRequested = true
            return
        }
        // Creating a CBCentralManager shows the Bluetooth prompt, so only scan
        // once access was given. Reading the authorization does not prompt.
        guard CBManager.authorization == .allowedAlways else { return }

        Task { @MainActor [weak self] in
            let found = await DashKitStartupScanner().scan(timeout: 3)
            guard let self, found, self.canStartConnection, self.dataSource == nil else { return }
            self.connectDashKit()
        }
    }

    /// Called when the app returns to the foreground. Keeps a healthy DashKit
    /// link (a teardown + rescan would drop it), revives a dead DashKit
    /// session, and otherwise re-runs startup discovery in case the app was
    /// opened away from the car before.
    func onAppForegrounded() {
        switch activeSourceType {
        case .dashkit:
            if let manager = bleManager,
               manager.connectionState == .connected || manager.connectionState == .connecting {
                return
            }
            disconnect()
            connectDashKit()
        case .websocket, .demo:
            // User-initiated on iOS; leave them alone.
            return
        case nil:
            guard connectionStatus == .disconnected else { return }
            startupDiscoveryStarted = false
            startupAutoConnect()
        }
    }

    // MARK: - DashKit

    func connectDashKit() {
        guard canStartConnection else { return }
        // Drop the remnants of a failed or dropped session (an error, or the
        // pairing-window drop), which keep their manager and data source.
        if dataSource != nil { disconnect() }
        connectionStatus = .connecting
        activeSourceType = .dashkit

        let manager = DashKitBleManager()
        controls.parkSignal = manager.parkSignal
        bleManager = manager
        let updateManager = FirmwareUpdateManager(manager: manager)
        firmwareUpdateManager = updateManager
        // Read the firmware version on every connect for feature checks,
        // not only when DashKit settings open.
        updateManager.start()
        manager.onStateChange = { [weak self] state in
            guard let self, self.bleManager === manager else { return }
            // Reflect BLE drops, retries, and errors in the UI status, but keep
            // waiting for the first CAN frame before flipping to `.connected`
            // (mirrors Android).
            switch state {
            case .connecting, .disconnected, .error:
                controls.regenLimit = VehicleControl.regenLimitDefault
                controls.regenLimitSelectable = false
                FirmwareFeatures.shared.regenSetOpcode = nil
                controls.carInGear = false
                if self.connectionStatus != state {
                    self.connectionStatus = state
                }
            case .connected:
                break
            }
        }

        let ds = DisplaySettings.carModel == .teslaJuniper
            ? DashKitDataSource(manager: manager, vehicleType: "tesla_juniper", dbcResource: "new_gen_juniper")
            : DashKitDataSource(manager: manager)
        dataSource = ds
        ds.connect(address: "")
        startStreaming(ds, resyncDashKit: true)
    }

    /// Reapplies the saved automation settings and multi-finger bindings on
    /// connection, including edits made while disconnected.
    func resyncDashKitAutomations() {
        guard let manager = bleManager else { return }
        let raw = UserDefaults.standard.string(forKey: "finger_actions") ?? ""
        let actions = MultiTouchSection.parseFingerActions(raw)
        let byCount = Dictionary(uniqueKeysWithValues: actions.map { ($0.fingerCount, $0.controlId) })
        for fingers in 3...5 {
            if byCount[fingers] == regenLimitCycleControlId { continue } // syncRegenBindings waits for support.
            let actionValue = byCount[fingers].flatMap { controlById($0)?.gestureValue }
                ?? VehicleControl.gestureActionNone
            VehicleControl.sendFingerAction(manager, fingers: fingers, actionValue: actionValue)
        }
        let wiperOff = UserDefaults.standard.bool(forKey: "wiper_off_automation")
        VehicleControl.sendWiperOff(manager, enabled: wiperOff)
        let touchAutoHighBeamEnabled = UserDefaults.standard.bool(forKey: "auto_high_beam_hold_automation")
        VehicleControl.sendTouchAutoHighBeamEnable(manager, enabled: touchAutoHighBeamEnabled)
        let signalOff = UserDefaults.standard.bool(forKey: "signal_off_automation")
        VehicleControl.sendSignalOff(manager, enabled: signalOff)
        let climateKeep = UserDefaults.standard.bool(forKey: "climate_keep_automation")
        VehicleControl.sendClimateKeep(manager, enabled: climateKeep)
        let climateKeepMinutes = UserDefaults.standard.integer(forKey: "climate_keep_minutes")
        VehicleControl.sendClimateKeepDuration(manager, minutes: climateKeepMinutes > 0 ? climateKeepMinutes : 5)
        let sportKickdown = UserDefaults.standard.bool(forKey: "sport_kickdown_automation")
        VehicleControl.sendSportKickdown(manager, enabled: sportKickdown)
        let sportKickdownPercent = UserDefaults.standard.integer(forKey: "sport_kickdown_percent")
        VehicleControl.sendSportKickdownThreshold(manager, percent: sportKickdownPercent > 0 ? sportKickdownPercent : 80)
        let defaults = UserDefaults.standard
        VehicleControl.sendAcSwingSide(manager, side: defaults.integer(forKey: "ac_swing_side"))
        VehicleControl.sendAcSwingIntensity(manager, intensity: defaults.object(forKey: "ac_swing_intensity") as? Int ?? 2)
        // The regen limit is not resent on purpose: a stale limit must never
        // be applied again automatically.
    }

    func syncRegenBindings() {
        guard let manager = bleManager, connectionStatus == .connected,
              FirmwareFeatures.shared.supports(.regenLimit) else { return }
        let raw = UserDefaults.standard.string(forKey: "finger_actions") ?? ""
        for action in MultiTouchSection.parseFingerActions(raw) where action.controlId == regenLimitCycleControlId {
            VehicleControl.sendFingerAction(manager, fingers: action.fingerCount, actionValue: VehicleControl.gestureRegenCycle)
        }
    }

    /// Sends a regen limit (percent, or `VehicleControl.regenLimitDefault`)
    /// and shows it as selected if the write went out. The value lives in
    /// `ControlsState.regenLimit`, which the cycle control also moves. It is
    /// not persisted and never resent: the firmware drops the limit on its
    /// own (in P, on reboot).
    func setRegenLimit(_ percent: Int) {
        guard controls.regenLimitAvailable else { return }
        let sent = bleManager.map { VehicleControl.sendRegenLimit($0, percent: percent) }
            ?? controls.demoMode
        if sent {
            controls.regenLimit = percent
        }
    }

    // MARK: - Demo mode

    func connectDemo() {
        guard canStartConnection else { return }
        if case .error = connectionStatus { disconnect() }  // drop failed-session remnants
        connectionStatus = .connecting
        activeSourceType = .demo
        controls.demoMode = true

        let ds = DemoDataSource()
        dataSource = ds
        ds.connect(address: "")
        startStreaming(ds, resyncDashKit: false)
    }

    /// The DBC/mapper is picked when a session starts, so restart a live one.
    func carModelChanged() {
        switch activeSourceType {
        case .dashkit:
            disconnect()
            connectDashKit()
        case .websocket, .demo, nil:
            return
        }
    }

    func disconnect() {
        connectTask?.cancel()
        connectTask = nil
        dataSource?.disconnect()
        dataSource = nil
        firmwareUpdateManager?.dispose()
        firmwareUpdateManager = nil
        bleManager?.onStateChange = nil
        bleManager?.disconnect()
        bleManager = nil
        controls.parkSignal = nil
        activeSourceType = nil
        latestDashState = nil
        controls.regenLimit = VehicleControl.regenLimitDefault
        controls.regenLimitSelectable = false
        if controls === ControlsState.shared { FirmwareFeatures.shared.regenSetOpcode = nil }
        controls.carInGear = false
        controls.demoMode = false
        connectionStatus = .disconnected
    }

    // MARK: - Private

    /// Consumes the data source's `CarState` stream, republishes it as
    /// `DashState` to every subscribed view, and flips to `.connected` on the
    /// first message. Subscribers are not finished when a session ends — a
    /// reconnect's pump simply resumes feeding them.
    private func startStreaming(_ ds: any IDataSource, resyncDashKit: Bool) {
        connectTask = Task { @MainActor [weak self] in
            guard let self else { return }
            UIDevice.current.isBatteryMonitoringEnabled = true
            var lastGestureSeq: Int?
            var lastFiredAt: TimeInterval = 0
            var lastGear: Float?
            for await carState in ds.incomingMessages {
                if resyncDashKit {
                    let seq = carState.gestureSeq
                    let previous = lastGestureSeq
                    lastGestureSeq = seq
                    let fingers = carState.gestureFingers
                    // nil previous: the first value is not a tap
                    if let previous, seq != previous, let hookId = self.haHookId(forFingers: fingers) {
                        // Same 1.5 s lockout as the firmware.
                        let now = ProcessInfo.processInfo.systemUptime
                        if now - lastFiredAt >= 1.5 {
                            lastFiredAt = now
                            Task { @MainActor [weak self] in
                                let result = await HomeAssistantWebhooks.fire(id: hookId, fingers: fingers)
                                self?.showHaResult(result)
                            }
                        }
                    }
                }
                // The firmware drops the regen limit when the car shifts into
                // P (DI_gear 1), so the app shows the car default from then on.
                if carState.gear == 1 && lastGear != 1 {
                    controls.regenLimit = VehicleControl.regenLimitDefault
                }
                lastGear = carState.gear
                // Other values (0 invalid, 7 not available) keep the last state.
                if (1...4).contains(carState.gear) {
                    let inGear = carState.gear != 1
                    if controls.carInGear != inGear {
                        controls.carInGear = inGear
                    }
                }
                if self.connectionStatus != .connected &&
                    (!resyncDashKit || self.bleManager?.connectionState == .connected) {
                    self.connectionStatus = .connected
                    // The GATT services are discovered by the time the first
                    // CAN frame arrives.
                    if resyncDashKit {
                        self.resyncDashKitAutomations()
                    }
                }
                let settings = DisplaySettingsState.fromUserDefaults()
                let converted = settings.useImperial ? carState.toImperial() : carState
                let batteryLevel = UIDevice.current.batteryLevel
                let state = DashState(
                    carState: converted,
                    displaySettings: settings,
                    phoneBattery: batteryLevel >= 0 ? Int(batteryLevel * 100) : -1,
                    currentTime: Int64(Date().timeIntervalSince1970 * 1000),
                    dataSourceType: self.activeSourceType
                )
                self.latestDashState = state
                for continuation in self.dashSubscribers.values {
                    continuation.yield(state)
                }
            }
        }
    }
}
