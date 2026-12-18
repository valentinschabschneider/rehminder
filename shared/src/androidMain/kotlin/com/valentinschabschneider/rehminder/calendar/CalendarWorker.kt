package com.valentinschabschneider.rehminder.calendar

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.valentinschabschneider.rehminder.alerts.owner
import java.util.concurrent.TimeUnit

/**
 * Catches up every hour with what Android doesn't tell the app, without opening it: linked calendar events that were
 * moved or deleted, and watched places that Android dropped while location was turned off.
 */
class CalendarWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val container = applicationContext.owner.container
        container.eventFollower.follow()
        // Passes only changes on to Android, so this costs next to nothing when all is well.
        container.engine.refresh()
        return Result.success()
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                // Named after its first job. Another name would schedule it twice on phones that already have it.
                "follow_calendar_hourly",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CalendarWorker>(1, TimeUnit.HOURS).build(),
            )
        }
    }
}
