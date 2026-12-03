package com.carlink.ui.settings

import androidx.compose.foundation.clickable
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
import com.carlink.link.HotspotRefresh
import com.carlink.logging.logInfo
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.OnSettingsHidden
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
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
 * goes away mid-scan keeps the list on screen, and its outcome is asked for once the session is back; one that goes away
 * with the adapter's busy word on screen leaves the list at its no-session line instead (Refresh can't force a scan
 * without a session), and once it is back the list asks LAST, never FORCE by itself. Where the adapter is
 * busy, as where it can't scan beside its CarPlay Wi-Fi with no link stored (a new owner's first set-up; with no link that
 * Wi-Fi is up for as long as Carlink is connected, phone or no phone, enigy/ocbm c55b93d as built), Refresh scans anyway
 * (the owner, 1 Dec: "I would rather supersede the existing connection and interrupt CarPlay than cause confusion to the user
 * on why it's busy. Can we just make the Refresh button override the 'busy' adapter?"): its one tap has the adapter take
 * CarPlay's Wi-Fi down, scan, and bring it back (FORCE), asked again by itself while the adapter stays busy, up to 30 s
 * ([HotspotRefresh]), no question after it, its cost said under Refresh before the tap: a phone in CarPlay restarts (about 20
 * seconds without it), with none nothing is interrupted. A Refresh that meets a busy adapter forces the scan the same way.
 * Never during a phone call, and never as the list opens: a busy answer then waits for the driver's Refresh. Scan anyway's
 * own button went on 1 Dec. The dialog is parked-only. No name and no password in a log line.
 */

/** A network the hotspot link can't take, dimmed in the list. */
private const val NOT_OFFERED_ALPHA = 0.5f

/**
 * The list's side of the dialog: where its networks come from ([source], the adapter's own scan), whether that adapter can be
 * asked now ([available]: a session whose adapter has CAP_WIFI_SCAN), a phone call on ([callActive]: Refresh's scan anyway,
 * which restarts a phone's CarPlay, waits), a phone in CarPlay now ([phoneInCarPlay]: what scanning anyway costs), the
 * network the head unit is on ([on], marked and first; [com.carlink.link.HeadUnitWifi.currentSsid]), and how Refresh asks a
 * busy adapter again ([forcing]: about once a second for 30 s; short in tests).
 */
internal class HotspotListSide(
    val source: HotspotNetworks.Source,
    val available: Boolean,
    val callActive: Boolean,
    val phoneInCarPlay: Boolean,
    val on: String?,
    val forcing: HotspotRefresh.Timing = HotspotRefresh.Timing(),
) {
    override fun toString(): String = "HotspotListSide(available=$available, callActive=$callActive, phoneInCarPlay=$phoneInCarPlay)"
}

/**
 * The network step's side: its [title] and Send's label ([sendLabel]: Send, or Set up for the set-up over the adapter's set-up
 * Wi-Fi), the hotspot the adapter took last ([kept]: the typed name starts as it, for a send again), whether Android reports
 * 5 GHz on this head unit ([fiveGhz]: a network heard on 5 GHz only gets the hint), the typed name's apostrophes in the
 * form of the networks the head unit is on and sees ([nameRule]: [WifiLinkProvisioning.hotspotName]), and what Send then
 * does beyond the send, said before the tap ([note]: that CarPlay restarts on the link, where it will; null for nothing).
 */
@Suppress("LongParameterList") // the step's words, the name's start, the band's hint, Send's note and the name's rule
internal class HotspotEntrySide(
    val title: String,
    val sendLabel: String,
    val kept: String = "",
    val fiveGhz: Boolean = true,
    val note: String? = null,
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
 * adapter's last answer, [heard] the last one with a list, and a scan under way ([scanning]; Refresh's forced one, [forced],
 * CarPlay restarting meanwhile where a phone was in it, [restarts]).
 */
@Stable
private class ListState {
    var reply by mutableStateOf<Reply?>(null)
    var heard by mutableStateOf<Reply.Answer?>(null)
    var scanning by mutableStateOf(false)
    var forced by mutableStateOf(false)
    var restarts by mutableStateOf(true)

    /** Refresh's ask under way, on the dialog's scope: one a tap. Nothing draws it, so it isn't state. */
    var refreshing: Job? = null

    /**
     * An answer: shown, a list with it kept (an answer without one leaves the one before), the scan's wait over. A forced
     * scan Carlink withheld ([Reply.Withheld]: a call came first) leaves the adapter's word as it was.
     */
    fun take(r: Reply) {
        if (r !is Reply.Withheld) reply = r
        if (r is Reply.Answer && r.showsList) heard = r
        scanning = false
        if (r != Reply.LinkLost) forced = false
    }
}

/**
 * The hotspot dialog's steps ([HotspotDialogFlow]): the list ([NetworkPickerDialog]); a network ([NetworkStepDialog]: picked,
 * with its password and Send, or typed); the send, then its answer ([AnsweredDialog]). The list, the typed name and the
 * password live here, across the steps: Back finds the list as it was and a name as typed; the password goes to the send and
 * is cleared, and with each network picked and each Back. The list asks the adapter only from a
 * [HotspotDialogFlow.Start.LIST] start ([list] null: there is none, the set-up over the adapter's set-up Wi-Fi): LAST at
 * once (and one FRESH when it has no list), Refresh's FRESH or FORCE ([HotspotRefresh]), and LAST once a dropped session is
 * back; all on this dialog's scope, whatever step shows, Refresh's asks reading the list's side as it is then ([list] now:
 * a call that starts, a phone that leaves).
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
    // The list's side as it is now, for Refresh's asks, which outlive the step that started them.
    val liveSide by rememberUpdatedState(list)
    if (opened == HotspotDialogFlow.Start.LIST && list != null) ListUpkeep(state, list)
    val go: (HotspotDialogFlow.Step?) -> Unit = { next ->
        password = ""
        if (next == null) onClose() else step = next
    }
    when (val s = step) {
        HotspotDialogFlow.Step.List -> {
            val side = list ?: return
            val onRefresh: (Refresh) -> Unit = { kind -> state.refresh(kind, scope) { liveSide ?: side } }
            ListStep(state, side, onRefresh, onClose = onClose, onTypeIt = {
                logInfo("[UI_ACTION] Hotspot picker: not listed, its name to type", tag = "UI")
                go(HotspotDialogFlow.typeIt())
            }) { e ->
                logInfo(HotspotNetworks.pickLine(e), tag = "UI")
                HotspotDialogFlow.pick(e)?.let(go)
            }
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
 * session is back after one went away (a scan can drop a Wi-Fi link): the scan's outcome is asked for, or the adapter's
 * word now. The adapter's busy word with no session ([HotspotNetworks.busyWithoutSession]: as the session goes, or an
 * answer that came after it went) gives way to the list's no-session line, Refresh having no session to force a scan
 * over; LAST as the session is back, and the usual rules after its answer, never FORCE by itself. A session that goes
 * away again before LAST's answer leaves the list at that line, so its return asks again.
 */
@Composable
private fun ListUpkeep(
    state: ListState,
    list: HotspotListSide,
) {
    val callNow by rememberUpdatedState(list.callActive)
    LaunchedEffect(list.source) { state.take(list.source.opening({ callNow }) { state.scanning = true }) }
    LaunchedEffect(list.available, state.reply) {
        if (HotspotNetworks.busyWithoutSession(state.reply, list.available)) state.reply = Reply.NoSession
    }
    LaunchedEffect(list.available) {
        val now = HotspotNetworks.State.of(state.reply, state.scanning, listed = state.heard?.seen?.isNotEmpty() == true, state.forced)
        if (!list.available || now.refresh != Refresh.LAST) return@LaunchedEffect
        state.reply = null
        try {
            state.take(list.source.last { state.scanning = true })
        } finally {
            // The session away again before the answer: the list says so, and its return asks again.
            if (state.reply == null) state.take(Reply.NoSession)
        }
    }
}

/**
 * The list while it shows ([NetworkPickerDialog]), Refresh's tap given to [onRefresh] with what it does as the list shows it
 * ([HotspotNetworks.State.refresh]). Where Refresh would scan anyway, it waits during a phone call, "Not during a call."
 * under it. One log line each time what the list shows changes: counts and the state.
 */
@Suppress("LongParameterList") // the list's state, its side and Refresh, and the list's three ways out
@Composable
private fun ListStep(
    state: ListState,
    list: HotspotListSide,
    onRefresh: (Refresh) -> Unit,
    onClose: () -> Unit,
    onTypeIt: () -> Unit,
    onPick: (HotspotNetworks.Entry) -> Unit,
) {
    val entries = remember(state.heard, list.on) { state.heard?.let { HotspotNetworks.entries(it.seen, list.on) }.orEmpty() }
    val shown = HotspotNetworks.State.of(state.reply, state.scanning, listed = entries.isNotEmpty(), state.forced)
    val scanAnyway = ScanAnyway.of(shown, list.available, list.callActive)
    val line = HotspotNetworks.logLine(entries, shown).takeIf { shown != HotspotNetworks.State.ASKING }
    LaunchedEffect(line) { line?.let { logInfo(it, tag = "UI") } }
    val canRefresh = list.available && shown.refresh.asks && scanAnyway != ScanAnyway.NOT_DURING_CALL
    val view = PickerView(shown, entries, state.heard?.ageSeconds, canRefresh, scanAnyway, list.phoneInCarPlay, state.restarts)
    NetworkPickerDialog(view, onPick, onClose, onTypeIt = onTypeIt) { onRefresh(shown.refresh) }
}

/**
 * Refresh's tap ([kind]: what it does as the list showed it), on the dialog's [scope], so a step shown meanwhile doesn't cut
 * it: LAST after a dropped session; else [HotspotRefresh], a FRESH that forces the scan by itself should the adapter answer
 * busy, or ([Refresh.FORCE]: the list's last answer busy) the FORCE at once, asked again while the adapter stays busy, up
 * to 30 s. Its first FORCE logs once ([HotspotNetworks.forcedLine]) and the list says the forced scan runs from then, CarPlay
 * restarting where a phone was in it as it went (the phone's leaving as the AP goes down doesn't change the line). [live]:
 * the list's side as it is now, a call or a phone that came or went since the tap. One ask a tap: a second tap before the
 * list redraws (a slow frame) finds the first under way, and sends and logs nothing.
 */
private fun ListState.refresh(
    kind: Refresh,
    scope: CoroutineScope,
    live: () -> HotspotListSide,
) {
    if (!kind.asks || refreshing?.isActive == true) return
    val side = live()
    val what =
        when (kind) {
            Refresh.LAST -> "its last look"
            Refresh.FORCE -> "the adapter busy, so a forced scan"
            else -> "a scan by the adapter"
        }
    logInfo("[UI_ACTION] Hotspot picker: Refresh ($what)", tag = "UI")
    if (kind == Refresh.LAST) {
        reply = null
        refreshing = scope.launch { take(side.source.last { scanning = true }) }
        return
    }
    scanning = true
    val asks = HotspotRefresh(side.source, side.forcing) { logInfo(it, tag = "UI") }
    refreshing =
        scope.launch {
            val r =
                asks.refresh(kind == Refresh.FORCE, callActive = { live().callActive }, onScanning = { scanning = true }) {
                    val phone = live().phoneInCarPlay
                    logInfo(HotspotNetworks.forcedLine(phone), tag = "UI")
                    forced = true
                    restarts = phone
                    scanning = true
                }
            take(r)
        }
}

/**
 * The list's first answer as it opens: LAST, and with no list at all one scan of the adapter's own ([HotspotNetworks.freshOnOpen]),
 * so the first open shows the list, or the adapter's real word (busy: Refresh scans anyway, said under it), never "hears no
 * networks" for an adapter that hasn't looked. Not while [callActive]: a scan pauses CarPlay for its seconds, and Refresh
 * stays the driver's own. [onScanning] as the adapter scans. Never FORCE: no CarPlay restart just for opening the list.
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
 * What the list shows: its [state] and [entries], how old the adapter's list is ([ageSeconds]), whether Refresh is live
 * ([canRefresh]), whether it scans anyway ([scanAnyway]: offered, not during a call, or not where the adapter isn't busy)
 * and what that costs now ([phoneInCarPlay]: a phone is in CarPlay, which it restarts), and whether the forced scan under
 * way restarts CarPlay ([carPlayRestarts]: a phone was in CarPlay when it was asked for).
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
 * way for a hotspot the list doesn't show. Cancel and Refresh ([onRefresh]), with what Refresh does said under the line
 * ([HotspotPickerText.refreshNote]): a scan that may pause CarPlay, or where the adapter is busy a scan anyway and what it
 * costs (during a call Refresh waits, and says why); OK alone where Refresh can't help (no station, firmware without the
 * scan, or the adapter still busy after Refresh's forced scan).
 */
@Composable
internal fun NetworkPickerDialog(
    view: PickerView,
    onPick: (HotspotNetworks.Entry) -> Unit,
    onClose: () -> Unit,
    onTypeIt: () -> Unit,
    onRefresh: () -> Unit,
) {
    val refreshShown = view.state.refresh != Refresh.NONE
    CarlinkDialog(
        title = HotspotPickerText.DIALOG_TITLE,
        text = HotspotPickerText.stateLine(view.state, view.entries.isNotEmpty(), view.ageSeconds, carPlayRestarts = view.carPlayRestarts),
        confirmLabel = if (refreshShown) HotspotPickerText.REFRESH else HotspotPickerText.OK,
        onConfirm = if (refreshShown) onRefresh else onClose,
        onDismiss = onClose,
        icon = Icons.Default.WifiFind,
        dismissLabel = if (refreshShown) HotspotPickerText.CANCEL else null,
        confirmEnabled = !refreshShown || view.canRefresh,
    ) {
        HotspotPickerText.refreshNote(view.state, view.canRefresh, view.scanAnyway, view.phoneInCarPlay)?.let {
            Text(
                it,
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
