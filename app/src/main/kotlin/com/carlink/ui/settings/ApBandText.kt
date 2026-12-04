package com.carlink.ui.settings

import com.carlink.link.ApBand
import com.carlink.link.WifiLinkSettings
import com.carlink.ocbm.WifiLinkInfo

/**
 * The band of the adapter's own Wi-Fi in words ([BandRow], the move's question, the trial). Both bands are offered on every
 * head unit and a new set-up has neither picked (the owner, 28 Nov: "let's not presume it has to be 2.4ghz for all makes
 * and models"): the driver picks one before the first set-up sends it. Android's word on this head unit's 5 GHz
 * ([com.carlink.link.HeadUnitWifi]) is a hint under the choice ([NO_5GHZ]), never a gate.
 *
 * What the adapter does with the band (notes/ocbm.md, ROUND 2 and the ROUND 3 CONTRACT): a first set-up, and one that moves
 * it from the hotspot, takes the band at once and undoes nothing by itself; a band change within the AP link is on
 * the adapter's trial: unless a Wi-Fi host links on the new band within 3 minutes, it goes back to the other one by itself
 * (`band_pending`). Only the words for such a change speak of going back.
 */
internal object ApBandText {
    const val TITLE = "Adapter Wi-Fi band"
    const val CONFIRM = "Move"

    /** After the band line where Android reports no 5 GHz on this head unit's Wi-Fi: a hint, the choice stays both bands. */
    const val NO_5GHZ = "This head unit doesn't report 5 GHz Wi-Fi, so 5 GHz may not work."

    /** The adapter's band trial (notes/ocbm.md, ROUND 2: BAND_TRIAL 180 s), in the driver's words. */
    const val TRIAL_MINUTES = 3

    /**
     * The band the row shows chosen, and the next set-up sends: the driver's pick; else, once the adapter's MGMT_INFO is
     * known ([info]), the band its Wi-Fi runs on the AP link (`ap_band`; none on the hotspot link or with no link); else,
     * with no word from the adapter, the band it took at this head unit's last set-up of the AP link. Null when none of
     * these: a new set-up picks no band by itself, and Set up waits for the driver's.
     */
    fun selected(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
    ): ApBand? = s.pickedBand ?: if (info != null) ApBand.ofCode(info.apBand) else s.band?.takeIf { s.apLink }

    /** The trial in one sentence, as the adapter runs it after a move to [to] (notes/ocbm.md, ROUND 2's suggested words). */
    fun trialLine(to: ApBand): String = "The adapter goes back to ${to.other.label} by itself after $TRIAL_MINUTES minutes if this head unit can't reach it on ${to.label}."

    /**
     * The band row's line: to pick a band ([selected] none); that the adapter takes the band at the set-up (it says of none
     * running: a first set-up, a move from the hotspot, or no word from it); the band its Wi-Fi runs, and that a set-up moves
     * it when another is chosen. Then [NO_5GHZ] where Android reports no 5 GHz here ([fiveGhz] false), and only there.
     */
    fun bandLine(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
        fiveGhz: Boolean,
    ): String {
        val chosen = selected(s, info)
        val running = ApBand.ofCode(info?.apBand)
        val line =
            when {
                chosen == null -> "Pick a band for the adapter's Wi-Fi."
                running == null -> "The adapter takes the band at the set-up."
                running != chosen -> "The adapter's Wi-Fi is on ${running.label} now. Tap ${if (s.apLink) "Set up again" else "Set up"} to move it to ${chosen.label}."
                else -> "The adapter's Wi-Fi is on ${running.label}."
            }
        return if (fiveGhz) line else "$line $NO_5GHZ"
    }

    /**
     * Whether a set-up sending [band] now would move the adapter's Wi-Fi off the band it runs ([info]): then it asks first.
     * Only the AP link's object names a band, so a first set-up or a move from the hotspot never asks (nor is on trial).
     */
    fun movesBand(
        band: ApBand,
        info: WifiLinkInfo?,
    ): Boolean = ApBand.ofCode(info?.apBand)?.let { it != band } == true

    fun dialogTitle(band: ApBand): String = "Move the adapter's Wi-Fi to ${band.label}?"

    /**
     * The move's question: what the move does, where Carlink then restarts CarPlay on the link by itself ([restarts]: a session
     * on USB, no phone call, parked) that it does, and the trial.
     */
    fun dialogText(
        band: ApBand,
        restarts: Boolean = false,
    ): String = "The adapter restarts its Wi-Fi on ${band.label}, and your iPhone reconnects to it. ${if (restarts) RouteText.RESTARTS_AFTER + " " else ""}${trialLine(band)}"

    /** While MGMT_INFO says a band change is on trial (`band_pending`): which band it goes back to, and when. */
    fun pendingLine(info: WifiLinkInfo): String? {
        if (!info.bandPending) return null
        val now = ApBand.ofCode(info.apBand) ?: return null
        return "On trial: if this head unit can't reach the adapter on ${now.label} within $TRIAL_MINUTES minutes of the change, its Wi-Fi " +
            "goes back to ${now.other.label} by itself."
    }
}
