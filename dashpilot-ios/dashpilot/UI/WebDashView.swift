import SwiftUI
import WebKit

// Serves local bundle files under app://localhost/ so that fetch(), ES modules,
// and WebAssembly.instantiateStreaming all work (fetch() blocks file:// URLs in WKWebView).
final class AppSchemeHandler: NSObject, WKURLSchemeHandler {

    private let bundleDir: URL

    init(bundleDir: URL) {
        self.bundleDir = bundleDir
    }

    func webView(_ webView: WKWebView, start urlSchemeTask: WKURLSchemeTask) {
        guard let requestURL = urlSchemeTask.request.url,
              var path = requestURL.path.removingPercentEncoding else {
            urlSchemeTask.didFailWithError(URLError(.badURL))
            return
        }

        if path.hasPrefix("/") { path = String(path.dropFirst()) }
        let fileURL = bundleDir.appendingPathComponent(path)

        guard !path.hasSuffix(".meta") else {
            let response = HTTPURLResponse(url: requestURL, statusCode: 404,
                                           httpVersion: "HTTP/1.1", headerFields: nil)!
            urlSchemeTask.didReceive(response)
            urlSchemeTask.didReceive(Data())
            urlSchemeTask.didFinish()
            return
        }

        do {
            let data = try Data(contentsOf: fileURL)
            let mimeType = Self.mimeType(for: fileURL.pathExtension)
            print("[AppSchemeHandler] \(mimeType) \(path) (\(data.count) bytes)")
            let response = HTTPURLResponse(
                url: requestURL,
                statusCode: 200,
                httpVersion: "HTTP/1.1",
                headerFields: [
                    "Content-Type": mimeType,
                    "Content-Length": "\(data.count)",
                    "Access-Control-Allow-Origin": "*",
                ]
            )!
            urlSchemeTask.didReceive(response)
            urlSchemeTask.didReceive(data)
            urlSchemeTask.didFinish()
        } catch {
            print("[AppSchemeHandler] MISSING: \(path) in \(bundleDir.path)")
            let response = HTTPURLResponse(url: requestURL, statusCode: 404,
                                           httpVersion: "HTTP/1.1", headerFields: nil)!
            urlSchemeTask.didReceive(response)
            urlSchemeTask.didReceive(Data())
            urlSchemeTask.didFinish()
        }
    }

    func webView(_ webView: WKWebView, stop urlSchemeTask: WKURLSchemeTask) {}

    private static func mimeType(for ext: String) -> String {
        switch ext.lowercased() {
        case "html":        return "text/html; charset=utf-8"
        case "js", "mjs":  return "application/javascript"
        case "wasm":        return "application/wasm"
        case "css":         return "text/css"
        case "json":        return "application/json"
        case "png":         return "image/png"
        case "jpg", "jpeg": return "image/jpeg"
        case "svg":         return "image/svg+xml"
        case "wgsl":        return "text/plain"
        case "glb":         return "model/gltf-binary"
        default:            return "application/octet-stream"
        }
    }
}

// localStorage is unavailable on the app:// scheme's opaque origin.
enum DashAppDataStore {
    static let messageName = "appData"
    static let editingMessageName = "editing"

    private static func key(_ appId: String) -> String { "dash_app_data.\(appId)" }

    static func save(_ json: String, for appId: String) {
        UserDefaults.standard.set(json, forKey: key(appId))
    }

    static func injectionScript(for appId: String) -> WKUserScript? {
        guard let json = UserDefaults.standard.string(forKey: key(appId)),
              let data = try? JSONSerialization.data(withJSONObject: json, options: [.fragmentsAllowed]),
              let literal = String(data: data, encoding: .utf8) else { return nil }
        return WKUserScript(source: "window.__DASHPILOT_APP_DATA__ = \(literal);",
                            injectionTime: .atDocumentStart,
                            forMainFrameOnly: true)
    }
}

// Defines window.can_get: can_get["Message"]["Signal"] is the signal's current
// value, or undefined while there is none. WKWebView has no synchronous native
// call, so a read subscribes the pair and the app pushes its value every update.
enum CanGetShim {
    static let messageName = "canSubscribe"
    static let maxSubscriptions = 512

    static let script = WKUserScript(source: """
        (function () {
          if (window.can_get) return;
          var values = {}, messages = {}, asked = {};
          window.__dashpilotCan = function (v) { values = v; };
          function message(name) {
            return messages[name] || (messages[name] = new Proxy({}, {
              get: function (_, signal) {
                if (typeof signal !== "string") return undefined;
                var key = name + "\\n" + signal;
                if (!asked[key]) {
                  asked[key] = true;
                  window.webkit.messageHandlers.canSubscribe.postMessage([name, signal]);
                }
                var m = values[name];
                return m ? m[signal] : undefined;
              }
            }));
          }
          window.can_get = new Proxy({}, {
            get: function (_, name) { return typeof name === "string" ? message(name) : undefined; }
          });
        })();
        """, injectionTime: .atDocumentStart, forMainFrameOnly: true)
}

struct WebDashView: UIViewRepresentable {

    let url: String
    let incomingMessages: AsyncStream<DashState>
    var onEditingChange: (Bool) -> Void = { _ in }
    var canSignals: CanSignalSource? = nil

    func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    private static let localApps: Set<String> = ["vanilla", "vanilla-v2", "retro", "ambient", "analog", "compose"]

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        config.userContentController.add(context.coordinator, name: "log")
        config.userContentController.add(context.coordinator, name: DashAppDataStore.editingMessageName)
        config.userContentController.add(context.coordinator, name: CanGetShim.messageName)
        config.userContentController.addUserScript(CanGetShim.script)
        context.coordinator.canSignals = canSignals

        if Self.localApps.contains(url) {
            let appId = "web-\(url)"
            context.coordinator.appId = appId
            config.userContentController.add(context.coordinator, name: DashAppDataStore.messageName)
            if let script = DashAppDataStore.injectionScript(for: appId) {
                config.userContentController.addUserScript(script)
            }
            let bundleDir = Bundle.main.bundleURL.appendingPathComponent(appId)
            config.setURLSchemeHandler(AppSchemeHandler(bundleDir: bundleDir), forURLScheme: "app")
        }

        let webView = WKWebView(frame: .zero, configuration: config)
        webView.scrollView.isScrollEnabled = false
        webView.navigationDelegate = context.coordinator
        webView.backgroundColor = .black
        webView.isOpaque = false
        context.coordinator.webView = webView
        context.coordinator.incomingMessages = incomingMessages
        context.coordinator.onEditingChange = onEditingChange

        if url.hasPrefix("http"), let remote = URL(string: url) {
            webView.load(URLRequest(url: remote))
        } else if Self.localApps.contains(url) {
            webView.load(URLRequest(url: URL(string: "app://localhost/index.html")!))
        }

        return webView
    }

    func updateUIView(_ uiView: WKWebView, context: Context) {
        context.coordinator.onEditingChange = onEditingChange
    }

    // The content controller retains its handlers (and so the coordinator) until removed.
    static func dismantleUIView(_ uiView: WKWebView, coordinator: Coordinator) {
        uiView.stopLoading()
        uiView.configuration.userContentController.removeAllScriptMessageHandlers()
        uiView.configuration.userContentController.removeAllUserScripts()
        coordinator.stop()
    }

    final class Coordinator: NSObject, WKScriptMessageHandler, WKNavigationDelegate {

        weak var webView: WKWebView?
        var incomingMessages: AsyncStream<DashState>?
        var onEditingChange: (Bool) -> Void = { _ in }
        var appId: String?
        weak var canSignals: CanSignalSource?
        private var canSubscriptions: [(message: String, signal: String)] = []
        private var canSubscribed: Set<String> = []
        private var receiveTask: Task<Void, Never>?

        // A new page starts with nothing subscribed.
        func webView(_ webView: WKWebView, didCommit navigation: WKNavigation!) {
            canSubscriptions = []
            canSubscribed = []
        }

        private func canValuesCall() -> String {
            guard !canSubscriptions.isEmpty, let canSignals else { return "" }
            var values: [String: [String: Double]] = [:]
            for sub in canSubscriptions {
                guard let v = canSignals.canSignal(message: sub.message, signal: sub.signal), v.isFinite else { continue }
                values[sub.message, default: [:]][sub.signal] = v
            }
            guard let data = try? JSONSerialization.data(withJSONObject: values),
                  let json = String(data: data, encoding: .utf8) else { return "" }
            return "window.__dashpilotCan && window.__dashpilotCan(\(json));"
        }

        func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
            onEditingChange(false)
            // The stream has a single consumer, and cancelling the task that
            // iterates it terminates it for good. So start once and keep that
            // task across reloads (content-process recovery, location.reload());
            // it targets the current page.
            guard receiveTask == nil, let stream = incomingMessages else { return }
            startReceiving(stream)
        }

        func stop() {
            receiveTask?.cancel()
            receiveTask = nil
        }

        private func startReceiving(_ stream: AsyncStream<DashState>) {
            receiveTask = Task { @MainActor in
                for await state in stream {
                    let json = state.toJSONString()
                    webView?.evaluateJavaScript(
                        "\(canValuesCall())window.receiveMessage && window.receiveMessage(\(json))",
                        completionHandler: nil
                    )
                }
            }
        }

        func userContentController(_ userContentController: WKUserContentController,
                                   didReceive message: WKScriptMessage) {
            if message.name == "log" {
                print("WebView JS: \(message.body)")
            } else if message.name == DashAppDataStore.messageName, let appId, let json = message.body as? String {
                DashAppDataStore.save(json, for: appId)
            } else if message.name == CanGetShim.messageName {
                guard let pair = message.body as? [String], pair.count == 2,
                      canSubscriptions.count < CanGetShim.maxSubscriptions,
                      canSubscribed.insert(pair[0] + "\n" + pair[1]).inserted else { return }
                canSubscriptions.append((pair[0], pair[1]))
            } else if message.name == DashAppDataStore.editingMessageName {
                onEditingChange((message.body as? NSNumber)?.boolValue ?? false)
            }
        }

        deinit {
            receiveTask?.cancel()
        }
    }
}
