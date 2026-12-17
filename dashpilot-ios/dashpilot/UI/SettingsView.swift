import SwiftUI
import UniformTypeIdentifiers

private let dashGreen = Color(red: 0x5C / 255.0, green: 0xBD / 255.0, blue: 0x68 / 255.0)
private let bgColor = Color(red: 0x0D / 255.0, green: 0x0D / 255.0, blue: 0x0D / 255.0)
private let mutedText = Color(white: 0.53)

struct SettingsView: View {
    var isRoot = false

    init(isRoot: Bool = false, initialTab: Int = 0) {
        self.isRoot = isRoot
        _selectedTab = State(initialValue: initialTab)
    }

    @Environment(ConnectionViewModel.self) private var connectionVM

    /// 0 = General, 1 = DashKit (mirrors the Android settings tabs).
    @State private var selectedTab: Int
    @AppStorage(DisplaySettings.keyAutoStartDrive) private var autoStartDrive = false

    @AppStorage(DisplaySettings.keyCarModel)                  private var carModelRaw = DisplaySettings.carModel.rawValue
    @AppStorage(DisplaySettings.keyShowCarBattery)            private var showCarBattery = true
    @AppStorage(DisplaySettings.keyShowOdometer)              private var showOdometer = true
    @AppStorage(DisplaySettings.keyUseImperial)               private var useImperial = false
    @AppStorage(DisplaySettings.keyShowPhoneBattery)          private var showPhoneBattery = true
    @AppStorage(DisplaySettings.keyAlwaysOnBlindSpotMonitor)  private var alwaysOnBlindSpotMonitor = true
    @AppStorage(DisplaySettings.keyDarkMode)                  private var darkMode = false
    @AppStorage(DisplaySettings.keyRenderQuality)             private var renderQuality = 3
    @AppStorage(DisplaySettings.keySelectedDashboardId)       private var selectedDashboardId = ""
    @AppStorage(ConnectionViewModel.onboardingCompletedKey)   private var onboardingCompleted = false
    @AppStorage(devDashboardUrlKey)                           private var devDashboardUrl = ""
    @AppStorage("devUrlHintShown")                            private var devUrlHintShown = false

    @State private var pickingRiveFile = false
    @State private var devUrlDraft = ""
    @State private var devUrlInvalid = false
    @State private var loadedDevUrl: String?
    @State private var loadedRiveFile = false
    @State private var showingDevUrlHint = false
    @FocusState private var devUrlFocused: Bool

    private var currentDashboard: DashboardConfig {
        dashboardById(selectedDashboardId) ?? selectedDashboard()
    }

    private var currentDashboardId: String {
        currentDashboard.id
    }

    private var selectedManifest: DashboardManifest? {
        currentDashboard.manifest
    }

    private func hasSetting(_ setting: ManifestDisplaySetting) -> Bool {
        selectedManifest?.settings.contains(setting) == true
    }

    private var showAlwaysOnBlindSpotMonitorToggle: Bool { hasSetting(.alwaysOnBlindSpotMonitor) }
    private var showDarkModeToggle: Bool { hasSetting(.darkMode) }
    private var showRenderQualityControl: Bool { hasSetting(.renderQuality) }
    private var showVisualizerSettings: Bool {
        showRenderQualityControl || showAlwaysOnBlindSpotMonitorToggle
    }
    private var showPhoneBatteryToggle: Bool { hasSetting(.showPhoneBattery) }
    private var showUseImperialToggle: Bool { hasSetting(.useImperial) }
    private var showCarBatteryToggle: Bool { hasSetting(.showCarBattery) }
    private var showOdometerToggle: Bool { hasSetting(.showOdometer) }

    var body: some View {
        ZStack {
            bgColor.ignoresSafeArea()

            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    // At the top of the content, not pinned with safeAreaBar:
                    // a pinned bar puts the large title under the iOS 26
                    // scroll edge blur, so "Settings" is drawn blurred.
                    Picker("Section", selection: $selectedTab) {
                        Text("General").tag(0)
                        Text("DashKit").tag(1)
                    }
                    .pickerStyle(.segmented)
                    .padding(.horizontal, 24)
                    .padding(.bottom, 8)
                    if selectedTab == 0 {
                        dashboardSection
                        autoStartDriveSection
                        carSection
                        displaySection
                        if showVisualizerSettings {
                            visualizerSection
                        }
                        // The data source (DashKit or Demo) is for everyone, e.g. App
                        // Review without a DashKit; the other tools are DEBUG only.
                        developerSection
                        #if DEBUG
                        replayOnboardingRow
                        #endif
                        versionRow
                    } else {
                        dashKitTab
                    }
                    Spacer().frame(height: 32)
                }
                .padding(.top, 16)
            }
        }
        .navigationTitle("Settings")
        .toolbarTitleDisplayMode(isRoot ? .inlineLarge : .inline)
        .fileImporter(isPresented: $pickingRiveFile,
                      allowedContentTypes: [.item]) { result in
            guard case .success(let url) = result, (try? DevRiveFile.save(from: url)) != nil else { return }
            selectedDashboardId = devRiveDashboardId
            loadedRiveFile = true
            showDevHintOnce()
        }
        .onAppear { devUrlDraft = devDashboardUrl }
        .alert("Dash app loaded", isPresented: $showingDevUrlHint) {
            Button("OK", role: .cancel) {}
        } message: {
            Text("Tap Drive to open it. Not in your car? Pick Demo as the data source on the home screen.")
        }
    }

    // MARK: - DashKit Tab

    @ViewBuilder
    private var dashKitTab: some View {
        if let bleManager = connectionVM.bleManager,
           let updateManager = connectionVM.firmwareUpdateManager {
            DashKitSettingsView(bleManager: bleManager, updateManager: updateManager)
                .padding(.horizontal, 24)
        } else {
            DashKitConnectPrompt()
                .padding(.horizontal, 24)
        }
    }

    // MARK: - Dashboard Section

    private var dashboardSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionTitle("Dashboard")
                .padding(.horizontal, 24)

            DashboardGallery(selectedDashboardId: $selectedDashboardId)
            Spacer().frame(height: 16)
        }
    }

    // MARK: - Car Section

    private var autoStartDriveSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            SettingsToggleRow(label: "Autostart", isOn: $autoStartDrive)
            Text("Automatically starts the dashboard when connected and the gear is shifted out of Park.")
                .foregroundColor(mutedText)
                .dashFont(13)
        }
        .padding(.horizontal, 24)
        .padding(.bottom, 16)
    }

    /// Changing the car restarts the DashKit session, which would cut off a
    /// firmware update.
    private var otaInProgress: Bool {
        connectionVM.firmwareUpdateManager?.otaInProgress ?? false
    }

    private var carSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionTitle("Car")
            Group {
                carModelOption(.teslaLegacy, name: "Model 3 / Model Y", years: "Model years 2019–2024")
                carModelOption(.teslaJuniper, name: "Model Y Juniper", years: "Model year 2025 and newer")
            }
            .disabled(otaInProgress)
            .opacity(otaInProgress ? 0.5 : 1)
            if otaInProgress {
                Text("You can change the car after the DashKit update.")
                    .foregroundColor(mutedText)
                    .dashFont(13)
            }
            Spacer().frame(height: 8)
        }
        .padding(.horizontal, 24)
        .onChange(of: carModelRaw) { _, _ in
            connectionVM.carModelChanged()
        }
    }

    private func carModelOption(_ model: CarModel, name: LocalizedStringKey, years: LocalizedStringKey) -> some View {
        let selected = carModelRaw == model.rawValue
        return Button {
            carModelRaw = model.rawValue
        } label: {
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text(name)
                        .foregroundColor(.white)
                        .dashFont(16)
                    Text(years)
                        .foregroundColor(mutedText)
                        .dashFont(13)
                }
                Spacer()
                Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                    .foregroundColor(selected ? dashGreen : mutedText)
                    .dashFont(20)
                    // Read as the selected trait instead.
                    .accessibilityHidden(true)
            }
            .padding(12)
            .background(Color(white: 0.1))
            .clipShape(RoundedRectangle(cornerRadius: 12))
            .overlay(
                RoundedRectangle(cornerRadius: 12)
                    .stroke(selected ? dashGreen : Color.clear, lineWidth: 1)
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }

    // MARK: - Display Section

    private var displaySection: some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionTitle("Display")
            if showCarBatteryToggle {
                SettingsToggleRow(label: "Show Car Battery", isOn: $showCarBattery)
            }
            if showOdometerToggle {
                SettingsToggleRow(label: "Show Odometer", isOn: $showOdometer)
            }
            if showUseImperialToggle {
                SettingsToggleRow(label: "Use Imperial Units", isOn: $useImperial)
            }
            if showPhoneBatteryToggle {
                SettingsToggleRow(label: "Show Phone Battery", isOn: $showPhoneBattery)
            }
            if showDarkModeToggle {
                SettingsToggleRow(label: "Dark Mode", isOn: $darkMode)
            }
            Spacer().frame(height: 8)
        }
        .padding(.horizontal, 24)
    }

    // MARK: - 3D Visualizer Section

    private var visualizerSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionTitle("3D Visualizer")
            if showAlwaysOnBlindSpotMonitorToggle {
                SettingsToggleRow(label: "Always On Blind-Spot Monitor", isOn: $alwaysOnBlindSpotMonitor)
            }
            if showRenderQualityControl {
                renderQualityRow
            }
            Spacer().frame(height: 8)
        }
        .padding(.horizontal, 24)
    }

    private var renderQualityRow: some View {
        // Label above the picker when both don't fit on one line (large text).
        ViewThatFits(in: .horizontal) {
            HStack {
                renderQualityLabel
                Spacer(minLength: 12)
                RenderQualityPicker(selected: $renderQuality)
                    .layoutPriority(1)
            }
            VStack(alignment: .leading, spacing: 8) {
                renderQualityLabel
                RenderQualityPicker(selected: $renderQuality)
            }
        }
        .padding(.vertical, 4)
    }

    private var renderQualityLabel: some View {
        Text("Render Quality")
            .foregroundColor(.white)
            .dashFont(16)
    }

    // MARK: - Developer Section

    private var developerSection: some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionTitle("Developer")

            DataSourceRow()

            #if DEBUG
            // Developer tools are for builds from Xcode only.
            Button {
                pickingRiveFile = true
            } label: {
                HStack {
                    Text("Load Rive File")
                        .foregroundColor(.white)
                        .dashFont(16)
                    Spacer()
                    Image(systemName: "chevron.right")
                        .foregroundColor(mutedText)
                        .dashFont(14, weight: .medium)
                        .accessibilityHidden(true)
                }
                .frame(minHeight: 44)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            if loadedRiveFile && selectedDashboardId == devRiveDashboardId {
                loadedLabel
            }

            Text("Load dash app from URL")
                .foregroundColor(.white)
                .dashFont(16)
                .padding(.top, 8)
            HStack(spacing: 8) {
                TextField("Load dash app from URL", text: $devUrlDraft,
                          prompt: Text(verbatim: "http://192.168.1.10:5173").foregroundColor(mutedText))
                    .foregroundColor(.white)
                    .dashFont(15)
                    .keyboardType(.URL)
                    .textContentType(.URL)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .submitLabel(.go)
                    .focused($devUrlFocused)
                    .onSubmit(loadDevUrl)
                    .padding(.horizontal, 12)
                    .frame(minHeight: 44)
                    .background(Color(white: 0.1))
                    .clipShape(RoundedRectangle(cornerRadius: 8))
                // Styled inside the label so the whole capsule is tappable.
                Button(action: loadDevUrl) {
                    Text("Load")
                        .dashFont(15, weight: .medium)
                        .foregroundColor(.dashOnAccent)
                        .padding(.horizontal, 16)
                        .frame(minHeight: 44)
                        .background(dashGreen)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .buttonStyle(.plain)
            }
            if devUrlInvalid {
                Text("Enter a valid http(s) URL")
                    .foregroundColor(.red)
                    .dashFont(13)
            } else if loadedDevUrl == devUrlDraft && selectedDashboardId == devUrlDashboardId {
                loadedLabel
            }
            #endif
            Spacer().frame(height: 8)
        }
        .padding(.horizontal, 24)
    }

    private var loadedLabel: some View {
        Label("Loaded. Tap Drive to open it.", systemImage: "checkmark.circle.fill")
            .foregroundColor(dashGreen)
            .dashFont(13)
    }

    private func showDevHintOnce() {
        guard !devUrlHintShown else { return }
        devUrlHintShown = true
        showingDevUrlHint = true
    }

    private func loadDevUrl() {
        var raw = devUrlDraft.trimmingCharacters(in: .whitespacesAndNewlines)
        if !raw.contains("://") { raw = "http://" + raw }
        guard let url = URL(string: raw), ["http", "https"].contains(url.scheme?.lowercased()),
              url.host?.isEmpty == false else {
            devUrlInvalid = true
            return
        }
        devUrlInvalid = false
        devUrlFocused = false
        devUrlDraft = raw
        devDashboardUrl = raw
        selectedDashboardId = devUrlDashboardId
        loadedDevUrl = raw
        showDevHintOnce()
    }

    // MARK: - Replay onboarding

    /// Disconnects, clears the completed flag and re-presents the onboarding
    /// cover (mirrors the Android "Replay onboarding" settings entry).
    private var replayOnboardingRow: some View {
        Button {
            connectionVM.disconnect()
            onboardingCompleted = false
            connectionVM.onboardingRequested = true
        } label: {
            HStack {
                Text("Replay onboarding")
                    .foregroundColor(.white)
                    .dashFont(16)
                Spacer()
                Image(systemName: "chevron.right")
                    .foregroundColor(mutedText)
                    .dashFont(14, weight: .medium)
                    .accessibilityHidden(true)
            }
            // The whole row is the tap target (was only the text).
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .padding(.horizontal, 24)
    }

    // MARK: - Version

    private var versionRow: some View {
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "–"
        let build = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "–"
        let label = Text("Version")
            .foregroundColor(.white)
        let value = Text("\(version) (\(build))")
            .foregroundColor(mutedText)
        // Value under the label when both don't fit on one line (large text).
        return ViewThatFits(in: .horizontal) {
            HStack {
                label
                Spacer()
                value
            }
            VStack(alignment: .leading, spacing: 2) {
                label
                value
            }
        }
        .dashFont(16)
        .accessibilityElement(children: .combine)
        .padding(.horizontal, 24)
        .padding(.vertical, 12)
    }

    // MARK: - Helpers

    private func sectionTitle(_ title: LocalizedStringKey) -> some View {
        Text(title)
            .foregroundColor(mutedText)
            .dashFont(16, weight: .medium)
            .padding(.top, 8)
            .padding(.bottom, 4)
            .accessibilityAddTraits(.isHeader)
    }
}

// MARK: - Toggle Row

private struct SettingsToggleRow: View {
    let label: LocalizedStringKey
    @Binding var isOn: Bool

    var body: some View {
        // The visible text is the toggle's label, so VoiceOver reads one
        // element ("Autostart, Switch button, Off") and the text can wrap.
        Toggle(isOn: $isOn) {
            Text(label)
                .foregroundColor(.white)
                .dashFont(16)
        }
        .tint(Color(red: 0x5C / 255.0, green: 0xBD / 255.0, blue: 0x68 / 255.0))
        .padding(.vertical, 4)
    }
}

// MARK: - Render Quality Picker

private struct RenderQualityPicker: View {
    @Binding var selected: Int

    private let options: [(Int, LocalizedStringKey)] = [(1, "Low"), (2, "Medium"), (3, "High")]
    private let accent = Color(red: 0x5C / 255.0, green: 0xBD / 255.0, blue: 0x68 / 255.0)
    /// The label size after Dynamic Type, to keep shrunk labels at 11 pt or more.
    @ScaledMetric(relativeTo: .footnote) private var labelSize: CGFloat = 13

    var body: some View {
        HStack(spacing: 0) {
            ForEach(options, id: \.0) { value, label in
                Button {
                    selected = value
                } label: {
                    Text(label)
                        .dashFont(13, weight: .medium)
                        .lineLimit(1)
                        .minimumScaleFactor(min(1, 11 / labelSize))
                        .foregroundColor(selected == value ? .dashOnAccent : .dashTextSecondary)
                        .padding(.horizontal, 14)
                        .padding(.vertical, 8)
                        .background(selected == value ? accent : Color.clear)
                        .clipShape(RoundedRectangle(cornerRadius: 8))
                }
                .accessibilityAddTraits(selected == value ? .isSelected : [])
            }
        }
        .background(Color(white: 0.18))
        .clipShape(RoundedRectangle(cornerRadius: 8))
    }
}
