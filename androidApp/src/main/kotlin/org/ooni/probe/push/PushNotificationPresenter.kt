package org.ooni.probe.push

import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.ui.graphics.toArgb
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import co.touchlab.kermit.Logger
import ooniprobe.composeapp.generated.resources.Notification_AnnouncementsChannelName
import ooniprobe.composeapp.generated.resources.Res
import org.jetbrains.compose.resources.getString
import org.ooni.probe.MainActivity
import org.ooni.probe.data.models.PushMessage
import org.ooni.probe.shared.R
import org.ooni.probe.ui.primaryLight

/**
 * Shows push messages as system notifications. Tapping one opens [MainActivity] with
 * [ACTION_OPEN_PUSH_MESSAGE], which runs the message action.
 */
class PushNotificationPresenter(
    private val context: Context,
) {
    private val notificationManager = NotificationManagerCompat.from(context)

    suspend fun show(message: PushMessage) {
        if (!canPostNotifications()) {
            Logger.i { "Push message ${message.id} not shown: notifications are not allowed" }
            return
        }
        createChannelIfNeeded()

        val notification = NotificationCompat
            .Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.notification_icon)
            .setColor(primaryLight.toArgb())
            .setContentTitle(message.title)
            .setContentText(message.body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message.body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent(message))
            .build()

        notificationManager.notify(NOTIFICATION_TAG, message.id.hashCode(), notification)
    }

    private fun canPostNotifications(): Boolean {
        if (!notificationManager.areNotificationsEnabled()) return false
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    private suspend fun createChannelIfNeeded() {
        notificationManager.createNotificationChannel(
            NotificationChannelCompat
                .Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_DEFAULT)
                .setName(getString(Res.string.Notification_AnnouncementsChannelName))
                .build(),
        )
    }

    private fun openIntent(message: PushMessage): PendingIntent =
        PendingIntent.getActivity(
            context,
            message.id.hashCode(),
            Intent(context, MainActivity::class.java)
                .setAction(ACTION_OPEN_PUSH_MESSAGE)
                .putExtra(EXTRA_MESSAGE_ID, message.id)
                .putExtra(EXTRA_ACTION, message.action.value)
                .putExtra(EXTRA_TARGET, message.target),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    companion object {
        // Also referenced by the FCM manifest in src/fullOoni
        const val CHANNEL_ID = "announcements"
        const val ACTION_OPEN_PUSH_MESSAGE = "org.ooni.probe.action.OPEN_PUSH_MESSAGE"
        const val EXTRA_MESSAGE_ID = "push_message_id"
        const val EXTRA_ACTION = "push_action"
        const val EXTRA_TARGET = "push_target"
        private const val NOTIFICATION_TAG = "push"
    }
}
