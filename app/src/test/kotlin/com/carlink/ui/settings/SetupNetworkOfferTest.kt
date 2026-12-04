package com.carlink.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.carlink.link.ApBand
import com.carlink.link.FakeSealer
import com.carlink.link.SetupOverNetwork
import com.carlink.link.WifiLinkStore
import com.carlink.logging.ProbeLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Carlink 4.00 hides the set-up over the adapter's set-up Wi-Fi (the owner, 2 Dec 2026: "hide that row"): on the adapters OCBM
 * ships on the first set-up needs USB. Each Wi-Fi mode's row as its group puts it with no session ([HotspotSetUp],
 * [AdapterWifiSetUp]): with [SETUP_NETWORK_OFFERED] off, neither shows the row, its Set up, its dialog or the code's question;
 * turned on, both come back and start their set-up as before, so the constant is what hides them. Turning it on for good
 * changes the first test, and the README's "The first set-up needs USB", with it. A set-up that never joins a network, and
 * runs that only note they were asked. On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SetupNetworkOfferTest {
    @get:Rule
    val compose = createComposeRule()

    private val context = ApplicationProvider.getApplicationContext<Context>()

    /** Each run asked for: its mode, with the hotspot given or the band. */
    private val runs = CopyOnWriteArrayList<String>()

    private val side =
        SetupNetworkSide(
            SetupOverNetwork(NoNetwork, WifiLinkStore(context, FakeSealer(), "setup_network_offer_test"), ProbeLog.silent()),
            kept = { "" },
            runHotspot = { ssid, _ -> SetupOverNetwork.Result.SENT.also { runs += "hotspot $ssid" } },
            runAp = { band -> SetupOverNetwork.Result.SENT.also { runs += "AP ${band.code}" } },
        )

    /** The hotspot's dialog as its group gives it: titled as the row, Set up for Send. */
    private val entry = HotspotEntrySide(WifiLinkText.SETUP_NETWORK_TITLE, ApLinkText.SET_UP_ACTION)

    /** No set-up Wi-Fi to join: nothing here runs a network. */
    private object NoNetwork : SetupOverNetwork.Port {
        override suspend fun join(): SetupOverNetwork.Joined? = null

        override fun connect(joined: SetupOverNetwork.Joined): SetupOverNetwork.Linked = error("nothing is joined")
    }

    /** Both modes' rows with no session, parked, a band picked, as the groups call them: the offer left to the constant. */
    private fun showAsGroups() {
        compose.setContent {
            MaterialTheme {
                Column {
                    HotspotSetupNetworkRow(side, parked = true, enabled = true, entry)
                    ApSetupNetworkRow(side, ApBand.GHZ_2_4, enabled = true)
                }
            }
        }
    }

    /** The same with the set-up offered. */
    private fun showOffered() {
        compose.setContent {
            MaterialTheme {
                Column {
                    HotspotSetupNetworkRow(side, parked = true, enabled = true, entry, offered = true)
                    ApSetupNetworkRow(side, ApBand.GHZ_2_4, enabled = true, offered = true)
                }
            }
        }
    }

    @Test
    fun `with the constant off neither mode offers the set-up over the adapter's Wi-Fi, its Set up, its dialog or the code`() {
        assertFalse("Carlink 4.00 ships with it off", SETUP_NETWORK_OFFERED)
        showAsGroups()
        compose.onAllNodesWithText(WifiLinkText.SETUP_NETWORK_TITLE).assertCountEquals(0)
        compose.onAllNodesWithText(ApLinkText.SET_UP_ACTION).assertCountEquals(0)
        compose.onAllNodesWithText("No other way to the adapter?", substring = true).assertCountEquals(0)
        compose.onAllNodesWithText(WifiLinkText.CODE_TITLE).assertCountEquals(0)
        assertTrue(runs.isEmpty())
    }

    @Test
    fun `turned on, both modes offer it again, and Set up opens the hotspot's dialog and starts the AP link's run`() {
        showOffered()
        compose.onAllNodesWithText(WifiLinkText.SETUP_NETWORK_TITLE).assertCountEquals(2)
        compose.onAllNodesWithText(WifiLinkText.setupNetworkLine(SetupOverNetwork.Phase.IDLE, null, "")).assertCountEquals(2)
        val setUp = compose.onAllNodesWithText(ApLinkText.SET_UP_ACTION)
        setUp.assertCountEquals(2)
        // The adapter's Wi-Fi: Set up starts the run on the band picked.
        setUp[1].assertIsEnabled().performClick()
        compose.waitUntil(WAIT_MS) { runs.isNotEmpty() }
        assertEquals(listOf("AP 2.4"), runs.toList())
        // The hotspot: Set up opens the dialog at the name to type; its own Set up hands the hotspot to the run and closes.
        setUp[0].assertIsEnabled().performClick()
        compose.onAllNodesWithText(WifiLinkText.SETUP_NETWORK_TITLE).assertCountEquals(3)
        val fields = compose.onAllNodes(hasSetTextAction())
        fields.assertCountEquals(2)
        fields[0].performTextReplacement(HOTSPOT)
        fields[1].performTextReplacement(PASSWORD)
        compose.onNode(hasText(ApLinkText.SET_UP_ACTION) and hasAnyAncestor(isDialog())).assertIsEnabled().performClick()
        compose.waitUntil(WAIT_MS) { runs.size == 2 }
        assertEquals(listOf("AP 2.4", "hotspot $HOTSPOT"), runs.toList())
        compose.onAllNodesWithText(WifiLinkText.SETUP_NETWORK_TITLE).assertCountEquals(2)
    }

    private companion object {
        const val HOTSPOT = "Test Hotspot"
        const val PASSWORD = "example-pass"
        const val WAIT_MS = 5_000L
    }
}
