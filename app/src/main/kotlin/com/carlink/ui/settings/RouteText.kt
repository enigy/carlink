package com.carlink.ui.settings

import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.WifiLinkSettings

/**
 * Which road the live session uses, in the driver's words. The owner's truck test of 29 Nov: Wi-Fi was chosen but never set
 * up on that head unit, the session went over the USB bridge, and nothing on screen said so. Shown on About's adapter card
 * ([cardLine]), under Adapter Config's Adapter connection ([rowLine], through [WifiLinkText.connectionLine]) and in Adapter
 * Config's line in the list ([summaryWords]). The road is the session's own ([SessionRoute], from the transport it holds),
 * never the setting's, and with no session none is claimed.
 *
 * Every string here is the owner's to approve, so they are kept together: the roads, why a session on USB isn't on the Wi-Fi
 * chosen, cause by cause (the 30 Nov drive: "the adapter wasn't found on Wi-Fi" stood for all of them), what gets Wi-Fi back
 * ([fix]), the connecting screen's line while Wi-Fi is waited for ([statusLine]), the not-set-up lines, the hotspot's set-up
 * sentence and the list's pointer to About.
 */
@Suppress("TooManyFunctions") // one function per line Settings words, kept together for the owner to read
internal object RouteText {
    const val OVER_WIFI = "Connected over Wi-Fi"
    const val OVER_USB_BRIDGE = "Connected over USB (bridge)"
    const val OVER_USB_DIRECT = "Connected over USB (direct)"

    /** A session that is on USB with Wi-Fi not set up: the next start takes USB as well. */
    const val USING_USB = "using USB"

    /**
     * Wi-Fi chosen and not set up here, with no session ([notSetUpLine]): the set-up goes over USB, and Android may ask for
     * it first. Without the bridge that USB is Carlink's own, Android's prompt to allow (the owner's truck, 3 Dec 2026,
     * Carlink 3.37: asked once, allowed, the Wi-Fi link set up over it, then Wi-Fi with no USB). True with the bridge too,
     * whose adapter attached during boot gets a one-tap prompt, so the words don't ask which.
     */
    const val USB_FOR_SET_UP = "$USING_USB for the set-up: allow USB access if Android asks"

    /** After a note that a choice applies from the next connection; the words the Adapter connection row always had. */
    const val RESET_APPLIES = "Reset connection applies it now."

    /**
     * What gets Wi-Fi back for a session on USB: Reset connection ends it with CT_STOP and keeps USB quiet for 20 s, so the
     * adapter turns its Wi-Fi link back on (with the firmware change of 30 Nov, after any USB-only start), and the next start
     * looks for it on Wi-Fi first, with its fair time.
     */
    const val WIFI_BACK = "Reset connection gets Wi-Fi back."

    /**
     * The adapter's own word, while a session is on USB with Wi-Fi chosen: MGMT_INFO's `usb_only` (the firmware of 30 Nov)
     * says this adapter start is USB-only. Said only when the adapter says it; older firmware says nothing.
     */
    const val USB_IN_USE = "The adapter's Wi-Fi link is off because USB is in use."

    /** Before [WIFI_BACK], when the head unit isn't on the link's network: that step first. */
    const val JOIN_HOTSPOT_FIRST = "Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back."
    const val JOIN_ADAPTER_WIFI_FIRST = "Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back."

    /**
     * After a set-up the adapter took over a session on USB (the emulator, 30 Nov: "looks to still be using USB"): the session
     * stays on USB, the decided behaviour (no switch by itself), and what moves Carlink to Wi-Fi: with the head unit on the
     * hotspot, or when that can't be told ([STAYS_ON_USB]); off it, on no Wi-Fi network or another, the join first
     * ([STAYS_ON_USB_JOIN_HOTSPOT]). The AP link's head unit joins the adapter's Wi-Fi first ([STAYS_ON_USB_JOIN_ADAPTER_WIFI]).
     */
    const val STAYS_ON_USB = "This session stays on USB; Reset connection switches to Wi-Fi."
    const val STAYS_ON_USB_JOIN_HOTSPOT = "This session stays on USB. $JOIN_HOTSPOT_FIRST"
    const val STAYS_ON_USB_JOIN_ADAPTER_WIFI = "This session stays on USB. $JOIN_ADAPTER_WIFI_FIRST"

    /**
     * After a Wi-Fi set-up the adapter took over a session on USB, Carlink restarts CarPlay on the Wi-Fi link by itself, once
     * (the owner, 2 Dec: having to tap Reset connection after it was "very confusing and unintuitive"; [LinkRestart]). Said
     * before the tap where it will ([RESTARTS_AFTER]: a session on USB, no phone call, parked), while it runs ([RESTARTING]),
     * and while it waits for the head unit to join the link's network, the driver's step ([JOIN_HOTSPOT_THEN_RESTART],
     * [JOIN_ADAPTER_WIFI_THEN_RESTART]): in place of the words that sent the driver to Reset connection. A phone call, or the
     * vehicle not known to be parked, keeps those words and the way by hand.
     */
    const val RESTARTS_AFTER = "CarPlay then restarts to use the Wi-Fi link."
    const val RESTARTING = "Restarting CarPlay to use the Wi-Fi link."
    const val RESTARTS_BY_ITSELF = "CarPlay then restarts on the Wi-Fi link by itself."
    const val JOIN_HOTSPOT_THEN_RESTART = "Join the hotspot in the car's Wi-Fi settings; $RESTARTS_BY_ITSELF"
    const val JOIN_ADAPTER_WIFI_THEN_RESTART = "Join the adapter's Wi-Fi in the car's Wi-Fi settings; $RESTARTS_BY_ITSELF"

    /**
     * Under the choice with USB chosen and the Wi-Fi set-up kept here (A3), where choosing Wi-Fi again restarts CarPlay on
     * it ([LinkRestart.chosen]): what the tap does, before it.
     */
    const val WIFI_AGAIN_RESTARTS = "Choosing Wi-Fi sets the Wi-Fi link up again; $RESTARTS_AFTER"

    /**
     * Near the hotspot's set-up, while this head unit has none (the 29 Nov truck test): joining the hotspot in the car's
     * Wi-Fi settings, which the mode's line asks for, is half of it; the adapter is told the hotspot only by Carlink.
     */
    const val HOTSPOT_JOIN_NOT_ENOUGH = "Joining it there isn't enough by itself: send it to the adapter below too, once, from this head unit."

    /** Adapter Config's line in the list when the adapter's health isn't all there: its status card is About's since 28 Nov. */
    const val CHECK_STATUS_IN_ABOUT = "check status in About"

    /** What follows the road when it isn't the one the driver's choice gives ([why]). */
    enum class Why(
        val words: String,
    ) {
        NOT_SET_UP("Wi-Fi isn't set up on this head unit yet"),

        /**
         * Wi-Fi chosen again after a USB road, its set-up kept here while the adapter has none (the owner, 1 Dec, A3): Carlink
         * sends it to the adapter by itself over the next session that can carry it, one on USB.
         */
        REMEMBERED("Carlink sets Wi-Fi up again at the next connection"),
        KEY_UNREADABLE("this head unit can no longer read its Wi-Fi key"),
        NO_WIFI("this head unit wasn't on Wi-Fi"),
        NOT_ON_HOTSPOT("this head unit wasn't on the hotspot"),
        NOT_ON_ADAPTER_WIFI("this head unit wasn't on the adapter's Wi-Fi"),
        NOT_FOUND("the adapter wasn't found on Wi-Fi"),
        DOOR_CLOSED("the adapter's Wi-Fi link was off: USB was used in this adapter start"),
        KEY_REFUSED("the adapter refused this head unit's Wi-Fi key"),
        NO_ANSWER("the adapter didn't answer on Wi-Fi"),
        KEY_NOT_NOW("this head unit couldn't read its Wi-Fi key just now"),
        NEXT_WIFI("Wi-Fi from the next connection"),
        NEXT_USB_BRIDGE("USB bridge from the next connection"),
        NEXT_USB_DIRECT("USB direct from the next connection"),
    }

    /** The road: "Connected over USB (bridge)"; over Wi-Fi with the link's mode as the Wi-Fi link choice names it. */
    fun connected(session: SessionRoute): String =
        when (session.route) {
            ConnectOrder.Route.WIFI ->
                when (session.mode) {
                    LinkMode.HOTSPOT -> "$OVER_WIFI (hotspot)"
                    LinkMode.AP -> "$OVER_WIFI (adapter's Wi-Fi)"
                    null -> OVER_WIFI
                }
            ConnectOrder.Route.USB_BRIDGE -> OVER_USB_BRIDGE
            ConnectOrder.Route.USB_DIRECT -> OVER_USB_DIRECT
        }

    /**
     * Why the session's road isn't the one the choice gives: for a session on USB with Wi-Fi chosen, by what this head unit
     * holds now (no set-up, a key it can't read) and else by what the start found, cause by cause ([SessionRoute.WifiSkip]);
     * for a choice made during the session, that it applies from the next connection. Null when the road is the one chosen.
     */
    fun why(
        s: WifiLinkSettings,
        session: SessionRoute,
        bridgeInstalled: Boolean,
    ): Why? {
        if (!s.wifiChosen) {
            val expected = ConnectOrder.routes(s, bridgeInstalled).first()
            return when {
                session.route == expected -> null
                expected == ConnectOrder.Route.USB_BRIDGE -> Why.NEXT_USB_BRIDGE
                else -> Why.NEXT_USB_DIRECT
            }
        }
        return when {
            session.route == ConnectOrder.Route.WIFI -> null
            s.keyUnreadable -> Why.KEY_UNREADABLE
            s.remembered -> Why.REMEMBERED
            !s.setUp -> Why.NOT_SET_UP
            else -> skipWhy(session.wifiSkipped, s.linkedMode)
        }
    }

    /** A start's cause ([SessionRoute.WifiSkip]) in the driver's words, by the link's mode. */
    private fun skipWhy(
        skipped: SessionRoute.WifiSkip?,
        mode: LinkMode?,
    ): Why =
        when (skipped) {
            SessionRoute.WifiSkip.NO_WIFI -> Why.NO_WIFI
            SessionRoute.WifiSkip.NOT_ON_LINK_NETWORK -> if (mode == LinkMode.AP) Why.NOT_ON_ADAPTER_WIFI else Why.NOT_ON_HOTSPOT
            SessionRoute.WifiSkip.NOT_FOUND -> Why.NOT_FOUND
            SessionRoute.WifiSkip.DOOR_CLOSED -> Why.DOOR_CLOSED
            SessionRoute.WifiSkip.KEY_REFUSED -> Why.KEY_REFUSED
            SessionRoute.WifiSkip.NO_HELLO_ACK -> Why.NO_ANSWER
            SessionRoute.WifiSkip.KEY_UNREADABLE -> Why.KEY_NOT_NOW
            // Wi-Fi chosen or set up during this session, which started on USB.
            SessionRoute.WifiSkip.NOT_CHOSEN, SessionRoute.WifiSkip.NOT_SET_UP, null -> Why.NEXT_WIFI
        }

    /**
     * What gets Wi-Fi back for a session on USB for [why] (the owner, 30 Nov: say what does, don't switch by itself): the
     * link's network joined first when the head unit wasn't on it, the key sent again when the adapter refused it, else
     * Reset connection. Null for the reasons that aren't a miss.
     */
    fun fix(
        why: Why,
        mode: LinkMode?,
    ): String? =
        when (why) {
            Why.NO_WIFI, Why.NOT_ON_HOTSPOT, Why.NOT_ON_ADAPTER_WIFI -> if (mode == LinkMode.AP) JOIN_ADAPTER_WIFI_FIRST else JOIN_HOTSPOT_FIRST
            Why.KEY_REFUSED -> if (mode == LinkMode.AP) "Tap Set up again." else "Send the hotspot again."
            Why.NOT_FOUND, Why.DOOR_CLOSED, Why.NO_ANSWER, Why.KEY_NOT_NOW -> WIFI_BACK
            Why.NOT_SET_UP, Why.KEY_UNREADABLE, Why.REMEMBERED, Why.NEXT_WIFI, Why.NEXT_USB_BRIDGE, Why.NEXT_USB_DIRECT -> null
        }

    /**
     * Where Carlink's own restart after the driver's set-up stands ([LinkRestart.status]), in place of what gets Wi-Fi back by
     * hand: the wait for the head unit to join the link's network ([mode]'s), or the restart itself. Null for none, and once
     * a wait ended with none: the words by hand then.
     */
    fun restartLine(
        status: LinkRestart.Status?,
        mode: LinkMode?,
    ): String? =
        when (status) {
            LinkRestart.Status.RESTARTING -> RESTARTING
            LinkRestart.Status.AFTER_JOIN -> if (mode == LinkMode.AP) JOIN_ADAPTER_WIFI_THEN_RESTART else JOIN_HOTSPOT_THEN_RESTART
            LinkRestart.Status.BY_HAND, null -> null
        }

    /**
     * About's adapter card: the road, why it isn't the one chosen, the adapter's own word that its Wi-Fi link is off while
     * USB is in use ([usbOnly], MGMT_INFO's), and what gets Wi-Fi back ([fix]; for Wi-Fi set up during this session,
     * [nextWifi], by whether the head unit is off the link's network, [offLink]), or, after a set-up of the driver's, where
     * Carlink's own restart stands ([restart]); null with no session, so no road is claimed.
     */
    @Suppress("LongParameterList") // the settings, the session, then what Settings polls of the adapter, the head unit and the restart
    fun cardLine(
        s: WifiLinkSettings,
        session: SessionRoute?,
        bridgeInstalled: Boolean,
        usbOnly: Boolean? = null,
        offLink: Boolean = false,
        restart: LinkRestart.Status? = null,
    ): String? =
        session?.let { r ->
            val why = why(s, r, bridgeInstalled) ?: return@let connected(r)
            val after = if (why == Why.NEXT_WIFI) ". ${nextWifi(s.linkedMode, offLink, restart)}" else after(why, s.linkedMode, usbOnly, restart)
            connected(r) + " — ${why.words}" + after
        }

    /**
     * What gets Wi-Fi back for a session on USB once Wi-Fi is chosen and set up during it (a Send over USB, the emulator of
     * 30 Nov): Reset connection, after joining the link's network when the head unit is off it ([offLink]); after a set-up
     * of the driver's, Carlink's own restart ([restartLine]).
     */
    private fun nextWifi(
        mode: LinkMode?,
        offLink: Boolean,
        restart: LinkRestart.Status?,
    ): String =
        restartLine(restart, mode) ?: when {
            !offLink -> RESET_APPLIES
            mode == LinkMode.AP -> JOIN_ADAPTER_WIFI_FIRST
            else -> JOIN_HOTSPOT_FIRST
        }

    /**
     * After a cause, in its own sentences: the adapter's word that its Wi-Fi link is off because USB is in use ([usbOnly]
     * true; a shut door already says so), then what gets Wi-Fi back, or Carlink's own restart after a set-up of the driver's
     * ([restart]); empty for a reason that isn't a miss.
     */
    private fun after(
        why: Why,
        mode: LinkMode?,
        usbOnly: Boolean?,
        restart: LinkRestart.Status? = null,
    ): String {
        val fix = fix(why, mode)?.let { restartLine(restart, mode) ?: it } ?: return ""
        val usb = if (usbOnly == true && why != Why.DOOR_CLOSED) " $USB_IN_USE" else ""
        return ".$usb $fix"
    }

    /**
     * The Adapter connection row while a session is up: the road, then why it isn't the one chosen, the adapter's word that
     * its Wi-Fi link is off while USB is in use ([usbOnly]), and what gets Wi-Fi back (for Wi-Fi set up during this session,
     * by whether the head unit is off the link's network: [offLink]), or, after a set-up of the driver's, where Carlink's own
     * restart stands ([restart]).
     * With Wi-Fi not set up here, or its key unreadable, that comes first, with the step to take below
     * ([LinkModeText.notSetUpLine]); with its set-up kept here for the adapter (A3), that Carlink sends it again ([rememberedLine]).
     * With USB chosen and that set-up kept, where choosing Wi-Fi again would restart CarPlay on it ([restartsOnWifi]: a session
     * on USB, no phone call, parked), that it does ([WIFI_AGAIN_RESTARTS]).
     */
    @Suppress("LongParameterList") // the settings, the session, then what Settings polls of the adapter, the head unit and the restart
    fun rowLine(
        s: WifiLinkSettings,
        session: SessionRoute,
        bridgeInstalled: Boolean,
        usbOnly: Boolean? = null,
        offLink: Boolean = false,
        restart: LinkRestart.Status? = null,
        restartsOnWifi: Boolean = false,
    ): String {
        val road = connected(session)
        val why = why(s, session, bridgeInstalled) ?: return "$road." + if (restartsOnWifi && s.remembered) " $WIFI_AGAIN_RESTARTS" else ""
        return when (why) {
            Why.NOT_SET_UP, Why.KEY_UNREADABLE -> notReadyLine(why, road.lowercaseFirst(), s.modeChoice)
            Why.REMEMBERED -> rememberedLine(road.lowercaseFirst())
            Why.NEXT_WIFI -> "$road — ${why.words}. ${nextWifi(s.linkedMode, offLink, restart)}"
            Why.NEXT_USB_BRIDGE, Why.NEXT_USB_DIRECT -> "$road — ${why.words}. $RESET_APPLIES"
            else -> "$road — ${why.words}" + after(why, s.linkedMode, usbOnly, restart).ifEmpty { "." }
        }
    }

    /**
     * The Adapter connection row with Wi-Fi chosen and not set up on this head unit ([unreadable]: its key can't be read,
     * which keeps its own words) and no session: that Carlink uses USB for the set-up, allowed if Android asks
     * ([USB_FOR_SET_UP]), and the step to take below.
     */
    fun notSetUpLine(
        s: WifiLinkSettings,
        unreadable: Boolean,
    ): String = notReadyLine(if (unreadable) Why.KEY_UNREADABLE else Why.NOT_SET_UP, USB_FOR_SET_UP, s.modeChoice)

    private fun notReadyLine(
        why: Why,
        road: String,
        picked: LinkMode?,
    ): String = "${why.words.replaceFirstChar { it.uppercaseChar() }} — $road. ${LinkModeText.notSetUpLine(picked)}"

    /**
     * The Adapter connection row with Wi-Fi chosen and its set-up kept here, not on the adapter (A3): that Carlink sends it
     * again by itself, then the road meanwhile ([road]: [USING_USB] with no session). Nothing for the driver to do.
     */
    fun rememberedLine(road: String = USING_USB): String = "${Why.REMEMBERED.words} — $road."

    /** Adapter Config's line in the list: the road, short ("connected over USB (bridge)"), without the Wi-Fi link's mode. */
    fun summaryWords(session: SessionRoute): String = connected(session.copy(mode = null)).lowercaseFirst()

    /** The connecting screen while the head unit waits for the hotspot (LoadingSteps shows it as is). */
    const val WAITING_FOR_HOTSPOT = "Waiting for the hotspot"

    /** The AP link, the head unit not on the adapter's Wi-Fi: it hasn't joined it yet. */
    const val WAITING_FOR_ADAPTER_WIFI = "Waiting for the adapter's Wi-Fi: join it in the car's Wi-Fi settings"
    const val NOT_FOUND_ON_WIFI = "Adapter not found on Wi-Fi"
    const val DOOR_CLOSED_STATUS = "The adapter's Wi-Fi link is off: USB was used in this adapter start"
    const val KEY_REFUSED_STATUS = "The adapter refused this head unit's Wi-Fi key"

    /**
     * The connecting screen's line after a search that found nothing, for its [cause], by the link's [mode]; while the head
     * unit isn't on the link's network, the time until USB is tried ([usbInMs], to the next 5 s; null when it won't be).
     */
    fun statusLine(
        cause: SessionRoute.WifiSkip?,
        mode: LinkMode?,
        usbInMs: Long? = null,
    ): String {
        val usbIn = usbInMs?.takeIf { it > 0L }?.let { " — USB in ${(it + ROUND_UP_MS) / FIVE_S_MS * FIVE_S} s" }.orEmpty()
        return when (cause) {
            SessionRoute.WifiSkip.NO_WIFI -> (if (mode == LinkMode.AP) WAITING_FOR_ADAPTER_WIFI else WAITING_FOR_HOTSPOT) + usbIn
            SessionRoute.WifiSkip.NOT_ON_LINK_NETWORK ->
                (if (mode == LinkMode.AP) WAITING_FOR_ADAPTER_WIFI else "$WAITING_FOR_HOTSPOT: this head unit is on another Wi-Fi network") + usbIn
            SessionRoute.WifiSkip.DOOR_CLOSED -> DOOR_CLOSED_STATUS
            SessionRoute.WifiSkip.KEY_REFUSED -> KEY_REFUSED_STATUS
            else -> NOT_FOUND_ON_WIFI
        }
    }

    private const val FIVE_S = 5L
    private const val FIVE_S_MS = 5_000L
    private const val ROUND_UP_MS = FIVE_S_MS - 1L

    private fun String.lowercaseFirst(): String = replaceFirstChar { it.lowercaseChar() }
}
