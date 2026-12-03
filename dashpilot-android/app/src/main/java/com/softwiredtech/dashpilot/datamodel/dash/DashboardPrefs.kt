package com.softwiredtech.dashpilot.datamodel.dash

import android.content.Context
import androidx.core.content.edit

const val DASH_PREFS_NAME = "dash_prefs"
const val PREF_SELECTED_DASHBOARD_ID = "selected_dashboard_id"
const val PREF_AUTO_START_DRIVE = "auto_start_drive"

const val PREF_DEV_RIVE_FILE_URI = "dev_rive_file_uri"
const val PREF_DEV_DASHBOARD_URL = "dev_dashboard_url"
const val PREF_DEV_URL_HINT_SHOWN = "dev_url_hint_shown"

const val PREF_DASH_APP_DATA_PREFIX = "dash_app_data."

// Display settings pref keys
const val PREF_SHOW_PHONE_BATTERY = "show_phone_battery"
const val PREF_SHOW_CAR_BATTERY = "show_car_battery"
const val PREF_SHOW_ODOMETER = "show_odometer"
const val PREF_USE_IMPERIAL = "use_imperial"
const val PREF_DARK_MODE = "dark_mode"
const val PREF_ALWAYS_ON_BLIND_SPOT_MONITOR = "always_on_blind_spot_monitor"
const val PREF_RENDER_QUALITY = "render_quality"
const val PREF_DARK_MODE_BACKGROUND_GRAY = "dark_mode_background_gray"
const val PREF_CAR_MODEL = "car_model"
// Legacy boolean Juniper toggle, migrated into PREF_CAR_MODEL.
private const val PREF_JUNIPER = "juniper"
const val PREF_ONBOARDING_COMPLETED = "onboarding_completed"
const val PREF_PINNED_CONTROL = "pinned_control"

// Automations
const val PREF_WIPER_OFF_AUTOMATION = "wiper_off_automation"
const val PREF_SIGNAL_OFF_AUTOMATION = "signal_off_automation"
const val PREF_TOUCH_AUTO_HIGH_BEAM_AUTOMATION = "auto_high_beam_hold_automation"
const val PREF_CLIMATE_KEEP_AUTOMATION = "climate_keep_automation"
const val PREF_CLIMATE_KEEP_MINUTES = "climate_keep_minutes"
const val PREF_SPORT_KICKDOWN_AUTOMATION = "sport_kickdown_automation"
const val PREF_SPORT_KICKDOWN_PERCENT = "sport_kickdown_percent"
const val PREF_AC_SWING_SIDE = "ac_swing_side"
const val PREF_AC_SWING_INTENSITY = "ac_swing_intensity"
// Map of finger count (3..5) -> control id, serialized as "3=glovebox;4=frunk".
const val PREF_FINGER_ACTIONS = "finger_actions"
// Legacy single three-finger binding, migrated into PREF_FINGER_ACTIONS.
const val PREF_THREE_FINGER_ACTION = "three_finger_action"
const val DEFAULT_WIPER_OFF_AUTOMATION = false
const val DEFAULT_CLIMATE_KEEP_AUTOMATION = false
const val DEFAULT_CLIMATE_KEEP_MINUTES = 5
const val DEFAULT_SPORT_KICKDOWN_AUTOMATION = false
const val DEFAULT_SPORT_KICKDOWN_PERCENT = 80

// Display settings defaults
const val DEFAULT_SHOW_PHONE_BATTERY = true
const val DEFAULT_SHOW_CAR_BATTERY = true
const val DEFAULT_SHOW_ODOMETER = true
const val DEFAULT_USE_IMPERIAL = false
const val DEFAULT_DARK_MODE = false
const val DEFAULT_ALWAYS_ON_BLIND_SPOT_MONITOR = true
const val DEFAULT_RENDER_QUALITY = 3
const val DEFAULT_DARK_MODE_BACKGROUND_GRAY = 0
const val DEFAULT_ONBOARDING_COMPLETED = false

private const val DEFAULT_DASHBOARD_ID = "vanilla"

fun getAutoStartDrive(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_AUTO_START_DRIVE, false)

fun setAutoStartDrive(context: Context, enabled: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE).edit {
        putBoolean(PREF_AUTO_START_DRIVE, enabled)
    }
}

fun defaultDashboard(): DashboardConfig {
    return dashboardById(DEFAULT_DASHBOARD_ID) ?: availableDashboards.first().withManifest()
}

fun dashboardById(id: String?): DashboardConfig? {
    val normalizedId = id?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return (availableDashboards + developerDashboards).firstOrNull { it.id == normalizedId }?.withManifest()
}

fun getSelectedDashboard(context: Context): DashboardConfig {
    val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
    val savedId = prefs.getString(PREF_SELECTED_DASHBOARD_ID, null)
    val dashboard = dashboardById(savedId) ?: defaultDashboard()
    val devUrlPref = when (dashboard.id) {
        DEV_RIVE_DASHBOARD_ID -> PREF_DEV_RIVE_FILE_URI
        DEV_URL_DASHBOARD_ID -> PREF_DEV_DASHBOARD_URL
        else -> return dashboard
    }
    val savedUrl = prefs.getString(devUrlPref, null)
    return if (savedUrl.isNullOrEmpty()) defaultDashboard() else dashboard.copy(url = savedUrl)
}

fun saveSelectedDashboard(context: Context, dashboard: DashboardConfig) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            putString(PREF_SELECTED_DASHBOARD_ID, dashboard.id)
        }
}

fun saveDevRiveFileUri(context: Context, uri: String) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            putString(PREF_DEV_RIVE_FILE_URI, uri)
        }
}

fun getDevDashboardUrl(context: Context): String =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(PREF_DEV_DASHBOARD_URL, null).orEmpty()

fun saveDevDashboardUrl(context: Context, url: String) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            putString(PREF_DEV_DASHBOARD_URL, url)
        }
}

fun isDevUrlHintShown(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_DEV_URL_HINT_SHOWN, false)

fun setDevUrlHintShown(context: Context) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_DEV_URL_HINT_SHOWN, true) }
}

fun isOnboardingCompleted(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_ONBOARDING_COMPLETED, DEFAULT_ONBOARDING_COMPLETED)

fun setOnboardingCompleted(context: Context, value: Boolean = true) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_ONBOARDING_COMPLETED, value) }
}

fun getPinnedControl(context: Context): String? =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(PREF_PINNED_CONTROL, null)

fun setPinnedControl(context: Context, id: String?) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            if (id.isNullOrBlank()) {
                remove(PREF_PINNED_CONTROL)
            } else {
                putString(PREF_PINNED_CONTROL, id)
            }
        }
}

/**
 * The car the DashKit is installed in. Selects the app's DBC/mapper and the
 * firmware release track. [id] is persisted: never renumber.
 */
enum class CarModel(val id: Int) {
    TESLA_LEGACY(0),
    TESLA_JUNIPER(1);

    companion object {
        fun fromId(id: Int): CarModel = entries.firstOrNull { it.id == id } ?: DEFAULT_CAR_MODEL
    }
}

val DEFAULT_CAR_MODEL = CarModel.TESLA_LEGACY

fun getCarModel(context: Context): CarModel {
    val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
    if (prefs.contains(PREF_CAR_MODEL)) {
        return CarModel.fromId(prefs.getInt(PREF_CAR_MODEL, DEFAULT_CAR_MODEL.id))
    }
    // Only an explicitly stored Juniper toggle carries over; an unset one is a new install.
    val model = when {
        !prefs.contains(PREF_JUNIPER) -> return DEFAULT_CAR_MODEL
        prefs.getBoolean(PREF_JUNIPER, false) -> CarModel.TESLA_JUNIPER
        else -> CarModel.TESLA_LEGACY
    }
    prefs.edit {
        putInt(PREF_CAR_MODEL, model.id)
        remove(PREF_JUNIPER)
    }
    return model
}

fun setCarModel(context: Context, model: CarModel) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putInt(PREF_CAR_MODEL, model.id) }
}

// With two devices on one DashKit, whether this one sends the commands.
const val PREF_DASHKIT_CONTROL = "dashkit_control"

fun getDashKitControl(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_DASHKIT_CONTROL, true)

fun setDashKitControl(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_DASHKIT_CONTROL, value) }
}

fun getWiperOffAutomation(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_WIPER_OFF_AUTOMATION, DEFAULT_WIPER_OFF_AUTOMATION)

fun setWiperOffAutomation(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_WIPER_OFF_AUTOMATION, value) }
}

fun getSignalOffAutomation(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_SIGNAL_OFF_AUTOMATION, false)

fun setSignalOffAutomation(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_SIGNAL_OFF_AUTOMATION, value) }
}

fun getTouchAutoHighBeamAutomation(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_TOUCH_AUTO_HIGH_BEAM_AUTOMATION, false)

fun setTouchAutoHighBeamAutomation(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_TOUCH_AUTO_HIGH_BEAM_AUTOMATION, value) }
}

fun getClimateKeepAutomation(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_CLIMATE_KEEP_AUTOMATION, DEFAULT_CLIMATE_KEEP_AUTOMATION)

fun setClimateKeepAutomation(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_CLIMATE_KEEP_AUTOMATION, value) }
}

fun getClimateKeepMinutes(context: Context): Int =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(PREF_CLIMATE_KEEP_MINUTES, DEFAULT_CLIMATE_KEEP_MINUTES)

fun setClimateKeepMinutes(context: Context, value: Int) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putInt(PREF_CLIMATE_KEEP_MINUTES, value) }
}

fun getSportKickdownAutomation(context: Context): Boolean =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getBoolean(PREF_SPORT_KICKDOWN_AUTOMATION, DEFAULT_SPORT_KICKDOWN_AUTOMATION)

fun setSportKickdownAutomation(context: Context, value: Boolean) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putBoolean(PREF_SPORT_KICKDOWN_AUTOMATION, value) }
}

fun getSportKickdownPercent(context: Context): Int =
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .getInt(PREF_SPORT_KICKDOWN_PERCENT, DEFAULT_SPORT_KICKDOWN_PERCENT)

fun setSportKickdownPercent(context: Context, value: Int) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit { putInt(PREF_SPORT_KICKDOWN_PERCENT, value) }
}

fun getAcSwing(context: Context): AcSwingSettings {
    val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
    val defaults = AcSwingSettings()
    return AcSwingSettings(
        side = prefs.getInt(PREF_AC_SWING_SIDE, defaults.side),
        intensity = prefs.getInt(PREF_AC_SWING_INTENSITY, defaults.intensity),
    )
}

fun setAcSwing(context: Context, value: AcSwingSettings) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE).edit {
        putInt(PREF_AC_SWING_SIDE, value.side)
        putInt(PREF_AC_SWING_INTENSITY, value.intensity)
    }
}

/**
 * Returns the bindings of finger count (3..5) -> control id. Performs a one-time
 * migration of the legacy single three-finger binding into the new map.
 */
fun getFingerActions(context: Context): Map<Int, String> {
    val prefs = context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
    val serialized = prefs.getString(PREF_FINGER_ACTIONS, null)
    if (serialized != null) {
        return parseFingerActions(serialized)
    }
    // Migrate the legacy single three-finger binding, if any.
    val legacy = prefs.getString(PREF_THREE_FINGER_ACTION, null)
    if (!legacy.isNullOrBlank()) {
        val migrated = mapOf(3 to legacy)
        setFingerActions(context, migrated)
        prefs.edit { remove(PREF_THREE_FINGER_ACTION) }
        return migrated
    }
    return emptyMap()
}

fun setFingerActions(context: Context, actions: Map<Int, String>) {
    context.getSharedPreferences(DASH_PREFS_NAME, Context.MODE_PRIVATE)
        .edit {
            if (actions.isEmpty()) {
                remove(PREF_FINGER_ACTIONS)
            } else {
                putString(PREF_FINGER_ACTIONS, serializeFingerActions(actions))
            }
        }
}

private fun serializeFingerActions(actions: Map<Int, String>): String =
    actions.entries
        .sortedBy { it.key }
        .joinToString(";") { "${it.key}=${it.value}" }

private fun parseFingerActions(serialized: String): Map<Int, String> =
    serialized.split(";")
        .mapNotNull { entry ->
            val parts = entry.split("=", limit = 2)
            val fingers = parts.getOrNull(0)?.toIntOrNull()
            val id = parts.getOrNull(1)?.takeIf { it.isNotBlank() }
            if (fingers != null && id != null) fingers to id else null
        }
        .toMap()
