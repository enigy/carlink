// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ui.settings

enum class MusicBuffer(
    override val label: String,
    val milliseconds: Int,
) : Labelled {
    LOW("40 ms", 40),
    DEFAULT("80 ms", 80),
    STABLE("120 ms", 120),
    MAXIMUM("160 ms", 160),
    ADAPTIVE("Adaptive", 120),
}

internal inline fun <reified T : Enum<T>> savedOption(
    value: String?,
    fallback: T,
): T = enumValues<T>().firstOrNull { it.name == value } ?: fallback
