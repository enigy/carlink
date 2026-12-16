package com.carlink

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

/** A ticket belongs to a single reset. Handshake progress or user intervention invalidates it. */
internal class ResetPhoneRetry {
    data class PreviousPhone(
        val mac: String,
        val ticket: Long,
    )

    private val generation = AtomicLong()
    private val previous = AtomicReference<PreviousPhone?>()

    fun armFirstStart(mac: String) {
        previous.set(PreviousPhone(mac, begin()))
    }

    fun firstStart(): PreviousPhone? = previous.getAndSet(null)

    fun begin(): Long = generation.incrementAndGet()

    fun cancel() {
        generation.incrementAndGet()
    }

    fun take(
        ticket: Long,
        mac: String,
        bonds: Set<String>,
        idle: Boolean,
        ready: Boolean,
    ): Boolean = generation.compareAndSet(ticket, ticket + 1) && idle && ready && bonds.singleOrNull() == mac

    companion object {
        const val WAIT_MS = 30_000L
    }
}
