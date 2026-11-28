package com.carlink.ui.settings

import com.carlink.link.ApBand
import com.carlink.link.WifiLinkSettings
import com.carlink.ocbm.WifiLinkInfo

/**
 * The band of the adapter's own Wi-Fi in words ([WifiLinkGroup]'s band row, the move's question, the trial): 5 GHz offered
 * only where this head unit's Wi-Fi has it (round 2's contract, [ApBand.offered]), and a band change within the AP link on
 * the adapter's trial: unless a Wi-Fi host links on the new band within 3 minutes, the adapter goes back to the other one
 * by itself (notes/ocbm.md, ROUND 2, `band_pending`).
 */
internal object ApBandText {
    const val TITLE = "Adapter Wi-Fi band"
    const val CONFIRM = "Move"

    /** The adapter's band trial (notes/ocbm.md, ROUND 2: BAND_TRIAL 180 s), in the driver's words. */
    const val TRIAL_MINUTES = 3

    /** The trial in one sentence, as the adapter runs it after a move to [to] (notes/ocbm.md, ROUND 2's suggested words). */
    fun trialLine(to: ApBand): String = "The adapter goes back to ${to.other.label} by itself after $TRIAL_MINUTES minutes if this head unit can't reach it on ${to.label}."

    /**
     * The band row's line: what 2.4 GHz is for, or, when the adapter runs another band than the one the next set-up sends
     * (MGMT_INFO's `ap_band`), that the set-up moves it. [fiveGhz]: this head unit's Wi-Fi has 5 GHz; without it the row
     * offers no choice, and says why.
     */
    fun bandLine(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
        fiveGhz: Boolean,
    ): String {
        val send = ApBand.toSend(s.band, fiveGhz)
        val running = ApBand.ofCode(info?.apBand)?.takeIf { s.apLink && it != send }
        return when {
            running != null && !fiveGhz -> "The adapter's Wi-Fi is on ${running.label}, which this head unit can't see. Tap Set up again to move it to ${send.label}."
            running != null -> "The adapter's Wi-Fi is on ${running.label} now. Tap Set up again to move it to ${send.label}."
            !fiveGhz -> "2.4 GHz: this head unit's Wi-Fi has no 5 GHz."
            else -> "2.4 GHz works with most head units. The adapter takes the band at the set-up."
        }
    }

    /**
     * Whether a set-up sending [band] now would move the adapter's Wi-Fi off the band it runs ([info]): then it asks first.
     * Only the AP link's object names a band, so a move from the hotspot never asks (it is not on trial either).
     */
    fun movesBand(
        band: ApBand,
        info: WifiLinkInfo?,
    ): Boolean = ApBand.ofCode(info?.apBand)?.let { it != band } == true

    fun dialogTitle(band: ApBand): String = "Move the adapter's Wi-Fi to ${band.label}?"

    fun dialogText(band: ApBand): String = "The adapter restarts its Wi-Fi on ${band.label}, and your iPhone reconnects to it. ${trialLine(band)}"

    /** While MGMT_INFO says a band change is on trial (`band_pending`): which band it goes back to, and when. */
    fun pendingLine(info: WifiLinkInfo): String? {
        if (!info.bandPending) return null
        val now = ApBand.ofCode(info.apBand) ?: return null
        return "On trial: if this head unit can't reach the adapter on ${now.label} within $TRIAL_MINUTES minutes of the change, its Wi-Fi " +
            "goes back to ${now.other.label} by itself."
    }
}
