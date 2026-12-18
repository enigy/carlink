package com.carlink.ui.settings

import android.content.Context
import android.media.AudioManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Navigation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.carlink.CarlinkManager
import com.carlink.audio.CallPaths
import com.carlink.cluster.ClusterNavigation
import com.carlink.logging.logWarn
import com.carlink.media.MediaSessionManager
import kotlinx.coroutines.delay

/** Panes hold their controls to a readable width on a very wide head unit. */
private val PANE_MAX_WIDTH = 1100.dp

/**
 * Music buffer changes use the CarPlay restart flow. Call microphone and call buffer
 * selections are saved immediately. The microphone note explains the automatic choice.
 */
@Composable
internal fun CallsPane(
    carlinkManager: CarlinkManager,
    onApplyPlayback: (LayoutConfig) -> Unit,
    parked: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val limited by CarPlayLimitStore.get(context).flow.collectAsState()
    val editable = drivingLimitAllowsEdits(parked, limited)
    val callAudio = remember { CallAudioStore.get(context) }
    val callMic by callAudio.callMicFlow.collectAsState()
    val callBuffer by callAudio.callBufferFlow.collectAsState()
    val autoPath by callAudio.autoPathFlow.collectAsState()
    val inputKeys =
        remember {
            (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.let { am -> CallPaths.candidates(am).map { CallPaths.key(it) } }.orEmpty()
        }

    Column(modifier = modifier.widthIn(max = PANE_MAX_WIDTH), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        PaneHeader(title = SettingsCategory.CALLS.title)
        ResumeMusicRow()
        PlaybackControls(editable) {
            if (drivingLimitAllowsEdits(carlinkManager.isParked, CarPlayLimitStore.get(context).limitWhileDriving)) onApplyPlayback(it)
        }
        HudSongRow(editable)
        SectionLabel("Call microphone")
        CallChoiceGroup(
            options = CallMicChoices.options(inputKeys, callMic),
            selected = callMic,
            note = CallMicChoices.note(callMic, autoPath, android.os.Build.FINGERPRINT, inputKeys.isNotEmpty()),
        ) {
            logWarn("[UI_ACTION] Call Mic -> ${it.code}", tag = "UI")
            callAudio.setCallMic(it)
        }
        SectionLabel("Call audio buffer")
        CallChoiceGroup(
            options = CallBufferConfig.entries,
            selected = callBuffer,
            note = "Standard rides out network hiccups. Low cuts delay. Applies on the next call.",
        ) {
            logWarn("[UI_ACTION] Call Buffer -> ${it.name}", tag = "UI")
            callAudio.setCallBuffer(it)
        }
        CallAudioTests(carlinkManager)
    }
}

/** Settings › Media and Calls › Resume music when the phone connects ([MusicStore]). */
@Composable
private fun ResumeMusicRow() {
    val context = LocalContext.current
    val music = remember { MusicStore.get(context) }
    val resume by music.resumeOnConnectFlow.collectAsState()
    SettingsGroup {
        SwitchRow(
            title = "Resume music when the phone connects",
            subtitle = "Press Play for the phone when it connects with its music stopped, as the car's own CarPlay does",
            checked = resume,
            onCheckedChange = {
                logWarn("[UI_ACTION] Resume music on connect -> $it", tag = "UI")
                music.setResumeOnConnect(it)
            },
        )
    }
}

@Composable
internal fun HudSongRow(editable: Boolean) {
    var status by remember(editable) { mutableStateOf("Resend the current song title without interrupting CarPlay.") }
    var routing by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            routing = MediaSessionManager.instance()?.hudStatus() ?: "Waiting for a media session."
            delay(1000)
        }
    }
    SettingsGroup {
        SettingRow(title = "HUD song info", subtitle = if (editable) status else "Park to refresh song information.", icon = Icons.Default.Refresh) {
            RowAction(label = "Refresh", enabled = editable, onClick = {
                status =
                    if (MediaSessionManager.instance()?.refreshHud() == true) {
                        "Title resent on the existing media session."
                    } else {
                        "End any call and play music through CarPlay before refreshing."
                    }
            })
        }
        GroupDivider()
        SettingRow(title = "HUD connection", subtitle = routing) {
            RowAction(label = "Check HUD", enabled = editable, onClick = {
                val manager = MediaSessionManager.instance()
                status =
                    if (manager?.verifyHud() == true) {
                        routing = manager.hudStatus()
                        "The current media session is unchanged."
                    } else {
                        "End any call and play music through CarPlay before checking."
                    }
            })
        }
    }
}

@Composable
private fun <T : Labelled> CallChoiceGroup(
    options: List<T>,
    selected: T,
    note: String,
    onSelect: (T) -> Unit,
) {
    SettingsGroup {
        Column(
            modifier = Modifier.padding(horizontal = 32.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ChoiceRow(options = options, selected = selected, onSelect = onSelect)
            Text(note, style = SettingsStyle.RowSubtitle, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/**
 * Cluster: CarPlay turn-by-turn on the driver display through the Templates Host. On by default;
 * turning it on enables the CarAppService component and starts the binding at once ([onResetCluster]),
 * and Reconnect restarts that binding when the cluster stops updating. The rows below the profile bar
 * are the shown iPhone's ([DriverProfiles.View]); another iPhone's are only stored until it connects.
 */
@Composable
internal fun ClusterPane(
    live: SettingsLiveState,
    onResetCluster: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val view by remember { DriverProfiles.view(context) }.collectAsState()
    val other = view.other
    // Another iPhone's choice is read from its file; the one in use follows live (polled).
    var otherOn by remember(other, view.revision) { mutableStateOf(other?.let { ClusterNavigation.isEnabled(context, it.mac) } ?: true) }
    val directions = if (other != null) otherOn else live.clusterOn
    Column(modifier = modifier.widthIn(max = PANE_MAX_WIDTH), verticalArrangement = Arrangement.spacedBy(24.dp)) {
        PaneHeader(title = "Cluster & HUD")
        ProfileBar(
            view = view,
            connectedMac = live.phone.btMac,
            driving = live.driving,
            onRewritten = {
                // A copy or reset of the profile in use may have turned directions on: bind now, as the switch does.
                if (view.other == null) {
                    val on = ClusterNavigation.isEnabled(context)
                    if (on && !live.clusterOn) onResetCluster()
                    live.clusterOn = on
                }
            },
        )
        SettingsGroup {
            SwitchRow(
                title = "Directions on cluster",
                subtitle = "CarPlay turn-by-turn on the driver display",
                checked = directions,
                icon = Icons.Default.Navigation,
                onCheckedChange = { on ->
                    logWarn("[UI_ACTION] Cluster Navigation -> ${if (on) "on" else "off"}${other?.let { " for ${it.mac}" }.orEmpty()}", tag = "UI")
                    if (other != null) {
                        otherOn = on
                        ClusterNavigation.setEnabled(context, on, other.mac)
                    } else {
                        live.clusterOn = on
                        ClusterNavigation.setEnabled(context, on)
                        if (on) onResetCluster()
                    }
                },
            )
            if (other == null) {
                GroupDivider()
                ReconnectRow(live.clusterOn, onResetCluster)
            }
        }
        RouteShieldGroup(view)
        TurnAlertGroup()
        LaneGuidanceGroup()
    }
}

@Composable
private fun RouteShieldGroup(view: DriverProfiles.View) {
    val context = LocalContext.current
    val other = view.other
    SettingsGroup {
        var shields by remember(view) { mutableStateOf(ClusterNavigation.shieldsEnabled(context, other?.mac)) }
        SwitchRow(
            title = "Show route shields",
            subtitle = "Show numbered highway signs in directions, such as I-75 and US 66.",
            checked = shields,
            enabled = displayEditingEnabled(),
            onCheckedChange = { on ->
                if (canEditDisplayNow(context)) {
                    ClusterNavigation.setShields(context, on, other?.mac)
                    shields = on
                    logWarn("[UI_ACTION] Route shields enabled=$on", tag = "UI")
                }
            },
        )
        GroupDivider()
        var exitSigns by remember(view) { mutableStateOf(ClusterNavigation.exitSignsEnabled(context, other?.mac)) }
        SwitchRow(
            title = "Show exit signs",
            subtitle = "Show green signs for numbered exits sent by your iPhone, such as Exit 123.",
            checked = exitSigns,
            enabled = displayEditingEnabled(),
            onCheckedChange = { on ->
                if (canEditDisplayNow(context)) {
                    ClusterNavigation.setExitSigns(context, on, other?.mac)
                    exitSigns = on
                    logWarn("[UI_ACTION] Exit signs enabled=$on", tag = "UI")
                }
            },
        )
    }
}

/** Restarts the cluster binding of the iPhone in use; under its Directions switch. */
@Composable
private fun ReconnectRow(
    clusterOn: Boolean,
    onResetCluster: () -> Unit,
) {
    SettingRow(
        title = "Reconnect cluster",
        subtitle = if (clusterOn) "Use if directions stop updating mid-route" else "Turn directions on first",
        icon = Icons.Default.Refresh,
    ) {
        RowAction(
            label = "Reconnect",
            enabled = clusterOn,
            onClick = {
                logWarn("[UI_ACTION] Reconnect cluster clicked", tag = "UI")
                onResetCluster()
            },
        )
    }
}
