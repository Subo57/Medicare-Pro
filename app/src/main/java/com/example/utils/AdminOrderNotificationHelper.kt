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
import com.example.MainActivity
import com.example.R
import com.example.data.local.SubscriptionOrderEntity
import com.example.domain.SubscriptionEngine

object AdminOrderNotificationHelper {
    const val CHANNEL_ID = "medicare_admin_order_requests"
    private const val PREFS_NAME = "medicare_admin_order_notifs"
    private const val KEY_NOTIFIED_REFS = "notified_pending_order_refs"

    fun ensureChannel(context: Context) {
        NotificationCenterPreferences.ensureAllChannels(context)
    }

    fun notificationIdForOrder(orderRef: String): Int =
        12_000 + ((orderRef.hashCode() and 0x7FFFFFFF) % 50_000)

    internal var adminSessionVerifier: (Context?) -> Boolean = { ctx -> isSignedInOwnerAdmin(ctx) }

    fun isSignedInOwnerAdmin(context: Context? = null): Boolean {
        val ctx = context ?: return false
        val prefs = runCatching {
            ctx.getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
        }.getOrNull() ?: return false
        val email = prefs.getString("verified_email", null)?.trim().orEmpty()
        val isVerified = prefs.getBoolean("email_verified", false)
        return com.example.data.repository.SubscriptionRepository.isVerifiedOwnerAdminEmail(
            email,
            isVerified
        )
    }

    fun isCurrentlyAdminSession(context: Context? = null): Boolean =
        runCatching { adminSessionVerifier(context) }.getOrDefault(false)

    fun notifyPendingOrderForAdmin(
        context: Context,
        order: SubscriptionOrderEntity,
        forceNotify: Boolean = false
    ): Boolean {
        if (!isCurrentlyAdminSession(context)) {
            return false
        }
        if (!SubscriptionEngine.isIncomingOrderStatus(order.status)) return false
        if (!NotificationCenterPreferences.isChannelDispatchAllowed(context, CHANNEL_ID)) return false
        ensureChannel(context)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val notified = prefs.getStringSet(KEY_NOTIFIED_REFS, emptySet()).orEmpty()
        val notifSignature = "${order.orderRef}|${order.status}|${order.utrReference.trim()}"
        val legacyEntryPresent = order.status == "PENDING_PAYMENT" && order.orderRef in notified
        if (!forceNotify && (notifSignature in notified || legacyEntryPresent)) return false

        // Do NOT mark order as notified before confirming permission and posting succeeded.
        if (!canNotify(context)) return false

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            data = android.net.Uri.parse("medicarepro://admin/open/${order.orderRef}")
            putExtra(AdminOrderActionReceiver.EXTRA_ORDER_REF, order.orderRef)
        }
        val contentPending = PendingIntent.getActivity(
            context,
            ("open_" + order.orderRef).hashCode(),
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val approveIntent = Intent(context, AdminOrderActionReceiver::class.java).apply {
            action = AdminOrderActionReceiver.ACTION_APPROVE_ORDER
            setPackage(context.packageName)
            data = android.net.Uri.parse("medicarepro://admin/approve/${order.orderRef}")
            putExtra(AdminOrderActionReceiver.EXTRA_ORDER_REF, order.orderRef)
        }
        val approvePending = PendingIntent.getBroadcast(
            context,
            ("approve_" + order.orderRef).hashCode(),
            approveIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val denyIntent = Intent(context, AdminOrderActionReceiver::class.java).apply {
            action = AdminOrderActionReceiver.ACTION_DENY_ORDER
            setPackage(context.packageName)
            data = android.net.Uri.parse("medicarepro://admin/deny/${order.orderRef}")
            putExtra(AdminOrderActionReceiver.EXTRA_ORDER_REF, order.orderRef)
        }
        val denyPending = PendingIntent.getBroadcast(
            context,
            ("deny_" + order.orderRef).hashCode(),
            denyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val amount = SubscriptionEngine.formatPaiseAsInr(order.exactAmountPaise)
        val hasUtr = order.utrReference.isNotBlank()
        val title = if (order.status == "AWAITING_VERIFICATION" || hasUtr) {
            "Payment Proof Submitted: ${order.planName} ($amount)"
        } else {
            "New Order Request: ${order.planName} ($amount)"
        }
        val body = buildString {
            append("Buyer: ${order.customerName.ifBlank { "Customer" }}")
            if (order.customerPhone.isNotBlank()) append(" (${order.customerPhone})")
            if (order.customerEmail.isNotBlank()) append("\nEmail: ${order.customerEmail}")
            if (order.customerAddress.isNotBlank()) append("\nAddress: ${order.customerAddress}")
            if (hasUtr) append("\nUTR / Ref No: ${order.utrReference}")
            append("\nOrder ID: ${order.orderRef}")
        }
        val summaryLine = buildString {
            append("Buyer: ${order.customerName.ifBlank { "Customer" }}")
            if (hasUtr) append(" • UTR: ${order.utrReference}")
            append(" • ${order.orderRef}")
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_medicare)
            .setContentTitle(title)
            .setContentText(summaryLine)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(contentPending)
            .addAction(0, "Approve", approvePending)
            .addAction(0, "Deny", denyPending)
        NotificationCenterPreferences.applyPreferencesToBuilder(context, builder, title, body, highImportanceByDefault = true)
        builder.setOngoing(true).setAutoCancel(false)
        val notification = builder.build()

        val posted = runCatching {
            NotificationManagerCompat.from(context)
                .notify(notificationIdForOrder(order.orderRef), notification)
            true
        }.getOrDefault(false)
        if (posted) {
            val cleaned = notified.filterNot {
                it == order.orderRef || it.startsWith("${order.orderRef}|")
            }.toSet()
            prefs.edit()
                .putStringSet(KEY_NOTIFIED_REFS, cleaned + notifSignature)
                .apply()
        }
        return posted
    }

    fun cancelOrderNotification(context: Context, orderRef: String) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(notificationIdForOrder(orderRef))
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val notified = prefs.getStringSet(KEY_NOTIFIED_REFS, emptySet()).orEmpty()
            val cleaned = notified.filterNot {
                it == orderRef || it.startsWith("$orderRef|")
            }.toSet()
            if (cleaned.size != notified.size) {
                prefs.edit().putStringSet(KEY_NOTIFIED_REFS, cleaned).apply()
            }
        }
    }

    fun cancelAllAdminNotifications(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val notified = prefs.getStringSet(KEY_NOTIFIED_REFS, emptySet()).orEmpty()
            val mgrCompat = NotificationManagerCompat.from(context)
            notified.forEach { ref ->
                mgrCompat.cancel(notificationIdForOrder(ref))
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.activeNotifications?.forEach { sbn ->
                    if (sbn.notification.channelId == CHANNEL_ID || sbn.id in 12_000..61_999) {
                        nm.cancel(sbn.tag, sbn.id)
                    }
                }
            }
            prefs.edit().remove(KEY_NOTIFIED_REFS).apply()
        }
    }

    fun canPostAdminNotifications(context: Context): Boolean =
        isCurrentlyAdminSession(context) && canNotify(context) && NotificationCenterPreferences.isChannelDispatchAllowed(context, CHANNEL_ID)

    private fun canNotify(context: Context): Boolean {
        val osEnabled = runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
        if (!osEnabled) return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }
}
