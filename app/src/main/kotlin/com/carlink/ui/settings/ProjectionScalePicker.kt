package com.carlink.ui.settings

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

private enum class ScaleMode(
    override val label: String,
) : Labelled {
    NATIVE("Native"),
    OTHER("Other"),
}

/** Null selects Native. Other can pass through 100% without closing the slider mid-drag. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ProjectionScalePicker(
    custom: ProjectionScale?,
    editable: Boolean,
    onChange: (ProjectionScale?) -> Unit,
) {
    val scale = custom ?: ProjectionScale.NATIVE
    val mode = if (custom == null) ScaleMode.NATIVE else ScaleMode.OTHER
    SettingRow(title = "Projection scale", subtitle = "Higher percentages make controls smaller. Changes apply on reconnection.") {
        Text("${scale.percent}%", style = SettingsStyle.RowTitle, color = MaterialTheme.colorScheme.primary)
    }
    ChoiceRow(
        options = ScaleMode.entries,
        selected = mode,
        onSelect = { onChange(if (it == ScaleMode.NATIVE) null else scale) },
        available = { editable },
        modifier = Modifier.padding(horizontal = 32.dp),
    )
    if (custom != null) {
        val scales = ProjectionScale.entries
        SettingsSlider(SliderLabel("Projection scale", "${custom.percent}%"), custom.percent, scales.first().percent..scales.last().percent step 5, editable) {
            onChange(ProjectionScale.fromPercent(it))
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(scales.first().label, style = SettingsStyle.RowSubtitle)
            Text("100%", style = SettingsStyle.RowSubtitle)
            Text(scales.last().label, style = SettingsStyle.RowSubtitle)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun SettingsSlider(
    label: SliderLabel,
    value: Int,
    range: IntProgression,
    editable: Boolean,
    onChange: (Int) -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    Slider(
        value = value.toFloat(),
        onValueChange = { onChange(it.roundToInt()) },
        valueRange = range.first.toFloat()..range.last.toFloat(),
        steps = (range.last - range.first) / range.step - 1,
        enabled = editable,
        interactionSource = interactions,
        thumb = {
            SliderDefaults.Thumb(interactionSource = interactions, enabled = editable, thumbSize = DpSize(8.dp, 44.dp))
        },
        track = { state ->
            SliderDefaults.Track(sliderState = state, enabled = editable, modifier = Modifier.height(36.dp))
        },
        modifier =
            Modifier.fillMaxWidth().padding(horizontal = 32.dp).heightIn(min = 72.dp).semantics {
                contentDescription = label.title
                stateDescription = label.value
            },
    )
}

internal data class SliderLabel(
    val title: String,
    val value: String,
)
