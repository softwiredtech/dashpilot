import SwiftUI

// Firmware MULTI_FINGER_MIN/MAX_FINGERS.
private let fingerCounts = 3...5

private let fingerActionsKey = "finger_actions"

/// A trigger row without an action yet. The firmware gets "none" for it, so a
/// new row arms nothing until the user picks an action.
let unassignedControlId = "none"

struct FingerAction: Identifiable, Equatable {
    let id = UUID()
    var fingerCount: Int
    var controlId: String
}

struct MultiTouchSection: View {
    @Environment(ConnectionViewModel.self) private var connectionVM

    @State private var fingerActions: [FingerAction] = []

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            SectionLabel("Multi-touch infotainment trigger")
            Spacer().frame(height: 4)
            Text("Bind 3-, 4-, or 5-finger infotainment taps to a control")
                .foregroundColor(.dashTextMuted)
                .dashFont(13)
                .padding(.leading, 4)
            if connectionVM.haHooks.isEmpty {
                Spacer().frame(height: 4)
                Text("Add Home Assistant webhooks in Controls to use them here.")
                    .foregroundColor(.dashTextSubtle)
                    .font(.system(size: 12))
                    .padding(.leading, 4)
            }
            Spacer().frame(height: 12)

            ForEach($fingerActions) { $action in
                FingerActionRow(
                    action: $action,
                    fingerOptions: fingerOptions(for: action),
                    haHooks: connectionVM.haHooks,
                    onRemove: { removeAction(action) }
                )
                if action.controlId == regenLimitCycleControlId,
                   let reason = FirmwareFeatures.shared.support(for: .regenLimit).unavailableReason {
                    Text(reason).foregroundColor(.dashTextMuted)
                }
                Spacer().frame(height: 12)
            }

            if let nextFree = firstFreeFingerCount() {
                AddTriggerButton {
                    addAction(fingerCount: nextFree)
                }
            }
        }
        .onAppear {
            connectionVM.reloadHaWebhooks()
            loadFingerActions()
        }
        .onChange(of: fingerActions) { oldValue, newValue in
            saveFingerActions()
            pushChangedBindings(from: oldValue, to: newValue)
        }
    }

    private func pushChangedBindings(from old: [FingerAction], to new: [FingerAction]) {
        guard let manager = connectionVM.bleManager else { return }
        let oldByCount = Dictionary(uniqueKeysWithValues: old.map { ($0.fingerCount, $0.controlId) })
        let newByCount = Dictionary(uniqueKeysWithValues: new.map { ($0.fingerCount, $0.controlId) })
        for fingers in fingerCounts {
            let oldId = oldByCount[fingers]
            let newId = newByCount[fingers]
            guard oldId != newId else { continue }
            let actionValue = newId.flatMap { controlById($0)?.gestureValue }
                ?? VehicleControl.gestureActionNone
            VehicleControl.sendFingerAction(manager, fingers: fingers, actionValue: actionValue)
        }
    }

    private func fingerOptions(for action: FingerAction) -> [Int] {
        let used = Set(fingerActions.map(\.fingerCount))
        return fingerCounts.filter { $0 == action.fingerCount || !used.contains($0) }
    }

    private func firstFreeFingerCount() -> Int? {
        let used = Set(fingerActions.map(\.fingerCount))
        return fingerCounts.first { !used.contains($0) }
    }

    private func addAction(fingerCount: Int) {
        fingerActions.append(FingerAction(fingerCount: fingerCount, controlId: unassignedControlId))
    }

    private func removeAction(_ action: FingerAction) {
        fingerActions.removeAll { $0.id == action.id }
    }

    private func loadFingerActions() {
        let raw = UserDefaults.standard.string(forKey: fingerActionsKey) ?? ""
        fingerActions = Self.parseFingerActions(raw)
    }

    private func saveFingerActions() {
        let raw = Self.serializeFingerActions(fingerActions)
        UserDefaults.standard.set(raw, forKey: fingerActionsKey)
    }

    static func parseFingerActions(_ raw: String) -> [FingerAction] {
        let hookControlIds = Set(HomeAssistantWebhooks.list().map { HomeAssistantWebhooks.controlId($0.id) })
        var seen = Set<Int>()
        var result: [FingerAction] = []
        for entry in raw.split(separator: ";") {
            let parts = entry.split(separator: "=", maxSplits: 1)
            guard parts.count == 2,
                  let fingers = Int(parts[0]),
                  fingerCounts.contains(fingers),
                  !seen.contains(fingers),
                  controlById(String(parts[1])) != nil || hookControlIds.contains(String(parts[1])) || parts[1] == unassignedControlId
            else { continue }
            seen.insert(fingers)
            result.append(FingerAction(fingerCount: fingers, controlId: String(parts[1])))
        }
        return result.sorted { $0.fingerCount < $1.fingerCount }
    }

    static func serializeFingerActions(_ actions: [FingerAction]) -> String {
        actions
            .sorted { $0.fingerCount < $1.fingerCount }
            .map { "\($0.fingerCount)=\($0.controlId)" }
            .joined(separator: ";")
    }
}

private struct FingerActionRow: View {
    @Binding var action: FingerAction
    let fingerOptions: [Int]
    let haHooks: [HomeAssistantWebhooks.Hook]
    let onRemove: () -> Void
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    private var actionOptions: [String] {
        vehicleControls.map(\.id) + haHooks.map { HomeAssistantWebhooks.controlId($0.id) }
    }

    private func actionLabel(_ controlId: String) -> String {
        if let hookId = HomeAssistantWebhooks.hookId(of: controlId) {
            let label = haHooks.first { $0.id == hookId }?.label ?? ""
            return label.isEmpty ? String(localized: "Home Assistant webhook") : String(localized: "Home Assistant: \(label)")
        }
        return controlById(controlId)?.label() ?? controlId
    }

    var body: some View {
        Group {
            // With accessibility text sizes one line can't hold it all, so the
            // action gets a line of its own.
            if dynamicTypeSize.isAccessibilitySize {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        fingerPicker
                        fingersText
                        Spacer(minLength: 0)
                        removeButton
                    }
                    actionText
                    actionPicker
                }
            } else {
                HStack(spacing: 6) {
                    fingerPicker
                    fingersText
                        .padding(.trailing, 4)
                    actionText
                    actionPicker
                        .frame(maxWidth: .infinity, alignment: .leading)
                    removeButton
                }
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .accessibilityElement(children: .contain)
    }

    private var fingerPicker: some View {
        DropdownPicker(
            name: "Fingers",
            selectedLabel: "\(action.fingerCount)",
            options: fingerOptions,
            optionLabel: { "\($0)" },
            onSelect: { action.fingerCount = $0 }
        )
    }

    // The pickers say what they set, so VoiceOver skips these two.
    private var fingersText: some View {
        Text("fingers")
            .foregroundColor(.dashTextMuted)
            .dashFont(14)
            .accessibilityHidden(true)
    }

    private var actionText: some View {
        Text("action:")
            .foregroundColor(.dashTextMuted)
            .dashFont(14)
            .accessibilityHidden(true)
    }

    private var actionPicker: some View {
        DropdownPicker(
            name: "Action",
            selectedLabel: action.controlId == unassignedControlId
                ? String(localized: "Choose action")
                : actionLabel(action.controlId),
            options: actionOptions,
            optionLabel: actionLabel,
            onSelect: { action.controlId = $0 },
            unavailableReason: { id in
                id == regenLimitCycleControlId ? FirmwareFeatures.shared.support(for: .regenLimit).unavailableReason : nil
            }
        )
    }

    private var removeButton: some View {
        Button(action: onRemove) {
            Image(systemName: "xmark")
                .dashFont(16, weight: .semibold)
                .foregroundColor(.dashTextMuted)
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .accessibilityLabel("Remove trigger")
    }
}

private struct DropdownPicker<T>: View {
    /// What the menu sets, for VoiceOver.
    let name: LocalizedStringKey
    let selectedLabel: String
    let options: [T]
    let optionLabel: (T) -> String
    let onSelect: (T) -> Void
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    var unavailableReason: (T) -> LocalizedStringKey? = { _ in nil }

    var body: some View {
        Menu {
            ForEach(options.indices, id: \.self) { index in
                let option = options[index]
                let reason = unavailableReason(option)
                Button { onSelect(option) } label: {
                    Text(optionLabel(option))
                    if let reason { Text(reason) }
                }
                .disabled(reason != nil)
            }
        } label: {
            HStack(spacing: 2) {
                Text(selectedLabel)
                    .foregroundColor(.white)
                    .dashFont(15)
                    .lineLimit(dynamicTypeSize.isAccessibilitySize ? 2 : 1)
                Image(systemName: "chevron.down")
                    .dashFont(11, weight: .semibold)
                    .foregroundColor(.dashTextMuted)
            }
            .padding(.leading, 12)
            .padding(.trailing, 8)
            .padding(.vertical, 10)
            .background(Color.dashBackground)
            .clipShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
            // The chip stays compact; the tap area is 44 pt tall.
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        // "Fingers, 3" and "Action, Trunk".
        .accessibilityLabel(Text(name))
        .accessibilityValue(Text(verbatim: selectedLabel))
    }
}

private struct AddTriggerButton: View {
    let onTap: () -> Void

    init(onTap: @escaping () -> Void) {
        self.onTap = onTap
    }

    var body: some View {
        Button(action: onTap) {
            HStack(spacing: 8) {
                Image(systemName: "plus")
                    .dashFont(18, weight: .semibold)
                    .foregroundColor(.dashAccent)
                    .accessibilityHidden(true)
                Text("Add trigger")
                    .foregroundColor(.dashAccent)
                    .dashFont(15, weight: .semibold)
            }
            .padding(.horizontal, 4)
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
    }
}
