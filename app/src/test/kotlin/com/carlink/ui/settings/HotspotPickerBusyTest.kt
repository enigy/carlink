package com.carlink.ui.settings

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The hotspot dialog where the adapter is busy (BUSY_AP, or plain BUSY; the owner, 1 Dec: "I would rather supersede the
 * existing connection and interrupt CarPlay than cause confusion to the user on why it's busy. Can we just make the Refresh
 * button override the 'busy' adapter?"): Refresh scans anyway, its cost under it, one tap the forced scan with no question
 * after it (one FORCE and one log line a tap, two quick taps one FORCE); a Refresh that meets a busy adapter forces it by
 * itself; plain BUSY to the FORCE asked again with no tap until the adapter comes free, or until the bound and the owner's
 * line; an adapter that refuses FORCE outright (BUSY_AP to it, or FAILED at once) ends there after one FORCE; the field's
 * seven BUSY answers end in a list or that line; opening the list never forces; never during a call, before or between
 * FORCEs; leaving park ends the asks, and so does the session ending. With the session gone, the busy word (plain BUSY or
 * BUSY_AP, as it goes or an answer after it went) gives way to the no-session line, and its return asks LAST, never a
 * FORCE; gone again before that answer, the same line, and LAST again. The list and a network's step: [HotspotPickerTest]. The adapter is a fake source
 * ([HotspotPickerHarness]); Refresh's asks again run a short pace on a clock that stands still, so the bound is the most
 * FORCEs, 10 ([HotspotPickerHarness.QUICK]). On the truck's panel as Carlink logs it (1920x768 dp).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w1920dp-h768dp-land")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HotspotPickerBusyTest : HotspotPickerHarness() {
    @Test
    fun `busy with CarPlay's Wi-Fi on opening - the line, Refresh with what scanning anyway costs under it, and nothing forced by opening`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertIsDisplayed()
        refresh().assertIsDisplayed().assertIsEnabled()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertIsEnabled()
        // One control: no button of its own beside the line (Scan anyway's went on 1 Dec), and no OK alone.
        compose.onNodeWithText("Scan anyway").assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.OK).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_NOTE).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY_NO_PHONE).assertDoesNotExist()
        compose.waitForIdle()
        assertEquals("nothing forced by opening the list", 0, source.forces)
        compose.onNodeWithText(HotspotPickerText.CANCEL).performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
        assertEquals(0, source.forces)
        assertEquals(0, source.scans)
    }

    @Test
    fun `an adapter that hasn't scanned yet - the first open has it scan once, which leads to Refresh's scan anyway, never FORCE`() {
        // The emulator, 30 Nov: a no-link adapter's first LAST (0, no list) read as "hears no Wi-Fi networks"; only Refresh
        // brought out BUSY_AP. Now the open's own FRESH does, with nothing of "hears no networks" on the way.
        val source = FakeHotspotSource(listOf(neverScanned))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = false))
        assertEquals("one FRESH, by itself", 1, source.scans)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.NONE_HEARD, listed = false)).assertDoesNotExist()
        source.scanDone.complete(busyAp)
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertIsDisplayed()
        refresh().assertIsEnabled()
        compose.waitForIdle()
        assertEquals("nothing forced by opening the list", 0, source.forces)
        assertEquals(1, source.lastsAsked)
        assertEquals(1, source.scans)
    }

    @Test
    fun `plain BUSY as the list opens - the line, Refresh's scan anyway under it, nothing forced, and one tap of Refresh is the FORCE`() {
        // The truck, 1 Dec: after removing the Wi-Fi link the open's scan answered plain BUSY, and Refresh only scanned again.
        val source = FakeHotspotSource(listOf(neverScanned))
        source.scanWords += busy
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.BUSY, listed = false))
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertIsDisplayed()
        compose.waitForIdle()
        assertEquals("opening the list never forces", 0, source.forces)
        assertEquals(1, source.scans)
        val mark = logMark()
        refresh().performClick()
        waitForText(forcedLine())
        assertEquals("the FORCE at once, no FRESH again first", 1, source.forces)
        assertEquals(1, source.scans)
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
    }

    @Test
    fun `a phone that leaves changes nothing - still busy with CarPlay's Wi-Fi, nothing asked again, only what scanning anyway costs`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertIsDisplayed()
        // The phone leaves: the adapter's CarPlay Wi-Fi stays up while Carlink is connected, so the line stands.
        phoneInCarPlay = false
        waitForText(HotspotPickerText.REFRESH_ANYWAY_NO_PHONE)
        compose.onNodeWithText(busyApLine()).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        refresh().assertIsEnabled()
        assertEquals("no retry waits for it", 1, source.lastsAsked)
        assertEquals(0, source.scans)
        assertEquals(0, source.forces)
        // It comes back: the cost is a restart again.
        phoneInCarPlay = true
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY_NO_PHONE).assertDoesNotExist()
    }

    @Test
    fun `with no phone in CarPlay, Refresh says scanning anyway interrupts nothing - under it and while it scans`() {
        phoneInCarPlay = false
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY_NO_PHONE).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        val mark = logMark()
        refresh().performClick()
        waitForText(forcedLine(restarts = false))
        compose.onNodeWithText(forcedLine(restarts = true)).assertDoesNotExist()
        assertEquals(1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = false)))
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
    }

    @Test
    fun `one tap of Refresh on BUSY_AP is the forced scan - no FRESH first, no question after it, the list's dialog stays, one log line`() {
        // The owner, 1 Dec: "Can we just make the Refresh button override the 'busy' adapter?" The cost is said under it.
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertIsDisplayed()
        val mark = logMark()
        refresh().performClick()
        waitForText(forcedLine())
        assertEquals("FORCE on the one tap", 1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        // No question in the list's place: the list's dialog says the scan runs, Refresh waiting meanwhile.
        compose.onNodeWithText("Scan anyway?").assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertIsDisplayed()
        refresh().assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        assertEquals(0, source.scans)
    }

    @Test
    fun `two quick Refresh taps send one FORCE - the second before the list redraws sends and logs nothing`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        val mark = logMark()
        // Two taps in one frame, as on a slow head unit: the button's click run twice before anything redraws.
        val button = refresh().fetchSemanticsNode()
        val tap = button.config[SemanticsActions.OnClick].action!!
        compose.runOnIdle {
            tap()
            tap()
        }
        waitForText(forcedLine())
        assertEquals(1, source.forces)
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        assertEquals(1, loggedSince(mark, "[UI_ACTION] Hotspot picker: Refresh (the adapter busy, so a forced scan)"))
    }

    @Test
    fun `its tap starts the forced scan - CarPlay restarting said, Refresh waits, then the list and a network's step`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        val restarting = forcedLine(restarts = true)
        waitForText(restarting)
        assertEquals(1, source.forces)
        refresh().assertIsNotEnabled()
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
    fun `a Refresh that meets BUSY_AP forces the scan by itself - no tap of its own, the list from before staying meanwhile`() {
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HOTSPOT)
        val mark = logMark()
        refresh().performClick()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = true))
        source.scanDone.complete(busyAp)
        waitForText(forcedLine(listed = true))
        assertEquals("the FORCE straight after the FRESH's busy answer", 1, source.forces)
        assertEquals(1, source.scans)
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        // The adapter's busy word never shows on the way: the forced scan's line follows the FRESH's.
        compose.onNodeWithText(busyApLine(listed = true)).assertDoesNotExist()
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50), text(CAR, Band.GHZ_5, -70)))
        waitForText(CAR)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        refresh().assertIsEnabled()
    }

    @Test
    fun `plain BUSY to the FORCE is asked again with no tap - the forced line throughout, and the list once the adapter comes free`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords.addAll(List(3) { busy })
        show(source)
        open()
        waitForText(busyApLine())
        val mark = logMark()
        refresh().performClick()
        waitForForces(source, 4)
        // Three BUSY answers, the fourth FORCE awaited: the forced scan's line all along, Refresh waiting.
        waitForText(forcedLine())
        compose.onNodeWithText(HotspotPickerText.stateLine(State.BUSY, listed = false)).assertDoesNotExist()
        refresh().assertIsNotEnabled()
        assertEquals("logged once for the Refresh, not once a FORCE", 1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        assertEquals(4, source.forces)
        assertEquals(0, source.scans)
    }

    @Test
    fun `the bound ends it in the owner's line - OK alone, no Refresh, the typed name still the way`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords.addAll(List(30) { busy })
        show(source)
        open()
        waitForText(busyApLine())
        val mark = logMark()
        refresh().performClick()
        waitForText(stillBusy)
        assertEquals("the most FORCEs, one a pace over the bound", QUICK.maxForces, source.forces)
        refresh().assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.CANCEL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        assertEquals(1, loggedSince(mark, HotspotNetworks.forcedLine(phoneInCarPlay = true)))
        assertEquals(1, loggedSince(mark, "(still busy, no forced scan ran)"))
        compose.waitForIdle()
        assertEquals("nothing asked by itself after it", QUICK.maxForces, source.forces)
        compose.onNodeWithText(HotspotPickerText.OK).assertIsEnabled().performClick()
        compose.onNodeWithText(HotspotPickerText.DIALOG_TITLE).assertDoesNotExist()
    }

    @Test
    fun `the field's sequence, seven BUSY answers - one Refresh, and the list once the adapter comes free`() {
        // The truck, 1 Dec: the open's scan answered plain BUSY, then seven Refreshes in 45 s, each BUSY, never a list.
        val source = FakeHotspotSource(listOf(neverScanned))
        source.scanWords += busy
        source.forceWords.addAll(List(7) { busy })
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.BUSY, listed = false))
        refresh().performClick()
        waitForForces(source, 8)
        waitForText(forcedLine())
        source.forceDone.complete(heard(text(HOTSPOT, Band.GHZ_2_4, -50)))
        waitForText(HOTSPOT)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        assertEquals("one tap: the open's FRESH, then eight FORCEs by themselves", 8, source.forces)
        assertEquals(1, source.scans)
    }

    @Test
    fun `the field's sequence, the adapter busy to every ask - one Refresh, and the owner's line, never an endless busy`() {
        val source = FakeHotspotSource(listOf(neverScanned))
        source.scanWords += busy
        source.forceWords.addAll(List(30) { busy })
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.BUSY, listed = false))
        refresh().performClick()
        waitForText(stillBusy)
        assertEquals(QUICK.maxForces, source.forces)
        assertEquals(1, source.scans)
        refresh().assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.stateLine(State.BUSY, listed = false)).assertDoesNotExist()
    }

    @Test
    fun `an adapter that answers the FORCE BUSY_AP refuses it - the owner's line, one FORCE, no loop`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords += busyAp
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        waitForText(stillBusy)
        compose.waitForIdle()
        assertEquals(1, source.forces)
        refresh().assertDoesNotExist()
    }

    @Test
    fun `firmware without FORCE answers it FAILED at once - the owner's line, one FORCE, no loop`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceRefused = Reply.Answer(Status.FAILED, emptyList(), null)
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        waitForText(stillBusy)
        compose.waitForIdle()
        assertEquals(1, source.forces)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.SCAN_FAILED, listed = false)).assertDoesNotExist()
    }

    @Test
    fun `during a call Refresh waits where it would force - Not during a call under it, the typed name still the way, nothing sent`() {
        callActive = true
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertIsDisplayed()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        refresh().assertIsNotEnabled().performClick()
        compose.onNodeWithText(forcedLine()).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        assertEquals(0, source.forces)
        // The call over: Refresh scans anyway again, and nothing starts by itself.
        callActive = false
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        compose.onNodeWithText(busyApLine()).assertIsDisplayed()
        refresh().assertIsEnabled()
        assertEquals(0, source.forces)
    }

    @Test
    fun `during a call a Refresh that meets a busy adapter forces nothing - its busy word and Not during a call`() {
        callActive = true
        val source = FakeHotspotSource(listOf(heard(text(HOTSPOT, Band.GHZ_2_4, -50))))
        show(source)
        open()
        waitForText(HOTSPOT)
        // A FRESH still goes during a call, as before; the FORCE it would lead to doesn't.
        refresh().performClick()
        source.scanDone.complete(busyAp)
        waitForText(busyApLine(listed = true))
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertIsDisplayed()
        refresh().assertIsNotEnabled()
        compose.waitForIdle()
        assertEquals(1, source.scans)
        assertEquals(0, source.forces)
    }

    @Test
    fun `a call that starts between the FORCEs stops them - its busy word, Not during a call, and the call's end offers Refresh again`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords += busy
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        // The second FORCE is awaited; the call comes before its answer.
        waitForForces(source, 2)
        callActive = true
        compose.waitForIdle()
        source.forceDone.complete(busy)
        waitForText(HotspotPickerText.NOT_DURING_CALL)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.BUSY, listed = false)).assertIsDisplayed()
        compose.waitForIdle()
        assertEquals("no third", 2, source.forces)
        refresh().assertIsNotEnabled()
        callActive = false
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        refresh().assertIsEnabled()
        assertEquals(2, source.forces)
    }

    @Test
    fun `a call that starts while Refresh would force holds it back, and the call's end offers it again, nothing sent`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        refresh().assertIsEnabled()
        callActive = true
        waitForText(HotspotPickerText.NOT_DURING_CALL)
        refresh().assertIsNotEnabled().performClick()
        assertEquals(0, source.forces)
        // The call over: offered again, and nothing starts by itself.
        callActive = false
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        refresh().assertIsEnabled()
        assertEquals(0, source.forces)
    }

    @Test
    fun `no longer parked while the FORCEs are asked again, the dialog closes and no more are sent`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords += busy
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        waitForForces(source, 2)
        parked = false
        waitForNoText(HotspotPickerText.DIALOG_TITLE)
        source.forceDone.complete(busy)
        compose.waitForIdle()
        assertEquals("the dialog's asks end with it", 2, source.forces)
        compose.onNodeWithText(HotspotPickerText.CHOOSE).assertIsNotEnabled()
    }

    @Test
    fun `a session the forced scan dropped keeps the list's place, and once it's back the outcome is asked`() {
        val source = FakeHotspotSource(listOf(busyAp, heard(text(PHONE, Band.GHZ_5, -55))))
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        waitForText(forcedLine())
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

    @Test
    fun `the session gone with the busy line showing - the no-session line in its place, and once it's back a LAST, nothing forced`() {
        // Until now the busy line stayed, "Tap Refresh to scan anyway", over a Refresh that couldn't be tapped.
        val source = FakeHotspotSource(listOf(neverScanned, busy))
        source.scanWords += busy
        show(source)
        open()
        val busyLine = HotspotPickerText.stateLine(State.BUSY, listed = false)
        waitForText(busyLine)
        available = false
        waitForText(noSession)
        compose.onNodeWithText(busyLine).assertDoesNotExist()
        refresh().assertIsNotEnabled()
        compose.onNodeWithText(HotspotPickerText.REFRESH_ANYWAY).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.NOT_DURING_CALL).assertDoesNotExist()
        compose.onNodeWithText(HotspotPickerText.TYPE_IT).assertIsDisplayed()
        assertEquals(1, source.lastsAsked)
        // Back: one LAST, and its answer by the usual rules, busy here: Refresh scans anyway on the driver's tap alone.
        available = true
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        compose.onNodeWithText(busyLine).assertIsDisplayed()
        refresh().assertIsEnabled()
        assertEquals("one LAST as the session is back", 2, source.lastsAsked)
        compose.waitForIdle()
        assertEquals("never a FORCE of its own", 0, source.forces)
        assertEquals(1, source.scans)
    }

    @Test
    fun `with a list from before, the session gone - the no-session line over that list, and LAST's list once it's back`() {
        val before = Reply.Answer(Status.BUSY, listOf(text(HOTSPOT, Band.GHZ_2_4, -50)), 70)
        val source = FakeHotspotSource(listOf(before, heard(text(HOTSPOT, Band.GHZ_2_4, -50), text(CAR, Band.GHZ_5, -70))))
        show(source)
        open()
        val busyLine = HotspotPickerText.stateLine(State.BUSY, listed = true)
        waitForText(busyLine)
        available = false
        waitForText(noSession)
        compose.onNodeWithText(busyLine).assertDoesNotExist()
        compose.onNodeWithText(HOTSPOT).assertIsDisplayed()
        refresh().assertIsNotEnabled()
        available = true
        waitForText(CAR)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.LISTED, listed = true)).assertIsDisplayed()
        assertEquals(2, source.lastsAsked)
        compose.waitForIdle()
        assertEquals(0, source.forces)
        assertEquals(0, source.scans)
    }

    @Test
    fun `busy with CarPlay's Wi-Fi, the session gone - the no-session line too, and its word again once the session is back, nothing forced`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        available = false
        waitForText(noSession)
        compose.onNodeWithText(busyApLine()).assertDoesNotExist()
        refresh().assertIsNotEnabled()
        available = true
        waitForText(busyApLine())
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        refresh().assertIsEnabled()
        assertEquals(2, source.lastsAsked)
        compose.waitForIdle()
        assertEquals(0, source.forces)
    }

    @Test
    fun `a busy word that comes after the session went is no session too - never the busy line over a Refresh that can't be tapped`() {
        val source = FakeHotspotSource(listOf(neverScanned, busy))
        show(source)
        open()
        waitForText(HotspotPickerText.stateLine(State.SCANNING, listed = false))
        available = false
        compose.waitForIdle()
        source.scanDone.complete(busy)
        waitForText(noSession)
        compose.onNodeWithText(HotspotPickerText.stateLine(State.BUSY, listed = false)).assertDoesNotExist()
        available = true
        waitForText(HotspotPickerText.REFRESH_ANYWAY)
        assertEquals(2, source.lastsAsked)
        compose.waitForIdle()
        assertEquals(0, source.forces)
    }

    @Test
    fun `a session that goes again before LAST's answer leaves the no-session line, never stuck asking, and its return asks again`() {
        val source = FakeHotspotSource(listOf(busyAp))
        show(source)
        open()
        waitForText(busyApLine())
        available = false
        waitForText(noSession)
        source.lastHeld = CompletableDeferred()
        available = true
        val asking = HotspotPickerText.stateLine(State.ASKING, listed = false)
        waitForText(asking)
        assertEquals(2, source.lastsAsked)
        available = false
        waitForText(noSession)
        compose.onNodeWithText(asking).assertDoesNotExist()
        available = true
        waitForText(busyApLine())
        assertEquals("asked again as it is back", 3, source.lastsAsked)
        compose.waitForIdle()
        assertEquals(0, source.forces)
    }

    @Test
    fun `the session ending during Refresh's asks again stops them - the no-session line, and LAST once it's back, nothing forced by itself`() {
        val source = FakeHotspotSource(listOf(busyAp))
        source.forceWords.addAll(List(2) { busy })
        show(source)
        open()
        waitForText(busyApLine())
        refresh().performClick()
        waitForForces(source, 3)
        available = false
        source.forceDone.complete(Reply.NoSession)
        waitForText(noSession)
        compose.waitForIdle()
        assertEquals("no FORCE after the session ended", 3, source.forces)
        refresh().assertIsNotEnabled()
        available = true
        waitForText(busyApLine())
        assertEquals(2, source.lastsAsked)
        compose.waitForIdle()
        assertEquals(3, source.forces)
    }
}
