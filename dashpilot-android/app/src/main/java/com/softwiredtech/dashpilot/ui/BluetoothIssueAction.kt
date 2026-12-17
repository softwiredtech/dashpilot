package com.softwiredtech.dashpilot.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.BleIssue
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.ui.theme.AccentColor

/**
 * Action next to a DashKit error the person can fix, so the error is not a
 * dead end: the app's settings for a denied Nearby devices permission, the
 * system dialog for Bluetooth that is off. Shows nothing for other errors.
 * [onBluetoothEnabled] runs once Bluetooth was turned on from here.
 */
// Bluetooth off is only reported after the permission check, and a refused
// dialog falls back to the settings screen.
@SuppressLint("MissingPermission")
@Composable
fun BluetoothIssueAction(
    status: ConnectionStatus,
    color: Color = AccentColor,
    onBluetoothEnabled: () -> Unit = {},
) {
    val context = LocalContext.current
    val enableLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) onBluetoothEnabled()
    }
    when ((status as? ConnectionStatus.Error)?.issue) {
        BleIssue.PERMISSION_DENIED -> TextButton(onClick = {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", context.packageName, null))
            )
        }) {
            Text(stringResource(R.string.ble_open_settings), color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        BleIssue.BLUETOOTH_OFF -> TextButton(onClick = {
            try {
                enableLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            } catch (_: Exception) {
                // No permission for the dialog, or no handler: open the
                // Bluetooth settings instead.
                context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            }
        }) {
            Text(stringResource(R.string.ble_turn_on_bluetooth), color = color, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        BleIssue.PAIRING_REJECTED, null -> Unit
    }
}
