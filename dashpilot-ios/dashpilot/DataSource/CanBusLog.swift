import Foundation

private struct CanBusMessageKey: Hashable { let bus: Int; let address: UInt32 }

struct CanBusMessageCatalog {
    private let names: [CanBusMessageKey: String]
    private let signals: [CanBusMessageKey: Set<String>]
    let messageNames: Set<String>

    init(buses: [Int] = [], contents: [String] = []) {
        precondition(buses.count == contents.count)
        let pattern = try! NSRegularExpression(pattern: #"^\s*BO_\s+(\d+)\s+(\S+)\s*:\s*\d+\s+.*$"#)
        let signalPattern = try! NSRegularExpression(pattern: #"^\s*SG_\s+(\w+)\s*(?:[mM]\d*M?\s*)?:.*$"#)
        var parsed: [CanBusMessageKey: String] = [:]
        var parsedSignals: [CanBusMessageKey: Set<String>] = [:]
        for (bus, dbc) in zip(buses, contents) {
            var current: CanBusMessageKey?
            for value in dbc.split(whereSeparator: \.isNewline) {
                let line = String(value)
                let range = NSRange(line.startIndex..., in: line)
                if line.trimmingCharacters(in: .whitespaces).hasPrefix("BO_ ") {
                    current = nil
                    guard let match = pattern.firstMatch(in: line, range: range),
                          let idRange = Range(match.range(at: 1), in: line),
                          let nameRange = Range(match.range(at: 2), in: line),
                          let raw = UInt32(line[idRange]) else { continue }
                    let id = raw & 0x80000000 != 0 ? raw & 0x1FFFFFFF : raw
                    guard id <= 0x1FFFFFFF else { continue }
                    let key = CanBusMessageKey(bus: bus, address: id)
                    parsed[key] = String(line[nameRange])
                    parsedSignals[key] = []
                    current = key
                } else if let key = current,
                          let match = signalPattern.firstMatch(in: line, range: range),
                          let nameRange = Range(match.range(at: 1), in: line) {
                    parsedSignals[key, default: []].insert(String(line[nameRange]))
                }
            }
        }
        names = parsed
        signals = parsedSignals
        messageNames = Set(parsed.values).union(parsedSignals.values.flatMap { $0 })
    }

    func signalNames(bus: Int, address: UInt32) -> Set<String> { signals[CanBusMessageKey(bus: bus, address: address)] ?? [] }

    func name(bus: Int, address: UInt32) -> String? { names[CanBusMessageKey(bus: bus, address: address)] }
}

struct CanBusMessageFilter {
    private let text: String
    private let exactName: Bool
    private let numericId: UInt32?

    init(query: String, knownNames: Set<String>) {
        let query = query.trimmingCharacters(in: .whitespacesAndNewlines)
        text = query
        exactName = knownNames.contains { $0.caseInsensitiveCompare(query) == .orderedSame }
        var token = query
        if let open = query.lastIndex(of: "("), query.hasSuffix(")") {
            let candidate = String(query[query.index(after: open)..<query.index(before: query.endIndex)])
                .trimmingCharacters(in: .whitespacesAndNewlines)
            if candidate.lowercased().hasPrefix("0x") { token = candidate }
        }
        let id: UInt32?
        if token.lowercased().hasPrefix("0x") { id = UInt32(token.dropFirst(2), radix: 16) }
        else if !token.isEmpty && token.utf8.allSatisfy({ $0 >= 48 && $0 <= 57 }) { id = UInt32(token) }
        else { id = nil }
        numericId = id.flatMap { $0 <= 0x1FFFFFFF ? $0 : nil }
    }

    func matches(_ entry: CanBusLogEntry) -> Bool {
        if text.isEmpty { return true }
        let names = entry.signalNames.union(entry.messageName.map { [$0] } ?? [])
        if exactName { return names.contains { $0.caseInsensitiveCompare(text) == .orderedSame } }
        if let numericId { return entry.address == numericId }
        return names.contains { $0.range(of: text, options: .caseInsensitive) != nil }
    }
}

struct CanBusLogEntry: Identifiable {
    let id: UInt64
    let timestampMicros: UInt32
    let bus: Int
    let address: UInt32
    let data: [UInt8]
    var messageName: String? = nil
    var signalNames: Set<String> = []

    var line: String {
        let hex = data.map { String(format: "%02X", Int($0)) }.joined(separator: " ")
        return String(format: "%10llu  %d  %08X  %2d  %@", UInt64(timestampMicros), bus, address, data.count, hex)
    }
}

/// Both histories captured atomically so switching filters also works while paused.
struct CanBusLogSnapshot {
    var all: [CanBusLogEntry] = []
    var changes: [CanBusLogEntry] = []
    var messageNames: Set<String> = []
}

/// Session-owned ring buffers. The BLE callback never publishes per-frame UI updates.
final class CanBusLog {
    private struct Key: Hashable { let bus: Int; let address: UInt32 }
    private let lock = NSLock()
    private var entries = [CanBusLogEntry?](repeating: nil, count: 500)
    private var cursor = 0
    private var count = 0
    private var changes = [CanBusLogEntry?](repeating: nil, count: 500)
    private var changeCursor = 0
    private var changeCount = 0
    private var lastPayloads: [Key: [UInt8]] = [:]
    private var keys = [Key?](repeating: nil, count: 500)
    private var keyCursor = 0
    private var nextId: UInt64 = 0
    private var catalog = CanBusMessageCatalog()

    func setMessageCatalog(_ value: CanBusMessageCatalog) {
        lock.lock()
        defer { lock.unlock() }
        catalog = value
    }

    func append(timestampMicros: UInt32, bus: Int, address: UInt32, data: [UInt8]) {
        lock.lock()
        defer { lock.unlock() }
        let key = Key(bus: bus, address: address)
        let previous = lastPayloads[key]
        let changed = previous.map { $0 != data } ?? true
        if previous == nil {
            if let old = keys[keyCursor] { lastPayloads.removeValue(forKey: old) }
            keys[keyCursor] = key
            keyCursor = (keyCursor + 1) % keys.count
        }
        lastPayloads[key] = data
        let entry = CanBusLogEntry(id: nextId, timestampMicros: timestampMicros, bus: bus, address: address, data: data)
        entries[cursor] = entry
        if changed {
            changes[changeCursor] = entry
            changeCursor = (changeCursor + 1) % changes.count
            changeCount = min(changeCount + 1, changes.count)
        }
        nextId &+= 1
        cursor = (cursor + 1) % entries.count
        count = min(count + 1, entries.count)
    }

    func snapshot(changesOnly: Bool = false) -> [CanBusLogEntry] {
        let snapshot = capture()
        return changesOnly ? snapshot.changes : snapshot.all
    }

    func capture() -> CanBusLogSnapshot {
        lock.lock()
        let all = (0..<count).compactMap { entries[(cursor - 1 - $0 + entries.count) % entries.count] }
        let changed = (0..<changeCount).compactMap { changes[(changeCursor - 1 - $0 + changes.count) % changes.count] }
        let definitions = catalog
        lock.unlock()
        let named: (CanBusLogEntry) -> CanBusLogEntry = { entry in
            var result = entry
            result.messageName = definitions.name(bus: entry.bus, address: entry.address)
            result.signalNames = definitions.signalNames(bus: entry.bus, address: entry.address)
            return result
        }
        return CanBusLogSnapshot(
            all: all.map(named), changes: changed.map(named), messageNames: definitions.messageNames)
    }

    func clear() {
        lock.lock()
        defer { lock.unlock() }
        entries = [CanBusLogEntry?](repeating: nil, count: 500)
        cursor = 0
        count = 0
        changes = [CanBusLogEntry?](repeating: nil, count: 500)
        changeCursor = 0
        changeCount = 0
        lastPayloads.removeAll(keepingCapacity: true)
        keys = [Key?](repeating: nil, count: 500)
        keyCursor = 0
    }
}
