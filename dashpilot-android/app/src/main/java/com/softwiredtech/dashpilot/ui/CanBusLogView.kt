package com.softwiredtech.dashpilot.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.datasource.*
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun CanBusDeveloperEntry(manager: DashKitBleManager?) {
    if (manager == null) return
    val status by manager.connectionState.collectAsState()
    var open by remember(manager) { mutableStateOf(false) }
    LaunchedEffect(status) { if (status != ConnectionStatus.Connected) open = false }
    if (status != ConnectionStatus.Connected) return
    TextButton(onClick = { open = true }) { Text(stringResource(R.string.can_bus_inspector)) }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(Modifier.fillMaxSize().background(DarkColors.Background).systemBarsPadding()
            .verticalScroll(rememberScrollState()).padding(16.dp)) {
            TextButton(onClick = { open = false }) { Text(stringResource(R.string.can_bus_close)) }
            CanBusLogView(manager.canBusLog)
        }
    }
}

@Composable
private fun CanBusLogView(log: CanBusLog) {
    var clearRevision by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    var changesOnly by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var bus by remember { mutableStateOf("0") }
    var address by remember { mutableStateOf("") }
    var extra by remember { mutableStateOf(emptySet<CanBusId>()) }
    var failed by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var catalog by remember { mutableStateOf(CanBusMessageCatalog()) }
    var snapshot by remember { mutableStateOf(CanBusLogSnapshot()) }
    var lines by remember { mutableStateOf(emptyList<Pair<Long, String>>()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val matches = remember(catalog, query) { catalog.search(query) }
    val choices = remember(catalog, matches) { catalog.messages.filter { it.key in matches } }

    fun select(value: Set<CanBusId>) {
        failed = !log.subscribe(value)
        if (!failed) extra = value
    }

    DisposableEffect(log) { onDispose { log.stop() } }
    LaunchedEffect(log, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            catalog = log.start()
            if (extra.isNotEmpty()) log.subscribe(extra)
            try { awaitCancellation() } finally { log.stop() }
        }
    }
    LaunchedEffect(log, paused, lifecycle, clearRevision) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (!paused) {
                snapshot = withContext(Dispatchers.Default) { log.capture() }
                delay(200)
            }
        }
    }
    LaunchedEffect(snapshot, query, changesOnly, catalog) {
        lines = withContext(Dispatchers.Default) { snapshot.lines(query, changesOnly, catalog) }
    }

    Text(stringResource(R.string.can_bus_log_hint), color = DarkColors.TextMuted, fontSize = 13.sp)
    Text(stringResource(R.string.can_bus_subscription_hint), color = DarkColors.TextMuted, fontSize = 13.sp)
    OutlinedTextField(query, { query = it }, singleLine = true,
        label = { Text(stringResource(R.string.can_bus_message_filter)) }, modifier = Modifier.fillMaxWidth())
    TextButton(onClick = { menu = !menu }) { Text(stringResource(R.string.can_bus_select)) }
    if (menu) LazyColumn(Modifier.fillMaxWidth().height(180.dp).background(DarkColors.Surface)) {
        items(choices, key = { it.key }) { message ->
            TextButton(onClick = {
                select(if (message.key in extra) extra - message.key else extra + message.key)
            }) { Text("${if (message.key in extra) "✓ " else ""}${message.key.label} ${message.name}") }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(bus, { bus = it }, singleLine = true, label = { Text("Bus") }, modifier = Modifier.width(80.dp))
        OutlinedTextField(address, { address = it }, singleLine = true, label = { Text("CAN ID") }, modifier = Modifier.weight(1f))
        TextButton(onClick = {
            val id = canBusAddress(address)
            val source = bus.toIntOrNull()
            if (id == null || source == null || source !in 0..3) failed = true
            else select(extra + CanBusId(source, id))
        }) { Text(stringResource(R.string.can_bus_add)) }
    }
    extra.forEach { id ->
        TextButton(onClick = { select(extra - id) }) { Text("${id.label} ×") }
    }
    if (failed) Text(stringResource(R.string.can_bus_filter_failed), color = DarkColors.Error)
    Row {
        Checkbox(checked = changesOnly, onCheckedChange = { changesOnly = it })
        Text(stringResource(R.string.can_bus_changes_only), color = DarkColors.ContentDisabled)
    }
    Row {
        TextButton(onClick = { paused = !paused }) {
            Text(stringResource(if (paused) R.string.can_bus_resume else R.string.can_bus_pause))
        }
        TextButton(onClick = {
            log.clear()
            snapshot = log.capture()
            clearRevision++
        }) { Text(stringResource(R.string.can_bus_clear)) }
    }
    Box(Modifier.fillMaxWidth().height(320.dp).background(DarkColors.Surface)
        .horizontalScroll(rememberScrollState()).padding(12.dp)) {
        Column(Modifier.width(maxOf(620, lines.maxOfOrNull { it.second.length * 8 } ?: 620).dp)) {
            Text(stringResource(R.string.can_bus_columns), color = DarkColors.TextMuted, fontFamily = FontFamily.Monospace)
            if (lines.isEmpty()) Text(stringResource(R.string.can_bus_empty), color = DarkColors.TextMuted)
            LazyColumn {
                items(lines, key = { it.first }) { (_, line) ->
                    Text(line, color = DarkColors.ContentDisabled, fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp, softWrap = false, modifier = Modifier.padding(vertical = 3.dp))
                }
            }
        }
    }
}
