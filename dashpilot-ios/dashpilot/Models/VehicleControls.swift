import SwiftUI
import Observation

/// Session-scoped toggle state for controls the firmware exposes as separate
/// on/off (or open/close) opcodes — there is no readback from the car, so this
/// is shared in-memory between the Controls and Home screens and reset per run.
///
/// Ported from Android `ControlsState` (VehicleControls.kt). No persistence.
@Observable
final class ControlsState {
    static let shared = ControlsState()

    var preheatOn = false
    var chargePortOpen = false
    var mirrorsFolded = false
    /// Cosmetic only: whether our rear-fan override is active.
    var rearFanOn = false
    /// The regen limit that the firmware applies. The firmware reports it in
    /// the CAN stream (status id 0x7DA), and that report wins. Until it comes,
    /// the percentage row and the cycle control set it at once, and the app
    /// resets it on a link drop and when the car shifts into P.
    var regenLimit = VehicleControl.regenLimitDefault
    /// False while the car's drive system is asleep: the firmware then refuses
    /// a regen limit. Wait for a compatible status frame.
    var regenLimitSelectable = false
    /// True while the car is in R, N or D.
    var carInGear = false
    /// The regen limit works only while the car drives, so the app offers it
    /// only in gear. The firmware flag covers a car that stopped sending data.
    /// Older firmware does not have the command.
    var regenLimitAvailable: Bool {
        carInGear && (demoMode || (regenLimitSelectable && FirmwareFeatures.shared.supports(.regenLimit)))
    }
    /// True while the demo data source runs. There is no DashKit then, so the
    /// regen controls change `regenLimit` without a BLE write.
    var demoMode = false

    init() {}
}

/// Categories change presentation only; command IDs and gesture codes stay stable.
enum ControlCategory: String, CaseIterable, Identifiable {
    case doors, storage, mirrors, climate, driving, batteryCharging

    var id: String { rawValue }
    var title: LocalizedStringKey {
        switch self {
        case .doors: return "Doors"
        case .storage: return "Storage"
        case .mirrors: return "Mirrors"
        case .climate: return "Climate"
        case .driving: return "Driving"
        case .batteryCharging: return "Battery & charging"
        }
    }
    var icon: String {
        switch self {
        case .doors: return "door.left.hand.open"
        case .storage: return "tray.fill"
        case .mirrors: return "arrow.left.arrow.right"
        case .climate: return "wind"
        case .driving: return "gauge.with.needle"
        case .batteryCharging: return "bolt.car.fill"
        }
    }
}

/// A single vehicle control definition. `label` and `active` are read lazily so
/// they reflect the latest `ControlsState` on each render.
///
/// `gestureValue` is the action code sent to the firmware when this control is
/// bound to a multi-finger infotainment gesture (must match
/// `multi_finger_action_t` in the firmware's multi_finger.h).
struct ControlAction: Identifiable {
    let id: String
    let category: ControlCategory
    /// SF Symbol name.
    let icon: String
    let label: () -> String
    let active: () -> Bool
    let gestureValue: Int
    /// Sends the command over BLE. Nil manager (e.g. testing without a
    /// DashKit) simulates: toggle state still flips, momentary actions no-op.
    let perform: (DashKitBleManager?) -> Void
    /// False keeps the control out of the Controls list. It stays available
    /// for multi-finger taps.
    var showInControls = true
    /// Button text when it differs from `label` (which the multi-finger menu
    /// uses), e.g. to show a live value.
    var displayLabel: (() -> String)? = nil
    /// False disables the button where it is pinned, e.g. outside of gear.
    var available: () -> Bool = { true }
}

/// The id of the regen limit cycle control. Pinning it puts the current limit
/// on the Drive screen.
let regenLimitCycleControlId = "regen_limit_cycle"

extension VehicleControl {
    /// "Off", a locale-formatted percentage, or "Default".
    static func regenLimitText(_ value: Int) -> String {
        switch value {
        case 0: return String(localized: "Off")
        case 1...100: return value.formatted(.percent)
        default: return String(localized: "Default")
        }
    }
}

/// Shared registry of vehicle controls used by both Controls and Home screens.
/// Ids, gestureValues and command opcodes match the Android app exactly.
let vehicleControls: [ControlAction] = [
    ControlAction(
        id: "battery_preheat",
        category: .batteryCharging,
        icon: "thermometer",
        label: { ControlsState.shared.preheatOn ? String(localized: "Battery Preheat: On") : String(localized: "Battery Preheat: Off") },
        active: { ControlsState.shared.preheatOn },
        gestureValue: 2,
        perform: { manager in
            let next = !ControlsState.shared.preheatOn
            if manager == nil ||
                VehicleControl.send(manager!, opcode: VehicleControl.cmdBatteryPreheat, value: next ? 1 : 0) {
                ControlsState.shared.preheatOn = next
            }
        }
    ),
    ControlAction(
        id: "frunk",
        category: .storage,
        icon: "car.fill",
        label: { String(localized: "Frunk") },
        active: { false },
        gestureValue: 4,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.send(manager, opcode: VehicleControl.cmdClosure, value: VehicleControl.closureFrontTrunk)
        }
    ),
    ControlAction(
        id: "trunk",
        category: .storage,
        icon: "shippingbox.fill",
        label: { String(localized: "Trunk") },
        active: { false },
        gestureValue: 5,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.send(manager, opcode: VehicleControl.cmdClosure, value: VehicleControl.closureRearTrunk)
        }
    ),
    ControlAction(
        id: "charge_port",
        category: .batteryCharging,
        icon: "bolt.car.fill",
        label: { ControlsState.shared.chargePortOpen ? String(localized: "Charge Port: Open") : String(localized: "Charge Port: Closed") },
        active: { ControlsState.shared.chargePortOpen },
        gestureValue: 6,
        perform: { manager in
            let opcode = ControlsState.shared.chargePortOpen
                ? VehicleControl.cmdChargePortClose
                : VehicleControl.cmdChargePortOpen
            if manager == nil || VehicleControl.send(manager!, opcode: opcode, value: 1) {
                ControlsState.shared.chargePortOpen.toggle()
            }
        }
    ),
    ControlAction(
        id: "mirror_fold",
        category: .mirrors,
        icon: "arrow.left.arrow.right",
        label: { ControlsState.shared.mirrorsFolded ? String(localized: "Mirrors: Folded") : String(localized: "Mirrors: Unfolded") },
        active: { ControlsState.shared.mirrorsFolded },
        gestureValue: 3,
        perform: { manager in
            let value = ControlsState.shared.mirrorsFolded
                ? VehicleControl.mirrorUnfold
                : VehicleControl.mirrorFold
            if manager == nil ||
                VehicleControl.send(manager!, opcode: VehicleControl.cmdMirrorFold, value: value) {
                ControlsState.shared.mirrorsFolded.toggle()
            }
        }
    ),
    ControlAction(
        id: "rear_fan",
        category: .climate,
        icon: "wind",
        label: { ControlsState.shared.rearFanOn ? String(localized: "Rear Fan: On") : String(localized: "Rear Fan: Off") },
        active: { ControlsState.shared.rearFanOn },
        gestureValue: 7,
        perform: { manager in
            if manager == nil || VehicleControl.sendRearFanToggle(manager!) {
                ControlsState.shared.rearFanOn.toggle()
            }
        }
    ),
    ControlAction(
        id: "ac_swing",
        category: .climate,
        icon: "arrow.left.and.right",
        label: { String(localized: "Toggle AC Swing") },
        active: { false },
        gestureValue: 9,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendAcSwingToggle(manager)
        }
    ),
    // Momentary: the firmware only acts in reverse and drops the override when
    // the car leaves reverse, so there is no stable on/off state to show.
    ControlAction(
        id: "mirror_dip",
        category: .mirrors,
        icon: "arrow.down.right",
        label: { String(localized: "Toggle Mirror Dip") },
        active: { false },
        gestureValue: 8,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendMirrorDipToggle(manager)
        }
    ),
    // Door unlatch: a momentary latch release per door, like the Tesla app's
    // "Unlatch Door". The firmware refuses it in R/N/D or while moving.
    ControlAction(
        id: "unlatch_front_left",
        category: .doors,
        icon: "door.left.hand.open",
        label: { String(localized: "Unlatch Driver Door") },
        active: { false },
        gestureValue: 10,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendDoorUnlatch(manager, door: VehicleControl.doorFrontLeft)
        }
    ),
    ControlAction(
        id: "unlatch_front_right",
        category: .doors,
        icon: "door.right.hand.open",
        label: { String(localized: "Unlatch Passenger Door") },
        active: { false },
        gestureValue: 11,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendDoorUnlatch(manager, door: VehicleControl.doorFrontRight)
        }
    ),
    ControlAction(
        id: "unlatch_rear_left",
        category: .doors,
        icon: "door.left.hand.open",
        label: { String(localized: "Unlatch Rear Left Door") },
        active: { false },
        gestureValue: 12,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendDoorUnlatch(manager, door: VehicleControl.doorRearLeft)
        }
    ),
    ControlAction(
        id: "unlatch_rear_right",
        category: .doors,
        icon: "door.right.hand.open",
        label: { String(localized: "Unlatch Rear Right Door") },
        active: { false },
        gestureValue: 13,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.sendDoorUnlatch(manager, door: VehicleControl.doorRearRight)
        }
    ),
    // Multi-finger tap only: the Controls list has the percentage row instead.
    // Steps the limit and moves ControlsState.regenLimit with the same rule, so
    // the percentage row shows the new step.
    ControlAction(
        id: regenLimitCycleControlId,
        category: .driving,
        icon: "bolt.badge.automatic",
        label: { String(localized: "Regen Limit (Cycle)") },
        // The firmware reports the limit, so this state is real.
        active: { ControlsState.shared.regenLimit <= 100 },
        gestureValue: VehicleControl.gestureRegenCycle,
        perform: { manager in
            let state = ControlsState.shared
            guard state.regenLimitAvailable else { return }
            let sent = manager.map { VehicleControl.sendRegenLimitCycle($0) } ?? state.demoMode
            if sent {
                state.regenLimit = VehicleControl.nextRegenLimit(after: state.regenLimit)
            }
        },
        showInControls: false,
        displayLabel: {
            String(localized: "Regen Limit: \(VehicleControl.regenLimitText(ControlsState.shared.regenLimit))")
        },
        available: { ControlsState.shared.regenLimitAvailable }
    ),
    // Glovebox is an electronic latch release: open only (closed by hand).
    ControlAction(
        id: "glovebox",
        category: .storage,
        icon: "tray.fill",
        label: { String(localized: "Open Glovebox") },
        active: { false },
        gestureValue: 1,
        perform: { manager in
            guard let manager else { return }
            VehicleControl.send(manager, opcode: VehicleControl.cmdGlovebox, value: 1)
        }
    )
]

/// Looks up a control by id, or nil if unknown.
func controlById(_ id: String) -> ControlAction? {
    vehicleControls.first { $0.id == id }
}

/// Reusable control button shared by the Controls and Home screens. Tap fires
/// `onTap`; long-press fires `onLongPress` (pin toggle). Shows a pin badge
/// when `pinned` and dims when not `enabled`.
struct ControlActionButton: View {
    let action: ControlAction
    let pinned: Bool
    let enabled: Bool
    let onTap: () -> Void
    let onLongPress: () -> Void

    init(
        action: ControlAction,
        pinned: Bool = false,
        enabled: Bool = true,
        onTap: @escaping () -> Void,
        onLongPress: @escaping () -> Void
    ) {
        self.action = action
        self.pinned = pinned
        self.enabled = enabled
        self.onTap = onTap
        self.onLongPress = onLongPress
    }

    var body: some View {
        ZStack {
            HStack(spacing: 12) {
                IconChip(
                    systemName: action.icon,
                    background: Color.white.opacity(action.active() ? 0.18 : 0.08)
                )
                Text(action.displayLabel?() ?? action.label())
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundColor(.white)
                    .lineLimit(1)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)

            if pinned {
                VStack {
                    HStack {
                        Spacer()
                        Image(systemName: "pin.fill")
                            .font(.system(size: 12))
                            .foregroundColor(.white)
                            .padding(.top, 6)
                            .padding(.trailing, 8)
                    }
                    Spacer()
                }
            }
        }
        .frame(maxWidth: .infinity)
        .frame(height: DashMetrics.buttonHeight)
        .background(action.active() ? Color.dashAccent : Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .opacity(enabled ? 1.0 : 0.5)
        .contentShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .onTapGesture {
            if enabled { onTap() }
        }
        // Long-press (pin toggle) stays available even when disabled so
        // pinning can be tested without a connection.
        .onLongPressGesture {
            onLongPress()
        }
    }
}
