package com.carlink.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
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
import androidx.compose.runtime.Stable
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
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.OnSettingsHidden
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/*
 * The hotspot's dialog (the owner, 30 Nov: "why not just offer a wifi scan and pick the wifi name that the user wants?", then
 * "why not scan using the Adapter itself? We don't need to ask for any additional permissions and we have more control over
 * it", and "instead of the password picker being in the panel, let's bring it into the wifi picker popup. So it flows more
 * naturally"), in the hotspot link's set-up only ([HotspotSetUp]; the adapter's own Wi-Fi is named by the adapter). Choose
 * opens the Wi-Fi networks the adapter's station hears ([HotspotNetworks.Source], MGMT_WIFI_SCAN): at once what it knows
 * (LAST), and a scan (FRESH) on Refresh, since that takes its one radio off CarPlay's channel for a few seconds, or once by
 * itself when LAST has no list at all, as on an adapter that hasn't scanned since it started (the emulator, 30 Nov: "hears no
 * Wi-Fi networks" until a Refresh; [HotspotNetworks.freshOnOpen]), not during a call. The network the head unit is on comes
 * first, when Android already lets Carlink read its name; nothing is asked of Android for the list. A tap moves the dialog to
 * that network ([NetworkStepDialog]): its name exactly as the network has it, its bands and signal, its password and Send; the
 * adapter's answer shows there, what happens next or why not, and OK closes. "Not listed? Type its name." leads to the same
 * step with the name to type, which is also where the dialog opens where the adapter can't list networks (its firmware, or no
 * session: the set-up over its set-up Wi-Fi). What the list can't show it says in one line with what to do. A session that
 * goes away mid-scan keeps the list on screen, and its outcome is asked for once the session is back. Where the adapter can't
 * scan beside its CarPlay Wi-Fi with no link stored (a new owner's first set-up; the owner, 30 Nov: "Scan anyway: CarPlay will
 * restart (about 20 seconds)"), Scan anyway is offered with its cost beside it, and only on its question's yes does the adapter
 * take CarPlay's Wi-Fi down, scan, and bring it back (FORCE): never during a phone call. With no link that Wi-Fi is up for as
 * long as Carlink is connected, phone or no phone (enigy/ocbm c55b93d, as built), so Refresh can't help there and none is
 * offered; and its cost is said as it is then: a phone in CarPlay restarts (about 20 seconds without it), with none nothing is
 * interrupted. The dialog is parked-only. No name and no password in a log line.
 */

/** A network the hotspot link can't take, dimmed in the list. */
private const val NOT_OFFERED_ALPHA = 0.5f

/**
 * The list's side of the dialog: where its networks come from ([source], the adapter's own scan), whether that adapter can be
 * asked now ([available]: a session whose adapter has CAP_WIFI_SCAN), a phone call on ([callActive]: Scan anyway, which
 * restarts a phone's CarPlay, isn't offered), a phone in CarPlay now ([phoneInCarPlay]: what Scan anyway costs), and the
 * network the head unit is on ([on], marked and first; [com.carlink.link.HeadUnitWifi.currentSsid]).
 */
internal class HotspotListSide(
    val source: HotspotNetworks.Source,
    val available: Boolean,
    val callActive: Boolean,
    val phoneInCarPlay: Boolean,
    val on: String?,
) {
    override fun toString(): String = "HotspotListSide(available=$available, callActive=$callActive, phoneInCarPlay=$phoneInCarPlay)"
}

/**
 * The network step's side: its [title] and Send's label ([sendLabel]: Send, or Set up for the set-up over the adapter's set-up
 * Wi-Fi), the hotspot the adapter took last ([kept]: the typed name starts as it, for a send again), whether Android reports
 * 5 GHz on this head unit ([fiveGhz]: a network heard on 5 GHz only gets the hint), and the typed name's apostrophes in the
 * form of the networks the head unit is on and sees ([nameRule]: [WifiLinkProvisioning.hotspotName]).
 */
internal class HotspotEntrySide(
    val title: String,
    val sendLabel: String,
    val kept: String = "",
    val fiveGhz: Boolean = true,
    val nameRule: (String) -> String = { it },
) {
    override fun toString(): String = "HotspotEntrySide(not shown)"
}

/**
 * The network step's two fields, the dialog's across its steps: the name as typed ([typed]), the [password], and their
 * changes. Nothing of either in [toString].
 */
internal class NetworkFields(
    val typed: String,
    val password: String,
    val onTyped: (String) -> Unit,
    val onPassword: (String) -> Unit,
) {
    override fun toString(): String = "NetworkFields(not shown)"
}

/**
 * The dialog's Send ([HotspotSetUp] makes it, on the panel's scope, so a dialog closed mid-way doesn't cut it): [typed], the
 * name as the field reads ([WifiLinkProvisioning.fieldName]); [picked], the name of the network picked from the list, sent
 * exactly so; [password]. What it came to.
 */
internal fun interface HotspotSend {
    suspend fun send(
        typed: String,
        picked: String?,
        password: String,
    ): HotspotDialogFlow.Outcome
}

/**
 * The panel's row (Settings › Adapter connection › Hotspot): the hotspot set up and what the action does ([subtitle]), the
 * action ([action]: Choose, or Change once a hotspot is set up), and the dialog it opens ([HotspotDialog]): at the list where
 * the adapter lists networks, else at the name to type ([start]). The action waits for [enabled] (parked, no send under way,
 * a session that takes the link); the dialog closes once no longer [parked], and with Settings, not with the session, which a
 * scan may drop, nor with a send under way, which goes on and says its outcome under the row.
 */
@Suppress("LongParameterList") // the row's words and gates, then the dialog's sides and its Send
@Composable
internal fun HotspotPickerRow(
    subtitle: String,
    action: String,
    enabled: Boolean,
    parked: Boolean,
    start: HotspotDialogFlow.Start,
    list: HotspotListSide,
    entry: HotspotEntrySide,
    send: HotspotSend,
) {
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(parked) { if (!parked) open = false }
    OnSettingsHidden { open = false }
    SettingRow(title = HotspotPickerText.TITLE, subtitle = subtitle, icon = Icons.Default.WifiFind) {
        RowAction(action, enabled = enabled, onClick = {
            open = true
            logInfo("[UI_ACTION] Hotspot picker opened${if (start == HotspotDialogFlow.Start.TYPED) " at the name to type" else ""}", tag = "UI")
        })
    }
    if (open) HotspotDialog(start, list, entry, send, onClose = { open = false })
}

/**
 * What the list shows, kept for the dialog's life: Back to the list finds it as it was, nothing asked again. [reply] the
 * adapter's last answer, [heard] the last one with a list, a scan under way ([scanning]; the driver's forced one, [forced],
 * CarPlay restarting meanwhile where a phone was in it, [restarts]), and Scan anyway's question showing ([asking]).
 */
@Stable
private class ListState {
    var reply by mutableStateOf<Reply?>(null)
    var heard by mutableStateOf<Reply.Answer?>(null)
    var scanning by mutableStateOf(false)
    var forced by mutableStateOf(false)
    var restarts by mutableStateOf(true)
    var asking by mutableStateOf(false)

    /** An answer: shown, a list with it kept (an answer without one leaves the one before), the scan's wait over. */
    fun take(r: Reply) {
        reply = r
        if (r is Reply.Answer && r.showsList) heard = r
        scanning = false
        if (r != Reply.LinkLost) forced = false
    }
}

/**
 * The hotspot dialog's steps ([HotspotDialogFlow]): the list ([NetworkPickerDialog], with Scan anyway's question in its place
 * when asked); a network ([NetworkStepDialog]: picked, with its password and Send, or typed); the send, then its answer
 * ([AnsweredDialog]). The list, the typed name and the password live here, across the steps: Back finds the list as it was and
 * a name as typed; the password goes to the send and is cleared, and with each network picked and each Back. The list asks
 * the adapter only from a [HotspotDialogFlow.Start.LIST] start ([list] null: there is none, the set-up over the adapter's
 * set-up Wi-Fi): LAST at once (and one FRESH when it has no list), Refresh's FRESH, Scan anyway's FORCE, and LAST once a
 * dropped session is back; all on this dialog's scope, whatever step shows.
 */
@Composable
internal fun HotspotDialog(
    start: HotspotDialogFlow.Start,
    list: HotspotListSide?,
    entry: HotspotEntrySide,
    send: HotspotSend,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    // Where it opened, for its life: a scan that drops the session makes the row's start the typed name for a while, and the
    // list mustn't be asked for anew when the session is back (only its scan's outcome is).
    val opened = remember { if (list == null) HotspotDialogFlow.Start.TYPED else start }
    var step by remember { mutableStateOf(HotspotDialogFlow.opening(opened)) }
    var typed by remember { mutableStateOf(entry.nameRule(entry.kept)) }
    var password by remember { mutableStateOf("") }
    val state = remember { ListState() }
    if (opened == HotspotDialogFlow.Start.LIST && list != null) ListUpkeep(state, list)
    val go: (HotspotDialogFlow.Step?) -> Unit = { next ->
        password = ""
        if (next == null) onClose() else step = next
    }
    when (val s = step) {
        HotspotDialogFlow.Step.List ->
            ListStep(state, list ?: return, scope, onClose = onClose, onTypeIt = {
                logInfo("[UI_ACTION] Hotspot picker: not listed, its name to type", tag = "UI")
                go(HotspotDialogFlow.typeIt())
            }) { e ->
                logInfo(HotspotNetworks.pickLine(e), tag = "UI")
                HotspotDialogFlow.pick(e)?.let(go)
            }
        is HotspotDialogFlow.Step.Network, is HotspotDialogFlow.Step.Sending -> {
            // One call site for both, so the step's own state (the eye, its focus) holds while the answer is awaited.
            val network = (s as? HotspotDialogFlow.Step.Sending)?.network ?: s as HotspotDialogFlow.Step.Network
            val fields = NetworkFields(typed, password, onTyped = { typed = entry.nameRule(it) }, onPassword = { password = it })
            NetworkStepDialog(network, entry, fields, sending = s is HotspotDialogFlow.Step.Sending, onCancel = onClose, onBack = {
                logInfo("[UI_ACTION] Hotspot picker: back to the list", tag = "UI")
                go(HotspotDialogFlow.back(network))
            }) {
                val sending = HotspotDialogFlow.Step.Sending(network)
                val name = network.picked?.text ?: WifiLinkProvisioning.fieldName(typed, null)
                val given = password
                password = ""
                step = sending
                scope.launch { go(HotspotDialogFlow.answered(sending, send.send(name, network.picked?.text, given))) }
            }
        }
        is HotspotDialogFlow.Step.Answered -> AnsweredDialog(s, entry.title, onOk = onClose) { go(HotspotDialogFlow.back(s)) }
    }
}

/**
 * The list's asking, for the dialog's life: LAST as it opens (with no list, one FRESH: [opening]), and LAST again once the
 * session is back after one went away mid-scan (a scan can drop a Wi-Fi link): the scan's outcome is asked for.
 */
@Composable
private fun ListUpkeep(
    state: ListState,
    list: HotspotListSide,
) {
    val callNow by rememberUpdatedState(list.callActive)
    LaunchedEffect(list.source) { state.take(list.source.opening({ callNow }) { state.scanning = true }) }
    LaunchedEffect(list.available) {
        val now = HotspotNetworks.State.of(state.reply, state.scanning, listed = state.heard?.seen?.isNotEmpty() == true, state.forced)
        if (!list.available || now.refresh != Refresh.LAST) return@LaunchedEffect
        state.reply = null
        state.take(list.source.last { state.scanning = true })
    }
}

/**
 * The list while it shows ([NetworkPickerDialog]), or Scan anyway's question in its place: its yes sends FORCE, its outcome
 * awaited on the dialog's [scope], CarPlay restarting meanwhile where a phone was in it ([HotspotListSide.phoneInCarPlay]
 * at the yes: the phone's leaving as the AP goes down doesn't change the line). Refresh sends FRESH, or LAST after a dropped
 * session. One log line each time what the list shows changes: counts and the state.
 */
@Suppress("LongParameterList") // the list's state, its side and scope, and the list's three ways out
@Composable
private fun ListStep(
    state: ListState,
    list: HotspotListSide,
    scope: CoroutineScope,
    onClose: () -> Unit,
    onTypeIt: () -> Unit,
    onPick: (HotspotNetworks.Entry) -> Unit,
) {
    val entries = remember(state.heard, list.on) { state.heard?.let { HotspotNetworks.entries(it.seen, list.on) }.orEmpty() }
    val shown = HotspotNetworks.State.of(state.reply, state.scanning, listed = entries.isNotEmpty(), state.forced)
    val scanAnyway = ScanAnyway.of(shown, list.available, list.callActive)
    // The question goes once the forced scan can't be asked for: a call, the session gone, another answer.
    LaunchedEffect(scanAnyway) { if (scanAnyway != ScanAnyway.OFFERED) state.asking = false }
    val line = HotspotNetworks.logLine(entries, shown).takeIf { shown != HotspotNetworks.State.ASKING }
    LaunchedEffect(line) { line?.let { logInfo(it, tag = "UI") } }
    if (state.asking) {
        ScanAnywayDialog(list.phoneInCarPlay, onDismiss = { state.asking = false }) {
            state.asking = false
            logInfo(HotspotNetworks.scanAnywayLine(list.phoneInCarPlay), tag = "UI")
            state.forced = true
            state.restarts = list.phoneInCarPlay
            state.scanning = true
            scope.launch { state.take(list.source.force { state.scanning = true }) }
        }
    } else {
        val fresh = shown.refresh == Refresh.FRESH
        val view = PickerView(shown, entries, state.heard?.ageSeconds, list.available && shown.refresh.asks, scanAnyway, list.phoneInCarPlay, state.restarts)
        NetworkPickerDialog(view, onPick, onClose, onScanAnyway = { state.asking = true }, onTypeIt = onTypeIt) {
            logInfo("[UI_ACTION] Hotspot picker: Refresh (${if (fresh) "a scan by the adapter" else "its last look"})", tag = "UI")
            if (fresh) state.scanning = true else state.reply = null
            scope.launch { state.take(if (fresh) list.source.scan { state.scanning = true } else list.source.last { state.scanning = true }) }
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
 * The list as a dialog ([CarlinkDialog]): what it says over the networks ([view], in order), a row each to tap; one the
 * hotspot link can't take is dimmed, says why, and takes no tap. Under them, "Not listed? Type its name." ([onTypeIt]), the
 * way for a hotspot the list doesn't show. Cancel and Refresh ([onRefresh]), with the note that a scan may pause CarPlay; OK
 * alone where Refresh can't help (no station, firmware without the scan, or the adapter's CarPlay Wi-Fi up with no link
 * stored), there with Scan anyway ([onScanAnyway]) and its cost beside it ([ScanAnywayRow]).
 */
@Suppress("LongParameterList") // what the list shows, then its five ways on
@Composable
internal fun NetworkPickerDialog(
    view: PickerView,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
    onScanAnyway: () -> Unit,
    onTypeIt: () -> Unit,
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
        SettingsGroup(modifier = Modifier.padding(top = 24.dp)) {
            view.entries.forEach { e ->
                NetworkRow(e) { onPick(e) }
                GroupDivider()
            }
            SettingRow(
                title = HotspotPickerText.TYPE_IT,
                icon = Icons.Default.Edit,
                modifier = Modifier.clickable(role = Role.Button, onClick = onTypeIt),
            )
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
 * colour) or the adapter holds it; a tap moves to it, one the hotspot link can't take excepted.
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
internal fun bars(level: Int): ImageVector =
    when (level) {
        0 -> Icons.Default.SignalWifi0Bar
        1 -> Icons.Default.NetworkWifi1Bar
        2 -> Icons.Default.NetworkWifi2Bar
        3 -> Icons.Default.NetworkWifi3Bar
        else -> Icons.Default.SignalWifi4Bar
    }
