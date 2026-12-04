package com.carlink.link

/**
 * Which ways to the adapter a start tries, in order (the Wi-Fi link plan, Carlink side, and its addenda 1 and 3):
 *
 * - USB bridge: the bridge, as Carlink always has; with no bridge installed, Android asked for the adapter directly.
 * - USB direct: Android asked for the adapter directly, bridge or no bridge.
 * - Wi-Fi chosen and set up: Wi-Fi, then the bridge only when it is installed. With no bridge, Wi-Fi alone: nothing asks
 *   Android for the adapter, and there is no USB to fall back to.
 * - Wi-Fi chosen, not set up (before the first set-up, after Remove, with a key this head unit can't read, or with the
 *   set-up kept here for an adapter that has none): a session to set it up through, the bridge's or a direct one. The
 *   direct one waits on Android's prompt, which the GM head unit shows (the owner's truck, 3 Dec 2026, Carlink 3.37: asked
 *   once, allowed, the link set up over it, then Wi-Fi with no USB).
 *
 * The adapter's set-up network (notes/carlink.md, M3) would join as one more [Route] here; Carlink doesn't offer it
 * (WifiLinkGroup's SETUP_NETWORK_OFFERED), so every first set-up goes over USB.
 */
object ConnectOrder {
    enum class Route { WIFI, USB_DIRECT, USB_BRIDGE }

    fun routes(
        settings: WifiLinkSettings,
        bridgeInstalled: Boolean,
    ): List<Route> {
        val usb = if (bridgeInstalled) Route.USB_BRIDGE else Route.USB_DIRECT
        return when {
            settings.link == AdapterLink.USB_DIRECT -> listOf(Route.USB_DIRECT)
            settings.link == AdapterLink.USB_BRIDGE -> listOf(usb)
            settings.setUp && bridgeInstalled -> listOf(Route.WIFI, Route.USB_BRIDGE)
            settings.setUp -> listOf(Route.WIFI)
            else -> listOf(usb)
        }
    }
}
