package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AcUnit
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DeviceThermostat
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.BuildConfig
import com.softwiredtech.dashpilot.ble.TeslaStatus
import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.datasource.DataSourceType
import com.softwiredtech.dashpilot.ui.controls.ControlAction
import com.softwiredtech.dashpilot.ui.controls.ControlActionButton
import com.softwiredtech.dashpilot.ui.controls.controlById
import com.softwiredtech.dashpilot.ui.tesla.TeslaTile
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.roundToInt
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R

@Composable
fun HomeScreen(
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    bleManager: DashKitBleManager?,
    dashState: StateFlow<DashState>?,
    pinnedControlId: String?,
    teslaStatus: StateFlow<TeslaStatus>?,
    teslaResetPending: StateFlow<Boolean>?,
    onEnrollTesla: () -> Unit,
    onConnect: (serverAddress: String, dataSourceType: String) -> Unit,
    onDisconnect: () -> Unit,
    onNext: () -> Unit,
    onBattery: () -> Unit,
    onClimate: () -> Unit,
    onDrive: () -> Unit,
    onSettingsClick: () -> Unit
) {
    var selectedDataSource by rememberSaveable { mutableStateOf(DataSourceType.DASHKIT) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(DarkColors.Background)
            .systemBarsPadding()
    ) {
        if (selectedDataSource == DataSourceType.DASHKIT) {
            ConnectedHomeContent(
                dashState = dashState,
                bleManager = bleManager,
                connectionStatus = connectionStatus,
                activeSourceType = activeSourceType,
                pinnedControlId = pinnedControlId,
                teslaStatus = teslaStatus,
                teslaResetPending = teslaResetPending,
                onEnrollTesla = onEnrollTesla,
                onConnect = onConnect,
                onDisconnect = onDisconnect,
                onSelectDataSource = { selectedDataSource = it },
                onBattery = onBattery,
                onClimate = onClimate,
                onDrive = onDrive,
                onSettingsClick = onSettingsClick
            )
        } else {
            SetupScreen(
                connectionStatus = connectionStatus,
                selectedDataSource = selectedDataSource,
                onSelectDataSource = { selectedDataSource = it },
                onConnect = onConnect,
                onDisconnect = onDisconnect,
                onNext = onNext,
                onSettingsClick = onSettingsClick
            )
        }
    }
}

private val ScreenPadding = 24.dp
private val GridGap = 16.dp

@Composable
private fun ConnectedHomeContent(
    dashState: StateFlow<DashState>?,
    bleManager: DashKitBleManager?,
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    pinnedControlId: String?,
    teslaStatus: StateFlow<TeslaStatus>?,
    teslaResetPending: StateFlow<Boolean>?,
    onEnrollTesla: () -> Unit,
    onConnect: (serverAddress: String, dataSourceType: String) -> Unit,
    onDisconnect: () -> Unit,
    onSelectDataSource: (String) -> Unit,
    onBattery: () -> Unit,
    onClimate: () -> Unit,
    onDrive: () -> Unit,
    onSettingsClick: () -> Unit
) {
    val idleDash = remember { MutableStateFlow(DashState()) }
    val state by (dashState ?: idleDash).collectAsState()
    val car = state.carState
    val useImperial = state.displaySettings.useImperial
    val idleTesla = remember { MutableStateFlow(TeslaStatus.Idle) }
    val tesla by (teslaStatus ?: idleTesla).collectAsState()
    val idleReset = remember { MutableStateFlow(false) }
    val resetPending by (teslaResetPending ?: idleReset).collectAsState()
    val pinned = controlById(pinnedControlId)
    val driveEnabled = connectionStatus == ConnectionStatus.Connected

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val landscape = maxWidth > maxHeight
        val contentMinHeight = maxHeight - ScreenPadding * 2
        val onConnectDashKit = { onConnect("", DataSourceType.DASHKIT) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(ScreenPadding)
        ) {
            if (landscape) {
                LandscapeContent(
                    minHeight = contentMinHeight,
                    connectionStatus = connectionStatus,
                    activeSourceType = activeSourceType,
                    onConnectDashKit = onConnectDashKit,
                    car = car,
                    useImperial = useImperial,
                    bleManager = bleManager,
                    pinned = pinned,
                    tesla = tesla,
                    resetPending = resetPending,
                    onEnrollTesla = onEnrollTesla,
                    onBattery = onBattery,
                    onClimate = onClimate,
                    onDrive = onDrive,
                    driveEnabled = driveEnabled
                )
            } else {
                PortraitContent(
                    car = car,
                    useImperial = useImperial,
                    bleManager = bleManager,
                    pinned = pinned,
                    tesla = tesla,
                    resetPending = resetPending,
                    connectionStatus = connectionStatus,
                    activeSourceType = activeSourceType,
                    onConnectDashKit = onConnectDashKit,
                    onEnrollTesla = onEnrollTesla,
                    onBattery = onBattery,
                    onClimate = onClimate,
                    onDrive = onDrive,
                    driveEnabled = driveEnabled
                )
            }
        }
    }
}

@Composable
private fun PortraitContent(
    car: CarState,
    useImperial: Boolean,
    bleManager: DashKitBleManager?,
    pinned: ControlAction?,
    tesla: TeslaStatus,
    resetPending: Boolean,
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    onConnectDashKit: () -> Unit,
    onEnrollTesla: () -> Unit,
    onBattery: () -> Unit,
    onClimate: () -> Unit,
    onDrive: () -> Unit,
    driveEnabled: Boolean
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        ConnectionStatusBar(connectionStatus, activeSourceType, onConnectDashKit)

        Spacer(modifier = Modifier.height(GridGap))

        WidgetGrid(car = car, useImperial = useImperial, fillHeight = false, onBattery = onBattery, onClimate = onClimate)

        Spacer(modifier = Modifier.height(32.dp))

        if (BuildConfig.DEBUG) {
            TeslaTile(status = tesla, resetPending = resetPending, onEnroll = onEnrollTesla)
        }

        pinned?.let { action ->
            Text(
                text = stringResource(R.string.home_pinned),
                color = DarkColors.TextMuted,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(modifier = Modifier.height(8.dp))
            PinnedButton(action = action, bleManager = bleManager)
            Spacer(modifier = Modifier.height(24.dp))
        }

        DriveButton(onDrive, driveEnabled)
    }
}

@Composable
private fun LandscapeContent(
    minHeight: Dp,
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    onConnectDashKit: () -> Unit,
    car: CarState,
    useImperial: Boolean,
    bleManager: DashKitBleManager?,
    pinned: ControlAction?,
    tesla: TeslaStatus,
    resetPending: Boolean,
    onEnrollTesla: () -> Unit,
    onBattery: () -> Unit,
    onClimate: () -> Unit,
    onDrive: () -> Unit,
    driveEnabled: Boolean
) {
    // Exactly one screen tall, so landscape never scrolls: the connection
    // header sits on top as in portrait and the grid takes what is left (its
    // tiles switch to a compact layout when that is little).
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .height(minHeight)
    ) {
        ConnectionStatusBar(connectionStatus, activeSourceType, onConnectDashKit)
        Spacer(modifier = Modifier.height(GridGap))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            horizontalArrangement = Arrangement.spacedBy(ScreenPadding)
        ) {
            WidgetGrid(
                car = car,
                useImperial = useImperial,
                fillHeight = true,
                onBattery = onBattery,
                onClimate = onClimate,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            )
            // Starts at the grid's top edge instead of sinking to the bottom.
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
            ) {
                if (BuildConfig.DEBUG) {
                    TeslaTile(status = tesla, resetPending = resetPending, onEnroll = onEnrollTesla)
                }
                pinned?.let { action ->
                    PinnedButton(action = action, bleManager = bleManager)
                    Spacer(modifier = Modifier.height(12.dp))
                }
                DriveButton(onDrive, driveEnabled)
            }
        }
    }
}

@Composable
private fun WidgetGrid(
    car: CarState,
    useImperial: Boolean,
    fillHeight: Boolean,
    onBattery: () -> Unit,
    onClimate: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(GridGap)
    ) {
        val rowModifier = if (fillHeight) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth()
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(GridGap)
        ) {
            InfoWidget(
                icon = Icons.Rounded.BatteryChargingFull,
                label = stringResource(R.string.home_widget_battery),
                value = socText(car),
                fillHeight = fillHeight,
                modifier = Modifier.weight(1f),
                onClick = onBattery
            )
            InfoWidget(
                icon = Icons.Rounded.DeviceThermostat,
                label = stringResource(R.string.home_widget_battery_temp),
                value = batteryTempText(car),
                fillHeight = fillHeight,
                modifier = Modifier.weight(1f),
                onClick = onBattery
            )
        }
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(GridGap)
        ) {
            InfoWidget(
                icon = Icons.Rounded.AcUnit,
                label = stringResource(R.string.home_widget_ac_temp),
                value = tempText(car.acTemp),
                fillHeight = fillHeight,
                modifier = Modifier.weight(1f),
                onClick = onClimate
            )
            InfoWidget(
                icon = Icons.Rounded.Speed,
                label = stringResource(R.string.home_widget_odometer),
                value = odometerText(car.odometer, useImperial),
                fillHeight = fillHeight,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun PinnedButton(action: ControlAction, bleManager: DashKitBleManager?) {
    ControlActionButton(
        action = action,
        pinned = true,
        enabled = bleManager != null && action.available(),
        onClick = { action.perform(bleManager) },
        onLongClick = null
    )
}

@Composable
private fun DriveButton(onDrive: () -> Unit, enabled: Boolean) {
    ActionButton(
        label = stringResource(R.string.drive_start),
        icon = Icons.Rounded.DirectionsCar,
        accent = true,
        onClick = onDrive,
        enabled = enabled
    )
}

@Composable
private fun InfoWidget(
    icon: ImageVector,
    label: String,
    value: String,
    fillHeight: Boolean,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    BoxWithConstraints(
        modifier = modifier
            .then(if (fillHeight) Modifier.fillMaxHeight() else Modifier.aspectRatio(1.4f))
            .background(DarkColors.Surface, RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
    ) {
        // Short landscape screens: a smaller chip, value and padding, and a
        // one-line label, so the tile still shows everything without scrolling.
        val compact = maxHeight < CompactTileHeight
        val padding = if (compact) 12.dp else 16.dp
        // Narrow tiles (small phones in landscape) shrink the value to fit its
        // width; bold digits average about 0.6em.
        val fitSize = ((maxWidth - padding * 2).value / (value.length.coerceAtLeast(1) * 0.6f))
        val valueSize = minOf(if (compact) 22f else 26f, fitSize).sp
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            IconChip(
                icon = icon,
                tint = AccentColor,
                background = AccentColor.copy(alpha = 0.14f),
                size = if (compact) 28.dp else 36.dp
            )
            Column {
                Text(
                    text = value,
                    color = Color.White,
                    fontSize = valueSize,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = label,
                    color = DarkColors.TextMuted,
                    fontSize = 13.sp,
                    maxLines = if (compact) 1 else Int.MAX_VALUE,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Below this the regular tile (36dp chip, 26sp value, 16dp padding) gets cramped. */
private val CompactTileHeight = 128.dp

@Composable
internal fun IconChip(icon: ImageVector, tint: Color, background: Color, size: Dp = 36.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .background(background, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size * 20 / 36)
        )
    }
}

@Composable
private fun ActionButton(
    label: String,
    icon: ImageVector,
    accent: Boolean,
    onClick: () -> Unit,
    enabled: Boolean = true
) {
    val containerColor = if (accent) AccentColor else DarkColors.Surface
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            disabledContainerColor = containerColor.copy(alpha = 0.5f),
            disabledContentColor = Color.White.copy(alpha = 0.5f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.size(8.dp))
        Text(text = label, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun socText(car: CarState): String {
    val fullPack = car.fullPackEnergy
    val remaining = car.nominalEnergyRemaining
    val buffer = car.energyBuffer
    if (fullPack <= 0f || remaining <= 0f || (fullPack - buffer) <= 0f) return "—"
    val soc = ((remaining - buffer) / (fullPack - buffer) * 100f).roundToInt()
    return "$soc%"
}

private fun tempText(temp: Float): String {
    if (temp == 0f) return "—"
    return "${temp.roundToInt()}°"
}

private fun batteryTempText(car: CarState): String {
    val tMin = car.packTMin
    val tMax = car.packTMax
    if (tMin == 0f && tMax == 0f) return "—"
    val avg = (tMin + tMax) / 2f
    return "${avg.roundToInt()}°"
}

private fun odometerText(odometer: Float, useImperial: Boolean): String {
    if (odometer <= 0f) return "—"
    val unit = if (useImperial) "mi" else "km"
    return "${odometer.roundToInt()} $unit"
}
