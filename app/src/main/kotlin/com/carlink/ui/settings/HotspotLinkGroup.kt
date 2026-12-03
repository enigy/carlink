package com.carlink.ui.settings

import android.content.Context
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.carlink.CarlinkManager
import com.carlink.callui.CallRoster
import com.carlink.link.HeadUnitWifi
import com.carlink.link.LinkNetwork
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.logging.logInfo
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.components.OnSettingsHidden
import com.carlink.ui.components.WhileSettingsShows
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The hotspot link's set-up (the original design, offered again in round 3: the adapter and the head unit both join a
 * hotspot, a phone's, the vehicle's own or another device's; the owner, 30 Nov: "Hotspot", not "iPhone hotspot"): the row
 * that opens the hotspot dialog, what the adapter and the last search say, and the set-up over the adapter's set-up network
 * while that is offered ([SETUP_NETWORK_OFFERED]: off from 4.00).
 * [WifiLinkGroup] shows it when the driver picks the hotspot. Round 1's, with what round 3 adds: the Wi-Fi link's mode named
 * above it instead of here, and a send that replaces the AP link names the network to forget. No band row: the device serving
 * the hotspot sets its band, and the dialog shows the bands the adapter hears each network on, with the hint where this head
 * unit likely needs 2.4 GHz (the row of 28 Nov, words only, went on 30 Nov; the owner: "There's no need for that").
 * Since 30 Nov (the owner: try both forms) an apostrophe in a typed name takes the form of the network
 * the head unit is on or sees, as the field shows it and as it is sent, and an iPhone's when there is none
 * ([WifiLinkProvisioning.hotspotName]); the name is picked from the networks the adapter hears (the owner: "why not just
 * offer a wifi scan and pick the wifi name that the user wants?"), sent exactly as that network has it; and the name and
 * password are given in the dialog, not here (the owner: "instead of the password picker being in the panel, let's bring it
 * into the wifi picker popup. So it flows more naturally"): the row says which hotspot is set up and opens the dialog
 * ([HotspotPickerRow]); with no session, the set-up over the set-up network, while offered, opens it at the name to type.
 */

/** How often the hotspot's set-up reads again the names of the networks this head unit is on and sees. */
private const val NAMES_POLL_MS = 5_000L

/**
 * The row that opens the hotspot dialog (Choose, or Change once a hotspot is set up here) with what it says
 * ([HotspotPickerText.summaryLine]: a send's outcome while it stands), what the adapter and the last search say, and with no
 * session the set-up over the adapter's set-up network while offered ([SETUP_NETWORK_OFFERED]). The dialog's Send
 * ([sessionSend]) runs on this scope, so a dialog closed mid-send doesn't cut it, and its outcome stays under the row. Where
 * a send taken now restarts CarPlay on the link by itself ([restarts]), the dialog says so before Send.
 */
@Suppress("LongParameterList") // the group's state, handed down whole
@Composable
internal fun HotspotSetUp(
    carlinkManager: CarlinkManager,
    live: SettingsLiveState,
    settings: WifiLinkSettings,
    busy: Boolean,
    outcome: String?,
    restarts: Boolean,
    onOutcome: (SetUpOutcome?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val info by carlinkManager.wifiSetup.info.collectAsState()
    val miss by carlinkManager.wifiMiss.collectAsState()
    val linkedOver by carlinkManager.linkedOver.collectAsState()
    val names = headUnitNames()
    // The band is the hotspot's device's to set; Android's word on 5 GHz only shapes the dialog's hint for a network heard on
    // 5 GHz alone ([HotspotPickerText.entryHints]).
    val fiveGhz = remember { HeadUnitWifi.fiveGhz(context) }
    val blocked = WifiLinkText.blocked(live.wifiLinkSupported, info.takeIf { live.box.adapterConnected })
    // A typed name's apostrophes in the form of the networks the head unit is on and sees, else the hotspot set up.
    val nameRule: (String) -> String = { WifiLinkProvisioning.hotspotName(it, names.on, names.scanned, settings.ssid) }
    val kept = settings.ssid.takeIf { settings.hotspotLink }
    // Said in the dialog before Send, where a send taken now restarts CarPlay on the link by itself.
    val note = RouteText.RESTARTS_AFTER.takeIf { restarts }
    LiveHotspotPicker(
        carlinkManager,
        live,
        subtitle = if (busy) HotspotPickerText.SENDING else outcome ?: HotspotPickerText.summaryLine(blocked, live.parked, live.hotspotScanSupported, kept),
        action = if (kept != null) HotspotPickerText.CHANGE else HotspotPickerText.CHOOSE,
        enabled = live.parked && !busy && blocked == null,
        on = names.on,
        entry = HotspotEntrySide(HotspotPickerText.SEND_TITLE, HotspotPickerText.SEND, settings.ssid, fiveGhz, note, nameRule),
        send = sessionSend(carlinkManager, context, scope, settings, onOutcome),
    )
    StateLines(WifiLinkText.stateLines(settings, info.takeIf { live.box.adapterConnected }, miss, linkedOver?.route, live.bridgeInstalled, names.on))
    // M3: with no session to send over, the adapter's own set-up network, its hotspot given in the dialog, while offered
    // (SETUP_NETWORK_OFFERED).
    if (blocked == WifiLinkSetup.Sent.NO_SESSION) {
        val entry = HotspotEntrySide(WifiLinkText.SETUP_NETWORK_TITLE, ApLinkText.SET_UP_ACTION, settings.ssid, fiveGhz, nameRule = nameRule)
        HotspotSetupNetworkRow(SetupNetworkSide.of(carlinkManager), live.parked, enabled = live.parked && !busy, entry)
    }
}

/**
 * The dialog's Send over the live session ([CarlinkManager.sendHotspotLink]), as the panel's Send did: the name in the form
 * sent ([nameToSend]), the same request, the same words for its outcome ([WifiLinkText.sentOutcome]: over USB, Carlink
 * restarting CarPlay on the link by itself, or, where it doesn't, what gets Wi-Fi back), which also go under the row
 * ([onOutcome]). On [scope], the panel's: a dialog closed meanwhile doesn't cut it, and the send and the restart run on the
 * manager's. The AP link a send replaces is worked out before it: the head unit may still join that network.
 */
private fun sessionSend(
    carlinkManager: CarlinkManager,
    context: Context,
    scope: CoroutineScope,
    settings: WifiLinkSettings,
    onOutcome: (SetUpOutcome?) -> Unit,
) = HotspotSend { typed, picked, password ->
    val leftAp = settings.apName.takeIf { settings.apLink }
    onOutcome(null)
    scope
        .async {
            val sending = nameToSend(context, typed, settings.ssid, password, picked)
            val answer = carlinkManager.sendHotspotLink(sending, password)
            val sent = answer.sent
            val offHotspot = offHotspotNow(context, sending)
            val outcome = WifiLinkText.sentOutcome(answer, sending, leftAp, offHotspot)
            onOutcome(outcome)
            logInfo("[UI_ACTION] Wi-Fi link sent: $sent, restart ${answer.restart}${if (leftAp != null) " (in place of the adapter's Wi-Fi)" else ""}", tag = "UI")
            val line = outcome.line(carlinkManager.linkRestart.status.value, offHotspot)
            HotspotDialogFlow.Outcome(line, taken = sent == WifiLinkSetup.Sent.SENT || sent == WifiLinkSetup.Sent.SENT_RECONNECTING)
        }.await()
}

/**
 * The hotspot's row ([HotspotPickerRow]) over the live session: the adapter's own scan ([CarlinkManager.hotspotScan]) while
 * that adapter lists networks (the dialog opens at the list; at the name to type otherwise), and whether a phone call is on,
 * so Refresh's scan anyway, which restarts a phone's CarPlay, waits: the call pane's state at once (a call ringing in),
 * beside Settings' poll ([SettingsLiveState.callActive]), which also sees a call's audio. Whether a phone is in CarPlay
 * ([SettingsLiveState.phoneInCarPlay]) sets what Refresh says scanning anyway costs.
 */
@Suppress("LongParameterList") // the manager and Settings' state, then the row's words, its gate, the head unit's network and the dialog's
@Composable
private fun LiveHotspotPicker(
    carlinkManager: CarlinkManager,
    live: SettingsLiveState,
    subtitle: String,
    action: String,
    enabled: Boolean,
    on: String?,
    entry: HotspotEntrySide,
    send: HotspotSend,
) {
    val call by carlinkManager.callPresentationFlow.collectAsState()
    val listed = live.hotspotScanSupported == true
    HotspotPickerRow(
        subtitle = subtitle,
        action = action,
        enabled = enabled,
        parked = live.parked,
        start = if (listed) HotspotDialogFlow.Start.LIST else HotspotDialogFlow.Start.TYPED,
        list = HotspotListSide(carlinkManager.hotspotScan, listed, live.callActive || call != CallRoster.Presentation.None, live.phoneInCarPlay, on),
        entry = entry,
        send = send,
    )
}

/**
 * The networks this head unit is on and sees, read again while the set-up shows in an open Settings (the driver may join
 * the hotspot meanwhile; the set-up stays composed while Settings is closed): a typed name's apostrophes take their form
 * ([WifiLinkProvisioning.hotspotName]). Never logged.
 */
@Composable
private fun headUnitNames(): HeadUnitWifi.Names {
    val context = LocalContext.current
    var names by remember { mutableStateOf(HeadUnitWifi.Names()) }
    WhileSettingsShows(on = true, everyMs = NAMES_POLL_MS) { names = withContext(Dispatchers.IO) { HeadUnitWifi.names(context) } }
    return names
}

/**
 * [typed] (checked already) as the adapter is sent it ([WifiLinkProvisioning.hotspotName]): the network picked from the list
 * ([picked]) while the name is its; else its apostrophes in the form of the network this head unit is on or sees now, read
 * off the main thread, else of the hotspot the adapter took last ([kept]), else an iPhone's. [typed] itself should that form
 * be a name Carlink can't send.
 */
private suspend fun nameToSend(
    context: Context,
    typed: String,
    kept: String,
    password: String,
    picked: String?,
): String {
    val names = withContext(Dispatchers.IO) { HeadUnitWifi.names(context) }
    return WifiLinkProvisioning.hotspotName(typed, names.on, names.scanned, kept, picked).takeIf { WifiLinkProvisioning.problem(it, password) == null } ?: typed
}

/**
 * After a send taken over USB: whether the head unit is off the hotspot [ssid] now ([LinkNetwork.offHotspot]), so the line
 * says to join it before Reset connection gets Wi-Fi back, where Carlink doesn't restart CarPlay by itself. Read off the
 * main thread: binder calls.
 */
private suspend fun offHotspotNow(
    context: Context,
    ssid: String,
): Boolean = withContext(Dispatchers.IO) { LinkNetwork.offHotspot(HeadUnitWifi.onWifi(context), HeadUnitWifi.currentSsid(context), ssid) }

/**
 * The set-up over the adapter's set-up network (no session to send over): its row says where the last run stands, and Set up
 * opens the hotspot dialog at the name to type ([entry]: its title and Set up); the dialog's Set up starts the run on this
 * row's scope and closes, the row and the code's question ([SetupCodeDialog]) taking it on from there (parked only). The name's
 * form is decided before Carlink joins the set-up network, while the head unit may be on the hotspot. Nothing at all while
 * it isn't [offered] ([SETUP_NETWORK_OFFERED]).
 */
@Composable
internal fun HotspotSetupNetworkRow(
    side: SetupNetworkSide,
    parked: Boolean,
    enabled: Boolean,
    entry: HotspotEntrySide,
    offered: Boolean = SETUP_NETWORK_OFFERED,
) {
    if (!offered) return
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val phase by side.setup.phase.collectAsState()
    val result by side.setup.result.collectAsState()
    val confirm by side.setup.confirm.collectAsState()
    val running = phase != SetupOverNetwork.Phase.IDLE && phase != SetupOverNetwork.Phase.DONE
    // The hotspot the last run sent, for its line ("Sent. The adapter joins ...").
    var sent by remember { mutableStateOf(entry.kept) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(parked) { if (!parked) open = false }
    OnSettingsHidden { open = false }
    GroupDivider()
    SettingRow(title = WifiLinkText.SETUP_NETWORK_TITLE, subtitle = WifiLinkText.setupNetworkLine(phase, result, sent), icon = Icons.Default.WifiTethering) {
        RowAction(ApLinkText.SET_UP_ACTION, enabled = enabled && !running, onClick = {
            open = true
            logInfo("[UI_ACTION] Set up over the adapter's Wi-Fi: the hotspot to give", tag = "UI")
        })
    }
    if (open) {
        HotspotDialog(HotspotDialogFlow.Start.TYPED, null, entry, onClose = { open = false }, send = { typed, picked, password ->
            scope.launch {
                val sending = nameToSend(context, typed, side.kept(), password, picked)
                sent = sending
                val r = side.runHotspot(sending, password)
                logInfo("[UI_ACTION] Set up over the adapter's Wi-Fi: $r", tag = "UI")
            }
            HotspotDialogFlow.Outcome("", taken = false, handedOver = true)
        })
    }
    confirm?.let { asked -> SetupCodeDialog(asked) { match -> side.setup.answer(match) } }
}
