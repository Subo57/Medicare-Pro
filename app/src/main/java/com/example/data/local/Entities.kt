package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "medicines",
    indices = [
        Index(value = ["name"]),
        Index(value = ["genericName"]),
        Index(value = ["barcode"]),
        Index(value = ["category"])
    ]
)
data class MedicineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val genericName: String,
    val brandName: String,
    val manufacturer: String,
    val category: String,
    val composition: String,
    val strength: String,
    val dosageForm: String,
    val packSize: String,
    val hsnCode: String,
    val defaultGstPercent: Double,
    val barcode: String,
    val minStockLevel: Int,
    val preferredMaxStock: Int = 200,
    val rackNumber: String,
    val prescriptionRequired: Boolean,
    val scheduleType: String, // OTC, H, H1, X
    val unitsSoldMonth: Int = 0,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "medicine_batches",
    foreignKeys = [
        ForeignKey(
            entity = MedicineEntity::class,
            parentColumns = ["id"],
            childColumns = ["medicineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["medicineId"]),
        Index(value = ["batchNumber"]),
        Index(value = ["expiryDateMillis"])
    ]
)
data class MedicineBatchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val batchNumber: String,
    val manufacturingDateMillis: Long,
    val expiryDateMillis: Long,
    val purchasePrice: Double,
    val mrp: Double,
    val sellingPrice: Double,
    val gstPercent: Double,
    val supplierName: String,
    val availableStock: Int,
    val freeQuantity: Int = 0,
    val reservedQty: Int = 0,
    val supplierId: Long? = null,
    val batchStatus: String = "AVAILABLE", // AVAILABLE, LOW_STOCK, NEAR_EXPIRY, EXPIRED, RETURNED, DAMAGED, QUARANTINED
    val isDisposedOrReturned: Boolean = false,
    val branchId: Long = 1L,
    val rackLocation: String = "",
    val syncUuid: String = "",
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_audit_logs",
    indices = [Index(value = ["medicineId"]), Index(value = ["timestamp"])]
)
data class StockAuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long?,
    val medicineName: String,
    val batchId: Long?,
    val batchNumber: String,
    val actionType: String, // MEDICINE_ADDED, BATCH_ADDED, STOCK_ADJUSTED, EXPIRED_DISPOSAL, SUPPLIER_RETURN, etc.
    val previousQty: Int,
    val newQty: Int,
    val deltaQty: Int,
    val reason: String,
    val performedBy: String = "Owner (Admin)",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "daily_metrics")
data class DailyMetricEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val dayLabel: String,
    val periodType: String, // DAILY, WEEKLY, MONTHLY
    val sortOrder: Int,
    val salesAmount: Double,
    val purchaseAmount: Double,
    val grossProfitEstimate: Double,
    val billCount: Int
)

@Entity(tableName = "recent_transactions")
data class RecentTransactionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val invoiceRef: String,
    val partyName: String,
    val txnType: String, // SALE, PURCHASE, ADJUSTMENT, RETURN
    val amount: Double,
    val paymentMode: String, // UPI, Cash, Card, Credit, Internal
    val timestamp: Long
)

@Entity(tableName = "pharmacy_settings")
data class PharmacySettingsEntity(
    @PrimaryKey val id: Int = 1,
    val pharmacyName: String = "Shree Ganesh Medical & General",
    val tagline: String = "Licensed Retail Chemist & Druggist",
    val address: String = "Shop 12, MG Road, Shivajinagar, Pune 411005",
    val stateName: String = "Maharashtra",
    val contactNumber: String = "+91 98230 11224",
    val email: String = "care@ganeshmedical.in",
    val gstin: String = "27AABCU9603R1ZM",
    val drugLicense20B: String = "MH-PZ4-20B-114289",
    val drugLicense21B: String = "MH-PZ4-21B-114290",
    val invoicePrefix: String = "MCP-26-",
    val languageCode: String = "EN",
    val themeMode: String = "SYSTEM", // SYSTEM, LIGHT, DARK
    val nearExpiryAlertDays: Int = 90,
    val defaultLowStockThreshold: Int = 20,
    val customerCount: Int = 428,
    val customerOutstandingDue: Double = 18450.0,
    val supplierOutstandingDue: Double = 42600.0
)
