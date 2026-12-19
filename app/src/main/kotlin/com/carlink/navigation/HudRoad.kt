package com.carlink.navigation

/** Recover a shield only for a whole route-and-direction instruction. Never infer a state from a number. */
internal object HudRoad {
    private val bare =
        Regex(
            """(?i)^(Merge[\p{Zs}]+onto[\p{Zs}]+)?([1-9][0-9]{0,2})[\p{Zs}]+(North|South|East|West)$""",
        )
    private val signed =
        Regex(
            """(?i)^(Interstate|I|US|U\.S\.|GA|SR|State Route|State Highway|Highway|Hwy)[\p{Zs}\p{Pd}]+([1-9][0-9]{0,2})(?:[\p{Zs}]+(North|South|East|West|N|S|E|W))?$""",
        )

    fun resolve(
        instruction: String,
        after: String = "",
        previous: String = "",
    ): String? {
        val match = bare.matchEntire(instruction.trim()) ?: return null
        val (action, number, direction) = match.destructured
        val current = prefix(after, number, direction, false)
        val prior = if (action.isNotEmpty()) prefix(previous, number, direction, true) else null
        val label = current ?: prior ?: "Hwy"
        return "$action$label $number $direction"
    }

    private fun prefix(
        road: String,
        number: String,
        direction: String,
        requireDirection: Boolean,
    ): String? {
        val (label, route, bearing) = signed.matchEntire(road.trim())?.destructured ?: return null
        if (number != route) return null
        if (bearing.isEmpty()) return label.takeUnless { requireDirection }
        return label.takeIf { direction.startsWith(bearing, ignoreCase = true) }
    }
}
