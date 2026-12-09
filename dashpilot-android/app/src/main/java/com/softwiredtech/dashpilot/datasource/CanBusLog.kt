package com.softwiredtech.dashpilot.datasource

import java.util.ArrayDeque
import java.util.Locale

data class CanBusLogEntry(val id: Long, val timestampMicros: Long, val bus: Int,
    val address: Int, val byteCount: Int, val hexData: String, val messageName: String? = null,
    val signalNames: Set<String> = emptySet()) {
    fun line(): String = String.format(Locale.ROOT, "%10d  %d  %08X  %2d  %s",
        timestampMicros, bus, address, byteCount, hexData)
}

data class CanBusLogSnapshot(
    val all: List<CanBusLogEntry> = emptyList(),
    val changes: List<CanBusLogEntry> = emptyList(),
    val messageNames: Set<String> = emptySet()
)

/** A session-owned, bounded receive log. UI polling never runs on the BLE callback. */
class CanBusLog(private val capacity: Int = 500) {
    init { require(capacity > 0) }
    private val entries = ArrayDeque<Pair<Long, RawCanFrame>>()
    private val changes = ArrayDeque<Pair<Long, RawCanFrame>>()
    // Bound comparison history too, including for extended CAN IDs.
    private val lastPayloads = LinkedHashMap<Long, ByteArray>()
    private var nextId = 0L
    private var catalog = CanBusMessageCatalog.empty()
    @Synchronized fun setMessageCatalog(value: CanBusMessageCatalog) { catalog = value }

    @Synchronized fun append(frame: RawCanFrame) {
        val key = (frame.bus.toLong() shl 32) or (frame.address.toLong() and 0xFFFFFFFFL)
        val previous = lastPayloads[key]
        val changed = previous == null || !previous.contentEquals(frame.data)
        val owned = RawCanFrame(frame.bus, frame.address, frame.data.copyOf(), frame.timestampMicros)
        if (previous == null && lastPayloads.size == capacity) lastPayloads.remove(lastPayloads.keys.first())
        lastPayloads[key] = owned.data
        val entry = nextId++ to owned
        if (entries.size == capacity) entries.removeFirst()
        entries.addLast(entry)
        if (changed) {
            if (changes.size == capacity) changes.removeFirst()
            changes.addLast(entry)
        }
    }

    fun snapshot(changesOnly: Boolean = false): List<CanBusLogEntry> =
        capture().let { if (changesOnly) it.changes else it.all }

    fun capture(): CanBusLogSnapshot {
        val (all, changed, definitions) = synchronized(this) { Triple(entries.toList(), changes.toList(), catalog) }
        return CanBusLogSnapshot(format(all, definitions), format(changed, definitions), definitions.messageNames)
    }

    private fun format(copy: List<Pair<Long, RawCanFrame>>, definitions: CanBusMessageCatalog): List<CanBusLogEntry> =
        copy.asReversed().map { (id, frame) ->
            CanBusLogEntry(id, frame.timestampMicros, frame.bus, frame.address, frame.data.size,
                buildString(frame.data.size * 3) {
                    frame.data.forEachIndexed { index, byte ->
                        if (index > 0) append(' ')
                        val value = byte.toInt() and 0xFF
                        append("0123456789ABCDEF"[value ushr 4])
                        append("0123456789ABCDEF"[value and 15])
                    }
                }, definitions.name(frame.bus, frame.address), definitions.signalNames(frame.bus, frame.address))
        }

    @Synchronized fun clear() { entries.clear(); changes.clear(); lastPayloads.clear() }
}
