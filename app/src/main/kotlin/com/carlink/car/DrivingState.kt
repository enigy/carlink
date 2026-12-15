package com.carlink.car

import androidx.annotation.VisibleForTesting
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.IdentityHashMap

/**
 * Whether the vehicle is being driven, as [DriveStateMonitor] last said, for the screens: the pane holds
 * the lyrics back while it moves when Limit features while driving is on (owner, 10-29). False until the
 * monitor says otherwise, and always off automotive. [parked] is the positive state ([DriveStateMonitor.parked]):
 * the screens' parked-only actions wait for it (the Fuel card's permission request, Settings' fuel entries), and
 * anything unknown counts as moving.
 */
object DrivingState {
    private val state = MutableStateFlow(false)
    private val parkedState = MutableStateFlow(false)

    /** Each running monitor's last reading of parked, false until its first. A monitor leaves at its stop. */
    private val readings = IdentityHashMap<Any, Boolean>()

    /** The tests' stand-in for a monitor ([setParked]). */
    private val standIn = Any()

    val moving: StateFlow<Boolean> = state.asStateFlow()

    /**
     * Known to be parked: every running monitor's last reading said parked. False while any of them reads moving, has not
     * read yet or has lost its car service, and with none running (Carlink closed, or off automotive), whatever a stopped
     * one last read.
     */
    val parked: StateFlow<Boolean> = parkedState.asStateFlow()

    fun set(driving: Boolean) {
        state.value = driving
    }

    /**
     * [monitor] started: [parked] waits for its first reading too. Two run at once when a new CarlinkManager starts
     * before the old one's release, so neither one's reading or stop can speak for the other.
     */
    @Synchronized
    fun monitorStarted(monitor: Any) {
        readings[monitor] = false
        publish()
    }

    /** [monitor]'s every reading, not only its changes. Ignored unless it has started and not stopped since. */
    @Synchronized
    fun monitorReading(
        monitor: Any,
        parked: Boolean,
    ) {
        if (!readings.containsKey(monitor)) return
        readings[monitor] = parked
        publish()
    }

    /** [monitor] stopped: its readings no longer count, and a newer monitor's stand as they are. */
    @Synchronized
    fun monitorStopped(monitor: Any) {
        if (readings.remove(monitor) != null) publish()
    }

    /**
     * Tests only: true starts a stand-in monitor that reads parked, false stops it. Parked then, unless another running
     * monitor has not read parked.
     */
    @VisibleForTesting
    @Synchronized
    fun setParked(now: Boolean) {
        if (now) readings[standIn] = true else readings.remove(standIn)
        publish()
    }

    private fun publish() {
        parkedState.value = readings.isNotEmpty() && readings.values.all { it }
    }
}
