package com.softwiredtech.dashpilot.datasource

sealed interface ConnectionStatus {
    data object Disconnected : ConnectionStatus
    data object Connecting : ConnectionStatus
    data object Connected : ConnectionStatus
    data class Error(val message: String, val issue: BleIssue? = null) : ConnectionStatus
}

/** Causes of a DashKit error the person can fix, so screens can offer the
 * matching action instead of a dead-end message. */
enum class BleIssue {
    /** Nearby devices (Bluetooth) permission denied for DashPilot. */
    PERMISSION_DENIED,
    /** Bluetooth is turned off. */
    BLUETOOTH_OFF,
    /** DashKit refuses this phone's pairing. */
    PAIRING_REJECTED,
}
