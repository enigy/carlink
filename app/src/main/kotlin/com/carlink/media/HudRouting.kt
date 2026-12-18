package com.carlink.media

/** Controller presence, a routed command and visible text are three different observations. */
internal class HudRouting {
    private var since = -1L
    private var waiting = false
    private var routed: Boolean? = null

    @Synchronized fun reset(now: Long) {
        since = now
        routed = null
        waiting = false
    }

    @Synchronized fun arm(now: Long) {
        reset(now)
        waiting = true
    }

    // A press already in the pairing window when Check was tapped cannot verify the request.
    @Synchronized fun verdict(
        gm: Boolean,
        firstAt: Long,
    ): Boolean {
        if (firstAt < since) return false
        val requested = waiting
        waiting = false
        routed = gm
        since = firstAt
        return requested
    }

    @Synchronized fun describe(
        attached: Boolean,
        installed: Boolean,
    ): String {
        if (!installed && !attached) return "GM HUD service unavailable on this head unit."
        val state = if (attached) "GM HUD attached." else "GM HUD not attached."
        val action =
            when {
                waiting -> "Skip a song with the steering wheel to check routing."
                !attached || routed == false -> "While parked, reselect Carlink in the truck’s audio sources, then skip a song."
                routed == true -> "Last skip routed through GM. Check the title on the HUD."
                else -> "Use a steering-wheel skip to check routing."
            }
        val detail = if (routed == false) " Last skip used a raw key." else ""
        return "$state$detail $action"
    }
}
