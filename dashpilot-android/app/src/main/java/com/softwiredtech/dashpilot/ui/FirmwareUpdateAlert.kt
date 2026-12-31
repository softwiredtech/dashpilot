package com.softwiredtech.dashpilot.ui

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.ble.FirmwareUpdateManager
import com.softwiredtech.dashpilot.ble.OtaState
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DashKitBleManager
import kotlinx.coroutines.launch

@Composable
fun FirmwareUpdateAlert(
    bleManager: DashKitBleManager,
    updateManager: FirmwareUpdateManager,
    canShow: Boolean,
    onInstallStarted: () -> Unit
) {
    // Outlives the dialog and the screens, so the download survives navigation.
    val scope = rememberCoroutineScope()
    val connectionState by bleManager.connectionState.collectAsState()
    val connected = connectionState == ConnectionStatus.Connected
    val check by updateManager.check.collectAsState()
    val otaState by updateManager.otaState.collectAsState()
    val downloadProgress by updateManager.downloadProgress.collectAsState()
    val installedVersion by updateManager.installedVersion.collectAsState()
    val localFirmware by updateManager.localFirmware.collectAsState()
    var dismissedVersion by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(connected) {
        if (connected) {
            updateManager.start()
            updateManager.checkForUpdate()
        }
    }

    val manifest = (check as? FirmwareUpdateManager.Check.Available)?.manifest ?: return
    val idle = otaState is OtaState.Idle && downloadProgress == null
    if (!canShow || !connected || !idle || localFirmware ||
        installedVersion == null || dismissedVersion == manifest.version
    ) return

    AlertDialog(
        onDismissRequest = { dismissedVersion = manifest.version },
        title = { Text(stringResource(R.string.fw_alert_title)) },
        text = { Text(stringResource(R.string.settings_firmware_available, manifest.version)) },
        confirmButton = {
            TextButton(onClick = {
                dismissedVersion = manifest.version
                scope.launch { updateManager.install(manifest) }
                onInstallStarted()
            }) {
                Text(stringResource(R.string.settings_firmware_install))
            }
        },
        dismissButton = {
            TextButton(onClick = { dismissedVersion = manifest.version }) {
                Text(stringResource(R.string.fw_alert_later))
            }
        }
    )
}
