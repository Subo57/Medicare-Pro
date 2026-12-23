package com.example.utils

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.R

data class NotificationCenterState(
    val showNotifications: Boolean = true,
    val notificationSpotlight: Boolean = true,
    val notificationBadges: Boolean = true,
    val floatingNotifications: Boolean = true,
    val lockScreenNotifications: Boolean = true,
    val soundEnabled: Boolean = true,
    val vibrationEnabled: Boolean = true,
    val permanentNotifications: Boolean = false,
    val downloadProgressEnabled: Boolean = true,
    val orderUpdatesEnabled: Boolean = true,
    val subscriptionRemindersEnabled: Boolean = true,
    val expiryAlertsEnabled: Boolean = true,
    val inventoryAlertsEnabled: Boolean = true,
    val payablesAlertsEnabled: Boolean = true
)

data class NotificationCategoryMeta(
    val id: String,
    val channelId: String,
    val title: String,
    val subtitle: String,
    val enabled: Boolean
)

/**
 * Central state store & Android NotificationChannel controller matching the in-app
 * Notification Center toggles (Show notifications, Spotlight, Badges, Floating, Lock screen,
 * Sound, Vibration, Permanent notifications, and Notification categories including Download Progress).
 */
object NotificationCenterPreferences {
    const val PREFS_NAME = "medicare_notification_center"
    const val CHANNEL_DOWNLOAD_PROGRESS = "medicare_download_progress"

    private const val KEY_SHOW = "show_notifications"
    private const val KEY_SPOTLIGHT = "notification_spotlight"
    private const val KEY_BADGES = "notification_badges"
    private const val KEY_FLOATING = "floating_notifications"
    private const val KEY_LOCK_SCREEN = "lock_screen_notifications"
    private const val KEY_SOUND = "sound_enabled"
    private const val KEY_VIBRATION = "vibration_enabled"
    private const val KEY_PERMANENT = "permanent_notifications"
    private const val KEY_CAT_DOWNLOAD = "cat_download_progress"
    private const val KEY_CAT_ORDERS = "cat_order_updates"
    private const val KEY_CAT_SUBS = "cat_subscription_reminders"
    private const val KEY_CAT_EXPIRY = "cat_expiry_alerts"
    private const val KEY_CAT_INVENTORY = "cat_inventory_alerts"
    private const val KEY_CAT_PAYABLES = "cat_payables_alerts"

    fun load(context: Context): NotificationCenterState {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return NotificationCenterState(
            showNotifications = prefs.getBoolean(KEY_SHOW, true),
            notificationSpotlight = prefs.getBoolean(KEY_SPOTLIGHT, true),
            notificationBadges = prefs.getBoolean(KEY_BADGES, true),
            floatingNotifications = prefs.getBoolean(KEY_FLOATING, true),
            lockScreenNotifications = prefs.getBoolean(KEY_LOCK_SCREEN, true),
            soundEnabled = prefs.getBoolean(KEY_SOUND, true),
            vibrationEnabled = prefs.getBoolean(KEY_VIBRATION, true),
            permanentNotifications = prefs.getBoolean(KEY_PERMANENT, false),
            downloadProgressEnabled = prefs.getBoolean(KEY_CAT_DOWNLOAD, true),
            orderUpdatesEnabled = prefs.getBoolean(KEY_CAT_ORDERS, true),
            subscriptionRemindersEnabled = prefs.getBoolean(KEY_CAT_SUBS, true),
            expiryAlertsEnabled = prefs.getBoolean(KEY_CAT_EXPIRY, true),
            inventoryAlertsEnabled = prefs.getBoolean(KEY_CAT_INVENTORY, true),
            payablesAlertsEnabled = prefs.getBoolean(KEY_CAT_PAYABLES, true)
        )
    }

    fun saveAndSync(context: Context, state: NotificationCenterState) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putBoolean(KEY_SHOW, state.showNotifications)
            .putBoolean(KEY_SPOTLIGHT, state.notificationSpotlight)
            .putBoolean(KEY_BADGES, state.notificationBadges)
            .putBoolean(KEY_FLOATING, state.floatingNotifications)
            .putBoolean(KEY_LOCK_SCREEN, state.lockScreenNotifications)
            .putBoolean(KEY_SOUND, state.soundEnabled)
            .putBoolean(KEY_VIBRATION, state.vibrationEnabled)
            .putBoolean(KEY_PERMANENT, state.permanentNotifications)
            .putBoolean(KEY_CAT_DOWNLOAD, state.downloadProgressEnabled)
            .putBoolean(KEY_CAT_ORDERS, state.orderUpdatesEnabled)
            .putBoolean(KEY_CAT_SUBS, state.subscriptionRemindersEnabled)
            .putBoolean(KEY_CAT_EXPIRY, state.expiryAlertsEnabled)
            .putBoolean(KEY_CAT_INVENTORY, state.inventoryAlertsEnabled)
            .putBoolean(KEY_CAT_PAYABLES, state.payablesAlertsEnabled)
            .commit()
        ensureAllChannels(context, state)
    }

    fun categoriesFor(state: NotificationCenterState): List<NotificationCategoryMeta> = listOf(
        NotificationCategoryMeta(
            id = "download_progress",
            channelId = CHANNEL_DOWNLOAD_PROGRESS,
            title = "Download Progress",
            subtitle = "Notification for file download progress",
            enabled = state.downloadProgressEnabled
        ),
        NotificationCategoryMeta(
            id = "order_updates",
            channelId = BuyerOrderNotificationHelper.CHANNEL_ID,
            title = "Order Confirmation & Payment Alerts",
            subtitle = "Instant push alerts when subscription orders are approved or denied",
            enabled = state.orderUpdatesEnabled
        ),
        NotificationCategoryMeta(
            id = "subscription_reminders",
            channelId = SubscriptionReminderWorker.CHANNEL_ID,
            title = "Subscription & Auto-Renew Reminders",
            subtitle = "Alerts before your paid MediCare Pro plan expires",
            enabled = state.subscriptionRemindersEnabled
        ),
        NotificationCategoryMeta(
            id = "expiry_alerts",
            channelId = InventoryAlertWorker.CHANNEL_EXPIRY,
            title = "Expiry Safety Alerts",
            subtitle = "Expired and near-expiry medicine batch notifications",
            enabled = state.expiryAlertsEnabled
        ),
        NotificationCategoryMeta(
            id = "inventory_alerts",
            channelId = InventoryAlertWorker.CHANNEL_INVENTORY,
            title = "Stock & PO Alerts",
            subtitle = "Low stock, out-of-stock, and purchase order reminders",
            enabled = state.inventoryAlertsEnabled
        ),
        NotificationCategoryMeta(
            id = "payables_alerts",
            channelId = InventoryAlertWorker.CHANNEL_PAYABLES,
            title = "Supplier Payment Alerts",
            subtitle = "Supplier dues and pending credit/debit note alerts",
            enabled = state.payablesAlertsEnabled
        )
    )

    fun isChannelDispatchAllowed(context: Context, channelId: String): Boolean {
        val state = load(context)
        if (!state.showNotifications) return false
        return when (channelId) {
            CHANNEL_DOWNLOAD_PROGRESS -> state.downloadProgressEnabled
            BuyerOrderNotificationHelper.CHANNEL_ID,
            AdminOrderNotificationHelper.CHANNEL_ID -> state.orderUpdatesEnabled
            SubscriptionReminderWorker.CHANNEL_ID -> state.subscriptionRemindersEnabled
            InventoryAlertWorker.CHANNEL_EXPIRY -> state.expiryAlertsEnabled
            InventoryAlertWorker.CHANNEL_INVENTORY -> state.inventoryAlertsEnabled
            InventoryAlertWorker.CHANNEL_PAYABLES -> state.payablesAlertsEnabled
            else -> true
        }
    }

    fun applyPreferencesToBuilder(
        context: Context,
        builder: NotificationCompat.Builder,
        title: String,
        body: String,
        highImportanceByDefault: Boolean = true
    ): NotificationCompat.Builder {
        val state = load(context)
        val priority = if (state.floatingNotifications && highImportanceByDefault) {
            NotificationCompat.PRIORITY_HIGH
        } else {
            NotificationCompat.PRIORITY_DEFAULT
        }
        builder
            .setPriority(priority)
            .setVisibility(
                if (state.lockScreenNotifications) NotificationCompat.VISIBILITY_PUBLIC
                else NotificationCompat.VISIBILITY_SECRET
            )
            .setOngoing(state.permanentNotifications)
            .setAutoCancel(!state.permanentNotifications)
            .setNumber(if (state.notificationBadges) 1 else 0)

        if (state.notificationSpotlight) {
            builder.setStyle(
                NotificationCompat.BigTextStyle()
                    .setBigContentTitle("★ $title")
                    .bigText(body)
            )
        } else {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(body))
        }

        if (!state.soundEnabled) {
            builder.setSound(null)
        }
        if (!state.vibrationEnabled) {
            builder.setVibrate(longArrayOf(0L))
        }
        if (!state.soundEnabled && !state.vibrationEnabled) {
            builder.setSilent(true)
        }
        return builder
    }

    fun ensureAllChannels(
        context: Context,
        state: NotificationCenterState = load(context)
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val lockVis = if (state.lockScreenNotifications) Notification.VISIBILITY_PUBLIC else Notification.VISIBILITY_SECRET
        val soundUri = if (state.soundEnabled) RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION) else null
        val audioAttrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        fun buildChannel(
            id: String,
            name: String,
            desc: String,
            defaultHigh: Boolean
        ): NotificationChannel {
            val importance = when {
                !state.showNotifications -> NotificationManager.IMPORTANCE_NONE
                defaultHigh && state.floatingNotifications -> NotificationManager.IMPORTANCE_HIGH
                state.floatingNotifications -> NotificationManager.IMPORTANCE_HIGH
                else -> NotificationManager.IMPORTANCE_DEFAULT
            }
            return NotificationChannel(id, name, importance).apply {
                description = desc
                setShowBadge(state.notificationBadges)
                lockscreenVisibility = lockVis
                enableVibration(state.vibrationEnabled)
                setSound(soundUri, if (soundUri != null) audioAttrs else null)
            }
        }

        mgr.createNotificationChannels(
            listOf(
                buildChannel(
                    CHANNEL_DOWNLOAD_PROGRESS,
                    "Download Progress",
                    "Notification for file download progress",
                    defaultHigh = false
                ),
                buildChannel(
                    BuyerOrderNotificationHelper.CHANNEL_ID,
                    "Order Confirmation & Payment Alerts",
                    "Instant push notifications when your MediCare Pro subscription order is approved or denied",
                    defaultHigh = true
                ),
                buildChannel(
                    AdminOrderNotificationHelper.CHANNEL_ID,
                    "Admin Order Confirmation Alerts",
                    "Instant confirmation & denial notifications when buyers generate new orders",
                    defaultHigh = true
                ),
                buildChannel(
                    SubscriptionReminderWorker.CHANNEL_ID,
                    "Subscription & Auto-Renew Reminders",
                    "Alerts before your MediCare Pro paid subscription expires",
                    defaultHigh = true
                ),
                buildChannel(
                    InventoryAlertWorker.CHANNEL_EXPIRY,
                    "Expiry Safety Alerts",
                    "Expired and near-expiry medicine batch notifications",
                    defaultHigh = true
                ),
                buildChannel(
                    InventoryAlertWorker.CHANNEL_INVENTORY,
                    "Stock & PO Alerts",
                    "Low stock, out-of-stock, and PO delivery reminders",
                    defaultHigh = false
                ),
                buildChannel(
                    InventoryAlertWorker.CHANNEL_PAYABLES,
                    "Supplier Payment Alerts",
                    "Supplier dues and pending debit note reminders",
                    defaultHigh = false
                )
            )
        )
    }

    fun notifyFileDownloadProgress(
        context: Context,
        fileName: String,
        completed: Boolean = true
    ): Boolean {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return false
        if (!isChannelDispatchAllowed(context, CHANNEL_DOWNLOAD_PROGRESS)) return false
        ensureAllChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val title = if (completed) "Download Complete" else "Downloading File"
        val body = if (completed) "$fileName saved successfully." else "Saving $fileName…"
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOAD_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_medicare)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
        if (!completed) {
            builder.setProgress(100, 60, true)
        } else {
            builder.setProgress(0, 0, false)
        }
        applyPreferencesToBuilder(context, builder, title, body, highImportanceByDefault = false)
        return runCatching {
            NotificationManagerCompat.from(context)
                .notify(44_100 + ((fileName.hashCode() and 0x7FFFFFFF) % 500), builder.build())
            true
        }.getOrDefault(false)
    }

    fun notifyApkDownloadProgress(
        context: Context,
        fileName: String,
        percent: Int,
        completed: Boolean = false,
        failed: Boolean = false,
        errorMessage: String? = null
    ): Boolean {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return false
        ensureAllChannels(context)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        val clamped = percent.coerceIn(0, 100)
        val title = when {
            failed -> "Update Download Failed"
            completed -> "Download Complete"
            else -> "Downloading.. $clamped%"
        }
        val body = when {
            failed -> errorMessage?.ifBlank { "Could not download $fileName." } ?: "Could not download $fileName."
            completed -> "$fileName saved to Downloads."
            else -> "Downloading $fileName ($clamped%)"
        }
        val builder = NotificationCompat.Builder(context, CHANNEL_DOWNLOAD_PROGRESS)
            .setSmallIcon(R.drawable.ic_stat_medicare)
            .setContentTitle(title)
            .setContentText(body)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOnlyAlertOnce(true)
            .setOngoing(!completed && !failed)
            .setAutoCancel(completed || failed)
        if (!completed && !failed) {
            builder.setProgress(100, clamped, false)
        } else {
            builder.setProgress(0, 0, false)
        }
        applyPreferencesToBuilder(context, builder, title, body, highImportanceByDefault = false)
        return runCatching {
            NotificationManagerCompat.from(context).notify(44_999, builder.build())
            true
        }.getOrDefault(false)
    }

    fun getReadNotificationIds(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet("read_notification_ids", emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun markNotificationRead(context: Context, id: Long): Set<Long> {
        val next = getReadNotificationIds(context) + id
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet("read_notification_ids", next.map { it.toString() }.toSet())
            .apply()
        return next
    }

    fun markAllNotificationsRead(context: Context, ids: List<Long>): Set<Long> {
        val next = getReadNotificationIds(context) + ids
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet("read_notification_ids", next.map { it.toString() }.toSet())
            .apply()
        return next
    }

    fun getClearedNotificationIds(context: Context): Set<Long> =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getStringSet("cleared_notification_ids", emptySet())
            .orEmpty()
            .mapNotNull { it.toLongOrNull() }
            .toSet()

    fun clearNotificationIds(context: Context, ids: List<Long>): Set<Long> {
        val next = getClearedNotificationIds(context) + ids
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putStringSet("cleared_notification_ids", next.map { it.toString() }.toSet())
            .apply()
        return next
    }

    fun openChannelSettings(context: Context, channelId: String) {
        ensureAllChannels(context)
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun cancelAllUserNotifications(context: Context) {
        BuyerOrderNotificationHelper.cancelAllBuyerNotifications(context)
        runCatching {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val userChannels = setOf(
                    BuyerOrderNotificationHelper.CHANNEL_ID,
                    SubscriptionReminderWorker.CHANNEL_ID,
                    InventoryAlertWorker.CHANNEL_EXPIRY,
                    InventoryAlertWorker.CHANNEL_INVENTORY,
                    InventoryAlertWorker.CHANNEL_PAYABLES,
                    ScheduledReportWorker.CHANNEL_REPORTS,
                    CHANNEL_DOWNLOAD_PROGRESS
                )
                nm.activeNotifications.forEach { sbn ->
                    if (sbn.notification.channelId in userChannels) {
                        nm.cancel(sbn.tag, sbn.id)
                    }
                }
            } else {
                nm.cancel(9701)
            }
        }
    }
}
