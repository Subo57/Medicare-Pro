package com.example.data.repository

import com.example.data.local.*
import com.example.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * Repository for Stage 5 BI Analytics, Preferences, Insights, Alerts,
 * Scheduled Reports, Report History, and Multi-Store Config.
 * All DB snapshot reads execute off the main thread (Dispatchers.IO).
 */
class Stage5Repository(private val db: AppDatabase) {
    private val stage5Dao = db.stage5Dao()
    private val analyticsDao = db.analyticsQueryDao()

    val preferencesFlow: Flow<ReportingFilterPreferencesEntity?> = stage5Dao.observePreferences()
    val scheduledReportsFlow: Flow<List<ScheduledReportEntity>> = stage5Dao.observeScheduledReports()
    val reportHistoryFlow: Flow<List<ReportGenerationHistoryEntity>> = stage5Dao.observeReportHistory()
    val activeInsightsFlow: Flow<List<BusinessInsightEntity>> = stage5Dao.observeActiveInsights()
    val activeAlertsFlow: Flow<List<BusinessAlertEntity>> = stage5Dao.observeActiveAlerts()
    val unreadAlertCountFlow: Flow<Int> = stage5Dao.observeUnreadAlertCount()
    val storesFlow: Flow<List<StoreReportConfigurationEntity>> = stage5Dao.observeStores()

    /**
     * Reactive trigger token that emits whenever ANY underlying transactional table changes,
     * allowing the BI Dashboard to refresh live without polling.
     */
    val dataChangeToken: Flow<Int> = combine(
        combine(
            analyticsDao.observeSalesCount(),
            analyticsDao.observeSalesReturnCount(),
            analyticsDao.observePurchaseCount(),
            analyticsDao.observePurchaseReturnCount(),
            analyticsDao.observeExpenseCount()
        ) { s, sr, p, pr, e -> s + sr + p + pr + e },
        combine(
            analyticsDao.observeSalaryPaymentCount(),
            analyticsDao.observeBatchCount(),
            analyticsDao.observeAdjustmentCount(),
            analyticsDao.observeCustomerCount(),
            analyticsDao.observeSupplierCount()
        ) { sp, b, adj, c, sup -> sp + b + adj + c + sup }
    ) { a, b -> a * 31 + b }

    suspend fun ensureDefaultsSeeded() = withContext(Dispatchers.IO) {
        if (stage5Dao.getPreferences() == null) {
            stage5Dao.upsertPreferences(ReportingFilterPreferencesEntity())
        }
        val stores = stage5Dao.getStoresOnce()
        if (stores.isEmpty()) {
            val settings = analyticsDao.getPharmacySettings() ?: PharmacySettingsEntity()
            stage5Dao.upsertStore(
                StoreReportConfigurationEntity(
                    id = 1L,
                    storeCode = "MAIN",
                    storeName = settings.pharmacyName,
                    city = "",
                    stateName = settings.stateName,
                    gstin = settings.gstin,
                    isPrimary = true,
                    isActive = true
                )
            )
        }
    }

    suspend fun loadSnapshot(): AnalyticsDataSnapshot = withContext(Dispatchers.IO) {
        ensureDefaultsSeeded()
        val settings = analyticsDao.getPharmacySettings() ?: PharmacySettingsEntity()
        val prefs = stage5Dao.getPreferences() ?: ReportingFilterPreferencesEntity()
        AnalyticsDataSnapshot(
            medicines = analyticsDao.getAllMedicines(),
            batches = analyticsDao.getAllBatches(),
            salesInvoices = analyticsDao.getAllSalesInvoices(),
            salesItems = analyticsDao.getAllSalesInvoiceItems(),
            salesPayments = analyticsDao.getAllSalesPayments(),
            salesReturns = analyticsDao.getAllSalesReturns(),
            salesReturnItems = analyticsDao.getAllSalesReturnItems(),
            purchaseInvoices = analyticsDao.getAllPurchaseInvoices(),
            purchaseItems = analyticsDao.getAllPurchaseInvoiceItems(),
            purchasePayments = analyticsDao.getAllPurchasePayments(),
            purchaseReturns = analyticsDao.getAllPurchaseReturns(),
            purchaseReturnItems = analyticsDao.getAllPurchaseReturnItems(),
            purchaseOrders = analyticsDao.getAllPurchaseOrders(),
            suppliers = analyticsDao.getAllSuppliers(),
            customers = analyticsDao.getAllCustomers(),
            customerPayments = analyticsDao.getAllCustomerPayments(),
            expenses = analyticsDao.getAllExpenses(),
            recurringExpenses = analyticsDao.getAllRecurringExpenses(),
            employees = analyticsDao.getAllEmployees(),
            attendance = analyticsDao.getAllAttendance(),
            salaries = analyticsDao.getAllSalaries(),
            salaryPayments = analyticsDao.getAllSalaryPayments(),
            activityLogs = analyticsDao.getRecentActivityLogs(),
            stockAdjustments = analyticsDao.getAllStockAdjustments(),
            stockMovements = analyticsDao.getRecentStockMovements(),
            expiryDisposals = analyticsDao.getAllExpiryDisposals(),
            settings = settings,
            preferences = prefs
        )
    }

    suspend fun persistInsightsAndAlerts(
        insights: List<BusinessInsightEntity>,
        alerts: List<BusinessAlertEntity>
    ) = withContext(Dispatchers.IO) {
        insights.forEach { ins ->
            if (stage5Dao.findInsightByKey(ins.insightKey) == null) {
                stage5Dao.insertInsightIgnore(ins)
            }
        }
        alerts.forEach { al ->
            if (stage5Dao.findAlertByKey(al.dedupeKey) == null) {
                stage5Dao.insertAlertIgnore(al)
                // Mirror into Stage 3 notification_events for cross-module deduplication
                runCatching {
                    db.inventoryControlDao().insertNotificationEvent(
                        NotificationEventEntity(
                            dedupeKey = "BI_${al.dedupeKey}",
                            category = al.alertType,
                            title = al.title,
                            body = al.body,
                            notifiedAt = al.createdAtMillis
                        )
                    )
                }
            }
        }
    }

    suspend fun savePreferences(prefs: ReportingFilterPreferencesEntity) = withContext(Dispatchers.IO) {
        stage5Dao.upsertPreferences(prefs.copy(id = 1, updatedAtMillis = System.currentTimeMillis()))
    }

    suspend fun dismissInsight(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.dismissInsight(id)
    }

    suspend fun markAlertRead(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.markAlertRead(id)
    }

    suspend fun dismissAlert(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.dismissAlert(id)
    }

    suspend fun saveScheduledReport(report: ScheduledReportEntity): Long = withContext(Dispatchers.IO) {
        val nextRun = computeNextRunMillis(report.frequency, report.preferredHour, report.preferredMinute)
        if (report.id == 0L) {
            stage5Dao.insertScheduledReport(report.copy(nextRunAtMillis = nextRun))
        } else {
            stage5Dao.updateScheduledReport(report.copy(nextRunAtMillis = nextRun))
            report.id
        }
    }

    suspend fun markScheduledReportExecuted(report: ScheduledReportEntity, filePath: String) = withContext(Dispatchers.IO) {
        val now = System.currentTimeMillis()
        val next = computeNextRunMillis(report.frequency, report.preferredHour, report.preferredMinute, fromMillis = now + 60_000L)
        stage5Dao.updateScheduledReport(
            report.copy(lastRunAtMillis = now, nextRunAtMillis = next, lastFilePath = filePath)
        )
    }

    suspend fun deleteScheduledReport(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.deleteScheduledReport(id)
    }

    suspend fun recordReportHistory(entry: ReportGenerationHistoryEntity): Long = withContext(Dispatchers.IO) {
        stage5Dao.insertReportHistory(entry)
    }

    suspend fun deleteReportHistory(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.deleteReportHistory(id)
    }

    suspend fun getDueScheduledReports(nowMillis: Long = System.currentTimeMillis()): List<ScheduledReportEntity> =
        withContext(Dispatchers.IO) { stage5Dao.getDueScheduledReports(nowMillis) }

    suspend fun saveStore(store: StoreReportConfigurationEntity): Long = withContext(Dispatchers.IO) {
        stage5Dao.upsertStore(store)
    }

    suspend fun deleteStore(id: Long) = withContext(Dispatchers.IO) {
        stage5Dao.deleteNonPrimaryStore(id)
    }

    suspend fun getPreferencesOnce(): ReportingFilterPreferencesEntity = withContext(Dispatchers.IO) {
        ensureDefaultsSeeded()
        stage5Dao.getPreferences() ?: ReportingFilterPreferencesEntity()
    }

    fun computeNextRunMillis(
        frequency: String,
        hour: Int,
        minute: Int,
        fromMillis: Long = System.currentTimeMillis()
    ): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = fromMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= fromMillis) {
            when (frequency.uppercase()) {
                "WEEKLY" -> cal.add(Calendar.DAY_OF_YEAR, 7)
                "MONTHLY" -> cal.add(Calendar.MONTH, 1)
                else -> cal.add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return cal.timeInMillis
    }

    /**
     * Generates a standardized ExportTableSpec for scheduled or quick exports.
     */
    fun buildScheduledExportSpec(
        reportType: String,
        snapshot: AnalyticsDataSnapshot,
        bundle: BiDashboardBundle
    ): ExportTableSpec {
        return when (reportType.uppercase()) {
            "DAILY_SALES" -> {
                val res = Stage5AnalyticsEngine.buildSalesReport(SalesReportType.DAILY_SALES, snapshot, ReportDateRangeCalculator.resolve(ReportDatePreset.TODAY))
                ExportTableSpec(
                    reportType = "DAILY_SALES",
                    title = "Daily Sales Summary",
                    dateRangeLabel = res.dateRange.label,
                    columns = listOf("Date", "Invoices", "Discount", "GST", "Total"),
                    rows = res.rows.map { listOf(it.col1, it.count.toString(), GstEngine.formatPaise(it.discountPaise), GstEngine.formatPaise(it.taxPaise), GstEngine.formatPaise(it.amountPaise)) },
                    summaryItems = listOf("Total Invoices" to res.totalCount.toString(), "Total Sales" to GstEngine.formatPaise(res.totalAmountPaise)),
                    totalsRow = listOf("TOTAL", res.totalCount.toString(), GstEngine.formatPaise(res.totalDiscountPaise), GstEngine.formatPaise(res.totalTaxPaise), GstEngine.formatPaise(res.totalAmountPaise)),
                    footnote = res.footnote
                )
            }
            "WEEKLY_SALES" -> {
                val res = Stage5AnalyticsEngine.buildSalesReport(SalesReportType.INVOICE_WISE, snapshot, ReportDateRangeCalculator.resolve(ReportDatePreset.LAST_7_DAYS))
                ExportTableSpec(
                    reportType = "WEEKLY_SALES",
                    title = "Weekly Sales Report",
                    dateRangeLabel = res.dateRange.label,
                    columns = listOf("Invoice #", "Customer", "Mode", "Date", "Amount"),
                    rows = res.rows.map { listOf(it.col1, it.col2, it.col3, it.col4, GstEngine.formatPaise(it.amountPaise)) },
                    summaryItems = listOf("Invoices" to res.rows.size.toString(), "Total" to GstEngine.formatPaise(res.totalAmountPaise)),
                    totalsRow = listOf("TOTAL", "", "", "", GstEngine.formatPaise(res.totalAmountPaise)),
                    footnote = res.footnote
                )
            }
            "MONTHLY_EXPENSE" -> {
                val exp = bundle.expenseAnalytics
                ExportTableSpec(
                    reportType = "MONTHLY_EXPENSE",
                    title = "Monthly Expense Summary",
                    dateRangeLabel = exp.dateRange.label,
                    columns = listOf("Category", "Entries", "Amount", "% of Total"),
                    rows = exp.categoryBreakdown.map { listOf(it.category, it.count.toString(), GstEngine.formatPaise(it.amountPaise), Stage5Formatters.formatPercentPlain(it.percentOfTotal)) },
                    summaryItems = listOf("Combined Expenses" to GstEngine.formatPaise(exp.combinedOutflowPaise), "Daily Avg" to GstEngine.formatPaise(exp.dailyAveragePaise)),
                    totalsRow = listOf("TOTAL", "", GstEngine.formatPaise(exp.combinedOutflowPaise), "100.0%"),
                    footnote = "Approved non-salary expenses plus actual payroll payments (no double-counting)."
                )
            }
            "STOCK_SUMMARY" -> {
                val valRows = bundle.inventoryPerf.valuationSummary.rows
                ExportTableSpec(
                    reportType = "STOCK_SUMMARY",
                    title = "Stock Valuation Summary",
                    dateRangeLabel = "Current Snapshot",
                    columns = listOf("Medicine", "Category", "Units", "Cost Value", "MRP Value"),
                    rows = valRows.map { listOf(it.medicineName, it.category, it.totalUnits.toString(), GstEngine.formatPaise(it.costValuePaise), GstEngine.formatPaise(it.mrpValuePaise)) },
                    summaryItems = listOf("Total Units" to bundle.inventory.totalAvailableUnits.toString(), "Cost Valuation" to GstEngine.formatPaise(bundle.financial.inventoryCostValuationPaise)),
                    totalsRow = listOf("TOTAL", "", bundle.inventoryPerf.valuationSummary.totalUnits.toString(), GstEngine.formatPaise(bundle.financial.inventoryCostValuationPaise), GstEngine.formatPaise(bundle.financial.inventoryMrpValuationPaise)),
                    footnote = "Method: ${bundle.valuationMethod.label}."
                )
            }
            "EXPIRY_SUMMARY" -> {
                val items = bundle.inventoryPerf.expiredBatches + bundle.inventoryPerf.nearExpiryBatches
                ExportTableSpec(
                    reportType = "EXPIRY_SUMMARY",
                    title = "Expiry Risk Summary",
                    dateRangeLabel = "Current Snapshot",
                    columns = listOf("Medicine", "Batch", "Status / Days", "Units", "Cost Value"),
                    rows = items.map { listOf(it.col1, it.col2, it.col3, it.count.toString(), GstEngine.formatPaise(it.amountPaise)) },
                    summaryItems = listOf("Expired Value" to GstEngine.formatPaise(bundle.inventoryPerf.expiredValuePaise), "Near-Expiry Value" to GstEngine.formatPaise(bundle.inventoryPerf.nearExpiryValuePaise)),
                    totalsRow = listOf("TOTAL", "", "", items.sumOf { it.count }.toString(), GstEngine.formatPaise(items.sumOf { it.amountPaise })),
                    footnote = "Review and quarantine expired or near-expiry stock."
                )
            }
            else -> {
                val p = bundle.pnl
                ExportTableSpec(
                    reportType = "MONTHLY_BUSINESS",
                    title = "Monthly Business P&L Summary",
                    dateRangeLabel = p.dateRange.label,
                    columns = listOf("Metric", "Amount"),
                    rows = listOf(
                        listOf("Gross Sales", GstEngine.formatPaise(p.grossSalesPaise)),
                        listOf("Sales Returns", GstEngine.formatPaise(p.salesReturnsPaise)),
                        listOf("Net Sales", GstEngine.formatPaise(p.netSalesPaise)),
                        listOf("COGS (Historical Batch Cost)", GstEngine.formatPaise(p.cogsPaise)),
                        listOf("Gross Profit", GstEngine.formatPaise(p.grossProfitPaise)),
                        listOf("Operating Expenses (incl. Payroll)", GstEngine.formatPaise(p.totalOperatingExpensesPaise)),
                        listOf("Est. Operating Profit", GstEngine.formatPaise(p.estimatedOperatingProfitPaise))
                    ),
                    summaryItems = listOf("Gross Margin" to Stage5Formatters.formatPercentPlain(p.grossMarginPct), "Net Margin" to Stage5Formatters.formatPercentPlain(p.netMarginPct)),
                    footnote = p.methodologyDisclosure
                )
            }
        }
    }
}
