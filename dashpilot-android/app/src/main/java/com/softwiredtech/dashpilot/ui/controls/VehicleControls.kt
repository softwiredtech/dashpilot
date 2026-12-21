package com.softwiredtech.dashpilot.ui.controls

import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.ble.FirmwareFeature
import com.softwiredtech.dashpilot.ble.FirmwareFeatures
import com.softwiredtech.dashpilot.ble.VehicleControl
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.datasource.GattListener
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import com.softwiredtech.dashpilot.ui.theme.OnAccentColor
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R
import java.lang.ref.WeakReference

/**
 * Session state shared by the Controls and Home screens, reset per run.
 *
 * The app does not keep an on/off state for preheat, charge port, mirrors or
 * rear fan: neither the car nor DashKit reports it, and a guess can make the
 * next tap do the opposite. Those controls offer both actions (or a toggle).
 */
object ControlsState {
    // The regen limit that the firmware applies. The firmware reports it in the
    // CAN stream (DASHKIT_STATUS_REGEN_LIMIT_ID), and that report wins. Until
    // it comes, the percentage row and the cycle control set it at once, and
    // the app resets it on a link drop and when the car shifts into P.
    var regenLimit by mutableStateOf(VehicleControl.REGEN_LIMIT_DEFAULT)
    // False while the car's drive system is asleep: the firmware then refuses
    // a regen limit. Wait for a compatible status frame.
    var regenLimitSelectable by mutableStateOf(false)
    // True while the car is in R, N or D.
    var carInGear by mutableStateOf(false)
    // The regen limit works only while the car drives, so the app offers it
    // only in gear. The firmware flag covers a car that stopped sending data.
    // Older firmware does not have the command.
    val regenLimitAvailable: Boolean
        get() = carInGear && (demoMode || (regenLimitSelectable && FirmwareFeatures.supports(FirmwareFeature.REGEN_LIMIT)))
    // True while the demo data source runs. There is no DashKit then, so the
    // regen controls change regenLimit without a BLE write.
    var demoMode by mutableStateOf(false)
}

/** Categories change presentation only; command IDs and gesture codes stay stable. */
enum class ControlCategory(val titleRes: Int, val icon: ImageVector) {
    DOORS(R.string.commands_category_doors, Icons.Rounded.MeetingRoom),
    STORAGE(R.string.commands_category_storage, Icons.Rounded.Inbox),
    MIRRORS(R.string.commands_category_mirrors, Icons.Rounded.Flip),
    CLIMATE(R.string.commands_category_climate, Icons.Rounded.Air),
    DRIVING(R.string.commands_category_driving, Icons.Rounded.Speed),
    BATTERY_CHARGING(R.string.commands_category_battery_charging, Icons.Rounded.EvStation)
}

/**
 * A single vehicle control definition. [labelRes] and [active] are read lazily so
 * they reflect the latest [ControlsState] each recomposition.
 */
data class ControlAction(
    val id: String,
    val category: ControlCategory,
    val icon: ImageVector,
    val labelRes: () -> Int,
    val active: () -> Boolean,
    // Action code sent to the firmware when this control is bound to a
    // multi-finger infotainment gesture (must match multi_finger_action_t in the
    // firmware's multi_finger.h). This is the single source of truth for the
    // gesture codes.
    val gestureValue: Int,
    // Sends the command over BLE and gives feedback. A null manager means no
    // DashKit: the command is not sent and the error banner says so.
    val perform: (DashKitBleManager?) -> Unit = ::performTappedChoice,
    // False keeps the control out of the Controls list. It stays available for
    // multi-finger taps.
    val showInControls: Boolean = true,
    // Button text when it differs from labelRes (which the multi-finger menu
    // uses), e.g. to show a live value.
    val displayLabel: (@Composable () -> String)? = null,
    // False disables the button where it is pinned, e.g. outside of gear.
    val available: () -> Boolean = { true },
    // Two actions instead of one tap, e.g. Open and Close, for commands with
    // separate opcodes whose result the app can't read back. The button shows
    // both; perform then runs the one that was tapped.
    val choices: List<ControlChoice> = emptyList(),
    // Set for closures that must not open while the car is in R, N or D. The
    // button is disabled in gear and shows this reason.
    val inGearReasonRes: Int? = null,
    // Asked before sending, for things the app can't close again.
    val confirmation: ControlConfirmation? = null,
)

/** One of the actions of a two-action control. */
data class ControlChoice(
    // Short button text, e.g. "Open".
    val labelRes: Int,
    // The full action for TalkBack, e.g. "Open Charge Port".
    val descriptionRes: Int,
    val perform: (DashKitBleManager?) -> Unit,
)

/** A confirmation dialog shown before a control sends its command. */
data class ControlConfirmation(
    val titleRes: Int,
    val messageRes: Int,
    // The destructive button, e.g. "Unlatch".
    val buttonRes: Int,
)

// The choice button records the tapped choice and then calls the screen's own
// onClick, which runs perform with that screen's manager. So every screen keeps
// a single click callback.
private var tappedChoice: ControlChoice? = null

private fun performTappedChoice(manager: DashKitBleManager?) {
    val choice = tappedChoice
    tappedChoice = null
    choice?.perform?.invoke(manager)
}

/** Sends one user command and reports the result (haptic, error banner). */
private fun sendCommand(manager: DashKitBleManager?, send: (DashKitBleManager) -> Boolean) {
    CommandFeedback.report(sent = manager?.let(send) ?: false, manager = manager)
}

/**
 * Feedback for vehicle commands the user sends: one haptic per command, and a
 * short message when DashKit could not take it.
 *
 * DashKit answers each control write: it fails the write for an unknown
 * opcode, a full command queue, or a phone that is not the active one. It does
 * not report a command that it accepts and then ignores (e.g. a door unlatch in
 * gear), so the app can't show those.
 */
object CommandFeedback : GattListener {
    // The message for the last command that failed, or null.
    var errorRes by mutableStateOf<Int?>(null)
        private set

    // Result of the last command; the button reads it right after a tap for
    // the haptic.
    internal var lastSent: Boolean? = null

    private val handler = Handler(Looper.getMainLooper())
    private val clear = Runnable { errorRes = null }
    // When the last command was sent, while its write response is due.
    private var sentAt = 0L
    private var listened = WeakReference<DashKitBleManager>(null)

    fun report(sent: Boolean, manager: DashKitBleManager?) {
        lastSent = sent
        if (sent) {
            show(null)
            if (manager != null && listened.get() !== manager) {
                manager.addGattListener(this)
                listened = WeakReference(manager)
            }
            sentAt = SystemClock.elapsedRealtime()
        } else {
            // With a manager, the link is up but the write did not go out
            // (e.g. another BLE operation was still running).
            show(if (manager == null) R.string.control_error_not_connected else R.string.control_error_not_sent)
        }
    }

    // A failed write on the control characteristic soon after a command is
    // that command's answer. No second haptic: one per command.
    override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
        if (characteristic.uuid != VehicleControl.CONTROL_CHAR_UUID || status == BluetoothGatt.GATT_SUCCESS) return
        handler.post {
            if (sentAt != 0L && SystemClock.elapsedRealtime() - sentAt < 3_000) {
                sentAt = 0L
                show(R.string.control_error_refused)
            }
        }
    }

    private fun show(res: Int?) {
        handler.removeCallbacks(clear)
        errorRes = res
        if (res != null) handler.postDelayed(clear, 4_000)
    }
}

/** Confirm on success, reject on failure; older Android has no such constants. */
private fun View.commandHaptic(sent: Boolean) {
    val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        if (sent) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
    } else {
        if (sent) HapticFeedbackConstants.VIRTUAL_KEY else HapticFeedbackConstants.LONG_PRESS
    }
    performHapticFeedback(constant)
}

/** Shows the last command error, if any, as a short banner. */
@Composable
fun CommandErrorBanner(modifier: Modifier = Modifier) {
    val res = CommandFeedback.errorRes ?: return
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(DarkColors.SurfaceSelected)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Rounded.Warning, contentDescription = null, tint = DarkColors.Error, modifier = Modifier.size(20.dp))
        Text(text = stringResource(res), color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
    }
}

// The id of the regen limit cycle control. Pinning it puts the current limit
// on the Drive screen.
const val REGEN_LIMIT_CYCLE_CONTROL_ID = "regen_limit_cycle"

/** "Off", a locale-formatted percentage, or "Default". */
@Composable
fun regenLimitText(value: Int): String = when (value) {
    0 -> stringResource(R.string.automations_regen_limit_off)
    in 1..100 -> java.text.NumberFormat.getPercentInstance().format(value / 100.0)
    else -> stringResource(R.string.automations_regen_limit_default)
}

/** Shared registry of vehicle controls used by both Controls and Home screens. */
val vehicleControls: List<ControlAction> = listOf(
    // Start and stop: the firmware keeps the preheat state but doesn't report
    // it. A multi-finger tap toggles it in the firmware.
    ControlAction(
        id = "battery_preheat",
        category = ControlCategory.BATTERY_CHARGING,
        icon = Icons.Rounded.Thermostat,
        labelRes = { R.string.control_battery_preheat },
        active = { false },
        gestureValue = 2,
        displayLabel = { stringResource(R.string.control_battery_preheat_title) },
        choices = listOf(
            ControlChoice(R.string.control_choice_start, R.string.control_battery_preheat_start) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_BATTERY_PREHEAT, 1) }
            },
            ControlChoice(R.string.control_choice_stop, R.string.control_battery_preheat_stop) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_BATTERY_PREHEAT, 0) }
            },
        ),
    ),
    // The app can't close the frunk, so it asks first.
    ControlAction(
        id = "frunk",
        category = ControlCategory.STORAGE,
        icon = VehicleIcons.Frunk,
        labelRes = { R.string.control_frunk },
        active = { false },
        gestureValue = 4,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_CLOSURE, VehicleControl.CLOSURE_FRONT_TRUNK) }
        },
        inGearReasonRes = R.string.control_shift_to_p_open,
        confirmation = ControlConfirmation(
            R.string.control_confirm_frunk_title,
            R.string.control_confirm_frunk_message,
            R.string.control_confirm_open
        ),
    ),
    // No confirmation: the same request closes a power liftgate again.
    ControlAction(
        id = "trunk",
        category = ControlCategory.STORAGE,
        icon = VehicleIcons.Trunk,
        labelRes = { R.string.control_trunk },
        active = { false },
        gestureValue = 5,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_CLOSURE, VehicleControl.CLOSURE_REAR_TRUNK) }
        },
        inGearReasonRes = R.string.control_shift_to_p_open,
    ),
    // Open and close are separate opcodes and nothing reports the door, so the
    // button offers both. A multi-finger tap alternates in the firmware.
    ControlAction(
        id = "charge_port",
        category = ControlCategory.BATTERY_CHARGING,
        icon = Icons.Rounded.EvStation,
        labelRes = { R.string.control_charge_port },
        active = { false },
        gestureValue = 6,
        displayLabel = { stringResource(R.string.control_charge_port_title) },
        choices = listOf(
            ControlChoice(R.string.control_choice_open, R.string.control_charge_port_open_action) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_CHARGE_PORT_OPEN, 1) }
            },
            ControlChoice(R.string.control_choice_close, R.string.control_charge_port_close_action) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_CHARGE_PORT_CLOSE, 1) }
            },
        ),
    ),
    // Fold and unfold are separate values; the app doesn't decode the mirror
    // state, so the button offers both.
    ControlAction(
        id = "mirror_fold",
        category = ControlCategory.MIRRORS,
        icon = Icons.Rounded.Flip,
        labelRes = { R.string.control_mirrors },
        active = { false },
        gestureValue = 3,
        displayLabel = { stringResource(R.string.control_mirrors_title) },
        choices = listOf(
            ControlChoice(R.string.control_choice_fold, R.string.control_mirrors_fold) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_MIRROR_FOLD, VehicleControl.MIRROR_FOLD) }
            },
            ControlChoice(R.string.control_choice_unfold, R.string.control_mirrors_unfold) { manager ->
                sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_MIRROR_FOLD, VehicleControl.MIRROR_UNFOLD) }
            },
        ),
    ),
    // The firmware only has a toggle: it flips the car's live rear fan state.
    ControlAction(
        id = "rear_fan",
        category = ControlCategory.CLIMATE,
        icon = Icons.Rounded.Air,
        labelRes = { R.string.control_rear_fan },
        active = { false },
        gestureValue = 7,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.sendRearFanToggle(it) }
        }
    ),
    ControlAction(
        id = "ac_swing",
        category = ControlCategory.CLIMATE,
        icon = Icons.Rounded.SwapHoriz,
        labelRes = { R.string.control_ac_swing },
        active = { false },
        gestureValue = 9,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.sendAcSwingToggle(it) }
        }
    ),
    // Momentary: the firmware only acts in reverse and drops the override when
    // the car leaves reverse, so there is no stable on/off state to show.
    ControlAction(
        id = "mirror_dip",
        category = ControlCategory.MIRRORS,
        icon = Icons.Rounded.SouthEast,
        labelRes = { R.string.control_mirror_dip },
        active = { false },
        gestureValue = 8,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.sendMirrorDipToggle(it) }
        }
    ),
    // Multi-finger tap only: the Controls list has the percentage row instead.
    // Steps the limit and moves ControlsState.regenLimit with the same rule, so
    // the percentage row shows the new step.
    ControlAction(
        id = REGEN_LIMIT_CYCLE_CONTROL_ID,
        category = ControlCategory.DRIVING,
        icon = Icons.Rounded.Bolt,
        labelRes = { R.string.control_regen_limit_cycle },
        // The firmware reports the limit, so this state is real.
        active = { ControlsState.regenLimit <= 100 },
        gestureValue = VehicleControl.GESTURE_REGEN_CYCLE,
        perform = { manager ->
            if (ControlsState.regenLimitAvailable) {
                val sent = if (manager != null) VehicleControl.sendRegenLimitCycle(manager) else ControlsState.demoMode
                CommandFeedback.report(sent, manager)
                if (sent) {
                    ControlsState.regenLimit = VehicleControl.nextRegenLimit(ControlsState.regenLimit)
                }
            }
        },
        showInControls = false,
        displayLabel = {
            stringResource(R.string.control_regen_limit_value, regenLimitText(ControlsState.regenLimit))
        },
        available = { ControlsState.regenLimitAvailable },
    ),
    // Door unlatch: a momentary latch release per door, like the Tesla app's
    // "Unlatch Door". The firmware refuses it in R/N/D or while moving, and the
    // app can't close the door again, so it asks first.
    unlatchControl("unlatch_front_left", R.string.control_unlatch_front_left, 10,
        VehicleControl.DOOR_FRONT_LEFT, R.string.control_confirm_unlatch_front_left),
    unlatchControl("unlatch_front_right", R.string.control_unlatch_front_right, 11,
        VehicleControl.DOOR_FRONT_RIGHT, R.string.control_confirm_unlatch_front_right),
    unlatchControl("unlatch_rear_left", R.string.control_unlatch_rear_left, 12,
        VehicleControl.DOOR_REAR_LEFT, R.string.control_confirm_unlatch_rear_left),
    unlatchControl("unlatch_rear_right", R.string.control_unlatch_rear_right, 13,
        VehicleControl.DOOR_REAR_RIGHT, R.string.control_confirm_unlatch_rear_right),
    // Glovebox is an electronic latch release: open only (closed by hand).
    ControlAction(
        id = "glovebox",
        category = ControlCategory.STORAGE,
        icon = Icons.Rounded.Inbox,
        labelRes = { R.string.control_glovebox },
        active = { false },
        gestureValue = 1,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.send(it, VehicleControl.CMD_GLOVEBOX, 1) }
        }
    )
)

private fun unlatchControl(id: String, labelRes: Int, gestureValue: Int, door: Int, confirmTitleRes: Int) =
    ControlAction(
        id = id,
        category = ControlCategory.DOORS,
        icon = Icons.Rounded.MeetingRoom,
        labelRes = { labelRes },
        active = { false },
        gestureValue = gestureValue,
        perform = { manager ->
            sendCommand(manager) { VehicleControl.sendDoorUnlatch(it, door) }
        },
        inGearReasonRes = R.string.control_shift_to_p_unlatch,
        confirmation = ControlConfirmation(
            confirmTitleRes,
            R.string.control_confirm_door_message,
            R.string.control_confirm_unlatch
        ),
    )

/** Looks up a control by id, or null if [id] is null/unknown. */
fun controlById(id: String?): ControlAction? =
    id?.let { wanted -> vehicleControls.firstOrNull { it.id == wanted } }

/**
 * Reusable control button shared by the Controls and Home screens. Tap fires
 * [onClick], after a confirmation if the control has one. An optional
 * [onLongClick] toggles the pin; it stays available while disconnected, so
 * pinning can be set up without a DashKit. Shows a pin badge when [pinned].
 * Disabled when not [enabled], and for closures while the car is in gear.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ControlActionButton(
    action: ControlAction,
    pinned: Boolean,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null
) {
    val view = LocalView.current
    val blockedInGear = action.inGearReasonRes != null && ControlsState.carInGear
    val isEnabled = enabled && !blockedInGear
    var confirming by remember { mutableStateOf(false) }
    // One haptic per command, from the result the control just reported.
    val run: () -> Unit = {
        CommandFeedback.lastSent = null
        onClick()
        CommandFeedback.lastSent?.let { view.commandHaptic(it) }
    }
    val pinnedText = stringResource(R.string.control_pinned_cd)
    val pinLabel = stringResource(if (pinned) R.string.control_unpin_from_drive else R.string.control_pin_to_drive)
    val active = action.active()
    val title = action.displayLabel?.invoke() ?: stringResource(action.labelRes())
    // Labels wrap to a second line, and further with large text.
    val labelMaxLines = if (LocalDensity.current.fontScale >= 1.5f) Int.MAX_VALUE else 2

    Box(modifier = modifier.fillMaxWidth()) {
        if (action.choices.isEmpty()) {
            val foreground = if (active) OnAccentColor else Color.White
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (active) AccentColor else DarkColors.Surface)
                    // A tap only fires the control when enabled; a long press
                    // still toggles the pin.
                    .combinedClickable(
                        enabled = isEnabled || onLongClick != null,
                        role = Role.Button,
                        onLongClickLabel = if (onLongClick != null) pinLabel else null,
                        onClick = {
                            if (isEnabled) {
                                if (action.confirmation != null) confirming = true else run()
                            }
                        },
                        onLongClick = onLongClick
                    )
                    .semantics {
                        if (pinned) stateDescription = pinnedText
                        if (!isEnabled && onLongClick == null) disabled()
                    }
                    // Grows past the 56 dp minimum when large text needs it.
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .alpha(if (isEnabled) 1f else 0.5f)
                        .background(
                            if (active) OnAccentColor.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.08f),
                            RoundedCornerShape(10.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = action.icon,
                        contentDescription = null,
                        tint = foreground,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.size(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = foreground,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = labelMaxLines,
                        modifier = Modifier.alpha(if (isEnabled) 1f else 0.5f)
                    )
                    // Not dimmed: it explains why the button is off.
                    if (blockedInGear) {
                        action.inGearReasonRes?.let {
                            Text(text = stringResource(it), color = DarkColors.TextMuted, fontSize = 12.sp, maxLines = labelMaxLines)
                        }
                    }
                }
            }
        } else {
            // Title row plus one button per choice, each at least 48 dp tall.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(DarkColors.Surface)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(action.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.size(12.dp))
                    Text(text = title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = labelMaxLines)
                }
                Row(
                    modifier = Modifier.alpha(if (isEnabled) 1f else 0.5f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    action.choices.forEach { choice ->
                        val description = stringResource(choice.descriptionRes)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White.copy(alpha = 0.08f))
                                .combinedClickable(
                                    enabled = isEnabled || onLongClick != null,
                                    role = Role.Button,
                                    onLongClickLabel = if (onLongClick != null) pinLabel else null,
                                    onClick = {
                                        if (isEnabled) {
                                            tappedChoice = choice
                                            run()
                                        }
                                    },
                                    onLongClick = onLongClick
                                )
                                .semantics {
                                    contentDescription = description
                                    if (pinned) stateDescription = pinnedText
                                    if (!isEnabled && onLongClick == null) disabled()
                                }
                                .padding(vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = stringResource(choice.labelRes),
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = TextAlign.Center,
                                maxLines = labelMaxLines
                            )
                        }
                    }
                }
            }
        }
        if (pinned) {
            Icon(
                imageVector = Icons.Rounded.PushPin,
                // The button's state description says "Pinned".
                contentDescription = null,
                tint = if (active) OnAccentColor else Color.White,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 6.dp, end = 16.dp)
                    .size(16.dp)
            )
        }
    }

    val confirmation = action.confirmation
    if (confirming && confirmation != null) {
        AlertDialog(
            onDismissRequest = { confirming = false },
            title = { Text(stringResource(confirmation.titleRes)) },
            text = { Text(stringResource(confirmation.messageRes)) },
            confirmButton = {
                TextButton(onClick = {
                    confirming = false
                    // The car may have shifted while the dialog was open.
                    if (isEnabled) run()
                }) { Text(stringResource(confirmation.buttonRes), color = DarkColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = false }) { Text(stringResource(R.string.common_cancel)) }
            }
        )
    }
}
