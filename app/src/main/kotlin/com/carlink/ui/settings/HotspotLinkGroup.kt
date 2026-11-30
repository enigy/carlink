package com.carlink.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.carlink.CarlinkManager
import com.carlink.link.HeadUnitWifi
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.logging.logInfo
import com.carlink.ocbm.WifiLinkProvisioning
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The hotspot link's set-up (the original design, offered again in round 3: the adapter and the head unit both join a
 * hotspot, a phone's, the vehicle's own or another device's; the owner, 30 Nov: "Hotspot", not "iPhone hotspot"): the
 * hotspot's band, the hotspot's name and password, Send, and the set-up over the adapter's set-up network that sends them.
 * [WifiLinkGroup] shows it when the driver picks the hotspot. Round 1's, with what round 3 adds: the Wi-Fi link's mode named
 * above it instead of here, and a send that replaces the AP link names the network to forget; and since 28 Nov the band row
 * ([HotspotBandRow]), which says the device serving the hotspot sets the band rather than asking every driver for one. Since
 * 30 Nov (the owner: try both forms) an apostrophe in the name takes the form of the network the head unit is on or sees, as
 * the field shows it and as it is sent, and an iPhone's when there is none ([WifiLinkProvisioning.hotspotName]).
 */

/** How often the hotspot's set-up reads again the names of the networks this head unit is on and sees. */
private const val NAMES_POLL_MS = 5_000L

/** The hotspot's band, its fields, Send, and what the adapter and the last search say. */
@Suppress("LongParameterList") // the group's state, handed down whole
@Composable
internal fun HotspotSetUp(
    carlinkManager: CarlinkManager,
    live: SettingsLiveState,
    settings: WifiLinkSettings,
    busy: Boolean,
    outcome: String?,
    onOutcome: (String?) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val info by carlinkManager.wifiSetup.info.collectAsState()
    val miss by carlinkManager.wifiMiss.collectAsState()
    val linkedOver by carlinkManager.linkedOver.collectAsState()
    // The networks this head unit is on and sees, read again while the set-up shows (the driver may join the hotspot
    // meanwhile): the name's apostrophes take their form ([WifiLinkProvisioning.hotspotName]). Never logged.
    val names by produceState(HeadUnitWifi.Names()) {
        while (true) {
            value = withContext(Dispatchers.IO) { HeadUnitWifi.names(context) }
            delay(NAMES_POLL_MS)
        }
    }
    // The hotspot set up is shown as the adapter took it: its form came from what this head unit saw then, or an iPhone's.
    var ssid by remember(settings.ssid) { mutableStateOf(settings.ssid) }
    LaunchedEffect(names) { ssid = WifiLinkProvisioning.hotspotName(ssid, names.on, names.scanned, settings.ssid) }
    var password by remember { mutableStateOf("") }
    // The band is the hotspot's device's to set (the owner, 28 Nov); Android's word on 5 GHz only shapes the hint.
    HotspotBandRow(fiveGhz = remember { HeadUnitWifi.fiveGhz(context) })
    GroupDivider()
    HotspotFields(
        ssid,
        password,
        enabled = live.parked && !busy,
        onSsid = { ssid = WifiLinkProvisioning.hotspotName(it, names.on, names.scanned, settings.ssid) },
        onPassword = { password = it },
    )
    val name = ssid.trim()
    val problem = WifiLinkProvisioning.problem(name, password)
    val blocked = WifiLinkText.blocked(live.wifiLinkSupported, info.takeIf { live.box.adapterConnected })
    SettingRow(
        title = if (settings.hotspotLink) "Send again" else "Send to the adapter",
        subtitle = if (busy) "Sending..." else outcome ?: WifiLinkText.readyLine(blocked, live.parked, problem),
        icon = Icons.Default.WifiTethering,
    ) {
        RowAction("Send", enabled = !busy && blocked == null && live.parked && problem == null, onClick = {
            onOutcome(null)
            // The AP link this send replaces, if any: the head unit may still join its network (worked out before the send).
            val leftAp = settings.apName.takeIf { settings.apLink }
            scope.launch {
                val sending = nameToSend(context, name, settings.ssid, password)
                val sent = carlinkManager.wifiSetup.send(sending, password)
                password = ""
                onOutcome(WifiLinkText.sentLine(sent, sending, leftAp))
                logInfo("[UI_ACTION] Wi-Fi link sent: $sent${if (leftAp != null) " (in place of the adapter's Wi-Fi)" else ""}", tag = "UI")
            }
        })
    }
    StateLines(WifiLinkText.stateLines(settings, info.takeIf { live.box.adapterConnected }, miss, linkedOver?.route, live.bridgeInstalled, names.on))
    // M3: with no session to send over, the adapter's own set-up network.
    if (blocked == WifiLinkSetup.Sent.NO_SESSION) HotspotSetupNetworkRow(carlinkManager, name, password, enabled = live.parked && problem == null && !busy)
}

/**
 * [typed] (checked already) as the adapter is sent it ([WifiLinkProvisioning.hotspotName]): its apostrophes in the form of
 * the network this head unit is on or sees now, read off the main thread, else of the hotspot the adapter took last
 * ([kept]), else an iPhone's. [typed] itself should that form be a name Carlink can't send.
 */
private suspend fun nameToSend(
    context: Context,
    typed: String,
    kept: String,
    password: String,
): String {
    val names = withContext(Dispatchers.IO) { HeadUnitWifi.names(context) }
    return WifiLinkProvisioning.hotspotName(typed, names.on, names.scanned, kept).takeIf { WifiLinkProvisioning.problem(it, password) == null } ?: typed
}

/** The set-up over the adapter's set-up network: join it, send the hotspot, let it go (parked only). */
@Composable
internal fun HotspotSetupNetworkRow(
    carlinkManager: CarlinkManager,
    ssid: String,
    password: String,
    enabled: Boolean,
) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val phase by carlinkManager.setupNetwork.phase.collectAsState()
    val result by carlinkManager.setupNetwork.result.collectAsState()
    val confirm by carlinkManager.setupNetwork.confirm.collectAsState()
    val running = phase != SetupOverNetwork.Phase.IDLE && phase != SetupOverNetwork.Phase.DONE
    GroupDivider()
    SettingRow(title = WifiLinkText.SETUP_NETWORK_TITLE, subtitle = WifiLinkText.setupNetworkLine(phase, result, ssid), icon = Icons.Default.WifiTethering) {
        RowAction("Set up", enabled = enabled && !running, onClick = {
            scope.launch {
                // The name's form is decided before Carlink joins the set-up network, while the head unit may be on the hotspot.
                val sending = nameToSend(context, ssid, carlinkManager.wifiLink.current.ssid, password)
                val r = carlinkManager.setUpOverSetupNetwork(sending, password)
                logInfo("[UI_ACTION] Set up over the adapter's Wi-Fi: $r", tag = "UI")
            }
        })
    }
    confirm?.let { asked -> SetupCodeDialog(asked) { match -> carlinkManager.setupNetwork.answer(match) } }
}

/**
 * The hotspot's name and password, typed on the head unit's keyboard, parked, under where the device serving it shows them.
 * [onSsid] gets the name as typed; the caller writes its apostrophes in the form sent ([WifiLinkProvisioning.hotspotName]).
 */
@Composable
internal fun HotspotFields(
    ssid: String,
    password: String,
    enabled: Boolean,
    onSsid: (String) -> Unit,
    onPassword: (String) -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        var shown by remember { mutableStateOf(false) }
        Text(WifiLinkText.HOTSPOT_BODY, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(WifiLinkText.HOTSPOT_EXAMPLE, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        OutlinedTextField(
            value = ssid,
            onValueChange = { onSsid(it.take(WifiLinkProvisioning.SSID_MAX_BYTES)) },
            label = { Text("Hotspot name") },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
            modifier = Modifier.fillMaxWidth(),
        )
        if ('’' in ssid || '\'' in ssid) {
            Text(WifiLinkText.APOSTROPHE_NOTE, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        OutlinedTextField(
            value = password,
            onValueChange = { onPassword(it.take(WifiLinkProvisioning.PASSPHRASE_MAX)) },
            label = { Text("Password") },
            singleLine = true,
            enabled = enabled,
            // Shown on request: a keyboard that turns a hyphen into a long dash can't be seen through the dots.
            visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
            trailingIcon = {
                IconButton(onClick = { shown = !shown }) {
                    Icon(
                        if (shown) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                        contentDescription = if (shown) "Hide the password" else "Show the password",
                    )
                }
            },
            keyboardOptions =
                KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false, imeAction = ImeAction.Done),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
