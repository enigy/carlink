package com.carlink.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.carlink.av.VideoCodecs
import com.carlink.car.DrivingState
import com.carlink.ui.components.OnSettingsHidden
import com.carlink.util.PanelGeometry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ProjectionControls(
    native: PanelGeometry,
    onApply: (LayoutConfig) -> Unit,
) {
    val context = LocalContext.current
    val saved by LayoutStore.get(context).flow.collectAsState()
    val editable = displayEditingEnabled()
    var draft by remember(saved) { mutableStateOf(saved) }
    val savedCustom = saved.scale.takeUnless { it == ProjectionScale.NATIVE }
    var custom by remember(saved) { mutableStateOf(savedCustom) }
    OnSettingsHidden {
        draft = saved
        custom = savedCustom
    }
    val layout = saved.defaults()
    val choices = projectionChoices(native, layout)
    SectionLabel("CarPlay projection")
    SettingsGroup {
        ProjectionScalePicker(custom, editable) {
            custom = it
            draft = draft.copy(scale = it ?: ProjectionScale.NATIVE)
        }
        SettingRow(title = "Maximum frame rate", subtitle = "Automatic follows the display. The phone chooses the delivered frame rate.")
        ChoiceRow(options = FrameLimit.entries, selected = draft.frameLimit, onSelect = {
            draft = draft.copy(frameLimit = it)
        }, modifier = Modifier.padding(horizontal = 32.dp), available = {
            editable &&
                choices[draft.copy(frameLimit = it)]?.let { p -> p.reason == null } == true
        })
        CodecControls(draft, choices, editable) { draft = draft.copy(codec = it) }
        val selection = choices[draft]
        val status = projectionStatus(choices, draft, editable)
        SettingRow(title = "Requested video", subtitle = status)
        DisplayActions {
            ApplyAndRestartButton(enabled = editable && draft != saved && selection != null && selection.reason == null) {
                if (canEditDisplayNow(context)) onApply(draft)
            }
            RowAction("Restore defaults", onClick = {
                if (canEditDisplayNow(context)) {
                    custom = null
                    draft = layout
                    if (saved != layout) onApply(layout)
                }
            }, enabled = editable && (draft != layout || saved != layout))
        }
    }
}

@Composable
private fun projectionChoices(
    native: PanelGeometry,
    layout: LayoutConfig,
): Map<LayoutConfig, Projection> {
    val choices by androidx.compose.runtime.key(native, layout) {
        produceState<Map<LayoutConfig, Projection>>(emptyMap(), native, layout) {
            value =
                withContext(Dispatchers.Default) {
                    val entries =
                        ProjectionScale.entries.flatMap { scale ->
                            FrameLimit.entries.flatMap { limit ->
                                CodecChoice.entries.map { codec -> layout.copy(scale = scale, frameLimit = limit, codec = codec) }
                            }
                        }
                    val cache = mutableMapOf<Triple<Int, Int, Int>, VideoCodecs.Capabilities>()
                    entries.associateWith { config ->
                        ProjectionResolver.resolve(native, config) { w, h, rate ->
                            cache.getOrPut(Triple(w, h, rate)) { VideoCodecs.probe(w, h, rate) }
                        }
                    }
                }
        }
    }
    return choices
}

private fun projectionStatus(
    choices: Map<LayoutConfig, Projection>,
    draft: LayoutConfig,
    editable: Boolean,
): String {
    if (!editable) return "Park to change projection settings."
    val selected = choices[draft] ?: return "Checking display support…"
    if (selected.reason != null) return "${draft.scale.label} unavailable with these settings. ${selected.reason.replace('_', ' ')}."
    return selected.description
}

@Composable
internal fun PlaybackControls(onApply: (LayoutConfig) -> Unit) {
    val saved by LayoutStore.get(LocalContext.current).flow.collectAsState()
    val parked by DrivingState.parked.collectAsState()
    var draft by remember(saved) { mutableStateOf(saved.music) }
    OnSettingsHidden { draft = saved.music }
    SectionLabel("Playback")
    SettingsGroup {
        SettingRow(title = "Music buffer", subtitle = "Default 80 ms. Higher targets can add delay. Adaptive varies from 40 to 160 ms.")
        Column(Modifier.padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            MusicBuffer.entries.chunked(3).forEach { group ->
                ChoiceRow(options = group, selected = draft, onSelect = { draft = it }, available = { parked })
            }
        }
        DisplayActions(Modifier.padding(top = 20.dp)) {
            ApplyAndRestartButton(enabled = parked && draft != saved.music) {
                if (DrivingState.parked.value) onApply(saved.copy(music = draft))
            }
        }
    }
}

@Composable
private fun CodecControls(
    draft: LayoutConfig,
    choices: Map<LayoutConfig, Projection>,
    editable: Boolean,
    select: (CodecChoice) -> Unit,
) {
    SettingRow(title = "Video codec", subtitle = "The phone chooses the stream. Prefer HEVC can lower Automatic to 30 FPS. H.264 turns off HEVC.")
    ChoiceRow(
        options = CodecChoice.entries,
        selected = draft.codec,
        onSelect = select,
        modifier = Modifier.padding(horizontal = 32.dp),
        available = { editable && choices[draft.copy(codec = it)]?.let { p -> p.reason == null } == true },
    )
}

@Composable
internal fun DisplayActions(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    FlowRow(
        modifier = modifier.padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { content() }
}
