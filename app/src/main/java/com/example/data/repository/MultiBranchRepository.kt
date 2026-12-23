package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.*
import com.example.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.util.Locale
import java.util.UUID

/**
 * Stage 7 Repository for Multi-Branch Management, Branch Inventory Isolation,
 * Inter-Branch Stock Transfers, User Assignments, Versioned Catalog History,
 * Safe Customer Duplicate Detection, Cross-Branch Price Comparison,
 * and Local Cloud Sync Queueing.
 *
 * All local writes work 100% offline; cloud sync is queued idempotently via
 * [CloudSyncRecordEntity] and never blocks pharmacy operations.
 */
class MultiBranchRepository(private val database: AppDatabase) {
    private val stage7Dao = database.stage7Dao()
    private val batchDao = database.batchDao()
    private val settingsDao = database.settingsDao()
    private val auditDao = database.auditLogDao()

    val organizations: Flow<List<OrganizationEntity>> = stage7Dao.observeOrganizations()
    val branches: Flow<List<BranchEntity>> = stage7Dao.observeBranches(1L)
    val allAssignments: Flow<List<BranchUserAssignmentEntity>> = stage7Dao.observeAllAssignments(1L)
    val allBranchSettings: Flow<List<BranchSettingsEntity>> = stage7Dao.observeAllBranchSettings()
    val allTransfers: Flow<List<StockTransferEntity>> = stage7Dao.observeAllTransfers()
    val syncRecords: Flow<List<CloudSyncRecordEntity>> = stage7Dao.observeSyncRecords()
    val pendingSyncCount: Flow<Int> = stage7Dao.observePendingSyncCount()
    val failedSyncCount: Flow<Int> = stage7Dao.observeFailedSyncCount()
    val syncedCount: Flow<Int> = stage7Dao.observeSyncedCount()
    val syncConflicts: Flow<List<SyncConflictEntity>> = stage7Dao.observeSyncConflicts()
    val openConflictCount: Flow<Int> = stage7Dao.observeOpenConflictCount()
    val checkpoints: Flow<List<SyncCheckpointEntity>> = stage7Dao.observeCheckpoints()
    val devices: Flow<List<DeviceRegistrationEntity>> = stage7Dao.observeDevices()
    val orgAuditLogs: Flow<List<OrganizationAuditLogEntity>> = stage7Dao.observeOrgAuditLogs()
    val catalogHistory: Flow<List<MedicineCatalogHistoryEntity>> = stage7Dao.observeAllCatalogHistory()
    val orgEmployees: Flow<List<EmployeeEntity>> = stage7Dao.observeEmployeesForOrg()

    fun observeTransferItems(transferId: Long): Flow<List<StockTransferItemEntity>> =
        stage7Dao.observeTransferItems(transferId)

    fun observeTransferApprovals(transferId: Long): Flow<List<StockTransferApprovalEntity>> =
        stage7Dao.observeTransferApprovals(transferId)

    fun observeCatalogHistory(medicineId: Long): Flow<List<MedicineCatalogHistoryEntity>> =
        stage7Dao.observeCatalogHistory(medicineId)

    fun observeBranchInventoryConfigs(branchId: Long): Flow<List<BranchInventoryConfigEntity>> =
        stage7Dao.observeBranchInventoryConfigs(branchId)

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        val settings = settingsDao.getSettingsOnce()
        stage7Dao.ensureDefaultOrgAndBranchSeeded(settings)
    }

    suspend fun getPrimaryOrganization(): OrganizationEntity = withContext(Dispatchers.IO) {
        ensureSeeded()
        stage7Dao.getPrimaryOrganization()!!
    }

    suspend fun updateOrganization(
        org: OrganizationEntity,
        actorName: String,
        actorRole: String
    ): Stage7Result<OrganizationEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageOrganizations(actorRole)) {
            return@withContext Stage7Result.Error("Only Organization Owners can update organization details.")
        }
        if (org.name.isBlank()) {
            return@withContext Stage7Result.Error("Organization name cannot be blank.")
        }
        val updated = org.copy(name = org.name.trim(), updatedAt = System.currentTimeMillis())
        stage7Dao.updateOrganization(updated)
        logOrgAudit(
            orgId = updated.id,
            branchId = null,
            branchCode = "ORG",
            actorName = actorName,
            actorRole = actorRole,
            module = "ORGANIZATION",
            action = "ORG_UPDATED",
            targetRef = updated.orgCode,
            summary = "Updated organization profile '${updated.name}'"
        )
        enqueueSyncRecord(
            orgId = updated.id,
            branchId = 1L,
            branchCode = "MAIN",
            entityType = "ORGANIZATION",
            entityKey = updated.orgCode,
            operation = "UPDATE",
            payload = JSONObject().apply {
                put("orgCode", updated.orgCode)
                put("name", updated.name)
                put("gstin", updated.gstin)
                put("contactEmail", updated.contactEmail)
                put("contactPhone", updated.contactPhone)
                put("stateName", updated.stateName)
            }.toString()
        )
        Stage7Result.Success(updated)
    }

    // --- Branch CRUD ---

    suspend fun saveBranch(
        input: BranchEntity,
        invoicePrefix: String? = null,
        actorName: String,
        actorRole: String
    ): Stage7Result<BranchEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageBranches(actorRole)) {
            return@withContext Stage7Result.Error("Only Organization Owners can create or modify branches.")
        }
        val cleanCode = input.branchCode.trim().uppercase(Locale.ENGLISH)
        val cleanName = input.branchName.trim()
        if (cleanCode.length < 2 || cleanCode.length > 20 || !cleanCode.matches(Regex("^[A-Z0-9_-]+$"))) {
            return@withContext Stage7Result.Error("Branch code must be 2–20 uppercase letters, digits, '-' or '_'.")
        }
        if (cleanName.length < 2) {
            return@withContext Stage7Result.Error("Branch name is required.")
        }

        val duplicate = stage7Dao.getBranchByCode(input.orgId, cleanCode)
        if (duplicate != null && duplicate.id != input.id) {
            return@withContext Stage7Result.Error("Branch code '$cleanCode' already exists in this organization.")
        }

        val now = System.currentTimeMillis()
        val saved = database.withTransaction {
            val savedId: Long
            val action: String
            if (input.id == 0L) {
                val entity = input.copy(
                    branchCode = cleanCode,
                    branchName = cleanName,
                    createdAt = now,
                    updatedAt = now
                )
                savedId = stage7Dao.insertBranch(entity)
                stage7Dao.upsertBranchSettings(
                    BranchSettingsEntity(
                        branchId = savedId,
                        invoicePrefix = invoicePrefix?.trim()?.ifBlank { "MCP-$cleanCode-" } ?: "MCP-$cleanCode-",
                        updatedAt = now
                    )
                )
                action = "BRANCH_CREATED"
            } else {
                val entity = input.copy(
                    branchCode = cleanCode,
                    branchName = cleanName,
                    updatedAt = now
                )
                stage7Dao.updateBranch(entity)
                savedId = input.id
                if (!invoicePrefix.isNullOrBlank()) {
                    val existingSettings = stage7Dao.getBranchSettings(savedId)
                        ?: BranchSettingsEntity(branchId = savedId)
                    stage7Dao.upsertBranchSettings(
                        existingSettings.copy(invoicePrefix = invoicePrefix.trim(), updatedAt = now)
                    )
                }
                action = "BRANCH_UPDATED"
            }
            val result = stage7Dao.getBranchById(savedId)!!
            logOrgAudit(
                orgId = result.orgId,
                branchId = result.id,
                branchCode = result.branchCode,
                actorName = actorName,
                actorRole = actorRole,
                module = "BRANCH",
                action = action,
                targetRef = result.branchCode,
                summary = "$action: ${result.branchName} (${result.branchCode})"
            )
            result
        }

        enqueueSyncRecord(
            orgId = saved.orgId,
            branchId = saved.id,
            branchCode = saved.branchCode,
            entityType = "BRANCH",
            entityKey = saved.branchCode,
            operation = if (input.id == 0L) "CREATE" else "UPDATE",
            payload = JSONObject().apply {
                put("branchCode", saved.branchCode)
                put("branchName", saved.branchName)
                put("city", saved.city)
                put("stateName", saved.stateName)
                put("gstin", saved.gstin)
                put("managerName", saved.managerName)
                put("status", saved.status)
                put("operatingHours", saved.operatingHours)
            }.toString()
        )
        Stage7Result.Success(saved)
    }

    suspend fun setBranchStatus(
        branchId: Long,
        newStatus: String,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageBranches(actorRole)) {
            return@withContext Stage7Result.Error("Only Owners can activate or deactivate branches.")
        }
        val branch = stage7Dao.getBranchById(branchId)
            ?: return@withContext Stage7Result.Error("Branch not found.")
        val normalized = newStatus.uppercase(Locale.ENGLISH)
        if (normalized !in Stage7Constants.BRANCH_STATUSES) {
            return@withContext Stage7Result.Error("Invalid branch status: $newStatus")
        }
        if (normalized == "INACTIVE") {
            val activeCount = stage7Dao.getAllBranchesOnce().count { it.status == "ACTIVE" }
            if (activeCount <= 1 && branch.status == "ACTIVE") {
                return@withContext Stage7Result.Error("Cannot deactivate the only active branch in the organization.")
            }
        }
        stage7Dao.updateBranchStatus(branchId, normalized)
        logOrgAudit(
            orgId = branch.orgId,
            branchId = branch.id,
            branchCode = branch.branchCode,
            actorName = actorName,
            actorRole = actorRole,
            module = "BRANCH",
            action = if (normalized == "ACTIVE") "BRANCH_ACTIVATED" else "BRANCH_DEACTIVATED",
            targetRef = branch.branchCode,
            summary = "Changed branch ${branch.branchName} status to $normalized"
        )
        enqueueSyncRecord(
            orgId = branch.orgId,
            branchId = branch.id,
            branchCode = branch.branchCode,
            entityType = "BRANCH",
            entityKey = branch.branchCode,
            operation = "UPDATE",
            payload = JSONObject().put("branchCode", branch.branchCode).put("status", normalized).toString()
        )
        Stage7Result.Success(Unit)
    }

    suspend fun saveBranchSettings(
        settings: BranchSettingsEntity,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageBranches(actorRole)) {
            return@withContext Stage7Result.Error("Only Owners can modify branch-specific settings.")
        }
        val branch = stage7Dao.getBranchById(settings.branchId)
            ?: return@withContext Stage7Result.Error("Branch not found.")
        val clean = settings.copy(
            invoicePrefix = settings.invoicePrefix.trim().ifBlank { "MCP-${branch.branchCode}-" },
            lowStockThreshold = settings.lowStockThreshold.coerceAtLeast(1),
            nearExpiryAlertDays = settings.nearExpiryAlertDays.coerceIn(7, 365),
            invoiceNumberPadding = settings.invoiceNumberPadding.coerceIn(3, 8),
            updatedAt = System.currentTimeMillis()
        )
        stage7Dao.upsertBranchSettings(clean)
        logOrgAudit(
            orgId = branch.orgId,
            branchId = branch.id,
            branchCode = branch.branchCode,
            actorName = actorName,
            actorRole = actorRole,
            module = "BRANCH",
            action = "BRANCH_SETTINGS_UPDATED",
            targetRef = branch.branchCode,
            summary = "Updated invoice prefix (${clean.invoicePrefix}) & alert thresholds for ${branch.branchName}"
        )
        Stage7Result.Success(Unit)
    }

    // --- User Assignments & Employee Transfers ---

    suspend fun assignEmployeeToBranch(
        employeeId: Long,
        branchId: Long,
        role: String,
        allBranches: Boolean,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canAssignBranchUsers(actorRole)) {
            return@withContext Stage7Result.Error("Only Organization Owners can assign employees to branches.")
        }
        val employee = stage7Dao.getEmployeeById(employeeId)
            ?: return@withContext Stage7Result.Error("Employee record not found.")
        val branch = stage7Dao.getBranchById(branchId)
            ?: return@withContext Stage7Result.Error("Target branch not found.")
        val normRole = role.uppercase(Locale.ENGLISH).takeIf { it in Stage7Constants.ROLES } ?: "CASHIER"

        database.withTransaction {
            stage7Dao.updateEmployeeBranch(employee.id, branch.id, allBranches)
            stage7Dao.upsertAssignment(
                BranchUserAssignmentEntity(
                    orgId = branch.orgId,
                    branchId = branch.id,
                    employeeId = employee.id,
                    userName = employee.fullName,
                    userEmail = employee.email,
                    role = normRole,
                    allBranches = allBranches,
                    isPrimaryBranch = true,
                    isActive = employee.status == "ACTIVE",
                    assignedBy = actorName
                )
            )
            logOrgAudit(
                orgId = branch.orgId,
                branchId = branch.id,
                branchCode = branch.branchCode,
                actorName = actorName,
                actorRole = actorRole,
                module = "USER_ASSIGNMENT",
                action = "EMPLOYEE_ASSIGNED",
                targetRef = employee.employeeCode,
                summary = "Assigned ${employee.fullName} ($normRole) to ${branch.branchName}" +
                    if (allBranches) " (All branches)" else ""
            )
        }
        Stage7Result.Success(Unit)
    }

    suspend fun transferEmployeeBranch(
        employeeId: Long,
        newBranchId: Long,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canAssignBranchUsers(actorRole)) {
            return@withContext Stage7Result.Error("Only Owners can transfer employees between branches.")
        }
        val employee = stage7Dao.getEmployeeById(employeeId)
            ?: return@withContext Stage7Result.Error("Employee not found.")
        val target = stage7Dao.getBranchById(newBranchId)
            ?: return@withContext Stage7Result.Error("Target branch not found.")
        val oldBranch = stage7Dao.getBranchById(employee.branchId)

        database.withTransaction {
            stage7Dao.updateEmployeeBranch(employee.id, target.id, employee.allBranchesAccess)
            val existing = stage7Dao.getAssignmentsForEmployee(employee.id).firstOrNull()
            if (existing != null) {
                stage7Dao.transferAssignment(existing.id, target.id, actorName)
            } else {
                stage7Dao.upsertAssignment(
                    BranchUserAssignmentEntity(
                        orgId = target.orgId,
                        branchId = target.id,
                        employeeId = employee.id,
                        userName = employee.fullName,
                        userEmail = employee.email,
                        role = designationToRole(employee.designation),
                        allBranches = employee.allBranchesAccess,
                        isPrimaryBranch = true,
                        assignedBy = actorName
                    )
                )
            }
            logOrgAudit(
                orgId = target.orgId,
                branchId = target.id,
                branchCode = target.branchCode,
                actorName = actorName,
                actorRole = actorRole,
                module = "USER_ASSIGNMENT",
                action = "EMPLOYEE_TRANSFERRED",
                targetRef = employee.employeeCode,
                summary = "Transferred ${employee.fullName} from ${oldBranch?.branchName ?: "Branch #${employee.branchId}"} to ${target.branchName}"
            )
        }
        Stage7Result.Success(Unit)
    }

    // --- Branch Inventory & Cross-Branch Availability ---

    suspend fun getCrossBranchAvailability(
        medicineId: Long? = null
    ): List<CrossBranchMedicineStock> = withContext(Dispatchers.IO) {
        val branches = stage7Dao.getAllBranchesOnce()
        val medicines = if (medicineId != null) {
            listOfNotNull(stage7Dao.getMedicineByIdOnce(medicineId))
        } else {
            stage7Dao.getAllMedicinesOnce()
        }
        val today = PharmacyFormatters.startOfTodayMillis()

        medicines.map { med ->
            val allBatches = stage7Dao.getBatchesAcrossBranches(med.id)
            val branchStocks = branches.map { br ->
                val brBatches = allBatches.filter { it.branchId == br.id }
                val cfg = stage7Dao.getBranchInventoryConfig(br.id, med.id)
                val totalUnits = brBatches.sumOf { it.availableStock.coerceAtLeast(0) }
                val sellableUnits = brBatches.filter { ExpiryClassifier.isBatchSellable(it, today) }
                    .sumOf { (it.availableStock - it.reservedQty).coerceAtLeast(0) }
                val costPaise = brBatches.sumOf {
                    GstEngine.toPaise(java.math.BigDecimal.valueOf(it.purchasePrice)) * it.availableStock.coerceAtLeast(0)
                }
                BranchStockSummary(
                    branchId = br.id,
                    branchCode = br.branchCode,
                    branchName = br.branchName,
                    totalUnits = totalUnits,
                    sellableUnits = sellableUnits,
                    batchCount = brBatches.count { it.availableStock > 0 },
                    earliestExpiryMillis = brBatches.filter { it.availableStock > 0 }.minOfOrNull { it.expiryDateMillis },
                    rackLocation = cfg?.rackLocation?.ifBlank { brBatches.firstOrNull()?.rackLocation.orEmpty() } ?: med.rackNumber,
                    valuationCostPaise = costPaise
                )
            }
            CrossBranchMedicineStock(
                medicineId = med.id,
                medicineName = med.name,
                genericName = med.genericName,
                category = med.category,
                branchStocks = branchStocks,
                totalUnitsAcrossOrg = branchStocks.sumOf { it.totalUnits },
                totalSellableUnitsAcrossOrg = branchStocks.sumOf { it.sellableUnits }
            )
        }
    }

    suspend fun getSellableBatchesForBranch(branchId: Long): List<MedicineBatchEntity> =
        withContext(Dispatchers.IO) {
            val today = PharmacyFormatters.startOfTodayMillis()
            stage7Dao.getActiveBatchesForBranch(branchId)
                .filter { ExpiryClassifier.isBatchSellable(it, today) }
        }

    // --- Inter-Branch Stock Transfers ---

    suspend fun createTransferDraft(
        sourceBranchId: Long,
        destinationBranchId: Long,
        items: List<TransferItemInput>,
        notes: String,
        actorName: String,
        actorRole: String,
        submitImmediately: Boolean = false
    ): Stage7Result<StockTransferEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canRequestStockTransfer(actorRole)) {
            return@withContext Stage7Result.Error("You do not have permission to create stock transfers.")
        }
        if (sourceBranchId == destinationBranchId) {
            return@withContext Stage7Result.Error("Source and destination branches must be different.")
        }
        if (items.isEmpty()) {
            return@withContext Stage7Result.Error("Add at least one medicine batch to transfer.")
        }
        val sourceBranch = stage7Dao.getBranchById(sourceBranchId)
            ?: return@withContext Stage7Result.Error("Source branch not found.")
        val destBranch = stage7Dao.getBranchById(destinationBranchId)
            ?: return@withContext Stage7Result.Error("Destination branch not found.")
        if (sourceBranch.status != "ACTIVE" || destBranch.status != "ACTIVE") {
            return@withContext Stage7Result.Error("Both source and destination branches must be ACTIVE.")
        }

        val today = PharmacyFormatters.startOfTodayMillis()
        try {
            val created = database.withTransaction {
                val transferItems = mutableListOf<StockTransferItemEntity>()
                var totalQty = 0
                var totalValuePaise = 0L

                val mergedInputs = items.groupBy { it.sourceBatchId }
                    .map { (batchId, list) -> TransferItemInput(batchId, list.sumOf { it.requestedQty }) }

                for (inp in mergedInputs) {
                    if (inp.requestedQty <= 0) {
                        throw IllegalArgumentException("Requested quantity must be greater than 0.")
                    }
                    val batch = stage7Dao.getBatchById(inp.sourceBatchId)
                        ?: throw IllegalArgumentException("Source batch #${inp.sourceBatchId} not found.")
                    if (batch.branchId != sourceBranchId) {
                        throw IllegalArgumentException("Batch ${batch.batchNumber} does not belong to ${sourceBranch.branchName}.")
                    }
                    if (!ExpiryClassifier.isBatchSellable(batch, today)) {
                        throw IllegalArgumentException("Batch ${batch.batchNumber} is expired, damaged, quarantined, or out of stock.")
                    }
                    val sellable = (batch.availableStock - batch.reservedQty).coerceAtLeast(0)
                    if (inp.requestedQty > sellable) {
                        throw IllegalArgumentException("Requested ${inp.requestedQty} exceeds sellable stock ($sellable) for batch ${batch.batchNumber}.")
                    }
                    val med = stage7Dao.getMedicineByIdOnce(batch.medicineId)
                        ?: throw IllegalArgumentException("Medicine #${batch.medicineId} not found.")
                    val purchasePaise = GstEngine.toPaise(java.math.BigDecimal.valueOf(batch.purchasePrice))
                    val mrpPaise = GstEngine.toPaise(java.math.BigDecimal.valueOf(batch.mrp))
                    val sellPaise = GstEngine.toPaise(java.math.BigDecimal.valueOf(batch.sellingPrice))

                    totalQty += inp.requestedQty
                    totalValuePaise += purchasePaise * inp.requestedQty

                    transferItems.add(
                        StockTransferItemEntity(
                            transferId = 0L,
                            medicineId = med.id,
                            medicineName = med.name,
                            genericName = med.genericName,
                            sourceBatchId = batch.id,
                            batchNumber = batch.batchNumber,
                            manufacturingDateMillis = batch.manufacturingDateMillis,
                            expiryDateMillis = batch.expiryDateMillis,
                            purchasePricePaise = purchasePaise,
                            mrpPaise = mrpPaise,
                            sellingPricePaise = sellPaise,
                            gstPercent = batch.gstPercent,
                            requestedQty = inp.requestedQty
                        )
                    )
                }

                val seq = stage7Dao.countTransfers() + 1
                val transferNo = "TRF-${sourceBranch.branchCode}-${destBranch.branchCode}-${seq.toString().padStart(4, '0')}"
                val now = System.currentTimeMillis()
                val initialStatus = if (submitImmediately) "REQUESTED" else "DRAFT"

                val transferId = stage7Dao.insertTransfer(
                    StockTransferEntity(
                        orgId = sourceBranch.orgId,
                        transferNumber = transferNo,
                        idempotencyKey = "trf-${UUID.randomUUID()}",
                        sourceBranchId = sourceBranch.id,
                        sourceBranchName = sourceBranch.branchName,
                        sourceBranchCode = sourceBranch.branchCode,
                        destinationBranchId = destBranch.id,
                        destinationBranchName = destBranch.branchName,
                        destinationBranchCode = destBranch.branchCode,
                        status = initialStatus,
                        totalItems = transferItems.size,
                        totalRequestedQty = totalQty,
                        estimatedValuePaise = totalValuePaise,
                        notes = notes.trim(),
                        requestedBy = actorName,
                        requestedAtMillis = if (submitImmediately) now else null,
                        createdAt = now,
                        updatedAt = now
                    )
                )
                stage7Dao.insertTransferItems(transferItems.map { it.copy(transferId = transferId) })
                stage7Dao.insertTransferApproval(
                    StockTransferApprovalEntity(
                        transferId = transferId,
                        action = initialStatus,
                        actorName = actorName,
                        actorRole = actorRole,
                        comment = if (submitImmediately) "Submitted transfer request" else "Created draft"
                    )
                )
                logOrgAudit(
                    orgId = sourceBranch.orgId,
                    branchId = sourceBranch.id,
                    branchCode = sourceBranch.branchCode,
                    actorName = actorName,
                    actorRole = actorRole,
                    module = "TRANSFER",
                    action = "TRANSFER_$initialStatus",
                    targetRef = transferNo,
                    summary = "Created transfer $transferNo (${sourceBranch.branchCode} → ${destBranch.branchCode}, $totalQty units)"
                )
                stage7Dao.getTransferById(transferId)!!
            }

            enqueueTransferSync(created, "CREATE")
            Stage7Result.Success(created)
        } catch (e: Exception) {
            Stage7Result.Error(e.message ?: "Failed to create stock transfer.")
        }
    }

    suspend fun submitTransferRequest(
        transferId: Long,
        actorName: String,
        actorRole: String
    ): Stage7Result<StockTransferEntity> = transitionSimple(transferId, "REQUESTED", actorName, actorRole, "Submitted for approval") {
        RolePermissions.canRequestStockTransfer(actorRole)
    }

    suspend fun approveTransfer(
        transferId: Long,
        actorName: String,
        actorRole: String,
        comment: String = "Approved"
    ): Stage7Result<StockTransferEntity> = transitionSimple(transferId, "APPROVED", actorName, actorRole, comment) {
        RolePermissions.canApproveStockTransfer(actorRole)
    }

    suspend fun rejectTransfer(
        transferId: Long,
        reason: String,
        actorName: String,
        actorRole: String
    ): Stage7Result<StockTransferEntity> = transitionSimple(
        transferId,
        "REJECTED",
        actorName,
        actorRole,
        reason.ifBlank { "Rejected by reviewer" },
        reason = reason.ifBlank { "Rejected" }
    ) { RolePermissions.canApproveStockTransfer(actorRole) }

    suspend fun cancelTransfer(
        transferId: Long,
        reason: String,
        actorName: String,
        actorRole: String
    ): Stage7Result<StockTransferEntity> = withContext(Dispatchers.IO) {
        val transfer = stage7Dao.getTransferById(transferId)
            ?: return@withContext Stage7Result.Error("Transfer not found.")
        if (transfer.stockDeductedFromSource) {
            return@withContext Stage7Result.Error("Cannot cancel after stock has already been dispatched from source branch.")
        }
        transitionSimple(
            transferId,
            "CANCELLED",
            actorName,
            actorRole,
            reason.ifBlank { "Cancelled" },
            reason = reason.ifBlank { "Cancelled" }
        ) { RolePermissions.canRequestStockTransfer(actorRole) }
    }

    /**
     * Atomically dispatches an APPROVED transfer and deducts stock from source batches ONCE.
     * Protected by `stockDeductedFromSource` flag to prevent duplicate deductions.
     */
    suspend fun dispatchTransfer(
        transferId: Long,
        actorName: String,
        actorRole: String
    ): Stage7Result<StockTransferEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canDispatchOrReceiveTransfer(actorRole)) {
            return@withContext Stage7Result.Error("You do not have permission to dispatch stock transfers.")
        }
        try {
            val updated = database.withTransaction {
                val transfer = stage7Dao.getTransferById(transferId)
                    ?: throw IllegalStateException("Transfer not found.")
                if (transfer.stockDeductedFromSource) {
                    throw IllegalStateException("Stock has already been deducted for ${transfer.transferNumber}.")
                }
                if (!TransferWorkflowEngine.canTransition(transfer.status, "DISPATCHED")) {
                    throw IllegalStateException("Transfer in status ${transfer.status} cannot be dispatched. Approve it first.")
                }
                val items = stage7Dao.getTransferItems(transfer.id)
                if (items.isEmpty()) throw IllegalStateException("Transfer has no line items.")

                val today = PharmacyFormatters.startOfTodayMillis()
                var totalDispatched = 0
                for (item in items) {
                    val batch = stage7Dao.getBatchById(item.sourceBatchId)
                        ?: throw IllegalStateException("Source batch ${item.batchNumber} missing.")
                    if (batch.branchId != transfer.sourceBranchId) {
                        throw IllegalStateException("Batch ${batch.batchNumber} belongs to another branch.")
                    }
                    if (!ExpiryClassifier.isBatchSellable(batch, today)) {
                        throw IllegalStateException("Batch ${batch.batchNumber} is no longer sellable (expired/damaged/quarantined).")
                    }
                    if (batch.availableStock - batch.reservedQty < item.requestedQty) {
                        throw IllegalStateException("Insufficient stock in ${batch.batchNumber} (${batch.availableStock - batch.reservedQty} left).")
                    }
                    val before = batch.availableStock
                    val after = before - item.requestedQty
                    if (after < 0) throw IllegalStateException("Negative stock prevented for ${batch.batchNumber}.")

                    stage7Dao.updateBatchDirect(batch.copy(availableStock = after, updatedAt = System.currentTimeMillis()))
                    stage7Dao.updateTransferItem(item.copy(dispatchedQty = item.requestedQty))
                    stage7Dao.insertStockMovementDirect(
                        StockMovementEntity(
                            branchId = transfer.sourceBranchId,
                            medicineId = item.medicineId,
                            batchId = batch.id,
                            batchNumber = batch.batchNumber,
                            movementType = "TRANSFER_OUT",
                            qtyChange = -item.requestedQty,
                            beforeQty = before,
                            afterQty = after,
                            referenceNumber = transfer.transferNumber,
                            notes = "Dispatched to ${transfer.destinationBranchCode}",
                            performedBy = actorName
                        )
                    )
                    auditDao.insertLog(
                        StockAuditLogEntity(
                            medicineId = item.medicineId,
                            medicineName = item.medicineName,
                            batchId = batch.id,
                            batchNumber = batch.batchNumber,
                            actionType = "TRANSFER_OUT",
                            previousQty = before,
                            newQty = after,
                            deltaQty = -item.requestedQty,
                            reason = "Dispatched ${transfer.transferNumber} to ${transfer.destinationBranchName}",
                            performedBy = actorName
                        )
                    )
                    totalDispatched += item.requestedQty
                }

                val now = System.currentTimeMillis()
                val next = transfer.copy(
                    status = "DISPATCHED",
                    totalDispatchedQty = totalDispatched,
                    stockDeductedFromSource = true,
                    dispatchedBy = actorName,
                    dispatchedAtMillis = now,
                    syncVersion = transfer.syncVersion + 1,
                    updatedAt = now
                )
                stage7Dao.updateTransfer(next)
                stage7Dao.insertTransferApproval(
                    StockTransferApprovalEntity(
                        transferId = transfer.id,
                        action = "DISPATCHED",
                        actorName = actorName,
                        actorRole = actorRole,
                        comment = "Dispatched $totalDispatched units from ${transfer.sourceBranchCode}"
                    )
                )
                stage7Dao.insertNotificationEventIgnore(
                    NotificationEventEntity(
                        dedupeKey = "trf_disp_${transfer.id}",
                        category = "STOCK_TRANSFER",
                        title = "Transfer ${transfer.transferNumber} Dispatched",
                        body = "${transfer.sourceBranchName} dispatched $totalDispatched units to ${transfer.destinationBranchName}.",
                        referenceId = transfer.id
                    )
                )
                logOrgAudit(
                    orgId = transfer.orgId,
                    branchId = transfer.sourceBranchId,
                    branchCode = transfer.sourceBranchCode,
                    actorName = actorName,
                    actorRole = actorRole,
                    module = "TRANSFER",
                    action = "TRANSFER_DISPATCHED",
                    targetRef = transfer.transferNumber,
                    summary = "Dispatched $totalDispatched units (${transfer.sourceBranchCode} → ${transfer.destinationBranchCode})"
                )
                next
            }
            enqueueTransferSync(updated, "UPDATE")
            Stage7Result.Success(updated)
        } catch (e: Exception) {
            Stage7Result.Error(e.message ?: "Failed to dispatch stock transfer.")
        }
    }

    /**
     * Atomically receives a DISPATCHED or PARTIALLY_RECEIVED transfer into destination branch.
     * Supports partial receiving and damaged/missing quantities, preserves batch numbers and
     * expiry dates, and guarantees destination stock can NEVER be added twice.
     */
    suspend fun receiveTransfer(
        transferId: Long,
        receipts: List<TransferReceiveInput>,
        actorName: String,
        actorRole: String
    ): Stage7Result<StockTransferEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canDispatchOrReceiveTransfer(actorRole)) {
            return@withContext Stage7Result.Error("You do not have permission to receive stock transfers.")
        }
        try {
            val updated = database.withTransaction {
                val transfer = stage7Dao.getTransferById(transferId)
                    ?: throw IllegalStateException("Transfer not found.")
                if (transfer.status == "RECEIVED" || transfer.stockAddedToDest) {
                    throw IllegalStateException("Transfer ${transfer.transferNumber} has already been fully received.")
                }
                if (transfer.status !in setOf("DISPATCHED", "PARTIALLY_RECEIVED")) {
                    throw IllegalStateException("Only dispatched transfers can be received (current: ${transfer.status}).")
                }

                val existingItems = stage7Dao.getTransferItems(transfer.id).associateBy { it.id }
                val updatedItems = existingItems.toMutableMap()

                for (inp in receipts) {
                    val item = existingItems[inp.transferItemId]
                        ?: throw IllegalStateException("Transfer item #${inp.transferItemId} not found.")
                    if (inp.receivedGoodQty < 0 || inp.damagedOrMissingQty < 0) {
                        throw IllegalArgumentException("Received/damaged quantities cannot be negative.")
                    }
                    val alreadyAccounted = item.receivedQty + item.damagedOrMissingQty
                    val remaining = (item.dispatchedQty - alreadyAccounted).coerceAtLeast(0)
                    val incomingTotal = inp.receivedGoodQty + inp.damagedOrMissingQty
                    if (incomingTotal > remaining) {
                        throw IllegalArgumentException(
                            "Receipt ($incomingTotal) exceeds remaining pending qty ($remaining) for ${item.medicineName} (${item.batchNumber})."
                        )
                    }

                    var destBatchId = item.destinationBatchId
                    if (inp.receivedGoodQty > 0) {
                        val existingDestBatch = stage7Dao.findBatchInBranch(
                            branchId = transfer.destinationBranchId,
                            medicineId = item.medicineId,
                            batchNumber = item.batchNumber
                        )
                        val beforeQty: Int
                        val afterQty: Int
                        if (existingDestBatch != null) {
                            beforeQty = existingDestBatch.availableStock
                            afterQty = beforeQty + inp.receivedGoodQty
                            stage7Dao.updateBatchDirect(
                                existingDestBatch.copy(
                                    availableStock = afterQty,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                            destBatchId = existingDestBatch.id
                        } else {
                            beforeQty = 0
                            afterQty = inp.receivedGoodQty
                            destBatchId = stage7Dao.insertBatchDirect(
                                MedicineBatchEntity(
                                    medicineId = item.medicineId,
                                    branchId = transfer.destinationBranchId,
                                    batchNumber = item.batchNumber,
                                    manufacturingDateMillis = item.manufacturingDateMillis,
                                    expiryDateMillis = item.expiryDateMillis,
                                    purchasePrice = GstEngine.fromPaise(item.purchasePricePaise).toDouble(),
                                    mrp = GstEngine.fromPaise(item.mrpPaise).toDouble(),
                                    sellingPrice = GstEngine.fromPaise(item.sellingPricePaise).toDouble(),
                                    gstPercent = item.gstPercent,
                                    supplierName = "Transfer from ${transfer.sourceBranchName}",
                                    availableStock = inp.receivedGoodQty,
                                    batchStatus = "AVAILABLE",
                                    syncUuid = UUID.randomUUID().toString()
                                )
                            )
                        }

                        stage7Dao.insertStockMovementDirect(
                            StockMovementEntity(
                                branchId = transfer.destinationBranchId,
                                medicineId = item.medicineId,
                                batchId = destBatchId,
                                batchNumber = item.batchNumber,
                                movementType = "TRANSFER_IN",
                                qtyChange = inp.receivedGoodQty,
                                beforeQty = beforeQty,
                                afterQty = afterQty,
                                referenceNumber = transfer.transferNumber,
                                notes = "Received from ${transfer.sourceBranchCode}",
                                performedBy = actorName
                            )
                        )
                        auditDao.insertLog(
                            StockAuditLogEntity(
                                medicineId = item.medicineId,
                                medicineName = item.medicineName,
                                batchId = destBatchId,
                                batchNumber = item.batchNumber,
                                actionType = "TRANSFER_IN",
                                previousQty = beforeQty,
                                newQty = afterQty,
                                deltaQty = inp.receivedGoodQty,
                                reason = "Received ${transfer.transferNumber} from ${transfer.sourceBranchName}",
                                performedBy = actorName
                            )
                        )
                    }

                    val updatedItem = item.copy(
                        destinationBatchId = destBatchId,
                        receivedQty = item.receivedQty + inp.receivedGoodQty,
                        damagedOrMissingQty = item.damagedOrMissingQty + inp.damagedOrMissingQty,
                        discrepancyNotes = listOf(item.discrepancyNotes, inp.notes.trim())
                            .filter { it.isNotBlank() }.joinToString(" | ")
                    )
                    stage7Dao.updateTransferItem(updatedItem)
                    updatedItems[item.id] = updatedItem
                }

                val finalItems = updatedItems.values.toList()
                val nextStatus = TransferWorkflowEngine.nextReceiptStatus(finalItems)
                val now = System.currentTimeMillis()
                val nextTransfer = transfer.copy(
                    status = nextStatus,
                    totalReceivedQty = finalItems.sumOf { it.receivedQty },
                    totalDamagedOrMissingQty = finalItems.sumOf { it.damagedOrMissingQty },
                    stockAddedToDest = nextStatus == "RECEIVED",
                    receivedBy = actorName,
                    receivedAtMillis = now,
                    syncVersion = transfer.syncVersion + 1,
                    updatedAt = now
                )
                stage7Dao.updateTransfer(nextTransfer)
                stage7Dao.insertTransferApproval(
                    StockTransferApprovalEntity(
                        transferId = transfer.id,
                        action = nextStatus,
                        actorName = actorName,
                        actorRole = actorRole,
                        comment = "Good: ${nextTransfer.totalReceivedQty}, Damaged/Missing: ${nextTransfer.totalDamagedOrMissingQty}"
                    )
                )
                logOrgAudit(
                    orgId = transfer.orgId,
                    branchId = transfer.destinationBranchId,
                    branchCode = transfer.destinationBranchCode,
                    actorName = actorName,
                    actorRole = actorRole,
                    module = "TRANSFER",
                    action = "TRANSFER_$nextStatus",
                    targetRef = transfer.transferNumber,
                    summary = "$nextStatus ${transfer.transferNumber} at ${transfer.destinationBranchCode} (good ${nextTransfer.totalReceivedQty}, discrepancy ${nextTransfer.totalDamagedOrMissingQty})"
                )
                nextTransfer
            }
            enqueueTransferSync(updated, "UPDATE")
            Stage7Result.Success(updated)
        } catch (e: Exception) {
            Stage7Result.Error(e.message ?: "Failed to receive stock transfer.")
        }
    }

    private suspend fun transitionSimple(
        transferId: Long,
        targetStatus: String,
        actorName: String,
        actorRole: String,
        comment: String,
        reason: String? = null,
        permissionCheck: () -> Boolean
    ): Stage7Result<StockTransferEntity> = withContext(Dispatchers.IO) {
        if (!permissionCheck()) {
            return@withContext Stage7Result.Error("You do not have permission to perform this transfer action.")
        }
        val transfer = stage7Dao.getTransferById(transferId)
            ?: return@withContext Stage7Result.Error("Transfer not found.")
        if (!TransferWorkflowEngine.canTransition(transfer.status, targetStatus)) {
            return@withContext Stage7Result.Error("Invalid transfer transition: ${transfer.status} → $targetStatus")
        }
        val now = System.currentTimeMillis()
        val updated = transfer.copy(
            status = targetStatus,
            requestedAtMillis = if (targetStatus == "REQUESTED") now else transfer.requestedAtMillis,
            approvedBy = if (targetStatus == "APPROVED") actorName else transfer.approvedBy,
            approvedAtMillis = if (targetStatus == "APPROVED") now else transfer.approvedAtMillis,
            rejectionOrCancelReason = reason ?: transfer.rejectionOrCancelReason,
            syncVersion = transfer.syncVersion + 1,
            updatedAt = now
        )
        database.withTransaction {
            stage7Dao.updateTransfer(updated)
            stage7Dao.insertTransferApproval(
                StockTransferApprovalEntity(
                    transferId = transfer.id,
                    action = targetStatus,
                    actorName = actorName,
                    actorRole = actorRole,
                    comment = comment
                )
            )
            logOrgAudit(
                orgId = transfer.orgId,
                branchId = transfer.sourceBranchId,
                branchCode = transfer.sourceBranchCode,
                actorName = actorName,
                actorRole = actorRole,
                module = "TRANSFER",
                action = "TRANSFER_$targetStatus",
                targetRef = transfer.transferNumber,
                summary = "$targetStatus transfer ${transfer.transferNumber}: $comment"
            )
        }
        enqueueTransferSync(updated, "UPDATE")
        Stage7Result.Success(updated)
    }

    // --- Versioned Centralized Medicine Catalog ---

    suspend fun updateCatalogMedicineWithHistory(
        updatedMedicine: MedicineEntity,
        changedFieldsSummary: String,
        actorName: String,
        actorRole: String
    ): Stage7Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageCatalog(actorRole)) {
            return@withContext Stage7Result.Error("Only Owners or Inventory Managers can modify the centralized catalog.")
        }
        val existing = stage7Dao.getMedicineByIdOnce(updatedMedicine.id)
            ?: return@withContext Stage7Result.Error("Medicine not found.")
        val nextVer = stage7Dao.getMaxCatalogVersion(existing.id) + 1
        val prevJson = JSONObject().apply {
            put("name", existing.name)
            put("genericName", existing.genericName)
            put("hsnCode", existing.hsnCode)
            put("defaultGstPercent", existing.defaultGstPercent)
            put("minStockLevel", existing.minStockLevel)
        }.toString()
        val newJson = JSONObject().apply {
            put("name", updatedMedicine.name)
            put("genericName", updatedMedicine.genericName)
            put("hsnCode", updatedMedicine.hsnCode)
            put("defaultGstPercent", updatedMedicine.defaultGstPercent)
            put("minStockLevel", updatedMedicine.minStockLevel)
        }.toString()

        database.withTransaction {
            stage7Dao.updateMedicineDirect(updatedMedicine.copy(updatedAt = System.currentTimeMillis()))
            stage7Dao.insertCatalogHistory(
                MedicineCatalogHistoryEntity(
                    medicineId = existing.id,
                    medicineName = updatedMedicine.name,
                    versionNumber = nextVer,
                    changedFieldsSummary = changedFieldsSummary.ifBlank { "Updated catalog details" },
                    previousSnapshotJson = prevJson,
                    updatedSnapshotJson = newJson,
                    updatedBy = actorName
                )
            )
            logOrgAudit(
                orgId = 1L,
                branchId = null,
                branchCode = "ORG",
                actorName = actorName,
                actorRole = actorRole,
                module = "CATALOG",
                action = "CATALOG_V${nextVer}_UPDATED",
                targetRef = updatedMedicine.name,
                summary = "Updated catalog medicine '${updatedMedicine.name}' (v$nextVer): $changedFieldsSummary"
            )
        }
        enqueueSyncRecord(
            orgId = 1L,
            branchId = 1L,
            branchCode = "ORG",
            entityType = "MEDICINE_CATALOG",
            entityKey = "MED-${updatedMedicine.id}",
            operation = "UPDATE",
            payload = newJson,
            clientVersion = nextVer
        )
        Stage7Result.Success(Unit)
    }

    // --- Customer Duplicate Checker & Price Comparison ---

    suspend fun findDuplicateCustomers(): List<CustomerDuplicateCandidate> = withContext(Dispatchers.IO) {
        CustomerDuplicateMatcher.findPotentialDuplicates(stage7Dao.getAllCustomersOnce())
    }

    suspend fun getPurchasePriceComparisons(): List<MedicinePriceComparisonRow> = withContext(Dispatchers.IO) {
        PurchasePriceComparator.compare(
            medicines = stage7Dao.getAllMedicinesOnce(),
            branches = stage7Dao.getAllBranchesOnce(),
            purchaseInvoices = stage7Dao.getAllPurchaseInvoicesOnce(),
            purchaseItems = stage7Dao.getAllPurchaseItemsOnce()
        )
    }

    // --- Cloud Sync Queueing Helpers ---

    suspend fun enqueueSyncRecord(
        orgId: Long = 1L,
        branchId: Long = 1L,
        branchCode: String = "MAIN",
        entityType: String,
        entityKey: String,
        operation: String,
        payload: String,
        clientVersion: Int = 1,
        idempotencyKey: String = "$entityType:$entityKey:v$clientVersion:${Stage7Constants.sha256Hex(payload).take(12)}"
    ) = withContext(Dispatchers.IO) {
        stage7Dao.insertSyncRecordIgnore(
            CloudSyncRecordEntity(
                orgId = orgId,
                branchId = branchId,
                branchCode = branchCode,
                entityType = entityType,
                entityKey = entityKey,
                idempotencyKey = idempotencyKey,
                operation = operation,
                payloadJson = payload,
                payloadHash = Stage7Constants.sha256Hex(payload),
                clientVersion = clientVersion,
                syncStatus = "PENDING"
            )
        )
    }

    private suspend fun enqueueTransferSync(transfer: StockTransferEntity, operation: String) {
        enqueueSyncRecord(
            orgId = transfer.orgId,
            branchId = transfer.sourceBranchId,
            branchCode = transfer.sourceBranchCode,
            entityType = "STOCK_TRANSFER",
            entityKey = transfer.transferNumber,
            operation = operation,
            clientVersion = transfer.syncVersion,
            idempotencyKey = "TRF:${transfer.idempotencyKey}:v${transfer.syncVersion}:${transfer.status}",
            payload = JSONObject().apply {
                put("transferNumber", transfer.transferNumber)
                put("sourceBranchCode", transfer.sourceBranchCode)
                put("destinationBranchCode", transfer.destinationBranchCode)
                put("status", transfer.status)
                put("totalItems", transfer.totalItems)
                put("totalRequestedQty", transfer.totalRequestedQty)
                put("totalReceivedQty", transfer.totalReceivedQty)
                put("notes", transfer.notes)
                put("requestedBy", transfer.requestedBy)
                put("approvedBy", transfer.approvedBy ?: "")
                put("dispatchedBy", transfer.dispatchedBy ?: "")
                put("receivedBy", transfer.receivedBy ?: "")
            }.toString()
        )
    }

    suspend fun retryFailedSyncRecords(): Int = withContext(Dispatchers.IO) {
        stage7Dao.retryAllFailedSyncRecords()
    }

    suspend fun logOrgAudit(
        orgId: Long,
        branchId: Long?,
        branchCode: String,
        actorUid: String = "",
        actorName: String,
        actorRole: String,
        module: String,
        action: String,
        targetRef: String = "",
        summary: String
    ) {
        stage7Dao.insertOrgAuditLog(
            OrganizationAuditLogEntity(
                orgId = orgId,
                branchId = branchId,
                branchCode = branchCode,
                actorUid = actorUid,
                actorName = actorName,
                actorRole = actorRole,
                module = module,
                action = action,
                targetRef = targetRef,
                summary = summary
            )
        )
    }

    private fun designationToRole(designation: String): String = when {
        designation.contains("Owner", ignoreCase = true) -> "OWNER"
        designation.contains("Inventory", ignoreCase = true) -> "INVENTORY_MANAGER"
        designation.contains("Pharmacist", ignoreCase = true) -> "PHARMACIST"
        designation.contains("Account", ignoreCase = true) -> "ACCOUNTANT"
        else -> "CASHIER"
    }
}
