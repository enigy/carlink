package com.carlink.ui.settings

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import com.carlink.car.DrivingState

/** Global display preferences follow the active phone, even while viewing a different profile. */
internal fun drivingLimitAllowsEdits(
    parked: Boolean,
    limited: Boolean,
): Boolean = parked || !limited

@Composable
internal fun displayEditingEnabled(): Boolean {
    val limited by CarPlayLimitStore.get(LocalContext.current).flow.collectAsState()
    val parked by DrivingState.parked.collectAsState()
    return drivingLimitAllowsEdits(parked, limited)
}

/** Recheck at the tap and just before committing an asynchronous artwork change. */
internal fun canEditDisplayNow(context: Context): Boolean = drivingLimitAllowsEdits(DrivingState.parked.value, CarPlayLimitStore.get(context).limitWhileDriving)
