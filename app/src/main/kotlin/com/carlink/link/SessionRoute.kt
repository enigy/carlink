package com.carlink.link

/**
 * The road the live session took to the adapter, and, when that isn't Wi-Fi, why Wi-Fi wasn't it. The owner's truck test of
 * 29 Nov is why: Wi-Fi was chosen and the head unit joined the hotspot in Android's Wi-Fi settings, but Carlink's own set-up
 * was never run on that head unit, so the session went over the USB bridge, and neither the log nor the screen said so.
 *
 * Recorded by the start that took the road (CarlinkManager, at the adapter's CT_HELLO_ACK) from the transport it actually
 * acquired, never from the setting, and dropped with the session. Settings words it ([com.carlink.ui.settings.RouteText]);
 * the start logs it once ([logLine]).
 */
data class SessionRoute(
    val route: ConnectOrder.Route,
    /** Why this session isn't on Wi-Fi; null when it is. */
    val wifiSkipped: WifiSkip? = null,
    /** On Wi-Fi, the link the start found the adapter on; null otherwise, and for a set-up that names no mode. */
    val mode: LinkMode? = null,
) {
    /**
     * Why a start's road isn't Wi-Fi, as far as that start got: each cause its own, so the words name the one that held (the
     * owner's 30 Nov drive, where "the adapter wasn't found on Wi-Fi" stood for every one of them).
     */
    enum class WifiSkip {
        /** The driver chose a USB road. */
        NOT_CHOSEN,

        /** Wi-Fi chosen, but no set-up on this head unit: the 29 Nov case. */
        NOT_SET_UP,

        /** Wi-Fi chosen and set up, but this head unit can't open its link key (for good, or for now). */
        KEY_UNREADABLE,

        /** Wi-Fi chosen and set up, and the head unit was on no Wi-Fi network at all (the 30 Nov wake). */
        NO_WIFI,

        /** Wi-Fi chosen and set up, the head unit on a Wi-Fi network that isn't the link's: not the hotspot, or not the adapter's own. */
        NOT_ON_LINK_NETWORK,

        /** Wi-Fi chosen and set up, the head unit on Wi-Fi, and the search found no adapter in its time. */
        NOT_FOUND,

        /** The adapter is there but its Wi-Fi link is off: USB was used in this adapter start (ECONNREFUSED, 30 Nov 09:33). */
        DOOR_CLOSED,

        /** An adapter answered on Wi-Fi and refused this head unit's key, or proved another. */
        KEY_REFUSED,

        /** Wi-Fi chosen and set up, the adapter found, but no CT_HELLO_ACK came over the Wi-Fi link. */
        NO_HELLO_ACK,
    }

    companion object {
        /** What the settings a start goes by say before any search: why Wi-Fi is passed over, or null when it is tried. */
        fun skipAtStart(settings: WifiLinkSettings): WifiSkip? =
            when {
                !settings.wifiChosen -> WifiSkip.NOT_CHOSEN
                settings.keyUnreadable -> WifiSkip.KEY_UNREADABLE
                !settings.setUp -> WifiSkip.NOT_SET_UP
                else -> null
            }

        /**
         * The start's one line for the log (tag USB): the road it takes, and why Wi-Fi isn't it; null for the plain USB bridge
         * default, the way Carlink has always connected, whose own bridge lines say enough. [settings]: the ones the start
         * went by; [skipped]: why Wi-Fi isn't the road, as the start found it. Nothing in it names a network or an address.
         */
        fun logLine(
            settings: WifiLinkSettings,
            route: ConnectOrder.Route,
            skipped: WifiSkip?,
        ): String? {
            val road =
                when (route) {
                    ConnectOrder.Route.WIFI -> return "[WIFI] this session: Wi-Fi (${linkWords(settings.linkedMode)})"
                    ConnectOrder.Route.USB_BRIDGE -> "USB through the bridge"
                    ConnectOrder.Route.USB_DIRECT -> "USB direct"
                }
            val why =
                when {
                    settings.link == AdapterLink.USB_DIRECT -> "USB direct chosen"
                    settings.link == AdapterLink.USB_BRIDGE && route == ConnectOrder.Route.USB_BRIDGE -> return null
                    settings.link == AdapterLink.USB_BRIDGE -> "USB bridge chosen, no bridge installed"
                    // A USB road chosen before (A3): the adapter has no link, and this session carries the set-up kept here.
                    settings.remembered -> "Wi-Fi chosen, its set-up kept here to send again over this session"
                    else -> "Wi-Fi chosen, ${skipWords(skipped, settings.linkedMode)}"
                }
            return "[WIFI] this session: $road ($why)"
        }

        private fun linkWords(mode: LinkMode?): String =
            when (mode) {
                LinkMode.HOTSPOT -> "hotspot link"
                LinkMode.AP -> "AP link"
                null -> "link mode unknown"
            }

        /** A search that found nothing, as a cause: [why] the search's, [links] whether the head unit's Wi-Fi is the link's network. */
        fun missOf(
            why: WifiBoxSearch.Why,
            links: LinkNetwork.Is,
        ): WifiSkip =
            when (why) {
                WifiBoxSearch.Why.NO_WIFI -> WifiSkip.NO_WIFI
                WifiBoxSearch.Why.DOOR_CLOSED -> WifiSkip.DOOR_CLOSED
                WifiBoxSearch.Why.KEY_REFUSED -> WifiSkip.KEY_REFUSED
                WifiBoxSearch.Why.NO_ANSWER -> if (links == LinkNetwork.Is.ANOTHER) WifiSkip.NOT_ON_LINK_NETWORK else WifiSkip.NOT_FOUND
            }

        /** The cause as the log lines say it, by the link's mode; nothing in it names a network or an address. */
        fun skipWords(
            skipped: WifiSkip?,
            mode: LinkMode?,
        ): String =
            when (skipped) {
                WifiSkip.NOT_SET_UP -> "not set up on this head unit"
                WifiSkip.KEY_UNREADABLE -> "its link key can't be read on this head unit"
                WifiSkip.NO_WIFI -> "the head unit was on no Wi-Fi network"
                WifiSkip.NOT_ON_LINK_NETWORK -> "the head unit was on another Wi-Fi network, not ${if (mode == LinkMode.AP) "the adapter's own" else "the hotspot"}"
                WifiSkip.NOT_FOUND -> "the adapter wasn't found on Wi-Fi"
                WifiSkip.DOOR_CLOSED -> "the adapter refused Carlink on Wi-Fi: its Wi-Fi link is off (USB was used in this adapter start)"
                WifiSkip.KEY_REFUSED -> "an adapter on Wi-Fi refused this head unit's key"
                WifiSkip.NO_HELLO_ACK -> "no CT_HELLO_ACK over Wi-Fi"
                // Not met: with Wi-Fi chosen a USB road comes only after one of the above. Said rather than hidden.
                WifiSkip.NOT_CHOSEN, null -> "Wi-Fi not tried"
            }
    }
}

/**
 * One start's way to its road: why Wi-Fi isn't the road as far as the start got ([skipped]), the start's one route line
 * ([lineFor]) and, at the adapter's CT_HELLO_ACK, the session's road ([session]). CarlinkManager makes one as each start
 * begins and tells it what the Wi-Fi search found; kept apart from it so the line each case logs is a JVM test.
 */
class StartRoute(
    /** The settings the start goes by, read once as it begins. */
    val settings: WifiLinkSettings,
) {
    /** Why Wi-Fi isn't this start's road so far; null while it still may be, or is. */
    var skipped: SessionRoute.WifiSkip? = SessionRoute.skipAtStart(settings)
        private set

    private var logged = false

    /** The Wi-Fi link key couldn't be opened on this head unit. */
    fun keyUnreadable() {
        skipped = SessionRoute.WifiSkip.KEY_UNREADABLE
    }

    /** The Wi-Fi search found no adapter in its time, for [cause] ([SessionRoute.missOf]). */
    fun missed(cause: SessionRoute.WifiSkip = SessionRoute.WifiSkip.NOT_FOUND) {
        skipped = cause
    }

    /**
     * A Wi-Fi link was taken: the road is Wi-Fi, unless its CT_HELLO goes unanswered. Taken after a USB road's line (Wi-Fi,
     * searched beside a USB start's waits, found the adapter first), its own line follows at the CT_HELLO_ACK too.
     */
    fun wifiTaken() {
        skipped = null
        logged = false
    }

    /** The Wi-Fi link got no CT_HELLO_ACK, and the start goes on to the bridge. */
    fun noHelloAck() {
        skipped = SessionRoute.WifiSkip.NO_HELLO_ACK
    }

    /**
     * The route line for [route], the first time a road is taken in this start, and null after that, so a start logs one:
     * a USB road's as the start takes it (nothing is tried after one), Wi-Fi's at its CT_HELLO_ACK (a Wi-Fi link that gets
     * none still hands on to the bridge, whose line is then the start's). Null too for the plain USB bridge default.
     */
    fun lineFor(route: ConnectOrder.Route): String? {
        if (logged) return null
        logged = true
        return SessionRoute.logLine(settings, route, skipped)
    }

    /** The live session's road once the adapter answered its CT_HELLO over [route], the transport the start holds. */
    fun session(route: ConnectOrder.Route): SessionRoute {
        val overWifi = route == ConnectOrder.Route.WIFI
        return SessionRoute(route, skipped.takeUnless { overWifi }, settings.linkedMode.takeIf { overWifi })
    }
}
