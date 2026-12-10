import SwiftUI

struct CanBusLogView: View {
    let log: CanBusLog
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.dismiss) private var dismiss
    @State private var clearRevision = 0
    @State private var paused = false
    @State private var changesOnly = false
    @State private var query = ""
    @State private var bus = "0"
    @State private var address = ""
    @State private var extra: Set<CanBusID> = []
    @State private var failed = false
    @State private var catalog = CanBusMessageCatalog()
    @State private var snapshot = CanBusLogSnapshot()
    @State private var lines: [String] = []
    @State private var choices: [CanBusMessage] = []

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 12) {
                    Text("Received frames only · latest 500 · newest first").foregroundColor(.dashTextMuted)
                    Text("Extra IDs are temporary; mapper IDs stay active. Older firmware may forward only hardware-filtered IDs.")
                        .font(.footnote).foregroundColor(.dashTextMuted)
                    subscriptionControls
                    Toggle("Only show changes", isOn: $changesOnly).tint(.dashAccent)
                    HStack {
                        Button { paused.toggle() } label: {
                            Text(paused ? LocalizedStringKey("Resume live view") : LocalizedStringKey("Pause view"))
                        }
                        Button("Clear log") {
                            log.clear()
                            snapshot = log.capture()
                            lines = []
                            clearRevision += 1
                        }
                    }
                    logPanel
                }.padding()
            }
            .foregroundColor(.white).background(Color.dashBackground)
            .navigationTitle("CAN inspector").navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .cancellationAction) { Button("Close") { dismiss() } } }
        }
        .task(id: "choices-\(query)-\(catalog.messages.count)") {
            let definitions = catalog
            let text = query
            let result = await Task.detached {
                let matches = definitions.search(text)
                return definitions.messages.filter { matches.contains($0.key) }
            }.value
            if !Task.isCancelled { choices = result }
        }
        .onAppear(perform: updateRecording)
        .onDisappear { log.stop() }
        .onChange(of: scenePhase) { _, _ in updateRecording() }
        .task(id: "\(clearRevision)-\(paused)-\(changesOnly)-\(query)-\(scenePhase)-\(catalog.messages.count)") {
            guard scenePhase == .active else { return }
            let revision = clearRevision
            let text = query
            let onlyChanges = changesOnly
            let isPaused = paused
            let frozen = snapshot
            let definitions = catalog
            let source = log
            repeat {
                let result = await Task.detached {
                    let next = isPaused ? frozen : source.capture()
                    return (next, next.lines(text, changesOnly: onlyChanges, catalog: definitions))
                }.value
                guard !Task.isCancelled, revision == clearRevision else { return }
                snapshot = result.0
                lines = result.1
                if isPaused { return }
                try? await Task.sleep(for: .milliseconds(200))
            } while !Task.isCancelled
        }
    }

    private var subscriptionControls: some View {
        VStack(alignment: .leading, spacing: 12) {
            TextField("Message or signal name / CAN ID", text: $query)
                .textInputAutocapitalization(.never).autocorrectionDisabled()
            DisclosureGroup("Choose DBC messages (search above)") {
                ScrollView {
                    LazyVStack(alignment: .leading) {
                        ForEach(choices, id: \.key) { message in
                            Button("\(extra.contains(message.key) ? "✓ " : "")\(message.key.label) \(message.name)") {
                                var selected = extra
                                if !selected.insert(message.key).inserted { selected.remove(message.key) }
                                select(selected)
                            }
                        }
                    }
                }.frame(height: 180)
            }
            HStack {
                TextField("Bus", text: $bus).frame(width: 60)
                TextField("CAN ID", text: $address)
                Button("Add ID") {
                    guard let source = Int(bus), (0...3).contains(source), let id = canBusAddress(address) else {
                        failed = true
                        return
                    }
                    select(extra.union([CanBusID(bus: source, address: id)]))
                }
            }.textInputAutocapitalization(.never).autocorrectionDisabled()
            ForEach(Array(extra).sorted { $0.label < $1.label }, id: \.self) { id in
                Button("\(id.label) ×") { select(extra.subtracting([id])) }
            }
            if failed { Text("Invalid ID or filter full. Subscription was not changed.").foregroundColor(.red) }
        }
    }

    private var logPanel: some View {
        ScrollView([.horizontal, .vertical]) {
            VStack(alignment: .leading, spacing: 6) {
                Text("Time (µs)  Bus  ID  DLC  Data").foregroundColor(.dashTextMuted)
                if lines.isEmpty { Text("Waiting for matching CAN messages…").foregroundColor(.dashTextMuted) }
                ForEach(lines.indices, id: \.self) { Text(verbatim: lines[$0]) }
            }.font(.system(size: 12, design: .monospaced)).fixedSize(horizontal: true, vertical: false).padding(12)
        }.frame(height: 320).frame(maxWidth: .infinity, alignment: .leading).background(Color.dashSurface)
    }

    private func select(_ value: Set<CanBusID>) {
        failed = !log.subscribe(Array(value))
        if !failed { extra = value }
    }

    private func updateRecording() {
        if scenePhase == .active {
            catalog = log.start()
            if !extra.isEmpty { _ = log.subscribe(Array(extra)) }
        } else { log.stop() }
    }
}
