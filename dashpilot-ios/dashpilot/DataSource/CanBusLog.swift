import Foundation

struct CanBusID: Hashable, Sendable {
    let bus: Int
    let address: UInt32
    var label: String { String(format: "%d:0x%X", bus, address) }
}

struct CanBusMessage: Sendable {
    let key: CanBusID
    let name: String
    let signals: [String]
}

struct CanBusMessageCatalog: Sendable {
    var messages: [CanBusMessage] = []
    init(_ encoded: String = "") {
        messages = encoded.split(separator: "\n").compactMap { row in
            let fields = row.split(separator: "\t")
            guard fields.count >= 3, let bus = Int(fields[0]), let id = UInt32(fields[1]) else { return nil }
            return CanBusMessage(key: CanBusID(bus: bus, address: id), name: String(fields[2]),
                                 signals: fields.dropFirst(3).map(String.init))
        }
    }
    func search(_ query: String) -> Set<CanBusID> {
        let text = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if let id = canBusAddress(text) { return Set(messages.filter { $0.key.address == id }.map(\.key)) }
        let exact = messages.contains { ([$0.name] + $0.signals).contains { $0.caseInsensitiveCompare(text) == .orderedSame } }
        return Set(messages.filter { message in
            ([message.name] + message.signals).contains {
                exact ? $0.caseInsensitiveCompare(text) == .orderedSame : $0.range(of: text, options: .caseInsensitive) != nil
            }
        }.map(\.key))
    }
}

func canBusAddress(_ query: String) -> UInt32? {
    let token = query.trimmingCharacters(in: .whitespacesAndNewlines)
        .split(separator: "(").last.map(String.init)?.replacingOccurrences(of: ")", with: "")
        .trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
    let id = token.lowercased().hasPrefix("0x") ? UInt32(token.dropFirst(2), radix: 16)
        : (!token.isEmpty && token.utf8.allSatisfy { $0 >= 48 && $0 <= 57 } ? UInt32(token) : nil)
    return id.flatMap { $0 <= 0x1FFFFFFF ? $0 : nil }
}

struct CanBusLogEntry: Sendable {
    let id: UInt64
    let timestampMicros: UInt32
    let key: CanBusID
    let data: [UInt8]
    var line: String {
        let hex = data.map { String(format: "%02X", $0) }.joined(separator: " ")
        return String(format: "%10llu  %d  %08X  %2d  %@", UInt64(timestampMicros), key.bus, key.address, data.count, hex)
    }
}

struct CanBusLogSnapshot: Sendable {
    var all: [CanBusLogEntry] = []
    var changes: [CanBusLogEntry] = []
    func lines(_ query: String, changesOnly: Bool, catalog: CanBusMessageCatalog) -> [String] {
        let id = canBusAddress(query)
        let blank = query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        let matches = !blank && id == nil ? catalog.search(query) : []
        return (changesOnly ? changes : all).filter { entry in
            blank || (id.map { entry.key.address == $0 } ?? matches.contains(entry.key))
        }.map(\.line)
    }
}

final class CanBusLog: @unchecked Sendable {
    private let lock = NSLock()
    private var entries = [CanBusLogEntry?](repeating: nil, count: 500)
    private var changes = [CanBusLogEntry?](repeating: nil, count: 500)
    private var cursor = 0
    private var changeCursor = 0
    private var lastPayloads: [CanBusID: [UInt8]] = [:]
    private var keyOrder: [CanBusID] = []
    private var nextID: UInt64 = 0
    private var active = false
    private var catalog: CanBusMessageCatalog?
    var catalogProvider: () -> String = { "" }
    var subscriptionWriter: ([CanBusID]) -> Bool = { _ in false }
    private let subscriptionLock = NSLock()
    private var extra: [CanBusID] = []

    func subscribe(_ value: [CanBusID]) -> Bool {
        subscriptionLock.lock()
        defer { subscriptionLock.unlock() }
        guard recording || value.isEmpty, subscriptionWriter(value) else { return false }
        extra = value
        return true
    }

    func refreshSubscriptions() {
        subscriptionLock.lock()
        defer { subscriptionLock.unlock() }
        _ = subscriptionWriter(recording ? extra : [])
    }
    var recording: Bool {
        lock.lock()
        defer { lock.unlock() }
        return active
    }

    func start() -> CanBusMessageCatalog {
        subscriptionLock.lock()
        defer { subscriptionLock.unlock() }
        if catalog == nil { catalog = CanBusMessageCatalog(catalogProvider()) }
        lock.lock()
        active = true
        lock.unlock()
        return catalog!
    }
    func stop() {
        lock.lock()
        guard active else {
            lock.unlock()
            return
        }
        active = false
        reset()
        lock.unlock()
        subscriptionLock.lock()
        extra = []
        _ = subscriptionWriter([])
        subscriptionLock.unlock()
    }
    func append(timestampMicros: UInt32, bus: Int, address: UInt32, data: [UInt8]) {
        lock.lock()
        defer { lock.unlock() }
        guard active else { return }
        let key = CanBusID(bus: bus, address: address)
        let previous = lastPayloads[key]
        if previous == nil {
            if keyOrder.count == 500 { lastPayloads.removeValue(forKey: keyOrder.removeFirst()) }
            keyOrder.append(key)
        }
        lastPayloads[key] = data
        let entry = CanBusLogEntry(id: nextID, timestampMicros: timestampMicros, key: key, data: data)
        nextID &+= 1
        entries[cursor] = entry
        cursor = (cursor + 1) % entries.count
        if previous != data {
            changes[changeCursor] = entry
            changeCursor = (changeCursor + 1) % changes.count
        }
    }
    func capture() -> CanBusLogSnapshot {
        lock.lock()
        defer { lock.unlock() }
        let all = (0..<entries.count).compactMap { entries[(cursor - 1 - $0 + entries.count) % entries.count] }
        let changed = (0..<changes.count).compactMap { changes[(changeCursor - 1 - $0 + changes.count) % changes.count] }
        return CanBusLogSnapshot(all: all, changes: changed)
    }
    func clear() {
        lock.lock()
        defer { lock.unlock() }
        reset()
    }
    private func reset() {
        entries = Array(repeating: nil, count: 500)
        changes = Array(repeating: nil, count: 500)
        lastPayloads.removeAll(keepingCapacity: true)
        keyOrder.removeAll(keepingCapacity: true)
        cursor = 0
        changeCursor = 0
    }
}
