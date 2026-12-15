package com.carlink.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.carlink.car.DrivingState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class CarPlayTheme(
    override val label: String,
) : Labelled {
    VEHICLE("Follow vehicle"),
    LIGHT("Light"),
    DARK("Dark"),
}

internal data class CarPlayAppearance(
    val theme: CarPlayTheme = CarPlayTheme.VEHICLE,
    val darkMaps: Boolean = false,
) {
    fun darkInterface(vehicleDark: Boolean) =
        when (theme) {
            CarPlayTheme.VEHICLE -> vehicleDark
            CarPlayTheme.LIGHT -> false
            CarPlayTheme.DARK -> true
        }

    fun darkMap(vehicleDark: Boolean) = darkMaps || darkInterface(vehicleDark)
}

internal class AppearanceStore(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences("carlink_projection_appearance", Context.MODE_PRIVATE)
    private val state =
        MutableStateFlow(
            CarPlayAppearance(
                CarPlayTheme.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: CarPlayTheme.VEHICLE,
                prefs.getBoolean("dark_maps", false),
            ),
        )
    val flow = state.asStateFlow()

    fun set(value: CarPlayAppearance) {
        if (!DrivingState.parked.value) return
        prefs
            .edit()
            .putString("theme", value.theme.name)
            .putBoolean("dark_maps", value.darkMaps)
            .apply()
        state.value = value
    }
}

@Composable
internal fun AppearanceControls(store: AppearanceStore) {
    val parked by DrivingState.parked.collectAsState()
    val appearance by store.flow.collectAsState()
    SectionLabel("CarPlay appearance")
    SettingsGroup {
        SettingRow(title = "Interface", subtitle = if (parked) "CarPlay receives changes immediately. Carlink keeps the vehicle theme." else "Park to change appearance.")
        ChoiceRow(
            options = CarPlayTheme.entries,
            selected = appearance.theme,
            onSelect = { store.set(appearance.copy(theme = it)) },
            modifier = Modifier.padding(start = 32.dp, end = 32.dp, bottom = 24.dp),
            available = { parked },
        )
        GroupDivider()
        SwitchRow(title = "Always Dark Maps", subtitle = "Request dark maps. Some apps override this.", checked = appearance.darkMaps, enabled = parked, onCheckedChange = {
            store.set(appearance.copy(darkMaps = it))
        })
    }
}
