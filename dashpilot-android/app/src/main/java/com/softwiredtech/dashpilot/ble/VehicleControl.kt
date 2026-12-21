package com.softwiredtech.dashpilot.ble

import android.util.Log
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import java.util.UUID

/**
 * Sends high-level Tesla vehicle-control commands to the DashKit over BLE.
 *
 * The firmware exposes a control characteristic (CADA0004) that accepts a small
 * [opcode][value_lo][value_hi] packet and bit-packs the matching Tesla DBC
 * signal into a CAN frame. Opcodes mirror `vehicle_control.h` in the firmware.
 */
object VehicleControl {

    private const val TAG = "VehicleControl"

    val SERVICE_UUID: UUID = UUID.fromString("CADA0000-CA00-B1E0-B0D6-C000AA0100A1")
    val CONTROL_CHAR_UUID: UUID = UUID.fromString("CADA0004-CA00-B1E0-B0D6-C000AA0100A1")

    // --- UI_vehicleControl (0x273) ---
    const val CMD_CLOSURE: Int = 0x02  // UI_remoteClosureRequest: 1=REAR_TRUNK 2=FRONT_TRUNK
    const val CLOSURE_REAR_TRUNK: Int = 1
    const val CLOSURE_FRONT_TRUNK: Int = 2

    const val CMD_MIRROR_FOLD: Int = 0x04  // UI_mirrorFoldRequest: 1=RETRACT(fold) 2=PRESENT(unfold)
    const val MIRROR_FOLD: Int = 1
    const val MIRROR_UNFOLD: Int = 2

    // --- UI_vehicleControl2 (0x3B3) ---
    const val CMD_GLOVEBOX: Int = 0x0F              // 1=open (UI_gloveboxRequest)

    // --- Battery preheat (firmware fakes UI_tripPlanning 0x082) ---
    const val CMD_BATTERY_PREHEAT: Int = 0x35       // 1=start injecting preheat, 0=stop

    // --- UI_chargeRequest (0x333) ---
    const val CMD_CHARGE_PORT_OPEN: Int = 0x0D   // 1=open
    const val CMD_CHARGE_PORT_CLOSE: Int = 0x0E  // 1=close

    // --- Infotainment multi-finger tap binding ---
    // Tells the firmware which action to run when it sees an N-finger tap on
    // UI_status2.UI_activeTouchPoints. The value packs the finger count (3..5) in
    // the high byte and the action code in the low byte. Action codes are the
    // gestureValue each control carries in VehicleControls.kt (the source of
    // truth); 0 means "unbound".
    const val CMD_MULTI_FINGER_ACTION: Int = 0x40
    const val GESTURE_ACTION_NONE: Int = 0
    const val GESTURE_REGEN_CYCLE = 14

    // --- Auto wiper-off automation toggle ---
    // Arms/disarms the firmware's auto wiper-off automation. 1=enable, 0=disable.
    // The firmware persists it in NVS (wiper_off module).
    const val CMD_WIPER_OFF_ENABLE: Int = 0x41
    // Turn signal off when shifting into Park (firmware signal_off module, persisted in NVS).
    const val CMD_SIGNAL_OFF_ENABLE: Int = 0x53
    // 1=enable, 0=disable. Persisted in NVS by the firmware.
    const val CMD_TOUCH_AUTO_HIGH_BEAM_ENABLE: Int = 0x51

    // --- Enter BLE pairing mode ---
    // Opens a window on the firmware during which one new (not-yet-bonded) device
    // may pair. Only this already-paired phone can send it (the control char
    // requires an encrypted link). Value is ignored by the firmware.
    const val CMD_ENTER_PAIRING: Int = 0x42

    // --- Rear AC fan toggle (UI_hvacRequest 0x2F3) ---
    // The firmware reads the live UI_hvacReqSecondRowState and flips it OFF <->
    // HIGH, so this is a single momentary command with no value (value ignored).
    const val CMD_REAR_FAN_TOGGLE: Int = 0x43

    // --- Reboot the DashKit ---
    // Restarts the ESP32 (esp_restart). Value is ignored by the firmware.
    const val CMD_REBOOT: Int = 0x44

    // --- Keepalive ping ---
    // Sent every ~15 s while connected and foregrounded; after the first ping
    // the firmware drops the link after 60 s of silence. Value is ignored.
    const val CMD_PING: Int = 0x45

    // --- Keep climate on after leaving the car (UI_hvacRequest 0x2F3) ---
    // Arms/disarms the firmware's climate-keep automation. 1=enable, 0=disable.
    // The firmware persists it in NVS (climate_keep module).
    const val CMD_CLIMATE_KEEP_ENABLE: Int = 0x46

    // --- Climate-keep duration ---
    // Minutes the climate-keep automation runs after the driver leaves.
    // The firmware clamps to 1..60 and persists it in NVS.
    const val CMD_CLIMATE_KEEP_DURATION: Int = 0x47

    // --- Mirror auto-dip on reverse toggle (UI_vehicleControl 0x273) ---
    // The firmware flips the live UI_mirrorDipOnReverse bit. Only acts while the
    // car is in reverse; the override drops when it leaves reverse. Value ignored.
    const val CMD_MIRROR_DIP_TOGGLE: Int = 0x48

    // --- Sport kick-down (UI_powertrainControl 0x334) ---
    // 1=enable, 0=disable. Persisted in NVS by the firmware.
    const val CMD_SPORT_KICKDOWN_ENABLE: Int = 0x49
    // Trigger pedal percent, clamped to 10..95. Persisted in NVS by the firmware.
    const val CMD_SPORT_KICKDOWN_THRESHOLD: Int = 0x4A

    // --- AC swing (UI_ventPanelControlRequest 0x253), values in AcSwingSettings.kt ---
    const val CMD_AC_SWING_SIDE: Int = 0x4C
    const val CMD_AC_SWING_INTENSITY: Int = 0x4D
    const val CMD_AC_SWING_TOGGLE: Int = 0x4E

    // --- Door unlatch (VCSEC_requests 0x1F9); value = door index ---
    const val CMD_DOOR_UNLATCH: Int = 0x50
    const val DOOR_FRONT_LEFT: Int = 0
    const val DOOR_FRONT_RIGHT: Int = 1
    const val DOOR_REAR_LEFT: Int = 2
    const val DOOR_REAR_RIGHT: Int = 3

    // --- Regen limit ---
    // Value 0..100 = regen limit in percent (0 = regen off). Any value above
    // 100 clears the override (car default). Not persisted. The firmware
    // reports the limit in the CAN stream (status bus 0xDA, id 0x7DA) at each
    // change and every second. It resets the limit in P, when the drive
    // inverter goes silent, and on reboot. It only acts in R/N/D.
    const val CMD_REGEN_LIMIT_SET: Int = 0x56
    // Steps 0 -> 25 -> 50 -> 75 -> car default. Value ignored.
    const val CMD_REGEN_LIMIT_CYCLE: Int = 0x55
    const val REGEN_LIMIT_DEFAULT: Int = 0xFF
    // The steps of CMD_REGEN_LIMIT_CYCLE, in firmware order.
    val REGEN_LIMIT_STEPS: List<Int> = listOf(0, 25, 50, 75, REGEN_LIMIT_DEFAULT)

    /**
     * The limit that the firmware applies after one cycle command. Same rule
     * as cycle_limit() in the firmware: from the car default, go to 0. Else go
     * to the first step above the current limit, or to the car default.
     */
    fun nextRegenLimit(current: Int): Int {
        if (current > 100) return 0
        return REGEN_LIMIT_STEPS.firstOrNull { it in 1..100 && it > current } ?: REGEN_LIMIT_DEFAULT
    }

    /** Bind (or clear, with actionValue 0) an N-finger tap to a control action. */
    fun sendFingerAction(manager: DashKitBleManager, fingers: Int, actionValue: Int): Boolean {
        if (actionValue == GESTURE_REGEN_CYCLE && !FirmwareFeatures.supports(FirmwareFeature.REGEN_LIMIT)) return false
        return send(manager, CMD_MULTI_FINGER_ACTION, (fingers shl 8) or (actionValue and 0xFF))
    }

    /** Enable or disable the firmware's auto wiper-off automation. */
    fun sendWiperOff(manager: DashKitBleManager, enabled: Boolean): Boolean =
        send(manager, CMD_WIPER_OFF_ENABLE, if (enabled) 1 else 0)

    /** Enable or disable the firmware's turn-signal-off-in-Park automation. */
    fun sendSignalOff(manager: DashKitBleManager, enabled: Boolean): Boolean =
        send(manager, CMD_SIGNAL_OFF_ENABLE, if (enabled) 1 else 0)

    fun sendTouchAutoHighBeamEnable(manager: DashKitBleManager, enabled: Boolean): Boolean =
        send(manager, CMD_TOUCH_AUTO_HIGH_BEAM_ENABLE, if (enabled) 1 else 0)

    /** Enable or disable the firmware's keep-climate-on automation. */
    fun sendClimateKeep(manager: DashKitBleManager, enabled: Boolean): Boolean =
        send(manager, CMD_CLIMATE_KEEP_ENABLE, if (enabled) 1 else 0)

    /** Set how many minutes the keep-climate-on automation runs. */
    fun sendClimateKeepDuration(manager: DashKitBleManager, minutes: Int): Boolean =
        send(manager, CMD_CLIMATE_KEEP_DURATION, minutes)

    fun sendSportKickdown(manager: DashKitBleManager, enabled: Boolean): Boolean =
        send(manager, CMD_SPORT_KICKDOWN_ENABLE, if (enabled) 1 else 0)

    fun sendSportKickdownThreshold(manager: DashKitBleManager, percent: Int): Boolean =
        send(manager, CMD_SPORT_KICKDOWN_THRESHOLD, percent)

    /** Pop one door latch (firmware refuses it in R/N/D or while moving). */
    fun sendDoorUnlatch(manager: DashKitBleManager, door: Int, onRefused: () -> Unit): Boolean =
        send(manager, CMD_DOOR_UNLATCH, door, onRefused)

    /** Set the regen limit in percent, or [REGEN_LIMIT_DEFAULT] for the car default. */
    fun sendRegenLimit(manager: DashKitBleManager, percent: Int): Boolean =
        send(manager, CMD_REGEN_LIMIT_SET, percent)

    /** Step the regen limit: 0 -> 25 -> 50 -> 75 -> car default (value ignored). */
    fun sendRegenLimitCycle(manager: DashKitBleManager, onRefused: () -> Unit): Boolean =
        send(manager, CMD_REGEN_LIMIT_CYCLE, 0, onRefused)

    fun sendAcSwingToggle(manager: DashKitBleManager, onRefused: () -> Unit): Boolean =
        send(manager, CMD_AC_SWING_TOGGLE, 0, onRefused)

    fun sendAcSwingSide(manager: DashKitBleManager, side: Int): Boolean =
        send(manager, CMD_AC_SWING_SIDE, side)

    fun sendAcSwingIntensity(manager: DashKitBleManager, intensity: Int): Boolean =
        send(manager, CMD_AC_SWING_INTENSITY, intensity)

    /** Ask the DashKit to open a pairing window for one new device. */
    fun sendEnterPairing(manager: DashKitBleManager): Boolean {
        val ok = send(manager, CMD_ENTER_PAIRING, 1)
        // DashKit drops this phone to free its single connection slot for the
        // new device; tell the manager so it doesn't auto-reconnect and steal
        // the slot back during the window.
        if (ok) manager.expectPairingWindowDrop()
        return ok
    }

    /** Toggle the rear AC fan (firmware flips OFF <-> HIGH; value ignored). */
    fun sendRearFanToggle(manager: DashKitBleManager, onRefused: () -> Unit): Boolean =
        send(manager, CMD_REAR_FAN_TOGGLE, 1, onRefused)

    /** Toggle mirror auto-dip while in reverse (no-op outside reverse; value ignored). */
    fun sendMirrorDipToggle(manager: DashKitBleManager, onRefused: () -> Unit): Boolean =
        send(manager, CMD_MIRROR_DIP_TOGGLE, 1, onRefused)

    /** Ask the DashKit to reboot (firmware calls esp_restart; value ignored). */
    fun sendReboot(manager: DashKitBleManager): Boolean =
        send(manager, CMD_REBOOT, 1)

    /** Keepalive ping so the firmware knows this app is still alive. */
    fun sendPing(manager: DashKitBleManager): Boolean =
        send(manager, CMD_PING, 1)

    /**
     * Write a control command to the DashKit. Returns true if the write was
     * dispatched (not necessarily acknowledged). No-op returning false if the
     * link is down or the control characteristic is unavailable.
     */
    fun send(manager: DashKitBleManager, opcode: Int, value: Int, onRefused: (() -> Unit)? = null): Boolean {
        if ((opcode == CMD_CLOSURE || opcode == CMD_DOOR_UNLATCH) && !manager.parkSignal.isParked) return false
        Log.d(TAG, "Sending control 0x%02X value=%d".format(opcode, value and 0xFFFF))
        return manager.writeCommand(SERVICE_UUID, CONTROL_CHAR_UUID, payload(opcode, value), TAG, onRefused)
    }

    fun payload(opcode: Int, value: Int): ByteArray {
        val v = value and 0xFFFF
        return byteArrayOf(
            (opcode and 0xFF).toByte(),
            (v and 0xFF).toByte(),
            ((v shr 8) and 0xFF).toByte()
        )
    }
}
