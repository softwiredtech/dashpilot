import SwiftUI

struct HomeView: View {
    @Binding var navigationPath: NavigationPath
    @Environment(ConnectionViewModel.self) var connectionVM

    @AppStorage("pinned_control_id") var pinnedControlId: String = ""
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize
    // Read the session's cached snapshot immediately when returning to Drive.
    // A new per-view stream starts asynchronously and can flash empty values.
    private var dash: DashState? {
        connectionVM.connectionStatus == .disconnected ? nil : connectionVM.latestDashState
    }

    var body: some View {
        ZStack {
            Color.dashBackground
                .ignoresSafeArea()

            GeometryReader { geo in
                let landscape = geo.size.width > geo.size.height
                ScrollView {
                    VStack(spacing: 0) {
                        if landscape {
                            landscapeContent(
                                minHeight: geo.size.height - 2 * DashMetrics.screenPadding
                            )
                        } else {
                            portraitContent
                        }
                    }
                    .padding(DashMetrics.screenPadding)
                }
            }
        }
        // The connection header (ConnectionStatusBar) is the top of this screen.
        .toolbar(.hidden, for: .navigationBar)
    }

    private var portraitContent: some View {
        VStack(spacing: 0) {
            ConnectionStatusBar()
            Spacer().frame(height: DashMetrics.gridGap)
            widgetGrid(fillHeight: false)
            Spacer().frame(height: 32)
            if hasPinnedControl {
                pinnedSection
                Spacer().frame(height: 24)
            }
            actionButtons
        }
    }

    private func landscapeContent(minHeight: CGFloat) -> some View {
        // The connection header sits on top, as in portrait.
        VStack(spacing: DashMetrics.gridGap) {
            ConnectionStatusBar()
            // Both columns share the width and start at the same top edge.
            HStack(alignment: .top, spacing: DashMetrics.screenPadding) {
                widgetGrid(fillHeight: true)
                    .frame(maxWidth: .infinity, maxHeight: .infinity)
                VStack(spacing: 12) {
                    if let control = pinnedControl {
                        pinnedButton(control)
                    }
                    driveButton
                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)
            }
        }
        .frame(minHeight: minHeight)
    }

    private func widgetGrid(fillHeight: Bool) -> some View {
        // One column with accessibility text sizes, so values and labels fit.
        let row = dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(spacing: DashMetrics.gridGap))
            : AnyLayout(HStackLayout(spacing: DashMetrics.gridGap))
        return VStack(spacing: DashMetrics.gridGap) {
            row {
                InfoWidget(
                    icon: "battery.100.bolt",
                    label: "home_widget_battery",
                    value: socText,
                    fillHeight: fillHeight
                ) {
                    navigationPath.append(AppRoute.battery)
                }
                InfoWidget(
                    icon: "thermometer.medium",
                    label: "Battery Temp",
                    value: batteryTempText,
                    fillHeight: fillHeight
                ) {
                    navigationPath.append(AppRoute.battery)
                }
            }
            row {
                InfoWidget(
                    icon: "snowflake",
                    label: "AC Setpoint",
                    value: acTempText,
                    fillHeight: fillHeight
                ) {
                    navigationPath.append(AppRoute.climate)
                }
                InfoWidget(
                    icon: "gauge.with.dots.needle.bottom.50percent",
                    label: "Odometer",
                    value: odometerText,
                    fillHeight: fillHeight
                )
            }
        }
    }


    private var pinnedControl: ControlAction? {
        pinnedControlId.isEmpty ? nil : controlById(pinnedControlId)
    }

    private var hasPinnedControl: Bool { pinnedControl != nil }

    @ViewBuilder
    private var pinnedSection: some View {
        if let control = pinnedControl {
            VStack(alignment: .leading, spacing: 8) {
                Text("Pinned")
                    .foregroundColor(.dashTextMuted)
                    .dashFont(13, weight: .semibold)
                    .accessibilityAddTraits(.isHeader)
                pinnedButton(control)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
        }
    }

    /// The button confirms door and frunk commands and is disabled in gear
    /// for closures. A failed command shows its error right below it.
    private func pinnedButton(_ control: ControlAction) -> some View {
        VStack(spacing: 8) {
            ControlActionButton(
                action: control,
                pinned: true,
                enabled: connectionVM.bleManager != nil && control.available(),
                onTap: { control.perform(connectionVM.bleManager) }
            )
            CommandErrorBanner()
        }
        .animation(.easeInOut(duration: 0.2), value: CommandFeedback.shared.errorMessage)
    }

    private var actionButtons: some View {
        VStack(spacing: 12) {
            driveButton
        }
    }

    private var driveButton: some View {
        ActionButton(
            label: "Start driving",
            icon: "car.fill",
            accent: true,
            enabled: connectionVM.connectionStatus == .connected
        ) {
            let dashboard = selectedDashboard()
            navigationPath.append(
                AppRoute.dashboard(type: dashboard.type.rawValue, url: dashboard.url)
            )
        }
    }

    private var socText: String {
        guard let car = dash?.carState else { return "—" }
        let fullPack = car.fullPackEnergy
        let remaining = car.nominalEnergyRemaining
        let buffer = car.energyBuffer
        guard fullPack > 0, remaining > 0, fullPack - buffer > 0 else { return "—" }
        return DashFormat.percent((remaining - buffer) / (fullPack - buffer))
    }

    private var acTempText: String {
        guard let state = dash, state.carState.acTemp != 0 else { return "—" }
        return DashFormat.temperature(state.carState.acTemp, imperial: state.displaySettings.useImperial,
                                      halfDegrees: true)
    }

    private var batteryTempText: String {
        guard let state = dash, state.carState.packTempAvailable else { return "—" }
        let avg = (state.carState.packTMin + state.carState.packTMax) / 2
        return DashFormat.temperature(avg, imperial: state.displaySettings.useImperial)
    }

    private var odometerText: String {
        guard let state = dash, state.carState.odometer > 0 else { return "—" }
        let unit = state.displaySettings.useImperial ? "mi" : "km"
        return "\(Int(state.carState.odometer.rounded()).formatted()) \(unit)"
    }
}

private struct InfoWidget: View {
    let icon: String
    let label: LocalizedStringKey
    let value: String
    var fillHeight: Bool = false
    /// Opens the widget's detail screen; nil for a plain card.
    var onTap: (() -> Void)? = nil
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    var body: some View {
        Group {
            if let onTap {
                Button(action: onTap) { sizedCard }
                    .buttonStyle(.plain)
            } else {
                sizedCard
                    .accessibilityElement(children: .ignore)
            }
        }
        // Read as one element: the label, then its value.
        .accessibilityLabel(Text(label))
        .accessibilityValue(value == "—" ? Text("No data") : Text(verbatim: value))
    }

    /// The fixed shape would clip accessibility text sizes; then the card
    /// takes the height its content needs.
    @ViewBuilder
    private var sizedCard: some View {
        if fillHeight || dynamicTypeSize.isAccessibilitySize {
            card
        } else {
            card.aspectRatio(1.4, contentMode: .fit)
        }
    }

    private var card: some View {
        VStack(alignment: .leading, spacing: 0) {
            IconChip(
                systemName: icon,
                tint: .dashAccent,
                background: Color.dashAccent.opacity(0.14)
            )
            Spacer(minLength: 0)
            VStack(alignment: .leading, spacing: 2) {
                Text(value)
                    .foregroundColor(.white)
                    .dashFont(26, weight: .bold)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .dynamicTypeSize(...DynamicTypeSize.accessibility2)
                Text(label)
                    .foregroundColor(.dashTextMuted)
                    .dashFont(13)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .leading)
        .padding(16)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
    }
}

private struct ActionButton: View {
    let label: LocalizedStringKey
    let icon: String
    var accent: Bool = false
    var enabled: Bool = true
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(spacing: 8) {
                Image(systemName: icon)
                    .dashFont(20)
                    .accessibilityHidden(true)
                Text(label)
                    .dashFont(16, weight: .semibold)
            }
            .foregroundColor(accent ? .dashOnAccent : .white)
            .padding(.vertical, 8)
            .frame(maxWidth: .infinity)
            .frame(minHeight: DashMetrics.buttonHeight)
        }
        .background(accent ? Color.dashAccent : Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        .disabled(!enabled)
        .opacity(enabled ? 1.0 : 0.5)
    }
}

