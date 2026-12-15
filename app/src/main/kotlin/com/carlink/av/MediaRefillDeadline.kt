// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.av

/** A music refill may play a partial buffer one target interval after the first fresh PCM write. */
internal class MediaRefillDeadline {
    private var waitingForFirstWrite = false
    private var expiresAt: Long? = null

    val needsFirstWrite: Boolean get() = waitingForFirstWrite
    val hasFirstWrite: Boolean get() = expiresAt != null

    fun arm() {
        waitingForFirstWrite = true
        expiresAt = null
    }

    /** Call after a positive PCM write. Further PCM writes leave the first deadline in place. */
    fun queued(
        now: Long,
        targetMs: Int,
    ) {
        if (!waitingForFirstWrite) return
        waitingForFirstWrite = false
        expiresAt = now + targetMs
    }

    fun remaining(now: Long): Long? = expiresAt?.let { (it - now).coerceAtLeast(0) }

    fun reset() {
        waitingForFirstWrite = false
        expiresAt = null
    }
}
