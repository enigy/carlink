package com.carlink.ui.settings

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Settings › Vehicle › Limit features while driving (Limit CarPlay while driving until 10-29). On (the
 * default): when Android says the truck is being driven (UX restrictions, which GM derives from gear and
 * speed), Carlink tells CarPlay to limit its UI, and CarPlay hides the keyboard and shortens lists; the
 * music card holds its lyrics back too (owner, 10-29). Off: CarPlay is never told, so it stays as it is
 * when parked, for a passenger using it on the move (asked for 2026-10-23), and lyrics show. Turning it
 * off takes accepting a warning in Settings. Apps that limit themselves while driving (Messages) still do.
 *
 * Kept per iPhone ([DriverProfiles]), like the Cluster settings: [reload] switches to the active
 * driver's file when an iPhone identifies itself, and a new iPhone starts with the limit on.
 */
class CarPlayLimitStore private constructor(
    context: Context,
    /** The driver whose file this is ([DriverProfiles.View.other]), or null for the active driver's: the shared instance. */
    private val mac: String? = null,
) {
    @Volatile private var prefs = open(context)
    private val state = MutableStateFlow(read(prefs))

    val flow: StateFlow<Boolean> = state.asStateFlow()

    /** Whether CarPlay is told to limit its UI while driving. */
    val limitWhileDriving: Boolean get() = state.value

    fun setLimitWhileDriving(on: Boolean) {
        prefs.edit().putBoolean(KEY_LIMIT, on).apply()
        state.value = on
    }

    /** The active driver changed: read their setting. */
    fun reload(context: Context) {
        prefs = open(context)
        state.value = read(prefs)
    }

    private fun open(context: Context): SharedPreferences = context.applicationContext.getSharedPreferences(DriverProfiles.fileName(context, PREFS_NAME, mac), Context.MODE_PRIVATE)

    private fun read(p: SharedPreferences): Boolean = p.getBoolean(KEY_LIMIT, true)

    companion object {
        // PERSISTENCE CONTRACT: renaming either orphans the stored choice. Profiles add "@<mac>" to
        // the file name ([DriverProfiles]).
        internal const val PREFS_NAME = "carlink_carplay_limit"
        private const val KEY_LIMIT = "limit_while_driving"

        @Volatile private var instance: CarPlayLimitStore? = null

        @androidx.annotation.VisibleForTesting
        internal fun resetForTest() {
            instance = null
        }

        fun get(context: Context): CarPlayLimitStore =
            instance ?: synchronized(this) {
                instance ?: CarPlayLimitStore(context).also { instance = it }
            }

        /** What Settings edits: the shared store, or another iPhone's while parked ([DriverProfiles.edit]). */
        fun of(
            context: Context,
            view: DriverProfiles.View,
        ): CarPlayLimitStore = view.other?.let { CarPlayLimitStore(context, it.mac) } ?: get(context)
    }
}
