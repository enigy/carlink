package com.carlink.media

import android.content.Context
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.edit
import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import com.carlink.logging.logWarn
import com.carlink.media.WheelRoutingWatch.HintResult
import com.carlink.ui.WheelRoutingHint

/**
 * [WheelRoutingWatch.Host] on the head unit. The live session is read through the lambdas each time it is needed, so a
 * new session instance (the media service restarted) is followed, and no Context is kept past its session. [parked] is
 * the live drive monitor's word that the car is parked, false when not known: the hint pops up only then.
 */
internal class WheelRoutingHost(
    private val context: () -> Context?,
    private val sessionControllers: () -> List<String>,
    private val gate: () -> Boolean,
    private val parked: () -> Boolean,
) : WheelRoutingWatch.Host {
    /** The persisted flag once read: only ever set, so it can be kept. */
    private var routed: Boolean? = null

    override fun log(line: String) = logInfo(line, tag = Logger.Tags.SWC)

    override fun warn(line: String) = logWarn(line, tag = Logger.Tags.SWC)

    override fun pressCounts(): Boolean = gate()

    override fun controllers(): List<String> = sessionControllers()

    override fun hudServiceInstalled(): Boolean {
        val pm = context()?.packageManager ?: return false
        return runCatching { pm.getPackageInfo(WheelRoutingWatch.HUD_SERVICE, 0) }.isSuccess
    }

    override fun routedBefore(): Boolean {
        routed?.let { return it }
        val p = prefs() ?: return false
        return p.getBoolean(KEY_ROUTED, false).also { routed = it }
    }

    override fun rememberRouted() {
        if (routedBefore()) return
        val p = prefs() ?: return
        p.edit { putBoolean(KEY_ROUTED, true) }
        routed = true
    }

    /** Anything thrown while posting is a post that failed: its cause is logged here, and the episode's line is still logged, saying so. */
    override fun postHint(): HintResult =
        runCatching { context()?.let { WheelRoutingHint.post(it, parked = parked()) } }
            .onFailure { logWarn("hint post failed: ${it.javaClass.simpleName}: ${it.message}", tag = Logger.Tags.SWC) }
            .getOrNull() ?: HintResult.FAILED

    override fun cancelHint() {
        context()?.let { WheelRoutingHint.cancel(it) }
    }

    private fun prefs(): SharedPreferences? = context()?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private companion object {
        // PERSISTENCE CONTRACT: renaming either orphans the stored flag, and the hint waits for a routed press again.
        const val PREFS = "carlink_wheel_routing"
        const val KEY_ROUTED = "hud_service_routed"
    }
}

/**
 * Where [WheelRoutingWatch] runs: the main looper, the session's application looper, where its callbacks arrive. What runs
 * through here is guarded, the window closes included: observe-only, whatever the watch throws is logged and stays here.
 * Uncaught on the main looper it would end the process, and CarPlay with it.
 */
internal object WheelRoutingThread {
    private val handler = Handler(Looper.getMainLooper())

    val scheduler = WheelRoutingWatch.Scheduler { delayMs, action -> handler.postDelayed({ guarded(action) }, delayMs) }

    /** Runs [block] there: at once when already on it, else posted. */
    fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) guarded(block) else handler.post { guarded(block) }
    }

    private fun guarded(block: () -> Unit) {
        runCatching(block).onFailure { logWarn("watch failed: ${it.javaClass.simpleName}: ${it.message}", tag = Logger.Tags.SWC) }
    }
}

/**
 * [SWC] The start-of-run line: the versions of the car's media services that route a wheel press, and the head unit's
 * boot count, so a drive log shows what the car ran when presses stopped being routed. Binder calls: off the main thread.
 */
internal object CarMediaServices {
    /** The HUD service first, the one the watch follows. Each is in the manifest's <queries>, or it would read "not installed". */
    val PACKAGES = listOf(WheelRoutingWatch.HUD_SERVICE, "com.gm.car.media.gmcarmediaservice", "com.gm.gmaudio.server", "com.android.car.media")

    /**
     * Logs [line]. Called at every STREAMING edge, on IO: one line per CarPlay session, so each drive log has it however
     * long the process lives (ignition off only suspends the head unit). By STREAMING a drive log, when switched on, is
     * recording, since MainActivity starts it before CarlinkManager exists; not when the session is built, which at boot
     * is the media service's doing, before any drive log records. A line that can't be read logs nothing.
     */
    fun log(context: Context) {
        runCatching { line(context) }.getOrNull()?.let { logInfo(it, tag = Logger.Tags.SWC) }
    }

    fun line(context: Context): String {
        val pm = context.packageManager
        val versions =
            PACKAGES.joinToString(", ") { pkg ->
                runCatching { pm.getPackageInfo(pkg, 0) }.fold(
                    onSuccess = { "$pkg ${it.versionName ?: "unknown"} (${it.longVersionCode})" },
                    onFailure = { if (it is PackageManager.NameNotFoundException) "$pkg not installed" else "$pkg unknown" },
                )
            }
        val boots = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT) }.getOrNull()
        return "car media services: $versions; boot count ${boots ?: "unknown"}"
    }
}
