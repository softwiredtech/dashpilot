package com.softwiredtech.dashpilot.ui.controls

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.rounded.Air
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SouthEast
import androidx.compose.material.icons.rounded.EvStation
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.MeetingRoom
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.ble.FirmwareFeature
import com.softwiredtech.dashpilot.ble.FirmwareFeatures
import com.softwiredtech.dashpilot.ble.VehicleControl
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R

/**
 * Session-scoped toggle state for controls the firmware exposes as separate
 * on/off (or open/close) opcodes — there is no readback from the car, so this
 * is shared in-memory between the Controls and Home screens and reset per run.
 */
object ControlsState {
    var preheatOn by mutableStateOf(false)
    var chargePortOpen by mutableStateOf(false)
    var mirrorsFolded by mutableStateOf(false)
    // Cosmetic only: whether our rear-fan override is active (firmware injecting).
    // The firmware picks the injected value (HIGH/OFF) from the live bus when it
    // starts, so there's no readback and this is just on/off for the override.
    var rearFanOn by mutableStateOf(false)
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
    // Nullable manager: when null (e.g. debug testing without a DashKit) the
    // command is simulated — toggle state still flips, momentary actions no-op.
    val perform: (DashKitBleManager?) -> Unit,
    // False keeps the control out of the Controls list. It stays available for
    // multi-finger taps.
    val showInControls: Boolean = true,
    // Button text when it differs from labelRes (which the multi-finger menu
    // uses), e.g. to show a live value.
    val displayLabel: (@Composable () -> String)? = null,
    // False disables the button where it is pinned, e.g. outside of gear.
    val available: () -> Boolean = { true },
)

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
    ControlAction(
        id = "battery_preheat",
        category = ControlCategory.BATTERY_CHARGING,
        icon = Icons.Rounded.Thermostat,
        labelRes = { if (ControlsState.preheatOn) R.string.control_battery_preheat_on else R.string.control_battery_preheat_off },
        active = { ControlsState.preheatOn },
        gestureValue = 2,
        perform = { manager ->
            val next = !ControlsState.preheatOn
            if (manager == null ||
                VehicleControl.send(manager, VehicleControl.CMD_BATTERY_PREHEAT, if (next) 1 else 0)
            ) {
                ControlsState.preheatOn = next
            }
        }
    ),
    ControlAction(
        id = "frunk",
        category = ControlCategory.STORAGE,
        icon = VehicleIcons.Frunk,
        labelRes = { R.string.control_frunk },
        active = { false },
        gestureValue = 4,
        perform = { manager ->
            manager?.let { VehicleControl.send(it, VehicleControl.CMD_CLOSURE, VehicleControl.CLOSURE_FRONT_TRUNK) }
        }
    ),
    ControlAction(
        id = "trunk",
        category = ControlCategory.STORAGE,
        icon = VehicleIcons.Trunk,
        labelRes = { R.string.control_trunk },
        active = { false },
        gestureValue = 5,
        perform = { manager ->
            manager?.let { VehicleControl.send(it, VehicleControl.CMD_CLOSURE, VehicleControl.CLOSURE_REAR_TRUNK) }
        }
    ),
    ControlAction(
        id = "charge_port",
        category = ControlCategory.BATTERY_CHARGING,
        icon = Icons.Rounded.EvStation,
        labelRes = { if (ControlsState.chargePortOpen) R.string.control_charge_port_open else R.string.control_charge_port_closed },
        active = { ControlsState.chargePortOpen },
        gestureValue = 6,
        perform = { manager ->
            val opcode = if (ControlsState.chargePortOpen) VehicleControl.CMD_CHARGE_PORT_CLOSE
            else VehicleControl.CMD_CHARGE_PORT_OPEN
            if (manager == null || VehicleControl.send(manager, opcode, 1)) {
                ControlsState.chargePortOpen = !ControlsState.chargePortOpen
            }
        }
    ),
    ControlAction(
        id = "mirror_fold",
        category = ControlCategory.MIRRORS,
        icon = Icons.Rounded.Flip,
        labelRes = { if (ControlsState.mirrorsFolded) R.string.control_mirrors_folded else R.string.control_mirrors_unfolded },
        active = { ControlsState.mirrorsFolded },
        gestureValue = 3,
        perform = { manager ->
            val value = if (ControlsState.mirrorsFolded) VehicleControl.MIRROR_UNFOLD
            else VehicleControl.MIRROR_FOLD
            if (manager == null || VehicleControl.send(manager, VehicleControl.CMD_MIRROR_FOLD, value)) {
                ControlsState.mirrorsFolded = !ControlsState.mirrorsFolded
            }
        }
    ),
    ControlAction(
        id = "rear_fan",
        category = ControlCategory.CLIMATE,
        icon = Icons.Rounded.Air,
        labelRes = { if (ControlsState.rearFanOn) R.string.control_rear_fan_on else R.string.control_rear_fan_off },
        active = { ControlsState.rearFanOn },
        gestureValue = 7,
        perform = { manager ->
            if (manager == null || VehicleControl.sendRearFanToggle(manager)) {
                ControlsState.rearFanOn = !ControlsState.rearFanOn
            }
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
            manager?.let { VehicleControl.sendAcSwingToggle(it) }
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
            manager?.let { VehicleControl.sendMirrorDipToggle(it) }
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
            val sent = ControlsState.regenLimitAvailable &&
                if (manager != null) VehicleControl.sendRegenLimitCycle(manager) else ControlsState.demoMode
            if (sent) {
                ControlsState.regenLimit = VehicleControl.nextRegenLimit(ControlsState.regenLimit)
            }
        },
        showInControls = false,
        displayLabel = {
            stringResource(R.string.control_regen_limit_value, regenLimitText(ControlsState.regenLimit))
        },
        available = { ControlsState.regenLimitAvailable },
    ),
    // Door unlatch: a momentary latch release per door, like the Tesla app's
    // "Unlatch Door". The firmware refuses it in R/N/D or while moving.
    ControlAction(
        id = "unlatch_front_left",
        category = ControlCategory.DOORS,
        icon = Icons.Rounded.MeetingRoom,
        labelRes = { R.string.control_unlatch_front_left },
        active = { false },
        gestureValue = 10,
        perform = { manager ->
            manager?.let { VehicleControl.sendDoorUnlatch(it, VehicleControl.DOOR_FRONT_LEFT) }
        }
    ),
    ControlAction(
        id = "unlatch_front_right",
        category = ControlCategory.DOORS,
        icon = Icons.Rounded.MeetingRoom,
        labelRes = { R.string.control_unlatch_front_right },
        active = { false },
        gestureValue = 11,
        perform = { manager ->
            manager?.let { VehicleControl.sendDoorUnlatch(it, VehicleControl.DOOR_FRONT_RIGHT) }
        }
    ),
    ControlAction(
        id = "unlatch_rear_left",
        category = ControlCategory.DOORS,
        icon = Icons.Rounded.MeetingRoom,
        labelRes = { R.string.control_unlatch_rear_left },
        active = { false },
        gestureValue = 12,
        perform = { manager ->
            manager?.let { VehicleControl.sendDoorUnlatch(it, VehicleControl.DOOR_REAR_LEFT) }
        }
    ),
    ControlAction(
        id = "unlatch_rear_right",
        category = ControlCategory.DOORS,
        icon = Icons.Rounded.MeetingRoom,
        labelRes = { R.string.control_unlatch_rear_right },
        active = { false },
        gestureValue = 13,
        perform = { manager ->
            manager?.let { VehicleControl.sendDoorUnlatch(it, VehicleControl.DOOR_REAR_RIGHT) }
        }
    ),
    // Glovebox is an electronic latch release: open only (closed by hand).
    ControlAction(
        id = "glovebox",
        category = ControlCategory.STORAGE,
        icon = Icons.Rounded.Inbox,
        labelRes = { R.string.control_glovebox },
        active = { false },
        gestureValue = 1,
        perform = { manager ->
            manager?.let { VehicleControl.send(it, VehicleControl.CMD_GLOVEBOX, 1) }
        }
    )
)

/** Looks up a control by id, or null if [id] is null/unknown. */
fun controlById(id: String?): ControlAction? =
    id?.let { wanted -> vehicleControls.firstOrNull { it.id == wanted } }

/**
 * Reusable control button shared by the Controls and Home screens. Tap fires
 * [onClick]; an optional [onLongClick] toggles the pin. Shows a pin badge when
 * [pinned] and dims when not [enabled].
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
    val active = action.active()
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .alpha(if (enabled) 1f else 0.5f)
            .background(if (active) AccentColor else DarkColors.Surface)
            // Long-press (pin toggle) stays available even when disconnected so
            // pinning can be tested without a DashKit; tap still only fires the
            // control when [enabled].
            .combinedClickable(
                enabled = enabled || onLongClick != null,
                onClick = { if (enabled) onClick() },
                onLongClick = onLongClick
            )
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.CenterStart),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        Color.White.copy(alpha = if (active) 0.18f else 0.08f),
                        RoundedCornerShape(10.dp)
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = action.icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(modifier = Modifier.size(12.dp))
            Text(
                text = action.displayLabel?.invoke() ?: stringResource(action.labelRes()),
                color = Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            if (pinned) {
                Spacer(modifier = Modifier.size(12.dp))
                Icon(
                    imageVector = Icons.Outlined.PushPin,
                    contentDescription = stringResource(R.string.control_pinned_cd),
                    tint = if (active) DarkColors.Background.copy(alpha = 0.75f) else DarkColors.TextMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}
