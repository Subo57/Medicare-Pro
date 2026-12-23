package com.example.utils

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
import com.example.MediCareApplication
import java.util.concurrent.TimeUnit

/**
 * Background worker on a buyer's device that checks their active pending order status in Firestore
 * and triggers an immediate OS push notification when Admin approves or denies it.
 */
class BuyerOrderWatcherWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
            BuyerOrderNotificationHelper.cancelAllBuyerNotifications(applicationContext)
            cancelWatcher(applicationContext)
            return Result.success()
        }
        val app = applicationContext as? MediCareApplication ?: return Result.success()
        val updated = app.subscriptionRepository.refreshTrackedActiveBuyerOrderFromCloud()
            ?: return Result.success()
        when (updated.status.uppercase()) {
            "CONFIRMED_FOR_PAYMENT" -> {
                BuyerOrderNotificationHelper.notifyOrderConfirmed(applicationContext, updated)
            }
            "REJECTED", "DENIED" -> {
                BuyerOrderNotificationHelper.notifyOrderDenied(applicationContext, updated)
                runCatching { app.subscriptionRepository.logoutCustomer() }
            }
        }
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK_NAME = "medicare_buyer_order_watcher_periodic"
        private const val ONE_TIME_WORK_NAME = "medicare_buyer_order_watcher_once"

        fun scheduleWatcher(context: Context) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
                cancelWatcher(context)
                return
            }
            BuyerOrderNotificationHelper.ensureChannel(context)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val oneTime = OneTimeWorkRequestBuilder<BuyerOrderWatcherWorker>()
                .setConstraints(constraints)
                .setInitialDelay(15, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                ONE_TIME_WORK_NAME,
                ExistingWorkPolicy.REPLACE,
                oneTime
            )
            val periodic = PeriodicWorkRequestBuilder<BuyerOrderWatcherWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                periodic
            )
        }

        fun cancelWatcher(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(ONE_TIME_WORK_NAME)
                WorkManager.getInstance(context).cancelUniqueWork(PERIODIC_WORK_NAME)
            }
        }
    }
}
