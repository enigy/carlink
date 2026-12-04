package com.carlink.ledger

/**
 * One connect Carlink timed, for the connect ledger ([ConnectLedger], M2): when its origin was, what kind of connect it
 * was, how long each step took from that origin, and how it ended. Every time is milliseconds from the origin, null when
 * the step never came. It names no phone: no name, model, Bluetooth or Wi-Fi address, network name or place. Its only
 * texts are the adapter's preload word and its timeline line, and an app start's last exit (a reason code and the system's
 * description), each checked before it is kept ([AdapterStartup], [AdapterTimeline], [LastExit]).
 */
data class ConnectRecord(
    /** The origin, on the head unit's clock (epoch ms). */
    val startedAtMs: Long,
    val kind: Kind,
    val outcome: Outcome,
    /** Origin to the end: the picture, the display going off, Close app, the last failure, or the end of the window. */
    val endMs: Long,
    /** Why it ended early; null unless [outcome] is [Outcome.ENDED_EARLY]. */
    val endReason: EndReason? = null,
    /** Origin to the last CT_SUBSCRIBE Carlink sent for it. */
    val subscribeMs: Long? = null,
    /**
     * Origin to the first video data from the adapter reaching the decoder's thread, before any decoding, in the video
     * epoch that drew the picture. Only with [Outcome.PICTURE]; null in a record kept before it was measured.
     */
    val videoInMs: Long? = null,
    /**
     * Origin to that epoch's decoder being ready (configured and started) for the frame it drew: before [videoInMs] when it
     * was built ahead from the last stream's parameter sets. Only with [Outcome.PICTURE]; null in an older record.
     */
    val decoderReadyMs: Long? = null,
    /** Origin to the first video frame on screen ([ConnectTimer.picture]); only with [Outcome.PICTURE]. */
    val pictureMs: Long? = null,
    /** Origin to STREAMING: the phone's first media once keyed, or its key when the media came first. */
    val streamingMs: Long? = null,
    /** Sessions Carlink started for it: 1, or more when one failed and it tried again. */
    val starts: Int = 0,
    /**
     * Origin to when Carlink's screen came to the front (0: it was in front already), as it stood at the picture, or at
     * the end without one; null when it wasn't in front then. A later time means the driver was in another app.
     */
    val frontMs: Long? = null,
    /**
     * A wake's: how long the head unit was suspended while the display was off, 0 when it is known it wasn't ([suspendBy]);
     * null when that can't be told, and for the others. A 0 kept before 29 Nov, with no [suspendBy], was elapsedRealtime
     * against uptime alone, which reads 0 on a head unit where both stop in a suspend: it can't be told from none.
     */
    val suspendedMs: Long? = null,
    /** The adapter's `[startup]` line, when it came (OCBM 2.6.0 and later, while its log stream is on). */
    val adapter: AdapterStartup? = null,
    /** The adapter's `[timeline]` line, verbatim, when it came in the v1 form ([AdapterTimeline]). */
    val timeline: String? = null,
    /**
     * Origin to a USB permission prompt asked for during the connect (the last, when there were more); null with none. The
     * fields from here on came on 29 Nov, within the same schema version: an older record reads back with them null.
     */
    val usbPromptMs: Long? = null,
    /** How that prompt ended; null when the connect ended first. */
    val usbPrompt: UsbPrompt? = null,
    /** Origin to that end: the answer, the adapter leaving, or the wait's end with no answer. */
    val usbPromptEndMs: Long? = null,
    /** An app start's: the head unit's uptime (elapsedRealtime) at the process start; null for the others. */
    val processUptimeMs: Long? = null,
    /** An app start's: why the process before it ended, when Android says ([LastExit]); null for the others. */
    val lastExit: LastExit? = null,
    /** A wake's: the clock [suspendedMs] is by, or [SuspendBy.UNKNOWN] when no clock could tell (from 29 Nov; null before). */
    val suspendBy: SuspendBy? = null,
) {
    /** What its times are counted from. */
    val origin: Origin get() = kind.origin

    enum class Origin(
        val code: String,
        val words: String,
    ) {
        /** The head unit's display came on: a wake. */
        DISPLAY_ON("display_on", "the display on"),

        /** Carlink's process started: an app start. */
        PROCESS_START("process_start", "the process start"),

        /** Carlink began a session with none in flight: a reconnect, timed from that start. */
        RECONNECT("reconnect", "the reconnect's start"),
    }

    enum class Kind(
        val code: String,
        val origin: Origin,
        val words: String,
    ) {
        /** A wake while the adapter was still listed on USB: powered while the display was off. */
        WAKE_LISTED("wake_listed", Origin.DISPLAY_ON, "wake, adapter listed"),

        /** A wake with the adapter not listed: it lost power, or USB came back after the display. */
        WAKE_NOT_LISTED("wake_not_listed", Origin.DISPLAY_ON, "wake, adapter not listed"),

        /** The process's first connect. */
        APP_START("app_start", Origin.PROCESS_START, "app start"),

        /** Any other connect: after a lost link, the adapter attached, Reset connection. */
        RECONNECT("reconnect", Origin.RECONNECT, "reconnect"),
    }

    enum class Outcome(
        val code: String,
    ) {
        /** The first video frame was on screen within the window. */
        PICTURE("picture"),

        /** No picture within the window ([ConnectTimer.WINDOW_MS]) while the session with the adapter was up. */
        NO_PHONE("no_phone"),

        /** It ended before a picture: [EndReason]. */
        ENDED_EARLY("ended_early"),

        /**
         * No picture within the window though the phone was there (the session up, STREAMING stamped): Carlink's screen
         * was not in front at the end of the window, so nothing could show it. Not [NO_PHONE].
         */
        NOT_IN_FRONT("not_in_front"),
    }

    enum class EndReason(
        val code: String,
        val words: String,
    ) {
        DISPLAY_OFF("display_off", "the display off again"),
        APP_CLOSED("app_closed", "Carlink closed"),

        /** The window ended with no session with the adapter: its start or its session failed. */
        ERROR("error", "an error"),
    }

    /** What a wake's sleep figure is measured by ([ConnectTimer.suspend]). */
    enum class SuspendBy(
        val code: String,
    ) {
        /** elapsedRealtime counted a sleep uptime didn't, or, having counted one before, counted none. */
        ELAPSED("elapsed"),

        /** Only the wall clock ran on through it; or, having done so before, it agrees with the counters. */
        WALL_CLOCK("wall_clock"),

        /** No clock could tell: none has shown it runs on through a sleep here, or the wall clock was set back. */
        UNKNOWN("unknown"),
    }

    /** How a USB permission prompt ended (the bridge's, or Android's own for USB direct). */
    enum class UsbPrompt(
        val code: String,
        val words: String,
    ) {
        ALLOWED("allowed", "allowed"),
        REFUSED("refused", "refused"),

        /** Unanswered when the wait ended; the prompt stays up and a late answer may follow. */
        NO_ANSWER("no_answer", "no answer by"),
        LATE_ALLOWED("late_allowed", "allowed late"),
        LATE_REFUSED("late_refused", "refused late"),

        /** The adapter left while it was up: nothing was refused. */
        GONE("gone", "the adapter left"),
    }
}
