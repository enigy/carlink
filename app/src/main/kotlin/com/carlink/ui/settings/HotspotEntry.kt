package com.carlink.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.carlink.link.HotspotNetworks
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.components.CarlinkDialog
import kotlinx.coroutines.launch

/*
 * The hotspot dialog's network step and its answer ([HotspotDialog]; the owner, 30 Nov: "instead of the password picker being
 * in the panel, let's bring it into the wifi picker popup"): the network picked, its name exactly as it has it, its bands and
 * signal, and its password; or the name to type with it. Send there does what the panel's Send did (the same checks, the
 * same request, the same words), and the adapter's answer shows in the dialog. The password is the field's while the step
 * shows, goes to the send and is cleared; it is shown only on the eye, and never logged. Both fields sit above the head
 * unit's keyboard with the button edge ([CarlinkDialog]'s typing); the focus goes from the field to Send (a rotary's next).
 */

/**
 * One network to send ([network]): picked from the list, its name, bands, signal and what to know of it
 * ([HotspotPickerText.entryHints]: the adapter's own already, 5 GHz only on a head unit without it), then its password; or
 * typed, the name's field first (an apostrophe in the form sent, [WifiLinkText.APOSTROPHE_NOTE]). Send waits for a name and
 * password the link can take ([HotspotDialogFlow.problem], said under the field); while [sending], nothing can be tapped
 * and Send says it sends. What Send then does beyond the send ([HotspotEntrySide.note]: CarPlay restarting on the link) is
 * said last, before the tap. Back to the list where it came from, and Cancel. The first field takes the focus as the step
 * opens, and hands it to Send.
 */
@Suppress("LongParameterList") // the step, its side and fields, whether it sends, and its three ways out
@Composable
internal fun NetworkStepDialog(
    network: HotspotDialogFlow.Step.Network,
    entry: HotspotEntrySide,
    fields: NetworkFields,
    sending: Boolean,
    onCancel: () -> Unit,
    onBack: () -> Unit,
    onSend: () -> Unit,
) {
    val picked = network.picked
    val name = picked?.text ?: WifiLinkProvisioning.fieldName(fields.typed, null)
    val problem = HotspotDialogFlow.problem(name, fields.password)
    val first = remember { FocusRequester() }
    val toSend = remember { FocusRequester() }
    val send = { if (!sending && problem == null) onSend() }
    CarlinkDialog(
        title = entry.title,
        text = if (picked != null) HotspotPickerText.PASSWORD_BODY else WifiLinkText.HOTSPOT_BODY,
        confirmLabel = if (sending) HotspotPickerText.SENDING else entry.sendLabel,
        onConfirm = send,
        onDismiss = onCancel,
        icon = Icons.Default.WifiTethering,
        dismissLabel = HotspotPickerText.CANCEL.takeUnless { sending },
        confirmEnabled = !sending && problem == null,
        dismissible = !sending,
        backLabel = HotspotPickerText.BACK.takeIf { network.fromList && !sending },
        onBack = onBack,
        confirmFocus = toSend,
        typing = true,
    ) {
        // The first field as the step opens (a rotary controller starts there; the keyboard comes with it), asked from the
        // dialog's own window once its content is laid out, so the field can be scrolled into sight as it takes the focus.
        LaunchedEffect(network) {
            withFrameNanos { }
            runCatching { first.requestFocus() }
        }
        val muted = MaterialTheme.colorScheme.onSurfaceVariant
        Column(modifier = Modifier.padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (picked != null) {
                NetworkHeader(picked, entry.fiveGhz)
            } else {
                NameField(fields.typed, enabled = !sending, focus = first, onName = fields.onTyped)
            }
            PasswordField(fields.password, enabled = !sending, focus = first.takeIf { picked != null }, next = toSend, onPassword = fields.onPassword, onDone = send)
            problem?.let { Text(it, style = SettingsStyle.RowSubtitle, color = muted) }
            Text(WifiLinkText.HOTSPOT_EXAMPLE, style = SettingsStyle.RowSubtitle, color = muted)
            entry.note?.let { Text(it, style = SettingsStyle.RowSubtitle, color = muted) }
        }
    }
}

/**
 * A field that scrolls itself into the dialog's sight as it takes the focus: with the keyboard up, the room above it is
 * short, and the field mustn't sit under the keyboard or off the scroll.
 */
@Composable
private fun Modifier.inSightWhenFocused(): Modifier {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    return bringIntoViewRequester(requester).onFocusChanged { if (it.hasFocus) scope.launch { requester.bringIntoView() } }
}

/** The network picked: its signal's bars, its name as it has it, its bands and signal, and what to know of it here. */
@Composable
private fun NetworkHeader(
    e: HotspotNetworks.Entry,
    fiveGhz: Boolean,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Icon(bars(e.level), contentDescription = null, tint = if (e.current) MaterialTheme.colorScheme.primary else muted, modifier = Modifier.size(40.dp))
        Column {
            Text(HotspotPickerText.entryTitle(e), style = SettingsStyle.RowTitle)
            Text(HotspotPickerText.entryLine(e.copy(stored = false)), style = SettingsStyle.RowSubtitle, color = muted)
        }
    }
    HotspotPickerText.entryHints(e, fiveGhz).forEach { Text(it, style = SettingsStyle.RowSubtitle, color = muted) }
}

/**
 * The hotspot's name, typed on the head unit's keyboard, for a hotspot the list doesn't show or where there is none; an
 * apostrophe in it is written in the form sent, and said so. [onName] gets the name as typed, at most a Wi-Fi name's length.
 */
@Composable
private fun NameField(
    name: String,
    enabled: Boolean,
    focus: FocusRequester,
    onName: (String) -> Unit,
) {
    OutlinedTextField(
        value = name,
        onValueChange = { onName(it.take(WifiLinkProvisioning.SSID_MAX_BYTES)) },
        label = { Text(HotspotPickerText.NAME_LABEL) },
        singleLine = true,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth().focusRequester(focus).inSightWhenFocused(),
    )
    if ('’' in name || '\'' in name) {
        Text(WifiLinkText.APOSTROPHE_NOTE, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The hotspot's password: dots unless the driver taps the eye (a keyboard that turns a hyphen into a long dash can't be seen
 * through them), a password field keyboards don't learn from, its next Send ([next]) and its keyboard action Send ([onDone]).
 */
@Suppress("LongParameterList") // the field's value, state, focus in and out, and its two actions
@Composable
private fun PasswordField(
    password: String,
    enabled: Boolean,
    focus: FocusRequester?,
    next: FocusRequester,
    onPassword: (String) -> Unit,
    onDone: () -> Unit,
) {
    var shown by remember { mutableStateOf(false) }
    val focused = focus?.let { Modifier.focusRequester(it) } ?: Modifier
    OutlinedTextField(
        value = password,
        onValueChange = { onPassword(it.take(WifiLinkProvisioning.PASSPHRASE_MAX)) },
        label = { Text(HotspotPickerText.PASSWORD_LABEL) },
        singleLine = true,
        enabled = enabled,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailingIcon = {
            IconButton(onClick = { shown = !shown }) {
                Icon(
                    if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                    contentDescription = if (shown) HotspotPickerText.HIDE_PASSWORD else HotspotPickerText.SHOW_PASSWORD,
                )
            }
        },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Send),
        keyboardActions = KeyboardActions(onSend = { onDone() }),
        modifier =
            Modifier
                .fillMaxWidth()
                .then(focused)
                .focusProperties { this.next = next }
                .inSightWhenFocused(),
    )
}

/**
 * The adapter's answer to the send ([answered]): what happens next, or why not, in the panel's own words. OK closes; one the
 * adapter didn't take has Back, to the network again with an empty password.
 */
@Composable
internal fun AnsweredDialog(
    answered: HotspotDialogFlow.Step.Answered,
    title: String,
    onOk: () -> Unit,
    onBack: () -> Unit,
) {
    CarlinkDialog(
        title = title,
        text = answered.line,
        confirmLabel = HotspotPickerText.OK,
        onConfirm = onOk,
        onDismiss = if (answered.taken) onOk else onBack,
        icon = Icons.Default.WifiTethering,
        dismissLabel = HotspotPickerText.BACK.takeUnless { answered.taken },
    )
}
