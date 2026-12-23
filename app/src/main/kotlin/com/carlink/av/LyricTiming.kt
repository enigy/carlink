package com.carlink.av

/** Compare UI line changes with the phone timeline and recent PCM depth. Neither measures speaker output. */
internal object LyricTiming {
    private data class Depth(
        val at: Long,
        val ms: Long,
    )

    @Volatile private var latest: Depth? = null

    fun sample(
        now: Long,
        queuedMs: Long?,
    ) {
        latest = queuedMs?.let { Depth(now, it) }
    }

    fun report(
        now: Long,
        anchor: Long,
        lineDelta: Long,
    ): String? {
        // Ignore first display far into a line and large seeks. No track identity or lyrics.
        if (anchor <= 0 || now < anchor || lineDelta !in -1000L..1000L) return null
        val depth = latest?.takeIf { now - it.at in 0L..120L }
        val age = depth?.let { now - it.at } ?: -1
        return "[LYRIC_SYNC] lineDeltaMs=$lineDelta phoneAgeMs=${now - anchor} queueMs=${depth?.ms ?: -1} queueAgeMs=$age"
    }
}
