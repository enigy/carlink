package com.carlink.ui.settings

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.NetworkWifi
import androidx.compose.material.icons.filled.SignalWifiConnectedNoInternet4
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.filled.WifiTethering
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.carlink.CarlinkManager
import com.carlink.link.AdapterLink
import com.carlink.link.ApBand
import com.carlink.link.ConnectOrder
import com.carlink.link.HeadUnitWifi
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.WhileSettingsShows
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** How often the group asks the adapter for its `wifi_link` while it shows and a session is up. */
private const val INFO_POLL_MS = 3_000L

/**
 * Whether Settings offers the set-up over the adapter's set-up Wi-Fi ("Set up over the adapter's Wi-Fi", M3:
 * [SetupOverNetwork]) in either Wi-Fi mode while Carlink has no session with the adapter. Off from Carlink 4.00, the owner's
 * decision of 2 Dec 2026: "hide that row. That's an edge use case that I think we do not have to worry about at this time."
 * On the adapters OCBM ships on, with the NXP IW416 radio, the set-up Wi-Fi runs on 2.4 GHz, where that radio sends nothing
 * until a Wi-Fi link exists, so a first set-up with no USB can't work there (README, "The first set-up needs USB"). Off,
 * neither mode shows the row, its Set up, its dialog or the code's question ([HotspotSetupNetworkRow], [ApSetupNetworkRow]);
 * the set-up's code, its words and its tests stay as they are. Turn it on once the firmware's set-up Wi-Fi is heard.
 */
internal const val SETUP_NETWORK_OFFERED = false

/**
 * The set-up over the adapter's set-up Wi-Fi as its rows ([HotspotSetupNetworkRow], [ApSetupNetworkRow]) take it from
 * [CarlinkManager] ([of]): where a run stands ([setup]: its phase, its result and the code's question), the hotspot the
 * adapter took last ([kept]), and each mode's run, on the manager's scope ([runHotspot], [runAp]).
 */
internal class SetupNetworkSide(
    val setup: SetupOverNetwork,
    val kept: () -> String,
    val runHotspot: suspend (ssid: String, password: String) -> SetupOverNetwork.Result,
    val runAp: suspend (band: ApBand) -> SetupOverNetwork.Result,
) {
    companion object {
        fun of(m: CarlinkManager): SetupNetworkSide = SetupNetworkSide(m.setupNetwork, { m.wifiLink.current.ssid }, m::setUpOverSetupNetwork, m::setUpApOverSetupNetwork)
    }
}

/**
 * Settings › Adapter Config › Adapter connection (the Wi-Fi link plan of 23 Nov, its ADDENDUM 24, and round 3): Wi-Fi, USB
 * direct or USB bridge. Wi-Fi has two modes, side by side ([LinkModeRow]), and a new set-up picks neither: a hotspot,
 * which the adapter and the head unit both join ([HotspotSetUp]: the hotspot's name and password, sent hashed),
 * or the adapter's own Wi-Fi, which the head unit joins ([AdapterWifiSetUp]: the band, then the network's name and
 * password with the steps to join it). Either set-up goes to the adapter over whatever session Carlink has
 * ([com.carlink.link.WifiLinkSetup]), or with none over the adapter's set-up network while that is offered
 * ([SETUP_NETWORK_OFFERED]: off from 4.00); set up in one mode, the other's set-up replaces it on both sides. Offered
 * whether or not an adapter is connected (addendum 1: a driver with no bridge
 * has no session to read the capability from); the adapter's capability is checked once there is a session. Typing,
 * set-ups and the password are for parked. A driver who never chose Wi-Fi sees the choice and its line, as before, and
 * nothing else. A USB road chosen keeps the set-up here while the adapter's link is removed, and Wi-Fi chosen again sends
 * it back by itself (the owner, 1 Dec, A3; [WifiLinkSetup.followRoad]), which one line under the set-up says
 * ([WifiLinkText.RESTORED]). A set-up the adapter takes over a session on USB restarts CarPlay on the link by itself, once
 * ([LinkRestart], the owner, 2 Dec): said before the tap where it will ([LinkRestart.restartsAfterSetUp]), and where it
 * stands after, under the set-up and in the road's line, in place of the words that sent the driver to Reset connection.
 */
@Composable
internal fun WifiLinkGroup(
    carlinkManager: CarlinkManager,
    live: SettingsLiveState,
) {
    val settings by carlinkManager.wifiLink.flow.collectAsState()
    val linkedOver by carlinkManager.linkedOver.collectAsState()
    val busy by carlinkManager.wifiSetup.busy.collectAsState()
    val info by carlinkManager.wifiSetup.info.collectAsState()
    val restored by carlinkManager.wifiSetup.restored.collectAsState()
    val restart by carlinkManager.linkRestart.status.collectAsState()
    var outcome by remember { mutableStateOf<SetUpOutcome?>(null) }
    // The kept set-up sent again by Carlink itself, Wi-Fi chosen again (A3): its one line, as a set-up's outcome shows. Both
    // say where Carlink's own restart stands, while it waits or runs.
    val shown = WifiLinkText.setUpOutcome(outcome?.line(restart, live.headUnitOffLink), restored, settings, restart)
    // Whether a set-up taken now restarts CarPlay by itself: a session on USB, no phone call, parked.
    val restarts =
        LinkRestart.restartsAfterSetUp(
            sessionOnUsb = linkedOver.let { it != null && it.route != ConnectOrder.Route.WIFI },
            callOn = live.callActive,
            parked = live.parked,
        )
    // While Settings shows, with a session by the manager's own word: Settings' snapshot (live.box) stops following the
    // manager while Settings is closed, and froze at "connected" for every session after.
    WhileSettingsShows(on = linkedOver != null && settings.wifiChosen, everyMs = INFO_POLL_MS) { carlinkManager.refreshAdapterInfo() }
    // The adapter's own link with no key here (a Remove that reached only this head unit, or another's set-up): Remove
    // reaches it while connected, as Removed here's line says.
    val stray = WifiLinkText.strayLink(settings, info.takeIf { live.box.adapterConnected })
    SettingsGroup {
        AdapterConnectionRow(settings, linkedOver, live.bridgeInstalled, info.takeIf { live.box.adapterConnected }?.usbOnly, live.headUnitOffLink, restart, restarts) {
            // A line about the last set-up would read as one about the road chosen now.
            if (it != settings.link) outcome = null
            carlinkManager.chooseLink(it)
            logInfo("[UI_ACTION] Adapter connection: ${it.code}", tag = "UI")
        }
        if (settings.wifiChosen) {
            GroupDivider()
            LinkModeRow(settings) {
                // A line about the other mode's last set-up would read as this one's.
                if (it != settings.modeChoice) outcome = null
                carlinkManager.wifiLink.pickMode(it)
                val linked = settings.linkedMode
                logInfo("[UI_ACTION] Wi-Fi link mode: ${it.code}${if (linked != null && it != linked) " (set up: ${linked.code})" else ""}", tag = "UI")
            }
            when (settings.modeChoice) {
                LinkMode.HOTSPOT -> {
                    GroupDivider()
                    HotspotSetUp(carlinkManager, live, settings, busy, shown, restarts) { outcome = it }
                }
                LinkMode.AP -> {
                    GroupDivider()
                    AdapterWifiSetUp(carlinkManager, live, settings, busy, shown, restarts) { outcome = it }
                }
                null -> Unit
            }
        }
        RemoveSection(carlinkManager, settings, stray, busy, live.bridgeInstalled) { outcome = null }
    }
}

/**
 * The choice of road and its line ([WifiLinkText.connectionLine]): with a session up, the road it uses, its own and not the
 * setting's, and on USB with Wi-Fi chosen why, with the adapter's own word that its Wi-Fi link is off ([usbOnly]). With
 * Wi-Fi chosen but not set up on this head unit (the owner's 29 Nov truck test) the line says so and that Carlink uses USB
 * meanwhile, and the icon shows Wi-Fi off in the caution colour; the set-up it needs is right below. With the head unit off
 * the link's network ([offLink]), what gets Wi-Fi back starts with joining it. After a set-up of the driver's, where
 * Carlink's own restart stands ([restart]); with USB chosen and the set-up kept here, that choosing Wi-Fi restarts CarPlay
 * on it, where it would ([restartsOnWifi]).
 */
@Suppress("LongParameterList") // the settings, the session, what Settings polls of the adapter, the head unit and the restart, and the choice
@Composable
internal fun AdapterConnectionRow(
    settings: WifiLinkSettings,
    session: SessionRoute?,
    bridgeInstalled: Boolean,
    usbOnly: Boolean? = null,
    offLink: Boolean = false,
    restart: LinkRestart.Status? = null,
    restartsOnWifi: Boolean = false,
    onSelect: (AdapterLink) -> Unit,
) {
    // A set-up kept for the adapter (A3) isn't one to take: Carlink sends it again by itself.
    val notSetUp = settings.wifiChosen && !settings.setUp && !settings.remembered
    ChoiceSetting(
        title = WifiLinkText.TITLE,
        options = AdapterLink.entries,
        selected = settings.link,
        onSelect = onSelect,
        subtitle = WifiLinkText.connectionLine(settings, session, bridgeInstalled, usbOnly, offLink, restart, restartsOnWifi),
        icon = if (notSetUp) Icons.Default.WifiOff else Icons.Default.Wifi,
        tint = if (notSetUp) MaterialTheme.colorScheme.tertiary else Color.Unspecified,
    )
}

/**
 * The Wi-Fi link's two modes side by side, and what the one shown means ([LinkModeText.modeLine]). With none picked yet
 * (a new set-up), neither shows as chosen and neither section opens: the driver picks. A pick sends nothing.
 */
@Composable
internal fun LinkModeRow(
    settings: WifiLinkSettings,
    onPick: (LinkMode) -> Unit,
) {
    ChoiceSetting(
        title = LinkModeText.TITLE,
        options = LinkMode.CHOICES,
        selected = settings.modeChoice,
        onSelect = onPick,
        subtitle = LinkModeText.modeLine(settings),
        icon = Icons.Default.NetworkWifi,
    )
}

/**
 * The AP link (ADDENDUM 24): the band ([BandRow]: both on every head unit, none picked for a new set-up), Set up, then the
 * adapter's network to join and what the adapter and the last search say; with no session to set up through, the adapter's
 * own set-up network while offered ([SETUP_NETWORK_OFFERED]). Set up waits for a band, and asks first only when it would
 * move the band of the AP link the adapter runs (a move on the adapter's trial; a first set-up keeps its band). Set up runs
 * on the manager's scope ([CarlinkManager.setUpAdapterWifi]), then the restart where the adapter took it over USB, which the
 * row's line and the band's question say before the tap ([restarts]).
 */
@Suppress("LongParameterList") // the group's state, handed down whole
@Composable
private fun AdapterWifiSetUp(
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
    val adapterInfo = info.takeIf { live.box.adapterConnected }
    // Android's word on 5 GHz: a hint under the band choice, never a gate (the owner, 28 Nov).
    val fiveGhz = remember { HeadUnitWifi.fiveGhz(context) }
    // The driver's pick, else the band the adapter runs or took: none for a new set-up, and then Set up waits.
    val band = ApBandText.selected(settings, adapterInfo)
    var asking by remember { mutableStateOf<ApBand?>(null) }
    BandRow(settings, adapterInfo, fiveGhz) {
        carlinkManager.wifiLink.pickBand(it)
        logInfo("[UI_ACTION] Adapter Wi-Fi band: ${it.code}", tag = "UI")
    }
    GroupDivider()
    val blocked = ApLinkText.blocked(live.wifiLinkSupported)
    val setUp: (ApBand) -> Unit = { to ->
        onOutcome(null)
        // Worked out before the send, from what the adapter and this head unit hold now.
        val change = ApLinkText.Change(fromHotspot = settings.hotspotLink, movesTo = to.takeIf { ApBandText.movesBand(it, adapterInfo) })
        scope.launch {
            // A set-up the adapter took drops its MGMT_INFO from before (WifiLinkSetup.info): the band row shows the band it
            // took until the group's next poll brings the adapter's own word.
            val answer = carlinkManager.setUpAdapterWifi(to)
            onOutcome(ApLinkText.sentOutcome(answer, adapterInfo, change))
            logInfo("[UI_ACTION] Adapter Wi-Fi set up on ${to.code}: ${answer.sent}, restart ${answer.restart} (5 GHz on this head unit: $fiveGhz)", tag = "UI")
        }
    }
    SettingRow(
        title = if (settings.apLink) ApLinkText.SET_UP_AGAIN_TITLE else ApLinkText.SET_UP_TITLE,
        subtitle = if (busy) ApLinkText.SETTING_UP else outcome ?: ApLinkText.readyLine(blocked, live.parked, bandChosen = band != null, restarts = restarts),
        icon = Icons.Default.WifiTethering,
    ) {
        RowAction(ApLinkText.SET_UP_ACTION, enabled = !busy && blocked == null && live.parked && band != null, onClick = {
            val to = band ?: return@RowAction
            if (ApBandText.movesBand(to, adapterInfo)) asking = to else setUp(to)
        })
    }
    if (settings.apLink) {
        JoinCard(settings, live.parked, loadPassword = { carlinkManager.wifiLink.apPassword() }, openSettings = { WifiSettingsPage.open(context) })
    }
    StateLines(ApLinkText.stateLines(settings, adapterInfo, miss, linkedOver?.route, live.bridgeInstalled))
    // M3: with no session to set up through, the adapter's own set-up network, while offered (SETUP_NETWORK_OFFERED).
    if (blocked == WifiLinkSetup.Sent.NO_SESSION) ApSetupNetworkRow(SetupNetworkSide.of(carlinkManager), band, enabled = live.parked && !busy)
    asking?.let { to ->
        BandMoveDialog(to, onMove = {
            asking = null
            setUp(to)
        }, onDismiss = { asking = null }, restarts = restarts)
    }
}

/** What Settings shows of the adapter's Wi-Fi password, read from the Keystore when the card shows. */
private sealed interface PasswordShown {
    data object Loading : PasswordShown

    data object NotKept : PasswordShown

    class Kept(
        val text: String,
    ) : PasswordShown
}

/**
 * The adapter's own Wi-Fi to join (ADDENDUM 24 item 7): its name and password, the steps in the car's Wi-Fi settings, and
 * that the head unit has no internet over it. The manual way always works; Open Wi-Fi settings ([openSettings], false where
 * the head unit has no such page) only saves the driver finding the page. The password ([loadPassword], the Keystore's) is
 * shown parked only, and never logged.
 */
@Composable
internal fun JoinCard(
    settings: WifiLinkSettings,
    parked: Boolean,
    loadPassword: suspend () -> String?,
    openSettings: () -> Boolean,
) {
    var noSettingsPage by remember { mutableStateOf(false) }
    val password by produceState<PasswordShown>(PasswordShown.Loading, settings.apPasswordKept, settings.apName) {
        value =
            if (!settings.apPasswordKept) {
                PasswordShown.NotKept
            } else {
                withContext(Dispatchers.IO) { loadPassword() }?.let { PasswordShown.Kept(it) } ?: PasswordShown.NotKept
            }
    }
    GroupDivider()
    SettingRow(title = ApLinkText.JOIN_TITLE, subtitle = ApLinkText.NO_INTERNET, icon = Icons.Default.SignalWifiConnectedNoInternet4) {
        RowAction(ApLinkText.OPEN_WIFI_SETTINGS, enabled = parked, onClick = {
            noSettingsPage = !openSettings()
            logInfo("[UI_ACTION] Open Wi-Fi settings: ${if (noSettingsPage) "no page" else "opened"}", tag = "UI")
        })
    }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(modifier = Modifier.padding(start = 88.dp, end = 32.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        if (settings.apName.isEmpty()) {
            Text(ApLinkText.NOT_NAMED, style = SettingsStyle.RowSubtitle, color = muted)
        } else {
            Detail(ApLinkText.NETWORK_LABEL, settings.apName, typed = true)
            val p = password
            val typed = parked && p is PasswordShown.Kept && p.text.isNotEmpty()
            val shown =
                when {
                    !parked -> ApLinkText.PASSWORD_WHILE_PARKED
                    p is PasswordShown.Kept -> p.text.ifEmpty { ApLinkText.PASSWORD_NONE }
                    p == PasswordShown.NotKept -> ApLinkText.PASSWORD_NOT_KEPT
                    else -> "..."
                }
            Detail(ApLinkText.PASSWORD_LABEL, shown, typed = typed)
            ApLinkText.JOIN_STEPS.forEach { Text(it, style = SettingsStyle.RowSubtitle, color = muted) }
            if (noSettingsPage) Text(ApLinkText.NO_WIFI_SETTINGS, style = SettingsStyle.RowSubtitle, color = muted)
        }
    }
}

/** One labelled value of the network to join; what the driver types in the car's settings ([typed]) in monospace. */
@Composable
private fun Detail(
    label: String,
    value: String,
    typed: Boolean,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(label, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(140.dp))
        Text(value, style = if (typed) SettingsStyle.RowTitle.copy(fontFamily = FontFamily.Monospace) else SettingsStyle.RowSubtitle)
    }
}

/** The car's Wi-Fi settings, where the driver joins the adapter's network. False where the head unit has no such page. */
internal object WifiSettingsPage {
    fun open(context: Context): Boolean =
        try {
            context.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: ActivityNotFoundException) {
            logWarn("[WIFI] no Wi-Fi settings page: ${e.message}", tag = "UI")
            false
        } catch (e: SecurityException) {
            logWarn("[WIFI] the Wi-Fi settings page refused Carlink: ${e.message}", tag = "UI")
            false
        }
}

/**
 * The AP link's set-up over the adapter's set-up network: join it, set the adapter up on [band], let it go (parked only).
 * It waits for a band ([band] null): an adapter that offers this network has no link, and the set-up's band is its first.
 * Nothing at all while it isn't [offered] ([SETUP_NETWORK_OFFERED]).
 */
@Composable
internal fun ApSetupNetworkRow(
    side: SetupNetworkSide,
    band: ApBand?,
    enabled: Boolean,
    offered: Boolean = SETUP_NETWORK_OFFERED,
) {
    if (!offered) return
    val scope = rememberCoroutineScope()
    val phase by side.setup.phase.collectAsState()
    val result by side.setup.result.collectAsState()
    val confirm by side.setup.confirm.collectAsState()
    val running = phase != SetupOverNetwork.Phase.IDLE && phase != SetupOverNetwork.Phase.DONE
    GroupDivider()
    SettingRow(
        title = WifiLinkText.SETUP_NETWORK_TITLE,
        subtitle = ApLinkText.setupNetworkLine(phase, result, bandChosen = band != null),
        icon = Icons.Default.WifiTethering,
    ) {
        RowAction(ApLinkText.SET_UP_ACTION, enabled = enabled && !running && band != null, onClick = {
            val to = band ?: return@RowAction
            scope.launch {
                val r = side.runAp(to)
                logInfo("[UI_ACTION] Set up over the adapter's Wi-Fi on ${to.code}: $r", tag = "UI")
            }
        })
    }
    confirm?.let { asked -> SetupCodeDialog(asked) { match -> side.setup.answer(match) } }
}

/**
 * The set-up's one question (the plan's ADDENDUM 5): the code large, where the adapter now shows it, and two answers. As
 * the pairing code's dialog, back or a tap outside answers nothing: a stray tap must not read as either. No answer in
 * 150 s sends nothing ([SetupOverNetwork]).
 */
@Composable
internal fun SetupCodeDialog(
    asked: SetupOverNetwork.Confirm,
    onAnswer: (Boolean) -> Unit,
) {
    CarlinkDialog(
        title = WifiLinkText.CODE_TITLE,
        text = WifiLinkText.codeText(asked.code, asked.networkName),
        confirmLabel = WifiLinkText.CODE_MATCH,
        dismissLabel = WifiLinkText.CODE_NO_MATCH,
        onConfirm = {
            logInfo("[UI_ACTION] Set-up code: they match", tag = "UI")
            onAnswer(true)
        },
        onDismiss = {
            logInfo("[UI_ACTION] Set-up code: they don't match", tag = "UI")
            onAnswer(false)
        },
        icon = Icons.Default.Bluetooth,
        dismissible = false,
    ) {
        Text(
            text = asked.code,
            // At a glance: as large as the pane's figures, digits of one width, a little apart.
            style = MaterialTheme.typography.displayLarge.copy(fontSize = 80.sp, lineHeight = 88.sp, letterSpacing = 8.sp, fontFeatureSettings = "tnum"),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
        )
    }
}

@Composable
internal fun StateLines(lines: List<String>) {
    if (lines.isEmpty()) return
    Column(modifier = Modifier.padding(start = 88.dp, end = 32.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        lines.forEach { Text(it, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}
