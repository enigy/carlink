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
 * and nothing sent to firmware without CAP_WIFI_SCAN; LAST when the list opens, FRESH only when asked; while the adapter
 * says SCANNING, LAST about once a second until the outcome; a session that ends mid-scan is the link lost, a scan that
 * never ends a failed one; no answer, or one not whole, no answer; and the log in statuses and counts, never a name. The
 * session is a fake fed the protocol doc's bytes (enigy/ocbm fa3ac75); the waits are injected short.
 */
class AdapterScanTest {
    private val lines = mutableListOf<String>()
    private val quick = AdapterScan.Timing(pollMs = 1, giveUpMs = 300)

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

    private fun scanOver(session: () -> AdapterScan.Session?) = AdapterScan(session, { lines += it }, quick)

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
            for ((status, want) in listOf(1 to Status.BUSY, 2 to Status.FAILED, 3 to Status.NO_RADIO)) {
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
    }
}
