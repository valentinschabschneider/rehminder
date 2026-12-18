package com.valentinschabschneider.rehminder.calendar

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.valentinschabschneider.rehminder.alerts.owner
import java.util.concurrent.TimeUnit

/** Looks at linked calendar events every hour, so that a moved or deleted event is noticed without opening the app. */
class CalendarWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        applicationContext.owner.container.eventFollower.follow()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "follow_calendar_hourly",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CalendarWorker>(1, TimeUnit.HOURS).build(),
            )
        }
    }
}
