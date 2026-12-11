package com.softwiredtech.dashpilot.datasource

data class CanBusId(val bus: Int, val address: Int) {
    val label: String get() = "$bus:0x${address.toString(16).uppercase()}"
}

data class CanBusMessage(val key: CanBusId, val name: String, val signals: List<String>)

class CanBusMessageCatalog(encoded: String = "") {
    // Transport rows from the already parsed native DBC: bus, ID, message, signals.
    val messages = encoded.lineSequence().filter { it.isNotBlank() }.map { row ->
        val fields = row.split('\t')
        CanBusMessage(CanBusId(fields[0].toInt(), fields[1].toInt()), fields[2], fields.drop(3))
    }.toList()
    private val names = messages.flatMap { listOf(it.name) + it.signals }.toSet()

    fun search(query: String): Set<CanBusId> {
        val text = query.trim()
        canBusAddress(text)?.let { id -> return messages.filter { it.key.address == id }.map { it.key }.toSet() }
        val exact = names.any { it.equals(text, true) }
        return messages.filter { message ->
            (listOf(message.name) + message.signals).any {
                if (exact) it.equals(text, true) else it.contains(text, true)
            }
        }.map { it.key }.toSet()
    }
}

fun canBusAddress(query: String): Int? {
    val text = query.trim().substringAfterLast('(').removeSuffix(")").trim()
    val value = if (text.startsWith("0x", true)) text.drop(2).toLongOrNull(16)
        else if (text.isNotEmpty() && text.all { it in '0'..'9' }) text.toLongOrNull() else null
    return value?.takeIf { it in 0..0x1FFFFFFF }?.toInt()
}
