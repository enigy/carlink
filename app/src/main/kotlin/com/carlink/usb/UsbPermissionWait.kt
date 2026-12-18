package com.carlink.usb

import android.os.SystemClock
import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.enigy.carlink2.bridge.BridgeContract
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The bridge's USB permission prompt for the adapter, from the first ask until it is answered or given up on, and the
 * one owner of [UsbPermissionPrompt] for all of it.
 *
 * [await] asks (once per attach; the bridge shows the one-tap prompt) and waits up to [Timing.promptWaitMs]. A prompt
 * still unanswered then is [Outcome.PENDING], and the flag STAYS SET: the caller hands it to [watch], which keeps it set
 * until the prompt is answered (a dismissed prompt reports as a denial), the adapter leaves or the caller stops wanting
 * it, and runs its `onGrant` on a late OK (8 Nov bench: an OK tapped after the
 * 30 s wait was never picked up), or [abandon]s it. Before this the flag went false between the two, and MainActivity
 * releases its held cluster steps on any false: CarAppActivity could launch over the open prompt, which leaves the
 * screen ignoring touches ([UsbPermissionPrompt]).
 *
 * A watch is never restarted under itself: [watch] for the device already watched keeps the running one, and only the
 * current watch may clear the flag, so a replaced watch's end can't clear it under its successor.
 *
 * Each prompt's life is logged at WARN, so a warnings-only logcat can still say whether one was up and how it ended: the
 * ask, its answer (allowed or refused, so long after the ask), no answer within the wait, a late answer, or the device
 * leaving. The same goes to [events] as it happens, for the connect ledger.
 */
class UsbPermissionWait(
    private val scope: CoroutineScope,
    private val timing: Timing = Timing(),
    /** Each [Event] of a prompt, with [Timing.now] when it came; the connect ledger keeps them (ConnectTimer). */
    private val events: (Event, Long) -> Unit = { _, _ -> },
    private val setPrompt: (Boolean) -> Unit = UsbPermissionPrompt::set,
) {
    /** The bridge, for one device. */
    interface Port {
        fun hasPermission(): Boolean

        /** A `BridgeContract.PERMISSION_*`; the first call shows the prompt, later ones report it. */
        fun requestPermission(): Int
    }

    data class Timing(
        /** Polls for the platform's own grant before prompting (the attach broadcast can come a moment early). */
        val gracePolls: Int = 8,
        val pollMs: Long = 250,
        /** How long a prompt may stay unanswered before [await] hands it over as [Outcome.PENDING]. */
        val promptWaitMs: Long = 30_000,
        /**
         * How long [watch] looks every [watchPollMs]; after that every [slowPollMs], for as long as the prompt is up: a
         * still-pending prompt is still on screen, and the flag must stay with it.
         */
        val watchMs: Long = 10 * 60_000L,
        val watchPollMs: Long = 1_000,
        val slowPollMs: Long = 5_000,
        val now: () -> Long = { SystemClock.elapsedRealtime() },
    )

    enum class Outcome {
        GRANTED,

        /** Caller lacks authorization to query or request permission. No replug can grant that. */
        BLOCKED,

        /** Refused: the prompt denied or dismissed, or a denial for this device instance that stands. */
        CLOSED,

        /**
         * The device left: the bridge (or Android) no longer lists it (`PERMISSION_NO_DEVICE`), so no prompt is up and
         * nothing was refused. 29 Nov, 19:06:54: the adapter dropped off USB while the bridge was asked for it, and Carlink
         * said "denied" and showed "Allow USB access" for a prompt that never came.
         */
        GONE,

        PENDING,
    }

    /** A prompt's life: asked, then one end; a late answer follows [NO_ANSWER] when the watch gets one. */
    enum class Event { ASKED, ALLOWED, REFUSED, NO_ANSWER, GONE, LATE_ALLOWED, LATE_REFUSED }

    private val lock = Any()
    private var job: Job? = null
    private var watched: String? = null
    private var generation = 0

    /** The last prompt asked: its device and when, so a late answer is timed from the ask too. */
    private var asked: Pair<String, Long>? = null

    /**
     * A late answer is being watched for, for any device. False from the moment the watch has its answer, before its
     * `onGrant` runs: the start that `onGrant` makes must not see its own watch (8 Nov bench, the Mac's probe).
     */
    val watching: Boolean get() = synchronized(lock) { watched != null && job?.isActive == true }

    /** [watching], for [name]: a replugged adapter comes back under a new device name, and is not this watch's. */
    fun watching(name: String): Boolean = synchronized(lock) { watched == name && job?.isActive == true }

    /**
     * Wait for permission for [name]: [Outcome.GRANTED], [Outcome.CLOSED] (denied), [Outcome.GONE] (the device left, with
     * no prompt shown when it was gone before the ask) or [Outcome.PENDING], which leaves the flag set for [watch] or
     * [abandon].
     */
    suspend fun await(
        port: Port,
        name: String,
        label: String = BRIDGE,
        onPrompt: () -> Unit = {},
    ): Outcome {
        val prompt =
            try {
                if (alreadyGranted(port)) return Outcome.GRANTED
                request(port)
            } catch (_: SecurityException) {
                logWarn("$label USB permission check blocked by caller authorization", tag = Logger.Tags.USB)
                return Outcome.BLOCKED
            } catch (_: android.os.RemoteException) {
                logWarn("$label USB permission service disconnected", tag = Logger.Tags.USB)
                return Outcome.GONE
            }
        if (prompt == BridgeContract.PERMISSION_NO_DEVICE) {
            // Gone before it could be asked for: no prompt shows, so no flag and no "allow" line, and nothing was denied.
            logWarn("$label $name left before its USB permission could be asked for: no prompt, nothing denied", tag = Logger.Tags.USB)
            return Outcome.GONE
        }
        val askedAt = timing.now()
        synchronized(lock) { asked = name to askedAt }
        events(Event.ASKED, askedAt)
        logWarn("$label USB permission for $name asked (prompt result $prompt): waiting up to ${timing.promptWaitMs / MS_PER_S} s for an answer", tag = Logger.Tags.USB)
        setPrompt(true)
        onPrompt()
        val deadline = askedAt + timing.promptWaitMs
        var outcome = Outcome.PENDING
        while (outcome == Outcome.PENDING && timing.now() < deadline) {
            outcome = answer(port)
            if (outcome == Outcome.PENDING) delay(timing.pollMs)
        }
        if (outcome == Outcome.PENDING) outcome = answer(port)
        val endedAt = timing.now()
        logWarn(endLine(label, name, outcome, endedAt - askedAt, late = false), tag = Logger.Tags.USB)
        events(
            when (outcome) {
                Outcome.GRANTED -> Event.ALLOWED
                Outcome.CLOSED, Outcome.BLOCKED -> Event.REFUSED
                Outcome.GONE -> Event.GONE
                Outcome.PENDING -> Event.NO_ANSWER
            },
            endedAt,
        )
        if (outcome != Outcome.PENDING) clearUnlessWatching()
        return outcome
    }

    /**
     * Keep waiting for [name]'s pending prompt, with the flag set, and run [onGrant] on a late OK. Ends on an answer
     * (OK, denial or dismissal, the adapter leaving) or when [stillWanted] turns false; no time limit, since a pending
     * prompt is still on screen. A watch for [name] already running is kept.
     */
    fun watch(
        port: Port,
        name: String,
        stillWanted: () -> Boolean,
        label: String = BRIDGE,
        onGrant: suspend () -> Unit,
    ) {
        val gen =
            synchronized(lock) {
                if (job?.isActive == true && watched == name) return
                job?.cancel()
                watched = name
                ++generation
            }
        setPrompt(true)
        val since = synchronized(lock) { asked?.takeIf { it.first == name }?.second } ?: timing.now()
        val started =
            scope.launch(Dispatchers.IO) {
                logInfo("$label the USB prompt for $name is still unanswered: listening for a late OK", tag = Logger.Tags.USB)
                var outcome = Outcome.PENDING
                try {
                    val fastUntil = timing.now() + timing.watchMs
                    while (outcome == Outcome.PENDING && stillWanted()) {
                        delay(if (timing.now() < fastUntil) timing.watchPollMs else timing.slowPollMs)
                        outcome = answer(port)
                    }
                } finally {
                    ended(gen)
                }
                val endedAt = timing.now()
                if (outcome == Outcome.PENDING) {
                    logInfo("$label stopped listening for the USB prompt for $name (Carlink released)", tag = Logger.Tags.USB)
                } else {
                    logWarn(endLine(label, name, outcome, endedAt - since, late = true), tag = Logger.Tags.USB)
                    // Before onGrant's start, so the late OK is the connect's it answered.
                    events(
                        when (outcome) {
                            Outcome.GRANTED -> Event.LATE_ALLOWED
                            Outcome.CLOSED, Outcome.BLOCKED -> Event.LATE_REFUSED
                            else -> Event.GONE
                        },
                        endedAt,
                    )
                }
                if (outcome == Outcome.GRANTED) onGrant()
            }
        synchronized(lock) { if (generation == gen) job = started }
    }

    /** The caller won't watch a [Outcome.PENDING] prompt: let the flag go. */
    fun abandon() = clearUnlessWatching()

    private suspend fun alreadyGranted(port: Port): Boolean {
        repeat(timing.gracePolls) {
            if (port.hasPermission()) return true
            delay(timing.pollMs)
        }
        return port.hasPermission()
    }

    // A failed request cannot grant access. Authorization and binder loss have distinct outcomes.
    private fun request(port: Port): Int =
        try {
            port.requestPermission()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: IllegalStateException) {
            BridgeContract.PERMISSION_DENIED
        } catch (_: IllegalArgumentException) {
            BridgeContract.PERMISSION_DENIED
        }

    private fun answer(port: Port): Outcome =
        try {
            if (port.hasPermission()) {
                Outcome.GRANTED
            } else {
                when (request(port)) {
                    BridgeContract.PERMISSION_DENIED -> Outcome.CLOSED
                    BridgeContract.PERMISSION_NO_DEVICE -> Outcome.GONE
                    else -> Outcome.PENDING
                }
            }
        } catch (_: SecurityException) {
            Outcome.BLOCKED
        } catch (_: android.os.RemoteException) {
            Outcome.GONE
        }

    /** How a prompt ended, for the log: allowed or refused so long after the ask, no answer in the wait, or the device gone. */
    private fun endLine(
        label: String,
        name: String,
        outcome: Outcome,
        afterMs: Long,
        late: Boolean,
    ): String {
        val answered = if (late) "answered late" else "answered"
        return when (outcome) {
            Outcome.GRANTED -> "$label USB prompt for $name $answered: allowed after $afterMs ms${if (late) ", connecting" else ""}"
            Outcome.BLOCKED -> "$label USB access authorization lost after $afterMs ms"
            Outcome.CLOSED -> "$label USB prompt for $name $answered: refused after $afterMs ms"
            Outcome.GONE -> "$label $name left while its USB prompt was up, after $afterMs ms: nothing denied"
            Outcome.PENDING -> "$label no answer to the USB prompt for $name within ${timing.promptWaitMs / MS_PER_S} s"
        }
    }

    private fun clearUnlessWatching() {
        if (!watching) setPrompt(false)
    }

    /** Only the current watch lets the flag go: a replaced one's end must not clear it under its successor. */
    private fun ended(gen: Int) {
        val current = synchronized(lock) { (generation == gen).also { if (it) watched = null } }
        if (current) setPrompt(false)
    }

    companion object {
        /** The lines' label for the bridge's prompt; USB direct passes its own (Android's prompt, asked by Carlink). */
        const val BRIDGE = "[BRIDGE]"

        private const val MS_PER_S = 1000
    }
}
