import SwiftUI

/// Says why live values are missing and offers to connect. Also shows the
/// connection error, if there is one.
struct ConnectionStatusNote: View {
    let message: LocalizedStringKey
    @Environment(ConnectionViewModel.self) private var connectionVM

    var body: some View {
        HStack(spacing: 12) {
            switch connectionVM.connectionStatus {
            case .connecting:
                ProgressView()
                    .tint(.dashTextMuted)
                Text("Connecting…")
                    .foregroundColor(.dashTextMuted)
                    .dashFont(15)
                Spacer(minLength: 0)
            case .error(let error):
                Image(systemName: "exclamationmark.triangle.fill")
                    .foregroundColor(.dashError)
                    .accessibilityHidden(true)
                Text(error)
                    .foregroundColor(.white)
                    .dashFont(15)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                // Denied Bluetooth needs Settings, not another connect attempt.
                if connectionVM.connectionIssue == .unauthorized {
                    BluetoothSettingsButton(issue: connectionVM.connectionIssue)
                        .frame(minHeight: 44)
                        .padding(.horizontal, 12)
                } else {
                    connectButton
                }
            case .disconnected, .connected:
                Image(systemName: "antenna.radiowaves.left.and.right.slash")
                    .foregroundColor(.dashTextMuted)
                    .accessibilityHidden(true)
                Text(message)
                    .foregroundColor(.white)
                    .dashFont(15)
                    .fixedSize(horizontal: false, vertical: true)
                Spacer(minLength: 0)
                connectButton
            }
        }
        .padding(.leading, 16)
        .padding(.trailing, 4)
        .padding(.vertical, 4)
        .frame(maxWidth: .infinity, minHeight: 52, alignment: .leading)
        .background(Color.dashSurface)
        .clipShape(RoundedRectangle(cornerRadius: DashMetrics.corner))
    }

    private var connectButton: some View {
        Button {
            connectionVM.connectDashKit()
        } label: {
            Text("Connect")
                .dashFont(15, weight: .semibold)
                .foregroundColor(.dashAccent)
                .padding(.horizontal, 12)
                .frame(minWidth: 44, minHeight: 44)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
