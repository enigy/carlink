package com.carlink.link

import com.carlink.link.LinkNetwork.Is
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Whether the head unit's Wi-Fi is the link's network: by its name when Android lets Carlink read it, by its internet on the
 * AP link (the adapter's own has none), else not known. The 30 Nov drive's log never said; on the AP link Android had handed
 * Carlink's request the hotspot. Made-up names and addresses only.
 */
class LinkNetworkTest {
    private val hotspot = WifiLinkSettings(link = AdapterLink.WIFI, ssid = HOTSPOT, keyStored = true, mode = LinkMode.HOTSPOT)
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = AP_NAME, lastHost = GATEWAY)

    @Test
    fun `the link's network is the hotspot on the hotspot link and the adapter's own on the AP link`() {
        assertEquals(HOTSPOT, LinkNetwork.name(hotspot))
        assertEquals(AP_NAME, LinkNetwork.name(ap))
        assertEquals("not set up: no name", "", LinkNetwork.name(WifiLinkSettings(link = AdapterLink.WIFI)))
    }

    @Test
    fun `a readable name decides it`() {
        assertEquals(Is.THE_LINKS, LinkNetwork.judge(hotspot, HOTSPOT, validated = true))
        assertEquals(Is.ANOTHER, LinkNetwork.judge(hotspot, AP_NAME, validated = false))
        assertEquals(Is.THE_LINKS, LinkNetwork.judge(ap, AP_NAME, validated = false))
        assertEquals("the hotspot handed to the AP link's request", Is.ANOTHER, LinkNetwork.judge(ap, HOTSPOT, validated = true))
    }

    @Test
    fun `the hotspot's name with its apostrophe in either form is the link's, and only that one is told apart`() {
        val curly = hotspot.copy(ssid = CURLY)
        val straight = hotspot.copy(ssid = STRAIGHT)
        assertEquals(Is.THE_LINKS, LinkNetwork.judge(curly, STRAIGHT, validated = true))
        assertEquals(Is.THE_LINKS, LinkNetwork.judge(curly, CURLY, validated = true))
        assertEquals(Is.THE_LINKS, LinkNetwork.judge(straight, CURLY, validated = false))
        assertEquals(Is.ANOTHER, LinkNetwork.judge(curly, "Tests Hotspot", validated = true))
        assertEquals(Is.ANOTHER, LinkNetwork.judge(curly, "test's hotspot", validated = true))
        // On the hotspot, but the adapter was sent the other form: it can't join, and Settings says so.
        assertTrue(LinkNetwork.apostropheOnly(curly, STRAIGHT))
        assertTrue(LinkNetwork.apostropheOnly(straight, CURLY))
        assertFalse("the same bytes", LinkNetwork.apostropheOnly(curly, CURLY))
        assertFalse("another network", LinkNetwork.apostropheOnly(curly, HOTSPOT))
        assertFalse("no name read", LinkNetwork.apostropheOnly(curly, null))
        assertFalse("not set up", LinkNetwork.apostropheOnly(curly.copy(keyStored = false), STRAIGHT))
        assertFalse("the AP link", LinkNetwork.apostropheOnly(ap, STRAIGHT))
        assertEquals("no name in the line", "[WIFI] the head unit is on a Wi-Fi network, the link's (the hotspot)", LinkNetwork.line(true, Is.THE_LINKS, curly))
    }

    @Test
    fun `with no readable name, internet rules out the adapter's own, and nothing else is claimed`() {
        assertEquals(Is.ANOTHER, LinkNetwork.judge(ap, null, validated = true))
        assertEquals(Is.UNKNOWN, LinkNetwork.judge(ap, null, validated = false))
        assertEquals("a hotspot has internet too: that says nothing", Is.UNKNOWN, LinkNetwork.judge(hotspot, null, validated = true))
        assertEquals("an adapter that never named its Wi-Fi", Is.UNKNOWN, LinkNetwork.judge(ap.copy(apName = ""), "Some Network", validated = false))
    }

    @Test
    fun `the on-network clock runs on the link's network and on one that may be it, never on another`() {
        assertTrue(LinkNetwork.counts(onWifi = true, links = Is.THE_LINKS))
        assertTrue(LinkNetwork.counts(onWifi = true, links = Is.UNKNOWN))
        assertFalse(LinkNetwork.counts(onWifi = true, links = Is.ANOTHER))
        assertFalse(LinkNetwork.counts(onWifi = false, links = Is.UNKNOWN))
    }

    @Test
    fun `on the AP link a gateway is searched unless its network can't be the adapter's, and is the adapter's own when known`() {
        assertTrue(LinkNetwork.searched(Is.THE_LINKS))
        assertTrue(LinkNetwork.searched(Is.UNKNOWN))
        assertFalse(LinkNetwork.searched(Is.ANOTHER))
        assertTrue(LinkNetwork.ownGateway(Is.THE_LINKS, "192.0.2.77", lastHost = GATEWAY))
        assertTrue("where the adapter answered last", LinkNetwork.ownGateway(Is.UNKNOWN, GATEWAY, lastHost = GATEWAY))
        assertFalse("some gateway, on a network that may be the adapter's: its refusal proves nothing", LinkNetwork.ownGateway(Is.UNKNOWN, "192.0.2.77", GATEWAY))
    }

    @Test
    fun `one line each way, and none names a network`() {
        assertEquals("[WIFI] the head unit is on no Wi-Fi network", LinkNetwork.line(false, Is.UNKNOWN, hotspot))
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, the link's (the hotspot)", LinkNetwork.line(true, Is.THE_LINKS, hotspot))
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, the link's (the adapter's own Wi-Fi)", LinkNetwork.line(true, Is.THE_LINKS, ap))
        assertEquals("[WIFI] the head unit is on a Wi-Fi network, not the link's", LinkNetwork.line(true, Is.ANOTHER, ap))
        assertEquals(
            "[WIFI] the head unit is on a Wi-Fi network, maybe the link's (its name can't be read here)",
            LinkNetwork.line(true, Is.UNKNOWN, hotspot),
        )
        for (s in listOf(hotspot, ap)) {
            for (on in listOf(true, false)) {
                for (links in Is.entries) {
                    val line = LinkNetwork.line(on, links, s)
                    assertFalse(line, line.contains(HOTSPOT) || line.contains(AP_NAME) || line.contains(GATEWAY))
                }
            }
        }
    }

    private companion object {
        const val HOTSPOT = "Test Hotspot 0000"
        const val AP_NAME = "CarLink-0000"
        const val GATEWAY = "192.0.2.1"

        /** A made-up hotspot whose name has an apostrophe: straight (another device's) and curly (an iPhone's). */
        const val STRAIGHT = "Test's Hotspot"
        const val CURLY = "Test’s Hotspot"
    }
}
