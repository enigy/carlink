package com.carlink.ui.settings

import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings

/**
 * The Wi-Fi link's mode in words (round 3, Settings › Adapter Config › Adapter connection › Wi-Fi link, [LinkModeRow]): the
 * two modes side by side, what each needs and costs the head unit, what a switch from one to the other leaves behind in the
 * car's Wi-Fi settings, and the hotspot's band ([HotspotBandRow]), which the device serving it sets, not Carlink. The hotspot
 * is any device's (the owner, 30 Nov: "Hotspot", so the user decides, the vehicle's own hotspot too); what an iPhone calls
 * things is an example line, never the instruction.
 */
internal object LinkModeText {
    const val TITLE = "Wi-Fi link"
    const val HOTSPOT_BAND_TITLE = "Hotspot band"

    /**
     * The hotspot's band (the owner, 28 Nov: not 2.4 GHz for every head unit): the device serving the hotspot sets it and the
     * adapter follows it; the hotspot link's request carries no band (notes/ocbm.md, ROUND 3 CONTRACT), so there is nothing to
     * pick here. An iPhone's Maximize Compatibility (on: 2.4 GHz; off: 5 GHz) is the example. Where Android reports no 5 GHz
     * ([fiveGhz] false), that this head unit likely needs 2.4 GHz.
     */
    fun hotspotBandLine(fiveGhz: Boolean): String =
        "Set on the device serving the hotspot. 2.4 GHz is needed when the head unit has 2.4 GHz Wi-Fi only; 5 GHz works if this " +
            "head unit can join it. The adapter joins either. On an iPhone: Personal Hotspot › Maximize Compatibility, on for " +
            "2.4 GHz, off for 5 GHz." +
            if (fiveGhz) "" else " $HOTSPOT_NO_5GHZ"

    /**
     * Where Android reports no 5 GHz on this head unit: the end of [hotspotBandLine], and the line of a network picked from
     * the list that the adapter heard on 5 GHz only ([HotspotPickerText.pickedLine]).
     */
    const val HOTSPOT_NO_5GHZ = "This head unit doesn't report 5 GHz Wi-Fi, so the hotspot likely needs to be on 2.4 GHz."

    /**
     * Under the mode choice: what the shown mode means for the head unit, or, with none picked yet, both side by side (the
     * owner: a new set-up picks neither). While the driver's pick isn't set up yet, which link Carlink still uses. On the
     * hotspot, until this head unit has sent it to the adapter, that joining it alone isn't enough (the 29 Nov truck test).
     */
    fun modeLine(s: WifiLinkSettings): String {
        val what =
            when (s.modeChoice) {
                null ->
                    "Pick one. Hotspot: the head unit keeps its internet, and the hotspot must be on. " +
                        "Adapter's Wi-Fi: no hotspot needed, but no internet for the head unit."
                LinkMode.HOTSPOT ->
                    "The adapter and this head unit both join a hotspot, so the head unit keeps its internet: a phone's, the " +
                        "vehicle's own, or another device's. Turn the hotspot on, and join it in the car's Wi-Fi settings." +
                        (if (s.hotspotLink) "" else " ${RouteText.HOTSPOT_JOIN_NOT_ENOUGH}") +
                        " $HOTSPOT_EXAMPLE"
                LinkMode.AP ->
                    "This head unit joins the adapter's own Wi-Fi, the one your iPhone uses for CarPlay. No hotspot needed, but the " +
                        "head unit has no internet over it."
            }
        return if (s.switching) "$what Until this is set up, Carlink keeps using ${linkName(s.linkedMode)}." else what
    }

    /** An iPhone's switch for the hotspot: the example, after the instruction. */
    const val HOTSPOT_EXAMPLE = "On an iPhone, the hotspot is Settings › Personal Hotspot."

    /** A mode as a sentence names the network it uses. */
    fun linkName(mode: LinkMode?): String = if (mode == LinkMode.HOTSPOT) "the hotspot" else "the adapter's Wi-Fi"

    /**
     * What to do next while Wi-Fi is chosen and nothing is set up, by the mode picked: the end of the Adapter connection
     * row's line, after the words that Carlink uses USB meanwhile ([RouteText.notSetUpLine]).
     */
    fun notSetUpLine(picked: LinkMode?): String =
        when (picked) {
            null -> "Pick a Wi-Fi link below, then set it up."
            LinkMode.HOTSPOT -> "Send the hotspot's name and password to the adapter below."
            LinkMode.AP -> "Set up the adapter's Wi-Fi below."
        }

    /**
     * After a send that replaced the AP link ([WifiLinkText.sentLine]): the adapter's network the car's Wi-Fi settings should
     * forget ([leftAp], its name, or empty when the adapter never named it), or the head unit may join it rather than the
     * hotspot, where the adapter now listens; nothing when no AP link was replaced (null).
     */
    fun forgetAp(leftAp: String?): String =
        when {
            leftAp == null -> ""
            leftAp.isEmpty() -> " In the car's Wi-Fi settings, forget the adapter's own Wi-Fi, so the head unit stays on the hotspot."
            else -> " In the car's Wi-Fi settings, forget \"$leftAp\", so the head unit stays on the hotspot."
        }
}
