package com.softwiredtech.dashpilot.ui

import android.content.Context
import com.softwiredtech.dashpilot.datamodel.dash.setDevUrlHintShown
import com.softwiredtech.dashpilot.datamodel.dash.isDevUrlHintShown
import androidx.compose.ui.platform.LocalFocusManager
import android.content.Intent
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import com.softwiredtech.dashpilot.datamodel.dash.DEV_RIVE_DASHBOARD_ID
import com.softwiredtech.dashpilot.datamodel.dash.DEV_URL_DASHBOARD_ID
import com.softwiredtech.dashpilot.datamodel.dash.getDevDashboardUrl
import com.softwiredtech.dashpilot.datamodel.dash.saveDevDashboardUrl
import com.softwiredtech.dashpilot.datamodel.dash.saveDevRiveFileUri
import com.softwiredtech.dashpilot.datamodel.dash.saveSelectedDashboard
import android.net.Uri
import android.provider.OpenableColumns
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.util.Log
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.TextButton
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Tab
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.softwiredtech.dashpilot.navigation.SettingsTabRequest
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Slider
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.SliderDefaults
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.core.content.edit
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.api.FirmwareManifest
import com.softwiredtech.dashpilot.datasource.GattListener
import com.softwiredtech.dashpilot.ble.CanServerClient
import com.softwiredtech.dashpilot.ble.TeslaClient
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import com.softwiredtech.dashpilot.ble.FirmwareUpdateManager
import com.softwiredtech.dashpilot.ble.OtaState
import com.softwiredtech.dashpilot.ble.TeslaLinkState
import com.softwiredtech.dashpilot.ble.TeslaStatus
import com.softwiredtech.dashpilot.ble.VehicleControl
import com.softwiredtech.dashpilot.ui.tesla.teslaTileSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import com.softwiredtech.dashpilot.BuildConfig
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datamodel.dash.DASH_PREFS_NAME
import com.softwiredtech.dashpilot.datamodel.dash.DisplaySettings
import com.softwiredtech.dashpilot.datamodel.dash.ManifestDisplaySetting
import com.softwiredtech.dashpilot.datamodel.dash.PREF_ALWAYS_ON_BLIND_SPOT_MONITOR
import com.softwiredtech.dashpilot.datamodel.dash.PREF_DARK_MODE
import com.softwiredtech.dashpilot.datamodel.dash.PREF_DARK_MODE_BACKGROUND_GRAY
import com.softwiredtech.dashpilot.datamodel.dash.CarModel
import com.softwiredtech.dashpilot.datamodel.dash.PREF_RENDER_QUALITY
import com.softwiredtech.dashpilot.datamodel.dash.PREF_SHOW_CAR_BATTERY
import com.softwiredtech.dashpilot.datamodel.dash.PREF_SHOW_ODOMETER
import com.softwiredtech.dashpilot.datamodel.dash.PREF_SHOW_PHONE_BATTERY
import com.softwiredtech.dashpilot.datamodel.dash.PREF_USE_IMPERIAL
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_ALWAYS_ON_BLIND_SPOT_MONITOR
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_DARK_MODE
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_DARK_MODE_BACKGROUND_GRAY
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_RENDER_QUALITY
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_SHOW_CAR_BATTERY
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_SHOW_ODOMETER
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_SHOW_PHONE_BATTERY
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_USE_IMPERIAL
import com.softwiredtech.dashpilot.datamodel.dash.dashboardById
import com.softwiredtech.dashpilot.datamodel.dash.getSelectedDashboard
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.controls.ControlsState
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import com.softwiredtech.dashpilot.ui.theme.OnAccentColor

private data class ToggleSetting(
    @StringRes val labelRes: Int,
    val key: String,
    val defaultValue: Boolean
)

private val vehicleBusToggles = listOf(
    ToggleSetting(R.string.settings_toggle_show_car_battery, PREF_SHOW_CAR_BATTERY, DEFAULT_SHOW_CAR_BATTERY),
    ToggleSetting(R.string.settings_toggle_show_odometer, PREF_SHOW_ODOMETER, DEFAULT_SHOW_ODOMETER),
)

private val settingsTabs = listOf(
    R.string.settings_tab_general,
    R.string.settings_tab_dashkit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    isRoot: Boolean = false,
    autoStartDrive: Boolean = false,
    onAutoStartDriveChange: (Boolean) -> Unit = {},
    onDisplaySettingsChanged: (DisplaySettings) -> Unit = {},
    bleManager: DashKitBleManager? = null,
    dashkitUpdateManager: FirmwareUpdateManager? = null,
    teslaStatus: StateFlow<TeslaStatus>? = null,
    teslaResetPending: StateFlow<Boolean>? = null,
    onRemoveTesla: () -> Boolean = { false },
    onEnrollTesla: () -> Unit = {},
    onReplayOnboarding: () -> Unit = {},
    onPreviewDashboard: (com.softwiredtech.dashpilot.datamodel.dash.DashboardConfig) -> Unit = {},
    carModel: CarModel = CarModel.TESLA_LEGACY,
    onCarModelChanged: (CarModel) -> Unit = {},
    connectionStatus: ConnectionStatus = ConnectionStatus.Disconnected,
    activeSourceType: String? = null,
    onConnect: (serverAddress: String, dataSourceType: String) -> Unit = { _, _ -> },
    onDisconnect: () -> Unit = {},
    onConnectDashKit: () -> Unit = {},
) {
    val context = LocalContext.current
    val sharedPrefs = remember { context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE) }

    val showPhoneBatteryState = remember {
        mutableStateOf(sharedPrefs.getBoolean(PREF_SHOW_PHONE_BATTERY, DEFAULT_SHOW_PHONE_BATTERY))
    }

    val useImperialState = remember {
        mutableStateOf(sharedPrefs.getBoolean(PREF_USE_IMPERIAL, DEFAULT_USE_IMPERIAL))
    }

    val darkModeState = remember {
        mutableStateOf(sharedPrefs.getBoolean(PREF_DARK_MODE, DEFAULT_DARK_MODE))
    }

    val alwaysOnBlindSpotMonitorState = remember {
        mutableStateOf(sharedPrefs.getBoolean(PREF_ALWAYS_ON_BLIND_SPOT_MONITOR, DEFAULT_ALWAYS_ON_BLIND_SPOT_MONITOR))
    }

    val renderQualityState = remember {
        mutableIntStateOf(sharedPrefs.getInt(PREF_RENDER_QUALITY, DEFAULT_RENDER_QUALITY))
    }

    val darkModeBackgroundGrayState = remember {
        mutableFloatStateOf(sharedPrefs.getInt(PREF_DARK_MODE_BACKGROUND_GRAY, DEFAULT_DARK_MODE_BACKGROUND_GRAY).toFloat())
    }

    val selectedDashboardId = remember {
        mutableStateOf(getSelectedDashboard(context).id)
    }

    val selectedDashboardManifest = remember(selectedDashboardId.value) {
        dashboardById(selectedDashboardId.value)?.manifest
    }

    fun hasSetting(key: ManifestDisplaySetting): Boolean =
        selectedDashboardManifest?.settings?.contains(key) == true

    val showUseImperialToggle = hasSetting(ManifestDisplaySetting.USE_IMPERIAL)
    val showAlwaysOnBlindSpotMonitorToggle = hasSetting(ManifestDisplaySetting.ALWAYS_ON_BLIND_SPOT_MONITOR)
    val showDarkModeToggle = hasSetting(ManifestDisplaySetting.DARK_MODE)
    val showDarkModeBackgroundGraySlider = hasSetting(ManifestDisplaySetting.DARK_MODE_BACKGROUND_GRAY) && showDarkModeToggle
    val showRenderQualitySelector = hasSetting(ManifestDisplaySetting.RENDER_QUALITY)
    val showVisualizerSettings = hasSetting(ManifestDisplaySetting.RENDER_QUALITY) ||
                                 showDarkModeBackgroundGraySlider ||
                                 showAlwaysOnBlindSpotMonitorToggle ||
                                 showDarkModeToggle
    val showCarBatteryToggle = hasSetting(ManifestDisplaySetting.SHOW_CAR_BATTERY)
    val showOdometerToggle = hasSetting(ManifestDisplaySetting.SHOW_ODOMETER)
    val showPhoneBatteryToggle = hasSetting(ManifestDisplaySetting.SHOW_PHONE_BATTERY)

    val vehicleBusToggleStates = remember {
        vehicleBusToggles.associate { toggle ->
            toggle.key to mutableStateOf(sharedPrefs.getBoolean(toggle.key, toggle.defaultValue))
        }
    }

    fun buildDisplaySettings() = DisplaySettings(
        showPhoneBattery = showPhoneBatteryState.value,
        showCarBattery = vehicleBusToggleStates.getValue(PREF_SHOW_CAR_BATTERY).value,
        showOdometer = vehicleBusToggleStates.getValue(PREF_SHOW_ODOMETER).value,
        useImperial = useImperialState.value,
        darkMode = darkModeState.value,
        alwaysOnBlindSpotMonitor = alwaysOnBlindSpotMonitorState.value,
        renderQuality = renderQualityState.intValue,
        darkModeBackgroundGray = darkModeBackgroundGrayState.floatValue.toInt(),
    )

    val selectedTab = androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
    LaunchedEffect(SettingsTabRequest.tab) {
        SettingsTabRequest.tab?.let { selectedTab.intValue = it }
        SettingsTabRequest.tab = null
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.settings_title),
                        style = MaterialTheme.typography.titleLarge
                    )
                },
                navigationIcon = {
                    if (!isRoot) {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = stringResource(R.string.settings_back),
                                tint = Color.White
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = DarkColors.Background,
                    titleContentColor = Color.White
                )
            )
        },
        containerColor = DarkColors.Background
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // At the top, under the title, like the segmented control on iOS.
            PrimaryTabRow(
                selectedTabIndex = selectedTab.intValue,
                containerColor = DarkColors.Background,
                contentColor = Color.White,
                indicator = {
                    TabRowDefaults.PrimaryIndicator(
                        modifier = Modifier.tabIndicatorOffset(selectedTab.intValue, matchContentSize = true),
                        width = Dp.Unspecified,
                        color = AccentColor
                    )
                }
            ) {
                settingsTabs.forEachIndexed { index, titleRes ->
                    Tab(
                        selected = selectedTab.intValue == index,
                        onClick = { selectedTab.intValue = index },
                        selectedContentColor = AccentColor,
                        unselectedContentColor = DarkColors.TextMuted,
                        text = { Text(stringResource(titleRes)) }
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
            if (selectedTab.intValue == 0) {
            val packageInfo = remember {
                context.packageManager.getPackageInfo(context.packageName, 0)
            }

            SectionHeader(stringResource(R.string.settings_section_dashboard))
            Spacer(modifier = Modifier.height(10.dp))

            DashboardGallery(
                selectedDashboardId = selectedDashboardId.value,
                onSelect = { dashboard ->
                    com.softwiredtech.dashpilot.datamodel.dash.saveSelectedDashboard(context, dashboard)
                    selectedDashboardId.value = dashboard.id
                },
                onPreview = onPreviewDashboard
            )
            Spacer(modifier = Modifier.height(16.dp))

            SettingsToggle(stringResource(R.string.settings_auto_start_drive), autoStartDrive, onAutoStartDriveChange)
            Text(
                text = stringResource(R.string.settings_auto_start_drive_description),
                color = DarkColors.TextMuted,
                fontSize = 13.sp
            )
            Spacer(modifier = Modifier.height(16.dp))

            SectionHeader(stringResource(R.string.settings_section_car))
            Spacer(modifier = Modifier.height(8.dp))
            // Changing the car restarts the DashKit session, which would cut
            // off a firmware update.
            val otaInProgress = dashkitUpdateManager?.let { otaInProgress(it) } == true
            CarModelSelector(carModel, onCarModelChanged, enabled = !otaInProgress)
            if (otaInProgress) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.settings_car_model_locked_during_update),
                    color = DarkColors.TextMuted,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(16.dp))

            SectionHeader(stringResource(R.string.settings_section_display))
            Spacer(modifier = Modifier.height(8.dp))

            if (showCarBatteryToggle) {
                val key = PREF_SHOW_CAR_BATTERY
                val state = vehicleBusToggleStates.getValue(key)
                SettingsToggle(stringResource(R.string.settings_toggle_show_car_battery), state.value) { enabled ->
                    state.value = enabled
                    sharedPrefs.edit { putBoolean(key, enabled) }
                    onDisplaySettingsChanged(buildDisplaySettings())
                }
            }
            if (showOdometerToggle) {
                val key = PREF_SHOW_ODOMETER
                val state = vehicleBusToggleStates.getValue(key)
                SettingsToggle(stringResource(R.string.settings_toggle_show_odometer), state.value) { enabled ->
                    state.value = enabled
                    sharedPrefs.edit { putBoolean(key, enabled) }
                    onDisplaySettingsChanged(buildDisplaySettings())
                }
            }

            if (showUseImperialToggle) {
                SettingsToggle(stringResource(R.string.settings_toggle_use_imperial), useImperialState.value) { enabled ->
                    useImperialState.value = enabled
                    sharedPrefs.edit { putBoolean(PREF_USE_IMPERIAL, enabled) }
                    onDisplaySettingsChanged(buildDisplaySettings())
                }
            }

            if (showPhoneBatteryToggle) {
                SettingsToggle(stringResource(R.string.settings_toggle_show_phone_battery), showPhoneBatteryState.value) { enabled ->
                    showPhoneBatteryState.value = enabled
                    sharedPrefs.edit { putBoolean(PREF_SHOW_PHONE_BATTERY, enabled) }
                    onDisplaySettingsChanged(buildDisplaySettings())
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (showVisualizerSettings) {
                SectionHeader(stringResource(R.string.settings_section_3d_visualizer))

                Spacer(modifier = Modifier.height(8.dp))

                if (showAlwaysOnBlindSpotMonitorToggle) {
                    SettingsToggle(stringResource(R.string.settings_toggle_always_on_blind_spot_monitor), alwaysOnBlindSpotMonitorState.value) { enabled ->
                        alwaysOnBlindSpotMonitorState.value = enabled
                        sharedPrefs.edit { putBoolean(PREF_ALWAYS_ON_BLIND_SPOT_MONITOR, enabled) }
                        onDisplaySettingsChanged(buildDisplaySettings())
                    }
                }

                if (showDarkModeToggle) {
                    SettingsToggle(stringResource(R.string.settings_toggle_dark_mode), darkModeState.value) { enabled ->
                        darkModeState.value = enabled
                        sharedPrefs.edit { putBoolean(PREF_DARK_MODE, enabled) }
                        onDisplaySettingsChanged(buildDisplaySettings())
                    }
                }

                if (showDarkModeBackgroundGraySlider && darkModeState.value) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(text = stringResource(R.string.settings_dark_mode_background_brightness), color = Color.White, fontSize = 16.sp)
                        val grayVal = darkModeBackgroundGrayState.floatValue.toInt()
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(4.dp))
                                .background(Color(grayVal, grayVal, grayVal))
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = "$grayVal",
                                color = Color.White,
                                fontSize = 13.sp
                            )
                        }
                    }
                    val sliderLabel = stringResource(R.string.settings_dark_mode_background_brightness)
                    Slider(
                        modifier = Modifier.semantics { contentDescription = sliderLabel },
                        value = darkModeBackgroundGrayState.floatValue,
                        onValueChange = { darkModeBackgroundGrayState.floatValue = it },
                        onValueChangeFinished = {
                            val v = darkModeBackgroundGrayState.floatValue.toInt()
                            sharedPrefs.edit { putInt(PREF_DARK_MODE_BACKGROUND_GRAY, v) }
                            onDisplaySettingsChanged(buildDisplaySettings())
                        },
                        valueRange = 0f..30f,
                        colors = SliderDefaults.colors(
                            thumbColor = AccentColor,
                            activeTrackColor = AccentColor,
                            inactiveTrackColor = DarkColors.Border
                        )
                    )
                }

                if (showRenderQualitySelector) {
                    Spacer(modifier = Modifier.height(8.dp))

                    RenderQualitySelector(renderQualityState.intValue) { quality ->
                        renderQualityState.intValue = quality
                        sharedPrefs.edit { putInt(PREF_RENDER_QUALITY, quality) }
                        onDisplaySettingsChanged(buildDisplaySettings())
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }

            // The data source (DashKit or Demo) is for everyone, e.g. App Review
            // without a DashKit; the other developer tools are debug only.
            DeveloperSection(
                selectedDashboardId = selectedDashboardId.value,
                onDashboardSelected = { id -> selectedDashboardId.value = id },
                connectionStatus = connectionStatus,
                activeSourceType = activeSourceType,
                onConnect = onConnect,
                onDisconnect = onDisconnect
            )

            if (BuildConfig.DEBUG) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(role = Role.Button) { onReplayOnboarding() }
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(text = stringResource(R.string.settings_replay_onboarding), color = Color.White, fontSize = 16.sp)
                    Text(text = "›", color = DarkColors.TextMuted, fontSize = 20.sp, modifier = Modifier.clearAndSetSemantics {})
                }

                Spacer(modifier = Modifier.height(8.dp))
            }

            InfoRow(
                label = stringResource(R.string.settings_version),
                value = "${packageInfo.versionName} (${packageInfo.longVersionCode})"
            )
            } // end General tab

            if (selectedTab.intValue == 1) {
                if (bleManager != null && dashkitUpdateManager != null) {
                    DashKitSettingsContent(
                        bleManager,
                        dashkitUpdateManager,
                        teslaStatus,
                        teslaResetPending,
                        onRemoveTesla,
                        onEnrollTesla,
                        onConnectDashKit,
                    )
                } else {
                    DashKitConnectPrompt(connectionStatus, onConnectDashKit)
                }
            }
            } // end scrollable content column
        }
    }
}

@Composable
private fun DeveloperSection(
    selectedDashboardId: String,
    onDashboardSelected: (String) -> Unit,
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    onConnect: (serverAddress: String, dataSourceType: String) -> Unit,
    onDisconnect: () -> Unit
) {
    val context = LocalContext.current
    var urlDraft by remember { mutableStateOf(getDevDashboardUrl(context)) }
    var urlInvalid by remember { mutableStateOf(false) }
    var loadedUrl by remember { mutableStateOf<String?>(null) }
    var loadedRiveFile by remember { mutableStateOf(false) }
    var showUrlHint by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    fun select(id: String) {
        val dashboard = dashboardById(id) ?: return
        saveSelectedDashboard(context, dashboard)
        onDashboardSelected(id)
        if (!isDevUrlHintShown(context)) {
            setDevUrlHintShown(context)
            showUrlHint = true
        }
    }

    val riveLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        saveDevRiveFileUri(context, uri.toString())
        loadedRiveFile = true
        select(DEV_RIVE_DASHBOARD_ID)
    }

    fun loadUrl() {
        val raw = urlDraft.trim().let { if ("://" in it) it else "http://$it" }
        val uri = Uri.parse(raw)
        if (uri.scheme?.lowercase() !in setOf("http", "https") || uri.host.isNullOrEmpty()) {
            urlInvalid = true
            return
        }
        urlInvalid = false
        focusManager.clearFocus()
        urlDraft = raw
        saveDevDashboardUrl(context, raw)
        select(DEV_URL_DASHBOARD_ID)
        loadedUrl = raw
    }

    SectionHeader(stringResource(R.string.settings_section_developer))
    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = stringResource(R.string.data_source), color = Color.White, fontSize = 16.sp)
        DebugDataSourceMenu(connectionStatus, activeSourceType, {}, onConnect, onDisconnect)
    }
    // Developer tools are for debug builds only.
    if (BuildConfig.DEBUG) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(role = Role.Button) { riveLauncher.launch(arrayOf("*/*")) }
                .padding(vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = stringResource(R.string.settings_developer_load_rive), color = Color.White, fontSize = 16.sp)
            Text(text = "›", color = DarkColors.TextMuted, fontSize = 20.sp, modifier = Modifier.clearAndSetSemantics {})
        }
        if (loadedRiveFile && selectedDashboardId == DEV_RIVE_DASHBOARD_ID) {
            LoadedConfirmation()
            Spacer(modifier = Modifier.height(8.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = stringResource(R.string.settings_developer_url_label), color = Color.White, fontSize = 16.sp)
        Spacer(modifier = Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = urlDraft,
                onValueChange = {
                    urlDraft = it
                    urlInvalid = false
                },
                placeholder = { Text("http://192.168.1.10:5173", color = DarkColors.TextSubtle) },
                singleLine = true,
                isError = urlInvalid,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { loadUrl() }),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedTextColor = Color.White,
                    focusedTextColor = Color.White,
                    unfocusedBorderColor = DarkColors.Border,
                    focusedBorderColor = Color.White,
                    cursorColor = Color.White,
                ),
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Button(
                onClick = { loadUrl() },
                colors = ButtonDefaults.buttonColors(containerColor = AccentColor, contentColor = OnAccentColor)
            ) {
                Text(stringResource(R.string.settings_developer_url_load), fontSize = 15.sp)
            }
        }
        if (urlInvalid) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = stringResource(R.string.settings_developer_url_invalid), color = DarkColors.Error, fontSize = 13.sp)
        } else if (loadedUrl == urlDraft && selectedDashboardId == DEV_URL_DASHBOARD_ID) {
            Spacer(modifier = Modifier.height(4.dp))
            LoadedConfirmation()
        }
        if (showUrlHint) {
            AlertDialog(
                onDismissRequest = { showUrlHint = false },
                title = { Text(stringResource(R.string.settings_developer_url_hint_title)) },
                text = { Text(stringResource(R.string.settings_developer_url_hint_body)) },
                confirmButton = {
                    TextButton(onClick = { showUrlHint = false }) {
                        Text(stringResource(R.string.common_ok))
                    }
                }
            )
        }
    }
    Spacer(modifier = Modifier.height(24.dp))
}

@Composable
private fun LoadedConfirmation() {
    Text(text = "✓ " + stringResource(R.string.settings_developer_url_loaded), color = AccentColor, fontSize = 13.sp)
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        color = DarkColors.TextMuted,
        fontSize = 16.sp,
        modifier = Modifier.semantics { heading() }
    )
}

@Composable
private fun otaInProgress(updateManager: FirmwareUpdateManager): Boolean {
    val otaState by updateManager.otaState.collectAsState()
    val downloadProgress by updateManager.downloadProgress.collectAsState()
    return downloadProgress != null ||
        otaState is OtaState.Connecting ||
        otaState is OtaState.Uploading ||
        otaState is OtaState.Rebooting
}

@Composable
private fun CarModelSelector(selected: CarModel, onSelected: (CarModel) -> Unit, enabled: Boolean = true) {
    val options = listOf(
        Triple(CarModel.TESLA_LEGACY, R.string.settings_car_model_legacy, R.string.settings_car_model_legacy_years),
        Triple(CarModel.TESLA_JUNIPER, R.string.settings_car_model_juniper, R.string.settings_car_model_juniper_years),
    )
    Column(
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.5f)
            .selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (model, nameRes, yearsRes) ->
            val isSelected = model == selected
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(DarkColors.Surface)
                    .border(1.dp, if (isSelected) AccentColor else Color.Transparent, RoundedCornerShape(12.dp))
                    .selectable(
                        selected = isSelected,
                        enabled = enabled,
                        role = Role.RadioButton,
                        onClick = { onSelected(model) }
                    )
                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(text = stringResource(nameRes), color = Color.White, fontSize = 16.sp)
                    Text(text = stringResource(yearsRes), color = DarkColors.TextMuted, fontSize = 13.sp)
                }
                // The whole card is the radio button; this one only shows the state.
                RadioButton(
                    selected = isSelected,
                    onClick = null,
                    modifier = Modifier.minimumInteractiveComponentSize(),
                    enabled = enabled,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = AccentColor,
                        unselectedColor = DarkColors.TextMuted
                    )
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RenderQualitySelector(selected: Int, onSelected: (Int) -> Unit) {
    val options = listOf(1 to stringResource(R.string.settings_render_low), 2 to stringResource(R.string.settings_render_med), 3 to stringResource(R.string.settings_render_high))
    // The options move under the title when both don't fit on one line (large text).
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = stringResource(R.string.settings_render_quality_title),
            color = Color.White,
            fontSize = 16.sp,
            modifier = Modifier
                .align(Alignment.CenterVertically)
                .padding(end = 12.dp)
        )
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(DarkColors.Border)
                .selectableGroup()
        ) {
            options.forEach { (value, label) ->
                val isSelected = value == selected
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isSelected) AccentColor else Color.Transparent)
                        .selectable(
                            selected = isSelected,
                            role = Role.RadioButton,
                            onClick = { onSelected(value) }
                        )
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (isSelected) OnAccentColor else DarkColors.TextSecondary,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PairNewDeviceSection(bleManager: DashKitBleManager) {
    val context = LocalContext.current
    val connectionState by bleManager.connectionState.collectAsState()
    val connected = connectionState == ConnectionStatus.Connected
    val showDialog = remember { mutableStateOf(false) }
    val windowRemainingMs = pairingWindowRemainingMs(bleManager)

    Column(modifier = Modifier.fillMaxWidth()) {
        SectionHeader(stringResource(R.string.settings_section_pairing))
        Spacer(modifier = Modifier.height(12.dp))

        Button(
            onClick = { showDialog.value = true },
            enabled = connected,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(
                containerColor = AccentColor,
                contentColor = OnAccentColor,
                disabledContainerColor = DarkColors.Border,
                disabledContentColor = DarkColors.TextMuted
            )
        ) {
            Text(text = stringResource(R.string.settings_pair_new_device), fontSize = 16.sp)
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.settings_pair_caption),
            color = DarkColors.TextMuted,
            fontSize = 12.sp
        )

        // DashKit drops this phone for the pairing window, so the note stays
        // up for the whole window instead of the connection state's lifetime.
        if (windowRemainingMs != null) {
            val seconds = ((windowRemainingMs + 999) / 1000).toInt()
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(
                    R.string.settings_pair_opened_countdown,
                    "%d:%02d".format(seconds / 60, seconds % 60)
                ),
                color = DarkColors.TextMuted,
                fontSize = 13.sp
            )
        } else if (!connected) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.settings_pair_not_connected),
                color = DarkColors.TextMuted,
                fontSize = 13.sp
            )
        }
    }

    if (showDialog.value) {
        AlertDialog(
            onDismissRequest = { showDialog.value = false },
            title = { Text(stringResource(R.string.settings_pair_dialog_title)) },
            text = { Text(stringResource(R.string.settings_pair_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDialog.value = false
                    // On success the countdown above takes over.
                    if (!VehicleControl.sendEnterPairing(bleManager)) {
                        android.widget.Toast.makeText(
                            context,
                            context.getString(R.string.settings_pair_not_connected),
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                }) {
                    Text(stringResource(R.string.settings_pair_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog.value = false }) {
                    Text(stringResource(R.string.settings_pair_dialog_cancel))
                }
            }
        )
    }
}

/** Time left in the pairing window this phone opened, ticking each second;
 * null when no window is open. */
@Composable
private fun pairingWindowRemainingMs(bleManager: DashKitBleManager): Long? {
    val endsAt by bleManager.pairingWindowEndsAtMs.collectAsState()
    val remaining = remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(endsAt) {
        val end = endsAt ?: return@LaunchedEffect
        while (true) {
            val left = end - android.os.SystemClock.elapsedRealtime()
            if (left <= 0) break
            remaining.value = left
            delay(1_000)
        }
        remaining.value = null
    }
    return remaining.value
}

@Composable
private fun DashKitSettingsContent(
    bleManager: DashKitBleManager,
    updateManager: FirmwareUpdateManager,
    teslaStatus: StateFlow<TeslaStatus>?,
    teslaResetPending: StateFlow<Boolean>?,
    onRemoveTesla: () -> Boolean,
    onEnrollTesla: () -> Unit,
    onConnectDashKit: () -> Unit,
) {
    val connectionState by bleManager.connectionState.collectAsState()
    val connected = connectionState == ConnectionStatus.Connected
    val pairingWindowOpen = pairingWindowRemainingMs(bleManager) != null

    // On connect, read the installed version and check the server for updates.
    LaunchedEffect(connectionState) {
        if (connected) {
            updateManager.start()
            updateManager.checkForUpdate()
        }
    }

    FirmwareInfoSection(updateManager, connectionState)
    if (connectionState is ConnectionStatus.Error || connectionState == ConnectionStatus.Disconnected) {
        val error = connectionState as? ConnectionStatus.Error
        if (error != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(error.message, color = DarkColors.Error, fontSize = 13.sp)
            BluetoothIssueAction(error, onBluetoothEnabled = onConnectDashKit)
        }
        Spacer(modifier = Modifier.height(8.dp))
        // Reconnecting takes DashKit's only connection slot, which belongs to
        // the new phone while the pairing window is open.
        AccentButton(
            label = stringResource(R.string.settings_dashkit_connect),
            enabled = !pairingWindowOpen,
            onClick = onConnectDashKit
        )
    }
    Spacer(modifier = Modifier.height(24.dp))

    FirmwareUpdateSection(updateManager, connected)
    Spacer(modifier = Modifier.height(24.dp))

    PairNewDeviceSection(bleManager)
    Spacer(modifier = Modifier.height(24.dp))

    TeslaKeySection(
        bleManager,
        teslaStatus,
        teslaResetPending,
        onRemoveTesla,
        onEnrollTesla,
    )
    Spacer(modifier = Modifier.height(24.dp))

    CanServerSection(bleManager, connected)
    Spacer(modifier = Modifier.height(24.dp))

    DashKitMaintenanceSection(bleManager, connected)
}

private enum class CanServerState { Idle, Sending, Started, Unsupported, Failed }

private const val PREF_CAN_SERVER_WIFI_PASSWORD = "can_server_wifi_password"

@Composable
private fun CanServerSection(bleManager: DashKitBleManager, connected: Boolean) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val prefs = remember { context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE) }
    var password by remember { mutableStateOf(prefs.getString(PREF_CAN_SERVER_WIFI_PASSWORD, "").orEmpty()) }
    var state by remember { mutableStateOf(CanServerState.Idle) }
    var showDialog by remember { mutableStateOf(false) }
    val passwordValid = CanServerClient.isValidPassword(password)
    val passwordError = password.isNotEmpty() && !passwordValid

    DisposableEffect(bleManager) {
        val listener = object : GattListener {
            override fun onCharacteristicWrite(
                gatt: BluetoothGatt,
                characteristic: BluetoothGattCharacteristic,
                status: Int
            ) {
                if (characteristic.uuid != TeslaClient.COMMAND_CHAR_UUID || state != CanServerState.Sending) return
                state = when (status) {
                    BluetoothGatt.GATT_SUCCESS -> CanServerState.Started
                    BluetoothGatt.GATT_REQUEST_NOT_SUPPORTED -> CanServerState.Unsupported
                    else -> CanServerState.Failed
                }
            }

            // DashKit reboots 200 ms after accepting the command, so the ack can be lost to the drop.
            override fun onDisconnected() {
                if (state == CanServerState.Sending) state = CanServerState.Started
            }
        }
        bleManager.addGattListener(listener)
        onDispose { bleManager.removeGattListener(listener) }
    }
    LaunchedEffect(connected) {
        if (connected) state = CanServerState.Idle
    }

    SectionHeader(stringResource(R.string.settings_section_can_server))
    Text(
        text = stringResource(R.string.settings_can_server_caption),
        color = DarkColors.TextMuted,
        fontSize = 12.sp,
    )
    Spacer(modifier = Modifier.height(12.dp))
    Text(text = stringResource(R.string.settings_can_server_password_label), color = Color.White, fontSize = 16.sp)
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = password,
        onValueChange = {
            password = it
            prefs.edit { putString(PREF_CAN_SERVER_WIFI_PASSWORD, it) }
        },
        placeholder = {
            Text(stringResource(R.string.settings_can_server_password_hint), color = DarkColors.TextSubtle)
        },
        singleLine = true,
        isError = passwordError,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Ascii,
            autoCorrectEnabled = false,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        shape = RoundedCornerShape(12.dp),
        colors = OutlinedTextFieldDefaults.colors(
            unfocusedTextColor = Color.White,
            focusedTextColor = Color.White,
            unfocusedBorderColor = DarkColors.Border,
            focusedBorderColor = Color.White,
            cursorColor = Color.White,
        ),
        modifier = Modifier.fillMaxWidth()
    )
    if (passwordError) {
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.settings_can_server_password_invalid),
            color = DarkColors.Error,
            fontSize = 13.sp
        )
    }
    Spacer(modifier = Modifier.height(12.dp))

    Button(
        onClick = {
            focusManager.clearFocus()
            showDialog = true
        },
        enabled = connected && passwordValid && state != CanServerState.Sending,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentColor,
            contentColor = Color.White,
            disabledContainerColor = DarkColors.Border,
            disabledContentColor = DarkColors.TextMuted
        )
    ) {
        Text(text = stringResource(R.string.settings_can_server_start), fontSize = 16.sp)
    }

    val statusRes = when (state) {
        CanServerState.Started -> R.string.settings_can_server_started
        CanServerState.Unsupported -> R.string.settings_can_server_unsupported
        CanServerState.Failed -> R.string.settings_can_server_failed
        else -> if (connected) null else R.string.settings_can_server_not_connected
    }
    if (statusRes != null) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(statusRes),
            color = when (state) {
                CanServerState.Started -> AccentColor
                CanServerState.Unsupported, CanServerState.Failed -> DarkColors.Error
                else -> DarkColors.TextMuted
            },
            fontSize = 13.sp
        )
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text(stringResource(R.string.settings_can_server_dialog_title)) },
            text = { Text(stringResource(R.string.settings_can_server_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showDialog = false
                    state = CanServerState.Sending
                    if (!CanServerClient.sendStart(bleManager, password)) {
                        state = if (bleManager.hasCharacteristic(TeslaClient.SERVICE_UUID, TeslaClient.COMMAND_CHAR_UUID)) {
                            CanServerState.Failed
                        } else {
                            CanServerState.Unsupported
                        }
                    }
                }) {
                    Text(stringResource(R.string.settings_can_server_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) {
                    Text(stringResource(R.string.common_cancel))
                }
            }
        )
    }
}

@Composable
private fun FirmwareInfoSection(updateManager: FirmwareUpdateManager, connectionState: ConnectionStatus) {
    val installedVersion by updateManager.installedVersion.collectAsState()
    val localFirmware by updateManager.localFirmware.collectAsState()

    SectionHeader(stringResource(R.string.settings_section_firmware_info))
    Spacer(modifier = Modifier.height(12.dp))
    InfoRow(
        label = stringResource(R.string.settings_firmware_info_status),
        value = stringResource(
            when (connectionState) {
                ConnectionStatus.Connected -> R.string.settings_firmware_info_connected
                ConnectionStatus.Connecting -> R.string.settings_firmware_info_connecting
                else -> R.string.settings_firmware_info_disconnected
            }
        )
    )
    Spacer(modifier = Modifier.height(8.dp))
    InfoRow(
        label = stringResource(R.string.settings_firmware_info_version),
        value = installedVersion?.let {
            if (localFirmware) stringResource(R.string.settings_firmware_info_local, it) else it
        } ?: stringResource(R.string.settings_firmware_info_unknown)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InfoRow(label: String, value: String) {
    // The value moves under the label when both don't fit on one line (large
    // text). TalkBack reads one item: "Firmware version, 0.3.3".
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {},
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(text = label, color = Color.White, fontSize = 16.sp, modifier = Modifier.padding(end = 12.dp))
        Text(text = value, color = DarkColors.TextMuted, fontSize = 16.sp)
    }
}

@Composable
private fun DashKitMaintenanceSection(bleManager: DashKitBleManager, connected: Boolean) {
    val context = LocalContext.current
    val showRebootDialog = remember { mutableStateOf(false) }

    SectionHeader(stringResource(R.string.settings_section_maintenance))
    Spacer(modifier = Modifier.height(8.dp))

    Button(
        onClick = { showRebootDialog.value = true },
        enabled = connected,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentColor,
            contentColor = OnAccentColor,
            disabledContainerColor = DarkColors.Border,
            disabledContentColor = DarkColors.TextMuted
        )
    ) {
        Text(text = stringResource(R.string.settings_reboot), fontSize = 16.sp)
    }

    if (showRebootDialog.value) {
        AlertDialog(
            onDismissRequest = { showRebootDialog.value = false },
            title = { Text(stringResource(R.string.settings_reboot_dialog_title)) },
            text = { Text(stringResource(R.string.settings_reboot_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showRebootDialog.value = false
                    val ok = VehicleControl.sendReboot(bleManager)
                    val msg = if (ok) {
                        context.getString(R.string.settings_reboot_sent)
                    } else {
                        context.getString(R.string.settings_reboot_failed)
                    }
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                }) {
                    Text(stringResource(R.string.settings_reboot_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRebootDialog.value = false }) {
                    Text(stringResource(R.string.settings_reboot_dialog_cancel))
                }
            }
        )
    }
}

@Composable
private fun TeslaKeySection(
    bleManager: DashKitBleManager,
    teslaStatus: StateFlow<TeslaStatus>?,
    teslaResetPending: StateFlow<Boolean>?,
    onRemoveTesla: () -> Boolean,
    onEnrollTesla: () -> Unit,
) {
    val context = LocalContext.current
    val connectionState by bleManager.connectionState.collectAsState()
    val connected = connectionState == ConnectionStatus.Connected
    val idleTesla = remember { MutableStateFlow(TeslaStatus.Idle) }
    val status by (teslaStatus ?: idleTesla).collectAsState()
    val idleReset = remember { MutableStateFlow(false) }
    val resetPending by (teslaResetPending ?: idleReset).collectAsState()
    val showResetDialog = remember { mutableStateOf(false) }

    SectionHeader(stringResource(R.string.settings_section_tesla_key))
    Text(
        text = stringResource(R.string.settings_tesla_key_caption),
        color = DarkColors.TextMuted,
        fontSize = 12.sp,
    )
    Spacer(modifier = Modifier.height(12.dp))
    val statusLabel = if (resetPending) {
        stringResource(R.string.tesla_connection_removing)
    } else {
        teslaStatusText(status)
    }
    InfoRow(label = stringResource(R.string.settings_tesla_key_status), value = statusLabel)
    Spacer(modifier = Modifier.height(12.dp))

    val hasKey = status.linkState.hasKey
    Button(
        onClick = if (hasKey) ({ showResetDialog.value = true }) else onEnrollTesla,
        enabled = connected && !resetPending,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (hasKey) DarkColors.SurfaceSelected else AccentColor,
            contentColor = if (hasKey) Color.White else OnAccentColor,
            disabledContainerColor = DarkColors.Border,
            disabledContentColor = DarkColors.TextMuted
        )
    ) {
        Text(
            text = stringResource(
                when {
                    resetPending -> R.string.tesla_connection_removing
                    hasKey -> R.string.settings_tesla_reset
                    else -> R.string.settings_tesla_enroll
                }
            ),
            fontSize = 16.sp
        )
    }

    if (showResetDialog.value) {
        AlertDialog(
            onDismissRequest = { showResetDialog.value = false },
            title = { Text(stringResource(R.string.settings_tesla_reset_dialog_title)) },
            text = { Text(stringResource(R.string.settings_tesla_reset_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showResetDialog.value = false
                    val ok = onRemoveTesla()
                    val msg = if (ok) {
                        context.getString(R.string.settings_tesla_reset_sent)
                    } else {
                        context.getString(R.string.settings_tesla_reset_failed)
                    }
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_LONG).show()
                }) {
                    Text(stringResource(R.string.settings_tesla_reset_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog.value = false }) {
                    Text(stringResource(R.string.settings_tesla_reset_dialog_cancel))
                }
            }
        )
    }
}

@Composable
private fun teslaStatusText(status: TeslaStatus): String = when (status.linkState) {
    TeslaLinkState.NeverEnrolled -> stringResource(R.string.tesla_tile_key_not_set_up)
    TeslaLinkState.Staged -> stringResource(R.string.tesla_tile_staged)
    TeslaLinkState.Connecting -> stringResource(R.string.tesla_enroll_connecting_body)
    TeslaLinkState.EnrolledNotConnected -> stringResource(R.string.tesla_tile_not_connected)
    TeslaLinkState.EnrolledConnected -> teslaTileSummary(status)
        .ifBlank { stringResource(R.string.tesla_tile_connected) }
    TeslaLinkState.PairingWindow -> stringResource(R.string.tesla_status_pairing)
    TeslaLinkState.EnrollmentFault -> stringResource(R.string.tesla_status_fault)
    TeslaLinkState.Unknown -> "—"
}

@Composable
private fun FirmwareUpdateSection(updateManager: FirmwareUpdateManager, connected: Boolean) {
    val scope = rememberCoroutineScope()
    val otaState by updateManager.otaState.collectAsState()
    val checkState by updateManager.check.collectAsState()
    val downloadProgress by updateManager.downloadProgress.collectAsState()
    val localFirmware by updateManager.localFirmware.collectAsState()
    val canInstall = connected && ControlsState.isParked
    val canCancel = downloadProgress != null || otaState.canCancel
    val confirmInstall = remember(updateManager, canInstall) { mutableStateOf<FirmwareManifest?>(null) }
    val showCancelDialog = remember(updateManager, canCancel) { mutableStateOf(false) }
    val onCancelUpdate = { showCancelDialog.value = true }

    SectionHeader(stringResource(R.string.settings_section_firmware))
    Spacer(modifier = Modifier.height(8.dp))

    // While an upload is in progress (or just finished), show only OTA status.
    val uploadActive = otaState is OtaState.Uploading ||
        otaState is OtaState.Connecting ||
        otaState is OtaState.Rebooting ||
        otaState is OtaState.Error

    val dlProgress = downloadProgress
    when {
        dlProgress != null -> {
            val percent = (dlProgress * 100).toInt()
            Text(
                stringResource(R.string.settings_firmware_downloading, percent),
                color = Color.White,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { dlProgress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = AccentColor,
                trackColor = DarkColors.Border
            )
            Spacer(modifier = Modifier.height(8.dp))
            CancelUpdateButton(onCancelUpdate)
        }
        // Try Again goes back to the update check, which offers the install
        // again (or reports the new version if the update did land).
        uploadActive -> OtaStatus(otaState, onCancel = onCancelUpdate, onRetry = {
            updateManager.dismissError()
            scope.launch { updateManager.checkForUpdate() }
        })
        else -> {
            when (val check = checkState) {
                is FirmwareUpdateManager.Check.Checking -> {
                    Text(
                        stringResource(R.string.settings_firmware_checking),
                        color = DarkColors.ContentDisabled,
                        fontSize = 14.sp
                    )
                }
                is FirmwareUpdateManager.Check.Available -> {
                    Text(
                        stringResource(
                            if (localFirmware) R.string.settings_firmware_published_available
                            else R.string.settings_firmware_available,
                            check.manifest.version
                        ),
                        color = Color.White,
                        fontSize = 14.sp
                    )
                    check.manifest.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(notes, color = DarkColors.ContentDisabled, fontSize = 13.sp)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    AccentButton(
                        label = stringResource(
                            if (localFirmware) R.string.settings_firmware_install_published
                            else R.string.settings_firmware_install
                        ),
                        enabled = canInstall,
                        onClick = { confirmInstall.value = check.manifest }
                    )
                }
                is FirmwareUpdateManager.Check.UpToDate -> {
                    Text(
                        stringResource(R.string.settings_firmware_up_to_date),
                        color = DarkColors.ContentDisabled,
                        fontSize = 14.sp
                    )
                }
                is FirmwareUpdateManager.Check.Error -> {
                    Text(check.message, color = DarkColors.Error, fontSize = 14.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    AccentButton(
                        label = stringResource(R.string.settings_firmware_try_again),
                        enabled = connected,
                        onClick = { scope.launch { updateManager.checkForUpdate() } }
                    )
                }
                FirmwareUpdateManager.Check.Idle -> {}
            }
            if (localFirmware) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.settings_firmware_local_notice),
                    color = DarkColors.ContentDisabled,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            LocalFirmwareInstall(
                updateManager,
                canInstall && checkState !is FirmwareUpdateManager.Check.Checking
            )
            if (connected && !canInstall) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    stringResource(R.string.settings_firmware_shift_to_park),
                    color = DarkColors.TextMuted,
                    fontSize = 13.sp
                )
            }
        }
    }

    confirmInstall.value?.let { manifest ->
        AlertDialog(
            onDismissRequest = { confirmInstall.value = null },
            title = { Text(stringResource(R.string.settings_firmware_install_dialog_title, manifest.version)) },
            text = { Text(stringResource(R.string.settings_firmware_install_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmInstall.value = null
                    updateManager.install(manifest)
                }) {
                    Text(stringResource(R.string.settings_firmware_install_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmInstall.value = null }) {
                    Text(stringResource(R.string.settings_firmware_install_dialog_cancel))
                }
            }
        )
    }

    if (showCancelDialog.value) {
        AlertDialog(
            onDismissRequest = { showCancelDialog.value = false },
            title = { Text(stringResource(R.string.settings_firmware_cancel_dialog_title)) },
            text = { Text(stringResource(R.string.settings_firmware_cancel_dialog_body)) },
            confirmButton = {
                TextButton(onClick = {
                    showCancelDialog.value = false
                    updateManager.cancel()
                }) {
                    Text(stringResource(R.string.settings_firmware_cancel_dialog_confirm), color = DarkColors.Error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCancelDialog.value = false }) {
                    Text(stringResource(R.string.settings_firmware_cancel_dialog_dismiss))
                }
            }
        )
    }
}

@Composable
private fun CancelUpdateButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = DarkColors.SurfaceSelected,
            contentColor = Color.White
        )
    ) {
        Text(stringResource(R.string.settings_firmware_cancel), fontSize = 16.sp)
    }
}

@Composable
private fun AccentButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = AccentColor,
            contentColor = OnAccentColor,
            disabledContainerColor = DarkColors.Border,
            disabledContentColor = DarkColors.TextMuted
        )
    ) {
        Text(label, fontSize = 16.sp)
    }
}

/** DashKit tab content while no DashKit session exists: offers to connect. */
@Composable
private fun DashKitConnectPrompt(connectionStatus: ConnectionStatus, onConnect: () -> Unit) {
    val canConnect = connectionStatus is ConnectionStatus.Disconnected ||
        connectionStatus is ConnectionStatus.Error
    Text(
        text = stringResource(R.string.settings_dashkit_not_connected),
        color = DarkColors.TextMuted,
        fontSize = 14.sp
    )
    // A permission error happens before any DashKit session exists.
    if (connectionStatus is ConnectionStatus.Error) {
        Spacer(modifier = Modifier.height(8.dp))
        Text(connectionStatus.message, color = DarkColors.Error, fontSize = 13.sp)
        BluetoothIssueAction(connectionStatus, onBluetoothEnabled = onConnect)
    }
    Spacer(modifier = Modifier.height(12.dp))
    AccentButton(
        label = stringResource(R.string.settings_dashkit_connect),
        enabled = canConnect,
        onClick = onConnect
    )
}

private class PickedFirmware(val name: String, val bytes: ByteArray)

@Composable
private fun LocalFirmwareInstall(updateManager: FirmwareUpdateManager, enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picked = remember(updateManager, enabled) { mutableStateOf<PickedFirmware?>(null) }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || !enabled) return@rememberLauncherForActivityResult
        scope.launch {
            val firmware = withContext(Dispatchers.IO) { readFirmware(context, uri) }
            if (firmware == null) {
                android.widget.Toast.makeText(
                    context, context.getString(R.string.fw_error_read_file), android.widget.Toast.LENGTH_LONG
                ).show()
            } else {
                picked.value = firmware
            }
        }
    }

    Button(
        onClick = { launcher.launch(arrayOf("*/*")) },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(
            containerColor = DarkColors.SurfaceSelected,
            contentColor = Color.White,
            disabledContainerColor = DarkColors.Border,
            disabledContentColor = DarkColors.TextMuted
        )
    ) {
        Text(stringResource(R.string.settings_firmware_install_file), fontSize = 16.sp)
    }

    picked.value?.let { firmware ->
        AlertDialog(
            onDismissRequest = { picked.value = null },
            title = { Text(stringResource(R.string.settings_firmware_file_dialog_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_firmware_file_dialog_body,
                        firmware.name,
                        Formatter.formatShortFileSize(context, firmware.bytes.size.toLong())
                    )
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    picked.value = null
                    updateManager.installLocal(firmware.bytes)?.let { error ->
                        android.widget.Toast.makeText(context, error, android.widget.Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text(stringResource(R.string.settings_firmware_file_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { picked.value = null }) {
                    Text(stringResource(R.string.settings_firmware_file_dialog_cancel))
                }
            }
        )
    }
}

private fun readFirmware(context: Context, uri: Uri): PickedFirmware? = try {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { if (it.moveToFirst()) it.getString(0) else null }
        ?: uri.lastPathSegment.orEmpty()
    context.contentResolver.openInputStream(uri)?.use { PickedFirmware(name, it.readBytes()) }
} catch (e: Exception) {
    Log.e("SettingsScreen", "Reading firmware file failed", e)
    null
}

@Composable
private fun OtaStatus(otaState: OtaState, onCancel: () -> Unit, onRetry: () -> Unit) {
    when (val state = otaState) {
        is OtaState.Idle -> {}
        is OtaState.Connecting -> {
            Text(
                stringResource(R.string.settings_firmware_connecting),
                color = DarkColors.ContentDisabled,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            CancelUpdateButton(onCancel)
        }
        is OtaState.Uploading -> {
            val percent = (state.progress * 100).toInt()
            Text(
                stringResource(R.string.settings_firmware_uploading, percent),
                color = Color.White,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { state.progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = AccentColor,
                trackColor = DarkColors.Border
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                stringResource(R.string.settings_firmware_keep_open),
                color = DarkColors.TextMuted,
                fontSize = 13.sp
            )
            if (state.canCancel) {
                Spacer(modifier = Modifier.height(8.dp))
                CancelUpdateButton(onCancel)
            }
        }
        is OtaState.Rebooting -> {
            Text(
                stringResource(R.string.settings_firmware_rebooting),
                color = AccentColor,
                fontSize = 14.sp
            )
        }
        is OtaState.Error -> {
            Text(state.message, color = DarkColors.Error, fontSize = 14.sp)
            Spacer(modifier = Modifier.height(8.dp))
            AccentButton(label = stringResource(R.string.settings_firmware_try_again), onClick = onRetry)
        }
    }
}

@Composable
private fun SettingsToggle(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    // The whole row is the switch, so TalkBack reads its label with it.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = Color.White,
            fontSize = 16.sp,
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = null,
            modifier = Modifier.minimumInteractiveComponentSize(),
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = AccentColor,
                uncheckedThumbColor = DarkColors.TextMuted,
                uncheckedTrackColor = DarkColors.Border,
                uncheckedBorderColor = DarkColors.Disabled
            )
        )
    }
}
