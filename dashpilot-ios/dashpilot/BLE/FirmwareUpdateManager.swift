import CoreBluetooth
import CryptoKit
import Foundation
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
    @ObservationIgnored private var installTask: Task<Void, Never>?
    @ObservationIgnored private var disposed = false

    var otaState: OtaState { ota.state }
    var installedVersion: String? { versionReader.version }

    var otaInProgress: Bool { downloading || otaActive }
    var canCancel: Bool { downloading || otaState.canCancel }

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
            Task { @MainActor in await self?.checkForUpdate() }
        }
        ota.onUploaded = { [weak self] in
            guard let self else { return }
            self.localFirmware = self.uploadingLocal
            UserDefaults.standard.set(self.uploadingLocal, forKey: Self.localFirmwareKey)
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
        guard !disposed, !Task.isCancelled, !otaInProgress, check != .checking else { return }
        check = .checking
        defer { if check == .checking { check = .idle } }
        let result = await FirmwareUpdateRepository.fetchManifest(for: DisplaySettings.carModel)
        guard !disposed, !Task.isCancelled else { return }
        guard let manifest = result else {
            check = .error(String(localized: "Couldn't check for updates."))
            return
        }
        var current = installedVersion
        if current == nil {
            current = await versionReader.awaitVersion()
            guard !disposed, !Task.isCancelled else { return }
        }
        guard let current else {
            print("[FwUpdateManager] installed version unknown; offering update anyway")
            check = .available(manifest)
            return
        }
        check = localFirmware || SemVer.isNewer(manifest.version, than: current) ? .available(manifest) : .upToDate
    }

    /// Download the firmware described by `manifest`, verify its SHA-256 if
    /// the manifest provides one, then start the BLE upload. `cancel()` stops
    /// the download too.
    @MainActor
    func install(_ manifest: FirmwareManifest) {
        guard !disposed, !downloading, let session = ota.installSession() else { return }
        downloading = true
        installTask = Task { await download(manifest, session: session) }
    }

    @MainActor
    private func download(_ manifest: FirmwareManifest, session: CBCharacteristic) async {
        guard !Task.isCancelled else { return }
        defer {
            // A new install can own these fields after cancellation.
            if !Task.isCancelled {
                installTask = nil
                downloading = false
            }
        }
        do {
            let bytes = try await FirmwareUpdateRepository.downloadBinary(manifest.url)
            guard !Task.isCancelled else { return }
            if let expected = manifest.sha256?.trimmingCharacters(in: .whitespaces).lowercased(),
               !expected.isEmpty {
                let actual = SHA256.hash(data: bytes).map { String(format: "%02x", $0) }.joined()
                guard actual == expected else {
                    print("[FwUpdateManager] SHA-256 mismatch: expected \(expected), got \(actual)")
                    check = .error(String(localized: "The downloaded update is damaged. Try again."))
                    return
                }
            }
            uploadingLocal = false
            ota.start(firmware: bytes, session: session)
        } catch {
            // Cancel Update stops the download on purpose: nothing to report.
            guard !Task.isCancelled else { return }
            print("[FwUpdateManager] download failed: \(error.localizedDescription)")
            check = .error(String(localized: "Couldn't download the update. Check your internet connection and try again."))
        }
    }

    @MainActor
    func installLocal(_ bytes: Data) -> String? {
        guard !disposed, !downloading, let session = ota.installSession() else { return nil }
        guard bytes.first == Self.espImageMagic else {
            return String(localized: "The selected file is not a DashKit firmware image")
        }
        uploadingLocal = true
        ota.start(firmware: bytes, session: session)
        return nil
    }

    func cancel() {
        cancelDownload()
        ota.cancel()
    }

    private func cancelDownload() {
        installTask?.cancel()
        installTask = nil
        downloading = false
    }

    func dismissError() {
        ota.dismissError()
    }

    func dispose() {
        disposed = true
        cancelDownload()
        ota.dispose()
        versionReader.dispose()
    }
}
