package com.softwiredtech.dashpilot.datasource

/** Definitions from the active vehicle profile, keyed by physical bus and CAN ID. */
class CanBusMessageCatalog private constructor(private val names: Map<Pair<Int, Int>, String>,
    private val signals: Map<Pair<Int, Int>, Set<String>>) {
    val messageNames: Set<String> = names.values.toSet() + signals.values.flatten()
    fun name(bus: Int, address: Int): String? = names[bus to address]

    fun signalNames(bus: Int, address: Int): Set<String> = signals[bus to address].orEmpty()

    companion object {
        private val message = Regex("""^\s*BO_\s+(\d+)\s+(\S+)\s*:\s*\d+\s+.*$""")
        private val signal = Regex("""^\s*SG_\s+(\w+)\s*(?:[mM]\d*M?\s*)?:.*$""")
        fun fromDbcs(buses: IntArray, contents: Array<String>): CanBusMessageCatalog {
            require(buses.size == contents.size)
            val names = mutableMapOf<Pair<Int, Int>, String>()
            val signals = mutableMapOf<Pair<Int, Int>, MutableSet<String>>()
            contents.forEachIndexed { index, dbc ->
                var current: Pair<Int, Int>? = null
                dbc.lineSequence().forEach { line ->
                    if (line.trimStart().startsWith("BO_ ")) {
                        current = null
                        val match = message.matchEntire(line) ?: return@forEach
                        val raw = match.groupValues[1].toLongOrNull() ?: return@forEach
                        if (raw !in 0..0xFFFFFFFFL) return@forEach
                        // DBC bit 31 marks extended IDs and is not part of the CAN ID.
                        val id = if (raw and 0x80000000L != 0L) raw and 0x1FFFFFFFL else raw
                        if (id > 0x1FFFFFFFL) return@forEach
                        val key = buses[index] to id.toInt()
                        names[key] = match.groupValues[2]
                        signals[key] = mutableSetOf()
                        current = key
                    } else {
                        val key = current ?: return@forEach
                        val match = signal.matchEntire(line) ?: return@forEach
                        signals.getValue(key).add(match.groupValues[1])
                    }
                }
            }
            return CanBusMessageCatalog(names.toMap(), signals.mapValues { it.value.toSet() })
        }
        fun empty(): CanBusMessageCatalog = CanBusMessageCatalog(emptyMap(), emptyMap())
    }
}

/** Message and signal names are searchable; exact known names take precedence over name fragments, e.g. DAS_status vs DAS_status2. */
class CanBusMessageFilter(query: String, knownNames: Set<String>) {
    private val text = query.trim()
    private val exactName = knownNames.any { it.equals(text, ignoreCase = true) }
    private val numericId: Long? = run {
        val token = Regex("""^.*\(\s*(0[xX][0-9a-fA-F]+)\s*\)$""")
            .matchEntire(text)?.groupValues?.get(1) ?: text
        val number = when {
            token.startsWith("0x", ignoreCase = true) -> token.drop(2).toLongOrNull(16)
            token.isNotEmpty() && token.all { it in '0'..'9' } -> token.toLongOrNull()
            else -> null
        }
        number?.takeIf { it in 0..0x1FFFFFFFL }
    }

    private fun names(entry: CanBusLogEntry): Sequence<String> =
        listOfNotNull(entry.messageName).asSequence() + entry.signalNames.asSequence()

    fun matches(entry: CanBusLogEntry): Boolean = when {
        text.isEmpty() -> true
        exactName -> names(entry).any { it.equals(text, ignoreCase = true) }
        numericId != null -> (entry.address.toLong() and 0xFFFFFFFFL) == numericId
        else -> names(entry).any { it.contains(text, ignoreCase = true) }
    }
}
