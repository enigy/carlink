package com.carlink.av

/** Owned by one navigation or assistant sink, serialized by its I/O lock.
 * Keep partial writes in order. Never block the shared voice decoder waiting for AudioTrack.
 */
internal class SpeechQueue(
    private val rate: Int,
    channels: Int,
) {
    private val frame = channels * 2
    private val bytes = ByteArray(rate * frame / 2)
    private val threshold = rate * frame / 20
    private var head = 0
    private var first = 0L
    private var lastInput = -1L
    private var lastProgress = 0L
    private var priming = true
    private var accepted = 0L
    private var discarded = 0L
    private var peak = 0
    private var stalls = 0L
    private var partials = 0L
    private var overflows = 0L
    private var expirations = 0L
    private var fills = 0L
    var pending = 0
        private set

    fun offer(
        data: ByteArray,
        offset: Int,
        size: Int,
        now: Long,
    ) {
        expire(now)
        if (pending == 0) {
            first = now
            lastProgress = now
            if (lastInput < 0 || now - lastInput >= 250) priming = true
        }
        lastInput = now
        val count = minOf(size, bytes.size - pending) / frame * frame
        if (count < size) {
            discarded += size - count
            overflows++
        }
        val tail = (head + pending) % bytes.size
        val split = minOf(count, bytes.size - tail)
        data.copyInto(bytes, tail, offset, offset + split)
        data.copyInto(bytes, 0, offset + split, offset + count)
        pending += count
        peak = maxOf(peak, pending)
    }

    private fun expire(now: Long) {
        if (pending > 0 && now - lastProgress >= 500) {
            discarded += pending
            pending = 0
            expirations++
            priming = true
        }
    }

    fun drain(
        now: Long,
        write: (ByteArray, Int, Int) -> Int,
    ): Boolean {
        expire(now)
        if (pending == 0) return true
        if (priming && pending < threshold && now - first < 50) return true
        if (priming) fills++
        priming = false
        while (pending > 0) {
            val count = minOf(pending, bytes.size - head)
            val n = write(bytes, head, count)
            if (n !in 0..count) return false
            if (n == 0) {
                stalls++
                return true
            }
            lastProgress = now
            accepted += n
            pending -= n
            head = (head + n) % bytes.size
            if (n < count) {
                partials++
                break
            }
        }
        return true
    }

    fun allowSilence(now: Long) = pending == 0 && lastInput >= 0 && now - lastInput >= 250

    fun report() =
        "acceptedFrames=${accepted / frame} pendingFrames=${pending / frame} discardedFrames=${discarded / frame} " +
            "zeroWrites=$stalls partialWrites=$partials peakPendingMs=${peak * 1000 / frame / rate} overflows=$overflows expired=$expirations prefills=$fills"
}
