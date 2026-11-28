package com.example.service.subscription

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.OrcaDatabase
import com.example.data.subscription.SubscriptionSyncManager
import com.example.model.Subscription
import java.util.concurrent.TimeUnit

class SubscriptionWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val subscriptionId = inputData.getString(KEY_SUBSCRIPTION_ID)
        val database = OrcaDatabase.getInstance(applicationContext)
        val syncManager = SubscriptionSyncManager(database)

        return try {
            if (!subscriptionId.isNullOrBlank()) {
                val result = syncManager.sync(subscriptionId)
                if (result.isSuccess) Result.success() else Result.retry()
            } else {
                val allSubs = database.subscriptionDao().getAllSubscriptions()
                for (sub in allSubs) {
                    if (sub.isEnabled && sub.isAutoUpdate) {
                        syncManager.sync(sub.id)
                    }
                }
                Result.success()
            }
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_SUBSCRIPTION_ID = "key_subscription_id"
        private const val WORK_TAG_PREFIX = "orca_sub_update_"

        fun scheduleAutoUpdate(context: Context, subscription: Subscription) {
            if (!subscription.isEnabled || !subscription.isAutoUpdate || subscription.updateIntervalMinutes <= 0) {
                cancelAutoUpdate(context, subscription.id)
                return
            }

            val networkType = if (subscription.updateOnlyOnWifi) {
                NetworkType.UNMETERED
            } else {
                NetworkType.CONNECTED
            }

            val constraints = Constraints.Builder()
                .setRequiredNetworkType(networkType)
                .build()

            val intervalMinutes = subscription.updateIntervalMinutes.coerceAtLeast(15).toLong()

            val periodicRequest = PeriodicWorkRequestBuilder<SubscriptionWorker>(
                intervalMinutes, TimeUnit.MINUTES,
                5, TimeUnit.MINUTES // flex interval
            )
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_SUBSCRIPTION_ID to subscription.id))
                .addTag("$WORK_TAG_PREFIX${subscription.id}")
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "$WORK_TAG_PREFIX${subscription.id}",
                ExistingPeriodicWorkPolicy.UPDATE,
                periodicRequest
            )
        }

        fun cancelAutoUpdate(context: Context, subscriptionId: String) {
            WorkManager.getInstance(context).cancelUniqueWork("$WORK_TAG_PREFIX$subscriptionId")
        }

        fun enqueueImmediateSync(context: Context, subscriptionId: String) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val oneTimeRequest = OneTimeWorkRequestBuilder<SubscriptionWorker>()
                .setConstraints(constraints)
                .setInputData(workDataOf(KEY_SUBSCRIPTION_ID to subscriptionId))
                .build()

            WorkManager.getInstance(context).enqueue(oneTimeRequest)
        }
    }
}
