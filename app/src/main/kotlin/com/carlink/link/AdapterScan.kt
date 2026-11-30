package com.carlink.link

import com.carlink.link.HotspotNetworks.Reply
import com.carlink.ocbm.WifiScan
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The hotspot picker's networks as the adapter's own station hears them (the owner, 30 Nov: "why not scan using the Adapter
 * itself? We don't need to ask for any additional permissions and we have more control over it"): MGMT_WIFI_SCAN
 * ([WifiScan]; enigy/ocbm fa3ac75) over whatever session Carlink has with the adapter, USB or Wi-Fi, as [WifiLinkSetup]
 * sends the link. [last] asks LAST, which never scans; [scan] asks FRESH, which the adapter answers at once and runs on its
 * one radio, so CarPlay may pause meanwhile: only the driver's Refresh asks it. While the adapter says SCANNING, LAST is
 * asked about once a second until the outcome. A session that ends meanwhile, as a Wi-Fi link riding that radio may, is
 * [Reply.LinkLost]. Nothing is sent to firmware without [com.carlink.ocbm.Ocbm.CAP_WIFI_SCAN] ([Reply.NotSupported]): it
 * answers nothing to the verb. The log says statuses and counts, never a name ([HotspotNetworks.replyLine]).
 */
class AdapterScan(
    /** The live session with the adapter, or null with none. */
    private val session: () -> Session?,
    private val log: (String) -> Unit,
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
    )

    override suspend fun last(onScanning: () -> Unit): Reply = follow(ask(WifiScan.KIND_LAST), onScanning, "its last look")

    override suspend fun scan(onScanning: () -> Unit): Reply = follow(ask(WifiScan.KIND_FRESH), onScanning, "a full scan")

    /** One MGMT_WIFI_SCAN of [kind] over the session there is now, read ([HotspotNetworks.replyOf]); off the main thread. */
    private suspend fun ask(kind: Byte): Reply =
        withContext(Dispatchers.IO) {
            val s = session() ?: return@withContext Reply.NoSession
            if (!s.takesScan) return@withContext Reply.NotSupported
            s.wifiScan(kind)?.let(WifiScan::answer)?.let(HotspotNetworks::replyOf) ?: Reply.NoAnswer
        }

    /** [first], or while it says the adapter scans ([onScanning] then), the scan's outcome; both logged. */
    private suspend fun follow(
        first: Reply,
        onScanning: () -> Unit,
        asked: String,
    ): Reply {
        log(HotspotNetworks.replyLine(asked, first))
        if (!first.scanning) return first
        onScanning()
        val outcome = outcome()
        log(HotspotNetworks.replyLine("the scan's outcome", outcome))
        return outcome
    }

    /**
     * LAST about once a second while the adapter says SCANNING: its outcome; [Reply.LinkLost] when the session ends (or stops
     * answering and is gone); a failed scan when it still runs after [Timing.giveUpMs]. Cancelled, it stops at once.
     */
    private suspend fun outcome(): Reply {
        val start = System.nanoTime()
        while ((System.nanoTime() - start) / NANOS_PER_MS < timing.giveUpMs) {
            delay(timing.pollMs)
            val r = ask(WifiScan.KIND_LAST)
            if (r == Reply.NoSession || (r == Reply.NoAnswer && session() == null)) return Reply.LinkLost
            if (!r.scanning) return r
        }
        return Reply.Answer(HotspotNetworks.Status.FAILED, emptyList(), null)
    }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
    }
}
