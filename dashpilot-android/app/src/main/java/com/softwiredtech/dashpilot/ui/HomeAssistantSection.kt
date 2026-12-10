package com.softwiredtech.dashpilot.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.softwiredtech.dashpilot.R
import com.softwiredtech.dashpilot.api.HomeAssistantWebhooks
import com.softwiredtech.dashpilot.ui.theme.AccentColor
import com.softwiredtech.dashpilot.ui.theme.DarkColors
import kotlinx.coroutines.launch

/** Commands > Controls: Home Assistant webhooks. */
@Composable
internal fun HomeAssistantSection(
    hooks: List<HomeAssistantWebhooks.Hook>,
    onAdd: (label: String, url: String) -> Boolean,
    onUpdate: (hookId: String, label: String, url: String) -> Boolean,
    onDelete: (hookId: String) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var adding by rememberSaveable { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (expanded) 180f else 0f, label = "haChevron")
    val expansionState = stringResource(
        if (expanded) R.string.commands_category_expanded else R.string.commands_category_collapsed
    )
    val toggleLabel = stringResource(
        if (expanded) R.string.commands_category_collapse else R.string.commands_category_expand
    )

    Column {
        Row(
            modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)
                .clip(RoundedCornerShape(16.dp)).background(DarkColors.Surface)
                .semantics(mergeDescendants = true) { stateDescription = expansionState }
                .clickable(role = Role.Button, onClickLabel = toggleLabel) { expanded = !expanded }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Rounded.Home, contentDescription = null, tint = AccentColor, modifier = Modifier.size(24.dp))
            Text(
                stringResource(R.string.commands_ha_title), color = Color.White, fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
            )
            Text(hooks.size.toString(), color = DarkColors.TextMuted, fontSize = 13.sp)
            Icon(
                Icons.Rounded.ExpandMore, contentDescription = null, tint = DarkColors.TextMuted,
                modifier = Modifier.size(24.dp).rotate(rotation)
            )
        }
        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier.padding(start = 12.dp, top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = stringResource(R.string.commands_ha_subtitle),
                    color = DarkColors.TextMuted,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 4.dp)
                )
                hooks.forEach { hook ->
                    WebhookCard(
                        hook = hook,
                        onUpdate = { label, url -> onUpdate(hook.id, label, url) },
                        onDelete = { onDelete(hook.id) }
                    )
                }
                if (adding) {
                    Column(
                        modifier = Modifier.fillMaxWidth()
                            .background(DarkColors.Surface, RoundedCornerShape(16.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        WebhookEditor(
                            initialLabel = "",
                            urlRequired = true,
                            onSave = { label, url -> onAdd(label, url).also { if (it) adding = false } },
                            onCancel = { adding = false }
                        )
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { adding = true }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = null,
                            tint = AccentColor,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.size(8.dp))
                        Text(
                            text = stringResource(R.string.commands_ha_add),
                            color = AccentColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WebhookCard(
    hook: HomeAssistantWebhooks.Hook,
    onUpdate: (label: String, url: String) -> Boolean,
    onDelete: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember(hook.id) { mutableStateOf(false) }
    var testing by remember(hook.id) { mutableStateOf(false) }
    var confirmDelete by remember(hook.id) { mutableStateOf(false) }

    Column(
        modifier = Modifier.fillMaxWidth()
            .background(DarkColors.Surface, RoundedCornerShape(16.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        if (editing) {
            WebhookEditor(
                initialLabel = hook.label,
                urlRequired = false,
                onSave = { label, url -> onUpdate(label, url).also { if (it) editing = false } },
                onCancel = { editing = false }
            )
        } else {
            Text(
                text = hook.label.ifBlank { stringResource(R.string.commands_ha_unnamed) },
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold
            )
            if (hook.maskedUrl.isEmpty()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.automations_ha_not_set),
                    color = DarkColors.Error,
                    fontSize = 13.sp
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        testing = true
                        scope.launch {
                            val result = HomeAssistantWebhooks.fire(context, hook.id, null)
                            testing = false
                            Toast.makeText(context, homeAssistantResultText(context, result), Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = !testing && hook.maskedUrl.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = AccentColor, contentColor = Color.White)
                ) {
                    Text(stringResource(R.string.automations_ha_test), fontSize = 15.sp)
                }
                Spacer(modifier = Modifier.size(8.dp))
                OutlinedButton(onClick = { editing = true }) {
                    Text(stringResource(R.string.commands_ha_edit), color = Color.White, fontSize = 15.sp)
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = { confirmDelete = true }) {
                    Text(stringResource(R.string.commands_ha_delete), color = DarkColors.Error, fontSize = 15.sp)
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.commands_ha_delete_title)) },
            text = { Text(stringResource(R.string.commands_ha_delete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete()
                }) { Text(stringResource(R.string.commands_ha_delete), color = DarkColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.automations_ha_cancel))
                }
            }
        )
    }
}

/** When editing, a blank URL keeps the stored one. */
@Composable
private fun WebhookEditor(
    initialLabel: String,
    urlRequired: Boolean,
    onSave: (label: String, url: String) -> Boolean,
    onCancel: () -> Unit
) {
    var nameDraft by remember { mutableStateOf(initialLabel) }
    var urlDraft by remember { mutableStateOf("") }
    var urlInvalid by remember { mutableStateOf(false) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedTextColor = Color.White,
        focusedTextColor = Color.White,
        unfocusedBorderColor = DarkColors.Border,
        focusedBorderColor = Color.White,
        cursorColor = Color.White,
        focusedLabelColor = Color.White,
        unfocusedLabelColor = DarkColors.TextMuted,
    )

    OutlinedTextField(
        value = nameDraft,
        onValueChange = { nameDraft = it.take(40) },
        label = { Text(stringResource(R.string.automations_ha_name)) },
        placeholder = { Text(stringResource(R.string.automations_ha_name_hint), color = DarkColors.TextSubtle) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        shape = RoundedCornerShape(12.dp),
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(8.dp))
    OutlinedTextField(
        value = urlDraft,
        onValueChange = {
            urlDraft = it.trim()
            urlInvalid = false
        },
        label = {
            Text(stringResource(if (urlRequired) R.string.automations_ha_url else R.string.commands_ha_url_new))
        },
        placeholder = { Text("https://example.ui.nabu.casa/api/webhook/…", color = DarkColors.TextSubtle) },
        singleLine = true,
        isError = urlInvalid,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
        shape = RoundedCornerShape(12.dp),
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth()
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = stringResource(
            when {
                urlInvalid -> R.string.automations_ha_url_invalid
                urlRequired -> R.string.automations_ha_url_help
                else -> R.string.commands_ha_url_keep
            }
        ),
        color = if (urlInvalid) DarkColors.Error else DarkColors.TextMuted,
        fontSize = 13.sp
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Button(
            onClick = { if (!onSave(nameDraft, urlDraft)) urlInvalid = true },
            enabled = !urlRequired || urlDraft.isNotEmpty(),
            colors = ButtonDefaults.buttonColors(containerColor = AccentColor, contentColor = Color.White)
        ) {
            Text(stringResource(R.string.automations_ha_save), fontSize = 15.sp)
        }
        Spacer(modifier = Modifier.size(8.dp))
        OutlinedButton(onClick = onCancel) {
            Text(stringResource(R.string.automations_ha_cancel), color = Color.White, fontSize = 15.sp)
        }
    }
}

internal fun homeAssistantResultText(context: Context, result: HomeAssistantWebhooks.Result): String =
    when (result) {
        is HomeAssistantWebhooks.Result.Sent -> context.getString(R.string.automations_ha_sent)
        is HomeAssistantWebhooks.Result.HttpError ->
            context.getString(R.string.automations_ha_http_error, result.code)
        is HomeAssistantWebhooks.Result.Failed -> context.getString(R.string.automations_ha_failed)
        HomeAssistantWebhooks.Result.NotSet -> context.getString(R.string.automations_ha_not_set)
    }
