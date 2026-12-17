package com.valentinschabschneider.rehminder.account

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

/** Syncs in the background, so that changes from other phones arrive and alerts here are right. */
class SyncWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val account = applicationContext.owner.container.account
        // The stored sign-in loads on its own. Waiting for it here keeps a run from doing nothing.
        account.awaitLoaded()
        if (account.state.value !is AccountState.SignedIn) return Result.success()
        return if (account.sync()) Result.success() else Result.retry()
    }

    class Scheduler(private val context: Context) : SyncScheduler {
        override fun syncWhenOnline() {
            WorkManager.getInstance(context).enqueueUniqueWork(
                "sync_when_online",
                ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<SyncWorker>().setConstraints(online).build(),
            )
        }
    }

    companion object {
        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "sync_hourly",
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<SyncWorker>(1, TimeUnit.HOURS).setConstraints(online).build(),
            )
        }
    }
}
