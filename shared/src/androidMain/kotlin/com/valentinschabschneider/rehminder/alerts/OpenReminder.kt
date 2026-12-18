package com.valentinschabschneider.rehminder.alerts

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.net.toUri

private const val OPEN = "rehminder.OPEN"

/** Starts the app on the edit screen of a reminder. */
internal fun openReminderIntent(context: Context, reminderId: String): Intent =
    checkNotNull(context.packageManager.getLaunchIntentForPackage(context.packageName))
        .setAction(OPEN)
        .setData("reminder:$reminderId".toUri())
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

internal fun openReminder(context: Context, reminderId: String): PendingIntent =
    // The id is part of the address, so that every reminder gets its own intent.
    PendingIntent.getActivity(
        context,
        0,
        openReminderIntent(context, reminderId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

/** The reminder to show, when the app was started from one of its alerts. */
fun Intent.reminderToOpen(): String? = if (action == OPEN) data?.schemeSpecificPart else null
