package com.carlink.link

import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ocbm.toHex

/**
 * The hotspot picker's list (Settings › Adapter Config › Adapter connection › Wi-Fi link: Hotspot; the owner, 30 Nov: "why
 * not just offer a wifi scan and pick the wifi name that the user wants?", then "why not scan using the Adapter itself? We
 * don't need to ask for any additional permissions and we have more control over it"): the Wi-Fi networks the adapter's own
 * station hears ([Source], [AdapterScan]), made into one entry per name, and what the list says when it shows none. The
 * adapter joins the name it is sent byte for byte and its WPA key is hashed over those bytes
 * ([WifiLinkProvisioning.wpaPsk]), so a picked name goes as the network has it, apostrophes and spaces included. Carlink
 * sends a name as UTF-8 text ([WifiLinkProvisioning.body]: the wire carries bytes, but the set-up, the key and the store all
 * hold the name as text), so a name that isn't UTF-8 is listed, said so, and not offered. Plain Kotlin, so every rule is
 * tested; no [toString] here shows a name, so none reaches a log by accident (no network name in any log line).
 */
object HotspotNetworks {
    /** A network's name as the adapter gives it. */
    sealed interface Name {
        /** UTF-8 text: [text] encodes back to the network's very bytes, so Carlink can send it. */
        data class Text(
            val text: String,
        ) : Name {
            override fun toString(): String = "Name.Text(not shown)"
        }

        /**
         * Not UTF-8 text: shown as near as it reads ([shown], U+FFFD for each byte that doesn't), never sent. [key], its
         * bytes, tells two such names apart.
         */
        data class NotText(
            val shown: String,
            val key: String,
        ) : Name {
            override fun toString(): String = "Name.NotText(not shown)"
        }

        companion object {
            /**
             * A name from its bytes as the adapter's station heard them: null for a hidden network (no bytes, or all zero, as
             * Android tells one); UTF-8 text when the bytes are that; else not text, keyed by its bytes.
             */
            fun ofBytes(bytes: ByteArray): Name? {
                if (bytes.all { it.toInt() == 0 }) return null
                return WifiLinkProvisioning.strictUtf8(bytes)?.let { Text(it) } ?: NotText(String(bytes, Charsets.UTF_8), bytes.toHex())
            }
        }
    }

    /** A Wi-Fi band, by its frequencies: the edges are Android's own (ScanResult's BAND_*_START_FREQ_MHZ and _END_FREQ_MHZ). */
    enum class Band(
        val ghz: String,
        private val mhz: IntRange,
    ) {
        GHZ_2_4("2.4", 2412..2484),
        GHZ_5("5", 5160..5885),
        GHZ_6("6", 5955..7115),
        ;

        companion object {
            /** The band a channel's centre frequency [mhz] lies in; null outside the three (0: not known). */
            fun of(mhz: Int): Band? = entries.find { mhz in it.mhz }
        }
    }

    /** One access point the adapter heard: its [name], its [band] (null: not known), and its signal ([dbm]) as the adapter hears it. */
    class Seen(
        val name: Name,
        val band: Band?,
        val dbm: Int,
    ) {
        override fun toString(): String = "Seen(name not shown, ${band?.ghz ?: "?"} GHz, $dbm dBm)"
    }

    /**
     * The adapter's answer to [Source.last] or [Source.scan]: the networks it heard, or why there are none to show. A
     * failure leaves the list the adapter gave before, if any, on the screen.
     */
    sealed interface Reply {
        /** The networks the adapter heard ([seen]), on a look [ageSeconds] old (null: just now, or the adapter didn't say). */
        class Networks(
            val seen: List<Seen>,
            val ageSeconds: Int? = null,
        ) : Reply {
            override fun toString(): String = "Networks(${seen.size} heard, ${ageSeconds ?: "-"} s old)"
        }

        /** Carlink has no session with the adapter, over USB or Wi-Fi: nothing to ask. */
        data object NoSession : Reply

        /** The adapter's firmware doesn't list networks: older than the message. */
        data object NotSupported : Reply

        /** The adapter can't scan just now. */
        data object Busy : Reply

        /** No answer, or one Carlink can't read. */
        data object Failed : Reply
    }

    /** Where the list comes from ([AdapterScan]: the adapter's own station); a fake in tests. Both calls block: off the main thread. */
    interface Source {
        /** What the adapter can give at once, from its last look: no scan, CarPlay's channel left alone. */
        fun last(): Reply

        /** A full scan now: the adapter's one radio leaves CarPlay's channel for a few seconds, so only the driver's Refresh asks it. */
        fun scan(): Reply
    }

    /** Signal levels 0 (very weak) to 4 (strong), on Android's own scale (WifiManager.calculateSignalLevel, 5 levels). */
    const val SIGNAL_LEVELS = 5

    /** Android's scale's ends: this or weaker is level 0 (WifiManager's MIN_RSSI)... */
    private const val WEAKEST_DBM = -100

    /** ...and this or stronger the top level (WifiManager's MAX_RSSI), with even steps between. */
    private const val STRONGEST_DBM = -55

    /** One entry: every access point of one name, the bands they were heard on, the strongest signal, and whether the head unit is on it. */
    data class Entry(
        val name: Name,
        val bands: Set<Band>,
        val dbm: Int,
        val current: Boolean,
    ) {
        /** The name to send, exactly as the network has it; null for one Carlink can't send (not UTF-8). */
        val text: String? get() = (name as? Name.Text)?.text

        /** The signal as a level, 0 to [SIGNAL_LEVELS] - 1, as Android draws its bars. */
        val level: Int get() = signalLevel(dbm)

        override fun toString(): String = "Entry(name not shown, ${bandsCode(bands)}, $dbm dBm, current=$current)"
    }

    /**
     * The list: one entry per name, however many access points and bands carry it (an apostrophe's two forms are two names
     * here, each its own network); the network the head unit is on ([on], its name as Android lets Carlink read it:
     * [HeadUnitWifi.currentSsid], null when it doesn't) first and marked; then the strongest signal first; equal signals by
     * name, so the order holds still between looks. A hidden network has no name and never comes here ([Name.ofBytes]).
     */
    fun entries(
        seen: List<Seen>,
        on: String? = null,
    ): List<Entry> =
        seen
            .groupBy { it.name }
            .map { (name, aps) ->
                Entry(name, aps.mapNotNull { it.band }.toSortedSet(), aps.maxOf { it.dbm }, current = on != null && name == Name.Text(on))
            }.sortedWith(compareByDescending<Entry> { it.current }.thenByDescending { it.dbm }.thenBy(String.CASE_INSENSITIVE_ORDER) { label(it.name) })

    private fun label(name: Name): String =
        when (name) {
            is Name.Text -> name.text
            is Name.NotText -> name.shown
        }

    /** [dbm] as a level on Android's scale ([SIGNAL_LEVELS]): its legacy calculateSignalLevel, written out. */
    fun signalLevel(dbm: Int): Int =
        when {
            dbm <= WEAKEST_DBM -> 0
            dbm >= STRONGEST_DBM -> SIGNAL_LEVELS - 1
            else -> (dbm - WEAKEST_DBM) * (SIGNAL_LEVELS - 1) / (STRONGEST_DBM - WEAKEST_DBM)
        }

    /** What the list says, one cause each ([code]: the log's word). */
    enum class State(
        val code: String,
    ) {
        ASKING("asking"),
        SCANNING("scanning"),
        NO_SESSION("no session"),
        NOT_SUPPORTED("not supported"),
        BUSY("busy"),
        FAILED("failed"),
        NONE_HEARD("none heard"),
        LISTED("listed"),
        ;

        companion object {
            /**
             * What the list says: a full scan under way ([scanning]); no answer yet ([reply] null); else the adapter's last
             * answer, and for networks whether any came with a name ([listed]: the list has entries).
             */
            fun of(
                reply: Reply?,
                scanning: Boolean,
                listed: Boolean,
            ): State =
                when {
                    scanning -> SCANNING
                    reply == null -> ASKING
                    else ->
                        when (reply) {
                            Reply.NoSession -> NO_SESSION
                            Reply.NotSupported -> NOT_SUPPORTED
                            Reply.Busy -> BUSY
                            Reply.Failed -> FAILED
                            is Reply.Networks -> if (listed) LISTED else NONE_HEARD
                        }
                }
        }
    }

    /** The list's log line, each time it changes: counts and the state, never a name. */
    fun logLine(
        entries: List<Entry>,
        state: State,
    ): String {
        val n = entries.size
        return "[WIFI] Hotspot picker: $n ${if (n == 1) "network" else "networks"} listed, the current one among them: " +
            "${yesNo(entries.any { it.current })} (${state.code})"
    }

    /** The adapter's answer, for the log ([full]: to a full scan, else for its last look): counts and outcomes, never a name. */
    fun replyLine(
        full: Boolean,
        reply: Reply,
    ): String {
        val asked = if (full) "a full scan" else "its last look"
        val said =
            when (reply) {
                is Reply.Networks -> "${reply.seen.size} heard${reply.ageSeconds?.let { ", $it s old" } ?: ""}"
                Reply.NoSession -> "no session to ask"
                Reply.NotSupported -> "its firmware doesn't list networks"
                Reply.Busy -> "busy"
                Reply.Failed -> "no answer Carlink could read"
            }
        return "[WIFI] the adapter's networks, $asked: $said"
    }

    /** A pick's log line: whether it was the network the head unit is on, its bands and signal level, never its name. */
    fun pickLine(e: Entry): String =
        "[UI_ACTION] Hotspot picked from the list: the current network: ${yesNo(e.current)}, ${bandsCode(e.bands)}, signal ${e.level}/${SIGNAL_LEVELS - 1}"

    private fun yesNo(b: Boolean): String = if (b) "yes" else "no"

    private fun bandsCode(bands: Set<Band>): String = if (bands.isEmpty()) "band not known" else bands.joinToString("+") { it.ghz } + " GHz"
}
