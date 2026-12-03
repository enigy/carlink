package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ConnectOrder.Route
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SessionRoute.WifiSkip
import com.carlink.link.SetupOverNetwork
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
        assertEquals("Connected over Wi-Fi (hotspot).", WifiLinkText.connectionLine(wifi, SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT)))
        assertTrue(WifiLinkText.connectionLine(wifi, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP)).contains("next connection"))
        // Round 3: Wi-Fi in either mode; before a pick, neither. Not set up here: Carlink uses USB meanwhile (29 Nov), for the
        // set-up, which Android may ask to allow (the owner's truck, 3 Dec).
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. Pick a Wi-Fi link below, then set it up.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI), null),
        )
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. " +
                "Send the hotspot's name and password to the adapter below.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT), null),
        )
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. Set up the adapter's Wi-Fi below.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP), null),
        )
        // The same words with the bridge or without it: the line doesn't ask which.
        assertEquals(
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI), null),
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.WIFI), null, bridgeInstalled = false),
        )
        assertEquals("Over the hotspot \"MyCar\".", WifiLinkText.connectionLine(wifi, null))
        assertEquals("Connected over Wi-Fi (adapter's Wi-Fi).", WifiLinkText.connectionLine(ap, SessionRoute(Route.WIFI, mode = LinkMode.AP)))
        assertTrue(WifiLinkText.connectionLine(ap, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN)).contains("next connection"))
        assertEquals("This head unit joins the adapter's Wi-Fi, \"CarLink-0000\".", WifiLinkText.connectionLine(ap, null))
        assertEquals("This head unit joins the adapter's Wi-Fi.", WifiLinkText.connectionLine(ap.copy(apName = ""), null))
    }

    @Test
    fun `the USB choices read as they always did, but USB direct no longer promises Android asks once`() {
        // Byte for byte the lines before ADDENDUM 24, a driver who never chose Wi-Fi sees nothing new, except USB direct's:
        // Android keeps an OK for one plug-in of the adapter, so it may ask again (3 Dec).
        assertEquals("Through the Carlink USB bridge app.", WifiLinkText.connectionLine(WifiLinkSettings(), null))
        assertEquals(
            "The bridge app isn't installed: Carlink asks Android for the adapter itself.",
            WifiLinkText.connectionLine(WifiLinkSettings(), null, bridgeInstalled = false),
        )
        assertEquals(
            "Carlink opens the adapter itself. Allow USB access when Android asks.",
            WifiLinkText.connectionLine(WifiLinkSettings(link = AdapterLink.USB_DIRECT), null),
        )
        assertEquals(listOf("Wi-Fi", "USB direct", "USB bridge"), AdapterLink.entries.map { it.label })
    }

    @Test
    fun `a send waits for a session, an adapter that has the link, and parked (the dialog checks the name and password)`() {
        assertEquals("Connect to the adapter first.", HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NO_SESSION, parked = true, supported = null, setUp = null))
        assertTrue(HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NOT_SUPPORTED, parked = true, supported = null, setUp = null).contains("firmware"))
        assertEquals("While parked.", HotspotPickerText.summaryLine(null, parked = false, supported = true, setUp = null))
        assertEquals("Enter the hotspot's name.", HotspotDialogFlow.problem("", "example-pass"))
        assertEquals(null, HotspotDialogFlow.problem("MyCar", "example-pass"))
    }

    @Test
    fun `one plain line when the hotspot and the adapter's own Wi-Fi differ, none when they match`() {
        assertNull(WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.LINKED, 36, 36)))
        assertNull(WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.JOINING, 0, 36)))
        val line = WifiLinkText.channelLine(WifiLinkInfo(WifiLinkInfo.State.LINKED, 149, 36))!!
        assertTrue(line.contains("149") && line.contains("36"))
    }

    @Test
    fun `removing without a bridge says Carlink then opens the adapter itself, Android's to allow`() {
        assertEquals(
            "The adapter stops joining \"MyCar\", and Carlink connects over USB. " +
                "This head unit has no USB bridge, so Carlink opens the adapter itself: allow USB access if Android asks.",
            WifiLinkText.removeDialogText("MyCar", bridgeInstalled = false),
        )
        assertEquals("The adapter stops joining \"MyCar\", and Carlink connects over USB.", WifiLinkText.removeDialogText("MyCar", bridgeInstalled = true))
    }

    @Test
    fun `an adapter that still has a link with no key here is offered Remove, which now reaches it, and says so in one line`() {
        // The emulator, 30 Nov: Remove with no session reached only this head unit, and its line promised the adapter's
        // link would go "when it is removed while connected", with no Remove left to do it. Connected, Remove is back.
        val joined = WifiLinkInfo(WifiLinkInfo.State.JOINED, 6, 6, mode = WifiLinkInfo.Mode.HOTSPOT)
        val noLink = WifiLinkInfo(WifiLinkInfo.State.OFF, 0, 36, mode = WifiLinkInfo.Mode.OFF)
        assertEquals(
            "Removed here. The adapter keeps its Wi-Fi link until it is removed while connected.",
            WifiLinkText.removedLine(WifiLinkSetup.Removed.HERE_ONLY),
        )
        assertTrue(WifiLinkText.strayLink(WifiLinkSettings(), joined))
        assertTrue("Wi-Fi chosen again, not set up", WifiLinkText.strayLink(WifiLinkSettings(link = AdapterLink.WIFI), joined))
        assertFalse("its link is this head unit's: the usual Remove", WifiLinkText.strayLink(wifi, joined))
        assertFalse(WifiLinkText.strayLink(WifiLinkSettings(), noLink))
        assertFalse("no session: nothing known of the adapter", WifiLinkText.strayLink(WifiLinkSettings(), null))
        assertEquals(
            "The adapter still has a Wi-Fi link from an earlier set-up, which this head unit doesn't hold: Remove takes it off the " +
                "adapter, and a new set-up replaces it.",
            WifiLinkText.STRAY_LINK,
        )
        assertEquals("The adapter forgets the Wi-Fi link it still has, and Carlink keeps using USB.", WifiLinkText.STRAY_REMOVE_DIALOG)
    }

    @Test
    fun `an adapter whose radio can't join a hotspot says so, and Send isn't offered`() {
        val unsupported = WifiLinkInfo(WifiLinkInfo.State.UNSUPPORTED, 0, 36)
        assertTrue(WifiLinkText.infoLine(unsupported).startsWith("No Wi-Fi link on this adapter's radio"))
        assertEquals(WifiLinkSetup.Sent.NO_STATION, WifiLinkText.blocked(wifiLinkSupported = true, info = unsupported))
        assertEquals(null, WifiLinkText.blocked(wifiLinkSupported = true, info = WifiLinkInfo(WifiLinkInfo.State.JOINED, 36, 36)))
        assertTrue(HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NO_STATION, parked = true, supported = true, setUp = null).contains("Use USB"))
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
        assertEquals(
            "Pick one. Hotspot: the head unit keeps its internet, and the hotspot must be on. " +
                "Adapter's Wi-Fi: no hotspot needed, but no internet for the head unit.",
            none,
        )
        val hotspot = LinkModeText.modeLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT))
        // The owner, 30 Nov: any device may serve the hotspot, the vehicle's own too; the iPhone's switch is an example line.
        val opening =
            "The adapter and this head unit both join a hotspot, so the head unit keeps its internet: a phone's, the vehicle's own, " +
                "or another device's. Turn the hotspot on, and join it in the car's Wi-Fi settings."
        assertTrue(hotspot, hotspot.startsWith(opening))
        assertTrue(hotspot, hotspot.endsWith(" On an iPhone, the hotspot is Settings › Personal Hotspot."))
        assertFalse("no driver is told to turn Maximize Compatibility on (the owner, 28 Nov)", hotspot.contains("Maximize Compatibility"))
        val own = LinkModeText.modeLine(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP))
        assertTrue(own, own.contains("No hotspot needed") && own.contains("no internet"))
        assertEquals("a set-up's own mode reads the same as a pick", own, LinkModeText.modeLine(ap))
    }

    @Test
    fun `the hotspot's set-up text says any device may serve it, with the iPhone's place as an example`() {
        assertEquals(
            "The hotspot's name and Wi-Fi password, as the device serving it shows them: a phone, the vehicle's own hotspot, or another " +
                "device. Only a hash of the password is sent.",
            WifiLinkText.HOTSPOT_BODY,
        )
        assertEquals("For example, an iPhone shows them in Settings › Personal Hotspot.", WifiLinkText.HOTSPOT_EXAMPLE)
        assertEquals(listOf("Hotspot", "Adapter's Wi-Fi"), LinkMode.CHOICES.map { it.label })
    }

    @Test
    fun `while the other mode is picked but not set up, the line says which link Carlink keeps using`() {
        val toHotspot = LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.HOTSPOT))
        assertTrue(toHotspot, toHotspot.endsWith("Until this is set up, Carlink keeps using the adapter's Wi-Fi."))
        val toAp = LinkModeText.modeLine(wifi.copy(pickedMode = LinkMode.AP))
        assertTrue(toAp, toAp.endsWith("Until this is set up, Carlink keeps using the hotspot."))
        assertFalse(LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.AP)).contains("Until"))
    }

    @Test
    fun `a send that replaced the AP link names the adapter's network to forget, so the head unit stays on the hotspot`() {
        assertEquals(
            "Sent. The adapter joins \"MyCar\", and Carlink reconnects there. In the car's Wi-Fi settings, forget \"CarLink-0000\", so the head unit stays on the hotspot.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT_RECONNECTING, "MyCar", leftAp = "CarLink-0000"),
        )
        assertEquals(
            "over USB the forget comes before what gets Wi-Fi back",
            "Sent. The adapter joins \"MyCar\". In the car's Wi-Fi settings, forget the adapter's own Wi-Fi, so the head unit stays on the hotspot. " +
                "This session stays on USB. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "MyCar", leftAp = ""),
        )
        assertEquals(
            "a first send names nothing to forget",
            "Sent. The adapter joins \"MyCar\". This session stays on USB; Reset connection switches to Wi-Fi.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "MyCar", offHotspot = false),
        )
        assertTrue(WifiLinkText.missLine(WifiSkip.NOT_FOUND)!!.contains("not on the adapter's own Wi-Fi"))
        assertEquals(
            "Last look: this head unit was on no Wi-Fi network. Join the hotspot in the car's Wi-Fi settings.",
            WifiLinkText.missLine(WifiSkip.NO_WIFI),
        )
    }

    @Test
    fun `firmware that retired the hotspot mode says so, over a session and over the set-up network`() {
        val line = WifiLinkText.sentLine(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, "MyCar")
        assertEquals("This adapter's firmware doesn't support the hotspot link. Update it, or use the adapter's Wi-Fi.", line)
        assertEquals(line, WifiLinkText.setupNetworkResult(SetupOverNetwork.Result.MODE_NOT_SUPPORTED, "MyCar"))
    }

    @Test
    fun `the hotspot link's lines follow the adapter's mode`() {
        val apMode = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"linked","ap_band":"2.4","ap_channel":6,"band_pending":false}}""")!!
        assertEquals("The adapter is set up for its own Wi-Fi. Send moves it to the hotspot.", WifiLinkText.infoLine(apMode))
        val none = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":6}}""")!!
        assertEquals("The adapter has no Wi-Fi link.", WifiLinkText.infoLine(none))
        assertEquals("a hotspot link round 2's firmware removed", "The adapter has no Wi-Fi link. Send the hotspot again.", WifiLinkText.infoLine(none, setUp = true))
        val joined = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}}""")!!
        assertEquals(listOf("The adapter is on the hotspot."), WifiLinkText.stateLines(wifi, joined, null, null, true))
        // The AP link set up, the hotspot picked: the AP link's last look is not the hotspot's.
        assertTrue(WifiLinkText.stateLines(ap.copy(pickedMode = LinkMode.HOTSPOT), null, WifiSkip.NOT_FOUND, null, true).isEmpty())
    }

    @Test
    fun `the hotspot link's last look names its cause, and a USB-only start the adapter reports is said with the road`() {
        assertEquals(
            "Last look: this head unit was on another Wi-Fi network, not the hotspot. Join the hotspot in the car's Wi-Fi settings.",
            WifiLinkText.missLine(WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "Last look: the adapter is there, but its Wi-Fi link is off: USB was used in this adapter start. Reset connection gets Wi-Fi back.",
            WifiLinkText.missLine(WifiSkip.DOOR_CLOSED),
        )
        assertEquals("Last look: the adapter refused this head unit's key. Send the hotspot again.", WifiLinkText.missLine(WifiSkip.KEY_REFUSED))
        assertNull(WifiLinkText.missLine(WifiSkip.NOT_SET_UP))
        val usbOnly = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6,"usb_only":true}}""")!!
        assertEquals("not twice: the road's line says it", listOf("The adapter is on the hotspot."), WifiLinkText.stateLines(wifi, usbOnly, null, Route.USB_BRIDGE, true))
        val onUsb = SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND)
        assertEquals(
            "Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. The adapter's Wi-Fi link is off because USB is in use. " +
                "Reset connection gets Wi-Fi back.",
            WifiLinkText.connectionLine(wifi, onUsb, usbOnly = usbOnly.usbOnly),
        )
        assertEquals(
            "older firmware says nothing of it",
            "Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. Reset connection gets Wi-Fi back.",
            WifiLinkText.connectionLine(wifi, onUsb, usbOnly = null),
        )
    }

    @Test
    fun `with no network to go by, a typed apostrophe becomes the iPhone's curly one and nothing else changes`() {
        assertEquals("Sam\u2019s iPhone", WifiLinkProvisioning.hotspotName("Sam's iPhone"))
        assertEquals("Sam\u2019s iPhone", WifiLinkProvisioning.hotspotName("Sam\u2019s iPhone"))
        assertEquals("plain-name_5G", WifiLinkProvisioning.hotspotName("plain-name_5G"))
        assertEquals(14, WifiLinkProvisioning.hotspotName("Sam's iPhone").toByteArray(Charsets.UTF_8).size)
    }

    @Test
    fun `on the hotspot the adapter was sent with the other apostrophe, Settings says so and asks for the hotspot again`() {
        val sent = wifi.copy(ssid = "Test\u2019s Hotspot")
        val joining = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"joining","channel":0,"ap_channel":6}}""")!!
        val looking = "The adapter is looking for the hotspot."
        assertEquals(
            listOf(
                looking,
                "This head unit is on \"Test's Hotspot\", but the adapter was sent \"Test\u2019s Hotspot\": the apostrophes differ, so it can't join. " +
                    "Send the hotspot again.",
                "Last look: the adapter didn't answer on Wi-Fi. Check that the head unit is on the hotspot, not on the adapter's own Wi-Fi.",
            ),
            WifiLinkText.stateLines(sent, joining, WifiSkip.NOT_FOUND, Route.USB_BRIDGE, true, onNetwork = "Test's Hotspot"),
        )
        assertEquals("the same bytes", listOf(looking), WifiLinkText.stateLines(sent, joining, null, null, true, onNetwork = "Test\u2019s Hotspot"))
        assertEquals("another network", listOf(looking), WifiLinkText.stateLines(sent, joining, null, null, true, onNetwork = "Other Network"))
        assertEquals("no name read", listOf(looking), WifiLinkText.stateLines(sent, joining, null, null, true, onNetwork = null))
        assertTrue("linked over Wi-Fi", WifiLinkText.stateLines(sent, null, null, Route.WIFI, true, onNetwork = "Test's Hotspot").isEmpty())
        assertEquals(
            "An apostrophe is written the way the hotspot's name has it (\u2019 or ') when this head unit is on the hotspot or sees it, " +
                "otherwise the way an iPhone's name has it (\u2019).",
            WifiLinkText.APOSTROPHE_NOTE,
        )
    }

    @Test
    fun `there is something to remove only with a link held here, set up or kept for USB, or one the adapter has with no key here`() {
        // The owner, 1 Dec (A4): with none of these Remove is greyed out.
        assertFalse(WifiLinkText.removable(WifiLinkSettings(link = AdapterLink.WIFI), stray = false))
        assertFalse(WifiLinkText.removable(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP), stray = false))
        assertTrue(WifiLinkText.removable(wifi, stray = false))
        assertTrue("a key this head unit can't read is still held here", WifiLinkText.removable(wifi.copy(keyUnreadable = true), stray = false))
        assertTrue(WifiLinkText.removable(ap.copy(link = AdapterLink.USB_BRIDGE, remembered = true), stray = false))
        assertTrue(WifiLinkText.removable(WifiLinkSettings(), stray = true))
        // Greyed out, it says what Remove does in the mode chosen.
        assertEquals(ApLinkText.REMOVE_SUBTITLE, WifiLinkText.removeSubtitle(WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP), stray = false))
        assertEquals(WifiLinkText.REMOVE_SUBTITLE, WifiLinkText.removeSubtitle(WifiLinkSettings(link = AdapterLink.WIFI), stray = false))
    }

    @Test
    fun `a set-up kept while USB was chosen says Carlink sets it up again by itself, and what Remove then forgets`() {
        // The owner, 1 Dec (A3): the adapter's link removed for USB, the set-up kept here, Wi-Fi chosen again.
        val kept = wifi.copy(mode = LinkMode.HOTSPOT, pskKept = true, remembered = true)
        assertEquals("Carlink sets Wi-Fi up again at the next connection — using USB.", WifiLinkText.connectionLine(kept, null))
        assertEquals(
            "Carlink sets Wi-Fi up again at the next connection — connected over USB (bridge).",
            WifiLinkText.connectionLine(kept, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP)),
        )
        assertEquals(
            "Connected over USB (bridge) — Carlink sets Wi-Fi up again at the next connection",
            RouteText.cardLine(kept, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP), bridgeInstalled = true),
        )
        assertFalse("nothing to send by hand", LinkModeText.modeLine(kept).contains(RouteText.HOTSPOT_JOIN_NOT_ENOUGH))
        // On USB: the road's own line, and under Remove what it forgets.
        assertEquals("Through the Carlink USB bridge app.", WifiLinkText.connectionLine(kept.copy(link = AdapterLink.USB_BRIDGE), null))
        val forgets = "Carlink forgets the Wi-Fi set-up it keeps for when Wi-Fi is chosen again."
        assertEquals(forgets, WifiLinkText.REMEMBERED_REMOVE)
        assertEquals(forgets, WifiLinkText.removeSubtitle(kept.copy(link = AdapterLink.USB_BRIDGE), stray = false))
        assertEquals(forgets, WifiLinkText.removeSubtitle(ap.copy(remembered = true, band = null), stray = false))
        // Sent again and taken: the one line, then the approved words for the session on USB.
        assertEquals("Wi-Fi set up again as it was. This session stays on USB; Reset connection switches to Wi-Fi.", WifiLinkText.RESTORED)
    }

    @Test
    fun `a hotspot send taken over USB says Carlink restarts CarPlay itself while it does, and the send alone once it's over`() {
        // The owner, 2 Dec: no more going to Reset connection after the send (LinkRestart).
        val taken = WifiLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.RESET), "Test Hotspot 0000")
        assertEquals("Sent. The adapter joins \"Test Hotspot 0000\". Restarting CarPlay to use the Wi-Fi link.", taken.line(LinkRestart.Status.RESTARTING))
        assertEquals("Sent. The adapter joins \"Test Hotspot 0000\".", taken.line(null))
        // Off the hotspot: the join first, then CarPlay restarts by itself; with the AP link it replaced, that network to forget.
        val waits = WifiLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.AFTER_JOIN), "Test Hotspot 0000", "CarLink-0000")
        assertEquals(
            "Sent. The adapter joins \"Test Hotspot 0000\". In the car's Wi-Fi settings, forget \"CarLink-0000\", so the head unit stays on the " +
                "hotspot. Join the hotspot in the car's Wi-Fi settings; CarPlay then restarts on the Wi-Fi link by itself.",
            waits.line(LinkRestart.Status.AFTER_JOIN, offLink = true),
        )
        // A wait that ended with no restart: the words by hand, by where the head unit is now.
        assertEquals(WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "Test Hotspot 0000", "CarLink-0000", offHotspot = true), waits.line(LinkRestart.Status.BY_HAND, true))
        assertEquals(
            "Sent. The adapter joins \"Test Hotspot 0000\". In the car's Wi-Fi settings, forget \"CarLink-0000\", so the head unit stays on the " +
                "hotspot. This session stays on USB; Reset connection switches to Wi-Fi.",
            waits.line(LinkRestart.Status.BY_HAND, offLink = false),
        )
        assertEquals("nothing of the network where it is logged", "SetUpOutcome(not shown)", taken.toString())
    }

    @Test
    fun `a send with no restart of Carlink's own words its outcome as before - on a call, Reset connection's hint`() {
        for (none in listOf(LinkRestart.Outcome.CALL, LinkRestart.Outcome.NOT_PARKED, LinkRestart.Outcome.ALREADY)) {
            val o = WifiLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, none), "Test Hotspot 0000", offHotspot = false)
            for (status in listOf(null, LinkRestart.Status.BY_HAND)) {
                assertEquals("$none", "Sent. The adapter joins \"Test Hotspot 0000\". This session stays on USB; Reset connection switches to Wi-Fi.", o.line(status))
            }
        }
        val refused = WifiLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.REFUSED, LinkRestart.Outcome.NOT_TAKEN), "Test Hotspot 0000")
        assertEquals("The adapter refused these settings.", refused.line(null))
        val overWifi = WifiLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT_RECONNECTING, LinkRestart.Outcome.NOT_NEEDED), "Test Hotspot 0000")
        assertEquals("Sent. The adapter joins \"Test Hotspot 0000\", and Carlink reconnects there.", overWifi.line(null))
    }

    @Test
    fun `the kept set-up sent again for Wi-Fi chosen says where Carlink's own restart stands, and the way by hand without one`() {
        val hotspot = wifi.copy(mode = LinkMode.HOTSPOT)
        assertEquals(
            "Wi-Fi set up again as it was. Restarting CarPlay to use the Wi-Fi link.",
            WifiLinkText.setUpOutcome(null, restored = true, hotspot, LinkRestart.Status.RESTARTING),
        )
        assertEquals(
            "Wi-Fi set up again as it was. Join the hotspot in the car's Wi-Fi settings; CarPlay then restarts on the Wi-Fi link by itself.",
            WifiLinkText.setUpOutcome(null, restored = true, hotspot, LinkRestart.Status.AFTER_JOIN),
        )
        assertEquals(
            "Wi-Fi set up again as it was. Join the adapter's Wi-Fi in the car's Wi-Fi settings; CarPlay then restarts on the Wi-Fi link by itself.",
            WifiLinkText.setUpOutcome(null, restored = true, ap, LinkRestart.Status.AFTER_JOIN),
        )
        assertEquals("a wait that ended with none", WifiLinkText.RESTORED, WifiLinkText.setUpOutcome(null, restored = true, hotspot, LinkRestart.Status.BY_HAND))
        assertEquals("none at all", WifiLinkText.RESTORED, WifiLinkText.setUpOutcome(null, restored = true, hotspot))
        assertEquals("the driver's own last outcome first", "Removed.", WifiLinkText.setUpOutcome("Removed.", restored = true, hotspot, LinkRestart.Status.RESTARTING))
        assertNull(WifiLinkText.setUpOutcome(null, restored = false, hotspot, LinkRestart.Status.RESTARTING))
        // Under the choice with a session on USB, the same in the road's line (RouteTextTest).
        assertEquals(
            "Connected over USB (bridge) — Wi-Fi from the next connection. Restarting CarPlay to use the Wi-Fi link.",
            WifiLinkText.connectionLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN), restart = LinkRestart.Status.RESTARTING),
        )
    }
}
