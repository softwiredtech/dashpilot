package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.ui.controls.ControlActionButton
import com.softwiredtech.dashpilot.ui.controls.controlById
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R

@Composable
fun BatteryScreen(
    dashState: Flow<DashState>?,
    bleManager: DashKitBleManager?,
    connectionStatus: ConnectionStatus,
    onConnect: () -> Unit,
    onBack: () -> Unit
) {
    val fallback = DashState()
    val state by (dashState ?: flowOf(fallback)).collectAsState(initial = fallback)
    val car = state.carState
    val imperial = state.displaySettings.useImperial
    val connected = connectionStatus == ConnectionStatus.Connected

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
            ScreenHeader(title = stringResource(R.string.battery_title), onBack = onBack)

            Spacer(modifier = Modifier.height(24.dp))

            if (!connected) {
                ConnectionStatusNote(
                    message = stringResource(R.string.live_data_connect_note),
                    connectionStatus = connectionStatus,
                    onConnect = onConnect
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            SocCard(car)
            controlById("battery_preheat")?.let { action ->
                Spacer(modifier = Modifier.height(28.dp))
                Text(
                    text = stringResource(R.string.battery_preheat),
                    color = DarkColors.TextMuted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(modifier = Modifier.height(8.dp))
                ControlActionButton(
                    action = action,
                    pinned = false,
                    enabled = bleManager != null && connected,
                    onClick = { action.perform(bleManager) }
                )
            }

            Spacer(modifier = Modifier.height(28.dp))

            InfoSection(
                stringResource(R.string.battery_section_energy),
                listOf(
                    stringResource(R.string.battery_remaining) to energyText(car.nominalEnergyRemaining),
                    stringResource(R.string.battery_usable) to usableEnergyText(car),
                    stringResource(R.string.battery_full_pack) to energyText(car.fullPackEnergy),
                    stringResource(R.string.battery_buffer) to bufferText(car)
                )
            )

            Spacer(modifier = Modifier.height(28.dp))

            InfoSection(
                stringResource(R.string.battery_section_power),
                listOf(
                    stringResource(R.string.battery_power) to powerText(car, stringResource(R.string.battery_power_charging), stringResource(R.string.battery_power_discharging)),
                    stringResource(R.string.battery_max_discharge) to kilowattText(car.maxDischargePower),
                    stringResource(R.string.battery_max_regen) to kilowattText(car.maxRegenPower)
                )
            )

            Spacer(modifier = Modifier.height(28.dp))

            InfoSection(
                stringResource(R.string.battery_section_pack),
                listOf(
                    stringResource(R.string.battery_voltage) to voltageText(car),
                    stringResource(R.string.battery_current) to currentText(car),
                    stringResource(R.string.battery_temp_min) to packTempText(car.packTMin, car.packTempAvailable, imperial),
                    stringResource(R.string.battery_temp_max) to packTempText(car.packTMax, car.packTempAvailable, imperial)
                )
            )


            Spacer(modifier = Modifier.height(32.dp))
        }
    }
}

@Composable
private fun SocCard(car: CarState) {
    val soc = socText(car)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .liveValueSemantics(soc)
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
                text = soc,
                color = Color.White,
                fontSize = 44.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clearAndSetSemantics {}
            )
            IconChip(
                icon = Icons.Rounded.BatteryChargingFull,
                tint = AccentColor,
                background = AccentColor.copy(alpha = 0.14f)
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(DarkColors.SurfaceSelected)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(socFraction(car))
                    .background(AccentColor)
            )
        }
        Text(
            text = stringResource(R.string.battery_state_of_charge),
            color = DarkColors.TextMuted,
            fontSize = 13.sp
        )
    }
}

@Composable
private fun InfoSection(title: String, rows: List<Pair<String, String>>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            color = DarkColors.TextMuted,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.semantics { heading() }
        )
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

private fun hasSoc(car: CarState): Boolean =
    car.fullPackEnergy > 0f && car.nominalEnergyRemaining > 0f && car.fullPackEnergy - car.energyBuffer > 0f

private fun socFraction(car: CarState): Float {
    if (!hasSoc(car)) return 0f
    val soc = (car.nominalEnergyRemaining - car.energyBuffer) / (car.fullPackEnergy - car.energyBuffer)
    return soc.coerceIn(0f, 1f)
}

private fun socText(car: CarState): String =
    if (hasSoc(car)) formatPercent(socFraction(car)) else MISSING_VALUE

private fun energyText(value: Float): String =
    if (value > 0f) formatEnergy(value) else MISSING_VALUE

private fun usableEnergyText(car: CarState): String =
    if (car.nominalEnergyRemaining > 0f) {
        formatEnergy((car.nominalEnergyRemaining - car.energyBuffer).coerceAtLeast(0f))
    } else MISSING_VALUE

private fun bufferText(car: CarState): String =
    if (car.fullPackEnergy > 0f) formatEnergy(car.energyBuffer) else MISSING_VALUE

private fun kilowattText(value: Float): String =
    if (value > 0f) formatPower(value, fractionDigits = 0) else MISSING_VALUE

// Says whether energy flows in or out instead of showing a sign.
private fun powerText(car: CarState, chargingFormat: String, dischargingFormat: String): String {
    if (car.packVoltage <= 0f) return MISSING_VALUE
    val (amount, charging) = packPowerFlow(car.packVoltage * car.packCurrent / 1000f)
    return when (charging) {
        null -> amount
        true -> chargingFormat.format(amount)
        false -> dischargingFormat.format(amount)
    }
}

private fun voltageText(car: CarState): String =
    if (car.packVoltage > 0f) "${formatNumber(car.packVoltage, 1)} V" else MISSING_VALUE

private fun currentText(car: CarState): String =
    if (car.packVoltage > 0f) "${formatNumber(car.packCurrent, 1)} A" else MISSING_VALUE
