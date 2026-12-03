package com.carlink.ui.settings

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Router
import androidx.compose.runtime.Composable
import com.carlink.link.ApBand
import com.carlink.link.WifiLinkSettings
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ui.components.CarlinkDialog
import com.carlink.ui.components.DialogWeight

/*
 * The Wi-Fi link's band, one row at the top of the adapter Wi-Fi's set-up (the owner, 28 Nov: "let's give the user the
 * ability to select what band to use for Wi-Fi link. Let's not presume it has to be 2.4ghz for all makes and models"): both
 * bands on every head unit, picked before the first set-up sends one ([BandRow]). The hotspot's band is its device's to set,
 * and the adapter follows it; its row, words only, went on 30 Nov (the owner: "There's no need for that"): the hotspot
 * dialog shows the bands the adapter hears each network on, and the hint where this head unit likely needs 2.4 GHz
 * ([HotspotPickerText.entryHints]).
 */

/**
 * The adapter Wi-Fi's band ([ApBandText]): 2.4 and 5 GHz on every head unit, [ApBandText.selected] shown chosen (none for a
 * new set-up), and where Android reports no 5 GHz on this head unit ([fiveGhz] false) a hint in the line under it. A pick
 * ([onPick]) sends nothing: Set up sends it.
 */
@Composable
internal fun BandRow(
    settings: WifiLinkSettings,
    adapterInfo: WifiLinkInfo?,
    fiveGhz: Boolean,
    onPick: (ApBand) -> Unit,
) {
    ChoiceSetting(
        title = ApBandText.TITLE,
        options = ApBand.entries,
        selected = ApBandText.selected(settings, adapterInfo),
        onSelect = onPick,
        subtitle = ApBandText.bandLine(settings, adapterInfo, fiveGhz),
        icon = Icons.Default.Router,
    )
}

/**
 * The question before a set-up moves the adapter's Wi-Fi to [to] within the AP link ([ApBandText.movesBand]): such a move
 * is on the adapter's 3-minute trial, and the question says so. A first set-up, or a move from the hotspot, asks nothing.
 * Where Carlink then restarts CarPlay on the link by itself ([restarts]), it says that too, before the tap.
 */
@Composable
internal fun BandMoveDialog(
    to: ApBand,
    onMove: () -> Unit,
    onDismiss: () -> Unit,
    restarts: Boolean = false,
) {
    CarlinkDialog(
        title = ApBandText.dialogTitle(to),
        text = ApBandText.dialogText(to, restarts),
        confirmLabel = ApBandText.CONFIRM,
        weight = DialogWeight.CAUTION,
        icon = Icons.Default.Router,
        onConfirm = onMove,
        onDismiss = onDismiss,
    )
}
