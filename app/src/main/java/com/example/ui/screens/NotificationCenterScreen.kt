package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.local.NotificationEventEntity
import com.example.domain.PharmacyFormatters
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealSecondary
import com.example.utils.NotificationCenterPreferences

enum class InboxTarget {
    INVENTORY_LOW_STOCK,
    INVENTORY_OUT_OF_STOCK,
    INVENTORY,
    EXPIRY,
    ALERTS_INSIGHTS,
    SUPPLIER_PAYMENTS,
    PURCHASE_ORDERS,
    PURCHASE_RETURNS,
    CUSTOMERS_OVERDUE,
    CUSTOMERS,
    PRESCRIPTIONS,
    REFILL_REMINDERS,
    EXPENSES,
    EMPLOYEES,
    TRANSFERS,
    BI_DASHBOARD,
    SETTINGS
}

fun resolveInboxTarget(ev: NotificationEventEntity): InboxTarget {
    val cat = ev.category.trim().uppercase()
    val text = "${ev.title} ${ev.body}".uppercase()
    return when (cat) {
        "OUT_OF_STOCK" -> InboxTarget.INVENTORY_OUT_OF_STOCK
        "LOW_STOCK" -> InboxTarget.INVENTORY_LOW_STOCK
        "EXPIRY_7", "EXPIRY_15", "EXPIRY_30", "EXPIRED", "EXPIRY", "NEAR_EXPIRY" -> InboxTarget.EXPIRY
        "EXPIRED_VALUE", "SLOW_MOVING", "DEAD_STOCK", "HIGH_VALUE_EXPIRY", "MARGIN_DROP", "HIGH_DISCOUNT" -> InboxTarget.ALERTS_INSIGHTS
        "SUPPLIER_DUE", "PAYABLE", "PAYABLES" -> InboxTarget.SUPPLIER_PAYMENTS
        "PO_DUE", "PURCHASE_ORDER" -> InboxTarget.PURCHASE_ORDERS
        "RETURN_PENDING", "PURCHASE_RETURN" -> InboxTarget.PURCHASE_RETURNS
        "CUSTOMER_DUE", "OVERDUE_CUSTOMER" -> InboxTarget.CUSTOMERS_OVERDUE
        "RX_PENDING", "PRESCRIPTION" -> InboxTarget.PRESCRIPTIONS
        "REFILL_DUE", "REFILL" -> InboxTarget.REFILL_REMINDERS
        "RECURRING_EXPENSE_DUE", "EXPENSE_PENDING_APPROVAL", "EXPENSE" -> InboxTarget.EXPENSES
        "SALARY_DUE", "EMPLOYEE", "PAYROLL" -> InboxTarget.EMPLOYEES
        "STOCK_TRANSFER", "TRANSFER" -> InboxTarget.TRANSFERS
        "SUBSCRIPTION", "SUBSCRIPTION_REMINDER", "ORDER", "ORDER_UPDATE", "PLAN" -> InboxTarget.SETTINGS
        else -> when {
            cat.contains("EXPIR") || text.contains("EXPIRES IN") || text.contains("EXPIRED (") -> InboxTarget.EXPIRY
            cat.contains("OUT_OF_STOCK") || cat.contains("ZERO_STOCK") -> InboxTarget.INVENTORY_OUT_OF_STOCK
            cat.contains("LOW_STOCK") -> InboxTarget.INVENTORY_LOW_STOCK
            cat.contains("SLOW") || cat.contains("DEAD") || cat.contains("INSIGHT") -> InboxTarget.ALERTS_INSIGHTS
            cat.contains("STOCK") || cat.contains("INVENT") -> InboxTarget.INVENTORY
            cat.contains("SUPPL") || cat.contains("PAYAB") -> InboxTarget.SUPPLIER_PAYMENTS
            cat.contains("PO_") || text.contains("PURCHASE ORDER") -> InboxTarget.PURCHASE_ORDERS
            cat.contains("RETURN") -> InboxTarget.PURCHASE_RETURNS
            cat.contains("CUST") || cat.contains("DUE") -> InboxTarget.CUSTOMERS_OVERDUE
            cat.contains("RX") || cat.contains("PRESCRIP") -> InboxTarget.PRESCRIPTIONS
            cat.contains("REFILL") -> InboxTarget.REFILL_REMINDERS
            cat.contains("EXPENS") -> InboxTarget.EXPENSES
            cat.contains("SALAR") || cat.contains("EMPL") -> InboxTarget.EMPLOYEES
            cat.contains("TRANSFER") -> InboxTarget.TRANSFERS
            cat.contains("SUBSCR") || cat.contains("ORDER") || cat.contains("PLAN") -> InboxTarget.SETTINGS
            cat.contains("SALE") || cat.contains("PROFIT") || cat.contains("GST") || cat.contains("REVEN") -> InboxTarget.BI_DASHBOARD
            else -> InboxTarget.ALERTS_INSIGHTS
        }
    }
}

private fun targetLabel(target: InboxTarget): String = when (target) {
    InboxTarget.INVENTORY_LOW_STOCK -> "Open Low Stock"
    InboxTarget.INVENTORY_OUT_OF_STOCK -> "Open Out of Stock"
    InboxTarget.INVENTORY -> "Open Inventory"
    InboxTarget.EXPIRY -> "Open Expiry Alerts"
    InboxTarget.ALERTS_INSIGHTS -> "Open Insights"
    InboxTarget.SUPPLIER_PAYMENTS -> "Open Supplier Payments"
    InboxTarget.PURCHASE_ORDERS -> "Open Purchase Orders"
    InboxTarget.PURCHASE_RETURNS -> "Open Purchase Returns"
    InboxTarget.CUSTOMERS_OVERDUE -> "Open Overdue Dues"
    InboxTarget.CUSTOMERS -> "Open Customers"
    InboxTarget.PRESCRIPTIONS -> "Open Prescriptions"
    InboxTarget.REFILL_REMINDERS -> "Open Refills"
    InboxTarget.EXPENSES -> "Open Expenses"
    InboxTarget.EMPLOYEES -> "Open Employees"
    InboxTarget.TRANSFERS -> "Open Transfers"
    InboxTarget.BI_DASHBOARD -> "Open Analytics"
    InboxTarget.SETTINGS -> "Open Settings"
}

@Composable
fun NotificationCenterScreen(
    notifications: List<NotificationEventEntity> = emptyList(),
    onNotificationClick: (NotificationEventEntity) -> Unit = {},
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var readIds by remember { mutableStateOf(NotificationCenterPreferences.getReadNotificationIds(context)) }
    var clearedIds by remember { mutableStateOf(NotificationCenterPreferences.getClearedNotificationIds(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                readIds = NotificationCenterPreferences.getReadNotificationIds(context)
                clearedIds = NotificationCenterPreferences.getClearedNotificationIds(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val visibleNotifications = remember(notifications, clearedIds) {
        notifications.filter { it.id !in clearedIds }
    }
    val unreadCount = remember(visibleNotifications, readIds) {
        visibleNotifications.count { it.id !in readIds }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Royal Medical Blue Inbox Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        listOf(NavyDeep, NavyPrimary, TealSecondary)
                    )
                )
                .padding(horizontal = 8.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("notification_center_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Inbox",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = Color.White
                    )
                    Text(
                        text = "Alerts & updates • Tap any message to open",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
                if (unreadCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(99.dp),
                        color = MaterialTheme.colorScheme.tertiary
                    ) {
                        Text(
                            text = "$unreadCount new",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onTertiary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                }
            }
        }

        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("notification_inbox_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "inbox_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${visibleNotifications.size} Message(s)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(
                                onClick = {
                                    readIds = NotificationCenterPreferences.markAllNotificationsRead(
                                        context,
                                        visibleNotifications.map { it.id }
                                    )
                                },
                                enabled = unreadCount > 0,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("notif_mark_all_read_btn")
                            ) {
                                Icon(Icons.Rounded.DoneAll, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Read All")
                            }
                            TextButton(
                                onClick = {
                                    val readToClear = visibleNotifications.filter { it.id in readIds }.map { it.id }
                                    clearedIds = NotificationCenterPreferences.clearNotificationIds(context, readToClear)
                                },
                                enabled = visibleNotifications.any { it.id in readIds },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("notif_clear_read_btn")
                            ) {
                                Text("Clear Read")
                            }
                        }
                    }
                }
                if (visibleNotifications.isEmpty()) {
                    item(key = "inbox_empty") {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Text(
                                    "You're all caught up",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    "Expiry warnings, low stock alerts, payment dues, and order updates appear here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(items = visibleNotifications, key = { "notif_row_${it.id}" }) { ev ->
                        val isRead = ev.id in readIds
                        val target = remember(ev.id, ev.category, ev.title, ev.body) {
                            resolveInboxTarget(ev)
                        }
                        Surface(
                            onClick = {
                                if (!isRead) {
                                    readIds = NotificationCenterPreferences.markNotificationRead(context, ev.id)
                                }
                                onNotificationClick(ev)
                            },
                            shape = RoundedCornerShape(16.dp),
                            color = if (!isRead) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                            else MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("inbox_item_${ev.id}")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(10.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (!isRead) MaterialTheme.colorScheme.tertiary
                                            else MaterialTheme.colorScheme.outline
                                        )
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = ev.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = ev.category.replace('_', ' '),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = ev.body,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = PharmacyFormatters.formatDateTime(ev.notifiedAt),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = targetLabel(target),
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                    contentDescription = "Open ${targetLabel(target)}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
