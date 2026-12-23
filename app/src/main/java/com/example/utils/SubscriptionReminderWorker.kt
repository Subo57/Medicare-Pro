package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.local.BillingConfigEntity
import com.example.domain.SubscriptionEngine
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

data class ExpiryReminderPayload(
    val notifId: String,
    val orderRef: String,
    val planName: String,
    val expiresAtMillis: Long,
    val remainingMillis: Long,
    val daysRemainingLabel: String,
    val daysRemainingCeil: Int,
    val recipientEmail: String,
    val recipientWhatsApp: String,
    val title: String,
    val body: String
)

/**
 * Periodic WorkManager job and reusable eligibility engine for automatic plan-expiry push
 * notifications. Triggers automatically when remaining time is less than the configured threshold
 * (default: 3 days) for activated PAID plans ONLY — strictly excluding Free Trial and Lifetime users.
 */
class SubscriptionReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
            cancel(applicationContext)
            return Result.success()
        }
        val db = AppDatabase.getInstance(applicationContext)
        val dao = db.subscriptionDao()
        val config = dao.getConfigOnce() ?: return Result.success()
        val state = dao.getAppStateOnce() ?: return Result.success()

        val credPrefs = applicationContext.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        val authPrefs = applicationContext.getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
        val email = credPrefs.getString("customer_email", "").orEmpty()
            .ifBlank { authPrefs.getString("verified_email", "").orEmpty() }
        val phone = credPrefs.getString("customer_phone", "").orEmpty()

        val now = System.currentTimeMillis()
        val payload = evaluateEligibility(
            config = config,
            state = state,
            recipientEmail = email,
            recipientWhatsApp = phone,
            nowMillis = now
        ) ?: return Result.success()

        dispatchLocalNotification(applicationContext, payload)

        dao.upsertAppState(state.copy(lastReminderAtMillis = now))
        return Result.success()
    }

    companion object {
        const val CHANNEL_ID = "medicare_subscription_reminders"
        private const val WORK_NAME = "medicare_subscription_reminder_periodic"
        private const val NOTIF_ID = 9701
        private const val DEDUP_INTERVAL_MILLIS = 20L * 3_600_000L

        /**
         * Strictly checks whether an automatic expiry push notification should be sent:
         * - Admin `autoRenewRemindersEnabled` must be ON
         * - Plan must be active/unlocked
         * - Excludes Lifetime plans
         * - Excludes Free Trial plans
         * - Triggers only when `0 < remainingMillis < thresholdDays * DAY_MILLIS` (default: < 3 days)
         * - Deduplicates within a 20-hour window
         */
        fun evaluateEligibility(
            config: BillingConfigEntity,
            state: AppSubscriptionStateEntity,
            recipientEmail: String,
            recipientWhatsApp: String,
            nowMillis: Long = System.currentTimeMillis()
        ): ExpiryReminderPayload? {
            if (!config.autoRenewRemindersEnabled) return null
            if (!state.isUnlocked || state.isLifetime || state.isFreeTrial) return null
            if (state.activePlanCode.equals("FREE_TRIAL", ignoreCase = true)) return null
            if (state.expiresAtMillis <= nowMillis) return null

            val thresholdDays = config.reminderDaysBefore.coerceAtLeast(1)
            val remainingMillis = state.expiresAtMillis - nowMillis
            if (remainingMillis >= thresholdDays * SubscriptionEngine.DAY_MILLIS) return null

            if (state.lastReminderAtMillis > 0L &&
                nowMillis - state.lastReminderAtMillis < DEDUP_INTERVAL_MILLIS
            ) {
                return null
            }

            val label = SubscriptionEngine.formatRemainingTime(state, nowMillis)
            val daysCeil = ((remainingMillis + SubscriptionEngine.DAY_MILLIS - 1L) / SubscriptionEngine.DAY_MILLIS)
                .toInt().coerceAtLeast(1)
            val dayStamp = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(nowMillis))
            val safeOrder = state.activeOrderRef.ifBlank { state.activePlanCode.ifBlank { "PLAN" } }
                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                .take(80)
            val notifId = "${safeOrder}_$dayStamp"

            val contactSummary = buildString {
                if (recipientEmail.isNotBlank()) append(" • Email: $recipientEmail")
                if (recipientWhatsApp.isNotBlank()) append(" • WhatsApp: $recipientWhatsApp")
            }
            val title = "Plan Expiring Soon: $daysCeil day(s) left"
            val body = "Your ${state.activePlanName.ifBlank { "MediCare Pro plan" }} has $label remaining. " +
                "Renew via UPI (${config.upiId}) to avoid interruption.$contactSummary"

            return ExpiryReminderPayload(
                notifId = notifId,
                orderRef = state.activeOrderRef,
                planName = state.activePlanName,
                expiresAtMillis = state.expiresAtMillis,
                remainingMillis = remainingMillis,
                daysRemainingLabel = label,
                daysRemainingCeil = daysCeil,
                recipientEmail = recipientEmail.trim(),
                recipientWhatsApp = recipientWhatsApp.trim(),
                title = title,
                body = body
            )
        }

        fun dispatchLocalNotification(context: Context, payload: ExpiryReminderPayload) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return
            if (!NotificationCenterPreferences.isChannelDispatchAllowed(context, CHANNEL_ID)) return
            ensureChannel(context)
            if (!canNotify(context)) return
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                NOTIF_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_medicare)
                .setContentTitle(payload.title)
                .setContentText(payload.body)
                .setContentIntent(pendingIntent)
            NotificationCenterPreferences.applyPreferencesToBuilder(context, builder, payload.title, payload.body, highImportanceByDefault = true)
            runCatching {
                NotificationManagerCompat.from(context).notify(NOTIF_ID, builder.build())
            }
        }

        fun ensureChannel(context: Context) {
            NotificationCenterPreferences.ensureAllChannels(context)
        }

        private fun canNotify(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                    PackageManager.PERMISSION_GRANTED
            } else true
        }

        fun schedulePeriodic(context: Context) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
                cancel(context)
                return
            }
            ensureChannel(context)
            val request = PeriodicWorkRequestBuilder<SubscriptionReminderWorker>(6, TimeUnit.HOURS).build()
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
