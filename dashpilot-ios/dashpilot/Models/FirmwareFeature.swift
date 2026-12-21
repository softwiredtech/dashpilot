import Foundation
import Observation
import SwiftUI

/// An app feature that needs a minimum DashKit firmware. To guard a new
/// feature, add a case with its first firmware version, then check
/// `FirmwareFeatures.shared.support(for:)` before you show or send it.
enum FirmwareFeature: CaseIterable {
    case regenLimit

    /// The first firmware release with the feature. A pre-release of that
    /// version (e.g. "0.3.3-rc9" for "0.3.3") also counts.
    var minimumVersion: String {
        switch self {
        case .regenLimit: return "0.3.3"
        }
    }
}

/// Whether the connected DashKit firmware has a feature.
enum FeatureSupport: Equatable {
    case supported
    /// The installed version is not known yet, e.g. right after connecting.
    case unknown
    case incompatible
    /// The firmware is older than the feature's `minimum` version.
    case needsUpdate(minimum: String)

    var isSupported: Bool { self == .supported }

    /// Why a control is disabled, or nil when the feature is supported.
    var unavailableReason: LocalizedStringKey? {
        switch self {
        case .supported:
            return nil
        case .unknown:
            return "Checking DashKit firmware…"
        case .incompatible:
            return "This DashKit build does not support regen limits."
        case .needsUpdate(let minimum):
            return "Requires DashKit firmware \(minimum) or later."
        }
    }

    /// The support for `feature` on a DashKit that reports `installed`.
    static func of(_ feature: FirmwareFeature, installed: String?) -> FeatureSupport {
        guard let installed else { return .unknown }
        // SemVer.compare ignores pre-release tags, so "0.3.3-rc9" == "0.3.3".
        // Nil means a version the app cannot parse, such as a developer
        // build. Those are newer than any release, so allow the feature.
        guard let order = SemVer.compare(installed, feature.minimumVersion) else { return .supported }
        return order >= 0 ? .supported : .needsUpdate(minimum: feature.minimumVersion)
    }
}

/// The firmware version of the connected DashKit, for feature checks from
/// views, view models and control actions. `DashKitFirmwareVersion` keeps
/// `installedVersion` current, and clears it when the link drops.
@Observable
final class FirmwareFeatures {
    static let shared = FirmwareFeatures()

    /// The version the DashKit reports, or nil while unknown.
    var installedVersion: String?
    var regenSetOpcode: Int?

    private init() {}

    func support(for feature: FirmwareFeature) -> FeatureSupport {
        // The demo data source has no DashKit, so every feature works.
        if ControlsState.shared.demoMode { return .supported }
        let version = FeatureSupport.of(feature, installed: installedVersion)
        guard version.isSupported, feature == .regenLimit else { return version }
        guard let regenSetOpcode else { return .unknown }
        return regenSetOpcode == VehicleControl.cmdRegenLimitSet ? .supported : .incompatible
    }

    func supports(_ feature: FirmwareFeature) -> Bool {
        support(for: feature).isSupported
    }
}
