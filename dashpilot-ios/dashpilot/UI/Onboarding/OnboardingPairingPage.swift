import CoreBluetooth
import SwiftUI

/// First onboarding page: pairs the nearby DashKit (port of the Android
/// `PairingPage`). The CTA drives the real connection through
/// `ConnectionViewModel`; the page watches `connectionStatus` to flip the
/// pairing state. Unlike Android it also has a failure state, because DashKit
/// rejects new phones while its pairing window is closed. The CTA is also the
/// first Bluetooth use, so iOS asks for access here, after the explanation.
struct OnboardingPairingPage: View {

    @Environment(ConnectionViewModel.self) private var connectionVM
    @Environment(\.openURL) private var openURL

    @Binding var state: PairingState
    let onAdvance: () -> Void

    var body: some View {
        OnboardingPageScaffold(
            title: title,
            subtitle: subtitle
        ) {
            DevicePuck(state: state)
                .frame(width: 220, height: 220)
        } extra: {
            EmptyView()
        } cta: {
            OnboardingPrimaryButton(
                label: ctaLabel,
                systemImage: ctaIcon,
                showSpinner: state == .searching,
                enabled: state != .searching
            ) {
                switch state {
                case .failed where issue == .unauthorized:
                    if let url = URL(string: UIApplication.openSettingsURLString) { openURL(url) }
                case .idle, .failed:
                    state = .searching
                    connectionVM.connectDashKit()
                case .searching:
                    break
                case .paired:
                    onAdvance()
                }
            }
        }
        .onAppear {
            if connectionVM.connectionStatus == .connected { state = .paired }
        }
        .onChange(of: connectionVM.connectionStatus) { _, status in
            switch status {
            case .connected:
                if state != .paired { state = .paired }
            case .error:
                if state == .searching { state = .failed }
            case .disconnected:
                if state == .searching { state = .idle }
            case .connecting:
                // Bluetooth was turned on after a failure and the manager
                // picked the connection up again.
                if state == .failed { state = .searching }
            }
        }
    }

    /// Why the last attempt failed, when it is something the person can fix.
    private var issue: DashKitBleIssue? { connectionVM.connectionIssue }

    private var title: LocalizedStringKey {
        switch state {
        case .idle: return "Pair your DashKit"
        case .searching: return "Looking for DashKit…"
        case .paired: return "You're all set!"
        case .failed:
            switch issue {
            case .unauthorized: return "Allow Bluetooth access"
            case .poweredOff: return "Bluetooth is off"
            case .pairingRejected: return "Couldn't pair"
            case nil: return "Couldn't connect"
            }
        }
    }

    private var subtitle: LocalizedStringKey {
        switch state {
        case .idle:
            // Reading the authorization does not prompt.
            if CBManager.authorization == .notDetermined {
                return "Plug the DashKit into your car's debug port, then tap below. DashPilot connects to DashKit over Bluetooth, so iOS asks for Bluetooth access."
            }
            return "Plug the DashKit into your car's debug port, then tap below to pair over Bluetooth."
        case .searching:
            return "Hold the device close to your phone. This usually takes a few seconds."
        case .paired:
            return "DashKit is connected and ready to stream data to your dashboard."
        case .failed:
            switch issue {
            case .unauthorized:
                return "DashPilot needs Bluetooth to connect to DashKit. Turn on Bluetooth for DashPilot in Settings."
            case .poweredOff:
                return "Turn on Bluetooth in Control Center or Settings, then try again."
            case .pairingRejected:
                return "If this DashKit is already paired with another phone, open DashPilot on that phone and tap Settings → DashKit → Pair a new device, then try again."
            case nil:
                return "Make sure DashKit is plugged in and close to your phone, then try again."
            }
        }
    }

    private var ctaLabel: LocalizedStringKey {
        switch state {
        case .idle: return "Pair device"
        case .searching: return "Pairing…"
        case .paired: return "Continue"
        case .failed: return issue == .unauthorized ? "Open Settings" : "Try Again"
        }
    }

    private var ctaIcon: String? {
        switch state {
        case .idle: return "antenna.radiowaves.left.and.right"
        case .failed: return issue == .unauthorized ? "gear" : "arrow.clockwise"
        case .searching, .paired: return nil
        }
    }
}
