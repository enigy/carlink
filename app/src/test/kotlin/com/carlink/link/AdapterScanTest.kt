package com.carlink.link

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's source, the adapter's own station ([AdapterScan]): nothing asked with no session; firmware without
 * the message never sent it; its last look at open and a full scan only when asked; no answer a failure; and the log in
 * counts, never a name. The session is a fake: the message's bytes are the protocol doc's to set.
 */
class AdapterScanTest {
    private val lines = mutableListOf<String>()

    /** A session whose adapter answers [answer], or none, and which keeps what it was asked. */
    private class FakeSession(
        override val takesScan: Boolean,
        private val answer: Reply?,
    ) : AdapterScan.Session {
        val asked = mutableListOf<Boolean>()

        override fun networks(full: Boolean): Reply? {
            asked += full
            return answer
        }
    }

    private fun scanOver(session: FakeSession?) = AdapterScan({ session }) { lines += it }

    @Test
    fun `with no session nothing is asked, and the list says to connect`() {
        val scan = scanOver(null)
        assertSame(Reply.NoSession, scan.last())
        assertSame(Reply.NoSession, scan.scan())
    }

    @Test
    fun `firmware without the message is never sent it - not supported, from the session's word alone`() {
        val session = FakeSession(takesScan = false, answer = Reply.Busy)
        val scan = scanOver(session)
        assertSame(Reply.NotSupported, scan.last())
        assertSame(Reply.NotSupported, scan.scan())
        assertTrue("nothing sent", session.asked.isEmpty())
        assertEquals("[WIFI] the adapter's networks, its last look: its firmware doesn't list networks", lines.first())
    }

    @Test
    fun `the last look when the list opens, a full scan only when asked, and no answer is a failure`() {
        val heard = Reply.Networks(listOf(Seen(Name.Text(PHONE), Band.GHZ_5, -50)), ageSeconds = 90)
        val session = FakeSession(takesScan = true, answer = heard)
        val scan = scanOver(session)
        assertSame(heard, scan.last())
        assertEquals("its last look: no radio taken off CarPlay's channel", listOf(false), session.asked)
        assertSame(heard, scan.scan())
        assertEquals(listOf(false, true), session.asked)
        assertSame(Reply.Failed, scanOver(FakeSession(takesScan = true, answer = null)).scan())
        assertSame(Reply.Busy, scanOver(FakeSession(takesScan = true, answer = Reply.Busy)).scan())
    }

    @Test
    fun `the log says counts and outcomes, never a name`() {
        val heard = Reply.Networks(listOf(Seen(Name.Text(PHONE), Band.GHZ_5, -50), Seen(Name.Text(CAR), Band.GHZ_2_4, -70)))
        scanOver(FakeSession(takesScan = true, answer = heard)).scan()
        scanOver(FakeSession(takesScan = true, answer = null)).last()
        assertEquals(
            listOf(
                "[WIFI] the adapter's networks, a full scan: 2 heard",
                "[WIFI] the adapter's networks, its last look: no answer Carlink could read",
            ),
            lines,
        )
        assertFalse(lines.any { it.contains("Test") })
    }

    private companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
    }
}
