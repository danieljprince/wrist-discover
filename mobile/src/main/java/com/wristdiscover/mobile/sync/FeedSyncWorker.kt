package com.wristdiscover.mobile.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.wristdiscover.core.rss.RssClient
import com.wristdiscover.core.storage.AppStore
import java.util.concurrent.TimeUnit

class FeedSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val store = AppStore(applicationContext)
        val rssClient = RssClient()
        val syncManager = WearSyncManager(applicationContext)

        val ok = runCatching {
            PhoneSyncListenerService.refreshAndPush(store, rssClient, syncManager)
        }.getOrDefault(false)

        return if (ok) {
            store.appendDebugLog("Background sync pushed fresh feed to watch")
            Result.success()
        } else {
            Result.retry()
        }
    }

    companion object {
        private const val WORK_NAME = "wristdiscover_periodic_sync"

        fun schedule(context: Context, intervalHours: Int) {
            val hours = intervalHours.coerceIn(1, 24).toLong()
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<FeedSyncWorker>(hours, TimeUnit.HOURS)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }
}
