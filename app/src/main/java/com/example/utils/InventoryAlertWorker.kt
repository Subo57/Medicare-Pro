package com.example.utils

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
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
import com.example.R
import com.example.data.local.AppDatabase
import com.example.data.local.BillingAuthManager
import com.example.data.local.NotificationEventEntity
import com.example.domain.ExpiryClassifier
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Offline WorkManager job that scans inventory, expiry tiers, supplier payables,
 * purchase orders, and pending returns, emitting deduplicated Android notifications.
 */
class InventoryAlertWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
            cancel(applicationContext)
            return Result.success()
        }
        val db = AppDatabase.getInstance(applicationContext)
        val auth = BillingAuthManager(applicationContext)
        if (!auth.areAlertsEnabled()) return Result.success()

        ensureChannels(applicationContext)
        val dayKey = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).format(Date())
        val controlDao = db.inventoryControlDao()
        val medicines = db.medicineDao().observeMedicinesWithBatches().first()
        val today = ExpiryClassifier.startOfToday()

        var notifId = 3000

        // 1. Low-stock & Out-of-stock
        if (auth.isLowStockAlertEnabled()) {
            medicines.forEach { mwb ->
                val sellable = mwb.sellableStock
                if (sellable <= 0) {
                    emitIfNew(
                        controlDao = controlDao,
                        dedupeKey = "OOS_${mwb.medicine.id}_$dayKey",
                        category = "OUT_OF_STOCK",
                        title = "Out of Stock: ${mwb.medicine.name}",
                        body = "0 sellable units remaining. Create a reorder draft.",
                        refId = mwb.medicine.id,
                        channelId = CHANNEL_INVENTORY,
                        notifId = notifId++
                    )
                } else if (sellable <= mwb.medicine.minStockLevel) {
                    emitIfNew(
                        controlDao = controlDao,
                        dedupeKey = "LOW_${mwb.medicine.id}_$dayKey",
                        category = "LOW_STOCK",
                        title = "Low Stock: ${mwb.medicine.name}",
                        body = "$sellable left (Min: ${mwb.medicine.minStockLevel}).",
                        refId = mwb.medicine.id,
                        channelId = CHANNEL_INVENTORY,
                        notifId = notifId++
                    )
                }
            }
        }

        // 2. Expiry buckets (Expired, ≤7d, ≤15d, ≤30d)
        if (auth.isExpiryAlertEnabled()) {
            medicines.forEach { mwb ->
                mwb.activeBatches.filter { it.availableStock > 0 }.forEach { batch ->
                    val days = ExpiryClassifier.daysUntil(batch.expiryDateMillis, today)
                    val (cat, label) = when {
                        days < 0 -> "EXPIRED" to "EXPIRED (${-days}d ago)"
                        days <= 7 -> "EXPIRY_7" to "Expires in $days day(s)"
                        days <= 15 -> "EXPIRY_15" to "Expires in $days days"
                        days <= 30 -> "EXPIRY_30" to "Expires in $days days"
                        else -> return@forEach
                    }
                    emitIfNew(
                        controlDao = controlDao,
                        dedupeKey = "${cat}_${batch.id}_$dayKey",
                        category = cat,
                        title = "${mwb.medicine.name} • ${batch.batchNumber}",
                        body = "$label (${batch.availableStock} units) — Exp ${PharmacyFormatters.formatDate(batch.expiryDateMillis)}",
                        refId = batch.id,
                        channelId = CHANNEL_EXPIRY,
                        notifId = notifId++
                    )
                }
            }
        }

        // 3. Supplier payables due
        if (auth.isPaymentAlertEnabled()) {
            val purchases = db.purchaseDao().observeAllPurchases().first()
            purchases.filter { it.invoice.balanceDuePaise > 0L }.take(5).forEach { pf ->
                val inv = pf.invoice
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "SUP_DUE_${inv.id}_$dayKey",
                    category = "SUPPLIER_DUE",
                    title = "Supplier Payment Due: ${inv.supplierName}",
                    body = "${GstEngine.formatPaise(inv.balanceDuePaise)} pending on ${inv.purchaseEntryNumber}",
                    refId = inv.id,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }

            // 4. PO deliveries due
            val pos = db.purchaseDao().observeAllPurchaseOrders().first()
            pos.filter {
                it.order.status in setOf("APPROVED", "SENT", "PARTIAL_RECEIVED") &&
                    it.order.expectedDeliveryMillis <= today + 86_400_000L
            }.take(5).forEach { po ->
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "PO_DUE_${po.order.id}_$dayKey",
                    category = "PO_DUE",
                    title = "PO Delivery Due: ${po.order.poNumber}",
                    body = "${po.order.supplierName} • Expected ${PharmacyFormatters.formatDate(po.order.expectedDeliveryMillis)}",
                    refId = po.order.id,
                    channelId = CHANNEL_INVENTORY,
                    notifId = notifId++
                )
            }

            // 5. Pending supplier returns
            val returns = db.purchaseDao().observeAllPurchaseReturns().first()
            returns.filter { it.purchaseReturn.refundStatus == "PENDING" }.take(5).forEach { rf ->
                val r = rf.purchaseReturn
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "RET_PEND_${r.id}_$dayKey",
                    category = "RETURN_PENDING",
                    title = "Pending Debit Note: ${r.debitNoteNumber}",
                    body = "${r.supplierName} • ${GstEngine.formatPaise(r.totalReturnPaise)} awaiting credit note",
                    refId = r.id,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }
        }

        // 6. Stage 4: Overdue customer balances
        if (auth.isCustomerOverdueAlertEnabled()) {
            val customers = db.customerStage4Dao().observeAllCustomers().first()
            customers.filter { !it.isWalkIn && it.isActive && it.outstandingBalancePaise > 0L }.take(5).forEach { c ->
                val overLimit = c.creditLimitPaise > 0L && c.outstandingBalancePaise > c.creditLimitPaise
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "CUST_DUE_${c.id}_$dayKey",
                    category = "CUSTOMER_DUE",
                    title = if (overLimit) "Credit Limit Exceeded: ${c.name}" else "Customer Balance Due: ${c.name}",
                    body = "Outstanding ${GstEngine.formatPaise(c.outstandingBalancePaise)}${if (overLimit) " (Limit: ${GstEngine.formatPaise(c.creditLimitPaise)})" else ""}",
                    refId = c.id,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }
        }

        // 7. Stage 4: Prescription pending verification & refill reminders due
        if (auth.isRxAlertEnabled()) {
            val rxList = db.prescriptionDao().observeAllPrescriptions().first()
            val pendingCount = rxList.count { it.prescription.status == "PENDING_VERIFICATION" && !it.prescription.isArchived }
            if (pendingCount > 0) {
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "RX_PENDING_$dayKey",
                    category = "RX_PENDING",
                    title = "$pendingCount Prescription(s) Pending Verification",
                    body = "Manual pharmacist verification required before dispensing.",
                    refId = 0L,
                    channelId = CHANNEL_INVENTORY,
                    notifId = notifId++
                )
            }
            val reminders = db.prescriptionDao().observeAllRefillReminders().first()
            reminders.filter {
                it.status == "PENDING" && it.reminderDateMillis <= today + 3L * 86_400_000L
            }.take(5).forEach { rem ->
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "REFILL_${rem.id}_$dayKey",
                    category = "REFILL_DUE",
                    title = "Refill Reminder: ${rem.customerName}",
                    body = "${rem.medicineName.ifBlank { "Prescription refill" }} due ${PharmacyFormatters.formatDate(rem.reminderDateMillis)}",
                    refId = rem.id,
                    channelId = CHANNEL_INVENTORY,
                    notifId = notifId++
                )
            }
        }

        // 8. Stage 4: Recurring expenses due & pending approvals
        if (auth.isExpenseAlertEnabled()) {
            val recurring = db.expenseDao().observeRecurringExpenses().first()
            recurring.filter { it.isActive && it.nextDueDateMillis <= today + 2L * 86_400_000L }.take(5).forEach { rec ->
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "REC_EXP_${rec.id}_$dayKey",
                    category = "RECURRING_EXPENSE_DUE",
                    title = "Recurring Expense Due: ${rec.title}",
                    body = "${GstEngine.formatPaise(rec.amountPaise)} • Due ${PharmacyFormatters.formatDate(rec.nextDueDateMillis)}",
                    refId = rec.id,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }
            val draftExpenses = db.expenseDao().observeAllExpenses().first().count { it.approvalStatus == "DRAFT" }
            if (draftExpenses > 0) {
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "EXP_APPROVAL_$dayKey",
                    category = "EXPENSE_PENDING_APPROVAL",
                    title = "$draftExpenses Expense(s) Awaiting Approval",
                    body = "Review draft expenses in Expense Management.",
                    refId = 0L,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }
        }

        // 9. Stage 4: Pending employee salaries
        if (auth.isStaffAlertEnabled()) {
            val unpaidSalaries = db.employeeDao().observeAllSalaries().first()
                .filter { it.status in setOf("PENDING", "PARTIAL") }
            if (unpaidSalaries.isNotEmpty()) {
                val totalDue = unpaidSalaries.sumOf { (it.netPayablePaise - it.paidPaise).coerceAtLeast(0L) }
                emitIfNew(
                    controlDao = controlDao,
                    dedupeKey = "SALARY_DUE_$dayKey",
                    category = "SALARY_DUE",
                    title = "Pending Salary Payments (${unpaidSalaries.size})",
                    body = "Total remaining payable: ${GstEngine.formatPaise(totalDue)}",
                    refId = 0L,
                    channelId = CHANNEL_PAYABLES,
                    notifId = notifId++
                )
            }
        }

        return Result.success()
    }

    private suspend fun emitIfNew(
        controlDao: com.example.data.local.InventoryControlDao,
        dedupeKey: String,
        category: String,
        title: String,
        body: String,
        refId: Long,
        channelId: String,
        notifId: Int
    ) {
        if (controlDao.countNotificationByKey(dedupeKey) > 0) return
        controlDao.insertNotificationEvent(
            NotificationEventEntity(
                dedupeKey = dedupeKey,
                category = category,
                title = title,
                body = body,
                referenceId = refId
            )
        )
        postSystemNotification(applicationContext, channelId, notifId, title, body)
    }

    companion object {
        const val CHANNEL_EXPIRY = "medicare_expiry_alerts"
        const val CHANNEL_INVENTORY = "medicare_inventory_alerts"
        const val CHANNEL_PAYABLES = "medicare_payables_alerts"
        private const val WORK_NAME = "medicare_daily_inventory_alerts"

        fun schedulePeriodic(context: Context) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) {
                cancel(context)
                return
            }
            runCatching {
                val request = PeriodicWorkRequestBuilder<InventoryAlertWorker>(12, TimeUnit.HOURS).build()
                WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                    WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
            }
        }

        fun cancel(context: Context) {
            runCatching {
                WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            }
        }

        fun ensureChannels(context: Context) {
            NotificationCenterPreferences.ensureAllChannels(context)
        }

        private fun postSystemNotification(
            context: Context,
            channelId: String,
            notifId: Int,
            title: String,
            body: String
        ) {
            if (AdminOrderNotificationHelper.isCurrentlyAdminSession()) return
            if (!NotificationCenterPreferences.isChannelDispatchAllowed(context, channelId)) return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val builder = NotificationCompat.Builder(context, channelId)
                .setSmallIcon(R.drawable.ic_stat_medicare)
                .setContentTitle(title)
                .setContentText(body)
            NotificationCenterPreferences.applyPreferencesToBuilder(
                context = context,
                builder = builder,
                title = title,
                body = body,
                highImportanceByDefault = channelId == CHANNEL_EXPIRY
            )
            runCatching { NotificationManagerCompat.from(context).notify(notifId, builder.build()) }
        }
    }
}
