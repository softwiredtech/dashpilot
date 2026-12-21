package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.api.HomeAssistantWebhooks
import com.softwiredtech.dashpilot.ui.controls.controlById
import com.softwiredtech.dashpilot.ui.controls.vehicleControls
import com.softwiredtech.dashpilot.ui.controls.REGEN_LIMIT_CYCLE_CONTROL_ID
import com.softwiredtech.dashpilot.ble.FirmwareFeature
import com.softwiredtech.dashpilot.ble.FirmwareFeatures
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors

// Firmware MULTI_FINGER_MIN/MAX_FINGERS.
private val FINGER_COUNTS = 3..5

// A trigger row without an action yet. The firmware gets "none" for it, so a
// new row arms nothing until the user picks an action.
internal const val UNASSIGNED_CONTROL_ID = "none"

@Composable
internal fun MultiTouchSection(
    fingerActions: Map<Int, String>,
    haHooks: List<HomeAssistantWebhooks.Hook>,
    onSetFingerAction: (fingers: Int, id: String?) -> Unit,
    onChangeFingerCount: (from: Int, to: Int) -> Unit,
    onRemoveFingerAction: (fingers: Int) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionLabel(stringResource(R.string.automations_multitouch_title))
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.automations_multitouch_subtitle),
            color = DarkColors.TextMuted,
            fontSize = 13.sp,
            modifier = Modifier.padding(start = 4.dp)
        )
        if (haHooks.isEmpty()) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.automations_ha_hint),
                color = DarkColors.TextSubtle,
                fontSize = 12.sp,
                modifier = Modifier.padding(start = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(12.dp))

        val usedCounts = fingerActions.keys
        fingerActions.toSortedMap().forEach { (fingers, controlId) ->
            val fingerOptions = FINGER_COUNTS.filter { it == fingers || it !in usedCounts }
            FingerActionRow(
                fingers = fingers,
                controlId = controlId,
                haHooks = haHooks,
                fingerOptions = fingerOptions,
                onFingerCountChange = { onChangeFingerCount(fingers, it) },
                onActionChange = { onSetFingerAction(fingers, it) },
                onRemove = { onRemoveFingerAction(fingers) }
            )
            Spacer(modifier = Modifier.height(12.dp))
        }

        val nextFree = FINGER_COUNTS.firstOrNull { it !in usedCounts }
        if (nextFree != null) {
            AddTriggerButton(
                onClick = { onSetFingerAction(nextFree, UNASSIGNED_CONTROL_ID) }
            )
        }
    }
}

@Composable
private fun FingerActionRow(
    fingers: Int,
    controlId: String,
    haHooks: List<HomeAssistantWebhooks.Hook>,
    fingerOptions: List<Int>,
    onFingerCountChange: (Int) -> Unit,
    onActionChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    val regenReason = FirmwareFeatures.support(FirmwareFeature.REGEN_LIMIT).unavailableReason()
    val actionOptions = vehicleControls.map { it.id } + haHooks.map { HomeAssistantWebhooks.controlId(it.id) }
    val fingerPicker: @Composable () -> Unit = {
        DropdownPicker(
            name = stringResource(R.string.multitouch_fingers_label),
            selectedLabel = fingers.toString(),
            options = fingerOptions,
            optionLabel = { it.toString() },
            onSelect = onFingerCountChange
        )
    }
    // The pickers say what they set, so TalkBack skips these two.
    val fingersText: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.automations_fingers),
            color = DarkColors.TextMuted,
            fontSize = 14.sp,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
    val actionText: @Composable () -> Unit = {
        Text(
            text = stringResource(R.string.automations_action),
            color = DarkColors.TextMuted,
            fontSize = 14.sp,
            modifier = Modifier.clearAndSetSemantics {}
        )
    }
    val actionPicker: @Composable (Modifier) -> Unit = { modifier ->
        DropdownPicker(
            name = stringResource(R.string.multitouch_action_label),
            selectedLabel = if (controlId == UNASSIGNED_CONTROL_ID) {
                stringResource(R.string.multitouch_choose_action)
            } else {
                actionLabel(controlId, haHooks)
            },
            options = actionOptions,
            optionLabel = { actionLabel(it, haHooks) },
            optionEnabled = { it != REGEN_LIMIT_CYCLE_CONTROL_ID || regenReason == null },
            onSelect = onActionChange,
            modifier = modifier
        )
    }
    val removeButton: @Composable () -> Unit = {
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = stringResource(R.string.automations_remove_trigger),
                tint = DarkColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
    val rowModifier = Modifier
        .fillMaxWidth()
        .background(DarkColors.Surface, RoundedCornerShape(16.dp))
        .padding(horizontal = 12.dp, vertical = 10.dp)
    // With large text one line can't hold it all, so the action gets a line
    // of its own.
    if (LocalDensity.current.fontScale >= 1.5f) {
        Column(modifier = rowModifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                fingerPicker()
                Spacer(modifier = Modifier.size(6.dp))
                fingersText()
                Spacer(modifier = Modifier.weight(1f))
                removeButton()
            }
            actionText()
            actionPicker(Modifier.fillMaxWidth())
        }
    } else {
        Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
            fingerPicker()
            Spacer(modifier = Modifier.size(6.dp))
            fingersText()
            Spacer(modifier = Modifier.size(10.dp))
            actionText()
            Spacer(modifier = Modifier.size(6.dp))
            actionPicker(Modifier.weight(1f))
            removeButton()
        }
    }
}

@Composable
private fun actionLabel(controlId: String, haHooks: List<HomeAssistantWebhooks.Hook>): String {
    if (controlId == REGEN_LIMIT_CYCLE_CONTROL_ID) {
        val reason = FirmwareFeatures.support(FirmwareFeature.REGEN_LIMIT).unavailableReason()
        if (reason != null) return "${stringResource(R.string.control_regen_limit_cycle)} — $reason"
    }
    val hookId = HomeAssistantWebhooks.hookIdOf(controlId)
    if (hookId != null) {
        val label = haHooks.firstOrNull { it.id == hookId }?.label
        return if (label.isNullOrBlank()) stringResource(R.string.automations_ha_action)
        else stringResource(R.string.automations_ha_action_named, label)
    }
    return controlById(controlId)?.let { stringResource(it.labelRes()) } ?: controlId
}

@Composable
private fun <T> DropdownPicker(
    // What the menu sets, for TalkBack: "Fingers, 3", "Action, Trunk".
    name: String,
    selectedLabel: String,
    options: List<T>,
    optionLabel: @Composable (T) -> String,
    onSelect: (T) -> Unit,
    optionEnabled: (T) -> Boolean = { true },
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                // The chip stays compact; the touch target is 48 dp tall.
                .minimumInteractiveComponentSize()
                .clip(RoundedCornerShape(10.dp))
                .background(DarkColors.Background)
                .clickable(role = Role.DropdownList) { expanded = true }
                .semantics {
                    contentDescription = name
                    stateDescription = selectedLabel
                }
                .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = selectedLabel,
                color = Color.White,
                fontSize = 15.sp,
                maxLines = if (LocalDensity.current.fontScale >= 1.5f) 2 else 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .clearAndSetSemantics {}
            )
            Icon(
                imageVector = Icons.Rounded.ArrowDropDown,
                contentDescription = null,
                tint = DarkColors.TextMuted,
                modifier = Modifier.size(20.dp)
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(optionLabel(option)) },
                    enabled = optionEnabled(option),
                    onClick = {
                        onSelect(option)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun AddTriggerButton(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.Add,
            // The text next to it labels the button.
            contentDescription = null,
            tint = AccentColor,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(
            text = stringResource(R.string.automations_add_trigger),
            color = AccentColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}
