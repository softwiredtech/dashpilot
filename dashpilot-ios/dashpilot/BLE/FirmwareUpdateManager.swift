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

/// Fetches the firmware update manifest and downloads firmware binaries
/// (port of the Android `FirmwareUpdateRepository`).
enum FirmwareUpdateRepository {

    /// One release track (storage folder) per car; must match tools/publish_ota.sh
    /// in the firmware repo. Legacy keeps the original folder older apps read.
    static func manifestURL(for model: CarModel) -> String {
        let folder: String
        switch model {
        case .teslaLegacy: folder = "dashkit"
        case .teslaJuniper: folder = "dashkit-juniper"
        }
        return "https://firebasestorage.googleapis.com/v0/b/dashkit-connect.firebasestorage.app/o/"
            + "\(folder)%2Fmanifest.json?alt=media&token=68bcc03a-3951-454d-8f35-f5ab06c0ed0a"
    }

    /// Download and parse `model`'s update manifest. Returns nil on any failure.
    static func fetchManifest(for model: CarModel) async -> FirmwareManifest? {
        guard let url = URL(string: manifestURL(for: model)) else { return nil }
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

    private static let localFirmwareKey = "dashkit_local_firmware_installed"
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
    private func runCheck() async {
        check = .checking
        guard let manifest = await FirmwareUpdateRepository.fetchManifest(for: DisplaySettings.carModel) else {
            check = .error(String(localized: "Could not reach update server"))
            return
        }
        var current = installedVersion
        if current == nil {
            current = await versionReader.awaitVersion()
        }
        guard let current else {
            print("[FwUpdateManager] installed version unknown; offering update anyway")
            check = .available(manifest)
            return
        }
        check = localFirmware || SemVer.isNewer(manifest.version, than: current) ? .available(manifest) : .upToDate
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
