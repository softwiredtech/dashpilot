package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.CanBusLog
import com.softwiredtech.dashpilot.datasource.CanBusMessageFilter
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.delay
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle

@Composable
internal fun CanBusLogView(log: CanBusLog) {
    var paused by remember(log) { mutableStateOf(false) }
    var changesOnly by remember(log) { mutableStateOf(false) }
    var messageQuery by remember(log) { mutableStateOf("") }
    var snapshot by remember(log) { mutableStateOf(log.capture()) }
    val filter = remember(messageQuery, snapshot.messageNames) { CanBusMessageFilter(messageQuery, snapshot.messageNames) }
    val entries = (if (changesOnly) snapshot.changes else snapshot.all).filter(filter::matches)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(log, paused, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (!paused) {
                snapshot = log.capture()
                delay(200)
            }
        }
    }
    Text(stringResource(R.string.can_bus_log_hint), color = DarkColors.TextMuted, fontSize = 13.sp)
    OutlinedTextField(value = messageQuery, onValueChange = { messageQuery = it }, singleLine = true,
        label = { Text(stringResource(R.string.can_bus_message_filter)) },
        placeholder = { Text(stringResource(R.string.can_bus_filter_hint)) },
        trailingIcon = {
            if (messageQuery.isNotEmpty()) TextButton(onClick = { messageQuery = "" }) {
                Text(stringResource(R.string.can_bus_clear_filter))
            }
        }, modifier = Modifier.fillMaxWidth())
    Row(Modifier.fillMaxWidth().toggleable(value = changesOnly, role = Role.Switch,
        onValueChange = { changesOnly = it }), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.can_bus_changes_only), color = DarkColors.ContentDisabled,
            modifier = Modifier.weight(1f))
        Switch(checked = changesOnly, onCheckedChange = null)
    }
    Row {
        TextButton(onClick = { paused = !paused }) {
            Text(stringResource(if (paused) R.string.can_bus_resume else R.string.can_bus_pause))
        }
        TextButton(onClick = { log.clear(); snapshot = log.capture() }) { Text(stringResource(R.string.can_bus_clear)) }
    }
    Box(Modifier.fillMaxWidth().height(320.dp).background(DarkColors.Surface)
        .horizontalScroll(rememberScrollState()).padding(12.dp)) {
        val columns = maxOf(66, 30 + (entries.maxOfOrNull { it.byteCount } ?: 0) * 3)
        Column(Modifier.width((columns * 8).dp)) {
            Text(stringResource(R.string.can_bus_columns), color = DarkColors.TextMuted,
                fontFamily = FontFamily.Monospace, fontSize = 12.sp)
            if (entries.isEmpty()) {
                Text(stringResource(if (messageQuery.isBlank()) R.string.can_bus_empty else R.string.can_bus_no_matches), color = DarkColors.TextMuted,
                    modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    items(entries, key = { it.id }) { entry ->
                        Text(entry.line(), color = DarkColors.ContentDisabled, fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp, softWrap = false, modifier = Modifier.padding(vertical = 3.dp))
                    }
                }
            }
        }
    }
}
