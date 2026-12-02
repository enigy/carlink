package com.carlink

import com.carlink.link.LinkChange
import com.carlink.link.WifiLinkSettings
import java.util.concurrent.atomic.AtomicInteger

/**
 * What keeps Carlink from sitting DISCONNECTED with nothing scheduled while it has an adapter to reach. The emulator of
 * 30 Nov (19:58-20:03, build 5ecda91): Carlink waited for the hotspot ("USB in 20 s"), the driver removed the Wi-Fi link in
 * Settings, and the wait ended there. Wi-Fi's quiet search stopped, as Wi-Fi was no longer chosen and set up; the reconnect
 * chain had given way to it at the first miss; and the link's change only began a new fair-chance clock. For 4.5 minutes
 * nothing searched, counted down or opened USB, the adapter attached on USB throughout, until a display off and on. Two
 * parts, kept apart from CarlinkManager behind [Host] so each is a JVM test:
 *
 * - [linkChanged]: a change of the link's settings that changes how Carlink connects ([LinkChange]: the link removed or set
 *   up, the road, the link's mode or network) starts an attempt under the new settings at once while no session is up. The
 *   wait the old settings began (the quiet search, a reconnect's backoff) goes first. A start in flight finishes under the
 *   settings it began with, and this one runs after it only if it ended without a session. A session that is up stays on
 *   its road (the owner, 30 Nov: no switch by itself).
 * - [look]: the one safety net under every wait. CarlinkManager looks every [PERIOD_MS]; with the display on, Carlink not
 *   connected, nothing under way or scheduled to connect ([Look.scheduled]), nothing holding it off on purpose ([Look.held])
 *   and an adapter to reach (an OCBM adapter listed on USB, or Wi-Fi chosen and set up), it starts. It can't spin: it
 *   decides once per look and only after [IDLE_LOOKS] such looks in a row (so a moment between a failure and the wait that
 *   failure schedules never counts), its count starts over at each start it makes, and that start is startIfDisconnected
 *   under the lifecycle lock, which looks at DISCONNECTED again: at most one start per [IDLE_LOOKS] × [PERIOD_MS], each one
 *   attempt whose failure lands in the usual waits (the chain, the quiet search), which keep it quiet.
 *
 * Once the reconnect chain has given up ([chainGaveUp]), an adapter on USB is no reason to start until a trigger has started
 * Carlink ([started]), as in 3.31: the review of 2 Dec found the net starting a fresh chain 30 s after each give-up, for as
 * long as the display was on, each one writing over the give-up's advice. Wi-Fi chosen and set up still is one.
 */
class ConnectWatch(
    private val host: Host,
) {
    /** CarlinkManager's side. */
    interface Host {
        /** A session with the adapter is up: its CT_HELLO_ACK came. */
        fun sessionUp(): Boolean

        /**
         * Under the lifecycle lock (no start or stop in flight then), while Carlink is still DISCONNECTED: end the wait the
         * old settings began, Wi-Fi's quiet search (and a link it found that no start took) and a reconnect's backoff.
         */
        suspend fun endWait()

        /** A start, only from DISCONNECTED, under the lifecycle lock (CarlinkManager.startIfDisconnected). */
        suspend fun start(reason: String)

        fun log(line: String)
    }

    /** What CarlinkManager is doing about the adapter, as one look sees it. */
    data class Look(
        /** The display is on, by the activity's word and the system's, and Carlink isn't dormant for it. */
        val displayOn: Boolean,
        /** DISCONNECTED, with no client. */
        val disconnected: Boolean,
        /** What is under way or scheduled to connect (a start or stop, a reconnect's backoff, the quiet search...); null for nothing. */
        val scheduled: String?,
        /** Why Carlink stays off on purpose until the next trigger (Disconnect adapter, a handover...); null for nothing. */
        val held: String?,
        /** An OCBM adapter is listed on USB. */
        val adapterOnUsb: Boolean,
        /** Wi-Fi is chosen and set up. */
        val wifiActive: Boolean,
    )

    // Starts [linkChanged] has asked for that haven't ended: the safety net counts them as scheduled.
    private val relinks = AtomicInteger()

    /** A start after a change of the link's settings is queued or running ([linkChanged]). */
    val relinking: Boolean get() = relinks.get() > 0

    // Looks in a row that found Carlink idle with an adapter to reach. One looker: CarlinkManager's loop.
    private var idleLooks = 0

    // The reconnect chain gave up, and no start has begun since ([chainGaveUp], [started]).
    @Volatile private var gaveUp = false

    /**
     * The reconnect chain gave up (CarlinkManager.scheduleReconnect: its five attempts over 2 to 30 s, then the advice, such
     * as "Adapter not responding — reboot adapter"). Until a trigger starts Carlink ([started]), the adapter attaching, the
     * display on, Reset connection, a change of the road or of the Wi-Fi link, or the app's start, an adapter on USB is no
     * reason for this net to start: the give-up stands, as in 3.31. Wi-Fi chosen and set up still is: its fair chance tries
     * again.
     */
    fun chainGaveUp() {
        gaveUp = true
    }

    /** A start began (CarlinkManager.startImpl): whatever began it was a trigger, so a give-up before it no longer holds. */
    fun started() {
        gaveUp = false
    }

    /**
     * The link's settings went from [before] to [after]. One that connects the same (an address kept, the driver's pick of a
     * mode or a band) does nothing; with a session up the session stays on its road, and the log says the change applies
     * from the next connection; otherwise the old settings' wait ends and an attempt under the new ones starts. Suspends
     * until that start is over: run it on a coroutine of its own.
     */
    suspend fun linkChanged(
        before: WifiLinkSettings,
        after: WifiLinkSettings,
    ) {
        val why = LinkChange.of(before, after) ?: return
        if (host.sessionUp()) {
            host.log("[CONNECT] $why: the session stays on its road; the change applies from the next connection")
            return
        }
        host.log("[CONNECT] $why while Carlink isn't connected: a start under the new settings now")
        relinks.incrementAndGet()
        try {
            host.endWait()
            host.start(why)
        } finally {
            relinks.decrementAndGet()
        }
    }

    /**
     * One look, [PERIOD_MS] after the last: why a start is due now, or null. Due after [IDLE_LOOKS] looks in a row found
     * Carlink idle with an adapter to reach ([idle]); the count starts over at each start it gives, and at any look that
     * finds otherwise.
     */
    fun look(look: Look): String? {
        val why = idle(look, gaveUp)
        if (why == null) {
            idleLooks = 0
            return null
        }
        if (++idleLooks < IDLE_LOOKS) return null
        idleLooks = 0
        return why
    }

    companion object {
        /** Between two looks. */
        const val PERIOD_MS = 15_000L

        /** Looks in a row that must find Carlink idle before the safety net starts it. */
        const val IDLE_LOOKS = 2

        /**
         * Carlink idle with an adapter to reach: the display on, not connected, nothing under way or scheduled, nothing
         * holding it off; why it can connect ("the adapter is attached on USB"), or null. After the chain gave up
         * ([chainGaveUp]), only Wi-Fi chosen and set up.
         */
        fun idle(
            look: Look,
            chainGaveUp: Boolean = false,
        ): String? =
            when {
                !look.displayOn || !look.disconnected || look.scheduled != null || look.held != null -> null
                chainGaveUp && !look.wifiActive -> null
                look.adapterOnUsb -> "the adapter is attached on USB"
                look.wifiActive -> "Wi-Fi is chosen and set up"
                else -> null
            }
    }
}
