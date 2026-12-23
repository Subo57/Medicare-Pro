package com.example.utils

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.example.MediCareApplication
import com.example.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class AdminOrderActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val orderRef = intent.getStringExtra(EXTRA_ORDER_REF).orEmpty().trim()
        if (orderRef.isBlank()) return

        val app = context.applicationContext as? MediCareApplication ?: return
        val pendingResult = goAsync()
        val mainHandler = Handler(Looper.getMainLooper())

        CoroutineScope(Dispatchers.IO).launch {
            try {
                // On cold-start from notification shade, re-check the local verified owner session once.
                var isAdmin = AdminOrderNotificationHelper.isCurrentlyAdminSession(context)
                if (!isAdmin) {
                    delay(350L)
                    isAdmin = AdminOrderNotificationHelper.isCurrentlyAdminSession(context)
                }
                if (!isAdmin) {
                    return@launch
                }

                when (action) {
                    ACTION_APPROVE_ORDER -> {
                        val res = app.subscriptionRepository.adminConfirmOrder(orderRef)
                        if (res.isSuccess) {
                            AdminOrderNotificationHelper.cancelOrderNotification(context, orderRef)
                            postResultNotification(
                                context = context,
                                orderRef = orderRef,
                                title = "Order Approved",
                                body = "Order $orderRef confirmed. Buyer is notified to pay via UPI."
                            )
                            mainHandler.post {
                                Toast.makeText(context, "Order $orderRef approved!", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val err = res.exceptionOrNull()?.message ?: "Failed to approve order $orderRef."
                            postResultNotification(
                                context = context,
                                orderRef = orderRef,
                                title = "Approval Failed",
                                body = err
                            )
                            mainHandler.post {
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                    ACTION_DENY_ORDER -> {
                        val res = app.subscriptionRepository.adminDenyOrder(
                            orderRef = orderRef,
                            reason = "Your order has been denied by the administrator."
                        )
                        if (res.isSuccess) {
                            AdminOrderNotificationHelper.cancelOrderNotification(context, orderRef)
                            postResultNotification(
                                context = context,
                                orderRef = orderRef,
                                title = "Order Denied",
                                body = "Order $orderRef has been denied and the buyer was notified."
                            )
                            mainHandler.post {
                                Toast.makeText(context, "Order $orderRef denied.", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val err = res.exceptionOrNull()?.message ?: "Failed to deny order $orderRef."
                            postResultNotification(
                                context = context,
                                orderRef = orderRef,
                                title = "Deny Failed",
                                body = err
                            )
                            mainHandler.post {
                                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun postResultNotification(context: Context, orderRef: String, title: String, body: String) {
        if (!AdminOrderNotificationHelper.canPostAdminNotifications(context)) return
        runCatching {
            AdminOrderNotificationHelper.ensureChannel(context)
            val notif = NotificationCompat.Builder(context, AdminOrderNotificationHelper.CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_medicare)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()
            val statusId = 62_000 + ((orderRef.hashCode() and 0x7FFFFFFF) % 10_000)
            NotificationManagerCompat.from(context).notify(statusId, notif)
        }
    }

    companion object {
        const val ACTION_APPROVE_ORDER = "com.example.ACTION_ADMIN_APPROVE_ORDER"
        const val ACTION_DENY_ORDER = "com.example.ACTION_ADMIN_DENY_ORDER"
        const val EXTRA_ORDER_REF = "extra_order_ref"
    }
}
