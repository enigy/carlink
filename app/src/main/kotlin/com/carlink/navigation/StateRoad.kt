package com.carlink.navigation

internal object StateRoad {
    val names =
        mapOf(
            "ALABAMA" to "AL",
            "ALASKA" to "AK",
            "ARIZONA" to "AZ",
            "ARKANSAS" to "AR",
            "CALIFORNIA" to "CA",
            "COLORADO" to "CO",
            "CONNECTICUT" to "CT",
            "DELAWARE" to "DE",
            "FLORIDA" to "FL",
            "GEORGIA" to "GA",
            "HAWAII" to "HI",
            "IDAHO" to "ID",
            "ILLINOIS" to "IL",
            "INDIANA" to "IN",
            "IOWA" to "IA",
            "KANSAS" to "KS",
            "KENTUCKY" to "KY",
            "LOUISIANA" to "LA",
            "MAINE" to "ME",
            "MARYLAND" to "MD",
            "MASSACHUSETTS" to "MA",
            "MICHIGAN" to "MI",
            "MINNESOTA" to "MN",
            "MISSISSIPPI" to "MS",
            "MISSOURI" to "MO",
            "MONTANA" to "MT",
            "NEBRASKA" to "NE",
            "NEVADA" to "NV",
            "NEW HAMPSHIRE" to "NH",
            "NEW JERSEY" to "NJ",
            "NEW MEXICO" to "NM",
            "NEW YORK" to "NY",
            "NORTH CAROLINA" to "NC",
            "NORTH DAKOTA" to "ND",
            "OHIO" to "OH",
            "OKLAHOMA" to "OK",
            "OREGON" to "OR",
            "PENNSYLVANIA" to "PA",
            "RHODE ISLAND" to "RI",
            "SOUTH CAROLINA" to "SC",
            "SOUTH DAKOTA" to "SD",
            "TENNESSEE" to "TN",
            "TEXAS" to "TX",
            "UTAH" to "UT",
            "VERMONT" to "VT",
            "VIRGINIA" to "VA",
            "WASHINGTON" to "WA",
            "WEST VIRGINIA" to "WV",
            "WISCONSIN" to "WI",
            "WYOMING" to "WY",
        )

    // Preserve uppercase postal codes to avoid treating ordinary words such as "in" as Indiana.
    private val codes = "(?-i:${names.values.joinToString("|")})"
    private val full = names.keys.joinToString("|")
    val prefix = "$codes|GA|(?:$full) (?:State Route|State Highway|Route|Highway|SR)"
    private val local =
        Regex(
            """(?i)(?<![\p{L}\p{N}])(?:($full|$codes) )?(?:SR|State Route|State Highway)""" +
                """[\p{Zs}\p{Pd}]+([1-9][0-9]{0,3})(?![\p{L}\p{N}]|[.,][0-9])""",
        )

    fun code(prefix: String): String? = if (prefix in names.values) prefix else names.entries.firstOrNull { prefix.startsWith(it.key + " ") }?.value

    fun localize(
        choice: HudRoad.Decision,
        instruction: String,
        region: String?,
    ): HudRoad.Decision {
        val text = choice.artwork ?: instruction
        if (!local.containsMatchIn(text)) return choice
        val sources = mutableSetOf<String>()
        val localized =
            local.replace(text) { match ->
                val name = match.groupValues[1].uppercase()
                val explicit = names[name] ?: name.takeIf { it in names.values }
                val state = explicit ?: region?.takeIf { it in names.values }
                sources.add(
                    when {
                        explicit != null -> "explicit"
                        state != null -> "gps"
                        else -> "generic"
                    },
                )
                if (state == null) match.value else "$state ${match.groupValues[2]}"
            }
        val artwork = if (text == localized) choice.artwork else localized
        return HudRoad.Decision(artwork, choice.diagnostic + " state=" + sources.joinToString("+"))
    }
}
