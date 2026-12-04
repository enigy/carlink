package com.carlink.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.carlink.CarlinkManager
import com.carlink.link.AdapterLink
import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings
import com.carlink.logging.logInfo
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.DialogWeight
import kotlinx.coroutines.launch

// Settings › Adapter Config › Adapter connection: removing the Wi-Fi link, below [WifiLinkGroup]'s rows.

/**
 * Remove the Wi-Fi link, its row and its question (the owner, 1 Dec, A4). The removal runs on the manager's scope
 * ([CarlinkManager.removeWifiLink]), so the question closing, or Settings with the session a Remove over Wi-Fi ends, can't
 * cut it before it forgets: on the dialog's own scope it was cut so (the bench of 1 Dec: the adapter took the removal, and
 * nothing was forgotten or said here, so a tap looked to do nothing). Its outcome stays on the row ([RemoveLinkRow]), on the
 * road the Remove left, since Remove's own move to USB hides the set-up's rows; [onRemoved] clears theirs.
 */
@Suppress("LongParameterList") // the manager, what there is to remove, and the group's state handed down
@Composable
internal fun RemoveSection(
    carlinkManager: CarlinkManager,
    settings: WifiLinkSettings,
    stray: Boolean,
    busy: Boolean,
    bridgeInstalled: Boolean,
    onRemoved: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var asking by remember { mutableStateOf(false) }
    // The last Remove's line, and the road it left: said while that road stays chosen and nothing is there to remove again.
    var removed by remember { mutableStateOf<Pair<AdapterLink, String>?>(null) }
    val removedLine = removed?.takeIf { it.first == settings.link && !WifiLinkText.removable(settings, stray) }?.second
    RemoveLinkRow(settings, stray, busy, removedLine) { asking = true }
    if (asking) {
        RemoveDialog(settings, bridgeInstalled, stray, onDismiss = { asking = false }) {
            asking = false
            logInfo("[UI_ACTION] Remove the Wi-Fi link: confirmed", tag = "UI")
            scope.launch {
                val r = carlinkManager.removeWifiLink()
                removed = carlinkManager.wifiLink.current.link to WifiLinkText.removedLine(r)
                onRemoved()
                logInfo("[UI_ACTION] Wi-Fi link removed: $r", tag = "UI")
            }
        }
    }
}

/**
 * Remove's row: shown while Wi-Fi is chosen, while there is something to remove ([WifiLinkText.removable]: a link set up
 * here or kept for USB, or one the adapter still has with no key here), or while the last Remove's line stands
 * ([removedLine]). With nothing to remove its Remove is greyed out, not hidden (the owner, 1 Dec, A4: a tap that did nothing
 * visible).
 */
@Composable
internal fun RemoveLinkRow(
    settings: WifiLinkSettings,
    stray: Boolean,
    busy: Boolean,
    removedLine: String?,
    onRemove: () -> Unit,
) {
    val removable = WifiLinkText.removable(settings, stray)
    if (!settings.wifiChosen && !removable && removedLine == null) return
    GroupDivider()
    SettingRow(title = WifiLinkText.REMOVE_TITLE, subtitle = removedLine ?: WifiLinkText.removeSubtitle(settings, stray), icon = Icons.Default.LinkOff) {
        RowAction(WifiLinkText.REMOVE_ACTION, enabled = removable && !busy, weight = ActionWeight.CAUTION, onClick = onRemove)
    }
}

/**
 * Remove's question: the link set up here, the set-up kept for USB, or ([stray]) the one the adapter still has with no key
 * here. [onRemove] runs the removal on a scope that outlives the dialog ([RemoveSection]).
 */
@Composable
private fun RemoveDialog(
    settings: WifiLinkSettings,
    bridgeInstalled: Boolean,
    stray: Boolean,
    onDismiss: () -> Unit,
    onRemove: () -> Unit,
) {
    CarlinkDialog(
        title = WifiLinkText.REMOVE_DIALOG_TITLE,
        text =
            when {
                stray -> WifiLinkText.STRAY_REMOVE_DIALOG
                settings.remembered -> WifiLinkText.REMEMBERED_REMOVE
                settings.mode == LinkMode.AP -> ApLinkText.removeDialogText(settings, bridgeInstalled)
                else -> WifiLinkText.removeDialogText(settings.ssid, bridgeInstalled)
            },
        confirmLabel = WifiLinkText.REMOVE_ACTION,
        weight = DialogWeight.CAUTION,
        icon = Icons.Default.LinkOff,
        onConfirm = onRemove,
        onDismiss = onDismiss,
    )
}
