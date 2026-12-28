package com.carlink.navigation

/** Only a complete numbered cue can borrow a road family. No inference from geography or digits. */
internal object HudRoad {
    private val bare = Regex("""(?i)^(Merge onto |Stay on )?([1-9][0-9]{0,2})(?: (North|South|East|West)( (?:to|towards?) .{1,120})?)?$""")
    private val signed =
        Regex(
            """(?i)^(?:Merge onto |Stay on )?(Interstate|I|US|U\.S\.|${StateRoad.prefix}|SR|State Route|State Highway|Highway|Hwy)""" +
                """[ \p{Pd}]+([1-9][0-9]{0,3})(?: (North|South|East|West|N|S|E|W))?$""",
        )
    private val spaces = Regex("""\p{Zs}+""")

    data class Hints(
        val after: String? = null,
        val prior: String? = null,
        val current: String? = null,
        val continuing: Boolean = false,
        val exit: Boolean = false,
    )

    data class Decision(
        val artwork: String?,
        val diagnostic: String,
        val ambiguity: String? = null,
    )

    private data class Route(
        val label: String,
        val number: String,
        val bearing: String,
    ) {
        fun sameDirection(target: Route) = compare(target) == label && bearing.isNotEmpty() && target.bearing.isNotEmpty()

        fun compare(target: Route): String =
            when {
                number != target.number -> "different"
                bearing.isNotEmpty() && target.bearing.isNotEmpty() && bearing.first() != target.bearing.first() -> "opposite"
                else -> label
            }
    }

    private fun normalized(value: String) = spaces.replace(value.trim(), " ")

    private fun parse(value: String?): Route? {
        val (prefix, number, bearing) = signed.matchEntire(normalized(value ?: return null))?.destructured ?: return null
        val label =
            StateRoad.code(prefix.uppercase()) ?: when (prefix.uppercase()) {
                "INTERSTATE", "I" -> "I"
                "US", "U.S." -> "US"
                "HIGHWAY", "HWY" -> "Hwy"
                else -> "SR"
            }
        return Route(label, number, bearing.uppercase())
    }

    fun resolve(
        instruction: String,
        after: String = "",
        previous: String = "",
    ): String? = decide(instruction, Hints(after, previous)).artwork

    fun previousRoad(step: Iap2ManeuverData): String =
        if (parse(step.instructionText) != null || parse(step.postManeuverRoadName) == null) {
            step.instructionText
        } else {
            step.postManeuverRoadName
        }

    private fun evidence(
        value: String?,
        target: Route?,
    ): String {
        if (value == null) return "absent"
        if (value.isBlank()) return "empty"
        val route = parse(value) ?: return "unsigned"
        return target?.let { route.compare(it) } ?: route.label
    }

    fun decide(
        instruction: String,
        hints: Hints,
    ): Decision {
        val text = normalized(instruction)
        val match = bare.matchEntire(text)
        val explicit = parse(text)
        val target = match?.let { Route("", it.groupValues[2], it.groupValues[3].uppercase()) } ?: explicit
        val report = "after=${evidence(hints.after, target)} current=${evidence(hints.current, target)} prior=${evidence(hints.prior, target)}"
        if (match == null || hints.exit) {
            val source = if (hints.exit) "exit" else "original"
            return Decision(null, "source=$source family=${explicit?.label ?: "other"} $report")
        }
        val (action, number, direction) = match.destructured
        val suffix = match.groupValues[4]
        val (label, source) = choose(requireNotNull(target), action, hints)
        val artwork = label?.let { "$action$it $number $direction$suffix".trimEnd() }
        val ambiguity =
            if (source == "unconfirmed" || source == "conflict") {
                explain(action, target, hints, source)
            } else {
                null
            }
        return Decision(artwork, "source=$source family=${label ?: "text"} $report", ambiguity)
    }

    // Emit only fixed categories. Eligibility differs for a merge, a continuation and a turn.
    private fun explain(
        action: String,
        target: Route,
        hints: Hints,
        source: String,
    ): String {
        val merge = action.equals("Merge onto ", true)
        val continuing = !merge && (action.equals("Stay on ", true) || hints.continuing)
        val context =
            when {
                merge -> "merge"
                continuing -> "continue"
                else -> "turn"
            }
        val reason =
            when {
                source == "conflict" && parse(hints.after) != null -> "after_conflict"
                source == "conflict" -> "current_conflict"
                else -> missingReason(context, target, hints)
            }
        return "context=$context reason=$reason"
    }

    private fun missingReason(
        context: String,
        target: Route,
        hints: Hints,
    ): String {
        val prior = parse(hints.prior)
        val signedCurrent = parse(hints.current) != null
        return when {
            context == "turn" && (prior != null || signedCurrent) -> "turn_requires_after"
            prior != null && prior.number != target.number -> "prior_number"
            prior != null && (target.bearing.isEmpty() || prior.bearing.isEmpty()) -> "prior_direction_missing"
            prior != null -> "prior_direction_conflict"
            context == "merge" && signedCurrent -> "merge_excludes_current"
            !hints.after.isNullOrBlank() -> "after_unclassified"
            else -> "no_signed_evidence"
        }
    }

    // Diagnostic only. A repeated instruction can describe a different physical turn.
    fun repeatEvidence(
        step: Iap2ManeuverData,
        next: Iap2ManeuverData?,
    ): String {
        if (next == null || next.index != step.index + 1) return "unknown"
        if (next.exitInfo != null || next.cpManeuverType == 8) return "exit"
        if (step.cpManeuverType != next.cpManeuverType) return "different_type"
        val cue = normalized(step.instructionText)
        if (!cue.equals(normalized(next.instructionText), ignoreCase = true)) return "different_cue"
        return compareRepeat(cue, next.postManeuverRoadName)
    }

    private fun compareRepeat(
        cue: String,
        after: String,
    ): String {
        val match = bare.matchEntire(cue) ?: return "unsigned"
        val target = Route("", match.groupValues[2], match.groupValues[3].uppercase())
        val signedNext = parse(after) ?: return "unsigned"
        return if (signedNext.sameDirection(target)) {
            "match_${signedNext.label}"
        } else if (signedNext.compare(target) == signedNext.label) {
            "direction_missing"
        } else {
            signedNext.compare(target)
        }
    }

    private fun choose(
        target: Route,
        action: String,
        hints: Hints,
    ): Pair<String?, String> {
        val after = parse(hints.after)
        val fallback = if (target.bearing.isEmpty()) null else "Hwy"
        val merge = action.equals("Merge onto ", true)
        if (after != null) return chooseAfter(target, after, merge, hints.prior, fallback)
        val continuing = !merge && (action.equals("Stay on ", true) || hints.continuing)
        val current = parse(hints.current)
        val prior = parse(hints.prior)
        if (continuing && current != null) {
            return if (current.compare(target) == current.label) current.label to "current" else fallback to "conflict"
        }
        val previous = prior?.takeIf { it.sameDirection(target) }
        return when {
            (merge || continuing) && previous != null -> previous.label to "prior"
            else -> fallback to "unconfirmed"
        }
    }

    private fun chooseAfter(
        target: Route,
        after: Route,
        merge: Boolean,
        previous: String?,
        fallback: String?,
    ): Pair<String?, String> {
        // A merge can already name the next road. Never override an opposite bearing on the same route.
        if (after.compare(target) == after.label) return after.label to "after"
        if (merge && after.number != target.number) {
            val prior = parse(previous)
            if (prior?.sameDirection(target) == true) return prior.label to "approach"
        }
        return fallback to "conflict"
    }
}
