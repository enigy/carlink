package com.carlink.navigation

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.SystemClock
import com.carlink.R
import com.carlink.car.CarGpsFeed
import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import java.io.DataInputStream
import kotlin.math.cos

/** Offline Census cartographic boundaries. See tools/state_boundaries.py. */
internal class StateBoundaries(
    context: Context,
) {
    private class Ring(
        val points: IntArray,
    ) {
        private val x = bounds(0)
        private val y = bounds(1)

        private fun bounds(offset: Int): IntRange {
            var low = points[offset]
            var high = low
            for (i in offset until points.size step 2) {
                low = minOf(low, points[i])
                high = maxOf(high, points[i])
            }
            return low..high
        }

        fun contains(
            lon: Double,
            lat: Double,
        ): Boolean {
            if (lon < x.first || lon > x.last) return false
            if (lat < y.first || lat > y.last) return false
            var inside = false
            for (i in 2 until points.size step 2) {
                val a = points[i - 1]
                val b = points[i + 1]
                if ((a > lat) != (b > lat)) {
                    val cross = points[i - 2] + (lat - a) * (points[i] - points[i - 2]) / (b - a)
                    if (lon < cross) inside = !inside
                }
            }
            return inside
        }
    }

    private val states =
        DataInputStream(context.resources.openRawResource(R.raw.us_states).buffered()).use { input ->
            buildMap {
                repeat(50) {
                    val code = "${input.readUnsignedByte().toChar()}${input.readUnsignedByte().toChar()}"
                    put(code, List(input.readInt()) { Ring(IntArray(input.readInt()) { input.readInt() }) })
                }
            }
        }

    private fun at(
        lat: Double,
        lon: Double,
    ) = states.entries.firstOrNull { (_, rings) -> rings.count { it.contains(lon * 100000, lat * 100000) } % 2 == 1 }?.key

    fun resolve(
        lat: Double,
        lon: Double,
        accuracy: Float,
    ): String? {
        if (!accuracy.isFinite() || accuracy !in 0f..200f) return null
        val center = at(lat, lon) ?: return null
        // Leave a margin for map generalization and position uncertainty at borders.
        val dy = (accuracy + 150) / 111000.0
        val dx = dy / cos(Math.toRadians(lat))
        return center.takeIf {
            at(lat + dy, lon) == it && at(lat - dy, lon) == it && at(lat, lon + dx) == it && at(lat, lon - dx) == it
        }
    }
}

/** Only sample the already enabled head-unit GPS. No location history or network requests. */
internal class HudRegion(
    private val context: Context,
) {
    private val boundaries by lazy { StateBoundaries(context) }
    private var lastCheck = -5000L
    private var expires = 0L
    private var state: String? = null

    private var lastStatus = ""

    private fun status(reason: String) {
        if (reason == lastStatus) return
        lastStatus = reason
        logInfo("[HUD_REGION] lookup=$reason", tag = Logger.Tags.NAVI)
    }

    @SuppressLint("MissingPermission")
    @Synchronized
    fun sample(enabled: Boolean): String? {
        val now = SystemClock.elapsedRealtime()
        if (!enabled || !CarGpsFeed.permitted(context)) {
            status(if (enabled) "noPermission" else "disabled")
            state = null
            expires = 0
            return null
        }
        if (now - lastCheck >= 5000) {
            lastCheck = now
            state =
                runCatching {
                    val manager = context.getSystemService(LocationManager::class.java)
                    val fix = manager?.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                    if (fix == null) status("noFix")
                    fix?.let { resolve(it, now) }
                }.onFailure { status("unavailable") }.getOrNull()
        }
        if (now >= expires && state != null) status("stale")
        return state.takeIf { now < expires }
    }

    internal fun resolve(
        fix: Location,
        now: Long,
    ): String? {
        val time = fix.elapsedRealtimeNanos / 1000000L
        if (!fix.hasAccuracy() || time <= 0 || now - time !in 0L..15000L) {
            status("staleOrInvalid")
            return null
        }
        expires = time + 15000
        val code = boundaries.resolve(fix.latitude, fix.longitude, fix.accuracy)
        status(if (code == null) "uncertainOrOutside" else "resolved")
        return code
    }
}
