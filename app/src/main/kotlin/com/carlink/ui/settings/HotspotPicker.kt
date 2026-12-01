package com.carlink.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Refresh
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.ScanAnyway
import com.carlink.logging.logInfo
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.OnSettingsHidden
import kotlinx.coroutines.launch

/*
 * The hotspot's network picker (the owner, 30 Nov: "why not just offer a wifi scan and pick the wifi name that the user
 * wants?", and then "why not scan using the Adapter itself? We don't need to ask for any additional permissions and we have
 * more control over it"), in the hotspot link's set-up only ([HotspotSetUp]; the adapter's own Wi-Fi is named by the
 * adapter). Choose opens the Wi-Fi networks the adapter's station hears ([HotspotNetworks.Source], MGMT_WIFI_SCAN): at once
 * what it knows (LAST), and a scan (FRESH) on Refresh, since that takes its one radio off CarPlay's channel for a few
 * seconds, or once by itself when LAST has no list at all, as on an adapter that hasn't scanned since it started (the
 * emulator, 30 Nov: "hears no Wi-Fi networks" until a Refresh; [HotspotNetworks.freshOnOpen]), not during a call. The
 * network the head unit is on comes first, when Android already lets Carlink read its name; nothing is asked of
 * Android for the list. A tap puts the network's name in the name field exactly as the network has it. What the list can't
 * show it says in one line with what to do, and the typed name stays the way: the set-up never waits on the list. A
 * session that goes away mid-scan keeps the list on screen, and its outcome is asked for once the session is back. Where
 * the adapter can't scan beside its CarPlay Wi-Fi with no link stored (a new owner's first set-up; the owner, 30 Nov:
 * "Scan anyway: CarPlay will restart (about 20 seconds)"), Scan anyway is offered with its cost beside it, and only on its
 * question's yes does the adapter take CarPlay's Wi-Fi down, scan, and bring it back (FORCE): never during a phone call,
 * and the list is parked-only. With no link that Wi-Fi is up for as long as Carlink is connected, phone or no phone
 * (enigy/ocbm c55b93d, as built), so Refresh can't help there and none is offered; and its cost is said as it is then: a
 * phone in CarPlay restarts (about 20 seconds without it), with none nothing is interrupted. No name in a log line.
 */

/** A network the hotspot link can't take, dimmed in the list. */
private const val NOT_OFFERED_ALPHA = 0.5f

/**
 * Choose a network: the row ([subtitle]: [HotspotPickerText.rowLine]) and the list while it is open, from [source]; [on]
 * is the network the head unit is on, to mark ([com.carlink.link.HeadUnitWifi.currentSsid]). Choose opens it when the
 * set-up takes a name ([enabled]: parked, no send under way) and the adapter lists networks ([available]: a session whose
 * adapter has CAP_WIFI_SCAN). The list closes with [enabled] and with Settings, not with the session, which a scan may drop.
 * [callActive]: a phone call is on, so Scan anyway, which restarts a phone's CarPlay, isn't offered. [phoneInCarPlay]: a
 * phone is in CarPlay on the adapter now, so Scan anyway's words say CarPlay restarts; with none, that nothing is interrupted.
 */
@Suppress("LongParameterList") // the row's words, its three conditions, the phone in CarPlay, the head unit's network and the pick
@Composable
internal fun HotspotPickerRow(
    source: HotspotNetworks.Source,
    subtitle: String,
    enabled: Boolean,
    available: Boolean,
    callActive: Boolean,
    phoneInCarPlay: Boolean,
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
            callActive,
            phoneInCarPlay,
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
 * What the list shows: its [state] and [entries], how old the adapter's list is ([ageSeconds]), whether Refresh is live,
 * Scan anyway ([scanAnyway]: offered, not during a call, or not offered) and what it costs now ([phoneInCarPlay]: a phone is
 * in CarPlay, which it restarts), and whether the forced scan under way restarts CarPlay ([carPlayRestarts]: a phone was in
 * CarPlay when it was asked for).
 */
internal data class PickerView(
    val state: HotspotNetworks.State,
    val entries: List<HotspotNetworks.Entry>,
    val ageSeconds: Int?,
    val canRefresh: Boolean,
    val scanAnyway: ScanAnyway,
    val phoneInCarPlay: Boolean,
    val carPlayRestarts: Boolean,
)

/**
 * The list while it shows: LAST at once, and while the adapter scans, its outcome; with no list at all, one FRESH of its own
 * and its outcome ([opening]); Refresh, FRESH and its outcome (LAST after a dropped session); Scan anyway, once its
 * question is answered yes, FORCE and its outcome, CarPlay restarting
 * meanwhile when a phone was in it ([phoneInCarPlay] at the yes: the phone's leaving as the AP goes down doesn't change the
 * line). An answer without a list leaves the one before on screen. Back on the adapter after the session went away, LAST
 * again. Closing the list stops the asking (a forced scan under way goes on, and CarPlay comes back by itself).
 */
@Suppress("LongParameterList") // the source, the session's three conditions, the head unit's network and the list's two ends
@Composable
private fun NetworkPicker(
    source: HotspotNetworks.Source,
    available: Boolean,
    callActive: Boolean,
    phoneInCarPlay: Boolean,
    on: String?,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var reply by remember { mutableStateOf<Reply?>(null) }
    var heard by remember { mutableStateOf<Reply.Answer?>(null) }
    var scanning by remember { mutableStateOf(false) }
    // The scan under way, or the one a dropped session left to ask after, is the driver's forced scan...
    var forced by remember { mutableStateOf(false) }
    // ...and a phone was in CarPlay when it was asked for, so CarPlay is restarting.
    var restarts by remember { mutableStateOf(true) }
    // Scan anyway's question, shown in the list's place.
    var asking by remember { mutableStateOf(false) }
    val take: (Reply) -> Unit = { r ->
        reply = r
        if (r is Reply.Answer && r.showsList) heard = r
        scanning = false
        if (r != Reply.LinkLost) forced = false
    }
    val entries = remember(heard, on) { heard?.let { HotspotNetworks.entries(it.seen, on) }.orEmpty() }
    val state = HotspotNetworks.State.of(reply, scanning, listed = entries.isNotEmpty(), forced)
    val scanAnyway = ScanAnyway.of(state, available, callActive)
    val callNow by rememberUpdatedState(callActive)
    LaunchedEffect(source) { take(source.opening({ callNow }) { scanning = true }) }
    // Back on the adapter after the session went away (a scan can drop a Wi-Fi link): the scan's outcome is asked for.
    LaunchedEffect(available) {
        if (!available || state.refresh != Refresh.LAST) return@LaunchedEffect
        reply = null
        take(source.last { scanning = true })
    }
    // The question goes once the forced scan can't be asked for: a call, the session gone, another answer.
    LaunchedEffect(scanAnyway) { if (scanAnyway != ScanAnyway.OFFERED) asking = false }
    // One line each time what the list shows changes: counts and the state.
    val line = HotspotNetworks.logLine(entries, state).takeIf { state != HotspotNetworks.State.ASKING }
    LaunchedEffect(line) { line?.let { logInfo(it, tag = "UI") } }
    if (asking) {
        ScanAnywayDialog(phoneInCarPlay, onDismiss = { asking = false }) {
            asking = false
            logInfo(HotspotNetworks.scanAnywayLine(phoneInCarPlay), tag = "UI")
            forced = true
            restarts = phoneInCarPlay
            scanning = true
            scope.launch { take(source.force { scanning = true }) }
        }
    } else {
        val fresh = state.refresh == Refresh.FRESH
        val view = PickerView(state, entries, heard?.ageSeconds, canRefresh = available && state.refresh.asks, scanAnyway, phoneInCarPlay, restarts)
        NetworkPickerDialog(view, onPick, onClose, onScanAnyway = { asking = true }) {
            logInfo("[UI_ACTION] Hotspot picker: Refresh (${if (fresh) "a scan by the adapter" else "its last look"})", tag = "UI")
            if (fresh) scanning = true else reply = null
            scope.launch { take(if (fresh) source.scan { scanning = true } else source.last { scanning = true }) }
        }
    }
}

/**
 * The list's first answer as it opens: LAST, and with no list at all one scan of the adapter's own ([HotspotNetworks.freshOnOpen]),
 * so the first open shows the list, or the adapter's real word (BUSY_AP, Scan anyway beside it), never "hears no networks"
 * for an adapter that hasn't looked. Not while [callActive]: a scan pauses CarPlay for its seconds, and Refresh stays the
 * driver's own. [onScanning] as the adapter scans. Never FORCE.
 */
private suspend fun HotspotNetworks.Source.opening(
    callActive: () -> Boolean,
    onScanning: () -> Unit,
): Reply {
    val first = last(onScanning)
    if (!HotspotNetworks.freshOnOpen(first) || callActive()) return first
    logInfo(HotspotNetworks.SCAN_ON_OPEN_LINE, tag = "UI")
    onScanning()
    return scan(onScanning)
}

/**
 * The list as a dialog ([CarlinkDialog]): what it says over the networks ([view], in order), a row each to tap; one the
 * hotspot link can't take is dimmed, says why, and takes no tap. Cancel and Refresh ([onRefresh]), with the note that a
 * scan may pause CarPlay; OK alone where Refresh can't help (no station, firmware without the scan, or the adapter's CarPlay
 * Wi-Fi up with no link stored), there with Scan anyway ([onScanAnyway]) and its cost beside it ([ScanAnywayRow]).
 */
@Composable
internal fun NetworkPickerDialog(
    view: PickerView,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
    onScanAnyway: () -> Unit,
    onRefresh: () -> Unit,
) {
    val refreshShown = view.state.refresh != Refresh.NONE
    CarlinkDialog(
        title = HotspotPickerText.DIALOG_TITLE,
        text =
            HotspotPickerText.stateLine(
                view.state,
                view.entries.isNotEmpty(),
                view.ageSeconds,
                scanAnyway = view.scanAnyway == ScanAnyway.OFFERED,
                carPlayRestarts = view.carPlayRestarts,
            ),
        confirmLabel = if (refreshShown) HotspotPickerText.REFRESH else HotspotPickerText.OK,
        onConfirm = if (refreshShown) onRefresh else onClose,
        onDismiss = onClose,
        icon = Icons.Default.WifiFind,
        dismissLabel = if (refreshShown) HotspotPickerText.CANCEL else null,
        confirmEnabled = !refreshShown || view.canRefresh,
    ) {
        when {
            view.scanAnyway != ScanAnyway.NOT_OFFERED -> ScanAnywayRow(view.scanAnyway, view.phoneInCarPlay, onScanAnyway)
            view.canRefresh && view.state.refresh == Refresh.FRESH ->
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
 * Scan anyway, with what it costs beside it, read before the tap: with a phone in CarPlay ([phoneInCarPlay]), CarPlay
 * restarts ([HotspotPickerText.SCAN_ANYWAY_NOTE]); with none, nothing is interrupted
 * ([HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE]). During a phone call the button waits, and the line says why
 * ([HotspotPickerText.NOT_DURING_CALL]): as a row's disabled action says "While parked." elsewhere in Settings.
 */
@Composable
private fun ScanAnywayRow(
    scanAnyway: ScanAnyway,
    phoneInCarPlay: Boolean,
    onScanAnyway: () -> Unit,
) {
    val offered = scanAnyway == ScanAnyway.OFFERED
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Text(
            when {
                !offered -> HotspotPickerText.NOT_DURING_CALL
                phoneInCarPlay -> HotspotPickerText.SCAN_ANYWAY_NOTE
                else -> HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE
            },
            style = SettingsStyle.RowSubtitle,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        RowAction(HotspotPickerText.SCAN_ANYWAY, onClick = onScanAnyway, enabled = offered)
    }
}

/**
 * Scan anyway's question, in the list's place: Settings asks before each action that interrupts CarPlay (Troubleshoot's
 * Restart wireless and Reset connection, the adapter Wi-Fi's band), and says what it does and for how long: with a phone in
 * CarPlay ([phoneInCarPlay]), about 20 seconds without it; with none, that nothing is interrupted. Its yes ([onConfirm]) has
 * the adapter scan with CarPlay's Wi-Fi down; Cancel, back or a tap outside goes back to the list.
 */
@Composable
private fun ScanAnywayDialog(
    phoneInCarPlay: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    CarlinkDialog(
        title = HotspotPickerText.SCAN_ANYWAY_TITLE,
        text = if (phoneInCarPlay) HotspotPickerText.SCAN_ANYWAY_TEXT else HotspotPickerText.SCAN_ANYWAY_TEXT_NO_PHONE,
        confirmLabel = HotspotPickerText.SCAN_ANYWAY,
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        icon = Icons.Default.WifiFind,
        dismissLabel = HotspotPickerText.CANCEL,
    )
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
