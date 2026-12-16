package com.carlink

internal class SettingsRestart(
    val phone: String?,
    val startedMs: Long,
)

/** Timed from the user's request, including teardown. No phone identity in the report. */
internal class ReconnectReport {
    private var started: Long? = null
    private var trigger = ""
    private var requested = false

    @Synchronized
    fun begin(
        source: String,
        now: Long,
    ) {
        trigger = source
        started = now
        requested = false
    }

    @Synchronized
    fun retry() {
        requested = true
    }

    @Synchronized
    fun finish(
        now: Long,
        outcome: String,
    ): String? {
        val start = started ?: return null
        started = null
        return "[RECONNECT] trigger=$trigger outcome=$outcome elapsedMs=${now - start} retryRequested=$requested"
    }
}
