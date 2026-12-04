package com.carlink.link

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reset connection by itself after a Wi-Fi link set-up the driver made in Settings and the adapter took (the owner, 2 Dec:
 * "enhance the carlink wifi config to automatically reset the connection after it sends the wifi data. It's very confusing
 * and unintuitive for the user to have to go do that after sending the wifi details to the adapter."). A set-up taken over a
 * session on USB leaves that session on USB (no switch by itself, the owner, 30 Nov), and the adapter's one radio applies it
 * only once the session restarts: the driver used to tap Reset connection for that. Now the same reset, the Settings row's
 * ([com.carlink.CarlinkManager.cleanSlateReset]), runs once by itself right after:
 *
 * - the driver's hotspot Send or Set up of the adapter's Wi-Fi, the adapter's answer saying it took it over USB ([setUp]);
 * - Wi-Fi chosen again by the driver during a session on USB, once the adapter took the set-up kept here sent again (A3:
 *   [chosen], then [followed]).
 *
 * Over the Wi-Fi link nothing is added: the adapter closes that link itself when a set-up changed it, and Carlink reconnects
 * (the firmware's wifi_apply). With the head unit known to be off the link's network (on no Wi-Fi network, or another), a
 * reset now would find nothing on Wi-Fi and open USB again after the fair wait: the reset waits for the head unit to join it
 * instead, the step the driver took by hand before Reset connection, looking every [JOIN_LOOK_MS], in the same session and
 * within [JOIN_WINDOW_MS].
 *
 * One reset per driver action, and never one of Carlink's own: the action leaves one ticket, for its own session; the reset,
 * a skip, a newer action of the driver's, the session's end and the join window's end each take it, and nothing else makes
 * one. A set-up Carlink sends again by itself (at a session's start, or in the session the reset makes) finds none, and the
 * reset ends the session its ticket was for. Not during a phone call, nor with the vehicle not known to be parked (as
 * Refresh's scan anyway), nor with a reset already under way: the driver's way stays as before (the line's hint and Reset
 * connection), and nothing is kept for later.
 *
 * Plain Kotlin behind [Host], for its tests. Thread-safe: Settings, the session's MGMT_INFO, the manager's scope and the join
 * wait's looks all call it.
 */
@Suppress("TooManyFunctions") // each driver action and session event it hears, and each step of one decision: one each
class LinkRestart(
    private val host: Host,
    private val clock: () -> Long,
) {
    /** CarlinkManager's side. */
    interface Host {
        /** The live session, a new number for each; null with none up. */
        fun session(): Int?

        /** The live session rides the Wi-Fi link. */
        fun overWifi(): Boolean

        /** Wi-Fi is chosen and set up. */
        fun wifiActive(): Boolean

        /** The head unit is known to be off the link's network now: on no Wi-Fi network, or on another. Blocking: binder calls. */
        fun offLink(): Boolean

        /** A phone call is on. */
        fun callOn(): Boolean

        /** The vehicle is known to be parked. */
        fun parked(): Boolean

        /**
         * Reset connection, the Settings row's own, on the manager's scope, [done] once it is over; false when one is asked
         * or under way already, and nothing is started then.
         */
        fun reset(done: () -> Unit): Boolean

        /** [block] once, after [ms], off the caller's thread: the join wait's next look. */
        fun after(
            ms: Long,
            block: () -> Unit,
        )

        fun log(line: String)
    }

    /** The driver's action in Settings that may restart the session on the Wi-Fi link. */
    enum class Action(
        val words: String,
    ) {
        HOTSPOT("the driver's hotspot set-up"),
        AP("the driver's set-up of the adapter's Wi-Fi"),
        WIFI_CHOSEN("Wi-Fi chosen again by the driver, its kept set-up sent again"),
    }

    /** What Carlink did about the session after a set-up's answer. */
    enum class Outcome(
        val words: String,
    ) {
        /** Reset connection started. */
        RESET("started"),

        /** It waits for the head unit to join the link's network, then restarts. */
        AFTER_JOIN("waits for the head unit to join the link's network"),
        CALL("a phone call is on"),
        NOT_PARKED("the vehicle isn't known to be parked"),
        ALREADY("a reset is already under way"),
        NOT_TAKEN("the adapter didn't take it"),

        /** The join window was over before the head unit joined the link's network. */
        TOO_LATE("the head unit didn't join the link's network within $JOIN_WINDOW_MINUTES minutes"),

        /** Over the Wi-Fi link, or with the session or Wi-Fi gone: no restart is Carlink's to make. */
        NOT_NEEDED("not needed"),
        ;

        /** Carlink restarts CarPlay by itself, now or once the head unit is on the link's network. */
        val automatic: Boolean get() = this == RESET || this == AFTER_JOIN
    }

    /** What Settings says of it while it lasts: under the set-up and in the road's line. */
    enum class Status {
        /** Waiting for the head unit to join the link's network; CarPlay then restarts on it by itself. */
        AFTER_JOIN,

        /** Reset connection runs. */
        RESTARTING,

        /** The wait ended with no restart (a call, not parked, a reset under way, or no join in time): by hand, as before. */
        BY_HAND,
    }

    /** A set-up's answer ([sent]) and what Carlink did about the session ([restart]), for Settings' line. */
    class Answer(
        val sent: WifiLinkSetup.Sent,
        val restart: Outcome,
    ) {
        override fun toString(): String = "Answer($sent, $restart)"
    }

    /**
     * One driver action's claim to one reset in [session]: Wi-Fi chosen again, its kept set-up not yet sent again; or a set-up
     * taken, waiting for the head unit to join the link's network until [joinBy].
     */
    private class Ticket(
        val action: Action,
        val session: Int,
        val joinBy: Long? = null,
    )

    private val lock = Any()

    // Under [lock].
    private var ticket: Ticket? = null

    private val statusState = MutableStateFlow<Status?>(null)

    /** What Settings says of the automatic restart now; null for nothing. */
    val status: StateFlow<Status?> = statusState.asStateFlow()

    /**
     * The driver's hotspot Send or Set up of the adapter's Wi-Fi ([action]) was answered [sent]: what Carlink does about the
     * session. Taken over USB ([WifiLinkSetup.Sent.SENT]), the reset, or the wait for the head unit to join the link's network,
     * unless a call, the vehicle or a reset under way says not; over the Wi-Fi link, nothing. It replaces whatever an earlier
     * action left waiting. Blocking: [Host.offLink].
     */
    fun setUp(
        action: Action,
        sent: WifiLinkSetup.Sent,
    ): Outcome =
        synchronized(lock) {
            replace("${action.words} replaced it")
            when (sent) {
                WifiLinkSetup.Sent.SENT -> decide(action)
                WifiLinkSetup.Sent.SENT_RECONNECTING -> overWifi(action)
                else -> skip(action, Outcome.NOT_TAKEN, "($sent)")
            }
        }

    /**
     * The driver chose Wi-Fi again, its set-up kept here while USB was chosen (A3): over the session up now, once the adapter
     * takes that set-up sent again ([followed]), the reset. With no session up, nothing: the next session sends it again at
     * its start, which never restarts.
     */
    fun chosen() {
        synchronized(lock) {
            replace("Wi-Fi chosen again replaced it")
            val s = host.session() ?: return
            ticket = Ticket(Action.WIFI_CHOSEN, s)
        }
    }

    /** A newer action of the driver's that makes none (another road chosen, Remove: [why]): nothing waits any more. */
    fun replaced(why: String) {
        synchronized(lock) { replace(why) }
    }

    /**
     * What following the road chosen did ([WifiLinkSetup.followRoad], at Wi-Fi chosen and at each MGMT_INFO): the kept set-up
     * the adapter took sent again restarts only for Wi-Fi chosen in this very session ([chosen]); a refusal ends that ticket.
     * Null when no ticket is answered by it (at a session's start there is none). Blocking: [Host.offLink].
     */
    fun followed(followed: WifiLinkSetup.Followed): Outcome? =
        synchronized(lock) {
            // Only Wi-Fi chosen again that still waits for the adapter's answer: once answered, it waits for the join, if at all.
            val t = ticket?.takeIf { it.action == Action.WIFI_CHOSEN && it.joinBy == null } ?: return null
            if (t.session != host.session()) {
                ticket = null
                return null
            }
            when (followed) {
                WifiLinkSetup.Followed.RESENT -> {
                    ticket = null
                    if (host.overWifi()) overWifi(t.action) else decide(t.action)
                }
                WifiLinkSetup.Followed.DROPPED -> {
                    ticket = null
                    skip(t.action, Outcome.NOT_TAKEN, "(it can't go to this adapter)")
                }
                // Not yet (no answer, the adapter not named yet): a later MGMT_INFO of this session tries again.
                else -> null
            }
        }

    /**
     * The session ended (Reset connection's own stop among them): a ticket of its own goes with it, and what Settings says,
     * but a restart under way, which ends once its reset is over.
     */
    fun sessionEnded() {
        synchronized(lock) {
            ticket?.let { host.log("[WIFI] automatic reset: no longer waits after ${it.action.words}: the session ended") }
            ticket = null
            if (statusState.value != Status.RESTARTING) statusState.value = null
        }
    }

    /** Under [lock]: a set-up the adapter took over the Wi-Fi link, which it restarts itself when the set-up changed it. */
    private fun overWifi(action: Action): Outcome {
        host.log("[WIFI] automatic reset: not needed after ${action.words}: it came over the Wi-Fi link, which the adapter restarts itself when the set-up changed it")
        return Outcome.NOT_NEEDED
    }

    /** Under [lock]: a taken set-up of the live session on USB, right after the driver's action. */
    private fun decide(action: Action): Outcome {
        val session = host.session()
        val gone =
            when {
                !host.wifiActive() -> "Wi-Fi is no longer chosen and set up"
                session == null -> "the session it came over has ended, and the next one looks on Wi-Fi first"
                else -> null
            }
        if (gone != null || session == null) {
            host.log("[WIFI] automatic reset: not needed after ${action.words}: $gone")
            return Outcome.NOT_NEEDED
        }
        gate()?.let { return skip(action, it) }
        if (!host.offLink()) return start(action, afterJoin = false)
        val t = Ticket(action, session, joinBy = clock() + JOIN_WINDOW_MS)
        ticket = t
        statusState.value = Status.AFTER_JOIN
        host.log(
            "[WIFI] automatic reset: after ${action.words}, taken over USB, it waits for the head unit to join the link's " +
                "network (this session, up to $JOIN_WINDOW_MINUTES minutes)",
        )
        host.after(JOIN_LOOK_MS) { look(t) }
        return Outcome.AFTER_JOIN
    }

    /**
     * One look while [t] waits for the head unit to join the link's network: on it now, the reset (unless a call, the vehicle
     * or a reset under way says not); not yet, another look, until the window is over. Nothing once [t] no longer waits.
     */
    private fun look(t: Ticket) {
        synchronized(lock) {
            if (ticket !== t) return
            val joinBy = t.joinBy ?: return
            when {
                t.session != host.session() -> {
                    ticket = null
                    if (statusState.value == Status.AFTER_JOIN) statusState.value = null
                }
                clock() >= joinBy -> {
                    ticket = null
                    skip(t.action, Outcome.TOO_LATE, byHand = true)
                }
                host.offLink() -> host.after(JOIN_LOOK_MS) { look(t) }
                else -> {
                    ticket = null
                    gate()?.let { skip(t.action, it, byHand = true) } ?: start(t.action, afterJoin = true)
                }
            }
        }
    }

    /** Under [lock]: what keeps a restart from running now: a phone call, or the vehicle not known to be parked; null for nothing. */
    private fun gate(): Outcome? =
        when {
            host.callOn() -> Outcome.CALL
            !host.parked() -> Outcome.NOT_PARKED
            else -> null
        }

    /** Under [lock]: the reset, unless one is asked or under way already; [afterJoin], at the head unit's join after a wait. */
    private fun start(
        action: Action,
        afterJoin: Boolean,
    ): Outcome {
        if (!host.reset(::resetOver)) return skip(action, Outcome.ALREADY, byHand = afterJoin)
        statusState.value = Status.RESTARTING
        val now = if (afterJoin) " now that the head unit is on the link's network" else ""
        host.log("[WIFI] automatic reset: started$now, after ${action.words}, which the adapter took over USB (Reset connection, once)")
        return Outcome.RESET
    }

    /** Under [lock]: no reset, said with [why]; [byHand], after a wait, so Settings says the way by hand again. */
    private fun skip(
        action: Action,
        why: Outcome,
        detail: String = "",
        byHand: Boolean = false,
    ): Outcome {
        val by = if (why == Outcome.NOT_TAKEN) "" else "; Reset connection by hand switches to Wi-Fi"
        host.log("[WIFI] automatic reset: skipped after ${action.words}: ${why.words}${if (detail.isEmpty()) "" else " $detail"}$by")
        if (byHand) statusState.value = Status.BY_HAND
        return why
    }

    /** The reset this started is over: Settings no longer says it runs. */
    private fun resetOver() {
        synchronized(lock) { if (statusState.value == Status.RESTARTING) statusState.value = null }
    }

    /** Under [lock]: a newer driver action takes the place of what waited ([why]); a restart under way goes on. */
    private fun replace(why: String) {
        ticket?.let { host.log("[WIFI] automatic reset: no longer waits after ${it.action.words}: $why") }
        ticket = null
        if (statusState.value != Status.RESTARTING) statusState.value = null
    }

    companion object {
        /**
         * How long a set-up taken while the head unit was off the link's network waits for it to join (in its session): long
         * enough to open the car's Wi-Fi settings and type a password, short enough that a join much later (a hotspot that
         * comes on by itself, say) is no longer this set-up's.
         */
        const val JOIN_WINDOW_MINUTES = 10

        /** [JOIN_WINDOW_MINUTES] in milliseconds. */
        const val JOIN_WINDOW_MS = JOIN_WINDOW_MINUTES * 60_000L

        /** Between two looks for the head unit on the link's network while a set-up waits for it. */
        const val JOIN_LOOK_MS = 2_000L

        /**
         * Whether a set-up the adapter takes now restarts CarPlay by itself, as Settings says before the tap: a session on USB
         * ([sessionOnUsb]), no phone call and the vehicle known to be parked.
         */
        fun restartsAfterSetUp(
            sessionOnUsb: Boolean,
            callOn: Boolean,
            parked: Boolean,
        ): Boolean = sessionOnUsb && !callOn && parked
    }
}
