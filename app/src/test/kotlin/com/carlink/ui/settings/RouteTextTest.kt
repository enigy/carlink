package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ConnectOrder.Route
import com.carlink.link.LinkMode
import com.carlink.link.LinkNetwork
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.SessionRoute.WifiSkip
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The road the live session uses, in the driver's words (the owner, 29 Nov): About's card, the Adapter connection row, and
 * the not-set-up state that left the truck's test on USB with nothing on screen to say so.
 */
class RouteTextTest {
    private val usb = WifiLinkSettings()
    private val wifiNew = WifiLinkSettings(link = AdapterLink.WIFI)
    private val hotspot = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "Test Hotspot 0000", keyStored = true, mode = LinkMode.HOTSPOT)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = "CarLink-0000")

    private val bridge = SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN)

    @Test
    fun `each road says plainly which it is`() {
        assertEquals("Connected over USB (bridge)", RouteText.connected(bridge))
        assertEquals("Connected over USB (direct)", RouteText.connected(SessionRoute(Route.USB_DIRECT, WifiSkip.NOT_CHOSEN)))
        assertEquals("Connected over Wi-Fi (hotspot)", RouteText.connected(SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT)))
        assertEquals("Connected over Wi-Fi (adapter's Wi-Fi)", RouteText.connected(SessionRoute(Route.WIFI, mode = LinkMode.AP)))
        assertEquals("Connected over Wi-Fi", RouteText.connected(SessionRoute(Route.WIFI)))
        assertEquals("connected over USB (bridge)", RouteText.summaryWords(bridge))
        assertEquals("the list's line leaves the mode out", "connected over Wi-Fi", RouteText.summaryWords(SessionRoute(Route.WIFI, mode = LinkMode.AP)))
    }

    @Test
    fun `About's card claims no road without a session, and says the road chosen as it is`() {
        assertNull(RouteText.cardLine(hotspot, null, bridgeInstalled = true))
        assertEquals("Connected over USB (bridge)", RouteText.cardLine(usb, bridge, bridgeInstalled = true))
        assertEquals("Connected over Wi-Fi (hotspot)", RouteText.cardLine(hotspot, SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT), true))
        assertEquals(
            "USB bridge chosen without the bridge: direct is the road",
            "Connected over USB (direct)",
            RouteText.cardLine(usb, SessionRoute(Route.USB_DIRECT, WifiSkip.NOT_CHOSEN), bridgeInstalled = false),
        )
    }

    @Test
    fun `a session on USB with Wi-Fi chosen says why it isn't on Wi-Fi`() {
        fun card(
            s: WifiLinkSettings,
            skip: WifiSkip?,
        ) = RouteText.cardLine(s, SessionRoute(Route.USB_BRIDGE, skip), bridgeInstalled = true)
        // The 29 Nov truck test.
        assertEquals("Connected over USB (bridge) — Wi-Fi isn't set up on this head unit yet", card(wifiNew, WifiSkip.NOT_SET_UP))
        assertEquals(
            "Connected over USB (bridge) — this head unit can no longer read its Wi-Fi key",
            card(hotspot.copy(keyUnreadable = true), WifiSkip.KEY_UNREADABLE),
        )
        assertEquals("Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. Reset connection gets Wi-Fi back.", card(hotspot, WifiSkip.NOT_FOUND))
        assertEquals("Connected over USB (bridge) — the adapter didn't answer on Wi-Fi. Reset connection gets Wi-Fi back.", card(ap, WifiSkip.NO_HELLO_ACK))
        assertEquals(
            "Connected over USB (bridge) — this head unit couldn't read its Wi-Fi key just now. Reset connection gets Wi-Fi back.",
            card(hotspot, WifiSkip.KEY_UNREADABLE),
        )
        // Wi-Fi chosen, or set up over this very session, after it started on USB: what applies it, as the row says.
        assertEquals("Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.", card(hotspot, WifiSkip.NOT_CHOSEN))
        assertEquals("Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.", card(ap, WifiSkip.NOT_SET_UP))
    }

    @Test
    fun `after a Send over USB the row and About say the session stays and what gets Wi-Fi back, the join first when off the hotspot`() {
        // The emulator, 30 Nov: a hotspot picked and sent over a USB session (the adapter's answer 0), the session stayed on USB
        // as decided, the head unit on another Wi-Fi network, and nothing said what would get Wi-Fi back.
        val sentOverUsb = SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP)
        val join = "Connected over USB (bridge) — Wi-Fi from the next connection. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back."
        assertEquals(join, RouteText.rowLine(hotspot, sentOverUsb, true, offLink = true))
        assertEquals(join, RouteText.cardLine(hotspot, sentOverUsb, true, offLink = true))
        assertEquals(join, WifiLinkText.connectionLine(hotspot, sentOverUsb, offLink = true))
        assertEquals(
            "Connected over USB (bridge) — Wi-Fi from the next connection. Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            RouteText.rowLine(ap, sentOverUsb, true, offLink = true),
        )
        // On the hotspot, or when that can't be told: Reset connection alone.
        assertEquals("Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.", RouteText.rowLine(hotspot, sentOverUsb, true))
        // The Send row's own line.
        assertEquals(
            "Sent. The adapter joins \"Test Hotspot 0000\". This session stays on USB. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "Test Hotspot 0000", offHotspot = true),
        )
        assertEquals(
            "Sent. The adapter joins \"Test Hotspot 0000\". This session stays on USB; Reset connection switches to Wi-Fi.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT, "Test Hotspot 0000", offHotspot = false),
        )
        assertEquals(
            "over the Wi-Fi link nothing of USB",
            "Sent. The adapter joins \"Test Hotspot 0000\", and Carlink reconnects there.",
            WifiLinkText.sentLine(WifiLinkSetup.Sent.SENT_RECONNECTING, "Test Hotspot 0000", offHotspot = true),
        )
        // The AP link's Set up over USB.
        assertEquals(
            "Set up. This session stays on USB. Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, null),
        )
        // A miss keeps its own cause and words.
        assertEquals(
            "Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. Reset connection gets Wi-Fi back.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), true, offLink = true),
        )
    }

    @Test
    fun `off the hotspot means on no Wi-Fi network or another - on it, or a name that can't be read, isn't`() {
        assertTrue("no Wi-Fi network", LinkNetwork.offHotspot(onWifi = false, on = null, ssid = "Test Hotspot 0000"))
        assertTrue("another", LinkNetwork.offHotspot(onWifi = true, on = "Other Network", ssid = "Test Hotspot 0000"))
        assertFalse("on it", LinkNetwork.offHotspot(onWifi = true, on = "Test Hotspot 0000", ssid = "Test Hotspot 0000"))
        assertFalse("an apostrophe in either form is one name", LinkNetwork.offHotspot(onWifi = true, on = "Test’s Hotspot", ssid = "Test's Hotspot"))
        assertFalse("can't be told", LinkNetwork.offHotspot(onWifi = true, on = null, ssid = "Test Hotspot 0000"))
        assertTrue(LinkNetwork.offLink(onWifi = true, links = LinkNetwork.Is.ANOTHER))
        assertFalse(LinkNetwork.offLink(onWifi = true, links = LinkNetwork.Is.UNKNOWN))
    }

    @Test
    fun `a USB choice made during a session on another road applies from the next connection`() {
        val onWifi = SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT)
        assertEquals("Connected over Wi-Fi (hotspot) — USB bridge from the next connection", RouteText.cardLine(usb, onWifi, bridgeInstalled = true))
        assertEquals(
            "Connected over USB (bridge) — USB direct from the next connection",
            RouteText.cardLine(WifiLinkSettings(link = AdapterLink.USB_DIRECT), bridge, bridgeInstalled = true),
        )
    }

    @Test
    fun `the Adapter connection row with a session gives the road, then why, and the step to take when Wi-Fi isn't set up here`() {
        assertEquals("Connected over USB (bridge).", RouteText.rowLine(usb, bridge, bridgeInstalled = true))
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — connected over USB (bridge). Send the hotspot's name and password to the adapter below.",
            RouteText.rowLine(wifiNew.copy(pickedMode = LinkMode.HOTSPOT), SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP), true),
        )
        assertEquals(
            "This head unit can no longer read its Wi-Fi key — connected over USB (direct). Set up the adapter's Wi-Fi below.",
            RouteText.rowLine(ap.copy(keyUnreadable = true), SessionRoute(Route.USB_DIRECT, WifiSkip.KEY_UNREADABLE), false),
        )
        assertEquals(
            "Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. Reset connection gets Wi-Fi back.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), true),
        )
        assertEquals(
            "Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP), true),
        )
        assertEquals("Connected over Wi-Fi (adapter's Wi-Fi).", RouteText.rowLine(ap, SessionRoute(Route.WIFI, mode = LinkMode.AP), true))
    }

    @Test
    fun `Wi-Fi chosen and not set up on this head unit, the row says so in plain words, with no session too`() {
        // With no session, the set-up's USB and Android's prompt it may need (the owner's truck, 3 Dec).
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. Pick a Wi-Fi link below, then set it up.",
            WifiLinkText.connectionLine(wifiNew, null),
        )
        assertEquals(
            "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. " +
                "Send the hotspot's name and password to the adapter below.",
            WifiLinkText.connectionLine(wifiNew.copy(pickedMode = LinkMode.HOTSPOT), null),
        )
        assertEquals(
            "a key this head unit can't read keeps its own words",
            "This head unit can no longer read its Wi-Fi key — using USB for the set-up: allow USB access if Android asks. " +
                "Send the hotspot's name and password to the adapter below.",
            WifiLinkText.connectionLine(hotspot.copy(keyUnreadable = true), null),
        )
        assertEquals(
            "This head unit can no longer read its Wi-Fi key — using USB for the set-up: allow USB access if Android asks. " +
                "Set up the adapter's Wi-Fi below.",
            WifiLinkText.connectionLine(ap.copy(keyUnreadable = true), null),
        )
        // Set up, no session: the hotspot, whatever device serves it (the owner, 30 Nov).
        assertEquals("Over the hotspot \"Test Hotspot 0000\".", WifiLinkText.connectionLine(hotspot, null))
    }

    @Test
    fun `near the hotspot's set-up, joining it in the car's Wi-Fi settings is said to be not enough, until it is sent`() {
        val picked = LinkModeText.modeLine(wifiNew.copy(pickedMode = LinkMode.HOTSPOT))
        assertTrue(picked, picked.contains("join it in the car's Wi-Fi settings. ${RouteText.HOTSPOT_JOIN_NOT_ENOUGH} ${LinkModeText.HOTSPOT_EXAMPLE}"))
        assertEquals(
            "Joining it there isn't enough by itself: send it to the adapter below too, once, from this head unit.",
            RouteText.HOTSPOT_JOIN_NOT_ENOUGH,
        )
        assertFalse("sent from this head unit: nothing more to say", LinkModeText.modeLine(hotspot).contains(RouteText.HOTSPOT_JOIN_NOT_ENOUGH))
        assertFalse("the adapter's own Wi-Fi isn't joined first", LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.AP)).contains("Joining it there"))
        val switching = LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.HOTSPOT))
        assertTrue(switching, switching.contains(RouteText.HOTSPOT_JOIN_NOT_ENOUGH) && switching.endsWith("Carlink keeps using the adapter's Wi-Fi."))
    }

    @Test
    fun `About says the cause that held, not always not found, and what gets Wi-Fi back (the 30 Nov drive)`() {
        fun card(
            s: WifiLinkSettings,
            skip: WifiSkip,
        ) = RouteText.cardLine(s, SessionRoute(Route.USB_BRIDGE, skip), bridgeInstalled = true)
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on Wi-Fi. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            card(hotspot, WifiSkip.NO_WIFI),
        )
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on Wi-Fi. Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            card(ap, WifiSkip.NO_WIFI),
        )
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on the hotspot. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            card(hotspot, WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on the adapter's Wi-Fi. " +
                "Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            card(ap, WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "Connected over USB (bridge) — the adapter's Wi-Fi link was off: USB was used in this adapter start. Reset connection gets Wi-Fi back.",
            card(hotspot, WifiSkip.DOOR_CLOSED),
        )
        assertEquals("Connected over USB (bridge) — the adapter refused this head unit's Wi-Fi key. Send the hotspot again.", card(hotspot, WifiSkip.KEY_REFUSED))
        assertEquals("Connected over USB (bridge) — the adapter refused this head unit's Wi-Fi key. Tap Set up again.", card(ap, WifiSkip.KEY_REFUSED))
        // The row says the same, in a sentence of its own.
        assertEquals(
            "Connected over USB (bridge) — the adapter's Wi-Fi link was off: USB was used in this adapter start. Reset connection gets Wi-Fi back.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.DOOR_CLOSED), true),
        )
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on Wi-Fi. Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NO_WIFI), true),
        )
    }

    @Test
    fun `the adapter's own word that its Wi-Fi link is off while USB is in use is said with the cause, once`() {
        // MGMT_INFO's usb_only (the firmware of 30 Nov): the fact behind the words, when the adapter says it.
        assertEquals(
            "Connected over USB (bridge) — this head unit wasn't on Wi-Fi. The adapter's Wi-Fi link is off because USB is in use. " +
                "Join the hotspot in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            RouteText.cardLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NO_WIFI), bridgeInstalled = true, usbOnly = true),
        )
        assertEquals(
            "a shut door says it already",
            "Connected over USB (bridge) — the adapter's Wi-Fi link was off: USB was used in this adapter start. Reset connection gets Wi-Fi back.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.DOOR_CLOSED), true, usbOnly = true),
        )
        assertEquals(
            "said false, or not said: nothing",
            RouteText.cardLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), true),
            RouteText.cardLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), true, usbOnly = false),
        )
        val onWifi = SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT)
        assertEquals("on Wi-Fi nothing of it", "Connected over Wi-Fi (hotspot)", RouteText.cardLine(hotspot, onWifi, true, usbOnly = true))
        assertEquals(
            "a choice for the next connection keeps its words",
            "Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.",
            RouteText.cardLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP), true, usbOnly = true),
        )
    }

    @Test
    fun `the connecting screen's line names the cause, and the time until USB while the head unit isn't on the link's network`() {
        assertEquals("Waiting for the hotspot", RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.HOTSPOT))
        assertEquals("Waiting for the hotspot — USB in 45 s", RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.HOTSPOT, usbInMs = 41_200L))
        assertEquals("to the next 5 s", "Waiting for the hotspot — USB in 60 s", RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.HOTSPOT, 60_000L))
        assertEquals("Waiting for the hotspot — USB in 5 s", RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.HOTSPOT, 1L))
        assertEquals("Waiting for the hotspot", RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.HOTSPOT, 0L))
        assertEquals(
            "Waiting for the adapter's Wi-Fi: join it in the car's Wi-Fi settings — USB in 20 s",
            RouteText.statusLine(WifiSkip.NO_WIFI, LinkMode.AP, 20_000L),
        )
        assertEquals(
            "Waiting for the hotspot: this head unit is on another Wi-Fi network — USB in 10 s",
            RouteText.statusLine(WifiSkip.NOT_ON_LINK_NETWORK, LinkMode.HOTSPOT, 9_000L),
        )
        assertEquals("Adapter not found on Wi-Fi", RouteText.statusLine(WifiSkip.NOT_FOUND, LinkMode.HOTSPOT, 9_000L))
        assertEquals("The adapter's Wi-Fi link is off: USB was used in this adapter start", RouteText.statusLine(WifiSkip.DOOR_CLOSED, LinkMode.HOTSPOT))
        assertEquals("The adapter refused this head unit's Wi-Fi key", RouteText.statusLine(WifiSkip.KEY_REFUSED, LinkMode.AP))
        assertEquals("Adapter not found on Wi-Fi", RouteText.statusLine(null, LinkMode.HOTSPOT))
    }

    @Test
    fun `after a set-up taken over USB, the row and About say Carlink restarts CarPlay itself, in place of Reset connection`() {
        // The owner, 2 Dec: tapping Reset connection after the send was "very confusing and unintuitive" (LinkRestart).
        val sentOverUsb = SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP)
        val restarting = "Connected over USB (bridge) — Wi-Fi from the next connection. Restarting CarPlay to use the Wi-Fi link."
        assertEquals(restarting, RouteText.rowLine(hotspot, sentOverUsb, true, restart = LinkRestart.Status.RESTARTING))
        assertEquals(restarting, RouteText.cardLine(hotspot, sentOverUsb, true, restart = LinkRestart.Status.RESTARTING))
        assertEquals(restarting, WifiLinkText.connectionLine(hotspot, sentOverUsb, offLink = true, restart = LinkRestart.Status.RESTARTING))
        // Off the link's network: the join, the driver's step, and that CarPlay then restarts by itself.
        assertEquals(
            "Connected over USB (bridge) — Wi-Fi from the next connection. Join the hotspot in the car's Wi-Fi settings; CarPlay then restarts on the " +
                "Wi-Fi link by itself.",
            RouteText.rowLine(hotspot, sentOverUsb, true, offLink = true, restart = LinkRestart.Status.AFTER_JOIN),
        )
        assertEquals(
            "Connected over USB (bridge) — Wi-Fi from the next connection. Join the adapter's Wi-Fi in the car's Wi-Fi settings; CarPlay then " +
                "restarts on the Wi-Fi link by itself.",
            RouteText.cardLine(ap, sentOverUsb, true, offLink = true, restart = LinkRestart.Status.AFTER_JOIN),
        )
        // A cause of its own, the set-up sent again for it: the same.
        assertEquals(
            "Connected over USB (bridge) — the adapter wasn't found on Wi-Fi. Restarting CarPlay to use the Wi-Fi link.",
            RouteText.rowLine(hotspot, SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), true, restart = LinkRestart.Status.RESTARTING),
        )
        // None of Carlink's own (a call, not parked, a set-up not taken), or a wait that ended with none: the way by hand, as before.
        for (none in listOf(null, LinkRestart.Status.BY_HAND)) {
            assertEquals(
                "Connected over USB (bridge) — Wi-Fi from the next connection. Join the hotspot in the car's Wi-Fi settings; Reset connection then " +
                    "gets Wi-Fi back.",
                RouteText.rowLine(hotspot, sentOverUsb, true, offLink = true, restart = none),
            )
            assertEquals(
                "Connected over USB (bridge) — Wi-Fi from the next connection. Reset connection applies it now.",
                RouteText.cardLine(hotspot, sentOverUsb, true, restart = none),
            )
        }
        assertNull(RouteText.restartLine(LinkRestart.Status.BY_HAND, LinkMode.AP))
        assertNull(RouteText.restartLine(null, LinkMode.HOTSPOT))
        // A reason that isn't a miss keeps its own words.
        assertEquals(
            "Connected over USB (bridge) — USB direct from the next connection",
            RouteText.cardLine(WifiLinkSettings(link = AdapterLink.USB_DIRECT), bridge, true, restart = LinkRestart.Status.RESTARTING),
        )
    }

    @Test
    fun `with USB chosen and the Wi-Fi set-up kept here, the row says choosing Wi-Fi restarts CarPlay on it, where it would`() {
        val kept = hotspot.copy(link = AdapterLink.USB_BRIDGE, remembered = true)
        val usbSession = SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN)
        assertEquals(
            "Connected over USB (bridge). Choosing Wi-Fi sets the Wi-Fi link up again; CarPlay then restarts to use the Wi-Fi link.",
            RouteText.rowLine(kept, usbSession, true, restartsOnWifi = true),
        )
        assertEquals("on a call, or not parked: the road alone", "Connected over USB (bridge).", RouteText.rowLine(kept, usbSession, true))
        assertEquals("nothing kept: nothing to say", "Connected over USB (bridge).", RouteText.rowLine(usb, usbSession, true, restartsOnWifi = true))
    }
}
