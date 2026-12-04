package com.carlink.link

import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Status
import com.carlink.ocbm.WifiScan
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's source, the adapter's own station over MGMT_WIFI_SCAN ([AdapterScan]): nothing asked with no session,
 * and nothing sent to firmware without CAP_WIFI_SCAN; LAST when the list opens, FRESH only when asked, FORCE only for
 * Refresh's scan anyway and never while a call is on or the vehicle isn't known to be parked; while the adapter says SCANNING, LAST about
 * once a second until the outcome, longer for a forced scan; a FORCE within 10 s of the last list answered with it at once;
 * a session that ends mid-scan is the link lost, a scan that never ends a failed one; no answer, or one not whole, no
 * answer; and the log in statuses and counts, never a name. The session is a fake fed the protocol doc's bytes (enigy/ocbm
 * fa3ac75, and fed3d56's BUSY_AP as c55b93d built it); the waits are injected short.
 */
class AdapterScanTest {
    private val lines = mutableListOf<String>()
    private val quick = AdapterScan.Timing(pollMs = 1, giveUpMs = 300, forceGiveUpMs = 300)

    /** Why a forced scan mustn't be sent now, as CarlinkManager says it; null: it may. */
    private var withheld: String? = null

    /** Bytes from hex pairs, as the protocol doc writes them: spaces and line breaks between. */
    private fun hex(s: String): ByteArray {
        val pairs = s.split(' ', '\n').filter { it.isNotEmpty() }
        return ByteArray(pairs.size) { pairs[it].toInt(16).toByte() }
    }

    /** An adapter that answers each ask with the next of [answers] (the last one again when they run out), and keeps the kinds asked. */
    private class FakeSession(
        override val takesScan: Boolean,
        private val answers: List<ByteArray?>,
    ) : AdapterScan.Session {
        val asked = mutableListOf<Byte>()

        override fun wifiScan(kind: Byte): ByteArray? {
            asked += kind
            return answers[minOf(asked.size - 1, answers.size - 1)]
        }
    }

    private fun scanOver(
        timing: AdapterScan.Timing = quick,
        session: () -> AdapterScan.Session?,
    ) = AdapterScan(session, { lines += it }, { withheld }, timing)

    @Test
    fun `with no session nothing is asked, and firmware without the bit is never sent the verb`() =
        runBlocking {
            assertSame(Reply.NoSession, scanOver { null }.last())
            val old = FakeSession(takesScan = false, answers = listOf(hex(EXAMPLE)))
            assertSame(Reply.NotSupported, scanOver { old }.last())
            assertSame(Reply.NotSupported, scanOver { old }.scan())
            assertTrue("it would answer nothing: nothing sent", old.asked.isEmpty())
        }

    @Test
    fun `the list opens on LAST, read whole, with no scan`() =
        runBlocking {
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(EXAMPLE)))
            var scanning = 0
            val r = scanOver { adapter }.last { scanning++ } as Reply.Answer
            assertEquals(Status.OK, r.status)
            assertEquals(2, r.seen.size)
            assertEquals(3, r.ageSeconds)
            assertEquals(listOf(WifiScan.KIND_LAST), adapter.asked)
            assertEquals(0, scanning)
            assertEquals(listOf("[WIFI] the adapter's networks, its last look: ok, 2 heard, 3 s old"), lines)
        }

    @Test
    fun `Refresh's FRESH is answered SCANNING at once, and LAST is asked until the scan's outcome`() =
        runBlocking {
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex(SCANNING), hex(SCANNING), hex(EXAMPLE)))
            var scanning = 0
            val r = scanOver { adapter }.scan { scanning++ } as Reply.Answer
            assertEquals(Status.OK, r.status)
            assertEquals(2, r.seen.size)
            assertEquals("told once that the adapter scans", 1, scanning)
            assertEquals(listOf(WifiScan.KIND_FRESH, WifiScan.KIND_LAST, WifiScan.KIND_LAST, WifiScan.KIND_LAST), adapter.asked)
            assertEquals(
                listOf("[WIFI] the adapter's networks, a full scan: scanning", "[WIFI] the adapter's networks, the scan's outcome: ok, 2 heard, 3 s old"),
                lines,
            )
            // A scan ended under 10 s ago: FRESH is answered with its list, and nothing more is asked.
            val recent = FakeSession(takesScan = true, answers = listOf(hex(EXAMPLE)))
            assertEquals(Status.OK, (scanOver { recent }.scan() as Reply.Answer).status)
            assertEquals(listOf(WifiScan.KIND_FRESH), recent.asked)
        }

    @Test
    fun `the scan's outcome may be busy, failed or no radio, and the list opened mid-scan follows it too`() =
        runBlocking {
            for ((status, want) in listOf(1 to Status.BUSY, 2 to Status.FAILED, 3 to Status.NO_RADIO, 5 to Status.BUSY_AP)) {
                val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex("82 0f 0$status ff ff 00")))
                assertEquals(want, (scanOver { adapter }.scan() as Reply.Answer).status)
            }
            val midScan = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex(EXAMPLE)))
            var scanning = 0
            assertEquals(Status.OK, (scanOver { midScan }.last { scanning++ } as Reply.Answer).status)
            assertEquals(1, scanning)
        }

    @Test
    fun `a session that ends mid-scan is the link lost, not a failure, and a scan that never ends is a failed one`() =
        runBlocking {
            // The scan takes the one radio off the Wi-Fi link's channel: the session goes after the FRESH.
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING)))
            var up = true
            assertSame(Reply.LinkLost, scanOver { adapter.takeIf { up } }.scan { up = false })
            // Still a session, but its ask unanswered and then none: lost too.
            val silent = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), null))
            var calls = 0
            assertSame(Reply.LinkLost, scanOver { silent.takeIf { ++calls < 3 } }.scan())
            // The session stays and answers nothing readable: no answer; and SCANNING past the limit: failed.
            val mute = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), null))
            assertSame(Reply.NoAnswer, scanOver { mute }.scan())
            val forever = FakeSession(takesScan = true, answers = listOf(hex(SCANNING)))
            val stuck = scanOver { forever }.scan() as Reply.Answer
            assertEquals(Status.FAILED, stuck.status)
            assertFalse(stuck.hasList)
            assertTrue("asked again and again until the limit", forever.asked.size > 3)
        }

    @Test
    fun `busy with CarPlay's Wi-Fi comes to FRESH at once or through LAST, and is logged as such`() =
        runBlocking {
            val atOnce = FakeSession(takesScan = true, answers = listOf(hex(BUSY_AP)))
            assertEquals(Status.BUSY_AP, (scanOver { atOnce }.scan() as Reply.Answer).status)
            assertEquals("nothing more asked", listOf(WifiScan.KIND_FRESH), atOnce.asked)
            val later = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex(BUSY_AP)))
            assertEquals(Status.BUSY_AP, (scanOver { later }.scan() as Reply.Answer).status)
            assertEquals(listOf(WifiScan.KIND_FRESH, WifiScan.KIND_LAST), later.asked)
            val opened = FakeSession(takesScan = true, answers = listOf(hex(BUSY_AP)))
            assertEquals(Status.BUSY_AP, (scanOver { opened }.last() as Reply.Answer).status)
            assertEquals(
                listOf(
                    "[WIFI] the adapter's networks, a full scan: $BUSY_AP_WORDS",
                    "[WIFI] the adapter's networks, a full scan: scanning",
                    "[WIFI] the adapter's networks, the scan's outcome: $BUSY_AP_WORDS",
                    "[WIFI] the adapter's networks, its last look: $BUSY_AP_WORDS",
                ),
                lines,
            )
        }

    @Test
    fun `Refresh's FORCE is answered SCANNING at once, LAST is asked until its outcome, and the log says it was forced`() =
        runBlocking {
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex(SCANNING), hex(EXAMPLE)))
            var scanning = 0
            val r = scanOver { adapter }.force { scanning++ } as Reply.Answer
            assertEquals(Status.OK, r.status)
            assertEquals(2, r.seen.size)
            assertEquals("told once that the adapter scans", 1, scanning)
            assertEquals(listOf(WifiScan.KIND_FORCE, WifiScan.KIND_LAST, WifiScan.KIND_LAST), adapter.asked)
            assertEquals(
                listOf(
                    "[WIFI] the adapter's networks, a forced scan: scanning",
                    "[WIFI] the adapter's networks, the forced scan's outcome: ok, 2 heard, 3 s old",
                ),
                lines,
            )
            // Where FORCE meets the adapter elsewhere than BUSY_AP it is FRESH: whatever it answers is taken as FRESH's would be.
            val busy = FakeSession(takesScan = true, answers = listOf(hex("82 0f 01 ff ff 00")))
            assertEquals(Status.BUSY, (scanOver { busy }.force() as Reply.Answer).status)
            assertEquals(listOf(WifiScan.KIND_FORCE), busy.asked)
            // During a call or Siri the adapter ends a FORCE in BUSY, nothing restarted (c55b93d): its outcome, as any.
            val inCall = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex("82 0f 01 ff ff 00")))
            assertEquals(Status.BUSY, (scanOver { inCall }.force() as Reply.Answer).status)
            assertEquals(listOf(WifiScan.KIND_FORCE, WifiScan.KIND_LAST), inCall.asked)
        }

    @Test
    fun `a FORCE within 10 s of the last scan's list is answered with that list at once, nothing restarted and nothing more asked`() =
        runBlocking {
            // As built (enigy/ocbm c55b93d): FORCE takes FRESH's reuse, so a second forced Refresh restarts nothing.
            val recent = FakeSession(takesScan = true, answers = listOf(hex(EXAMPLE)))
            var scanning = 0
            val r = scanOver { recent }.force { scanning++ } as Reply.Answer
            assertEquals(Status.OK, r.status)
            assertEquals(2, r.seen.size)
            assertEquals(0, scanning)
            assertEquals(listOf(WifiScan.KIND_FORCE), recent.asked)
            assertEquals(listOf("[WIFI] the adapter's networks, a forced scan: ok, 2 heard, 3 s old"), lines)
        }

    @Test
    fun `a forced scan is waited for longer than a FRESH, CarPlay's network going down and up around it`() =
        runBlocking {
            // Still scanning for 20 asks after the first (at least 100 ms of polls), then the list.
            val slow = { FakeSession(takesScan = true, answers = List(21) { hex(SCANNING) } + listOf(hex(EXAMPLE))) }
            val timing = AdapterScan.Timing(pollMs = 5, giveUpMs = 40, forceGiveUpMs = 10_000)
            val fresh = slow()
            val gaveUp = scanOver(timing) { fresh }.scan() as Reply.Answer
            assertEquals("a FRESH past its 45 s (here 40 ms) is failed", Status.FAILED, gaveUp.status)
            val forced = slow()
            val outcome = scanOver(timing) { forced }.force() as Reply.Answer
            assertEquals("a forced scan's 60 s (here 10 s) outlasts it", Status.OK, outcome.status)
            assertEquals(22, forced.asked.size)
            assertEquals("the default: 60 s, the protocol doc giving no figure", 60_000L, AdapterScan.Timing().forceGiveUpMs)
            assertEquals(45_000L, AdapterScan.Timing().giveUpMs)
        }

    @Test
    fun `no FORCE while a call is on or the vehicle isn't known to be parked - nothing sent, the reason asked as it is sent`() =
        runBlocking {
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING), hex(EXAMPLE)))
            val scan = scanOver { adapter }
            for (why in listOf("a phone call is on", "the vehicle isn't known to be parked")) {
                withheld = why
                var scanning = 0
                assertEquals(Reply.Withheld(why), scan.force { scanning++ })
                assertEquals(0, scanning)
            }
            assertTrue("nothing sent", adapter.asked.isEmpty())
            assertEquals(
                listOf(
                    "[WIFI] the adapter's networks, a forced scan: not sent, a phone call is on",
                    "[WIFI] the adapter's networks, a forced scan: not sent, the vehicle isn't known to be parked",
                ),
                lines,
            )
            // The call over and parked: the same source sends it.
            withheld = null
            assertEquals(Status.OK, (scan.force() as Reply.Answer).status)
            assertEquals(WifiScan.KIND_FORCE, adapter.asked.first())
            // LAST and FRESH never ask: they leave CarPlay running.
            withheld = "a phone call is on"
            val other = FakeSession(takesScan = true, answers = listOf(hex(EXAMPLE)))
            assertEquals(Status.OK, (scanOver { other }.scan() as Reply.Answer).status)
            assertEquals(Status.OK, (scanOver { other }.last() as Reply.Answer).status)
        }

    @Test
    fun `a session the forced scan drops is the link lost, as a FRESH's, and no session or old firmware gets nothing`() =
        runBlocking {
            val adapter = FakeSession(takesScan = true, answers = listOf(hex(SCANNING)))
            var up = true
            assertSame(Reply.LinkLost, scanOver { adapter.takeIf { up } }.force { up = false })
            assertSame(Reply.NoSession, scanOver { null }.force())
            val old = FakeSession(takesScan = false, answers = listOf(hex(SCANNING)))
            assertSame(Reply.NotSupported, scanOver { old }.force())
            assertTrue(old.asked.isEmpty())
        }

    @Test
    fun `no answer, or one not whole, is no answer, and no line names a network`() =
        runBlocking {
            val none = FakeSession(takesScan = true, answers = listOf(null))
            val cut = FakeSession(takesScan = true, answers = listOf(hex(EXAMPLE).copyOf(20)))
            val other = FakeSession(takesScan = true, answers = listOf(hex("82 0e 00")))
            assertSame(Reply.NoAnswer, scanOver { none }.last())
            assertSame("cut short", Reply.NoAnswer, scanOver { cut }.last())
            assertSame("another verb's ACK", Reply.NoAnswer, scanOver { other }.last())
            assertTrue(lines.isNotEmpty())
            assertFalse(lines.toString(), lines.any { it.contains("Example") || it.contains("Caf") })
        }

    private companion object {
        /** The protocol doc's example answer (enigy/ocbm fa3ac75): `Example Net` and `43 61 66 e9`, 3 s old. */
        const val EXAMPLE = """82 0f 00 03 00 02
0b 45 78 61 6d 70 6c 65 20 4e 65 74 85 09 d8 01 03
04 43 61 66 e9 3c 14 b9 00 04"""

        /** The doc's second example: a FRESH's scan under way, no list. */
        const val SCANNING = "82 0f 04 ff ff 00"

        /** BUSY_AP, no list: CarPlay's access point holds the radio and no link is stored (the doc's third example, fed3d56). */
        const val BUSY_AP = "82 0f 05 ff ff 00"

        /** The log's words for it. */
        const val BUSY_AP_WORDS = "busy: CarPlay's Wi-Fi holds the radio, no hotspot set up"
    }
}
