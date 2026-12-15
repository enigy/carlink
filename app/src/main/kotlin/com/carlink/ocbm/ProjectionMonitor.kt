// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ocbm

/** Heartbeat-thread only. Idle screens and paused playback can also produce silence. */
internal class ProjectionMonitor {
    private var session: Any? = null
    private var active = false
    internal var since = -1L
        private set
    private var videoWasFresh = false
    private var previousFrames = -1L
    private var lastDraw = 0L
    private var kind = ""

    fun sample(
        now: Long,
        lane: Any?,
        video: Long,
        music: Long,
        frames: Long,
    ): String? {
        if (session !== lane) {
            session = lane
            active = false
            since = -1
            videoWasFresh = false
            previousFrames = -1
            lastDraw = now
        }
        if (lane == null) return null
        trackRendering(now, video, frames)
        if (video in 0..749 && music in 0..749) active = true
        if (since >= 0) return recovery(now, video, music)
        if (active && video >= 750 && music >= 750) {
            active = false
            since = now - minOf(video, music)
            kind = "AV quiet"
        } else if (frames >= 0 && video in 0..749 && now - lastDraw >= 1500) {
            since = lastDraw
            kind = "render quiet"
        } else {
            return null
        }
        return "$kind observed ageMs=${now - since}"
    }

    // Start the clock with incoming video. A connector can wait many seconds for the phone.
    private fun trackRendering(
        now: Long,
        video: Long,
        frames: Long,
    ) {
        val progress = frames != previousFrames || frames < 0
        if (!videoWasFresh || progress) lastDraw = now
        previousFrames = frames
        videoWasFresh = video in 0..749
    }

    private fun recovery(
        now: Long,
        video: Long,
        music: Long,
    ): String? {
        if (kind == "AV quiet" && video >= 750 && music >= 750) return null
        if (kind == "render quiet" && lastDraw != now && video in 0..749) return null
        val elapsed = now - since
        since = -1
        return "$kind ended approxMs=$elapsed"
    }
}
