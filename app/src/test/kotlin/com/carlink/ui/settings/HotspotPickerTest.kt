package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import com.carlink.link.WifiLinkSetup
import com.carlink.logging.LogTrail
import com.carlink.logging.logInfo
import com.carlink.ocbm.WifiLinkProvisioning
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
 * Settings › Adapter connection › Hotspot's dialog ([HotspotPickerRow], [HotspotDialog]): the list opens on the adapter's last
 * look, the head unit's network first and the adapter's own hotspot marked; one the hotspot link can't take is dimmed with why;
 * Refresh scans, said to pause CarPlay, and an answer without a list keeps the list; the session dropped by a scan keeps it
 * too, and the outcome is asked once the session is back; OK alone where Refresh can't help. Where the adapter is busy with
 * its CarPlay Wi-Fi: Scan anyway with its cost beside it, one tap the forced scan with no question after it (one FORCE and
 * one log line a tap), never during a call. A tap moves to that network (the owner, 30 Nov: the password in the popup): its
 * exact name, bands and signal, the password, Send, the answer in the dialog and OK closing; for one heard on 5 GHz alone
 * where this head unit reports no 5 GHz, that the hotspot likely needs 2.4 GHz; Back to the list as it was, Cancel; "Not
 * listed? Type its name." and, where there is no list, the name to type at once. Parked-only. The adapter is a fake source,
 * the send a fake that writes down what it got. On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HotspotPickerTest {
    @get:Rule
    val compose = createComposeRule()

    /**
     * The adapter as the dialog asks it: each LAST answers the next of [lasts]; a scan says it runs, then waits for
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

    /** The dialog's Send: what it was given (never printed), and the outcome it answers once [answer] is completed. */
    private class FakeSend : HotspotSend {
        val sent = mutableListOf<Triple<String, String?, String>>()
        var answer = CompletableDeferred<HotspotDialogFlow.Outcome>()

        override suspend fun send(
            typed: String,
            picked: String?,
            password: String,
        ): HotspotDialogFlow.Outcome {
            sent += Triple(typed, picked, password)
            return answer.await()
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

    /** Parked: what keeps the dialog open, and lets Choose open it. */
    private var parked by mutableStateOf(true)

    private val send = FakeSend()

    private fun show(
        source: HotspotNetworks.Source,
        on: String? = null,
        start: HotspotDialogFlow.Start? = null,
        kept: String = "",
        fiveGhz: Boolean = true,
    ) {
        compose.setContent {
            MaterialTheme {
                Column {
                    HotspotPickerRow(
                        subtitle = HotspotPickerText.ROW_LINE,
                        action = HotspotPickerText.CHOOSE,
                        enabled = parked,
                        parked = parked,
                        // As the panel has it: at the list while the adapter lists networks, at the name to type otherwise.
                        start = start ?: if (available) HotspotDialogFlow.Start.LIST else HotspotDialogFlow.Start.TYPED,
                        list = HotspotListSide(source, available, callActive, phoneInCarPlay, on),
                        entry = HotspotEntrySide(HotspotPickerText.SEND_TITLE, HotspotPickerText.SEND, kept, fiveGhz) { WifiLinkProvisioning.hotspotName(it) },
                        send = send,
                    )
                }
            }
        }
    }

    private fun waitForText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    private fun waitForNoText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    /** The list's line where the adapter is busy with CarPlay's Wi-Fi, Scan anyway offered beside it or not. */
    private fun busyApLine(
        listed: Boolean = false,
        offered: Boolean = true,
    ) = HotspotPickerText.stateLine(State.BUSY_AP, listed, scanAnyway = offered)

    /** A mark in the app's own log ([LogTrail]), for [loggedSince]. */
    private fun logMark(): String = "[TEST] HotspotPickerTest mark ${System.nanoTime()}".also { logInfo(it) }

    /** How many lines ending in [line] the app logged after [mark]. */
    private fun loggedSince(
        mark: String,
        line: String,
    ): Int =
        LogTrail
            .snapshot()
            .lines()
            .dropWhile { !it.endsWith(mark) }
            .drop(1)
            .count { it.endsWith(line) }

    /** Where the row with [text] starts on the screen. */
    private fun top(text: String): Float {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        return node.boundsInWindow.top
    }

    private fun open() {
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
    }

    /** The network step's text fields, in order: the name's (typed only), then the password's. */
    private fun fields(): List<SemanticsNodeInteraction> {
        val n = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size
        return (0 until n).map { compose.onAllNodes(hasSetTextAction())[it] }
    }

    private fun password() = fields().last()

    /** One send, of [name] ([picked]: the network picked's) with the password typed: no failure message prints the password. */
    private fun assertSent(
        name: String,
        picked: String?,
    ) {
        assertEquals(1, send.sent.size)
        val (typed, pick, password) = send.sent.single()
        assertEquals(name, typed)
        assertEquals(picked, pick)
        assertTrue("the password as typed (not printed)", password == PASSWORD)
    }

    /** What a field holds, as typed (its editable text). */
    private fun typedIn(field: SemanticsNodeInteraction): String = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    @Test
    fun `the list opens on the adapter's last look, the head unit's network first, and a tap moves to that network's step`() {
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
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).performScrollTo().assertIsDisplayed()
        assertEquals("no scan just for opening the list", 0, source.scans)
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        // The network's step: its exact name, its bands and signal, the password, Send waiting for one.
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(CAR).assertIsDisplayed()
        compose.onNodeWithText("2.4 GHz. Weak signal.").assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.PASSWORD_BODY).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
        assertEquals("one field: the password", 1, fields().size)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsNotEnabled()
        compose.onNodeWithText("Hotspot passwords are 8 to 63 characters.").assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.BACK).assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertIsEnabled()
    }

    @Test
    fun `Send gives the network's exact name and the password, the answer shows in the dialog, and OK closes`() {
        val source = FakeSource(listOf(heard(text(PHONE, Band.GHZ_5, -55))))
        show(source)
        open()
        waitForText(PHONE)
        compose.onNodeWithText(PHONE).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        password().performTextReplacement("1234567")
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsNotEnabled()
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsEnabled().performClick()
        // Sent: nothing can be tapped while the adapter answers.
        waitForText(HotspotPickerText.SENDING)
        compose.onNodeWithText(HotspotPickerText.SENDING).assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.BACK).assertDoesNotExist()
        assertSent(PHONE, picked = PHONE)
        val line = "Sent. The adapter joins \"$PHONE\". This session stays on USB; Reset connection switches to Wi-Fi."
        send.answer.complete(HotspotDialogFlow.Outcome(line, taken = true))
        waitForText(line)
        compose.onNodeWithText(HotspotPickerText.BACK).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.OK).performClick()
        compose.onNodeWithText(HotspotPickerText.SEND_TITLE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsDisplayed()
    }

    @Test
    fun `the step's first field takes the focus as it opens - the password for a picked network, the name for a typed one`() {
        show(FakeSource(listOf(heard(text(PHONE, Band.GHZ_5, -55)))))
        open()
        waitForText(PHONE)
        compose.onNodeWithText(PHONE).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.waitForIdle()
        password().assertIsFocused()
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(HotspotPickerText.TYPE_IT)
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.waitForIdle()
        fields().first().assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1920dp-h360dp-land")
    fun `in the room an on-screen keyboard leaves on the panel, the password field and Send both stay in sight`() {
        // About 360 dp of the panel's 768 above a keyboard: the step's content scrolls, its button edge stays.
        show(FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true)))))
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HOTSPOT).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.waitForIdle()
        password().assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.BACK).assertIsDisplayed()
    }

    @Test
    fun `an answer not taken says why, and Back returns to the network with the password field empty`() {
        show(FakeSource(listOf(heard(text(PHONE, Band.GHZ_5, -55)))))
        open()
        waitForText(PHONE)
        compose.onNodeWithText(PHONE).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).performClick()
        send.answer.complete(HotspotDialogFlow.Outcome(WifiLinkText.sentLine(WifiLinkSetup.Sent.REFUSED, PHONE), taken = false))
        waitForText("The adapter refused these settings.")
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        assertTrue("the password isn't kept after a send (not printed)", typedIn(password()).isEmpty())
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsNotEnabled()
    }

    @Test
    fun `Back from a network finds the list as it was, nothing asked again, and Cancel closes`() {
        val source = FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50), text(CAR, Band.GHZ_5, -70))))
        show(source)
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HOTSPOT).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(CAR)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        assertEquals(1, source.lastsAsked)
        assertEquals(0, source.scans)
        // Another network: its own step, its password field empty.
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.CANCEL).performClick()
        compose.onNodeWithText(HotspotPickerText.SEND_TITLE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
        assertTrue("nothing sent", send.sent.isEmpty())
    }

    @Test
    fun `the network the adapter is set up for offers sending it again, in one line`() {
        show(FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true)))))
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HOTSPOT).performScrollTo().performClick()
        waitForText(HotspotPickerText.STORED_AGAIN)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsEnabled()
    }

    @Test
    fun `where this head unit reports no 5 GHz, a network heard on 5 GHz alone says in its step that 2_4 GHz is likely needed, an iPhone's switch the example`() {
        val hint = "${HotspotPickerText.NO_5GHZ} ${HotspotPickerText.BAND_EXAMPLE}"
        show(FakeSource(listOf(heard(text(PHONE, Band.GHZ_5, -55), text(CAR, Band.GHZ_2_4, -60)))), fiveGhz = false)
        open()
        waitForText(PHONE)
        // The list shows each network's bands; the hint waits for the pick it is about.
        compose.onNodeWithText(HotspotPickerText.NO_5GHZ, substring = true).assertDoesNotExist()
        compose.onNodeWithText(PHONE).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(hint).assertIsDisplayed()
        // A network heard on 2.4 GHz has no such line.
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(CAR)
        compose.onNodeWithText(CAR).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(HotspotPickerText.NO_5GHZ, substring = true).assertDoesNotExist()
    }

    @Test
    fun `not listed - the name to type, its apostrophe in the form sent, and Send gives the name as typed`() {
        show(FakeSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))))
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(WifiLinkText.HOTSPOT_BODY).assertIsDisplayed()
        assertEquals("the name, then the password", 2, fields().size)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsNotEnabled()
        compose.onNodeWithText("Enter the hotspot's name.").assertIsDisplayed()
        fields().first().performTextReplacement("Test's Van")
        // No network to go by: the iPhone's apostrophe, and the note says so.
        waitForText(WifiLinkText.APOSTROPHE_NOTE)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).assertIsEnabled().performClick()
        assertSent("Test’s Van", picked = null)
        // Back is the list's.
        send.answer.complete(HotspotDialogFlow.Outcome("The adapter didn't answer. Try again.", taken = false))
        waitForText("The adapter didn't answer. Try again.")
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(HotspotPickerText.BACK).performClick()
        waitForText(HOTSPOT)
    }

    @Test
    fun `where the adapter can't list networks, Choose opens at the name to type, the hotspot set up already in it, no Back`() {
        available = false
        val source = FakeSource(listOf(Reply.NotSupported))
        show(source, start = HotspotDialogFlow.Start.TYPED, kept = HOTSPOT)
        open()
        waitForText(HotspotPickerText.SEND_TITLE)
        assertEquals(HOTSPOT, typedIn(fields().first()))
        compose.onNodeWithText(HotspotPickerText.BACK).assertDoesNotExist()
        assertEquals("the list isn't asked for", 0, source.lastsAsked)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).performClick()
        assertSent(HOTSPOT, picked = null)
    }

    @Test
    fun `a set-up handed over to its own row closes the dialog at once`() {
        send.answer.complete(HotspotDialogFlow.Outcome("", taken = false, handedOver = true))
        show(FakeSource(listOf(Reply.NoSession)), start = HotspotDialogFlow.Start.TYPED, kept = HOTSPOT)
        open()
        waitForText(HotspotPickerText.SEND_TITLE)
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).performClick()
        waitForNoText(HotspotPickerText.SEND_TITLE)
        assertEquals(1, send.sent.size)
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
        compose.onNodeWithText(HotspotPickerText.SEND_TITLE).assertDoesNotExist()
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
    fun `an adapter with no station to scan with says so, with OK alone and the name to type`() {
        show(FakeSource(listOf(Reply.Answer(Status.NO_RADIO, emptyList(), null))))
        open()
        waitForText(HotspotPickerText.stateLine(State.NO_RADIO, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
        // No Scan anyway either: with no station a forced scan couldn't scan (the adapter says no radio there, not BUSY_AP).
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.OK).performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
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
    fun `with no phone in CarPlay, Scan anyway says nothing is interrupted - beside it and while it scans`() {
        phoneInCarPlay = false
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE_NO_PHONE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertDoesNotExist()
        val mark = logMark()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = false))
        compose.onNodeWithText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false, carPlayRestarts = true)).assertDoesNotExist()
        assertEquals(1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.scanAnywayLine(phoneInCarPlay = false)))
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
    }

    @Test
    fun `one tap of Scan anyway is the forced scan - no question after it, the list's dialog stays, one log line`() {
        // The owner, 1 Dec: "we also need to remove the second 'scan anyway' prompt. Once is enough". The cost is said beside it.
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY_NOTE).assertIsDisplayed()
        val mark = logMark()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).performClick()
        waitForText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false))
        assertEquals("FORCE on the one tap", 1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.scanAnywayLine(phoneInCarPlay = true)))
        // No second prompt in the list's place (its title was "Scan anyway?"): the list's dialog says the scan runs.
        compose.onNodeWithText("Scan anyway?").assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertDoesNotExist()
        assertEquals(0, source.scans)
    }

    @Test
    fun `a second tap before the list redraws sends nothing more - one FORCE, one log line`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        val mark = logMark()
        // Two taps in one frame, as on a slow head unit: the button's click run twice before anything redraws.
        val button = compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).fetchSemanticsNode()
        val tap = button.config[SemanticsActions.OnClick].action!!
        compose.runOnIdle {
            tap()
            tap()
        }
        waitForText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false))
        assertEquals(1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.scanAnywayLine(phoneInCarPlay = true)))
    }

    @Test
    fun `its tap starts the forced scan - CarPlay restarting said, Refresh waits, then the list and a network's step`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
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
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText(CAR).assertIsDisplayed()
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
        compose.onNodeWithText(HotspotPickerText.stateLine(State.FORCED_SCANNING, listed = false)).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        assertEquals(0, source.forces)
        // The call over: offered again.
        callActive = false
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE)
        compose.onNodeWithText(busyApLine()).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
    }

    @Test
    fun `a call that starts while Scan anyway is offered holds it back, and the call's end offers it again, nothing sent`() {
        val source = FakeSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
        callActive = true
        waitForText(HotspotPickerText.NOT_DURING_CALL)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsNotEnabled().performClick()
        assertEquals(0, source.forces)
        // The call over: offered again, and nothing starts by itself.
        callActive = false
        waitForText(HotspotPickerText.SCAN_ANYWAY_NOTE)
        compose.onNodeWithText(HotspotPickerText.SCAN_ANYWAY).assertIsEnabled()
        assertEquals(0, source.forces)
    }

    @Test
    fun `no longer parked, the dialog closes, at the list or at a network`() {
        val source = FakeSource(listOf(busyAp, heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(busyApLine())
        parked = false
        waitForNoText(HotspotPickerText.DIALOG_TITLE)
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsNotEnabled()
        assertEquals(0, source.forces)
        parked = true
        open()
        waitForText(HOTSPOT)
        compose.onNodeWithText(HOTSPOT).performScrollTo().performClick()
        waitForText(HotspotPickerText.SEND_TITLE)
        parked = false
        waitForNoText(HotspotPickerText.SEND_TITLE)
    }

    @Test
    fun `a session the forced scan dropped keeps the list's place, and once it's back the outcome is asked`() {
        val source = FakeSource(listOf(busyAp, heard(text(PHONE, Band.GHZ_5, -55))))
        show(source)
        open()
        waitForText(busyApLine())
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
        const val PASSWORD = "example-pass"
    }
}
