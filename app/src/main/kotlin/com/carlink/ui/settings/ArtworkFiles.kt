package com.carlink.ui.settings

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.carlink.car.DrivingState
import com.carlink.ui.components.CarlinkDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.roundToInt

/** Only read explicitly named files from Carlink's own media directories. Removable volumes first. */
internal object ArtworkFiles {
    private const val LIMIT = 12 * 1024 * 1024

    @Suppress("DEPRECATION")
    fun find(
        context: Context,
        name: String,
    ): File? = find(context.externalMediaDirs.filterNotNull().reversed(), name)

    fun find(
        folders: List<File>,
        name: String,
    ): File? =
        folders.firstNotNullOfOrNull { folder ->
            listOf("png", "jpg", "jpeg").map { File(folder, "$name.$it") }.firstOrNull { it.isFile }
        }

    fun decode(
        file: File,
        logo: Boolean,
    ): Bitmap {
        val length = file.length()
        require(length in 1..LIMIT.toLong())
        val bytes = ByteArray(length.toInt())
        file.inputStream().buffered().use { java.io.DataInputStream(it).readFully(bytes) }
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(ByteBuffer.wrap(bytes))) { decoder, info, _ ->
            require(info.mimeType == "image/png" || info.mimeType == "image/jpeg")
            val w = info.size.width
            val h = info.size.height
            require(w in 1..16384 && h in 1..16384 && w.toLong() * h <= 64_000_000L)
            val scale = minOf(1.0, (if (logo) 1024.0 else 2880.0) / w, (if (logo) 512.0 else 1440.0) / h)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize((w * scale).roundToInt().coerceAtLeast(1), (h * scale).roundToInt().coerceAtLeast(1))
        }
    }

    fun write(
        target: File,
        bitmap: Bitmap?,
        parked: () -> Boolean,
    ): Boolean {
        if (bitmap == null) return parked() && (target.delete() || !target.exists())
        val temp = File.createTempFile("artwork", ".tmp", target.parentFile)
        return try {
            val encoded = temp.outputStream().buffered().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
            encoded && parked() && temp.renameTo(target)
        } finally {
            temp.delete()
        }
    }
}

private fun applyArtwork(
    context: Context,
    logo: Boolean,
    present: Boolean,
) {
    val store = LoadingAppearanceStore.get(context)
    store.refresh(logo, present)
    if (logo) {
        if (present || store.state.mark == Mark.CUSTOM) {
            store.set(store.state.copy(mark = if (present) Mark.CUSTOM else Mark.ORIGINAL))
        }
    } else {
        val scenes = BackgroundLogoStore.get(context)
        if (present || scenes.current == BackgroundLogoConfig.IMPORTED) {
            scenes.set(if (present) BackgroundLogoConfig.IMPORTED else BackgroundLogoConfig.DEFAULT)
        }
    }
}

private class ImportState(
    val context: Context,
    val logo: Boolean,
    val scope: kotlinx.coroutines.CoroutineScope,
) {
    val store = LoadingAppearanceStore.get(context)
    val name = if (logo) "logo" else "background"
    var preview by mutableStateOf<Bitmap?>(null)
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
    var confirm by mutableStateOf(false)

    fun read() {
        if (busy || !DrivingState.parked.value) return
        busy = true
        scope.launch {
            val result =
                withContext(Dispatchers.IO) {
                    runCatching { ArtworkFiles.find(context, name)?.let { ArtworkFiles.decode(it, logo) } }
                }
            preview = result.getOrNull()
            message =
                when {
                    result.isFailure -> "Cannot read $name. Use a PNG or JPEG up to 12 MB and 64 megapixels."
                    preview == null -> "No $name found. Check the drive, folder and filename."
                    else -> "Preview your $name before saving."
                }
            busy = false
        }
    }

    fun save(bitmap: Bitmap?) {
        if (busy || !DrivingState.parked.value) return
        busy = true
        scope.launch {
            withContext(kotlinx.coroutines.NonCancellable) {
                val ok =
                    withContext(Dispatchers.IO) {
                        runCatching { ArtworkFiles.write(store.file(logo), bitmap) { DrivingState.parked.value } }.getOrDefault(false)
                    }
                if (ok) applyArtwork(context, logo, bitmap != null)
                preview = null
                message =
                    when {
                        !ok -> "Could not update $name. Park and try again."
                        bitmap == null -> "Custom $name removed."
                        else -> "Custom $name saved on this device."
                    }
                busy = false
            }
        }
    }
}

@Composable
internal fun ArtworkImport(logo: Boolean) {
    val context = LocalContext.current.applicationContext
    val parked by DrivingState.parked.collectAsState()
    val scope = rememberCoroutineScope()
    val state = remember(logo, parked) { ImportState(context, logo, scope) }
    state.Controls(parked)
}

@Composable
private fun ImportState.Controls(parked: Boolean) {
    val exists = store.has(logo)
    val hint = "Copy $name.png or $name.jpg to Android/media/${context.packageName}/ on your USB drive."
    SettingRow(
        title = if (logo) "Custom logo" else "Custom background",
        subtitle =
            when {
                !parked -> "Park to manage your $name."
                busy -> "Updating $name…"
                message.isEmpty() -> hint
                else -> "$message\n$hint"
            },
    )
    ImportActions(parked, exists)
}

@Composable
private fun ImportState.ImportActions(
    parked: Boolean,
    exists: Boolean,
) {
    val candidate = preview
    if (candidate != null) {
        val scale = if (logo) store.state.size.scale else 1f
        Image(
            candidate.asImageBitmap(),
            "$name preview",
            Modifier.padding(horizontal = 32.dp, vertical = 16.dp).fillMaxWidth().height(156.dp * scale),
            contentScale = ContentScale.Fit,
        )
    }
    DisplayActions {
        if (candidate == null) {
            RowAction(if (exists) "Replace $name" else "Import $name", ::read, enabled = parked && !busy)
            if (exists) RowAction("Remove $name", { confirm = true }, enabled = parked && !busy)
        } else {
            RowAction("Save $name", { save(candidate) }, enabled = parked && !busy)
            RowAction("Cancel", {
                preview = null
                message = ""
            }, enabled = !busy)
        }
    }
    if (confirm) {
        CarlinkDialog(
            title = "Remove custom $name?",
            text = "This deletes only the saved copy in Carlink. The original file stays on your drive.",
            confirmLabel = "Remove",
            onConfirm = {
                confirm = false
                save(null)
            },
            onDismiss = { confirm = false },
            confirmEnabled = parked,
        )
    }
}
