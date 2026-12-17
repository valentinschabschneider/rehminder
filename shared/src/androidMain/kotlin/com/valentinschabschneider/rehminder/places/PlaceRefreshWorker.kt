package com.valentinschabschneider.rehminder.places

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.valentinschabschneider.rehminder.alerts.owner
import java.util.concurrent.TimeUnit

/** Keeps the coordinates of places from Google's search younger than Google's limit of 30 days. */
class PlaceRefreshWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result =
        if (applicationContext.owner.container.placeRefresher.refresh()) Result.success() else Result.retry()

    companion object {
        /** Refreshes now and then once a day. Failures are retried with growing pauses. */
        fun schedule(context: Context) {
            val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val workManager = WorkManager.getInstance(context)
            workManager.enqueueUniqueWork(
                "refresh_places_now",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<PlaceRefreshWorker>().setConstraints(online).build(),
            )
            workManager.enqueueUniquePeriodicWork(
                "refresh_places_daily",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<PlaceRefreshWorker>(1, TimeUnit.DAYS).setConstraints(online).build(),
            )
        }
    }
}
