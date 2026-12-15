package com.softwiredtech.dashpilot.datasource

// Timed-out GATT ops: callbacks have no op id, but ATT replies in order, so the next match is the late one.
internal class LateGattCallbacks<K> {
    private val late = ArrayList<K>()
    private var inFlightSwallowed = false

    /** A new op is in flight. */
    fun sent() {
        inFlightSwallowed = false
    }

    /** The in-flight op on [key] timed out and its reply may still come. */
    fun gaveUp(key: K) {
        // A reply swallowed in its flight may have been its own: expecting another would fail every later op.
        if (!inFlightSwallowed) late += key
    }

    /** True if this callback is a given-up op's late one; it is used up. */
    fun isLate(key: K, inFlightKey: K?): Boolean {
        if (late.isEmpty() || !late.remove(key)) return false
        if (key == inFlightKey) inFlightSwallowed = true
        return true
    }

    /** The in-flight op completed: replies come in order, so no older one is still coming. */
    fun completed() = late.clear()

    fun clear() {
        late.clear()
        inFlightSwallowed = false
    }
}
