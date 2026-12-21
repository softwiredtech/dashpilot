package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.datamodel.dash.AcSwingSettings
import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R

@Composable
fun ClimateScreen(
    dashState: Flow<DashState>?,
    climateKeepEnabled: Boolean,
    onClimateKeepChange: (Boolean) -> Unit,
    climateKeepMinutes: Int,
    onClimateKeepMinutesChange: (Int) -> Unit,
    acSwing: AcSwingSettings,
    onAcSwingChange: (AcSwingSettings) -> Unit,
    connectionStatus: ConnectionStatus,
    onConnect: () -> Unit,
    onBack: () -> Unit
) {
    val fallback = DashState()
    val state by (dashState ?: flowOf(fallback)).collectAsState(initial = fallback)
    val car = state.carState
    val imperial = state.displaySettings.useImperial
    // A real setpoint is never 0, so 0 means no UI_hvacRequest seen yet.
    val live = car.acTemp != 0f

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
            ScreenHeader(title = stringResource(R.string.climate_title), onBack = onBack)

            Spacer(modifier = Modifier.height(24.dp))

            if (connectionStatus != ConnectionStatus.Connected) {
                ConnectionStatusNote(
                    message = stringResource(R.string.live_data_connect_note),
                    connectionStatus = connectionStatus,
                    onConnect = onConnect
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            SetpointCard(car, imperial)

            Spacer(modifier = Modifier.height(28.dp))

            SectionTitle(stringResource(R.string.climate_section_automation))
            Spacer(modifier = Modifier.height(8.dp))
            AutomationRow(
                icon = Icons.Rounded.AcUnit,
                title = stringResource(R.string.automations_keep_climate_title),
                subtitle = stringResource(R.string.automations_keep_climate_subtitle),
                checked = climateKeepEnabled,
                onToggle = { onClimateKeepChange(!climateKeepEnabled) },
                extraContent = if (climateKeepEnabled) {
                    {
                        NumberPickerFooter(
                            label = stringResource(R.string.automations_stop_after),
                            value = climateKeepMinutes,
                            unit = stringResource(R.string.unit_min),
                            range = CLIMATE_KEEP_MINUTE_RANGE,
                            onValueChange = onClimateKeepMinutesChange
                        )
                    }
                } else null
            )
            Spacer(modifier = Modifier.height(8.dp))
            AcSwingRow(acSwing, onAcSwingChange)

            Spacer(modifier = Modifier.height(28.dp))

            InfoSection(
                stringResource(R.string.climate_section_setpoints),
                listOf(
                    stringResource(R.string.climate_driver) to setpointText(car.acTemp, imperial),
                    stringResource(R.string.climate_passenger) to setpointText(car.acTempRight, imperial)
                )
            )

            Spacer(modifier = Modifier.height(28.dp))

            InfoSection(
                stringResource(R.string.climate_section_settings),
                listOf(
                    stringResource(R.string.climate_power) to enumText(live, car.hvacPowerState, POWER_LABELS),
                    stringResource(R.string.climate_fan) to fanText(live, car.hvacFanLevel),
                    stringResource(R.string.climate_ac) to enumText(live, car.hvacAcMode, AC_LABELS),
                    stringResource(R.string.climate_recirculation) to enumText(live, car.hvacRecirc, RECIRC_LABELS),
                    stringResource(R.string.climate_keep_climate) to enumText(live, car.hvacKeepClimateOn, KEEP_LABELS)
                )
            )


            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SetpointCard(car: CarState, imperial: Boolean) {
    val setpoint = setpointText(car.acTemp, imperial)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liveValueSemantics(setpoint)
            .background(DarkColors.Surface, RoundedCornerShape(16.dp))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = setpoint,
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics {}
            )
            IconChip(
                icon = Icons.Rounded.AcUnit,
                tint = AccentColor,
                background = AccentColor.copy(alpha = 0.14f)
            )
        }
        Text(
            text = stringResource(R.string.climate_driver_setpoint),
            color = DarkColors.TextMuted,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        color = DarkColors.TextMuted,
        fontSize = 13.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun InfoSection(title: String, rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionTitle(title)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(DarkColors.Surface, RoundedCornerShape(16.dp))
        ) {
            // Value under its label with large text.
            val stacked = LocalDensity.current.fontScale >= 1.5f
            rows.forEachIndexed { index, (label, value) ->
                val rowModifier = Modifier
                    .fillMaxWidth()
                    .liveValueSemantics(value)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
                val labelText = @Composable { Text(text = label, color = DarkColors.TextMuted, fontSize = 15.sp) }
                val valueText = @Composable {
                    Text(
                        text = value,
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clearAndSetSemantics {}
                    )
                }
                if (stacked) {
                    Column(modifier = rowModifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        labelText()
                        valueText()
                    }
                } else {
                    Row(
                        modifier = rowModifier,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        labelText()
                        valueText()
                    }
                }
                if (index < rows.lastIndex) {
                    HorizontalDivider(
                        color = DarkColors.Border,
                        modifier = Modifier.padding(start = 16.dp)
                    )
                }
            }
        }
    }
}

private val POWER_LABELS = listOf(
    R.string.climate_value_off,
    R.string.climate_value_on,
    R.string.climate_value_preconditioning,
    R.string.climate_value_overheat_fan,
    R.string.climate_value_overheat
)
private val AC_LABELS = listOf(R.string.climate_value_auto, R.string.climate_value_off, R.string.climate_value_on)
private val RECIRC_LABELS = listOf(R.string.climate_value_auto, R.string.climate_value_recirculate, R.string.climate_value_fresh_air)
private val KEEP_LABELS = listOf(R.string.climate_value_off, R.string.climate_value_keep, R.string.climate_value_dog_mode, R.string.climate_value_camp_mode)

private fun setpointText(value: Float, imperial: Boolean): String {
    if (value == 0f) return "—"
    val lo = if (imperial) 59f else 15f
    val hi = if (imperial) 82.4f else 28f
    return when {
        value <= lo -> "LO"
        value >= hi -> "HI"
        else -> formatTemperature(value, imperial, halfDegrees = true)
    }
}

@Composable
private fun enumText(live: Boolean, value: Float, labels: List<Int>): String =
    if (live) labels.getOrNull(value.roundToInt())?.let { stringResource(it) } ?: "—" else "—"

@Composable
private fun fanText(live: Boolean, value: Float): String {
    if (!live) return "—"
    return when (val level = value.roundToInt()) {
        0 -> stringResource(R.string.climate_value_off)
        11 -> stringResource(R.string.climate_value_auto)
        in 1..10 -> "$level"
        else -> "—"
    }
}
