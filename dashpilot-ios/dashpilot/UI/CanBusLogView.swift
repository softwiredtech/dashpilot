import SwiftUI

struct CanBusLogView: View {
    let log: CanBusLog
    @Environment(\.scenePhase) private var scenePhase
    @State private var paused = false
    @State private var changesOnly = false
    @State private var messageQuery = ""
    @State private var snapshot = CanBusLogSnapshot()
    private var entries: [CanBusLogEntry] {
        let filter = CanBusMessageFilter(query: messageQuery, knownNames: snapshot.messageNames)
        return (changesOnly ? snapshot.changes : snapshot.all).filter { filter.matches($0) }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("Received frames only · latest 500 · newest first")
                .font(.system(size: 13)).foregroundColor(.dashTextMuted)
            HStack {
                TextField("Message filter", text: $messageQuery, prompt: Text("DAS_status, 0x399 or 921"))
                    .textInputAutocapitalization(.never).autocorrectionDisabled().foregroundColor(.white)
                    .accessibilityLabel(Text("Message filter"))
                if !messageQuery.isEmpty { Button("Clear filter") { messageQuery = "" } }
            }
            .padding(12).background(Color.dashSurface).clipShape(RoundedRectangle(cornerRadius: 12))
            Toggle("Only show changes", isOn: $changesOnly).tint(.dashAccent).foregroundColor(.white)
            HStack {
                Button { paused.toggle() } label: {
                    Text(paused ? LocalizedStringKey("Resume live view") : LocalizedStringKey("Pause view"))
                }
                Button("Clear log") { log.clear(); snapshot = log.capture() }
            }
            ScrollView([.horizontal, .vertical]) {
                VStack(alignment: .leading, spacing: 6) {
                    Text("Time (µs)  Bus  ID  DLC  Data").foregroundColor(.dashTextMuted)
                    if entries.isEmpty {
                        Text(messageQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
                             ? LocalizedStringKey("Waiting for CAN messages…") : LocalizedStringKey("No matching received frames."))
                            .foregroundColor(.dashTextMuted)
                    }
                    LazyVStack(alignment: .leading, spacing: 6) {
                        ForEach(entries) { entry in Text(verbatim: entry.line).foregroundColor(.white) }
                    }
                }
                .font(.system(size: 12, design: .monospaced))
                .frame(width: CGFloat(max(66, 30 + (entries.map { $0.data.count }.max() ?? 0) * 3)) * 8,
                       alignment: .leading)
                .padding(12)
            }
            .frame(height: 320)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.dashSurface)
            .clipShape(RoundedRectangle(cornerRadius: 12))
        }
        .task(id: paused || scenePhase != .active) {
            while !Task.isCancelled && !paused && scenePhase == .active {
                snapshot = log.capture()
                try? await Task.sleep(for: .milliseconds(200))
            }
        }
    }
}
