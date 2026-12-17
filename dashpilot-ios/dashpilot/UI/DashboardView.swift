import SwiftUI

struct DashboardView: View {

    let dashboardType: String
    let dashboardUrl: String
    var isPreview = false

    @Environment(ConnectionViewModel.self) var connectionVM
    @Environment(\.dismiss) private var dismiss
    @Environment(\.accessibilityVoiceOverEnabled) private var voiceOverEnabled

    /// This view's own subscription, recreated on every dashboard switch. The
    /// web view's coordinator consumes it and cancels it when it is torn down.
    @State private var dashStream: AsyncStream<DashState>?

    /// Set after the first swipe; nil means "show what the route passed in".
    @State private var swipedDashboard: DashboardConfig?
    @State private var switchedToName: String?
    @State private var dashAppEditing = false
    @State private var nameOverlayDismiss: Task<Void, Never>?
    @State private var doneVisible = false
    @State private var doneHide: Task<Void, Never>?
    /// Read from the full-screen dashboard; views that ignore the safe area
    /// see zero insets themselves.
    @State private var safeInsets = EdgeInsets()

    private static let swipeableDashboards = availableDashboards.filter { $0.type == .web || $0.type == .rive }

    private var currentType: String { swipedDashboard?.type.rawValue ?? dashboardType }
    private var currentUrl: String { swipedDashboard?.url ?? dashboardUrl }

    private var canSwitch: Bool {
        !isPreview && Self.swipeableDashboards.count > 1 && currentType != DashboardType.devRive.rawValue
    }

    /// A new layout to read while driving is a distraction, so switching waits
    /// until the car stands still. Read only from actions, never from `body`,
    /// so 25 Hz telemetry doesn't re-render this view.
    private var carIsMoving: Bool {
        guard connectionVM.activeSourceType != .demo else { return false }
        return (connectionVM.latestDashState?.carState.egoSpeed ?? 0) > 0
    }

    var body: some View {
        ZStack(alignment: .topLeading) {
            Group {
                if let dashStream {
                    switch currentType {
                    case DashboardType.web.rawValue:
                        WebDashView(url: currentUrl, incomingMessages: dashStream,
                                    onEditingChange: { dashAppEditing = $0 })
                            .id(currentUrl)
                    case DashboardType.rive.rawValue:
                        RiveDashView(source: Bundle.main.url(forResource: currentUrl, withExtension: "riv"),
                                     gpuCanvas: riveDashboardRequiresGpuCanvas(url: currentUrl),
                                     incomingMessages: dashStream)
                            .id(currentUrl)
                    case DashboardType.devRive.rawValue:
                        // A developer-loaded file has no manifest, so it always gets GPU Canvas.
                        RiveDashView(source: DevRiveFile.url, gpuCanvas: true, incomingMessages: dashStream)
                    default:
                        Text("Unsupported dashboard type: \(currentType)")
                            .foregroundColor(.white)
                    }
                } else {
                    Color.black
                }
            }

            if let switchedToName {
                Text(switchedToName)
                    .dashFont(15, weight: .medium)
                    .foregroundColor(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 8)
                    .background(Color.black.opacity(0.4))
                    .clipShape(Capsule())
                    .frame(maxWidth: .infinity, alignment: .center)
                    .padding(.top, 16)
                    .transition(.opacity)
            }
        }
        .contentShape(Rectangle())
        .gesture(
            DragGesture(minimumDistance: 30)
                .onEnded { value in
                    let dx = value.translation.width
                    // A drag from the left edge is the system back swipe.
                    guard value.startLocation.x > 40 else { return }
                    guard abs(dx) > 60, abs(dx) > abs(value.translation.height) else { return }
                    switchDashboard(step: dx < 0 ? 1 : -1)
                },
            // Suspended while a dash-app's own editor is open, so dragging a
            // widget does not swipe to the next dashboard.
            including: dashAppEditing ? .subviews : .all
        )
        .ignoresSafeArea()
        .overlay(alignment: .topLeading) {
            // The preview brings its own Close button.
            if !isPreview {
                exitControl
            }
        }
        .accessibilityAction(.escape) {
            if !isPreview { dismiss() }
        }
        .toolbar(.hidden, for: .navigationBar)
        .statusBar(hidden: true)
        .persistentSystemOverlays(.hidden)
        .onAppear {
            if dashStream == nil {
                dashStream = connectionVM.dashStateStream()
            }
            // Show the way out at first, then keep the dashboard clear.
            if !isPreview {
                revealDone()
                OrientationLock.lockCurrentLandscape()
            }
        }
        .onGeometryChange(for: EdgeInsets.self) { $0.safeAreaInsets } action: { safeInsets = $0 }
        .onGeometryChange(for: Bool.self) { $0.size.width > $0.size.height } action: { landscape in
            if landscape && !isPreview { OrientationLock.lockCurrentLandscape() }
        }
        .onDisappear {
            doneHide?.cancel()
            if !isPreview { OrientationLock.unlock() }
        }
    }

    /// A round back button that fades out after a few seconds. Tapping where it
    /// was brings it back; only that spot is taken from the dashboard, whose
    /// own taps and long presses keep working everywhere else. It sits where
    /// the status bar would be (hidden here), so it never covers the speed.
    @ViewBuilder
    private var exitControl: some View {
        if safeInsets.top < 1, safeInsets.leading < 1, safeInsets.trailing >= 52 {
            // Foldables such as iPhone Duo keep the status bar in a strip on
            // the trailing side, and the dashboard leaves it empty. Back sits
            // in its middle, clear of the camera in every pose, and a tap
            // anywhere in the strip brings it back.
            exitArea(alignment: .center)
                .frame(width: safeInsets.trailing)
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .trailing)
                .ignoresSafeArea()
        } else {
            // The top leading corner, beside the Dynamic Island. Only the top
            // is ignored: in landscape the sides keep clear of the island.
            exitArea(alignment: .topLeading, buttonInset: true)
                .frame(width: 72, height: 72)
                .ignoresSafeArea(edges: .top)
        }
    }

    private func exitArea(alignment: Alignment, buttonInset: Bool = false) -> some View {
        Group {
            if doneVisible || voiceOverEnabled {
                exitButton
                    .padding(.leading, buttonInset ? 16 : 0)
                    .padding(.top, buttonInset ? 8 : 0)
            } else {
                Color.clear
                    .contentShape(Rectangle())
                    .onTapGesture { revealDone() }
                    .accessibilityHidden(true)
            }
        }
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: alignment)
    }

    private var exitButton: some View {
        Button {
            dismiss()
        } label: {
            Image(systemName: "chevron.backward")
                .dashFont(17, weight: .semibold)
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.glass)
        .buttonBorderShape(.circle)
        .accessibilityLabel("Back")
        .accessibilityActions {
            if canSwitch {
                Button("Next Dashboard") { switchDashboard(step: 1) }
                Button("Previous Dashboard") { switchDashboard(step: -1) }
            }
        }
        .transition(.opacity)
    }

    private func revealDone() {
        doneHide?.cancel()
        withAnimation(.easeOut(duration: 0.2)) { doneVisible = true }
        doneHide = Task {
            try? await Task.sleep(for: .seconds(4))
            guard !Task.isCancelled else { return }
            withAnimation(.easeIn(duration: 0.3)) { doneVisible = false }
        }
    }

    private func switchDashboard(step: Int) {
        guard !isPreview else { return }
        let dashboards = Self.swipeableDashboards
        guard dashboards.count > 1, currentType != DashboardType.devRive.rawValue else { return }
        guard let currentIndex = dashboards.firstIndex(where: { $0.url == currentUrl }) else { return }
        guard !carIsMoving else {
            showPill(String(localized: "Stop the car to switch dashboards."))
            return
        }

        let next = dashboards[(currentIndex + step + dashboards.count) % dashboards.count]
        swipedDashboard = next
        dashStream = connectionVM.dashStateStream()
        UserDefaults.standard.set(next.id, forKey: DisplaySettings.keySelectedDashboardId)
        showPill(next.name)
    }

    /// Briefly shows `text` at the top (a fade, so it suits Reduce Motion too)
    /// and has VoiceOver read it.
    private func showPill(_ text: String) {
        AccessibilityNotification.Announcement(text).post()
        nameOverlayDismiss?.cancel()
        withAnimation(.easeIn(duration: 0.15)) { switchedToName = text }
        nameOverlayDismiss = Task {
            try? await Task.sleep(for: .seconds(1.5))
            guard !Task.isCancelled else { return }
            withAnimation(.easeOut(duration: 0.4)) { switchedToName = nil }
        }
    }
}
