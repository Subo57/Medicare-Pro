package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stage 7 Room Entities:
 * Multi-Branch Pharmacy Management, Inter-Branch Stock Transfers,
 * Centralized Medicine Catalog History, Cloud Synchronization Queue,
 * Conflict Management, Checkpoints, Device Registration, and Org Audit Logs.
 *
 * All monetary amounts use exact integer paise (100 paise = ₹1.00).
 * Stage 6 remains intentionally postponed — zero billing/payment-gateway entities.
 */

@Entity(
    tableName = "organizations",
    indices = [
        Index(value = ["orgCode"], unique = true),
        Index(value = ["cloudOrgId"])
    ]
)
data class OrganizationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgCode: String,
    val name: String,
    val cloudOrgId: String = "",
    val ownerUid: String = "",
    val ownerName: String = "Owner / Admin",
    val contactEmail: String = "",
    val contactPhone: String = "",
    val gstin: String = "",
    val headOfficeAddress: String = "",
    val stateName: String = "Maharashtra",
    val defaultCurrency: String = "INR",
    val status: String = "ACTIVE", // ACTIVE, SUSPENDED
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "branches",
    indices = [
        Index(value = ["orgId", "branchCode"], unique = true),
        Index(value = ["orgId"]),
        Index(value = ["status"]),
        Index(value = ["cloudBranchId"])
    ]
)
data class BranchEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val cloudBranchId: String = "",
    val branchCode: String,
    val branchName: String,
    val address: String = "",
    val city: String = "",
    val stateName: String = "Maharashtra",
    val pincode: String = "",
    val contactNumber: String = "",
    val email: String = "",
    val gstin: String = "",
    val drugLicense20B: String = "",
    val drugLicense21B: String = "",
    val managerName: String = "",
    val managerEmployeeId: Long? = null,
    val operatingHours: String = "09:00 AM – 10:00 PM",
    val status: String = "ACTIVE", // ACTIVE, INACTIVE
    val isPrimary: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "branch_user_assignments",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["orgId"]),
        Index(value = ["branchId"]),
        Index(value = ["employeeId"]),
        Index(value = ["userUid"]),
        Index(value = ["branchId", "employeeId"], unique = true)
    ]
)
data class BranchUserAssignmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val branchId: Long,
    val employeeId: Long,
    val userUid: String = "",
    val userName: String,
    val userEmail: String = "",
    val role: String = "CASHIER", // OWNER, INVENTORY_MANAGER, PHARMACIST, CASHIER, ACCOUNTANT
    val allBranches: Boolean = false,
    val isPrimaryBranch: Boolean = false,
    val isActive: Boolean = true,
    val assignedBy: String = "Owner / Admin",
    val assignedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "branch_settings",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["branchId"], unique = true)
    ]
)
data class BranchSettingsEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val branchId: Long,
    val invoicePrefix: String = "MCP-MAIN-",
    val invoiceNumberPadding: Int = 4,
    val resetYearly: Boolean = false,
    val gstEnabled: Boolean = true,
    val receiptLayout: String = "TAX_INVOICE_A4", // TAX_INVOICE_A4, THERMAL_58MM, THERMAL_80MM
    val thermalPrinterName: String = "",
    val thermalPrinterAddress: String = "",
    val thermalPaperWidthMm: Int = 58,
    val defaultPaymentModes: String = "CASH,UPI,DEBIT_CARD,CREDIT_CARD,CREDIT",
    val lowStockThreshold: Int = 20,
    val nearExpiryAlertDays: Int = 90,
    val stockAlertsEnabled: Boolean = true,
    val expiryAlertsEnabled: Boolean = true,
    val transferApprovalRequired: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "branch_inventory_configs",
    foreignKeys = [
        ForeignKey(
            entity = BranchEntity::class,
            parentColumns = ["id"],
            childColumns = ["branchId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MedicineEntity::class,
            parentColumns = ["id"],
            childColumns = ["medicineId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["branchId", "medicineId"], unique = true),
        Index(value = ["medicineId"])
    ]
)
data class BranchInventoryConfigEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val branchId: Long,
    val medicineId: Long,
    val minStockLevel: Int = 10,
    val maxStockLevel: Int = 200,
    val rackLocation: String = "",
    val customSellingPricePaise: Long? = null,
    val isActiveForBranch: Boolean = true,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_transfers",
    indices = [
        Index(value = ["transferNumber"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["sourceBranchId"]),
        Index(value = ["destinationBranchId"]),
        Index(value = ["status"]),
        Index(value = ["createdAt"])
    ]
)
data class StockTransferEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val transferNumber: String,
    val idempotencyKey: String,
    val sourceBranchId: Long,
    val sourceBranchName: String,
    val sourceBranchCode: String,
    val destinationBranchId: Long,
    val destinationBranchName: String,
    val destinationBranchCode: String,
    // DRAFT, REQUESTED, APPROVED, REJECTED, DISPATCHED, PARTIALLY_RECEIVED, RECEIVED, CANCELLED
    val status: String = "DRAFT",
    val totalItems: Int = 0,
    val totalRequestedQty: Int = 0,
    val totalDispatchedQty: Int = 0,
    val totalReceivedQty: Int = 0,
    val totalDamagedOrMissingQty: Int = 0,
    val estimatedValuePaise: Long = 0L,
    val stockDeductedFromSource: Boolean = false,
    val stockAddedToDest: Boolean = false,
    val notes: String = "",
    val rejectionOrCancelReason: String? = null,
    val requestedBy: String = "",
    val approvedBy: String? = null,
    val dispatchedBy: String? = null,
    val receivedBy: String? = null,
    val requestedAtMillis: Long? = null,
    val approvedAtMillis: Long? = null,
    val dispatchedAtMillis: Long? = null,
    val receivedAtMillis: Long? = null,
    val syncVersion: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "stock_transfer_items",
    foreignKeys = [
        ForeignKey(
            entity = StockTransferEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["transferId"]),
        Index(value = ["medicineId"]),
        Index(value = ["sourceBatchId"])
    ]
)
data class StockTransferItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val transferId: Long,
    val medicineId: Long,
    val medicineName: String,
    val genericName: String = "",
    val sourceBatchId: Long,
    val destinationBatchId: Long? = null,
    val batchNumber: String,
    val manufacturingDateMillis: Long,
    val expiryDateMillis: Long,
    val purchasePricePaise: Long,
    val mrpPaise: Long,
    val sellingPricePaise: Long,
    val gstPercent: Double = 12.0,
    val requestedQty: Int,
    val dispatchedQty: Int = 0,
    val receivedQty: Int = 0,
    val damagedOrMissingQty: Int = 0,
    val discrepancyNotes: String = ""
)

@Entity(
    tableName = "stock_transfer_approvals",
    foreignKeys = [
        ForeignKey(
            entity = StockTransferEntity::class,
            parentColumns = ["id"],
            childColumns = ["transferId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["transferId"]),
        Index(value = ["timestamp"])
    ]
)
data class StockTransferApprovalEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val transferId: Long,
    val action: String, // REQUESTED, APPROVED, REJECTED, DISPATCHED, PARTIALLY_RECEIVED, RECEIVED, CANCELLED
    val actorName: String,
    val actorRole: String,
    val comment: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "cloud_sync_records",
    indices = [
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["syncStatus"]),
        Index(value = ["entityType", "entityKey"]),
        Index(value = ["branchId"]),
        Index(value = ["createdAt"])
    ]
)
data class CloudSyncRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val branchId: Long = 1L,
    val branchCode: String = "MAIN",
    val entityType: String, // SALES_INVOICE, PURCHASE_INVOICE, STOCK_TRANSFER, CUSTOMER, SUPPLIER, EXPENSE, MEDICINE_CATALOG, BRANCH, INVENTORY_BATCH
    val entityKey: String,
    val idempotencyKey: String,
    val operation: String = "CREATE", // CREATE, UPDATE, DELETE
    val payloadJson: String,
    val payloadHash: String,
    val clientVersion: Int = 1,
    val syncStatus: String = "PENDING", // PENDING, SYNCING, SYNCED, FAILED, CONFLICT
    val retryCount: Int = 0,
    val lastError: String? = null,
    val lastAttemptAtMillis: Long? = null,
    val syncedAtMillis: Long? = null,
    val cloudDocId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "sync_conflicts",
    indices = [
        Index(value = ["status"]),
        Index(value = ["entityType", "entityKey"]),
        Index(value = ["branchId"]),
        Index(value = ["detectedAtMillis"])
    ]
)
data class SyncConflictEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val branchId: Long = 1L,
    val branchCode: String = "MAIN",
    val cloudConflictId: String = "",
    val syncRecordId: Long? = null,
    val entityType: String,
    val entityKey: String,
    val localVersion: Int = 1,
    val cloudVersion: Int = 1,
    val localSummary: String,
    val cloudSummary: String,
    val localPayloadJson: String,
    val cloudPayloadJson: String,
    val status: String = "OPEN", // OPEN, RESOLVED_LOCAL, RESOLVED_CLOUD, MERGED
    val resolvedBy: String? = null,
    val resolutionNote: String? = null,
    val detectedAtMillis: Long = System.currentTimeMillis(),
    val resolvedAtMillis: Long? = null
)

@Entity(
    tableName = "sync_checkpoints",
    indices = [
        Index(value = ["orgId", "scopeKey"], unique = true)
    ]
)
data class SyncCheckpointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val scopeKey: String, // GLOBAL, BRANCH_MAIN, CATALOG, TRANSFERS, etc.
    val lastPulledAtMillis: Long = 0L,
    val lastPushedAtMillis: Long = 0L,
    val lastSuccessfulSyncAtMillis: Long = 0L,
    val lastSyncedDocCount: Int = 0,
    val lastSyncStatus: String = "NEVER", // NEVER, SUCCESS, PARTIAL, FAILED
    val lastError: String? = null,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "device_registrations",
    indices = [
        Index(value = ["deviceId"], unique = true),
        Index(value = ["orgId"])
    ]
)
data class DeviceRegistrationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val deviceId: String,
    val deviceName: String,
    val userUid: String = "",
    val userEmail: String = "",
    val activeBranchId: Long = 1L,
    val activeBranchCode: String = "MAIN",
    val appVersion: String = "1.0",
    val isCurrentDevice: Boolean = false,
    val isActive: Boolean = true,
    val lastSeenAtMillis: Long = System.currentTimeMillis(),
    val registeredAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "organization_audit_logs",
    indices = [
        Index(value = ["orgId"]),
        Index(value = ["branchId"]),
        Index(value = ["module"]),
        Index(value = ["timestamp"])
    ]
)
data class OrganizationAuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orgId: Long = 1L,
    val branchId: Long? = null,
    val branchCode: String = "ORG",
    val actorUid: String = "",
    val actorName: String,
    val actorRole: String,
    val module: String, // ORGANIZATION, BRANCH, TRANSFER, CATALOG, CLOUD_SYNC, CONFLICT, USER_ASSIGNMENT, DEVICE, INVENTORY, BILLING
    val action: String,
    val targetRef: String = "",
    val summary: String,
    val syncedToCloud: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "medicine_catalog_history",
    indices = [
        Index(value = ["medicineId"]),
        Index(value = ["timestamp"])
    ]
)
data class MedicineCatalogHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val medicineId: Long,
    val medicineName: String,
    val versionNumber: Int,
    val changedFieldsSummary: String,
    val previousSnapshotJson: String,
    val updatedSnapshotJson: String,
    val updatedBy: String,
    val timestamp: Long = System.currentTimeMillis()
)
