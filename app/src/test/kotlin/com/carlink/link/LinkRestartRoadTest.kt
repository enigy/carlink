package com.carlink.link

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.Ocbm
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.settings.WifiLinkText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * [LinkRestart] with the real set-up ([WifiLinkSetup]) over scripted adapter sessions, wired as CarlinkManager wires them: the
 * hotspot dialog's Send ([send]), Adapter connection's choice ([choose]), each session's MGMT_INFO following the road
 * ([connect]), and the reset's own stop and next session ([resetRuns]). A driver's set-up or Wi-Fi chosen again restarts the
 * session once; the set-up Carlink sends again by itself, at a session's start or in the reset's own session, never does.
 */
@RunWith(RobolectricTestRunner::class)
class LinkRestartRoadTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val store = WifiLinkStore(context, FakeSealer(), PREFS)
    private val host = FakeRestartHost { store.current.wifiActive }
    private val restart = LinkRestart(host) { 0L }

    /** One session with the adapter, which answers each hotspot request and removal [status] (its bare ACK; 0 takes it). */
    private class FakeSession(
        override val overWifi: Boolean = false,
        var status: Int = WifiLinkProvisioning.STATUS_OK,
    ) : WifiLinkSetup.Session {
        override val takesWifiLink: Boolean = true
        val bodies = mutableListOf<ByteArray>()

        override fun wifiLink(body: ByteArray): ByteArray {
            bodies += body
            return byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, status.toByte())
        }
    }

    private var session: FakeSession? = null
    private val setup = WifiLinkSetup(store, { session }) {}

    /** The session up ends, if any, and [s] comes up: its MGMT_INFO ([info]), then the road followed, as noteAdapterInfo does. */
    private fun connect(
        s: FakeSession = FakeSession(),
        info: WifiLinkInfo = NO_LINK,
    ): LinkRestart.Outcome? {
        setup.sessionEnded()
        restart.sessionEnded()
        host.session = (host.session ?: 0) + 1
        return up(s, info)
    }

    private fun up(
        s: FakeSession,
        info: WifiLinkInfo,
    ): LinkRestart.Outcome? {
        session = s
        host.overWifi = s.overWifi
        setup.onAdapterInfo(info, ADAPTER_A)
        return follow()
    }

    /** No session up any more. */
    private fun disconnect() {
        setup.sessionEnded()
        restart.sessionEnded()
        session = null
        host.session = null
    }

    /** followWifiRoad: what following the road did, heard by the restart. */
    private fun follow() = restart.followed(runBlocking { setup.followRoad() })

    /** Adapter connection's choice, as chooseLink: Wi-Fi chosen again with its set-up kept here, or another road. */
    private fun choose(link: AdapterLink): LinkRestart.Outcome? {
        val before = store.current
        if (link != before.link) {
            if (link == AdapterLink.WIFI && before.remembered) restart.chosen() else restart.replaced("${link.code} chosen")
        }
        store.setLink(link)
        return follow()
    }

    /** The hotspot dialog's Send over the session up, as sendHotspotLink. */
    private fun send() = restart.setUp(LinkRestart.Action.HOTSPOT, runBlocking { setup.send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })

    /** The reset asked runs: its stop ends the session, and the next one comes up ([s], [info]). */
    private fun resetRuns(
        s: FakeSession,
        info: WifiLinkInfo,
    ): LinkRestart.Outcome? {
        host.resetRuns(restart)
        setup.sessionEnded()
        return up(s, info)
    }

    @Test
    fun `the driver's send and Wi-Fi chosen again each restart once, and the sessions after them never do`() {
        store.setLink(AdapterLink.WIFI)
        assertNull("nothing set up: nothing to follow", connect())
        assertEquals(LinkRestart.Outcome.RESET, send())
        assertEquals(1, host.automatic)
        // The reset's own session, on the Wi-Fi link: the adapter has the link already.
        assertNull(resetRuns(FakeSession(overWifi = true), HOTSPOT_LINKED))
        // USB chosen over it: the removal waits for a session on USB, the next one.
        assertNull(choose(AdapterLink.USB_BRIDGE))
        assertNull(connect(FakeSession(), HOTSPOT_JOINED))
        assertTrue("removed from the adapter, kept here", store.current.remembered)
        // Wi-Fi chosen again over that session on USB: the kept set-up goes back by itself, and the session restarts on it.
        val usb = session!!
        assertEquals(LinkRestart.Outcome.RESET, choose(AdapterLink.WIFI))
        assertEquals("the removal, then the set-up sent again", 2, usb.bodies.size)
        assertTrue(store.current.wifiActive)
        assertEquals(2, host.automatic)
        // The reset's own session, and every one after it: nothing more.
        assertNull(resetRuns(FakeSession(), HOTSPOT_JOINED))
        assertNull(connect(FakeSession(overWifi = true), HOTSPOT_LINKED))
        assertNull(connect())
        assertEquals(2, host.automatic)
        assertNull(restart.status.value)
    }

    @Test
    fun `Wi-Fi chosen with no session up - the next session sends the kept set-up again at its start and stays, with the way by hand`() {
        store.setLink(AdapterLink.WIFI)
        connect()
        assertEquals(LinkRestart.Outcome.RESET, send())
        resetRuns(FakeSession(), HOTSPOT_JOINED)
        choose(AdapterLink.USB_BRIDGE)
        assertNull(connect(FakeSession(), HOTSPOT_JOINED))
        assertTrue(store.current.remembered)
        disconnect()

        assertNull(choose(AdapterLink.WIFI))
        val next = FakeSession()
        assertNull("sent again at the session's start, which restarts nothing", connect(next))
        assertEquals(1, next.bodies.size)
        assertTrue(store.current.wifiActive)
        assertTrue(setup.restored.value)
        assertEquals("the send's own reset only", 1, host.automatic)
        assertNull(restart.status.value)
        // Settings says so as before: the session stays on USB, and Reset connection switches to Wi-Fi.
        assertEquals(WifiLinkText.RESTORED, WifiLinkText.setUpOutcome(null, setup.restored.value, store.current, restart.status.value))
    }

    @Test
    fun `a send the adapter refuses, one with no session, or one over the Wi-Fi link, restarts nothing`() {
        store.setLink(AdapterLink.WIFI)
        connect(FakeSession(status = 1))
        assertEquals(LinkRestart.Outcome.NOT_TAKEN, send())
        assertTrue(host.lines.last(), host.lines.last().endsWith("the adapter didn't take it (REFUSED)"))
        disconnect()
        assertEquals(LinkRestart.Outcome.NOT_TAKEN, send())
        assertTrue(host.lines.last(), host.lines.last().endsWith("the adapter didn't take it (NO_SESSION)"))
        connect(FakeSession(overWifi = true), HOTSPOT_LINKED)
        assertEquals(LinkRestart.Outcome.NOT_NEEDED, send())
        assertEquals(0, host.automatic)
        assertNull(restart.status.value)
        assertTrue("never the network's name or password in its lines", host.lines.none { it.contains("example") })
    }

    private companion object {
        const val PREFS = "link_restart_road_test"

        /** Made-up network and adapter. */
        const val HOTSPOT_NAME = "example-hotspot"
        const val HOTSPOT_PASSWORD = "example-pass"
        val ADAPTER_A = AdapterUnit.of(mapOf("serial" to "EXAMPLE-SERIAL-1", "wifi_mac" to "02:ab:cd:00:00:01"))!!

        val NO_LINK = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":36}}""")!!
        val HOTSPOT_JOINED = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}}""")!!
        val HOTSPOT_LINKED = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"linked","channel":6,"ap_channel":6}}""")!!
    }
}
