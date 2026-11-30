package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ConnectOrder.Route
import com.carlink.link.LinkMode
import com.carlink.link.SessionRoute
import com.carlink.link.SessionRoute.WifiSkip
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiBoxSearch
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.ocbm.WifiLinkInfo
import com.carlink.ocbm.WifiLinkProvisioning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Settings › Adapter connection's words: how Carlink reaches the adapter, what stands in a send's way, the channel line. */
class WifiLinkTextTest {
    private val wifi = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "MyCar", keyStored = true)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = "CarLink-0000", apPasswordKept = true)

    @Test
    fun `the line under the choice says how Carlink reaches the adapter`() {
        assertEquals("Through the Carlink USB bridge app.", WifiLinkText.connectionLine(WifiLinkSettings(), null))
        assertTrue(WifiLinkText.connectionLine(WifiLinkSettings(), null, bridgeInstalled = false).contains("asks Android"))
        assertTrue(WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.USB_DIRECT), null).contains("itself"))
        // A session up says its own road (the owner, 29 Nov), with the Wi-Fi link's mode as its choice names it.
        assertEquals("Connected over Wi-Fi (iPhone's hotspot).", WifiLinkText.connectionLine(wifi, SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT)))
        assertTrue(WifiLinkText.connectionLine(wifi, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP)).contains("next connection"))
        // Round 3: Wi-Fi in either mode; before a pick, neither. Not set up here: Carlink uses USB meanwhile (29 Nov).
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB. Pick a Wi-Fi link below, then set it up.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI), null),
        )
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB. Send the hotspot's name and password to the adapter below.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT), null),
        )
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB. Set up the adapter's Wi-Fi below.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP), null),
        )
        assertEquals("Over the iPhone's hotspot \"MyCar\".", WifiLinkText.connectionLine(wifi, null))
        assertEquals("Connected over Wi-Fi (adapter's Wi-Fi).", WifiLinkText.connectionLine(ap, SessionRoute(Route.WIFI, mode = LinkMode.AP)))
        assertTrue(WifiLinkText.connectionLine(ap, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN)).contains("next connection"))
        assertEquals("This head unit joins the adapter's Wi-Fi, \"CarLink-0000\".", WifiLinkText.connectionLine(ap, null))
        assertEquals("This head unit joins the adapter's Wi-Fi.", WifiLinkText.connectionLine(ap.copy(apName = ""), null))
    }

    @Test
    fun `the USB choices read as they always did`() {
        // Byte for byte the lines before ADDENDUM 24: a driver who never chose Wi-Fi sees nothing new.
        assertEquals("Through the Carlink USB bridge app.", WifiLinkText.connectionLine(WifiLinkSettings(), null))
        assertEquals(
            "The bridge app isn't installed: Carlink asks Android for the adapter itself.",
            WifiLinkText.connectionLine(WifiLinkSettings(), null, bridgeInstalled = false),
        )
        assertEquals("Carlink opens the adapter itself. Android asks once.", WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.USB_DIRECT), null))
        assertEquals(listOf("Wi-Fi", "USB direct", "USB bridge"), AdapterLink.entries.map { it.label })
    }

    @Test
    fun `a send waits for a session, an adapter that has the link, parked, and a name and password it can take`() {
        assertEquals("Connect to the adapter first.", WifiLinkText.readyLine(WifiLinkSetup.Sent.NO_SESSION, parked = true, problem = null))
        assertTrue(WifiLinkText.readyLine(WifiLinkSetup.Sent.NOT_SUPPORTED, parked = true, problem = null).contains("firmware"))
        assertEquals("While parked.", WifiLinkText.readyLine(null, parked = false, problem = null))
        assertEquals("Enter the hotspot's name.", WifiLinkText.readyLine(null, parked = true, problem = "Enter the hotspot's name."))
        assertEquals("Ready to send.", WifiLinkText.readyLine(null, parked = true, problem = null))
    }

    @Test
    fun `one plain line when the hotspot and the adapter's own Wi-Fi differ, none when they match`() {
        assertNull(WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.LINKED, 36, 36)))
        assertNull(WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.JOINING, 0, 36)))
        val line = WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.LINKED, 149, 36))!!
        assertTrue(line.contains("149") && line.contains("36"))
    }

    @Test
    fun `removing without a bridge warns that Carlink can't reach the adapter then`() {
        assertTrue(WifiLinkText.removeDialogText("MyCar", bridgeInstalled = false).contains("no USB bridge"))
        assertTrue(!WifiLinkText.removeDialogText("MyCar", bridgeInstalled = true).contains("no USB bridge"))
    }

    @Test
    fun `an adapter whose radio can't join a hotspot says so, and Send isn't offered`() {
        val unsupported = WifiLinkInfo(WifiLinkInfo.State.UNSUPPORTED, 0, 36)
        assertTrue(WifiLinkText.infoLine(unsupported).startsWith("No Wi-Fi link on this adapter's radio"))
        assertEquals(WifiLinkSetup.Sent.NO_STATION, WifiLinkText.blocked(wifiLinkSupported = true, info = unsupported))
        assertEquals(null, WifiLinkText.blocked(wifiLinkSupported = true, info = WifiLinkInfo(WifiLinkInfo.State.JOINED, 36, 36)))
        assertTrue(WifiLinkText.readyLine(WifiLinkSetup.Sent.NO_STATION, parked = true, problem = null).contains("Use USB"))
    }

    @Test
    fun `when no set-up Wi-Fi is found, the line says a used adapter doesn't offer it, and how to reset one`() {
        for (r in listOf(SetupOverNetwork.Result.NOT_JOINED, SetupOverNetwork.Result.NO_ADAPTER)) {
            val line = WifiLinkText.setupNetworkResult(r, "MyCar")
            assertTrue(line, line.contains("used before") && line.contains("OCBM_WIFI_RESET"))
        }
        assertTrue(WifiLinkText.setupNetworkLine(SetupOverNetwork.Phase.IDLE, null, "MyCar").contains("never used"))
    }

    @Test
    fun `the set-up question names the adapter's Bluetooth name, says a list can lag, and folds the network check in`() {
        val readable = WifiLinkText.codeText("2092", "CarLink-Setup-1a2b")
        assertTrue(readable, readable.contains("\"CarLink code 2092\"") && readable.contains("Bluetooth list") && readable.contains("take a moment"))
        assertFalse("a name Carlink could read and check costs no more words", readable.contains("Wi-Fi settings"))
        val unreadable = WifiLinkText.codeText("0007", null)
        assertTrue(unreadable, unreadable.contains("\"CarLink code 0007\"") && unreadable.contains("car's Wi-Fi settings") && unreadable.contains("CarLink-Setup-"))
        assertTrue(WifiLinkText.setupNetworkLine(SetupOverNetwork.Phase.CONFIRMING, null, "MyCar").contains("Bluetooth name"))
    }

    @Test
    fun `a set-up that ends at the question says nothing was sent, and why`() {
        assertTrue(WifiLinkText.setupNetworkResult(SetupOverNetwork.Result.NO_MATCH, "MyCar").contains("another adapter or network answered"))
        for (r in listOf(SetupOverNetwork.Result.NO_MATCH, SetupOverNetwork.Result.NOT_CONFIRMED, SetupOverNetwork.Result.LINK_LOST)) {
            val line = WifiLinkText.setupNetworkResult(r, "MyCar")
            assertTrue(line, line.lowercase().contains("nothing was sent"))
        }
    }

    @Test
    fun `with no mode picked both are described side by side, and each mode says what it needs and costs`() {
        val none = LinkModeText.modeLine(WifiLinkSettings(link = AdapterLink.WIFI))
        assertTrue(none, none.startsWith("Pick one.") && none.contains("iPhone's hotspot") && none.contains("Adapter's Wi-Fi"))
        assertTrue(none, none.contains("keeps its internet") && none.contains("no internet"))
        val hotspot = LinkModeText.modeLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT))
        assertTrue(hotspot, hotspot.contains("keeps its internet") && hotspot.contains("Personal Hotspot"))
        assertFalse("no driver is told to turn Maximize Compatibility on (the owner, 28 Nov)", hotspot.contains("Maximize Compatibility"))
        val own = LinkModeText.modeLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP))
        assertTrue(own, own.contains("No hotspot needed") && own.contains("no internet"))
        assertEquals("a set-up's own mode reads the same as a pick", own, LinkModeText.modeLine(ap))
    }

    @Test
    fun `the hotspot's band is the iPhone's to set, on is 2_4 GHz, off is 5 GHz, and a head unit without 5 GHz likely needs it on`() {
        assertEquals("Hotspot band", LinkModeText.HOTSPOT_BAND_TITLE)
        assertEquals(
            "Set on the iPhone, in Personal Hotspot. Maximize Compatibility on: 2.4 GHz, needed when the head unit has 2.4 GHz Wi-Fi only. " +
                "Off: 5 GHz, if this head unit can join it. The adapter joins either.",
            LinkModeText.hotspotBandLine(fiveGhz = true),
        )
        assertEquals(
            LinkModeText.hotspotBandLine(fiveGhz = true) + " This head unit doesn't report 5 GHz Wi-Fi, so it likely needs Maximize Compatibility on.",
            LinkModeText.hotspotBandLine(fiveGhz = false),
        )
    }

    @Test
    fun `while the other mode is picked but not set up, the line says which link Carlink keeps using`() {
        val toHotspot = LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.HOTSPOT))
        assertTrue(toHotspot, toHotspot.endsWith("Until this is set up, Carlink keeps using the adapter's Wi-Fi."))
        val toAp = LinkModeText.modeLine(wifi.copy(pickedMode = LinkMode.AP))
        assertTrue(toAp, toAp.endsWith("Until this is set up, Carlink keeps using the iPhone's hotspot."))
        assertFalse(LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.AP)).contains("Until"))
    }

    @Test
    fun `a send that replaced the AP link names the adapter's network to forget, so the head unit stays on the hotspot`() {
        assertEquals(
            "Sent. The adapter joins \"MyCar\", and Carlink reconnects there. In the car's Wi-Fi settings, forget \"CarLink-0000\", so the head unit stays on the hotspot.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT_RECONNECTING, "MyCar", leftAp = "CarLink-0000"),
        )
        assertTrue(WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "MyCar", leftAp = "").contains("forget the adapter's own Wi-Fi"))
        assertEquals("a first send names nothing to forget", "Sent. The adapter joins \"MyCar\".", WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "MyCar"))
        assertTrue(WifiLinkText.missLine(WifiBoxSearch.Why.NO_ANSWER).contains("not on the adapter's own Wi-Fi"))
        assertTrue(WifiLinkText.missLine(WifiBoxSearch.Why.NO_WIFI).contains("Join the iPhone's hotspot"))
    }

    @Test
    fun `firmware that retired the hotspot mode says so, over a session and over the set-up network`() {
        val line = WifiLinkText.sentLine(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, "MyCar")
        assertEquals("This adapter's firmware doesn't support the iPhone's hotspot. Update it, or use the adapter's Wi-Fi.", line)
        assertEquals(line, WifiLinkText.setupNetworkResult(SetupOverNetwork.Result.MODE_NOT_SUPPORTED, "MyCar"))
    }

    @Test
    fun `the hotspot link's lines follow the adapter's mode`() {
        val apMode = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"linked","ap_band":"2.4","ap_channel":6,"band_pending":false}}""")!!
        assertEquals("The adapter is set up for its own Wi-Fi. Send moves it to the iPhone's hotspot.", WifiLinkText.infoLine(apMode))
        val none = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":6}}""")!!
        assertEquals("The adapter has no Wi-Fi link.", WifiLinkText.infoLine(none))
        assertEquals("a hotspot link round 2's firmware removed", "The adapter has no Wi-Fi link. Send the hotspot again.", WifiLinkText.infoLine(none, setUp = true))
        val joined = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}}""")!!
        assertEquals(listOf("The adapter is on the hotspot."), WifiLinkText.stateLines(wifi, joined, null, null, true))
        // The AP link set up, the hotspot picked: the AP link's last look is not the hotspot's.
        assertTrue(WifiLinkText.stateLines(ap.copy(pickedMode = LinkMode.HOTSPOT), null, WifiBoxSearch.Why.NO_ANSWER, null, true).isEmpty())
    }

    @Test
    fun `a typed apostrophe becomes the iPhone's curly one and nothing else changes`() {
        assertEquals("Sam\u2019s iPhone", WifiLinkProvisioning.hotspotName("Sam's iPhone"))
        assertEquals("Sam\u2019s iPhone", WifiLinkProvisioning.hotspotName("Sam\u2019s iPhone"))
        assertEquals("plain-name_5G", WifiLinkProvisioning.hotspotName("plain-name_5G"))
        assertEquals(14, WifiLinkProvisioning.hotspotName("Sam's iPhone").toByteArray(Charsets.UTF_8).size)
    }
}
