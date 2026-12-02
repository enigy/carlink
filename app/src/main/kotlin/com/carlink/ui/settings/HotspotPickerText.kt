package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Refresh
import com.carlink.link.HotspotNetworks.ScanAnyway
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.WifiLinkSetup

/**
 * The words of the hotspot's dialog ([HotspotPickerRow], [NetworkPickerDialog], [NetworkStepDialog]; the owner, 30 Nov: "why
 * not just offer a wifi scan and pick the wifi name that the user wants?", the adapter's own scan as its source, and the
 * password in the dialog too): the panel's row, the list's entries, and what the list says, one cause in one line with what
 * to do; under Refresh, what it does ([refreshNote]): where the adapter is busy it scans anyway, its cost said there
 * ([REFRESH_ANYWAY]), true whether or not a phone is in CarPlay then, and no question after its tap; the line where the
 * adapter stays busy all the same; the network step, its fields and Send. Whatever the list can't show, the typed name is
 * still the way ([TYPE_IT]).
 */
@Suppress("TooManyFunctions") // one function per line the dialog and its row say, kept together for the owner to read
internal object HotspotPickerText {
    const val TITLE = "Choose a network"
    const val CHOOSE = "Choose"
    const val DIALOG_TITLE = "Choose the hotspot"
    const val REFRESH = "Refresh"
    const val CANCEL = "Cancel"

    /**
     * The one answer where Refresh can't help (an adapter that can't list networks, or one still busy after Refresh's
     * forced scan), and the answer to a send.
     */
    const val OK = "OK"

    /** Under the list: the network step with the name to type, the way for a hotspot the list doesn't show. */
    const val TYPE_IT = "Not listed? Type its name."

    /** The row's line, the list at hand: what it does for the name. */
    const val ROW_LINE = "Pick the hotspot from the Wi-Fi networks the adapter hears, and its name goes in exactly as the network has it."

    /**
     * Over the list while Refresh would scan: a scan takes the adapter's one radio off CarPlay's channel, so CarPlay's
     * picture and sound may stall for up to the scan's seconds (the protocol doc: most scans about 10 s).
     */
    const val REFRESH_NOTE = "Refresh has the adapter scan again: CarPlay may pause for a few seconds."

    /** In the entry of the network the head unit is on (listed first). */
    const val ON_IT = "This head unit is on it now."

    /** In the entry of the hotspot the adapter's link holds. */
    const val STORED = "The adapter is set up for this one."

    /** Why an entry takes no tap: security the adapter's station can't join (WPA3-only, 802.1X, WEP, OWE). */
    const val NOT_JOINABLE = "This network's security isn't one the adapter can join."

    /** Why an entry takes no tap: an open network, and the hotspot link's request always carries a key made from a password. */
    const val OPEN = "This network has no password, and the Wi-Fi link needs one."

    /** Why an entry takes no tap: a name that isn't UTF-8 ([HotspotNetworks.Name.NotText]); Carlink sends a name as text. */
    const val NOT_TEXT = "Its name isn't UTF-8 text, so Carlink can't send it."

    /**
     * Under Refresh where the list's last answer was busy ([State.BUSY_AP] or [State.BUSY]; the owner, 1 Dec: "Can we just
     * make the Refresh button override the 'busy' adapter?"), with a phone in CarPlay, said before the tap: Refresh scans
     * anyway, one tap and nothing asked after it, and what it costs (enigy/ocbm c55b93d, as built: about 14 s without
     * CarPlay after a short scan, about 20 s after a long one). Scan anyway's own button and its words went on 1 Dec.
     */
    const val REFRESH_ANYWAY = "Refresh scans anyway: CarPlay restarts, about 20 seconds without it."

    /**
     * The same with no phone in CarPlay: the adapter's CarPlay Wi-Fi is up all the same, and its going down interrupts
     * nothing (Scan anyway's line for it until 1 Dec, after the same start).
     */
    const val REFRESH_ANYWAY_NO_PHONE = "Refresh scans anyway: no iPhone is connected, so nothing is interrupted; the scan takes a few seconds."

    /**
     * Under Refresh where it would scan anyway, during a phone call (CarPlay mustn't restart then): Refresh waits, the typed
     * name stays the way. Scan anyway's line until 1 Dec; as a row's disabled action says "While parked." elsewhere.
     */
    const val NOT_DURING_CALL = "Not during a call."

    private const val NO_SESSION = "Connect to the adapter first: it lists the Wi-Fi networks it hears. Until then, type the hotspot's name below."
    private const val NOT_SUPPORTED = "This adapter's firmware can't list Wi-Fi networks. Update it, or type the hotspot's name below."
    private const val NO_RADIO = "This adapter has no Wi-Fi station to scan with, so it can't list networks. Type the hotspot's name below."
    private const val SCANNING = "The adapter is scanning for Wi-Fi networks; CarPlay may pause for a few seconds."
    private const val FORCED_SCANNING = "The adapter is scanning for Wi-Fi networks; CarPlay is restarting, back in about 20 seconds."
    private const val FORCED_SCANNING_NO_PHONE = "The adapter is scanning for Wi-Fi networks; it takes a few seconds."
    private const val BUSY_AP = "The adapter can't scan while its CarPlay Wi-Fi is up and no hotspot is set up yet"

    /** Refresh's forced scan never ran (the owner's words, 1 Dec): what gets the list back, or the typed name. */
    private const val STILL_BUSY = "The adapter is still busy. Tap Reset connection, then open this list again, or type the hotspot's name below."
    private const val NONE_HEARD = "The adapter hears no Wi-Fi networks. Turn the hotspot on and tap Refresh, or type its name below."
    private const val HEARD_BEFORE = "the list shows what it heard before."
    private const val TYPE_INSTEAD = "or type the hotspot's name below."

    /** Seconds in a minute and in an hour, for how old the adapter's look is. */
    private const val MINUTE_S = 60
    private const val HOUR_S = 3600

    /**
     * What the list says ([HotspotNetworks.State.of]), with what to do. [listed]: entries show under it (an answer that
     * brought no list leaves the one before); [ageSeconds]: how old the adapter said its list was; [carPlayRestarts]: a phone
     * was in CarPlay when the forced scan under way was asked for, so CarPlay is restarting (with none, the scan only takes
     * its few seconds). Where the adapter is busy, what Refresh does then is said under Refresh ([refreshNote]).
     */
    fun stateLine(
        state: State,
        listed: Boolean,
        ageSeconds: Int? = null,
        carPlayRestarts: Boolean = true,
    ): String =
        when (state) {
            State.ASKING -> "Asking the adapter which Wi-Fi networks it hears..."
            State.SCANNING -> either(listed, SCANNING, "$SCANNING Meanwhile $HEARD_BEFORE")
            State.FORCED_SCANNING -> forcedLine(listed, carPlayRestarts)
            State.NO_SESSION -> NO_SESSION
            State.NOT_SUPPORTED -> NOT_SUPPORTED
            State.NO_RADIO -> NO_RADIO
            State.BUSY, State.BUSY_AP, State.STILL_BUSY -> busyLine(state, listed)
            State.SCAN_FAILED ->
                either(
                    listed,
                    "The adapter's scan didn't finish. Tap Refresh to try again, $TYPE_INSTEAD",
                    "The adapter's scan didn't finish: $HEARD_BEFORE Tap Refresh to try again.",
                )
            State.NO_ANSWER ->
                either(
                    listed,
                    "The adapter didn't answer. Tap Refresh to try again, $TYPE_INSTEAD",
                    "The adapter didn't answer: $HEARD_BEFORE Tap Refresh to try again.",
                )
            State.LINK_LOST ->
                either(
                    listed,
                    "The link to the adapter dropped during the scan. Carlink asks again once it has reconnected, $TYPE_INSTEAD",
                    "The link to the adapter dropped during the scan: $HEARD_BEFORE Carlink asks again once it has reconnected.",
                )
            State.NONE_HEARD -> NONE_HEARD
            State.LISTED -> listedLine(ageSeconds)
        }

    private fun either(
        listed: Boolean,
        alone: String,
        withList: String,
    ): String = if (listed) withList else alone

    /**
     * [State.FORCED_SCANNING]'s line: CarPlay restarting meanwhile where a phone was in CarPlay as the scan was asked for
     * ([carPlayRestarts]), else only the scan's few seconds; with a list from before ([listed]), that it shows meanwhile.
     */
    private fun forcedLine(
        listed: Boolean,
        carPlayRestarts: Boolean,
    ): String {
        val line = if (carPlayRestarts) FORCED_SCANNING else FORCED_SCANNING_NO_PHONE
        return either(listed, line, "$line Meanwhile $HEARD_BEFORE")
    }

    /**
     * The busy states' lines: the adapter busy just now ([State.BUSY]), or with its CarPlay Wi-Fi and no hotspot set up
     * ([State.BUSY_AP]), each with what Refresh does said under it ([refreshNote]); and still busy after Refresh's forced
     * scan ([State.STILL_BUSY]), the owner's line as it is, a list from before or none. With a list from before
     * ([listed]), that it shows what the adapter heard then.
     */
    private fun busyLine(
        state: State,
        listed: Boolean,
    ): String =
        when (state) {
            State.BUSY ->
                either(
                    listed,
                    "The adapter is busy just now. Tap Refresh to scan anyway, $TYPE_INSTEAD",
                    "The adapter is busy just now: $HEARD_BEFORE Tap Refresh to scan anyway.",
                )
            State.BUSY_AP -> either(listed, "$BUSY_AP. Type the hotspot's name below.", "$BUSY_AP: $HEARD_BEFORE")
            else -> STILL_BUSY
        }

    /**
     * What Refresh does, said under it before the tap: where the list's last answer was busy ([ScanAnyway.OFFERED]) it
     * scans anyway, CarPlay restarting with a phone in it ([phoneInCarPlay]) and with none nothing interrupted; during a
     * phone call it waits ([ScanAnyway.NOT_DURING_CALL]); else, while it would scan ([canRefresh], [Refresh.FRESH]), that
     * CarPlay may pause; null where it says nothing (no Refresh, a scan under way, the outcome of one asked for).
     */
    fun refreshNote(
        state: State,
        canRefresh: Boolean,
        scanAnyway: ScanAnyway,
        phoneInCarPlay: Boolean,
    ): String? =
        when {
            scanAnyway == ScanAnyway.NOT_DURING_CALL -> NOT_DURING_CALL
            scanAnyway == ScanAnyway.OFFERED -> if (phoneInCarPlay) REFRESH_ANYWAY else REFRESH_ANYWAY_NO_PHONE
            canRefresh && state.refresh == Refresh.FRESH -> REFRESH_NOTE
            else -> null
        }

    /** [State.LISTED]'s line, with how old the adapter's list is when that is a minute or more ([ago]). */
    private fun listedLine(ageSeconds: Int?): String =
        ago(ageSeconds)?.let { "The Wi-Fi networks the adapter heard $it. Tap the hotspot." } ?: "The Wi-Fi networks the adapter hears. Tap the hotspot."

    /** How old the adapter's list is, in words; null under a minute (or not said), when the list counts as now. */
    fun ago(seconds: Int?): String? =
        when {
            seconds == null || seconds < MINUTE_S -> null
            seconds < 2 * MINUTE_S -> "a minute ago"
            seconds < HOUR_S -> "${seconds / MINUTE_S} minutes ago"
            else -> "over an hour ago"
        }

    /** The panel row's action once a hotspot is set up: the same dialog, to pick another or send this one again. */
    const val CHANGE = "Change"

    /** The panel row's line while not parked: the dialog, like every set-up, is for parked. */
    const val WHILE_PARKED = "While parked."

    /** The panel row's line for firmware that can't list networks: Choose opens at the name to type. */
    const val NOT_SUPPORTED_ROW = "This adapter's firmware can't list Wi-Fi networks, so Choose asks for the hotspot's name. Update it to pick from a list."

    /** The panel row's line with a hotspot set up from this head unit ([ssid], the name the adapter took). */
    fun setUpLine(ssid: String): String = "The adapter is set up for \"$ssid\". Change picks another hotspot, or sends this one again."

    /**
     * The panel row's line (Settings › Adapter connection › Hotspot), when no send is under way and none just ended: what stands
     * in the way ([blocked]: no session, firmware without the link, a radio that can't join a hotspot; [parked]); firmware that
     * can't list networks ([supported] false: Choose asks for the name); the hotspot set up here ([setUp], its name); else what
     * the list does.
     */
    fun summaryLine(
        blocked: WifiLinkSetup.Sent?,
        parked: Boolean,
        supported: Boolean?,
        setUp: String?,
    ): String =
        when {
            blocked != null -> WifiLinkText.sentLine(blocked, "")
            !parked -> WHILE_PARKED
            supported == false -> NOT_SUPPORTED_ROW
            setUp != null -> setUpLine(setUp)
            else -> ROW_LINE
        }

    /** The network step's title, and its Send (the panel's Send row's title and action until 30 Nov). */
    const val SEND_TITLE = "Send to the adapter"
    const val SEND = "Send"
    const val SENDING = "Sending..."

    /** The network step's way back to the list, and the answer's way back to the network. */
    const val BACK = "Back"

    /** The fields' labels, and the eye's words, as the panel had them. */
    const val NAME_LABEL = "Hotspot name"
    const val PASSWORD_LABEL = "Password"
    const val SHOW_PASSWORD = "Show the password"
    const val HIDE_PASSWORD = "Hide the password"

    /** Over a picked network's password: its name is the network's own, so only the password is asked for. */
    const val PASSWORD_BODY =
        "Its Wi-Fi password, as the device serving the hotspot shows it: a phone, the vehicle's own hotspot, or another device. " +
            "Only a hash of the password is sent."

    /** The network the adapter's link already holds (flag 0x01), tapped: Send gives it its password again. */
    const val STORED_AGAIN = "The adapter is set up for this hotspot already: Send gives it the password again, the new one if it changed."

    /**
     * A network picked that the adapter heard on 5 GHz only, where Android reports no 5 GHz on this head unit: the head unit
     * joins the hotspot too, and the device serving the hotspot sets its band. Since 30 Nov the one place Settings says so:
     * the panel's Hotspot band row is gone (the owner: "There's no need for that"), the list showing each network's bands.
     */
    const val NO_5GHZ = "This head unit doesn't report 5 GHz Wi-Fi, so the hotspot likely needs to be on 2.4 GHz."

    /** After [NO_5GHZ]: an iPhone's switch for 2.4 GHz, as the README's Wi-Fi link section has it: the example, not the instruction. */
    const val BAND_EXAMPLE = "On an iPhone, Settings › Personal Hotspot › Maximize Compatibility on is 2.4 GHz."

    /**
     * What to know of a network picked, under its line in the network step: the adapter's own already ([STORED_AGAIN]), and
     * one heard on 5 GHz only while Android reports no 5 GHz on this head unit ([fiveGhz] false), that the hotspot likely
     * needs 2.4 GHz, with an iPhone's switch for it ([NO_5GHZ], [BAND_EXAMPLE]).
     */
    fun entryHints(
        e: HotspotNetworks.Entry,
        fiveGhz: Boolean,
    ): List<String> =
        listOfNotNull(
            STORED_AGAIN.takeIf { e.stored },
            "$NO_5GHZ $BAND_EXAMPLE".takeIf { !fiveGhz && e.bands == setOf(HotspotNetworks.Band.GHZ_5) },
        )

    /** The bands a network was heard on: "2.4 GHz", "5 GHz", "2.4 and 5 GHz"; empty when none is known. */
    fun bandLabel(bands: Set<HotspotNetworks.Band>): String {
        val ghz = bands.sorted().map { it.ghz }
        return when (ghz.size) {
            0 -> ""
            1 -> "${ghz.single()} GHz"
            else -> "${ghz.dropLast(1).joinToString(", ")} and ${ghz.last()} GHz"
        }
    }

    /** The signal as the adapter hears it, in words, by level ([HotspotNetworks.signalLevel]): Settings shows no dBm. */
    fun signalWords(level: Int): String =
        when (level) {
            0 -> "Very weak signal"
            1 -> "Weak signal"
            2 -> "Fair signal"
            3 -> "Good signal"
            else -> "Strong signal"
        }

    /** An entry's title: its name as the network has it, or as near as it reads. */
    fun entryTitle(e: HotspotNetworks.Entry): String =
        when (val n = e.name) {
            is HotspotNetworks.Name.Text -> n.text
            is HotspotNetworks.Name.NotText -> n.shown
        }

    /** Why an entry takes no tap, the first that holds: its security, no password, a name that isn't UTF-8; null when it takes one. */
    fun reason(e: HotspotNetworks.Entry): String? =
        when {
            e.security == Security.NOT_JOINABLE -> NOT_JOINABLE
            e.security == Security.OPEN -> OPEN
            e.text == null -> NOT_TEXT
            else -> null
        }

    /** An entry's line: its bands, its signal, the head unit's mark, the adapter's hotspot, and why it takes no tap. */
    fun entryLine(e: HotspotNetworks.Entry): String =
        listOfNotNull(
            bandLabel(e.bands).takeIf { it.isNotEmpty() }?.let { "$it." },
            "${signalWords(e.level)}.",
            ON_IT.takeIf { e.current },
            STORED.takeIf { e.stored },
            reason(e),
        ).joinToString(" ")
}
