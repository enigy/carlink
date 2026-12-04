package com.carlink.ledger

import com.carlink.ledger.ConnectRecord.EndReason
import com.carlink.ledger.ConnectRecord.Kind
import com.carlink.ledger.ConnectRecord.Outcome
import com.carlink.logging.LogRedactor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

/** The ledger as Save Logs writes it: a header, then one readable line per connect, newest first. */
class ConnectLedgerTextTest {
    private val utc = TimeZone.getTimeZone("UTC")

    // 2026-11-16 07:42:13 UTC
    private val at = 1_794_814_933_000L

    private val wake =
        ConnectRecord(
            startedAtMs = at,
            kind = Kind.WAKE_LISTED,
            outcome = Outcome.PICTURE,
            endMs = 3_412,
            subscribeMs = 612,
            pictureMs = 3_412,
            streamingMs = 4_105,
            starts = 1,
            frontMs = 214,
            suspendedMs = 412_300,
            adapter = AdapterStartup(uptimeMs = 1_802_400, preload = "done", absentPages = 0, resets = 0, firstNudges = 0, secondNudges = 0, pskMismatches = 0),
            timeline = "[timeline] v1 a=1 b=-",
        )

    @Test
    fun `a wake that showed a picture reads as one line`() {
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter listed: picture +3412 ms | SUBSCRIBE +612 ms, picture +3412 ms, STREAMING +4105 ms | " +
                "1 start, screen in front +214 ms, suspended 412300 ms while off | adapter up 1802.4 s, preload done, absent pages 0, " +
                "resets 0, nudges 0+0, PSK mismatches 0 | [timeline] v1 a=1 b=-",
            ConnectLedgerText.line(wake, utc),
        )
    }

    @Test
    fun `a USB prompt and an app start's process come after the timeline, only when the record has them`() {
        val before = ConnectLedgerText.line(wake, utc)

        fun added(r: ConnectRecord) = ConnectLedgerText.line(r, utc).removePrefix(before)
        assertEquals(
            "what reads the line as it was still finds its parts",
            " | USB prompt +1200 ms: allowed +4800 ms",
            added(wake.copy(usbPromptMs = 1_200, usbPrompt = ConnectRecord.UsbPrompt.ALLOWED, usbPromptEndMs = 4_800)),
        )
        val unanswered = wake.copy(usbPromptMs = 2_000, usbPrompt = ConnectRecord.UsbPrompt.NO_ANSWER, usbPromptEndMs = 32_000)
        assertEquals(" | USB prompt +2000 ms: no answer by +32000 ms", added(unanswered))
        assertEquals(" | USB prompt +2000 ms: still up when the connect ended", added(wake.copy(usbPromptMs = 2_000)))
        val left = wake.copy(usbPromptMs = 900, usbPrompt = ConnectRecord.UsbPrompt.GONE, usbPromptEndMs = 1_400)
        assertEquals(" | USB prompt +900 ms: the adapter left +1400 ms", added(left))
        val appStart = wake.copy(kind = Kind.APP_START, suspendedMs = null, processUptimeMs = 412_345, lastExit = LastExit("low_memory", "remove task"))
        assertTrue(
            ConnectLedgerText.line(appStart, utc),
            ConnectLedgerText.line(appStart, utc).endsWith(
                "| [timeline] v1 a=1 b=- | head unit up 412.3 s at the process start, previous process ended: low_memory (remove task)",
            ),
        )
        assertTrue(ConnectLedgerText.line(appStart.copy(lastExit = null), utc).endsWith(" | head unit up 412.3 s at the process start"))
        assertTrue(ConnectLedgerText.line(appStart.copy(lastExit = LastExit("crash")), utc).endsWith("previous process ended: crash"))
    }

    @Test
    fun `a wake's sleep is said only when known, and an old record's 0 is unknown`() {
        fun asleep(r: ConnectRecord) = ConnectLedgerText.line(r, utc).split(" | ")[2].substringAfter("screen in front +214 ms")
        assertEquals(", suspended 412300 ms while off", asleep(wake.copy(suspendBy = ConnectRecord.SuspendBy.ELAPSED)))
        assertEquals(", suspended 412300 ms while off (wall clock)", asleep(wake.copy(suspendBy = ConnectRecord.SuspendBy.WALL_CLOCK)))
        assertEquals(", not suspended", asleep(wake.copy(suspendedMs = 0, suspendBy = ConnectRecord.SuspendBy.ELAPSED)))
        assertEquals(", not suspended", asleep(wake.copy(suspendedMs = 0, suspendBy = ConnectRecord.SuspendBy.WALL_CLOCK)))
        assertEquals(", suspend unknown", asleep(wake.copy(suspendedMs = null, suspendBy = ConnectRecord.SuspendBy.UNKNOWN)))
        assertEquals("kept before 29 Nov: its 0 can't be told from a sleep no clock saw", ", suspend unknown", asleep(wake.copy(suspendedMs = 0)))
        assertEquals("kept before 29 Nov: a sleep elapsedRealtime counted still reads", ", suspended 412300 ms while off", asleep(wake))
        assertEquals("a wake whose display off Carlink never saw", "", asleep(wake.copy(suspendedMs = null)))
        assertEquals("not a wake's", "", asleep(wake.copy(kind = Kind.RECONNECT, suspendBy = ConnectRecord.SuspendBy.UNKNOWN)))
    }

    @Test
    fun `a picture's video in and decoder ready follow SUBSCRIBE, each only when the record has it`() {
        val measured = wake.copy(videoInMs = 3_190, decoderReadyMs = 905)
        assertEquals(
            "SUBSCRIBE +612 ms, video in +3190 ms, decoder ready +905 ms, picture +3412 ms, STREAMING +4105 ms",
            ConnectLedgerText.line(measured, utc).split(" | ")[1],
        )
        assertEquals(
            "a decoder built at the first frame, its ready time not kept",
            "SUBSCRIBE +612 ms, video in +3190 ms, picture +3412 ms, STREAMING +4105 ms",
            ConnectLedgerText.line(wake.copy(videoInMs = 3_190), utc).split(" | ")[1],
        )
        assertEquals(
            "a record kept before they were measured reads as it always did",
            "SUBSCRIBE +612 ms, picture +3412 ms, STREAMING +4105 ms",
            ConnectLedgerText.line(wake, utc).split(" | ")[1],
        )
    }

    @Test
    fun `steps that never came are dashes, and each ending says why`() {
        val off =
            ConnectRecord(
                at,
                Kind.WAKE_NOT_LISTED,
                Outcome.ENDED_EARLY,
                endMs = 2_100,
                endReason = EndReason.DISPLAY_OFF,
                starts = 1,
                suspendedMs = 0,
                suspendBy = ConnectRecord.SuspendBy.ELAPSED,
            )
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter not listed: ended early, the display off again, +2100 ms | SUBSCRIBE -, picture -, STREAMING - | " +
                "1 start, screen not in front, not suspended | no adapter line | no timeline",
            ConnectLedgerText.line(off, utc),
        )
        val noPhone = ConnectRecord(at, Kind.APP_START, Outcome.NO_PHONE, endMs = ConnectTimer.WINDOW_MS, subscribeMs = 10_763, starts = 1, frontMs = 0)
        assertEquals(
            "2026-11-16 07:42:13 app start: no phone, no picture within 120 s | SUBSCRIBE +10763 ms, picture -, STREAMING - | " +
                "1 start, screen in front from the origin | no adapter line | no timeline",
            ConnectLedgerText.line(noPhone, utc),
        )
        val away =
            ConnectRecord(
                at,
                Kind.WAKE_LISTED,
                Outcome.NOT_IN_FRONT,
                endMs = ConnectTimer.WINDOW_MS,
                subscribeMs = 600,
                streamingMs = 4_000,
                starts = 1,
                suspendedMs = 0,
                suspendBy = ConnectRecord.SuspendBy.ELAPSED,
            )
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter listed: no picture within 120 s: Carlink's screen was not in front | SUBSCRIBE +600 ms, " +
                "picture -, STREAMING +4000 ms | 1 start, screen not in front, not suspended | no adapter line | no timeline",
            ConnectLedgerText.line(away, utc),
        )
        val error = ConnectRecord(at, Kind.RECONNECT, Outcome.ENDED_EARLY, endMs = 64_500, endReason = EndReason.ERROR, starts = 2)
        assertEquals(
            "2026-11-16 07:42:13 reconnect: ended early, an error, +64500 ms | SUBSCRIBE -, picture -, STREAMING - | 2 starts, screen not in front " +
                "| no adapter line | no timeline",
            ConnectLedgerText.line(error, utc),
        )
    }

    @Test
    fun `an adapter line's missing figures are dashes and a cut count a lower bound`() {
        val r = wake.copy(adapter = AdapterStartup(preload = "running", pskMismatches = 3, pskAtLeast = true))
        assertEquals(
            "adapter up -, preload running, absent pages -, resets -, nudges -, PSK mismatches >=3",
            ConnectLedgerText.line(r, utc).split(" | ")[3],
        )
    }

    @Test
    fun `the saved text has its header, then the connects newest first, and redaction leaves it as it is`() {
        val ledger = (1..5).fold(ConnectLedger()) { l, i -> l.with(wake.copy(startedAtMs = at + i * 60_000L, pictureMs = i * 1_000L, endMs = i * 1_000L)) }
        val text = ConnectLedgerText.text(ledger, utc)
        val lines = text.trimEnd('\n').split('\n')
        assertEquals(7, lines.size)
        assertEquals(
            "Carlink connect ledger: 5 connects (the last 200 are kept), newest first. Times are from each one's origin: the display on " +
                "for a wake, the process start for an app start, the start itself for a reconnect.",
            lines[0],
        )
        assertEquals(
            "Display on to picture, the last 5 wakes with a picture: median 3000 ms, 9 in 10 within 5000 ms (nearest rank). " +
                "Not counted: 0 wakes with a picture whose screen wasn't in front within 1000 ms of the display on (marked below).",
            lines[1],
        )
        assertEquals(listOf("07:47:13", "07:46:13", "07:45:13", "07:44:13", "07:43:13"), lines.drop(2).map { it.substring(11, 19) })
        assertEquals(text, String(LogRedactor.text(text.toByteArray(Charsets.UTF_8)), Charsets.UTF_8))
    }

    @Test
    fun `with too few wakes the header says so`() {
        assertEquals(
            "Display on to picture: not enough wakes with a picture yet (1 of 5). Not counted: 0 wakes with a picture whose screen " +
                "wasn't in front within 1000 ms of the display on (marked below).",
            ConnectLedgerText.summaryLine(ConnectLedger().with(wake)),
        )
    }

    @Test
    fun `a wake left out of the figure keeps its video steps in its line, and still counts as left out in the header`() {
        // The driver opened Carlink 41.5 s after the display on: the epoch opened then, its decoder built ahead, the video after.
        val late = wake.copy(pictureMs = 42_000, endMs = 42_000, frontMs = 41_500, videoInMs = 41_610, decoderReadyMs = 41_560)
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter listed: picture +42000 ms, not counted: Carlink's screen came to the front +41500 ms | " +
                "SUBSCRIBE +612 ms, video in +41610 ms, decoder ready +41560 ms, picture +42000 ms, STREAMING +4105 ms | " +
                "1 start, screen in front +41500 ms, suspended 412300 ms while off | adapter up 1802.4 s, preload done, absent pages 0, " +
                "resets 0, nudges 0+0, PSK mismatches 0 | [timeline] v1 a=1 b=-",
            ConnectLedgerText.line(late, utc),
        )
        val ledger = (1..5).fold(ConnectLedger()) { l, i -> l.with(wake.copy(pictureMs = i * 1_000L, endMs = i * 1_000L, videoInMs = i * 900L)) }.with(late)
        assertEquals(
            "Display on to picture, the last 5 wakes with a picture: median 3000 ms, 9 in 10 within 5000 ms (nearest rank). " +
                "Not counted: 1 wake with a picture whose screen wasn't in front within 1000 ms of the display on (marked below).",
            ConnectLedgerText.summaryLine(ledger),
        )
    }

    @Test
    fun `a wake left out of the figure is marked in the list and counted in the header`() {
        val late = wake.copy(pictureMs = 42_000, endMs = 42_000, frontMs = 40_500)
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter listed: picture +42000 ms, not counted: Carlink's screen came to the front +40500 ms",
            ConnectLedgerText.line(late, utc).substringBefore(" | "),
        )
        assertEquals(
            "2026-11-16 07:42:13 wake, adapter listed: picture +3400 ms, not counted: Carlink's screen was not in front",
            ConnectLedgerText.line(wake.copy(pictureMs = 3_400, endMs = 3_400, frontMs = null), utc).substringBefore(" | "),
        )
        assertEquals("counted: no mark", "2026-11-16 07:42:13 wake, adapter listed: picture +3412 ms", ConnectLedgerText.line(wake, utc).substringBefore(" | "))
        val ledger = (1..5).fold(ConnectLedger()) { l, i -> l.with(wake.copy(pictureMs = i * 1_000L, endMs = i * 1_000L)) }.with(late)
        assertEquals(
            "Display on to picture, the last 5 wakes with a picture: median 3000 ms, 9 in 10 within 5000 ms (nearest rank). " +
                "Not counted: 1 wake with a picture whose screen wasn't in front within 1000 ms of the display on (marked below).",
            ConnectLedgerText.summaryLine(ledger),
        )
    }
}
