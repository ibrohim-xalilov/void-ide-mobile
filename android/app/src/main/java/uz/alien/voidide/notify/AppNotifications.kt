package uz.alien.voidide.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import uz.alien.voidide.R

/**
 * Notification channels and builders with the app's small icons:
 *  - [general]: ordinary notifications, static "V_" (res/drawable/ic_notification.xml);
 *  - [running]: a background service (e.g. a bot), "V_" with a blinking cursor
 *    (res/drawable/ic_notification_running.xml).
 */
object AppNotifications {
    const val CHANNEL_GENERAL = "general"
    const val CHANNEL_RUNNING = "running"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_GENERAL, context.getString(R.string.channel_general),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ),
                // Low: an ongoing service should not ring
                NotificationChannel(
                    CHANNEL_RUNNING, context.getString(R.string.channel_running),
                    NotificationManager.IMPORTANCE_LOW,
                ),
            ),
        )
    }

    fun general(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_GENERAL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(ContextCompat.getColor(context, R.color.brand_orange))

    fun running(context: Context): NotificationCompat.Builder =
        NotificationCompat.Builder(context, CHANNEL_RUNNING)
            .setSmallIcon(R.drawable.ic_notification_running)
            .setColor(ContextCompat.getColor(context, R.color.brand_orange))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
}
