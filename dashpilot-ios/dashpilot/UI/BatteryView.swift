import SwiftUI

struct BatteryView: View {

    @Environment(ConnectionViewModel.self) private var connectionVM

    @State private var dash: DashState?
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    private var car: CarState? { dash?.carState }
    private var imperial: Bool { dash?.displaySettings.useImperial ?? false }

    var body: some View {
        ZStack {
            Color.dashBackground
                .ignoresSafeArea()

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    if connectionVM.connectionStatus != .connected {
                        ConnectionStatusNote(message: "Connect to DashKit to see live data.")
                        Spacer().frame(height: 16)
                    }

                    socCard
                    if let preheat = controlById("battery_preheat") {
                        Spacer().frame(height: 28)
                        Text("Preheat")
                            .foregroundColor(.dashTextMuted)
                            .dashFont(13, weight: .semibold)
                            .accessibilityAddTraits(.isHeader)
                        Spacer().frame(height: 8)
                        ControlActionButton(
                            action: preheat,
                            enabled: connectionVM.bleManager != nil && connectionVM.connectionStatus == .connected,
                            onTap: { preheat.perform(connectionVM.bleManager) },
                            onLongPress: {}
                        )
                    }

                    Spacer().frame(height: 28)

                    section("Energy", rows: [
                        ("Remaining", energyText(car?.nominalEnergyRemaining)),
                        ("Usable", usableEnergyText),
                        ("Full Pack", energyText(car?.fullPackEnergy)),
                        ("Buffer", bufferText)
                    ])

                    Spacer().frame(height: 28)

                    section("Power", rows: [
                        ("Power", powerText),
                        ("Max Discharge", kilowattText(car?.maxDischargePower)),
                        ("Max Regen", kilowattText(car?.maxRegenPower))
                    ])

                    Spacer().frame(height: 28)

                    section("Pack", rows: [
                        ("Voltage", voltageText),
                        ("Current", currentText),
                        ("Temp Min", tempText(car?.packTMin)),
                        ("Temp Max", tempText(car?.packTMax))
                    ])


                    Spacer().frame(height: 32)
                }
                .padding(DashMetrics.screenPadding)
            }
        }
        .navigationTitle("Battery")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            for await state in connectionVM.dashStateStream() {
                dash = state
            }
        }
        .onChange(of: connectionVM.connectionStatus) { _, status in
            if status == .disconnected {
                dash = nil
            }
        }
    }

    // MARK: - SOC card

    private var socCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .top) {
                Text(socText)
                    .foregroundColor(.white)
                    .dashFont(44, weight: .bold)
                    .lineLimit(1)
                    .minimumScaleFactor(0.6)
                    .dynamicTypeSize(...DynamicTypeSize.accessibility2)
                    .accessibilityLabel(socText == "—" ? Text("No data") : Text(verbatim: socText))
                Spacer()
                IconChip(
                    systemName: "battery.100.bolt",
                    tint: .dashAccent,
                    background: Color.dashAccent.opacity(0.14)
                )
                .accessibilityHidden(true)
            }
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    RoundedRectangle(cornerRadius: 4)
                        .fill(Color.dashSurfaceSelected)
                    RoundedRectangle(cornerRadius: 4)
                        .fill(Color.dashAccent)
                        .frame(width: geo.size.width * CGFloat(socFraction))
                }
            }
            .frame(height: 8)
            .accessibilityHidden(true)
            Text("State of charge")
                .foregroundColor(.dashTextMuted)
                .dashFont(13)
        }
        .accessibilityElement(children: .combine)
        .padding(16)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
    }

    // MARK: - Sections

    private var rowLayout: AnyLayout {
        dynamicTypeSize.isAccessibilitySize
            ? AnyLayout(VStackLayout(alignment: .leading, spacing: 4))
            : AnyLayout(HStackLayout())
    }

    private func section(_ title: LocalizedStringKey, rows: [(LocalizedStringKey, String)]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .foregroundColor(.dashTextMuted)
                .dashFont(13, weight: .semibold)
                .accessibilityAddTraits(.isHeader)
            VStack(spacing: 0) {
                ForEach(Array(rows.enumerated()), id: \.offset) { index, row in
                    // Value under its label with accessibility text sizes.
                    rowLayout {
                        Text(row.0)
                            .foregroundColor(.dashTextMuted)
                            .dashFont(15)
                        if !dynamicTypeSize.isAccessibilitySize {
                            Spacer()
                        }
                        Text(row.1)
                            .foregroundColor(.white)
                            .dashFont(16, weight: .semibold)
                            .accessibilityLabel(row.1 == "—" ? Text("No data") : Text(verbatim: row.1))
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 14)
                    .accessibilityElement(children: .combine)
                    if index < rows.count - 1 {
                        Divider()
                            .background(Color.dashBorder)
                            .padding(.leading, 16)
                    }
                }
            }
            .background(Color.dashSurface)
            .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
        }
    }

    // MARK: - Formatters

    private var socFraction: Float {
        guard let car, car.fullPackEnergy > 0, car.nominalEnergyRemaining > 0,
              car.fullPackEnergy - car.energyBuffer > 0 else { return 0 }
        let soc = (car.nominalEnergyRemaining - car.energyBuffer) / (car.fullPackEnergy - car.energyBuffer)
        return min(max(soc, 0), 1)
    }

    private var socText: String {
        guard let car, car.fullPackEnergy > 0, car.nominalEnergyRemaining > 0,
              car.fullPackEnergy - car.energyBuffer > 0 else { return "—" }
        return DashFormat.percent(socFraction)
    }

    private func energyText(_ value: Float?) -> String {
        guard let value, value > 0 else { return "—" }
        return DashFormat.energy(value)
    }

    private var usableEnergyText: String {
        guard let car, car.nominalEnergyRemaining > 0 else { return "—" }
        return DashFormat.energy(max(car.nominalEnergyRemaining - car.energyBuffer, 0))
    }

    private var bufferText: String {
        guard let car, car.fullPackEnergy > 0 else { return "—" }
        return DashFormat.energy(car.energyBuffer)
    }

    private func kilowattText(_ value: Float?) -> String {
        guard let value, value > 0 else { return "—" }
        return DashFormat.power(value, fractionDigits: 0)
    }

    /// Pack power is positive while the pack discharges (driving) and negative
    /// while it takes energy in (charging or regen), so say which instead of a sign.
    private var powerText: String {
        guard let car, car.packVoltage > 0 else { return "—" }
        let kilowatts = car.packVoltage * car.packCurrent / 1000
        let amount = DashFormat.power(abs(kilowatts))
        if abs(kilowatts) < 0.05 { return amount }
        return kilowatts < 0
            ? String(localized: "Charging \(amount)")
            : String(localized: "Discharging \(amount)")
    }

    private var voltageText: String {
        guard let car, car.packVoltage > 0 else { return "—" }
        return DashFormat.voltage(car.packVoltage)
    }

    private var currentText: String {
        guard let car, car.packVoltage > 0 else { return "—" }
        return DashFormat.current(car.packCurrent)
    }

    private func tempText(_ value: Float?) -> String {
        guard let value, car?.packTempAvailable == true else { return "—" }
        return DashFormat.temperature(value, imperial: imperial)
    }
}
