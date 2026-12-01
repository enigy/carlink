package com.carlink.link

/**
 * A change of the Wi-Fi link's settings that changes how Carlink connects ([ConnectOrder.routes], and the search's rules by
 * the link's mode and network): the link removed, a key this head unit can no longer read, the road chosen, a link set up,
 * its mode, or its network. The emulator of 30 Nov (19:58-20:03): Carlink waited for the hotspot ("USB in 20 s"), the driver
 * removed the link in Settings, and the wait ended with nothing started under the new settings for 4.5 minutes, the adapter
 * attached on USB all along. CarlinkManager starts an attempt at once on any of these ([com.carlink.ConnectWatch]).
 */
object LinkChange {
    /**
     * Why [after] connects otherwise than [before], for the log; null when it connects the same: an address kept, or the
     * driver's pick of a mode or a band, which sends nothing and changes nothing until its set-up is taken.
     */
    fun of(
        before: WifiLinkSettings,
        after: WifiLinkSettings,
    ): String? =
        when {
            before.keyStored && !after.keyStored -> "the Wi-Fi link was removed"
            before.setUp && !after.setUp -> "this head unit can no longer read its Wi-Fi link key"
            before.link != after.link -> "Adapter connection is now ${after.link.label}"
            !before.setUp && after.setUp -> "the Wi-Fi link was set up"
            // Both set up here (the cases above take the rest): the other mode's set-up was taken.
            before.linkedMode != after.linkedMode -> "the Wi-Fi link moved to ${after.linkedMode?.label}"
            LinkNetwork.name(before) != LinkNetwork.name(after) -> "the Wi-Fi link's network changed"
            else -> null
        }
}
