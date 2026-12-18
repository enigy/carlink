package com.carlink.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.carlink.CarlinkManager
import com.carlink.convert.ConversionPhase
import com.carlink.convert.InstallerImage
import com.carlink.convert.Offer
import com.carlink.convert.REQUIRED_FIRMWARE
import com.carlink.convert.StickReport
import com.carlink.convert.StockConversion

// Converting a stock adapter from the app (OCBM one-file install M5 part 3): the plan page's detect and
// confirm cards, a download step because the installer comes from a GitHub release (decisions of 10-28),
// the stick it goes to the adapter on (29 Oct), and the stick guide where the build's switch is off.

/**
 * The connecting screen's panel for a stock adapter, or [otherwise] when there is none. Converting is
 * asked once more in a dialog, so a stray tap cannot start it.
 */
@Composable
internal fun ConversionPanelOr(
    carlinkManager: CarlinkManager,
    otherwise: @Composable () -> Unit,
) {
    val conversion = carlinkManager.stockConversion
    val phase by conversion.phase.collectAsState()
    var confirming by remember { mutableStateOf(false) }
    val panel = conversionPanel(phase, conversion) { confirming = true }
    if (panel == null) otherwise() else OverlayPanel(panel)
    if (confirming && (phase as? ConversionPhase.Offered)?.offer == Offer.CONVERT) {
        ConvertDialog(
            onConvert = {
                confirming = false
                conversion.convert()
            },
            onDismiss = { confirming = false },
        )
    }
}

/** The panel for [phase]; null when there is nothing to say. */
internal fun conversionPanel(
    phase: ConversionPhase,
    conversion: StockConversion,
    onConvert: () -> Unit,
): PanelContent? {
    val ok = PanelAction("OK", onClick = conversion::dismiss)
    return when (phase) {
        ConversionPhase.Idle, ConversionPhase.Declined -> null
        is ConversionPhase.StickOnly ->
            PanelContent(
                meta = "${phase.usbId} · Carlinkit firmware",
                title = STOCK_TITLE,
                body =
                    "Carlink works with adapters converted to OCBM. This version of Carlink doesn't convert them; the OCBM " +
                        "installer on a USB stick does. The guide: ${InstallerImage.STICK_GUIDE}",
                actions = listOf(ok),
            )
        is ConversionPhase.Reading ->
            PanelContent(title = "Carlinkit adapter found", body = "Asking it for its model and firmware version.", meta = phase.usbId, busy = true)
        is ConversionPhase.Offered -> offerPanel(phase, conversion, onConvert)
        is ConversionPhase.Failed -> PanelContent(phase.title, phase.body, actions = listOf(ok))
        is ConversionPhase.StickInFirst ->
            PanelContent(
                meta = "${phase.usbId} · a USB stick",
                title = "Is there a USB stick in your adapter?",
                // Pulling the stick alone left the adapter sharing an empty stick for 17 min, until a replug (M7 bench, 4 Nov).
                body =
                    "If this is your adapter with a USB stick in it, take the stick out, then unplug the adapter and plug it " +
                        "back in. Carlink checks the adapter first and asks for the stick when it's time.",
                actions = listOf(ok),
            )
        is ConversionPhase.Converting -> stickPanel(phase, conversion)
    }
}

/** From "Convert" on: getting the installer, the stick it goes on, and the adapter's restart with it. */
private fun stickPanel(
    phase: ConversionPhase.Converting,
    conversion: StockConversion,
): PanelContent {
    val cancel = PanelAction("Cancel", PanelActionLook.QUIET, conversion::dismiss)
    return when (phase) {
        is ConversionPhase.Downloading ->
            downloadPanel(phase)
        ConversionPhase.WaitingForStick ->
            PanelContent(
                title = "Put a USB stick into the adapter",
                body = "Use a FAT32 stick up to 16 GB with 64 MB free. Insert it into the adapter, which stays connected to the truck’s USB data port.",
                note = "$FIRST_STICK $KEEP_STICK",
                busy = true,
                actions = listOf(cancel),
            )
        ConversionPhase.ReadingStick ->
            PanelContent(
                title = "Reading the stick",
                body = "Checking it has room for the installer and the backup. If Android asks, allow the Carlink USB bridge to use it.",
                busy = true,
            )
        is ConversionPhase.StickReady -> stickReadyPanel(phase, conversion, cancel)
        is ConversionPhase.StickProblem ->
            PanelContent(phase.title, phase.body, note = "Carlink reads the stick again when it goes back into the adapter.", busy = true, actions = listOf(cancel))
        is ConversionPhase.WritingStick ->
            PanelContent(
                title = "Writing the installer to the stick",
                body = megabytes(phase.done, phase.total),
                note = "Don't unplug the adapter or take the stick out.",
                progress = fraction(phase.done, phase.total),
            )
        ConversionPhase.CheckingStick -> PanelContent("Checking the installer on the stick", "Reading it back and comparing its SHA-256.", busy = true)
        ConversionPhase.ReplugAdapter ->
            PanelContent(
                title = "Unplug the adapter and plug it back in",
                body = "Leave the stick in the adapter. Reconnect the adapter to the truck’s USB data port with Carlink open. Avoid charger power during OCBM setup.",
                note = KEEP_STICK,
                actions = listOf(PanelAction("Close", PanelActionLook.QUIET, conversion::dismiss)),
            )
        ConversionPhase.AdapterUnplugged ->
            PanelContent(
                title = "Plug the adapter back in",
                body = "Keep the stick in the adapter and Carlink open. Use the truck’s USB data port for installation and the startup test.",
                note = KEEP_STICK,
                actions = listOf(PanelAction("Close", PanelActionLook.QUIET, conversion::dismiss)),
            )
        is ConversionPhase.AsksForReplug ->
            PanelContent(phase.title, phase.body, busy = true, actions = listOf(PanelAction("Close", PanelActionLook.QUIET, conversion::dismiss)))
        is ConversionPhase.InstallingFromStick ->
            PanelContent(
                title = "The adapter is installing OCBM",
                body = phase.hint ?: "From the stick. It comes back as an OCBM adapter when it's done, within a few minutes.",
                note = "Don't unplug the adapter, take the stick out or turn off the car.",
                busy = true,
            )
    }
}

private fun fallbackPanel(
    ready: ConversionPhase.StickReady,
    conversion: StockConversion,
    cancel: PanelAction,
): PanelContent =
    PanelContent(
        title = "Use the smaller OCBM installer?",
        body =
            ready.downloadError?.let { "2.7.1 was not written. $it" }
                ?: "The adapter is ${ready.shortKb} KB short for 3.0.0. A larger USB stick won’t help. " +
                "Carlink can download, verify and write 2.7.1 to this stick. Keep it in the same adapter.",
        note = "After pairing, save the backup and test CarPlay. Finish setup in Adapter Config to update to 3.0.0.",
        actions = listOf(PanelAction("Install 2.7.1", onClick = conversion::installFallback), cancel),
    )

/** What is on the stick before writing (the installer's last report, an image already there), or the adapter back with it. */
private fun stickReadyPanel(
    ready: ConversionPhase.StickReady,
    conversion: StockConversion,
    cancel: PanelAction,
): PanelContent {
    val report = ready.report
    val said = report?.let { r -> "Its last report: ${r.headline}${r.installer?.let { " ($it)" }.orEmpty()}. ${r.paragraphs.joinToString(" ")}" }
    val write = PanelAction(if (ready.retry) "Try again" else "Write the installer", onClick = conversion::writeStick)
    val note = if (ready.retry) RETRY_NOTE else null
    return when {
        ready.returned && ready.shortKb != null ->
            fallbackPanel(ready, conversion, cancel)
        ready.returned && ready.retry -> PanelContent("The adapter didn't convert", said.orEmpty(), note = note, actions = listOf(write, cancel))
        ready.returned ->
            PanelContent(
                title = "The adapter didn't convert",
                body = (said ?: "It came back sharing the stick, and there is no OCBM_RESULT.txt on it.") + stoppedGuide(report),
                actions = listOf(PanelAction("OK", onClick = conversion::dismiss)),
            )
        else -> {
            val replaces = if (ready.hasImage) "It already holds an ${InstallerImage.FILE_NAME}: writing replaces it." else ""
            PanelContent(
                title = if (report != null) "This stick was used for OCBM before" else "Replace the installer on the stick?",
                body = listOfNotNull(said, replaces).joinToString(" ").trim(),
                note = note,
                actions = listOf(write, cancel),
            )
        }
    }
}

/** After a STOPPED install, where the stick guide is (M7). */
private fun stoppedGuide(report: StickReport?): String = if (report?.headline == StickReport.STOPPED) " The stick guide says what to do next: ${InstallerImage.STICK_GUIDE}" else ""

/** What the adapter said it is, and what it is offered: the detect cards. */
private fun offerPanel(
    offered: ConversionPhase.Offered,
    conversion: StockConversion,
    onConvert: () -> Unit,
): PanelContent {
    val info = offered.info
    val meta = listOfNotNull(offered.usbId, info.firmware, info.product).joinToString(" · ")
    val ok = PanelAction("OK", onClick = conversion::dismiss)
    val notNow = PanelAction("Not now", PanelActionLook.QUIET, conversion::dismiss)
    return when (offered.offer) {
        Offer.CONVERT ->
            PanelContent(
                meta = meta,
                title = "Step 1 · Convert to OCBM 3.0.0",
                // Scott's words (4 Nov): stock stays until the driver asks Carlink to remove it, not until a first drive.
                body =
                    "This adapter is currently running factory Carlinkit firmware. In order for you to use this Carlink app, " +
                        "you must first convert the adapter to use OCBM firmware. As a failsafe, stock Carlinkit firmware stays " +
                        "on the adapter until you ask the Carlink app to remove it.",
                note = "Park first. Have internet access and a FAT32 stick up to 16 GB with 64 MB free. Wait for the prompt to insert it.",
                actions = listOf(PanelAction("Convert to OCBM", onClick = onConvert), notNow),
            )
        Offer.NO_IMAGE -> noImagePanel(meta, conversion, notNow)
        Offer.UPDATE_FIRST ->
            PanelContent(
                meta = meta,
                title = "Check the factory firmware",
                body =
                    "Conversion needs firmware $REQUIRED_FIRMWARE. " +
                        "A newer build needs a downgrade. Check A15W compatibility before changing firmware. Reconnect without a stick to check again.",
                actions = listOf(ok),
            )
        Offer.UNSUPPORTED ->
            PanelContent(
                meta = meta,
                title = "Carlink can't convert this adapter",
                body =
                    info.product?.let { "The installer is for the Carlinkit A15W (CPC200-CCPA). This adapter says it is a $it." }
                        ?: "It didn't say which model it is, so Carlink won't convert it.",
                actions = listOf(ok),
            )
    }
}

/** Convertible, but there is no installer: a debug build says where its bench copy goes. */
private fun noImagePanel(
    meta: String,
    conversion: StockConversion,
    notNow: PanelAction,
): PanelContent {
    val folder = conversion.benchFolder
    val name = InstallerImage.FILE_NAME
    return if (folder != null) {
        PanelContent(
            meta = meta,
            title = "No installer",
            body = "This build writes a copy of the installer kept on the head unit. Put $name and $name.sha256 in $folder, then tap Check again.",
            actions = listOf(PanelAction("Check again", onClick = conversion::recheck), notNow),
        )
    } else {
        PanelContent(meta = meta, title = "No installer", body = "This build of Carlink has no installer image yet.", actions = listOf(notNow))
    }
}

/** "Convert this adapter now?": the stick it takes, the backup that goes on it, and what not to do meanwhile. */
@Composable
private fun ConvertDialog(
    onConvert: () -> Unit,
    onDismiss: () -> Unit,
) {
    CarlinkDialog(
        title = "Convert this adapter now?",
        text =
            "Carlink writes the installer to a FAT32 USB stick (16 GB or less) that you put into the adapter. As it installs, the " +
                "adapter saves a full backup of its flash to the stick. $FIRST_STICK $KEEP_STICK Don't turn off the car while it " +
                "installs.",
        confirmLabel = "Convert",
        onConfirm = onConvert,
        onDismiss = onDismiss,
        icon = Icons.Default.SystemUpdate,
        weight = DialogWeight.CAUTION,
    )
}

private const val STOCK_TITLE = "Carlinkit firmware detected"

/**
 * The stick's backup, as the installer's result file says it (enigy/ocbm a6d7a6c): from the first install it is the
 * factory flash and the only copy, since a later install onto another stick backs up the adapter as it is then.
 */
private const val KEEP_STICK =
    "From the adapter's first install, the backup on the stick is its factory flash, and the only copy of it: keep the " +
        "stick, or copy OCBM_BACKUP to a computer. Keep it private too: the backup holds the adapter's Wi-Fi password and " +
        "Bluetooth keys."

/** An adapter converted before: the installer keeps the backup already on a stick, so the first one is the one to use. */
private const val FIRST_STICK =
    "Converted this adapter before? Use the stick from its first install: the installer keeps the backup already on it."
private const val RETRY_NOTE = "Try again writes the installer with an empty OCBM_RETRY file beside it, as the report asks."
