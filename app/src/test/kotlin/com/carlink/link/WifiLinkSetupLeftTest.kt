package com.carlink.link

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.Ocbm
import com.carlink.ocbm.OcbwLink
import com.carlink.ocbm.WifiLinkProvisioning
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A set-up's request that went out is always followed by keeping its answer, the pane it was started from left meanwhile (the
 * review of 2 Dec). Settings started Set up and Send on the pane's own scope, and the Adapter connection row, the mode row and
 * the category list stay enabled while one runs: leaving the pane cancelled that scope after MGMT_WIFI_LINK was written, so
 * the adapter took the link key (and, for its own Wi-Fi, answered with the network's name and password) while this head unit
 * kept nothing. The same family as Remove's of 1 Dec.
 */
@RunWith(RobolectricTestRunner::class)
class WifiLinkSetupLeftTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun store() = WifiLinkStore(context, FakeSealer(), PREFS)

    /** An adapter that takes the request and answers as a round-3 adapter does, only once [answer] is let go. */
    private class SlowAdapter : WifiLinkSetup.Session {
        override val takesWifiLink = true
        override val overWifi = false
        val asked = CountDownLatch(1)
        val answer = CountDownLatch(1)

        @Volatile var body: ByteArray? = null

        override fun wifiLink(body: ByteArray): ByteArray? {
            this.body = body
            asked.countDown()
            answer.await(ANSWER_WAIT_S, TimeUnit.SECONDS)
            return taken(body)
        }
    }

    /** [start] the set-up on a pane's scope, leave the pane once the request went out, then the adapter answers: taken. */
    private fun leftMidway(start: suspend (WifiLinkSetup) -> WifiLinkSetup.Sent): SlowAdapter {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        val adapter = SlowAdapter()
        val setup = WifiLinkSetup(s, { adapter }) {}
        // Settings' rememberCoroutineScope, as it were.
        val pane = CoroutineScope(Job() + Dispatchers.Default)
        pane.launch { start(setup) }
        assertTrue("MGMT_WIFI_LINK went out", adapter.asked.await(ANSWER_WAIT_S, TimeUnit.SECONDS))
        pane.cancel() // the driver leaves: Adapter connection, the mode row, another category, Settings closed
        adapter.answer.countDown() // and the adapter takes it
        waitUntil { !setup.busy.value }
        return adapter
    }

    @Test
    fun `Set up of the adapter's Wi-Fi, the pane left once the request went out, keeps the key and the network it answered`() {
        val adapter = leftMidway { it.sendAp(ApBand.GHZ_2_4) }
        val kept = store()
        assertTrue("the AP link is set up here as on the adapter", kept.current.apLink)
        assertArrayEquals("the key the adapter took", adapter.body!!.copyOfRange(1, 1 + OcbwLink.KEY_LEN), kept.linkKey())
        assertEquals(AP_NAME, kept.current.apName)
        assertEquals("the password, which only that answer carries", AP_PASSWORD, kept.apPassword())
    }

    @Test
    fun `Send of a hotspot, the pane left once the request went out, keeps the key and the hotspot`() {
        val adapter = leftMidway { it.send(HOTSPOT_NAME, HOTSPOT_PASSWORD) }
        val kept = store()
        assertTrue(kept.current.hotspotLink)
        assertArrayEquals(adapter.body!!.copyOfRange(1, 1 + OcbwLink.KEY_LEN), kept.linkKey())
        assertEquals(HOTSPOT_NAME, kept.current.ssid)
    }

    private fun waitUntil(cond: () -> Boolean) {
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(ANSWER_WAIT_S)
        while (!cond()) {
            if (System.nanoTime() > end) fail("not within $ANSWER_WAIT_S s")
            Thread.sleep(10)
        }
    }

    private companion object {
        const val PREFS = "wifi_link_setup_left_test"
        const val ANSWER_WAIT_S = 5L

        /** Made-up networks: the hotspot, and the adapter's own Wi-Fi as its answer to v2 names it. */
        const val HOTSPOT_NAME = "example-hotspot"
        const val HOTSPOT_PASSWORD = "example-pass"
        const val AP_NAME = "CarLink-0000"
        const val AP_PASSWORD = "example-ap-pass"

        /** As a round-3 adapter takes a request: v2's ACK names its network, v1's is bare. */
        fun taken(body: ByteArray): ByteArray {
            val ok = byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, WifiLinkProvisioning.STATUS_OK.toByte())
            if (body.firstOrNull() != WifiLinkProvisioning.AP_BODY_VERSION) return ok
            val n = AP_NAME.toByteArray(Charsets.UTF_8)
            val p = AP_PASSWORD.toByteArray(Charsets.US_ASCII)
            return ok + byteArrayOf(n.size.toByte()) + n + byteArrayOf(p.size.toByte()) + p
        }
    }
}
