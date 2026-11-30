package com.carlink.ui.settings

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Entry
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.State
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's words ([HotspotPickerText]): one plain line per cause with what to do, the typed name always the
 * way out; an entry's bands, signal in words and the head unit's mark; and after a pick, the hotspot band's own hint only
 * where the adapter heard the network on 5 GHz alone and this head unit reports no 5 GHz. Made-up names only.
 */
class HotspotPickerTextTest {
    private fun entry(
        name: String,
        bands: Set<Band>,
        dbm: Int = -50,
        current: Boolean = false,
    ) = Entry(Name.Text(name), bands, dbm, current)

    @Test
    fun `each cause in one line with what to do, and a failed Refresh keeps the list it had`() {
        assertEquals("Asking the adapter which Wi-Fi networks it hears...", HotspotPickerText.stateLine(State.ASKING, listed = false))
        assertEquals(
            "The adapter is looking for Wi-Fi networks; CarPlay's picture may pause for a moment.",
            HotspotPickerText.stateLine(State.SCANNING, listed = false),
        )
        assertEquals(
            "The adapter is looking for Wi-Fi networks; CarPlay's picture may pause for a moment. Meanwhile the list shows what it heard before.",
            HotspotPickerText.stateLine(State.SCANNING, listed = true),
        )
        assertEquals(
            "Connect to the adapter first: it lists the Wi-Fi networks it hears. Until then, type the hotspot's name below.",
            HotspotPickerText.stateLine(State.NO_SESSION, listed = false),
        )
        assertEquals(
            "This adapter's firmware can't list Wi-Fi networks. Update it, or type the hotspot's name below.",
            HotspotPickerText.stateLine(State.NOT_SUPPORTED, listed = false),
        )
        assertEquals(
            "The adapter is busy just now. Tap Refresh in a moment, or type the hotspot's name below.",
            HotspotPickerText.stateLine(State.BUSY, listed = false),
        )
        assertEquals(
            "The adapter is busy just now: the list shows what it heard before. Tap Refresh in a moment.",
            HotspotPickerText.stateLine(State.BUSY, listed = true),
        )
        assertEquals(
            "The adapter didn't answer. Tap Refresh to try again, or type the hotspot's name below.",
            HotspotPickerText.stateLine(State.FAILED, listed = false),
        )
        assertEquals(
            "The adapter didn't answer: the list shows what it heard before. Tap Refresh to try again.",
            HotspotPickerText.stateLine(State.FAILED, listed = true),
        )
        assertEquals(
            "The adapter hears no Wi-Fi networks. Turn the hotspot on and tap Refresh, or type its name below.",
            HotspotPickerText.stateLine(State.NONE_HEARD, listed = false),
        )
        assertEquals("The Wi-Fi networks the adapter hears. Tap the hotspot.", HotspotPickerText.stateLine(State.LISTED, listed = true))
        assertEquals("The Wi-Fi networks the adapter hears. Tap the hotspot.", HotspotPickerText.stateLine(State.LISTED, listed = true, ageSeconds = 59))
        assertEquals(
            "The Wi-Fi networks the adapter heard 3 minutes ago. Tap the hotspot.",
            HotspotPickerText.stateLine(State.LISTED, listed = true, ageSeconds = 200),
        )
    }

    @Test
    fun `how old the adapter's look is, in words, and when Refresh is offered`() {
        assertNull(HotspotPickerText.ago(null))
        assertNull(HotspotPickerText.ago(30))
        assertEquals("a minute ago", HotspotPickerText.ago(60))
        assertEquals("a minute ago", HotspotPickerText.ago(119))
        assertEquals("2 minutes ago", HotspotPickerText.ago(120))
        assertEquals("59 minutes ago", HotspotPickerText.ago(3599))
        assertEquals("over an hour ago", HotspotPickerText.ago(3600))
        val offered = State.entries.filter(HotspotPickerText::refreshOffered)
        assertEquals("not while asking or scanning, nor with nothing to ask", listOf(State.BUSY, State.FAILED, State.NONE_HEARD, State.LISTED), offered)
        assertEquals("Refresh has the adapter look again; CarPlay's picture may pause for a moment.", HotspotPickerText.REFRESH_NOTE)
    }

    @Test
    fun `an entry - its bands, its signal in words, the head unit's mark, and a name Carlink can't send`() {
        assertEquals("2.4 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_2_4)))
        assertEquals("5 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_5)))
        assertEquals("2.4 and 5 GHz", HotspotPickerText.bandLabel(setOf(Band.GHZ_5, Band.GHZ_2_4)))
        assertEquals("2.4, 5 and 6 GHz", HotspotPickerText.bandLabel(Band.entries.toSet()))
        assertEquals("", HotspotPickerText.bandLabel(emptySet()))
        assertEquals(
            listOf("Very weak signal", "Weak signal", "Fair signal", "Good signal", "Strong signal"),
            (0..4).map(HotspotPickerText::signalWords),
        )
        val phone = entry(PHONE, setOf(Band.GHZ_2_4, Band.GHZ_5), dbm = -50, current = true)
        assertEquals(PHONE, HotspotPickerText.entryTitle(phone))
        assertEquals("2.4 and 5 GHz. Strong signal. This head unit is on it now.", HotspotPickerText.entryLine(phone))
        assertEquals("Fair signal.", HotspotPickerText.entryLine(entry(CAR, emptySet(), dbm = -70)))
        val latin = Entry(Name.ofBytes("Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte()))!!, setOf(Band.GHZ_2_4), -80, false)
        assertEquals("Test Caf�", HotspotPickerText.entryTitle(latin))
        assertEquals("2.4 GHz. Weak signal. Its name isn't UTF-8 text, so Carlink can't send it.", HotspotPickerText.entryLine(latin))
    }

    @Test
    fun `after a pick, the hotspot band's hint only for a network heard on 5 GHz alone where this head unit reports no 5 GHz`() {
        val fiveOnly = entry(PHONE, setOf(Band.GHZ_5))
        val hint = "This head unit doesn't report 5 GHz Wi-Fi, so the hotspot likely needs to be on 2.4 GHz."
        assertEquals(hint, LinkModeText.HOTSPOT_NO_5GHZ)
        assertEquals("Picked \"$PHONE\", heard on 5 GHz. $hint", HotspotPickerText.pickedLine(fiveOnly, fiveGhz = false))
        assertEquals("Picked \"$PHONE\", heard on 5 GHz.", HotspotPickerText.pickedLine(fiveOnly, fiveGhz = true))
        assertEquals("Picked \"$CAR\", heard on 2.4 and 5 GHz.", HotspotPickerText.pickedLine(entry(CAR, setOf(Band.GHZ_2_4, Band.GHZ_5)), fiveGhz = false))
        assertEquals("Picked \"$CAR\", heard on 2.4 GHz.", HotspotPickerText.pickedLine(entry(CAR, setOf(Band.GHZ_2_4)), fiveGhz = false))
        assertEquals("Picked \"$HOTSPOT\".", HotspotPickerText.pickedLine(entry(HOTSPOT, emptySet()), fiveGhz = false))
        // The hotspot band row's line is as it was: the hint is the same words.
        assertTrue(LinkModeText.hotspotBandLine(false).endsWith(" $hint"))
        assertFalse(LinkModeText.hotspotBandLine(true).contains(hint))
    }

    @Test
    fun `the row's line - the pick the field holds, else why the list can't be had, else what it does`() {
        val picked = entry(PHONE, setOf(Band.GHZ_2_4))
        assertEquals(HotspotPickerText.pickedLine(picked, false), HotspotPickerText.rowLine(supported = null, picked = picked, fiveGhz = false))
        assertEquals(HotspotPickerText.stateLine(State.NO_SESSION, false), HotspotPickerText.rowLine(supported = null, picked = null, fiveGhz = true))
        assertEquals(HotspotPickerText.stateLine(State.NOT_SUPPORTED, false), HotspotPickerText.rowLine(supported = false, picked = null, fiveGhz = true))
        assertEquals(
            "Pick the hotspot from the Wi-Fi networks the adapter hears, and its name goes in exactly as the network has it.",
            HotspotPickerText.rowLine(supported = true, picked = null, fiveGhz = true),
        )
        assertEquals("Not listed? Type its name.", HotspotPickerText.TYPE_IT)
    }

    private companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
