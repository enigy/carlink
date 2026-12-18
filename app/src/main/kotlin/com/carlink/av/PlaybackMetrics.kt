// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.av

import com.carlink.media.PlayStatus
import com.carlink.ui.settings.MusicBuffer

/** Single writer on the OCBM read thread. Gaps include intentional pauses and local backpressure. */
class ArrivalGaps(
    private val thresholdMs: Long,
) {
    data class Gap(
        val durationMs: Long,
        val endedAtMs: Long,
    )

    @Volatile var lastArrivalMs = Long.MIN_VALUE
        private set

    @Volatile var count = 0L
        private set

    @Volatile var lastGap: Gap? = null
        private set
    val lastMs: Long get() = lastGap?.durationMs ?: 0L

    fun record(nowMs: Long) {
        val prior = lastArrivalMs
        if (prior != Long.MIN_VALUE && nowMs - prior >= thresholdMs) {
            lastGap = Gap(nowMs - prior, nowMs)
            count++
        }
        lastArrivalMs = nowMs
    }
}

/** One writer, the music consumer. Never change the fill target under an already playing track. */
class MusicRecovery(
    val mode: MusicBuffer,
) {
    @Volatile var targetMs = mode.milliseconds
        private set

    @Volatile var appliedMs = 0

    @Volatile var underruns = 0L
        private set

    @Volatile var refills = 0L
        private set

    @Volatile private var phonePlaying: Boolean? = null

    @Volatile private var startupUnderruns = 0L

    @Volatile private var pausedUnderruns = 0L

    @Volatile private var playingUnderruns = 0L

    @Volatile var firstFillMs = 0
        private set

    // Only the initial fill and the first fill after a long gap use spare track capacity.
    private var resumeFill = false
    val fillTargetMs get() = if ((firstFillMs == 0 || resumeFill) && mode == MusicBuffer.DEFAULT) 150 else targetMs

    fun filled(ms: Int) {
        if (firstFillMs == 0) firstFillMs = ms
        appliedMs = ms
        resumeFill = false
    }

    fun phoneStatus(status: Int) {
        when {
            status == PlayStatus.PLAY -> phonePlaying = true
            PlayStatus.stopped(status) -> phonePlaying = false
        }
    }

    fun classify(delta: Int): String =
        when (phonePlaying) {
            null -> {
                startupUnderruns += delta
                "startup"
            }
            false -> {
                pausedUnderruns += delta
                "paused"
            }
            true -> {
                playingUnderruns += delta
                "playing"
            }
        }

    val report get() =
        "musicBuffer=$mode targetMs=$targetMs appliedMs=$appliedMs refills=$refills firstFillMs=$firstFillMs " +
            "startupUnderruns=$startupUnderruns pausedUnderruns=$pausedUnderruns playingUnderruns=$playingUnderruns"
    val description get() = "Music buffer · $targetMs ms target · $appliedMs ms filled · $refills refills"

    private var stableSince = -1L
    private var lastIncrease = -1L

    fun observe(
        now: Long,
        delta: Int,
        audible: Boolean,
        gap: Long,
    ): Boolean {
        if (delta > 0) underruns += delta
        if (mode != MusicBuffer.ADAPTIVE) return false
        if (!audible || gap >= 1500) {
            stableSince = -1
            return false
        }
        if (delta > 0) {
            stableSince = now
            if (lastIncrease >= 0 && now - lastIncrease < 5000) return false
            lastIncrease = now
            targetMs = minOf(160, targetMs + 20)
            return true
        }
        if (stableSince < 0) stableSince = now
        if (now - stableSince >= 60_000) {
            targetMs = maxOf(40, targetMs - 20)
            stableSince = now
        }
        return false
    }

    fun refill(afterPause: Boolean = false) {
        resumeFill = afterPause
        refills++
    }

    fun capacity(
        original: Int,
        bytesPerSecond: Int,
    ): Int {
        val maxTarget = if (mode == MusicBuffer.ADAPTIVE) 160 else mode.milliseconds
        return if (mode == MusicBuffer.DEFAULT) original else maxOf(original, bytesPerSecond * maxTarget / 1000 * 2)
    }
}

/** Snapshot for the About panel. No audio, frames or device identifiers are retained. */
data class PerformanceSample(
    val display: String,
    val video: String,
    val frames: Long,
    val dropped: Long,
    val decoder: String,
    val colors: String,
    val audio: String,
    val gaps: String,
    val epoch: Long,
    val session: String = "Waiting for stream",
)

/** AAC-LC carries 1024 samples per access unit. Cover a 400 ms gap once, with a hard timeout. */
internal object MusicStartup {
    fun shouldQueue(
        mode: MusicBuffer,
        first: Boolean,
        resumed: Boolean,
    ): Boolean = mode == MusicBuffer.DEFAULT && (first || resumed)

    fun waitForBurst(
        rate: Int,
        queued: Int,
        elapsedMs: Long,
    ): Boolean = elapsedMs < 420 && queued * 1024L * 1000 < rate * 400L
}
