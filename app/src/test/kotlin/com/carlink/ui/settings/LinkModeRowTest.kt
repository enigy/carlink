package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.link.AdapterLink
import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Adapter Config › Adapter connection › Wi-Fi link (round 3): the iPhone's hotspot and the adapter's own Wi-Fi
 * side by side; a new set-up shows neither as chosen (the owner: never pick one silently). On the truck's panel as Carlink
 * logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LinkModeRowTest {
    @get:Rule
    val compose = createComposeRule()

    private val picks = mutableListOf<LinkMode>()

    private fun show(s: WifiLinkSettings) {
        compose.setContent { MaterialTheme { Column { LinkModeRow(s) { picks += it } } } }
    }

    @Test
    fun `a new set-up shows both modes with neither chosen, and their words side by side`() {
        val fresh = WifiLinkSettings(link = AdapterLink.WIFI)
        show(fresh)
        compose.onNodeWithText(LinkModeText.TITLE).assertIsDisplayed()
        compose.onNodeWithText(LinkMode.HOTSPOT.label).assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithText(LinkMode.AP.label).assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithText(LinkModeText.modeLine(fresh)).assertIsDisplayed()
        compose.onNodeWithText(LinkMode.AP.label).performClick()
        assertEquals(listOf(LinkMode.AP), picks)
    }

    @Test
    fun `a link set up shows its own mode, and a pick of the other one says which link stays until it is set up`() {
        val ap = WifiLinkSettings(link = AdapterLink.WIFI, keyStored = true, mode = LinkMode.AP, apName = "CarLink-0000")
        show(ap.copy(pickedMode = LinkMode.HOTSPOT))
        compose.onNodeWithText(LinkMode.HOTSPOT.label).assertIsSelected()
        compose.onNodeWithText(LinkMode.AP.label).assertIsNotSelected()
        compose.onNodeWithText(LinkModeText.modeLine(ap.copy(pickedMode = LinkMode.HOTSPOT))).assertIsDisplayed()
    }
}
