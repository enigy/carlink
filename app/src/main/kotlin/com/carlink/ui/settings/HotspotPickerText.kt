package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.State

/**
 * The words of the hotspot's network picker ([HotspotPickerRow], [NetworkPickerDialog]; the owner, 30 Nov: "why not just
 * offer a wifi scan and pick the wifi name that the user wants?", and the adapter's own scan as its source): the row, the
 * list's entries, and what the list says, one cause in one line with what to do; where the adapter can't scan beside its
 * CarPlay Wi-Fi, Scan anyway with its cost ([SCAN_ANYWAY], [SCAN_ANYWAY_NOTE]) and its question, each true whether or not a
 * phone is in CarPlay then. Whatever the list can't show, the typed name is still the way ([TYPE_IT]).
 */
internal object HotspotPickerText {
    const val TITLE = "Choose a network"
    const val CHOOSE = "Choose"
    const val DIALOG_TITLE = "Choose the hotspot"
    const val REFRESH = "Refresh"
    const val CANCEL = "Cancel"

    /**
     * The one answer where Refresh can't help: an adapter that can't list networks, or can't scan beside its CarPlay Wi-Fi
     * for as long as Carlink is connected (Scan anyway beside it).
     */
    const val OK = "OK"

    /** Over the hotspot's name field: the field is the way for a hotspot the list doesn't show. */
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
     * The list's second action where the adapter can't scan beside its CarPlay Wi-Fi ([State.BUSY_AP]; the owner, 30 Nov:
     * "Scan anyway: CarPlay will restart (about 20 seconds)"), and its question's answer.
     */
    const val SCAN_ANYWAY = "Scan anyway"

    /**
     * Beside Scan anyway, said before the tap, with a phone in CarPlay: what it costs (enigy/ocbm c55b93d, as built: about
     * 14 s without CarPlay after a short scan, about 20 s after a long one).
     */
    const val SCAN_ANYWAY_NOTE = "CarPlay will restart: about 20 seconds without it."

    /** Beside Scan anyway with no phone in CarPlay: the adapter's CarPlay Wi-Fi is up all the same, and its going down interrupts nothing. */
    const val SCAN_ANYWAY_NOTE_NO_PHONE = "No iPhone is connected, so nothing is interrupted; the scan takes a few seconds."

    /** Beside Scan anyway, not offered during a phone call (CarPlay mustn't restart then): the typed name stays the way. */
    const val NOT_DURING_CALL = "Not during a call."

    /**
     * The question before the forced scan, as Settings asks before each action that interrupts CarPlay (Troubleshoot's fixes),
     * with what it does: with a phone in CarPlay ([SCAN_ANYWAY_TEXT]), with none ([SCAN_ANYWAY_TEXT_NO_PHONE]).
     */
    const val SCAN_ANYWAY_TITLE = "Scan anyway?"
    const val SCAN_ANYWAY_TEXT =
        "The adapter takes its CarPlay Wi-Fi down to scan, then brings it back. Your iPhone reconnects on its own; expect about 20 seconds without CarPlay."
    const val SCAN_ANYWAY_TEXT_NO_PHONE =
        "The adapter takes its CarPlay Wi-Fi down to scan, then brings it back. No iPhone is connected, so nothing is interrupted; the scan takes a few seconds."

    private const val NO_SESSION = "Connect to the adapter first: it lists the Wi-Fi networks it hears. Until then, type the hotspot's name below."
    private const val NOT_SUPPORTED = "This adapter's firmware can't list Wi-Fi networks. Update it, or type the hotspot's name below."
    private const val NO_RADIO = "This adapter has no Wi-Fi station to scan with, so it can't list networks. Type the hotspot's name below."
    private const val SCANNING = "The adapter is scanning for Wi-Fi networks; CarPlay may pause for a few seconds."
    private const val FORCED_SCANNING = "The adapter is scanning for Wi-Fi networks; CarPlay is restarting, back in about 20 seconds."
    private const val FORCED_SCANNING_NO_PHONE = "The adapter is scanning for Wi-Fi networks; it takes a few seconds."
    private const val BUSY_AP = "The adapter can't scan while its CarPlay Wi-Fi is up and no hotspot is set up yet"
    private const val NONE_HEARD = "The adapter hears no Wi-Fi networks. Turn the hotspot on and tap Refresh, or type its name below."
    private const val HEARD_BEFORE = "the list shows what it heard before."
    private const val TYPE_INSTEAD = "or type the hotspot's name below."

    /** Seconds in a minute and in an hour, for how old the adapter's look is. */
    private const val MINUTE_S = 60
    private const val HOUR_S = 3600

    /**
     * What the list says ([HotspotNetworks.State.of]), with what to do. [listed]: entries show under it (an answer that
     * brought no list leaves the one before); [ageSeconds]: how old the adapter said its list was; [scanAnyway]: Scan anyway
     * is offered beside it ([HotspotNetworks.ScanAnyway.OFFERED]), so the line names it (not during a call);
     * [carPlayRestarts]: a phone was in CarPlay when the forced scan under way was asked for, so CarPlay is restarting (with
     * none, the scan only takes its few seconds).
     */
    fun stateLine(
        state: State,
        listed: Boolean,
        ageSeconds: Int? = null,
        scanAnyway: Boolean = false,
        carPlayRestarts: Boolean = true,
    ): String =
        when (state) {
            State.ASKING -> "Asking the adapter which Wi-Fi networks it hears..."
            State.SCANNING -> either(listed, SCANNING, "$SCANNING Meanwhile $HEARD_BEFORE")
            State.FORCED_SCANNING -> forcedLine(listed, carPlayRestarts)
            State.NO_SESSION -> NO_SESSION
            State.NOT_SUPPORTED -> NOT_SUPPORTED
            State.NO_RADIO -> NO_RADIO
            State.BUSY ->
                either(
                    listed,
                    "The adapter is busy just now. Tap Refresh in a moment, $TYPE_INSTEAD",
                    "The adapter is busy just now: $HEARD_BEFORE Tap Refresh in a moment.",
                )
            State.BUSY_AP -> busyApLine(listed, scanAnyway)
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
     * [State.BUSY_AP]'s line: why the adapter can't scan, then Scan anyway or the typed name ([scanAnyway] false: only the
     * typed name, as during a call); with a list from before ([listed]), that it shows what the adapter heard then. No
     * Refresh: with no link stored, every scan meets that Wi-Fi for as long as Carlink is connected, phone or no phone.
     */
    private fun busyApLine(
        listed: Boolean,
        scanAnyway: Boolean,
    ): String =
        when {
            listed -> "$BUSY_AP: $HEARD_BEFORE"
            scanAnyway -> "$BUSY_AP. Scan anyway, $TYPE_INSTEAD"
            else -> "$BUSY_AP. Type the hotspot's name below."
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

    /**
     * The row's line: the network picked while the name field holds it ([picked], [pickedLine]); else why the list can't be
     * had, the session's word ([supported] null: no session; false: firmware without it); else what the list does.
     */
    fun rowLine(
        supported: Boolean?,
        picked: HotspotNetworks.Entry?,
        fiveGhz: Boolean,
    ): String =
        when {
            picked != null -> pickedLine(picked, fiveGhz)
            supported == null -> NO_SESSION
            !supported -> NOT_SUPPORTED
            else -> ROW_LINE
        }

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

    /**
     * The row's line while the name field holds the network picked ([e]): its name and bands, and where the adapter heard
     * it on 5 GHz only while Android reports no 5 GHz on this head unit ([fiveGhz] false), the hotspot band's own hint
     * ([LinkModeText.HOTSPOT_NO_5GHZ]): the head unit joins the hotspot too. No other band rule: the device serving the
     * hotspot sets its band.
     */
    fun pickedLine(
        e: HotspotNetworks.Entry,
        fiveGhz: Boolean,
    ): String {
        val bands = bandLabel(e.bands)
        val picked = if (bands.isEmpty()) "Picked \"${entryTitle(e)}\"." else "Picked \"${entryTitle(e)}\", heard on $bands."
        return if (!fiveGhz && e.bands == setOf(HotspotNetworks.Band.GHZ_5)) "$picked ${LinkModeText.HOTSPOT_NO_5GHZ}" else picked
    }
}
