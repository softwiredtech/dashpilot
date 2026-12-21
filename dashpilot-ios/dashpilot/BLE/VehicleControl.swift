import Foundation
import CoreBluetooth

/// Sends high-level Tesla vehicle-control commands to the DashKit over BLE.
///
/// The firmware exposes a control characteristic (CADA0004) that accepts a
/// small [opcode][value_lo][value_hi] packet and bit-packs the matching Tesla
/// DBC signal into a CAN frame. Opcodes mirror `vehicle_control.h` in the
/// firmware and `VehicleControl.kt` in the Android app.
enum VehicleControl {

    // --- UI_vehicleControl (0x273) ---
    static let cmdClosure = 0x02  // UI_remoteClosureRequest: 1=REAR_TRUNK 2=FRONT_TRUNK
    static let closureRearTrunk = 1
    static let closureFrontTrunk = 2

    static let cmdMirrorFold = 0x04  // UI_mirrorFoldRequest: 1=RETRACT(fold) 2=PRESENT(unfold)
    static let mirrorFold = 1
    static let mirrorUnfold = 2

    // --- UI_vehicleControl2 (0x3B3) ---
    static let cmdGlovebox = 0x0F              // 1=open (UI_gloveboxRequest)

    // --- Battery preheat (firmware fakes UI_tripPlanning 0x082) ---
    static let cmdBatteryPreheat = 0x35        // 1=start injecting preheat, 0=stop

    // --- UI_chargeRequest (0x333) ---
    static let cmdChargePortOpen = 0x0D   // 1=open
    static let cmdChargePortClose = 0x0E  // 1=close

    // --- Infotainment multi-finger tap binding ---
    // Tells the firmware which action to run when it sees an N-finger tap on
    // UI_status2.UI_activeTouchPoints. The value packs the finger count (3..5)
    // in the high byte and the action code in the low byte. Action codes are
    // the gestureValue each control carries in VehicleControls.swift (the
    // source of truth); 0 means "unbound".
    static let cmdMultiFingerAction = 0x40
    static let gestureActionNone = 0
    static let gestureRegenCycle = 14

    // --- Auto wiper-off automation toggle ---
    // Arms/disarms the firmware's auto wiper-off automation. 1=enable,
    // 0=disable. The firmware persists it in NVS (wiper_off module).
    static let cmdWiperOffEnable = 0x41
    // Turn signal off when shifting into Park (firmware signal_off module, persisted in NVS).
    static let cmdSignalOffEnable = 0x53

    // --- Enter BLE pairing mode ---
    // Opens a window on the firmware during which one new (not-yet-paired)
    // device may pair. Only an already-paired phone can send it (the control
    // char requires an encrypted link). Value is ignored by the firmware.
    static let cmdEnterPairing = 0x42

    // --- Rear AC fan toggle (UI_hvacRequest 0x2F3) ---
    // The firmware reads the live UI_hvacReqSecondRowState and flips it
    // OFF <-> HIGH, so this is a single momentary command (value ignored).
    static let cmdRearFanToggle = 0x43

    // --- Reboot the DashKit ---
    // Restarts the ESP32 (esp_restart). Value is ignored by the firmware.
    static let cmdReboot = 0x44

    // --- Keepalive ping ---
    // Sent every ~15 s while connected and foregrounded; after the first ping
    // the firmware drops the link after 60 s of silence. Value is ignored.
    static let cmdPing = 0x45

    // --- Keep climate on after leaving the car (UI_hvacRequest 0x2F3) ---
    // Arms/disarms the firmware's climate-keep automation. 1=enable,
    // 0=disable. The firmware persists it in NVS (climate_keep module).
    static let cmdClimateKeepEnable = 0x46

    // --- Climate-keep duration ---
    // Minutes the climate-keep automation runs after the driver leaves.
    // The firmware clamps to 1..60 and persists it in NVS.
    static let cmdClimateKeepDuration = 0x47

    // --- Mirror auto-dip on reverse toggle (UI_vehicleControl 0x273) ---
    // The firmware flips the live UI_mirrorDipOnReverse bit. Only acts while the
    // car is in reverse; the override drops when it leaves reverse. Value ignored.
    static let cmdMirrorDipToggle = 0x48

    // --- Sport kick-down (UI_powertrainControl 0x334) ---
    // 1=enable, 0=disable. Persisted in NVS by the firmware.
    static let cmdSportKickdownEnable = 0x49
    // Trigger pedal percent, clamped to 10..95. Persisted in NVS by the firmware.
    static let cmdSportKickdownThreshold = 0x4A

    // --- AC swing (UI_ventPanelControlRequest 0x253) ---
    // 0=driver, 1=passenger, 2=both
    static let cmdAcSwingSide = 0x4C
    // 0=low, 1=medium, 2=full
    static let cmdAcSwingIntensity = 0x4D
    static let cmdAcSwingToggle = 0x4E

    // --- Door unlatch (VCSEC_requests 0x1F9); value = door index ---
    // Momentary latch release like the Tesla app's "Unlatch Door". The
    // firmware refuses it while the car is in R/N/D.
    static let cmdDoorUnlatch = 0x50
    static let doorFrontLeft = 0
    static let doorFrontRight = 1
    static let doorRearLeft = 2
    static let doorRearRight = 3

    // 1=enable, 0=disable. Persisted in NVS by the firmware.
    static let cmdTouchAutoHighBeamEnable = 0x51

    // --- Regen limit ---
    // Value 0..100 = regen limit in percent (0 = regen off). Any value above
    // 100 clears the override (car default). Not persisted. The firmware
    // reports the limit in the CAN stream (status bus 0xDA, id 0x7DA) at each
    // change and every second. It resets the limit in P, when the drive
    // inverter goes silent, and on reboot. It only acts in R/N/D.
    static let cmdRegenLimitSet = 0x56
    // Steps 0 -> 25 -> 50 -> 75 -> car default. Value ignored.
    static let cmdRegenLimitCycle = 0x55
    static let regenLimitDefault = 0xFF
    /// The steps of `cmdRegenLimitCycle`, in firmware order.
    static let regenLimitSteps = [0, 25, 50, 75, regenLimitDefault]

    /// The limit that the firmware applies after one cycle command. Same rule
    /// as cycle_limit() in the firmware: from the car default, go to 0. Else go
    /// to the first step above the current limit, or to the car default.
    static func nextRegenLimit(after current: Int) -> Int {
        if current > 100 { return 0 }
        return regenLimitSteps.first { (1...100).contains($0) && $0 > current } ?? regenLimitDefault
    }

    /// Bind (or clear, with actionValue 0) an N-finger tap to a control action.
    @discardableResult
    static func sendFingerAction(_ manager: DashKitBleManager, fingers: Int, actionValue: Int) -> Bool {
        if actionValue == gestureRegenCycle && !FirmwareFeatures.shared.supports(.regenLimit) { return false }
        return send(manager, opcode: cmdMultiFingerAction, value: (fingers << 8) | (actionValue & 0xFF))
    }

    /// Enable or disable the firmware's auto wiper-off automation.
    @discardableResult
    static func sendWiperOff(_ manager: DashKitBleManager, enabled: Bool) -> Bool {
        send(manager, opcode: cmdWiperOffEnable, value: enabled ? 1 : 0)
    }

    /// Enable or disable the firmware's touch-to-re-enable auto high beams automation.
    @discardableResult
    static func sendTouchAutoHighBeamEnable(_ manager: DashKitBleManager, enabled: Bool) -> Bool {
        send(manager, opcode: cmdTouchAutoHighBeamEnable, value: enabled ? 1 : 0)
    }

    /// Enable or disable the firmware's turn-signal-off-in-Park automation.
    @discardableResult
    static func sendSignalOff(_ manager: DashKitBleManager, enabled: Bool) -> Bool {
        send(manager, opcode: cmdSignalOffEnable, value: enabled ? 1 : 0)
    }

    /// Ask the DashKit to open a pairing window for one new device.
    @discardableResult
    static func sendEnterPairing(_ manager: DashKitBleManager) -> Bool {
        let ok = send(manager, opcode: cmdEnterPairing, value: 1)
        // DashKit drops this phone to free its single connection slot for the
        // new device; tell the manager so it doesn't auto-reconnect and steal
        // the slot back during the window.
        if ok { manager.expectPairingWindowDrop() }
        return ok
    }

    /// Toggle the rear AC fan (firmware flips OFF <-> HIGH; value ignored).
    @discardableResult
    static func sendRearFanToggle(_ manager: DashKitBleManager, onRefused: @escaping () -> Void) -> Bool {
        send(manager, opcode: cmdRearFanToggle, value: 1, onRefused: onRefused)
    }

    /// Toggle mirror auto-dip while in reverse (no-op outside reverse; value ignored).
    @discardableResult
    static func sendMirrorDipToggle(_ manager: DashKitBleManager, onRefused: @escaping () -> Void) -> Bool {
        send(manager, opcode: cmdMirrorDipToggle, value: 1, onRefused: onRefused)
    }

    /// Ask the DashKit to reboot (firmware calls esp_restart; value ignored).
    @discardableResult
    static func sendReboot(_ manager: DashKitBleManager) -> Bool {
        send(manager, opcode: cmdReboot, value: 1)
    }

    /// Keepalive ping so the firmware knows this app is still alive.
    @discardableResult
    static func sendPing(_ manager: DashKitBleManager) -> Bool {
        send(manager, opcode: cmdPing, value: 1)
    }

    /// Enable or disable the firmware's keep-climate-on automation.
    @discardableResult
    static func sendClimateKeep(_ manager: DashKitBleManager, enabled: Bool) -> Bool {
        send(manager, opcode: cmdClimateKeepEnable, value: enabled ? 1 : 0)
    }

    /// Set how many minutes the keep-climate-on automation runs.
    @discardableResult
    static func sendClimateKeepDuration(_ manager: DashKitBleManager, minutes: Int) -> Bool {
        send(manager, opcode: cmdClimateKeepDuration, value: minutes)
    }

    @discardableResult
    static func sendSportKickdown(_ manager: DashKitBleManager, enabled: Bool) -> Bool {
        send(manager, opcode: cmdSportKickdownEnable, value: enabled ? 1 : 0)
    }

    @discardableResult
    static func sendSportKickdownThreshold(_ manager: DashKitBleManager, percent: Int) -> Bool {
        send(manager, opcode: cmdSportKickdownThreshold, value: percent)
    }

    /// Pop one door latch (firmware only acts outside R/N/D).
    @discardableResult
    static func sendDoorUnlatch(_ manager: DashKitBleManager, door: Int, onRefused: @escaping () -> Void) -> Bool {
        send(manager, opcode: cmdDoorUnlatch, value: door, onRefused: onRefused)
    }

    /// Set the regen limit in percent, or `regenLimitDefault` for the car default.
    @discardableResult
    static func sendRegenLimit(_ manager: DashKitBleManager, percent: Int) -> Bool {
        send(manager, opcode: cmdRegenLimitSet, value: percent)
    }

    /// Step the regen limit: 0 -> 25 -> 50 -> 75 -> car default (value ignored).
    @discardableResult
    static func sendRegenLimitCycle(_ manager: DashKitBleManager, onRefused: @escaping () -> Void) -> Bool {
        send(manager, opcode: cmdRegenLimitCycle, value: 0, onRefused: onRefused)
    }

    @discardableResult
    static func sendAcSwingToggle(_ manager: DashKitBleManager, onRefused: @escaping () -> Void) -> Bool {
        send(manager, opcode: cmdAcSwingToggle, value: 0, onRefused: onRefused)
    }

    @discardableResult
    static func sendAcSwingSide(_ manager: DashKitBleManager, side: Int) -> Bool {
        send(manager, opcode: cmdAcSwingSide, value: side)
    }

    @discardableResult
    static func sendAcSwingIntensity(_ manager: DashKitBleManager, intensity: Int) -> Bool {
        send(manager, opcode: cmdAcSwingIntensity, value: intensity)
    }

    /// Write a control command to the DashKit. Returns true if the write was
    /// dispatched (not necessarily acknowledged). No-op returning false when
    /// the link is down or the control characteristic is unavailable.
    @discardableResult
    static func send(_ manager: DashKitBleManager, opcode: Int, value: Int, onRefused: (() -> Void)? = nil) -> Bool {
        print("[VehicleControl] sending control 0x\(String(opcode, radix: 16)) value=\(value & 0xFFFF)")
        return manager.writeControl(payload(opcode: opcode, value: value),
                                    requiresPark: opcode == cmdClosure || opcode == cmdDoorUnlatch,
                                    onRefused: onRefused)
    }

    static func payload(opcode: Int, value: Int) -> Data {
        let v = value & 0xFFFF
        return Data([
            UInt8(opcode & 0xFF),
            UInt8(v & 0xFF),
            UInt8((v >> 8) & 0xFF)
        ])
    }
}
