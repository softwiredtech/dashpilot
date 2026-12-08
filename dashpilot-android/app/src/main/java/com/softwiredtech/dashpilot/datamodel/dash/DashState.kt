package com.softwiredtech.dashpilot.datamodel.dash

/** Local saved configuration, not confirmation that the firmware has applied it. */
data class KickdownSettings(val enabled: Boolean = false, val thresholdPercent: Int = 80)

data class DashState(
    val carState: CarState = CarState(),
    val phoneBattery: Int = -1,
    val currentTime: Long = 0L,
    val displaySettings: DisplaySettings = DisplaySettings(),
    val speedCameraDistance: Int = -1,
    val dataSourceType: String = "",
    val kickdownSettings: KickdownSettings = KickdownSettings()
)
