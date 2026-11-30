package com.carlink.link

import com.carlink.link.ConnectOrder.Route
import com.carlink.link.SessionRoute.WifiSkip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The road a session took and the one line each start logs for it (the owner's 29 Nov truck test: Wi-Fi chosen, never set up
 * on that head unit, the session over the USB bridge, and the log silent). Every start is played as CarlinkManager drives
 * [StartRoute]: a USB road's line as it is taken, Wi-Fi's at its CT_HELLO_ACK, and the HELLO_ACK's call made on every road.
 */
class SessionRouteTest {
    private val usbDefault = WifiLinkSettings()
    private val usbDirect = WifiLinkSettings(link = AdapterLink.USB_DIRECT)
    private val wifiNotSetUp = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT)
    private val hotspot = WifiLinkSettings(link = AdapterLink.WIFI, ssid = FAKE_SSID, keyStored = true, lastHost = FAKE_HOST, mode = LinkMode.HOTSPOT)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = FAKE_AP, lastHost = FAKE_HOST)
    private val keyLost = hotspot.copy(keyUnreadable = true)

    /** One start: the events CarlinkManager reports to it, every line it logs, and the road its HELLO_ACK records. */
    private class Run(
        settings: WifiLinkSettings,
    ) {
        val route = StartRoute(settings)
        val lines = mutableListOf<String>()

        fun take(road: Route) {
            route.lineFor(road)?.let { lines += it }
        }

        fun helloAck(road: Route): SessionRoute {
            take(road)
            return route.session(road)
        }
    }

    @Test
    fun `what the settings say before any search`() {
        assertEquals(WifiSkip.NOT_CHOSEN, SessionRoute.skipAtStart(usbDefault))
        assertEquals(WifiSkip.NOT_CHOSEN, SessionRoute.skipAtStart(usbDirect))
        assertEquals(WifiSkip.NOT_SET_UP, SessionRoute.skipAtStart(wifiNotSetUp))
        assertEquals(WifiSkip.NOT_SET_UP, SessionRoute.skipAtStart(WifiLinkSettings(link = AdapterLink.WIFI)))
        assertEquals("its key lost keeps its own reason", WifiSkip.KEY_UNREADABLE, SessionRoute.skipAtStart(keyLost))
        assertNull(SessionRoute.skipAtStart(hotspot))
        assertNull(SessionRoute.skipAtStart(ap))
    }

    @Test
    fun `the plain USB bridge default logs no route line, as Carlink always connected`() {
        val run = Run(usbDefault)
        val session = run.helloAck(Route.USB_BRIDGE)
        assertEquals(emptyList<String>(), run.lines)
        assertEquals(SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_CHOSEN), session)
    }

    @Test
    fun `the USB roads the driver chose say so, once`() {
        val direct = Run(usbDirect)
        direct.take(Route.USB_DIRECT)
        direct.helloAck(Route.USB_DIRECT)
        assertEquals(listOf("[WIFI] this session: USB direct (USB direct chosen)"), direct.lines)
        val noBridge = Run(usbDefault)
        noBridge.take(Route.USB_DIRECT)
        noBridge.helloAck(Route.USB_DIRECT)
        assertEquals(listOf("[WIFI] this session: USB direct (USB bridge chosen, no bridge installed)"), noBridge.lines)
    }

    @Test
    fun `Wi-Fi chosen but not set up on this head unit is no longer silent`() {
        val run = Run(wifiNotSetUp)
        run.take(Route.USB_BRIDGE)
        val session = run.helloAck(Route.USB_BRIDGE)
        assertEquals(listOf("[WIFI] this session: USB through the bridge (Wi-Fi chosen, not set up on this head unit)"), run.lines)
        assertEquals(SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_SET_UP), session)
        val direct = Run(wifiNotSetUp)
        direct.take(Route.USB_DIRECT)
        direct.helloAck(Route.USB_DIRECT)
        assertEquals(listOf("[WIFI] this session: USB direct (Wi-Fi chosen, not set up on this head unit)"), direct.lines)
    }

    @Test
    fun `a key this head unit can't read is its own reason, known at the start or found at the open`() {
        val atStart = Run(keyLost)
        atStart.take(Route.USB_BRIDGE)
        atStart.helloAck(Route.USB_BRIDGE)
        assertEquals(listOf("[WIFI] this session: USB through the bridge (Wi-Fi chosen, its link key can't be read on this head unit)"), atStart.lines)
        val atOpen = Run(hotspot)
        atOpen.route.keyUnreadable()
        atOpen.take(Route.USB_BRIDGE)
        assertEquals(SessionRoute(Route.USB_BRIDGE, WifiSkip.KEY_UNREADABLE), atOpen.helloAck(Route.USB_BRIDGE))
        assertEquals(atStart.lines, atOpen.lines)
    }

    @Test
    fun `no adapter found on Wi-Fi in the search time, and the bridge's line says so, once`() {
        val run = Run(hotspot)
        run.route.missed()
        run.take(Route.USB_BRIDGE)
        val session = run.helloAck(Route.USB_BRIDGE)
        assertEquals(listOf("[WIFI] this session: USB through the bridge (Wi-Fi chosen, the adapter wasn't found on Wi-Fi)"), run.lines)
        assertEquals(SessionRoute(Route.USB_BRIDGE, WifiSkip.NOT_FOUND), session)
    }

    @Test
    fun `a Wi-Fi link with no CT_HELLO_ACK hands on to the bridge, and only the bridge's line is logged`() {
        val run = Run(ap)
        run.route.wifiTaken()
        run.route.noHelloAck()
        run.take(Route.USB_BRIDGE)
        val session = run.helloAck(Route.USB_BRIDGE)
        assertEquals(listOf("[WIFI] this session: USB through the bridge (Wi-Fi chosen, no CT_HELLO_ACK over Wi-Fi)"), run.lines)
        assertEquals(SessionRoute(Route.USB_BRIDGE, WifiSkip.NO_HELLO_ACK), session)
    }

    @Test
    fun `a session that starts on Wi-Fi logs one line at its HELLO_ACK, with the link's mode`() {
        val run = Run(hotspot)
        run.route.wifiTaken()
        assertEquals(SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT), run.helloAck(Route.WIFI))
        assertEquals(listOf("[WIFI] this session: Wi-Fi (hotspot link)"), run.lines)
        val own = Run(ap)
        own.route.missed() // a quiet search's miss, then the start's own search found it
        own.route.wifiTaken()
        assertEquals(SessionRoute(Route.WIFI, mode = LinkMode.AP), own.helloAck(Route.WIFI))
        assertEquals(listOf("[WIFI] this session: Wi-Fi (AP link)"), own.lines)
    }

    @Test
    fun `no line names a network, an address or a phone`() {
        val skips = WifiSkip.entries + listOf(null)
        val lines = listOf(hotspot, ap, keyLost, wifiNotSetUp).flatMap { s -> Route.entries.flatMap { road -> skips.mapNotNull { SessionRoute.logLine(s, road, it) } } }
        assertTrue(lines.size > 20)
        lines.forEach { line ->
            assertFalse(line, line.contains(FAKE_SSID) || line.contains(FAKE_AP) || line.contains(FAKE_HOST) || line.contains("iPhone"))
        }
    }

    @Test
    fun `a search's miss alone logs no route line, the start's road does`() {
        val run = Run(hotspot)
        run.route.missed()
        assertEquals(WifiSkip.NOT_FOUND, run.route.skipped)
        assertEquals(emptyList<String>(), run.lines)
    }

    @Test
    fun `each miss is its own cause, not always not found (the 30 Nov drive)`() {
        assertEquals(WifiSkip.NO_WIFI, SessionRoute.missOf(WifiBoxSearch.Why.NO_WIFI, LinkNetwork.Is.UNKNOWN))
        assertEquals(WifiSkip.DOOR_CLOSED, SessionRoute.missOf(WifiBoxSearch.Why.DOOR_CLOSED, LinkNetwork.Is.THE_LINKS))
        assertEquals(WifiSkip.KEY_REFUSED, SessionRoute.missOf(WifiBoxSearch.Why.KEY_REFUSED, LinkNetwork.Is.UNKNOWN))
        assertEquals(WifiSkip.NOT_FOUND, SessionRoute.missOf(WifiBoxSearch.Why.NO_ANSWER, LinkNetwork.Is.THE_LINKS))
        assertEquals("can't tell the network: the adapter not found there", WifiSkip.NOT_FOUND, SessionRoute.missOf(WifiBoxSearch.Why.NO_ANSWER, LinkNetwork.Is.UNKNOWN))
        assertEquals(WifiSkip.NOT_ON_LINK_NETWORK, SessionRoute.missOf(WifiBoxSearch.Why.NO_ANSWER, LinkNetwork.Is.ANOTHER))
    }

    @Test
    fun `the bridge's line names the cause that held`() {
        fun line(
            s: WifiLinkSettings,
            cause: WifiSkip,
        ): String {
            val run = Run(s)
            run.route.missed(cause)
            run.take(Route.USB_BRIDGE)
            return run.lines.single()
        }
        assertEquals("[WIFI] this session: USB through the bridge (Wi-Fi chosen, the head unit was on no Wi-Fi network)", line(hotspot, WifiSkip.NO_WIFI))
        assertEquals(
            "[WIFI] this session: USB through the bridge (Wi-Fi chosen, the head unit was on another Wi-Fi network, not the hotspot)",
            line(hotspot, WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "[WIFI] this session: USB through the bridge (Wi-Fi chosen, the head unit was on another Wi-Fi network, not the adapter's own)",
            line(ap, WifiSkip.NOT_ON_LINK_NETWORK),
        )
        assertEquals(
            "[WIFI] this session: USB through the bridge (Wi-Fi chosen, the adapter refused Carlink on Wi-Fi: its Wi-Fi link is off (USB was used in this adapter start))",
            line(hotspot, WifiSkip.DOOR_CLOSED),
        )
        assertEquals("[WIFI] this session: USB through the bridge (Wi-Fi chosen, an adapter on Wi-Fi refused this head unit's key)", line(ap, WifiSkip.KEY_REFUSED))
    }

    @Test
    fun `a USB road's line, then Wi-Fi found beside its waits, and Wi-Fi's line follows at its HELLO_ACK`() {
        val run = Run(hotspot)
        run.route.missed(WifiSkip.NOT_FOUND)
        run.take(Route.USB_BRIDGE)
        run.route.wifiTaken()
        assertEquals(SessionRoute(Route.WIFI, mode = LinkMode.HOTSPOT), run.helloAck(Route.WIFI))
        assertEquals(
            listOf("[WIFI] this session: USB through the bridge (Wi-Fi chosen, the adapter wasn't found on Wi-Fi)", "[WIFI] this session: Wi-Fi (hotspot link)"),
            run.lines,
        )
    }

    private companion object {
        /** Made up: no real hotspot, adapter network or address. */
        const val FAKE_SSID = "Test Hotspot 0000"
        const val FAKE_AP = "CarLink-0000"
        const val FAKE_HOST = "192.0.2.10"
    }
}
