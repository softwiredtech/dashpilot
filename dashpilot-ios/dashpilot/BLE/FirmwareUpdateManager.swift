import Foundation
import CryptoKit
import Observation

/// A single firmware release as described by the update manifest hosted on the
/// server. Only `version` and `url` are required; the rest are optional.
struct FirmwareManifest: Codable, Equatable {
    let version: String
    let url: String
    var sha256: String?
    var notes: String?
    var minAppVersion: String?
}

enum ReleaseTrack: String {
    case prod
    case dev

    // The version string names the track and variant (see tools/publish_ota.sh
    // in the firmware repo): "0.3.3", "0.3.3-dev.<commit>", either with "+listen-only".
    func offers(_ manifestVersion: String, installed: String, listenOnly: Bool) -> Bool {
        if manifestVersion == installed { return false }
        if self == .dev { return true }
        let onSelection = !installed.components(separatedBy: "+")[0].contains("-dev")
            && installed.hasSuffix("+listen-only") == listenOnly
        return !onSelection || SemVer.isNewer(manifestVersion, than: installed)
    }
}

/// Fetches the firmware update manifest and downloads firmware binaries
/// (port of the Android `FirmwareUpdateRepository`).
enum FirmwareUpdateRepository {

    // Folders and tokens must match tools/publish_ota.sh in the firmware repo.
    // Legacy prod keeps the original folder older apps read.
    static func manifestURL(for model: CarModel, track: ReleaseTrack, listenOnly: Bool) -> String {
        let folder: String
        let token: String
        switch (track, model) {
        case (.prod, .teslaLegacy): folder = "dashkit"
        case (.prod, .teslaJuniper): folder = "dashkit-juniper"
        case (.dev, .teslaLegacy): folder = "dev"
        case (.dev, .teslaJuniper): folder = "dev-juniper"
        }
        switch track {
        case .prod: token = "68bcc03a-3951-454d-8f35-f5ab06c0ed0a"
        case .dev: token = "e5f55d13-c79e-46de-ba0b-e2585351a34e"
        }
        let file = listenOnly ? "manifest-readonly.json" : "manifest.json"
        return "https://firebasestorage.googleapis.com/v0/b/dashkit-connect.firebasestorage.app/o/"
            + "\(folder)%2F\(file)?alt=media&token=\(token)"
    }

    /// Download and parse `model`'s update manifest. Returns nil on any failure.
    static func fetchManifest(for model: CarModel, track: ReleaseTrack, listenOnly: Bool) async -> FirmwareManifest? {
        guard let url = URL(string: manifestURL(for: model, track: track, listenOnly: listenOnly)) else { return nil }
        do {
            let (data, response) = try await URLSession.shared.data(from: url)
            guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                print("[FirmwareUpdateRepo] manifest fetch failed: bad status")
                return nil
            }
            return try JSONDecoder().decode(FirmwareManifest.self, from: data)
        } catch {
            print("[FirmwareUpdateRepo] manifest fetch error: \(error.localizedDescription)")
            return nil
        }
    }

    /// Download the firmware binary. Throws on failure so the caller can
    /// surface an error. (Firmware images are a few MB, so a plain download
    /// without incremental progress is fine — the UI shows an indeterminate
    /// "downloading" state.)
    static func downloadBinary(_ urlString: String) async throws -> Data {
        guard let url = URL(string: urlString) else {
            throw URLError(.badURL)
        }
        let (data, response) = try await URLSession.shared.data(from: url)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        return data
    }
}

/// Orchestrates the end-to-end firmware update flow (port of the Android
/// `FirmwareUpdateManager`):
///  1. read the installed version over BLE (CADA0005),
///  2. fetch the release manifest from the server,
///  3. SemVer-compare to decide if an update is available,
///  4. download the binary,
///  5. hand the bytes to the `DashKitOtaUpdate` BLE upload path.
///
/// One instance per connected `DashKitBleManager`, owned by
/// `ConnectionViewModel` for the life of the session.
@Observable
final class FirmwareUpdateManager {

    enum Check: Equatable {
        case idle
        case checking
        case upToDate
        case available(FirmwareManifest)
        case error(String)
    }

    let ota: DashKitOtaUpdate
    let versionReader: DashKitFirmwareVersion

    private(set) var check: Check = .idle
    private(set) var downloading = false
    private(set) var localFirmware = UserDefaults.standard.bool(forKey: FirmwareUpdateManager.localFirmwareKey)

    var releaseTrack = ReleaseTrack(rawValue: UserDefaults.standard.string(forKey: FirmwareUpdateManager.releaseTrackKey) ?? "") ?? .prod {
        didSet { UserDefaults.standard.set(releaseTrack.rawValue, forKey: Self.releaseTrackKey) }
    }
    var listenOnly = UserDefaults.standard.bool(forKey: FirmwareUpdateManager.listenOnlyKey) {
        didSet { UserDefaults.standard.set(listenOnly, forKey: Self.listenOnlyKey) }
    }

    private static let localFirmwareKey = "dashkit_local_firmware_installed"
    private static let releaseTrackKey = "dashkit_release_track"
    private static let listenOnlyKey = "dashkit_listen_only"
    @ObservationIgnored private var checkGeneration = 0
    private static let espImageMagic: UInt8 = 0xE9
    @ObservationIgnored private var uploadingLocal = false

    var otaState: OtaState { ota.state }
    var installedVersion: String? { versionReader.version }

    var otaInProgress: Bool { downloading || otaActive }

    private var otaActive: Bool {
        switch ota.state {
        case .connecting, .uploading, .rebooting: return true
        case .idle, .error: return false
        }
    }

    init(manager: DashKitBleManager) {
        ota = DashKitOtaUpdate(manager: manager)
        versionReader = DashKitFirmwareVersion(manager: manager)
        ota.onCompleted = { [weak self] in
            Task { @MainActor in await self?.runCheck() }
        }
        ota.onUploaded = { [weak self] in
            DispatchQueue.main.async {
                guard let self else { return }
                self.localFirmware = self.uploadingLocal
                UserDefaults.standard.set(self.uploadingLocal, forKey: Self.localFirmwareKey)
            }
        }
    }

    /// Begin reading the installed firmware version over BLE.
    func start() {
        versionReader.read()
    }

    /// Fetch the manifest and compare with the installed version. Reads the
    /// installed version first (waiting briefly if it hasn't arrived yet).
    @MainActor
    func checkForUpdate() async {
        guard !downloading, !otaActive, check != .checking else { return }
        await runCheck()
    }

    @MainActor
    func releaseSettingsChanged() async {
        guard !downloading, !otaActive else { return }
        await runCheck()
    }

    @MainActor
    private func runCheck() async {
        checkGeneration += 1
        let generation = checkGeneration
        let track = releaseTrack
        let listenOnly = listenOnly
        check = .checking
        let fetched = await FirmwareUpdateRepository.fetchManifest(
            for: DisplaySettings.carModel, track: track, listenOnly: listenOnly)
        guard generation == checkGeneration else { return }
        guard let manifest = fetched else {
            check = .error(String(localized: "Could not reach update server"))
            return
        }
        var current = installedVersion
        if current == nil {
            current = await versionReader.awaitVersion()
        }
        guard generation == checkGeneration else { return }
        guard let current else {
            print("[FwUpdateManager] installed version unknown; offering update anyway")
            check = .available(manifest)
            return
        }
        check = localFirmware || track.offers(manifest.version, installed: current, listenOnly: listenOnly)
            ? .available(manifest) : .upToDate
    }

    /// Download the firmware described by `manifest`, verify its SHA-256 if
    /// the manifest provides one, then start the BLE upload.
    @MainActor
    func install(_ manifest: FirmwareManifest) async {
        downloading = true
        defer { downloading = false }
        do {
            let bytes = try await FirmwareUpdateRepository.downloadBinary(manifest.url)
            if let expected = manifest.sha256?.trimmingCharacters(in: .whitespaces).lowercased(),
               !expected.isEmpty {
                let actual = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
                guard actual == expected else {
                    check = .error(String(localized: "Downloaded firmware failed integrity check"))
                    return
                }
            }
            uploadingLocal = false
            ota.start(firmware: bytes)
        } catch {
            check = .error(String(localized: "Download failed: \(error.localizedDescription)"))
        }
    }

    @MainActor
    func installLocal(_ bytes: Data) -> Bool {
        guard bytes.first == Self.espImageMagic else { return false }
        uploadingLocal = true
        ota.start(firmware: bytes)
        return true
    }

    func cancel() {
        ota.cancel()
    }

    func dispose() {
        ota.cancel()
        versionReader.dispose()
    }
}
