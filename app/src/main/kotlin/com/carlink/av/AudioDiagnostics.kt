package com.carlink.av

import java.util.Locale
import kotlin.math.abs

private val phoneModel = Regex("iPhone[0-9]{1,2},[0-9]{1,2}")
private val phoneVersion = Regex("[0-9]{1,2}([.][0-9]{1,2}){1,2}")

internal fun audioDevice(
    model: String?,
    version: String?,
): String {
    val hardware = model?.takeIf(phoneModel::matches) ?: "unknown"
    val os = version?.takeIf(phoneVersion::matches) ?: "unknown"
    return "phoneModel=$hardware osVersion=$os"
}

// Session totals only. No audio, payloads, device names or addresses leave the audio path.
internal class AudioDiagnostics {
    private var samples = 0L
    private var saturated = 0L
    private var peak = 0
    private var longest = 0L
    private val runs = LongArray(2)
    private var channelCount = 0
    private var packets = 0L
    private var stream: Long? = null
    private var lastTime = 0L
    private var maxGap = 0L
    private var bursts = 0L
    private var gaps = 0L
    private var late = 0L
    private var duplicates = 0L
    private var jumps = 0L
    private var sequence = 0
    private var timestamp = 0

    @Synchronized
    fun pcm(
        data: ByteArray,
        off: Int,
        len: Int,
        channels: Int,
    ) {
        if (channels !in 1..2) return
        if (channelCount != channels) runs.fill(0)
        channelCount = channels
        var i = off
        var channel = 0
        while (i + 1 < off + len) {
            val value = (data[i].toInt() and 255) or (data[i + 1].toInt() shl 8)
            peak = maxOf(peak, abs(value))
            if (value == 32767 || value == -32768) {
                saturated++
                longest = maxOf(longest, ++runs[channel])
            } else {
                runs[channel] = 0
            }
            channel = (channel + 1) % channels
            i += 2
        }
        samples += len / 2
    }

    @Synchronized
    fun resetStream() {
        stream = null
        runs.fill(0)
    }

    // Arrival at the host seam, before catch-up filtering. A forward gap may later be reordered.
    @Synchronized
    fun packet(
        id: Long,
        seq: Int,
        ts: Int,
        now: Long,
        aacLc: Boolean,
    ) {
        packets++
        if (stream == id) {
            val elapsed = now - lastTime
            lastTime = now
            maxGap = maxOf(maxGap, elapsed)
            if (elapsed in 0L..1L) bursts++
            val step = (seq - sequence) and 65535
            when {
                step == 0 -> duplicates++
                step >= 32768 -> late++
                step > 1 -> gaps++
                aacLc && ts - timestamp != 1024 -> jumps++
            }
            if (step == 0 || step >= 32768) return
        } else {
            stream = id
            lastTime = now
        }
        sequence = seq
        timestamp = ts
    }

    @Synchronized
    fun packetReport(): String? = if (packets == 0L) null else packetTotals()

    private fun packetTotals() = "rtpPackets=$packets seqGaps=$gaps late=$late duplicates=$duplicates aacStepChanges=$jumps hostGapMaxMs=$maxGap arrivalsWithin1ms=$bursts"

    @Synchronized
    fun report(): String? {
        if (samples == 0L && packets == 0L) return null
        val percent = String.format(Locale.ROOT, "%.6f", saturated * 100.0 / maxOf(1L, samples))
        return "pcmSamples=$samples peakAbs=$peak fullScale=$saturated fullScalePct=$percent maxRun=$longest " +
            packetTotals()
    }
}
