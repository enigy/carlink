package com.carlink.ui

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.carlink.MainActivity
import com.carlink.R
import com.carlink.logging.Logger
import com.carlink.logging.logWarn
import com.carlink.media.WheelRoutingWatch.HintResult

/**
 * [SWC] The hint for an episode of the car's HUD service not routing the steering wheel's skips to Carlink
 * ([com.carlink.media.WheelRoutingWatch]): the cluster and HUD have lost the song info. One per episode, taken down when
 * presses are routed again. A tap opens Carlink and clears it; it can be dismissed.
 *
 * Known to be parked, it may pop up (heads-up); moving, or not known to be parked, it goes quietly into the notification
 * list. The caller says which ([post]'s parked): the live drive monitor's word (CarlinkManager.isParked), never
 * DrivingState, which can still say parked after Carlink closed while parked and reopened while moving. Only ever a
 * notification: no screen of Carlink's comes up over CarPlay for it.
 */
object WheelRoutingHint {
    /** The hint's words, here only. */
    const val TITLE = "Song info missing from the cluster/HUD"
    const val TEXT =
        "Pick Carlink in the car's audio sources. If the songs still don't show, park and hold the steering wheel's End Call button for about 20 seconds to restart the radio."

    /** Moving or not known to be parked: no pop-up, no sound. */
    const val QUIET_CHANNEL_ID = "wheel_routing_quiet"

    /** Parked: it may pop up. */
    const val HEADS_UP_CHANNEL_ID = "wheel_routing_heads_up"
    const val NOTIFICATION_ID = 2121

    /**
     * Posts it, heads-up only when [parked]: known to be parked as it posts, false when not known. With notifications off
     * for Carlink, or its channel blocked, nothing shows. A notify that throws is a post that failed, its cause logged.
     */
    fun post(
        context: Context,
        parked: Boolean,
    ): HintResult {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return HintResult.FAILED
        if (!allowed(context)) return HintResult.NOTIFICATIONS_OFF
        val headsUp = parked
        val channelId = if (headsUp) HEADS_UP_CHANNEL_ID else QUIET_CHANNEL_ID
        createChannels(manager)
        if (manager.getNotificationChannel(channelId)?.importance == NotificationManager.IMPORTANCE_NONE) return HintResult.NOTIFICATIONS_OFF
        val open =
            PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        val notification =
            NotificationCompat
                .Builder(context, channelId)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(TITLE)
                .setContentText(TEXT)
                .setStyle(NotificationCompat.BigTextStyle().bigText(TEXT))
                .setPriority(if (headsUp) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_LOW)
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
        return runCatching { manager.notify(NOTIFICATION_ID, notification) }
            .onFailure { logWarn("hint post failed: ${it.javaClass.simpleName}: ${it.message}", tag = Logger.Tags.SWC) }
            .fold(onSuccess = { HintResult.POSTED }, onFailure = { HintResult.FAILED })
    }

    fun cancel(context: Context) {
        runCatching { context.getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
    }

    /** Notifications on for Carlink and, from Android 13, the permission granted (Android 12L, the head unit's, has none to grant). */
    private fun allowed(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled() &&
            (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            )

    private fun createChannels(manager: NotificationManager) {
        manager.createNotificationChannel(
            NotificationChannel(QUIET_CHANNEL_ID, "Song info on the cluster/HUD, while driving", NotificationManager.IMPORTANCE_LOW),
        )
        manager.createNotificationChannel(
            NotificationChannel(HEADS_UP_CHANNEL_ID, "Song info on the cluster/HUD", NotificationManager.IMPORTANCE_HIGH),
        )
    }
}
