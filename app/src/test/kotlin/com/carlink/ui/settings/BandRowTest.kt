package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.link.AdapterLink
import com.carlink.link.ApBand
import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings
import com.carlink.ocbm.WifiLinkInfo
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Wi-Fi link's band rows (the owner, 28 Nov): the adapter's own Wi-Fi offers 2.4 and 5 GHz on every head unit, none
 * chosen for a new set-up, the adapter's own band chosen once it says it, and a hint where Android reports no 5 GHz; the
 * hotspot says the device serving it sets its band and offers nothing to tap. On the truck's panel as Carlink logs it
 * (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BandRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val picks = mutableListOf<ApBand>()

    /** Wi-Fi chosen, the adapter's Wi-Fi picked, nothing set up. */
    private val fresh = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.AP)

    private fun show(
        s: WifiLinkSettings,
        info: WifiLinkInfo?,
        fiveGhz: Boolean,
    ) {
        compose.setContent { MaterialTheme { Column { BandRow(s, info, fiveGhz) { picks += it } } } }
    }

    @Test
    fun `both bands are offered where Android reports no 5 GHz, neither chosen for a new set-up, with the hint, and a tap picks`() {
        show(fresh, null, fiveGhz = false)
        compose.onNodeWithText(ApBandText.TITLE).assertIsDisplayed()
        for (band in listOf("2.4 GHz", "5 GHz")) {
            compose
                .onNodeWithText(band)
                .assertIsDisplayed()
                .assertHasClickAction()
                .assertIsNotSelected()
        }
        compose.onNodeWithText(ApBandText.bandLine(fresh, null, fiveGhz = false)).assertIsDisplayed()
        compose.onAllNodesWithText(ApBandText.NO_5GHZ, substring = true).assertCountEquals(1)
        compose.onNodeWithText("5 GHz").performClick()
        assertEquals(listOf(ApBand.GHZ_5), picks)
    }

    @Test
    fun `where Android reports 5 GHz the same two bands show, and no hint`() {
        show(fresh.copy(pickedBand = ApBand.GHZ_2_4), null, fiveGhz = true)
        compose.onNodeWithText("2.4 GHz").assertIsDisplayed().assertIsSelected()
        compose
            .onNodeWithText("5 GHz")
            .assertIsDisplayed()
            .assertHasClickAction()
            .assertIsNotSelected()
        compose.onAllNodesWithText(ApBandText.NO_5GHZ, substring = true).assertCountEquals(0)
    }

    @Test
    fun `the band shown chosen is the one the adapter's MGMT_INFO names, not the one kept here`() {
        val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, band = ApBand.GHZ_2_4, apName = "CarLink-0000")
        val info = WifiLinkInfo.parse("""{"wifi_link":{"mode":"ap","state":"linked","ap_band":"5","ap_channel":36,"band_pending":false}}""")!!
        show(ap, info, fiveGhz = false)
        compose.onNodeWithText("5 GHz").assertIsSelected()
        compose.onNodeWithText("2.4 GHz").assertIsNotSelected()
    }

    @Test
    fun `the hotspot's band row says its device sets it, offers nothing to tap, and gives the hint where Android reports no 5 GHz`() {
        compose.setContent { MaterialTheme { Column { HotspotBandRow(fiveGhz = false) } } }
        compose.onNodeWithText(LinkModeText.HOTSPOT_BAND_TITLE).assertIsDisplayed()
        compose.onNodeWithText(LinkModeText.hotspotBandLine(fiveGhz = false)).assertIsDisplayed()
        compose.onAllNodes(hasClickAction()).assertCountEquals(0)
        compose.onAllNodes(isSelectable()).assertCountEquals(0)
    }
}
