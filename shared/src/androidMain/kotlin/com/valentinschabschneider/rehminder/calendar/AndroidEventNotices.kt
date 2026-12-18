package com.valentinschabschneider.rehminder.calendar

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import androidx.core.app.NotificationCompat
import com.valentinschabschneider.rehminder.shared.R
import com.valentinschabschneider.rehminder.domain.Reminder
import org.jetbrains.compose.resources.getString
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.calendar_channel
import rehminder.shared.generated.resources.calendar_removed

private const val CHANNEL = "calendar"

class AndroidEventNotices(private val context: Context) : EventNotices {
    private val notifications = context.getSystemService(NotificationManager::class.java)

    override suspend fun reminderRemoved(reminder: Reminder) {
        val channel = NotificationChannel(CHANNEL, getString(Res.string.calendar_channel), NotificationManager.IMPORTANCE_LOW)
        notifications.createNotificationChannel(channel)
        val open = PendingIntent.getActivity(
            context,
            0,
            context.packageManager.getLaunchIntentForPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.fawn))
            .setContentTitle(reminder.displayTitle)
            .setContentText(getString(Res.string.calendar_removed))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        // Its own tag, so that it stays when the reminder's own notification is hidden.
        notifications.notify("calendar-${reminder.id}", 0, notification)
    }
}
