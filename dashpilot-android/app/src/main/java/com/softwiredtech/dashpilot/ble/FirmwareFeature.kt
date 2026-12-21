package com.softwiredtech.dashpilot.ble

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.softwiredtech.dashpilot.ui.controls.ControlsState
import com.softwiredtech.dashpilot.util.SemVer

/**
 * An app feature that needs a minimum DashKit firmware. To guard a new
 * feature, add an entry with its first firmware version, then check
 * [FirmwareFeatures.support] before you show or send it.
 *
 * [minimumVersion] is the first firmware release with the feature. A
 * pre-release of that version (e.g. "0.3.3-rc9" for "0.3.3") also counts.
 */
enum class FirmwareFeature(val minimumVersion: String) {
    REGEN_LIMIT("0.3.3"),
}

/** Whether the connected DashKit firmware has a feature. */
sealed interface FeatureSupport {
    data object Supported : FeatureSupport

    /** The installed version is not known yet, e.g. right after connecting. */
    data object Unknown : FeatureSupport
    data object Incompatible : FeatureSupport

    /** The firmware is older than the feature's [minimum] version. */
    data class NeedsUpdate(val minimum: String) : FeatureSupport

    val isSupported: Boolean get() = this == Supported

    companion object {
        /** The support for [feature] on a DashKit that reports [installed]. */
        fun of(feature: FirmwareFeature, installed: String?): FeatureSupport {
            if (installed == null) return Unknown
            // SemVer.compare ignores pre-release tags, so "0.3.3-rc9" == "0.3.3".
            // Null means a version the app cannot parse, such as a developer
            // build. Those are newer than any release, so allow the feature.
            val order = SemVer.compare(installed, feature.minimumVersion) ?: return Supported
            return if (order >= 0) Supported else NeedsUpdate(feature.minimumVersion)
        }
    }
}

/**
 * The firmware version of the connected DashKit, for feature checks from
 * screens, view models and control actions. [DashKitFirmwareVersion] keeps
 * [installedVersion] current, and clears it when the link drops.
 */
object FirmwareFeatures {
    /** The version the DashKit reports, or null while unknown. */
    var installedVersion by mutableStateOf<String?>(null)

    // Development builds can share a version while using different opcodes.
    var regenSetOpcode by mutableStateOf<Int?>(null)

    fun support(feature: FirmwareFeature): FeatureSupport {
        if (ControlsState.demoMode) return FeatureSupport.Supported
        val version = FeatureSupport.of(feature, installedVersion)
        if (!version.isSupported || feature != FirmwareFeature.REGEN_LIMIT) return version
        return when (regenSetOpcode) {
            null -> FeatureSupport.Unknown
            VehicleControl.CMD_REGEN_LIMIT_SET -> FeatureSupport.Supported
            else -> FeatureSupport.Incompatible
        }
    }

    fun supports(feature: FirmwareFeature): Boolean = support(feature).isSupported
}
