package com.carlink.link

import com.carlink.ocbm.Ocbm

/**
 * M2 (the owner, 23 Nov: "the adapter can start CarPlay by itself"), Carlink's side: in Wi-Fi mode the adapter may already
 * run the phone's CarPlay session, its video parked, when Carlink finds it on Wi-Fi. Carlink then attaches to that
 * session (notes/carlink.md, "M2 attach"), and in Wi-Fi mode it keeps looking for the adapter for as long as it isn't
 * linked, since the head unit may join the adapter's Wi-Fi (or, on the hotspot link, the hotspot come up) at any point
 * of the drive (addendum 3: no hotspot automation is assumed).
 */
object WifiAttach {
    /** What a start does once the box's state at SUBSCRIBE is known ([com.carlink.ocbm.HelloReplay]). */
    enum class Action {
        /**
         * A session the adapter runs, over Wi-Fi: ask for the screen and a keyframe. Whether a phone is in it is its first
         * video key's to say ([statusOnDecided]).
         */
        ATTACH,

        /** No session running: the usual wait for the phone. */
        WAIT_FOR_PHONE,

        /** Over USB, or the last host's session that ended: what Carlink always did. */
        AS_BEFORE,
    }

    /** [live] and [mode]: the replay hold's decision ([com.carlink.ocbm.HelloReplay.Release]); [overWifi]: this session's road. */
    fun onDecided(
        live: Boolean,
        mode: Byte?,
        overWifi: Boolean,
    ): Action =
        when {
            !overWifi -> Action.AS_BEFORE
            live && mode != null && mode != Ocbm.PM_NONE -> Action.ATTACH
            else -> Action.WAIT_FOR_PHONE
        }

    /** A start's status line from its SUBSCRIBE until the box's state there is decided (CarlinkManager). */
    const val STARTING_LINE = "Starting projection..."

    /** No phone known to be in a session. */
    const val WAITING_LINE = "Waiting for phone..."

    /**
     * The status line as the box's state at SUBSCRIBE is decided ([onDecided]) with [shown] on screen: the line to show, or
     * null to keep [shown]. Never "Phone connected": at an attach as at any start, the phone's first video key says that
     * (CarlinkManager.sessionKeyed). The box's live WIRELESS_CP is no sign of a phone in a session: btd claims it at its
     * 0x5703, as the phone is handed the adapter's Wi-Fi, before the phone joins. On the 1 Dec bench a phone that never
     * joined held it so through three attaches; each said "Phone connected" and no picture came, while the box's own
     * replay said no phone was in CarPlay (CT_PHONE_IDENT cleared) and no video key came. So the line the box's Bluetooth
     * phase set stays ("Handing off to Wi-Fi..."), and only the start's own placeholder gives way to the wait.
     */
    fun statusOnDecided(
        action: Action,
        shown: String,
    ): String? = if (action != Action.AS_BEFORE && shown == STARTING_LINE) WAITING_LINE else null

    /**
     * Between two Wi-Fi searches that found nothing, while Wi-Fi mode lasts. When a start may give Wi-Fi up for USB through
     * the bridge is [WifiChance]'s to say (since the owner's 30 Nov drive, in place of one 45 s clock from the first miss):
     * every way to USB asks it, the start's routes, the fall-back after a refused Wi-Fi HELLO, and the quiet search's
     * hand-over. A USB host takes the box from a Wi-Fi host at once (the adapter side, 24 Nov night), so never beside a
     * Wi-Fi link that is up.
     */
    const val SEARCH_GAP_MS = 2_000L

    /**
     * Whether a USB detach ends the session: always outside Wi-Fi mode, as before; in Wi-Fi mode only when USB is the road
     * in use ([overUsb]). A Wi-Fi session, or a start still searching on Wi-Fi, is the Wi-Fi link's to end.
     */
    fun detachEndsSession(
        wifiChosen: Boolean,
        overUsb: Boolean,
    ): Boolean = !wifiChosen || overUsb

    /** Whether to look again: Wi-Fi mode still on, nothing linked, nothing that stops Carlink (closing, display off). */
    fun keepLooking(
        wifiActive: Boolean,
        disconnected: Boolean,
        stopped: Boolean,
    ): Boolean = wifiActive && disconnected && !stopped
}
