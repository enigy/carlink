package com.carlink.link

import com.carlink.ocbm.FakeTransport
import com.carlink.ocbm.OcbwLink
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The Wi-Fi search's order: the bench address alone, then the gateways (the AP link, ADDENDUM 24) and the last address,
 * then the advert carrying this key's id; no Wi-Fi network is a wait for one, and the adapter's own address refusing is
 * its own cause (the owner's 30 Nov drive).
 */
class WifiBoxSearchTest {
    private val key = ByteArray(32) { 0x11 }
    private val boxId = "cbb6a0d2a8710450"

    /**
     * A fake head unit: [answers] are the addresses where a box with this key answers; [adverts] what mDNS gives;
     * [gatewaysAt] the gateways it reports at each round (the last list stands for every later round); [wifiAt] when it joins
     * a Wi-Fi network (on [clock]), with [wifi] false; [shut] the addresses where the connect is refused (ECONNREFUSED).
     */
    @Suppress("LongParameterList") // a fake head unit: one parameter per thing it answers
    private inner class FakePort(
        val wifi: Boolean = true,
        val last: WifiBoxSearch.Candidate? = null,
        val adverts: List<WifiBoxSearch.Candidate> = emptyList(),
        val answers: Set<String> = emptySet(),
        val refusing: Set<String> = emptySet(),
        val bench: WifiBoxSearch.Candidate? = null,
        val gatewaysAt: List<List<WifiBoxSearch.Candidate>> = emptyList(),
        val wifiAt: Long? = null,
        val shut: Set<String> = emptySet(),
    ) : WifiBoxSearch.Port {
        val tried = ArrayList<String>()
        var browsedFor: String? = null
        var browses = 0
        var closed = false
        var clock = 0L
        private var rounds = 0

        override fun override() = bench

        override fun onWifi() = wifi || (wifiAt != null && clock >= wifiAt)

        override fun awaitWifi(waitMs: Long): Boolean {
            clock += waitMs
            return onWifi()
        }

        override fun gateways(): List<WifiBoxSearch.Candidate> = gatewaysAt.getOrNull(rounds++) ?: gatewaysAt.lastOrNull().orEmpty()

        override fun lastAddress() = last

        override fun browse(boxId: String): WifiBoxSearch.Browse {
            browsedFor = boxId
            browses++
            val queue = ArrayDeque(adverts)
            return object : WifiBoxSearch.Browse {
                override fun next(waitMs: Long): WifiBoxSearch.Candidate? = queue.removeFirstOrNull() ?: null.also { clock += waitMs }

                override fun close() {
                    closed = true
                }
            }
        }

        override fun link(
            candidate: WifiBoxSearch.Candidate,
            key: ByteArray,
            connectMs: Int,
        ): WifiBoxSearch.Attempt {
            tried.add(candidate.host)
            clock += 10
            return when (candidate.host) {
                in answers -> WifiBoxSearch.Attempt.Linked(FakeTransport())
                in refusing -> WifiBoxSearch.Attempt.Failed("another key", keyRefused = true)
                in shut -> WifiBoxSearch.Attempt.Failed("ConnectException: ECONNREFUSED", refused = true)
                else -> WifiBoxSearch.Attempt.Failed("timed out")
            }
        }

        override fun log(line: String) = Unit
    }

    private fun at(
        host: String,
        own: Boolean = false,
    ) = WifiBoxSearch.Candidate(host, OcbwLink.PORT, "test", own = own)

    private fun search(
        port: FakePort,
        windowMs: Long = 5_000,
        watch: WifiBoxSearch.Watch = WifiBoxSearch.NO_WATCH,
    ): WifiBoxSearch.Outcome = runBlocking { WifiBoxSearch(port).find(key, port.clock + windowMs, { port.clock }, watch) }

    @Test
    fun `the last address is tried first, and found there the search ends without mDNS`() {
        val p = FakePort(last = at("192.0.2.10"), adverts = listOf(at("192.0.2.20")), answers = setOf("192.0.2.10"))
        val o = search(p)
        assertTrue(o is WifiBoxSearch.Outcome.Found)
        assertEquals(listOf("192.0.2.10"), p.tried)
        assertTrue("the browse is always closed", p.closed)
    }

    @Test
    fun `a moved adapter is found by its advert after the last address fails`() {
        val p = FakePort(last = at("192.0.2.10"), adverts = listOf(at("192.0.2.20")), answers = setOf("192.0.2.20"))
        val o = search(p) as WifiBoxSearch.Outcome.Found
        assertEquals("192.0.2.20", o.at.host)
        assertEquals(listOf("192.0.2.10", "192.0.2.20"), p.tried)
        assertEquals("the browse looks for this key's id", boxId, p.browsedFor)
    }

    @Test
    fun `on no Wi-Fi network there is nowhere to look, and the search waits its whole time for one rather than end at once`() {
        val p = FakePort(wifi = false, last = at("192.0.2.10"), answers = setOf("192.0.2.10"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.NO_WIFI), search(p, windowMs = 8_000))
        assertTrue(p.tried.isEmpty())
        // The 30 Nov wake ended this in milliseconds and called it a miss "in 8 s".
        assertTrue("waited out the search's time", p.clock >= 8_000)
        assertEquals("nothing browsed with no network", 0, p.browses)
    }

    @Test
    fun `a network joined during the wait is searched at once`() {
        val p = FakePort(wifi = false, wifiAt = 3_000, last = at("192.0.2.10"), answers = setOf("192.0.2.10"))
        val o = search(p, windowMs = 8_000) as WifiBoxSearch.Outcome.Found
        assertEquals("192.0.2.10", o.at.host)
        assertTrue(p.clock in 3_000..3_600)
    }

    @Test
    fun `the adapter's own address refusing is its own cause, and the caller may end the search there`() {
        val own = FakePort(last = at("192.0.2.10", own = true), shut = setOf("192.0.2.10"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.DOOR_CLOSED), search(own, windowMs = 8_000))
        assertTrue("tried again while the search lasted", own.tried.size >= 2)
        val told = ArrayList<String>()
        val ended = FakePort(last = at("192.0.2.10", own = true), shut = setOf("192.0.2.10"))
        val o =
            search(ended, windowMs = 8_000) {
                told.add(it.host)
                told.size >= 2
            }
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.DOOR_CLOSED), o)
        assertEquals(listOf("192.0.2.10", "192.0.2.10"), told)
        assertEquals("ended at the second refusal, 3 s in, not at 8 s", 2, ended.tried.size)
        assertTrue(ended.clock < 8_000)
    }

    @Test
    fun `a refusal from an address that isn't known to be the adapter's proves nothing`() {
        val told = ArrayList<String>()
        val p = FakePort(gatewaysAt = listOf(listOf(at("192.0.2.1"))), shut = setOf("192.0.2.1"))
        val o =
            search(p) {
                told.add(it.host)
                true
            }
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.NO_ANSWER), o)
        assertTrue(told.isEmpty())
    }

    @Test
    fun `the mDNS browse starts afresh every 4 s, so an advert seen too early comes back`() {
        val p = FakePort(last = at("192.0.2.10"))
        search(p, windowMs = 8_000)
        assertTrue("${p.browses} browses in 8 s", p.browses >= 2)
        assertTrue(p.closed)
    }

    @Test
    fun `a refused connect is told apart from a timeout, no route or an abort`() {
        val android = "failed to connect to /192.0.2.10 (port 7020) from /192.0.2.2 (port 40000) after 2000ms: isConnected failed: ECONNREFUSED (Connection refused)"
        assertTrue(WifiBoxSearch.isRefusal(java.net.ConnectException(android)))
        assertTrue("the JVM's words", WifiBoxSearch.isRefusal(java.net.ConnectException("Connection refused")))
        assertFalse(WifiBoxSearch.isRefusal(java.net.ConnectException("failed to connect: isConnected failed: ECONNABORTED (Software caused connection abort)")))
        assertFalse(WifiBoxSearch.isRefusal(java.net.SocketTimeoutException("failed to connect after 2000ms")))
        assertFalse(WifiBoxSearch.isRefusal(java.net.NoRouteToHostException("Host unreachable")))
    }

    @Test
    fun `nothing answering ends at the deadline, and a refused key says so`() {
        val none = FakePort(last = at("192.0.2.10"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.NO_ANSWER), search(none, windowMs = 8_000))
        assertTrue("the last address is tried again while the search lasts", none.tried.size >= 2)
        val refused = FakePort(adverts = listOf(at("192.0.2.30")), refusing = setOf("192.0.2.30"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.KEY_REFUSED), search(refused))
    }

    @Test
    fun `the bench address stands in for everything else`() {
        val p = FakePort(wifi = false, last = at("192.0.2.10"), bench = at("198.51.100.7"), answers = setOf("198.51.100.7", "192.0.2.10"))
        val o = search(p) as WifiBoxSearch.Outcome.Found
        assertEquals("198.51.100.7", o.at.host)
        assertEquals(listOf("198.51.100.7"), p.tried)
    }

    @Test
    fun `on the AP link the network's gateway is tried first, and found there nothing else is`() {
        val p =
            FakePort(
                gatewaysAt = listOf(listOf(at("192.0.2.1"))),
                last = at("192.0.2.10"),
                adverts = listOf(at("192.0.2.20")),
                answers = setOf("192.0.2.1", "192.0.2.10", "192.0.2.20"),
            )
        val o = search(p) as WifiBoxSearch.Outcome.Found
        assertEquals("192.0.2.1", o.at.host)
        assertEquals(listOf("192.0.2.1"), p.tried)
    }

    @Test
    fun `a gateway that isn't the adapter costs one try, then the last address, then the advert`() {
        val p =
            FakePort(
                gatewaysAt = listOf(listOf(at("192.0.2.1"))),
                last = at("192.0.2.10"),
                adverts = listOf(at("192.0.2.20")),
                answers = setOf("192.0.2.20"),
            )
        val o = search(p) as WifiBoxSearch.Outcome.Found
        assertEquals("192.0.2.20", o.at.host)
        assertEquals(listOf("192.0.2.1", "192.0.2.10", "192.0.2.20"), p.tried)
    }

    @Test
    fun `the last address that is the gateway is tried once a round, not twice`() {
        val none = FakePort(gatewaysAt = listOf(listOf(at("192.0.2.1"))), last = at("192.0.2.1"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.NO_ANSWER), search(none, windowMs = 4_000))
        assertEquals("two rounds, 3 s apart, one try each", listOf("192.0.2.1", "192.0.2.1"), none.tried)
    }

    @Test
    fun `a network the head unit joins during the search is looked at in the next round`() {
        // First round: no gateway yet (the head unit not on the adapter's Wi-Fi); the next: the adapter's.
        val p = FakePort(gatewaysAt = listOf(emptyList(), listOf(at("192.0.2.1"))), answers = setOf("192.0.2.1"))
        val o = search(p, windowMs = 8_000) as WifiBoxSearch.Outcome.Found
        assertEquals("192.0.2.1", o.at.host)
        assertEquals(listOf("192.0.2.1"), p.tried)
    }

    @Test
    fun `a gateway that proves another key says so at the end`() {
        val p = FakePort(gatewaysAt = listOf(listOf(at("192.0.2.1"))), refusing = setOf("192.0.2.1"))
        assertEquals(WifiBoxSearch.Outcome.NotFound(WifiBoxSearch.Why.KEY_REFUSED), search(p))
    }

    @Test
    fun `an advert is ours only when its TXT id is this key's`() {
        assertTrue(WifiBoxSearch.isOurs(mapOf("v" to "1".toByteArray(), "id" to boxId.toByteArray()), OcbwLink.boxId(key)))
        assertTrue(WifiBoxSearch.isOurs(mapOf("id" to boxId.uppercase().toByteArray()), boxId))
        assertFalse(WifiBoxSearch.isOurs(mapOf("id" to "0000000000000000".toByteArray()), boxId))
        assertFalse(WifiBoxSearch.isOurs(mapOf("v" to "1".toByteArray()), boxId))
        assertFalse(WifiBoxSearch.isOurs(mapOf("id" to null), boxId))
    }
}
