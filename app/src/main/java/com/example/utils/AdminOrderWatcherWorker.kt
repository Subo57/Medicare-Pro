package com.example.utils

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MediCareApplication
import com.example.data.repository.SubscriptionRepository
import java.util.concurrent.TimeUnit

/**
 * Background worker for any device signed into the owner admin session (`subhashalase7@gmail.com`)
 * to poll the self-hosted server for subscription orders and dispatch Approve/Deny notifications.
 */
class AdminOrderWatcherWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!AdminOrderNotificationHelper.isCurrentlyAdminSession(applicationContext)) {
            return Result.success()
        }
        val app = applicationContext as? MediCareApplication ?: return Result.success()
        val orders = app.subscriptionRepository.syncOrdersFromCloudForAdmin().getOrNull().orEmpty()
        for (order in orders) {
            if (com.example.domain.SubscriptionEngine.isIncomingOrderStatus(order.status)) {
                AdminOrderNotificationHelper.notifyPendingOrderForAdmin(applicationContext, order)
            } else {
                AdminOrderNotificationHelper.cancelOrderNotification(applicationContext, order.orderRef)
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "medicare_admin_order_watcher"

        fun schedulePeriodic(context: Context) {
            if (!AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
                cancel(context)
                return
            }
            AdminOrderNotificationHelper.ensureChannel(context)
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val request = PeriodicWorkRequestBuilder<AdminOrderWatcherWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }
    }
}
