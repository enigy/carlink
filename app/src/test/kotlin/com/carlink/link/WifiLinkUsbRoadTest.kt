package com.carlink.link

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.Ocbm
import com.carlink.ocbm.OcbwLink
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiLinkProvisioning
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/**
 * A USB road chosen doesn't cost the Wi-Fi set-up (the owner, 1 Dec, A3): over a session on USB the link is removed from the
 * adapter it is for and kept here; with Wi-Fi chosen again the kept set-up goes back to that adapter by itself, byte for byte
 * the request that set it up, with no dialog. Another adapter gets nothing; a refusal, or an adapter without the link, drops
 * the kept set-up for a new one; nothing is sent twice for one choice in one session. Against scripted adapter sessions.
 */
@RunWith(RobolectricTestRunner::class)
class WifiLinkUsbRoadTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lines = mutableListOf<String>()
    private val store = WifiLinkStore(context, FakeSealer(), PREFS)

    /** One session with the adapter: each MGMT_WIFI_LINK body it got, and the answer [reply] gives. */
    private class FakeSession(
        override val overWifi: Boolean = false,
        override val takesWifiLink: Boolean = true,
        var reply: (ByteArray) -> ByteArray? = { taken(it) },
    ) : WifiLinkSetup.Session {
        val bodies = mutableListOf<ByteArray>()

        override fun wifiLink(body: ByteArray): ByteArray? {
            bodies += body
            return reply(body)
        }
    }

    /** The session the set-up sees now; null for none. */
    private var session: FakeSession? = FakeSession()
    private val setup = WifiLinkSetup(store, { session }) { lines += it }

    /** A new session, its MGMT_INFO heard: [info]'s `wifi_link`, from adapter [unit]. */
    private fun connect(
        s: FakeSession = FakeSession(),
        unit: AdapterUnit? = ADAPTER_A,
        info: WifiLinkInfo = NO_LINK,
    ): FakeSession {
        setup.sessionEnded()
        session = s
        setup.onAdapterInfo(info, unit)
        return s
    }

    private fun follow() = runBlocking { setup.followRoad() }

    /** The hotspot set up from Settings over a session on USB with adapter A: the request it sent. */
    private fun hotspotSetUp(): ByteArray {
        store.setLink(AdapterLink.WIFI)
        val s = connect(info = NO_LINK)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setup.send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        assertEquals("the adapter that took it", ADAPTER_A, store.current.unit)
        assertTrue(store.current.resendable)
        return s.bodies.last()
    }

    /** USB chosen, and the next session on USB removes the link from adapter A. */
    private fun keptForUsb(road: AdapterLink = AdapterLink.USB_BRIDGE) {
        store.setLink(road)
        val s = connect(info = HOTSPOT_JOINED)
        assertEquals(WifiLinkSetup.Followed.REMOVED, follow())
        assertEquals("the clear: the verb with no body", 0, s.bodies.single().size)
        assertTrue(store.current.remembered)
    }

    @Test
    fun `the hotspot, USB chosen removes the link and keeps it here, and Wi-Fi chosen again sends the same request back by itself`() {
        val sent = hotspotSetUp()
        keptForUsb()
        val kept = WifiLinkStore(context, FakeSealer(), PREFS).current
        assertTrue("kept across a restart", kept.remembered)
        assertFalse("nothing set up on the adapter meanwhile: Carlink connects over USB", kept.setUp)
        assertEquals(listOf(ConnectOrder.Route.USB_BRIDGE), ConnectOrder.routes(kept.copy(link = AdapterLink.WIFI), bridgeInstalled = true))
        assertEquals("nothing more for this choice", WifiLinkSetup.Followed.NOTHING, follow())

        // Wi-Fi chosen again, a session on USB up: no dialog, the kept set-up goes back at once.
        store.setLink(AdapterLink.WIFI)
        val usb = connect()
        assertEquals(WifiLinkSetup.Followed.RESENT, follow())
        assertArrayEquals("byte for byte the request that set it up", sent, usb.bodies.single())
        assertFalse("never the password", String(usb.bodies.single(), Charsets.ISO_8859_1).contains(HOTSPOT_PASSWORD))
        val now = store.current
        assertTrue(now.wifiActive)
        assertTrue(now.hotspotLink)
        assertEquals(HOTSPOT_NAME, now.ssid)
        assertTrue("Settings says so in one line", setup.restored.value)
        assertEquals(WifiLinkSetup.Followed.NOTHING, follow())
        assertEquals("sent once", 1, usb.bodies.size)
        // The line holds for this session only: the next one may be on Wi-Fi.
        setup.sessionEnded()
        assertFalse(setup.restored.value)
        assertTrue(lines.toString(), lines.any { it.contains("set-up kept here to send again") })
    }

    @Test
    fun `the AP link goes back on the band the adapter ran, never on one still on its trial`() {
        store.setLink(AdapterLink.WIFI)
        connect()
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setup.sendAp(ApBand.GHZ_5) })
        val key = store.linkKey()!!
        // The 5 GHz set-up didn't hold: the adapter's trial put its Wi-Fi back on 2.4 GHz.
        store.setLink(AdapterLink.USB_DIRECT)
        connect(info = apInfo("2.4"))
        assertEquals(WifiLinkSetup.Followed.REMOVED, follow())
        assertEquals(ApBand.GHZ_2_4, store.current.band)
        store.setLink(AdapterLink.WIFI)
        val s = connect()
        assertEquals(WifiLinkSetup.Followed.RESENT, follow())
        assertArrayEquals(WifiLinkProvisioning.apBody(key, WifiLinkProvisioning.BAND_2_4), s.bodies.single())
        assertTrue(store.current.apLink)
        assertEquals(AP_NAME, store.current.apName)
        assertEquals(AP_PASSWORD, store.apPassword())
        // A band on trial isn't proven: the one before it goes back.
        assertEquals(ApBand.GHZ_2_4, WifiLinkSetup.keptBand(ApBand.GHZ_5, apInfo("5", pending = true)))
        assertEquals(ApBand.GHZ_5, WifiLinkSetup.keptBand(ApBand.GHZ_5, apInfo("5")))
        assertEquals("no word from the adapter: the band it took", ApBand.GHZ_5, WifiLinkSetup.keptBand(ApBand.GHZ_5, NO_LINK))
    }

    @Test
    fun `a session over the Wi-Fi link stays on its road, the removal waiting for the next connection, on USB`() {
        hotspotSetUp()
        store.setLink(AdapterLink.USB_BRIDGE)
        val wifi = connect(FakeSession(overWifi = true), info = HOTSPOT_LINKED)
        assertEquals(WifiLinkSetup.Followed.WAITING, follow())
        assertTrue(wifi.bodies.isEmpty())
        assertTrue("the adapter keeps its link meanwhile", store.current.setUp)
        // Chosen back before any USB session: nothing was removed, so there is nothing to send again.
        store.setLink(AdapterLink.WIFI)
        assertEquals(WifiLinkSetup.Followed.NOTHING, follow())
        assertTrue(store.current.wifiActive)
        store.setLink(AdapterLink.USB_BRIDGE)
        val usb = connect()
        assertEquals(WifiLinkSetup.Followed.REMOVED, follow())
        assertEquals(1, usb.bodies.size)
    }

    @Test
    fun `nothing goes to an adapter not yet named by its MGMT_INFO`() {
        hotspotSetUp()
        store.setLink(AdapterLink.USB_BRIDGE)
        setup.sessionEnded()
        val s = FakeSession().also { session = it }
        assertEquals(WifiLinkSetup.Followed.WAITING, follow())
        assertTrue(s.bodies.isEmpty())
        setup.onAdapterInfo(HOTSPOT_JOINED, ADAPTER_A)
        assertEquals(WifiLinkSetup.Followed.REMOVED, follow())
    }

    @Test
    fun `another adapter is neither sent the set-up nor has its own link removed`() {
        hotspotSetUp()
        // USB chosen, and another adapter on USB: its link is left as it is.
        store.setLink(AdapterLink.USB_BRIDGE)
        val other = connect(unit = ADAPTER_B, info = HOTSPOT_JOINED)
        assertEquals(WifiLinkSetup.Followed.NOTHING, follow())
        assertTrue(other.bodies.isEmpty())
        assertTrue("still owed to adapter A", store.current.setUp)
        // Adapter A's link removed, then Wi-Fi chosen with adapter B on USB: B gets nothing, and Settings asks for a set-up.
        connect(unit = ADAPTER_A, info = HOTSPOT_JOINED)
        assertEquals(WifiLinkSetup.Followed.REMOVED, follow())
        store.setLink(AdapterLink.WIFI)
        val b = connect(unit = ADAPTER_B)
        assertEquals(WifiLinkSetup.Followed.DROPPED, follow())
        assertTrue(b.bodies.isEmpty())
        assertEquals(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT), store.current)
        assertTrue(lines.toString(), lines.any { it.contains("isn't the adapter its link was removed from") })
    }

    @Test
    fun `a refusal drops the kept set-up for a new one, and nothing is sent again`() {
        for ((i, status) in listOf(1, WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED).withIndex()) {
            if (i > 0) store.forget()
            hotspotSetUp()
            keptForUsb()
            store.setLink(AdapterLink.WIFI)
            val s = connect(FakeSession(reply = { status(status) }))
            assertEquals(WifiLinkSetup.Followed.DROPPED, follow())
            assertEquals(1, s.bodies.size)
            assertFalse(store.current.setUp)
            assertFalse(store.current.keyStored)
            assertEquals("the set-up Settings asks for", LinkMode.HOTSPOT, store.current.modeChoice)
            repeat(3) { assertEquals(WifiLinkSetup.Followed.NOTHING, follow()) }
            connect(s)
            assertEquals("nor at the next connection", WifiLinkSetup.Followed.NOTHING, follow())
            assertEquals(1, s.bodies.size)
        }
    }

    @Test
    fun `no answer keeps it for the next connection, one try a session`() {
        val sent = hotspotSetUp()
        keptForUsb()
        store.setLink(AdapterLink.WIFI)
        val silent = connect(FakeSession(reply = { null }))
        assertEquals(WifiLinkSetup.Followed.WAITING, follow())
        repeat(3) { assertEquals(WifiLinkSetup.Followed.NOTHING, follow()) }
        assertEquals("one try in this session", 1, silent.bodies.size)
        assertTrue(store.current.remembered)
        val next = connect()
        assertEquals(WifiLinkSetup.Followed.RESENT, follow())
        assertArrayEquals(sent, next.bodies.single())
    }

    @Test
    fun `an adapter whose firmware has no Wi-Fi link drops the kept set-up, with nothing sent`() {
        hotspotSetUp()
        keptForUsb()
        store.setLink(AdapterLink.WIFI)
        val old = connect(FakeSession(takesWifiLink = false))
        assertEquals(WifiLinkSetup.Followed.DROPPED, follow())
        assertTrue(old.bodies.isEmpty())
        assertFalse(store.current.keyStored)
    }

    @Test
    fun `a hotspot set up before 1 Dec, with no WPA key kept, keeps its link on the adapter, as before`() {
        store.setLink(AdapterLink.WIFI)
        store.setUp(OcbwLink.random32(), HOTSPOT_NAME, psk = null, unit = ADAPTER_A)
        store.setLink(AdapterLink.USB_BRIDGE)
        val s = connect(info = HOTSPOT_JOINED)
        assertEquals(WifiLinkSetup.Followed.NOTHING, follow())
        assertTrue(s.bodies.isEmpty())
        assertTrue(store.current.setUp)
    }

    @Test
    fun `Remove forgets a kept set-up, and with no session that is all of it`() {
        hotspotSetUp()
        keptForUsb(AdapterLink.USB_DIRECT)
        session = null
        setup.sessionEnded()
        assertEquals(WifiLinkSetup.Removed.REMOVED, runBlocking { setup.remove() })
        assertEquals(WifiLinkSettings(link = AdapterLink.USB_DIRECT), store.current)
        store.setLink(AdapterLink.WIFI)
        val s = connect()
        assertEquals("nothing left to send again", WifiLinkSetup.Followed.NOTHING, follow())
        assertTrue(s.bodies.isEmpty())
    }

    @Test
    fun `a session over the Wi-Fi link names the adapter a set-up over the set-up network didn't`() {
        store.setLink(AdapterLink.WIFI)
        val overSetupNetwork = WifiLinkSetup(store, { FakeSession() }) {}
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { overSetupNetwork.send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        assertNull(store.current.unit)
        connect(FakeSession(overWifi = true), info = HOTSPOT_LINKED)
        assertEquals(ADAPTER_A, store.current.unit)
        // A session on USB proves nothing of the key: it names no adapter for the set-up.
        store.setUp(store.linkKey()!!, HOTSPOT_NAME, null, null)
        connect(info = HOTSPOT_JOINED)
        assertNull(store.current.unit)
    }

    @Test
    fun `the driver's own set-up replaces the line`() {
        hotspotSetUp()
        keptForUsb()
        store.setLink(AdapterLink.WIFI)
        connect()
        assertEquals(WifiLinkSetup.Followed.RESENT, follow())
        assertTrue(setup.restored.value)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setup.send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        assertFalse(setup.restored.value)
    }

    private companion object {
        const val PREFS = "wifi_link_usb_road_test"

        /** Made-up networks and adapters. */
        const val HOTSPOT_NAME = "example-hotspot"
        const val HOTSPOT_PASSWORD = "example-pass"
        const val AP_NAME = "CarLink-0000"
        const val AP_PASSWORD = "example-ap-pass"
        val ADAPTER_A = AdapterUnit.of(mapOf("serial" to "EXAMPLE-SERIAL-1", "wifi_mac" to "02:ab:cd:00:00:01"))!!
        val ADAPTER_B = AdapterUnit.of(mapOf("serial" to "EXAMPLE-SERIAL-2", "wifi_mac" to "02:ab:cd:00:00:02"))!!

        fun status(s: Int) = byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, s.toByte())

        val NO_LINK = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":36}}""")!!
        val HOTSPOT_JOINED = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}}""")!!
        val HOTSPOT_LINKED = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"linked","channel":6,"ap_channel":6}}""")!!

        fun apInfo(
            band: String,
            pending: Boolean = false,
        ) = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"up","ap_band":"$band","ap_channel":6,"band_pending":$pending}}""")!!

        /** As a round-3 adapter takes a request: v2's ACK names its network, v1's and the clear's are bare. */
        fun taken(body: ByteArray): ByteArray {
            if (body.firstOrNull() != WifiLinkProvisioning.AP_BODY_VERSION) return status(0)
            val n = AP_NAME.toByteArray(Charsets.UTF_8)
            val p = AP_PASSWORD.toByteArray(Charsets.US_ASCII)
            return status(0) + byteArrayOf(n.size.toByte()) + n + byteArrayOf(p.size.toByte()) + p
        }
    }
}
