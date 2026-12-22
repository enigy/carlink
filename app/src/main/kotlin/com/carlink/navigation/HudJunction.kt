package com.carlink.navigation

/** State-specific artwork requires independent evidence. SR numbers repeat across states. */
internal object HudJunction {
    // Georgia DOT I-575 strip map, Exit 7. Require the signed approach, merge, exit
    // and continuous SR-92 evidence. Never classify based on a route number alone.
    private val state = Regex("""(?i)^SR[\p{Pd}\p{Zs}]+92(?=$|\p{Zs})""")
    private val approach = Regex("""(?i)^(?:I|Interstate)[\p{Pd}\p{Zs}]+575\p{Zs}+(North|South|N|S)$""")
    private val merge = Regex("""(?i)^Merge onto 575\p{Zs}+(North|South)$""")
    private val exit = Regex("""(?i)^(?:Exit )?7$""")

    fun localize(
        decision: HudRoad.Decision,
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
    ): HudRoad.Decision {
        val cue = decision.artwork ?: step.instructionText
        if (!state.containsMatchIn(cue) || !connected(step.index, route)) return decision
        val report = decision.diagnostic.substringAfter(" after=", "")
        return HudRoad.Decision(state.replaceFirst(cue, "GA 92"), "source=junction family=GA after=$report")
    }

    private fun connected(
        index: Int,
        route: Map<Int, Iap2ManeuverData>,
    ): Boolean {
        for (i in index downTo index - 2) {
            val step = route[i] ?: return false
            if (!state.containsMatchIn(step.postManeuverRoadName)) return false
            if (step.exitInfo != null) return exit.matches(step.exitInfo) && signedApproach(route[i - 2], route[i - 1])
        }
        return false
    }

    private fun signedApproach(
        prior: Iap2ManeuverData?,
        ramp: Iap2ManeuverData?,
    ): Boolean {
        if (prior == null || ramp == null || !state.containsMatchIn(ramp.postManeuverRoadName)) return false
        val bearing = approach.matchEntire(HudRoad.previousRoad(prior)) ?: return false
        val direction = merge.matchEntire(ramp.instructionText) ?: return false
        return bearing.groupValues[1].first().equals(direction.groupValues[1].first(), ignoreCase = true)
    }
}
