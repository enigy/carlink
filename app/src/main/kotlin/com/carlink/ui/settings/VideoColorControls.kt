package com.carlink.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.carlink.ui.components.OnSettingsHidden
import java.util.Locale

@Composable
internal fun VideoColorControls() {
    val context = LocalContext.current
    val store = remember { VideoColorStore.get(context) }
    val saved by store.flow.collectAsState()
    val editable = displayEditingEnabled()
    var draft by remember(saved, editable) { mutableStateOf(saved) }
    var open by remember(editable) { mutableStateOf(false) }
    OnSettingsHidden { draft = saved }
    SectionLabel("CarPlay color")
    SettingsGroup {
        SettingRow(
            title = if (saved.neutral) "Original colors" else "Custom colors",
            subtitle = if (editable) "Adjust CarPlay video only. Custom colors use more GPU power." else "Park to adjust colors.",
        ) {
            RowAction(if (open) "Close" else "Calibrate", onClick = {
                if (canEditDisplayNow(context)) {
                    draft = saved
                    open = !open
                }
            }, enabled = editable)
        }
        if (open) {
            GrayPattern(draft)
            ColorSlider(ColorAxis.GAMMA, draft.gamma, editable) { draft = draft.copy(gamma = it) }
            ColorSlider(ColorAxis.CONTRAST, draft.contrast, editable) { draft = draft.copy(contrast = it) }
            ColorSlider(ColorAxis.BRIGHTNESS, draft.brightness, editable) { draft = draft.copy(brightness = it) }
            Row(Modifier.padding(32.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                RowAction("Reset", onClick = {
                    draft = VideoColor()
                    store.save(context, draft)
                }, enabled = editable && (!saved.neutral || !draft.neutral))
                RowAction("Apply colors", onClick = { store.save(context, draft) }, enabled = editable && draft != saved)
            }
        }
    }
}

private enum class ColorAxis(
    val title: String,
    val range: IntProgression,
) {
    GAMMA("Gamma", 70..130 step 5),
    CONTRAST("Contrast", 60..140 step 5),
    BRIGHTNESS("Brightness", -20..20),
}

@Composable
private fun ColorSlider(
    axis: ColorAxis,
    value: Int,
    enabled: Boolean,
    select: (Int) -> Unit,
) {
    val title = axis.title
    val range = axis.range

    fun label(n: Int) = if (axis == ColorAxis.GAMMA) String.format(Locale.US, "%.2f", n / 100.0) else "$n%"
    Row(Modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 20.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = SettingsStyle.RowTitle)
        Text(label(value), style = SettingsStyle.RowTitle, color = MaterialTheme.colorScheme.primary)
    }
    SettingsSlider(SliderLabel(title, label(value)), value, range, enabled, select)
    Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        listOf(range.first, if (range.first < 0) 0 else 100, range.last).forEach { Text(label(it), style = SettingsStyle.RowSubtitle) }
    }
}

internal val graySteps = listOf(0, 4, 8, 12, 16, 24, 32, 64, 96, 128, 160, 192, 223, 235, 239, 243, 247, 251, 255)

@Composable
private fun GrayPattern(draft: VideoColor) {
    Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Android reference above · Adjustment preview below", style = SettingsStyle.RowTitle)
        Canvas(Modifier.fillMaxWidth().height(112.dp)) {
            val w = size.width / graySteps.size
            val h = (size.height - 2.dp.toPx()) / 2
            graySteps.forEachIndexed { index, code ->
                listOf(code, draft.gray(code)).forEachIndexed { row, v ->
                    drawRect(Color(v, v, v), Offset(index * w, row * (h + 2.dp.toPx())), Size(w + 1, h))
                }
            }
        }
        Text("Look for distinct steps near black and white. Raise gamma to lighten midtones. Apply may briefly interrupt video.", style = SettingsStyle.RowSubtitle)
    }
}
