package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Seen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Settings › Adapter connection › Hotspot › Choose a network ([HotspotPickerRow]): the list opens on the adapter's last
 * look at once, the head unit's network first; a tap gives that network's exact name; a full scan only on Refresh, said to
 * pause CarPlay's picture, a failed one leaving the list; a name Carlink can't send takes no tap; Choose waits when the list
 * can't be had. The adapter is a fake source. On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HotspotPickerTest {
    @get:Rule
    val compose = createComposeRule()

    private val picks = mutableListOf<HotspotNetworks.Entry>()

    /** The adapter as the picker asks it: [lastReply] at once, [scanReply] for a full scan, held at [hold] until let go. */
    private class FakeSource(
        val lastReply: Reply,
        val scanReply: Reply = Reply.Failed,
    ) : HotspotNetworks.Source {
        @Volatile var scans = 0
        var hold = CountDownLatch(0)

        override fun last(): Reply = lastReply

        override fun scan(): Reply {
            scans++
            hold.await(5, TimeUnit.SECONDS)
            return scanReply
        }
    }

    private fun heard(vararg seen: Seen) = Reply.Networks(seen.toList())

    private fun show(
        source: HotspotNetworks.Source,
        enabled: Boolean = true,
        on: String? = null,
        subtitle: String = HotspotPickerText.ROW_LINE,
    ) {
        compose.setContent { MaterialTheme { Column { HotspotPickerRow(source, subtitle, enabled, on) { picks += it } } } }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    /** Where the row with [text] starts on the screen. */
    private fun top(text: String): Float {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        return node.boundsInWindow.top
    }

    @Test
    fun `Choose opens the adapter's last look at once, the head unit's network first, and a tap gives its exact name`() {
        val source =
            FakeSource(
                heard(
                    Seen(Name.Text(HOTSPOT), Band.GHZ_2_4, -50),
                    Seen(Name.Text(PHONE), Band.GHZ_5, -70),
                    Seen(Name.Text(PHONE), Band.GHZ_2_4, -60),
                    Seen(Name.Text(CAR), Band.GHZ_2_4, -80),
                ),
            )
        show(source, on = PHONE)
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
        waitForText(PHONE)
        compose.onNodeWithText(HotspotPickerText.stateLine(HotspotNetworks.State.LISTED, listed = true)).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertIsDisplayed()
        // The head unit's network first, marked, both its bands in one entry; then the strongest.
        compose.onNodeWithText("2.4 and 5 GHz. Good signal. This head unit is on it now.").assertIsDisplayed()
        assertTrue(top(PHONE) < top(HOTSPOT))
        assertTrue(top(HOTSPOT) < top(CAR))
        // Large enough to tap at arm's length, as Settings' rows are.
        compose.onNodeWithText(CAR).assertHeightIsAtLeast(SettingsStyle.RowMinHeight)
        assertEquals("no full scan just for opening the list", 0, source.scans)
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        assertEquals(CAR, picks.single().text)
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
    }

    @Test
    fun `Refresh asks for a full scan, says CarPlay's picture may pause, and a failed one keeps the list`() {
        val source = FakeSource(heard(Seen(Name.Text(HOTSPOT), Band.GHZ_2_4, -50)), scanReply = Reply.Failed)
        source.hold = CountDownLatch(1)
        show(source)
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
        waitForText(HOTSPOT)
        val refresh = compose.onNodeWithText(HotspotPickerText.REFRESH)
        refresh.assertIsEnabled()
        refresh.performClick()
        val scanning = HotspotPickerText.stateLine(HotspotNetworks.State.SCANNING, listed = true)
        waitForText(scanning)
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        source.hold.countDown()
        waitForText(HotspotPickerText.stateLine(HotspotNetworks.State.FAILED, listed = true))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        assertEquals(1, source.scans)
    }

    @Test
    fun `a full scan's networks replace the last look's`() {
        val source = FakeSource(Reply.Networks(emptyList(), ageSeconds = 600), scanReply = heard(Seen(Name.Text(PHONE), Band.GHZ_5, -60)))
        show(source)
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
        waitForText(HotspotPickerText.stateLine(HotspotNetworks.State.NONE_HEARD, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).performClick()
        waitForText(PHONE)
        compose.onNodeWithText("5 GHz. Good signal.").assertIsDisplayed()
        compose.onNodeWithText(PHONE).performClick()
        assertEquals(PHONE, picks.single().text)
    }

    @Test
    fun `a name that isn't UTF-8 is listed with why, and takes no tap`() {
        val latin = Name.ofBytes("Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte()))!!
        show(FakeSource(heard(Seen(latin, Band.GHZ_2_4, -50))))
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
        waitForText("Test Caf�")
        compose.onNodeWithText("2.4 GHz. Strong signal. ${HotspotPickerText.NOT_TEXT}").assertIsDisplayed()
        compose.onNodeWithText("Test Caf�").assertIsNotEnabled().performClick()
        assertTrue(picks.isEmpty())
    }

    @Test
    fun `an adapter that can't answer says so in the list, with no Refresh to tap`() {
        show(FakeSource(Reply.NotSupported))
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
        waitForText(HotspotPickerText.stateLine(HotspotNetworks.State.NOT_SUPPORTED, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
    }

    @Test
    fun `Choose waits while the list can't be had, and the row says why`() {
        val noSession = HotspotPickerText.rowLine(supported = null, picked = null, fiveGhz = true)
        show(FakeSource(Reply.NoSession), enabled = false, subtitle = noSession)
        compose.onNodeWithText(noSession).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsNotEnabled()
    }

    private companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
