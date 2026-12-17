import UIKit

/// Holds the interface orientation while the driving dashboard is shown, so a
/// mounted phone that tilts mid-drive doesn't rotate and reload the layout.
/// `requestGeometryUpdate` alone doesn't stop later rotations; the app
/// delegate's supported orientations must narrow too.
enum OrientationLock {

    /// nil means unlocked: the orientations from Info.plist apply.
    @MainActor private(set) static var mask: UIInterfaceOrientationMask?

    /// Locks to the current landscape orientation. Portrait stays unlocked, so
    /// a phone held upright while opening the dashboard can still be mounted.
    @MainActor static func lockCurrentLandscape() {
        guard let scene = activeScene else { return }
        let current: UIInterfaceOrientationMask
        switch scene.effectiveGeometry.interfaceOrientation {
        case .landscapeLeft: current = .landscapeLeft
        case .landscapeRight: current = .landscapeRight
        default: return
        }
        guard mask != current else { return }
        mask = current
        apply(current, to: scene)
    }

    @MainActor static func unlock() {
        guard mask != nil else { return }
        mask = nil
        guard let scene = activeScene else { return }
        apply(defaultMask, to: scene)
    }

    @MainActor static var supportedOrientations: UIInterfaceOrientationMask {
        mask ?? defaultMask
    }

    @MainActor private static var defaultMask: UIInterfaceOrientationMask {
        UIDevice.current.userInterfaceIdiom == .pad ? .all : .allButUpsideDown
    }

    @MainActor private static var activeScene: UIWindowScene? {
        let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
        return scenes.first { $0.activationState == .foregroundActive } ?? scenes.first
    }

    @MainActor private static func apply(_ mask: UIInterfaceOrientationMask, to scene: UIWindowScene) {
        scene.keyWindow?.rootViewController?.setNeedsUpdateOfSupportedInterfaceOrientations()
        scene.requestGeometryUpdate(.iOS(interfaceOrientations: mask)) { error in
            print("[OrientationLock] geometry update failed: \(error)")
        }
    }
}

/// Only here to report `OrientationLock`'s orientations to UIKit.
final class OrientationLockAppDelegate: NSObject, UIApplicationDelegate {
    func application(_ application: UIApplication,
                     supportedInterfaceOrientationsFor window: UIWindow?) -> UIInterfaceOrientationMask {
        OrientationLock.supportedOrientations
    }
}
