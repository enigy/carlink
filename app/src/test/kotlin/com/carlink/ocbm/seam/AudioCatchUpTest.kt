package com.carlink.ocbm.seam

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

/**
 * The skip-to-live after a Wi-Fi link stall, on simulated streams and a fake clock: the phone makes each stream's packets at
 * real time (an RTP stamp per packet), one FIFO link delays them (a base delay and jitter), and a stall holds everything
 * back, then delivers the queue in a burst, as the adapter's one audio queue does.
 *
 * A packet's delay is its arrival minus when the phone made it. Before a stall a player that plays every packet in time
 * sits at least at the stream's worst ordinary delay; "added latency" after it is how much later than that the packets it
 * plays then come. The goal: no more than [TARGET_MS].
 */
class AudioCatchUpTest {
    /** One stream as the phone makes it: a packet each [samples] samples at [rate] Hz, made from [startMs] to [endMs]. */
    private data class Phone(
        val scid: Long,
        val name: String,
        val rate: Int,
        val samples: Int,
        val startMs: Long,
        val endMs: Long,
        val firstTs: Int = 0x1234_0000,
        /** When the phone sends a packet it made at a time: as made, or (media) ahead of real time in bursts. */
        val sendAt: (Double) -> Double = { it },
        /** No packets made in it; after it the stamp runs on with real time ([clockRunsInPause]) or carries on. */
        val pause: LongRange? = null,
        val clockRunsInPause: Boolean = true,
    ) {
        val packetMs: Double get() = samples * 1000.0 / rate
    }

    /** The link: [delayMs] plus up to [jitterMs] for each packet; after a stall's end no faster than a packet each [drainMs]. */
    private data class Link(
        val delayMs: Double = 30.0,
        val jitterMs: Double = 30.0,
        val drainMs: Double = 0.5,
    )

    private class Packet(
        val phone: Phone,
        val ts: Int,
        val madeMs: Double,
        val sentMs: Double,
    ) {
        var atMs = 0L
        var kept = true
        val delayMs: Long get() = atMs - madeMs.toLong()
    }

    private class Result(
        val packets: List<Packet>,
        val lines: List<String>,
        val stalls: List<LongRange>,
    ) {
        fun of(phone: Phone) = packets.filter { it.phone === phone }

        /** The phone's packets that reached Carlink before [stall] began. */
        fun ordinary(
            phone: Phone,
            stall: LongRange = stalls.first(),
        ) = of(phone).filter { it.atMs < stall.first }

        fun after(
            phone: Phone,
            stall: LongRange = stalls.first(),
        ) = of(phone).filter { it.atMs >= stall.last }

        fun skipped(phone: Phone) = of(phone).count { !it.kept }
    }

    private fun made(p: Phone): List<Packet> {
        val out = ArrayList<Packet>()
        var i = 0
        var n = 0
        while (p.startMs + i * p.packetMs < p.endMs) {
            val madeMs = p.startMs + i * p.packetMs
            val step = if (p.clockRunsInPause) i else n
            i++
            if (p.pause != null && madeMs.toLong() in p.pause) continue
            n++
            out.add(Packet(p, p.firstTs + step * p.samples, madeMs, p.sendAt(madeMs)))
        }
        return out
    }

    /**
     * Run [phones] through one FIFO [link] with [stalls] (link time, ms: nothing gets through, then the queue in a burst), into
     * an [AudioCatchUp] told of each stall when its first packet after the silence arrives, as the Wi-Fi transport tells the
     * seam; [rateAs] is the clock rate the catch-up is given for a stream's stamps.
     */
    private fun run(
        phones: List<Phone>,
        stalls: List<LongRange> = emptyList(),
        link: Link = Link(),
        rateAs: (Phone) -> Int = { it.rate },
    ): Result {
        val rnd = Random(7)
        val packets = phones.flatMap { made(it) }.sortedBy { it.sentMs }
        var last = Double.NEGATIVE_INFINITY
        for (p in packets) {
            // FIFO; from the first stall's end on, the link goes no faster than a packet each drainMs.
            val spacing = if (stalls.any { last >= it.last }) link.drainMs else 0.01
            var at = maxOf(p.sentMs + link.delayMs + rnd.nextDouble() * link.jitterMs, last + spacing)
            stalls.firstOrNull { at.toLong() in it }?.let { at = maxOf(at, it.last.toDouble()) }
            p.atMs = at.toLong()
            last = at
        }
        val lines = ArrayList<String>()
        val c = AudioCatchUp { lines.add(it) }
        var prevAt: Long? = null
        for (p in packets) {
            val before = prevAt
            val stall = stalls.firstOrNull { p.atMs >= it.last && (before == null || before < it.first) }
            if (stall != null) c.stall(p.atMs - (before ?: stall.first), p.atMs)
            p.kept = c.admit(p.phone.scid, p.ts, rateAs(p.phone), p.atMs, p.phone.name)
            prevAt = p.atMs
        }
        return Result(packets, lines, stalls)
    }

    /**
     * What the stream plays after [stall] (until the next one) comes no more than [TARGET_MS] later than its worst ordinary
     * packet before the first stall.
     */
    private fun assertLiveAfter(
        r: Result,
        phone: Phone,
        stall: LongRange = r.stalls.first(),
    ) {
        val ordinary = r.ordinary(phone).maxOf { it.delayMs }
        val next = r.stalls.firstOrNull { it.first > stall.last }?.first ?: Long.MAX_VALUE
        val kept = r.after(phone, stall).filter { it.kept && it.atMs < next }
        assertTrue("${phone.name} plays on after the stall", kept.isNotEmpty())
        val added = kept.maxOf { it.delayMs } - ordinary
        assertTrue("${phone.name} plays on $added ms later than before the stall", added <= TARGET_MS)
    }

    private fun media(
        scid: Long = 7,
        endMs: Long = 24_000,
        firstTs: Int = 0x1234_0000,
        sendAt: (Double) -> Double = { it },
    ) = Phone(scid, "media", 48_000, 1024, 0, endMs, firstTs, sendAt)

    private fun voice(
        scid: Long = 3,
        name: String = "call",
        startMs: Long = 0,
        endMs: Long = 24_000,
    ) = Phone(scid, name, 16_000, 480, startMs, endMs)

    // ---- a stall, then its burst -------------------------------------------------------------------------------------

    @Test
    fun `a 4600 ms stall then its burst - the stale audio is skipped and the music plays on within the target of live`() {
        val m = media()
        val r = run(listOf(m), stalls = listOf(12_000L..16_600L))
        assertTrue("nothing before the stall is skipped", r.ordinary(m).all { it.kept })
        // About the stall's 4.6 s of audio (21.3 ms a packet), less the bound's worth kept.
        assertTrue("skipped ${r.skipped(m)}", r.skipped(m) in 190..225)
        assertLiveAfter(r, m)
        assertTrue("everything after the catch-up plays", r.after(m).dropWhile { !it.kept }.all { it.kept })
        val line = r.lines.single()
        assertTrue(line, line.startsWith("audio catch-up: media (scid 7) was "))
        val shape =
            Regex(
                "^audio catch-up: media \\(scid 7\\) was (\\d+) ms behind live after a (\\d+) ms link stall — " +
                    "skipped (\\d+) packets, (\\d+) ms of audio; plays on (\\d+) ms behind$",
            )
        val n =
            shape
                .find(line)!!
                .groupValues
                .drop(1)
                .map { it.toLong() }
        assertTrue(line, n[0] in 4_500..4_800 && n[1] in 4_600..4_700 && n[2] == r.skipped(m).toLong())
        assertTrue(line, n[3] in 4_000..4_800 && n[4] <= AudioCatchUp.BOUND_MIN_MS)
    }

    @Test
    fun `stalls of 6 and 8 s, as long as the adapter's TCP backing off makes them, are caught up the same`() {
        for (stallMs in listOf(6_000L, 8_000L)) {
            val m = media()
            val r = run(listOf(m), stalls = listOf(10_000L..10_000L + stallMs))
            assertLiveAfter(r, m)
            val expected = (stallMs / 21.33).toInt()
            assertTrue("$stallMs ms: skipped ${r.skipped(m)}, about $expected", r.skipped(m) in expected - 15..expected + 10)
            assertEquals(1, r.lines.size)
        }
    }

    @Test
    fun `a call, Siri and nav after a stall lose the stall and no more, and are live after it`() {
        val call = voice()
        val siri = voice(scid = 5, name = "siri")
        val nav = Phone(6, "nav", 48_000, 480, 0, 24_000)
        val r = run(listOf(call, siri, nav), stalls = listOf(12_000L..16_600L))
        for (p in listOf(call, siri, nav)) {
            assertTrue(r.ordinary(p).all { it.kept })
            assertLiveAfter(r, p)
            // What it skipped the phone made in the stall (or just before, still on the way) and in the burst after it.
            val skipped = r.of(p).filter { !it.kept }
            assertTrue(p.name, skipped.isNotEmpty() && skipped.all { it.madeMs >= 12_000 - 100 })
        }
        assertEquals(3, r.lines.size)
    }

    @Test
    fun `the phone's own media bursts ahead of real time - a stall's catch-up keeps the cushion they need`() {
        val m = media(sendAt = ::phoneMediaBursts)
        val r = run(listOf(m), stalls = listOf(12_000L..16_600L))
        assertTrue(r.ordinary(m).all { it.kept })
        assertLiveAfter(r, m)
        assertTrue("skipped ${r.skipped(m)}", r.skipped(m) in 180..225)
        // The packets kept after the catch-up come no later than the ordinary ones did: none would find the player dry.
        val ordinary = r.ordinary(m).maxOf { it.delayMs }
        assertTrue(r.after(m).filter { it.kept }.all { it.delayMs <= ordinary + AudioCatchUp.MARGIN_MS + 30 })
    }

    // ---- what must never skip ----------------------------------------------------------------------------------------

    @Test
    fun `ordinary jitter skips nothing, with or without the phone's media bursts, and spikes of a quarter second neither`() {
        val r = run(listOf(media(scid = 1), voice(), media(sendAt = ::phoneMediaBursts)), link = Link(delayMs = 20.0, jitterMs = 60.0))
        assertTrue(r.packets.all { it.kept })
        assertTrue(r.lines.isEmpty())
        val spiky = Random(3)
        val c = AudioCatchUp()
        var at = 0L
        for (i in 0 until 3_000) {
            at = maxOf(at, i * 20L + 30 + (if (spiky.nextInt(50) == 0) 250 else spiky.nextInt(40)))
            assertTrue(c.admit(1, i * 960, 48_000, at, "media"))
        }
        assertEquals(0L, c.skippedPackets)
    }

    @Test
    fun `a stream's start, a pause and its resume, and a stream switch never skip`() {
        val started = media(endMs = 9_000, sendAt = ::phoneMediaBursts)
        val runs = Phone(8, "media", 48_000, 1024, 0, 20_000, pause = 6_000L..11_000L, clockRunsInPause = true)
        val frozen = Phone(9, "media", 48_000, 1024, 0, 20_000, pause = 6_000L..11_000L, clockRunsInPause = false)
        // The switch: another stream, another stamp and rate, as the phone's next SETUP makes it.
        val next = Phone(10, "media", 44_100, 1024, 9_000, 20_000, firstTs = -0x5555_0000)
        val r = run(listOf(started, runs, frozen, next))
        assertTrue(r.packets.all { it.kept })
        assertTrue(r.lines.isEmpty())
    }

    @Test
    fun `after a pause whose stamp stood still, a stall is judged by what came since, not before`() {
        val frozen = Phone(9, "media", 48_000, 1024, 0, 24_000, pause = 4_000L..9_000L, clockRunsInPause = false)
        val r = run(listOf(frozen), stalls = listOf(14_000L..18_600L))
        assertLiveAfter(r, frozen)
        // It skipped the stall's audio, not the 5 s by which its stamp lags the clock since the pause.
        assertTrue("skipped ${r.skipped(frozen)}", r.skipped(frozen) in 190..225)
    }

    @Test
    fun `a stall when nothing was playing - a stream set up after it plays all it gets`() {
        val late = voice(startMs = 13_000)
        val r = run(listOf(late), stalls = listOf(10_000L..14_600L))
        assertTrue(r.packets.all { it.kept })
        assertTrue(r.lines.isEmpty())
    }

    @Test
    fun `a stamp clock that does not keep pace with arrivals is no baseline - nothing is skipped`() {
        // Stamps on a 16 kHz clock read as 48 kHz: media time runs at a third of real time.
        val m = Phone(7, "media", 16_000, 1024, 0, 24_000)
        val r = run(listOf(m), stalls = listOf(12_000L..16_600L), rateAs = { 48_000 })
        assertTrue(r.packets.all { it.kept })
        assertTrue(r.lines.isEmpty())
    }

    // ---- streams without their own history, and stalls in a row -------------------------------------------------------

    @Test
    fun `a stream the phone sets up during the stall is judged by the streams beside it`() {
        val m = media()
        val siri = voice(scid = 11, name = "siri", startMs = 13_500)
        val r = run(listOf(m, siri), stalls = listOf(12_000L..16_600L))
        assertLiveAfter(r, m)
        val stale = r.of(siri).filter { it.delayMs > 300 }
        assertTrue("its stale packets are skipped", stale.isNotEmpty() && stale.all { !it.kept })
        val kept = r.of(siri).filter { it.kept }
        assertTrue(kept.isNotEmpty() && kept.all { it.delayMs - 60 <= TARGET_MS })
        assertTrue(r.lines.toString(), r.lines.any { it.startsWith("audio catch-up: siri (scid 11) was ") && "(judged by the streams beside it)" in it })
    }

    @Test
    fun `a second stall soon after the first is caught up as well`() {
        val m = media(endMs = 30_000)
        val call = voice(endMs = 30_000)
        // The second starts 1.4 s after the first ended, its window still open; the third after the second's closed.
        val stalls = listOf(10_000L..14_600L, 16_000L..20_600L, 24_000L..26_000L)
        val r = run(listOf(m, call), stalls = stalls)
        for (s in stalls) {
            assertLiveAfter(r, m, s)
            assertLiveAfter(r, call, s)
        }
        assertEquals(r.lines.joinToString("\n"), 6, r.lines.size)
    }

    @Test
    fun `the RTP stamp wrapping round inside the stall changes nothing`() {
        // 48 kHz from 0xFFF8_0000: the 32-bit stamp wraps about 10.9 s in, inside the stall.
        val m = media(firstTs = 0xFFF8_0000.toInt())
        val r = run(listOf(m), stalls = listOf(9_000L..13_600L))
        assertLiveAfter(r, m)
        assertTrue("skipped ${r.skipped(m)}", r.skipped(m) in 190..225)
    }

    @Test
    fun `a link that drains slower than the stall left - the catch-up gives up when its window closes, and says so`() {
        val m = media()
        // After the stall the queue drains at 30 ms a packet, slower than the 21.3 ms the phone makes: never back to live.
        val r = run(listOf(m), stalls = listOf(12_000L..16_600L), link = Link(drainMs = 30.0))
        val inWindow = r.after(m).filter { it.atMs <= 16_600 + AudioCatchUp.WINDOW_MS }
        val past = r.after(m).filter { it.atMs > 16_600 + AudioCatchUp.WINDOW_MS + 10 }
        assertTrue(inWindow.isNotEmpty() && inWindow.all { !it.kept })
        assertTrue("past its window everything plays", past.isNotEmpty() && past.all { it.kept })
        val line = r.lines.single()
        assertTrue(line, line.endsWith("; no live packet came within ${AudioCatchUp.WINDOW_MS} ms, so it plays on as it comes"))
        assertFalse(line, "plays on 0 ms" in line)
    }

    private companion object {
        /** The goal: no more than this later than before the stall, once it is over. */
        const val TARGET_MS = 300L

        /**
         * The phone's media stream (MainHighAudio) goes out ahead of real time in bursts: about 950 ms of audio in 750 ms,
         * then a 200 ms pause (the macOS host's measure, AudioPlayer.swift). A packet made at [madeMs] goes out at this time.
         */
        fun phoneMediaBursts(madeMs: Double): Double {
            val cycle = Math.floor(madeMs / 950.0) * 950.0
            return cycle + (madeMs - cycle) * 750.0 / 950.0 - 750.0
        }
    }
}
