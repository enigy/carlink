package com.carlink.av

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamTraceTest {
    @Test fun headWrapAndInvalidRead() {
        assertEquals(80L, queuedAudioMs(4800, 960, 4800, 48000))
        assertEquals(10L, queuedAudioMs(0x100000000L + 479, -1, 4800, 48000))
        assertNull(queuedAudioMs(1, 2, 4800, 48000))
        assertEquals(0L, queuedAudioMs(4800, 4800, 4800, 48000))
    }

    @Test fun earlyAudioRetainsOrderWhenStreamingStartsLater() {
        val trace = StreamTrace(100)
        val rows = mutableListOf<String>()
        val early = AudioStart()
        early.packet = 35
        early.write = 50
        early.play = 77
        trace.inherit(early)
        trace.packet(200, 500)
        trace.write(220, 70, true)
        trace.tick(1100, rows::add)
        assertTrue("firstPacketMs=-65 firstWriteMs=-50 firstPlayMs=-23" in rows.single())
    }

    @Test fun lateMusicStartupAndBatchAcrossHeartbeat() {
        val trace = StreamTrace(100)
        val rows = mutableListOf<String>()
        trace.tick(12100, rows::add)
        trace.packet(12150, 300)
        trace.packet(12152, 500)
        trace.write(12165, 0, false)
        trace.play(12200)
        trace.tick(12300, rows::add)
        trace.packet(12552, 600)
        trace.write(12560, 8, true)
        trace.write(12570, null, true)
        trace.tick(13100, rows::add)
        assertEquals(2, rows.size)
        assertTrue("firstPacketMs=12050 firstWriteMs=12065 firstPlayMs=12100" in rows.first())
        assertTrue("batchMaxPackets=2" in rows.last())
        assertTrue("arrivalMaxMs=400" in rows.last())
        assertTrue("queuedMinMs=8" in rows.last())
        assertTrue("invalidHeads=1" in rows.last())
        assertTrue("packetSamples=3" in trace.report(false))
        assertTrue("packetSamples=0" in trace.report(false))
        assertTrue("packetSamples=3" in trace.report(true))
    }

    @Test fun jitterExcludesIdleAndLatencyRejectsInvalidTimestamps() {
        val trace = StreamTrace(0)
        for (t in listOf(1L, 31L, 68L, 700L, 734L)) trace.frame(t, if (t == 1L) -1 else 9)
        trace.tick(1000) {}
        val summary = trace.report(true)
        assertTrue("jitterSamples=1 jitterMinMs=7" in summary)
        assertTrue("codecSamples=4 codecMinMs=9" in summary)
    }

    @Test fun framesStraddlingInputIdleDoNotDistortContinuousTiming() {
        val trace = StreamTrace(0)
        trace.picture(10)
        trace.picture(10010)
        trace.frame(10011, 10001)
        trace.frame(10022, 12)
        trace.picture(10210)
        trace.picture(10410)
        trace.frame(10412, 402)
        trace.tick(11000) {}
        val summary = trace.report(true)
        assertTrue("acrossGapSamples=1 acrossGapMinMs=10001" in summary)
        assertTrue("codecSamples=2 codecMinMs=12" in summary)
        assertTrue("codecMaxMs=402" in summary)
    }

    @Test fun videoDelayAndLowQueueShareTheSameIncidentSample() {
        val trace = StreamTrace(0)
        val rows = mutableListOf<String>()
        trace.write(10, 0, true)
        trace.videoDelay(150)
        trace.trigger(900)
        trace.tick(1000, rows::add)
        assertTrue("queuedMinMs=0" in rows.single())
        assertTrue("slowVideoMaxMs=150" in rows.single())
        assertTrue("slowVideoSamples=1" in trace.report(false))
        assertTrue("slowVideoSamples=0" in trace.report(false))
    }

    @Test fun rollingContextIncludesStartupAndRecovery() {
        for (metric in listOf(Metric.UNDERRUN, Metric.AUDIO_RECOVERY, Metric.VIDEO_RECOVERY)) {
            val rows = mutableListOf<String>()
            var now = 0L
            val p = StreamPerformance("USB direct", { "" }, { now }, rows::add)
            // Align the first packet with the heartbeat boundary for ten whole intervals.
            p.trace.packet(0, 100)
            for (i in 1..23) {
                if (i == 17) {
                    now = 16500
                    p.add(metric)
                }
                now = i * 1000L
                p.tick(1, 1) { "" }
            }
            assertEquals(10, rows.count { "trace=startup" in it })
            assertEquals(5, rows.count { "trace=before" in it })
            assertEquals(1, rows.count { "trace=incident" in it })
            assertEquals(5, rows.count { "trace=after" in it })
            assertTrue(rows.any { "trace=before eventMs=16500 atMs=12000" in it })
        }
    }
}
