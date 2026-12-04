package com.carlink.ocbm

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** MGMT_INFO's `wifi_link` object as the adapter sends it (the plan's contract item 5), the malformed and the missing too. */
class WifiLinkInfoTest {
    private fun info(wifiLink: String) = """{"name":"CarLink-0000","bt":"up","wifi_link":$wifiLink}"""

    @Test
    fun `each state the contract names, with both channels`() {
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.OFF, 0, 36), WifiLinkInfo.parse(info("""{"state":"off","channel":0,"ap_channel":36}""")))
        assertEquals(WifiLinkInfo.State.JOINING, WifiLinkInfo.parse(info("""{"state":"joining","channel":0,"ap_channel":36}"""))?.state)
        assertEquals(WifiLinkInfo.State.JOINED, WifiLinkInfo.parse(info("""{"state":"joined","channel":36,"ap_channel":36}"""))?.state)
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.LINKED, 149, 36), WifiLinkInfo.parse(info("""{"state":"linked","channel":149,"ap_channel":36}""")))
        assertEquals(WifiLinkInfo.State.UNSUPPORTED, WifiLinkInfo.parse(info("""{"state":"unsupported","channel":0,"ap_channel":36}"""))?.state)
    }

    @Test
    fun `channels differ only when both are known and not the same`() {
        assertTrue(WifiLinkInfo(WifiLinkInfo.State.JOINED, 149, 36).channelsDiffer)
        assertFalse(WifiLinkInfo(WifiLinkInfo.State.JOINED, 36, 36).channelsDiffer)
        assertFalse(WifiLinkInfo(WifiLinkInfo.State.JOINING, 0, 36).channelsDiffer)
        assertFalse(WifiLinkInfo(WifiLinkInfo.State.JOINED, 149, 0).channelsDiffer)
    }

    @Test
    fun `an adapter without the Wi-Fi link, and text that isn't JSON, give nothing`() {
        assertNull(WifiLinkInfo.parse("""{"name":"CarLink-0000","bt":"up"}"""))
        assertNull(WifiLinkInfo.parse(info("\"linked\"")))
        assertNull(WifiLinkInfo.parse("not json"))
        assertNull(WifiLinkInfo.parse(""))
    }

    @Test
    fun `the AP link's object, as ADDENDUM 24 item 9 lays it out`() {
        val up = WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"2.4","ap_channel":6}"""))!!
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.UP, 0, 6, WifiLinkInfo.Mode.AP, "2.4"), up)
        assertFalse("no hotspot, so no two channels", up.channelsDiffer)
        assertEquals(WifiLinkInfo.State.LINKED, WifiLinkInfo.parse(info("""{"mode":"ap","state":"linked","ap_band":"5","ap_channel":36}"""))?.state)
        assertEquals("5", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":5,"ap_channel":36}"""))?.apBand)
        assertEquals(WifiLinkInfo.Mode.OFF, WifiLinkInfo.parse(info("""{"mode":"off","state":"off","ap_band":"2.4","ap_channel":6}"""))?.mode)
        assertEquals(WifiLinkInfo.Mode.HOTSPOT, WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}"""))?.mode)
    }

    @Test
    fun `the three objects of round 3, byte for byte as the adapter side writes them`() {
        // notes/ocbm.md, ROUND 3 CONTRACT: no link, a hotspot stored (v1), mode ap (v2), each the last key of the object.
        val off = WifiLinkInfo.parse(info("""{"mode":"off","state":"off","channel":0,"ap_channel":36}"""))!!
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.OFF, 0, 36, WifiLinkInfo.Mode.OFF), off)
        val hotspot = WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}"""))!!
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.JOINED, 6, 6, WifiLinkInfo.Mode.HOTSPOT), hotspot)
        assertFalse("the hotspot object carries no trial", hotspot.bandPending)
        assertEquals(WifiLinkInfo.State.UNSUPPORTED, WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"unsupported","channel":0,"ap_channel":6}"""))?.state)
        val ap = WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"5","ap_channel":36,"band_pending":true}"""))!!
        assertEquals(WifiLinkInfo(WifiLinkInfo.State.UP, 0, 36, WifiLinkInfo.Mode.AP, "5", bandPending = true), ap)
    }

    @Test
    fun `a band change on trial is read only from the AP link's object, and only as a JSON true`() {
        assertFalse(WifiLinkInfo.parse(info("""{"mode":"ap","state":"linked","ap_band":"2.4","ap_channel":6,"band_pending":false}"""))!!.bandPending)
        assertFalse("round 1's object, no key", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"2.4","ap_channel":6}"""))!!.bandPending)
        assertFalse("not a boolean", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"5","ap_channel":36,"band_pending":"true"}"""))!!.bandPending)
        assertFalse("not a boolean", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"5","ap_channel":36,"band_pending":1}"""))!!.bandPending)
        assertFalse("another mode's object", WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6,"band_pending":true}"""))!!.bandPending)
    }

    @Test
    fun `an adapter from before ADDENDUM 24 names no mode, and a band or mode this Carlink doesn't know reads as such`() {
        assertNull(WifiLinkInfo.parse(info("""{"state":"joined","channel":36,"ap_channel":36}"""))!!.mode)
        val odd = WifiLinkInfo.parse(info("""{"mode":"mesh","state":"up","ap_band":"6","ap_channel":5}"""))!!
        assertEquals(WifiLinkInfo.Mode.UNKNOWN, odd.mode)
        assertNull(odd.apBand)
    }

    @Test
    fun `whether this adapter start is USB-only is read leniently, and absent on older firmware`() {
        // The firmware change after the 30 Nov drive; its name is still to be agreed, so nothing depends on it.
        assertEquals(true, WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6,"usb_only":true}"""))!!.usbOnly)
        assertEquals(false, WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","ap_band":"2.4","ap_channel":6,"usb_only":false}"""))!!.usbOnly)
        assertNull("older firmware", WifiLinkInfo.parse(info("""{"mode":"hotspot","state":"joined","channel":6,"ap_channel":6}"""))!!.usbOnly)
        assertNull("not a boolean", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","usb_only":"true"}"""))!!.usbOnly)
        assertNull("not a boolean", WifiLinkInfo.parse(info("""{"mode":"ap","state":"up","usb_only":1}"""))!!.usbOnly)
    }

    @Test
    fun `whether the adapter holds a link, of either mode, from this head unit or another`() {
        val holds = { o: String -> WifiLinkInfo.parse(info(o))!!.holdsLink }
        assertFalse("no link (the ROUND 3 CONTRACT's object)", holds("""{"mode":"off","state":"off","channel":0,"ap_channel":36}"""))
        assertTrue(holds("""{"mode":"hotspot","state":"joining","channel":0,"ap_channel":36}"""))
        assertTrue("a link its radio can't use is still its link", holds("""{"mode":"hotspot","state":"unsupported","channel":0,"ap_channel":36}"""))
        assertTrue(holds("""{"mode":"ap","state":"off","ap_band":"5","ap_channel":36}"""))
        // From before ADDENDUM 24 only the hotspot link existed: its state says whether one is set up.
        assertTrue(holds("""{"state":"joined","channel":36,"ap_channel":36}"""))
        assertFalse(holds("""{"state":"off","channel":0,"ap_channel":36}"""))
        assertFalse("a mode this Carlink doesn't know is not claimed", holds("""{"mode":"mesh","state":"up"}"""))
    }

    @Test
    fun `a state this Carlink doesn't know, and bad channels, read as unknown and 0`() {
        val i = WifiLinkInfo.parse(info("""{"state":"roaming","channel":"x","ap_channel":-4}"""))!!
        assertEquals(WifiLinkInfo.State.UNKNOWN, i.state)
        assertEquals(0, i.channel)
        assertEquals(0, i.apChannel)
        assertEquals(WifiLinkInfo.State.UNKNOWN, WifiLinkInfo.parse(info("{}"))?.state)
    }
}
