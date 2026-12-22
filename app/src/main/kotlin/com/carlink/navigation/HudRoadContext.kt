package com.carlink.navigation

import com.carlink.logging.Logger
import com.carlink.logging.logInfo
import org.json.JSONObject

/** Owned by OcbmNavigationFeed under its lock. Keep evidence scoped to a route and a live index. */
internal class HudRoadContext {
    private val pending = mutableSetOf<Int>()
    private val received = mutableSetOf<Int>()
    private val afterPresent = mutableSetOf<Int>()
    private var index: Int? = null
    private var current: String? = null
    private var count: Int? = null
    private var lastReport = ""
    private var sequence = 0

    fun clear() {
        pending.clear()
        received.clear()
        afterPresent.clear()
        index = null
        count = null
        current = null
        lastReport = ""
        sequence = 0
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
            lastReport = ""
            sequence++
            index = live
        }
        if (obj.has("currentRoadName")) current = obj.optString("currentRoadName")
        return reset
    }

    // The phone can send replacement maneuvers BEFORE the summary announces a new route.
    // Keep only records from this burst, including an unchanged approach at the start.
    private fun invalidate() {
        received.retainAll(pending)
        afterPresent.retainAll(pending)
        current = null
        lastReport = ""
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
        pending.add(step.index)
        received.add(step.index)
        if (obj.has("afterManeuverRoadName")) afterPresent.add(step.index) else afterPresent.remove(step.index)
        return replacement
    }

    fun preview(route: Map<Int, Iap2ManeuverData>) {
        if (!com.carlink.BuildConfig.DEBUG) return
        val results = route.values.map { decision(it, route).diagnostic }
        logInfo("[HUD_BATCH] cached=${route.size} received=${received.size} after=${afterPresent.size}", tag = Logger.Tags.NAVI)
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
        return HudJunction.localize(HudRoad.decide(step.instructionText, hints), step, route)
    }

    fun artwork(
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
    ): String? {
        val choice = decision(step, route)
        if (choice.diagnostic != lastReport) {
            val update = lastReport.isNotEmpty()
            logInfo("[HUD_ROUTE] step=$sequence update=$update ${choice.diagnostic}", tag = Logger.Tags.NAVI)
            lastReport = choice.diagnostic
        }
        return choice.artwork
    }
}
