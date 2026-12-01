package com.carlink.link

import com.carlink.link.HotspotNetworks.Reply
import com.carlink.ocbm.WifiScan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The hotspot picker's networks as the adapter's own station hears them (the owner, 30 Nov: "why not scan using the Adapter
 * itself? We don't need to ask for any additional permissions and we have more control over it"): MGMT_WIFI_SCAN
 * ([WifiScan]; enigy/ocbm fa3ac75, fed3d56, and c55b93d as built) over whatever session Carlink has with the adapter, USB or
 * Wi-Fi, as [WifiLinkSetup] sends the link. [last] asks LAST, which never scans; [scan] asks FRESH, which the adapter answers
 * at once and runs on its one radio, so CarPlay may pause meanwhile: only the driver's Refresh asks it (and the list's open,
 * once, with no list at all). [force] asks FORCE, only from the driver's Refresh where the adapter said it was busy
 * ([HotspotRefresh], which asks it again while plain BUSY lasts): in the BUSY_AP state it takes CarPlay's Wi-Fi down for the
 * scan, so a phone in CarPlay drops and reconnects (with none, nothing is interrupted), and it is never sent while
 * [forceWithheld] gives a reason (a phone call on, the vehicle not known to be parked), asked as each is sent. An adapter
 * with CAP_WIFI_SCAN but no FORCE (enigy/ocbm 5837d86) answers it FAILED at once, no list. While the adapter says SCANNING,
 * LAST is asked about once a second until the outcome. A session that ends meanwhile, as a Wi-Fi link riding that radio
 * may, is [Reply.LinkLost]. Nothing is sent to firmware without [com.carlink.ocbm.Ocbm.CAP_WIFI_SCAN]
 * ([Reply.NotSupported]): it answers nothing to the verb. The log says statuses and counts, never a name
 * ([HotspotNetworks.replyLine]).
 */
class AdapterScan(
    /** The live session with the adapter, or null with none. */
    private val session: () -> Session?,
    private val log: (String) -> Unit,
    /** Why a forced scan, which restarts a phone's CarPlay, mustn't be sent now: a phone call on, the vehicle not known to be parked; null when it may. */
    private val forceWithheld: () -> String?,
    private val timing: Timing = Timing(),
) : HotspotNetworks.Source {
    /** One live session with the adapter, as the scan needs it. */
    interface Session {
        /** The adapter takes MGMT_WIFI_SCAN (CAP_WIFI_SCAN in its HELLO_ACK). */
        val takesScan: Boolean

        /** MGMT_WIFI_SCAN of [kind]: the adapter's whole MGMT_ACK payload ([WifiScan.answer] reads it), null with no answer. Blocking. */
        fun wifiScan(kind: Byte): ByteArray?
    }

    data class Timing(
        /** Between asks while the adapter's scan runs: about once a second, as the protocol asks. */
        val pollMs: Long = 1_000,
        /** A scan still running after this counts as failed: the protocol's scans end within 40 s of the FRESH. */
        val giveUpMs: Long = 45_000,
        /**
         * The same for a forced scan, which CarPlay's network going down and coming back up again wraps: the protocol doc
         * (enigy/ocbm fed3d56) gives it no limit of its own, FRESH's 40 s covering both there, and the adapter first ends
         * CarPlay's session (its waits add up to about 9 s) before it scans, so 60 s.
         */
        val forceGiveUpMs: Long = 60_000,
    )

    override suspend fun last(onScanning: () -> Unit): Reply = follow(ask(WifiScan.KIND_LAST), onScanning, "its last look")

    override suspend fun scan(onScanning: () -> Unit): Reply = follow(ask(WifiScan.KIND_FRESH), onScanning, "a full scan")

    override suspend fun force(onScanning: () -> Unit): Reply {
        val why = forceWithheld()
        if (why != null) {
            val withheld = Reply.Withheld(why)
            log(HotspotNetworks.replyLine(FORCED, withheld))
            return withheld
        }
        return follow(ask(WifiScan.KIND_FORCE), onScanning, FORCED, forced = true)
    }

    /** One MGMT_WIFI_SCAN of [kind] over the session there is now, read ([HotspotNetworks.replyOf]); off the main thread. */
    private suspend fun ask(kind: Byte): Reply =
        withContext(Dispatchers.IO) {
            val s = session() ?: return@withContext Reply.NoSession
            if (!s.takesScan) return@withContext Reply.NotSupported
            s.wifiScan(kind)?.let(WifiScan::answer)?.let(HotspotNetworks::replyOf) ?: Reply.NoAnswer
        }

    /** [first], or while it says the adapter scans ([onScanning] then), the scan's outcome ([forced]: a forced scan's); both logged. */
    private suspend fun follow(
        first: Reply,
        onScanning: () -> Unit,
        asked: String,
        forced: Boolean = false,
    ): Reply {
        log(HotspotNetworks.replyLine(asked, first))
        if (!first.scanning) return first
        onScanning()
        val outcome = outcome(if (forced) timing.forceGiveUpMs else timing.giveUpMs)
        log(HotspotNetworks.replyLine(if (forced) "the forced scan's outcome" else "the scan's outcome", outcome))
        return outcome
    }

    /**
     * LAST about once a second while the adapter says SCANNING: its outcome; [Reply.LinkLost] when the session ends (or stops
     * answering and is gone); a failed scan when it still runs after [giveUpMs]. Cancelled, it stops at once.
     */
    private suspend fun outcome(giveUpMs: Long): Reply {
        val start = System.nanoTime()
        while ((System.nanoTime() - start) / NANOS_PER_MS < giveUpMs) {
            delay(timing.pollMs)
            val r = ask(WifiScan.KIND_LAST)
            if (r == Reply.NoSession || (r == Reply.NoAnswer && session() == null)) return Reply.LinkLost
            if (!r.scanning) return r
        }
        return Reply.Answer(HotspotNetworks.Status.FAILED, emptyList(), null)
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L

        /** The log's words for what a forced scan asked. */
        const val FORCED = "a forced scan"
    }
}
