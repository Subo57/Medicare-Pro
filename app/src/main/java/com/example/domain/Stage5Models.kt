package com.example.domain

import com.example.data.local.*
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Stage 5 Domain Models, Date Filters, Report Types, and DTOs.
 * All monetary amounts use exact integer paise (100 paise = ₹1.00).
 */

enum class ReportDatePreset(val label: String, val shortLabel: String) {
    TODAY("Today", "Today"),
    YESTERDAY("Yesterday", "Yesterday"),
    LAST_7_DAYS("Last 7 Days", "7D"),
    LAST_30_DAYS("Last 30 Days", "30D"),
    THIS_MONTH("This Month", "This Mo"),
    LAST_MONTH("Last Month", "Last Mo"),
    THIS_QUARTER("This Quarter", "Quarter"),
    THIS_YEAR("This Year", "Year"),
    CUSTOM("Custom Range", "Custom");

    companion object {
        fun fromName(value: String?): ReportDatePreset =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: THIS_MONTH
    }
}

data class DateRangeBounds(
    val preset: ReportDatePreset,
    val startMillis: Long,
    val endMillis: Long, // inclusive end of local day (23:59:59.999)
    val label: String,
    val daysCount: Int
) {
    fun contains(timestampMillis: Long): Boolean = timestampMillis in startMillis..endMillis

    fun previousPeriod(): DateRangeBounds {
        val duration = (endMillis - startMillis + 1L).coerceAtLeast(86_400_000L)
        val prevEnd = startMillis - 1L
        val prevStart = prevEnd - duration + 1L
        return DateRangeBounds(
            preset = ReportDatePreset.CUSTOM,
            startMillis = prevStart,
            endMillis = prevEnd,
            label = "Prev ${daysCount}d",
            daysCount = daysCount
        )
    }
}

object ReportDateRangeCalculator {
    private val fmtShort: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM", Locale.ENGLISH)
    }
    private val fmtFull: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    }
    private val fmtDayKey: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
    }
    private val fmtMonthKey: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.ENGLISH)
    }
    private val fmtMonthLabel: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM yy", Locale.ENGLISH)
    }

    fun resolve(
        preset: ReportDatePreset,
        customStartMillis: Long? = null,
        customEndMillis: Long? = null,
        nowMillis: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault()
    ): DateRangeBounds {
        fun startOfDay(cal: Calendar): Calendar = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        fun endOfDay(cal: Calendar): Calendar = (cal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 59)
            set(Calendar.MILLISECOND, 999)
        }

        val now = Calendar.getInstance(tz).apply { timeInMillis = nowMillis }
        val (sCal, eCal) = when (preset) {
            ReportDatePreset.TODAY -> startOfDay(now) to endOfDay(now)
            ReportDatePreset.YESTERDAY -> {
                val y = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
                startOfDay(y) to endOfDay(y)
            }
            ReportDatePreset.LAST_7_DAYS -> {
                val s = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -6) }
                startOfDay(s) to endOfDay(now)
            }
            ReportDatePreset.LAST_30_DAYS -> {
                val s = (now.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -29) }
                startOfDay(s) to endOfDay(now)
            }
            ReportDatePreset.THIS_MONTH -> {
                val s = (now.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                startOfDay(s) to endOfDay(now)
            }
            ReportDatePreset.LAST_MONTH -> {
                val s = (now.clone() as Calendar).apply {
                    add(Calendar.MONTH, -1)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val e = (s.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                startOfDay(s) to endOfDay(e)
            }
            ReportDatePreset.THIS_QUARTER -> {
                val qStartMonth = (now.get(Calendar.MONTH) / 3) * 3
                val s = (now.clone() as Calendar).apply {
                    set(Calendar.MONTH, qStartMonth)
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                startOfDay(s) to endOfDay(now)
            }
            ReportDatePreset.THIS_YEAR -> {
                val s = (now.clone() as Calendar).apply { set(Calendar.DAY_OF_YEAR, 1) }
                startOfDay(s) to endOfDay(now)
            }
            ReportDatePreset.CUSTOM -> {
                val s = Calendar.getInstance(tz).apply { timeInMillis = customStartMillis ?: nowMillis }
                val e = Calendar.getInstance(tz).apply { timeInMillis = customEndMillis ?: nowMillis }
                val ordered = if (s.timeInMillis <= e.timeInMillis) s to e else e to s
                startOfDay(ordered.first) to endOfDay(ordered.second)
            }
        }
        val days = (((eCal.timeInMillis - sCal.timeInMillis) / 86_400_000L) + 1L).toInt().coerceAtLeast(1)
        val label = if (preset == ReportDatePreset.CUSTOM) {
            "${fmtShort.get()!!.format(Date(sCal.timeInMillis))} – ${fmtFull.get()!!.format(Date(eCal.timeInMillis))}"
        } else {
            "${preset.label} (${fmtShort.get()!!.format(Date(sCal.timeInMillis))}–${fmtShort.get()!!.format(Date(eCal.timeInMillis))})"
        }
        return DateRangeBounds(
            preset = preset,
            startMillis = sCal.timeInMillis,
            endMillis = eCal.timeInMillis,
            label = label,
            daysCount = days
        )
    }

    fun dayKey(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        fmtDayKey.get()!!.apply { timeZone = tz }.format(Date(millis))

    fun monthKey(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        fmtMonthKey.get()!!.apply { timeZone = tz }.format(Date(millis))

    fun shortDayLabel(millis: Long, tz: TimeZone = TimeZone.getDefault()): String =
        fmtShort.get()!!.apply { timeZone = tz }.format(Date(millis))

    fun shortMonthLabel(monthKey: String): String = runCatching {
        val parsed = fmtMonthKey.get()!!.parse(monthKey) ?: return monthKey
        fmtMonthLabel.get()!!.format(parsed)
    }.getOrDefault(monthKey)
}

/**
 * Raw immutable snapshot pulled from Room on Dispatchers.IO.
 */
data class AnalyticsDataSnapshot(
    val medicines: List<MedicineEntity>,
    val batches: List<MedicineBatchEntity>,
    val salesInvoices: List<SalesInvoiceEntity>,
    val salesItems: List<SalesInvoiceItemEntity>,
    val salesPayments: List<SalesPaymentEntity>,
    val salesReturns: List<SalesReturnEntity>,
    val salesReturnItems: List<SalesReturnItemEntity>,
    val purchaseInvoices: List<PurchaseInvoiceEntity>,
    val purchaseItems: List<PurchaseInvoiceItemEntity>,
    val purchasePayments: List<PurchasePaymentEntity>,
    val purchaseReturns: List<PurchaseReturnEntity>,
    val purchaseReturnItems: List<PurchaseReturnItemEntity>,
    val purchaseOrders: List<PurchaseOrderEntity>,
    val suppliers: List<SupplierEntity>,
    val customers: List<CustomerEntity>,
    val customerPayments: List<CustomerPaymentEntity>,
    val expenses: List<ExpenseEntity>,
    val recurringExpenses: List<RecurringExpenseEntity>,
    val employees: List<EmployeeEntity>,
    val attendance: List<EmployeeAttendanceEntity>,
    val salaries: List<EmployeeSalaryEntity>,
    val salaryPayments: List<EmployeeSalaryPaymentEntity>,
    val activityLogs: List<EmployeeActivityLogEntity>,
    val stockAdjustments: List<StockAdjustmentEntity>,
    val stockMovements: List<StockMovementEntity>,
    val expiryDisposals: List<ExpiryDisposalEntity>,
    val settings: PharmacySettingsEntity,
    val preferences: ReportingFilterPreferencesEntity
)

// --- Chart Series Models ---

data class ChartPoint(
    val label: String,
    val valuePaise: Long,
    val secondaryValuePaise: Long = 0L,
    val count: Int = 0
)

data class ChartSlice(
    val label: String,
    val valuePaise: Long,
    val count: Int = 0,
    val percent: Double = 0.0
)

// --- Module 1: BI Dashboard Overview ---

data class FinancialOverview(
    val totalSalesPaise: Long,
    val salesReturnsPaise: Long,
    val netSalesPaise: Long,
    val totalPurchasesPaise: Long,
    val purchaseReturnsPaise: Long,
    val netPurchasesPaise: Long,
    val cogsPaise: Long,
    val grossProfitPaise: Long,
    val grossMarginPct: Double,
    val totalOperatingExpensesPaise: Long, // excludes "Staff Salaries" when payroll added
    val payrollPaidPaise: Long,
    val estimatedOperatingProfitPaise: Long,
    val operatingMarginPct: Double,
    val cashReceivedPaise: Long, // sales payments + customer credit collections (cash/UPI/bank/card)
    val customerOutstandingPaise: Long,
    val supplierOutstandingPaise: Long,
    val inventoryCostValuationPaise: Long,
    val inventoryMrpValuationPaise: Long,
    val cogsFromPurchaseItemCount: Int,
    val cogsFromBatchFallbackCount: Int,
    val cogsMissingCostCount: Int
)

data class SalesOverview(
    val todaySalesPaise: Long,
    val weeklySalesPaise: Long,
    val monthlySalesPaise: Long,
    val yearlySalesPaise: Long,
    val periodInvoicesCount: Int,
    val averageBillValuePaise: Long,
    val uniqueCustomersCount: Int,
    val salesReturnsCount: Int,
    val salesReturnsPaise: Long,
    val cancelledInvoicesCount: Int
)

data class InventoryOverview(
    val totalMedicines: Int,
    val totalAvailableUnits: Int,
    val lowStockCount: Int,
    val outOfStockCount: Int,
    val expiredStockUnits: Int,
    val expiredStockValuePaise: Long,
    val nearExpiryStockUnits: Int,
    val nearExpiryStockValuePaise: Long,
    val fastMovingCount: Int,
    val slowMovingCount: Int,
    val nonMovingCount: Int
)

data class PeriodComparison(
    val label: String,
    val currentPaise: Long,
    val previousPaise: Long,
    val deltaPaise: Long,
    val growthPct: Double? // null when previous == 0 (avoid misleading infinity %)
)

data class RankedEntityRow(
    val id: Long,
    val title: String,
    val subtitle: String,
    val primaryAmountPaise: Long,
    val secondaryAmountPaise: Long = 0L,
    val quantity: Int = 0
)

// --- Module 2: 20 Sales Reports ---

enum class SalesReportType(val title: String, val shortLabel: String) {
    DAILY_SALES("Daily Sales Report", "Daily"),
    WEEKLY_SALES("Weekly Sales Report", "Weekly"),
    MONTHLY_SALES("Monthly Sales Report", "Monthly"),
    YEARLY_SALES("Yearly Sales Report", "Yearly"),
    DATE_WISE("Date-Wise Sales Report", "Date-wise"),
    INVOICE_WISE("Invoice-Wise Sales Report", "Invoices"),
    MEDICINE_WISE("Medicine-Wise Sales Report", "Medicines"),
    CATEGORY_WISE("Category-Wise Sales Report", "Categories"),
    MANUFACTURER_WISE("Manufacturer-Wise Sales Report", "Brands"),
    CUSTOMER_WISE("Customer-Wise Sales Report", "Customers"),
    CASH_SALES("Cash Sales Report", "Cash"),
    UPI_SALES("UPI Sales Report", "UPI"),
    CARD_SALES("Card Sales Report", "Card"),
    CREDIT_SALES("Credit Sales Report", "Credit"),
    SALES_RETURNS("Sales Returns Report", "Returns"),
    DISCOUNT_REPORT("Discount Report", "Discounts"),
    AVERAGE_BILL_VALUE("Average Bill Value Report", "Avg Bill"),
    HOURLY_TREND("Hourly Sales Trend", "Hourly"),
    SALESPERSON_WISE("Salesperson-Wise Sales", "Staff"),
    CANCELLED_INVOICES("Cancelled Invoices Report", "Cancelled")
}

data class GenericReportRow(
    val id: String,
    val col1: String,
    val col2: String = "",
    val col3: String = "",
    val col4: String = "",
    val count: Int = 0,
    val amountPaise: Long = 0L,
    val secondaryAmountPaise: Long = 0L,
    val taxPaise: Long = 0L,
    val discountPaise: Long = 0L,
    val status: String = ""
)

data class SalesReportResult(
    val type: SalesReportType,
    val dateRange: DateRangeBounds,
    val headers: List<String>,
    val rows: List<GenericReportRow>,
    val totalCount: Int,
    val totalAmountPaise: Long,
    val totalSecondaryPaise: Long = 0L,
    val totalDiscountPaise: Long = 0L,
    val totalTaxPaise: Long = 0L,
    val footnote: String = ""
)

// --- Module 3: Profit & Loss Statement ---

data class ExpenseCategoryBreakdown(
    val category: String,
    val amountPaise: Long,
    val count: Int,
    val percentOfTotal: Double
)

data class ProfitAndLossReport(
    val dateRange: DateRangeBounds,
    val valuationMethod: ValuationMethod,
    val grossSalesPaise: Long,
    val totalDiscountsPaise: Long,
    val salesReturnsPaise: Long,
    val netSalesPaise: Long,
    val cogsPaise: Long,
    val grossProfitPaise: Long,
    val grossMarginPct: Double,
    val salaryExpensesPaise: Long,
    val rentExpensesPaise: Long,
    val electricityExpensesPaise: Long,
    val transportExpensesPaise: Long,
    val otherExpensesPaise: Long,
    val totalOperatingExpensesPaise: Long, // salary + rent + electricity + transport + other (no double counting)
    val expenseBreakdown: List<ExpenseCategoryBreakdown>,
    val estimatedOperatingProfitPaise: Long,
    val netMarginPct: Double,
    val cogsPurchaseItemLines: Int,
    val cogsBatchFallbackLines: Int,
    val cogsMissingCostLines: Int,
    val excludedSalaryCategoryExpensePaise: Long,
    val methodologyDisclosure: String
)

// --- Module 4: Purchase Analytics ---

data class MedicinePriceHistoryRow(
    val medicineId: Long,
    val medicineName: String,
    val purchaseCount: Int,
    val minPricePaise: Long,
    val avgPricePaise: Long,
    val maxPricePaise: Long,
    val latestPricePaise: Long,
    val changePctFromPrev: Double?
)

data class PurchaseAnalyticsReport(
    val dateRange: DateRangeBounds,
    val totalInvoices: Int,
    val totalPurchasesPaise: Long,
    val totalReturnsPaise: Long,
    val netPurchasesPaise: Long,
    val totalDiscountsPaise: Long,
    val totalTaxPaise: Long,
    val totalPaidOnInvoicesPaise: Long,
    val totalOutstandingPaise: Long,
    val dailyTrend: List<ChartPoint>,
    val monthlyTrend: List<ChartPoint>,
    val supplierBreakdown: List<RankedEntityRow>,
    val medicineBreakdown: List<RankedEntityRow>,
    val manufacturerBreakdown: List<RankedEntityRow>,
    val batchBreakdown: List<GenericReportRow>,
    val priceHistory: List<MedicinePriceHistoryRow>,
    val poTotalCount: Int,
    val poFulfilledCount: Int,
    val poPendingCount: Int,
    val avgPurchaseFrequencyDays: Double
)

// --- Module 5: Medicine-Wise Profitability ---

enum class MedicineProfitFilter(val label: String) {
    ALL("All"),
    MOST_PROFITABLE("Most Profitable"),
    HIGHEST_REVENUE("Highest Revenue"),
    LOWEST_MARGIN("Lowest Margin"),
    FAST_MOVING("Fast-Moving"),
    SLOW_MOVING("Slow-Moving"),
    NON_MOVING("Non-Moving")
}

data class MedicineProfitRow(
    val medicineId: Long,
    val medicineName: String,
    val category: String,
    val manufacturer: String,
    val unitsSold: Int,
    val returnedUnits: Int,
    val netUnitsSold: Int,
    val salesRevenuePaise: Long,
    val cogsPaise: Long,
    val grossProfitPaise: Long,
    val marginPct: Double,
    val currentStock: Int,
    val stockCostValuePaise: Long,
    val velocityTag: String, // FAST, NORMAL, SLOW, NON_MOVING
    val hasMissingCost: Boolean
)

// --- Module 6: Inventory Performance Analytics ---

data class InventoryAgeingBucket(
    val label: String,
    val units: Int,
    val valuePaise: Long,
    val batchCount: Int
)

data class InventoryPerformanceReport(
    val valuationMethod: ValuationMethod,
    val valuationSummary: InventoryValuationSummary,
    val totalMedicines: Int,
    val availableUnits: Int,
    val lowStockMedicines: List<GenericReportRow>,
    val outOfStockMedicines: List<GenericReportRow>,
    val expiredBatches: List<GenericReportRow>,
    val nearExpiryBatches: List<GenericReportRow>,
    val expiredValuePaise: Long,
    val nearExpiryValuePaise: Long,
    val damagedValuePaise: Long,
    val deadStockMedicines: List<GenericReportRow>,
    val fastMoving: List<MedicineProfitRow>,
    val slowMoving: List<MedicineProfitRow>,
    val nonMoving: List<MedicineProfitRow>,
    val ageingBuckets: List<InventoryAgeingBucket>,
    val cogsInPeriodPaise: Long,
    val avgInventoryValuePaise: Long,
    val turnoverRatio: Double?,
    val avgHoldingDays: Double?,
    val sellThroughRatePct: Double?,
    val daysOfStockRemaining: Double?,
    val recentAdjustments: List<StockAdjustmentEntity>,
    val recentMovements: List<StockMovementEntity>,
    val formulaDisclosure: String
)

// --- Module 7: Customer Analytics ---

enum class CustomerSegment(val label: String) {
    ALL("All"),
    HIGH_VALUE("High-Value"),
    REGULAR("Regular"),
    NEW("New"),
    CREDIT("Credit"),
    OVERDUE("Overdue"),
    INACTIVE("Inactive")
}

data class CustomerAnalyticsRow(
    val customerId: Long,
    val name: String,
    val mobile: String,
    val customerType: String,
    val segment: CustomerSegment,
    val invoiceCount: Int,
    val totalSalesPaise: Long,
    val totalProfitContributionPaise: Long,
    val avgBillValuePaise: Long,
    val outstandingPaise: Long,
    val lastPurchaseMillis: Long?,
    val daysSinceLastPurchase: Int?
)

data class CustomerAnalyticsReport(
    val totalCustomers: Int,
    val activeCustomers: Int,
    val newCustomersInPeriod: Int,
    val creditCustomersCount: Int,
    val overdueCustomersCount: Int,
    val inactiveCustomersCount: Int,
    val totalOutstandingPaise: Long,
    val rows: List<CustomerAnalyticsRow>
)

// --- Module 8: Supplier Analytics ---

data class SupplierAnalyticsRow(
    val supplierId: Long,
    val name: String,
    val gstin: String,
    val invoiceCount: Int,
    val totalPurchasePaise: Long,
    val totalReturnsPaise: Long,
    val returnRatePct: Double,
    val pendingPayablePaise: Long,
    val poCompletedCount: Int,
    val poPendingCount: Int,
    val avgFrequencyDays: Double?,
    val deliveryNote: String
)

data class SupplierAnalyticsReport(
    val totalSuppliers: Int,
    val activeSuppliersInPeriod: Int,
    val totalPayablePaise: Long,
    val rows: List<SupplierAnalyticsRow>,
    val dataCompletenessNote: String
)

// --- Module 9: Expense Analytics ---

data class ExpenseAnalyticsReport(
    val dateRange: DateRangeBounds,
    val approvedExpensesTotalPaise: Long,
    val payrollPaidInPeriodPaise: Long,
    val combinedOutflowPaise: Long, // excl double-count of "Staff Salaries"
    val pendingDraftCount: Int,
    val pendingDraftPaise: Long,
    val recurringActiveCount: Int,
    val recurringMonthlyEstPaise: Long,
    val dailyAveragePaise: Long,
    val expenseVsSalesRatioPct: Double?,
    val momGrowthPct: Double?,
    val categoryBreakdown: List<ExpenseCategoryBreakdown>,
    val dailyTrend: List<ChartPoint>,
    val monthlyTrend: List<ChartPoint>,
    val topExpenses: List<ExpenseEntity>
)

// --- Module 10: Employee Performance Analytics ---

data class EmployeeAnalyticsRow(
    val employeeId: Long,
    val employeeCode: String,
    val fullName: String,
    val designation: String,
    val presentDays: Int,
    val halfDays: Int,
    val leaveDays: Int,
    val absentDays: Int,
    val salaryPaidPaise: Long,
    val salaryDuePaise: Long,
    val associatedBillsCount: Int,
    val associatedSalesPaise: Long,
    val avgBillValuePaise: Long,
    val authorizedAdjustmentsCount: Int
)

data class EmployeeAnalyticsReport(
    val dateRange: DateRangeBounds,
    val activeEmployeesCount: Int,
    val totalSalaryPaidPaise: Long,
    val totalSalaryPendingPaise: Long,
    val rows: List<EmployeeAnalyticsRow>,
    val recentLogs: List<EmployeeActivityLogEntity>,
    val attributionNote: String
)

// --- Module 11: GST & Tax Reporting ---

data class HsnTaxSummaryRow(
    val hsnCode: String,
    val gstRate: String,
    val taxableSalesPaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val totalTaxPaise: Long,
    val qty: Int
)

data class GstReportSummary(
    val dateRange: DateRangeBounds,
    val rateFilter: String?, // null = all
    val salesTaxablePaise: Long,
    val salesCgstPaise: Long,
    val salesSgstPaise: Long,
    val salesIgstPaise: Long,
    val salesTotalTaxPaise: Long,
    val salesReturnTaxAdjPaise: Long,
    val purchaseTaxablePaise: Long,
    val purchaseCgstPaise: Long,
    val purchaseSgstPaise: Long,
    val purchaseIgstPaise: Long,
    val purchaseTotalTaxPaise: Long,
    val purchaseReturnTaxAdjPaise: Long,
    val estimatedNetGstLiabilityPaise: Long,
    val hsnSalesSummary: List<HsnTaxSummaryRow>,
    val salesTaxTransactions: List<GenericReportRow>,
    val purchaseTaxTransactions: List<GenericReportRow>,
    val availableRates: List<String>,
    val disclaimer: String
)

// --- Module 12: Cash Flow & Payment Analytics ---

data class CashFlowReport(
    val dateRange: DateRangeBounds,
    val openingCashPaise: Long,
    val cashSalesReceivedPaise: Long,
    val upiReceivedPaise: Long,
    val cardReceivedPaise: Long,
    val bankReceivedPaise: Long,
    val customerCreditCollectionsPaise: Long,
    val totalInflowsPaise: Long,
    val supplierPaymentsPaise: Long,
    val operatingExpenseOutflowsPaise: Long,
    val salaryOutflowsPaise: Long,
    val salesRefundOutflowsPaise: Long,
    val totalOutflowsPaise: Long,
    val netCashFlowPaise: Long,
    val closingCashPaise: Long,
    val unpaidInvoicesInPeriodPaise: Long, // strictly separated from cash receipts
    val unpaidPurchasesInPeriodPaise: Long, // strictly separated from cash outflows
    val paymentModeSlices: List<ChartSlice>,
    val dailyFlowTrend: List<ChartPoint>
)

// --- Module 13: Tabular Export Payload ---

data class ExportTableSpec(
    val reportType: String,
    val title: String,
    val dateRangeLabel: String,
    val columns: List<String>,
    val rows: List<List<String>>,
    val summaryItems: List<Pair<String, String>> = emptyList(),
    val totalsRow: List<String>? = null,
    val footnote: String = ""
)

// --- Master BI Dashboard Bundle ---

data class BiDashboardBundle(
    val dateRange: DateRangeBounds,
    val valuationMethod: ValuationMethod,
    val generatedAtMillis: Long,
    val financial: FinancialOverview,
    val sales: SalesOverview,
    val inventory: InventoryOverview,
    val salesTrend: List<ChartPoint>,
    val profitTrend: List<ChartPoint>,
    val expenseTrend: List<ChartPoint>,
    val purchaseTrend: List<ChartPoint>,
    val paymentSlices: List<ChartSlice>,
    val topMedicines: List<RankedEntityRow>,
    val topCustomers: List<RankedEntityRow>,
    val topSuppliers: List<RankedEntityRow>,
    val comparisons: List<PeriodComparison>,
    val generatedInsights: List<BusinessInsightEntity>,
    val generatedAlerts: List<BusinessAlertEntity>,
    val pnl: ProfitAndLossReport,
    val purchaseAnalytics: PurchaseAnalyticsReport,
    val medicineProfits: List<MedicineProfitRow>,
    val inventoryPerf: InventoryPerformanceReport,
    val customerAnalytics: CustomerAnalyticsReport,
    val supplierAnalytics: SupplierAnalyticsReport,
    val expenseAnalytics: ExpenseAnalyticsReport,
    val employeeAnalytics: EmployeeAnalyticsReport,
    val gstReport: GstReportSummary,
    val cashFlow: CashFlowReport
)

object Stage5Formatters {
    fun formatPercent(value: Double?): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "N/A"
        val sign = if (value > 0.0) "+" else ""
        return "$sign${String.format(Locale.ENGLISH, "%.1f", value)}%"
    }

    fun formatPercentPlain(value: Double?): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        return "${String.format(Locale.ENGLISH, "%.1f", value)}%"
    }

    fun formatDouble(value: Double?, decimals: Int = 2): String {
        if (value == null || value.isNaN() || value.isInfinite()) return "—"
        return String.format(Locale.ENGLISH, "%.${decimals}f", value)
    }

    fun safeDividePct(part: Long, whole: Long): Double {
        if (whole == 0L) return 0.0
        return BigDecimal(part).multiply(BigDecimal("100"))
            .divide(BigDecimal(whole), 2, java.math.RoundingMode.HALF_UP)
            .toDouble()
    }
}
