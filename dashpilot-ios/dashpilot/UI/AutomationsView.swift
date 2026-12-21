import SwiftUI

// Firmware clamp.
let climateKeepMinuteRange = 1...60

// Firmware clamp.
private let sportKickdownPercentOptions = Array(stride(from: 10, through: 95, by: 5))

struct AutomationsView: View {
    var isRoot = false
    @Environment(ConnectionViewModel.self) private var connectionVM

    @AppStorage("wiper_off_automation") private var wiperOff: Bool = false
    @AppStorage("auto_high_beam_hold_automation") private var touchAutoHighBeamEnabled: Bool = false
    @AppStorage("signal_off_automation") private var signalOff: Bool = false
    @AppStorage("climate_keep_automation") private var climateKeep: Bool = false
    @AppStorage("climate_keep_minutes") private var climateKeepMinutes: Int = 5
    @AppStorage("sport_kickdown_automation") private var sportKickdown: Bool = false
    @AppStorage("sport_kickdown_percent") private var sportKickdownPercent: Int = 80
    @State private var minutesPushTask: Task<Void, Never>?
    @State private var minutesWheelExpanded = false
    @State private var percentPushTask: Task<Void, Never>?
    @State private var percentWheelExpanded = false

    var body: some View {
        ZStack {
            Color.dashBackground
                .ignoresSafeArea()

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    SectionLabel("Wipers")
                    Spacer().frame(height: 8)
                    AutomationRow(
                        icon: "drop.fill",
                        title: "Wiper Off",
                        subtitle: "Keep wipers disabled automatically",
                        isOn: $wiperOff
                    )

                    Spacer().frame(height: 28)

                    SectionLabel("Lights")
                    Spacer().frame(height: 8)
                    AutomationRow(
                        icon: "headlight.high.beam.fill",
                        title: "Touch to Re-Enable Auto High Beams",
                        subtitle: "Touch (not press) the high-beam button for 1.5s to re-enable auto high beams. (Useful for re-enabling high beams after flashing them on stalkless vehicles)",
                        isOn: $touchAutoHighBeamEnabled
                    )
                    Spacer().frame(height: 8)
                    AutomationRow(
                        icon: "parkingsign",
                        title: "Signal Off in Park",
                        subtitle: "Cancel a turn signal left on when you shift into Park",
                        isOn: $signalOff
                    )

                    Spacer().frame(height: 28)

                    SectionLabel("Climate")
                    Spacer().frame(height: 8)
                    AutomationRow(
                        icon: "fanblades.fill",
                        title: "Keep climate on",
                        subtitle: "Keep the climate on when you leave the car. The automation stops after the set time, or when you return to the car.",
                        isOn: $climateKeep
                    ) {
                        if climateKeep {
                            ValuePickerFooter(
                                label: "Stop after",
                                unit: String(localized: "min"),
                                options: Array(climateKeepMinuteRange),
                                value: $climateKeepMinutes,
                                expanded: $minutesWheelExpanded
                            )
                        }
                    }
                    Spacer().frame(height: 8)
                    AcSwingRow()

                    Spacer().frame(height: 28)

                    SectionLabel("Driving")
                    Spacer().frame(height: 8)
                    AutomationRow(
                        icon: "gauge.with.needle",
                        title: "Kick-down",
                        subtitle: "Switch from Chill to Standard while the accelerator is pressed past the threshold. Reverts when you ease off.",
                        isOn: $sportKickdown
                    ) {
                        if sportKickdown {
                            ValuePickerFooter(
                                label: "Pedal threshold",
                                unit: "%",
                                options: sportKickdownPercentOptions,
                                value: $sportKickdownPercent,
                                expanded: $percentWheelExpanded
                            )
                        }
                    }
                    Spacer().frame(height: 8)
                    RegenLimitRow()
                }
                .padding(DashMetrics.screenPadding)
            }
        }
        // Only sees taps on empty space; collapses open wheels.
        .contentShape(Rectangle())
        .onTapGesture {
            withAnimation {
                minutesWheelExpanded = false
                percentWheelExpanded = false
            }
        }
        .navigationTitle("Automations")
        .toolbarTitleDisplayMode(isRoot ? .inlineLarge : .inline)
        .onChange(of: wiperOff) { _, newValue in
            if let manager = connectionVM.bleManager {
                VehicleControl.sendWiperOff(manager, enabled: newValue)
            }
        }
        .onChange(of: touchAutoHighBeamEnabled) { _, newValue in
            if let manager = connectionVM.bleManager {
                VehicleControl.sendTouchAutoHighBeamEnable(manager, enabled: newValue)
            }
        }
        .onChange(of: signalOff) { _, newValue in
            if let manager = connectionVM.bleManager {
                VehicleControl.sendSignalOff(manager, enabled: newValue)
            }
        }
        .onChange(of: climateKeep) { _, newValue in
            if !newValue {
                minutesWheelExpanded = false
            }
            if let manager = connectionVM.bleManager {
                VehicleControl.sendClimateKeep(manager, enabled: newValue)
            }
        }
        .onChange(of: climateKeepMinutes) { _, newValue in
            // Debounced: the wheel fires once per detent.
            minutesPushTask?.cancel()
            minutesPushTask = Task {
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled else { return }
                if let manager = connectionVM.bleManager {
                    VehicleControl.sendClimateKeepDuration(manager, minutes: newValue)
                }
            }
        }
        .onChange(of: sportKickdown) { _, newValue in
            if !newValue {
                percentWheelExpanded = false
            }
            if let manager = connectionVM.bleManager {
                VehicleControl.sendSportKickdown(manager, enabled: newValue)
            }
        }
        .onChange(of: sportKickdownPercent) { _, newValue in
            percentPushTask?.cancel()
            percentPushTask = Task {
                try? await Task.sleep(for: .milliseconds(400))
                guard !Task.isCancelled else { return }
                if let manager = connectionVM.bleManager {
                    VehicleControl.sendSportKickdownThreshold(manager, percent: newValue)
                }
            }
        }
    }

}

struct SectionLabel: View {
    let text: LocalizedStringKey

    init(_ text: LocalizedStringKey) {
        self.text = text
    }

    var body: some View {
        Text(text)
            .foregroundColor(.dashTextMuted)
            .dashFont(13, weight: .semibold)
            .padding(.leading, 4)
            .accessibilityAddTraits(.isHeader)
    }
}

struct AutomationRow<Footer: View>: View {
    let icon: String
    let title: LocalizedStringKey
    let subtitle: LocalizedStringKey?
    let isOn: Binding<Bool>?
    let footer: Footer

    init(
        icon: String,
        title: LocalizedStringKey,
        subtitle: LocalizedStringKey?,
        isOn: Binding<Bool>?,
        @ViewBuilder footer: () -> Footer
    ) {
        self.icon = icon
        self.title = title
        self.subtitle = subtitle
        self.isOn = isOn
        self.footer = footer()
    }

    private var checked: Bool { isOn?.wrappedValue ?? false }

    /// The subtitle, as the switch's hint. Without a switch it is read with the title.
    private var switchHint: Text {
        guard isOn != nil, let subtitle else { return Text(verbatim: "") }
        return Text(subtitle)
    }

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 12) {
                IconChip(
                    systemName: icon,
                    tint: checked ? .dashAccent : .white,
                    background: checked ? Color.dashAccent.opacity(0.16) : Color.white.opacity(0.08)
                )
                .accessibilityHidden(true)

                VStack(alignment: .leading, spacing: 2) {
                    Text(title)
                        .foregroundColor(.white)
                        .dashFont(16, weight: .semibold)
                    if let subtitle {
                        Text(subtitle)
                            .foregroundColor(.dashTextMuted)
                            .dashFont(13)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                // With a switch, the switch carries the title and VoiceOver
                // reads the subtitle as its hint.
                .accessibilityHidden(isOn != nil)

                if let isOn {
                    Toggle(title, isOn: isOn)
                        .labelsHidden()
                        .tint(.dashAccent)
                }
            }
            .contentShape(Rectangle())
            .onTapGesture {
                isOn?.wrappedValue.toggle()
            }
            // One element for the row: a switch named by the title, or the
            // title and subtitle above the footer's controls.
            .accessibilityElement(children: .combine)
            .accessibilityHint(switchHint)

            footer
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 12)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
    }
}

extension AutomationRow where Footer == EmptyView {
    init(icon: String, title: LocalizedStringKey, subtitle: LocalizedStringKey?, isOn: Binding<Bool>) {
        self.init(icon: icon, title: title, subtitle: subtitle, isOn: isOn) { EmptyView() }
    }
}

struct AcSwingRow: View {
    @Environment(ConnectionViewModel.self) private var connectionVM

    @AppStorage("ac_swing_side") private var side: Int = 0
    @AppStorage("ac_swing_intensity") private var intensity: Int = 2

    var body: some View {
        AutomationRow(
            icon: "wind",
            title: "AC swing mode",
            subtitle: "Start it from Controls or a multi-finger tap. Stops when you move a vent, leave the car, turn climate off, or after 30 minutes.",
            isOn: nil
        ) {
            ChoiceFooter(label: "Side", options: ["Driver", "Passenger", "Both"], selection: $side)
            ChoiceFooter(label: "Intensity", options: ["Low", "Medium", "Full"], selection: $intensity)
        }
        .onChange(of: side) { _, newValue in
            if let manager = connectionVM.bleManager {
                VehicleControl.sendAcSwingSide(manager, side: newValue)
            }
        }
        .onChange(of: intensity) { _, newValue in
            if let manager = connectionVM.bleManager {
                VehicleControl.sendAcSwingIntensity(manager, intensity: newValue)
            }
        }
    }
}

/// Values for the regen limit choices, in display order.
private let regenLimitOptions = VehicleControl.regenLimitSteps

/// Segment labels: Off, locale-formatted percentages, Default.
private let regenLimitLabels: [LocalizedStringKey] = regenLimitOptions.map { value in
    switch value {
    case 0: return "Off"
    case 1...100: return LocalizedStringKey(value.formatted(.percent))
    default: return "Default"
    }
}

/// Regen limit. Session-only: shows `ControlsState.regenLimit`,
/// which the cycle control also moves. It goes back to Default when the
/// DashKit link drops and when the car shifts into P. Available
/// only while the car is in gear.
struct RegenLimitRow: View {
    @Environment(ConnectionViewModel.self) private var connectionVM

    private var selection: Binding<Int> {
        Binding(
            get: { regenLimitOptions.firstIndex(of: ControlsState.shared.regenLimit) ?? -1 },
            set: { connectionVM.setRegenLimit(regenLimitOptions[$0]) }
        )
    }

    var body: some View {
        let available = ControlsState.shared.regenLimitAvailable
        // The firmware version is known only while connected.
        let firmware = connectionVM.connectionStatus == .connected
            ? FirmwareFeatures.shared.support(for: .regenLimit)
            : .supported
        AutomationRow(
            icon: "bolt.badge.automatic",
            title: "Regen Limit",
            subtitle: firmware.unavailableReason
                ?? (available
                    // Points to the ways to change it without touching the phone.
                    ? "Resets in Park. Tip: pin it to Drive or bind it to a multi-finger tap."
                    : "Shift to Drive to set a limit."),
            isOn: nil
        ) {
            SegmentedSelector(options: regenLimitLabels, selection: selection)
                .disabled(!available)
                .opacity(available ? 1 : 0.4)
                .padding(.top, 12)
            let limit = ControlsState.shared.regenLimit
            if (1...100).contains(limit) && !regenLimitOptions.contains(limit) {
                Text("Regen Limit: \(VehicleControl.regenLimitText(limit))")
            }
            if case .needsUpdate = firmware {
                // A direct link, not a description of where the setting is.
                NavigationLink(value: AppRoute.dashKitSettings) {
                    Text("Update Firmware")
                        .dashFont(14, weight: .semibold)
                        .foregroundColor(.dashAccent)
                        .frame(maxWidth: .infinity, minHeight: 44)
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
        }
    }
}

struct ChoiceFooter: View {
    let label: LocalizedStringKey
    let options: [LocalizedStringKey]
    @Binding var selection: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(label)
                .foregroundColor(.dashTextMuted)
                .dashFont(14)

            SegmentedSelector(options: options, selection: $selection)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .padding(.top, 12)
    }
}

struct SegmentedSelector: View {
    let options: [LocalizedStringKey]
    @Binding var selection: Int
    var background: Color = .dashBackground
    @Environment(\.isEnabled) private var isEnabled

    var body: some View {
        // Segments side by side while every label fits on one line; with
        // large text they stack, full width, so no label gets cut off.
        ViewThatFits(in: .horizontal) {
            segments(HStackLayout(spacing: 3), lineLimit: 1)
            segments(VStackLayout(spacing: 3), lineLimit: nil)
        }
        .accessibilityElement(children: .contain)
        .padding(3)
        .background(background)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
    }

    private func segments(_ layout: some Layout, lineLimit: Int?) -> some View {
        layout {
            ForEach(options.indices, id: \.self) { index in
                let isSelected = index == selection
                Button {
                    selection = index
                } label: {
                    Text(options[index])
                        .dashFont(14, weight: isSelected ? .semibold : .regular)
                        // Dark text on the accent: white on it is only 2.4:1.
                        // Disabled, the selection turns gray like a system control.
                        .foregroundColor(isSelected ? (isEnabled ? .dashBackground : .white) : .dashTextMuted)
                        .lineLimit(lineLimit)
                        .multilineTextAlignment(.center)
                        // At least 44 pt tall, and the whole segment takes the tap.
                        .frame(maxWidth: .infinity, minHeight: 44)
                        .background(isSelected ? (isEnabled ? Color.dashAccent : Color.white.opacity(0.16)) : Color.clear)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                        .contentShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
    }
}

struct ValuePickerFooter: View {
    let label: LocalizedStringKey
    let unit: String
    let options: [Int]
    @Binding var value: Int
    @Binding var expanded: Bool

    var body: some View {
        VStack(spacing: 0) {
            HStack {
                Text(label)
                    .foregroundColor(.dashTextMuted)
                    .dashFont(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    // The button reads it as its label.
                    .accessibilityHidden(true)

                Button {
                    withAnimation { expanded.toggle() }
                } label: {
                    HStack(spacing: 2) {
                        Text("\(value) \(unit)")
                            .foregroundColor(.white)
                            .dashFont(15)
                        Image(systemName: "chevron.down")
                            .dashFont(11, weight: .semibold)
                            .foregroundColor(.dashTextMuted)
                            .rotationEffect(.degrees(expanded ? 180 : 0))
                    }
                    .padding(.leading, 12)
                    .padding(.trailing, 8)
                    .padding(.vertical, 8)
                    .background(Color.dashBackground)
                    .clipShape(RoundedRectangle(cornerRadius: DashMetrics.smallCorner))
                    // The chip stays compact; the tap area is 44 pt tall.
                    .frame(minHeight: 44)
                    .contentShape(Rectangle())
                }
                .accessibilityLabel(Text(label))
                .accessibilityValue(Text("\(value) \(unit)"))
                .accessibilityHint(expanded ? Text("Hides the picker") : Text("Shows a picker to change the value"))
            }
            // 5 pt plus the taller tap area keeps the chip where it was.
            .padding(.top, 5)

            if expanded {
                Picker(label, selection: $value) {
                    ForEach(options, id: \.self) { option in
                        Text("\(option) \(unit)").tag(option)
                    }
                }
                .labelsHidden()
                .pickerStyle(.wheel)
                .frame(height: 120)
                .frame(maxWidth: .infinity)
                .environment(\.colorScheme, .dark)
            }
        }
    }
}

#Preview {
    NavigationStack {
        AutomationsView()
    }
    .environment(ConnectionViewModel())
}
