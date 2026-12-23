package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface Stage5Dao {
    // --- Reporting Filter Preferences (singleton row id = 1) ---
    @Query("SELECT * FROM reporting_filter_preferences WHERE id = 1")
    fun observePreferences(): Flow<ReportingFilterPreferencesEntity?>

    @Query("SELECT * FROM reporting_filter_preferences WHERE id = 1")
    suspend fun getPreferences(): ReportingFilterPreferencesEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPreferences(prefs: ReportingFilterPreferencesEntity)

    // --- Scheduled Reports ---
    @Query("SELECT * FROM scheduled_reports ORDER BY isActive DESC, nextRunAtMillis ASC")
    fun observeScheduledReports(): Flow<List<ScheduledReportEntity>>

    @Query("SELECT * FROM scheduled_reports WHERE isActive = 1 AND nextRunAtMillis <= :nowMillis")
    suspend fun getDueScheduledReports(nowMillis: Long): List<ScheduledReportEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScheduledReport(report: ScheduledReportEntity): Long

    @Update
    suspend fun updateScheduledReport(report: ScheduledReportEntity)

    @Query("DELETE FROM scheduled_reports WHERE id = :id")
    suspend fun deleteScheduledReport(id: Long)

    // --- Report Generation History ---
    @Query("SELECT * FROM report_generation_history ORDER BY generatedAtMillis DESC LIMIT 200")
    fun observeReportHistory(): Flow<List<ReportGenerationHistoryEntity>>

    @Query("SELECT * FROM report_generation_history ORDER BY generatedAtMillis DESC LIMIT 200")
    suspend fun getReportHistoryOnce(): List<ReportGenerationHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReportHistory(entry: ReportGenerationHistoryEntity): Long

    @Query("DELETE FROM report_generation_history WHERE id = :id")
    suspend fun deleteReportHistory(id: Long)

    // --- Business Insights ---
    @Query("SELECT * FROM business_insights WHERE isDismissed = 0 ORDER BY detectedAtMillis DESC")
    fun observeActiveInsights(): Flow<List<BusinessInsightEntity>>

    @Query("SELECT * FROM business_insights WHERE insightKey = :key LIMIT 1")
    suspend fun findInsightByKey(key: String): BusinessInsightEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertInsightIgnore(insight: BusinessInsightEntity): Long

    @Query("UPDATE business_insights SET isDismissed = 1 WHERE id = :id")
    suspend fun dismissInsight(id: Long)

    @Query("DELETE FROM business_insights WHERE isDismissed = 0 AND detectedAtMillis < :beforeMillis")
    suspend fun pruneOldInsights(beforeMillis: Long)

    // --- Business Alerts ---
    @Query("SELECT * FROM business_alerts WHERE isDismissed = 0 ORDER BY createdAtMillis DESC")
    fun observeActiveAlerts(): Flow<List<BusinessAlertEntity>>

    @Query("SELECT * FROM business_alerts WHERE dedupeKey = :dedupeKey LIMIT 1")
    suspend fun findAlertByKey(dedupeKey: String): BusinessAlertEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAlertIgnore(alert: BusinessAlertEntity): Long

    @Query("UPDATE business_alerts SET isRead = 1 WHERE id = :id")
    suspend fun markAlertRead(id: Long)

    @Query("UPDATE business_alerts SET isDismissed = 1, isRead = 1 WHERE id = :id")
    suspend fun dismissAlert(id: Long)

    @Query("SELECT COUNT(*) FROM business_alerts WHERE isDismissed = 0 AND isRead = 0")
    fun observeUnreadAlertCount(): Flow<Int>

    // --- Store Report Configurations (multi-store ready, works fully offline with 1 primary store) ---
    @Query("SELECT * FROM store_report_configurations ORDER BY isPrimary DESC, storeName ASC")
    fun observeStores(): Flow<List<StoreReportConfigurationEntity>>

    @Query("SELECT * FROM store_report_configurations ORDER BY isPrimary DESC, storeName ASC")
    suspend fun getStoresOnce(): List<StoreReportConfigurationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertStore(store: StoreReportConfigurationEntity): Long

    @Query("DELETE FROM store_report_configurations WHERE id = :id AND isPrimary = 0")
    suspend fun deleteNonPrimaryStore(id: Long)
}

/**
 * Indexed read-only aggregation queries spanning Stage 1–4 transactional tables.
 * Emits reactive change tokens so the BI Dashboard refreshes automatically after any transaction.
 */
@Dao
interface AnalyticsQueryDao {
    // Lightweight reactive change-signal flows for live BI refresh
    @Query("SELECT COUNT(*) FROM sales_invoices")
    fun observeSalesCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sales_returns")
    fun observeSalesReturnCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM purchase_invoices")
    fun observePurchaseCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM purchase_returns")
    fun observePurchaseReturnCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM expenses")
    fun observeExpenseCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM employee_salary_payments")
    fun observeSalaryPaymentCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM medicine_batches")
    fun observeBatchCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM stock_adjustments")
    fun observeAdjustmentCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM customers")
    fun observeCustomerCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM suppliers")
    fun observeSupplierCount(): Flow<Int>

    // Full snapshot reads (executed strictly on Dispatchers.IO)
    @Query("SELECT * FROM medicines ORDER BY name ASC")
    suspend fun getAllMedicines(): List<MedicineEntity>

    @Query("SELECT * FROM medicine_batches ORDER BY expiryDateMillis ASC")
    suspend fun getAllBatches(): List<MedicineBatchEntity>

    @Query("SELECT * FROM sales_invoices ORDER BY createdAt DESC")
    suspend fun getAllSalesInvoices(): List<SalesInvoiceEntity>

    @Query("SELECT * FROM sales_invoice_items")
    suspend fun getAllSalesInvoiceItems(): List<SalesInvoiceItemEntity>

    @Query("SELECT * FROM sales_payments ORDER BY paidAt DESC")
    suspend fun getAllSalesPayments(): List<SalesPaymentEntity>

    @Query("SELECT * FROM sales_returns ORDER BY createdAt DESC")
    suspend fun getAllSalesReturns(): List<SalesReturnEntity>

    @Query("SELECT * FROM sales_return_items")
    suspend fun getAllSalesReturnItems(): List<SalesReturnItemEntity>

    @Query("SELECT * FROM purchase_invoices ORDER BY purchaseDateMillis DESC")
    suspend fun getAllPurchaseInvoices(): List<PurchaseInvoiceEntity>

    @Query("SELECT * FROM purchase_invoice_items")
    suspend fun getAllPurchaseInvoiceItems(): List<PurchaseInvoiceItemEntity>

    @Query("SELECT * FROM purchase_payments ORDER BY paymentDateMillis DESC")
    suspend fun getAllPurchasePayments(): List<PurchasePaymentEntity>

    @Query("SELECT * FROM purchase_returns ORDER BY createdAt DESC")
    suspend fun getAllPurchaseReturns(): List<PurchaseReturnEntity>

    @Query("SELECT * FROM purchase_return_items")
    suspend fun getAllPurchaseReturnItems(): List<PurchaseReturnItemEntity>

    @Query("SELECT * FROM purchase_orders ORDER BY createdAt DESC")
    suspend fun getAllPurchaseOrders(): List<PurchaseOrderEntity>

    @Query("SELECT * FROM suppliers ORDER BY name ASC")
    suspend fun getAllSuppliers(): List<SupplierEntity>

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomers(): List<CustomerEntity>

    @Query("SELECT * FROM customer_payments ORDER BY paymentDateMillis DESC")
    suspend fun getAllCustomerPayments(): List<CustomerPaymentEntity>

    @Query("SELECT * FROM expenses ORDER BY expenseDateMillis DESC")
    suspend fun getAllExpenses(): List<ExpenseEntity>

    @Query("SELECT * FROM recurring_expenses ORDER BY nextDueDateMillis ASC")
    suspend fun getAllRecurringExpenses(): List<RecurringExpenseEntity>

    @Query("SELECT * FROM employees ORDER BY fullName ASC")
    suspend fun getAllEmployees(): List<EmployeeEntity>

    @Query("SELECT * FROM employee_attendance ORDER BY dateKey DESC")
    suspend fun getAllAttendance(): List<EmployeeAttendanceEntity>

    @Query("SELECT * FROM employee_salaries ORDER BY monthKey DESC")
    suspend fun getAllSalaries(): List<EmployeeSalaryEntity>

    @Query("SELECT * FROM employee_salary_payments ORDER BY paymentDateMillis DESC")
    suspend fun getAllSalaryPayments(): List<EmployeeSalaryPaymentEntity>

    @Query("SELECT * FROM employee_activity_logs ORDER BY timestamp DESC LIMIT 500")
    suspend fun getRecentActivityLogs(): List<EmployeeActivityLogEntity>

    @Query("SELECT * FROM stock_adjustments ORDER BY timestamp DESC")
    suspend fun getAllStockAdjustments(): List<StockAdjustmentEntity>

    @Query("SELECT * FROM stock_movements ORDER BY timestamp DESC LIMIT 1000")
    suspend fun getRecentStockMovements(): List<StockMovementEntity>

    @Query("SELECT * FROM expiry_disposals ORDER BY timestamp DESC")
    suspend fun getAllExpiryDisposals(): List<ExpiryDisposalEntity>

    @Query("SELECT * FROM pharmacy_settings WHERE id = 1")
    suspend fun getPharmacySettings(): PharmacySettingsEntity?
}
