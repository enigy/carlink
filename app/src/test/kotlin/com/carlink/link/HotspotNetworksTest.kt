package com.carlink.link

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Entry
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Refresh
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.ScanAnyway
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import com.carlink.ocbm.WifiScan
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's list from what the adapter's station hears ([HotspotNetworks]): the contract's answer read into
 * entries (its bands from the flags, its security, the hotspot the link holds), a name as its bytes say, the head unit's
 * network first then the strongest, the signal on Android's scale, which entries the hotspot link can take, what the list
 * says and what Refresh does, cause by cause (where the adapter is busy, BUSY_AP or plain BUSY, it scans anyway: the owner,
 * 1 Dec; none where the forced scan never ran), where Refresh's scan anyway is offered (busy, never during a call), and no
 * name in any log line or [toString]. Made-up names only, and the protocol doc's own example (enigy/ocbm fa3ac75).
 */
class HotspotNetworksTest {
    /** Bytes from hex pairs, as the protocol doc writes them: spaces and line breaks between. */
    private fun hex(s: String): ByteArray {
        val pairs = s.split(' ', '\n').filter { it.isNotEmpty() }
        return ByteArray(pairs.size) { pairs[it].toInt(16).toByte() }
    }

    private fun seen(
        name: String,
        bands: Set<Band>,
        dbm: Int,
        security: Security = Security.PSK,
        stored: Boolean = false,
    ) = Seen(Name.Text(name), bands, dbm, security, stored)

    @Test
    fun `the contract's example read into entries - bands from the flags, the link's hotspot, a name that isn't text, an open one`() {
        val reply = HotspotNetworks.replyOf(WifiScan.answer(hex(EXAMPLE))!!)
        assertEquals(Status.OK, reply.status)
        assertEquals(3, reply.ageSeconds)
        val list = HotspotNetworks.entries(reply.seen)
        assertEquals(2, list.size)
        val (net, cafe) = list
        assertEquals("Example Net", net.text)
        assertEquals(setOf(Band.GHZ_2_4), net.bands)
        assertEquals(-40, net.dbm)
        assertTrue("flag 0x01: the hotspot the link holds", net.stored)
        assertEquals(Security.PSK, net.security)
        assertTrue(net.offered)
        assertNull("43 61 66 e9 isn't UTF-8", cafe.text)
        assertEquals("Caf�", (cafe.name as Name.NotText).shown)
        assertEquals(setOf(Band.GHZ_5), cafe.bands)
        assertEquals(Security.OPEN, cafe.security)
        assertFalse(cafe.offered)
    }

    @Test
    fun `a name is its bytes - UTF-8 is text sent as it is, other bytes are listed as not text, and a hidden network is left out`() {
        val curly = "$PHONE ".toByteArray(Charsets.UTF_8)
        val name = Name.ofBytes(curly)
        assertEquals("the curly apostrophe's three bytes and the end space, kept", Name.Text("$PHONE "), name)
        assertArrayEquals(curly, (name as Name.Text).text.toByteArray(Charsets.UTF_8))
        val latin = "Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte())
        val notText = Name.ofBytes(latin) as Name.NotText
        assertEquals("Test Caf�", notText.shown)
        assertEquals("its bytes tell it apart", "5465737420436166e9", notText.key)
        assertNull(Name.ofBytes(ByteArray(0)))
        assertNull(Name.ofBytes(ByteArray(8)))
    }

    @Test
    fun `bands from the flags, else from the frequency on the contract's edges, and security and status by their codes`() {
        assertEquals(setOf(Band.GHZ_2_4, Band.GHZ_5), Band.heard(WifiScan.FLAG_2_4_GHZ or WifiScan.FLAG_5_GHZ, 5180))
        assertEquals("the flags say, not the strongest sighting", setOf(Band.GHZ_2_4), Band.heard(WifiScan.FLAG_2_4_GHZ, 5180))
        assertEquals("no band flag: the frequency", setOf(Band.GHZ_5), Band.heard(WifiScan.FLAG_STORED, 5885))
        assertEquals(setOf(Band.GHZ_2_4), Band.heard(0, 2484))
        assertEquals(emptySet<Band>(), Band.heard(0, 5900))
        assertNull(Band.of(2400))
        assertNull(Band.of(5160))
        assertEquals(Band.GHZ_5, Band.of(5170))
        assertEquals(listOf(Security.OPEN, Security.PSK, Security.NOT_JOINABLE, Security.NOT_JOINABLE), (0..3).map(Security::of))
        assertEquals(
            "5 BUSY_AP (enigy/ocbm fed3d56); a status newer than this Carlink reads as failed",
            listOf(Status.OK, Status.BUSY, Status.FAILED, Status.NO_RADIO, Status.SCANNING, Status.BUSY_AP, Status.FAILED),
            (0..6).map(Status::of),
        )
    }

    @Test
    fun `one entry per name, its bands together, its strongest sighting's signal and security, and the two apostrophes stay two networks`() {
        val list =
            HotspotNetworks.entries(
                listOf(
                    seen(HOTSPOT, setOf(Band.GHZ_2_4), -70, Security.NOT_JOINABLE),
                    seen(HOTSPOT, setOf(Band.GHZ_5), -60, stored = true),
                    seen(PHONE, setOf(Band.GHZ_5), -50),
                    seen(PHONE_STRAIGHT, setOf(Band.GHZ_2_4), -65),
                    seen(CAR, emptySet(), -75),
                ),
            )
        assertEquals(
            listOf(
                Entry(Name.Text(PHONE), setOf(Band.GHZ_5), -50, current = false),
                Entry(Name.Text(HOTSPOT), setOf(Band.GHZ_2_4, Band.GHZ_5), -60, current = false, stored = true, security = Security.PSK),
                Entry(Name.Text(PHONE_STRAIGHT), setOf(Band.GHZ_2_4), -65, current = false),
                Entry(Name.Text(CAR), emptySet(), -75, current = false),
            ),
            list,
        )
    }

    @Test
    fun `the head unit's network comes first and marked, then the strongest, and equal signals go by name`() {
        val heard =
            listOf(
                seen(HOTSPOT, setOf(Band.GHZ_2_4), -50),
                seen("test b", setOf(Band.GHZ_5), -70),
                seen(CAR, setOf(Band.GHZ_5), -70),
                seen(PHONE, setOf(Band.GHZ_2_4), -88),
            )
        val list = HotspotNetworks.entries(heard, on = PHONE)
        assertEquals(listOf(PHONE, HOTSPOT, "test b", CAR), list.map { it.text })
        assertEquals(listOf(true, false, false, false), list.map { it.current })
        assertTrue("its other apostrophe is another network", HotspotNetworks.entries(heard, on = PHONE_STRAIGHT).none { it.current })
        assertTrue("Android names none to Carlink", HotspotNetworks.entries(heard, on = null).none { it.current })
        assertEquals("the adapter doesn't hear it: nothing made up", 4, HotspotNetworks.entries(heard, on = "Other Network").size)
    }

    @Test
    fun `the hotspot link takes a UTF-8 name with a password, nothing else`() {
        assertTrue(Entry(Name.Text(CAR), emptySet(), -50, false, security = Security.PSK).offered)
        assertFalse("open: the link's request carries a key made from a password", Entry(Name.Text(CAR), emptySet(), -50, false, security = Security.OPEN).offered)
        assertFalse("WPA3-only, 802.1X, WEP, OWE", Entry(Name.Text(CAR), emptySet(), -50, false, security = Security.NOT_JOINABLE).offered)
        assertFalse(Entry(Name.ofBytes(byteArrayOf(0x54, 0xE9.toByte()))!!, emptySet(), -50, false).offered)
    }

    @Test
    fun `the signal's level is Android's - its five levels from -100 to -55 dBm`() {
        val levels = listOf(-128, -100, -89, -88, -78, -77, -67, -66, -56, -55, -40, 127).map(HotspotNetworks::signalLevel)
        assertEquals(listOf(0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4, 4), levels)
    }

    @Test
    fun `what the list says, cause by cause, and what Refresh does then`() {
        val ok = { seen: List<Seen> -> Reply.Answer(Status.OK, seen, 3) }
        assertEquals(State.ASKING, State.of(null, scanning = false, listed = false))
        assertEquals("a scan under way, whatever came before", State.SCANNING, State.of(Reply.NoAnswer, scanning = true, listed = true))
        assertEquals(State.SCANNING, State.of(Reply.Answer(Status.SCANNING, emptyList(), null), scanning = false, listed = false))
        assertEquals(State.NO_SESSION, State.of(Reply.NoSession, scanning = false, listed = false))
        assertEquals(State.NOT_SUPPORTED, State.of(Reply.NotSupported, scanning = false, listed = false))
        assertEquals(State.NO_ANSWER, State.of(Reply.NoAnswer, scanning = false, listed = true))
        assertEquals(State.LINK_LOST, State.of(Reply.LinkLost, scanning = false, listed = true))
        assertEquals(State.BUSY, State.of(Reply.Answer(Status.BUSY, emptyList(), null), scanning = false, listed = true))
        assertEquals(State.SCAN_FAILED, State.of(Reply.Answer(Status.FAILED, emptyList(), null), scanning = false, listed = false))
        assertEquals(State.NO_RADIO, State.of(Reply.Answer(Status.NO_RADIO, emptyList(), null), scanning = false, listed = false))
        assertEquals(State.LISTED, State.of(ok(listOf(seen(CAR, emptySet(), -60))), scanning = false, listed = true))
        assertEquals(State.NONE_HEARD, State.of(Reply.Answer(Status.OK, emptyList(), null), scanning = false, listed = false))
        assertEquals(State.STILL_BUSY, State.of(Reply.StillBusy("busy to each"), scanning = false, listed = true))
        // Refresh: none where it can't help (no station, old firmware, still busy after its forced scan); waiting while
        // asked; LAST for a scan already asked for; the forced scan where the adapter is busy; else a scan.
        val refresh = State.entries.associateWith { it.refresh }
        assertEquals(listOf(State.NOT_SUPPORTED, State.NO_RADIO, State.STILL_BUSY), refresh.filterValues { it == Refresh.NONE }.keys.toList())
        assertEquals(listOf(State.ASKING, State.SCANNING, State.FORCED_SCANNING), refresh.filterValues { it == Refresh.WAIT }.keys.toList())
        assertEquals(listOf(State.NO_SESSION, State.LINK_LOST), refresh.filterValues { it == Refresh.LAST }.keys.toList())
        assertEquals(listOf(State.BUSY, State.BUSY_AP), refresh.filterValues { it == Refresh.FORCE }.keys.toList())
        assertTrue(listOf(Refresh.LAST, Refresh.FRESH, Refresh.FORCE).all { it.asks } && listOf(Refresh.NONE, Refresh.WAIT).none { it.asks })
        // Busy, which Refresh scans anyway: plain BUSY and BUSY_AP only.
        assertEquals(
            listOf(Status.BUSY, Status.BUSY_AP),
            Status.entries.filter { Reply.Answer(it, emptyList(), null).busy },
        )
        assertFalse(Reply.LinkLost.busy)
        assertFalse(Reply.Withheld("a phone call is on").busy)
        // Which answers replace the list shown: one with a list, or OK (none heard); not SCANNING or BUSY with none.
        assertTrue(Reply.Answer(Status.OK, emptyList(), null).showsList)
        assertTrue(Reply.Answer(Status.FAILED, listOf(seen(CAR, emptySet(), -60)), 30).showsList)
        assertFalse(Reply.Answer(Status.SCANNING, emptyList(), null).showsList)
        assertFalse(Reply.Answer(Status.BUSY, emptyList(), null).showsList)
        assertFalse(Reply.Answer(Status.BUSY_AP, emptyList(), null).showsList)
        assertTrue(Reply.Answer(Status.SCANNING, emptyList(), null).scanning)
        assertFalse(Reply.LinkLost.scanning)
    }

    @Test
    fun `busy with CarPlay's Wi-Fi - its own state, Refresh forcing the scan, a forced scan under way, and one Carlink withheld`() {
        val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)
        assertEquals(State.BUSY_AP, State.of(busyAp, scanning = false, listed = false))
        assertEquals("a list from before stays: the state is the adapter's", State.BUSY_AP, State.of(busyAp, scanning = false, listed = true))
        assertEquals(
            "with no link the AP is up from Carlink's arrival to its leaving, phone or no phone: a FRESH meets it all session, so Refresh forces",
            Refresh.FORCE,
            State.BUSY_AP.refresh,
        )
        assertEquals("plain busy is another state, its Refresh forcing too", State.BUSY, State.of(Reply.Answer(Status.BUSY, emptyList(), null), scanning = false, listed = false))
        assertEquals(Refresh.FORCE, State.BUSY.refresh)
        assertEquals("no station: no radio, not BUSY_AP", State.NO_RADIO, State.of(Reply.Answer(Status.NO_RADIO, emptyList(), null), scanning = false, listed = false))
        // The driver's forced scan under way: the picker's own flag, or the adapter's SCANNING after it.
        assertEquals(State.FORCED_SCANNING, State.of(busyAp, scanning = true, listed = false, forced = true))
        assertEquals(State.FORCED_SCANNING, State.of(Reply.LinkLost, scanning = true, listed = true, forced = true))
        assertEquals(State.FORCED_SCANNING, State.of(Reply.Answer(Status.SCANNING, emptyList(), null), scanning = false, listed = false, forced = true))
        val outcome = Reply.Answer(Status.OK, listOf(seen(CAR, emptySet(), -60)), 3)
        assertEquals("its outcome is the list's state as any scan's", State.LISTED, State.of(outcome, scanning = false, listed = true, forced = true))
        // Not sent (a call, or not parked): the adapter's word stands, busy (the list keeps the answer before it).
        assertEquals(State.BUSY, State.of(Reply.Withheld("a phone call is on"), scanning = false, listed = false))
        assertFalse(Reply.Withheld("a phone call is on").scanning)
    }

    @Test
    fun `the list opened on no list at all has the adapter scan once by itself, never FORCE, and only where a FRESH can help`() {
        // An adapter that hasn't scanned since it started, link or no link: LAST says 0 with no list (age 0xFFFF, no entry),
        // byte for byte as enigy/ocbm's scan.rs answers it then (the outcome of a FRESH that never ran).
        val neverScanned = HotspotNetworks.replyOf(WifiScan.answer(hex("82 0f 00 ff ff 00"))!!)
        assertEquals(Status.OK, neverScanned.status)
        assertFalse(neverScanned.hasList)
        assertTrue(HotspotNetworks.freshOnOpen(neverScanned))
        // A FRESH before that couldn't run, or failed, with no list left: one more is harmless, and may list.
        assertTrue(HotspotNetworks.freshOnOpen(Reply.Answer(Status.BUSY, emptyList(), null)))
        assertTrue(HotspotNetworks.freshOnOpen(Reply.Answer(Status.FAILED, emptyList(), null)))
        // A list, even one that heard nothing, is the adapter's look: Refresh is the driver's.
        assertFalse(HotspotNetworks.freshOnOpen(Reply.Answer(Status.OK, emptyList(), 5)))
        assertFalse(HotspotNetworks.freshOnOpen(Reply.Answer(Status.OK, listOf(seen(CAR, setOf(Band.GHZ_2_4), -60)), 3)))
        assertFalse("a list from before the busy word", HotspotNetworks.freshOnOpen(Reply.Answer(Status.BUSY, listOf(seen(CAR, setOf(Band.GHZ_2_4), -60)), 70)))
        // Where a FRESH can't help: BUSY_AP already (Refresh scans anyway), no station, a scan under way.
        assertFalse(HotspotNetworks.freshOnOpen(Reply.Answer(Status.BUSY_AP, emptyList(), null)))
        assertFalse(HotspotNetworks.freshOnOpen(Reply.Answer(Status.NO_RADIO, emptyList(), null)))
        assertFalse(HotspotNetworks.freshOnOpen(Reply.Answer(Status.SCANNING, emptyList(), null)))
        for (r in listOf(Reply.NoSession, Reply.NotSupported, Reply.NoAnswer, Reply.LinkLost, Reply.Withheld("a phone call is on"), Reply.StillBusy("busy to each"))) {
            assertFalse(r.toString(), HotspotNetworks.freshOnOpen(r))
        }
        assertEquals("[WIFI] Hotspot picker: no list yet, so a scan by the adapter as the list opens", HotspotNetworks.SCAN_ON_OPEN_LINE)
    }

    @Test
    fun `the adapter's busy word with the session gone is the list's no-session word, LAST once it is back, and nothing else is`() {
        val busy = Reply.Answer(Status.BUSY, emptyList(), null)
        val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)
        val busyWithList = Reply.Answer(Status.BUSY, listOf(seen(CAR, setOf(Band.GHZ_2_4), -60)), 70)
        for (r in listOf(busy, busyAp, busyWithList)) {
            assertTrue(r.toString(), HotspotNetworks.busyWithoutSession(r, available = false))
            assertFalse("with the session, Refresh forces: ${r.status}", HotspotNetworks.busyWithoutSession(r, available = true))
        }
        val others =
            listOf(
                null,
                Reply.NoSession,
                Reply.LinkLost,
                Reply.NoAnswer,
                Reply.NotSupported,
                Reply.StillBusy("busy to each"),
                Reply.Withheld("a phone call is on"),
                Reply.Answer(Status.OK, emptyList(), null),
                Reply.Answer(Status.FAILED, emptyList(), null),
                Reply.Answer(Status.SCANNING, emptyList(), null),
                Reply.Answer(Status.NO_RADIO, emptyList(), null),
            )
        for (r in others) assertFalse(r.toString(), HotspotNetworks.busyWithoutSession(r, available = false))
        // What the list says in its place, and what Refresh does once the session is back: LAST, never a FORCE.
        assertEquals(State.NO_SESSION, State.of(Reply.NoSession, scanning = false, listed = true))
        assertEquals(Refresh.LAST, State.NO_SESSION.refresh)
    }

    @Test
    fun `Refresh scans anyway only where the adapter is busy, BUSY_AP or plain BUSY, with a session, and never during a call`() {
        for (busy in listOf(State.BUSY_AP, State.BUSY)) {
            assertEquals(busy.name, ScanAnyway.OFFERED, ScanAnyway.of(busy, available = true, callActive = false))
            assertEquals(busy.name, ScanAnyway.NOT_DURING_CALL, ScanAnyway.of(busy, available = true, callActive = true))
            assertEquals("no session to send it over", ScanAnyway.NOT_OFFERED, ScanAnyway.of(busy, available = false, callActive = false))
        }
        // Not while a scan runs, nor where the forced scan never ran (still busy: OK alone), nor where a FRESH can list.
        for (state in State.entries.filter { it != State.BUSY_AP && it != State.BUSY }) {
            assertEquals(state.name, ScanAnyway.NOT_OFFERED, ScanAnyway.of(state, available = true, callActive = false))
            assertEquals(state.name, ScanAnyway.NOT_OFFERED, ScanAnyway.of(state, available = true, callActive = true))
        }
    }

    @Test
    fun `log lines have counts and outcomes, never a name, and no toString shows one`() {
        val reply = HotspotNetworks.replyOf(WifiScan.answer(hex(EXAMPLE))!!)
        val list = HotspotNetworks.entries(reply.seen, on = "Example Net")
        assertEquals("[WIFI] Hotspot picker: 2 networks listed, the current one among them: yes (listed)", HotspotNetworks.logLine(list, State.LISTED))
        assertEquals("[WIFI] Hotspot picker: 1 network listed, the current one among them: no (scanning)", HotspotNetworks.logLine(list.drop(1), State.SCANNING))
        assertEquals(
            "[UI_ACTION] Hotspot picked from the list: the current network: yes, the adapter's: yes, 2.4 GHz, signal 4/4",
            HotspotNetworks.pickLine(list.first()),
        )
        assertEquals("[WIFI] the adapter's networks, its last look: ok, 2 heard, 3 s old", HotspotNetworks.replyLine("its last look", reply))
        assertEquals("[WIFI] the adapter's networks, a full scan: scanning", HotspotNetworks.replyLine("a full scan", Reply.Answer(Status.SCANNING, emptyList(), null)))
        assertEquals("[WIFI] the adapter's networks, a full scan: busy", HotspotNetworks.replyLine("a full scan", Reply.Answer(Status.BUSY, emptyList(), null)))
        assertEquals("[WIFI] the adapter's networks, the scan's outcome: the session ended during the scan", HotspotNetworks.replyLine("the scan's outcome", Reply.LinkLost))
        assertEquals("[WIFI] the adapter's networks, its last look: its firmware doesn't list networks", HotspotNetworks.replyLine("its last look", Reply.NotSupported))
        assertEquals("[WIFI] the adapter's networks, a full scan: no answer Carlink could read", HotspotNetworks.replyLine("a full scan", Reply.NoAnswer))
        // Busy with CarPlay's Wi-Fi, a forced scan, and one Carlink withheld.
        val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)
        assertEquals(
            "[WIFI] the adapter's networks, a full scan: busy: CarPlay's Wi-Fi holds the radio, no hotspot set up",
            HotspotNetworks.replyLine("a full scan", busyAp),
        )
        assertEquals("[WIFI] the adapter's networks, a forced scan: scanning", HotspotNetworks.replyLine("a forced scan", Reply.Answer(Status.SCANNING, emptyList(), null)))
        assertEquals(
            "[WIFI] the adapter's networks, a forced scan: not sent, a phone call is on",
            HotspotNetworks.replyLine("a forced scan", Reply.Withheld("a phone call is on")),
        )
        assertEquals(
            "[WIFI] Hotspot picker: 0 networks listed, the current one among them: no (busy: CarPlay's Wi-Fi holds the radio, no hotspot set up)",
            HotspotNetworks.logLine(emptyList(), State.BUSY_AP),
        )
        assertEquals(
            "[WIFI] Hotspot picker: 2 networks listed, the current one among them: yes (scanning, a forced scan)",
            HotspotNetworks.logLine(list, State.FORCED_SCANNING),
        )
        // Refresh's forced scan, once each (Scan anyway's line until 1 Dec): a restart only with a phone in CarPlay.
        assertEquals("[UI_ACTION] Hotspot picker: Refresh forced the scan (CarPlay restarts)", HotspotNetworks.forcedLine(phoneInCarPlay = true))
        assertEquals("[UI_ACTION] Hotspot picker: Refresh forced the scan (no phone in CarPlay)", HotspotNetworks.forcedLine(phoneInCarPlay = false))
        // And the one that never ran.
        val still = Reply.StillBusy("the adapter answered busy to each of 8 forced asks over 10 s")
        assertEquals(
            "[WIFI] Hotspot picker: still busy, no forced scan ran: the adapter answered busy to each of 8 forced asks over 10 s",
            HotspotNetworks.stillBusyLine(still),
        )
        assertEquals(
            "[WIFI] Hotspot picker: 0 networks listed, the current one among them: no (still busy, no forced scan ran)",
            HotspotNetworks.logLine(emptyList(), State.STILL_BUSY),
        )
        val shown = listOf(list.toString(), reply.toString(), reply.seen.toString(), Name.Text(PHONE).toString(), Name.ofBytes(byteArrayOf(0x54, 0xE9.toByte())).toString())
        for (s in shown) assertFalse(s, s.contains("Example") || s.contains("Test") || s.contains("Caf"))
    }

    private companion object {
        /** The protocol doc's example answer (enigy/ocbm fa3ac75, "MGMT_WIFI_SCAN (0x0F)"), verbatim. */
        const val EXAMPLE = """82 0f 00 03 00 02
0b 45 78 61 6d 70 6c 65 20 4e 65 74 85 09 d8 01 03
04 43 61 66 e9 3c 14 b9 00 04"""

        /** Made-up networks: an iPhone's hotspot (curly apostrophe), the same name typed straight, a car's, another. */
        const val PHONE = "Test’s Phone"
        const val PHONE_STRAIGHT = "Test's Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
