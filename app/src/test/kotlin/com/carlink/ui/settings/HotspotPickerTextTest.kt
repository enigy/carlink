package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Entry
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.ScanAnyway
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.WifiLinkSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's words ([HotspotPickerText]): one plain line per cause with what to do, the typed name always the
 * way out; under Refresh what it does, where the adapter is busy that it scans anyway, its cost true with a phone in
 * CarPlay and with none, and no question after it; the owner's line where the adapter stays busy all the same; an entry's
 * bands, signal in words, the head unit's mark, the adapter's hotspot, and why one takes no tap; and after a pick, that the
 * hotspot likely needs 2.4 GHz, an iPhone's switch the example, only where the adapter heard the network on 5 GHz alone and
 * this head unit reports no 5 GHz. Made-up names only.
 */
class HotspotPickerTextTest {
    private fun entry(
        name: String,
        bands: Set<Band>,
        dbm: Int = -50,
    ) = Entry(Name.Text(name), bands, dbm, current = false)

    @Test
    fun `each cause in one line with what to do`() {
        val alone =
            mapOf(
                State.ASKING to "Asking the adapter which Wi-Fi networks it hears...",
                State.SCANNING to "The adapter is scanning for Wi-Fi networks; CarPlay may pause for a few seconds.",
                State.FORCED_SCANNING to "The adapter is scanning for Wi-Fi networks; CarPlay is restarting, back in about 20 seconds.",
                State.NO_SESSION to "Connect to the adapter first: it lists the Wi-Fi networks it hears. Until then, type the hotspot's name below.",
                State.NOT_SUPPORTED to "This adapter's firmware can't list Wi-Fi networks. Update it, or type the hotspot's name below.",
                State.NO_RADIO to "This adapter has no Wi-Fi station to scan with, so it can't list networks. Type the hotspot's name below.",
                // The owner's words, 1 Dec, verbatim.
                State.BUSY to "The adapter is busy just now. Tap Refresh to scan anyway, or type the hotspot's name below.",
                // What Refresh does there is said under it (refreshNote): the line itself ends with the typed name.
                State.BUSY_AP to "The adapter can't scan while its CarPlay Wi-Fi is up and no hotspot is set up yet. Type the hotspot's name below.",
                // The owner's words, 1 Dec, verbatim.
                State.STILL_BUSY to "The adapter is still busy. Tap Reset connection, then open this list again, or type the hotspot's name below.",
                State.SCAN_FAILED to "The adapter's scan didn't finish. Tap Refresh to try again, or type the hotspot's name below.",
                State.NO_ANSWER to "The adapter didn't answer. Tap Refresh to try again, or type the hotspot's name below.",
                State.LINK_LOST to "The link to the adapter dropped during the scan. Carlink asks again once it has reconnected, or type the hotspot's name below.",
                State.NONE_HEARD to "The adapter hears no Wi-Fi networks. Turn the hotspot on and tap Refresh, or type its name below.",
                State.LISTED to "The Wi-Fi networks the adapter hears. Tap the hotspot.",
            )
        assertEquals("every state has its line", State.entries.toSet(), alone.keys)
        for ((state, line) in alone) assertEquals(state.name, line, HotspotPickerText.stateLine(state, listed = state == State.LISTED))
    }

    @Test
    fun `with a list on screen from before, the line says so`() {
        val withList =
            mapOf(
                State.SCANNING to
                    "The adapter is scanning for Wi-Fi networks; CarPlay may pause for a few seconds. Meanwhile the list shows what it heard before.",
                State.FORCED_SCANNING to
                    "The adapter is scanning for Wi-Fi networks; CarPlay is restarting, back in about 20 seconds. Meanwhile the list shows what it heard before.",
                State.BUSY to "The adapter is busy just now: the list shows what it heard before. Tap Refresh to scan anyway.",
                State.BUSY_AP to "The adapter can't scan while its CarPlay Wi-Fi is up and no hotspot is set up yet: the list shows what it heard before.",
                State.SCAN_FAILED to "The adapter's scan didn't finish: the list shows what it heard before. Tap Refresh to try again.",
                State.NO_ANSWER to "The adapter didn't answer: the list shows what it heard before. Tap Refresh to try again.",
                State.LINK_LOST to "The link to the adapter dropped during the scan: the list shows what it heard before. Carlink asks again once it has reconnected.",
                // The owner's line as it is, a list from before or none.
                State.STILL_BUSY to "The adapter is still busy. Tap Reset connection, then open this list again, or type the hotspot's name below.",
            )
        for ((state, line) in withList) assertEquals(state.name, line, HotspotPickerText.stateLine(state, listed = true))
        assertEquals("The Wi-Fi networks the adapter hears. Tap the hotspot.", HotspotPickerText.stateLine(State.LISTED, listed = true, ageSeconds = 59))
        assertEquals("The Wi-Fi networks the adapter heard 3 minutes ago. Tap the hotspot.", HotspotPickerText.stateLine(State.LISTED, listed = true, ageSeconds = 200))
        assertEquals("Refresh has the adapter scan again: CarPlay may pause for a few seconds.", HotspotPickerText.REFRESH_NOTE)
    }

    @Test
    fun `under Refresh - a scan that may pause CarPlay, or where the adapter is busy a scan anyway with its cost, and not during a call`() {
        // The cost, said under Refresh before its one tap (no question after it): with a phone in CarPlay, it restarts,
        // about 20 seconds without it (as built, about 14 to 20); with none, nothing is interrupted.
        assertEquals("Refresh scans anyway: CarPlay restarts, about 20 seconds without it.", HotspotPickerText.REFRESH_ANYWAY)
        assertEquals("Refresh scans anyway: no iPhone is connected, so nothing is interrupted; the scan takes a few seconds.", HotspotPickerText.REFRESH_ANYWAY_NO_PHONE)
        assertEquals("Not during a call.", HotspotPickerText.NOT_DURING_CALL)
        for (busy in listOf(State.BUSY_AP, State.BUSY)) {
            assertEquals(HotspotPickerText.REFRESH_ANYWAY, HotspotPickerText.refreshNote(busy, true, ScanAnyway.OFFERED, phoneInCarPlay = true))
            assertEquals(HotspotPickerText.REFRESH_ANYWAY_NO_PHONE, HotspotPickerText.refreshNote(busy, true, ScanAnyway.OFFERED, phoneInCarPlay = false))
            // During a call Refresh waits, and says why, whatever a phone costs.
            assertEquals(HotspotPickerText.NOT_DURING_CALL, HotspotPickerText.refreshNote(busy, false, ScanAnyway.NOT_DURING_CALL, phoneInCarPlay = true))
            assertNull("no session to send it over", HotspotPickerText.refreshNote(busy, false, ScanAnyway.NOT_OFFERED, phoneInCarPlay = true))
        }
        // Where Refresh scans: that CarPlay may pause; nothing where it waits, can't help, or isn't live.
        assertEquals("Refresh has the adapter scan again: CarPlay may pause for a few seconds.", HotspotPickerText.refreshNote(State.LISTED, true, ScanAnyway.NOT_OFFERED, true))
        assertNull(HotspotPickerText.refreshNote(State.LISTED, false, ScanAnyway.NOT_OFFERED, true))
        for (state in listOf(State.FORCED_SCANNING, State.SCANNING, State.STILL_BUSY, State.NO_RADIO, State.LINK_LOST)) {
            assertNull(state.name, HotspotPickerText.refreshNote(state, true, ScanAnyway.NOT_OFFERED, true))
        }
        // The line over the list says why the adapter is busy; it never names a button of its own (Scan anyway's went on 1 Dec).
        for (state in State.entries) {
            for (listed in listOf(false, true)) assertTrue(state.name, !HotspotPickerText.stateLine(state, listed).contains("Scan anyway"))
        }
    }

    @Test
    fun `the forced scan under way says CarPlay is restarting only where a phone was in CarPlay as it was asked for`() {
        assertEquals(
            "The adapter is scanning for Wi-Fi networks; CarPlay is restarting, back in about 20 seconds.",
            HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = true),
        )
        assertEquals(
            "The adapter is scanning for Wi-Fi networks; it takes a few seconds.",
            HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = false),
        )
        assertEquals(
            "The adapter is scanning for Wi-Fi networks; it takes a few seconds. Meanwhile the list shows what it heard before.",
            HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = true, carPlayRestarts = false),
        )
        for (state in State.entries.filter { it != State.FORCED_SCANNING }) {
            for (listed in listOf(false, true)) {
                assertEquals(
                    "only the forced scan's line hangs on it: ${state.name}",
                    HotspotPickerText.stateLine(state, listed, carPlayRestarts = true),
                    HotspotPickerText.stateLine(state, listed, carPlayRestarts = false),
                )
            }
        }
    }

    @Test
    fun `how old the adapter's list is, in words`() {
        assertNull(HotspotPickerText.ago(null))
        assertNull(HotspotPickerText.ago(30))
        assertEquals("a minute ago", HotspotPickerText.ago(60))
        assertEquals("a minute ago", HotspotPickerText.ago(119))
        assertEquals("2 minutes ago", HotspotPickerText.ago(120))
        assertEquals("59 minutes ago", HotspotPickerText.ago(3599))
        assertEquals("over an hour ago", HotspotPickerText.ago(3600))
        assertEquals("over an hour ago", HotspotPickerText.ago(0xFFFE))
    }

    @Test
    fun `an entry - its bands, its signal in words, the head unit's mark, the adapter's hotspot, and why it takes no tap`() {
        assertEquals("2.4 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_2_4)))
        assertEquals("5 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_5)))
        assertEquals("2.4 and 5 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_5, Band.GHZ_2_4)))
        assertEquals("", HotspotPickerText.bandLabel(emptySet()))
        assertEquals(listOf("Very weak signal", "Weak signal", "Fair signal", "Good signal", "Strong signal"), (0..4).map(HotspotPickerText::signalWords))
        val phone = entry(PHONE, setOf(Band.GHZ_2_4, Band.GHZ_5)).copy(current = true, stored = true)
        assertEquals(PHONE, HotspotPickerText.entryTitle(phone))
        assertEquals("2.4 and 5 GHz. Strong signal. This head unit is on it now. The adapter is set up for this one.", HotspotPickerText.entryLine(phone))
        assertNull(HotspotPickerText.reason(phone))
        assertEquals("Fair signal.", HotspotPickerText.entryLine(entry(CAR, emptySet(), dbm = -70)))
        assertEquals(
            "5 GHz. Strong signal. This network's security isn't one the adapter can join.",
            HotspotPickerText.entryLine(entry(CAR, setOf(Band.GHZ_5)).copy(security = Security.NOT_JOINABLE)),
        )
        assertEquals(
            "2.4 GHz. Weak signal. This network has no password, and the Wi-Fi link needs one.",
            HotspotPickerText.entryLine(entry(HOTSPOT, setOf(Band.GHZ_2_4), dbm = -80).copy(security = Security.OPEN)),
        )
        val latin = Entry(Name.ofBytes("Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte()))!!, setOf(Band.GHZ_2_4), -80, false)
        assertEquals("Test Caf�", HotspotPickerText.entryTitle(latin))
        assertEquals("2.4 GHz. Weak signal. Its name isn't UTF-8 text, so Carlink can't send it.", HotspotPickerText.entryLine(latin))
        // One reason, the first that holds: the security before the name.
        assertEquals(HotspotPickerText.OPEN, HotspotPickerText.reason(latin.copy(security = Security.OPEN)))
    }

    @Test
    fun `a network picked - 2_4 GHz likely needed, an iPhone's switch the example, only for one heard on 5 GHz alone where this head unit reports no 5 GHz`() {
        val fiveOnly = entry(PHONE, setOf(Band.GHZ_5))
        // The words the panel's Hotspot band row ended with, unchanged; since 30 Nov the dialog is the one place they show.
        assertEquals("This head unit doesn't report 5 GHz Wi-Fi, so the hotspot likely needs to be on 2.4 GHz.", HotspotPickerText.NO_5GHZ)
        assertEquals("On an iPhone, Settings › Personal Hotspot › Maximize Compatibility on is 2.4 GHz.", HotspotPickerText.BAND_EXAMPLE)
        assertEquals(
            listOf(
                "This head unit doesn't report 5 GHz Wi-Fi, so the hotspot likely needs to be on 2.4 GHz. " +
                    "On an iPhone, Settings › Personal Hotspot › Maximize Compatibility on is 2.4 GHz.",
            ),
            HotspotPickerText.entryHints(fiveOnly, fiveGhz = false),
        )
        assertEquals(emptyList<String>(), HotspotPickerText.entryHints(fiveOnly, fiveGhz = true))
        assertEquals(emptyList<String>(), HotspotPickerText.entryHints(entry(CAR, setOf(Band.GHZ_2_4, Band.GHZ_5)), fiveGhz = false))
        assertEquals(emptyList<String>(), HotspotPickerText.entryHints(entry(CAR, setOf(Band.GHZ_2_4)), fiveGhz = false))
        assertEquals(emptyList<String>(), HotspotPickerText.entryHints(entry(HOTSPOT, emptySet()), fiveGhz = false))
    }

    @Test
    fun `the network the adapter is set up for, tapped - one line that Send gives it the password again`() {
        val stored = entry(HOTSPOT, setOf(Band.GHZ_2_4)).copy(stored = true)
        assertEquals(
            listOf("The adapter is set up for this hotspot already: Send gives it the password again, the new one if it changed."),
            HotspotPickerText.entryHints(stored, fiveGhz = true),
        )
        assertEquals(HotspotPickerText.STORED_AGAIN, HotspotPickerText.entryHints(stored.copy(bands = setOf(Band.GHZ_5)), fiveGhz = false).first())
    }

    @Test
    fun `the panel's row - what stands in the way, then firmware without the list, the hotspot set up, else what the list does`() {
        assertEquals("Connect to the adapter first.", HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NO_SESSION, parked = true, supported = null, setUp = null))
        assertTrue(HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NOT_SUPPORTED, parked = true, supported = true, setUp = null).contains("firmware"))
        assertTrue(HotspotPickerText.summaryLine(WifiLinkSetup.Sent.NO_STATION, parked = true, supported = true, setUp = null).contains("Use USB"))
        assertEquals("While parked.", HotspotPickerText.summaryLine(null, parked = false, supported = true, setUp = HOTSPOT))
        assertEquals(
            "This adapter's firmware can't list Wi-Fi networks, so Choose asks for the hotspot's name. Update it to pick from a list.",
            HotspotPickerText.summaryLine(null, parked = true, supported = false, setUp = null),
        )
        assertEquals(
            "The adapter is set up for \"$HOTSPOT\". Change picks another hotspot, or sends this one again.",
            HotspotPickerText.summaryLine(null, parked = true, supported = true, setUp = HOTSPOT),
        )
        assertEquals(
            "Pick the hotspot from the Wi-Fi networks the adapter hears, and its name goes in exactly as the network has it.",
            HotspotPickerText.summaryLine(null, parked = true, supported = true, setUp = null),
        )
        assertEquals("Not listed? Type its name.", HotspotPickerText.TYPE_IT)
        assertEquals("Change", HotspotPickerText.CHANGE)
    }

    @Test
    fun `the network step's words - its title, Send, Back, the fields and the eye, and the picked network's password line`() {
        assertEquals("Send to the adapter", HotspotPickerText.SEND_TITLE)
        assertEquals("Send", HotspotPickerText.SEND)
        assertEquals("Sending...", HotspotPickerText.SENDING)
        assertEquals("Back", HotspotPickerText.BACK)
        assertEquals("Hotspot name", HotspotPickerText.NAME_LABEL)
        assertEquals("Password", HotspotPickerText.PASSWORD_LABEL)
        assertEquals("Show the password", HotspotPickerText.SHOW_PASSWORD)
        assertEquals("Hide the password", HotspotPickerText.HIDE_PASSWORD)
        assertEquals(
            "Its Wi-Fi password, as the device serving the hotspot shows it: a phone, the vehicle's own hotspot, or another device. " +
                "Only a hash of the password is sent.",
            HotspotPickerText.PASSWORD_BODY,
        )
    }

    private companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
