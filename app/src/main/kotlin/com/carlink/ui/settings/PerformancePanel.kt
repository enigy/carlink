// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ui.settings

import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import com.carlink.CarlinkManager
import com.carlink.ui.components.LocalSettingsVisible
import kotlinx.coroutines.delay

@Composable
internal fun PerformanceDisclosure(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("carlink_about", Context.MODE_PRIVATE) }
    var show by remember(prefs) { mutableStateOf(prefs.getBoolean("show_performance", false)) }
    SettingsGroup {
        SwitchRow(
            title = "Show Performance Data",
            subtitle = "Show live video, audio and connection details below. Logging is unchanged.",
            checked = show,
            onCheckedChange = {
                show = it
                prefs.edit().putBoolean("show_performance", it).apply()
            },
        )
    }
    if (show) content()
}

@Composable
internal fun diagnosticsActive(): Boolean {
    if (!LocalSettingsVisible.current) return false
    val state by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    return state.isAtLeast(Lifecycle.State.STARTED)
}

@Composable
internal fun PerformancePanel(
    manager: CarlinkManager,
    route: String?,
) {
    // Two-pane settings stay composed offscreen. Dispose polling and restart with a fresh baseline.
    if (!diagnosticsActive()) return
    androidx.compose.runtime.DisposableEffect(manager) {
        manager.panelVisible(true)
        onDispose { manager.panelVisible(false) }
    }
    val surfaceColors by com.carlink.ui.components.SurfaceColors.report
        .collectAsState()
    val install by manager.oneFileInstall.install.collectAsState()
    var data by remember(manager) { mutableStateOf(manager.performance()) }
    var fps by remember(manager) { mutableStateOf("Measuring") }
    LaunchedEffect(manager) {
        var then = SystemClock.elapsedRealtime()
        while (true) {
            delay(1000)
            val now = SystemClock.elapsedRealtime()
            val next = manager.performance()
            fps =
                if (next.epoch < 0 || next.epoch != data.epoch || now <= then) {
                    "Waiting for video"
                } else {
                    "${(next.frames - data.frames) * 1000 / (now - then)} fps rendered"
                }
            data = next
            then = now
        }
    }
    SectionLabel("System performance")
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        Column(Modifier.weight(1f)) {
            SettingsGroup {
                SettingRow(title = "Display", subtitle = data.display)
                GroupDivider()
                SettingRow(title = "CarPlay video", subtitle = data.video + "\n" + fps + " · ${data.dropped} dropped video units\n" + data.decoder)
                GroupDivider()
                SettingRow(title = "Decoder color", subtitle = data.colors)
                GroupDivider()
                SettingRow(title = "Display and surface", subtitle = surfaceColors)
                GroupDivider()
                SettingRow(title = "Connection", subtitle = listOfNotNull(route, install?.version?.let { "OCBM $it" }).joinToString(" · ").ifBlank { "Waiting for adapter" })
            }
        }
        Column(Modifier.weight(1f)) {
            SettingsGroup {
                SettingRow(title = "Current stream", subtitle = data.session)
                GroupDivider()
                SettingRow(title = "Music playback", subtitle = data.audio)
                GroupDivider()
                SettingRow(title = "Incoming data gaps", subtitle = data.gaps)
                GroupDivider()
                SettingRow(
                    title = "Reading these numbers",
                    subtitle = "Pauses and still images can cause gaps. Bridge waits include idle time.",
                )
            }
        }
    }
}
