package com.carlink.link

import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Entry
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The hotspot picker's list from what the adapter's station hears ([HotspotNetworks]): a name as its bytes say, one entry
 * per name with its bands and its strongest signal, the head unit's network first, then the strongest; the signal on
 * Android's own scale; what the list says, cause by cause; and no name in any log line or [toString]. Made-up names only.
 */
class HotspotNetworksTest {
    private fun seen(
        name: String,
        band: Band?,
        dbm: Int,
    ) = Seen(Name.Text(name), band, dbm)

    @Test
    fun `a name is its bytes - UTF-8 is text sent as it is, other bytes are listed as not text, and a hidden network is left out`() {
        // The curly apostrophe's three bytes and a space at the end, both kept: the adapter joins the name byte for byte.
        val curly = "$PHONE ".toByteArray(Charsets.UTF_8)
        val name = Name.ofBytes(curly)
        assertEquals(Name.Text("$PHONE "), name)
        assertArrayEquals(curly, (name as Name.Text).text.toByteArray(Charsets.UTF_8))
        assertEquals(Name.Text(CAR), Name.ofBytes(CAR.toByteArray(Charsets.UTF_8)))
        // "Test Caf" and an 0xE9 alone, as a Latin-1 device names itself: not UTF-8, so shown as near as it reads, never sent.
        val latin = "Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte())
        val notText = Name.ofBytes(latin) as Name.NotText
        assertEquals("Test Caf�", notText.shown)
        assertEquals("its bytes tell it apart", "5465737420436166e9", notText.key)
        assertEquals(Name.ofBytes(latin), notText)
        // Hidden: no bytes, or all zero.
        assertNull(Name.ofBytes(ByteArray(0)))
        assertNull(Name.ofBytes(ByteArray(8)))
    }

    @Test
    fun `a band by its frequency, on Android's own edges`() {
        assertEquals(Band.GHZ_2_4, Band.of(2412))
        assertEquals(Band.GHZ_2_4, Band.of(2484))
        assertEquals(Band.GHZ_5, Band.of(5160))
        assertEquals(Band.GHZ_5, Band.of(5885))
        assertEquals(Band.GHZ_6, Band.of(5955))
        assertEquals(Band.GHZ_6, Band.of(7115))
        assertNull("not known", Band.of(0))
        assertNull(Band.of(2400))
        assertNull(Band.of(5900))
    }

    @Test
    fun `one entry per name, its bands together and its strongest signal, and the two apostrophes stay two networks`() {
        val list =
            HotspotNetworks.entries(
                listOf(
                    seen(HOTSPOT, Band.GHZ_2_4, -70),
                    seen(HOTSPOT, Band.GHZ_5, -60),
                    seen(HOTSPOT, Band.GHZ_5, -80),
                    seen(PHONE, Band.GHZ_5, -50),
                    seen(PHONE_STRAIGHT, Band.GHZ_2_4, -65),
                    seen(CAR, null, -75),
                ),
            )
        assertEquals(
            listOf(
                Entry(Name.Text(PHONE), setOf(Band.GHZ_5), -50, current = false),
                Entry(Name.Text(HOTSPOT), setOf(Band.GHZ_2_4, Band.GHZ_5), -60, current = false),
                Entry(Name.Text(PHONE_STRAIGHT), setOf(Band.GHZ_2_4), -65, current = false),
                Entry(Name.Text(CAR), emptySet(), -75, current = false),
            ),
            list,
        )
        assertEquals(PHONE, list.first().text)
    }

    @Test
    fun `the head unit's network comes first and marked, then the strongest, and equal signals go by name`() {
        val heard = listOf(seen(HOTSPOT, Band.GHZ_2_4, -50), seen("test b", Band.GHZ_5, -70), seen(CAR, Band.GHZ_5, -70), seen(PHONE, Band.GHZ_2_4, -88))
        val list = HotspotNetworks.entries(heard, on = PHONE)
        assertEquals(listOf(PHONE, HOTSPOT, "test b", CAR), list.map { it.text })
        assertEquals(listOf(true, false, false, false), list.map { it.current })
        // Its name in the other apostrophe's form is another network: not marked.
        assertTrue(HotspotNetworks.entries(heard, on = PHONE_STRAIGHT).none { it.current })
        // Android names no network to Carlink (no location), or the adapter doesn't hear it: nothing marked, nothing made up.
        assertTrue(HotspotNetworks.entries(heard, on = null).none { it.current })
        assertEquals(4, HotspotNetworks.entries(heard, on = "Other Network").size)
    }

    @Test
    fun `a name that isn't UTF-8 is an entry too, one Carlink can't send`() {
        val latin = Name.ofBytes("Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte()))!!
        val list = HotspotNetworks.entries(listOf(Seen(latin, Band.GHZ_2_4, -60), Seen(latin, Band.GHZ_5, -70), seen(HOTSPOT, Band.GHZ_2_4, -80)))
        assertEquals(2, list.size)
        assertNull(list.first().text)
        assertEquals(setOf(Band.GHZ_2_4, Band.GHZ_5), list.first().bands)
        assertEquals(HOTSPOT, list.last().text)
    }

    @Test
    fun `the signal's level is Android's - its five levels from -100 to -55 dBm`() {
        val levels = listOf(-120, -100, -89, -88, -78, -77, -67, -66, -56, -55, -30).map(HotspotNetworks::signalLevel)
        assertEquals(listOf(0, 0, 0, 1, 1, 2, 2, 3, 3, 4, 4), levels)
        assertEquals(3, Entry(Name.Text(HOTSPOT), emptySet(), -60, current = false).level)
    }

    @Test
    fun `what the list says - scanning, asking, each answer, and none heard`() {
        val some = Reply.Networks(listOf(seen(HOTSPOT, Band.GHZ_2_4, -60)), ageSeconds = 120)
        assertEquals(State.ASKING, State.of(null, scanning = false, listed = false))
        assertEquals("a full scan under way, whatever came before", State.SCANNING, State.of(Reply.Failed, scanning = true, listed = true))
        assertEquals(State.NO_SESSION, State.of(Reply.NoSession, scanning = false, listed = false))
        assertEquals(State.NOT_SUPPORTED, State.of(Reply.NotSupported, scanning = false, listed = false))
        assertEquals(State.BUSY, State.of(Reply.Busy, scanning = false, listed = true))
        assertEquals(State.FAILED, State.of(Reply.Failed, scanning = false, listed = false))
        assertEquals(State.LISTED, State.of(some, scanning = false, listed = true))
        assertEquals(State.NONE_HEARD, State.of(Reply.Networks(emptyList()), scanning = false, listed = false))
        // Only hidden networks heard: none to list.
        val hidden = Reply.Networks(emptyList())
        assertTrue(HotspotNetworks.entries(hidden.seen).isEmpty())
        assertEquals(State.NONE_HEARD, State.of(hidden, scanning = false, listed = false))
    }

    @Test
    fun `log lines have counts and outcomes, never a name, and no toString shows one`() {
        val list = HotspotNetworks.entries(listOf(seen(PHONE, Band.GHZ_5, -50), seen(HOTSPOT, Band.GHZ_2_4, -70)), on = PHONE)
        assertEquals(
            "[WIFI] Hotspot picker: 2 networks listed, the current one among them: yes (listed)",
            HotspotNetworks.logLine(list, State.LISTED),
        )
        assertEquals(
            "[WIFI] Hotspot picker: 1 network listed, the current one among them: no (scanning)",
            HotspotNetworks.logLine(list.drop(1), State.SCANNING),
        )
        assertEquals(
            "[UI_ACTION] Hotspot picked from the list: the current network: yes, 5 GHz, signal 4/4",
            HotspotNetworks.pickLine(list.first()),
        )
        val heard = Reply.Networks(listOf(seen(PHONE, Band.GHZ_5, -50)), ageSeconds = 40)
        assertEquals("[WIFI] the adapter's networks, its last look: 1 heard, 40 s old", HotspotNetworks.replyLine(false, heard))
        assertEquals("[WIFI] the adapter's networks, a full scan: 0 heard", HotspotNetworks.replyLine(true, Reply.Networks(emptyList())))
        assertEquals("[WIFI] the adapter's networks, a full scan: busy", HotspotNetworks.replyLine(true, Reply.Busy))
        assertEquals("[WIFI] the adapter's networks, its last look: its firmware doesn't list networks", HotspotNetworks.replyLine(false, Reply.NotSupported))
        assertEquals("[WIFI] the adapter's networks, a full scan: no answer Carlink could read", HotspotNetworks.replyLine(true, Reply.Failed))
        val shown =
            listOf(
                list.toString(),
                heard.toString(),
                heard.seen.toString(),
                Name.Text(PHONE).toString(),
                Name.ofBytes(byteArrayOf(0x54, 0xE9.toByte())).toString(),
            )
        for (s in shown) assertFalse(s, s.contains("Test") || s.contains("T�"))
    }

    private companion object {
        /** Made-up networks: an iPhone's hotspot (curly apostrophe), the same name typed straight, a car's, another. */
        const val PHONE = "Test’s Phone"
        const val PHONE_STRAIGHT = "Test's Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
