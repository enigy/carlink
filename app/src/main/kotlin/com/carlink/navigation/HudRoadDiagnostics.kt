package com.carlink.navigation

/** Read-only view of the live route evidence. Keep the previous decision only for this step. */
internal class HudRoadDiagnostics(
    private val received: Set<Int>,
    private val afterPresent: Set<Int>,
    private val afterNull: Set<Int>,
    private val classes: Map<Int, String>,
) {
    private var lastReport = ""
    private var ambiguous = false

    fun reset() {
        lastReport = ""
        ambiguous = false
    }

    fun sample(
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
        choice: HudRoad.Decision,
        regionKnown: Boolean,
    ): String? {
        val detail = choice.ambiguity?.let { " $it ${evidenceReport(step, route, regionKnown)}" }.orEmpty()
        val report = choice.diagnostic + detail
        if (report == lastReport) return null
        val resolved = ambiguous && choice.ambiguity == null && step.exitInfo == null && step.cpManeuverType != 8
        ambiguous = choice.ambiguity != null
        val update = lastReport.isNotEmpty()
        lastReport = report
        return "update=$update $report" + if (resolved) " resolved=true" else ""
    }

    private fun evidenceReport(
        step: Iap2ManeuverData,
        route: Map<Int, Iap2ManeuverData>,
        regionKnown: Boolean,
    ): String {
        val after =
            when {
                step.index !in received -> "pending"
                step.index in afterNull -> "null"
                step.index !in afterPresent -> "missing"
                step.postManeuverRoadName.isBlank() -> "empty"
                else -> "value"
            }
        val previous = route[step.index - 1]
        val prior =
            when {
                step.index == 0 -> "first"
                previous == null || previous.index !in received -> "pending"
                previous.exitInfo != null || previous.cpManeuverType == 8 -> "excluded_exit"
                else -> "received"
            }
        val fields = classes[step.index] ?: "pending"
        val next = route[step.index + 1]?.takeIf { it.index in received }
        val repeat = HudRoad.repeatEvidence(step, next)
        return "afterField=$after priorStep=$prior classFields=$fields regionKnown=$regionKnown nextRepeat=$repeat"
    }
}
