package com.carlink.link

import com.carlink.ocbm.OcbwLink
import com.carlink.ocbm.RawBulkTransport
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import java.io.Closeable

/**
 * Finds the adapter on Wi-Fi and links to it (OCBW handshake done), in this order:
 *
 * 1. a debug build's bench address ([Port.override]), and nothing else: the bench emulator can't see mDNS;
 * 2. while the head unit is on no Wi-Fi network, nothing but a wait for one ([Port.awaitWifi]), within the deadline: not
 *    being on Wi-Fi is a wait, never a miss (the owner's 30 Nov wake, where it ended the search in milliseconds);
 * 3. the addresses tried directly, again every [Timing.lastRetryMs]: on the adapter's own Wi-Fi (the AP link, the plan's
 *    ADDENDUM 24) the network's gateway, which is the adapter ([Port.gateways]); then the address the adapter answered on
 *    last ([Port.lastAddress]), when it is another;
 * 4. the box's mDNS advert (`_ocbm._tcp`) whose TXT `id` is this link key's ([OcbwLink.boxId]), browsed afresh every
 *    [Timing.browseFreshMs]: any other adapter on the same network is passed over, and a box with another key never even
 *    matches.
 *
 * Until the deadline [find] is given, or until the caller's [Watch] says the adapter's own address refusing is enough. Android
 * stays behind [Port] ([WifiBoxFinder]), so the order is unit-tested.
 */
class WifiBoxSearch(
    private val port: Port,
    private val timing: Timing = Timing(),
) {
    data class Timing(
        /** The TCP connect to a gateway or the last address, which on one Wi-Fi hop answers in milliseconds or not at all. */
        val lastConnectMs: Int = 2_000,
        /** The TCP connect to an address mDNS resolved. */
        val foundConnectMs: Int = 4_000,
        /** How often the gateways and the last address are tried again while the search lasts. */
        val lastRetryMs: Long = 3_000,
        /** Between tries of the bench address. */
        val overrideRetryMs: Long = 1_000,
        /** The longest one blocking wait for an advert or a network, so a cancelled start stops within it. */
        val pollMs: Long = 500,
        /** How often the mDNS browse starts afresh ([WifiFair.BROWSE_FRESH_MS]). */
        val browseFreshMs: Long = WifiFair.BROWSE_FRESH_MS,
    )

    /**
     * One address the adapter may answer on. [network] is the Android network to bind to (null: the default). [remember]:
     * keep it as the last address once it links (not the bench's, which is only for this process). [own]: the address is
     * the adapter's own (the last one it answered on, an advert carrying this key's id, the gateway of its own network), so a
     * refusal there means the adapter's Wi-Fi door is shut, not that some other device is in the way.
     */
    data class Candidate(
        val host: String,
        val port: Int,
        val how: String,
        val network: android.net.Network? = null,
        val remember: Boolean = true,
        val own: Boolean = false,
    )

    /** How one link attempt ended. */
    sealed interface Attempt {
        data class Linked(
            val transport: RawBulkTransport,
        ) : Attempt

        data class Failed(
            val why: String,
            /** The box answered but proved another key, or refused ours. */
            val keyRefused: Boolean = false,
            /** The connect was refused (ECONNREFUSED): something is at the address, with nothing listening on the port. */
            val refused: Boolean = false,
        ) : Attempt
    }

    /** How a search ended. */
    sealed interface Outcome {
        data class Found(
            val transport: RawBulkTransport,
            val at: Candidate,
        ) : Outcome

        data class NotFound(
            val why: Why,
        ) : Outcome
    }

    enum class Why {
        /** The head unit was on no Wi-Fi network for the whole search. */
        NO_WIFI,

        /** Nothing answered with this link key. */
        NO_ANSWER,

        /** An adapter answered and refused this head unit's key, or proved another. */
        KEY_REFUSED,

        /**
         * The adapter's own address refused the connect: it is there and its Wi-Fi listener is off, which it is for the rest
         * of an adapter start whose first frame came over USB (ECONNREFUSED on 7020, 30 Nov 09:33).
         */
        DOOR_CLOSED,
    }

    interface Port {
        /** The bench address (debug builds only); null otherwise. */
        fun override(): Candidate?

        /** The head unit is on at least one Wi-Fi network. */
        fun onWifi(): Boolean

        /** Wait up to [waitMs] for the head unit to be on a Wi-Fi network; true once it is. Blocking. */
        fun awaitWifi(waitMs: Long): Boolean

        /**
         * On the AP link: the gateway of each Wi-Fi network the head unit is on now that may be the adapter's, bound to that
         * network; empty on the hotspot link, or with no gateway known. Asked again at each round, so a network joined during
         * a search counts.
         */
        fun gateways(): List<Candidate>

        /** Where the adapter answered last, bound to the Wi-Fi network that holds it; null when none is known or none holds it. */
        fun lastAddress(): Candidate?

        /** Start browsing for adverts carrying [boxId]; null when discovery can't start. */
        fun browse(boxId: String): Browse?

        /** TCP connect within [connectMs] and the OCBW handshake with [key]. Blocking. */
        fun link(
            candidate: Candidate,
            key: ByteArray,
            connectMs: Int,
        ): Attempt

        fun log(line: String)
    }

    /** A running mDNS browse; [next] gives each resolved advert carrying the id once. */
    interface Browse : Closeable {
        /** The next advert carrying the id within [waitMs], resolved; null when none came. Blocking. */
        fun next(waitMs: Long): Candidate?
    }

    /** What the caller hears as a search goes. */
    fun interface Watch {
        /** The adapter's own address ([Candidate.own]) refused a connect; true ends the search there ([Why.DOOR_CLOSED]). */
        fun refused(at: Candidate): Boolean
    }

    /** Search until [deadlineMs] (on [now]'s clock). Cancellable between steps; each blocking step is bounded. */
    suspend fun find(
        key: ByteArray,
        deadlineMs: Long,
        now: () -> Long,
        watch: Watch = NO_WATCH,
    ): Outcome {
        val look = Look(key, now, watch)
        port.override()?.let { return untilDeadline(look, it, deadlineMs) }
        if (!awaitWifi(deadlineMs, now)) return Outcome.NotFound(Why.NO_WIFI)
        val browse = FreshBrowse(OcbwLink.boxId(key), now)
        try {
            while (!look.stopped) {
                currentCoroutineContext().ensureActive()
                look.direct()?.let { return it }
                val left = deadlineMs - now()
                if (left <= 0 || look.stopped) break
                look.advert(browse.current(), minOf(left, timing.pollMs))?.let { return it }
            }
        } finally {
            browse.close()
        }
        return look.notFound()
    }

    /** No Wi-Fi network: wait for one until [deadlineMs]. Nothing to try meanwhile, and nothing missed. True once on one. */
    private suspend fun awaitWifi(
        deadlineMs: Long,
        now: () -> Long,
    ): Boolean {
        while (!port.onWifi()) {
            currentCoroutineContext().ensureActive()
            val left = deadlineMs - now()
            if (left <= 0) return false
            port.awaitWifi(minOf(left, timing.pollMs))
        }
        return true
    }

    /** The mDNS browse for [boxId], started afresh every [Timing.browseFreshMs] ([current]). */
    private inner class FreshBrowse(
        private val boxId: String,
        private val now: () -> Long,
    ) : Closeable {
        private var browse: Browse? = port.browse(boxId)
        private var startedAt = now()

        fun current(): Browse? {
            if (now() - startedAt >= timing.browseFreshMs) {
                close()
                browse = port.browse(boxId)
                startedAt = now()
            }
            return browse
        }

        override fun close() {
            browse?.let { runCatching { it.close() } }
            browse = null
        }
    }

    /** The bench address [at] alone, again every [Timing.overrideRetryMs] until the deadline. */
    private suspend fun untilDeadline(
        look: Look,
        at: Candidate,
        deadlineMs: Long,
    ): Outcome {
        port.log("[WIFI] the bench address ${at.host}:${at.port} stands in for mDNS")
        while (true) {
            currentCoroutineContext().ensureActive()
            look.attempt(at, timing.foundConnectMs)?.let { return it }
            val left = deadlineMs - look.now()
            if (left <= 0 || look.stopped) return look.notFound()
            delay(minOf(left, timing.overrideRetryMs))
        }
    }

    /** One search: when the addresses tried directly last were, whether a box refused the key, and the adapter's refusals. */
    private inner class Look(
        private val key: ByteArray,
        val now: () -> Long,
        private val watch: Watch,
    ) {
        private var refused = false
        private var doorClosed = false
        private var directAt: Long? = null

        /** The caller's [Watch] said the adapter's refusals are enough. */
        var stopped = false
            private set

        /**
         * The gateways, then the last address when it is another, each once, when they are due again; found when one
         * linked. Both asked of [port] again each round: the head unit may join the adapter's Wi-Fi during the search.
         */
        fun direct(): Outcome.Found? {
            val before = directAt
            if (before != null && now() - before < timing.lastRetryMs) return null
            directAt = now()
            val gateways = port.gateways()
            val last = port.lastAddress()?.takeIf { l -> gateways.none { it.host == l.host && it.port == l.port } }
            for (at in gateways + listOfNotNull(last)) {
                attempt(at, timing.lastConnectMs)?.let { return it }
                if (stopped) return null
            }
            return null
        }

        /** The next advert carrying the id within [waitMs], tried; found when it linked. */
        suspend fun advert(
            browse: Browse?,
            waitMs: Long,
        ): Outcome.Found? {
            if (browse == null) {
                delay(waitMs)
                return null
            }
            return browse.next(waitMs)?.let { attempt(it, timing.foundConnectMs) }
        }

        fun attempt(
            at: Candidate,
            connectMs: Int,
        ): Outcome.Found? =
            when (val a = port.link(at, key, connectMs)) {
                is Attempt.Linked -> Outcome.Found(a.transport, at)
                is Attempt.Failed -> {
                    refused = refused || a.keyRefused
                    if (a.refused && at.own) {
                        doorClosed = true
                        stopped = stopped || watch.refused(at)
                    }
                    null
                }
            }

        fun notFound(): Outcome =
            Outcome.NotFound(
                when {
                    refused -> Why.KEY_REFUSED
                    doorClosed -> Why.DOOR_CLOSED
                    else -> Why.NO_ANSWER
                },
            )
    }

    companion object {
        /** A caller that lets every search run to its deadline. */
        val NO_WATCH = Watch { false }

        /** Whether an advert's TXT record names [boxId] (`id=`, 16 hex digits, either case). */
        fun isOurs(
            attributes: Map<String, ByteArray?>,
            boxId: String,
        ): Boolean {
            val id = attributes["id"] ?: return false
            return String(id, Charsets.US_ASCII).trim().equals(boxId, ignoreCase = true)
        }

        /**
         * Whether a connect failure is a refusal (ECONNREFUSED: the address answered, nothing listens on the port), as
         * Android's message says it ("isConnected failed: ECONNREFUSED (Connection refused)") or the JVM's
         * ("Connection refused"). A timeout, no route or an abort is not.
         */
        fun isRefusal(e: Throwable): Boolean {
            if (e !is java.net.ConnectException) return false
            val m = e.message.orEmpty()
            return m.contains("ECONNREFUSED") || m.contains("Connection refused", ignoreCase = true)
        }
    }
}
