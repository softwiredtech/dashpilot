import SwiftUI

/// Home screen header: the DashKit puck logo whose status LED shows the
/// connection (green when connected, an empty grey ring otherwise), next to
/// the source name and status. When nothing is connected, a tap retries
/// DashKit, the only source a regular user has. Switching sources lives in
/// Settings › Developer (`DataSourceRow`).
struct ConnectionStatusBar: View {
    @Environment(ConnectionViewModel.self) var connectionVM
    @Environment(\.openURL) private var openURL

    var body: some View {
        Button {
            // Denied Bluetooth needs Settings, not another connect attempt.
            if connectionVM.connectionIssue == .unauthorized,
               let url = URL(string: UIApplication.openSettingsURLString) {
                openURL(url)
            } else {
                connectionVM.connectDashKit()
            }
        } label: {
            HStack(spacing: 10) {
                DashKitLogo(connected: connectionVM.connectionStatus == .connected)
                VStack(alignment: .leading, spacing: 1) {
                    Text(sourceName)
                        .foregroundColor(.white)
                        .dashFont(15, weight: .semibold)
                    Text(statusText)
                        .foregroundColor(isError ? .dashError : .dashTextMuted)
                        .dashFont(12)
                        .lineLimit(2)
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        // Not `.disabled`: that would dim the logo and text while connected.
        .allowsHitTesting(isIdle)
    }

    private var sourceName: String {
        connectionVM.activeSourceType?.displayName ?? DataSourceType.dashkit.displayName
    }

    private var isIdle: Bool {
        switch connectionVM.connectionStatus {
        case .disconnected, .error: return true
        case .connecting, .connected: return false
        }
    }

    private var isError: Bool {
        if case .error = connectionVM.connectionStatus { return true }
        return false
    }

    private var statusText: LocalizedStringKey {
        switch connectionVM.connectionStatus {
        case .connected: return "Connected"
        case .connecting: return "Connecting…"
        case .disconnected: return "Not connected"
        case .error:
            switch connectionVM.connectionIssue {
            case .unauthorized: return "Bluetooth access is off — tap to open Settings"
            case .poweredOff: return "Bluetooth is off — turn it on in Control Center"
            default: return "Connection failed — tap to retry"
            }
        }
    }
}

/// Small version of the onboarding `DevicePuck`: a dark puck with its status
/// LED in the upper-right quadrant.
private struct DashKitLogo: View {
    let connected: Bool

    var body: some View {
        ZStack {
            Circle()
                .fill(
                    LinearGradient(
                        colors: [Color(white: 0.18), Color(white: 0.08)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
                .overlay(Circle().strokeBorder(Color.white.opacity(0.12), lineWidth: 1))
            led.offset(x: 7, y: -5)
        }
        .frame(width: 36, height: 36)
        .animation(.easeInOut(duration: 0.25), value: connected)
    }

    @ViewBuilder
    private var led: some View {
        if connected {
            Circle()
                .fill(Color.dashAccent)
                .frame(width: 6, height: 6)
                .shadow(color: .dashAccent.opacity(0.8), radius: 3)
        } else {
            Circle()
                .strokeBorder(Color.dashDisabled, lineWidth: 1.5)
                .frame(width: 6, height: 6)
        }
    }
}
