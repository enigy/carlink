package com.carlink.ui.settings

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.carlink.BuildConfig
import com.carlink.ocbm.Ocbm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › About (owner, 24 Nov: split out of Adapter and about): the app's version, the privacy policy, the adapter's
 * status card under them (owner, 28 Nov: moved from Adapter Config) and the lyrics group, on the truck's panel as Carlink
 * logs it (2400x960 at 200 dpi: 1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AboutPaneTest {
    @get:Rule
    val compose = createComposeRule()

    private fun show(
        box: BoxSnapshot,
        routeLine: String? = null,
    ) {
        compose.setContent { MaterialTheme { AboutPane(ADAPTER, box, routeLine = routeLine) } }
    }

    @Test
    fun `About holds the app's version, the privacy policy, the adapter's status card and the lyrics group`() {
        show(RUNNING)
        listOf(
            "About",
            "App version",
            BuildConfig.VERSION_NAME,
            "Privacy policy",
            "github.com/enigy/carlink/blob/main/PRIVACY.md",
            ADAPTER,
            "Wireless CarPlay running",
            "Bluetooth",
            "Wi-Fi",
            "CarPlay",
            "Firmware",
            "Technical status",
            RAW,
            "Look up lyrics",
            "Lyrics source",
            "LRCLIB (lrclib.net)",
            "Lyrics on this head unit",
        ).forEach { compose.onNodeWithText(it).assertIsDisplayed() }
        compose.onAllNodesWithContentDescription("running").assertCountEquals(4)
    }

    @Test
    fun `the adapter's card sits under the app's version and the privacy policy, on the left, beside lyrics`() {
        show(RUNNING)
        val version = compose.onNodeWithText("App version").getBoundsInRoot()
        val privacy = compose.onNodeWithText("Privacy policy").getBoundsInRoot()
        val card = compose.onNodeWithText(ADAPTER).getBoundsInRoot()
        val lyrics = compose.onNodeWithText("Look up lyrics").getBoundsInRoot()
        assertTrue("under the version group: $card, $privacy", card.top >= privacy.bottom && privacy.top >= version.bottom)
        assertTrue("in the left column, the app's: $card, $version", card.left < lyrics.left && card.right <= lyrics.left)
    }

    @Test
    fun `with no adapter the card says so, its chips wait, and no technical line shows`() {
        show(BoxSnapshot())
        compose.onNodeWithText(ADAPTER).assertIsDisplayed()
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("not running").assertCountEquals(4)
        compose.onNodeWithText("Technical status").assertDoesNotExist()
    }

    @Test
    fun `the card says the road the session uses, under what the adapter runs, and none with no adapter`() {
        val line = "${RouteText.OVER_USB_BRIDGE} — ${RouteText.Why.NOT_SET_UP.words}"
        show(RUNNING, routeLine = line)
        val mode = compose.onNodeWithText("Wireless CarPlay running").getBoundsInRoot()
        val road = compose.onNodeWithText(line).assertIsDisplayed().getBoundsInRoot()
        assertTrue("under the mode line: $road, $mode", road.top >= mode.bottom)
    }

    @Test
    fun `with no adapter the card claims no road, even if handed one`() {
        show(BoxSnapshot(), routeLine = RouteText.OVER_WIFI)
        compose.onNodeWithText("Not connected").assertIsDisplayed()
        compose.onNodeWithText(RouteText.OVER_WIFI).assertDoesNotExist()
    }

    @Test
    fun `the list's line for About gives the version, then what else About holds`() {
        assertEquals("Version 3.31 · Privacy and lyrics", AboutText.summary("3.31"))
        assertEquals("a version the package manager can't give is left out", "Privacy and lyrics", AboutText.summary(null))
    }

    private companion object {
        /** A made-up adapter name, in the form OCBM gives one. */
        const val ADAPTER = "CarLink-0000"

        /** The raw line Carlink builds from CT_PROJ_MODE and CT_BOX_HEALTH, for an adapter running wireless CarPlay. */
        const val RAW = "WIRELESS_CP · HCI|SSP|airplayd|btd|hostapd|rootfs-ok"

        val RUNNING =
            BoxSnapshot(
                adapterConnected = true,
                projectionMode = Ocbm.PM_WIRELESS_CP,
                health = Ocbm.BH_HCI_PRESENT or Ocbm.BH_SSP or Ocbm.BH_AIRPLAYD or Ocbm.BH_WLAN_AP or Ocbm.BH_ROOTFS_OK,
                healthKnown = true,
                raw = RAW,
            )
    }
}
