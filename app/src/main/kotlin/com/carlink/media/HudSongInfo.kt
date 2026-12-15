package com.carlink.media

import android.content.Context
import android.media.session.MediaController
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.media.MediaMetadata as PlatformMetadata

/** Compare the player's title with the Android session. Neither proves the HUD rendered it. */
@UnstableApi
internal class HudSongInfo(
    private val context: Context,
    private val log: (String) -> Unit,
) {
    private var sequence = 0L

    // Called on the application looper after the 500 ms routing verdict, or after a manual request.
    // Truck titles arrived ~1.2 s after a press. Report the latest state if presses overlap.
    fun checkPublication(
        scope: CoroutineScope,
        session: MediaSession,
        player: Player,
        reason: String,
    ) {
        val id = ++sequence
        val initial = player.mediaMetadata.title?.toString()
        val token = session.platformToken
        val prefix = "[SWC] check=$id reason=$reason session=${System.identityHashCode(session)}"
        log("$prefix scheduled")
        scope.launch(Dispatchers.Main) {
            delay(READBACK_DELAY_MS)
            runCatching {
                val expected = player.mediaMetadata.title?.toString()
                val display = player.mediaMetadata.displayTitle?.toString()
                // Fetch the platform metadata (potentially including artwork) off the playback looper.
                val actual =
                    withContext(Dispatchers.IO) {
                        val metadata = MediaController(context, token).metadata
                        metadata?.getString(PlatformMetadata.METADATA_KEY_TITLE) to
                            metadata?.getString(PlatformMetadata.METADATA_KEY_DISPLAY_TITLE)
                    }
                val changed = expected != player.mediaMetadata.title?.toString()
                val controllers = session.connectedControllers
                val gm = controllers.count { it.packageName == WheelRoutingWatch.HUD_SERVICE }
                log(
                    "$prefix title=${match(expected, actual.first)} display=${match(display, actual.second)} " +
                        "changedSinceRequest=${initial != expected} changedDuringRead=$changed superseded=${id != sequence} " +
                        "playing=${player.isPlaying} gmEntries=$gm controllers=${controllers.size}",
                )
            }.onFailure { if (isActive) log("$prefix unavailable=${it.javaClass.simpleName}") }
        }
    }

    private fun match(
        expected: String?,
        actual: String?,
    ): String =
        when {
            expected.isNullOrBlank() -> "noTrack"
            actual.isNullOrBlank() -> "missing"
            expected == actual -> "match"
            else -> "different"
        }

    private companion object {
        const val READBACK_DELAY_MS = 1300L
    }
}
