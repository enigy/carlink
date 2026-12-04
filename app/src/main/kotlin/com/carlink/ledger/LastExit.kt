package com.carlink.ledger

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.Context
import android.os.Build

/**
 * Why Carlink's process before this one ended, as Android tells it (ApplicationExitInfo), for an app start's record in the
 * connect ledger: an app start after a crash, a kill for memory or a stop by the driver reads apart from one after a cold
 * boot. Only its reason, as a code ([reasonCode]), and the system's own description are kept: not its pid, time, process
 * state, trace or anything it wrote. The system writes its descriptions in lower case ("remove task", "stop <package>");
 * one that isn't short lower-case plain text with no address or long number in it ([cleanDescription]) is left out, so no
 * name rides in one.
 */
data class LastExit(
    /** ApplicationExitInfo's reason as a lower-case code ("low_memory", "crash"), "reason_<n>" for one this Carlink doesn't know. */
    val reason: String,
    /** The system's description of it ("remove task"), when it gave one that passes [cleanDescription]. */
    val description: String? = null,
) {
    companion object {
        /** At most this long, a description is kept. */
        const val MAX_DESCRIPTION = 100

        private val REASON = Regex("[a-z][a-z0-9_]{0,39}")

        // Lower-case letters, digits, spaces and a little punctuation: no capitals, no '@', no quotes.
        private val PLAIN = Regex("[a-z0-9 .,:;()/_'=+#-]{1,$MAX_DESCRIPTION}")

        // `[-:]`, never `[:-]`: Android's ICU engine reads a class opening with `[:` as a POSIX property and throws (LogRedactor).
        private val ADDRESS = Regex("([0-9a-f]{2}[-:]){5}[0-9a-f]{2}")
        private val HEX_RUN = Regex("[0-9a-f]{12}")

        // Nine digits or more: a phone number, not a pid or a count.
        private val LONG_NUMBER = Regex("[0-9]{9,}")

        /** What no description may hold, plain or not: an address, a serial's run of hex, a phone number. */
        private val REFUSED = listOf(ADDRESS, HEX_RUN, LONG_NUMBER)

        /** ApplicationExitInfo.REASON_* as a code, by value: the constants after API 32 would be lint's InlinedApi. */
        @Suppress("CyclomaticComplexMethod") // one line per reason Android defines
        fun reasonCode(reason: Int): String =
            when (reason) {
                0 -> "unknown"
                1 -> "exit_self"
                2 -> "signaled"
                3 -> "low_memory"
                4 -> "crash"
                5 -> "crash_native"
                6 -> "anr"
                7 -> "initialization_failure"
                8 -> "permission_change"
                9 -> "excessive_resource_usage"
                10 -> "user_requested"
                11 -> "user_stopped"
                12 -> "dependency_died"
                13 -> "other"
                14 -> "freezer"
                15 -> "package_state_change"
                16 -> "package_updated"
                else -> "reason_$reason"
            }

        /** Whether [code] has a reason code's form, as a stored record is read back. */
        fun isReason(code: String): Boolean = REASON.matches(code)

        /** [text] on one line, when it is short lower-case plain text with no address or long number in it; else null. */
        fun cleanDescription(text: String?): String? {
            val t = text?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
            if (!PLAIN.matches(t) || REFUSED.any { it.containsMatchIn(t) }) return null
            return t
        }

        /** The exit Android last recorded for this package, read once for the process's app start; null when it has none. */
        @SuppressLint("ObsoleteSdkInt") // minSdk 32 has it; the guard keeps the call safe should minSdk ever go below 30
        fun read(context: Context): LastExit? {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
            val am = context.getSystemService(ActivityManager::class.java) ?: return null
            val last = runCatching { am.getHistoricalProcessExitReasons(context.packageName, 0, 1).firstOrNull() }.getOrNull() ?: return null
            return LastExit(reasonCode(last.reason), cleanDescription(last.description))
        }
    }
}
