package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.State

/**
 * The words of the hotspot's network picker ([HotspotPickerRow], [NetworkPickerDialog]; the owner, 30 Nov: "why not just
 * offer a wifi scan and pick the wifi name that the user wants?", and the adapter's own scan as its source): the row, the
 * list's entries, and what the list says, one cause in one line with what to do. Whatever the list can't show, the typed
 * name is still the way ([TYPE_IT]).
 */
internal object HotspotPickerText {
    const val TITLE = "Choose a network"
    const val CHOOSE = "Choose"
    const val DIALOG_TITLE = "Choose the hotspot"
    const val REFRESH = "Refresh"

    /** Over the hotspot's name field: the field is the way for a hotspot the list doesn't show. */
    const val TYPE_IT = "Not listed? Type its name."

    /** The row's line, the list at hand: what it does for the name. */
    const val ROW_LINE = "Pick the hotspot from the Wi-Fi networks the adapter hears, and its name goes in exactly as the network has it."

    /** Over the list while Refresh is offered: a full scan takes the adapter's one radio off CarPlay's channel for a few seconds. */
    const val REFRESH_NOTE = "Refresh has the adapter look again; CarPlay's picture may pause for a moment."

    /** In the entry of the network the head unit is on (listed first). */
    const val ON_IT = "This head unit is on it now."

    /** In the entry of a name Carlink can't send ([HotspotNetworks.Name.NotText]): it sends a name as UTF-8 text. */
    const val NOT_TEXT = "Its name isn't UTF-8 text, so Carlink can't send it."

    private const val NO_SESSION = "Connect to the adapter first: it lists the Wi-Fi networks it hears. Until then, type the hotspot's name below."
    private const val NOT_SUPPORTED = "This adapter's firmware can't list Wi-Fi networks. Update it, or type the hotspot's name below."
    private const val TYPE_INSTEAD = "or type the hotspot's name below."
    private const val HEARD_BEFORE = "the list shows what it heard before."

    /** Seconds in a minute and in an hour, for how old the adapter's last look is. */
    private const val MINUTE_S = 60
    private const val HOUR_S = 3600

    /**
     * What the list says ([HotspotNetworks.State.of]), with what to do. [listed]: entries show under it (a failed Refresh
     * leaves the earlier list); [ageSeconds]: how old the adapter said its look was.
     */
    fun stateLine(
        state: State,
        listed: Boolean,
        ageSeconds: Int? = null,
    ): String =
        when (state) {
            State.ASKING -> "Asking the adapter which Wi-Fi networks it hears..."
            State.SCANNING ->
                "The adapter is looking for Wi-Fi networks; CarPlay's picture may pause for a moment." + if (listed) " Meanwhile $HEARD_BEFORE" else ""
            State.NO_SESSION -> NO_SESSION
            State.NOT_SUPPORTED -> NOT_SUPPORTED
            State.BUSY ->
                if (listed) "The adapter is busy just now: $HEARD_BEFORE Tap Refresh in a moment." else "The adapter is busy just now. Tap Refresh in a moment, $TYPE_INSTEAD"
            State.FAILED ->
                if (listed) "The adapter didn't answer: $HEARD_BEFORE Tap Refresh to try again." else "The adapter didn't answer. Tap Refresh to try again, $TYPE_INSTEAD"
            State.NONE_HEARD -> "The adapter hears no Wi-Fi networks. Turn the hotspot on and tap Refresh, or type its name below."
            State.LISTED -> ago(ageSeconds)?.let { "The Wi-Fi networks the adapter heard $it. Tap the hotspot." } ?: "The Wi-Fi networks the adapter hears. Tap the hotspot."
        }

    /** Refresh is offered: the adapter could be asked and isn't being asked now. */
    fun refreshOffered(state: State): Boolean = state in setOf(State.LISTED, State.NONE_HEARD, State.BUSY, State.FAILED)

    /** How old the adapter's look is, in words; null under a minute (or not said), when the list counts as now. */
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

    /** An entry's line: its bands, its signal, that the head unit is on it, and that Carlink can't send its name. */
    fun entryLine(e: HotspotNetworks.Entry): String =
        listOfNotNull(
            bandLabel(e.bands).takeIf { it.isNotEmpty() }?.let { "$it." },
            "${signalWords(e.level)}.",
            ON_IT.takeIf { e.current },
            NOT_TEXT.takeIf { e.text == null },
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
