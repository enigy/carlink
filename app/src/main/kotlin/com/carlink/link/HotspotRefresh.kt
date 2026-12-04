package com.carlink.link

import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Status
import kotlinx.coroutines.delay

/**
 * Refresh in the hotspot picker, the one control for the adapter's scan (the owner, 1 Dec, after a drive where every scan
 * answered BUSY and seven Refreshes in 45 s never listed: "I would rather supersede the existing connection and interrupt
 * CarPlay than cause confusion to the user on why it's busy. Can we just make the Refresh button override the 'busy'
 * adapter?"). [refresh] asks FRESH; where that FRESH, or the list's last answer, is busy (BUSY_AP, or plain BUSY), FORCE
 * at once, with no tap of its own. In the BUSY_AP state FORCE takes CarPlay's Wi-Fi down for the scan and brings it back,
 * so a phone in CarPlay restarts (about 20 s) and with none nothing is interrupted; anywhere else it is FRESH. A FORCE
 * answered plain BUSY is asked again about once a second ([Timing.paceMs]) for [Timing.boundMs]: plain BUSY to a FORCE is
 * a transient on the adapter. Past the bound, and where the adapter refuses the forced scan outright, [Reply.StillBusy]:
 * BUSY_AP to a FORCE (6993910 answers it so in one state), or FAILED before any SCANNING, as an adapter with
 * CAP_WIFI_SCAN but no FORCE answers a kind it doesn't know (enigy/ocbm 5837d86: status 2 at once, no list). Never during
 * a phone call: [refresh]'s callActive is asked before each FORCE, and [AdapterScan] asks CarlinkManager again as it sends
 * one (a call, or the vehicle not known to be parked). Never as the list opens: only the driver's Refresh comes here.
 * Plain Kotlin, so every rule is tested; [log] gets one line where the forced scan never ran or a call held it back, never
 * a name.
 */
class HotspotRefresh(
    private val source: HotspotNetworks.Source,
    private val timing: Timing = Timing(),
    private val log: (String) -> Unit = {},
) {
    data class Timing(
        /** From one FORCE's sending to the next while the adapter answers plain BUSY: about once a second. */
        val paceMs: Long = 1_000,
        /**
         * From the first FORCE, how long plain BUSY is asked through: 30 s, the longest of the adapter's short busy spells as
         * measured after its fix (enigy/ocbm 8a8c92d: the wlan lock held about 25 s at the longest, a keeper restart up to
         * 30 s and usually 2 to 4 s, hostapd a few seconds to start), so the owner's line is left for an adapter really stuck. A
         * FORCE takes a second or more to answer (SCANNING at once, its outcome asked a second later), so about 24 are sent
         * at the truck's 1.3 s an answer; never more than [maxForces], 30.
         */
        val boundMs: Long = 30_000,
        /** The monotonic clock, ms; a fake in tests. */
        val clockMs: () -> Long = { System.nanoTime() / NANOS_PER_MS },
    ) {
        /** The most FORCEs one Refresh sends: one a [paceMs] over [boundMs]. */
        val maxForces: Int get() = (boundMs / paceMs).toInt().coerceAtLeast(1)
    }

    /**
     * What one Refresh comes to: FRESH first, or ([forceNow]: the list's last answer was busy) FORCE at once. [onScanning]
     * as the adapter scans; [onForcing] once, as the first FORCE goes (the list says the forced scan runs from then);
     * [callActive] asked before each FORCE. A FORCE held back for a call ends it with the adapter's last word: the FRESH's
     * or a FORCE's busy answer, or [Reply.Withheld] where this Refresh had none (the list keeps the one it shows).
     */
    suspend fun refresh(
        forceNow: Boolean,
        callActive: () -> Boolean,
        onScanning: () -> Unit,
        onForcing: () -> Unit,
    ): Reply {
        val fresh = if (forceNow) null else source.scan(onScanning)
        if (fresh != null && !fresh.busy) return fresh
        return forced(fresh, callActive, onScanning, onForcing).also { if (it is Reply.StillBusy) log(HotspotNetworks.stillBusyLine(it)) }
    }

    /** FORCE, and again about once a second while the adapter answers plain BUSY, within the bound; [busy]: the FRESH's answer. */
    private suspend fun forced(
        busy: Reply?,
        callActive: () -> Boolean,
        onScanning: () -> Unit,
        onForcing: () -> Unit,
    ): Reply {
        var latest = busy
        var asked = 0
        val start = timing.clockMs()
        while (true) {
            if (callActive()) {
                log(CALL_LINE)
                return latest ?: Reply.Withheld(CALL)
            }
            if (asked == 0) onForcing()
            asked++
            val sent = timing.clockMs()
            var scanned = false
            val r =
                source.force {
                    scanned = true
                    onScanning()
                }
            ends(r, scanned, latest, asked)?.let { return it }
            latest = r
            val next = maxOf(timing.clockMs(), sent + timing.paceMs)
            if (asked >= timing.maxForces || next - start >= timing.boundMs) {
                return Reply.StillBusy("the adapter answered busy to each of $asked forced asks over ${(timing.clockMs() - start) / MS_PER_S} s")
            }
            delay(next - timing.clockMs())
        }
    }

    /**
     * What FORCE's answer [r] ends this Refresh in; null for plain BUSY, asked again while the bound allows. [scanned]: the
     * adapter said SCANNING to it first; [latest]: the adapter's last busy word, kept where Carlink withheld the FORCE.
     */
    private fun ends(
        r: Reply,
        scanned: Boolean,
        latest: Reply?,
        asked: Int,
    ): Reply? =
        when {
            r is Reply.Withheld -> latest ?: r
            r !is Reply.Answer -> r
            r.status == Status.BUSY -> null
            r.status == Status.BUSY_AP -> Reply.StillBusy("the adapter answered forced ask $asked busy with CarPlay's Wi-Fi: it forces no scan there")
            r.status == Status.FAILED && !scanned -> Reply.StillBusy("the adapter refused forced ask $asked at once: its firmware forces no scan")
            else -> r
        }

    private companion object {
        const val NANOS_PER_MS = 1_000_000L
        const val MS_PER_S = 1_000L

        /** Why a FORCE wasn't sent, as [AdapterScan]'s withheld one says it. */
        const val CALL = "a phone call is on"
        const val CALL_LINE = "[WIFI] Hotspot picker: a phone call is on, so no forced scan"
    }
}
