package com.carlink.navigation

import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import org.json.JSONObject

/** Owned by OcbmNavigationFeed under its lock. Keep evidence scoped to a route and a live index. */
internal class HudRoadContext {
    private var transitions = HudTransitions()
    private val classes = mutableMapOf<Int, String>()
    private val pending = mutableSetOf<Int>()
    private val received = mutableSetOf<Int>()
    private val afterPresent = mutableSetOf<Int>()
    private val afterNull = mutableSetOf<Int>()
    private var index: Int? = null
    private var current: String? = null
    private var count: Int? = null
    internal val diagnostics = HudRoadDiagnostics(received, afterPresent, afterNull, classes)
    var region: String? = null
    private var sequence = 0

    fun clear() {
        transitions = HudTransitions()
        classes.clear()
        pending.clear()
        received.clear()
        afterPresent.clear()
        afterNull.clear()
        index = null
        count = null
        current = null
        diagnostics.reset()
        sequence = 0
        region = null
    }

    fun guidance(
        obj: JSONObject,
        live: Int?,
    ): Boolean {
        val total = if (obj.has("maneuverTotalCount")) obj.optInt("maneuverTotalCount") else count
        val backwards = live != null && live < (index ?: live)
        val reset = backwards || (count != null && count != total)
        if (reset) invalidate()
        pending.clear()
        count = total
        if (index != live) {
            current = null
            diagnostics.reset()
            sequence++
            index = live
        }
        if (obj.has("currentRoadName")) current = obj.optString("currentRoadName").takeUnless { obj.isNull("currentRoadName") }
        return reset
    }

    // The phone can send replacement maneuvers BEFORE the summary announces a new route.
    // Keep only records from this burst, including an unchanged approach at the start.
    private fun invalidate() {
        transitions = HudTransitions()
        classes.keys.retainAll(pending)
        received.retainAll(pending)
        afterPresent.retainAll(pending)
        afterNull.retainAll(pending)
        current = null
        diagnostics.reset()
    }

    fun retain(route: MutableMap<Int, Iap2ManeuverData>) {
        route.keys.retainAll(received)
    }

    fun record(
        step: Iap2ManeuverData,
        old: Iap2ManeuverData?,
        obj: JSONObject,
    ): Boolean {
        // Reusing an index for another instruction can indicate a reroute.
        val replacement = old != null && old.instructionText != step.instructionText && step.index in received
        if (replacement) invalidate()
        classes[step.index] = transitions.classification(obj)
        pending.add(step.index)
        received.add(step.index)
        if (!obj.isNull("afterManeuverRoadName")) afterPresent.add(step.index) else afterPresent.remove(step.index)
        if (obj.has("afterManeuverRoadName") && obj.isNull("afterManeuverRoadName")) {
            afterNull.add(step.index)
        } else {
            afterNull.remove(step.index)
        }
        return replacement
    }

    fun observe(
        obj: JSONObject,
        route: Map<Int, Iap2ManeuverData>,
    ) {
        val live = index ?: return
        val motion = TurnAlert.motion(android.os.SystemClock.elapsedRealtime())
        val fields = classes[live] ?: "pending"
        val step = route[live]
        val sample = HudTransitions.Step(step?.cpManeuverType, step?.postManeuverRoadName?.takeIf { live in afterPresent })
        val report = transitions.observe(obj, live, sample, fields, motion) ?: return
        logInfo("[HUD_TRANSITION] step=$sequence $report", tag = Logger.Tags.NAVI)
    }

    fun preview(route: Map<Int, Iap2ManeuverData>) {
        val empty = afterPresent.count { route[it]?.postManeuverRoadName.isNullOrBlank() }
        val stats = "after=${afterPresent.size} empty=$empty missing=${received.size - afterPresent.size}"
        logInfo("[HUD_BATCH] cached=${route.size} received=${received.size} $stats", tag = Logger.Tags.NAVI)
        if (!com.carlink.BuildConfig.DEBUG) return
        val results = route.values.map { decision(it, route).diagnostic }
        results.distinct().filter { !it.startsWith("source=original family=other") }.forEach {
            logInfo("[HUD_PREVIEW] $it", tag = Logger.Tags.NAVI)
        }
    }

    private fun decision(
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
    ): HudRoad.Decision {
        val previous = route[step.index - 1]
        val prior = previous?.takeIf { it.index in received && it.exitInfo == null && it.cpManeuverType != 8 }
        val hints =
            HudRoad.Hints(
                after = step.postManeuverRoadName.takeIf { step.index in afterPresent },
                current = current.takeIf { step.index == index },
                prior = prior?.let(HudRoad::previousRoad),
                continuing = step.cpManeuverType == 3 || step.cpManeuverType == 5,
                exit = step.exitInfo != null || step.cpManeuverType == 8,
            )
        val choice = HudRoad.decide(step.instructionText, hints)
        val localized = HudJunction.localize(choice, step, route)
        return StateRoad.localize(localized, step.instructionText, region)
    }

    fun artwork(
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
    ): String? {
        val choice = decision(step, route)
        val report = diagnostics.sample(step, route, choice, region != null)
        if (report != null) {
            logInfo("[HUD_ROUTE] step=$sequence $report", tag = Logger.Tags.NAVI)
        }
        return choice.artwork
    }
}
