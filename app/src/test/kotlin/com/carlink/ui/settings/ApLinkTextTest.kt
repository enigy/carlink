package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ApBand
import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute.WifiSkip
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.ocbm.WifiLinkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The AP link's words (ADDENDUM 24): the set-up, the band, the network to join, and what the adapter says. */
class ApLinkTextTest {
    private val wifi = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "MyCar", keyStored = true)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = "CarLink-0000", apPasswordKept = true)

    /** MGMT_INFO's `wifi_link` on the AP link (ADDENDUM 24 item 9). */
    private fun apInfo(
        state: String,
        band: String?,
        channel: Int,
    ) = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"$state",${band?.let { "\"ap_band\":\"$it\"," }.orEmpty()}"ap_channel":$channel}}""")!!

    @Test
    fun `the AP link says plainly that the head unit has no internet over the adapter's network, and how to join it`() {
        assertEquals("The head unit has no internet over this network.", ApLinkText.NO_INTERNET)
        assertTrue(ApLinkText.JOIN_STEPS.first().contains("car's Wi-Fi settings"))
        assertTrue(ApLinkText.JOIN_STEPS.last().contains("finds the adapter"))
        assertTrue(ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, null).contains("car's Wi-Fi settings"))
        assertTrue(ApLinkText.setupNetworkLine(SetupOverNetwork.Phase.DONE, SetupOverNetwork.Result.SENT).contains("join the adapter's Wi-Fi"))
    }

    @Test
    fun `the AP link's set-up waits for a session and parked, and a refusal by old firmware says to update it`() {
        assertEquals(WifiLinkSetup.Sent.NO_SESSION, ApLinkText.blocked(null))
        assertEquals(WifiLinkSetup.Sent.NOT_SUPPORTED, ApLinkText.blocked(false))
        assertNull(ApLinkText.blocked(true))
        assertEquals("Connect to the adapter first.", ApLinkText.readyLine(WifiLinkSetup.Sent.NO_SESSION, parked = true))
        assertEquals("While parked.", ApLinkText.readyLine(null, parked = false))
        assertTrue(ApLinkText.readyLine(null, parked = true).contains("name and password"))
        val old = WifiLinkInfo(WifiLinkInfo.State.JOINED, 36, 36)
        assertTrue(ApLinkText.sentLine(WifiLinkSetup.Sent.REFUSED, old).contains("Update it"))
        // The adapter refuses a v2 for a moment while it can't yet say its network (notes/ocbm.md): a try later may work.
        assertEquals("The adapter refused. Try again in a moment.", ApLinkText.sentLine(WifiLinkSetup.Sent.REFUSED, apInfo("up", "2.4", 6)))
        assertEquals("The adapter refused. Try again in a moment.", ApLinkText.sentLine(WifiLinkSetup.Sent.REFUSED, null))
    }

    @Test
    fun `the set-up waits for a band the driver picks, and says so under Set up and under the set-up network's row`() {
        assertEquals("Pick a band above first.", ApLinkText.readyLine(null, parked = true, bandChosen = false))
        assertEquals("the session first", "Connect to the adapter first.", ApLinkText.readyLine(WifiLinkSetup.Sent.NO_SESSION, parked = true, bandChosen = false))
        assertEquals("then parked", "While parked.", ApLinkText.readyLine(null, parked = false, bandChosen = false))
        assertTrue(ApLinkText.readyLine(null, parked = true, bandChosen = true).contains("name and password"))
        val idle = ApLinkText.setupNetworkLine(SetupOverNetwork.Phase.IDLE, null, bandChosen = false)
        assertTrue(idle, idle.startsWith("No other way to the adapter?") && idle.endsWith(" Pick a band above first."))
        assertFalse(ApLinkText.setupNetworkLine(SetupOverNetwork.Phase.IDLE, null).contains("Pick a band"))
        assertFalse("not while a set-up runs", ApLinkText.setupNetworkLine(SetupOverNetwork.Phase.EXCHANGING, null, bandChosen = false).contains("Pick a band"))
    }

    @Test
    fun `a band change says the adapter goes back by itself after 3 minutes, in the dialog, after it, and while on trial`() {
        // notes/ocbm.md, ROUND 2: "The adapter goes back to 2.4 GHz by itself after 3 minutes if this head unit can't reach it on 5 GHz."
        assertEquals("The adapter goes back to 2.4 GHz by itself after 3 minutes if this head unit can't reach it on 5 GHz.", ApBandText.trialLine(ApBand.GHZ_5))
        assertEquals("The adapter goes back to 5 GHz by itself after 3 minutes if this head unit can't reach it on 2.4 GHz.", ApBandText.trialLine(ApBand.GHZ_2_4))
        assertTrue(ApBandText.dialogText(ApBand.GHZ_5).endsWith(ApBandText.trialLine(ApBand.GHZ_5)))
        val moved = ApLinkText.Change(movesTo = ApBand.GHZ_5)
        val overWifi = ApLinkText.sentLine(WifiLinkSetup.Sent.SENT_RECONNECTING, apInfo("linked", "2.4", 6), moved)
        assertTrue(overWifi, overWifi.contains("reconnects by itself") && overWifi.endsWith(ApBandText.trialLine(ApBand.GHZ_5)))
        // Over USB the adapter keeps every Wi-Fi host out, so the trial passes only once Carlink leaves USB for Wi-Fi.
        val overUsb = ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, apInfo("up", "2.4", 6), moved)
        assertTrue(overUsb, overUsb.contains("within 3 minutes") && overUsb.contains("Reset connection") && overUsb.contains("back to 2.4 GHz"))
        val pending = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"up","ap_band":"5","ap_channel":36,"band_pending":true}}""")!!
        assertEquals(
            "On trial: if this head unit can't reach the adapter on 5 GHz within 3 minutes of the change, its Wi-Fi goes back to 2.4 GHz by itself.",
            ApBandText.pendingLine(pending),
        )
        assertTrue(ApLinkText.stateLines(ap, pending, null, null, true).contains(ApBandText.pendingLine(pending)))
        assertNull("no trial, no line", ApBandText.pendingLine(apInfo("up", "5", 36)))
    }

    @Test
    fun `a move from the hotspot says to join the adapter's Wi-Fi and forget the hotspot, and is no band trial`() {
        val fromHotspot = ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, null, ApLinkText.Change(fromHotspot = true))
        assertTrue(fromHotspot, fromHotspot.contains("join the adapter's Wi-Fi") && fromHotspot.contains("forget the hotspot"))
        assertFalse(fromHotspot.contains("3 minutes"))
        // Over USB the session stays there, and Reset connection gets Wi-Fi back; over the Wi-Fi link nothing of USB.
        assertTrue(fromHotspot, fromHotspot.endsWith("may stay on it. This session stays on USB; Reset connection then gets Wi-Fi back."))
        val overWifi = ApLinkText.sentLine(WifiLinkSetup.Sent.SENT_RECONNECTING, null, ApLinkText.Change(fromHotspot = true))
        assertTrue(overWifi, overWifi.endsWith("may stay on it."))
        assertTrue(ApLinkText.missLine(WifiSkip.NOT_FOUND)!!.contains("not a hotspot"))
    }

    @Test
    fun `firmware that doesn't take the mode says so, and never to try again in a moment`() {
        val line = ApLinkText.sentLine(WifiLinkSetup.Sent.MODE_NOT_SUPPORTED, apInfo("up", "2.4", 6))
        assertEquals("This adapter's firmware doesn't support its own Wi-Fi link. Update it, or use a hotspot.", line)
        assertEquals(line, ApLinkText.setupNetworkLine(SetupOverNetwork.Phase.DONE, SetupOverNetwork.Result.MODE_NOT_SUPPORTED))
    }

    @Test
    fun `what the adapter says of its own Wi-Fi, in plain words`() {
        assertEquals("The adapter's Wi-Fi is up: 2.4 GHz, channel 6.", ApLinkText.infoLine(apInfo("up", "2.4", 6)))
        assertEquals("Carlink is connected over the adapter's Wi-Fi: 5 GHz, channel 36.", ApLinkText.infoLine(apInfo("linked", "5", 36)))
        assertEquals("The adapter's Wi-Fi is up.", ApLinkText.infoLine(apInfo("up", null, 0)))
        assertTrue(ApLinkText.infoLine(WifiLinkInfo(WifiLinkInfo.State.JOINED, 36, 36)).contains("Update it"))
        assertTrue(ApLinkText.infoLine(WifiLinkInfo(WifiLinkInfo.State.JOINED, 6, 6, WifiLinkInfo.Mode.HOTSPOT)).contains("hotspot"))
        assertEquals("The adapter has no Wi-Fi link yet.", ApLinkText.infoLine(WifiLinkInfo(WifiLinkInfo.State.OFF, 0, 36, WifiLinkInfo.Mode.OFF)))
        assertEquals(
            "set up here, none on the adapter: set it up again",
            "The adapter has no Wi-Fi link. Tap Set up again.",
            ApLinkText.infoLine(WifiLinkInfo(WifiLinkInfo.State.OFF, 0, 36, WifiLinkInfo.Mode.OFF), setUp = true),
        )
    }

    @Test
    fun `the lines under the AP link's set-up`() {
        val lines = ApLinkText.stateLines(ap, apInfo("up", "2.4", 6), WifiSkip.NO_WIFI, null, bridgeInstalled = false)
        assertEquals(
            listOf(
                "The adapter's Wi-Fi is up: 2.4 GHz, channel 6.",
                "Last look: this head unit was on no Wi-Fi network. Join the adapter's Wi-Fi in the car's Wi-Fi settings.",
                WifiLinkText.BRIDGE_MISSING,
            ),
            lines,
        )
        assertTrue("linked over Wi-Fi: no last look", ApLinkText.stateLines(ap, null, WifiSkip.NOT_FOUND, ConnectOrder.Route.WIFI, true).isEmpty())
        // The hotspot link set up, the adapter's Wi-Fi picked: its last look is the hotspot link's, not this one's.
        assertTrue(ApLinkText.stateLines(wifi.copy(pickedMode = LinkMode.AP), null, WifiSkip.NOT_FOUND, null, true).isEmpty())
        assertEquals(listOf(ApLinkText.KEY_UNREADABLE), ApLinkText.stateLines(ap.copy(keyUnreadable = true), null, null, null, true))
        assertTrue(ApLinkText.missLine(WifiSkip.KEY_REFUSED)!!.contains("Set up again"))
    }

    @Test
    fun `the AP link's last look names its cause`() {
        assertEquals(
            "Last look: this head unit was on another Wi-Fi network, not the adapter's. Join the adapter's Wi-Fi in the car's Wi-Fi settings.",
            ApLinkText.missLine(WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "Last look: the adapter is there, but its Wi-Fi link is off: USB was used in this adapter start. Reset connection gets Wi-Fi back.",
            ApLinkText.missLine(WifiSkip.DOOR_CLOSED),
        )
        assertNull("not a look's", ApLinkText.missLine(WifiSkip.NO_HELLO_ACK))
        // The adapter says its start is USB-only (the firmware of 30 Nov): said with the road (RouteText.USB_IN_USE), not again here.
        val usbOnly = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"up","ap_band":"2.4","ap_channel":6,"usb_only":true}}""")
        assertEquals(listOf("The adapter's Wi-Fi is up: 2.4 GHz, channel 6."), ApLinkText.stateLines(ap, usbOnly, null, null, true))
    }

    @Test
    fun `removing the AP link says where it leaves the head unit`() {
        // Without the bridge Carlink then opens the adapter itself, Android's to allow; it can still reach it (3 Dec).
        assertEquals(
            "Carlink forgets the adapter's Wi-Fi and connects over USB, and the adapter's Wi-Fi goes back to how it was. " +
                "This head unit has no USB bridge, so Carlink opens the adapter itself: allow USB access if Android asks. " +
                "You can also forget \"CarLink-0000\" in the car's Wi-Fi settings.",
            ApLinkText.removeDialogText(ap, bridgeInstalled = false),
        )
        assertFalse(ApLinkText.removeDialogText(ap, bridgeInstalled = true).contains("no USB bridge"))
        assertFalse(ApLinkText.removeDialogText(ap.copy(apName = ""), bridgeInstalled = true).contains("forget \""))
    }

    @Test
    fun `the AP link's set-up taken over USB says Carlink restarts CarPlay itself, before the tap and after it`() {
        // The owner, 2 Dec: no more going to Reset connection after the set-up (LinkRestart).
        assertEquals(
            "Sends this head unit's key, and shows the adapter's Wi-Fi name and password. CarPlay then restarts to use the Wi-Fi link.",
            ApLinkText.readyLine(null, parked = true, restarts = true),
        )
        assertEquals("Sends this head unit's key, and shows the adapter's Wi-Fi name and password.", ApLinkText.readyLine(null, parked = true))
        assertEquals("what stands in the way first", "While parked.", ApLinkText.readyLine(null, parked = false, restarts = true))
        assertEquals("Pick a band above first.", ApLinkText.readyLine(null, parked = true, bandChosen = false, restarts = true))
        // A first set-up.
        val first = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.RESET), null)
        assertEquals("Set up. Restarting CarPlay to use the Wi-Fi link.", first.line(LinkRestart.Status.RESTARTING))
        assertEquals("Set up.", first.line(null))
        val waits = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.AFTER_JOIN), null)
        assertEquals(
            "Set up. Join the adapter's Wi-Fi in the car's Wi-Fi settings; CarPlay then restarts on the Wi-Fi link by itself.",
            waits.line(LinkRestart.Status.AFTER_JOIN),
        )
        assertEquals("a wait that ended with none: the words by hand", ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, null), waits.line(LinkRestart.Status.BY_HAND))
        // A band moved: its trial's words stay, the 3 minutes now Carlink's to meet.
        val moved = ApLinkText.Change(movesTo = ApBand.GHZ_5)
        val move = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.RESET), apInfo("up", "2.4", 6), moved)
        assertEquals(
            "Set up. Restarting CarPlay to use the Wi-Fi link. The adapter goes back to 2.4 GHz by itself after 3 minutes if this head unit can't reach " +
                "it on 5 GHz.",
            move.line(LinkRestart.Status.RESTARTING),
        )
        assertEquals("Set up. ${ApBandText.trialLine(ApBand.GHZ_5)}", move.line(null))
        // From the hotspot: the hotspot to forget, and the join first while off the adapter's Wi-Fi.
        val fromHotspot =
            ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.AFTER_JOIN), null, ApLinkText.Change(fromHotspot = true))
        assertEquals(
            "Set up. Now join the adapter's Wi-Fi in the car's Wi-Fi settings, and forget the hotspot there, or the head unit may stay on it. CarPlay " +
                "then restarts on the Wi-Fi link by itself.",
            fromHotspot.line(LinkRestart.Status.AFTER_JOIN),
        )
        assertEquals(
            "Set up. Forget the hotspot in the car's Wi-Fi settings, or the head unit may stay on it. Restarting CarPlay to use the Wi-Fi link.",
            fromHotspot.line(LinkRestart.Status.RESTARTING),
        )
        assertEquals("Set up. Forget the hotspot in the car's Wi-Fi settings, or the head unit may stay on it.", fromHotspot.line(null))
    }

    @Test
    fun `an AP set-up with no restart of Carlink's own keeps its words - on a call, Reset connection's hint`() {
        for (none in listOf(LinkRestart.Outcome.CALL, LinkRestart.Outcome.NOT_PARKED, LinkRestart.Outcome.ALREADY)) {
            val o = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, none), null)
            assertEquals(
                "$none",
                "Set up. This session stays on USB. Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
                o.line(null),
            )
        }
        val moved = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT, LinkRestart.Outcome.CALL), apInfo("up", "2.4", 6), ApLinkText.Change(movesTo = ApBand.GHZ_5))
        assertTrue(moved.line(null), moved.line(null).contains("tap Reset connection in Troubleshoot"))
        val refused = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.REFUSED, LinkRestart.Outcome.NOT_TAKEN), apInfo("up", "2.4", 6))
        assertEquals("The adapter refused. Try again in a moment.", refused.line(null))
        val overWifi = ApLinkText.sentOutcome(LinkRestart.Answer(WifiLinkSetup.Sent.SENT_RECONNECTING, LinkRestart.Outcome.NOT_NEEDED), null)
        assertEquals("Set up. If the adapter restarts its Wi-Fi, Carlink reconnects by itself.", overWifi.line(null))
    }
}
