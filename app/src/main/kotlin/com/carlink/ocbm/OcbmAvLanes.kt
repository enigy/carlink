// Modifications by jrs04d (Carlink 4.05 contribution)
package com.carlink.ocbm

import com.carlink.av.AudioStart
import com.carlink.av.Metric
import com.carlink.av.Peak
import com.carlink.av.StreamPerformance
import com.carlink.logging.ProbeLog
import com.carlink.ocbm.seam.AudioSeam
import com.carlink.ocbm.seam.MetadataSeam
import com.carlink.ocbm.seam.SeamPipe
import com.carlink.ocbm.seam.VideoSeam
import java.io.InputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * One A/V generation: the seams, the audio pipes, and the threads that consume them.
 *
 * Built when `CT_SUBSCRIBE` lands, closed on `STOP` or `SEV_HOST_GONE`, never reused. Its existence is
 * also the **arming guard** — `OcbmClient` only routes A/V while it holds a non-null instance, so a
 * frame arriving before HELLO_ACK or before SUBSCRIBE is counted and dropped rather than fed to a
 * decoder with a stale or absent key.
 *
 * ## The wedge this class exists to prevent
 *
 * A/V is fed inline on the OCBM read thread, on purpose: [SeamPipe]'s blocking write IS the project's
 * closed-loop backpressure (lane backs up → USB fills → the box's read-gate stops pulling → the iPhone
 * throttles that encoder). Interposing a queue would replace a closed loop with an unbounded buffer and
 * merely move the head-of-line problem.
 *
 * That design has two hazards. `VideoRenderer.consume` `break`s out of its loop on an implausible seam
 * length — a dead consumer — while the pipe is still open. A dead consumer plus an open pipe would block
 * the USB read thread, taking every other channel down with it.
 *
 * The fix is ownership, not another thread: **whoever owns a pipe also owns its consumer thread and
 * closes the pipe in that thread's `finally`.** [runConsumer] is the only way to start a consumer here,
 * and it enforces exactly that. The second hazard is a consumer that is alive but takes nothing (a codec
 * that stopped giving input buffers): [SeamPipe] waits for it at most [SeamPipe.STALL_LIMIT_MS], then sheds.
 *
 * ## Scoping
 *
 * Audio and metadata are **session**-scoped (as in the reference implementation, where the players are
 * activity-scoped and only the video renderer is surface-scoped). Video is different: `VideoRenderer`
 * binds its Surface at construction, so its pipe and thread are **surface**-scoped and are owned by the
 * caller's video epoch. The [videoSeam] stays here because it holds the session's decrypt key —
 * see [VideoSeam.attach].
 */
class OcbmAvLanes(
    private val log: ProbeLog.Logger,
    onKeyframeNeeded: () -> Unit,
    onMetadata: (marker: Int, payload: ByteArray) -> Unit,
    /** First video key of this generation — the session layer's "device connected" edge. */
    onVideoKeyed: () -> Unit = {},
    /**
     * Sized to absorb a burst without unbounded growth. Note `queueDepth` (512 messages) binds long
     * before these byte caps for AAC — an ADTS frame is a few hundred bytes — so the effective media
     * buffer is ~11 s of audio, not the ~50 s the byte figure alone suggests.
     */
    mediaCapacityBytes: Int = 2 * 1024 * 1024,
    voiceCapacityBytes: Int = 1 * 1024 * 1024,
) {
    /** Session-scoped: holds the per-stream key and the frame sequence counter. */
    val videoSeam = VideoSeam(null, log, onKeyframeNeeded).apply { onKey = onVideoKeyed }

    /** ONE instance for both audio channels — the scid key and format tables are shared. */
    val mediaPipe = SeamPipe(mediaCapacityBytes, name = "cp-audio", log = log)
    val voicePipe = SeamPipe(voiceCapacityBytes, name = "cp-voice", log = log)
    val audioSeam =
        AudioSeam(mediaPipe, voicePipe, log).also {
            it.diagnostics = { performance?.audio }
            it.voiceDiagnostics = { nav -> if (nav) performance?.navAudio else performance?.siriAudio }
        }

    val metadataSeam = MetadataSeam(log, onMetadata)

    private val threads = ArrayList<Thread>()
    private val closed = AtomicBoolean(false)

    /**
     * Run [body] against [pipe] on its own daemon thread, closing the pipe when it returns.
     *
     * The close is the point: every renderer's `consume` releases its codec in its own `finally` and
     * only its own thread may do so, and a consumer that returns early must not leave a producer parked
     * on a pipe nobody will drain. Both properties are satisfied here and nowhere else.
     */
    fun runConsumer(
        name: String,
        pipe: SeamPipe,
        body: (InputStream) -> Unit,
    ): Thread {
        check(!closed.get()) { "runConsumer after close() — the thread would never be joined" }
        val t =
            Thread({
                try {
                    body(pipe)
                } catch (t: Throwable) {
                    log.e("$name consumer died: ${t.javaClass.simpleName}: ${t.message}")
                } finally {
                    pipe.close()
                    log.i("$name consumer ended")
                }
            }, name)
        t.isDaemon = true
        synchronized(threads) { threads.add(t) }
        t.start()
        return t
    }

    // ---- fed from OcbmClient.dispatch(), on the OCBM read thread ONLY ---------------------------
    // Not thread-safe by design: the seams keep unsynchronized reassembly buffers, and confining every
    // feed to the single read thread is what makes that safe without a lock on the hot path.

    @Volatile var longestVideoProcessingMs = 0L
        private set

    @Volatile var longestMusicProcessingMs = 0L
        private set

    @Volatile internal var earlyAudio = AudioStart()

    @Volatile internal var performance: StreamPerformance? = null

    @Volatile internal var videoNs = 0L
        private set

    @Volatile internal var mediaNs = 0L
        private set

    fun feedVideo(p: ByteArray) {
        val started = System.nanoTime()
        videoNs = started
        val session = performance
        session?.arrival(Peak.VIDEO_GAP, Metric.VIDEO_GAP, started / 1_000_000, 750)
        val gaps = videoSeam.gaps.get()
        val skipped = videoSeam.waitingForKeyframeDrops.get()
        videoSeam.feed(p)
        val elapsed = (System.nanoTime() - started) / 1_000_000
        longestVideoProcessingMs = maxOf(longestVideoProcessingMs, elapsed)
        session?.observe(Peak.VIDEO, elapsed)
        val lost = videoSeam.gaps.get() - gaps
        if (lost > 0) session?.add(Metric.SEQUENCE, lost)
        val withheld = videoSeam.waitingForKeyframeDrops.get() - skipped
        if (withheld > 0) session?.add(Metric.WAIT_KEYFRAME, withheld)
    }

    val arrivals = com.carlink.av.ArrivalGaps(750)
    val mediaArrivals = com.carlink.av.ArrivalGaps(250)

    fun feedMedia(p: ByteArray) {
        val started = System.nanoTime()
        mediaNs = started
        mediaArrivals.record(started / 1_000_000)
        val session = performance
        if (session == null && earlyAudio.packet < 0) earlyAudio.packet = started / 1_000_000
        session?.trace?.packet(started / 1_000_000, p.size)
        session?.arrival(Peak.MUSIC_GAP, Metric.MUSIC_GAP, started / 1_000_000, 250)
        audioSeam.feedMedia(p)
        val elapsed = (System.nanoTime() - started) / 1_000_000
        longestMusicProcessingMs = maxOf(longestMusicProcessingMs, elapsed)
        session?.observe(Peak.MUSIC, elapsed)
    }

    fun feedVoice(p: ByteArray) = audioSeam.feedVoice(p)

    fun feedMetadata(p: ByteArray) = metadataSeam.feed(p)

    /**
     * The Wi-Fi link was silent for [silenceMs] and brings bytes again ([RawBulkTransport.stallHandler]): the audio the
     * adapter queued meanwhile is judged as it comes, and what is stale is skipped ([com.carlink.ocbm.seam.AudioCatchUp]).
     * Video needs nothing: it is drawn as it arrives, so its few queued frames are through with the burst.
     */
    fun onLinkStall(silenceMs: Long) = audioSeam.linkStalled(silenceMs)

    /**
     * Close every pipe, then join the consumers.
     *
     * Order matters: closing first unblocks a read thread parked in a seam write and gives each
     * consumer EOF, so the joins can actually complete instead of timing out.
     */
    fun close() {
        performance?.finish()
        if (!closed.compareAndSet(false, true)) return
        videoSeam.attach(null)
        mediaPipe.close()
        voicePipe.close()
        val snapshot = synchronized(threads) { threads.toList() }
        for (t in snapshot) {
            runCatching { t.join(1500) }
            if (t.isAlive) log.w("consumer ${t.name} did not exit within 1500 ms")
        }
        log.i("A/V lanes closed — ${statsLine()}")
    }

    fun statsLine(): String =
        "vid=${videoSeam.framesOut.get()}/${videoSeam.decryptOk.get()}/${videoSeam.decryptFail.get()}" +
            "/${videoSeam.gaps.get()} nopipe=${videoSeam.framesDroppedNoPipe.get()} " +
            "keys=${videoSeam.keysReceived.get()} unkeyed=${videoSeam.unkeyed.get()} " +
            "aud=${audioSeam.decryptOk.get()}/${audioSeam.decryptFail.get()}/${audioSeam.unkeyed.get()} " +
            "stalls=${audioSeam.linkStalls} caughtUp=${audioSeam.catchUps}/${audioSeam.skippedStale} " +
            "meta=${metadataSeam.messagesOut.get()}/${metadataSeam.resyncBytes.get()} " +
            "pipe=${mediaPipe.residentBytes()}/${voicePipe.residentBytes()} shed=${mediaPipe.shed.get()}/${voicePipe.shed.get()}"
}
