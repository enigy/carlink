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
import com.carlink.link.HotspotNetworks.Refresh
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.logging.logInfo
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.OnSettingsHidden
import kotlinx.coroutines.launch

/*
 * The hotspot's network picker (the owner, 30 Nov: "why not just offer a wifi scan and pick the wifi name that the user
 * wants?", and then "why not scan using the Adapter itself? We don't need to ask for any additional permissions and we have
 * more control over it"), in the hotspot link's set-up only ([HotspotSetUp]; the adapter's own Wi-Fi is named by the
 * adapter). Choose opens the Wi-Fi networks the adapter's station hears ([HotspotNetworks.Source], MGMT_WIFI_SCAN): at once
 * what it knows (LAST), and a scan only on Refresh (FRESH), since that takes its one radio off CarPlay's channel for a few
 * seconds. The network the head unit is on comes first, when Android already lets Carlink read its name; nothing is asked of
 * Android for the list. A tap puts the network's name in the name field exactly as the network has it. What the list can't
 * show it says in one line with what to do, and the typed name stays the way: the set-up never waits on the list. A
 * session that goes away mid-scan keeps the list on screen, and its outcome is asked for once the session is back. No name
 * in a log line.
 */

/** A network the hotspot link can't take, dimmed in the list. */
private const val NOT_OFFERED_ALPHA = 0.5f

/**
 * Choose a network: the row ([subtitle]: [HotspotPickerText.rowLine]) and the list while it is open, from [source]; [on]
 * is the network the head unit is on, to mark ([com.carlink.link.HeadUnitWifi.currentSsid]). Choose opens it when the
 * set-up takes a name ([enabled]: parked, no send under way) and the adapter lists networks ([available]: a session whose
 * adapter has CAP_WIFI_SCAN). The list closes with [enabled] and with Settings, not with the session, which a scan may drop.
 */
@Suppress("LongParameterList") // the row's words, its two conditions, the head unit's network and the pick
@Composable
internal fun HotspotPickerRow(
    source: HotspotNetworks.Source,
    subtitle: String,
    enabled: Boolean,
    available: Boolean,
    on: String?,
    onPick: (HotspotNetworks.Entry) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(enabled) { if (!enabled) open = false }
    OnSettingsHidden { open = false }
    SettingRow(title = HotspotPickerText.TITLE, subtitle = subtitle, icon = Icons.Default.WifiFind) {
        RowAction(HotspotPickerText.CHOOSE, enabled = enabled && available, onClick = {
            open = true
            logInfo("[UI_ACTION] Hotspot picker opened", tag = "UI")
        })
    }
    if (open) {
        NetworkPicker(
            source,
            available,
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

/** What the list shows: its [state] and [entries], how old the adapter's list is ([ageSeconds]), and whether Refresh is live. */
internal data class PickerView(
    val state: HotspotNetworks.State,
    val entries: List<HotspotNetworks.Entry>,
    val ageSeconds: Int?,
    val canRefresh: Boolean,
)

/**
 * The list while it shows: LAST at once, and while the adapter scans, its outcome; Refresh, FRESH and its outcome (LAST
 * after a dropped session). An answer without a list leaves the one before on screen. Back on the adapter after the session
 * went away, LAST again. Closing the list stops the asking.
 */
@Composable
private fun NetworkPicker(
    source: HotspotNetworks.Source,
    available: Boolean,
    on: String?,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf<Reply?>(null) }
    var heard by remember { mutableStateOf<Reply.Answer?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val take: (Reply) -> Unit = { r ->
        reply = r
        if (r is Reply.Answer && r.showsList) heard = r
        scanning = false
    }
    val entries = remember(heard, on) { heard?.let { HotspotNetworks.entries(it.seen, on) }.orEmpty() }
    val state = HotspotNetworks.State.of(reply, scanning, listed = entries.isNotEmpty())
    LaunchedEffect(source) { take(source.last { scanning = true }) }
    // Back on the adapter after the session went away (a scan can drop a Wi-Fi link): the scan's outcome is asked for.
    LaunchedEffect(available) {
        if (!available || state.refresh != Refresh.LAST) return@LaunchedEffect
        reply = null
        take(source.last { scanning = true })
    }
    // One line each time what the list shows changes: counts and the state.
    val line = HotspotNetworks.logLine(entries, state).takeIf { state != HotspotNetworks.State.ASKING }
    LaunchedEffect(line) { line?.let { logInfo(it, tag = "UI") } }
    val fresh = state.refresh == Refresh.FRESH
    NetworkPickerDialog(PickerView(state, entries, heard?.ageSeconds, canRefresh = available && state.refresh.asks), onPick, onClose) {
        logInfo("[UI_ACTION] Hotspot picker: Refresh (${if (fresh) "a scan by the adapter" else "its last look"})", tag = "UI")
        if (fresh) scanning = true else reply = null
        scope.launch { take(if (fresh) source.scan { scanning = true } else source.last { scanning = true }) }
    }
}

/**
 * The list as a dialog ([CarlinkDialog]): what it says over the networks ([view], in order), a row each to tap; one the
 * hotspot link can't take is dimmed, says why, and takes no tap. Cancel and Refresh ([onRefresh]), with the note that a
 * scan may pause CarPlay; OK alone where Refresh can't help (no station, or firmware without the scan).
 */
@Composable
internal fun NetworkPickerDialog(
    view: PickerView,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
    onRefresh: () -> Unit,
) {
    val refreshShown = view.state.refresh != Refresh.NONE
    CarlinkDialog(
        title = HotspotPickerText.DIALOG_TITLE,
        text = HotspotPickerText.stateLine(view.state, listed = view.entries.isNotEmpty(), view.ageSeconds),
        confirmLabel = if (refreshShown) HotspotPickerText.REFRESH else HotspotPickerText.OK,
        onConfirm = if (refreshShown) onRefresh else onClose,
        onDismiss = onClose,
        icon = Icons.Default.WifiFind,
        dismissLabel = if (refreshShown) HotspotPickerText.CANCEL else null,
        confirmEnabled = !refreshShown || view.canRefresh,
    ) {
        if (view.canRefresh && view.state.refresh == Refresh.FRESH) {
            Text(
                HotspotPickerText.REFRESH_NOTE,
                style = SettingsStyle.RowSubtitle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
        if (view.entries.isNotEmpty()) {
            SettingsGroup(modifier = Modifier.padding(top = 24.dp)) {
                view.entries.forEachIndexed { i, e ->
                    if (i > 0) GroupDivider()
                    NetworkRow(e) { onPick(e) }
                }
            }
        }
    }
}

/**
 * One network: its name, bands, signal (bars as Android draws them), whether the head unit is on it (its bars in the accent
 * colour) or the adapter holds it; a tap picks it, one the hotspot link can't take excepted.
 */
@Composable
private fun NetworkRow(
    e: HotspotNetworks.Entry,
    onPick: () -> Unit,
) {
    SettingRow(
        title = HotspotPickerText.entryTitle(e),
        subtitle = HotspotPickerText.entryLine(e),
        icon = bars(e.level),
        tint = if (e.current) MaterialTheme.colorScheme.primary else Color.Unspecified,
        modifier = Modifier.clickable(enabled = e.offered, role = Role.Button, onClick = onPick).alpha(if (e.offered) 1f else NOT_OFFERED_ALPHA),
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
