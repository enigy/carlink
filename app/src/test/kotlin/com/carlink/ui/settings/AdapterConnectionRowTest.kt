package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.carlink.link.AdapterLink
import com.carlink.link.ConnectOrder
import com.carlink.link.LinkMode
import com.carlink.link.LinkRestart
import com.carlink.link.SessionRoute
import com.carlink.link.WifiLinkSettings
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Adapter Config › Adapter connection (the owner, 29 Nov): with Wi-Fi chosen but not set up on this head unit the
 * row says so and that Carlink uses USB, and with a session up it says the road that session uses. On the truck's panel as
 * Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdapterConnectionRowTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(
        s: WifiLinkSettings,
        session: SessionRoute?,
    ) {
        compose.setContent { MaterialTheme { Column { AdapterConnectionRow(s, session, bridgeInstalled = true) {} } } }
    }

    @Test
    fun `Wi-Fi chosen and not set up here says so in plain words, with the step below`() {
        val s = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT)
        show(s, null)
        compose.onNodeWithText(AdapterLink.WIFI.label).assertIsSelected()
        compose
            .onNodeWithText(
                "Wi-Fi isn't set up on this head unit yet — using USB for the set-up: allow USB access if Android asks. " +
                    "Send the hotspot's name and password to the adapter below.",
            ).assertIsDisplayed()
    }

    @Test
    fun `the 29 Nov case with its session up reads on USB through the bridge, and why`() {
        val s = WifiLinkSettings(link = AdapterLink.WIFI, pickedMode = LinkMode.HOTSPOT)
        show(s, SessionRoute(ConnectOrder.Route.USB_BRIDGE, SessionRoute.WifiSkip.NOT_SET_UP))
        compose
            .onNodeWithText(
                "Wi-Fi isn't set up on this head unit yet — connected over USB (bridge). Send the hotspot's name and password to the adapter below.",
            ).assertIsDisplayed()
    }

    @Test
    fun `a USB choice with its session up says the road, as the session took it`() {
        show(WifiLinkSettings(), SessionRoute(ConnectOrder.Route.USB_BRIDGE, SessionRoute.WifiSkip.NOT_CHOSEN))
        compose.onNodeWithText("Connected over USB (bridge).").assertIsDisplayed()
        compose.onNodeWithText(AdapterLink.USB_BRIDGE.label).assertIsSelected()
    }

    @Test
    fun `after a set-up taken over USB the row says CarPlay restarts on the Wi-Fi link, in place of Reset connection`() {
        val s = WifiLinkSettings(link = AdapterLink.WIFI, ssid = "Test Hotspot 0000", keyStored = true, mode = LinkMode.HOTSPOT)
        val session = SessionRoute(ConnectOrder.Route.USB_BRIDGE, SessionRoute.WifiSkip.NOT_SET_UP)
        compose.setContent { MaterialTheme { Column { AdapterConnectionRow(s, session, true, restart = LinkRestart.Status.RESTARTING) {} } } }
        compose
            .onNodeWithText("Connected over USB (bridge) — Wi-Fi from the next connection. Restarting CarPlay to use the Wi-Fi link.")
            .assertIsDisplayed()
    }
}
