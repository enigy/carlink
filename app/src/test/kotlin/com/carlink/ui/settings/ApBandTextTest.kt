package com.carlink.ui.settings

import com.carlink.link.AdapterLink
import com.carlink.link.ApBand
import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import com.carlink.ocbm.WifiLinkInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The adapter Wi-Fi's band in words (the owner, 28 Nov: "let's give the user the ability to select what band to use for
 * Wi-Fi link. Let's not presume it has to be 2.4ghz for all makes and models"): the band shown chosen, and sent, is the
 * driver's pick, else the adapter's own `ap_band`, else none for a new set-up; Android's word on 5 GHz adds a hint and takes
 * nothing away; and only a band change within the AP link, which the adapter puts on trial, speaks of going back.
 */
class ApBandTextTest {
    /** Wi-Fi chosen, the adapter's Wi-Fi picked, nothing set up: a new set-up. */
    private val fresh = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP)

    /** Set up here for the adapter's Wi-Fi, on 2.4 GHz. */
    private val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, band = ApBand.GHZ_2_4, apName = "CarLink-0000")

    /** Set up here for the hotspot, the adapter's Wi-Fi picked next. */
    private val hotspot = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "example-hotspot", keyStored = true, mode = LinkMode.HOTSPOT, pickedMode = LinkMode.AP)

    private fun apInfo(band: String) = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"up","ap_band":"$band","ap_channel":6,"band_pending":false}}""")!!

    private val noLink = WifiLinkInfo.parse("""{"wifi_link":{"mode":"off","state":"off","channel":0,"ap_channel":36}}""")!!
    private val onHotspot = WifiLinkInfo.parse("""{"wifi_link":{"mode":"hotspot","state":"linked","channel":6,"ap_channel":6}}""")!!

    @Test
    fun `a new set-up has no band chosen, with or without the adapter's word, and the driver's pick is the one sent`() {
        assertNull(ApBandText.selected(fresh, null))
        assertNull("the adapter has no link: no band to show", ApBandText.selected(fresh, noLink))
        assertNull("from the hotspot: its object names no band", ApBandText.selected(hotspot, onHotspot))
        assertEquals(ApBand.GHZ_5, ApBandText.selected(fresh.copy(pickedBand = ApBand.GHZ_5), noLink))
        assertEquals(ApBand.GHZ_2_4, ApBandText.selected(fresh.copy(pickedBand = ApBand.GHZ_2_4), null))
        assertEquals("Pick a band for the adapter's Wi-Fi.", ApBandText.bandLine(fresh, noLink, fiveGhz = true))
        assertEquals("The adapter takes the band at the set-up.", ApBandText.bandLine(fresh.copy(pickedBand = ApBand.GHZ_5), noLink, fiveGhz = true))
        assertEquals(
            "a move from the hotspot takes its band at once too",
            "The adapter takes the band at the set-up.",
            ApBandText.bandLine(hotspot.copy(pickedBand = ApBand.GHZ_5), onHotspot, fiveGhz = true),
        )
    }

    @Test
    fun `the band shown chosen is the adapter's own, from its MGMT_INFO, before one kept here`() {
        assertEquals("kept 2.4 GHz, the adapter says 5 GHz", ApBand.GHZ_5, ApBandText.selected(ap, apInfo("5")))
        assertEquals("a band change that went back after its trial", ApBand.GHZ_2_4, ApBandText.selected(ap.copy(band = ApBand.GHZ_5), apInfo("2.4")))
        assertEquals("The adapter's Wi-Fi is on 2.4 GHz.", ApBandText.bandLine(ap.copy(band = ApBand.GHZ_5), apInfo("2.4"), fiveGhz = true))
        assertEquals("no word from the adapter yet: the band it took at the set-up here", ApBand.GHZ_2_4, ApBandText.selected(ap, null))
        assertNull("a band kept beside no AP link here is shown nowhere", ApBandText.selected(hotspot.copy(band = ApBand.GHZ_5), null))
        assertNull("the adapter says it has no link: a set-up now is a first one, and none is presumed", ApBandText.selected(ap, noLink))
        // The driver's pick goes before the adapter's band, and the line says the set-up moves it.
        val picked5 = ap.copy(pickedBand = ApBand.GHZ_5)
        assertEquals(ApBand.GHZ_5, ApBandText.selected(picked5, apInfo("2.4")))
        assertEquals("The adapter's Wi-Fi is on 2.4 GHz now. Tap Set up again to move it to 5 GHz.", ApBandText.bandLine(picked5, apInfo("2.4"), fiveGhz = true))
        assertEquals(
            "not set up here: the row's action is Set up",
            "The adapter's Wi-Fi is on 2.4 GHz now. Tap Set up to move it to 5 GHz.",
            ApBandText.bandLine(fresh.copy(pickedBand = ApBand.GHZ_5), apInfo("2.4"), fiveGhz = true),
        )
    }

    @Test
    fun `a head unit that doesn't report 5 GHz keeps both bands and its 5 GHz pick, with the hint after the line, and only there`() {
        assertEquals("This head unit doesn't report 5 GHz Wi-Fi, so 5 GHz may not work.", ApBandText.NO_5GHZ)
        val picked5 = fresh.copy(pickedBand = ApBand.GHZ_5)
        assertEquals("a 5 GHz pick stays 5 GHz", ApBand.GHZ_5, ApBandText.selected(picked5, null))
        val cases = listOf(fresh to null, picked5 to noLink, ap to apInfo("5"), ap.copy(pickedBand = ApBand.GHZ_5) to apInfo("2.4"), ap to null)
        for ((s, info) in cases) {
            val withFive = ApBandText.bandLine(s, info, fiveGhz = true)
            assertEquals(withFive, "$withFive ${ApBandText.NO_5GHZ}", ApBandText.bandLine(s, info, fiveGhz = false))
            assertFalse(withFive, withFive.contains(ApBandText.NO_5GHZ))
        }
    }

    @Test
    fun `no band is called the default, and only a change within the AP link speaks of going back`() {
        val cases =
            listOf(
                fresh to null,
                fresh.copy(pickedBand = ApBand.GHZ_5) to noLink,
                ap to apInfo("2.4"),
                ap to null,
                hotspot.copy(pickedBand = ApBand.GHZ_5) to onHotspot,
            )
        for ((s, info) in cases) {
            for (fiveGhz in listOf(true, false)) {
                val line = ApBandText.bandLine(s, info, fiveGhz)
                for (word in listOf("default", "most head units", "goes back", "minutes")) assertFalse("$word: $line", line.contains(word))
            }
        }
        // The question, and the trial's words, only for a move of the band the adapter runs on the AP link.
        assertTrue(ApBandText.movesBand(ApBand.GHZ_5, apInfo("2.4")))
        assertFalse(ApBandText.movesBand(ApBand.GHZ_2_4, apInfo("2.4")))
        assertFalse("a first set-up: kept at once, nothing asked", ApBandText.movesBand(ApBand.GHZ_5, noLink))
        assertFalse("a move from the hotspot: no trial either", ApBandText.movesBand(ApBand.GHZ_5, onHotspot))
        assertFalse("no word from the adapter: nothing to ask", ApBandText.movesBand(ApBand.GHZ_5, null))
        val first = ApLinkText.sentLine(WifiLinkSetup.Sent.SENT, noLink, ApLinkText.Change(movesTo = null))
        assertEquals(
            "a first set-up on 5 GHz promises no undo",
            "Set up. This session stays on USB. Join the adapter's Wi-Fi in the car's Wi-Fi settings; Reset connection then gets Wi-Fi back.",
            first,
        )
    }

    @Test
    fun `the move's question says CarPlay then restarts, where Carlink restarts it by itself, before the trial`() {
        assertEquals(
            "The adapter restarts its Wi-Fi on 5 GHz, and your iPhone reconnects to it. CarPlay then restarts to use the Wi-Fi link. The adapter goes " +
                "back to 2.4 GHz by itself after 3 minutes if this head unit can't reach it on 5 GHz.",
            ApBandText.dialogText(ApBand.GHZ_5, restarts = true),
        )
        assertEquals(
            "The adapter restarts its Wi-Fi on 2.4 GHz, and your iPhone reconnects to it. The adapter goes back to 5 GHz by itself after 3 minutes if " +
                "this head unit can't reach it on 2.4 GHz.",
            ApBandText.dialogText(ApBand.GHZ_2_4),
        )
    }
}
