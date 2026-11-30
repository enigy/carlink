package com.carlink.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NetworkWifi1Bar
import androidx.compose.material.icons.filled.NetworkWifi2Bar
import androidx.compose.material.icons.filled.NetworkWifi3Bar
import androidx.compose.material.icons.filled.SignalWifi0Bar
import androidx.compose.material.icons.filled.SignalWifi4Bar
import androidx.compose.material.icons.filled.WifiFind
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.carlink.link.HotspotNetworks
import com.carlink.logging.logInfo
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.OnSettingsHidden
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The hotspot's network picker (the owner, 30 Nov: "why not just offer a wifi scan and pick the wifi name that the user
 * wants?", and then "why not scan using the Adapter itself? We don't need to ask for any additional permissions and we have
 * more control over it"), in the hotspot link's set-up only ([HotspotSetUp]; the adapter's own Wi-Fi is named by the
 * adapter). Choose opens the Wi-Fi networks the adapter's station hears ([HotspotNetworks.Source]): at once what it heard
 * last, and a full scan only on Refresh, since that takes its one radio off CarPlay's channel for a moment. The network the
 * head unit is on comes first, when Android already lets Carlink read its name; nothing is asked of Android for the list. A
 * tap puts the network's name in the name field exactly as the network has it. What the list can't show it says in one line
 * with what to do, and the typed name stays the way: the set-up never waits on the list. No name in a log line.
 */

/** A network Carlink can't send, dimmed in the list. */
private const val NOT_OFFERED_ALPHA = 0.5f

/**
 * Choose a network: the row ([subtitle]: [HotspotPickerText.rowLine]) and the list while it is open, from [source]; [on]
 * is the network the head unit is on, to mark ([com.carlink.link.HeadUnitWifi.currentSsid]). The list closes when Choose
 * can't be used ([enabled] false: moving, a send under way, or nothing to ask) and with Settings.
 */
@Composable
internal fun HotspotPickerRow(
    source: HotspotNetworks.Source,
    subtitle: String,
    enabled: Boolean,
    on: String?,
    onPick: (HotspotNetworks.Entry) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    OnSettingsHidden { open = false }
    SettingRow(title = HotspotPickerText.TITLE, subtitle = subtitle, icon = Icons.Default.WifiFind) {
        RowAction(HotspotPickerText.CHOOSE, enabled = enabled, onClick = {
            open = true
            logInfo("[UI_ACTION] Hotspot picker opened", tag = "UI")
        })
    }
    if (open) {
        NetworkPicker(
            source,
            on,
            onPick = {
                open = false
                logInfo(HotspotNetworks.pickLine(it), tag = "UI")
                onPick(it)
            },
            onClose = { open = false },
        )
    }
}

/**
 * The list while it shows: the adapter's last look at once; Refresh, a full scan. A failed Refresh leaves the list the
 * adapter gave before. Both calls run off the main thread; closing the list drops a late answer.
 */
@Composable
private fun NetworkPicker(
    source: HotspotNetworks.Source,
    on: String?,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf<HotspotNetworks.Reply?>(null) }
    var heard by remember { mutableStateOf<HotspotNetworks.Reply.Networks?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val take: (HotspotNetworks.Reply) -> Unit = { r ->
        reply = r
        if (r is HotspotNetworks.Reply.Networks) heard = r
    }
    LaunchedEffect(source) { take(withContext(Dispatchers.IO) { source.last() }) }
    val entries = remember(heard, on) { heard?.let { HotspotNetworks.entries(it.seen, on) }.orEmpty() }
    val state = HotspotNetworks.State.of(reply, scanning, listed = entries.isNotEmpty())
    // One line each time what the list shows changes: counts and the state.
    val line = HotspotNetworks.logLine(entries, state).takeIf { state != HotspotNetworks.State.ASKING }
    LaunchedEffect(line) { line?.let { logInfo(it, tag = "UI") } }
    NetworkPickerDialog(state, entries, heard?.ageSeconds, onPick, onClose) {
        logInfo("[UI_ACTION] Hotspot picker: Refresh, a full scan by the adapter", tag = "UI")
        scanning = true
        scope.launch {
            take(withContext(Dispatchers.IO) { source.scan() })
            scanning = false
        }
    }
}

/**
 * The list as a dialog ([CarlinkDialog]): what it says ([state], [ageSeconds]) over the networks ([entries], in order), a
 * row each to tap; one whose name Carlink can't send is dimmed, says why, and takes no tap. Cancel, and Refresh
 * ([onRefresh]), offered with its note that CarPlay's picture may pause while the adapter looks.
 */
@Suppress("LongParameterList") // what the list says, its rows, and its three answers
@Composable
internal fun NetworkPickerDialog(
    state: HotspotNetworks.State,
    entries: List<HotspotNetworks.Entry>,
    ageSeconds: Int?,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
) {
    val refresh = HotspotPickerText.refreshOffered(state)
    CarlinkDialog(
        title = HotspotPickerText.DIALOG_TITLE,
        text = HotspotPickerText.stateLine(state, listed = entries.isNotEmpty(), ageSeconds),
        confirmLabel = HotspotPickerText.REFRESH,
        onConfirm = onRefresh,
        onDismiss = onClose,
        icon = Icons.Default.WifiFind,
        confirmEnabled = refresh,
    ) {
        if (refresh) {
            Text(
                HotspotPickerText.REFRESH_NOTE,
                style = SettingsStyle.RowSubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (entries.isNotEmpty()) {
            SettingsGroup(modifier = Modifier.padding(top = 24.dp)) {
                entries.forEachIndexed { i, e ->
                    if (i > 0) GroupDivider()
                    NetworkRow(e) { onPick(e) }
                }
            }
        }
    }
}

/** One network: its name, bands, signal (bars as Android draws them) and whether the head unit is on it (its bars in the accent colour); a tap picks it. */
@Composable
private fun NetworkRow(
    e: HotspotNetworks.Entry,
    onPick: () -> Unit,
) {
    val offered = e.text != null
    SettingRow(
        title = HotspotPickerText.entryTitle(e),
        subtitle = HotspotPickerText.entryLine(e),
        icon = bars(e.level),
        tint = if (e.current) MaterialTheme.colorScheme.primary else Color.Unspecified,
        modifier = Modifier.clickable(enabled = offered, role = Role.Button, onClick = onPick).alpha(if (offered) 1f else NOT_OFFERED_ALPHA),
    )
}

/** The signal's bars for its level ([HotspotNetworks.signalLevel]). */
private fun bars(level: Int): ImageVector =
    when (level) {
        0 -> Icons.Default.SignalWifi0Bar
        1 -> Icons.Default.NetworkWifi1Bar
        2 -> Icons.Default.NetworkWifi2Bar
        3 -> Icons.Default.NetworkWifi3Bar
        else -> Icons.Default.SignalWifi4Bar
    }
