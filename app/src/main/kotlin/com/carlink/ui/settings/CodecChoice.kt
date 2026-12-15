// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ui.settings

/** OCBM exposes one HEVC capability bit. The phone chooses the actual stream. */
enum class CodecChoice(
    override val label: String,
) : Labelled {
    AUTO("Automatic"),
    HEVC("Prefer HEVC"),
    AVC("H.264"),
    ;

    fun preferLowerRate(
        limit: FrameLimit,
        rate: Int,
        hevcAtRate: Boolean,
        hevcAt30: () -> Boolean,
    ): Boolean = this == HEVC && limit == FrameLimit.AUTO && rate > 30 && !hevcAtRate && hevcAt30()

    fun advertiseHevc(
        hasHevc: Boolean,
        hasAvc: Boolean,
    ) = hasHevc && (this != AVC || !hasAvc)
}
