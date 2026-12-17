package com.carlink.media

import org.json.JSONObject

/** One pending set of iPhone deltas. Playback status is handled immediately by the caller. */
internal class TrackSequence {
    private var skipAt: Long? = null
    private var pending: JSONObject? = null
    private var started = 0L
    val waiting get() = pending != null

    fun skip(now: Long) {
        reset()
        skipAt = now
    }

    fun reset() {
        pending = null
        skipAt = null
    }

    fun accept(
        record: JSONObject,
        current: String?,
        duration: Long,
        now: Long,
    ): JSONObject? {
        expireSkip(now)
        val changed = !record.isNull("title") && record.optString("title").let { it.isNotBlank() && it != current }
        if (!waiting && !changed && shouldWait(record, duration)) {
            started = now
            pending = JSONObject()
        }
        if (changed) skipAt = null
        val buffer = pending ?: return record
        for (key in record.keys()) {
            if (key != "playbackStatus" && !record.isNull(key)) buffer.put(key, record.get(key))
        }
        if (!changed && now - started < TrackChangeHold.TITLE_WAIT_MS) return null
        return flush()
    }

    // A skip deadline is not permission to attach the next album or duration to the
    // previous title. Keep one unpublished set of deltas for a late title, without a retry.
    fun flush(): JSONObject? {
        if (skipAt != null) return null
        return pending.also { reset() }
    }

    // A failed skip or a same-title track must not block ordinary updates indefinitely.
    private fun expireSkip(now: Long) {
        val skip = skipAt ?: return
        val since = if (waiting) started else skip
        if (now - since >= TrackChangeHold.NEAR_START_MS) reset()
    }

    private fun shouldWait(
        record: JSONObject,
        duration: Long,
    ): Boolean {
        val elapsed = if (record.has("elapsedMs")) record.optLong("elapsedMs") else null
        val length = record.optLong("durationMs")
        if (TrackChangeHold.startsHold(length, duration, elapsed)) return true
        if (skipAt == null) return false
        return (elapsed != null && elapsed < TrackChangeHold.NEAR_START_MS) || record.has("artist") || record.has("album") || record.has("artworkId") || length > 0
    }
}
