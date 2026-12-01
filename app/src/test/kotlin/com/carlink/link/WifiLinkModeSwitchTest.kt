package com.carlink.link

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.Ocbm
import com.carlink.ocbm.OcbwLink
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiLinkProvisioning
import com.carlink.ui.settings.ApBandText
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
 * The Wi-Fi link's two modes (round 3): a new set-up picks neither; the other mode's set-up, with the same key, replaces the
 * link on the adapter and here, and nothing of the old mode is tried again (its address, its network, Android's request for
 * it); a refusal or no answer leaves both sides as they were. Against a scripted adapter session that records each request.
 */
@RunWith(RobolectricTestRunner::class)
class WifiLinkModeSwitchTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lines = mutableListOf<String>()

    private fun store(prefs: String = PREFS) = WifiLinkStore(context, FakeSealer(), prefs)

    /** One session with the adapter: each MGMT_WIFI_LINK body it got, and the answer [reply] gives to it. */
    private class FakeSession(
        override val overWifi: Boolean = false,
        var reply: (ByteArray) -> ByteArray? = { taken(it) },
    ) : WifiLinkSetup.Session {
        val bodies = mutableListOf<ByteArray>()
        override val takesWifiLink = true

        override fun wifiLink(body: ByteArray): ByteArray? {
            bodies += body
            return reply(body)
        }
    }

    private fun setupOf(
        store: WifiLinkStore,
        session: FakeSession,
    ) = WifiLinkSetup(store, { session }) { lines += it }

    /** An AP link set up, with an address it answered on: where every switch from it starts. */
    private fun apLinkSetUp(
        store: WifiLinkStore,
        session: FakeSession,
    ) {
        store.setLink(AdapterLink.WIFI)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(store, session).sendAp(ApBand.GHZ_2_4) })
        store.rememberAddress("192.0.2.1", OcbwLink.PORT)
        assertTrue(store.current.apLink)
    }

    /** A hotspot link set up, with an address it answered on. */
    private fun hotspotLinkSetUp(
        store: WifiLinkStore,
        session: FakeSession,
    ) {
        store.setLink(AdapterLink.WIFI)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(store, session).send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        store.rememberAddress("198.51.100.7", OcbwLink.PORT)
        assertTrue(store.current.hotspotLink)
    }

    @Test
    fun `a new set-up picks no mode by itself, and the driver's pick is kept but sends nothing`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        assertNull("both offered, neither chosen", s.current.modeChoice)
        assertFalse(s.current.switching)
        s.pickMode(LinkMode.HOTSPOT)
        val again = store().current
        assertEquals("the pick survives a restart", LinkMode.HOTSPOT, again.modeChoice)
        assertFalse("a pick sets nothing up", again.setUp)
        assertNull(again.mode)
        assertFalse(AdapterNetworkRequest.wanted(again))
        assertEquals(listOf(LinkMode.HOTSPOT, LinkMode.AP), LinkMode.CHOICES)
        assertEquals(listOf("Hotspot", "Adapter's Wi-Fi"), LinkMode.CHOICES.map { it.label })
    }

    @Test
    fun `from the adapter's Wi-Fi to the hotspot, v1 with the same key replaces the link and the AP link's network goes`() {
        val s = store()
        val session = FakeSession()
        apLinkSetUp(s, session)
        val key = s.linkKey()!!
        assertTrue(AdapterNetworkRequest.wanted(s.current))
        s.pickMode(LinkMode.HOTSPOT)
        assertTrue("picked, not yet set up: the AP link stays as it is", s.current.switching)
        assertTrue(s.current.apLink)
        assertTrue("and Carlink still asks Android for its network", AdapterNetworkRequest.wanted(s.current))

        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(s, session).send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        val v1 = session.bodies.last()
        assertArrayEquals(WifiLinkProvisioning.body(key, HOTSPOT_NAME, HOTSPOT_PASSWORD), v1)
        assertArrayEquals("the key the adapter holds goes again", key, v1.copyOfRange(1, 33))
        val now = store().current
        assertEquals(LinkMode.HOTSPOT, now.mode)
        assertTrue(now.hotspotLink)
        assertFalse(now.apLink)
        assertFalse(now.switching)
        assertNull("the pick gives way to the set-up", now.pickedMode)
        assertEquals(HOTSPOT_NAME, now.ssid)
        assertEquals("", now.apName)
        assertFalse(now.apPasswordKept)
        assertNull(store().apPassword())
        assertNull("the AP link's address isn't tried on the hotspot", now.lastHost)
        assertFalse("nothing of Carlink's keeps the head unit on the adapter's network", AdapterNetworkRequest.wanted(now))
        assertArrayEquals(key, store().linkKey())
        assertTrue(lines.toString(), lines.any { it.contains("moved from ap to hotspot") })
        val kept =
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .all
                .values
                .map { it.toString() }
        assertFalse("nothing of the AP link's password is left", kept.any { it.contains(AP_PASSWORD) })
    }

    @Test
    fun `from the hotspot to the adapter's Wi-Fi, v2 with the same key replaces the link and the hotspot goes`() {
        val s = store()
        val session = FakeSession()
        hotspotLinkSetUp(s, session)
        val key = s.linkKey()!!
        assertFalse("the hotspot link asks Android for nothing", AdapterNetworkRequest.wanted(s.current))
        s.pickMode(LinkMode.AP)
        assertTrue(s.current.switching)
        assertTrue(s.current.hotspotLink)

        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(s, session).sendAp(ApBand.GHZ_2_4) })
        assertArrayEquals(byteArrayOf(WifiLinkProvisioning.AP_BODY_VERSION) + key + byteArrayOf(WifiLinkProvisioning.BAND_2_4), session.bodies.last())
        val now = store().current
        assertTrue(now.apLink)
        assertFalse(now.hotspotLink)
        assertFalse(now.switching)
        assertNull(now.pickedMode)
        assertEquals("", now.ssid)
        assertEquals(AP_NAME, now.apName)
        assertEquals(AP_PASSWORD, store().apPassword())
        assertNull("the hotspot's address isn't tried on the adapter's Wi-Fi", now.lastHost)
        assertTrue(AdapterNetworkRequest.wanted(now))
        assertArrayEquals(key, store().linkKey())
        assertTrue(lines.toString(), lines.any { it.contains("moved from hotspot to ap") })
    }

    @Test
    fun `over the Wi-Fi link a switch is taken and Carlink reconnects, in either direction`() {
        val s = store()
        apLinkSetUp(s, FakeSession())
        assertEquals(WifiLinkSetup.Sent.SENT_RECONNECTING, runBlocking { setupOf(s, FakeSession(overWifi = true)).send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        assertTrue(s.current.hotspotLink)
        assertEquals(WifiLinkSetup.Sent.SENT_RECONNECTING, runBlocking { setupOf(s, FakeSession(overWifi = true)).sendAp(ApBand.GHZ_2_4) })
        assertTrue(s.current.apLink)
    }

    @Test
    fun `a switch the adapter refuses, its firmware doesn't take, or never answers leaves the link as it was on both sides`() {
        val answers =
            listOf<Pair<(ByteArray) -> ByteArray?, WifiLinkSetup.Sent>>(
                { _: ByteArray -> status(1) } to WifiLinkSetup.Sent.REFUSED,
                { _: ByteArray -> status(WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED) } to WifiLinkSetup.Sent.MODE_NOT_SUPPORTED,
                { _: ByteArray -> null } to WifiLinkSetup.Sent.NO_ANSWER,
            )
        answers.forEachIndexed { i, (reply, outcome) ->
            val s = store("$PREFS-$i")
            val session = FakeSession()
            apLinkSetUp(s, session)
            val before = s.current
            s.pickMode(LinkMode.HOTSPOT)
            session.reply = reply
            assertEquals(outcome, runBlocking { setupOf(s, session).send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
            val now = store("$PREFS-$i").current
            assertEquals("$outcome: the AP link is kept whole", before.copy(pickedMode = LinkMode.HOTSPOT), now)
            assertEquals(AP_PASSWORD, store("$PREFS-$i").apPassword())
            assertTrue("$outcome: the pick stays, for another try", now.switching)
            assertTrue(AdapterNetworkRequest.wanted(now))
        }
    }

    @Test
    fun `status 2 to the AP link's request reads as a mode the firmware doesn't take, and sets nothing up`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        val session = FakeSession(reply = { status(WifiLinkProvisioning.STATUS_MODE_UNSUPPORTED) })
        assertEquals(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, runBlocking { setupOf(s, session).sendAp(ApBand.GHZ_2_4) })
        assertFalse(s.current.setUp)
        assertTrue(lines.toString(), lines.any { it.contains("doesn't take this mode") })
    }

    @Test
    fun `the same mode again replaces nothing but its own settings, and says no switch`() {
        val s = store()
        val session = FakeSession()
        hotspotLinkSetUp(s, session)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(s, session).send("other-hotspot", HOTSPOT_PASSWORD) })
        assertEquals("other-hotspot", s.current.ssid)
        assertTrue(s.current.hotspotLink)
        assertFalse(lines.toString(), lines.any { it.contains("moved from") })
    }

    @Test
    fun `Remove sends the bodiless request whichever mode is set up, and forgets the pick too`() {
        val s = store()
        val session = FakeSession()
        hotspotLinkSetUp(s, session)
        s.pickMode(LinkMode.AP)
        assertEquals(WifiLinkSetup.Removed.REMOVED, runBlocking { setupOf(s, session).remove() })
        assertEquals("the clear: the verb with no body", 0, session.bodies.last().size)
        val now = store().current
        assertEquals(WifiLinkSettings(link = AdapterLink.USB_BRIDGE), now)
        assertNull(now.modeChoice)
        assertTrue(
            "nothing of the link is left in the preferences",
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .all.keys == setOf("link"),
        )
    }

    @Test
    fun `a Remove the adapter took forgets its word from before, one it refused keeps it, and one with no session reaches only here`() {
        val s = store()
        val session = FakeSession()
        hotspotLinkSetUp(s, session)
        val setup = setupOf(s, session)
        val holding = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}}""")!!
        setup.onAdapterInfo(holding)
        session.reply = { status(1) }
        assertEquals(WifiLinkSetup.Removed.ADAPTER_KEPT, runBlocking { setup.remove() })
        assertEquals("the adapter kept it: its word stands, and Remove stays offered", holding, setup.info.value)
        session.reply = { status(0) }
        assertEquals(WifiLinkSetup.Removed.REMOVED, runBlocking { setup.remove() })
        assertNull("its link is gone: nothing claims it until its next MGMT_INFO", setup.info.value)
        // With no session the adapter isn't reached (the emulator, 30 Nov), and its link stays until a Remove while connected.
        hotspotLinkSetUp(s, session)
        assertEquals(WifiLinkSetup.Removed.HERE_ONLY, runBlocking { WifiLinkSetup(s, { null }) { lines += it }.remove() })
        assertFalse(s.current.keyStored)
    }

    @Test
    fun `the first set-up sends the band the driver picked, 5 GHz as well as 2_4, and none is picked for them`() {
        for ((pick, wire) in listOf(ApBand.GHZ_5 to WifiLinkProvisioning.BAND_5, ApBand.GHZ_2_4 to WifiLinkProvisioning.BAND_2_4)) {
            val prefs = "$PREFS-${pick.code}"
            val s = store(prefs)
            s.setLink(AdapterLink.WIFI)
            s.pickMode(LinkMode.AP)
            assertNull("a new set-up: no band until the driver picks one", ApBandText.selected(s.current, NO_LINK))
            s.pickBand(pick)
            assertEquals("the pick survives a restart", pick, store(prefs).current.pickedBand)
            val session = FakeSession()
            assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(s, session).sendAp(ApBandText.selected(s.current, NO_LINK)!!) })
            val v2 = session.bodies.single()
            assertEquals("[ver 2][key 32][band]", WifiLinkProvisioning.AP_BODY_LEN, v2.size)
            assertEquals(WifiLinkProvisioning.AP_BODY_VERSION, v2.first())
            assertEquals(wire, v2.last())
            val now = store(prefs).current
            assertEquals("kept: the band the adapter took", pick, now.band)
            assertNull("the pick gives way to the set-up", now.pickedBand)
        }
        assertEquals(ApBand.GHZ_5, ApBand.GHZ_2_4.other)
        assertEquals(ApBand.GHZ_2_4, ApBand.GHZ_5.other)
    }

    @Test
    fun `the hotspot link's request carries no band whatever was picked, and its set-up forgets the AP link's band and the pick`() {
        val s = store()
        val session = FakeSession()
        apLinkSetUp(s, session)
        val key = s.linkKey()!!
        s.pickBand(ApBand.GHZ_5)
        s.pickMode(LinkMode.HOTSPOT)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setupOf(s, session).send(HOTSPOT_NAME, HOTSPOT_PASSWORD) })
        assertArrayEquals("round 1's v1, byte for byte: no band in it", WifiLinkProvisioning.body(key, HOTSPOT_NAME, HOTSPOT_PASSWORD), session.bodies.last())
        val now = store().current
        assertNull(now.band)
        assertNull(now.pickedBand)
        val kept = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys
        assertFalse(kept.toString(), "ap_band" in kept || "picked_band" in kept)
    }

    @Test
    fun `after a set-up the adapter took, its word from before is forgotten, so Settings shows the band it took`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        val session = FakeSession()
        val setup = setupOf(s, session)
        setup.onAdapterInfo(NO_LINK)
        s.pickBand(ApBand.GHZ_5)
        assertEquals(WifiLinkSetup.Sent.SENT, runBlocking { setup.sendAp(ApBand.GHZ_5) })
        assertNull("the adapter's MGMT_INFO from before the set-up", setup.info.value)
        assertEquals(ApBand.GHZ_5, ApBandText.selected(s.current, setup.info.value))
        // Its next word is the one shown: here a band change on trial that went back.
        setup.onAdapterInfo(apInfo("2.4"))
        assertEquals(ApBand.GHZ_2_4, ApBandText.selected(s.current, setup.info.value))
        // A set-up the adapter refused changed nothing on it: its word stays.
        session.reply = { status(1) }
        assertEquals(WifiLinkSetup.Sent.REFUSED, runBlocking { setup.sendAp(ApBand.GHZ_5) })
        assertEquals(apInfo("2.4"), setup.info.value)
    }

    private companion object {
        const val PREFS = "wifi_link_mode_switch_test"

        /** Made-up networks: the hotspot, and the adapter's own Wi-Fi as its answer to v2 names it. */
        const val HOTSPOT_NAME = "example-hotspot"
        const val HOTSPOT_PASSWORD = "example-pass"
        const val AP_NAME = "CarLink-0000"
        const val AP_PASSWORD = "example-ap-pass"

        fun status(s: Int) = byteArrayOf(Ocbm.MGMT_ACK, Ocbm.MGMT_WIFI_LINK, s.toByte())

        /** MGMT_INFO's `wifi_link` from an adapter with no link (the ROUND 3 CONTRACT's object), and on the AP link. */
        val NO_LINK = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":36}}""")!!

        fun apInfo(band: String) = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"up","ap_band":"$band","ap_channel":6,"band_pending":false}}""")!!

        /** As a round-3 adapter takes a request: v2's ACK names its network, v1's and the clear's are bare. */
        fun taken(body: ByteArray): ByteArray {
            if (body.firstOrNull() != WifiLinkProvisioning.AP_BODY_VERSION) return status(0)
            val n = AP_NAME.toByteArray(Charsets.UTF_8)
            val p = AP_PASSWORD.toByteArray(Charsets.US_ASCII)
            return status(0) + byteArrayOf(n.size.toByte()) + n + byteArrayOf(p.size.toByte()) + p
        }
    }
}
