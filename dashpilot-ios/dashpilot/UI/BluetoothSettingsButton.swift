import SwiftUI
import UIKit

/// "Open Settings" next to a DashKit error caused by denied Bluetooth access,
/// so the error is not a dead end. Other causes need no button: Bluetooth off
/// is fixed in Control Center, which apps cannot open.
struct BluetoothSettingsButton: View {
    let issue: DashKitBleIssue?

    @Environment(\.openURL) private var openURL

    var body: some View {
        if issue == .unauthorized, let url = URL(string: UIApplication.openSettingsURLString) {
            Button { openURL(url) } label: {
                Text("Open Settings")
                    .dashFont(14, weight: .semibold)
                    .foregroundColor(.dashAccent)
                    // 44 pt tall tap target without moving the text: the
                    // padding is taken back from the layout below.
                    .padding(.vertical, 12)
                    .contentShape(Rectangle())
            }
            .padding(.vertical, -12)
        }
    }
}
