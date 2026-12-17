import SwiftUI

/// Developer setting to pick the data source (DashKit, Demo) or disconnect.
/// Separate view so 25 Hz dash updates don't rebuild the open Menu (taps get dropped).
struct DataSourceRow: View {
    @Environment(ConnectionViewModel.self) var connectionVM

    var body: some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack {
                Text("Data source")
                    .foregroundColor(.white)
                    .font(.system(size: 16))
                Spacer()
                Menu {
                    if isIdle {
                        Button("DashKit") { connectionVM.connectDashKit() }
                        Button("Demo") { connectionVM.connectDemo() }
                    } else {
                        Button("Disconnect") { connectionVM.disconnect() }
                    }
                } label: {
                    HStack(spacing: 4) {
                        Text(stateLabel)
                            .foregroundColor(.dashTextMuted)
                            .font(.system(size: 14))
                        Image(systemName: "chevron.up.chevron.down")
                            .font(.system(size: 11))
                            .foregroundColor(.dashTextMuted)
                    }
                    .frame(height: 36)
                }
            }
            if case .error(let message) = connectionVM.connectionStatus {
                Text(message)
                    .foregroundColor(.dashError)
                    .font(.system(size: 12))
            }
        }
    }

    private var isIdle: Bool {
        switch connectionVM.connectionStatus {
        case .disconnected, .error: return true
        case .connecting, .connected: return false
        }
    }

    private var stateLabel: LocalizedStringKey {
        let name = connectionVM.activeSourceType?.displayName ?? ""
        switch connectionVM.connectionStatus {
        case .connected: return "\(name) connected"
        case .connecting: return "Connecting to \(name)…"
        case .disconnected, .error: return "Not connected"
        }
    }
}
