// Author: jrs04d (Carlink 4.05 contribution)
package com.carlink.ui.settings

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

internal enum class Brightness(
    override val label: String,
    val alpha: Float,
) : Labelled {
    DIM("50%", 0.5f),
    SOFT("75%", 0.75f),
    ORIGINAL("100%", 1f),
}

internal enum class Mark(
    override val label: String,
) : Labelled {
    ORIGINAL("Carlink"),
    NONE("Hidden"),
    CUSTOM("My logo"),
}

internal enum class LogoSize(
    override val label: String,
    val scale: Float,
) : Labelled {
    SMALL("Small", 0.7f),
    MEDIUM("Medium", 1f),
    LARGE("Large", 1.2f),
}

internal data class LoadingAppearance(
    val light: Brightness = Brightness.ORIGINAL,
    val blur: Boolean = true,
    val animate: Boolean = true,
    val mark: Mark = Mark.ORIGINAL,
    val size: LogoSize = LogoSize.MEDIUM,
)

/** Keep display preferences and read existing private images from earlier versions. */
internal class LoadingAppearanceStore(
    context: Context,
) {
    private val prefs = context.getSharedPreferences("appearance403", Context.MODE_PRIVATE)
    private val folder = context.filesDir

    internal fun file(logo: Boolean) = File(folder, if (logo) "loading-logo.png" else "loading-photo.png")

    private var hasLogo by mutableStateOf(file(true).isFile)
    private var hasPhoto by mutableStateOf(file(false).isFile)
    var revision by mutableStateOf(0)
        private set

    fun refresh(
        logo: Boolean,
        present: Boolean,
    ) {
        if (logo) hasLogo = present else hasPhoto = present
        revision++
    }

    var state by mutableStateOf(
        LoadingAppearance(
            savedOption(prefs.getString("light", null), Brightness.ORIGINAL),
            prefs.getBoolean("blur", true),
            prefs.getBoolean("animate", true),
            savedOption(prefs.getString("mark", null), Mark.ORIGINAL).takeIf { it != Mark.CUSTOM || hasLogo } ?: Mark.ORIGINAL,
            savedOption(prefs.getString("size", null), LogoSize.MEDIUM),
        ),
    )
        private set

    fun set(next: LoadingAppearance) {
        prefs
            .edit()
            .putString("light", next.light.name)
            .putString("mark", next.mark.name)
            .putString("size", next.size.name)
            .putBoolean("blur", next.blur)
            .putBoolean("animate", next.animate)
            .apply()
        state = next
    }

    fun has(logo: Boolean) = if (logo) hasLogo else hasPhoto

    @Synchronized
    fun load(
        logo: Boolean,
        width: Int,
    ): ImageBitmap? =
        runCatching {
            val path = file(logo).path
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
            opts.inSampleSize = sampleSize(opts.outWidth, opts.outHeight, width)
            opts.inJustDecodeBounds = false
            BitmapFactory.decodeFile(path, opts)?.asImageBitmap()
        }.getOrNull()

    companion object {
        // Keep portrait and very wide private images within a four-megapixel decode budget.
        internal fun sampleSize(
            w: Int,
            h: Int,
            targetWidth: Int,
        ): Int {
            var sample = 1
            while (w / sample / 2 >= targetWidth.coerceAtLeast(1) || (w.toLong() / sample + 1) * (h.toLong() / sample + 1) > 4_194_304L) {
                sample *= 2
            }
            return sample
        }

        @Volatile private var instance: LoadingAppearanceStore? = null

        @androidx.annotation.VisibleForTesting
        internal fun resetForTest() {
            instance = null
        }

        fun get(context: Context) =
            instance ?: synchronized(this) {
                instance ?: LoadingAppearanceStore(context.applicationContext).also { instance = it }
            }
    }
}

@Composable
internal fun importedImage(
    logo: Boolean,
    width: Int,
): ImageBitmap? {
    val store = LoadingAppearanceStore.get(LocalContext.current)
    return produceState<ImageBitmap?>(null, logo, width, store.revision) {
        value = withContext(Dispatchers.IO) { store.load(logo, width) }
    }.value
}

@Composable
internal fun AppearanceOptions() {
    val store = LoadingAppearanceStore.get(LocalContext.current)
    val options = store.state
    SettingsGroup {
        ArtworkImport(false)
        ChoiceSetting("Background brightness", Brightness.entries, options.light, { store.set(store.state.copy(light = it)) })
        ChoiceSetting("Loading logo", Mark.entries.filter { it != Mark.CUSTOM || store.has(true) }, options.mark, { store.set(store.state.copy(mark = it)) })
        if (options.mark == Mark.CUSTOM) {
            importedImage(true, 560)?.let {
                Image(it, "Logo preview", Modifier.fillMaxWidth().height(112.dp * options.size.scale), contentScale = ContentScale.Fit)
            }
        }
        ArtworkImport(true)
        if (options.mark != Mark.NONE) {
            ChoiceSetting("Logo size", LogoSize.entries, options.size, { store.set(store.state.copy(size = it)) })
        }
        SwitchRow("Blur settings background", "Keep text legible over the selected picture.", options.blur, { store.set(store.state.copy(blur = it)) })
        SwitchRow("Startup animations", "Animate the Carlink logo, loading text, transition and scene effects.", options.animate, { store.set(store.state.copy(animate = it)) })
    }
}
