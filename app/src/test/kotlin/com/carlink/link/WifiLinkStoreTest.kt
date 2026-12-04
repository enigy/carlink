package com.carlink.link

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.carlink.ocbm.ApNetwork
import com.carlink.ocbm.OcbwLink
import com.carlink.ocbm.toHex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The Wi-Fi link's settings survive a restart, and the link key is kept sealed, never in plain preferences. */
@RunWith(RobolectricTestRunner::class)
class WifiLinkStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    private fun store(sealer: LinkKeySealer = FakeSealer()) = WifiLinkStore(context, sealer, PREFS)

    @Test
    fun `USB by default, and the choice is kept across a restart`() {
        assertEquals(AdapterLink.USB_BRIDGE, store().current.link)
        assertTrue(store().current.bridgeNeeded)
        store().setLink(AdapterLink.WIFI)
        val again = store()
        assertEquals(AdapterLink.WIFI, again.current.link)
        assertFalse("chosen but not set up", again.current.wifiActive)
        assertFalse("Wi-Fi chosen: no screen asks for the bridge", again.current.bridgeNeeded)
    }

    @Test
    fun `a set-up the adapter took is kept, its key sealed and opened again after a restart`() {
        val key = OcbwLink.random32()
        store().apply {
            setLink(AdapterLink.WIFI)
            setUp(key, "MyCar")
        }
        val again = store()
        assertTrue(again.current.wifiActive)
        assertEquals("MyCar", again.current.ssid)
        assertArrayEquals(key, again.linkKey())
        assertArrayEquals("a send again keeps the key", key, again.keyForSending())
        val kept =
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .all
                .values
                .map { it.toString() }
        assertFalse("the key is never in plain preferences", kept.any { it.contains(key.toHex(), ignoreCase = true) })
        assertEquals(1, kept.count { it.length > key.size }) // the sealed text, and nothing else of that size
    }

    @Test
    fun `the last address is remembered, and forgotten when the hotspot changes`() {
        val s = store()
        s.setUp(OcbwLink.random32(), "MyCar")
        s.rememberAddress("192.0.2.10", OcbwLink.PORT)
        assertEquals("192.0.2.10", store().current.lastHost)
        s.setUp(s.linkKey()!!, "OtherCar")
        assertNull(store().current.lastHost)
    }

    @Test
    fun `a link sent again, the same one, forgets the last address too, on either mode`() {
        val s = store()
        s.setUp(OcbwLink.random32(), "MyCar")
        s.rememberAddress("192.0.2.10", OcbwLink.PORT)
        s.setUp(s.linkKey()!!, "MyCar")
        assertNull("30 Nov: an old address is never tried for a link sent anew", store().current.lastHost)
        s.setUpAp(s.linkKey()!!, ApBand.GHZ_2_4, null)
        s.rememberAddress("192.0.2.1", OcbwLink.PORT)
        s.setUpAp(s.linkKey()!!, ApBand.GHZ_2_4, null)
        assertNull(store().current.lastHost)
    }

    @Test
    fun `a key this head unit can no longer open reads as not set up`() {
        store().apply {
            setLink(AdapterLink.WIFI)
            setUp(OcbwLink.random32(), "MyCar")
        }
        val lost = store(FakeSealer(broken = true))
        assertNull(lost.linkKey())
        assertTrue(lost.current.keyUnreadable)
        assertFalse(lost.current.setUp)
        assertTrue(store(FakeSealer(broken = true)).current.keyUnreadable)
        assertNotNull("a new key is made to send", lost.keyForSending())
    }

    @Test
    fun `Remove forgets the key, the hotspot and the address, and goes back to USB`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUp(OcbwLink.random32(), "MyCar")
        s.rememberAddress("192.0.2.10", OcbwLink.PORT)
        s.forget()
        val again = store()
        assertEquals(WifiLinkSettings(link = AdapterLink.USB_BRIDGE), again.current)
        assertNull(again.linkKey())
    }

    @Test
    fun `an unknown stored code reads as USB`() {
        assertEquals(AdapterLink.USB_BRIDGE, AdapterLink.fromCode("carrier pigeon"))
        assertEquals(AdapterLink.WIFI, AdapterLink.fromCode("wifi"))
    }

    @Test
    fun `a KeyStore failing for now keeps the key, and only a definite failure marks it unreadable`() {
        val sealer = FakeSealer()
        val s = WifiLinkStore(context, sealer, PREFS)
        val key = OcbwLink.random32()
        s.setUp(key, "MyCar")
        sealer.unavailable = true
        assertNull(s.linkKey())
        assertNull("no new key replaces one that can't be read just now", s.keyForSending())
        assertFalse(s.current.keyUnreadable)
        assertFalse("a seal that fails keeps nothing", s.setUp(OcbwLink.random32(), "OtherCar"))
        assertEquals("MyCar", s.current.ssid)
        sealer.unavailable = false
        assertArrayEquals("readable again on the next try", key, s.linkKey())
        assertNull(WifiLinkStore(context, FakeSealer(broken = true), PREFS).linkKey())
        assertTrue(WifiLinkStore(context, FakeSealer(), PREFS).current.keyUnreadable)
    }

    // ---- The AP link (ADDENDUM 24) ----

    private val network = ApNetwork("CarLink-0000", "example-pass")

    @Test
    fun `the AP link's set-up is kept across a restart, the key and the network's password only sealed`() {
        val key = OcbwLink.random32()
        store().apply {
            setLink(AdapterLink.WIFI)
            assertTrue(setUpAp(key, ApBand.GHZ_5, network))
        }
        val again = store()
        assertTrue(again.current.wifiActive)
        assertTrue(again.current.apLink)
        assertEquals(LinkMode.AP, again.current.mode)
        assertEquals(ApBand.GHZ_5, again.current.band)
        assertEquals("CarLink-0000", again.current.apName)
        assertTrue(again.current.apPasswordKept)
        assertEquals("example-pass", again.apPassword())
        assertArrayEquals(key, again.linkKey())
        assertEquals("the AP link names no hotspot", "", again.current.ssid)
        val kept =
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .all
                .values
                .map { it.toString() }
        assertFalse("the key is never in plain preferences", kept.any { it.contains(key.toHex(), ignoreCase = true) })
        assertFalse("nor the network's password", kept.any { it.contains("example-pass") })
        assertEquals("the two sealed texts, and nothing else of that size", 2, kept.count { it.length > key.size })
    }

    @Test
    fun `a set-up whose answer named no network holds the key, with no name or password`() {
        val s = store()
        assertTrue(s.setUpAp(OcbwLink.random32(), ApBand.GHZ_2_4, null))
        assertTrue(store().current.apLink)
        assertEquals("", store().current.apName)
        assertFalse(store().current.apPasswordKept)
        assertNull(store().apPassword())
    }

    @Test
    fun `no band until the driver picks one, the pick kept, and an AP set-up keeps the band the adapter took in its place`() {
        assertNull("none presumed for a new set-up (the owner, 28 Nov)", store().current.pickedBand)
        assertNull(store().current.band)
        store().pickBand(ApBand.GHZ_5)
        assertEquals("kept across a restart", ApBand.GHZ_5, store().current.pickedBand)
        assertNull("a pick sets nothing up", store().current.band)
        assertTrue(store().setUpAp(OcbwLink.random32(), ApBand.GHZ_5, network))
        assertEquals(ApBand.GHZ_5, store().current.band)
        assertNull("the pick gives way to the set-up", store().current.pickedBand)
        assertEquals(ApBand.GHZ_2_4, ApBand.ofCode("2.4"))
        assertNull("no band this Carlink doesn't know, and no default", ApBand.ofCode("6"))
        assertNull(ApBand.ofCode(null))
        assertEquals(listOf("2.4 GHz", "5 GHz"), ApBand.entries.map { it.label })
    }

    @Test
    fun `a band an earlier build kept beside no AP link was a pick never sent, so it reads as no band`() {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs.edit().putString("ap_band", "2.4").commit()
        assertNull(store().current.band)
        assertNull(store().current.pickedBand)
        // Beside an AP link it is the band the adapter took at that set-up, as it always was then.
        prefs
            .edit()
            .putString("mode", "ap")
            .putString("link_key_sealed_v1", FakeSealer().seal(OcbwLink.random32()))
            .commit()
        assertEquals(ApBand.GHZ_2_4, store().current.band)
        assertNull(store().current.pickedBand)
    }

    @Test
    fun `a hotspot set-up from before ADDENDUM 24 reads as the hotspot link, and the AP link's set-up replaces it`() {
        val key = OcbwLink.random32()
        // What an earlier build kept: the hotspot's name and the sealed key, and no mode.
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString("ssid", "MyCar")
            .putString("link_key_sealed_v1", FakeSealer().seal(key))
            .commit()
        val legacy = store().current
        assertEquals(LinkMode.HOTSPOT, legacy.mode)
        assertTrue(legacy.setUp)
        assertFalse(legacy.apLink)
        val s = store()
        assertTrue(s.setUpAp(s.linkKey()!!, ApBand.GHZ_2_4, network))
        val now = store().current
        assertTrue(now.apLink)
        assertEquals("", now.ssid)
        assertArrayEquals("the key the adapter holds is kept", key, store().linkKey())
    }

    @Test
    fun `Remove forgets the AP link's network, password and band too, and the band picked next`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUpAp(OcbwLink.random32(), ApBand.GHZ_5, network)
        s.pickBand(ApBand.GHZ_2_4)
        s.rememberAddress("192.0.2.1", OcbwLink.PORT)
        s.forget()
        val again = store()
        assertEquals(WifiLinkSettings(link = AdapterLink.USB_BRIDGE), again.current)
        assertNull(again.apPassword())
        assertTrue(
            "nothing of the link is left in the preferences",
            context
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .all.keys == setOf("link"),
        )
    }

    @Test
    fun `a password this head unit can no longer open is not shown, and the key's state is not touched by it`() {
        store().setUpAp(OcbwLink.random32(), ApBand.GHZ_2_4, network)
        val lost = store(FakeSealer(broken = true))
        assertNull(lost.apPassword())
        assertFalse(lost.current.keyUnreadable)
    }

    @Test
    fun `a KeyStore that can't seal keeps nothing of an AP set-up`() {
        val sealer = FakeSealer()
        val s = WifiLinkStore(context, sealer, PREFS)
        sealer.unavailable = true
        assertFalse(s.setUpAp(OcbwLink.random32(), ApBand.GHZ_2_4, network))
        assertFalse(s.current.setUp)
        assertFalse(store().current.keyStored)
    }

    // ---- A USB road doesn't cost the set-up (the owner, 1 Dec, A3) ----

    private val unit = AdapterUnit.of(mapOf("serial" to "EXAMPLE-SERIAL-1", "wifi_mac" to "02:ab:cd:00:00:01"))!!
    private val psk = "be4cbfcacec4b51114dc535b98afb2ca9a6e97c2d6f29af8d82e2f5769b06cac"

    private fun prefsText() =
        context
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .all
            .values
            .map { it.toString() }

    @Test
    fun `the hotspot's WPA key the set-up sent is kept only sealed, with the adapter it went to, so it can be sent again`() {
        val key = OcbwLink.random32()
        store().apply {
            setLink(AdapterLink.WIFI)
            assertTrue(setUp(key, "example-hotspot", psk, unit))
        }
        val again = store()
        assertTrue(again.current.pskKept)
        assertTrue(again.current.resendable)
        assertEquals(unit, again.current.unit)
        assertEquals(psk, (again.psk() as LinkKeySealer.Opened.Key).bytes.toString(Charsets.US_ASCII))
        assertFalse("never in plain preferences", prefsText().any { it.contains(psk) })
        assertFalse("nor the adapter's identifiers", prefsText().any { it.contains("EXAMPLE-SERIAL-1") || it.contains("02:ab:cd") })
        // A hotspot set up before 1 Dec kept no WPA key: it can't be sent again as it was.
        assertTrue(store().setUp(key, "example-hotspot"))
        assertFalse(store().current.pskKept)
        assertFalse(store().current.resendable)
        assertEquals(LinkKeySealer.Opened.Gone, store().psk())
        // The AP link sends no WPA key, and its band is all it needs besides the key.
        assertTrue(store().setUpAp(key, ApBand.GHZ_2_4, network, unit))
        assertFalse(store().current.pskKept)
        assertTrue(store().current.resendable)
    }

    @Test
    fun `a set-up kept for USB survives a restart, sets nothing up meanwhile, and is set up again as it was`() {
        val key = OcbwLink.random32()
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUp(key, "example-hotspot", psk, unit)
        s.rememberAddress("192.0.2.10", OcbwLink.PORT)
        s.setLink(AdapterLink.USB_BRIDGE)
        assertTrue("the adapter still holds it until a session removes it", s.current.setUp)
        s.rememberForUsb()
        val kept = store().current
        assertTrue(kept.remembered)
        assertFalse("the adapter has no link meanwhile", kept.setUp)
        assertTrue("still something to remove here", kept.keyStored)
        assertEquals(LinkMode.HOTSPOT, kept.modeChoice)
        assertNull("an old address isn't tried for a link sent anew", kept.lastHost)
        assertEquals("example-hotspot", kept.ssid)
        assertArrayEquals(key, store().linkKey())
        store().apply {
            setLink(AdapterLink.WIFI)
            restored()
        }
        val now = store().current
        assertFalse(now.remembered)
        assertTrue(now.wifiActive)
        assertTrue(now.hotspotLink)
        assertEquals(psk, (store().psk() as LinkKeySealer.Opened.Key).bytes.toString(Charsets.US_ASCII))
    }

    @Test
    fun `the AP link kept for USB keeps the band to send again, and its answer names the network again`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUpAp(OcbwLink.random32(), ApBand.GHZ_5, network, unit)
        s.setLink(AdapterLink.USB_DIRECT)
        s.rememberForUsb(ApBand.GHZ_2_4)
        assertEquals("the band the adapter ran, sent again", ApBand.GHZ_2_4, store().current.band)
        assertTrue(store().current.resendable)
        store().restored(ApNetwork("CarLink-0001", "other-pass"))
        assertEquals("CarLink-0001", store().current.apName)
        assertEquals("other-pass", store().apPassword())
        assertTrue(store().current.apLink)
    }

    @Test
    fun `a kept set-up that can't be sent again is forgotten, the road and its mode and band kept for a new set-up`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUpAp(OcbwLink.random32(), ApBand.GHZ_2_4, network, unit)
        s.rememberForUsb(ApBand.GHZ_2_4)
        s.dropRemembered()
        val now = store().current
        assertEquals(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP, pickedBand = ApBand.GHZ_2_4), now)
        assertFalse(now.setUp)
        assertNull(store().linkKey())
        assertNull(store().apPassword())
        val left = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys
        assertEquals("nothing of the link is left but the road and the picks", setOf("link", "picked_mode", "picked_band"), left)
    }

    @Test
    fun `Remove forgets a kept set-up too, and leaves a USB road as it is`() {
        val s = store()
        s.setLink(AdapterLink.WIFI)
        s.setUp(OcbwLink.random32(), "example-hotspot", psk, unit)
        s.setLink(AdapterLink.USB_DIRECT)
        s.rememberForUsb()
        s.forget()
        assertEquals(WifiLinkSettings(link = AdapterLink.USB_DIRECT), store().current)
        assertEquals(LinkKeySealer.Opened.Gone, store().psk())
        assertEquals(setOf("link"), context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys)
    }

    @Test
    fun `a session over the Wi-Fi link names the adapter the set-up is for, and a new set-up replaces it`() {
        val s = store()
        s.setUp(OcbwLink.random32(), "example-hotspot", psk)
        assertNull("a set-up over the set-up network didn't know it", s.current.unit)
        s.noteUnit(unit)
        assertEquals(unit, store().current.unit)
        s.setUpAp(s.linkKey()!!, ApBand.GHZ_2_4, null)
        assertNull("a set-up that didn't know its adapter keeps none", store().current.unit)
    }

    private companion object {
        const val PREFS = "wifi_link_store_test"
    }
}
