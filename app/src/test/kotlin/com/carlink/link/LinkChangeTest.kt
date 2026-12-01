package com.carlink.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Which changes of the Wi-Fi link's settings change how Carlink connects, and so start an attempt under the new ones while no
 * session is up (the emulator, 30 Nov: Remove during "USB in 20 s" started nothing), and which connect the same.
 */
class LinkChangeTest {
    private val hotspot = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "example-hotspot", keyStored = true, mode = LinkMode.HOTSPOT)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, band = ApBand.GHZ_2_4, apName = "CarLink-0000")

    @Test
    fun `Remove, a key no longer read, the road, a set-up, the mode and the network each change how Carlink connects`() {
        // Remove forgets everything here, the road with it (WifiLinkStore.forget): USB bridge again.
        assertEquals("the Wi-Fi link was removed", LinkChange.of(hotspot, WifiLinkSettings()))
        assertEquals("the Wi-Fi link was removed", LinkChange.of(ap, WifiLinkSettings()))
        assertEquals("this head unit can no longer read its Wi-Fi link key", LinkChange.of(hotspot, hotspot.copy(keyUnreadable = true)))
        assertEquals("Adapter connection is now USB direct", LinkChange.of(hotspot, hotspot.copy(link = AdapterLink.USB_DIRECT)))
        assertEquals("Adapter connection is now Wi-Fi", LinkChange.of(WifiLinkSettings(), WifiLinkSettings(link = AdapterLink.WIFI)))
        assertEquals("Adapter connection is now USB bridge", LinkChange.of(WifiLinkSettings(link = AdapterLink.WIFI), WifiLinkSettings()))
        assertEquals("the Wi-Fi link was set up", LinkChange.of(WifiLinkSettings(link = AdapterLink.WIFI), hotspot))
        assertEquals("the Wi-Fi link moved to Adapter's Wi-Fi", LinkChange.of(hotspot, ap))
        assertEquals("the Wi-Fi link moved to Hotspot", LinkChange.of(ap, hotspot))
        assertEquals("the Wi-Fi link's network changed", LinkChange.of(hotspot, hotspot.copy(ssid = "another-hotspot")))
        assertEquals("the Wi-Fi link's network changed", LinkChange.of(ap, ap.copy(apName = "CarLink-0001")))
    }

    @Test
    fun `the link removed for USB with its set-up kept, that set-up taken again, or dropped, each change how Carlink connects`() {
        // The owner, 1 Dec (A3).
        val usb = hotspot.copy(link = AdapterLink.USB_BRIDGE, pskKept = true)
        val kept = usb.copy(remembered = true)
        assertEquals("the Wi-Fi link was removed from the adapter for USB, its set-up kept here", LinkChange.of(usb, kept))
        val back = kept.copy(link = AdapterLink.WIFI)
        assertEquals("Adapter connection is now Wi-Fi", LinkChange.of(kept, back))
        assertEquals("the Wi-Fi link was set up again as it was", LinkChange.of(back, back.copy(remembered = false)))
        assertEquals("the Wi-Fi link was removed", LinkChange.of(back, WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT)))
    }

    @Test
    fun `an address kept, or the driver's pick of a mode or a band, connects the same and starts nothing`() {
        assertNull(LinkChange.of(hotspot, hotspot))
        assertNull(LinkChange.of(hotspot, hotspot.copy(lastHost = "192.0.2.1")))
        assertNull("the pick sends nothing until its set-up is taken", LinkChange.of(hotspot, hotspot.copy(pickedMode = LinkMode.AP)))
        assertNull(LinkChange.of(ap, ap.copy(pickedBand = ApBand.GHZ_5)))
        val chosen = WifiLinkSettings(link = AdapterLink.WIFI)
        assertNull("Wi-Fi chosen, not set up: a pick connects the same (USB)", LinkChange.of(chosen, chosen.copy(pickedMode = LinkMode.HOTSPOT)))
    }
}
