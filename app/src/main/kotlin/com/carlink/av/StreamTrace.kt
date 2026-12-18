package com.carlink.av

import kotlin.math.abs

/** Unsigned 32-bit playback head. Reject stale/reset positions instead of reporting a huge queue. */
internal fun queuedAudioMs(
    writtenFrames: Long,
    head: Int,
    capacity: Int,
    rate: Int,
): Long? {
    val frames = (writtenFrames - head.toLong()) and 0xffff_ffffL
    return if (frames <= capacity && rate > 0) frames * 1000 / rate else null
}

private class Samples {
    var count = 0L
    var total = 0L
    var low = Long.MAX_VALUE
    var high = 0L

    fun add(n: Long) {
        count++
        total += n
        low = minOf(low, n)
        high = maxOf(high, n)
    }

    fun merge(other: Samples) {
        total += other.total
        count += other.count
        low = minOf(low, other.low)
        high = maxOf(high, other.high)
    }

    fun report(
        key: String,
        unit: String = "Ms",
    ): String =
        if (count == 0L) {
            "${key}Samples=0"
        } else {
            "${key}Samples=$count ${key}Min$unit=$low ${key}Avg$unit=${total / count} ${key}Max$unit=$high"
        }
}

private class Slice {
    val queued = Samples()
    val packets = Samples()
    val spacing = Samples()
    val batches = Samples()
    val latency = Samples()
    val acrossGap = Samples()
    val jitter = Samples()
    val videoDispatch = Samples()
    var pictures = 0
    var rendered = 0
    var invalidHeads = 0

    fun merge(other: Slice) {
        queued.merge(other.queued)
        packets.merge(other.packets)
        spacing.merge(other.spacing)
        batches.merge(other.batches)
        latency.merge(other.latency)
        acrossGap.merge(other.acrossGap)
        jitter.merge(other.jitter)
        videoDispatch.merge(other.videoDispatch)
        invalidHeads += other.invalidHeads
        pictures += other.pictures
        rendered += other.rendered
    }

    fun report() =
        "${queued.report("queued")} invalidHeads=$invalidHeads ${packets.report("packet","Bytes")} " +
            "${spacing.report("arrival")} ${batches.report("batch","Packets")} pictures=$pictures frames=$rendered " +
            "${latency.report("codec")} ${acrossGap.report("acrossGap")} ${jitter.report("jitter")} ${videoDispatch.report("slowVideo")}"
}

/** The music lane can already be running before STREAMING. Retain only its first timestamps. */
internal class AudioStart {
    @Volatile var packet = -1L

    @Volatile var write = -1L

    @Volatile var play = -1L
}

private fun time(value: Long) = if (value == Long.MIN_VALUE) "na" else value.toString()

/** One session. Only numeric timing and counts are kept, never payloads. The heartbeat formats the log. */
internal class StreamTrace(
    private val start: Long,
) {
    private var slice = Slice()
    private var interval = Slice()
    private val lifetime = Slice()

    fun report(summary: Boolean): String {
        if (summary) return lifetime.report()
        return interval.report().also { interval = Slice() }
    }

    private var lastPacket = -1L
    private var batch = 0L
    private var firstPacket = Long.MIN_VALUE
    private var firstWrite = Long.MIN_VALUE
    private var firstPlay = Long.MIN_VALUE
    private var lastPicture = -1L
    private var resumedAt = -1L
    private var lastFrame = -1L
    private var lastInterval = -1L
    private var since = start
    private var incident = -1L
    private var through = -1L
    private val history = ArrayDeque<Pair<Long, String>>()
    private var active = false

    @Synchronized fun inherit(early: AudioStart) {
        if (early.packet >= 0) firstPacket = early.packet - start
        if (early.write >= 0) firstWrite = early.write - start
        if (early.play >= 0) firstPlay = early.play - start
    }

    @Synchronized fun packet(
        now: Long,
        bytes: Int,
    ) {
        if (firstPacket == Long.MIN_VALUE) firstPacket = now - start
        if (lastPacket >= 0) {
            val gap = now - lastPacket
            slice.spacing.add(gap)
            // Adjacent packets less than 20 ms apart form one delivery batch, even across ticks.
            if (gap >= 20) {
                slice.batches.add(batch)
                batch = 0
            }
        }
        batch++
        slice.packets.add(bytes.toLong())
        lastPacket = now
    }

    @Synchronized fun write(
        now: Long,
        queued: Long?,
        playing: Boolean,
    ) {
        if (firstWrite == Long.MIN_VALUE) firstWrite = now - start
        if (playing) {
            if (queued == null) slice.invalidHeads++ else slice.queued.add(queued)
        }
    }

    @Synchronized fun play(now: Long) {
        if (firstPlay == Long.MIN_VALUE) firstPlay = now - start
    }

    @Synchronized fun videoDelay(ms: Long) {
        slice.videoDispatch.add(ms)
    }

    @Synchronized fun picture(now: Long) {
        if (lastPicture >= 0 && now - lastPicture > 250) resumedAt = now
        lastPicture = now
        slice.pictures++
    }

    @Synchronized fun frame(
        now: Long,
        codecMs: Long,
    ) {
        slice.rendered++
        // A codec output can wait until the next input wakes the drain loop on a still screen.
        // Keep those timings separate. Slow frames with continuous input remain visible.
        if (codecMs >= 0) {
            val samples = if (now - codecMs < resumedAt) slice.acrossGap else slice.latency
            samples.add(codecMs)
        }
        val interval = now - lastFrame
        if (lastFrame >= 0 && interval in 0..250) {
            if (lastInterval >= 0) slice.jitter.add(abs(interval - lastInterval))
            lastInterval = interval
        } else {
            lastInterval = -1L
        }
        lastFrame = now
    }

    @Synchronized fun trigger(now: Long) {
        if (incident < 0) incident = now
        through = now + 5000
    }

    // The session owner serializes heartbeats and finish. No formatting or logging on producer locks.
    fun tick(
        now: Long,
        emit: (String) -> Unit,
    ) {
        if (now <= since) return
        val old: Slice
        val event: Long
        val until: Long
        val milestones: LongArray
        synchronized(this) {
            old = slice
            slice = Slice()
            event = incident
            until = through
            incident = -1L
            milestones = longArrayOf(firstPacket, firstWrite, firstPlay)
        }
        interval.merge(old)
        lifetime.merge(old)
        val from = since
        since = now
        active = active || milestones.any { it != Long.MIN_VALUE } || old.rendered > 0 || old.pictures > 0
        if (!active) return
        val line =
            "atMs=${now - start} spanMs=${now - from} firstPacketMs=${time(milestones[0])} " +
                "firstWriteMs=${time(milestones[1])} firstPlayMs=${time(milestones[2])} ${old.report()}"
        val audioStart = milestones[0].coerceAtLeast(0)
        recordHistory(history, start, now, event, emit)
        when {
            event >= 0 -> emit("trace=incident eventMs=${event - start} $line")
            from < until -> emit("trace=after $line")
            from - start < audioStart + 10000 -> emit("trace=startup $line")
            else -> history.addLast(now to line)
        }
    }
}

private fun recordHistory(
    history: ArrayDeque<Pair<Long, String>>,
    start: Long,
    now: Long,
    event: Long,
    emit: (String) -> Unit,
) {
    val cutoff = (if (event >= 0) event else now) - 5000
    while (history.isNotEmpty() && history.first().first <= cutoff) history.removeFirst()
    if (event >= 0) {
        history.forEach { emit("trace=before eventMs=${event - start} ${it.second}") }
        history.clear()
    }
}
