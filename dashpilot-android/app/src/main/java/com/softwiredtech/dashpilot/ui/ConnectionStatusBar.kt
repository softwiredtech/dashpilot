package com.softwiredtech.dashpilot.ui

import com.softwiredtech.dashpilot.datasource.BleIssue
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.ConnectionStatus
import com.softwiredtech.dashpilot.datasource.DataSourceType
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors

/**
 * Home screen header: the DashKit puck logo whose status LED shows the
 * connection (green when connected, an empty grey ring otherwise), next to the
 * source name and status. When nothing is connected, a tap retries DashKit,
 * the only source a regular user has. Switching sources lives in
 * Settings › Developer ([DebugDataSourceMenu]).
 */
@Composable
fun ConnectionStatusBar(
    connectionStatus: ConnectionStatus,
    activeSourceType: String?,
    onConnectDashKit: () -> Unit,
    modifier: Modifier = Modifier
) {
    val idle = connectionStatus is ConnectionStatus.Disconnected ||
            connectionStatus is ConnectionStatus.Error
    val sourceName = when (activeSourceType) {
        DataSourceType.WEBSOCKET -> "WebSocket"
        DataSourceType.DEMO -> "Demo"
        else -> "DashKit"
    }
    val statusText = when (connectionStatus) {
        is ConnectionStatus.Connected -> stringResource(R.string.connection_status_connected)
        is ConnectionStatus.Connecting -> stringResource(R.string.connection_status_connecting)
        is ConnectionStatus.Disconnected -> stringResource(R.string.connection_status_not_connected)
        is ConnectionStatus.Error -> when (connectionStatus.issue) {
            BleIssue.PERMISSION_DENIED -> stringResource(R.string.connection_status_bluetooth_denied)
            BleIssue.BLUETOOTH_OFF -> stringResource(R.string.connection_status_bluetooth_off)
            else -> stringResource(R.string.connection_status_failed)
        }
    }
    // Denied or switched-off Bluetooth needs its own fix, not another connect attempt.
    val bluetoothIssue = (connectionStatus as? ConnectionStatus.Error)?.issue
        .let { it == BleIssue.PERMISSION_DENIED || it == BleIssue.BLUETOOTH_OFF }

    Row(
        modifier = modifier
            .fillMaxWidth()
            // A minimum, not a fixed height: with a larger system font the two
            // lines need more, and a fixed height clipped the status line.
            .heightIn(min = 40.dp)
            .clickable(enabled = idle && !bluetoothIssue, onClick = onConnectDashKit),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        DashKitLogo(connected = connectionStatus is ConnectionStatus.Connected)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = sourceName,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = statusText,
                color = if (connectionStatus is ConnectionStatus.Error) DarkColors.Error else DarkColors.TextMuted,
                fontSize = 12.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (bluetoothIssue) {
            BluetoothIssueAction(connectionStatus, onBluetoothEnabled = onConnectDashKit)
        }
    }
}

/** Small version of the onboarding [onboarding.DevicePuck]: a dark puck with its status LED. */
@Composable
private fun DashKitLogo(connected: Boolean) {
    Canvas(modifier = Modifier.size(36.dp)) {
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.linearGradient(
                colors = listOf(Color(0xFF2E2E2E), Color(0xFF141414)),
                start = Offset.Zero,
                end = Offset(size.width, size.height)
            ),
            radius = r
        )
        drawCircle(Color.White.copy(alpha = 0.12f), radius = r - 0.5.dp.toPx(), style = Stroke(1.dp.toPx()))
        val led = Offset(center.x + 7.dp.toPx(), center.y - 5.dp.toPx())
        if (connected) {
            drawCircle(AccentColor.copy(alpha = 0.35f), radius = 5.dp.toPx(), center = led)
            drawCircle(AccentColor, radius = 3.dp.toPx(), center = led)
        } else {
            drawCircle(DarkColors.Disabled, radius = 3.dp.toPx() - 0.75.dp.toPx(), center = led, style = Stroke(1.5.dp.toPx()))
        }
    }
}
