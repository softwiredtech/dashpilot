//
//  dashpilotApp.swift
//  dashpilot
//
//  Created by Pál Gábor on 2026. 03. 24..
//

import SwiftUI

@main
struct dashpilotApp: App {

    @Environment(\.scenePhase) private var scenePhase
    // Lets the driving dashboard hold its orientation (see OrientationLock).
    @UIApplicationDelegateAdaptor(OrientationLockAppDelegate.self) private var orientationLockDelegate

    @State private var connectionVM = ConnectionViewModel()
    @State private var navigationPath = NavigationPath()
    @State private var selectedTab = 0
    @State private var dashboardVisible = false
    @State private var dashboardPreviewPresented = false
    @State private var cameraOnTrailingEdge = false
    @State private var hasHinge = false
    @State private var autoStartGate = AutoStartDriveGate()
    @AppStorage(DisplaySettings.keyAutoStartDrive) private var autoStartDrive = false

    @AppStorage(ConnectionViewModel.onboardingCompletedKey)
    private var onboardingCompleted = false

    /// The first `.active` scene phase is the cold launch, which is handled by
    /// `startupAutoConnect()`; only later activations are "foregrounded".
    @State private var sawFirstActivation = false

    init() {
        let webIds = availableDashboards.filter { $0.type == .web }.map { $0.id }
        let riveIds = availableDashboards.filter { $0.type == .rive }.map { $0.id }
        setLoadedManifests(
            ManifestLoader.loadFromBundle(dashboardIds: webIds, folderPrefix: "web")
                .merging(ManifestLoader.loadFromBundle(dashboardIds: riveIds, folderPrefix: "rive", optional: true)) { web, _ in web }
        )
    }

    private var keepScreenAwake: Bool {
        dashboardVisible
            || dashboardPreviewPresented
            || (connectionVM.firmwareUpdateManager?.otaInProgress ?? false)
    }

    var body: some Scene {
        WindowGroup {
            GeometryReader { geometry in
                let landscape = geometry.size.width > geometry.size.height
                // Portrait uses the iOS tab bar. Landscape uses the app's side rail,
                // since the iOS bar would sit at the bottom and take height a car
                // mount can't spare. Foldables such as iPhone Duo keep the iOS bar:
                // iOS puts it in the status strip on the side.
                let systemTabBar = !landscape || hasHinge
                HStack(spacing: 0) {
                    // The dashboard is full screen: its own .toolbar(.hidden) does not
                    // win over the tab's setting, so it is folded in here.
                    mainTabs(systemTabBar: systemTabBar && !dashboardVisible)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                    if !systemTabBar && !dashboardVisible {
                        AppNavigationRail(selection: $selectedTab, onReselect: popToRoot)
                    }
                }
                // The trailing safe area only matters when the Dynamic Island is on
                // that side; otherwise the rail runs right up to the screen edge.
                .ignoresSafeArea(
                    .container,
                    edges: !systemTabBar && !cameraOnTrailingEdge ? .trailing : []
                )
                .background(HingeDetector(hasHinge: $hasHinge))
                .onChange(of: geometry.size, initial: true) { _, _ in
                    cameraOnTrailingEdge = Self.isCameraOnTrailingEdge()
                }
                // A 180° turn between the two landscapes keeps the size unchanged.
                .onReceive(NotificationCenter.default.publisher(for: UIDevice.orientationDidChangeNotification)) { _ in
                    DispatchQueue.main.asyncAfter(deadline: .now() + 0.1) {
                        cameraOnTrailingEdge = Self.isCameraOnTrailingEdge()
                    }
                }
            }
            .background(Color.dashBackground.ignoresSafeArea())
            .overlay(alignment: .bottom) {
                if let message = connectionVM.haMessage {
                    Text(message)
                        .font(.system(size: 14, weight: .medium))
                        .foregroundColor(.white)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(Color.dashSurfaceSelected)
                        .clipShape(Capsule())
                        // Clears the tab bar.
                        .padding(.bottom, 80)
                        .transition(.opacity)
                        .allowsHitTesting(false)
                }
            }
            .animation(.easeInOut(duration: 0.2), value: connectionVM.haMessage)
            .tint(.dashAccent)
            .environment(connectionVM)
            .environment(\.dashboardPreviewPresented, $dashboardPreviewPresented)
            .task { connectionVM.startupAutoConnect() }
            .task(id: connectionVM.connectionStatus == .connected) {
                var previousGear: Float?
                for await state in connectionVM.dashStateStream() {
                    let gear = state.carState.gear
                    guard gear != previousGear else { continue }
                    previousGear = gear
                    startDriveIfNeeded(gear: gear)
                }
            }
            .onChange(of: connectionVM.connectionStatus == .connected && FirmwareFeatures.shared.supports(.regenLimit)) { _, ready in
                if ready { connectionVM.syncRegenBindings() }
            }
            .onChange(of: autoStartDrive) { _, _ in
                startDriveIfNeeded(gear: connectionVM.latestDashState?.carState.gear)
            }
            .onChange(of: dashboardPreviewPresented) { _, _ in
                startDriveIfNeeded(gear: connectionVM.latestDashState?.carState.gear)
            }
            .onChange(of: connectionVM.connectionStatus) { _, _ in
                startDriveIfNeeded(gear: connectionVM.latestDashState?.carState.gear)
            }
            .onChange(of: connectionVM.onboardingRequested) { _, _ in
                startDriveIfNeeded(gear: connectionVM.latestDashState?.carState.gear)
            }
            .fullScreenCover(isPresented: Binding(
                get: { connectionVM.onboardingRequested },
                set: { connectionVM.onboardingRequested = $0 }
            )) {
                OnboardingView(
                    onFinish: { completeOnboarding() },
                    onSkip: { completeOnboarding() }
                )
                .environment(connectionVM)
            }
            .onChange(of: keepScreenAwake, initial: true) { _, awake in
                UIApplication.shared.isIdleTimerDisabled = awake
            }
            .onChange(of: scenePhase) { _, phase in
                guard phase == .active else { return }
                startDriveIfNeeded(gear: connectionVM.latestDashState?.carState.gear)
                if !sawFirstActivation {
                    sawFirstActivation = true
                    return
                }
                connectionVM.onAppForegrounded()
            }
        }
    }

    /// `systemTabBar` shows the iOS tab bar; otherwise it is hidden on every
    /// tab and `AppNavigationRail` stands in for it.
    private func mainTabs(systemTabBar: Bool) -> some View {
        TabView(selection: $selectedTab) {
            NavigationStack(path: $navigationPath) {
                HomeView(navigationPath: $navigationPath)
                    .navigationDestination(for: AppRoute.self) { destination($0) }
            }
            .toolbar(systemTabBar ? .automatic : .hidden, for: .tabBar)
            .tabItem { Label("Drive", systemImage: "car.fill") }
            .tag(0)

            NavigationStack {
                ControlsView(isRoot: true)
                    .navigationDestination(for: AppRoute.self) { destination($0) }
            }
            .toolbar(systemTabBar ? .automatic : .hidden, for: .tabBar)
            .tabItem { Label("Commands", systemImage: "slider.horizontal.3") }
            .tag(1)

            NavigationStack {
                AutomationsView(isRoot: true)
                    .navigationDestination(for: AppRoute.self) { destination($0) }
            }
            .toolbar(systemTabBar ? .automatic : .hidden, for: .tabBar)
            .tabItem { Label("Automations", systemImage: "sparkles") }
            .tag(2)

            NavigationStack {
                SettingsView(isRoot: true)
                    .navigationDestination(for: AppRoute.self) { destination($0) }
            }
            .toolbar(systemTabBar ? .automatic : .hidden, for: .tabBar)
            .tabItem { Label("Settings", systemImage: "gearshape.fill") }
            .tag(3)
        }
    }

    @ViewBuilder
    private func destination(_ route: AppRoute) -> some View {
        switch route {
        case .dashboardSelection:
            DashboardSelectionView()
        case .dashboard(let type, let url):
            DashboardView(dashboardType: type, dashboardUrl: url)
                .toolbar(.hidden, for: .tabBar)
                .onAppear { dashboardVisible = true }
                .onDisappear { dashboardVisible = false }
        case .settings:
            SettingsView()
        case .dashKitSettings:
            SettingsView(initialTab: 1)
        case .themePicker:
            ThemePickerView()
        case .battery:
            BatteryView()
        case .climate:
            ClimateView()
        case .automations:
            AutomationsView()
        case .controls:
            ControlsView()
        }
    }

    private func startDriveIfNeeded(gear: Float?) {
        guard autoStartGate.shouldStart(
            enabled: autoStartDrive,
            connected: connectionVM.connectionStatus == .connected,
            gear: gear,
            canNavigate: scenePhase == .active && !connectionVM.onboardingRequested,
            dashboardVisible: dashboardVisible,
            previewVisible: dashboardPreviewPresented
        ) else { return }
        let dashboard = selectedDashboard()
        navigationPath = NavigationPath([
            AppRoute.dashboard(type: dashboard.type.rawValue, url: dashboard.url)
        ])
        selectedTab = 0
    }

    /// Tapping the selected Drive tab again returns it to the home screen.
    /// In `.landscapeLeft` the top of the device, and with it the Dynamic Island
    /// or notch, is on the right-hand (trailing) side of the screen.
    private static func isCameraOnTrailingEdge() -> Bool {
        let scene = UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }
            .first { $0.activationState == .foregroundActive } ?? UIApplication.shared.connectedScenes
            .compactMap { $0 as? UIWindowScene }.first
        return scene?.effectiveGeometry.interfaceOrientation == .landscapeLeft
    }

    private func popToRoot(_ tab: Int) {
        if tab == 0 { navigationPath = NavigationPath() }
    }

    /// Both Finish and Skip mark onboarding done so it never auto-triggers again.
    private func completeOnboarding() {
        onboardingCompleted = true
        connectionVM.onboardingRequested = false
    }
}

/// Reports whether the device has a hinge, i.e. is a foldable such as iPhone Duo.
/// `UIHingeInteraction` is new in the iOS 27.1 SDK; older SDKs (CI) build without it.
private struct HingeDetector: UIViewRepresentable {
    @Binding var hasHinge: Bool

    func makeUIView(context: Context) -> UIView {
        let view = UIView()
        view.isUserInteractionEnabled = false
        #if canImport(UIKit, _version: 9127.0.85)
        if #available(iOS 27.1, *) {
            let binding = $hasHinge
            view.addInteraction(UIHingeInteraction { _, update in
                // `hinge` is nil off foldables, and when the view leaves a
                // hierarchy that reports hinges.
                if let hinge = update.hinge, hinge.status != .unknown, !binding.wrappedValue {
                    binding.wrappedValue = true
                }
            })
        }
        #endif
        return view
    }

    func updateUIView(_ uiView: UIView, context: Context) {}
}

/// The app's side rail for landscape, where the iOS tab bar would take height
/// at the bottom. Matches the Android rail.
private struct AppNavigationRail: View {
    @Binding var selection: Int
    let onReselect: (Int) -> Void

    private let labels: [LocalizedStringKey] = ["Drive", "Commands", "Automations", "Settings"]
    private let icons = ["car.fill", "slider.horizontal.3", "sparkles", "gearshape.fill"]

    var body: some View {
        VStack(spacing: 8) {
            Spacer(minLength: 0)
            items
            Spacer(minLength: 0)
        }
        .padding(.horizontal, 2)
        .padding(.vertical, 8)
        .frame(width: 72)
        .frame(maxHeight: .infinity)
        // Fills the trailing safe area too (when there is one, see the
        // caller), so the rail runs to the screen edge like on Android.
        .background(Color.dashSurface.ignoresSafeArea(edges: [.top, .bottom, .trailing]))
        // VoiceOver reads it as a tab bar ("Tab, 1 of 4").
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isTabBar)
    }

    private var items: some View {
        ForEach(labels.indices, id: \.self) { index in
            Button {
                if selection == index {
                    onReselect(index)
                } else {
                    selection = index
                }
            } label: {
                VStack(spacing: 4) {
                    Image(systemName: icons[index])
                        .font(.system(size: 18))
                        .frame(width: 52, height: 30)
                        // The label names the tab; the symbol name is noise.
                        .accessibilityHidden(true)
                        .background {
                            if selection == index {
                                Capsule().fill(Color.dashAccent.opacity(0.14))
                            }
                        }
                    Text(labels[index])
                        .font(.system(size: 11, weight: .medium))
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                }
                .foregroundColor(selection == index ? .dashAccent : .dashTextMuted)
                .frame(maxWidth: .infinity, minHeight: 56)
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel(Text(labels[index]))
            .accessibilityAddTraits(selection == index ? .isSelected : [])
            // Like the system tab bar: a long press shows the item enlarged at
            // accessibility text sizes, instead of growing the bar.
            .accessibilityShowsLargeContentViewer {
                Image(systemName: icons[index])
                Text(labels[index])
            }
        }
    }
}
