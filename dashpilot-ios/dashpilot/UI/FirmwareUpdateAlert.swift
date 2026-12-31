import SwiftUI

struct FirmwareUpdateAlert: ViewModifier {

    @Environment(ConnectionViewModel.self) private var connectionVM
    let canShow: Bool
    let onInstallStarted: () -> Void

    @State private var dismissedVersion: String?

    private var connected: Bool {
        connectionVM.bleManager?.connectionState == .connected
    }

    private var pendingManifest: FirmwareManifest? {
        guard canShow, connected,
              let updateManager = connectionVM.firmwareUpdateManager,
              case .available(let manifest) = updateManager.check,
              case .idle = updateManager.otaState,
              !updateManager.otaInProgress,
              !updateManager.localFirmware,
              updateManager.installedVersion != nil,
              manifest.version != dismissedVersion
        else { return nil }
        return manifest
    }

    func body(content: Content) -> some View {
        let manifest = pendingManifest
        content
            .task(id: connected) {
                guard connected, let updateManager = connectionVM.firmwareUpdateManager else { return }
                updateManager.start()
                await updateManager.checkForUpdate()
            }
            .alert(
                "DashKit firmware update",
                isPresented: Binding(
                    get: { manifest != nil },
                    set: { if !$0 { dismissedVersion = manifest?.version } }
                ),
                presenting: manifest
            ) { manifest in
                Button("Install update") {
                    guard let updateManager = connectionVM.firmwareUpdateManager else { return }
                    Task { await updateManager.install(manifest) }
                    onInstallStarted()
                }
                Button("Later", role: .cancel) {}
            } message: { manifest in
                Text("Version \(manifest.version) is available")
            }
    }
}
