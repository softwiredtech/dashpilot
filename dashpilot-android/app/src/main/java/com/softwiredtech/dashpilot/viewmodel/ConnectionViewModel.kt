package com.softwiredtech.dashpilot.viewmodel

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.softwiredtech.dashpilot.datamodel.dash.DASH_PREFS_NAME
import com.softwiredtech.dashpilot.datamodel.dash.getAutoStartDrive
import com.softwiredtech.dashpilot.datamodel.dash.isOnboardingCompleted
import com.softwiredtech.dashpilot.datamodel.dash.setOnboardingCompleted
import com.softwiredtech.dashpilot.datamodel.dash.setAutoStartDrive
import com.softwiredtech.dashpilot.navigation.AutoStartDriveGate
import com.softwiredtech.dashpilot.datamodel.dash.CarState
import com.softwiredtech.dashpilot.datamodel.dash.DashState
import com.softwiredtech.dashpilot.datamodel.dash.KickdownSettings
import com.softwiredtech.dashpilot.datamodel.dash.DisplaySettings
import com.softwiredtech.dashpilot.datamodel.dash.PREF_ALWAYS_ON_BLIND_SPOT_MONITOR
import com.softwiredtech.dashpilot.datamodel.dash.PREF_DARK_MODE
import com.softwiredtech.dashpilot.datamodel.dash.PREF_DARK_MODE_BACKGROUND_GRAY
import com.softwiredtech.dashpilot.datamodel.dash.CarModel
import com.softwiredtech.dashpilot.datamodel.dash.getCarModel
import com.softwiredtech.dashpilot.datamodel.dash.setCarModel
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
import com.softwiredtech.dashpilot.datamodel.dash.getPinnedControl
import com.softwiredtech.dashpilot.datamodel.dash.setPinnedControl
import com.softwiredtech.dashpilot.datamodel.dash.getFingerActions
import com.softwiredtech.dashpilot.datamodel.dash.setFingerActions
import com.softwiredtech.dashpilot.datamodel.dash.getSignalOffAutomation
import com.softwiredtech.dashpilot.datamodel.dash.getTouchAutoHighBeamAutomation
import com.softwiredtech.dashpilot.datamodel.dash.getWiperOffAutomation
import com.softwiredtech.dashpilot.datamodel.dash.setSignalOffAutomation
import com.softwiredtech.dashpilot.datamodel.dash.setTouchAutoHighBeamAutomation
import com.softwiredtech.dashpilot.datamodel.dash.setWiperOffAutomation
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_CLIMATE_KEEP_MINUTES
import com.softwiredtech.dashpilot.datamodel.dash.getClimateKeepAutomation
import com.softwiredtech.dashpilot.datamodel.dash.setClimateKeepAutomation
import com.softwiredtech.dashpilot.datamodel.dash.getClimateKeepMinutes
import com.softwiredtech.dashpilot.datamodel.dash.setClimateKeepMinutes
import com.softwiredtech.dashpilot.datamodel.dash.DEFAULT_SPORT_KICKDOWN_PERCENT
import com.softwiredtech.dashpilot.datamodel.dash.getSportKickdownAutomation
import com.softwiredtech.dashpilot.datamodel.dash.setSportKickdownAutomation
import com.softwiredtech.dashpilot.datamodel.dash.getSportKickdownPercent
import com.softwiredtech.dashpilot.datamodel.dash.AcSwingSettings
import com.softwiredtech.dashpilot.datamodel.dash.getAcSwing
import com.softwiredtech.dashpilot.datamodel.dash.setAcSwing
import com.softwiredtech.dashpilot.datamodel.dash.setSportKickdownPercent
import com.softwiredtech.dashpilot.ui.controls.ControlsState
import com.softwiredtech.dashpilot.ui.controls.controlById
import com.softwiredtech.dashpilot.api.HomeAssistantWebhooks
import com.softwiredtech.dashpilot.ui.homeAssistantResultText
import android.widget.Toast
import com.softwiredtech.dashpilot.datasource.BleIssue
import com.softwiredtech.dashpilot.datasource.DataSourceType
import com.softwiredtech.dashpilot.datasource.cacheForConnection
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.IDataSource
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import com.softwiredtech.dashpilot.datasource.DashKitDataSource
import com.softwiredtech.dashpilot.datasource.DemoDataSource
import com.softwiredtech.dashpilot.datasource.WebsocketDataSource
import com.softwiredtech.dashpilot.ble.VehicleControl
import com.softwiredtech.dashpilot.jni.VehicleBridge
import com.softwiredtech.dashpilot.vehicle.CanFrameDecoder
import com.softwiredtech.dashpilot.vehicle.VehicleProfileLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.runtime.snapshotFlow
import com.softwiredtech.dashpilot.ble.FirmwareFeature
import com.softwiredtech.dashpilot.ble.FirmwareFeatures
import com.softwiredtech.dashpilot.ui.controls.REGEN_LIMIT_CYCLE_CONTROL_ID
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import com.softwiredtech.dashpilot.R

class ConnectionViewModel : ViewModel() {
    private val _dataSource = MutableStateFlow<IDataSource?>(null)
    private var connectionJob: Job? = null

    private val _connectionStatus = MutableStateFlow<ConnectionStatus>(ConnectionStatus.Disconnected)
    val connectionStatus = _connectionStatus.asStateFlow()

    private val _bleManager = MutableStateFlow<DashKitBleManager?>(null)
    val bleManager: StateFlow<DashKitBleManager?> = _bleManager.asStateFlow()

    var blePermissionGate: ((onGranted: () -> Unit) -> Unit)? = null

    private val _hasAutoNavigatedToDashboard = MutableStateFlow(false)
    val hasAutoNavigatedToDashboard = _hasAutoNavigatedToDashboard.asStateFlow()

    fun markAutoNavigated() {
        _hasAutoNavigatedToDashboard.value = true
    }

    private val _pinnedControl = MutableStateFlow<String?>(null)
    private val _autoStartDrive = MutableStateFlow(false)
    val autoStartDrive = _autoStartDrive.asStateFlow()
    val autoStartDriveGate = AutoStartDriveGate()

    fun loadAutoStartDrive(context: Context) {
        _autoStartDrive.value = getAutoStartDrive(context)
    }

    fun updateAutoStartDrive(context: Context, enabled: Boolean) {
        setAutoStartDrive(context, enabled)
        _autoStartDrive.value = enabled
    }

    val pinnedControl = _pinnedControl.asStateFlow()

    fun loadPinnedControl(context: Context) {
        _pinnedControl.value = getPinnedControl(context)
    }

    fun togglePinnedControl(context: Context, id: String) {
        val next = if (_pinnedControl.value == id) null else id
        setPinnedControl(context, next)
        _pinnedControl.value = next
    }

    private val _wiperOffAutomation = MutableStateFlow(false)
    val wiperOffAutomation = _wiperOffAutomation.asStateFlow()
    private val _signalOffAutomation = MutableStateFlow(false)
    val signalOffAutomation = _signalOffAutomation.asStateFlow()
    private val _touchAutoHighBeamAutomation = MutableStateFlow(false)
    val touchAutoHighBeamAutomation = _touchAutoHighBeamAutomation.asStateFlow()

    private val _climateKeepAutomation = MutableStateFlow(false)
    val climateKeepAutomation = _climateKeepAutomation.asStateFlow()

    private val _climateKeepMinutes = MutableStateFlow(DEFAULT_CLIMATE_KEEP_MINUTES)
    val climateKeepMinutes = _climateKeepMinutes.asStateFlow()

    private val _sportKickdownAutomation = MutableStateFlow(false)
    val sportKickdownAutomation = _sportKickdownAutomation.asStateFlow()

    private val _sportKickdownPercent = MutableStateFlow(DEFAULT_SPORT_KICKDOWN_PERCENT)
    val sportKickdownPercent = _sportKickdownPercent.asStateFlow()

    private val _acSwing = MutableStateFlow(AcSwingSettings())
    val acSwing = _acSwing.asStateFlow()

    private val _fingerActions = MutableStateFlow<Map<Int, String>>(emptyMap())
    val fingerActions = _fingerActions.asStateFlow()

    private val _haWebhooks = MutableStateFlow<List<HomeAssistantWebhooks.Hook>>(emptyList())
    val haWebhooks = _haWebhooks.asStateFlow()

    private val _carModel = MutableStateFlow(CarModel.TESLA_LEGACY)
    val carModel = _carModel.asStateFlow()

    fun loadAutomations(context: Context) {
        _carModel.value = getCarModel(context)
        _wiperOffAutomation.value = getWiperOffAutomation(context)
        _signalOffAutomation.value = getSignalOffAutomation(context)
        _touchAutoHighBeamAutomation.value = getTouchAutoHighBeamAutomation(context)
        _climateKeepAutomation.value = getClimateKeepAutomation(context)
        _climateKeepMinutes.value = getClimateKeepMinutes(context)
        _sportKickdownAutomation.value = getSportKickdownAutomation(context)
        _sportKickdownPercent.value = getSportKickdownPercent(context)
        _acSwing.value = getAcSwing(context)
        _fingerActions.value = getFingerActions(context)
        _haWebhooks.value = HomeAssistantWebhooks.list(context)
    }

    fun addHaWebhook(context: Context, label: String, url: String): Boolean {
        val ok = HomeAssistantWebhooks.add(context, label, url) != null
        _haWebhooks.value = HomeAssistantWebhooks.list(context)
        return ok
    }

    fun updateHaWebhook(context: Context, hookId: String, label: String, url: String): Boolean {
        val ok = HomeAssistantWebhooks.update(context, hookId, label, url)
        _haWebhooks.value = HomeAssistantWebhooks.list(context)
        return ok
    }

    /** Deletes a webhook and every tap bound to it. */
    fun deleteHaWebhook(context: Context, hookId: String) {
        HomeAssistantWebhooks.delete(context, hookId)
        _haWebhooks.value = HomeAssistantWebhooks.list(context)
        val controlId = HomeAssistantWebhooks.controlId(hookId)
        _fingerActions.value.filterValues { it == controlId }.keys.forEach { setFingerAction(context, it, null) }
    }

    /** Switch cars. The DBC/mapper is picked in connect(), so a live session is restarted. */
    fun updateCarModel(context: Context, model: CarModel) {
        if (getCarModel(context) == model) return
        setCarModel(context, model)
        _carModel.value = model
        val type = lastDataSourceType ?: return
        if (_connectionStatus.value !is ConnectionStatus.Disconnected) reconnect(context, type)
    }

    fun updateWiperOffAutomation(context: Context, value: Boolean) {
        setWiperOffAutomation(context, value)
        _wiperOffAutomation.value = value
        pushWiperOff(value)
    }

    fun updateSignalOffAutomation(context: Context, value: Boolean) {
        setSignalOffAutomation(context, value)
        _signalOffAutomation.value = value
        _bleManager.value?.let { VehicleControl.sendSignalOff(it, value) }
    }

    fun updateTouchAutoHighBeamAutomation(context: Context, value: Boolean) {
        setTouchAutoHighBeamAutomation(context, value)
        _touchAutoHighBeamAutomation.value = value
        _bleManager.value?.let { VehicleControl.sendTouchAutoHighBeamEnable(it, value) }
    }

    private fun pushWiperOff(enabled: Boolean) {
        _bleManager.value?.let { VehicleControl.sendWiperOff(it, enabled) }
    }

    fun updateClimateKeepAutomation(context: Context, value: Boolean) {
        setClimateKeepAutomation(context, value)
        _climateKeepAutomation.value = value
        _bleManager.value?.let { VehicleControl.sendClimateKeep(it, value) }
    }

    private var climateKeepMinutesPush: Job? = null

    fun updateClimateKeepMinutes(context: Context, value: Int) {
        setClimateKeepMinutes(context, value)
        _climateKeepMinutes.value = value
        // Debounced: the wheel picker fires once per detent while spinning.
        climateKeepMinutesPush?.cancel()
        climateKeepMinutesPush = viewModelScope.launch {
            delay(400)
            _bleManager.value?.let { VehicleControl.sendClimateKeepDuration(it, value) }
        }
    }

    fun updateSportKickdownAutomation(context: Context, value: Boolean) {
        setSportKickdownAutomation(context, value)
        _sportKickdownAutomation.value = value
        _bleManager.value?.let { VehicleControl.sendSportKickdown(it, value) }
    }

    fun updateAcSwing(context: Context, value: AcSwingSettings) {
        val previous = _acSwing.value
        setAcSwing(context, value)
        _acSwing.value = value
        _bleManager.value?.let { pushAcSwing(it, value, previous) }
    }

    private fun pushAcSwing(manager: DashKitBleManager, value: AcSwingSettings, previous: AcSwingSettings? = null) {
        if (value.side != previous?.side) VehicleControl.sendAcSwingSide(manager, value.side)
        if (value.intensity != previous?.intensity) VehicleControl.sendAcSwingIntensity(manager, value.intensity)
    }

    /**
     * Send a regen limit and show it as selected if the write went out. The
     * value lives in [ControlsState.regenLimit], which the cycle control also
     * moves. It is not persisted and never resent: the firmware drops the
     * limit on its own (in P, on reboot).
     */
    fun updateRegenLimit(percent: Int) {
        if (!ControlsState.regenLimitAvailable) return
        val manager = _bleManager.value
        val sent = if (manager != null) VehicleControl.sendRegenLimit(manager, percent) else ControlsState.demoMode
        if (sent) ControlsState.regenLimit = percent
    }

    private var sportKickdownPercentPush: Job? = null

    fun updateSportKickdownPercent(context: Context, value: Int) {
        setSportKickdownPercent(context, value)
        _sportKickdownPercent.value = value
        sportKickdownPercentPush?.cancel()
        sportKickdownPercentPush = viewModelScope.launch {
            delay(400)
            _bleManager.value?.let { VehicleControl.sendSportKickdownThreshold(it, value) }
        }
    }

    fun setFingerAction(context: Context, fingers: Int, id: String?) {
        val next = _fingerActions.value.toMutableMap()
        if (id.isNullOrBlank()) next.remove(fingers) else next[fingers] = id
        _fingerActions.value = next
        setFingerActions(context, next)
        pushFingerAction(fingers, id)
    }

    fun changeFingerCount(context: Context, from: Int, to: Int) {
        if (from == to) return
        val current = _fingerActions.value
        val id = current[from] ?: return
        val next = current.toMutableMap()
        next.remove(from)
        next[to] = id
        _fingerActions.value = next
        setFingerActions(context, next)
        pushFingerAction(from, null)  // clear the old slot on the firmware
        pushFingerAction(to, id)
    }

    fun removeFingerAction(context: Context, fingers: Int) {
        setFingerAction(context, fingers, null)
    }

    private suspend fun watchHomeAssistantTaps(appContext: Context, ds: IDataSource, messages: Flow<CarState>) {
        var lastSeq: Int? = null
        var lastFiredAt = 0L
        messages.collect { state ->
            if (_dataSource.value !== ds) return@collect
            val seq = state.gestureSeq
            val previous = lastSeq
            lastSeq = seq
            if (previous == null || seq == previous) return@collect  // first value is not a tap
            val fingers = state.gestureFingers
            val hookId = HomeAssistantWebhooks.hookIdOf(_fingerActions.value[fingers]) ?: return@collect
            // Same 1.5 s lockout as the firmware.
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - lastFiredAt < 1500L) return@collect
            lastFiredAt = now
            viewModelScope.launch {
                val result = HomeAssistantWebhooks.fire(appContext, hookId, fingers)
                Toast.makeText(appContext, homeAssistantResultText(appContext, result), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun pushFingerAction(fingers: Int, id: String?) {
        if (id == REGEN_LIMIT_CYCLE_CONTROL_ID) return // syncRegenBindings waits for support.
        val actionValue = controlById(id)?.gestureValue ?: VehicleControl.GESTURE_ACTION_NONE
        _bleManager.value?.let { VehicleControl.sendFingerAction(it, fingers, actionValue) }
    }

    // Retry only the saved configuration, never the gesture itself.
    private suspend fun syncRegenBindings(manager: DashKitBleManager) {
        combine(snapshotFlow { FirmwareFeatures.supports(FirmwareFeature.REGEN_LIMIT) },
            _connectionStatus, _fingerActions) { supported, status, actions ->
            if (supported && status == ConnectionStatus.Connected) {
                actions.filterValues { it == REGEN_LIMIT_CYCLE_CONTROL_ID }.keys
            } else emptySet()
        }.distinctUntilChanged().collectLatest { slots ->
            for (fingers in slots) {
                for (attempt in 1..8) {
                    if (_bleManager.value !== manager || manager.connectionState.value != ConnectionStatus.Connected) return@collectLatest
                    if (VehicleControl.sendFingerAction(manager, fingers, VehicleControl.GESTURE_REGEN_CYCLE)) break
                    delay(250)
                }
            }
        }
    }

    enum class StartupRoute { LOADING, ONBOARDING_DASHKIT, AUTOCONNECT_DASHKIT, DEFAULT }

    // generation increments on every discovery run so the UI's routing effect
    // re-fires even when two consecutive runs resolve to the same route.
    data class StartupTarget(val route: StartupRoute, val generation: Int)

    private val _startupTarget = MutableStateFlow(StartupTarget(StartupRoute.LOADING, 0))
    val startupTarget = _startupTarget.asStateFlow()
    private var startupDiscoveryStarted = false
    private var discoveryGeneration = 0

    private val _activeSourceType = MutableStateFlow<String?>(null)
    val activeSourceType = _activeSourceType.asStateFlow()
    private var lastDataSourceType: String? = null
    private var lastServerAddress: String = ""

    // Data source the user explicitly chose this session (via the data source
    // menu). Restored on foreground instead of being overridden by discovery.
    private var userSelectedType: String? = null

    // Decide the launch route:
    //  - onboarding not completed -> open onboarding without touching
    //    Bluetooth; its pairing page explains why Bluetooth is needed and
    //    asks for the permission when the person taps "Pair device"
    //  - otherwise briefly scan for an advertising DashKit:
    //    found + bonded   -> auto-connect DashKit
    //    found + unbonded -> open onboarding (pair flow)
    //    not found / no permission -> default (stay disconnected)
    fun runStartupDiscovery(context: Context, hasBlePermission: Boolean) {
        if (startupDiscoveryStarted) return
        startupDiscoveryStarted = true
        val generation = ++discoveryGeneration

        if (!isOnboardingCompleted(context)) {
            // Onboarding used to open only for an unbonded DashKit nearby, so
            // a phone that is already bonded counts as set up.
            if (hasBlePermission && hasBondedDashKit(context)) {
                setOnboardingCompleted(context, true)
            } else {
                _startupTarget.value = StartupTarget(StartupRoute.ONBOARDING_DASHKIT, generation)
                return
            }
        }

        if (!hasBlePermission) {
            _startupTarget.value = StartupTarget(StartupRoute.DEFAULT, generation)
            return
        }

        val context = context.applicationContext
        viewModelScope.launch {
            val route = withTimeoutOrNull(STARTUP_SCAN_TIMEOUT_MS) {
                scanForDashKit(context)
            } ?: StartupRoute.DEFAULT
            _startupTarget.value = StartupTarget(route, generation)
        }
    }

    fun completeOnboarding(context: Context) {
        setOnboardingCompleted(context, true)
        // A new Activity reads this target again from the same ViewModel.
        val target = _startupTarget.value
        if (target.route == StartupRoute.ONBOARDING_DASHKIT) {
            _startupTarget.value = target.copy(route = StartupRoute.DEFAULT)
        }
    }

    @SuppressLint("MissingPermission")
    private fun hasBondedDashKit(context: Context): Boolean = try {
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
            ?.adapter?.bondedDevices.orEmpty()
            .any { it.name == DASHKIT_DEVICE_NAME }
    } catch (e: SecurityException) {
        false
    }

    @SuppressLint("MissingPermission")
    private suspend fun scanForDashKit(context: Context): StartupRoute =
        suspendCancellableCoroutine { cont ->
            val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)
                ?.adapter
            val scanner = adapter?.bluetoothLeScanner
            if (scanner == null) {
                if (cont.isActive) cont.resume(StartupRoute.DEFAULT)
                return@suspendCancellableCoroutine
            }

            val callback = object : ScanCallback() {
                override fun onScanResult(callbackType: Int, result: ScanResult) {
                    val name = result.device.name ?: result.scanRecord?.deviceName
                    if (name != DASHKIT_DEVICE_NAME) return
                    val bonded = result.device.bondState == BluetoothDevice.BOND_BONDED
                    try { scanner.stopScan(this) } catch (_: Exception) {}
                    if (cont.isActive) {
                        cont.resume(
                            if (bonded) StartupRoute.AUTOCONNECT_DASHKIT
                            else StartupRoute.ONBOARDING_DASHKIT
                        )
                    }
                }

                override fun onScanFailed(errorCode: Int) {
                    Log.e("ConnectionViewModel", "Startup scan failed: $errorCode")
                    if (cont.isActive) cont.resume(StartupRoute.DEFAULT)
                }
            }

            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            try {
                scanner.startScan(null, settings, callback)
            } catch (e: Exception) {
                Log.e("ConnectionViewModel", "Startup scan could not start: ${e.message}")
                if (cont.isActive) cont.resume(StartupRoute.DEFAULT)
                return@suspendCancellableCoroutine
            }

            cont.invokeOnCancellation {
                try { scanner.stopScan(callback) } catch (_: Exception) {}
            }
        }

    private val _displaySettings = MutableStateFlow(DisplaySettings())
    private val _speedCameraDistance = MutableStateFlow(-1)

    private val _dashState = MutableStateFlow<StateFlow<DashState>?>(null)
    val dashState = _dashState.asStateFlow()

    // Vehicle VIN from CarState (assembled by the native mapper); null until known.
    private val _vehicleVin = MutableStateFlow<String?>(null)
    val vehicleVin: StateFlow<String?> = _vehicleVin.asStateFlow()

    private fun phoneBatteryFlow(context: Context): Flow<Int> = flow {
        val batteryManager = context.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        while (true) {
            val level = batteryManager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
            emit(level)
            delay(30_000)
        }
    }

    private fun hasBluetoothPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
    }

    fun connect(
        context: Context,
        manualServerAddress: String,
        dataSourceType: String,
        userInitiated: Boolean = false,
    ) {
        if (dataSourceType == DataSourceType.DASHKIT && !hasBluetoothPermission(context)) {
            val gate = blePermissionGate
            if (gate != null) {
                gate { connect(context, manualServerAddress, dataSourceType, userInitiated) }
            } else {
                onBluetoothPermissionDenied(context)
            }
            return
        }

        val current = _connectionStatus.value
        if (current !is ConnectionStatus.Disconnected && current !is ConnectionStatus.Error) return

        if (userInitiated) userSelectedType = dataSourceType
        lastDataSourceType = dataSourceType
        _activeSourceType.value = dataSourceType
        ControlsState.demoMode = dataSourceType == DataSourceType.DEMO
        lastServerAddress = manualServerAddress

        _connectionStatus.value = ConnectionStatus.Connecting
        // The session outlives the Activity (rebuilt on a dark-mode, language or font change). Convert before the
        // launch: the coroutine keeps every variable its block mentions, so converting inside it would pin the Activity.
        val context = context.applicationContext
        connectionJob = viewModelScope.launch(Dispatchers.IO) {
            val vehicleName = "tesla" // TODO: make configurable via UI
            val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
            val carModel = getCarModel(context)
            _carModel.value = carModel
            val configFile = when {
                carModel == CarModel.TESLA_JUNIPER -> "config_juniper.json"
                else -> "config_dashkit.json"
            }
            val profile = VehicleProfileLoader.loadProfile(context, vehicleName, configFile)
            val bridge = VehicleBridge()
            val ds = when (dataSourceType) {
                DataSourceType.DASHKIT -> {
                    val manager = DashKitBleManager(context)
                    _bleManager.value = manager
                    launch { syncRegenBindings(manager) }
                    launch {
                        var bleStarted = false
                        manager.connectionState.collect { st ->
                            if (_bleManager.value !== manager) return@collect
                            if (st !is ConnectionStatus.Disconnected) {
                                bleStarted = true
                            } else if (!bleStarted) {
                                return@collect
                            }
                            if (st !is ConnectionStatus.Connected) {
                                ControlsState.regenLimit = VehicleControl.REGEN_LIMIT_DEFAULT
                                ControlsState.regenLimitSelectable = false
                                FirmwareFeatures.regenSetOpcode = null
                                ControlsState.carInGear = false
                            }
                            if (st !is ConnectionStatus.Connected && _connectionStatus.value != st) {
                                _connectionStatus.value = st
                            }
                        }
                    }
                    val decoder = CanFrameDecoder(bridge, profile)
                    DashKitDataSource(manager, decoder)
                }
                DataSourceType.WEBSOCKET -> WebsocketDataSource()
                else -> DemoDataSource()
            }

            _dataSource.value = ds
            // One upstream for every reader below: each collection of incomingMessages runs its own throttle.
            val messages = ds.incomingMessages.conflate().shareIn(this, SharingStarted.WhileSubscribed(), replay = 1)

            launch {
                messages
                    .map { it.vin }
                    .filter { it.isNotEmpty() }
                    .distinctUntilChanged()
                    .collect { if (_dataSource.value === ds) _vehicleVin.value = it }
            }

            // Taps are acted on only from a DashKit, as on iOS.
            if (dataSourceType == DataSourceType.DASHKIT) {
                launch { watchHomeAssistantTaps(context.applicationContext, ds, messages) }
            }

            _displaySettings.value = DisplaySettings(
                showPhoneBattery = prefs.getBoolean(PREF_SHOW_PHONE_BATTERY, DEFAULT_SHOW_PHONE_BATTERY),
                showCarBattery = prefs.getBoolean(PREF_SHOW_CAR_BATTERY, DEFAULT_SHOW_CAR_BATTERY),
                showOdometer = prefs.getBoolean(PREF_SHOW_ODOMETER, DEFAULT_SHOW_ODOMETER),
                useImperial = prefs.getBoolean(PREF_USE_IMPERIAL, DEFAULT_USE_IMPERIAL),
                darkMode = prefs.getBoolean(PREF_DARK_MODE, DEFAULT_DARK_MODE),
                alwaysOnBlindSpotMonitor = prefs.getBoolean(PREF_ALWAYS_ON_BLIND_SPOT_MONITOR, DEFAULT_ALWAYS_ON_BLIND_SPOT_MONITOR),
                renderQuality = prefs.getInt(PREF_RENDER_QUALITY, DEFAULT_RENDER_QUALITY),
                darkModeBackgroundGray = prefs.getInt(PREF_DARK_MODE_BACKGROUND_GRAY, DEFAULT_DARK_MODE_BACKGROUND_GRAY),
            )

            val kickdown = combine(_sportKickdownAutomation, _sportKickdownPercent) { enabled, percent ->
                KickdownSettings(enabled, percent)
            }
            val combined = combine(
                messages,
                phoneBatteryFlow(context),
                _displaySettings,
                _speedCameraDistance,
                kickdown
            ) { carState, battery, settings, camDist, kickdownSettings ->
                val converted = if (settings.useImperial) carState.toImperial() else carState
                DashState(
                    carState = converted,
                    phoneBattery = battery,
                    currentTime = System.currentTimeMillis(),
                    displaySettings = settings,
                    speedCameraDistance = camDist,
                    dataSourceType = dataSourceType,
                    kickdownSettings = kickdownSettings
                )
            }
            _dashState.value = combined.cacheForConnection(
                scope = this,
                initial = DashState(displaySettings = _displaySettings.value, dataSourceType = dataSourceType,
                    kickdownSettings = KickdownSettings(_sportKickdownAutomation.value, _sportKickdownPercent.value))
            )

            launch(Dispatchers.IO) { ds.connect(manualServerAddress) }
            var lastGear: Float? = null
            messages.collect {
                // The firmware drops the regen limit when the car shifts into P
                // (DI_gear 1), so the app shows the car default from then on.
                if (_dataSource.value === ds && it.gear == 1f && lastGear != 1f) {
                    ControlsState.regenLimit = VehicleControl.REGEN_LIMIT_DEFAULT
                }
                lastGear = it.gear
                // Other values (0 invalid, 7 not available) keep the last state.
                if (_dataSource.value === ds && it.gear >= 1f && it.gear <= 4f) {
                    ControlsState.carInGear = it.gear != 1f
                }
                if (_dataSource.value !== ds ||
                    _connectionStatus.value == ConnectionStatus.Connected ||
                    (dataSourceType == DataSourceType.DASHKIT &&
                        _bleManager.value?.connectionState?.value != ConnectionStatus.Connected)
                ) {
                    return@collect
                }
                _connectionStatus.value = ConnectionStatus.Connected

                // The firmware also persists the bindings in NVS, but re-sync every
                // finger count on each connect so its state matches the app exactly
                // (e.g. after a DashKit reboot or an edit made while disconnected).
                // The GATT services are discovered by the time the first CAN frame
                // arrives above.
                _bleManager.value?.let { mgr ->
                    val actions = getFingerActions(context)
                    _fingerActions.value = actions
                    for (fingers in 3..5) {
                        if (actions[fingers] == REGEN_LIMIT_CYCLE_CONTROL_ID) continue
                        val actionValue = controlById(actions[fingers])?.gestureValue
                            ?: VehicleControl.GESTURE_ACTION_NONE
                        VehicleControl.sendFingerAction(mgr, fingers, actionValue)
                    }

                    // Re-sync the wiper-off automation flag for the same reason.
                    val wiperOff = getWiperOffAutomation(context)
                    _wiperOffAutomation.value = wiperOff
                    VehicleControl.sendWiperOff(mgr, wiperOff)
                    val signalOff = getSignalOffAutomation(context)
                    _signalOffAutomation.value = signalOff
                    VehicleControl.sendSignalOff(mgr, signalOff)
                    val touchAutoHighBeam = getTouchAutoHighBeamAutomation(context)
                    _touchAutoHighBeamAutomation.value = touchAutoHighBeam
                    VehicleControl.sendTouchAutoHighBeamEnable(mgr, touchAutoHighBeam)

                    // Re-sync the climate-keep automation the same way.
                    val climateKeep = getClimateKeepAutomation(context)
                    _climateKeepAutomation.value = climateKeep
                    VehicleControl.sendClimateKeep(mgr, climateKeep)
                    val climateKeepMin = getClimateKeepMinutes(context)
                    _climateKeepMinutes.value = climateKeepMin
                    VehicleControl.sendClimateKeepDuration(mgr, climateKeepMin)

                    val sportKickdown = getSportKickdownAutomation(context)
                    _sportKickdownAutomation.value = sportKickdown
                    VehicleControl.sendSportKickdown(mgr, sportKickdown)
                    val sportKickdownPct = getSportKickdownPercent(context)
                    _sportKickdownPercent.value = sportKickdownPct
                    VehicleControl.sendSportKickdownThreshold(mgr, sportKickdownPct)

                    val acSwing = getAcSwing(context)
                    _acSwing.value = acSwing
                    pushAcSwing(mgr, acSwing)
                    // The regen limit is not resent on purpose: a stale limit
                    // must never be applied again automatically.
                }
            }
        }
    }

    fun updateDisplaySettings(settings: DisplaySettings) {
        _displaySettings.value = settings
    }

    // MainActivity.onCreate calls this on every rebuild; this ViewModel outlives the Activity, so bind once.
    private var speedCameraBound = false

    fun bindSpeedCamera(flow: StateFlow<Pair<*, Int>?>) {
        if (speedCameraBound) return
        speedCameraBound = true
        viewModelScope.launch {
            flow.collect { _speedCameraDistance.value = it?.second ?: -1 }
        }
    }

    private fun teardownConnection() {
        connectionJob?.cancel()
        connectionJob = null
        _dataSource.value?.disconnect()
        _dataSource.value = null
        _bleManager.value?.disconnect()
        _bleManager.value = null
        ControlsState.regenLimit = VehicleControl.REGEN_LIMIT_DEFAULT
        ControlsState.regenLimitSelectable = false
        FirmwareFeatures.regenSetOpcode = null
        ControlsState.carInGear = false
        ControlsState.demoMode = false
        _activeSourceType.value = null
        _dashState.value = null
        _vehicleVin.value = null
        _hasAutoNavigatedToDashboard.value = false
    }

    /** The permission request was refused: say so and offer Settings,
     * instead of leaving the tap without any response. */
    fun onBluetoothPermissionDenied(context: Context) {
        val current = _connectionStatus.value
        if (current !is ConnectionStatus.Disconnected && current !is ConnectionStatus.Error) return
        _connectionStatus.value = ConnectionStatus.Error(
            context.getString(R.string.ble_missing_permission), BleIssue.PERMISSION_DENIED
        )
    }

    /** Connect button on the DashKit tab. Drops the remnants of a failed or
     * dropped session (an error, or the pairing-window drop) first. */
    fun connectDashKit(context: Context) {
        val current = _connectionStatus.value
        if (current !is ConnectionStatus.Disconnected && current !is ConnectionStatus.Error) return
        if (_bleManager.value != null) teardownConnection()
        connect(context, "", DataSourceType.DASHKIT, userInitiated = true)
    }

    fun disconnect(context: Context) {
        val wasConnecting = _connectionStatus.value is ConnectionStatus.Connecting
        teardownConnection()
        _connectionStatus.value = if (wasConnecting) {
            ConnectionStatus.Error(context.getString(R.string.connection_discovery_cancelled))
        } else {
            ConnectionStatus.Disconnected
        }
    }

    fun onAppForegrounded(context: Context, hasBlePermission: Boolean) {
        // Restart the keepalive before the firmware's timeout evicts a
        // surviving link.
        _bleManager.value?.onAppForegrounded()

        // First onStart after a cold launch (or while the permission dialog is
        // up): startup discovery is still deciding the route — let it finish.
        if (_startupTarget.value.route == StartupRoute.LOADING) return

        val type = lastDataSourceType
        if (type != null && (type == DataSourceType.DASHKIT || type == userSelectedType)) {
            if (type == DataSourceType.DASHKIT) {
                // The BLE link survives backgrounding. If it is still up (or
                // the manager is already connecting/auto-reconnecting), keep
                // it: a teardown + rescan here would drop a healthy link, and
                // rescanning on every foreground burns through Android's
                // 5-scans-per-30s budget, after which scans silently return
                // nothing and the app hangs in "Connecting…".
                val bleState = _bleManager.value?.connectionState?.value
                if (bleState == ConnectionStatus.Connected ||
                    bleState == ConnectionStatus.Connecting
                ) {
                    return
                }
            }
            // A dead DashKit session, or a source the user picked by hand:
            // restore it directly instead of re-running discovery.
            reconnect(context, type)
            return
        }

        if (!hasBlePermission) {
            // Can't scan for DashKit; just restore whatever ran before.
            if (type != null) reconnect(context, type)
            return
        }

        // No DashKit session and no explicit user choice — the app may have
        // been opened away from the car, so decide the route again exactly
        // like a fresh launch: auto-connect a bonded DashKit, onboard an
        // unbonded one, otherwise fall back to the default source.
        teardownConnection()
        _connectionStatus.value = ConnectionStatus.Disconnected
        startupDiscoveryStarted = false
        _startupTarget.value = StartupTarget(StartupRoute.LOADING, discoveryGeneration)
        runStartupDiscovery(context, hasBlePermission)
    }

    fun onAppBackgrounded() {
        _bleManager.value?.onAppBackgrounded()
    }

    private fun reconnect(context: Context, type: String) {
        val address = lastServerAddress
        teardownConnection()
        _connectionStatus.value = ConnectionStatus.Disconnected
        connect(context, address, type)
    }

    companion object {
        private const val DASHKIT_DEVICE_NAME = "DashKit"
        private const val STARTUP_SCAN_TIMEOUT_MS = 3000L
    }
}
