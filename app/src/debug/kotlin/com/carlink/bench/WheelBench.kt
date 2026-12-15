package com.carlink.bench

import android.Manifest
import android.content.Context
import android.os.SystemClock
import com.carlink.CarlinkManager
import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.carlink.media.SKIP_ECHO_MS
import com.carlink.media.WheelRoutingThread
import com.carlink.media.WheelRoutingWatch
import com.carlink.media.WheelRoutingWatch.HintResult
import com.carlink.ui.WheelRoutingHint

/**
 * The bench's [SWC] episode (BenchReceiver `swc_episode`, `swc_recover`), debug builds only: a [WheelRoutingWatch] of its
 * own, eligible and counting every press, fed made-up presses, so the real hint shows and goes without a steering wheel.
 * The real watch, its episode and the persisted "routed before" flag are left alone. Its lines read "[SWC] [bench] ...".
 * Main thread: a receiver's onReceive.
 */
internal object WheelBench {
    const val EPISODE = "swc_episode"
    const val RECOVER = "swc_recover"

    private var watch: WheelRoutingWatch? = null

    fun act(
        context: Context,
        what: String,
    ) {
        val w = watch ?: WheelRoutingWatch(SKIP_ECHO_MS, SystemClock::elapsedRealtime, WheelRoutingThread.scheduler, BenchHost(context.applicationContext)).also { watch = it }
        when (what) {
            // Three raw keys the HUD service didn't route: their windows close together, and the third starts the episode.
            EPISODE -> repeat(WheelRoutingWatch.EPISODE_PRESSES) { w.onKey(next = true) }
            // A skip from the HUD service: routed, which ends the episode and takes the hint down.
            RECOVER -> w.onCommand(next = true, sender = WheelRoutingWatch.HUD_SERVICE)
        }
    }

    /** Eligible, every press counted, the real notification; nothing persisted. */
    private class BenchHost(
        private val context: Context,
    ) : WheelRoutingWatch.Host {
        override fun log(line: String) = logInfo("[bench] $line", tag = Logger.Tags.SWC)

        override fun warn(line: String) = logWarn("[bench] $line", tag = Logger.Tags.SWC)

        override fun pressCounts() = true

        override fun controllers() = listOf("bench")

        override fun hudServiceInstalled() = true

        override fun routedBefore() = true

        override fun rememberRouted() = Unit

        // Heads-up only when the live manager's drive monitor knows the car is parked, as on the head unit; with no
        // manager running, not known, so quietly.
        override fun postHint() =
            WheelRoutingHint.post(context, parked = CarlinkManager.live?.isParked == true).also {
                // From Android 13 (the bench emulator) the permission is a runtime one that Carlink never asks for.
                if (it == HintResult.NOTIFICATIONS_OFF) {
                    val grant = "pm grant ${context.packageName} ${Manifest.permission.POST_NOTIFICATIONS}"
                    logWarn("[bench] notifications are off for Carlink; from Android 13 grant them first: $grant", tag = Logger.Tags.SWC)
                }
            }

        override fun cancelHint() = WheelRoutingHint.cancel(context)
    }
}
