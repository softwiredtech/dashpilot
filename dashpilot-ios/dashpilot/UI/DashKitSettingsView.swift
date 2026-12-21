import SwiftUI
import UniformTypeIdentifiers

private let accent = Color(red: 0x5C / 255.0, green: 0xBD / 255.0, blue: 0x68 / 255.0)
private let mutedText = Color(white: 0.53)
private let borderColor = Color(white: 0.2)
private let secondaryFill = Color(white: 0.17)
private let errorRed = Color(red: 1, green: 0.32, blue: 0.32)

/// DashKit tab of the Settings screen (port of the Android
/// `DashKitSettingsContent`): firmware info, OTA update, pairing window and
/// maintenance (reboot).
struct DashKitSettingsView: View {

    let bleManager: DashKitBleManager
    let updateManager: FirmwareUpdateManager

    @Environment(ConnectionViewModel.self) private var connectionVM

    @State private var showPairDialog = false
    @State private var showRebootDialog = false
    @State private var pairStatus: String?
    @State private var rebootStatus: String?

    private var connected: Bool {
        bleManager.connectionState == .connected
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 24) {
            firmwareInfoSection
            FirmwareUpdateSection(updateManager: updateManager, connected: connected)
            pairingSection
            CanServerSection(bleManager: bleManager, connected: connected)
            maintenanceSection
        }
        // On connect, read the installed version and check for updates.
        .task(id: connected) {
            guard connected else { return }
            updateManager.start()
            await updateManager.checkForUpdate()
        }
        // A reboot or pairing note from before the drop no longer applies.
        .onChange(of: connected) { _, isConnected in
            if isConnected {
                rebootStatus = nil
                pairStatus = nil
            }
        }
        .alert("Pair a new device?", isPresented: $showPairDialog) {
            Button("Open pairing") {
                // On success the countdown below takes over (DashKit drops
                // this phone for the window).
                let ok = VehicleControl.sendEnterPairing(bleManager)
                pairStatus = ok ? nil : String(localized: "Connect to DashKit first to pair a new device")
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("DashKit will allow one new device to pair for the next 2 minutes. Open DashPilot on the other phone and pair it now.")
        }
        .alert("Reboot DashKit?", isPresented: $showRebootDialog) {
            Button("Reboot") {
                let ok = VehicleControl.sendReboot(bleManager)
                rebootStatus = ok
                    ? String(localized: "Reboot command sent. DashKit is restarting.")
                    : String(localized: "Could not send reboot command.")
            }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("DashKit will restart and briefly disconnect. It should reconnect automatically once it is back up.")
        }
    }

    // MARK: - Firmware info

    private var firmwareInfoSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader("Firmware info")
            InfoRow(label: "Status", value: statusText)
            InfoRow(label: "Firmware version", value: installedVersionText)
            if case .error(let message) = bleManager.connectionState {
                Text(message)
                    .foregroundColor(errorRed)
                    .dashFont(13)
                BluetoothSettingsButton(issue: bleManager.issue)
            }
            if canConnect {
                // Reconnecting takes DashKit's only connection slot, which
                // belongs to the new phone while the pairing window is open.
                if let end = bleManager.pairingWindowEndsAt {
                    TimelineView(.periodic(from: .now, by: 1)) { context in
                        connectButton(enabled: end <= context.date)
                    }
                } else {
                    connectButton(enabled: true)
                }
            }
        }
    }

    private var statusText: String {
        switch bleManager.connectionState {
        case .connected: return String(localized: "Connected")
        case .connecting: return String(localized: "Connecting…")
        case .disconnected, .error: return String(localized: "Disconnected")
        }
    }

    private var canConnect: Bool {
        switch bleManager.connectionState {
        case .disconnected, .error: return true
        case .connecting, .connected: return false
        }
    }

    private func connectButton(enabled: Bool) -> some View {
        WideButton(label: "Connect", enabled: enabled) {
            connectionVM.connectDashKit()
        }
    }

    private var installedVersionText: String {
        guard let version = updateManager.installedVersion else { return String(localized: "Unknown") }
        return updateManager.localFirmware ? String(localized: "\(version) (from file)") : version
    }

    // MARK: - Pairing

    private var pairingSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader("Pairing")
            WideButton(label: "Pair a new device", enabled: connected) {
                showPairDialog = true
            }
            // Ticks only while a window was opened, for the countdown.
            if let end = bleManager.pairingWindowEndsAt {
                TimelineView(.periodic(from: .now, by: 1)) { context in
                    pairingCaption(windowEnd: end, now: context.date)
                }
            } else {
                pairingCaption(windowEnd: nil, now: Date())
            }
        }
    }

    @ViewBuilder
    private func pairingCaption(windowEnd: Date?, now: Date) -> some View {
        if let windowEnd, windowEnd > now {
            let remaining = Duration.seconds(windowEnd.timeIntervalSince(now).rounded(.up))
                .formatted(.time(pattern: .minuteSecond))
            Text("DashKit is open for pairing. Pair the new phone within \(remaining).")
                .foregroundColor(mutedText)
                .dashFont(13)
        } else if !connected {
            Text("Connect to DashKit first to pair a new device")
                .foregroundColor(mutedText)
                .dashFont(13)
        } else if let pairStatus {
            Text(pairStatus)
                .foregroundColor(mutedText)
                .dashFont(13)
        }
    }

    // MARK: - Maintenance

    private var maintenanceSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader("Maintenance")
            WideButton(label: "Reboot DashKit", enabled: connected) {
                showRebootDialog = true
            }
            // Kept while DashKit restarts; cleared once it is back.
            if let rebootStatus {
                Text(rebootStatus)
                    .foregroundColor(mutedText)
                    .dashFont(13)
            }
        }
    }
}

private struct CanServerSection: View {

    let bleManager: DashKitBleManager
    let connected: Bool

    @AppStorage("canServerWifiPassword") private var password = ""
    @State private var control: CanServerControl
    @State private var showStartDialog = false
    @FocusState private var passwordFocused: Bool

    init(bleManager: DashKitBleManager, connected: Bool) {
        self.bleManager = bleManager
        self.connected = connected
        _control = State(initialValue: CanServerControl(manager: bleManager))
    }

    private var passwordValid: Bool {
        CanServerControl.isValidPassword(password)
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            SectionHeader("Scan My Tesla")
            Text("Stream CAN data to the Scan My Tesla app over DashKit's own WiFi network. While the CAN server is on, DashKit is not reachable over Bluetooth.")
                .foregroundColor(mutedText)
                .font(.system(size: 13))
            Text("WiFi password")
                .foregroundColor(.white)
                .font(.system(size: 16))
            TextField("", text: $password, prompt: Text("8 to 63 characters").foregroundColor(mutedText))
                .foregroundColor(.white)
                .font(.system(size: 15, design: .monospaced))
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
                .submitLabel(.done)
                .focused($passwordFocused)
                .padding(.horizontal, 12)
                .frame(height: 44)
                .background(Color(white: 0.1))
                .overlay(
                    RoundedRectangle(cornerRadius: 8)
                        .stroke(password.isEmpty || passwordValid ? Color.clear : errorRed)
                )
                .clipShape(RoundedRectangle(cornerRadius: 8))
            if !password.isEmpty && !passwordValid {
                Text("Use 8 to 63 characters, without accented letters or emoji.")
                    .foregroundColor(errorRed)
                    .font(.system(size: 13))
            }
            WideButton(label: "Start CAN server", enabled: connected && passwordValid && control.state != .sending) {
                passwordFocused = false
                showStartDialog = true
            }
            status
        }
        .onAppear { bleManager.addGattListener(control) }
        .onDisappear { bleManager.removeGattListener(control) }
        .onChange(of: connected) { _, isConnected in
            if isConnected { control.reset() }
        }
        .alert("Start CAN server?", isPresented: $showStartDialog) {
            Button("Start") { control.start(password: password) }
            Button("Cancel", role: .cancel) {}
        } message: {
            Text("DashKit will restart in WiFi mode and disconnect from DashPilot. It returns to Bluetooth once no device has been on its WiFi for 5 minutes.")
        }
    }

    @ViewBuilder
    private var status: some View {
        switch control.state {
        case .started:
            Text("DashKit is restarting in WiFi mode. Join the \"DashKit-XXXX\" WiFi network with the password above, then in Scan My Tesla choose CanServer/S3XY and enter the IP 192.168.4.1.")
                .foregroundColor(accent)
                .font(.system(size: 13))
        case .unsupported:
            Text("This DashKit firmware does not support the CAN server.")
                .foregroundColor(errorRed)
                .font(.system(size: 13))
        case .failed:
            Text("Could not start the CAN server.")
                .foregroundColor(errorRed)
                .font(.system(size: 13))
        case .idle, .sending:
            if !connected {
                Text("Connect to DashKit first to start the CAN server")
                    .foregroundColor(mutedText)
                    .font(.system(size: 13))
            }
        }
    }
}

// MARK: - Firmware update section

private struct PickedFirmware {
    let name: String
    let bytes: Data
}

private struct FirmwareUpdateSection: View {

    let updateManager: FirmwareUpdateManager
    let connected: Bool

    @State private var showFileImporter = false
    @State private var picked: PickedFirmware?
    @State private var fileError: String?
    @State private var confirmInstall: FirmwareManifest?
    @State private var showCancelConfirm = false

    private var canInstall: Bool { connected && ControlsState.shared.isParked }

    /// While an upload is in progress (or just finished), show only OTA status.
    private var uploadActive: Bool {
        switch updateManager.otaState {
        case .uploading, .connecting, .rebooting, .error: return true
        case .idle: return false
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            SectionHeader("Firmware")

            if updateManager.downloading {
                Text("Downloading firmware…")
                    .foregroundColor(.white)
                    .dashFont(14)
                ProgressView()
                    .tint(accent)
                cancelUpdateButton
            } else if uploadActive {
                otaStatus
            } else {
                checkStatus
                if updateManager.localFirmware {
                    Text("DashKit is running a firmware installed from a file. Install the published version to go back to official releases.")
                        .foregroundColor(mutedText)
                        .dashFont(13)
                }
                WideButton(
                    label: "Install firmware from file",
                    enabled: canInstall && updateManager.check != .checking,
                    style: .secondary
                ) {
                    fileError = nil
                    showFileImporter = true
                }
                if connected && !canInstall {
                    Text("Shift to Park to update DashKit.")
                        .foregroundColor(mutedText)
                        .dashFont(13)
                }
                if let fileError {
                    Text(fileError)
                        .foregroundColor(errorRed)
                        .dashFont(13)
                }
            }
        }
        .onChange(of: canInstall) { _, allowed in
            if !allowed {
                picked = nil
                confirmInstall = nil
            }
        }
        .onChange(of: updateManager.canCancel) { _, allowed in
            if !allowed { showCancelConfirm = false }
        }
        .fileImporter(isPresented: $showFileImporter, allowedContentTypes: [.data]) { result in
            guard canInstall else { return }
            switch result {
            case .success(let url):
                let scoped = url.startAccessingSecurityScopedResource()
                defer { if scoped { url.stopAccessingSecurityScopedResource() } }
                if let bytes = try? Data(contentsOf: url) {
                    picked = PickedFirmware(name: url.lastPathComponent, bytes: bytes)
                } else {
                    fileError = String(localized: "Could not read the selected file")
                }
            case .failure:
                fileError = String(localized: "Could not read the selected file")
            }
        }
        .alert("Install firmware from file?", isPresented: Binding(get: { picked != nil }, set: { if !$0 { picked = nil } }), presenting: picked) { firmware in
            Button("Install") {
                fileError = updateManager.installLocal(firmware.bytes)
            }
            Button("Cancel", role: .cancel) {}
        } message: { firmware in
            Text("\(firmware.name) (\(ByteCountFormatter.string(fromByteCount: Int64(firmware.bytes.count), countStyle: .file))) will be uploaded to DashKit. Only install firmware built for DashKit.")
        }
        .alert(
            Text("Install DashKit \(confirmInstall?.version ?? "")?"),
            isPresented: Binding(get: { confirmInstall != nil }, set: { if !$0 { confirmInstall = nil } }),
            presenting: confirmInstall
        ) { manifest in
            Button("Install") {
                updateManager.install(manifest)
            }
            Button("Cancel", role: .cancel) {}
        } message: { _ in
            Text("Keep the car in Park and DashPilot open. DashKit restarts when the update is done.")
        }
        .alert("Cancel the update?", isPresented: $showCancelConfirm) {
            Button("Cancel Update", role: .destructive) {
                updateManager.cancel()
            }
            Button("Keep Updating", role: .cancel) {}
        } message: {
            Text("DashKit keeps its current firmware.")
        }
    }

    private var cancelUpdateButton: some View {
        WideButton(label: "Cancel Update", enabled: true, style: .secondary) {
            showCancelConfirm = true
        }
    }

    @ViewBuilder
    private var checkStatus: some View {
        switch updateManager.check {
        case .idle:
            EmptyView()
        case .checking:
            Text("Checking for updates…")
                .foregroundColor(mutedText)
                .dashFont(14)
        case .upToDate:
            Text("DashKit firmware is up to date")
                .foregroundColor(mutedText)
                .dashFont(14)
        case .available(let manifest):
            Text(updateManager.localFirmware
                 ? "Published version \(manifest.version) is available"
                 : "Version \(manifest.version) is available")
                .foregroundColor(.white)
                .dashFont(14)
            if let notes = manifest.notes, !notes.isEmpty {
                Text(notes)
                    .foregroundColor(mutedText)
                    .dashFont(13)
            }
            WideButton(
                label: updateManager.localFirmware ? "Install published version" : "Install update",
                enabled: canInstall
            ) {
                confirmInstall = manifest
            }
        case .error(let message):
            Text(message)
                .foregroundColor(errorRed)
                .dashFont(14)
            WideButton(label: "Try Again", enabled: connected) {
                Task { await updateManager.checkForUpdate() }
            }
        }
    }

    @ViewBuilder
    private var otaStatus: some View {
        switch updateManager.otaState {
        case .idle:
            EmptyView()
        case .connecting:
            Text("Connecting…")
                .foregroundColor(mutedText)
                .dashFont(14)
            cancelUpdateButton
        case .uploading(let progress):
            Text(String(format: String(localized: "Uploading firmware… %d%%"), Int(progress * 100)))
                .foregroundColor(.white)
                .dashFont(14)
            ProgressView(value: progress)
                .tint(accent)
                .accessibilityLabel("Firmware upload")
                .accessibilityValue(Text(progress, format: .percent.precision(.fractionLength(0))))
            Text("Keep DashPilot open and stay near DashKit.")
                .foregroundColor(mutedText)
                .dashFont(13)
            if updateManager.canCancel { cancelUpdateButton }
        case .rebooting:
            Text("Update complete! Rebooting DashKit…")
                .foregroundColor(accent)
                .dashFont(14)
        case .error(let message):
            Text(message)
                .foregroundColor(errorRed)
                .dashFont(14)
            // Back to the update check, which offers the install again (or
            // reports the new version if the update did land).
            WideButton(label: "Try Again", enabled: true) {
                updateManager.dismissError()
                Task { await updateManager.checkForUpdate() }
            }
        }
    }
}

// MARK: - Shared pieces

private struct SectionHeader: View {
    let title: LocalizedStringKey

    init(_ title: LocalizedStringKey) {
        self.title = title
    }

    var body: some View {
        Text(title)
            .foregroundColor(mutedText)
            .dashFont(16, weight: .medium)
            .accessibilityAddTraits(.isHeader)
    }
}

private struct InfoRow: View {
    let label: LocalizedStringKey
    let value: String

    var body: some View {
        let labelText = Text(label)
            .foregroundColor(.white)
        let valueText = Text(value)
            .foregroundColor(mutedText)
        // Value under the label when both don't fit on one line (large text).
        ViewThatFits(in: .horizontal) {
            HStack {
                labelText
                Spacer()
                valueText
            }
            VStack(alignment: .leading, spacing: 2) {
                labelText
                valueText
            }
        }
        .dashFont(16)
        // One element: "Firmware version, 0.3.3".
        .accessibilityElement(children: .combine)
        .padding(.vertical, 4)
    }
}

private struct WideButton: View {
    enum Style { case primary, secondary }

    let label: LocalizedStringKey
    let enabled: Bool
    var style: Style = .primary
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(label)
                .dashFont(16, weight: .semibold)
                .foregroundColor(enabled ? (style == .primary ? .dashOnAccent : .white) : mutedText)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
                .frame(maxWidth: .infinity)
                .frame(minHeight: 48)
        }
        .background(enabled ? (style == .primary ? accent : secondaryFill) : borderColor)
        .clipShape(RoundedRectangle(cornerRadius: 12))
        .disabled(!enabled)
    }
}

// MARK: - Not connected

/// DashKit tab content while no DashKit session exists: offers to connect.
struct DashKitConnectPrompt: View {
    @Environment(ConnectionViewModel.self) private var connectionVM

    private var canConnect: Bool {
        switch connectionVM.connectionStatus {
        case .disconnected, .error: return true
        case .connecting, .connected: return false
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Connect to a DashKit device to manage it.")
                .foregroundColor(mutedText)
                .dashFont(14)
            WideButton(label: "Connect", enabled: canConnect) {
                connectionVM.connectDashKit()
            }
        }
    }
}
