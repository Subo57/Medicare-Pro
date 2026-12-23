package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.SubscriptionOrderEntity
import com.example.domain.SubscriptionEngine

/**
 * Dispatches immediate, high-importance push notifications to the buyer's device when
 * the owner admin approves ("CONFIRMED_FOR_PAYMENT") or denies ("REJECTED") their order.
 */
object BuyerOrderNotificationHelper {
    const val CHANNEL_ID = "medicare_buyer_order_updates"
    const val EXTRA_BUYER_ORDER_REF = "extra_buyer_order_ref"
    private const val PREFS_NAME = "medicare_buyer_order_notifs"
    private const val KEY_NOTIFIED_EVENTS = "notified_buyer_order_events"

    fun areAppNotificationsEnabled(context: Context): Boolean {
        val osEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        if (!osEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }

    fun ensureChannel(context: Context) {
        NotificationCenterPreferences.ensureAllChannels(context)
    }

    private fun notificationIdForOrder(orderRef: String): Int =
        32_000 + ((orderRef.hashCode() and 0x7FFFFFFF) % 40_000)

    fun notifyOrderConfirmed(
        context: Context,
        order: SubscriptionOrderEntity,
        forceNotify: Boolean = false
    ): Boolean {
        if (order.status != "CONFIRMED_FOR_PAYMENT") return false
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return false
        if (!NotificationCenterPreferences.isChannelDispatchAllowed(context, CHANNEL_ID)) return false
        val eventKey = "${order.orderRef}:CONFIRMED"
        ensureChannel(context)
        if (!areAppNotificationsEnabled(context)) return false
        if (!markAndCheckShouldNotify(context, eventKey, forceNotify)) return false

        val amount = if (order.exactAmountPaise > 0L) {
            SubscriptionEngine.formatPaiseAsInr(order.exactAmountPaise)
        } else ""
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_BUYER_ORDER_REF, order.orderRef)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ("buyer_confirm_" + order.orderRef).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Order Confirmed! Pay with UPI (${order.planName})"
        val body = buildString {
            append("Your order ${order.orderRef}")
            if (amount.isNotBlank()) append(" ($amount)")
            append(" has been approved!")
            if (order.customerPhone.isNotBlank()) {
                append(" Alert for ${order.customerPhone}.")
            }
            append(" Tap here to pay using your installed UPI apps.")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_medicare)
            .setContentTitle(title)
            .setContentText("Order ${order.orderRef} approved! Tap to complete UPI payment.")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
        NotificationCenterPreferences.applyPreferencesToBuilder(context, builder, title, body, highImportanceByDefault = true)
        val notification = builder.build()

        return runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationIdForOrder(order.orderRef), notification)
            true
        }.getOrDefault(false)
    }

    fun notifyOrderDenied(
        context: Context,
        order: SubscriptionOrderEntity,
        reason: String = order.notes,
        forceNotify: Boolean = false
    ): Boolean {
        if (order.status != "REJECTED") return false
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return false
        if (!NotificationCenterPreferences.isChannelDispatchAllowed(context, CHANNEL_ID)) return false
        val eventKey = "${order.orderRef}:REJECTED"
        ensureChannel(context)
        if (!areAppNotificationsEnabled(context)) return false
        if (!markAndCheckShouldNotify(context, eventKey, forceNotify)) return false

        val cleanReason = reason.trim().ifBlank { "Your order has been denied." }
        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_BUYER_ORDER_REF, order.orderRef)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            ("buyer_deny_" + order.orderRef).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = "Order Denied (${order.orderRef})"
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_medicare)
            .setContentTitle(title)
            .setContentText(cleanReason)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setContentIntent(pendingIntent)
        NotificationCenterPreferences.applyPreferencesToBuilder(context, builder, title, cleanReason, highImportanceByDefault = true)
        val notification = builder.build()

        return runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationIdForOrder(order.orderRef), notification)
            true
        }.getOrDefault(false)
    }

    private fun markAndCheckShouldNotify(
        context: Context,
        eventKey: String,
        forceNotify: Boolean
    ): Boolean {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val existing = prefs.getStringSet(KEY_NOTIFIED_EVENTS, emptySet()).orEmpty()
        if (!forceNotify && eventKey in existing) return false
        prefs.edit()
            .putStringSet(KEY_NOTIFIED_EVENTS, existing + eventKey)
            .commit()
        return true
    }

    fun cancelAllBuyerNotifications(context: Context) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.activeNotifications?.forEach { sbn ->
                    if (sbn.notification.channelId == CHANNEL_ID || sbn.id in 32_000..71_999) {
                        nm.cancel(sbn.tag, sbn.id)
                    }
                }
            }
        }
    }
}
