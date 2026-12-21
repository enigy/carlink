package com.carlink.av

import com.carlink.logging.Logger
import com.carlink.ocbm.ProjectionMonitor
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

/** One STREAMING interval. Producers update counters, never read the settings UI or write files. */
internal class StreamPerformance(
    route: String,
    private val format: () -> String,
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    private val emit: (String) -> Unit = { Logger.i(it, Logger.Tags.PERF) },
) {
    private companion object {
        val ids = AtomicLong()
    }

    val bridge = if (route == "USB bridge") BridgeDelivery() else null
    private val direct = route == "USB direct"
    var playbackContext: () -> String = { "unknown" }
    private var lastQuiet = "No gaps detected"
    private var quietReason = ""
    private val start = clock()
    val audio = AudioDiagnostics()
    val navAudio = AudioDiagnostics()
    val siriAudio = AudioDiagnostics()
    val trace = StreamTrace(start)
    private val prefix = "session=${ids.incrementAndGet()} route=${route.replace(' ', '_')}"
    private val monitor = ProjectionMonitor()
    private val rates = RenderRates(start)
    private val peaks = Peak.entries.map { PeakValue() }
    private val counts = Metric.entries.map { AtomicLong() }
    private val failures = Metric.entries.map { AtomicLong(-1L) }
    private val lastEvent = Metric.entries.map { AtomicLong(Long.MIN_VALUE) }
    private val arrivals = LongArray(Peak.entries.size) { -1L }

    // Only the single transport reader records arrivals. The first packet has no prior gap.
    fun arrival(
        peak: Peak,
        metric: Metric,
        nowMs: Long,
        threshold: Long,
    ) {
        val index = peak.ordinal
        val prior = arrivals[index]
        arrivals[index] = nowMs
        if (prior < 0) return
        val gap = nowMs - prior
        observe(peak, gap)
        if (gap >= threshold) add(metric, detail = "gapMs=$gap")
    }

    fun musicTiming(detail: String) {
        if (!closed) emit("$prefix $detail")
    }

    private var previous = LongArray(counts.size)
    private var priorPictures = 0L
    private var lastReport = start
    private var totalQuiet = 0L
    private var longestQuiet = 0L
    private var quietSince: Long? = null

    @Volatile private var closed = false

    init {
        emit("$prefix start ${format()}")
    }

    /** Only named, numeric observations cross into the persistent log. Bursts keep their full counts. */
    fun add(
        metric: Metric,
        amount: Long = 1,
        detail: String = "",
    ) {
        if (closed) return
        val index = metric.ordinal
        val total = counts[index].addAndGet(amount)
        if (!metric.event) return
        val now = clock()
        if (metric == Metric.VIDEO_ERROR || metric == Metric.AUDIO_ERROR) failures[index].compareAndSet(-1L, now)
        when (metric) {
            Metric.UNDERRUN, Metric.VIDEO_RECOVERY, Metric.AUDIO_RECOVERY -> trace.trigger(now)
            else -> Unit
        }
        val stamp = lastEvent[index]
        val prior = stamp.get()
        if (prior != Long.MIN_VALUE && now - prior < 2000) return
        if (!stamp.compareAndSet(prior, now)) return
        val timing =
            when (metric) {
                Metric.UNDERRUN, Metric.VIDEO_ERROR, Metric.AUDIO_ERROR -> bridge?.context(now).orEmpty()
                else -> ""
            }
        emit("$prefix event=${metric.key} total=$total $detail $timing".trimEnd())
    }

    /** A codec rebuild by itself does not prove a frame reached the output. */
    fun output(metric: Metric) {
        add(metric)
        val error = if (metric == Metric.VIDEO) Metric.VIDEO_ERROR else Metric.AUDIO_ERROR
        val pending = failures[error.ordinal]
        val since = pending.get()
        if (since < 0 || !pending.compareAndSet(since, -1L)) return
        val recovered = if (metric == Metric.VIDEO) Metric.VIDEO_RECOVERY else Metric.AUDIO_RECOVERY
        add(recovered, detail = "recoveryMs=${clock() - since}")
    }

    fun observe(
        peak: Peak,
        ms: Long,
    ) {
        peaks[peak.ordinal].record(ms)
    }

    /** The heartbeat already samples once a second. No timer or thread per session. */
    @Synchronized
    fun tick(
        videoAge: Long,
        musicAge: Long,
        context: () -> String,
    ) {
        if (closed) return
        val now = clock()
        trace.tick(now) { emit("$prefix $it") }
        val frames = counts[Metric.VIDEO.ordinal].get()
        rates.sample(now, frames)
        // A fresh transport packet on the video lane need not carry a new picture.
        val inputs = counts[Metric.PICTURE.ordinal].get()
        val renderSample = if (inputs > priorPictures) frames else -1L
        priorPictures = inputs
        val event = monitor.sample(now, this, videoAge, musicAge, renderSample)
        if (event != null) {
            if (monitor.since >= 0L) {
                counts[Metric.QUIET.ordinal].incrementAndGet()
                quietSince = maxOf(start, monitor.since)
                quietReason = describeQuiet(event, playbackContext(), bridge?.ageMs(now))
            } else {
                val elapsed = now - (quietSince ?: now)
                lastQuiet = "$quietReason · $elapsed ms"
                totalQuiet += elapsed
                longestQuiet = maxOf(longestQuiet, elapsed)
                quietSince = null
            }
            val detail = "reason=${quietReason.replace(' ', '_')} playback=${playbackContext()} ${bridge?.context(now).orEmpty()}"
            emit("$prefix $event videoAgeMs=$videoAge musicAgeMs=$musicAge rendered=$frames pictureInputs=$inputs $detail ${context()}")
        }
        if (now - lastReport >= 10_000) report(now, false)
    }

    private fun describeQuiet(
        event: String,
        playback: String,
        bridgeAge: Long?,
    ): String =
        when {
            playback == "call" -> "Call active"
            playback == "background" -> "App in background"
            event.startsWith("render") -> "Video arriving without output"
            playback == "paused" -> "Playback paused"
            bridgeAge != null && bridgeAge >= 750 -> "Audio and video quiet, bridge idle"
            else -> "Audio and video quiet"
        }

    @Synchronized
    fun description(): String {
        val now = clock()
        val quiet = quietSince?.let { "$quietReason · ongoing ${now - it} ms" } ?: lastQuiet

        fun total(metric: Metric) = counts[metric.ordinal].get()
        return "${(now - start) / 1000} s · ${total(Metric.DROP)} video drops · ${total(Metric.UNDERRUN)} underruns" +
            "\n${total(Metric.QUIET)} quiet periods · $quiet" +
            (bridge?.let { "\n${it.description()}" } ?: "")
    }

    @Synchronized
    fun finish() {
        if (closed) return
        closed = true
        val now = clock()
        rates.sample(now, counts[Metric.VIDEO.ordinal].get())
        trace.tick(now) { emit("$prefix $it") }
        report(now, true)
    }

    private fun report(
        now: Long,
        summary: Boolean,
    ) {
        val values = LongArray(counts.size) { counts[it].get() }
        val duration = now - if (summary) start else lastReport
        val rendered = values[Metric.VIDEO.ordinal] - if (summary) 0 else previous[Metric.VIDEO.ordinal]
        val fps = if (duration > 0) decimal(rendered * 1000.0 / duration) else "na"
        val pictures = values[Metric.PICTURE.ordinal] - if (summary) 0 else previous[Metric.PICTURE.ordinal]
        val inputFps = if (duration > 0) decimal(pictures * 1000.0 / duration) else "na"
        val kind = if (summary) "summary durationMs" else "snapshot intervalMs"
        val totals = Metric.entries.filter { direct || it != Metric.USB }.joinToString(" ") { "${it.key}=${values[it.ordinal] - if (summary) 0 else previous[it.ordinal]}" }
        val maxima = Peak.entries.joinToString(" ") { "${it.key}MaxMs=${peaks[it.ordinal].read(summary)}" }
        val ongoing = quietSince?.let { now - it } ?: 0L
        navAudio.packetReport()?.let { emit("$prefix voiceRtp=nav $it") }
        siriAudio.packetReport()?.let { emit("$prefix voiceRtp=siri $it") }
        audio.report()?.let { emit("$prefix audioTotals $it") }
        emit(
            "$prefix $kind=$duration ${format()} fps=$fps inputFps=$inputFps ${rates.text()} $totals $maxima longestQuietMs=${maxOf(
                ongoing,
                longestQuiet,
            )} ongoingQuietMs=$ongoing totalQuietMs=${totalQuiet + ongoing} ${bridge?.report().orEmpty()} ${trace.report(summary)}",
        )
        previous = values
        lastReport = now
    }
}

internal enum class Metric(
    val key: String,
    val event: Boolean = true,
) {
    VIDEO("rendered", false),
    PICTURE("pictureInputs", false),
    AUDIO("audioDecoded", false),
    QUIET("quietEpisodes", false),
    DROP("videoDrops"),
    VIDEO_ERROR("videoErrors"),
    AUDIO_ERROR("audioErrors"),
    VIDEO_RECOVERY("videoRecoveries"),
    AUDIO_RECOVERY("audioRecoveries"),
    UNDERRUN("underruns"),
    KEYFRAME("keyframeRequests"),
    SEQUENCE("sequenceGaps"),
    WAIT_KEYFRAME("waitingForKeyframeDrops"),
    VIDEO_QUEUE("videoQueueDrops"),
    MUSIC_QUEUE("musicQueueDrops"),
    RECEIVE("receiveDelays"),
    USB("usbReadIssues"),
    DISPATCH("slowDispatches"),
    MUSIC_GAP("musicGaps"),
    VIDEO_GAP("videoGaps"),
    TRAFFIC_GAP("trafficGaps"),
}

internal enum class Peak(
    val key: String,
) {
    VIDEO("videoProcess"),
    MUSIC("musicProcess"),
    TRAFFIC("transportGap"),
    MUSIC_GAP("musicGap"),
    VIDEO_GAP("videoGap"),
    RECEIVE("receiveIdle"),
}

private class PeakValue {
    private val window = AtomicLong()
    private var maximum = 0L

    fun record(ms: Long) {
        var prior = window.get()
        while (ms > prior && !window.compareAndSet(prior, ms)) prior = window.get()
    }

    fun read(summary: Boolean): Long {
        val current = window.getAndSet(0)
        maximum = maxOf(maximum, current)
        return if (summary) maximum else current
    }
}

private fun decimal(value: Double) = String.format(Locale.ROOT, "%.1f", value)

/** Weighted over complete heartbeat intervals with rendered output. Silence is reported separately. */
private class RenderRates(
    private var last: Long,
) {
    private var prior = 0L
    private var activeMs = 0L
    private var rendered = 0L
    private var minimum = Double.MAX_VALUE

    fun sample(
        now: Long,
        total: Long,
    ) {
        val elapsed = now - last
        if (elapsed < 750) return
        val delta = total - prior
        if (delta > 0) {
            activeMs += elapsed
            rendered += delta
            minimum = minOf(minimum, 1000.0 * delta / elapsed)
        }
        last = now
        prior = total
    }

    fun text(): String =
        if (activeMs == 0L) {
            "activeAvgFps=na activeMinFps=na"
        } else {
            "activeAvgFps=${decimal(1000.0 * rendered / activeMs)} activeMinFps=${decimal(minimum)}"
        }
}
