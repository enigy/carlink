package com.carlink.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.carlink.cluster.ClusterNavigation
import com.carlink.navigation.HudSigns
import com.carlink.navigation.SignOptions

@Composable
internal fun HudSignsGroup(
    mac: String?,
    revision: Int,
    directions: Boolean,
) {
    val context = LocalContext.current
    if (!remember { HudSigns.supported(context) }) return
    val prefs = ClusterNavigation.prefs(context, mac)
    var options by remember(prefs, revision) { mutableStateOf(SignOptions.read(prefs)) }
    val editable = displayEditingEnabled() && directions

    fun save(value: SignOptions) {
        if (directions && canEditDisplayNow(context)) {
            options = value
            value.save(prefs)
        }
    }
    SettingsGroup {
        SwitchRow("Show highway signs", "I-75, US 66 and state routes. SR signs use Car GPS.", options.roads, { save(options.copy(roads = it)) }, enabled = editable)
        GroupDivider()
        SwitchRow("Show exit signs", "Green signs for numbered exits", options.exits, { save(options.copy(exits = it)) }, enabled = editable)
        if (options.roads || options.exits) {
            GroupDivider()
            SwitchRow(
                "Automatically fit long instructions",
                "Shorten highway directions and fit text to the HUD",
                options.fit,
                { save(options.copy(fit = it)) },
                enabled = editable,
            )
            GroupDivider()
            Text("HUD text size   ${options.percent}%", Modifier.padding(start = 32.dp, top = 16.dp), style = SettingsStyle.RowTitle)
            SettingsSlider(SliderLabel("HUD text size", "${options.percent}%"), options.percent, 60..180 step 5, editable) { save(options.copy(percent = it)) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("60%", style = SettingsStyle.RowSubtitle)
                Text("165% default", style = SettingsStyle.RowSubtitle)
                Text("180%", style = SettingsStyle.RowSubtitle)
            }
        }
    }
}
