package com.carlink.ledger

import com.carlink.ledger.ConnectRecord.SuspendBy
import com.carlink.ledger.ConnectTimer.Suspend
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.concurrent.atomic.AtomicBoolean

/**
 * A wake's sleep while the display was off, said only when a clock can tell (29 Nov: elapsedRealtime and uptime both stop
 * in this head unit's suspend, so their gap read "not suspended" on every wake). Made-up times; the wall clock is given
 * at each display off and on.
 */
class ConnectTimerSuspendTest {
    private val committed = mutableListOf<ConnectRecord>()

    private fun timer() =
        ConnectTimer(
            processStartMs = 1_000L,
            commit = { committed += it },
            wallClock = { WALL },
            processBegun = AtomicBoolean(true),
        )

    /** One display off and on, the clocks moving [elapsed], [uptime] and [wall] across it, and the wake's record. */
    private fun ConnectTimer.span(
        atMs: Long,
        elapsed: Long,
        uptime: Long,
        wall: Long,
    ): ConnectRecord {
        displayOff(atMs, atMs, WALL + atMs)
        val on = atMs + elapsed
        displayOn(on, atMs + uptime, WALL + atMs + wall)
        wake(on, adapterListed = true, nowMs = on)
        closing(on + 1_000L)
        return committed.last()
    }

    @Test
    fun `elapsedRealtime counting a sleep uptime didn't is a known sleep, and after one a span it counts none in is none`() {
        assertEquals(Suspend(SuspendBy.ELAPSED, 500_000L), ConnectTimer.suspend(600_000L, 100_000L, 600_000L, shown = null))
        assertEquals(Suspend(SuspendBy.ELAPSED, 0L), ConnectTimer.suspend(60_000L, 60_000L, 60_000L, shown = SuspendBy.ELAPSED))
        assertEquals("trusted even when the wall clock was set", Suspend(SuspendBy.ELAPSED, 0L), ConnectTimer.suspend(60_000L, 60_000L, 0L, SuspendBy.ELAPSED))
    }

    @Test
    fun `the wall clock running ahead of both counters is a known sleep, and after one it agreeing is none`() {
        assertEquals(Suspend(SuspendBy.WALL_CLOCK, 3_600_000L), ConnectTimer.suspend(60_000L, 60_000L, 3_660_000L, shown = null))
        assertEquals(Suspend(SuspendBy.WALL_CLOCK, 0L), ConnectTimer.suspend(60_000L, 60_000L, 60_500L, shown = SuspendBy.WALL_CLOCK))
        assertEquals(
            "drift over a long span is no sleep: 1% of ten hours",
            Suspend(SuspendBy.WALL_CLOCK, 0L),
            ConnectTimer.suspend(36_000_000L, 36_000_000L, 36_300_000L, shown = SuspendBy.WALL_CLOCK),
        )
    }

    @Test
    fun `with no clock shown to see a sleep, or the wall clock set back, it can't be told`() {
        assertEquals("three clocks agreeing say nothing yet", Suspend(SuspendBy.UNKNOWN, null), ConnectTimer.suspend(60_000L, 60_000L, 60_000L, shown = null))
        assertEquals(Suspend(SuspendBy.UNKNOWN, null), ConnectTimer.suspend(60_000L, 60_000L, 0L, shown = SuspendBy.WALL_CLOCK))
        assertEquals(Suspend(SuspendBy.UNKNOWN, null), ConnectTimer.suspend(60_000L, 60_000L, 61_500L, shown = null))
    }

    @Test
    fun `a head unit like the truck's - the counters stop, the wall clock runs - shows its first sleep, then no sleep as none`() {
        val t = timer()
        val night = t.span(atMs = 100_000L, elapsed = 30_000L, uptime = 30_000L, wall = 30_000L + 8 * 3_600_000L)
        assertEquals(SuspendBy.WALL_CLOCK, night.suspendBy)
        assertEquals(8 * 3_600_000L, night.suspendedMs)
        val stop = t.span(atMs = 500_000L, elapsed = 120_000L, uptime = 120_000L, wall = 120_000L)
        assertEquals(SuspendBy.WALL_CLOCK, stop.suspendBy)
        assertEquals(0L, stop.suspendedMs)
    }

    @Test
    fun `a head unit whose clocks all stop in a suspend never claims none`() {
        val t = timer()
        repeat(3) { i ->
            val r = t.span(atMs = 100_000L + i * 300_000L, elapsed = 60_000L, uptime = 60_000L, wall = 60_000L)
            assertEquals(SuspendBy.UNKNOWN, r.suspendBy)
            assertEquals(null, r.suspendedMs)
        }
    }

    @Test
    fun `a head unit whose elapsedRealtime counts its sleep reads as it always did, once it has shown one`() {
        val t = timer()
        val slept = t.span(atMs = 100_000L, elapsed = 600_000L, uptime = 100_000L, wall = 600_000L)
        assertEquals(SuspendBy.ELAPSED, slept.suspendBy)
        assertEquals(500_000L, slept.suspendedMs)
        val awake = t.span(atMs = 900_000L, elapsed = 60_000L, uptime = 60_000L, wall = 60_000L)
        assertEquals(SuspendBy.ELAPSED, awake.suspendBy)
        assertEquals(0L, awake.suspendedMs)
    }

    private companion object {
        const val WALL = 1_795_330_000_000L
    }
}
