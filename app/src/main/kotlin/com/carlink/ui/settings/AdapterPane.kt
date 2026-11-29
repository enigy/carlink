package com.carlink.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.carlink.CarlinkManager

/**
 * Adapter Config: how quickly the CarPlay picture comes after the display ([ConnectTimeRow]), how Carlink reaches the
 * adapter ([WifiLinkGroup]), the USB bridge's version and other apps' access ([UsbBridgeGroup]), and the adapter's firmware
 * ([InstallGroup]). The adapter's status card (its name, mode and health, with the raw line kept for bug reports) is under
 * About, below the app's version (owner, 28 Nov), with the privacy policy and lyrics ([AboutPane]); the log controls are
 * under Troubleshoot ([LogsGroup]).
 */
@Composable
internal fun AdapterPane(
    carlinkManager: CarlinkManager,
    live: SettingsLiveState,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(28.dp)) {
        PaneHeader(title = "Adapter Config")
        Row(horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            // Left: the connect time, then the USB bridge. Right: how Carlink reaches the adapter, then its firmware. The
            // adapter's status card, at the top on the left until 28 Nov, is About's now (owner, 28 Nov).
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                SettingsGroup { ConnectTimeRow() }
                UsbBridgeGroup(live)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(28.dp)) {
                WifiLinkGroup(carlinkManager, live)
                InstallGroup(carlinkManager)
            }
        }
    }
}
