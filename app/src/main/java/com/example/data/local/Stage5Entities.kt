package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stage 5 Entities:
 * Reporting configuration, alert thresholds, scheduled report definitions,
 * report generation history, generated business insights & alerts, and
 * multi-store reporting configuration (offline-first single store ready for multi-branch).
 *
 * ZERO duplication of Stage 1–4 transactional tables — all analytics read directly
 * from existing sales, purchase, inventory, customer, supplier, expense, and payroll tables.
 */

@Entity(tableName = "reporting_filter_preferences")
data class ReportingFilterPreferencesEntity(
    @PrimaryKey val id: Int = 1,
    val defaultDateRangePreset: String = "THIS_MONTH", // TODAY, YESTERDAY, LAST_7_DAYS, LAST_30_DAYS, THIS_MONTH, LAST_MONTH, THIS_QUARTER, THIS_YEAR, CUSTOM
    val defaultValuationMethod: String = "WEIGHTED_AVERAGE", // WEIGHTED_AVERAGE, FIFO
    val activeStoreId: Long = 1L,
    val privacySafeExports: Boolean = false,
    val openingCashPaise: Long = 0L,
    // Smart alert thresholds (configurable by Owner / Accountant)
    val salesDropThresholdPct: Int = 20,        // Alert when sales drop >= 20% vs prior period
    val expenseSpikeThresholdPct: Int = 25,     // Alert when expenses rise >= 25% vs prior period
    val marginDropThresholdPct: Int = 5,        // Alert when gross margin drops >= 5 percentage points
    val highReceivablePaise: Long = 2_500_000L, // ₹25,000 customer receivables alert
    val overdueSupplierDays: Int = 30,          // Supplier invoice unpaid > 30 days
    val slowMovingDays: Int = 60,               // Medicine unsold in >= 60 days
    val expiredAlertValuePaise: Long = 100_000L,// ₹1,000 expired stock cost alert
    val priceIncreaseThresholdPct: Int = 10,    // Purchase price jumped >= 10%
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "scheduled_reports",
    indices = [
        Index(value = ["reportType"]),
        Index(value = ["isActive"]),
        Index(value = ["nextRunAtMillis"])
    ]
)
data class ScheduledReportEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val reportType: String, // DAILY_SALES, WEEKLY_SALES, MONTHLY_BUSINESS, MONTHLY_EXPENSE, STOCK_SUMMARY, EXPIRY_SUMMARY
    val title: String,
    val frequency: String = "DAILY", // DAILY, WEEKLY, MONTHLY
    val preferredHour: Int = 21,
    val preferredMinute: Int = 0,
    val outputFormat: String = "PDF", // PDF, XLSX, CSV
    val notifyEnabled: Boolean = true,
    val isActive: Boolean = true,
    val lastRunAtMillis: Long? = null,
    val nextRunAtMillis: Long = System.currentTimeMillis(),
    val lastFilePath: String? = null,
    val createdBy: String = "Owner / Admin",
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "report_generation_history",
    indices = [
        Index(value = ["reportType"]),
        Index(value = ["generatedAtMillis"]),
        Index(value = ["storeId"])
    ]
)
data class ReportGenerationHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val reportType: String,
    val title: String,
    val format: String, // PDF, XLSX, CSV, PNG
    val dateRangeLabel: String,
    val filePath: String,
    val rowCount: Int = 0,
    val generatedBy: String = "Owner / Admin",
    val isScheduled: Boolean = false,
    val storeId: Long = 1L,
    val generatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "business_insights",
    indices = [
        Index(value = ["insightKey"], unique = true),
        Index(value = ["category"]),
        Index(value = ["isDismissed"])
    ]
)
data class BusinessInsightEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val insightKey: String,
    val category: String, // SALES, PROFIT, EXPENSE, INVENTORY, PURCHASE, CUSTOMER, SUPPLIER
    val title: String,
    val detail: String,
    val calculationNote: String,
    val comparisonPeriod: String,
    val severity: String = "INFO", // INFO, POSITIVE, WARNING
    val isDismissed: Boolean = false,
    val detectedAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "business_alerts",
    indices = [
        Index(value = ["dedupeKey"], unique = true),
        Index(value = ["alertType"]),
        Index(value = ["isDismissed"])
    ]
)
data class BusinessAlertEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dedupeKey: String,
    val alertType: String, // SALES_DROP, EXPENSE_SPIKE, MARGIN_DROP, HIGH_RECEIVABLE, OVERDUE_SUPPLIER, SLOW_MOVING, EXPIRED_VALUE, STOCK_SHORTAGE, UNUSUAL_ADJUSTMENT, PRICE_INCREASE
    val title: String,
    val body: String,
    val metricValue: String,
    val thresholdValue: String,
    val severity: String = "WARNING", // INFO, WARNING, CRITICAL
    val isRead: Boolean = false,
    val isDismissed: Boolean = false,
    val branchId: Long = 0L,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "store_report_configurations",
    indices = [
        Index(value = ["storeCode"], unique = true),
        Index(value = ["isActive"])
    ]
)
data class StoreReportConfigurationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val storeCode: String,
    val storeName: String,
    val city: String = "",
    val stateName: String = "Maharashtra",
    val gstin: String = "",
    val isPrimary: Boolean = false,
    val isActive: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis()
)
