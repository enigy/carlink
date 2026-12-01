package com.carlink.ocbm

import android.content.Context
import com.carlink.link.AdapterUnit

/**
 * The first step of an update in steps the driver confirmed ([FirstStep]), kept across Carlink's restarts: between the
 * steps the adapter restarts into its trial, and the head unit often sleeps or Carlink is restarted (the owner, 1 Dec). One
 * at a time. The install is written only as its hashes ([AdapterUnit.encode]): no serial is stored.
 */
class FirstStepRecord(
    context: Context,
) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** The first step kept; null when none is, or what is kept isn't whole. */
    fun read(): FirstStep? {
        val unit = AdapterUnit.decode(prefs.getString(KEY_UNIT, null)) ?: return null
        val step1 = prefs.getString(KEY_STEP1, null).orEmpty()
        val step2 = prefs.getString(KEY_STEP2, null).orEmpty()
        return if (step1.isEmpty() || step2.isEmpty()) null else FirstStep(unit, step1, step2, prefs.getLong(KEY_SINCE, 0L))
    }

    /** Keep [step], in place of any kept before; null forgets it. */
    fun write(step: FirstStep?) {
        val edit = prefs.edit().clear()
        if (step != null) {
            edit
                .putString(KEY_UNIT, step.unit.encode())
                .putString(KEY_STEP1, step.step1)
                .putString(KEY_STEP2, step.step2)
                .putLong(KEY_SINCE, step.sinceMs)
        }
        edit.apply()
    }

    private companion object {
        // PERSISTENCE CONTRACT: renaming any of these forgets a first step taken, and its second is offered without its line.
        const val PREFS_NAME = "carlink_update_steps"
        const val KEY_UNIT = "unit"
        const val KEY_STEP1 = "step1"
        const val KEY_STEP2 = "step2"
        const val KEY_SINCE = "since_ms"
    }
}
