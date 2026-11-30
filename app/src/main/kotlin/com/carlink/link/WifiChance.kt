package com.carlink.link

/**
 * A fair chance for Wi-Fi before USB through the bridge (the owner's drive of 30 Nov, 3.33, the hotspot link): every value
 * the rules go by, in one place. On that drive's second leg nothing got Wi-Fi back: the head unit was on no Wi-Fi network
 * at the wake, so the search's instant "no Wi-Fi" counted as a miss and started a 45 s clock that only a Wi-Fi link or Close
 * app ever cleared; from then on every start gave Wi-Fi one 8 s search and took USB, twice ~4 s into the adapter's boot, and
 * each USB frame shut the adapter's Wi-Fi door for the rest of its start ([WifiChance]).
 */
object WifiFair {
    /**
     * USB through the bridge after this long searching while the head unit is on the link's network: the adapter's station
     * joins the hotspot about 10 s after the adapter gets power (its box log, 30 Nov: joined at up 9.8 s), the adapter's own
     * Wi-Fi comes back within 10 s of its last host leaving, and its mDNS advert takes a fresh browse or two ([BROWSE_FRESH_MS]).
     */
    const val WIFI_FAIR_ON_NETWORK_MS = 20_000L

    /**
     * USB through the bridge after this long with no network at all (or not the link's): the owner's hotspot may only come
     * up as CarPlay starts (his automation runs at CarPlay's launch), and the head unit joins it only after that.
     */
    const val WIFI_FAIR_NO_NETWORK_MS = 60_000L

    /**
     * Never open the adapter over USB sooner than this after its USB attach while Wi-Fi is chosen and set up: the first
     * USB frame (CT_HELLO) makes that adapter start USB-only, and its station is still ~10 s from joining the hotspot then.
     * On 30 Nov USB was opened ~4 s into the adapter's boot, twice.
     */
    const val ADAPTER_BOOT_GRACE_MS = 15_000L

    /**
     * After Carlink ends a USB session on purpose with CT_STOP while Wi-Fi is chosen and set up (display off, Close app,
     * Reset connection, Reboot adapter): no USB frame to the adapter for this long, and a Wi-Fi search begun within it gets
     * this long of searching before USB ([UsbGateStamps.searching]). The firmware (30 Nov, d141d77): a USB-only start goes
     * back to Wi-Fi hosts only after the USB host's own CT_STOP and 10 s with no USB frame, its listener on 7020 back 11-14 s
     * after the CT_STOP; Reset connection's 6 s settle used to leave Wi-Fi ~14 s of looking.
     */
    const val USB_QUIET_AFTER_STOP_MS = 20_000L

    /**
     * ECONNREFUSED this many times on 7020 from the adapter's own address in one attempt: the adapter is there and its Wi-Fi
     * door is shut (a USB-only start), so waiting out the fair time gains nothing. Two, not one: a listener restarting can
     * refuse once.
     */
    const val DOOR_CLOSED_REFUSALS = 2

    /**
     * The mDNS browse starts afresh at least this often: NSD offers each advert once per browse, so an advert first seen
     * while the adapter wasn't ready would otherwise not come back for the rest of the search.
     */
    const val BROWSE_FRESH_MS = 4_000L
}

/**
 * When USB is shut whatever the fair time says ([WifiChance.verdict]): the adapter's boot ([WifiFair.ADAPTER_BOOT_GRACE_MS]
 * after its USB attach) and the quiet after Carlink's own CT_STOP over USB ([WifiFair.USB_QUIET_AFTER_STOP_MS]). Times on
 * elapsedRealtime; 0: none.
 */
data class UsbGates(
    val bootGraceUntilMs: Long = 0L,
    val quietUntilMs: Long = 0L,
) {
    /** A refusal counts toward the shut door ([WifiChance.refused]) only once both are past: before, the door is meant to be shut. */
    fun open(nowMs: Long): Boolean = nowMs >= bootGraceUntilMs && nowMs >= quietUntilMs
}

/**
 * The adapter's last USB attach and Carlink's last CT_STOP over USB while Wi-Fi was chosen and set up, for [UsbGates].
 * One per process ([process]): Close app and a reopen make a new CarlinkManager that meets the same adapter (30 Nov, 09:33).
 */
class UsbGateStamps(
    private val clock: () -> Long,
) {
    @Volatile private var attachedAtMs = 0L

    @Volatile private var stoppedAtMs = 0L

    /** When the first Wi-Fi search after [stoppedAtMs] began, if it began within the quiet; 0 for none. */
    @Volatile private var searchedFromMs = 0L

    /** The adapter attached on USB (USB_DEVICE_ATTACHED). */
    fun attached() {
        attachedAtMs = clock()
    }

    /** Carlink sent CT_STOP over USB to end a session on purpose, with Wi-Fi chosen and set up. */
    fun stoppedOverUsb() {
        stoppedAtMs = clock()
        searchedFromMs = 0L
    }

    /**
     * A Wi-Fi search began. The first one within the quiet after Carlink's CT_STOP stretches the quiet to
     * [WifiFair.USB_QUIET_AFTER_STOP_MS] of searching: Reset connection's first search begins 6 s after its CT_STOP, a
     * reopen's a few seconds after Close app's. A search long after (a wake hours later) stretches nothing.
     */
    fun searching() {
        val now = clock()
        val stopped = stoppedAtMs
        if (stopped != 0L && searchedFromMs == 0L && now < stopped + WifiFair.USB_QUIET_AFTER_STOP_MS) searchedFromMs = now
    }

    fun gates(): UsbGates =
        UsbGates(
            bootGraceUntilMs = if (attachedAtMs == 0L) 0L else attachedAtMs + WifiFair.ADAPTER_BOOT_GRACE_MS,
            quietUntilMs = if (stoppedAtMs == 0L) 0L else maxOf(stoppedAtMs, searchedFromMs) + WifiFair.USB_QUIET_AFTER_STOP_MS,
        )

    companion object {
        /** The head unit's: elapsedRealtime, as every other connect time. */
        val process: UsbGateStamps by lazy { UsbGateStamps { android.os.SystemClock.elapsedRealtime() } }
    }
}

/**
 * One attempt's fair chance for Wi-Fi ([WifiFair]): it begins at a [Trigger] and decides when USB through the bridge may be
 * taken instead ([verdict]): after [WifiFair.WIFI_FAIR_ON_NETWORK_MS] of searching on the link's network (counted from the
 * attempt's first search, [searching]), or [WifiFair.WIFI_FAIR_NO_NETWORK_MS] from the trigger, whichever comes first, or at
 * once when the adapter's own address refused twice ([refused]); never while the adapter boots or in the quiet after
 * Carlink's CT_STOP ([UsbGates]), and never beside a Wi-Fi link that is up ([linked]). Not being on Wi-Fi is a wait here,
 * never a miss: nothing but a trigger starts the clock.
 *
 * Thread-safe: the network callback, the searches and the starts all report to it.
 */
class WifiChance(
    val trigger: Trigger,
    val startedAtMs: Long,
    onLinkNetwork: Boolean = false,
) {
    /** What began the attempt, for its log line. */
    enum class Trigger(
        val words: String,
    ) {
        APP_START("Carlink started"),
        DISPLAY_ON("the display came on"),
        ADAPTER_ATTACHED("the adapter attached on USB"),
        RESET("Reset connection"),
        REBOOT("Reboot adapter"),
        LINK_CHANGED("the Wi-Fi link was sent or removed"),
        CHOSEN("Wi-Fi was chosen"),
        SESSION_ENDED("the session ended"),

        /** A USB start in Wi-Fi mode didn't connect: Wi-Fi is searched again, and USB tried again only after a fair time. */
        USB_FAILED("a USB start didn't connect"),
    }

    /** Why USB may or may not be taken now. */
    enum class Reason {
        /** Wi-Fi isn't chosen and set up: USB as always. */
        NOT_WIFI,

        /** A Wi-Fi link is up: a USB frame would cut it. */
        LINKED,

        /** The adapter's own address refused twice: its Wi-Fi door is shut for this adapter start. */
        DOOR_CLOSED,

        /** [WifiFair.WIFI_FAIR_ON_NETWORK_MS] on the link's network without the adapter. */
        ON_NETWORK,

        /** [WifiFair.WIFI_FAIR_NO_NETWORK_MS] from the trigger. */
        NO_NETWORK,

        /** Still within the fair time. */
        FAIR,

        /** The adapter attached under [WifiFair.ADAPTER_BOOT_GRACE_MS] ago. */
        BOOT_GRACE,

        /** Under [WifiFair.USB_QUIET_AFTER_STOP_MS] since Carlink's CT_STOP over USB. */
        QUIET,
    }

    /** [usb]: USB may be taken now, for [reason]; else [waitMs] until it may at the soonest (the reason that holds longest). */
    data class Verdict(
        val usb: Boolean,
        val reason: Reason,
        val waitMs: Long = 0L,
    )

    private var onSinceMs: Long? = if (onLinkNetwork) startedAtMs else null
    private var onDoneMs = 0L
    private var searchedFromMs: Long? = null
    private var refusals = 0
    private var isLinked = false

    /**
     * The attempt's first Wi-Fi search began at [nowMs]: from here on, time on the link's network counts ("20 s of
     * searching"). Before it, none does: Reset connection's 6 s settle after its CT_STOP is no searching at all.
     */
    @Synchronized
    fun searching(nowMs: Long) {
        if (searchedFromMs != null) return
        searchedFromMs = nowMs
        onDoneMs = 0L
        onSinceMs = onSinceMs?.let { maxOf(it, nowMs) }
    }

    /** The head unit's Wi-Fi joined or left the link's network at [nowMs]. */
    @Synchronized
    fun network(
        nowMs: Long,
        onLinkNetwork: Boolean,
    ) {
        val since = onSinceMs
        if (onLinkNetwork && since == null) onSinceMs = nowMs
        if (!onLinkNetwork && since != null) {
            onDoneMs += (nowMs - since).coerceAtLeast(0L)
            onSinceMs = null
        }
    }

    /** How long, by [nowMs], this attempt has searched while the head unit was on the link's network. */
    @Synchronized
    fun onNetworkMs(nowMs: Long): Long = if (searchedFromMs == null) 0L else onDoneMs + (onSinceMs?.let { (nowMs - it).coerceAtLeast(0L) } ?: 0L)

    /**
     * The adapter's own address refused a connect on 7020 (ECONNREFUSED) at [nowMs]. Counted only with [gates] open: while
     * the adapter boots, or in the quiet after Carlink's CT_STOP, a shut door is expected and may open yet. True once
     * [WifiFair.DOOR_CLOSED_REFUSALS] are counted: stop searching, USB at once.
     */
    @Synchronized
    fun refused(
        nowMs: Long,
        gates: UsbGates,
    ): Boolean {
        if (gates.open(nowMs)) refusals++
        return refusals >= WifiFair.DOOR_CLOSED_REFUSALS
    }

    /** The adapter's Wi-Fi door is shut for this attempt ([refused]). */
    val doorClosed: Boolean
        @Synchronized get() = refusals >= WifiFair.DOOR_CLOSED_REFUSALS

    /** The adapter answered CT_HELLO over Wi-Fi: no USB for as long as the link lasts. */
    @Synchronized
    fun linked() {
        isLinked = true
    }

    /** Whether USB may be taken at [nowMs] ([wifiActive]: Wi-Fi chosen and set up), and if not, for how long not. */
    @Synchronized
    fun verdict(
        nowMs: Long,
        wifiActive: Boolean,
        gates: UsbGates,
    ): Verdict {
        if (!wifiActive) return Verdict(true, Reason.NOT_WIFI)
        if (isLinked) return Verdict(false, Reason.LINKED)
        val onMs = onNetworkMs(nowMs)
        val sinceMs = nowMs - startedAtMs
        val fair =
            when {
                refusals >= WifiFair.DOOR_CLOSED_REFUSALS -> Reason.DOOR_CLOSED
                onMs >= WifiFair.WIFI_FAIR_ON_NETWORK_MS -> Reason.ON_NETWORK
                sinceMs >= WifiFair.WIFI_FAIR_NO_NETWORK_MS -> Reason.NO_NETWORK
                else -> null
            }
        // Until the fair time is up: the 60 s mark, or sooner the on-network mark while the head unit stays on that network.
        val fairWait =
            if (fair != null) {
                0L
            } else {
                minOf(WifiFair.WIFI_FAIR_NO_NETWORK_MS - sinceMs, if (onSinceMs != null) WifiFair.WIFI_FAIR_ON_NETWORK_MS - onMs else Long.MAX_VALUE)
            }
        val holding =
            listOf(Reason.FAIR to fairWait, Reason.BOOT_GRACE to gates.bootGraceUntilMs - nowMs, Reason.QUIET to gates.quietUntilMs - nowMs)
                .filter { it.second > 0L }
                .maxByOrNull { it.second }
        return if (holding == null) Verdict(true, fair ?: Reason.NO_NETWORK) else Verdict(false, holding.first, holding.second)
    }

    /** The attempt's first log line: its trigger, the rules, and where the head unit's Wi-Fi is ([network]), with any gate shut. */
    fun startLine(
        network: String,
        nowMs: Long,
        gates: UsbGates,
    ): String {
        val shut =
            listOfNotNull(
                (gates.bootGraceUntilMs - nowMs).takeIf { it > 0L }?.let { "the adapter's boot holds USB ${seconds(it)} more" },
                (gates.quietUntilMs - nowMs).takeIf { it > 0L }?.let { "the quiet after Carlink's CT_STOP holds USB ${seconds(it)} more" },
            )
        return "[WIFI] a fair chance for Wi-Fi from now (${trigger.words}): USB through the bridge after " +
            "${WifiFair.WIFI_FAIR_ON_NETWORK_MS / MS_PER_S} s of searching on the link's network or ${WifiFair.WIFI_FAIR_NO_NETWORK_MS / MS_PER_S} s in all, " +
            "or at once when the adapter refuses twice; the head unit is $network" + shut.joinToString("") { "; $it" }
    }

    /** The line as a start takes USB through the bridge ([verdict] allowed it at [nowMs]): the real reason and the real time. */
    fun usbLine(
        verdict: Verdict,
        nowMs: Long,
    ): String {
        val why =
            when (verdict.reason) {
                Reason.DOOR_CLOSED ->
                    "the adapter's own address refused Carlink ${WifiFair.DOOR_CLOSED_REFUSALS} times: its Wi-Fi link is off (USB was used in this adapter start)"
                Reason.ON_NETWORK -> "${seconds(onNetworkMs(nowMs))} of searching on the link's network without finding the adapter"
                else -> "no adapter on Wi-Fi in ${seconds(nowMs - startedAtMs)}, ${seconds(onNetworkMs(nowMs))} of it on the link's network"
            }
        return "[WIFI] USB through the bridge now, ${seconds(nowMs - startedAtMs)} after ${trigger.words}: $why"
    }

    companion object {
        private const val MS_PER_S = 1000L
        private const val TENTHS = 100L

        /** "8.0 s": a time as the log says it, to the tenth. */
        fun seconds(ms: Long): String {
            val t = ms.coerceAtLeast(0L)
            return "${t / MS_PER_S}.${t % MS_PER_S / TENTHS} s"
        }
    }
}
