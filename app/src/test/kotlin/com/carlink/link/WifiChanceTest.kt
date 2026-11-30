package com.carlink.link

import com.carlink.link.WifiChance.Reason
import com.carlink.link.WifiChance.Trigger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Wi-Fi's fair chance before USB through the bridge (the owner's 30 Nov drive): when a start may give Wi-Fi up, per attempt,
 * with the adapter's boot and the quiet after Carlink's CT_STOP shut on top. Times in ms from an attempt's trigger at 1000.
 */
class WifiChanceTest {
    private val t0 = 1_000L
    private val open = UsbGates()

    /** An attempt begun at [t0], its first search at once (as a start's own search begins). */
    private fun chance(onLinkNetwork: Boolean = false) = WifiChance(Trigger.DISPLAY_ON, t0, onLinkNetwork).also { it.searching(t0) }

    @Test
    fun `the values, in one place`() {
        assertEquals(20_000L, WifiFair.WIFI_FAIR_ON_NETWORK_MS)
        assertEquals(60_000L, WifiFair.WIFI_FAIR_NO_NETWORK_MS)
        assertEquals(15_000L, WifiFair.ADAPTER_BOOT_GRACE_MS)
        assertEquals(20_000L, WifiFair.USB_QUIET_AFTER_STOP_MS)
        assertEquals(2, WifiFair.DOOR_CLOSED_REFUSALS)
        assertEquals(4_000L, WifiFair.BROWSE_FRESH_MS)
    }

    @Test
    fun `no Wi-Fi network is a wait of 60 s from the trigger, never a miss that starts a clock`() {
        val c = chance()
        // The 30 Nov wake: the search ended in milliseconds on no network. Nothing of that moves the clock.
        assertEquals(verdict(false, Reason.FAIR, 60_000L), c.verdict(t0, wifiActive = true, gates = open))
        assertFalse(c.verdict(t0 + 59_999L, true, open).usb)
        assertEquals(verdict(true, Reason.NO_NETWORK), c.verdict(t0 + 60_000L, true, open))
    }

    @Test
    fun `on the link's network 20 s of searching is enough, whichever comes first`() {
        val on = chance(onLinkNetwork = true)
        assertEquals(verdict(false, Reason.FAIR, 20_000L), on.verdict(t0, true, open))
        assertEquals(verdict(true, Reason.ON_NETWORK), on.verdict(t0 + 20_000L, true, open))
        // The hotspot comes up 30 s in: 20 s on it, at 50 s, beats the 60 s mark.
        val late = chance()
        late.network(t0 + 30_000L, onLinkNetwork = true)
        assertEquals(verdict(false, Reason.FAIR, 20_000L), late.verdict(t0 + 30_000L, true, open))
        assertEquals(Reason.ON_NETWORK, late.verdict(t0 + 50_000L, true, open).reason)
        // Joined at 50 s: the 60 s mark comes first.
        val later = chance()
        later.network(t0 + 50_000L, onLinkNetwork = true)
        assertEquals(verdict(false, Reason.FAIR, 10_000L), later.verdict(t0 + 50_000L, true, open))
        assertEquals(verdict(true, Reason.NO_NETWORK), later.verdict(t0 + 60_000L, true, open))
    }

    @Test
    fun `time off the link's network doesn't count toward the 20 s`() {
        val c = chance(onLinkNetwork = true)
        c.network(t0 + 10_000L, onLinkNetwork = false)
        c.network(t0 + 25_000L, onLinkNetwork = true)
        assertEquals(10_000L, c.onNetworkMs(t0 + 25_000L))
        assertFalse(c.verdict(t0 + 34_999L, true, open).usb)
        assertEquals(verdict(true, Reason.ON_NETWORK), c.verdict(t0 + 35_000L, true, open))
        c.network(t0 + 35_000L, onLinkNetwork = true) // the same again changes nothing
        assertEquals(20_000L, c.onNetworkMs(t0 + 35_000L))
    }

    @Test
    fun `only searching counts toward the 20 s, so Reset connection's settle after its CT_STOP isn't taken from Wi-Fi`() {
        // The firmware (30 Nov): the adapter's listener is back 11-14 s after Carlink's CT_STOP; Reset searches from 6 s on.
        val reset = WifiChance(Trigger.RESET, t0, onLinkNetwork = true)
        assertEquals(0L, reset.onNetworkMs(t0 + 6_000L))
        assertFalse(reset.verdict(t0 + 20_000L, true, open).usb)
        reset.searching(t0 + 6_000L)
        reset.searching(t0 + 9_000L) // the first search counts, not a later one
        assertEquals(14_000L, reset.onNetworkMs(t0 + 20_000L))
        assertEquals(verdict(false, Reason.FAIR, 6_000L), reset.verdict(t0 + 20_000L, true, open))
        assertEquals(verdict(true, Reason.ON_NETWORK), reset.verdict(t0 + 26_000L, true, open))
        // Off the network when the search began: its clock starts as the head unit joins.
        val joining = WifiChance(Trigger.RESET, t0)
        joining.searching(t0 + 6_000L)
        joining.network(t0 + 10_000L, onLinkNetwork = true)
        assertEquals(5_000L, joining.onNetworkMs(t0 + 15_000L))
    }

    @Test
    fun `a search begun in the quiet after Carlink's CT_STOP stretches it to 20 s of searching, one long after doesn't`() {
        var now = t0
        val stamps = UsbGateStamps { now }
        stamps.stoppedOverUsb()
        now = t0 + 6_000L // Reset connection's first search, after its 6 s settle
        stamps.searching()
        now = t0 + 9_000L
        stamps.searching()
        assertEquals("20 s from the first search", t0 + 26_000L, stamps.gates().quietUntilMs)
        now = t0 + 100_000L
        stamps.stoppedOverUsb() // the display went off: CT_STOP
        now = t0 + 10_000_000L // the next morning's wake
        stamps.searching()
        assertEquals("no stretch for a search long after", t0 + 120_000L, stamps.gates().quietUntilMs)
        assertEquals("before any stop, nothing", 0L, UsbGateStamps { now }.also { it.searching() }.gates().quietUntilMs)
    }

    @Test
    fun `each trigger starts the clock again`() {
        val first = chance()
        assertTrue(first.verdict(t0 + 70_000L, true, open).usb)
        // A display on, an attach, Reset connection, Reboot adapter, a link sent, a USB session's end: a new attempt.
        for (trigger in Trigger.entries) {
            val again = WifiChance(trigger, t0 + 70_000L)
            assertFalse(trigger.name, again.verdict(t0 + 70_000L, true, open).usb)
        }
    }

    @Test
    fun `two refusals from the adapter's own address mean its Wi-Fi door is shut, and USB at once`() {
        val c = chance(onLinkNetwork = true)
        assertFalse("one refusal can be a listener restarting", c.refused(t0 + 1_000L, open))
        assertFalse(c.verdict(t0 + 1_000L, true, open).usb)
        assertTrue(c.refused(t0 + 4_000L, open))
        assertTrue(c.doorClosed)
        assertEquals(verdict(true, Reason.DOOR_CLOSED), c.verdict(t0 + 4_000L, true, open))
    }

    @Test
    fun `refusals while the adapter boots or in the quiet after Carlink's CT_STOP are expected, and don't count`() {
        val booting = UsbGates(bootGraceUntilMs = t0 + 10_000L)
        val c = chance()
        assertFalse(c.refused(t0 + 1_000L, booting))
        assertFalse(c.refused(t0 + 5_000L, booting))
        assertFalse(c.doorClosed)
        val quiet = UsbGates(quietUntilMs = t0 + 20_000L)
        assertFalse(c.refused(t0 + 19_000L, quiet))
        assertFalse(c.refused(t0 + 21_000L, quiet))
        assertTrue("two once the gates are open", c.refused(t0 + 24_000L, quiet))
    }

    @Test
    fun `never USB within 15 s of the adapter's attach, even with the fair time over`() {
        val stamps = UsbGateStamps { t0 + 58_000L }
        stamps.attached()
        val gates = stamps.gates()
        assertEquals(t0 + 73_000L, gates.bootGraceUntilMs)
        val c = chance()
        assertEquals(verdict(false, Reason.BOOT_GRACE, 13_000L), c.verdict(t0 + 60_000L, true, gates))
        // Refusals while it boots shut no door, and nothing opens the gate early.
        c.refused(t0 + 61_000L, gates)
        c.refused(t0 + 64_000L, gates)
        assertFalse(c.doorClosed)
        assertEquals(Reason.BOOT_GRACE, c.verdict(t0 + 64_000L, true, gates).reason)
        assertEquals(verdict(true, Reason.NO_NETWORK), c.verdict(t0 + 73_000L, true, gates))
    }

    @Test
    fun `after Carlink's CT_STOP over USB no USB frame for 20 s, and the longest hold is the one said`() {
        var now = t0
        val stamps = UsbGateStamps { now }
        stamps.stoppedOverUsb()
        assertEquals(t0 + 20_000L, stamps.gates().quietUntilMs)
        val on = chance(onLinkNetwork = true)
        // On the network the fair time ends at 20 s, as does the quiet: the next start searches Wi-Fi first.
        assertEquals(verdict(false, Reason.FAIR, 20_000L), on.verdict(t0, true, stamps.gates()))
        val c = chance()
        assertEquals(verdict(false, Reason.FAIR, 60_000L), c.verdict(t0, true, stamps.gates()))
        now = t0 + 50_000L
        stamps.stoppedOverUsb() // a Reset 50 s in: quiet until 70 s outlasts the fair time's 60 s
        assertEquals(verdict(false, Reason.QUIET, 10_000L), c.verdict(t0 + 60_000L, true, stamps.gates()))
        assertEquals(verdict(true, Reason.NO_NETWORK), c.verdict(t0 + 70_000L, true, stamps.gates()))
    }

    @Test
    fun `no stamps, no gates`() {
        assertEquals(UsbGates(), UsbGateStamps { 5_000L }.gates())
        assertTrue(UsbGates().open(0L))
    }

    @Test
    fun `never USB beside a Wi-Fi link that is up, and USB as always for everyone not on Wi-Fi`() {
        val c = chance(onLinkNetwork = true)
        c.linked()
        assertEquals(verdict(false, Reason.LINKED), c.verdict(t0 + 600_000L, true, open))
        val stamps = UsbGateStamps { t0 }
        stamps.attached()
        stamps.stoppedOverUsb()
        assertEquals("USB bridge and USB direct users: no gate, no wait", verdict(true, Reason.NOT_WIFI), chance().verdict(t0, false, stamps.gates()))
    }

    @Test
    fun `the lines say the trigger, the real time and the real reason, and name no network`() {
        val c = WifiChance(Trigger.ADAPTER_ATTACHED, t0)
        val start = c.startLine("on no Wi-Fi network", t0, UsbGates(bootGraceUntilMs = t0 + 15_000L))
        assertEquals(
            "[WIFI] a fair chance for Wi-Fi from now (the adapter attached on USB): USB through the bridge after 20 s of searching on " +
                "the link's network or 60 s in all, or at once when the adapter refuses twice; the head unit is on no Wi-Fi network; " +
                "the adapter's boot holds USB 15.0 s more",
            start,
        )
        assertEquals(
            "[WIFI] USB through the bridge now, 60.0 s after the adapter attached on USB: no adapter on Wi-Fi in 60.0 s, 0.0 s of it on the link's network",
            c.usbLine(c.verdict(t0 + 60_000L, true, open), t0 + 60_000L),
        )
        val on = WifiChance(Trigger.RESET, t0, onLinkNetwork = true).also { it.searching(t0) }
        assertEquals(
            "[WIFI] USB through the bridge now, 20.3 s after Reset connection: 20.3 s of searching on the link's network without finding the adapter",
            on.usbLine(on.verdict(t0 + 20_300L, true, open), t0 + 20_300L),
        )
        on.refused(t0 + 1_000L, open)
        on.refused(t0 + 4_000L, open)
        assertEquals(
            "[WIFI] USB through the bridge now, 4.0 s after Reset connection: the adapter's own address refused Carlink 2 times: its Wi-Fi " +
                "link is off (USB was used in this adapter start)",
            on.usbLine(on.verdict(t0 + 4_000L, true, open), t0 + 4_000L),
        )
        assertEquals("0.0 s", WifiChance.seconds(-5L))
        assertEquals("8.0 s", WifiChance.seconds(8_049L))
    }

    private fun verdict(
        usb: Boolean,
        reason: Reason,
        waitMs: Long = 0L,
    ) = WifiChance.Verdict(usb, reason, waitMs)
}
