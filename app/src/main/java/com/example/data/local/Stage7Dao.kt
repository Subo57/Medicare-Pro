package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface Stage7Dao {
    // --- Organizations ---
    @Query("SELECT * FROM organizations ORDER BY id ASC")
    fun observeOrganizations(): Flow<List<OrganizationEntity>>

    @Query("SELECT * FROM organizations ORDER BY id ASC LIMIT 1")
    suspend fun getPrimaryOrganization(): OrganizationEntity?

    @Query("SELECT * FROM organizations WHERE id = :orgId LIMIT 1")
    suspend fun getOrganizationById(orgId: Long): OrganizationEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrganization(org: OrganizationEntity): Long

    @Update
    suspend fun updateOrganization(org: OrganizationEntity)

    // --- Branches ---
    @Query("SELECT * FROM branches WHERE orgId = :orgId ORDER BY isPrimary DESC, branchName ASC")
    fun observeBranches(orgId: Long = 1L): Flow<List<BranchEntity>>

    @Query("SELECT * FROM branches ORDER BY isPrimary DESC, branchName ASC")
    suspend fun getAllBranchesOnce(): List<BranchEntity>

    @Query("SELECT * FROM branches WHERE id = :branchId LIMIT 1")
    suspend fun getBranchById(branchId: Long): BranchEntity?

    @Query("SELECT * FROM branches WHERE orgId = :orgId AND UPPER(branchCode) = UPPER(:code) LIMIT 1")
    suspend fun getBranchByCode(orgId: Long, code: String): BranchEntity?

    @Query("SELECT * FROM branches WHERE orgId = :orgId AND isPrimary = 1 LIMIT 1")
    suspend fun getPrimaryBranch(orgId: Long = 1L): BranchEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBranch(branch: BranchEntity): Long

    @Update
    suspend fun updateBranch(branch: BranchEntity)

    @Query("UPDATE branches SET status = :status, updatedAt = :updatedAt WHERE id = :branchId")
    suspend fun updateBranchStatus(branchId: Long, status: String, updatedAt: Long = System.currentTimeMillis())

    @Query("SELECT COUNT(*) FROM branches WHERE orgId = :orgId")
    suspend fun countBranches(orgId: Long = 1L): Int

    // --- Branch User Assignments ---
    @Query("SELECT * FROM branch_user_assignments WHERE orgId = :orgId ORDER BY userName ASC")
    fun observeAllAssignments(orgId: Long = 1L): Flow<List<BranchUserAssignmentEntity>>

    @Query("SELECT * FROM branch_user_assignments WHERE branchId = :branchId AND isActive = 1 ORDER BY userName ASC")
    fun observeAssignmentsForBranch(branchId: Long): Flow<List<BranchUserAssignmentEntity>>

    @Query("SELECT * FROM branch_user_assignments WHERE employeeId = :employeeId AND isActive = 1")
    suspend fun getAssignmentsForEmployee(employeeId: Long): List<BranchUserAssignmentEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAssignment(assignment: BranchUserAssignmentEntity): Long

    @Query("DELETE FROM branch_user_assignments WHERE branchId = :branchId AND employeeId = :employeeId")
    suspend fun removeAssignment(branchId: Long, employeeId: Long)

    @Query("UPDATE branch_user_assignments SET branchId = :newBranchId, assignedBy = :actor, assignedAt = :ts WHERE id = :assignmentId")
    suspend fun transferAssignment(assignmentId: Long, newBranchId: Long, actor: String, ts: Long = System.currentTimeMillis())

    // --- Branch Settings ---
    @Query("SELECT * FROM branch_settings")
    fun observeAllBranchSettings(): Flow<List<BranchSettingsEntity>>

    @Query("SELECT * FROM branch_settings WHERE branchId = :branchId LIMIT 1")
    suspend fun getBranchSettings(branchId: Long): BranchSettingsEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBranchSettings(settings: BranchSettingsEntity): Long

    // --- Branch Inventory Configs ---
    @Query("SELECT * FROM branch_inventory_configs WHERE branchId = :branchId")
    fun observeBranchInventoryConfigs(branchId: Long): Flow<List<BranchInventoryConfigEntity>>

    @Query("SELECT * FROM branch_inventory_configs WHERE branchId = :branchId AND medicineId = :medicineId LIMIT 1")
    suspend fun getBranchInventoryConfig(branchId: Long, medicineId: Long): BranchInventoryConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBranchInventoryConfig(config: BranchInventoryConfigEntity): Long

    // --- Stock Transfers ---
    @Query("SELECT * FROM stock_transfers ORDER BY createdAt DESC")
    fun observeAllTransfers(): Flow<List<StockTransferEntity>>

    @Query("SELECT * FROM stock_transfers WHERE id = :transferId LIMIT 1")
    suspend fun getTransferById(transferId: Long): StockTransferEntity?

    @Query("SELECT * FROM stock_transfers WHERE idempotencyKey = :idempotencyKey LIMIT 1")
    suspend fun getTransferByIdempotencyKey(idempotencyKey: String): StockTransferEntity?

    @Query("SELECT * FROM stock_transfer_items WHERE transferId = :transferId ORDER BY id ASC")
    suspend fun getTransferItems(transferId: Long): List<StockTransferItemEntity>

    @Query("SELECT * FROM stock_transfer_items WHERE transferId = :transferId ORDER BY id ASC")
    fun observeTransferItems(transferId: Long): Flow<List<StockTransferItemEntity>>

    @Query("SELECT * FROM stock_transfer_approvals WHERE transferId = :transferId ORDER BY timestamp DESC")
    fun observeTransferApprovals(transferId: Long): Flow<List<StockTransferApprovalEntity>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransfer(transfer: StockTransferEntity): Long

    @Update
    suspend fun updateTransfer(transfer: StockTransferEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransferItems(items: List<StockTransferItemEntity>)

    @Update
    suspend fun updateTransferItem(item: StockTransferItemEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTransferApproval(approval: StockTransferApprovalEntity): Long

    @Query("SELECT COUNT(*) FROM stock_transfers")
    suspend fun countTransfers(): Int

    // --- Cloud Sync Records ---
    @Query("SELECT * FROM cloud_sync_records ORDER BY updatedAt DESC LIMIT 200")
    fun observeSyncRecords(): Flow<List<CloudSyncRecordEntity>>

    @Query("SELECT * FROM cloud_sync_records WHERE syncStatus IN ('PENDING', 'FAILED') ORDER BY createdAt ASC LIMIT :limit")
    suspend fun getPendingOrFailedSyncRecords(limit: Int = 50): List<CloudSyncRecordEntity>

    @Query("SELECT * FROM cloud_sync_records WHERE idempotencyKey = :key LIMIT 1")
    suspend fun getSyncRecordByIdempotencyKey(key: String): CloudSyncRecordEntity?

    @Query("SELECT COUNT(*) FROM cloud_sync_records WHERE syncStatus = 'PENDING'")
    fun observePendingSyncCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cloud_sync_records WHERE syncStatus = 'FAILED'")
    fun observeFailedSyncCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM cloud_sync_records WHERE syncStatus = 'SYNCED'")
    fun observeSyncedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertSyncRecordIgnore(record: CloudSyncRecordEntity): Long

    @Update
    suspend fun updateSyncRecord(record: CloudSyncRecordEntity)

    @Query("UPDATE cloud_sync_records SET syncStatus = 'PENDING', lastError = NULL, updatedAt = :ts WHERE syncStatus = 'FAILED'")
    suspend fun retryAllFailedSyncRecords(ts: Long = System.currentTimeMillis()): Int

    // --- Sync Conflicts ---
    @Query("SELECT * FROM sync_conflicts ORDER BY detectedAtMillis DESC")
    fun observeSyncConflicts(): Flow<List<SyncConflictEntity>>

    @Query("SELECT COUNT(*) FROM sync_conflicts WHERE status = 'OPEN'")
    fun observeOpenConflictCount(): Flow<Int>

    @Query("SELECT * FROM sync_conflicts WHERE id = :id LIMIT 1")
    suspend fun getConflictById(id: Long): SyncConflictEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertConflict(conflict: SyncConflictEntity): Long

    @Update
    suspend fun updateConflict(conflict: SyncConflictEntity)

    // --- Sync Checkpoints ---
    @Query("SELECT * FROM sync_checkpoints ORDER BY updatedAt DESC")
    fun observeCheckpoints(): Flow<List<SyncCheckpointEntity>>

    @Query("SELECT * FROM sync_checkpoints WHERE orgId = :orgId AND scopeKey = :scopeKey LIMIT 1")
    suspend fun getCheckpoint(orgId: Long, scopeKey: String): SyncCheckpointEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCheckpoint(checkpoint: SyncCheckpointEntity): Long

    // --- Device Registrations ---
    @Query("SELECT * FROM device_registrations ORDER BY lastSeenAtMillis DESC")
    fun observeDevices(): Flow<List<DeviceRegistrationEntity>>

    @Query("SELECT * FROM device_registrations WHERE deviceId = :deviceId LIMIT 1")
    suspend fun getDeviceById(deviceId: String): DeviceRegistrationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDevice(device: DeviceRegistrationEntity): Long

    // --- Organization Audit Logs ---
    @Query("SELECT * FROM organization_audit_logs ORDER BY timestamp DESC LIMIT 250")
    fun observeOrgAuditLogs(): Flow<List<OrganizationAuditLogEntity>>

    @Query("SELECT * FROM organization_audit_logs WHERE syncedToCloud = 0 ORDER BY timestamp ASC LIMIT 50")
    suspend fun getUnsyncedAuditLogs(): List<OrganizationAuditLogEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrgAuditLog(log: OrganizationAuditLogEntity): Long

    @Query("UPDATE organization_audit_logs SET syncedToCloud = 1 WHERE id = :logId")
    suspend fun markAuditLogSynced(logId: Long)

    // --- Medicine Catalog History ---
    @Query("SELECT * FROM medicine_catalog_history WHERE medicineId = :medicineId ORDER BY versionNumber DESC")
    fun observeCatalogHistory(medicineId: Long): Flow<List<MedicineCatalogHistoryEntity>>

    @Query("SELECT * FROM medicine_catalog_history ORDER BY timestamp DESC LIMIT 100")
    fun observeAllCatalogHistory(): Flow<List<MedicineCatalogHistoryEntity>>

    @Query("SELECT COALESCE(MAX(versionNumber), 0) FROM medicine_catalog_history WHERE medicineId = :medicineId")
    suspend fun getMaxCatalogVersion(medicineId: Long): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertCatalogHistory(entry: MedicineCatalogHistoryEntity): Long

    // --- Branch-Scoped Inventory Helpers ---
    @Query("SELECT * FROM medicine_batches WHERE branchId = :branchId AND isDisposedOrReturned = 0 ORDER BY expiryDateMillis ASC")
    suspend fun getActiveBatchesForBranch(branchId: Long): List<MedicineBatchEntity>

    @Query("SELECT * FROM medicine_batches WHERE medicineId = :medicineId AND isDisposedOrReturned = 0 ORDER BY branchId ASC, expiryDateMillis ASC")
    suspend fun getBatchesAcrossBranches(medicineId: Long): List<MedicineBatchEntity>

    @Query("SELECT * FROM medicine_batches WHERE id = :batchId LIMIT 1")
    suspend fun getBatchById(batchId: Long): MedicineBatchEntity?

    @Query("SELECT * FROM medicine_batches WHERE branchId = :branchId AND medicineId = :medicineId AND batchNumber = :batchNumber LIMIT 1")
    suspend fun findBatchInBranch(branchId: Long, medicineId: Long, batchNumber: String): MedicineBatchEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertBatchDirect(batch: MedicineBatchEntity): Long

    @Update
    suspend fun updateBatchDirect(batch: MedicineBatchEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertStockMovementDirect(movement: StockMovementEntity): Long

    // --- Branch Assignment for Employees ---
    @Query("UPDATE employees SET branchId = :newBranchId, allBranchesAccess = :allBranches, updatedAt = :ts WHERE id = :employeeId")
    suspend fun updateEmployeeBranch(employeeId: Long, newBranchId: Long, allBranches: Boolean, ts: Long = System.currentTimeMillis())

    @Query("SELECT * FROM employees ORDER BY fullName ASC")
    fun observeEmployeesForOrg(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE id = :id LIMIT 1")
    suspend fun getEmployeeById(id: Long): EmployeeEntity?

    @Query("SELECT * FROM customers ORDER BY name ASC")
    suspend fun getAllCustomersOnce(): List<CustomerEntity>

    @Query("SELECT * FROM purchase_invoice_items ORDER BY id DESC")
    suspend fun getAllPurchaseItemsOnce(): List<PurchaseInvoiceItemEntity>

    @Query("SELECT * FROM purchase_invoices ORDER BY purchaseDateMillis DESC")
    suspend fun getAllPurchaseInvoicesOnce(): List<PurchaseInvoiceEntity>

    @Query("SELECT * FROM medicines ORDER BY name ASC")
    suspend fun getAllMedicinesOnce(): List<MedicineEntity>

    @Query("SELECT * FROM medicines WHERE id = :id LIMIT 1")
    suspend fun getMedicineByIdOnce(id: Long): MedicineEntity?

    @Update
    suspend fun updateMedicineDirect(medicine: MedicineEntity)

    // --- Notifications deduplication ---
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertNotificationEventIgnore(event: NotificationEventEntity): Long

    @Transaction
    suspend fun ensureDefaultOrgAndBranchSeeded(settings: PharmacySettingsEntity?) {
        if (getPrimaryOrganization() == null) {
            insertOrganization(
                OrganizationEntity(
                    id = 1L,
                    orgCode = "ORG-DEFAULT-001",
                    name = settings?.pharmacyName ?: "MediCare Pro Pharmacy Group",
                    contactEmail = settings?.email ?: "",
                    contactPhone = settings?.contactNumber ?: "",
                    gstin = settings?.gstin ?: "",
                    headOfficeAddress = settings?.address ?: "",
                    stateName = settings?.stateName ?: "Maharashtra"
                )
            )
        }
        if (countBranches(1L) == 0) {
            val branchId = insertBranch(
                BranchEntity(
                    id = 1L,
                    orgId = 1L,
                    branchCode = "MAIN",
                    branchName = "Main Branch",
                    address = settings?.address ?: "Shop 12, MG Road, Shivajinagar",
                    city = "Pune",
                    stateName = settings?.stateName ?: "Maharashtra",
                    pincode = "411005",
                    contactNumber = settings?.contactNumber ?: "+91 98230 11224",
                    email = settings?.email ?: "care@ganeshmedical.in",
                    gstin = settings?.gstin ?: "",
                    drugLicense20B = settings?.drugLicense20B ?: "",
                    drugLicense21B = settings?.drugLicense21B ?: "",
                    managerName = "Owner / Admin",
                    isPrimary = true,
                    status = "ACTIVE"
                )
            )
            upsertBranchSettings(
                BranchSettingsEntity(
                    branchId = branchId,
                    invoicePrefix = settings?.invoicePrefix?.ifBlank { "MCP-MAIN-" } ?: "MCP-MAIN-",
                    nearExpiryAlertDays = settings?.nearExpiryAlertDays ?: 90,
                    lowStockThreshold = settings?.defaultLowStockThreshold ?: 20
                )
            )
        } else if (getBranchSettings(1L) == null) {
            upsertBranchSettings(
                BranchSettingsEntity(
                    branchId = 1L,
                    invoicePrefix = settings?.invoicePrefix?.ifBlank { "MCP-MAIN-" } ?: "MCP-MAIN-",
                    nearExpiryAlertDays = settings?.nearExpiryAlertDays ?: 90,
                    lowStockThreshold = settings?.defaultLowStockThreshold ?: 20
                )
            )
        }
        if (getCheckpoint(1L, "GLOBAL") == null) {
            upsertCheckpoint(SyncCheckpointEntity(orgId = 1L, scopeKey = "GLOBAL"))
        }
    }
}
