package com.carlink.av

/** App-side socket timing only. A long read may simply mean the adapter had nothing to send. */
internal class BridgeDelivery {
    private var lastNs = -1L
    private var count = 0L
    private var totalUs = 0L
    private var maxMs = 0L
    private var delays = 0L
    private var lastSlowMs = -1L
    private var lastSlowEndMs = -1L
    private var streak = 0L
    private var longest = 0L
    private var dispatchMs = 0L

    @Synchronized
    fun delivered(
        startedNs: Long,
        endedNs: Long,
    ) {
        val waitUs = (endedNs - startedNs).coerceAtLeast(0) / 1000
        totalUs += waitUs
        count++
        maxMs = maxOf(maxMs, waitUs / 1000)
        if (waitUs >= 120_000) {
            delays++
            lastSlowMs = waitUs / 1000
            lastSlowEndMs = endedNs / 1_000_000
            longest = maxOf(longest, ++streak)
        } else {
            streak = 0
        }
        if (lastNs >= 0) dispatchMs = maxOf(dispatchMs, (startedNs - lastNs) / 1_000_000)
        lastNs = endedNs
    }

    @Synchronized
    fun ageMs(nowMs: Long): Long? = if (lastNs < 0) null else (nowMs - lastNs / 1_000_000).coerceAtLeast(0)

    @Synchronized
    fun context(nowMs: Long): String {
        val age = ageMs(nowMs) ?: return "bridgeAgeMs=na"
        val sinceSlow = nowMs - lastSlowEndMs
        val recent = if (lastSlowMs >= 0 && sinceSlow in 0..5000) " bridgeWaitMs=$lastSlowMs bridgeWaitEndedAgoMs=$sinceSlow" else ""
        return "bridgeAgeMs=$age$recent"
    }

    @Synchronized
    fun report(): String =
        "bridgeReadsTotal=$count bridgeWaitAvgUs=${totalUs / count.coerceAtLeast(1)} bridgeWaitMaxMs=$maxMs " +
            "bridgeWaits120Total=$delays bridgeWaitStreakMax=$longest bridgeBetweenReadsMaxMs=$dispatchMs"

    @Synchronized
    fun description(): String =
        if (count == 0L) {
            "Waiting for bridge data"
        } else {
            "Bridge socket · ${totalUs / count} µs average wait · $maxMs ms max\n$delays waits ≥120 ms · $longest consecutive"
        }
}
