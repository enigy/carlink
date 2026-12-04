package com.carlink.link

import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.Status
import com.carlink.ocbm.WifiScan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Refresh's scan in the hotspot picker ([HotspotRefresh]; the owner, 1 Dec: "Can we just make the Refresh button override
 * the 'busy' adapter?"): a FRESH that meets BUSY_AP or plain BUSY forces the scan at once, no tap of its own; with the
 * list's last answer busy, FORCE at once with no FRESH first; plain BUSY to a FORCE asked again about once a second until
 * the bound, then still busy, never an endless busy; an adapter that refuses FORCE outright (BUSY_AP to it, or FAILED at
 * once, as firmware without FORCE answers it on the wire) still busy at once, one FORCE and no loop; a call holds every FORCE
 * back and keeps the adapter's word; whatever else a FORCE answers is the outcome. The adapter is a fake that answers in
 * turn, each answer moving a fake clock on by the adapter's own time to answer (SCANNING at once, the outcome a LAST a
 * second later), so the bound is exact and no test waits for it.
 */
class HotspotRefreshTest {
    private val lines = mutableListOf<String>()

    /** The fake clock, ms, and the adapter's time to answer each ask: about 1.3 s, as on the truck of 1 Dec. */
    private var now = 0L
    private var answerMs = 1_300L
    private var callActive = false

    private val busy = Reply.Answer(Status.BUSY, emptyList(), null)
    private val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)
    private val listed = Reply.Answer(Status.OK, listOf(Seen(Name.Text("Test Hotspot"), setOf(HotspotNetworks.Band.GHZ_2_4), -50)), 2)

    /**
     * The adapter: FRESH answers [fresh]; each FORCE the next of [forces] (the last again once they run out), after it has
     * said SCANNING ([scansFirst]: false for an adapter that refuses FORCE at once). The kinds asked, in order, and the fake
     * clock at each FORCE.
     */
    private inner class Adapter(
        private val fresh: Reply = busy,
        private val forces: List<Reply> = listOf(listed),
        private val scansFirst: Boolean = true,
    ) : HotspotNetworks.Source {
        val asked = mutableListOf<String>()
        val forcedAt = mutableListOf<Long>()

        override suspend fun last(onScanning: () -> Unit): Reply = error("Refresh never asks LAST")

        override suspend fun scan(onScanning: () -> Unit): Reply {
            asked += "FRESH"
            onScanning()
            now += answerMs
            return fresh
        }

        override suspend fun force(onScanning: () -> Unit): Reply {
            asked += "FORCE"
            forcedAt += now
            if (scansFirst) onScanning()
            now += answerMs
            return forces[minOf(forcedAt.size - 1, forces.size - 1)]
        }
    }

    /** One Refresh over [adapter]: its reply, and how often the list was told the adapter scans and that the forced scan goes. */
    private class Outcome(
        val reply: Reply,
        val scanning: Int,
        val forcing: Int,
    )

    private fun refresh(
        adapter: HotspotNetworks.Source,
        forceNow: Boolean = false,
        timing: HotspotRefresh.Timing = HotspotRefresh.Timing(clockMs = { now }),
    ): Outcome =
        runBlocking {
            var scanning = 0
            var forcing = 0
            val r = HotspotRefresh(adapter, timing) { lines += it }.refresh(forceNow, { callActive }, { scanning++ }) { forcing++ }
            Outcome(r, scanning, forcing)
        }

    @Test
    fun `a FRESH answered BUSY_AP, or plain BUSY, is forced at once with no tap of its own, and the forced scan's list is the outcome`() {
        for (word in listOf(busyAp, busy)) {
            val adapter = Adapter(fresh = word, forces = listOf(listed))
            val o = refresh(adapter)
            assertSame(word.status.name, listed, o.reply)
            assertEquals(listOf("FRESH", "FORCE"), adapter.asked)
            assertEquals("the FORCE straight after the FRESH's answer, no wait", listOf(1_300L), adapter.forcedAt)
            assertEquals("the list told once, as the first FORCE goes", 1, o.forcing)
            assertEquals("the FRESH's SCANNING and the FORCE's", 2, o.scanning)
            now = 0L
        }
        assertTrue("no line where the forced scan ran", lines.isEmpty())
    }

    @Test
    fun `a FRESH that isn't busy is the outcome, nothing forced`() {
        val answers =
            listOf(
                listed,
                Reply.Answer(Status.FAILED, emptyList(), null),
                Reply.Answer(Status.NO_RADIO, emptyList(), null),
                Reply.NoAnswer,
                Reply.LinkLost,
                Reply.NoSession,
            )
        for (a in answers) {
            val adapter = Adapter(fresh = a)
            val o = refresh(adapter)
            assertSame(a.toString(), a, o.reply)
            assertEquals(listOf("FRESH"), adapter.asked)
            assertEquals(0, o.forcing)
        }
    }

    @Test
    fun `the list's last answer busy - the FORCE at once, no FRESH first`() {
        val adapter = Adapter(forces = listOf(listed))
        val o = refresh(adapter, forceNow = true)
        assertSame(listed, o.reply)
        assertEquals(listOf("FORCE"), adapter.asked)
        assertEquals(1, o.forcing)
    }

    @Test
    fun `plain BUSY to a FORCE is asked again by itself, each as the last is answered, and the list ends it once the adapter comes free`() {
        val adapter = Adapter(fresh = busyAp, forces = listOf(busy, busy, busy, listed))
        val o = refresh(adapter)
        assertSame(listed, o.reply)
        assertEquals(listOf("FRESH", "FORCE", "FORCE", "FORCE", "FORCE"), adapter.asked)
        // The adapter takes 1.3 s to answer each: the next goes as the last is answered, a second or more apart.
        assertEquals(listOf(1_300L, 2_600L, 3_900L, 5_200L), adapter.forcedAt)
        assertEquals("the list told once that the forced scan goes, not once a FORCE", 1, o.forcing)
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `answered at once, the FORCEs are still about a second apart`() =
        runBlocking {
            // A real clock and a short pace: an adapter that answers BUSY at once is asked again only a pace after the last.
            val sent = mutableListOf<Long>()
            val adapter =
                object : HotspotNetworks.Source {
                    override suspend fun last(onScanning: () -> Unit): Reply = error("not asked")

                    override suspend fun scan(onScanning: () -> Unit): Reply = error("not asked")

                    override suspend fun force(onScanning: () -> Unit): Reply {
                        sent += System.nanoTime() / 1_000_000
                        return if (sent.size < 4) busy else listed
                    }
                }
            val r = HotspotRefresh(adapter, HotspotRefresh.Timing(paceMs = 40, boundMs = 4_000)).refresh(true, { false }, {}) {}
            assertSame(listed, r)
            assertEquals(4, sent.size)
            val gaps = sent.zipWithNext { a, b -> b - a }
            assertTrue("a pace apart at least: $gaps", gaps.all { it >= 39 })
        }

    @Test
    fun `past the bound the adapter is still busy - about 24 FORCEs over 30 s at its own pace, at most 30, then the fallback`() {
        // 30 s: the adapter's longest short busy spells as measured after its fix (enigy/ocbm 8a8c92d), about one a second.
        assertEquals("one a second over 30 s", 30, HotspotRefresh.Timing().maxForces)
        assertEquals(1_000L, HotspotRefresh.Timing().paceMs)
        assertEquals(30_000L, HotspotRefresh.Timing().boundMs)
        val adapter = Adapter(fresh = busy, forces = listOf(busy))
        val o = refresh(adapter, forceNow = true)
        assertEquals(Reply.StillBusy("the adapter answered busy to each of 24 forced asks over 31 s"), o.reply)
        assertEquals("FORCEs at 0 to 29.9 s; the 25th would go at 31.2 s, past the bound", 24, adapter.asked.size)
        assertEquals(1, o.forcing)
        assertEquals(listOf("[WIFI] Hotspot picker: still busy, no forced scan ran: the adapter answered busy to each of 24 forced asks over 31 s"), lines)
        // An adapter that answers each in exactly a second: thirty, the most there are.
        answerMs = 1_000L
        now = 0L
        val second = Adapter(fresh = busy, forces = listOf(busy))
        assertTrue(refresh(second, forceNow = true).reply is Reply.StillBusy)
        assertEquals(30, second.asked.size)
    }

    @Test
    fun `a busy spell of the adapter's within 30 s ends in the list, and the session ending or a FORCE withheld still stops the asks at once`() {
        // The wlan lock held about 25 s: plain BUSY to 19 FORCEs at 1.3 s an answer, the 20th (at 24.7 s) lists.
        val keeper = Adapter(fresh = busy, forces = List(19) { busy } + listed)
        assertSame(listed, refresh(keeper, forceNow = true).reply)
        assertEquals(20, keeper.asked.size)
        // What stopped them inside the old bound still does inside the new one: the session gone, lost, or Carlink
        // withholding a FORCE (leaving park, a call), the adapter's last busy word kept for that one.
        for (end in listOf(Reply.NoSession, Reply.LinkLost)) {
            now = 0L
            val adapter = Adapter(fresh = busyAp, forces = listOf(busy, busy, end))
            assertSame(end.toString(), end, refresh(adapter).reply)
            assertEquals(listOf("FRESH", "FORCE", "FORCE", "FORCE"), adapter.asked)
        }
        now = 0L
        val withheld = Adapter(fresh = busyAp, forces = listOf(busy, busy, Reply.Withheld("the vehicle isn't known to be parked")))
        assertSame(busy, refresh(withheld).reply)
        assertEquals(3, withheld.forcedAt.size)
        assertTrue(lines.isEmpty())
    }

    @Test
    fun `the field's sequence - seven BUSY answers, then a list or the fallback, never an endless busy`() {
        // 1 Dec, the truck: after removing the Wi-Fi link every scan answered plain BUSY; seven Refreshes in 45 s listed nothing.
        val freed = Adapter(fresh = busy, forces = List(7) { busy } + listed)
        assertSame("the adapter comes free at the 8th FORCE, inside the bound", listed, refresh(freed).reply)
        assertEquals(listOf("FRESH") + List(8) { "FORCE" }, freed.asked)
        now = 0L
        val stuck = Adapter(fresh = busy, forces = listOf(busy))
        assertTrue("one Refresh, and the fallback: never an endless busy", refresh(stuck).reply is Reply.StillBusy)
        assertEquals(listOf("FRESH") + List(24) { "FORCE" }, stuck.asked)
    }

    @Test
    fun `an adapter that answers a FORCE BUSY_AP refuses it - still busy at once, one FORCE, no loop`() {
        // 6993910 answers so in one state: FORCE asked again would only be refused again.
        val adapter = Adapter(fresh = busyAp, forces = listOf(busyAp))
        val o = refresh(adapter)
        assertEquals(Reply.StillBusy("the adapter answered forced ask 1 busy with CarPlay's Wi-Fi: it forces no scan there"), o.reply)
        assertEquals(listOf("FRESH", "FORCE"), adapter.asked)
        assertEquals(1, lines.size)
    }

    @Test
    fun `firmware without FORCE answers it FAILED at once, on the wire - still busy at once, one FORCE, and FAILED after SCANNING is the scan's own`() {
        // An adapter with CAP_WIFI_SCAN but no FORCE (enigy/ocbm 5837d86): a kind it doesn't know is a malformed request,
        // answered status 2 at once with no list; plain BUSY to a FRESH where its CarPlay Wi-Fi holds the radio.
        val session =
            object : AdapterScan.Session {
                val asked = mutableListOf<Byte>()
                override val takesScan = true

                override fun wifiScan(kind: Byte): ByteArray {
                    asked += kind
                    return when (kind) {
                        WifiScan.KIND_FRESH -> hex("82 0f 01 ff ff 00")
                        else -> hex("82 0f 02 ff ff 00")
                    }
                }
            }
        val scan = AdapterScan({ session }, { lines += it }, { null }, AdapterScan.Timing(pollMs = 1, giveUpMs = 300, forceGiveUpMs = 300))
        val o = refresh(scan, timing = HotspotRefresh.Timing())
        assertEquals(Reply.StillBusy("the adapter refused forced ask 1 at once: its firmware forces no scan"), o.reply)
        assertEquals(listOf(WifiScan.KIND_FRESH, WifiScan.KIND_FORCE), session.asked)
        assertEquals("[WIFI] the adapter's networks, a forced scan: failed", lines[1])
        // The forced scan that ran and failed: the list's "didn't finish", Refresh again the driver's.
        val ran = Adapter(fresh = busyAp, forces = listOf(Reply.Answer(Status.FAILED, emptyList(), null)))
        assertEquals(Status.FAILED, (refresh(ran).reply as Reply.Answer).status)
        val refusedAtOnce = Adapter(fresh = busyAp, forces = listOf(Reply.Answer(Status.FAILED, emptyList(), null)), scansFirst = false)
        assertTrue(refresh(refusedAtOnce).reply is Reply.StillBusy)
    }

    @Test
    fun `a call holds every FORCE back - nothing forced, the adapter's busy word kept, and one that starts between FORCEs stops them`() {
        callActive = true
        val inCall = Adapter(fresh = busyAp)
        val o = refresh(inCall)
        assertSame("the FRESH's word stands", busyAp, o.reply)
        assertEquals("a FRESH still goes during a call, as before; no FORCE", listOf("FRESH"), inCall.asked)
        assertEquals(0, o.forcing)
        val direct = Adapter()
        assertEquals("none of this Refresh's own: withheld, the list keeps its word", Reply.Withheld("a phone call is on"), refresh(direct, forceNow = true).reply)
        assertTrue(direct.asked.isEmpty())
        assertEquals(List(2) { "[WIFI] Hotspot picker: a phone call is on, so no forced scan" }, lines)
        // A call that starts after the second FORCE's BUSY: no third.
        callActive = false
        var forces = 0
        val starts =
            object : HotspotNetworks.Source by Adapter(forces = listOf(busy)) {
                override suspend fun force(onScanning: () -> Unit): Reply {
                    now += answerMs
                    if (++forces == 2) callActive = true
                    return busy
                }
            }
        assertSame(busy, refresh(starts, forceNow = true).reply)
        assertEquals(2, forces)
    }

    @Test
    fun `a FORCE CarlinkManager withholds keeps the adapter's word, and a lost session or no answer is the outcome, nothing asked again`() {
        val parked = Reply.Withheld("the vehicle isn't known to be parked")
        assertSame(busyAp, refresh(Adapter(fresh = busyAp, forces = listOf(parked))).reply)
        assertSame(parked, refresh(Adapter(forces = listOf(parked)), forceNow = true).reply)
        for (r in listOf(Reply.LinkLost, Reply.NoAnswer, Reply.NoSession, Reply.NotSupported, Reply.Answer(Status.NO_RADIO, emptyList(), null))) {
            val adapter = Adapter(fresh = busyAp, forces = listOf(r))
            assertSame(r.toString(), r, refresh(adapter).reply)
            assertEquals(listOf("FRESH", "FORCE"), adapter.asked)
        }
        assertTrue(lines.isEmpty())
    }

    /** Bytes from hex pairs, as the protocol doc writes them. */
    private fun hex(s: String): ByteArray {
        val pairs = s.split(' ').filter { it.isNotEmpty() }
        return ByteArray(pairs.size) { pairs[it].toInt(16).toByte() }
    }
}
