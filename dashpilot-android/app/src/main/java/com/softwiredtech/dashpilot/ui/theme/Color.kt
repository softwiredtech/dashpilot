package com.softwiredtech.dashpilot.ui.theme

import androidx.compose.ui.graphics.Color

val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)

val AccentColor = Color(0xFF5CBD68)
// Text and icons on an AccentColor fill. White on the accent is only 2.4:1;
// this near-black is 8.3:1.
val OnAccentColor = Color(0xFF0D0D0D)

// Phase 4 Tesla pair/status cyan (pairing window + staged tile). The in-app motif
// for a state the physical DashKit LED (buried in the car trim) can't show.
val TeslaCyan = Color(0xFF4FD1FF)

object DarkColors {
    val Background = Color(0xFF0D0D0D)
    val Surface = Color(0xFF1A1A1A)
    val SurfaceSelected = Color(0xFF2A2A2A)
    val Border = Color(0xFF333333)
    val Disabled = Color(0xFF555555)
    val TextSubtle = Color(0xFF666666)
    val TextMuted = Color(0xFF888888)
    // For text on raised fills (Border/SurfaceSelected), where TextMuted is
    // under 4.5:1. #AAAAAA is 5.4:1 on Border.
    val TextSecondary = Color(0xFFAAAAAA)
    val ContentDisabled = Color(0xFFAAAAAA)
    val Error = Color(0xFFFF5252)
}

object OnboardingColors {
    val Accent = Color(0xFF22C55E)
    val BgBase = Color(0xFF000000)
    val Surface = Color.White.copy(alpha = 0.08f)
    val TextPrimary = Color.White
    val TextSecondary = Color.White.copy(alpha = 0.55f)
    val TextMuted = Color.White.copy(alpha = 0.45f)
    val StepInactive = Color.White.copy(alpha = 0.18f)
    val LedDim = Color(0xFF1F3A1F)
}