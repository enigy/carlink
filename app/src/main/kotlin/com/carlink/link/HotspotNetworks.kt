package com.carlink.link

import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ocbm.WifiScan
import com.carlink.ocbm.toHex

/**
 * The hotspot picker's list (Settings › Adapter Config › Adapter connection › Wi-Fi link: Hotspot; the owner, 30 Nov: "why
 * not just offer a wifi scan and pick the wifi name that the user wants?", then "why not scan using the Adapter itself? We
 * don't need to ask for any additional permissions and we have more control over it"): the Wi-Fi networks the adapter's own
 * station hears (MGMT_WIFI_SCAN, [WifiScan]; [Source], [AdapterScan]), one entry per name, and what the list says when it
 * shows none. The adapter joins the name it is sent byte for byte and its WPA key is hashed over those bytes
 * ([WifiLinkProvisioning.wpaPsk]), so a picked name goes as the network has it, apostrophes and spaces included. Offered only
 * what the hotspot link can take: a UTF-8 name ([WifiLinkProvisioning.body] sends text; MGMT_WIFI_LINK takes only UTF-8),
 * with a password ([Security]). Where the adapter is busy, as where it can't scan beside its CarPlay Wi-Fi with no link
 * stored ([Status.BUSY_AP]: a new owner's first set-up, that Wi-Fi up for as long as Carlink is connected, phone or no
 * phone), Refresh has it scan anyway, which restarts a phone's CarPlay there and with none interrupts nothing
 * ([HotspotRefresh], [ScanAnyway]; the owner, 30 Nov and 1 Dec). Plain Kotlin, so every rule is tested; no [toString] here
 * shows a name, so none reaches a log by accident (no network name in any log line).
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
             * the adapter and Android tell one); UTF-8 text when the bytes are that; else not text, keyed by its bytes.
             */
            fun ofBytes(bytes: ByteArray): Name? {
                if (bytes.all { it.toInt() == 0 }) return null
                return WifiLinkProvisioning.strictUtf8(bytes)?.let { Text(it) } ?: NotText(String(bytes, Charsets.UTF_8), bytes.toHex())
            }
        }
    }

    /** A Wi-Fi band, by its frequencies as the protocol gives them (2412-2484 MHz, 5170-5885 MHz). */
    enum class Band(
        val ghz: String,
        private val mhz: IntRange,
    ) {
        GHZ_2_4("2.4", 2412..2484),
        GHZ_5("5", 5170..5885),
        ;

        companion object {
            /** The band a channel's centre frequency [mhz] lies in; null outside both. */
            fun of(mhz: Int): Band? = entries.find { mhz in it.mhz }

            /** The bands the adapter heard a network on ([WifiScan.FLAG_2_4_GHZ], [WifiScan.FLAG_5_GHZ]); with neither, its strongest sighting's ([mhz]). */
            fun heard(
                flags: Int,
                mhz: Int,
            ): Set<Band> {
                val said =
                    buildSet {
                        if (flags and WifiScan.FLAG_2_4_GHZ != 0) add(GHZ_2_4)
                        if (flags and WifiScan.FLAG_5_GHZ != 0) add(GHZ_5)
                    }
                return said.ifEmpty { setOfNotNull(of(mhz)) }
            }
        }
    }

    /** A network's security, as the adapter's station takes it. */
    enum class Security {
        /** No password. The hotspot link's request always carries a WPA key made from one ([WifiLinkProvisioning.body]): not offered. */
        OPEN,

        /** A password network the adapter's station joins: WPA2-PSK, also in a mixed mode, and WPA-PSK. */
        PSK,

        /** One it can't join: WPA3-only, 802.1X, WEP, OWE, and any kind newer than this Carlink. */
        NOT_JOINABLE,
        ;

        companion object {
            fun of(code: Int): Security =
                when (code) {
                    WifiScan.SECURITY_OPEN -> OPEN
                    WifiScan.SECURITY_PSK -> PSK
                    else -> NOT_JOINABLE
                }
        }
    }

    /**
     * One network the adapter heard: its [name], the [bands] it was heard on, its strongest signal ([dbm]), its [security],
     * and whether it is the hotspot the adapter's link holds ([stored]).
     */
    class Seen(
        val name: Name,
        val bands: Set<Band>,
        val dbm: Int,
        val security: Security = Security.PSK,
        val stored: Boolean = false,
    ) {
        override fun toString(): String = "Seen(name not shown, ${bandsCode(bands)}, $dbm dBm, $security, stored=$stored)"
    }

    /** The adapter's status in its answer ([code]: the log's word); a status newer than this Carlink reads as failed. */
    enum class Status(
        val code: String,
    ) {
        OK("ok"),
        BUSY("busy"),
        FAILED("failed"),
        NO_RADIO("no radio"),
        SCANNING("scanning"),

        /**
         * Busy only because CarPlay's access point holds the radio the scan needs and no link is stored: a forced scan would
         * work. With no link that AP is up from Carlink's arrival to its leaving, phone or no phone (enigy/ocbm c55b93d, as
         * built), so a FRESH meets it for the whole session (once no other busy reason comes first): a phone's leaving
         * changes nothing.
         */
        BUSY_AP(BUSY_AP_CODE),
        ;

        companion object {
            fun of(code: Int): Status =
                when (code) {
                    WifiScan.STATUS_OK -> OK
                    WifiScan.STATUS_BUSY -> BUSY
                    WifiScan.STATUS_NO_RADIO -> NO_RADIO
                    WifiScan.STATUS_SCANNING -> SCANNING
                    WifiScan.STATUS_BUSY_AP -> BUSY_AP
                    else -> FAILED
                }
        }
    }

    /** The log's word for the adapter's BUSY_AP, in its answer and in what the list says. */
    private const val BUSY_AP_CODE = "busy: CarPlay's Wi-Fi holds the radio, no hotspot set up"

    /** What [Source.last], [Source.scan] or [Source.force] came to, or Refresh's forced scans ([HotspotRefresh]). */
    sealed interface Reply {
        /** The adapter says its scan runs: its outcome is asked for again. */
        val scanning: Boolean get() = this is Answer && status == Status.SCANNING

        /** The adapter's scan couldn't run now: plain BUSY, or BUSY_AP. Refresh scans anyway ([HotspotRefresh]). */
        val busy: Boolean get() = this is Answer && (status == Status.BUSY || status == Status.BUSY_AP)

        /** The adapter's answer: its [status], and the list it gave, [seen], heard [ageSeconds] ago at the oldest (null: no list). */
        class Answer(
            val status: Status,
            val seen: List<Seen>,
            val ageSeconds: Int?,
        ) : Reply {
            /** It carries a list ([ageSeconds] said, or entries). */
            val hasList: Boolean get() = ageSeconds != null || seen.isNotEmpty()

            /**
             * The list shown becomes this one: it carries a list, or it is the adapter's OK, whose list may be empty (none
             * heard). SCANNING, BUSY and the rest with no list leave the one shown.
             */
            val showsList: Boolean get() = hasList || status == Status.OK

            override fun toString(): String = "Answer($status, ${seen.size} heard, ${ageSeconds ?: "no list"})"
        }

        /** Carlink has no session with the adapter, over USB or Wi-Fi: nothing to ask. */
        data object NoSession : Reply

        /** The adapter's firmware doesn't list networks (no CAP_WIFI_SCAN): nothing was sent. */
        data object NotSupported : Reply

        /** No answer, or one Carlink can't read. */
        data object NoAnswer : Reply

        /** The session ended while the adapter scanned: a scan takes its one radio off a Wi-Fi link's channel, which may drop. */
        data object LinkLost : Reply

        /**
         * A forced scan Carlink didn't send, since it restarts a phone's CarPlay ([why]: a phone call is on, or the vehicle
         * isn't known to be parked). The adapter's word is unchanged: still busy.
         */
        data class Withheld(
            val why: String,
        ) : Reply

        /**
         * Refresh's forced scan never ran ([why], for the log): the adapter answered plain BUSY past
         * [HotspotRefresh.Timing.boundMs], or refused FORCE outright (BUSY_AP to it, or FAILED before any SCANNING: firmware
         * without FORCE). Not asked again by itself: the list says to reset the connection.
         */
        data class StillBusy(
            val why: String,
        ) : Reply
    }

    /**
     * Whether the list, opened on [first] (LAST's answer), has the adapter scan once by itself (FRESH). The emulator of
     * 30 Nov: on an adapter with no link, the first open said "The adapter hears no Wi-Fi networks", and only Refresh brought
     * out BUSY_AP. Before any FRESH since it started, the adapter answers LAST with status 0 and no list (age 0xFFFF, no
     * entry: enigy/ocbm's scan.rs, the outcome of a FRESH that never ran), and BUSY, BUSY_AP and NO_RADIO come only through
     * LAST after a FRESH. So with no list and a status a FRESH could change (0, BUSY, FAILED), one FRESH: in the BUSY_AP
     * state it restarts nothing and ends in 5 (Refresh then scans anyway); elsewhere it is the scan the list needs. Nothing
     * with a list, nor where a FRESH can't help (BUSY_AP, NO_RADIO), nor for no session or no answer; never FORCE: a busy
     * answer as the list opens waits for the driver's Refresh (the owner, 1 Dec: no CarPlay restart just for opening it).
     */
    fun freshOnOpen(first: Reply): Boolean = first is Reply.Answer && !first.hasList && first.status in FRESH_ON_OPEN

    private val FRESH_ON_OPEN = setOf(Status.OK, Status.BUSY, Status.FAILED)

    /**
     * The adapter's last word busy (BUSY or BUSY_AP: Refresh would force the scan) with no session to ask now ([available]
     * false: the session went, or the answer came after it went). The list then shows no session instead (NO_SESSION, its
     * line as it is), not a busy line over a Refresh that can't be tapped, and asks LAST once the session is back, as after
     * any session lost: the usual rules after that answer, never a FORCE of its own. A call alone changes nothing here:
     * with the session up, the busy line stays, "Not during a call." under Refresh.
     */
    fun busyWithoutSession(
        reply: Reply?,
        available: Boolean,
    ): Boolean = !available && reply?.busy == true

    /** The adapter's answer ([WifiScan.answer]) as the list takes it; a hidden name (none should come) left out. */
    fun replyOf(a: WifiScan.Answer): Reply.Answer =
        Reply.Answer(
            Status.of(a.status),
            a.networks.mapNotNull { n ->
                Name.ofBytes(n.name)?.let {
                    Seen(it, Band.heard(n.flags, n.mhz), n.dbm, Security.of(n.security), stored = n.flags and WifiScan.FLAG_STORED != 0)
                }
            },
            a.ageSeconds,
        )

    /** Where the list comes from ([AdapterScan]: the adapter's own station); a fake in tests. */
    interface Source {
        /**
         * What the adapter can give at once (LAST: no scan, CarPlay left alone); while a scan of its runs ([onScanning] then),
         * that scan's outcome, asked about once a second.
         */
        suspend fun last(onScanning: () -> Unit = {}): Reply

        /** A full scan (FRESH): CarPlay may pause while the adapter's one radio scans ([onScanning] once it runs); its outcome. */
        suspend fun scan(onScanning: () -> Unit = {}): Reply

        /**
         * A forced scan (FORCE), only from the driver's Refresh where the adapter said it was busy ([HotspotRefresh]): in the
         * BUSY_AP state it takes CarPlay's Wi-Fi down, scans and brings it back, so a phone in CarPlay drops and reconnects,
         * and with none nothing is interrupted; anywhere else it is FRESH. Within 10 s of the last scan's list the adapter
         * answers that list at once and restarts nothing. Its outcome as [scan]'s, waited for longer. Never sent during a
         * phone call or while the vehicle isn't known to be parked ([Reply.Withheld]).
         */
        suspend fun force(onScanning: () -> Unit = {}): Reply
    }

    /** Signal levels 0 (very weak) to 4 (strong), on Android's own scale (WifiManager.calculateSignalLevel, 5 levels). */
    const val SIGNAL_LEVELS = 5

    /** Android's scale's ends: this or weaker is level 0 (WifiManager's MIN_RSSI)... */
    private const val WEAKEST_DBM = -100

    /** ...and this or stronger the top level (WifiManager's MAX_RSSI), with even steps between. */
    private const val STRONGEST_DBM = -55

    /**
     * One entry: every sighting of one name, the bands it was heard on, the strongest signal and that sighting's security,
     * whether the head unit is on it ([current]) and whether the adapter's link holds it ([stored]).
     */
    data class Entry(
        val name: Name,
        val bands: Set<Band>,
        val dbm: Int,
        val current: Boolean,
        val stored: Boolean = false,
        val security: Security = Security.PSK,
    ) {
        /** Its name exactly as the network has it; null for one that isn't UTF-8. */
        val text: String? get() = (name as? Name.Text)?.text

        /** The hotspot link can take it: a UTF-8 name, and a password the adapter's station joins with. */
        val offered: Boolean get() = text != null && security == Security.PSK

        /** The signal as a level, 0 to [SIGNAL_LEVELS] - 1, as Android draws its bars. */
        val level: Int get() = signalLevel(dbm)

        override fun toString(): String = "Entry(name not shown, ${bandsCode(bands)}, $dbm dBm, current=$current, stored=$stored, $security)"
    }

    /**
     * The list: one entry per name (the adapter collapses them already; an apostrophe's two forms are two names, each its own
     * network); the network the head unit is on ([on], its name as Android lets Carlink read it: [HeadUnitWifi.currentSsid],
     * null when it doesn't) first and marked; then the strongest signal first; equal signals by name, so the order holds
     * still between looks.
     */
    fun entries(
        seen: List<Seen>,
        on: String? = null,
    ): List<Entry> =
        seen
            .groupBy { it.name }
            .map { (name, sightings) ->
                val strongest = sightings.maxBy { it.dbm }
                Entry(
                    name,
                    sightings.flatMap { it.bands }.toSortedSet(),
                    strongest.dbm,
                    current = on != null && name == Name.Text(on),
                    stored = sightings.any { it.stored },
                    security = strongest.security,
                )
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

    /**
     * What Refresh does in a [State]: no button; shown, waiting; LAST (the outcome of a scan already asked for); FRESH, a
     * scan, forced by itself should the adapter answer busy; FORCE, the scan forced at once, the list's last answer busy
     * ([HotspotRefresh]).
     */
    enum class Refresh {
        NONE,
        WAIT,
        LAST,
        FRESH,
        FORCE,
        ;

        /** Tapping it asks the adapter something (with a session that can be asked). */
        val asks: Boolean get() = this == LAST || this == FRESH || this == FORCE
    }

    /** What the list says, one cause each ([code]: the log's word), and what Refresh does then ([refresh]). */
    enum class State(
        val code: String,
        val refresh: Refresh,
    ) {
        ASKING("asking", Refresh.WAIT),
        SCANNING("scanning", Refresh.WAIT),

        /**
         * Refresh's forced scan under way, asked again while the adapter answers plain BUSY: in the BUSY_AP state CarPlay's
         * Wi-Fi is down for it, and a phone that was in CarPlay reconnects after.
         */
        FORCED_SCANNING("scanning, a forced scan", Refresh.WAIT),
        NO_SESSION("no session", Refresh.LAST),
        NOT_SUPPORTED("not supported", Refresh.NONE),
        NO_RADIO("no radio", Refresh.NONE),

        /** The adapter's scan can't run just now ([Status.BUSY]): Refresh scans anyway ([ScanAnyway]). */
        BUSY("busy", Refresh.FORCE),

        /**
         * The adapter can't scan beside its CarPlay Wi-Fi with no link stored ([Status.BUSY_AP]): a FRESH ends here again
         * for as long as Carlink is connected, phone or no phone, so Refresh scans anyway ([ScanAnyway]).
         */
        BUSY_AP(BUSY_AP_CODE, Refresh.FORCE),

        /**
         * Refresh's forced scan never ran ([Reply.StillBusy]): busy past its bound, or FORCE refused. No Refresh: the line
         * says to reset the connection and open the list again.
         */
        STILL_BUSY("still busy, no forced scan ran", Refresh.NONE),
        SCAN_FAILED("scan failed", Refresh.FRESH),
        NO_ANSWER("no answer", Refresh.FRESH),
        LINK_LOST("link lost", Refresh.LAST),
        NONE_HEARD("none heard", Refresh.FRESH),
        LISTED("listed", Refresh.FRESH),
        ;

        companion object {
            /**
             * What the list says: a scan under way ([scanning]; Refresh's forced one, [forced]); no answer yet ([reply]
             * null); else the last reply, and for the adapter's OK whether its list has entries ([listed]). A forced scan
             * Carlink withheld leaves the adapter's word as it was: busy (the list keeps the answer before it).
             */
            fun of(
                reply: Reply?,
                scanning: Boolean,
                listed: Boolean,
                forced: Boolean = false,
            ): State =
                when {
                    scanning -> if (forced) FORCED_SCANNING else SCANNING
                    reply == null -> ASKING
                    else ->
                        when (reply) {
                            Reply.NoSession -> NO_SESSION
                            Reply.NotSupported -> NOT_SUPPORTED
                            Reply.NoAnswer -> NO_ANSWER
                            Reply.LinkLost -> LINK_LOST
                            is Reply.Withheld -> BUSY
                            is Reply.StillBusy -> STILL_BUSY
                            is Reply.Answer -> of(reply.status, listed, forced)
                        }
                }

            private fun of(
                status: Status,
                listed: Boolean,
                forced: Boolean,
            ): State =
                when (status) {
                    Status.OK -> if (listed) LISTED else NONE_HEARD
                    Status.BUSY -> BUSY
                    Status.BUSY_AP -> BUSY_AP
                    Status.FAILED -> SCAN_FAILED
                    Status.NO_RADIO -> NO_RADIO
                    Status.SCANNING -> if (forced) FORCED_SCANNING else SCANNING
                }
        }
    }

    /**
     * Refresh's scan anyway, the forced scan (the owner, 30 Nov: "Scan anyway: CarPlay will restart (about 20 seconds)";
     * 1 Dec: Refresh overrides the busy adapter, no button of its own), where Refresh forces it ([Refresh.FORCE]: the list's
     * last answer busy): not offered; offered, its cost said under Refresh (with a phone in CarPlay, about 20 seconds
     * without it; with none, nothing interrupted); or not during a phone call, where CarPlay mustn't restart: Refresh waits
     * (the typed name stays the way). The list itself shows only parked.
     */
    enum class ScanAnyway {
        NOT_OFFERED,
        OFFERED,
        NOT_DURING_CALL,
        ;

        companion object {
            /** In [state], with a session that can be asked ([available]) and whether a phone call is on ([callActive]). */
            fun of(
                state: State,
                available: Boolean,
                callActive: Boolean,
            ): ScanAnyway =
                when {
                    state.refresh != Refresh.FORCE || !available -> NOT_OFFERED
                    callActive -> NOT_DURING_CALL
                    else -> OFFERED
                }
        }
    }

    /** The log's line as the list opens with no list and has the adapter scan by itself ([freshOnOpen]). */
    const val SCAN_ON_OPEN_LINE = "[WIFI] Hotspot picker: no list yet, so a scan by the adapter as the list opens"

    /** The list's log line, each time it changes: counts and the state, never a name. */
    fun logLine(
        entries: List<Entry>,
        state: State,
    ): String {
        val n = entries.size
        return "[WIFI] Hotspot picker: $n ${if (n == 1) "network" else "networks"} listed, the current one among them: " +
            "${yesNo(entries.any { it.current })} (${state.code})"
    }

    /** The adapter's answer for the log ([asked]: to what): its status, counts and age, never a name. */
    fun replyLine(
        asked: String,
        reply: Reply,
    ): String {
        val said =
            when (reply) {
                is Reply.Answer ->
                    reply.status.code + if (reply.hasList) ", ${reply.seen.size} heard${reply.ageSeconds?.let { ", $it s old" } ?: ""}" else ""
                Reply.NoSession -> "no session to ask"
                Reply.NotSupported -> "its firmware doesn't list networks"
                Reply.NoAnswer -> "no answer Carlink could read"
                Reply.LinkLost -> "the session ended during the scan"
                is Reply.Withheld -> "not sent, ${reply.why}"
                is Reply.StillBusy -> "still busy, ${reply.why}"
            }
        return "[WIFI] the adapter's networks, $asked: $said"
    }

    /**
     * Refresh's forced scan for the log, once each, as its first FORCE goes (Scan anyway's line until 1 Dec): whether a phone
     * was in CarPlay, so it restarts ([phoneInCarPlay]), or none, so nothing is interrupted.
     */
    fun forcedLine(phoneInCarPlay: Boolean): String = "[UI_ACTION] Hotspot picker: Refresh forced the scan (${if (phoneInCarPlay) "CarPlay restarts" else "no phone in CarPlay"})"

    /** Refresh's forced scan that never ran ([Reply.StillBusy]), for the log: why. */
    fun stillBusyLine(r: Reply.StillBusy): String = "[WIFI] Hotspot picker: still busy, no forced scan ran: ${r.why}"

    /** A pick's log line: whether it was the network the head unit is on or the one the adapter holds, its bands and level, never its name. */
    fun pickLine(e: Entry): String =
        "[UI_ACTION] Hotspot picked from the list: the current network: ${yesNo(e.current)}, the adapter's: ${yesNo(e.stored)}, " +
            "${bandsCode(e.bands)}, signal ${e.level}/${SIGNAL_LEVELS - 1}"

    private fun yesNo(b: Boolean): String = if (b) "yes" else "no"

    private fun bandsCode(bands: Set<Band>): String = if (bands.isEmpty()) "band not known" else bands.joinToString("+") { it.ghz } + " GHz"
}
