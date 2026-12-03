package com.carlink.ui.settings

import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import com.carlink.link.WifiLinkSetup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Settings › Adapter connection › Hotspot's dialog ([HotspotPickerRow], [HotspotDialog]): the list opens on the adapter's last
 * look, the head unit's network first and the adapter's own hotspot marked; one the hotspot link can't take is dimmed with why;
 * Refresh scans, said to pause CarPlay, and an answer without a list keeps the list; the session dropped by a scan keeps it
 * too, and the outcome is asked once the session is back; OK alone where Refresh can't help. A tap moves to that network
 * (the owner, 30 Nov: the password in the popup): its exact name, bands and signal, the password, Send, the answer in the
 * dialog and OK closing; for one heard on 5 GHz alone where this head unit reports no 5 GHz, that the hotspot likely needs
 * 2.4 GHz; Back to the list as it was, Cancel; "Not listed? Type its name." and, where there is no list, the name to type at
 * once. Parked-only. Where the adapter is busy: [HotspotPickerBusyTest]. The adapter is a fake source, the send a fake that
 * writes down what it got ([HotspotPickerHarness]). On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HotspotPickerTest : HotspotPickerHarness() {
    @Test
    fun `the list opens on the adapter's last look, the head unit's network first, and a tap moves to that network's step`() {
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true), text(PHONE, Band.GHZ_5, -60), text(CAR, Band.GHZ_2_4, -80))))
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
        val source = FakeHotspotSource(listOf(heard(text(PHONE, Band.GHZ_5, -55))))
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
        show(FakeHotspotSource(listOf(heard(text(PHONE, Band.GHZ_5, -55)))))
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
        show(FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true)))))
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
        show(FakeHotspotSource(listOf(heard(text(PHONE, Band.GHZ_5, -55)))))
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
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50), text(CAR, Band.GHZ_5, -70))))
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
        show(FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50, stored = true)))))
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
        show(FakeHotspotSource(listOf(heard(text(PHONE, Band.GHZ_5, -55), text(CAR, Band.GHZ_2_4, -60)))), fiveGhz = false)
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
        show(FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))))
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
        val source = FakeHotspotSource(listOf(Reply.NotSupported))
        show(source, start = HotspotDialogFlow.Start.TYPED, kept = HOTSPOT)
        open()
        waitForText(HotspotPickerText.SEND_TITLE)
        assertEquals(HOTSPOT, typedIn(fields().first()))
        compose.onNodeWithText(HotspotPickerText.BACK).assertDoesNotExist()
        assertEquals("the list isn't asked for", 0, source.lastsAsked)
        compose.onNodeWithText(RouteText.RESTARTS_AFTER).assertDoesNotExist()
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).performClick()
        assertSent(HOTSPOT, picked = null)
    }

    @Test
    fun `where a send taken now restarts CarPlay on the link by itself, the step says so before Send`() {
        // The owner, 2 Dec (LinkRestart): a session on USB, no call, parked.
        available = false
        note = RouteText.RESTARTS_AFTER
        show(FakeHotspotSource(listOf(Reply.NotSupported)), start = HotspotDialogFlow.Start.TYPED, kept = HOTSPOT)
        open()
        waitForText(HotspotPickerText.SEND_TITLE)
        compose.onNodeWithText("CarPlay then restarts to use the Wi-Fi link.").assertIsDisplayed()
        password().performTextReplacement(PASSWORD)
        compose.onNodeWithText(HotspotPickerText.SEND).performClick()
        assertSent(HOTSPOT, picked = null)
    }

    @Test
    fun `a set-up handed over to its own row closes the dialog at once`() {
        send.answer.complete(HotspotDialogFlow.Outcome("", taken = false, handedOver = true))
        show(FakeHotspotSource(listOf(Reply.NoSession)), start = HotspotDialogFlow.Start.TYPED, kept = HOTSPOT)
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
        val heard = heard(text(HOTSPOT, Band.GHZ_5, -50, Security.NOT_JOINABLE), text(CAR, Band.GHZ_2_4, -55, Security.OPEN), Seen(latin, setOf(Band.GHZ_2_4), -60))
        show(FakeHotspotSource(listOf(heard)))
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
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HOTSPOT)
        val refresh = compose.onNodeWithText(HotspotPickerText.REFRESH)
        refresh.assertIsEnabled()
        refresh.performClick()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = true))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsNotEnabled()
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        source.scanDone.complete(Reply.Answer(Status.FAILED, emptyList(), null))
        waitForText(HotspotPickerText.stateLine(State.SCAN_FAILED, listed = true))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertIsDisplayed()
        assertEquals(1, source.scans)
        assertEquals("a scan that failed is no busy adapter: nothing forced", 0, source.forces)
    }

    @Test
    fun `a session the scan dropped keeps the list, and once the session is back the scan's outcome is asked`() {
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50)), heard(text(PHONE, Band.GHZ_5, -55))))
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
        show(FakeHotspotSource(listOf(Reply.Answer(Status.NO_RADIO, emptyList(), null))))
        open()
        waitForText(HotspotPickerText.stateLine(State.NO_RADIO, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
        // No scan anyway either: with no station a forced scan couldn't scan (the adapter says no radio there, not BUSY_AP).
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.OK).performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
    }

    @Test
    fun `where the adapter can scan, the open's own scan brings the list, and a reopen asks again only if there is still none`() {
        val source = FakeHotspotSource(listOf(neverScanned, heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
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
        val source = FakeHotspotSource(listOf(neverScanned))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.NONE_HEARD, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH).assertIsEnabled()
        assertEquals(0, source.scans)
        assertEquals(0, source.forces)
    }

    @Test
    fun `no longer parked, the dialog closes, at the list or at a network`() {
        val source = FakeHotspotSource(listOf(busyAp, heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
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
}
