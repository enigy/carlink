package com.carlink.media

import com.carlink.media.WheelRoutingWatch.Companion.HUD_SERVICE
import com.carlink.media.WheelRoutingWatch.HintResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The [SWC] steering-wheel routing watch on a fake clock: a press's verdict once its window closes, the counts since the
 * adapter connected, and the episodes in which the car's HUD service stops routing presses, with their one hint.
 */
class WheelRoutingWatchTest {
    private var now = 0L

    /** Scheduled window closes: when each is due, and what it runs. */
    private val due = mutableListOf<Pair<Long, () -> Unit>>()
    private val host = FakeHost()
    private val verdicts = mutableListOf<Boolean>()
    private val watch = WheelRoutingWatch(WINDOW_MS, { now }, { delayMs, action -> due += (now + delayMs) to action }, host) { routed, _ -> verdicts.add(routed) }

    @Test
    fun `publication checks run once for each counted press after pairing`() {
        routedPress(0)
        notRoutedPress(1_000)
        host.counts = false
        notRoutedPress(2_000)
        routedPress(3_000)
        assertEquals(listOf(true, false), verdicts)
    }

    /** Moves the clock to [t], running every scheduled close due by then, earliest first, each at its own time. */
    private fun at(t: Long) {
        while (true) {
            val next = due.filter { it.first <= t }.minByOrNull { it.first } ?: break
            due.remove(next)
            now = next.first
            next.second()
        }
        now = t
    }

    private fun key(
        t: Long,
        next: Boolean = true,
    ) {
        at(t)
        watch.onKey(next)
    }

    private fun skip(
        t: Long,
        next: Boolean = true,
        sender: String = HUD_SERVICE,
    ) {
        at(t)
        watch.onCommand(next, sender)
    }

    /** A press the car didn't route, judged by the time this returns. */
    private fun notRoutedPress(t: Long) {
        key(t)
        at(t + WINDOW_MS)
    }

    /** A press the car routed (its skip, then its key), judged by the time this returns. */
    private fun routedPress(t: Long) {
        skip(t)
        key(t + 20)
        at(t + WINDOW_MS)
    }

    @Test
    fun `a HUD service skip just before the key makes the press routed`() {
        skip(1_000)
        key(1_010)
        at(2_000)
        assertEquals(listOf("next: routed by the car's HUD service"), host.lines)
    }

    @Test
    fun `a HUD service skip just after the key makes the press routed`() {
        key(1_000, next = false)
        skip(1_300, next = false)
        at(2_000)
        assertEquals(listOf("back: routed by the car's HUD service"), host.lines)
    }

    @Test
    fun `a key alone is not routed once its window closes, with when the HUD service last routed and who is bound`() {
        key(1_000)
        at(1_499)
        assertEquals("judged only when the window closes", emptyList<String>(), host.lines)
        at(1_500)
        assertEquals(
            listOf("next: not routed by the car (raw key only); HUD service last routed never this run; controllers: android, com.android.car.media, com.gm.rhmi"),
            host.lines,
        )

        routedPress(10_000)
        key(10_020 + 65_000, next = false)
        at(80_000)
        assertEquals(
            "back: not routed by the car (raw key only); HUD service last routed 1 min 5 s ago; controllers: android, com.android.car.media, com.gm.rhmi",
            host.lines.last(),
        )
    }

    @Test
    fun `no controllers bound reads none`() {
        host.controllers = emptyList()
        notRoutedPress(1_000)
        assertTrue(host.lines.single(), host.lines.single().endsWith("controllers: none"))
    }

    @Test
    fun `at the window's edge a skip 499 ms after the key pairs and one 500 ms after is a press of its own`() {
        key(1_000)
        skip(1_499)
        at(3_000)
        assertEquals(listOf("next: routed by the car's HUD service"), host.lines)

        // The skip 500 ms after the key, delivered before the key's window has been closed: still its own press.
        host.lines.clear()
        key(5_000)
        now = 5_500
        watch.onCommand(true, HUD_SERVICE)
        at(7_000)
        assertEquals(2, host.lines.size)
        assertTrue(host.lines[0], host.lines[0].startsWith("next: not routed by the car (raw key only); HUD service last routed 0 s ago"))
        assertEquals("next: routed by the car's HUD service", host.lines[1])

        // The same once the key's window has been closed.
        host.lines.clear()
        key(10_000, next = false)
        skip(10_500, next = false)
        at(12_000)
        assertEquals(2, host.lines.size)
        assertTrue(host.lines[0], host.lines[0].startsWith("back: not routed by the car"))
        assertEquals("back: routed by the car's HUD service", host.lines[1])
    }

    @Test
    fun `a skip the other way is not this press's`() {
        key(1_000, next = true)
        skip(1_100, next = false)
        at(2_000)
        assertEquals(2, host.lines.size)
        assertTrue(host.lines[0], host.lines[0].startsWith("next: not routed by the car (raw key only)"))
        assertEquals("back: routed by the car's HUD service", host.lines[1])
    }

    @Test
    fun `a skip from another package is not the car routing the press`() {
        key(1_000)
        skip(1_050, sender = "com.android.car.media")
        skip(1_060, sender = "com.android.systemui")
        at(2_000)
        assertEquals(1, host.lines.size)
        assertTrue(host.lines[0], host.lines[0].startsWith("next: not routed by the car (raw key only); HUD service last routed never this run"))
        assertEquals(0, host.remembered)
    }

    @Test
    fun `a HUD service skip with no raw key is a routed press`() {
        skip(1_000, next = false)
        at(2_000)
        assertEquals(listOf("back: routed by the car's HUD service"), host.lines)
        assertEquals("the flag is set on the first routed press", 1, host.remembered)
    }

    @Test
    fun `the flag is set by routed presses only`() {
        notRoutedPress(1_000)
        assertEquals(0, host.remembered)
        routedPress(2_000)
        assertEquals(1, host.remembered)
        assertTrue(host.routedBefore)
    }

    @Test
    fun `two presses closer than the window stay two presses`() {
        key(1_000)
        skip(1_010)
        key(1_300)
        skip(1_310)
        at(2_000)
        assertEquals(List(2) { "next: routed by the car's HUD service" }, host.lines)

        host.lines.clear()
        key(3_000)
        key(3_200)
        at(4_000)
        assertEquals(2, host.lines.size)
        assertTrue(host.lines.all { it.startsWith("next: not routed by the car (raw key only)") })
    }

    @Test
    fun `three not-routed presses in a row start an episode and post the hint once`() {
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        assertEquals(emptyList<String>(), host.warnings)
        notRoutedPress(3_000)
        assertEquals(listOf("the car's HUD service stopped routing wheel presses (3 in a row); hint posted"), host.warnings)
        assertEquals(1, host.posted)

        notRoutedPress(4_000)
        notRoutedPress(5_000)
        assertEquals("never posted again within the episode", 1, host.posted)
        assertEquals(1, host.warnings.size)
    }

    @Test
    fun `a routed press resets the run`() {
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        routedPress(3_000)
        notRoutedPress(4_000)
        notRoutedPress(5_000)
        assertEquals(emptyList<String>(), host.warnings)
        assertEquals(0, host.posted)
    }

    @Test
    fun `a routed press ends the episode and takes the hint down, and a later episode posts again`() {
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        val cancelledBefore = host.cancelled
        routedPress(4_000)
        assertEquals("the car's HUD service is routing presses again (after 3 not-routed presses, 3 s)", host.lines.last())
        assertEquals(cancelledBefore + 1, host.cancelled)

        notRoutedPress(10_000)
        notRoutedPress(11_000)
        notRoutedPress(12_000)
        assertEquals(2, host.posted)
        assertEquals(2, host.warnings.size)
    }

    @Test
    fun `a hint up from before is taken down by the first routed press only`() {
        routedPress(1_000)
        assertEquals(1, host.cancelled)
        routedPress(2_000)
        assertEquals(1, host.cancelled)
    }

    @Test
    fun `no hint without the flag that the HUD service routed a press here before, and the line says so`() {
        host.routedBefore = false
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        assertEquals(
            listOf("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (the HUD service hasn't routed a press here yet)"),
            host.warnings,
        )
        assertEquals(0, host.posted)
    }

    @Test
    fun `no hint when the HUD service is not installed or not visible to Carlink, and the line says so`() {
        host.installed = false
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        assertEquals(listOf("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (the HUD service isn't visible to Carlink)"), host.warnings)
        assertEquals(0, host.posted)
    }

    @Test
    fun `with neither the HUD service visible nor the flag, the line names the HUD service missing`() {
        host.installed = false
        host.routedBefore = false
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        assertEquals(listOf("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (the HUD service isn't visible to Carlink)"), host.warnings)
        assertEquals(0, host.posted)
    }

    @Test
    fun `notifications off or a failed post is said on the episode's line`() {
        host.result = HintResult.NOTIFICATIONS_OFF
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        assertEquals("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (notifications are off)", host.warnings.last())

        routedPress(4_000)
        host.result = HintResult.FAILED
        notRoutedPress(5_000)
        notRoutedPress(6_000)
        notRoutedPress(7_000)
        assertEquals("the car's HUD service stopped routing wheel presses (3 in a row); hint not shown (it could not be posted)", host.warnings.last())
    }

    @Test
    fun `the counts since the adapter connected, then they start over`() {
        routedPress(1_000)
        notRoutedPress(2_000)
        host.counts = false
        notRoutedPress(3_000)
        host.counts = true
        watch.endDrive()
        assertEquals("since the adapter connected: 2 presses, 1 routed by the car's HUD service", host.lines.last())

        val lines = host.lines.size
        watch.endDrive()
        assertEquals("no presses since the adapter connected: no line", lines, host.lines.size)

        notRoutedPress(5_000)
        watch.endDrive()
        assertEquals("since the adapter connected: 1 press, 0 routed by the car's HUD service", host.lines.last())
    }

    @Test
    fun `a press still open when the adapter disconnects is judged then, and once`() {
        key(1_000)
        at(1_100)
        watch.endDrive()
        assertEquals(2, host.lines.size)
        assertTrue(host.lines[0], host.lines[0].startsWith("next: not routed by the car (raw key only)"))
        assertEquals("since the adapter connected: 1 press, 0 routed by the car's HUD service", host.lines[1])
        at(5_000)
        assertEquals(2, host.lines.size)
    }

    @Test
    fun `presses that don't count leave no line, no count and no episode`() {
        host.counts = false
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        routedPress(4_000)
        watch.endDrive()
        assertEquals(emptyList<String>(), host.lines)
        assertEquals(emptyList<String>(), host.warnings)
        assertEquals(0, host.posted)
    }

    @Test
    fun `a press that doesn't count but that the HUD service routed ends the episode and takes the hint down, with no line or count of its own`() {
        notRoutedPress(1_000)
        notRoutedPress(2_000)
        notRoutedPress(3_000)
        assertEquals(1, host.posted)
        val cancelledBefore = host.cancelled
        val rememberedBefore = host.remembered

        host.counts = false
        routedPress(4_000)
        assertEquals("the car's HUD service is routing presses again (after 3 not-routed presses, 3 s)", host.lines.last())
        assertTrue("no verdict line for it", host.lines.none { it.startsWith("next: routed") })
        assertEquals("the hint taken down", cancelledBefore + 1, host.cancelled)
        assertEquals("the flag set", rememberedBefore + 1, host.remembered)

        host.counts = true
        watch.endDrive()
        assertEquals("the counts left as they were", "since the adapter connected: 3 presses, 0 routed by the car's HUD service", host.lines.last())

        notRoutedPress(10_000)
        notRoutedPress(11_000)
        notRoutedPress(12_000)
        assertEquals("the episode ended, so a later one posts again", 2, host.posted)
    }

    @Test
    fun `a press that doesn't count sets the flag and takes a hint from before down only when the HUD service routed it`() {
        host.routedBefore = false
        host.counts = false
        notRoutedPress(1_000)
        assertEquals(0, host.remembered)
        assertEquals(0, host.cancelled)

        routedPress(2_000)
        assertEquals(1, host.remembered)
        assertTrue(host.routedBefore)
        assertEquals(1, host.cancelled)
        assertEquals(emptyList<String>(), host.lines)
        assertEquals(emptyList<String>(), host.warnings)
    }

    @Test
    fun `whether a press counts is read at its first half`() {
        // Uncounted at its key; the HUD service's skip for it, once counting, joins it rather than making a press.
        host.counts = false
        key(1_000)
        host.counts = true
        skip(1_100)
        at(2_000)
        assertEquals(emptyList<String>(), host.lines)
    }

    @Test
    fun `presses count only while streaming, with media focus and the music playing, and not in a call`() {
        assertTrue(WheelRoutingWatch.counts(streaming = true, holdsFocus = true, musicPlaying = true, inCall = false))
        assertFalse("not streaming", WheelRoutingWatch.counts(streaming = false, holdsFocus = true, musicPlaying = true, inCall = false))
        assertFalse("without media focus", WheelRoutingWatch.counts(streaming = true, holdsFocus = false, musicPlaying = true, inCall = false))
        assertFalse("the music not playing", WheelRoutingWatch.counts(streaming = true, holdsFocus = true, musicPlaying = false, inCall = false))
        assertFalse("in a call", WheelRoutingWatch.counts(streaming = true, holdsFocus = true, musicPlaying = true, inCall = true))
    }

    @Test
    fun `another source taking the press inside the window is noted on the line`() {
        key(1_000)
        at(1_200)
        watch.onOtherSource()
        at(2_000)
        assertTrue(host.lines.single(), host.lines.single().endsWith("; the car sent it to another source"))

        host.lines.clear()
        routedPress(3_000)
        watch.onOtherSource()
        at(5_000)
        assertEquals("after the window: not this press's", listOf("next: routed by the car's HUD service"), host.lines)
    }

    @Test
    fun `durations read in seconds, minutes and hours`() {
        assertEquals("0 s", WheelRoutingWatch.duration(0))
        assertEquals("59 s", WheelRoutingWatch.duration(59_999))
        assertEquals("1 min 5 s", WheelRoutingWatch.duration(65_000))
        assertEquals("1 h 0 min", WheelRoutingWatch.duration(3_600_000))
        assertEquals("2 h 3 min", WheelRoutingWatch.duration(7_380_000))
    }

    private class FakeHost : WheelRoutingWatch.Host {
        val lines = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        var counts = true
        var controllers = listOf("com.gm.rhmi", "android", "com.android.car.media", "android")
        var installed = true
        var routedBefore = true
        var result = HintResult.POSTED
        var remembered = 0
        var posted = 0
        var cancelled = 0

        override fun log(line: String) {
            lines += line
        }

        override fun warn(line: String) {
            warnings += line
        }

        override fun pressCounts() = counts

        override fun controllers() = controllers

        override fun hudServiceInstalled() = installed

        override fun routedBefore() = routedBefore

        override fun rememberRouted() {
            remembered++
            routedBefore = true
        }

        override fun postHint(): HintResult {
            posted++
            return result
        }

        override fun cancelHint() {
            cancelled++
        }
    }

    private companion object {
        const val WINDOW_MS = 500L
    }
}
