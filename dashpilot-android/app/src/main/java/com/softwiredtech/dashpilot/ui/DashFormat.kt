package com.softwiredtech.dashpilot.ui

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

// Locale-aware text for live car values, so decimal separators follow the
// phone's region. "—" stands for a value that wasn't received.
internal const val MISSING_VALUE = "—"

internal fun formatNumber(value: Float, fractionDigits: Int): String =
    NumberFormat.getNumberInstance(Locale.getDefault()).apply {
        minimumFractionDigits = fractionDigits
        maximumFractionDigits = fractionDigits
    }.format(value.toDouble())

internal fun formatEnergy(kilowattHours: Float): String = "${formatNumber(kilowattHours, 1)} kWh"

internal fun formatPower(kilowatts: Float, fractionDigits: Int = 1): String =
    "${formatNumber(kilowatts, fractionDigits)} kW"

// fraction is 0..1.
internal fun formatPercent(fraction: Float): String =
    NumberFormat.getPercentInstance(Locale.getDefault()).format(fraction.toDouble())

// Whole degrees with the unit. Climate setpoints step in half degrees
// Celsius, so halfDegrees keeps a 21.5 °C setpoint from showing as 22.
internal fun formatTemperature(value: Float, imperial: Boolean, halfDegrees: Boolean = false): String {
    val unit = if (imperial) "°F" else "°C"
    if (halfDegrees && !imperial) {
        val halves = (value * 2).roundToInt()
        val number = NumberFormat.getNumberInstance(Locale.getDefault()).apply {
            maximumFractionDigits = 1
        }.format(halves / 2.0)
        return "$number$unit"
    }
    // roundToInt avoids a "-0" for readings just below zero.
    return "${NumberFormat.getIntegerInstance(Locale.getDefault()).format(value.roundToInt())}$unit"
}

// Pack power is positive while the pack discharges (driving) and negative
// while it takes energy in (charging or regen). Returns the amount and
// whether energy flows in, or null for no flow.
internal fun packPowerFlow(kilowatts: Float): Pair<String, Boolean?> {
    val amount = formatPower(abs(kilowatts))
    if (abs(kilowatts) < 0.05f) return amount to null
    return amount to (kilowatts < 0f)
}

// The pack temperature for display; 0 °C is a real reading, so only a
// missing signal shows as "—".
internal fun packTempText(value: Float, available: Boolean, imperial: Boolean): String =
    if (available) formatTemperature(value, imperial) else MISSING_VALUE
