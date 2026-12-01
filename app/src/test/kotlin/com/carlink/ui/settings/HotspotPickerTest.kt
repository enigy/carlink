package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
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
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Adapter connection › Hotspot › Choose a network ([HotspotPickerRow]): the list opens on the adapter's last look,
 * the head unit's network first and the adapter's own hotspot marked; a tap gives a network's exact name; one the hotspot
 * link can't take is dimmed with why; Refresh scans, said to pause CarPlay, and an answer without a list keeps the list;
 * the session dropped by a scan keeps it too, and the outcome is asked once the session is back; OK alone where Refresh
 * can't help; Choose waits when the list can't be had. Where the adapter is busy with its CarPlay Wi-Fi (with no link, for as
 * long as Carlink is connected, phone or no phone): OK alone, no Refresh to wait with, a phone's leaving changing nothing;
 * Scan anyway with its cost beside it as it is then (a phone in CarPlay restarts; with none, nothing is interrupted), its
 * question, the forced scan with CarPlay restarting only where a phone was in it, never during a call, and the list
 * parked-only. The adapter is a fake source. On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HotspotPickerTest {
    @get:Rule
    val compose = createComposeRule()

    private val picks = mutableListOf<HotspotNetworks.Entry>()

    /**
     * The adapter as the picker asks it: each LAST answers the next of [lasts]; a scan says it runs, then waits for
     * [scanDone]; a forced scan the same, for [forceDone].
     */
    private class FakeSource(
        private val lasts: List<Reply>,
    ) : HotspotNetworks.Source {
        var lastsAsked = 0
        var scans = 0
        var forces = 0
        val scanDone = CompletableDeferred<Reply>()
        val forceDone = CompletableDeferred<Reply>()

        override suspend fun last(onScanning: () -> Unit): Reply = lasts[minOf(lastsAsked++, lasts.size - 1)]

        override suspend fun scan(onScanning: () -> Unit): Reply {
            scans++
            onScanning()
            return scanDone.await()
        }

        override suspend fun force(onScanning: () -> Unit): Reply {
            forces++
            onScanning()
            return forceDone.await()
        }
    }

    /** The adapter's answer where CarPlay's access point holds the radio and no link is stored. */
    private val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)

    /** LAST from an adapter that hasn't scanned since it started: 0 and no list (age 0xFFFF). */
    private val neverScanned = Reply.Answer(Status.OK, emptyList(), null)

    private fun heard(vararg seen: Seen) = Reply.Answer(Status.OK, seen.toList(), 3)

    private fun text(
        name: String,
        band: Band,
        dbm: Int,
        security: Security = Security.PSK,
        stored: Boolean = false,
    ) = Seen(Name.Text(name), setOf(band), dbm, security, stored)

    private var available by mutableStateOf(true)
    private var callActive by mutableStateOf(false)

    /** A phone is in CarPlay on the adapter (the adapter's projection or its word that a phone is on it). */
    private var phoneInCarPlay by mutableStateOf(true)

    /** Parked, no send under way: what keeps the list open. */
    private var enabled by mutableStateOf(true)

    private fun show(
        source: HotspotNetworks.Source,
        on: String? = null,
        subtitle: String = HotspotPickerText.ROW_LINE,
    ) {
        compose.setContent { MaterialTheme { Column { HotspotPickerRow(source, subtitle, enabled, available, callActive, phoneInCarPlay, on) { picks += it } } } }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    /** The list's line where the adapter is busy with CarPlay's Wi-Fi, Scan anyway offered beside it or not. */
    private fun busyApLine(
        listed: Boolean = false,
        offered: Boolean = true,
    ) = HotspotPickerText.stateLine(State.BUSY_AP, listed, scanAnyway = offered)

    /** Where the row with [text] starts on the screen. */
    private fun top(text: String): Float {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        return node.boundsInWindow.top
    }

    private fun open() {
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
    }

    @Test
    fun `the list opens on the adapter's last look, the head unit's network first, and a tap gives its exact name`() {
        val source = FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true), text(PHONE, Band.GHZ_5, -60), text(CAR, Band.GHZ_2_4, -80))))
        show(source, on = PHONE)
        open()
        waitForText(PHONE)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertIsDisplayed()
        compose.onNodeWithText("5 GHz. Good signal. This head unit is on it now.").assertIsDisplayed()
        compose.onNodeWithText("2.4 GHz. Strong signal. The adapter is set up for this one.").assertIsDisplayed()
        assertTrue(top(PHONE) < top(HOTSPOT))
        assertTrue(top(HOTSPOT) < top(CAR))
        // Large enough to tap at arm's length, as Settings' rows are.
        compose.onNodeWithText(CAR).assertHeightIsAtLeast(SettingsStyle.RowMinHeight)
        assertEquals("no scan just for opening the list", 0, source.scans)
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        assertEquals(CAR, picks.single().text)
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
    }

    @Test
    fun `a network the hotspot link can't take is listed with why, and takes no tap`() {
        val latin = Name.ofBytes("Test Caf".toByteArray(Charsets.US_ASCII) + byteArrayOf(0xE9.toByte()))!!
        show(FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_5, -50, Security.NOT_JOINABLE), text(CAR, Band.GHZ_2_4, -55, Security.OPEN), Seen(latin, setOf(Band.GHZ_2_4), -60)))))
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText("5 GHz. Strong signal. ${HotspotPickerText.NOT_JOINABLE}").assertIsDisplayed()
        compose.onNodeWithText("2.4 GHz. Strong signal. ${HotspotPickerText.OPEN}").assertIsDisplayed()
        compose.onNodeWithText("2.4 GHz. Good signal. ${HotspotPickerText.NOT_TEXT}").assertIsDisplayed()
        for (name in listOf(HOTSPOT, CAR, "Test Caf�")) {
            compose.onNodeWithText(name).assertIsNotEnabled().performClick()
        }
        assertTrue(picks.isEmpty())
    }

    @Test
    fun `Refresh scans, said to pause CarPlay, and an answer without a list keeps the list on screen`() {
        val source = FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HOTSPOT)
        val refresh = compose.onNodeWithText(HotspotPickerText.REFRESH)
        refresh.assertIsEnabled()
        refresh.performClick()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = true))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        source.scanDone.complete(Reply.Answer(Status.BUSY, emptyList(), null))
        waitForText(HotspotPickerText.stateLine(State.BUSY, listed = true))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        assertEquals(1, source.scans)
    }

    @Test
    fun `a session the scan dropped keeps the list, and once the session is back the scan's outcome is asked`() {
        val source = FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50)), heard(text(PHONE, Band.GHZ_5, -55))))
        show(source)
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.REFRESH).performClick()
        available = false
        source.scanDone.complete(Reply.LinkLost)
        waitForText(HotspotPickerText.stateLine(State.LINK_LOST, listed = true))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        available = true
        waitForText(PHONE)
        assertEquals("the outcome asked with LAST, no second scan", 2, source.lastsAsked)
        assertEquals(1, source.scans)
    }

    @Test
    fun `an adapter with no station to scan with says so, with OK alone`() {
        show(FakeSource(listOf(Reply.Answer(Status.NO_RADIO, emptyList(), null))))
        open()
        waitForText(HotspotPickerText.stateLine(State.NO_RADIO, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
        // No Scan anyway either: with no station a forced scan couldn't scan (the adapter says no radio there, not BUSY_AP).
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.OK).performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
    }

    @Test
    fun `Choose waits while the list can't be had, and the row says why`() {
        available = false
        val noScan = HotspotPickerText.rowLine(supported = false, picked = null, fiveGhz = true)
        show(FakeSource(listOf(Reply.NotSupported)), subtitle = noScan)
        compose.onNodeWithText(noScan).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsNotEnabled()
    }

    @Test
    fun `busy with CarPlay's Wi-Fi on opening - the line, Scan anyway with its cost beside it, and OK alone, no Refresh`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsDisplayed().assertIsEnabled()
        // With no link a FRESH meets the CarPlay Wi-Fi for as long as Carlink is connected: Refresh can't help, OK closes.
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE).assertDoesNotExist()
        assertEquals("nothing forced by opening the list", 0, source.forces)
        compose.onNodeWithText(HotspotPickerText.OK).assertIsEnabled().performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
        assertEquals(0, source.forces)
        assertEquals(0, source.scans)
    }

    @Test
    fun `an adapter that hasn't scanned yet - the first open has it scan once, which leads straight to Scan anyway, never FORCE`() {
        // The emulator, 30 Nov: a no-link adapter's first LAST (0, no list) read as "hears no Wi-Fi networks"; only Refresh
        // brought out BUSY_AP and Scan anyway. Now the open's own FRESH does, with nothing of "hears no networks" on the way.
        val source = FakeSource(listOf(neverScanned))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = false))
        assertEquals("one FRESH, by itself", 1, source.scans)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.NONE_HEARD, listed = false)).assertDoesNotExist()
        source.scanDone.complete(busyAp)
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.OK).assertIsEnabled()
        assertEquals("nothing forced by opening the list", 0, source.forces)
        assertEquals(1, source.lastsAsked)
        assertEquals(1, source.scans)
    }

    @Test
    fun `where the adapter can scan, the open's own scan brings the list, and a reopen asks again only if there is still none`() {
        val source = FakeSource(listOf(neverScanned, heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = false))
        source.scanDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.CANCEL).performClick()
        // The adapter keeps its list now: the next open shows it, no scan.
        open()
        waitForText(HOTSPOT)
        assertEquals(1, source.scans)
        assertEquals(0, source.forces)
    }

    @Test
    fun `during a call the open doesn't scan by itself - a scan pauses CarPlay, and Refresh stays the driver's`() {
        callActive = true
        val source = FakeSource(listOf(neverScanned))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.NONE_HEARD, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        assertEquals(0, source.scans)
        assertEquals(0, source.forces)
    }

    @Test
    fun `a phone that leaves changes nothing - still busy with CarPlay's Wi-Fi, nothing asked again, only Scan anyway's cost`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertIsDisplayed()
        // The phone leaves: the adapter's CarPlay Wi-Fi stays up while Carlink is connected, so the line stands.
        phoneInCarPlay = false
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE)
        compose.onNodeWithText(busyApLine()).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        assertEquals("no retry waits for it", 1, source.lastsAsked)
        assertEquals(0, source.scans)
        assertEquals(0, source.forces)
        // It comes back: the cost is a restart again.
        phoneInCarPlay = true
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE).assertDoesNotExist()
    }

    @Test
    fun `with no phone in CarPlay, Scan anyway says nothing is interrupted - beside it, in its question and while it scans`() {
        phoneInCarPlay = false
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TEXT_NO_PHONE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TEXT).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = false))
        compose.onNodeWithText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = true)).assertDoesNotExist()
        assertEquals(1, source.forces)
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
    }

    @Test
    fun `Scan anyway asks first, as Settings does before CarPlay is interrupted, and Cancel sends nothing`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TEXT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.CANCEL).performClick()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TITLE).assertDoesNotExist()
        assertEquals(0, source.forces)
        assertEquals(0, source.scans)
    }

    @Test
    fun `its yes starts the forced scan - CarPlay restarting said, Refresh waits, then the list`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TEXT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        val restarting = HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = true)
        waitForText(restarting)
        assertEquals(1, source.forces)
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertDoesNotExist()
        // The phone's session ends as the AP goes down: the line still says CarPlay is restarting, as it was asked.
        phoneInCarPlay = false
        compose.waitForIdle()
        compose.onNodeWithText(restarting).assertIsDisplayed()
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50), text(CAR, Band.GHZ_5, -70)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        assertEquals(CAR, picks.single().text)
        assertEquals("no scan besides the forced one", 0, source.scans)
    }

    @Test
    fun `Refresh may meet it too - the list from before stays, Scan anyway beside it, and Refresh gives way to OK`() {
        val source = FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.REFRESH).performClick()
        source.scanDone.complete(busyAp)
        waitForText(busyApLine(listed = true))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.OK).assertIsEnabled()
        assertEquals(1, source.scans)
    }

    @Test
    fun `during a call it waits - Not during a call, the typed name still the way, nothing sent`() {
        callActive = true
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine(offered = false))
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsNotEnabled().performClick()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TITLE).assertDoesNotExist()
        assertEquals(0, source.forces)
        // The call over: offered again.
        callActive = false
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE)
        compose.onNodeWithText(busyApLine()).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
    }

    @Test
    fun `a call that starts while the question shows closes it, and nothing is sent`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        callActive = true
        waitForNoText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        waitForText(HotspotPickerText.NOT_DURING_CALL)
        assertEquals(0, source.forces)
        // Back on the list, the question doesn't come back by itself when the call ends.
        callActive = false
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_TITLE).assertDoesNotExist()
    }

    @Test
    fun `no longer parked, the list closes, the question with it`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        enabled = false
        waitForNoText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsNotEnabled()
        assertEquals(0, source.forces)
    }

    @Test
    fun `a session the forced scan dropped keeps the list's place, and once it's back the outcome is asked`() {
        val source = FakeSource(listOf(busyAp, heard(text(PHONE, Band.GHZ_5, -55))))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.SCAN_ANYWAY_TITLE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false))
        available = false
        source.forceDone.complete(Reply.LinkLost)
        waitForText(HotspotPickerText.stateLine(State.LINK_LOST, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        available = true
        waitForText(PHONE)
        assertEquals("the outcome asked with LAST, nothing forced again", 2, source.lastsAsked)
        assertEquals(1, source.forces)
        assertEquals(0, source.scans)
    }

    private companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
    }
}
