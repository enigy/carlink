package com.carlink.av

import android.media.MediaCodec
import android.media.MediaFormat
import android.os.SystemClock
import android.view.Surface
import com.carlink.logging.ProbeLog
import java.io.InputStream
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * H.264 / HEVC decoder for the CarPlay screen stream, rendering straight to a [Surface].
 *
 * Successor to the HEVC-only `HevcRenderer` (itself structured after `carlink_native`'s
 * `H264Renderer`: MediaCodec SYNC mode, dedicated decode thread, keyframe-request callback, drop
 * accounting). The codec is NOT chosen by this app — iOS picks H.264 or HEVC from what the pushed
 * config advertises (`enablesHEVC`, fed by [VideoCodecs.probe]) and the box forwards the elementary
 * stream byte-for-byte — so the renderer latches it from the first parameter set ([VideoCodecs.sniff])
 * and configures accordingly:
 *
 *  - **HEVC**: MIME `video/hevc`, `csd-0` = VPS+SPS+PPS concatenated as ONE buffer. Splitting them
 *    the way H.264 does fails to configure.
 *  - **H.264**: MIME `video/avc`, `csd-0` = SPS, `csd-1` = PPS.
 *
 * Parameter sets arrive as the first Annex-B payload on the seam (the receiver converts the
 * `hvcC`/`avcC` record), so we buffer until the set the codec needs is complete.
 *
 * **Access units, not NALs.** MediaCodec expects one AU per input buffer, and the seam already gives us
 * exactly that: it is message-framed `[u32 BE len][payload]` with one message per screen message.
 *
 * **Threading contract.** [consume] owns the codec for its whole life: it configures, feeds, drains and
 * releases on its own thread. [stop] only flips the flag — it never touches the codec, because
 * MediaCodec lifecycle calls racing a dequeue crash natively.
 *
 * **The picture.** [picture] hears each message as it arrives, each decoder ready and each frame drawn, all on that
 * thread, and offers frames to the manager's [PictureGate] while it waits: what lifts the loading screen. While it
 * waits, a keyframe's own frame is looked for after its feed (a still screen sends nothing after it for 2.5 s) unless
 * the next message is already waiting, every message looks for one, a frame of an access unit fed before the wait began
 * is dropped unseen, and a decoder kept from the last phone starts the new wait's picture at its next keyframe.
 *
 * **Built ahead.** Given [setups] holding the last stream's setup ([StreamSetups.aheadFrom]), [consume] configures the
 * decoder from it before the first message, exactly as that stream configured it, so on a wake (the same phone, the same
 * parameter sets) the first frame waits for no decoder. That decoder is fed nothing until this stream's own complete
 * parameter sets prove byte for byte the same; any other ones rebuild it as a mid-stream change does. Each setup a
 * stream configures is left there, by an epoch given [StreamSetups.notAhead] too, which builds nothing ahead.
 */
@Suppress("TooManyFunctions") // the decode loop's steps, one apiece: configure, feed and its recovery, drain and each frame drawn
class VideoRenderer(
    private val width: Int,
    private val height: Int,
    private val surface: Surface,
    private val picture: PictureWatch? = null,
    private val setups: StreamSetups? = null,
    private val onKeyframeNeeded: () -> Unit = {},
) {
    internal var onStartupFailure: (() -> Unit)? = null
    internal var onFirstOutput: (() -> Unit)? = null
    internal var performance: () -> StreamPerformance? = { null }
    private val log = ProbeLog.sub("video")
    private val running = AtomicBoolean(false)

    @Volatile private var codec: MediaCodec? = null

    @Volatile private var configured = false

    @Volatile private var configureFailedAt = 0L

    /** Latched from the first parameter set of the stream; reset by [start]. */
    @Volatile var videoCodec: VideoCodec? = null
        private set

    @Volatile var decoderName: String? = null
        private set

    @Volatile internal var output: DecoderOutput? = null
        private set
    val pictureInputs = AtomicLong(0)
    val framesRendered = AtomicLong(0)
    val bytesIn = AtomicLong(0)
    val ausDropped = AtomicLong(0)

    private val paramSets = VideoCodecs.ParamSets()
    private var sawKeyframe = false
    private var lastKeyframeReq = 0L

    /** The parameter sets actually baked into the live codec, to detect a mid-session change. */
    private var configuredCsd: ByteArray? = null

    /** The live codec was built ahead ([configure]) and this stream's own parameter sets haven't yet proven it: feed nothing. */
    @Volatile private var aheadUnproven = false

    /** The codec the live decoder was built ahead as. */
    private var aheadCodec: VideoCodec? = null

    /** The live codec was built ahead: a failure before its first frame builds one at once, without the backoff. */
    @Volatile private var builtAhead = false

    /** The live codec built ahead has been fed (so its own stream's parameter sets proved it): only then is it to blame. */
    @Volatile private var aheadFed = false

    /** When the live codec was built ahead (elapsedRealtime). */
    @Volatile private var aheadBuiltAt = 0L

    /** Any access unit went to a decoder in this epoch: a new wait on it is a kept decoder's. */
    private var fedAny = false

    /** The last presentation time queued, so each is later than the one before ([PictureWatch.stale] compares them). */
    private var lastPtsUs = 0L

    /** The seam [consume] reads: whether its next message is already waiting ([inputWaiting]). */
    private var input: InputStream? = null

    /**
     * The live decoder was built ahead, proven by its stream, fed, and has drawn nothing: what the manager's watchdogs
     * blame when they turn building ahead off for the process. A decoder never fed is not to blame for drawing nothing.
     */
    val builtAheadDrewNothing: Boolean get() = builtAhead && aheadFed && framesRendered.get() == 0L

    /**
     * Since when the live decoder, built ahead, has waited with no video at all (elapsedRealtime), 0 when it isn't one:
     * the manager releases it after a minute with no phone ([IdleAheadWatch]), and builds it again when one shows up.
     */
    val idleAheadSince: Long get() = if (builtAhead && aheadUnproven && bytesIn.get() == 0L) aheadBuiltAt else 0L

    private companion object {
        const val CONFIGURE_RETRY_MS = 5_000L // don't re-attempt configure per NAL (codec-pool leak)
        const val KEYFRAME_COOLDOWN_MS = 500L // H264Renderer's REACTIVE_KEYFRAME_COOLDOWN

        // Match the seam's max message: a seam-legal AU in (old 2 MB, 8 MB] — most dangerously the IDR
        // itself — was silently dropped, and dropping the replacement keyframe stalls video entirely.
        const val MAX_INPUT_SIZE = MAX_SEAM_MESSAGE
        const val INPUT_DEQUEUE_US = 100_000L
        const val LOG_EVERY_FRAMES = 300L

        /**
         * How long, while the gate waits, a keyframe's feed looks for its own frame: the emulator drew the first frame 43
         * to 48 ms after its video arrived on b7351ff's bench, and a hardware VPU decodes a 2400x960 keyframe in well under
         * that. Only after a keyframe, while waiting, and only while no next message is waiting: on a moving screen that
         * next access unit's feed pushes the frame out, so the look ends at once, or within a [POLL_SLICE_US] slice of it
         * coming. The steady state drains with no wait at all, as before.
         */
        const val FIRST_FRAME_POLL_US = 60_000L

        /** The look's slices: a next access unit waits for at most one (a 60 fps screen sends one every 16.7 ms). */
        const val POLL_SLICE_US = 5_000L
        const val NANOS_PER_US = 1_000L
    }

    fun start() {
        // A restart must not carry parameter sets, codec or keyframe state across streams: mixing a
        // new VPS with a stale SPS/PPS configures a codec that cannot decode what follows.
        paramSets.clear()
        videoCodec = null
        sawKeyframe = false
        configured = false
        configureFailedAt = 0L
        aheadUnproven = false
        builtAhead = false
        aheadFed = false
        fedAny = false
        running.set(true)
    }

    /** Flag-only. The codec is released by [consume] on its own thread; the caller closes the pipe. */
    fun stop() {
        running.set(false)
        log.i("stopping — ${framesRendered.get()} frames, ${bytesIn.get()} bytes, ${ausDropped.get()} AUs dropped")
    }

    /**
     * Consume the seam until it closes. Blocking; call on its own thread.
     *
     * The seam is **message-framed**: `[u32 BE len][payload]`, one message per screen message. Each
     * payload is either the converted parameter sets or exactly one Annex-B access unit.
     */
    fun consume(ins: InputStream) {
        // Every producer re-dial is a NEW decode session on the SAME instance. The reconnect issues a
        // ForceKeyFrame, but the frames already in flight are P-frames from the old GOP and this codec
        // has no reference frames — so the IRAP gate must be re-armed. Parameter sets are KEPT: a
        // mid-stream re-dial re-sends no VideoConfig, so the cache is the only way to configure.
        sawKeyframe = false
        input = ins
        val hdr = ByteArray(4)
        try {
            // Built ahead, before the first message (the pipe holds what comes meanwhile): see [configure].
            val last = setups?.aheadFrom
            if (last != null && last.width == width && last.height == height) configure(last, ahead = true)
            while (running.get()) {
                val msg = readSeamMessage(ins, hdr, log) ?: break
                bytesIn.addAndGet((msg.size + 4).toLong())
                // A 0-length message is NOT a desync: forward_screen is called unconditionally with
                // whatever the conversion produced, and an empty VideoConfig is exactly what this head
                // unit emitted before the sample-description fix.
                if (msg.isNotEmpty()) handleMessage(msg)
            }
        } finally {
            releaseCodec()
            log.i("seam ended — ${framesRendered.get()} frames rendered, ${ausDropped.get()} AUs dropped")
        }
    }

    /** One message, as it arrives: decoded, and while the gate waits, a look for a frame (a parameter-set message feeds nothing). */
    private fun handleMessage(msg: ByteArray) {
        picture?.videoIn()
        decode(msg)
        if (picture?.awaitingFrame() != true) return
        val c = codec ?: return
        // Outside feed's own recovery: a codec in error here, at a frame's release or a dequeue, would otherwise end this
        // consumer, and the next phone's video would go into its closed pipe.
        try {
            drain(c)
        } catch (e: IllegalStateException) {
            recover(e, null, false, PictureGate.NONE)
        }
    }

    /** One message = the parameter sets, or one complete access unit. */
    private fun decode(msg: ByteArray) {
        val scan = VideoCodecs.scan(videoCodec, msg)
        val c = scan.codec
        if (c == null) {
            // VCL before any parameter set: nothing to configure with. The epoch already asked for a
            // keyframe; iOS sends the parameter sets with it.
            requestKeyframe()
            return
        }
        absorb(c, scan)
        if (!configured || aheadUnproven) return
        // The gate's wait, read once for this access unit, before it is queued: it is fed under this one ([feed]).
        val wait = picture?.now() ?: PictureGate.NONE
        // A new wait for the picture on a decoder fed before (the phone left and came back on the same parameter sets):
        // its picture starts at the next keyframe, never at a frame that refers to the last phone's.
        if (fedAny && sawKeyframe && picture?.startsWait(wait) == true) {
            sawKeyframe = false
            log.i("a new wait for the picture on a kept decoder: from its next keyframe")
        }
        // Skip only a PURE parameter-set message — csd already carries those. A mixed message
        // (parameter sets + VCL slices, which IDR access units routinely are) must be fed whole:
        // MediaCodec accepts in-band parameter sets inside an Annex-B AU, and dropping it would throw
        // away the keyframe.
        if (scan.sawParamSet && !scan.sawVcl) return

        if (!sawKeyframe) {
            if (!scan.keyframe) {
                performance()?.add(Metric.WAIT_KEYFRAME, detail = "stage=decoder")
                requestKeyframe()
                return
            }
            sawKeyframe = true
            log.i("keyframe — decoding starts")
        }
        if (scan.sawVcl) {
            pictureInputs.incrementAndGet()
            performance()?.let {
                it.add(Metric.PICTURE)
                it.trace.picture(SystemClock.uptimeMillis())
            }
        }
        feed(msg, scan.keyframe, wait)
    }

    /**
     * Latch the codec, merge any parameter sets the message carried, and (re)configure once the set
     * the codec needs is complete. Reconfigures if the parameter sets CHANGED mid-session (iOS
     * re-SETUP / resolution change): feeding new-stream AUs into a codec configured for the old ones
     * decodes garbage indefinitely with no self-heal. A decoder built ahead is this stream's only once
     * its complete parameter sets are the very ones it was built with.
     */
    private fun absorb(
        c: VideoCodec,
        scan: VideoCodecs.Scan,
    ) {
        if (videoCodec == null) {
            videoCodec = c
            log.i("stream codec: ${c.label}")
        }
        paramSets.absorb(scan)
        if (scan.sawParamSet) log.i("parameter sets: ${paramSets.describe()}")
        val setup = paramSets.setup(c, width, height) ?: return
        if (aheadUnproven) {
            aheadUnproven = false
            if (c == aheadCodec && setup.csd.contentEquals(configuredCsd)) {
                log.i("the decoder built ahead takes this stream: the same ${c.label} parameter sets")
                return
            }
            log.i("the decoder built ahead had other parameter sets: building one for this ${c.label} stream")
            releaseCodec()
            sawKeyframe = false
        } else if (configured && !setup.csd.contentEquals(configuredCsd)) {
            log.i("parameter sets changed — reconfiguring decoder")
            releaseCodec() // sets configured = false
            sawKeyframe = false
        }
        if (!configured) configure(setup)
    }

    private fun requestKeyframe() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastKeyframeReq < KEYFRAME_COOLDOWN_MS) return
        lastKeyframeReq = now
        onKeyframeNeeded()
    }

    /** Owned by the consume thread — never call from the UI thread while a dequeue may be in flight. */
    private fun releaseCodec() {
        val c = codec ?: return
        codec = null
        decoderName = null
        output = null
        configured = false
        aheadUnproven = false
        builtAhead = false
        aheadFed = false
        runCatching { c.stop() }
        runCatching { c.release() }
    }

    /**
     * Configure and start a decoder for [s] on the surface: true when it runs. The stream's own setup waits out the backoff
     * after a failure, arms it on one, and is left in [setups] for the next epoch.
     *
     * Built [ahead], from the last stream's setup before this stream's first message: the very configure that stream made,
     * so when this one brings the same parameter sets its first frame waits for no decoder. It is fed nothing until
     * [absorb] has this stream's own and finds them the same, and it neither waits for nor arms the backoff, so when it
     * fails it costs the stream nothing: the stream's own parameter sets build the decoder as they always have.
     */
    private fun configure(
        s: StreamSetup,
        ahead: Boolean = false,
    ): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (!ahead && configureFailedAt != 0L && now - configureFailedAt < CONFIGURE_RETRY_MS) return false
        var c: MediaCodec? = null
        val failure =
            runCatching {
                val fmt = MediaFormat.createVideoFormat(s.codec.mime, width, height)
                if (s.codec == VideoCodec.HEVC) {
                    // HEVC: ONE csd-0 holding VPS+SPS+PPS. Splitting them the way H.264 does fails here.
                    fmt.setByteBuffer("csd-0", ByteBuffer.wrap(s.csd))
                } else {
                    fmt.setByteBuffer("csd-0", ByteBuffer.wrap(s.sps))
                    fmt.setByteBuffer("csd-1", ByteBuffer.wrap(s.pps))
                }
                // Without this the input buffer is a vendor default; the NAL most likely to overflow it is
                // the IDR, and losing that costs every frame until the next one.
                fmt.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_INPUT_SIZE)
                val mc = MediaCodec.createDecoderByType(s.codec.mime)
                c = mc
                mc.configure(fmt, surface, null, 0)
                mc.start()
                codec = mc
                decoderName = mc.name
                configuredCsd = s.csd
                configured = true
                picture?.decoderReady()
                log.i("MediaCodec configured: ${s.codec.mime} ${width}x$height csd=${s.csd.size} B, decoder=${mc.name}")
            }.exceptionOrNull()
        when {
            failure == null && ahead -> {
                // Its time before the flags: the manager's thread that reads them set (idleAheadSince) reads it too.
                aheadBuiltAt = SystemClock.elapsedRealtime()
                aheadUnproven = true
                aheadCodec = s.codec
                builtAhead = true
                log.i("decoder built ahead from the last stream's ${s.codec.label} parameter sets in ${aheadBuiltAt - now} ms")
            }
            failure == null -> {
                configureFailedAt = 0L
                setups?.last = s
            }
            else -> {
                // runCatching, not catch Exception: an OutOfMemoryError while the framework allocates the
                // input buffers is an Error, and catching only Exception let it escape with the native
                // codec never released AND configureFailedAt never armed — so the next producer re-dial
                // leaked another one, walking the global codec pool down to a permanent black screen.
                // Bare release is correct HERE: stop() is invalid from the Configured state.
                runCatching { c?.release() }
                if (ahead) {
                    log.w("the decoder could not be built ahead (${failure.message}): the stream's own parameter sets build it")
                } else {
                    configureFailedAt = now
                    if (surface.isValid) onStartupFailure?.invoke()
                    performance()?.add(Metric.VIDEO_ERROR, detail = "stage=configure")
                    log.e("configure failed (retry in ${CONFIGURE_RETRY_MS}ms): ${failure.message}")
                }
            }
        }
        return failure == null
    }

    private fun feed(
        auBytes: ByteArray,
        keyframe: Boolean,
        wait: Long,
    ) {
        val c = codec ?: return
        try {
            var idx = -1
            // Retry rather than drop: a dropped slice corrupts every frame until the next IDR, which
            // CarPlay may not send for a long time.
            while (running.get() && idx < 0) {
                idx = c.dequeueInputBuffer(INPUT_DEQUEUE_US)
                if (idx < 0) drain(c)
            }
            if (idx < 0) return
            val ib = c.getInputBuffer(idx)
            if (ib == null || ib.capacity() < auBytes.size) {
                // Return the slot before requesting a replacement. A thrown queue goes through recover().
                sawKeyframe = false
                ausDropped.incrementAndGet()
                val reason = if (ib == null) "missing_input" else "small_input"
                performance()?.add(Metric.DROP, detail = "reason=$reason bytes=${auBytes.size}")
                log.e("Decoder $reason for ${auBytes.size} B, waiting for a new keyframe")
                c.queueInputBuffer(idx, 0, 0, 0, 0)
                requestKeyframe()
                return
            }
            ib.clear()
            ib.put(auBytes)
            // Later than every one before it, so a frame tells which wait its access unit was fed under (PictureWatch.stale).
            val pts = maxOf(lastPtsUs + 1, SystemClock.uptimeMillis() * 1000)
            lastPtsUs = pts
            c.queueInputBuffer(idx, 0, auBytes.size, pts, 0)
            fedAny = true
            if (builtAhead) aheadFed = true
            // Under the wait read before it was queued: a wait begun since doesn't take it for its first.
            picture?.fed(pts, wait)
            // While the gate waits, a keyframe's frame comes out by its own feed, not the next access unit's: on a still
            // screen that would be the 2.5 s keyframe. Unless that next one is already waiting to be fed: it pushes it out.
            drain(c, if (keyframe && picture?.awaitingFrame() == true && !inputWaiting()) FIRST_FRAME_POLL_US else 0L)
        } catch (e: IllegalStateException) {
            recover(e, auBytes, keyframe, wait)
        }
    }

    /**
     * A codec that threw (CodecException is an ISE) at a feed, on [auBytes] read under [wait], or at a drain between
     * feeds, with none. Deliberately does NOT clear configureFailedAt: clearing it meant a codec that threw on every
     * access unit rebuilt at frame rate — the codec-pool drain the backoff exists to prevent.
     *
     * The one exception: a decoder built ahead that fails before its first frame. Building ahead goes off for the process
     * (it would fail the same way at every wake), and a decoder built at the stream's own parameter sets gets this very
     * access unit when it is a keyframe, so neither it nor a keyframe round trip is lost; otherwise the next message builds
     * it at once. That decoder is not built ahead, so this is once, and when its configure fails, the backoff it armed holds.
     */
    private fun recover(
        e: IllegalStateException,
        auBytes: ByteArray?,
        keyframe: Boolean,
        wait: Long,
    ) {
        val ahead = builtAhead && framesRendered.get() == 0L
        performance()?.add(Metric.VIDEO_ERROR, detail = "stage=decode")
        log.e("codec in error state: ${e.message} — resetting" + if (ahead) " (it was built ahead)" else "")
        releaseCodec()
        if (ahead && setups?.buildAhead?.turnOff() == true) log.w("the decoder built ahead failed at its first use: not building ahead again")
        val au = auBytes?.takeIf { ahead && keyframe }
        val again = au?.let { videoCodec }?.let { paramSets.setup(it, width, height) }
        if (au != null && again != null && configure(again)) {
            feed(au, keyframe, wait)
            return
        }
        sawKeyframe = false
        when {
            !ahead -> configureFailedAt = SystemClock.elapsedRealtime()
            // The stream's own parameter sets build one at the next message, unless a configure just now failed: the backoff
            // it armed holds.
            again == null -> configureFailedAt = 0L
        }
        requestKeyframe()
    }

    /**
     * Hand every decoded frame to the surface. With [firstFrameWithinUs] (a keyframe's feed while the gate waits), look for
     * one up to that long, in slices, and no longer once one is drawn or the next message is waiting to be fed. A frame of
     * an access unit fed before the wait began is the last phone's: released unseen, never the picture. A codec in error
     * throws here, at a dequeue or a release (IllegalStateException), and every caller recovers ([recover]).
     */
    private fun drain(
        c: MediaCodec,
        firstFrameWithinUs: Long = 0L,
    ) {
        val info = MediaCodec.BufferInfo()
        var until = if (firstFrameWithinUs > 0L) System.nanoTime() + firstFrameWithinUs * NANOS_PER_US else 0L
        while (true) {
            val outIdx = c.dequeueOutputBuffer(info, minOf(microsUntil(until), POLL_SLICE_US))
            if (outIdx >= 0) {
                if (release(c, outIdx, info)) until = 0L
            } else if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val format = c.outputFormat
                output = DecoderOutput.read { key -> if (format.containsKey(key)) format.getInteger(key) else null }
                log.i("output format: $format")
            } else if (outIdx != MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED && !stillLooking(until)) {
                return // INFO_TRY_AGAIN_LATER
            }
        }
    }

    /**
     * Output buffer [idx], to the Surface when it is a real frame of the gate's wait, read once for both the judging and
     * the offer (a wait begun in between finds it offered to the one before, and refused); else released unseen. True
     * when it was drawn. Render=true hands it to the Surface with no CPU copy.
     */
    private fun release(
        c: MediaCodec,
        idx: Int,
        info: MediaCodec.BufferInfo,
    ): Boolean {
        val wait = picture?.now() ?: PictureGate.NONE
        val real = info.size != 0 && picture?.stale(info.presentationTimeUs, wait) != true
        c.releaseOutputBuffer(idx, real)
        if (real) {
            // feed() stamps PTS in uptime milliseconds, just before queueInputBuffer.
            val submitted = SystemClock.uptimeMillis()
            performance()?.trace?.frame(submitted, submitted - info.presentationTimeUs / 1000)
            frameDrawn(wait)
        }
        return real
    }

    /** A keyframe's own frame is still looked for: time is left, and no next message waits to be fed and push it out. */
    private fun stillLooking(until: Long): Boolean = until != 0L && microsUntil(until) > 0L && !inputWaiting()

    /** The seam holds a next message already: unread bytes in its pipe. */
    private fun inputWaiting(): Boolean = runCatching { (input?.available() ?: 0) > 0 }.getOrDefault(false)

    /** A real frame, judged under [wait], went to the surface: counted, offered while that wait is open, and logged now and then. */
    private fun frameDrawn(wait: Long) {
        performance()?.output(Metric.VIDEO)
        val n = framesRendered.incrementAndGet()
        picture?.drawn(wait)
        if (n == 1L) onFirstOutput?.invoke()
        if (n == 1L) log.i("FIRST FRAME RENDERED")
        if (n % LOG_EVERY_FRAMES == 0L) log.i("$n frames rendered (${bytesIn.get()} B in)")
    }
}

/** Microseconds left until [untilNanos] (System.nanoTime), none when it is 0 or past: a drain's wait for a first frame. */
private fun microsUntil(untilNanos: Long): Long = if (untilNanos == 0L) 0L else ((untilNanos - System.nanoTime()) / 1_000L).coerceAtLeast(0L)

/**
 * One `[u32 BE len][payload]` seam message, or null on EOF / an implausible length (the caller drops
 * the connection; the box re-dials). An empty payload is returned as an empty array, not null.
 */
private fun readSeamMessage(
    ins: InputStream,
    hdr: ByteArray,
    log: ProbeLog.Logger,
): ByteArray? {
    if (!StreamIo.readFully(ins, hdr, 4)) return null
    val len =
        ((hdr[0].toInt() and 0xFF) shl 24) or ((hdr[1].toInt() and 0xFF) shl 16) or
            ((hdr[2].toInt() and 0xFF) shl 8) or (hdr[3].toInt() and 0xFF)
    if (len < 0 || len > MAX_SEAM_MESSAGE) {
        log.e("implausible seam message length $len — desync, dropping connection")
        return null
    }
    val msg = ByteArray(len)
    return if (len == 0 || StreamIo.readFully(ins, msg, len)) msg else null
}

private const val MAX_SEAM_MESSAGE = 8 * 1024 * 1024
