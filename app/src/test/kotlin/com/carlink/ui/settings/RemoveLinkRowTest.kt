package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.link.AdapterLink
import com.carlink.link.ApBand
import com.carlink.link.LinkMode
import com.carlink.link.WifiLinkSettings
import com.carlink.link.WifiLinkSetup
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Remove the Wi-Fi link (the owner, 1 Dec, A4): greyed out, not hidden, while Wi-Fi is chosen and there is nothing to remove
 * (no link on the adapter, none held here, none kept for USB), where a tap used to do nothing visible; and a Remove's line
 * stays on its row. On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RemoveLinkRowTest {
    @get:Rule
    val compose = createComposeRule()

    private var taps = 0

    private fun show(
        s: WifiLinkSettings,
        stray: Boolean = false,
        busy: Boolean = false,
        removedLine: String? = null,
    ) {
        compose.setContent { MaterialTheme { Column { RemoveLinkRow(s, stray, busy, removedLine) { taps++ } } } }
    }

    private fun remove() = compose.onNodeWithText(WifiLinkText.REMOVE_ACTION)

    @Test
    fun `Wi-Fi chosen with nothing to remove shows Remove greyed out, and a tap does nothing`() {
        show(WifiLinkSettings(link = AdapterLink.WIFI))
        compose.onNodeWithText(WifiLinkText.REMOVE_TITLE).assertIsDisplayed()
        remove().assertIsDisplayed().assertIsNotEnabled()
        remove().performClick()
        assertEquals(0, taps)
    }

    @Test
    fun `a link held here can be removed, and says what Remove does`() {
        val held = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "example-hotspot", keyStored = true, mode = LinkMode.HOTSPOT)
        show(held)
        remove().assertIsEnabled().performClick()
        assertEquals(1, taps)
        compose.onNodeWithText(WifiLinkText.REMOVE_SUBTITLE).assertIsDisplayed()
    }

    @Test
    fun `the adapter's own link with no key here can be removed`() {
        show(WifiLinkSettings(link = AdapterLink.WIFI), stray = true)
        remove().assertIsEnabled()
        compose.onNodeWithText(WifiLinkText.STRAY_LINK).assertIsDisplayed()
    }

    @Test
    fun `a set-up kept for USB can be removed from the USB road, and says what Remove forgets`() {
        val kept = WifiLinkSettings(link = AdapterLink.USB_BRIDGE, keyStored = true, mode = LinkMode.AP, band = ApBand.GHZ_2_4, remembered = true)
        show(kept)
        remove().assertIsEnabled()
        compose.onNodeWithText(WifiLinkText.REMEMBERED_REMOVE).assertIsDisplayed()
    }

    @Test
    fun `a send in flight greys Remove out too`() {
        show(WifiLinkSettings(link = AdapterLink.WIFI, ssid = "example-hotspot", keyStored = true), busy = true)
        remove().assertIsNotEnabled()
    }

    @Test
    fun `a USB road with nothing to remove shows no row, as before, unless a Remove's line stands`() {
        show(WifiLinkSettings())
        compose.onNodeWithText(WifiLinkText.REMOVE_TITLE).assertDoesNotExist()
    }

    @Test
    fun `a Remove's line stays on its row after the move to USB, its Remove greyed out`() {
        val line = WifiLinkText.removedLine(WifiLinkSetup.Removed.REMOVED)
        show(WifiLinkSettings(), removedLine = line)
        compose.onNodeWithText("Removed. Carlink uses USB.").assertIsDisplayed()
        remove().assertIsNotEnabled()
    }
}
