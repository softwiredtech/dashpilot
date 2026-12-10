import Foundation
import Security

/// Home Assistant webhooks for multi-finger taps. The URL is a secret: https only, Keychain, never logged.
enum HomeAssistantWebhooks {
    static let controlPrefix = "ha:"

    struct Hook: Identifiable, Equatable {
        let id: String
        let label: String
        let maskedUrl: String  // empty: no URL stored
    }

    enum Result: Equatable {
        case sent(Int)
        case httpError(Int)
        case failed
        case notSet

        var message: String {
            switch self {
            case .sent: return String(localized: "Sent to Home Assistant")
            case .httpError(let code): return String(localized: "Home Assistant answered \(code)")
            case .failed: return String(localized: "Could not reach Home Assistant")
            case .notSet: return String(localized: "No webhook URL saved")
            }
        }
    }

    private static let idsKey = "ha_webhook_ids"
    private static let keychainService = "com.softwiredtech.dashpilot.ha_webhooks"
    private static let maxLabel = 40

    static func controlId(_ hookId: String) -> String { controlPrefix + hookId }

    static func hookId(of controlId: String?) -> String? {
        guard let controlId, controlId.hasPrefix(controlPrefix) else { return nil }
        let id = String(controlId.dropFirst(controlPrefix.count))
        return id.isEmpty ? nil : id
    }

    // MARK: - URL rules

    static func validate(_ raw: String) -> URL? {
        guard var parts = URLComponents(string: raw.trimmingCharacters(in: .whitespacesAndNewlines)),
              parts.scheme?.lowercased() == "https",
              let host = parts.host, !host.isEmpty,
              parts.user == nil, parts.password == nil,
              parts.query == nil, parts.fragment == nil
        else { return nil }
        // Exactly "/api/webhook/<id>".
        let segments = parts.percentEncodedPath.split(separator: "/", omittingEmptySubsequences: false).dropFirst()
        guard segments.count == 3, segments.first == "api", segments.dropFirst().first == "webhook",
              let id = segments.last, !id.trimmingCharacters(in: .whitespaces).isEmpty
        else { return nil }
        parts.scheme = "https"
        parts.host = host.lowercased()
        if parts.port == 443 { parts.port = nil }
        return parts.url
    }

    static func mask(_ url: URL) -> String {
        let id = url.lastPathComponent
        let tail = id.count > 8 ? String(id.suffix(4)) : ""
        let port = url.port.map { $0 != 443 ? ":\($0)" : "" } ?? ""
        return "https://\(url.host ?? "")\(port)/api/webhook/••••\(tail)"
    }

    // MARK: - Store

    /// Saved hooks, oldest first; one whose URL is gone is listed as not set.
    static func list() -> [Hook] {
        ids().map { id in
            Hook(id: id, label: UserDefaults.standard.string(forKey: labelKey(id)) ?? "",
                 maskedUrl: load(id).map(mask) ?? "")
        }
    }

    /// The new hook's id, or nil if `url` is invalid or the Keychain refused it.
    @discardableResult
    static func add(label: String, url: String) -> String? {
        guard let valid = validate(url) else { return nil }
        let id = newId()
        guard keychainSet(id, valid.absoluteString) else { return nil }
        UserDefaults.standard.set(String(label.trimmingCharacters(in: .whitespaces).prefix(maxLabel)), forKey: labelKey(id))
        UserDefaults.standard.set((ids() + [id]).joined(separator: ","), forKey: idsKey)
        return id
    }

    /// A blank `url` keeps the stored one.
    static func update(id: String, label: String, url: String) -> Bool {
        guard ids().contains(id) else { return false }
        if !url.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
            guard let valid = validate(url), keychainSet(id, valid.absoluteString) else { return false }
        }
        UserDefaults.standard.set(String(label.trimmingCharacters(in: .whitespaces).prefix(maxLabel)), forKey: labelKey(id))
        return true
    }

    static func delete(id: String) {
        keychainDelete(id)
        UserDefaults.standard.removeObject(forKey: labelKey(id))
        UserDefaults.standard.set(ids().filter { $0 != id }.joined(separator: ","), forKey: idsKey)
    }

    // MARK: - Call

    /// One POST to the hook, no retries, no redirects.
    static func fire(id: String, fingers: Int?) async -> Result {
        guard let url = load(id) else { return .notSet }
        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.setValue("application/json", forHTTPHeaderField: "Content-Type")
        let json = fingers.map { #"{"source":"dashpilot","fingers":\#($0)}"# } ?? #"{"source":"dashpilot","test":true}"#
        request.httpBody = Data(json.utf8)
        do {
            let (_, response) = try await session.data(for: request)
            let code = (response as? HTTPURLResponse)?.statusCode ?? 0
            return (200..<300).contains(code) ? .sent(code) : .httpError(code)
        } catch {
            // Never log the URL: it is the secret.
            print("[HAWebhook] webhook call failed: \(type(of: error))")
            return .failed
        }
    }

    private static let session: URLSession = {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForResource = 15
        return URLSession(configuration: config, delegate: NoRedirects(), delegateQueue: nil)
    }()

    /// Redirects could leak the secret: not followed.
    private final class NoRedirects: NSObject, URLSessionTaskDelegate {
        func urlSession(_ session: URLSession, task: URLSessionTask, willPerformHTTPRedirection response: HTTPURLResponse,
                        newRequest request: URLRequest, completionHandler: @escaping (URLRequest?) -> Void) {
            completionHandler(nil)
        }
    }

    // MARK: - Private

    private static func load(_ id: String) -> URL? {
        keychainGet(id).flatMap(validate)
    }

    private static func ids() -> [String] {
        (UserDefaults.standard.string(forKey: idsKey) ?? "").split(separator: ",").map(String.init).filter { !$0.isEmpty }
    }

    private static func newId() -> String {
        let existing = Set(ids())
        while true {
            let id = String(format: "%08x", UInt32.random(in: .min ... .max))
            if !existing.contains(id) { return id }
        }
    }

    private static func labelKey(_ id: String) -> String { "ha_webhook_label_\(id)" }

    private static func keychainQuery(_ id: String) -> [String: Any] {
        [kSecClass as String: kSecClassGenericPassword,
         kSecAttrService as String: keychainService,
         kSecAttrAccount as String: id]
    }

    private static func keychainSet(_ id: String, _ value: String) -> Bool {
        keychainDelete(id)
        var item = keychainQuery(id)
        item[kSecValueData as String] = Data(value.utf8)
        item[kSecAttrAccessible as String] = kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
        return SecItemAdd(item as CFDictionary, nil) == errSecSuccess
    }

    private static func keychainGet(_ id: String) -> String? {
        var query = keychainQuery(id)
        query[kSecReturnData as String] = true
        query[kSecMatchLimit as String] = kSecMatchLimitOne
        var out: CFTypeRef?
        guard SecItemCopyMatching(query as CFDictionary, &out) == errSecSuccess, let data = out as? Data else { return nil }
        return String(data: data, encoding: .utf8)
    }

    private static func keychainDelete(_ id: String) {
        SecItemDelete(keychainQuery(id) as CFDictionary)
    }
}
