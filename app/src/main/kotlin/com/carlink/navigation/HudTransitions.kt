package com.carlink.navigation

import org.json.JSONObject

/** Per-session observations of the JSON that actually reached Carlink. Never serialize payloads. */
internal class HudTransitions {
    private var index: Int? = null
    private var expected: String? = null
    private var previousAfter: String? = null
    private var previousType: Int? = null
    private var previousCurrent: String? = null
    private var last = ""
    private var fromType: Int? = null
    private val classes = listOf("roadClass", "roadType", "routeType", "routeClass", "shieldType", "stateCode", "roadSign")

    fun classification(obj: JSONObject): String = classes.filter { obj.has(it) && !obj.isNull(it) }.joinToString("+").ifEmpty { "none" }

    private fun presence(text: String?) =
        when {
            text == null -> "absent"
            text.isBlank() -> "empty"
            else -> "value"
        }

    private fun comparison(current: String?): String =
        when {
            current.isNullOrBlank() || expected.isNullOrBlank() -> "unknown"
            current.trim().equals(expected?.trim(), true) -> "same"
            else -> "different"
        }

    data class Step(
        val type: Int?,
        val after: String?,
    )

    fun observe(
        obj: JSONObject,
        live: Int,
        step: Step,
        fields: String,
        motion: String,
    ): String? {
        val changed = live != index
        if (changed) {
            expected = previousAfter.takeIf { index == live - 1 }
            fromType = previousType
        }
        val current = obj.optString("currentRoadName").takeUnless { obj.isNull("currentRoadName") }
        val after = step.after
        val details =
            "motion=$motion type=${step.type ?: "pending"} current=${presence(current)} " +
                "after=${presence(after)} priorMatch=${comparison(current)} guidanceClass=${classification(obj)} maneuverClass=$fields"
        val sameRoads = previousCurrent == current && previousAfter == after
        if (!changed && last == details && sameRoads) return null
        val event =
            when {
                index == null -> "start"
                !changed -> "update"
                index == live - 1 -> "advance"
                else -> "jump"
            }
        val report =
            "event=$event fromType=${fromType ?: "none"} $details " +
                "currentChanged=${index != null && previousCurrent != current} afterChanged=${index != null && previousAfter != after}"
        index = live
        previousType = step.type
        previousCurrent = current
        previousAfter = after
        last = details
        return report
    }
}
