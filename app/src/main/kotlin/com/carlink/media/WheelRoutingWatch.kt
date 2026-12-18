package com.carlink.media

/**
 * [SWC] Whether the car's HUD service still routes the steering wheel's skip buttons to Carlink. Observe-only: it sees
 * what the session already receives and never changes what happens to a press ([SkipGate] and the dispatch decide that).
 *
 * While the HUD service ([HUD_SERVICE]) routes the wheel to Carlink, a press arrives as a skip command from it, and the
 * cluster and HUD show the song. When it stops, the press arrives only as a raw F7/F8 key ([MediaKeyDecoder]), and the
 * cluster and HUD lose the song info until Carlink is picked again in the car's audio sources or the radio restarts. So
 * each counted press gets one line when its window closes: routed when a same-direction skip from the HUD service came
 * within [windowMs] of its raw key, in either order, or came on its own; not routed when only the raw key came.
 *
 * - A press counts when [Host.pressCounts] says so at its first half. An uncounted press is still paired, so its other
 *   half is not taken for a press of its own, but it leaves no line and no count. If the HUD service routed it, it still
 *   ends an episode, takes the hint down and sets the flag: the car routing a press here, whatever the gate said.
 * - [EPISODE_PRESSES] not-routed presses in a row start an episode, with one hint for it when the HUD service is
 *   installed and has routed a press here before. A routed press ends the episode and takes the hint down; a later
 *   episode may post again.
 * - [endDrive] logs the counts since the adapter connected, which can span several CarPlay sessions.
 *
 * Main thread only, like the session callbacks that feed it; [Scheduler] closes each window there too, never a wait.
 */
class WheelRoutingWatch(
    private val windowMs: Long,
    private val clock: () -> Long,
    private val scheduler: Scheduler,
    private val host: Host,
    private val onVerdict: (Boolean, Long) -> Unit = { _, _ -> },
) {
    /** Closes a window later, on the watch's thread: the main looper on the head unit, a fake clock in tests. */
    fun interface Scheduler {
        fun schedule(
            delayMs: Long,
            action: () -> Unit,
        )
    }

    /** What the watch reads and does outside itself. */
    interface Host {
        fun log(line: String)

        fun warn(line: String)

        /**
         * Whether a press arriving now counts: CarPlay up, the phone's music playing with Carlink holding media focus, no
         * call ([counts]). Asked as a press's first half arrives, before the session runs a HUD-service skip: must not wait.
         */
        fun pressCounts(): Boolean

        /** The package names of the controllers bound to the session now, in any order. */
        fun controllers(): List<String>

        /** Whether the HUD service is installed and visible to Carlink (the manifest's <queries>). */
        fun hudServiceInstalled(): Boolean

        /** The persisted flag: the HUD service has routed a press to Carlink on this head unit before. */
        fun routedBefore(): Boolean

        /** Sets that flag. Nothing here clears it. */
        fun rememberRouted()

        fun postHint(): HintResult

        fun cancelHint()
    }

    enum class HintResult { POSTED, NOTIFICATIONS_OFF, FAILED }

    /** One press: its direction, its first half's time and whether it counts; then which halves came. */
    private class Press(
        val next: Boolean,
        val firstAt: Long,
        val counted: Boolean,
    ) {
        var key = false
        var routed = false
        var otherSource = false
    }

    /** Presses whose window is open, in the order they came. */
    private val open = ArrayList<Press>()

    /** When the HUD service last sent a skip, in this process; null if it hasn't. */
    private var lastRoutedAt: Long? = null

    private var drivePresses = 0
    private var driveRouted = 0

    /** Not-routed presses in a row, and when the first of them came. */
    private var notRouted = 0
    private var notRoutedSince = 0L

    private var inEpisode = false

    /** A hint may still be up from an earlier process: the first routed press takes it down. */
    private var hintMayShow = true

    /** A raw skip key: the first key-down of a press, decoded NEXT ([next]) or PREVIOUS. */
    fun onKey(next: Boolean) = arrive(next, key = true)

    /** A skip command from [sender]. Only the HUD service's count: a skip from anyone else is not the car routing a press. */
    fun onCommand(
        next: Boolean,
        sender: String,
    ) {
        if (sender != HUD_SERVICE) return
        lastRoutedAt = clock()
        arrive(next, key = false)
    }

    /** The car gave a skip this app sent to another source too: noted on every press still in its window. */
    fun onOtherSource() {
        open.forEach { it.otherSource = true }
    }

    /**
     * The adapter disconnected (its DISCONNECTED): presses still open are judged now, then the counts since it connected,
     * which start over. One adapter connection, not one CarPlay session: a phone that leaves and comes back, or a second
     * phone, starts a new CarPlay session without a DISCONNECTED, so one tally can cover several. Nor one drive: a
     * reconnect mid-drive splits a drive's presses in two.
     */
    fun endDrive() {
        open.toList().forEach(::close)
        if (drivePresses > 0) {
            host.log("since the adapter connected: $drivePresses ${if (drivePresses == 1) "press" else "presses"}, $driveRouted routed by the car's HUD service")
        }
        drivePresses = 0
        driveRouted = 0
    }

    private fun arrive(
        next: Boolean,
        key: Boolean,
    ) {
        val now = clock()
        // The other half of an open press: same direction, still inside its window, the latest (nearest in time) first.
        val press =
            open.lastOrNull { it.next == next && now - it.firstAt < windowMs && (if (key) !it.key else !it.routed) }
                ?: Press(next, now, host.pressCounts()).also { p ->
                    open += p
                    scheduler.schedule(windowMs) { close(p) }
                }
        if (key) press.key = true else press.routed = true
    }

    /**
     * The press's window closed, or the adapter disconnected: its one line, when it counts. A press closes once. One
     * that doesn't count leaves no line and no count, but when the HUD service routed it, that still shows the car routing
     * presses here: it ends an episode, takes the hint down and sets the flag ([onRouted]).
     */
    private fun close(press: Press) {
        if (!open.remove(press)) return
        if (!press.counted) {
            if (press.routed) onRouted()
            return
        }
        val direction = if (press.next) "next" else "back"
        val other = if (press.otherSource) "; the car sent it to another source" else ""
        drivePresses++
        if (press.routed) {
            driveRouted++
            host.log("$direction: routed by the car's HUD service$other")
            onRouted()
        } else {
            host.log("$direction: not routed by the car (raw key only); ${routingContext()}$other")
            onNotRouted(press.firstAt)
        }
        onVerdict(press.routed, press.firstAt)
    }

    /** For a not-routed line: when the HUD service last routed a press, and who is bound to the session now. */
    private fun routingContext(): String {
        val last = lastRoutedAt?.let { "${duration(clock() - it)} ago" } ?: "never this run"
        val controllers =
            host
                .controllers()
                .distinct()
                .sorted()
                .joinToString(", ")
                .ifEmpty { "none" }
        return "HUD service last routed $last; controllers: $controllers"
    }

    /** A press the HUD service routed, counted or not: the flag, the episode's end, and a hint that may be up taken down. */
    private fun onRouted() {
        host.rememberRouted()
        if (inEpisode) {
            host.log("the car's HUD service is routing presses again (after $notRouted not-routed presses, ${duration(clock() - notRoutedSince)})")
        }
        if (inEpisode || hintMayShow) host.cancelHint()
        inEpisode = false
        hintMayShow = false
        notRouted = 0
    }

    private fun onNotRouted(firstAt: Long) {
        if (notRouted++ == 0) notRoutedSince = firstAt
        if (inEpisode || notRouted < EPISODE_PRESSES) return
        // One hint per episode: posted (or not) here, never again until a routed press ends the episode. Not eligible, the
        // line names the condition that failed: no HUD service visible here, or none of its presses routed here yet.
        inEpisode = true
        val hint =
            when {
                !host.hudServiceInstalled() -> "hint not shown (the HUD service isn't visible to Carlink)"
                !host.routedBefore() -> "hint not shown (the HUD service hasn't routed a press here yet)"
                else ->
                    when (host.postHint()) {
                        HintResult.POSTED -> "hint posted"
                        HintResult.NOTIFICATIONS_OFF -> "hint not shown (notifications are off)"
                        HintResult.FAILED -> "hint not shown (it could not be posted)"
                    }
            }
        host.warn("the car's HUD service stopped routing wheel presses ($EPISODE_PRESSES in a row); $hint")
    }

    companion object {
        /** GM's cluster and HUD service: its skip command is the car routing a wheel press to Carlink. */
        const val HUD_SERVICE = "com.gm.rhmi"

        /** Not-routed presses in a row that start an episode. */
        const val EPISODE_PRESSES = 3

        /**
         * The rule behind [Host.pressCounts]: a press says something about the car's routing only while CarPlay is up and
         * the phone's music plays with Carlink holding media focus (the car sends the wheel to the source that plays), and
         * not in a call (the wheel is the call's then).
         */
        fun counts(
            streaming: Boolean,
            holdsFocus: Boolean,
            musicPlaying: Boolean,
            inCall: Boolean,
        ): Boolean = streaming && holdsFocus && musicPlaying && !inCall

        /** A span for a line: "42 s", "3 min 5 s", "2 h 10 min". */
        fun duration(ms: Long): String {
            val s = ms.coerceAtLeast(0) / 1_000
            return when {
                s < 60 -> "$s s"
                s < 3_600 -> "${s / 60} min ${s % 60} s"
                else -> "${s / 3_600} h ${s % 3_600 / 60} min"
            }
        }
    }
}
