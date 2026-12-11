package com.softwiredtech.dashpilot.datasource

import java.util.ArrayDeque
import java.util.Locale

data class CanBusLogEntry(val id: Long, val frame: RawCanFrame) {
    val key = CanBusId(frame.bus, frame.address)
    val line: String by lazy {
        val hex = frame.data.joinToString(" ") { "%02X".format(it.toInt() and 255) }
        String.format(Locale.ROOT, "%10d  %d  %08X  %2d  %s",
            frame.timestampMicros, frame.bus, frame.address, frame.data.size, hex)
    }
}

data class CanBusLogSnapshot(
    val all: List<CanBusLogEntry> = emptyList(),
    val changes: List<CanBusLogEntry> = emptyList()
) {
    fun lines(query: String, changesOnly: Boolean, catalog: CanBusMessageCatalog): List<Pair<Long, String>> {
        val id = canBusAddress(query)
        val matches = if (id == null && query.isNotBlank()) catalog.search(query) else emptySet()
        return (if (changesOnly) changes else all).filter {
            query.isBlank() || if (id != null) it.key.address == id else it.key in matches
        }.map { it.id to it.line }
    }
}

class CanBusLog(private val capacity: Int = 500) {
    init { require(capacity > 0) }
    private val entries = ArrayDeque<CanBusLogEntry>()
    private val changes = ArrayDeque<CanBusLogEntry>()
    private val lastPayloads = LinkedHashMap<CanBusId, ByteArray>()
    private var nextId = 0L
    @Volatile var recording = false
        private set
    var catalogProvider: () -> String = { "" }
    var subscriptionWriter: (Set<CanBusId>) -> Boolean = { false }
    private val subscriptionLock = Any()
    private var extra = emptySet<CanBusId>()

    fun subscribe(value: Set<CanBusId>): Boolean = synchronized(subscriptionLock) {
        if (!recording && value.isNotEmpty()) return false
        if (!subscriptionWriter(value)) return false
        extra = value
        true
    }

    fun refreshSubscriptions(): Boolean = synchronized(subscriptionLock) {
        subscriptionWriter(if (recording) extra else emptySet())
    }
    private var catalog: CanBusMessageCatalog? = null

    @Synchronized fun start(): CanBusMessageCatalog {
        recording = true
        return catalog ?: CanBusMessageCatalog(catalogProvider()).also { catalog = it }
    }

    fun stop() {
        synchronized(this) {
            if (!recording) return
            recording = false
            clear()
        }
        synchronized(subscriptionLock) {
            extra = emptySet()
            subscriptionWriter(extra)
        }
    }

    @Synchronized fun append(frame: RawCanFrame) {
        if (!recording) return
        val key = CanBusId(frame.bus, frame.address)
        val previous = lastPayloads[key]
        if (previous == null && lastPayloads.size == capacity) lastPayloads.remove(lastPayloads.keys.first())
        lastPayloads[key] = frame.data
        val entry = CanBusLogEntry(nextId++, frame)
        if (entries.size == capacity) entries.removeFirst()
        entries.addLast(entry)
        if (previous == null || !previous.contentEquals(frame.data)) {
            if (changes.size == capacity) changes.removeFirst()
            changes.addLast(entry)
        }
    }

    @Synchronized fun capture() = CanBusLogSnapshot(entries.toList().asReversed(), changes.toList().asReversed())

    @Synchronized fun clear() {
        entries.clear()
        changes.clear()
        lastPayloads.clear()
    }
}
