package com.carlink.av

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.carlink.logging.DriveLog
import com.carlink.logging.LogRedactor
import com.carlink.logging.LogTrail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

class StreamPerformanceTest {
    private var now = 0L
    private val lines = mutableListOf<String>()

    private fun begin() = StreamPerformance("USB bridge", { "codec=HEVC" }, { now }, lines::add)

    @Test fun bridgeSeparatesReadWaitFromDispatchAndDoesNotReportDirectUsbErrors() {
        val p = begin()
        val b = checkNotNull(p.bridge)
        b.delivered(0, 120_000_000)
        b.delivered(200_000_000, 440_000_000)
        b.delivered(440_000_000, 443_000_000)
        now = 500
        assertEquals(57L, b.ageMs(now))
        p.add(Metric.UNDERRUN)
        assertTrue("bridgeAgeMs=57 bridgeWaitMs=240 bridgeWaitEndedAgoMs=60" in lines.last())
        assertFalse("bridgeWaitMs" in b.context(5500))
        assertTrue("2 consecutive" in p.description())
        p.finish()
        val summary = lines.last()
        assertTrue("bridgeWaitAvgUs=121000" in summary)
        assertTrue("bridgeBetweenReadsMaxMs=80" in summary)
        assertTrue("bridgeWaitMaxMs=240" in summary)
        assertFalse("usbReadIssues" in summary)
        val direct = StreamPerformance("USB direct", { "" }, { now }, lines::add)
        direct.add(Metric.USB)
        direct.finish()
        assertTrue("usbReadIssues=1" in lines.last())
        assertFalse("bridgeReadsTotal" in lines.last())
    }

    @Test fun freshVideoPacketsWithoutPicturesDoNotImplyDecoderFailure() {
        val p = begin()
        p.tick(0, 5) { "" }
        now = 2000
        p.tick(0, 5) { "" }
        assertEquals(1, lines.size)
        repeat(3) {
            now += 1000
            p.add(Metric.PICTURE)
            p.tick(0, 5) { "" }
        }
        assertTrue("render quiet observed" in lines.last())
        now += 1000
        p.output(Metric.VIDEO)
        p.tick(0, 5) { "" }
        assertTrue("render quiet ended" in lines.last())
    }

    @Test fun combinedQuietIncludesCallContextAndRecoveryTime() {
        val p = begin()
        p.playbackContext = { "call" }
        p.tick(0, 0) { "" }
        now = 2000
        p.tick(1500, 1500) { "" }
        assertTrue("Call active · ongoing" in p.description())
        now = 3000
        p.tick(0, 0) { "" }
        assertTrue("Call active · 2500 ms" in p.description())
        assertTrue("playback=call" in lines.last())
    }

    @Test fun intervalsResetAndSummaryIncludesPartialWindow() {
        val p = begin()
        p.observe(Peak.VIDEO, 42)
        p.add(Metric.VIDEO, 600)
        now = 9999
        p.tick(0, 0) { "" }
        assertEquals(1, lines.size)
        now = 10000
        p.tick(0, 0) { "" }
        assertTrue(lines.last().contains("snapshot intervalMs=10000"))
        assertTrue(lines.last().contains("fps=60.0"))
        p.observe(Peak.VIDEO, 7)
        p.add(Metric.VIDEO, 300)
        now = 20000
        p.tick(0, 0) { "" }
        assertTrue(lines.last().contains("rendered=300"))
        assertTrue(lines.last().contains("videoProcessMaxMs=7"))
        p.add(Metric.VIDEO, 30)
        now = 21000
        p.finish()
        p.finish()
        p.add(Metric.DROP)
        assertEquals(1, lines.count { "summary" in it })
        val summary = lines.last()
        assertTrue(summary.contains("durationMs=21000"))
        assertTrue(summary.contains("activeMinFps=30.0"))
        assertTrue(summary.contains("activeAvgFps=44.3"))
        assertTrue(summary.contains("rendered=930"))
        assertTrue(summary.contains("videoProcessMaxMs=42"))
    }

    @Test fun failuresAreImmediateAndRateLimitedButAllAreCounted() {
        val p = begin()
        repeat(20) { p.add(Metric.UNDERRUN, 2) }
        assertEquals(1, lines.count { "event=underruns" in it })
        p.add(Metric.VIDEO_ERROR)
        assertTrue("event=videoErrors" in lines.last())
        now = 2000
        p.add(Metric.UNDERRUN)
        assertTrue("total=41" in lines.last())
        p.finish()
        assertTrue("underruns=41" in lines.last())
    }

    @Test fun decoderRecoveryRequiresMatchingOutput() {
        val p = begin()
        p.add(Metric.VIDEO_ERROR)
        now = 1000
        p.add(Metric.VIDEO_ERROR)
        p.output(Metric.AUDIO)
        assertEquals(2, lines.size)
        now = 1400
        p.output(Metric.VIDEO)
        p.output(Metric.VIDEO)
        assertTrue("event=videoRecoveries total=1 recoveryMs=1400" in lines.last())
        p.finish()
        assertTrue("videoErrors=2" in lines.last())
        assertTrue("videoRecoveries=1" in lines.last())
    }

    @Test fun quietRecoveryAndIdleAreDistinct() {
        val p = begin()
        p.tick(5, 5) { "" }
        now = 2000
        p.tick(1900, 1800) { "context" }
        assertTrue("AV quiet observed" in lines.last())
        now = 3100
        p.tick(0, 0) { "" }
        assertTrue("ended approxMs=2900" in lines.last())
        p.finish()
        assertTrue("longestQuietMs=2900" in lines.last())
        assertTrue("quietEpisodes=1" in lines.last())
        assertTrue("activeAvgFps=na" in lines.last())
        val next = begin()
        now += 10000
        next.tick(9000, -1) { "" }
        assertTrue("quietEpisodes=0" in lines.last())
        assertFalse("render quiet" in lines.last())
    }

    @Test fun newSessionsDoNotInheritArrivalTimes() {
        val p = begin()
        p.arrival(Peak.MUSIC_GAP, Metric.MUSIC_GAP, 0, 250)
        p.arrival(Peak.MUSIC_GAP, Metric.MUSIC_GAP, 249, 250)
        assertEquals(1, lines.size)
        p.arrival(Peak.MUSIC_GAP, Metric.MUSIC_GAP, 499, 250)
        assertTrue("gapMs=250" in lines.last())
        p.finish()
        val next = begin()
        next.arrival(Peak.MUSIC_GAP, Metric.MUSIC_GAP, 20000, 250)
        next.finish()
        assertTrue("musicGaps=0" in lines.last())
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32])
class PerformanceTrailTest {
    @Test
    fun driveWriterFlushesPerformanceLinesOnlyWhenEnabled() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val dir =
            java.nio.file.Files
                .createTempDirectory(app.cacheDir.toPath(), "perf")
                .toFile()
        // Exercise the real asynchronous writer in an isolated directory without a MediaStore provider.
        val context =
            object : ContextWrapper(app) {
                override fun getApplicationContext(): Context = this

                override fun getContentResolver(): ContentResolver = error("Downloads unavailable")

                override fun getExternalFilesDir(type: String?): File = dir
            }
        var now = 0L
        val p = StreamPerformance("USB direct", { "codec=H264" }, { now })
        DriveLog.start(context)
        try {
            p.add(Metric.UNDERRUN)
            now = 10000
            p.tick(10, 5) { "" }
            p.finish()
        } finally {
            DriveLog.stop()
        }
        val deadline = System.nanoTime() + 5_000_000_000L
        val logs = File(dir, "logs")
        while (System.nanoTime() < deadline) {
            val log =
                logs
                    .listFiles()
                    ?.singleOrNull()
                    ?.readText()
                    .orEmpty()
            if ("summary durationMs=10000" in log) {
                assertFalse("route=USB_direct start" in log)
                assertTrue("event=underruns" in log)
                assertTrue("snapshot intervalMs=10000" in log)
                return
            }
            Thread.sleep(20)
        }
        error("Drive writer never flushed the summary")
    }

    @Test fun saveLogsTrailContainsEventsSnapshotsAndSummaryWithoutSettings() {
        var now = 0L
        val p = StreamPerformance("USB bridge", { "codec=HEVC" }, { now })
        p.add(Metric.VIDEO_QUEUE)
        now = 10000
        p.tick(-1, -1) { "" }
        p.finish()
        val trail = LogRedactor.text(LogTrail.snapshot().toByteArray()).decodeToString()
        val perf = trail.lines().filter { "[PERF] session=" in it }.takeLast(4)
        assertEquals(4, perf.size)
        assertTrue("route=USB_bridge start" in perf[0])
        assertTrue("event=videoQueueDrops" in perf[1])
        assertTrue("snapshot intervalMs=10000" in perf[2])
        assertTrue("summary durationMs=10000" in perf[3])
    }
}
