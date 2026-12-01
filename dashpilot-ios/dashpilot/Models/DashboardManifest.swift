import Foundation

enum ManifestDisplaySetting: String, Codable, Hashable {
    case showPhoneBattery
    case showCarBattery
    case showOdometer
    case alwaysOnBlindSpotMonitor
    case useImperial
    case darkMode
    case renderQuality
    case darkModeBackgroundGray
}

enum ManifestRequirement: String, Codable, Hashable {
    case gpuCanvas
}

// A manifest entry is either "Name" or { "message": "Name", "bus": 1 }.
// No bus: every bus whose DBC defines the message.
struct CanMessageRef: Codable, Hashable {
    let message: String
    let bus: Int?

    private enum CodingKeys: String, CodingKey { case message, bus }

    init(message: String, bus: Int? = nil) {
        self.message = message
        self.bus = bus
    }

    init(from decoder: Decoder) throws {
        if let name = try? decoder.singleValueContainer().decode(String.self) {
            self.init(message: name)
            return
        }
        let container = try decoder.container(keyedBy: CodingKeys.self)
        self.init(message: try container.decode(String.self, forKey: .message),
                  bus: try container.decodeIfPresent(Int.self, forKey: .bus))
    }
}

enum ManifestParseError: Error {
    case invalidData
    case unsupportedVersion(Int)
}

struct DashboardManifest: Codable {
    let manifestVersion: Int
    let id: String
    let settings: Set<ManifestDisplaySetting>
    let requires: Set<ManifestRequirement>?
    let canMessages: [CanMessageRef]?

    static func parse(_ json: String) throws -> DashboardManifest {
        guard let data = json.data(using: .utf8) else {
            throw ManifestParseError.invalidData
        }
        let manifest = try JSONDecoder().decode(DashboardManifest.self, from: data)
        guard manifest.manifestVersion == 1 else {
            throw ManifestParseError.unsupportedVersion(manifest.manifestVersion)
        }
        return manifest
    }
}
