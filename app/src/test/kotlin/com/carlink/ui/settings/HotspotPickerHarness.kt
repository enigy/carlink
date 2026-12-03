package com.carlink.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.carlink.link.HotspotNetworks
import com.carlink.link.HotspotNetworks.Band
import com.carlink.link.HotspotNetworks.Name
import com.carlink.link.HotspotNetworks.Reply
import com.carlink.link.HotspotNetworks.Security
import com.carlink.link.HotspotNetworks.Seen
import com.carlink.link.HotspotNetworks.State
import com.carlink.link.HotspotNetworks.Status
import com.carlink.link.HotspotRefresh
import com.carlink.logging.LogTrail
import com.carlink.logging.logInfo
import com.carlink.ocbm.WifiLinkProvisioning
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule

/**
 * What the hotspot dialog's tests share ([HotspotPickerTest], the list and a network's step; [HotspotPickerBusyTest], where
 * the adapter is busy): Settings' Hotspot row and its dialog over a fake adapter ([FakeHotspotSource]) and a fake Send
 * ([FakeHotspotSend]), the vehicle's and the phone's state the dialog reads, and the waits and looks the tests use. Refresh's
 * asks again run [QUICK]: a short pace on a clock that stands still, so its bound is the most FORCEs, 10.
 */
open class HotspotPickerHarness {
    @get:Rule
    val compose = createComposeRule()

    /** The adapter's answer where CarPlay's access point holds the radio and no link is stored. */
    internal val busyAp = Reply.Answer(Status.BUSY_AP, emptyList(), null)

    /** Plain BUSY, no list: a scan can't run just now (the truck of 1 Dec answered every scan so). */
    internal val busy = Reply.Answer(Status.BUSY, emptyList(), null)

    /** LAST from an adapter that hasn't scanned since it started: 0 and no list (age 0xFFFF). */
    internal val neverScanned = Reply.Answer(Status.OK, emptyList(), null)

    internal fun heard(vararg seen: Seen) = Reply.Answer(Status.OK, seen.toList(), 3)

    internal fun text(
        name: String,
        band: Band,
        dbm: Int,
        security: Security = Security.PSK,
        stored: Boolean = false,
    ) = Seen(Name.Text(name), setOf(band), dbm, security, stored)

    internal var available by mutableStateOf(true)
    internal var callActive by mutableStateOf(false)

    /** A phone is in CarPlay on the adapter (the adapter's projection or its word that a phone is on it). */
    internal var phoneInCarPlay by mutableStateOf(true)

    /** Parked: what keeps the dialog open, and lets Choose open it. */
    internal var parked by mutableStateOf(true)

    internal val send = FakeHotspotSend()

    /** What the network's step says Send does beyond the send ([HotspotEntrySide.note]): none unless a test sets it. */
    internal var note: String? = null

    internal fun show(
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
                        list = HotspotListSide(source, available, callActive, phoneInCarPlay, on, QUICK),
                        entry = HotspotEntrySide(HotspotPickerText.SEND_TITLE, HotspotPickerText.SEND, kept, fiveGhz, note) { WifiLinkProvisioning.hotspotName(it) },
                        send = send,
                    )
                }
            }
        }
    }

    internal fun waitForText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }

    internal fun waitForNoText(text: String) = compose.waitUntil(5_000) { compose.onAllNodesWithText(text).fetchSemanticsNodes().isEmpty() }

    /** The list's line where the adapter is busy with CarPlay's Wi-Fi. */
    internal fun busyApLine(listed: Boolean = false) = HotspotPickerText.stateLine(State.BUSY_AP, listed)

    /** The list's line while Refresh's forced scan runs, CarPlay restarting or not. */
    internal fun forcedLine(
        listed: Boolean = false,
        restarts: Boolean = true,
    ) = HotspotPickerText.stateLine(State.FORCED_SCANNING, listed, carPlayRestarts = restarts)

    /** The owner's line where the adapter stays busy all the same. */
    internal val stillBusy = HotspotPickerText.stateLine(State.STILL_BUSY, listed = false)

    /** The list's line with no session to ask, as it is: the busy word's place once the session is gone. */
    internal val noSession = HotspotPickerText.stateLine(State.NO_SESSION, listed = false)

    internal fun refresh() = compose.onNodeWithText(HotspotPickerText.REFRESH)

    /** Waits for the fake adapter to have been asked [n] FORCEs. */
    internal fun waitForForces(
        source: FakeHotspotSource,
        n: Int,
    ) = compose.waitUntil(5_000) { source.forces >= n }

    /** A mark in the app's own log ([LogTrail]), for [loggedSince]. */
    internal fun logMark(): String = "[TEST] HotspotPickerTest mark ${System.nanoTime()}".also { logInfo(it) }

    /** How many lines ending in [line] the app logged after [mark]. */
    internal fun loggedSince(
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
    internal fun top(text: String): Float {
        val node = compose.onNodeWithText(text).fetchSemanticsNode()
        return node.boundsInWindow.top
    }

    internal fun open() {
        compose.onNodeWithText(HotspotPickerText.CHOOSE).performClick()
    }

    /** The network step's text fields, in order: the name's (typed only), then the password's. */
    internal fun fields(): List<SemanticsNodeInteraction> {
        val n = compose.onAllNodes(hasSetTextAction()).fetchSemanticsNodes().size
        return (0 until n).map { compose.onAllNodes(hasSetTextAction())[it] }
    }

    internal fun password() = fields().last()

    /** One send, of [name] ([picked]: the network picked's) with the password typed: no failure message prints the password. */
    internal fun assertSent(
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
    internal fun typedIn(field: SemanticsNodeInteraction): String = field.fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    companion object {
        const val PHONE = "Test’s Phone"
        const val CAR = "Test's Car"
        const val HOTSPOT = "Test Hotspot"
        const val PASSWORD = "example-pass"

        /** Refresh's asks again, short: 10 ms apart, on a clock that stands still, so the bound is the most FORCEs, 10. */
        val QUICK = HotspotRefresh.Timing(paceMs = 10, boundMs = 100, clockMs = { 0L })
    }
}

/**
 * The adapter as the dialog asks it: each LAST answers the next of [lasts], or once [lastHeld] is set the next waits for it;
 * a scan says it runs, then answers the next of [scanWords], with none left waiting for [scanDone]; a forced scan the same,
 * [forceWords] then [forceDone]; firmware that refuses FORCE ([forceRefused]) answers it at once, before any SCANNING.
 */
internal class FakeHotspotSource(
    private val lasts: List<Reply>,
) : HotspotNetworks.Source {
    var lastsAsked = 0
    var scans = 0
    var forces = 0
    val scanDone = CompletableDeferred<Reply>()
    val forceDone = CompletableDeferred<Reply>()
    val scanWords = ArrayDeque<Reply>()
    val forceWords = ArrayDeque<Reply>()
    var forceRefused: Reply? = null

    /** Set, the next LAST waits for it (an answer slow to come, as over a link that may drop again), then it is cleared. */
    var lastHeld: CompletableDeferred<Reply>? = null

    override suspend fun last(onScanning: () -> Unit): Reply {
        val n = lastsAsked++
        lastHeld?.let { held ->
            lastHeld = null
            return held.await()
        }
        return lasts[minOf(n, lasts.size - 1)]
    }

    override suspend fun scan(onScanning: () -> Unit): Reply {
        scans++
        onScanning()
        return scanWords.removeFirstOrNull() ?: scanDone.await()
    }

    override suspend fun force(onScanning: () -> Unit): Reply {
        forces++
        forceRefused?.let { return it }
        onScanning()
        return forceWords.removeFirstOrNull() ?: forceDone.await()
    }
}

/** The dialog's Send: what it was given (never printed), and the outcome it answers once [answer] is completed. */
internal class FakeHotspotSend : HotspotSend {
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
