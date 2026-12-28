package com.carlink.navigation

import android.content.Context
import android.content.pm.ApplicationInfo
import com.carlink.cluster.ClusterNavigation
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/** Owned by the primary cluster session. Distance ticks reuse the active image. */
internal class HudSigns(
    private val context: Context,
    private val scope: CoroutineScope,
    private val refresh: () -> Unit,
) {
    companion object {
        // A soft target, not a vehicle limit. Only replace an existing word boundary.
        private const val ROW_TARGET = 22
        private val routePrefix = Regex("""(?i)(?:^| )(?:exit|i|us|u\.s\.|${StateRoad.prefix}|sr|route|highway|hwy|interstate)$""")

        /** Only report the shape of the submitted cue. Never include street names or provider URIs. */
        fun diagnostic(
            state: NavigationState,
            sent: String?,
        ): String {
            val source = state.stepCue.orEmpty()
            val path =
                when {
                    sent.isNullOrEmpty() -> "empty"
                    sent.startsWith("content://") && ".hudsign/" in sent -> "image"
                    sent != source && '\n' in sent -> "wrap"
                    else -> "plain"
                }
            return "[HUD_CUE] path=$path length=${source.length} inputLF=${'\n' in source} outputLF=${sent?.contains('\n') == true} " +
                "type=${state.maneuverType} next=${state.nextManeuverType}"
        }

        fun wrap(text: String): String {
            if (text.length <= ROW_TARGET || text.length > 160 || text.any { it.isISOControl() }) return text
            val split =
                text.indices
                    .filter { i ->
                        text[i] == ' ' &&
                            i >= 5 &&
                            i <= text.length - 6 &&
                            !text[i - 1].isWhitespace() &&
                            !text[i + 1].isWhitespace() &&
                            text[i + 1] !in "·/," &&
                            !routePrefix.containsMatchIn(text.take(i))
                    }.minByOrNull { i ->
                        // GM accepts a literal LF in one plain cue. Keep the destination together.
                        val fits = i <= ROW_TARGET && text.length - i - 1 <= ROW_TARGET
                        if (fits && text.startsWith("toward ", i + 1, ignoreCase = true)) -1 else kotlin.math.abs(text.length - 2 * i)
                    } ?: return text
            return text.replaceRange(split, split + 1, "\n")
        }

        fun supported(context: Context): Boolean =
            runCatching {
                val app = context.packageManager.getApplicationInfo(HudSignProvider.DOMAIN, 0)
                app.enabled && app.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0
            }.getOrDefault(false)
    }

    private val available = supported(context)
    private var key: Pair<String, SignOptions>? = null
    private var frame: HudFrame? = null
    private var task: Job? = null
    private var deadline: Job? = null
    private var pending = false
    private var prepared: HudArtwork? = null
    private var unavailable = false

    fun clear() {
        deadline?.cancel()
        deadline = null
        pending = false
        prepared = null
        task?.cancel()
        task = null
        key = null
        HudSignProvider.active.compareAndSet(frame, null)
        frame = null
    }

    /** Start composition during the cluster debounce. No provider timeout until the URI is sent. */
    fun prepare(
        text: String?,
        artworkCue: String? = null,
    ) {
        if (!available || unavailable || text == null) {
            clear()
            return
        }
        val options = SignOptions.read(ClusterNavigation.prefs(context))
        val imageText = if (options.roads) artworkCue ?: text else text
        val next = imageText to options
        if (key == next) return
        clear()
        key = next
        if (!options.roads && !options.exits) return
        pending = true
        task =
            scope.launch {
                val result =
                    withContext(Dispatchers.Default) {
                        runCatching { HudArtwork.render(imageText, options) }
                            .onFailure { signLog("plain fallback ${it.javaClass.simpleName}") }
                            .getOrNull()
                    }
                if (key != next || !pending) return@launch
                prepared = result
                pending = false
                if (deadline != null) {
                    deadline?.cancel()
                    deadline = null
                    refresh()
                }
            }
    }

    /** Null for a non-null cue means defer this trip. Never submit the plain cue as a placeholder. */
    fun cue(
        text: String?,
        artworkCue: String? = null,
    ): String? {
        prepare(text, artworkCue)
        if (!available || text == null) return text
        if (pending) {
            waitForArtwork()
            return null
        }
        prepared?.let {
            prepared = null
            publish(it, text)
        }
        return frame?.takeUnless { it.failed }?.uri ?: wrap(text)
    }

    // A flash tick or a reconnect can beat the usual 200 ms debounce. Bound the wait
    // and keep text for this key if rendering stalls, even if the worker finishes later.
    private fun waitForArtwork() {
        if (deadline != null) return
        deadline =
            scope.launch {
                delay(100)
                if (!pending) return@launch
                pending = false
                task?.cancel()
                deadline = null
                signLog("render deadline, using text")
                refresh()
            }
    }

    private fun publish(
        artwork: HudArtwork,
        text: String,
    ) {
        val image = HudFrame("content://${context.packageName}.hudsign/${UUID.randomUUID()}", artwork)
        frame = image
        HudSignProvider.active.set(image)
        val source = if (key?.first != text) "route" else "cue"
        signLog("ready families=${artwork.families} text=${artwork.percent}% pixels=${artwork.pixels} source=$source")
        task =
            scope.launch {
                delay(3000)
                if (frame === image && (!image.written || image.failed)) {
                    disable()
                    refresh()
                }
            }
    }

    fun disable() {
        signLog("image delivery unavailable, using plain text for this session")
        unavailable = true
        clear()
    }
}
