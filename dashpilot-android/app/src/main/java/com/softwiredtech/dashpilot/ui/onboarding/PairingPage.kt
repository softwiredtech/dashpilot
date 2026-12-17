package com.softwiredtech.dashpilot.ui.onboarding

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bluetooth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DataSourceType
import com.softwiredtech.dashpilot.ui.BluetoothIssueAction
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import com.softwiredtech.dashpilot.ui.theme.OnboardingColors
import com.softwiredtech.dashpilot.viewmodel.ConnectionViewModel

@Composable
fun PairingPage(
    connectionVM: ConnectionViewModel,
    state: PairingState,
    onStateChanged: (PairingState) -> Unit,
    onAdvance: () -> Unit,
) {
    val context = LocalContext.current
    val connStatus by connectionVM.connectionStatus.collectAsState()
    val pair = {
        // Without the permission Android's dialog comes first, and a refusal
        // can leave the status unchanged; the page follows Connecting instead.
        if (hasBluetoothPermission(context)) onStateChanged(PairingState.Searching)
        connectionVM.connect(context, "", DataSourceType.DASHKIT)
    }

    LaunchedEffect(connStatus) {
        when (connStatus) {
            is ConnectionStatus.Connected ->
                if (state != PairingState.Paired) onStateChanged(PairingState.Paired)
            is ConnectionStatus.Error, ConnectionStatus.Disconnected ->
                if (state == PairingState.Searching) onStateChanged(PairingState.Idle)
            ConnectionStatus.Connecting ->
                if (state == PairingState.Idle) onStateChanged(PairingState.Searching)
        }
    }

    val (titleRes, subtitleRes, ctaRes) = when (state) {
        PairingState.Idle -> Triple(
            R.string.onboarding_pair_idle_title,
            // The tap below is the first Bluetooth use, so say why Android
            // is about to ask.
            if (hasBluetoothPermission(context)) R.string.onboarding_pair_idle_subtitle
            else R.string.onboarding_pair_idle_subtitle_permission,
            R.string.onboarding_pair_cta,
        )
        PairingState.Searching -> Triple(
            R.string.onboarding_pair_searching_title,
            R.string.onboarding_pair_searching_subtitle,
            R.string.onboarding_pair_searching_cta,
        )
        PairingState.Paired -> Triple(
            R.string.onboarding_pair_success_title,
            R.string.onboarding_pair_success_subtitle,
            R.string.onboarding_pair_success_cta,
        )
    }

    // The real cause of a failed attempt, with the fix when there is one.
    val error = connStatus as? ConnectionStatus.Error
    OnboardingPageScaffold(
        title = stringResource(titleRes),
        subtitle = stringResource(subtitleRes),
        hero = { DevicePuck(state = state, modifier = Modifier.size(220.dp)) },
        extra = if (state == PairingState.Idle && error != null) {
            {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = error.message,
                        color = DarkColors.Error,
                        fontSize = OnboardingTokens.Body,
                        textAlign = TextAlign.Center,
                    )
                    BluetoothIssueAction(error, color = OnboardingColors.Accent, onBluetoothEnabled = pair)
                }
            }
        } else null,
        cta = {
            PrimaryCta(
                label = stringResource(ctaRes),
                icon = if (state == PairingState.Idle) Icons.Outlined.Bluetooth else null,
                showSpinner = state == PairingState.Searching,
                enabled = state != PairingState.Searching,
                onClick = {
                    when (state) {
                        PairingState.Idle -> pair()
                        PairingState.Searching -> Unit
                        PairingState.Paired -> onAdvance()
                    }
                },
            )
        },
    )
}

private fun hasBluetoothPermission(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
    return ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
        PackageManager.PERMISSION_GRANTED
}
