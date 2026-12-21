import SwiftUI
import Observation
import UIKit
import CoreBluetooth

/// Session state shared by the Controls and Home screens, reset per run.
///
/// The app does not keep an on/off state for preheat, charge port, mirrors or
/// rear fan: neither the car nor DashKit reports it, and a guess can make the
/// next tap do the opposite. Those controls offer both actions (or a toggle).
///
/// Ported from Android `ControlsState` (VehicleControls.kt). No persistence.
@Observable
final class ControlsState {
    static let shared = ControlsState()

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
    /// Sends the command over BLE and gives feedback. Nil manager means no
    /// DashKit: the command is not sent and the error banner says so.
    var perform: (DashKitBleManager?) -> Void = runTappedChoice
    /// False keeps the control out of the Controls list. It stays available
    /// for multi-finger taps.
    var showInControls = true
    /// Button text when it differs from `label` (which the multi-finger menu
    /// uses), e.g. to show a live value.
    var displayLabel: (() -> String)? = nil
    /// False disables the button where it is pinned, e.g. outside of gear.
    var available: () -> Bool = { true }
    /// Two actions instead of one tap, e.g. Open and Close, for commands with
    /// separate opcodes whose result the app can't read back. The button
    /// shows both; `perform` then runs the one that was tapped.
    var choices: [ControlChoice] = []
    /// Set for closures that must not open while the car is in R, N or D.
    /// The button is disabled in gear and shows this reason.
    var inGearReason: String? = nil
    /// Asked before sending, for things the app can't close again.
    var confirmation: ControlConfirmation? = nil
}

/// One of the actions of a two-action control.
struct ControlChoice: Identifiable {
    var id: String { label }
    /// Short button text, e.g. "Open".
    let label: String
    /// The full action for VoiceOver, e.g. "Open Charge Port".
    let accessibilityLabel: String
    let perform: (DashKitBleManager?) -> Void
}

/// A confirmation dialog shown before a control sends its command.
struct ControlConfirmation {
    let title: String
    let message: String
    /// The destructive button, e.g. "Unlatch".
    let button: String
}

// The choice button records the tapped choice and then calls the screen's own
// tap handler, which runs `perform` with that screen's manager. So every screen
// keeps a single tap callback.
private var tappedChoice: ControlChoice?

private func runTappedChoice(_ manager: DashKitBleManager?) {
    let choice = tappedChoice
    tappedChoice = nil
    choice?.perform(manager)
}

/// Sends one user command and reports the result (haptic, error banner).
private func sendCommand(_ manager: DashKitBleManager?, _ send: (DashKitBleManager) -> Bool) {
    let sent = manager.map(send) ?? false
    CommandFeedback.shared.report(sent: sent, manager: manager)
}

/// Feedback for vehicle commands the user sends: one haptic per command, and
/// a short message when DashKit could not take it.
///
/// DashKit answers each control write: it fails the write for an unknown
/// opcode, a full command queue, or a phone that is not the active one. It
/// does not report a command that it accepts and then ignores (e.g. a door
/// unlatch in gear), so the app can't show those.
@Observable
final class CommandFeedback: DashKitGattListener {
    static let shared = CommandFeedback()

    /// The message for the last command that failed, nil when there is none.
    private(set) var errorMessage: String?

    @ObservationIgnored private var clearTask: Task<Void, Never>?
    /// When the last command was sent, while its write response is due.
    @ObservationIgnored private var sentAt: Date?
    @ObservationIgnored private weak var listenedManager: DashKitBleManager?

    private init() {}

    func report(sent: Bool, manager: DashKitBleManager?) {
        if sent {
            UIImpactFeedbackGenerator(style: .medium).impactOccurred()
            show(nil)
            if let manager, manager !== listenedManager {
                manager.addGattListener(self)
                listenedManager = manager
            }
            sentAt = Date()
        } else {
            UINotificationFeedbackGenerator().notificationOccurred(.error)
            show(String(localized: "Couldn't send. DashKit isn't connected."))
        }
    }

    // A failed write on the control characteristic soon after a command is
    // that command's answer. No second haptic: one per command.
    func onCharacteristicWrite(_ characteristic: CBCharacteristic, error: Error?) {
        guard characteristic.uuid == DashKitGatt.controlCharacteristic, error != nil else { return }
        DispatchQueue.main.async { [self] in
            guard let sentAt, Date().timeIntervalSince(sentAt) < 3 else { return }
            self.sentAt = nil
            show(String(localized: "DashKit didn't accept the command."))
        }
    }

    private func show(_ message: String?) {
        clearTask?.cancel()
        errorMessage = message
        guard let message else { return }
        AccessibilityNotification.Announcement(message).post()
        clearTask = Task { @MainActor [weak self] in
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled else { return }
            self?.errorMessage = nil
        }
    }
}

/// Shows the last command error, if any, as a short banner.
struct CommandErrorBanner: View {
    var body: some View {
        if let message = CommandFeedback.shared.errorMessage {
            HStack(spacing: 8) {
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundColor(.dashError)
                    .accessibilityHidden(true)
                Text(message)
                    .dashFont(14, weight: .semibold)
                    .foregroundColor(.white)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)
            .padding(.vertical, 12)
            .frame(maxWidth: .infinity)
            .background(Color.dashSurfaceSelected)
            .clipShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
            .accessibilityElement(children: .combine)
            .transition(.opacity)
        }
    }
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
    // Start and stop: the firmware keeps the preheat state but doesn't report
    // it. A multi-finger tap toggles it in the firmware.
    ControlAction(
        id: "battery_preheat",
        category: .batteryCharging,
        icon: "thermometer",
        label: { String(localized: "Battery Preheat On/Off") },
        active: { false },
        gestureValue: 2,
        displayLabel: { String(localized: "Battery Preheat") },
        choices: [
            ControlChoice(
                label: String(localized: "Start"),
                accessibilityLabel: String(localized: "Start Battery Preheat"),
                perform: { manager in
                    sendCommand(manager) { VehicleControl.send($0, opcode: VehicleControl.cmdBatteryPreheat, value: 1) }
                }
            ),
            ControlChoice(
                label: String(localized: "Stop"),
                accessibilityLabel: String(localized: "Stop Battery Preheat"),
                perform: { manager in
                    sendCommand(manager) { VehicleControl.send($0, opcode: VehicleControl.cmdBatteryPreheat, value: 0) }
                }
            )
        ]
    ),
    // The app can't close the frunk, so it asks first.
    ControlAction(
        id: "frunk",
        category: .storage,
        icon: "car.fill",
        label: { String(localized: "Frunk") },
        active: { false },
        gestureValue: 4,
        perform: { manager in
            sendCommand(manager) {
                VehicleControl.send($0, opcode: VehicleControl.cmdClosure, value: VehicleControl.closureFrontTrunk)
            }
        },
        inGearReason: String(localized: "Shift to P to open"),
        confirmation: ControlConfirmation(
            title: String(localized: "Open Frunk?"),
            message: String(localized: "DashPilot can't close the frunk again."),
            button: String(localized: "Open")
        )
    ),
    // No confirmation: the same request closes a power liftgate again.
    ControlAction(
        id: "trunk",
        category: .storage,
        icon: "shippingbox.fill",
        label: { String(localized: "Trunk") },
        active: { false },
        gestureValue: 5,
        perform: { manager in
            sendCommand(manager) {
                VehicleControl.send($0, opcode: VehicleControl.cmdClosure, value: VehicleControl.closureRearTrunk)
            }
        },
        inGearReason: String(localized: "Shift to P to open")
    ),
    // Open and close are separate opcodes and nothing reports the door, so
    // the button offers both. A multi-finger tap alternates in the firmware.
    ControlAction(
        id: "charge_port",
        category: .batteryCharging,
        icon: "bolt.car.fill",
        label: { String(localized: "Charge Port Open/Close") },
        active: { false },
        gestureValue: 6,
        displayLabel: { String(localized: "Charge Port") },
        choices: [
            ControlChoice(
                label: String(localized: "Open"),
                accessibilityLabel: String(localized: "Open Charge Port"),
                perform: { manager in
                    sendCommand(manager) { VehicleControl.send($0, opcode: VehicleControl.cmdChargePortOpen, value: 1) }
                }
            ),
            ControlChoice(
                label: String(localized: "Close"),
                accessibilityLabel: String(localized: "Close Charge Port"),
                perform: { manager in
                    sendCommand(manager) { VehicleControl.send($0, opcode: VehicleControl.cmdChargePortClose, value: 1) }
                }
            )
        ]
    ),
    // Fold and unfold are separate values; the app doesn't decode the mirror
    // state, so the button offers both.
    ControlAction(
        id: "mirror_fold",
        category: .mirrors,
        icon: "arrow.left.arrow.right",
        label: { String(localized: "Mirrors Fold/Unfold") },
        active: { false },
        gestureValue: 3,
        displayLabel: { String(localized: "Mirrors") },
        choices: [
            ControlChoice(
                label: String(localized: "Fold"),
                accessibilityLabel: String(localized: "Fold Mirrors"),
                perform: { manager in
                    sendCommand(manager) {
                        VehicleControl.send($0, opcode: VehicleControl.cmdMirrorFold, value: VehicleControl.mirrorFold)
                    }
                }
            ),
            ControlChoice(
                label: String(localized: "Unfold"),
                accessibilityLabel: String(localized: "Unfold Mirrors"),
                perform: { manager in
                    sendCommand(manager) {
                        VehicleControl.send($0, opcode: VehicleControl.cmdMirrorFold, value: VehicleControl.mirrorUnfold)
                    }
                }
            )
        ]
    ),
    // The firmware only has a toggle: it flips the car's live rear fan state.
    ControlAction(
        id: "rear_fan",
        category: .climate,
        icon: "wind",
        label: { String(localized: "Toggle Rear Fan") },
        active: { false },
        gestureValue: 7,
        perform: { manager in
            sendCommand(manager) { VehicleControl.sendRearFanToggle($0) }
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
            sendCommand(manager) { VehicleControl.sendAcSwingToggle($0) }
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
            sendCommand(manager) { VehicleControl.sendMirrorDipToggle($0) }
        }
    ),
    // Door unlatch: a momentary latch release per door, like the Tesla app's
    // "Unlatch Door". The firmware refuses it in R/N/D or while moving, and the
    // app can't close the door again, so it asks first.
    ControlAction(
        id: "unlatch_front_left",
        category: .doors,
        icon: "door.left.hand.open",
        label: { String(localized: "Unlatch Driver Door") },
        active: { false },
        gestureValue: 10,
        perform: { manager in
            sendCommand(manager) { VehicleControl.sendDoorUnlatch($0, door: VehicleControl.doorFrontLeft) }
        },
        inGearReason: String(localized: "Shift to P to unlatch"),
        confirmation: unlatchConfirmation(String(localized: "Unlatch Driver Door?"))
    ),
    ControlAction(
        id: "unlatch_front_right",
        category: .doors,
        icon: "door.right.hand.open",
        label: { String(localized: "Unlatch Passenger Door") },
        active: { false },
        gestureValue: 11,
        perform: { manager in
            sendCommand(manager) { VehicleControl.sendDoorUnlatch($0, door: VehicleControl.doorFrontRight) }
        },
        inGearReason: String(localized: "Shift to P to unlatch"),
        confirmation: unlatchConfirmation(String(localized: "Unlatch Passenger Door?"))
    ),
    ControlAction(
        id: "unlatch_rear_left",
        category: .doors,
        icon: "door.left.hand.open",
        label: { String(localized: "Unlatch Rear Left Door") },
        active: { false },
        gestureValue: 12,
        perform: { manager in
            sendCommand(manager) { VehicleControl.sendDoorUnlatch($0, door: VehicleControl.doorRearLeft) }
        },
        inGearReason: String(localized: "Shift to P to unlatch"),
        confirmation: unlatchConfirmation(String(localized: "Unlatch Rear Left Door?"))
    ),
    ControlAction(
        id: "unlatch_rear_right",
        category: .doors,
        icon: "door.right.hand.open",
        label: { String(localized: "Unlatch Rear Right Door") },
        active: { false },
        gestureValue: 13,
        perform: { manager in
            sendCommand(manager) { VehicleControl.sendDoorUnlatch($0, door: VehicleControl.doorRearRight) }
        },
        inGearReason: String(localized: "Shift to P to unlatch"),
        confirmation: unlatchConfirmation(String(localized: "Unlatch Rear Right Door?"))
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
            CommandFeedback.shared.report(sent: sent, manager: manager)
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
            sendCommand(manager) { VehicleControl.send($0, opcode: VehicleControl.cmdGlovebox, value: 1) }
        }
    )
]

private func unlatchConfirmation(_ title: String) -> ControlConfirmation {
    ControlConfirmation(
        title: title,
        message: String(localized: "The door opens, and DashPilot can't close it again."),
        button: String(localized: "Unlatch")
    )
}

/// Looks up a control by id, or nil if unknown.
func controlById(_ id: String) -> ControlAction? {
    vehicleControls.first { $0.id == id }
}

/// Reusable control button shared by the Controls and Home screens. Tap fires
/// `onTap`, after a confirmation if the control has one. `onTogglePin` adds a
/// "Pin to Drive" context menu (it stays available while disconnected, so
/// pinning can be set up without a DashKit). Shows a pin badge when `pinned`.
/// Disabled when not `enabled`, and for closures while the car is in gear.
struct ControlActionButton: View {
    let action: ControlAction
    let pinned: Bool
    let enabled: Bool
    let onTap: () -> Void
    let onTogglePin: (() -> Void)?

    @State private var confirming = false
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    /// Labels wrap to a second line, and further at accessibility text sizes.
    private var labelLineLimit: Int? { dynamicTypeSize.isAccessibilitySize ? nil : 2 }

    init(
        action: ControlAction,
        pinned: Bool = false,
        enabled: Bool = true,
        onTap: @escaping () -> Void,
        onTogglePin: (() -> Void)? = nil
    ) {
        self.action = action
        self.pinned = pinned
        self.enabled = enabled
        self.onTap = onTap
        self.onTogglePin = onTogglePin
    }

    /// Older call sites without a pin target. Their long press did nothing,
    /// so they can't pin.
    init(
        action: ControlAction,
        pinned: Bool = false,
        enabled: Bool = true,
        onTap: @escaping () -> Void,
        onLongPress: @escaping () -> Void
    ) {
        self.init(action: action, pinned: pinned, enabled: enabled, onTap: onTap, onTogglePin: nil)
    }

    private var blockedInGear: Bool {
        action.inGearReason != nil && ControlsState.shared.carInGear
    }

    private var isEnabled: Bool { enabled && !blockedInGear }

    private var title: String { action.displayLabel?() ?? action.label() }

    var body: some View {
        Group {
            if action.choices.isEmpty {
                singleButton
            } else {
                choiceButtons
            }
        }
        .overlay(alignment: .topTrailing) {
            if pinned {
                Image(systemName: "pin.fill")
                    .dashFont(12)
                    .foregroundColor(action.active() ? .dashOnAccent : .white)
                    .padding(.top, 6)
                    .padding(.trailing, 8)
                    // The button's accessibility value says "Pinned".
                    .accessibilityHidden(true)
                    .allowsHitTesting(false)
            }
        }
        .modifier(PinOnLongPress(onTogglePin: onTogglePin))
        .confirmationDialog(
            action.confirmation?.title ?? "",
            isPresented: $confirming,
            titleVisibility: .visible
        ) {
            if let confirmation = action.confirmation {
                Button(confirmation.button, role: .destructive) {
                    // The car may have shifted while the dialog was open.
                    if isEnabled { onTap() }
                }
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            if let message = action.confirmation?.message {
                Text(message)
            }
        }
    }

    private var singleButton: some View {
        let active = action.active()
        let foreground: Color = active ? .dashOnAccent : .white
        return Button {
            if action.confirmation != nil {
                confirming = true
            } else {
                onTap()
            }
        } label: {
            HStack(spacing: 12) {
                IconChip(
                    systemName: action.icon,
                    tint: foreground,
                    background: active ? Color.dashOnAccent.opacity(0.12) : Color.white.opacity(0.08)
                )
                .opacity(isEnabled ? 1.0 : 0.5)
                .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .dashFont(16, weight: .semibold)
                        .foregroundColor(foreground)
                        .lineLimit(labelLineLimit)
                        .opacity(isEnabled ? 1.0 : 0.5)
                    // Not dimmed: it explains why the button is off.
                    if blockedInGear, let reason = action.inGearReason {
                        Text(reason)
                            .dashFont(12)
                            .foregroundColor(.dashTextMuted)
                            .lineLimit(labelLineLimit)
                    }
                }
                Spacer(minLength: 0)
            }
            .padding(.horizontal, 16)
            // Grows past the 56 pt minimum when large text needs it.
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity)
            .frame(minHeight: DashMetrics.buttonHeight)
            .background(active ? Color.dashAccent : Color.dashSurface)
            .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
            .contentShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        }
        .buttonStyle(.plain)
        .disabled(!isEnabled)
        .modifier(PinAccessibility(pinned: pinned, onTogglePin: onTogglePin))
    }

    /// Title row plus one button per choice, each at least 44 pt tall.
    private var choiceButtons: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                IconChip(systemName: action.icon)
                    .accessibilityHidden(true)
                Text(title)
                    .dashFont(16, weight: .semibold)
                    .foregroundColor(.white)
                    .lineLimit(labelLineLimit)
                Spacer(minLength: 0)
            }
            .accessibilityElement(children: .combine)
            HStack(spacing: 8) {
                ForEach(action.choices) { choice in
                    Button {
                        tappedChoice = choice
                        onTap()
                    } label: {
                        Text(choice.label)
                            .dashFont(15, weight: .semibold)
                            .foregroundColor(.white)
                            .lineLimit(labelLineLimit)
                            .multilineTextAlignment(.center)
                            .padding(.vertical, 6)
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(Color.white.opacity(0.08))
                            .clipShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
                            .contentShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel(choice.accessibilityLabel)
                    .modifier(PinAccessibility(pinned: pinned, onTogglePin: onTogglePin))
                }
            }
            .disabled(!isEnabled)
            .opacity(isEnabled ? 1.0 : 0.5)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .accessibilityElement(children: .contain)
    }
}

/// A long press pins or unpins the control right away, with no menu in
/// between. It wins over the button under the finger, so that button doesn't
/// also fire, and it still works while the button is disabled.
private struct PinOnLongPress: ViewModifier {
    let onTogglePin: (() -> Void)?

    func body(content: Content) -> some View {
        if let onTogglePin {
            content.highPriorityGesture(LongPressGesture().onEnded { _ in onTogglePin() })
        } else {
            content
        }
    }
}

/// The pin state and the pin action for VoiceOver.
private struct PinAccessibility: ViewModifier {
    let pinned: Bool
    let onTogglePin: (() -> Void)?

    func body(content: Content) -> some View {
        content
            .accessibilityValue(pinned ? Text("Pinned") : Text(verbatim: ""))
            .accessibilityActions {
                if let onTogglePin {
                    if pinned {
                        Button("Unpin from Drive", action: onTogglePin)
                    } else {
                        Button("Pin to Drive", action: onTogglePin)
                    }
                }
            }
    }
}
