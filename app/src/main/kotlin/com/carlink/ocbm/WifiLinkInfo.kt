package com.carlink.ocbm

import org.json.JSONObject

/**
 * MGMT_INFO's `"wifi_link"` object (the Wi-Fi link plan, contract item 5, its ADDENDUM 24 item 9, and notes/ocbm.md's
 * ROUND 2 and ROUND 3 contracts): the link's mode, where it stands, and the channel (and, on the AP link, the band and a
 * band change on trial) of the adapter's own Wi-Fi. It holds no network name, key or address. An adapter without the
 * Wi-Fi link sends no such object. One of three, each byte for byte a round's:
 *
 * ```json
 * "wifi_link": {"mode": "off", "state": "off", "channel": 0, "ap_channel": 36}
 * "wifi_link": {"mode": "hotspot", "state": "joining" | "joined" | "linked" | "unsupported", "channel": 6, "ap_channel": 6}
 * "wifi_link": {"mode": "ap", "state": "off" | "up" | "linked", "ap_band": "2.4" | "5", "ap_channel": 6, "band_pending": false}
 * ```
 *
 * An adapter from before ADDENDUM 24 sends the hotspot form without `mode` ([mode] null). A firmware change after the owner's
 * 30 Nov drive adds `"usb_only": true | false` to any of them ([usbOnly]; the name still to be agreed): whether this adapter
 * start is USB-only, its Wi-Fi listener off because a USB host took it. Absent on older firmware, and nothing depends on it.
 */
data class WifiLinkInfo(
    val state: State,
    /** The hotspot's channel; 0 when not joined or not known (the hotspot link only). */
    val channel: Int,
    /** The adapter's own Wi-Fi channel; 0 when not known. */
    val apChannel: Int,
    /** The link's mode; null from an adapter that predates ADDENDUM 24, which knows only the hotspot link. */
    val mode: Mode? = null,
    /** The band of the adapter's own Wi-Fi on the AP link: `"2.4"` or `"5"`; null when not said, or not one of those. */
    val apBand: String? = null,
    /**
     * The AP link's band change is on trial (`band_pending`, round 2): unless a Wi-Fi host links on [apBand] within 3
     * minutes of the change, the adapter puts its Wi-Fi back on the other band by itself. False when not said: the hotspot
     * and no-link objects carry no such key, and only a JSON `true` in the AP link's object counts.
     */
    val bandPending: Boolean = false,
    /**
     * This adapter start is USB-only (`usb_only`): a USB host took it, its Wi-Fi listener is off until the adapter goes back to
     * Wi-Fi mode (after CT_STOP and USB silence) or starts again. Null when not said: older firmware, or not a JSON boolean.
     */
    val usbOnly: Boolean? = null,
) {
    enum class Mode(
        val code: String,
    ) {
        /** The head unit joins the adapter's own Wi-Fi (ADDENDUM 24, the AP link). */
        AP("ap"),

        /** The adapter and the head unit join the phone's hotspot (the link before ADDENDUM 24). */
        HOTSPOT("hotspot"),

        /** No Wi-Fi link set up on the adapter. */
        OFF("off"),

        /** A mode this Carlink doesn't know (a newer adapter). */
        UNKNOWN(""),
    }

    enum class State(
        val code: String,
    ) {
        /** No Wi-Fi link on the adapter (on the AP link: its Wi-Fi isn't up). */
        OFF("off"),

        /** Set up, looking for the hotspot or joining it. */
        JOINING("joining"),

        /** On the hotspot, no host linked over it. */
        JOINED("joined"),

        /** The AP link: the adapter's own Wi-Fi is up and its listener with it, no host linked over it. */
        UP("up"),

        /** A host is linked over Wi-Fi. */
        LINKED("linked"),

        /**
         * This adapter's radio can't run a station beside its own access point (a driver with one wireless interface):
         * it can never join a hotspot. Final for the adapter's boot (the adapter side, 24 Nov night).
         */
        UNSUPPORTED("unsupported"),

        /** A state this Carlink doesn't know (a newer adapter). */
        UNKNOWN(""),
    }

    /**
     * Both channels known and different. The adapter has one radio for its own Wi-Fi and the hotspot; M1 doesn't move its
     * channel during a session, so the radio has to serve two channels. Never on the AP link: there is no hotspot.
     */
    val channelsDiffer: Boolean get() = mode != Mode.AP && channel > 0 && apChannel > 0 && channel != apChannel

    /**
     * The adapter holds a Wi-Fi link, the hotspot's or its own Wi-Fi's, set up from this head unit or another; false with
     * none, and for a mode or state this Carlink doesn't know. From before ADDENDUM 24 (no [mode]) only the hotspot link
     * existed, and its state says whether it is set up.
     */
    val holdsLink: Boolean
        get() =
            when (mode) {
                Mode.HOTSPOT, Mode.AP -> true
                null -> state == State.JOINING || state == State.JOINED || state == State.LINKED
                Mode.OFF, Mode.UNKNOWN -> false
            }

    companion object {
        private val BANDS = setOf("2.4", "5")

        /** The key the firmware change names it by (assumed: the name is still to be agreed with the adapter side). */
        const val USB_ONLY = "usb_only"

        /** From an MGMT_INFO document; null when it has no `wifi_link` object. */
        fun from(info: JSONObject): WifiLinkInfo? {
            val o = info.optJSONObject("wifi_link") ?: return null
            val code = o.optString("state")
            val mode = if (o.has("mode")) o.optString("mode").let { m -> Mode.entries.firstOrNull { it.code.isNotEmpty() && it.code == m } ?: Mode.UNKNOWN } else null
            return WifiLinkInfo(
                state = State.entries.firstOrNull { it.code.isNotEmpty() && it.code == code } ?: State.UNKNOWN,
                channel = o.optInt("channel", 0).coerceAtLeast(0),
                apChannel = o.optInt("ap_channel", 0).coerceAtLeast(0),
                mode = mode,
                apBand = o.optString("ap_band").takeIf { it in BANDS },
                bandPending = mode == Mode.AP && o.opt("band_pending") == true,
                usbOnly = o.opt(USB_ONLY) as? Boolean,
            )
        }

        /** From MGMT_INFO's JSON text; null when it doesn't parse or has no `wifi_link` object. */
        fun parse(json: String): WifiLinkInfo? = runCatching { JSONObject(json) }.getOrNull()?.let(::from)
    }
}
