package com.softwiredtech.dashpilot.ui

import com.softwiredtech.dashpilot.ui.controls.REGEN_LIMIT_CYCLE_CONTROL_ID
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.background
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import com.softwiredtech.dashpilot.ui.controls.ControlCategory
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.BuildConfig
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.ui.controls.CommandErrorBanner
import com.softwiredtech.dashpilot.ui.controls.ControlActionButton
import com.softwiredtech.dashpilot.ui.controls.vehicleControls
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.api.HomeAssistantWebhooks

@Composable
fun ControlScreen(
    bleManager: DashKitBleManager?,
    pinnedControlId: String?,
    onTogglePin: (String) -> Unit,
    fingerActions: Map<Int, String>,
    onSetFingerAction: (fingers: Int, id: String?) -> Unit,
    onChangeFingerCount: (from: Int, to: Int) -> Unit,
    onRemoveFingerAction: (fingers: Int) -> Unit,
    haHooks: List<HomeAssistantWebhooks.Hook>,
    onAddHaHook: (label: String, url: String) -> Boolean,
    onUpdateHaHook: (hookId: String, label: String, url: String) -> Boolean,
    onDeleteHaHook: (hookId: String) -> Unit,
    regenLimit: Int,
    onRegenLimitChange: (Int) -> Unit,
    dashKitConnected: Boolean,
    onUpdateFirmware: () -> Unit,
    onBack: () -> Unit,
    isRoot: Boolean = false
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var expandedCategories by rememberSaveable { mutableStateOf(emptyList<String>()) }

    // Debug builds simulate commands without a DashKit.
    val enabled = bleManager != null || BuildConfig.DEBUG

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkColors.Background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 24.dp)
        ) {
            ScreenHeader(
                title = stringResource(R.string.navigation_commands),
                onBack = if (isRoot) null else onBack
            )
            Spacer(modifier = Modifier.height(16.dp))
            SegmentedSelector(
                options = listOf(
                    stringResource(R.string.controls_tab_controls),
                    stringResource(R.string.controls_tab_multitouch)
                ),
                selected = selectedTab,
                onSelect = { selectedTab = it },
                containerColor = DarkColors.Surface
            )

            Spacer(modifier = Modifier.height(24.dp))

            if (selectedTab == 0) {
                ControlsTab(
                    bleManager = bleManager,
                    enabled = enabled,
                    pinnedControlId = pinnedControlId,
                    onTogglePin = onTogglePin,
                    regenLimit = regenLimit,
                    onRegenLimitChange = onRegenLimitChange,
                    dashKitConnected = dashKitConnected,
                    onUpdateFirmware = onUpdateFirmware,
                    expandedCategories = expandedCategories,
                    onToggleCategory = { id ->
                        expandedCategories = if (id in expandedCategories) expandedCategories - id
                        else expandedCategories + id
                    },
                    homeAssistant = {
                        HomeAssistantSection(
                            hooks = haHooks,
                            onAdd = onAddHaHook,
                            onUpdate = onUpdateHaHook,
                            onDelete = onDeleteHaHook
                        )
                    }
                )
            } else {
                MultiTouchSection(
                    fingerActions = fingerActions,
                    haHooks = haHooks,
                    onSetFingerAction = onSetFingerAction,
                    onChangeFingerCount = onChangeFingerCount,
                    onRemoveFingerAction = onRemoveFingerAction
                )
            }
        }
        CommandErrorBanner(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .systemBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp)
        )
    }
}

@Composable
private fun ControlsTab(
    bleManager: DashKitBleManager?,
    enabled: Boolean,
    pinnedControlId: String?,
    onTogglePin: (String) -> Unit,
    regenLimit: Int,
    onRegenLimitChange: (Int) -> Unit,
    dashKitConnected: Boolean,
    onUpdateFirmware: () -> Unit,
    expandedCategories: List<String>,
    onToggleCategory: (String) -> Unit,
    homeAssistant: @Composable () -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!enabled) {
            Text(
                text = stringResource(R.string.controls_connect_hint),
                color = DarkColors.TextMuted,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ControlCategory.entries.forEach { category ->
                val actions = vehicleControls.filter { it.category == category && it.showInControls }
                val expanded = category.name in expandedCategories
                val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "categoryChevron")
                val expansionState = stringResource(if (expanded) R.string.commands_category_expanded else R.string.commands_category_collapsed)
                val toggleLabel = stringResource(if (expanded) R.string.commands_category_collapse else R.string.commands_category_expand)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                            .clip(RoundedCornerShape(16.dp)).background(DarkColors.Surface)
                            .semantics(mergeDescendants = true) { stateDescription = expansionState }
                            .clickable(role = Role.Button, onClickLabel = toggleLabel) { onToggleCategory(category.name) }
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(category.icon, contentDescription = null, tint = AccentColor, modifier = Modifier.size(24.dp))
                        Text(stringResource(category.titleRes), color = Color.White, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        // The regen limit row also counts as an item in Driving.
                        val itemCount = actions.size + if (category == ControlCategory.DRIVING) 1 else 0
                        // Read as "4 controls", not a bare number.
                        val countDescription = pluralStringResource(R.plurals.commands_category_count, itemCount, itemCount)
                        Text(itemCount.toString(), color = DarkColors.TextMuted, fontSize = 13.sp,
                            modifier = Modifier.semantics { contentDescription = countDescription })
                        Icon(Icons.Rounded.ExpandMore, contentDescription = null, tint = DarkColors.TextMuted,
                            modifier = Modifier.size(24.dp).rotate(rotation))
                    }
                    AnimatedVisibility(visible = expanded) {
                        Column(modifier = Modifier.padding(start = 12.dp, top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            if (category == ControlCategory.DRIVING) {
                                // Long press pins the cycle control, which shows the
                                // current limit on the Drive screen. Presses on a
                                // segment stay with the segment.
                                val regenPinned = pinnedControlId == REGEN_LIMIT_CYCLE_CONTROL_ID
                                val pinLabel = stringResource(
                                    if (regenPinned) R.string.control_unpin_from_drive else R.string.control_pin_to_drive
                                )
                                // The tiles get this haptic from combinedClickable.
                                val haptics = LocalHapticFeedback.current
                                Box(
                                    modifier = Modifier
                                        .pointerInput(Unit) {
                                            detectTapGestures(onLongPress = {
                                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onTogglePin(REGEN_LIMIT_CYCLE_CONTROL_ID)
                                            })
                                        }
                                        .semantics {
                                            onLongClick(label = pinLabel) { onTogglePin(REGEN_LIMIT_CYCLE_CONTROL_ID); true }
                                        }
                                ) {
                                    RegenLimitRow(regenLimit, onRegenLimitChange, dashKitConnected, onUpdateFirmware)
                                    if (regenPinned) {
                                        Icon(
                                            imageVector = Icons.Rounded.PushPin,
                                            contentDescription = stringResource(R.string.control_pinned_cd),
                                            tint = Color.White,
                                            modifier = Modifier
                                                .align(Alignment.TopEnd)
                                                .padding(top = 8.dp, end = 10.dp)
                                                .size(16.dp)
                                        )
                                    }
                                }
                            }
                            actions.forEach { action ->
                                ControlActionButton(
                                    action = action,
                                    pinned = action.id == pinnedControlId,
                                    enabled = enabled,
                                    onClick = { action.perform(bleManager) },
                                    onLongClick = { onTogglePin(action.id) }
                                )
                            }
                        }
                    }
                }
            }
            homeAssistant()
        }

        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.controls_pin_tip),
            color = DarkColors.TextMuted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
