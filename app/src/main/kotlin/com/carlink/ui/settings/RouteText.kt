package com.carlink.ui.settings

import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.SessionRoute
import com.carlink.link.WifiLinkSettings

/**
 * Which road the live session uses, in the driver's words. The owner's truck test of 29 Nov: Wi-Fi was chosen but never set
 * up on that head unit, the session went over the USB bridge, and nothing on screen said so. Shown on About's adapter card
 * ([cardLine]), under Adapter Config's Adapter connection ([rowLine], through [WifiLinkText.connectionLine]) and in Adapter
 * Config's line in the list ([summaryWords]). The road is the session's own ([SessionRoute], from the transport it holds),
 * never the setting's, and with no session none is claimed.
 *
 * Every string here is new on 29 Nov and the owner's to approve, so they are kept together: the roads, why a session on USB
 * isn't on the Wi-Fi chosen, the not-set-up lines, the hotspot's set-up sentence and the list's pointer to About.
 */
internal object RouteText {
    const val OVER_WIFI = "Connected over Wi-Fi"
    const val OVER_USB_BRIDGE = "Connected over USB (bridge)"
    const val OVER_USB_DIRECT = "Connected over USB (direct)"

    /** A session that is on USB with Wi-Fi not set up: the next start takes USB as well. */
    const val USING_USB = "using USB"

    /** After a note that a choice applies from the next connection; the words the Adapter connection row always had. */
    const val RESET_APPLIES = "Reset connection applies it now."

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
        KEY_UNREADABLE("this head unit can no longer read its Wi-Fi key"),
        NOT_FOUND("the adapter wasn't found on Wi-Fi"),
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
                    LinkMode.HOTSPOT -> "$OVER_WIFI (iPhone's hotspot)"
                    LinkMode.AP -> "$OVER_WIFI (adapter's Wi-Fi)"
                    null -> OVER_WIFI
                }
            ConnectOrder.Route.USB_BRIDGE -> OVER_USB_BRIDGE
            ConnectOrder.Route.USB_DIRECT -> OVER_USB_DIRECT
        }

    /**
     * Why the session's road isn't the one the choice gives: for a session on USB with Wi-Fi chosen, by what this head unit
     * holds now (no set-up, a key it can't read) and else by what the start found (no adapter on Wi-Fi, no answer over it,
     * the key not read just then); for a choice made during the session, that it applies from the next connection. Null when
     * the road is the one chosen.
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
            !s.setUp -> Why.NOT_SET_UP
            else ->
                when (session.wifiSkipped) {
                    SessionRoute.WifiSkip.NOT_FOUND -> Why.NOT_FOUND
                    SessionRoute.WifiSkip.NO_HELLO_ACK -> Why.NO_ANSWER
                    SessionRoute.WifiSkip.KEY_UNREADABLE -> Why.KEY_NOT_NOW
                    // Wi-Fi chosen or set up during this session, which started on USB.
                    SessionRoute.WifiSkip.NOT_CHOSEN, SessionRoute.WifiSkip.NOT_SET_UP, null -> Why.NEXT_WIFI
                }
        }
    }

    /** About's adapter card: the road and why it isn't the one chosen; null with no session, so no road is claimed. */
    fun cardLine(
        s: WifiLinkSettings,
        session: SessionRoute?,
        bridgeInstalled: Boolean,
    ): String? = session?.let { r -> connected(r) + why(s, r, bridgeInstalled)?.let { " — ${it.words}" }.orEmpty() }

    /**
     * The Adapter connection row while a session is up: the road, then why it isn't the one chosen. With Wi-Fi not set up
     * here, or its key unreadable, that comes first, with the step to take below ([LinkModeText.notSetUpLine]).
     */
    fun rowLine(
        s: WifiLinkSettings,
        session: SessionRoute,
        bridgeInstalled: Boolean,
    ): String {
        val road = connected(session)
        return when (val why = why(s, session, bridgeInstalled)) {
            null -> "$road."
            Why.NOT_SET_UP, Why.KEY_UNREADABLE -> notReadyLine(why, road.lowercaseFirst(), s.modeChoice)
            Why.NEXT_WIFI, Why.NEXT_USB_BRIDGE, Why.NEXT_USB_DIRECT -> "$road — ${why.words}. $RESET_APPLIES"
            Why.NOT_FOUND, Why.NO_ANSWER, Why.KEY_NOT_NOW -> "$road — ${why.words}."
        }
    }

    /**
     * The Adapter connection row with Wi-Fi chosen and not set up on this head unit ([unreadable]: its key can't be read,
     * which keeps its own words) and no session: that Carlink uses USB meanwhile, and the step to take below.
     */
    fun notSetUpLine(
        s: WifiLinkSettings,
        unreadable: Boolean,
    ): String = notReadyLine(if (unreadable) Why.KEY_UNREADABLE else Why.NOT_SET_UP, USING_USB, s.modeChoice)

    private fun notReadyLine(
        why: Why,
        road: String,
        picked: LinkMode?,
    ): String = "${why.words.replaceFirstChar { it.uppercaseChar() }} — $road. ${LinkModeText.notSetUpLine(picked)}"

    /** Adapter Config's line in the list: the road, short ("connected over USB (bridge)"), without the Wi-Fi link's mode. */
    fun summaryWords(session: SessionRoute): String = connected(session.copy(mode = null)).lowercaseFirst()

    private fun String.lowercaseFirst(): String = replaceFirstChar { it.lowercaseChar() }
}
