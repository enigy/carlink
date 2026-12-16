package com.carlink.ui.settings

import android.content.Context
import com.carlink.logging.logInfo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.pow
import kotlin.math.roundToInt

/** Integer steps keep neutral exact. Gamma is applied to encoded RGB before contrast and lift. */
internal data class VideoColor(
    val gamma: Int = 100,
    val contrast: Int = 100,
    val brightness: Int = 0,
) {
    val neutral get() = gamma == 100 && contrast == 100 && brightness == 0

    fun gray(code: Int): Int {
        val curved = (code / 255.0).pow(100.0 / gamma)
        val result = (curved - 0.5) * contrast / 100 + 0.5 + brightness / 100.0
        return (result.coerceIn(0.0, 1.0) * 255).roundToInt()
    }
}

internal class VideoColorStore(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences("carlink_video_color", Context.MODE_PRIVATE)
    val flow =
        MutableStateFlow(
            VideoColor(
                prefs.getInt("gamma", 100).coerceIn(70, 130),
                prefs.getInt("contrast", 100).coerceIn(60, 140),
                prefs.getInt("brightness", 0).coerceIn(-20, 20),
            ),
        )

    fun save(
        context: Context,
        color: VideoColor,
    ) {
        if (!canEditDisplayNow(context)) return
        prefs
            .edit()
            .putInt("gamma", color.gamma)
            .putInt("contrast", color.contrast)
            .putInt("brightness", color.brightness)
            .apply()
        flow.value = color
        logInfo("[VIDEO_COLOR] saved $color", tag = "UI")
    }

    companion object {
        private var instance: VideoColorStore? = null

        @Synchronized
        fun get(context: Context): VideoColorStore = instance ?: VideoColorStore(context).also { instance = it }
    }
}
