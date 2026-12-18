package com.valentinschabschneider.rehminder.alerts

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import com.valentinschabschneider.rehminder.domain.Alert
import com.valentinschabschneider.rehminder.domain.AlertPlatform
import com.valentinschabschneider.rehminder.domain.Reminder
import com.valentinschabschneider.rehminder.ui.rides
import com.valentinschabschneider.rehminder.shared.R
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import org.jetbrains.compose.resources.getString
import rehminder.shared.generated.resources.Res
import rehminder.shared.generated.resources.alert_deadline
import rehminder.shared.generated.resources.alert_get_ready
import rehminder.shared.generated.resources.alert_nudge
import rehminder.shared.generated.resources.alert_warning
import rehminder.shared.generated.resources.alert_leave
import rehminder.shared.generated.resources.alert_leave_ride
import rehminder.shared.generated.resources.alert_start
import rehminder.shared.generated.resources.channel_reminders
import rehminder.shared.generated.resources.channel_ringing
import rehminder.shared.generated.resources.done
import rehminder.shared.generated.resources.later
import rehminder.shared.generated.resources.open_reminder
import rehminder.shared.generated.resources.ring_again

private const val REMINDERS = "reminders"
private const val RINGING = "ringing"

/** Nobody is there when a phone has been ringing for this long. A silent notification stays. */
private val RING_LIMIT = 5.minutes

class AndroidAlerts(private val context: Context) : AlertPlatform {
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private val places = PlaceWatcher(context)

    override suspend fun show(reminder: Reminder, alert: Alert) {
        createChannels()
        val text = getString(
            when {
                reminder.trip != null && alert == Alert.Start -> Res.string.alert_get_ready
                reminder.trip?.mode?.rides == true -> Res.string.alert_leave_ride
                reminder.trip != null -> Res.string.alert_leave
                alert == Alert.Start -> Res.string.alert_start
                alert == Alert.Nudge -> Res.string.alert_nudge
                alert == Alert.Warning -> Res.string.alert_warning
                else -> Res.string.alert_deadline
            },
        )
        if (alert == Alert.Ring) {
            notify(reminder.id, ringing(reminder, text))
            setAlarm(AlertReceiver.silence(context, reminder.id), Clock.System.now() + RING_LIMIT)
        } else {
            val builder = builder(reminder, text, REMINDERS).addSnooze(reminder.id, AlertReceiver.LATER)
            if (alert == Alert.Deadline || alert == Alert.Warning) builder.addOpen(reminder.id)
            // A gentle nudge only brings it back to the top. Everything else may make a sound.
            if (alert == Alert.Nudge && !reminder.nag.loud) builder.setSilent(true)
            notify(reminder.id, builder.build())
        }
    }

    override fun hide(reminderId: String) = notifications.cancel(reminderId, 0)

    override fun wakeUpAt(time: Instant?, rings: Boolean) {
        val wakeUp = AlertReceiver.wakeUp(context)
        when {
            time == null -> alarms.cancel(wakeUp)
            // Exact even in deep sleep, and shown as the next alarm on the lock screen.
            rings -> alarms.setAlarmClock(AlarmManager.AlarmClockInfo(time.toEpochMilliseconds(), openApp()), wakeUp)
            else -> setAlarm(wakeUp, time)
        }
    }

    override suspend fun watchPlaces(reminders: List<Reminder>) = places.watch(reminders)

    /** Looks up the stores for "any Billa" again at the next refresh. */
    fun movedAway() = places.moved()

    /** Keeps the notification of a ringing reminder, but without the sound. */
    suspend fun silence(reminder: Reminder) {
        val ringing = notifications.activeNotifications.any {
            it.tag == reminder.id && it.notification.channelId == RINGING
        }
        if (!ringing) return
        hide(reminder.id)
        val text = getString(Res.string.alert_deadline)
        notify(
            reminder.id,
            builder(reminder, text, REMINDERS).addSnooze(reminder.id, AlertReceiver.LATER).addOpen(reminder.id)
                .setSilent(true).build(),
        )
    }

    private suspend fun ringing(reminder: Reminder, text: String): Notification {
        val screen = RingActivity.intent(context, reminder.id)
        return builder(reminder, text, RINGING)
            .addSnooze(reminder.id, AlertReceiver.RING_AGAIN)
            .addOpen(reminder.id)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setContentIntent(screen)
            .setFullScreenIntent(screen, true)
            .setOngoing(true)
            .build()
            // Repeats the sound until the user reacts.
            .apply { flags = flags or Notification.FLAG_INSISTENT }
    }

    private suspend fun builder(reminder: Reminder, text: String, channel: String) =
        NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.fawn))
            .setContentTitle(reminder.displayTitle)
            .setContentText(text)
            .setContentIntent(openReminder(context, reminder.id))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, getString(Res.string.done), AlertReceiver.action(context, AlertReceiver.DONE, reminder.id))

    private suspend fun NotificationCompat.Builder.addSnooze(id: String, action: String): NotificationCompat.Builder {
        val label = if (action == AlertReceiver.RING_AGAIN) Res.string.ring_again else Res.string.later
        return addAction(0, getString(label), AlertReceiver.action(context, action, id))
    }

    private suspend fun NotificationCompat.Builder.addOpen(id: String) =
        addAction(0, getString(Res.string.open_reminder), openReminder(context, id))

    private fun notify(id: String, notification: Notification) = notifications.notify(id, 0, notification)

    private fun setAlarm(intent: PendingIntent, time: Instant) =
        alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilliseconds(), intent)

    private fun openApp(): PendingIntent {
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        return PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
    }

    private suspend fun createChannels() {
        val reminders = NotificationChannel(
            REMINDERS,
            getString(Res.string.channel_reminders),
            NotificationManager.IMPORTANCE_HIGH,
        )
        val ringing = NotificationChannel(
            RINGING,
            getString(Res.string.channel_ringing),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            val sound = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ?: Settings.System.DEFAULT_ALARM_ALERT_URI
            // Plays at the alarm volume, also when the phone is silent or in Do Not Disturb.
            setSound(sound, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 800, 600)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        }
        notifications.createNotificationChannels(listOf(reminders, ringing))
    }
}
