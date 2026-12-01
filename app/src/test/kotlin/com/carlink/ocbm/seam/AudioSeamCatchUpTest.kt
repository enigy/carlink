package com.carlink.ocbm.seam

import com.carlink.logging.ProbeLog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The catch-up after a link stall inside [AudioSeam]: encrypted RTP packets on the magic-framed seam, a fake arrival clock,
 * and what reaches each player's pipe. Each packet's AU carries its index, so the test reads back exactly which played.
 */
class AudioSeamCatchUpTest {
    private val key = ByteArray(32) { 0x5A }
    private var now = 0L

    private class Lane(
        val voice: Boolean,
        val codec: Int,
        val rate: Int,
        val channels: Int,
        val atype: Int,
        val samples: Int,
    ) {
        val packetMs: Double get() = samples * 1000.0 / rate
    }

    private val media = Lane(voice = false, SeamCrypto.CODEC_AAC_LC, 48_000, 2, SeamCrypto.ATYPE_MEDIA, 1024)
    private val call = Lane(voice = true, SeamCrypto.CODEC_AAC_ELD, 16_000, 1, SeamCrypto.ATYPE_TELEPHONY, 480)

    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    private fun le(
        v: Long,
        n: Int,
    ) = ByteArray(n) { (v ushr (8 * it)).toByte() }

    private fun msg(
        marker: Int,
        payload: ByteArray,
    ) = be32(4 + 1 + payload.size) + SeamCrypto.SEAM_MAGIC + byteArrayOf(marker.toByte()) + payload

    /** One encrypted RTP packet, `[12B hdr][ct][tag16][nonce8]`, stamp [ts], its AU the 4 bytes of [index]. */
    private fun packet(
        ts: Int,
        index: Int,
    ): ByteArray {
        val hdr = byteArrayOf(0x80.toByte(), 0x60, (index ushr 8).toByte(), index.toByte()) + be32(ts) + be32(0x0BADCAFE)
        val tail = le(index.toLong() + 1, 8)
        val c = Cipher.getInstance("ChaCha20-Poly1305")
        c.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "ChaCha20"), IvParameterSpec(ByteArray(4) + tail))
        c.updateAAD(hdr.copyOfRange(4, 12))
        return hdr + c.doFinal(be32(index)) + tail
    }

    private fun feed(
        seam: AudioSeam,
        lane: Lane,
        bytes: ByteArray,
    ) = if (lane.voice) seam.feedVoice(bytes) else seam.feedMedia(bytes)

    /**
     * [count] packets of [lane]'s stream, made at real time and arriving 30 ms later, except those that would arrive in
     * [stall]: they wait and come in a burst at its end, a packet each millisecond, the link's queue draining. With
     * [tell] the seam hears of the stall as the Wi-Fi transport would tell it. Returns the indices that reached the pipe.
     */
    private fun play(
        lane: Lane,
        count: Int,
        stall: LongRange,
        tell: Boolean,
    ): Pair<AudioSeam, List<Int>> {
        val mediaPipe = SeamPipe(4 shl 20, queueDepth = 1024)
        val voicePipe = SeamPipe(4 shl 20, queueDepth = 1024)
        val seam = AudioSeam(mediaPipe, voicePipe, ProbeLog.silent()) { now }
        val scid = 77L
        feed(seam, lane, msg(SeamCrypto.MARK_KEY, key + le(scid, 8)))
        val format = le(scid, 8) + byteArrayOf(lane.codec.toByte()) + le(lane.rate.toLong(), 4) + byteArrayOf(lane.channels.toByte(), 0, lane.atype.toByte())
        feed(seam, lane, msg(SeamCrypto.MARK_FORMAT, format))
        var last = Long.MIN_VALUE
        var drained = stall.last
        for (i in 0 until count) {
            var at = (i * lane.packetMs).toLong() + 30
            if (at in stall || at < drained && last >= stall.first) at = drained.also { drained++ }
            val firstAfterIt = last != Long.MIN_VALUE && last < stall.first && at >= stall.last
            if (tell && firstAfterIt) {
                now = at
                seam.linkStalled(at - last)
            }
            now = at
            feed(seam, lane, msg(SeamCrypto.MARK_PKT, le(scid, 8) + packet(i * lane.samples, i)))
            last = at
        }
        val pipe = if (lane.voice) voicePipe else mediaPipe
        val got = ArrayList<Int>()
        val hdr = ByteArray(VoiceTag.LEN)
        while (pipe.available() > 0) {
            readFully(pipe, hdr)
            val au = ByteArray(VoiceTag.parse(hdr).len)
            readFully(pipe, au)
            got.add(((au[0].toInt() and 0xFF) shl 24) or ((au[1].toInt() and 0xFF) shl 16) or ((au[2].toInt() and 0xFF) shl 8) or (au[3].toInt() and 0xFF))
        }
        return seam to got
    }

    private fun readFully(
        pipe: SeamPipe,
        dst: ByteArray,
    ) {
        var off = 0
        while (off < dst.size) {
            val r = pipe.read(dst, off, dst.size - off)
            check(r > 0) { "the pipe ran dry" }
            off += r
        }
    }

    @Test
    fun `after a stall the media pipe gets the audio before it and the live audio after it, never the stale burst`() {
        val (seam, got) = play(media, count = 400, stall = 2_150L..6_750L, tell = true)
        assertEquals((0 until 100).toList(), got.take(100))
        // The stall held packets 100.. (2150 ms on); the burst drains a packet a millisecond, live again from about 319.
        val resumed = got[100]
        assertTrue("resumed at packet $resumed", resumed in 300..322)
        assertEquals("then every packet, in order", (resumed until 400).toList(), got.drop(100))
        assertEquals(1L, seam.catchUps)
        assertEquals((resumed - 100).toLong(), seam.skippedStale)
        assertEquals(seam.skippedStale + got.size, 400L)
    }

    @Test
    fun `a call's stale audio is skipped on the voice lane the same way`() {
        val (seam, got) = play(call, count = 300, stall = 3_000L..7_600L, tell = true)
        val beforeStall = got.takeWhile { it * call.packetMs + 30 < 3_000 }
        assertEquals((0 until beforeStall.size).toList(), beforeStall)
        val resumed = got[beforeStall.size]
        // 4.6 s of 30 ms packets held back: about 150 skipped, and the call plays on within the bound of live.
        assertTrue("resumed at packet $resumed", resumed - beforeStall.size in 140..160)
        assertEquals((resumed until 300).toList(), got.drop(beforeStall.size))
        assertEquals(1L, seam.catchUps)
    }

    @Test
    fun `the same burst with no stall reported, as on USB, plays all of it`() {
        val (seam, got) = play(media, count = 400, stall = 2_150L..6_750L, tell = false)
        assertEquals((0 until 400).toList(), got)
        assertEquals(0L, seam.catchUps)
        assertEquals(0L, seam.skippedStale)
    }
}
