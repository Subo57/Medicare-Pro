package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.*
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.MultiBranchRepository
import com.example.data.repository.Stage5Repository
import com.example.data.repository.SyncCycleReport
import com.example.domain.*
import com.example.utils.CloudSyncWorker
import com.example.utils.Stage5ExportManager
import com.example.utils.StockTransferPdfGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class Stage7ViewModel(
    private val context: Context,
    private val multiBranchRepo: MultiBranchRepository,
    private val cloudSyncRepo: CloudSyncRepository,
    private val stage5Repo: Stage5Repository
) : ViewModel() {

    val organizations: StateFlow<List<OrganizationEntity>> =
        multiBranchRepo.organizations.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val branches: StateFlow<List<BranchEntity>> =
        multiBranchRepo.branches.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val branchSettings: StateFlow<List<BranchSettingsEntity>> =
        multiBranchRepo.allBranchSettings.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val assignments: StateFlow<List<BranchUserAssignmentEntity>> =
        multiBranchRepo.allAssignments.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val employees: StateFlow<List<EmployeeEntity>> =
        multiBranchRepo.orgEmployees.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transfers: StateFlow<List<StockTransferEntity>> =
        multiBranchRepo.allTransfers.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncRecords: StateFlow<List<CloudSyncRecordEntity>> =
        multiBranchRepo.syncRecords.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val syncConflicts: StateFlow<List<SyncConflictEntity>> =
        multiBranchRepo.syncConflicts.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val checkpoints: StateFlow<List<SyncCheckpointEntity>> =
        multiBranchRepo.checkpoints.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val devices: StateFlow<List<DeviceRegistrationEntity>> =
        multiBranchRepo.devices.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<OrganizationAuditLogEntity>> =
        multiBranchRepo.orgAuditLogs.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val catalogHistory: StateFlow<List<MedicineCatalogHistoryEntity>> =
        multiBranchRepo.catalogHistory.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingSyncCount: StateFlow<Int> =
        multiBranchRepo.pendingSyncCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val failedSyncCount: StateFlow<Int> =
        multiBranchRepo.failedSyncCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val syncedCount: StateFlow<Int> =
        multiBranchRepo.syncedCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val openConflictCount: StateFlow<Int> =
        multiBranchRepo.openConflictCount.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    // Active working branch for billing/inventory scoping (1L = Main Branch default)
    private val _activeBranchId = MutableStateFlow(1L)
    val activeBranchId: StateFlow<Long> = _activeBranchId.asStateFlow()

    // Dashboard filter state (0L = All Branches)
    private val _dashboardBranchFilter = MutableStateFlow(Stage7Constants.ALL_BRANCHES_ID)
    val dashboardBranchFilter: StateFlow<Long> = _dashboardBranchFilter.asStateFlow()

    private val _dashboardPreset = MutableStateFlow(ReportDatePreset.THIS_MONTH)
    val dashboardPreset: StateFlow<ReportDatePreset> = _dashboardPreset.asStateFlow()

    private val _dashboardBundle = MutableStateFlow<OrganizationDashboardBundle?>(null)
    val dashboardBundle: StateFlow<OrganizationDashboardBundle?> = _dashboardBundle.asStateFlow()

    private val _isDashboardLoading = MutableStateFlow(false)
    val isDashboardLoading: StateFlow<Boolean> = _isDashboardLoading.asStateFlow()

    private val _crossBranchStock = MutableStateFlow<List<CrossBranchMedicineStock>>(emptyList())
    val crossBranchStock: StateFlow<List<CrossBranchMedicineStock>> = _crossBranchStock.asStateFlow()

    private val _duplicateCustomers = MutableStateFlow<List<CustomerDuplicateCandidate>>(emptyList())
    val duplicateCustomers: StateFlow<List<CustomerDuplicateCandidate>> = _duplicateCustomers.asStateFlow()

    private val _priceComparisons = MutableStateFlow<List<MedicinePriceComparisonRow>>(emptyList())
    val priceComparisons: StateFlow<List<MedicinePriceComparisonRow>> = _priceComparisons.asStateFlow()

    private val _isSyncing = MutableStateFlow(false)
    val isSyncing: StateFlow<Boolean> = _isSyncing.asStateFlow()

    private val authPrefs = context.getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
    private val _cloudUserEmail = MutableStateFlow<String?>(authPrefs.getString("verified_email", null)?.takeIf { it.isNotBlank() })
    val cloudUserEmail: StateFlow<String?> = _cloudUserEmail.asStateFlow()

    private val _cloudUid = MutableStateFlow<String?>(authPrefs.getString("local_uid", null)?.takeIf { it.isNotBlank() })
    val cloudUid: StateFlow<String?> = _cloudUid.asStateFlow()

    private val _message = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _message.asSharedFlow()

    private val _deviceBackupFiles = MutableStateFlow<List<File>>(emptyList())
    val deviceBackupFiles: StateFlow<List<File>> = _deviceBackupFiles.asStateFlow()

    val syncSummary: StateFlow<SyncStatusSummary> = combine(
        _cloudUserEmail,
        pendingSyncCount,
        failedSyncCount,
        syncedCount,
        combine(openConflictCount, checkpoints, _isSyncing) { c, cp, s -> Triple(c, cp, s) }
    ) { email, pending, failed, synced, (conflicts, cpList, syncing) ->
        val globalCp = cpList.firstOrNull { it.scopeKey == "GLOBAL" }
        val status = when {
            syncing -> "SYNCING"
            conflicts > 0 -> "CONFLICT"
            failed > 0 -> "FAILED"
            globalCp?.lastSyncStatus == "LOCAL_SAVED" && email.isNullOrBlank() -> "SAVED ON DEVICE"
            email.isNullOrBlank() -> "OFFLINE"
            pending > 0 -> "PENDING"
            globalCp?.lastSuccessfulSyncAtMillis ?: 0L > 0L -> "SYNCED"
            else -> "NEVER"
        }
        SyncStatusSummary(
            isSignedIn = !email.isNullOrBlank(),
            userEmail = email,
            pendingCount = pending,
            failedCount = failed,
            syncedCount = synced,
            openConflictsCount = conflicts,
            lastSyncAtMillis = globalCp?.lastSuccessfulSyncAtMillis?.takeIf { it > 0L },
            statusLabel = status,
            lastError = globalCp?.lastError
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5000),
        SyncStatusSummary(false, null, 0, 0, 0, 0, null, "OFFLINE")
    )

    init {
        viewModelScope.launch {
            runCatching { multiBranchRepo.ensureSeeded() }
            refreshDeviceBackups()
        }
        viewModelScope.launch {
            stage5Repo.dataChangeToken.drop(1).collect {
                if (_dashboardBundle.value != null) {
                    refreshDashboard()
                }
            }
        }
    }

    fun refreshCloudAuthState() {
        _cloudUid.value = authPrefs.getString("local_uid", null)?.takeIf { it.isNotBlank() }
        _cloudUserEmail.value = authPrefs.getString("verified_email", null)?.takeIf { it.isNotBlank() }
    }

    fun setActiveBranch(branchId: Long) {
        _activeBranchId.value = branchId
        val br = branches.value.firstOrNull { it.id == branchId }
        if (br != null) {
            _message.tryEmit("Switched active branch to ${br.branchName} (${br.branchCode})")
        }
    }

    fun setDashboardBranchFilter(branchId: Long) {
        _dashboardBranchFilter.value = branchId
        refreshDashboard()
    }

    fun setDashboardPreset(preset: ReportDatePreset) {
        _dashboardPreset.value = preset
        refreshDashboard()
    }

    fun refreshDashboard(customStartMillis: Long? = null, customEndMillis: Long? = null) {
        viewModelScope.launch {
            _isDashboardLoading.value = true
            try {
                multiBranchRepo.ensureSeeded()
                val snapshot = stage5Repo.loadSnapshot()
                val allBranches = branches.value.ifEmpty {
                    listOfNotNull(multiBranchRepo.getPrimaryOrganization()).let { emptyList() }
                }
                val brList = if (allBranches.isNotEmpty()) allBranches else multiBranchRepo.branches.first()
                val range = ReportDateRangeCalculator.resolve(
                    preset = _dashboardPreset.value,
                    customStartMillis = customStartMillis,
                    customEndMillis = customEndMillis
                )
                val pendingTrf = transfers.value.count { it.status in setOf("REQUESTED", "APPROVED", "DISPATCHED", "PARTIALLY_RECEIVED") }
                val bundle = withContext(Dispatchers.Default) {
                    BranchAnalyticsAggregator.computeOrganizationBundle(
                        fullSnapshot = snapshot,
                        branches = brList,
                        selectedBranchId = _dashboardBranchFilter.value,
                        dateRange = range,
                        pendingTransfersCount = pendingTrf,
                        openConflictsCount = openConflictCount.value,
                        pendingSyncCount = pendingSyncCount.value
                    )
                }
                _dashboardBundle.value = bundle
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _message.tryEmit("Failed to refresh dashboard: ${e.message}")
            } finally {
                _isDashboardLoading.value = false
            }
        }
    }

    fun refreshCrossBranchStock() {
        viewModelScope.launch {
            _crossBranchStock.value = multiBranchRepo.getCrossBranchAvailability()
        }
    }

    fun refreshDuplicateCustomers() {
        viewModelScope.launch {
            _duplicateCustomers.value = multiBranchRepo.findDuplicateCustomers()
        }
    }

    fun refreshPriceComparisons() {
        viewModelScope.launch {
            _priceComparisons.value = multiBranchRepo.getPurchasePriceComparisons()
        }
    }

    fun observeTransferItems(transferId: Long): Flow<List<StockTransferItemEntity>> =
        multiBranchRepo.observeTransferItems(transferId)

    fun observeTransferApprovals(transferId: Long): Flow<List<StockTransferApprovalEntity>> =
        multiBranchRepo.observeTransferApprovals(transferId)

    suspend fun getSellableBatchesForBranch(branchId: Long): List<MedicineBatchEntity> =
        multiBranchRepo.getSellableBatchesForBranch(branchId)

    fun saveBranch(
        branch: BranchEntity,
        invoicePrefix: String?,
        actorName: String,
        actorRole: String,
        onDone: (Boolean) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.saveBranch(branch, invoicePrefix, actorName, actorRole)) {
                is Stage7Result.Success -> {
                    _message.tryEmit("Saved branch ${res.data.branchName} (${res.data.branchCode})")
                    refreshDashboard()
                    refreshCrossBranchStock()
                    onDone(true)
                }
                is Stage7Result.Error -> {
                    _message.tryEmit(res.message)
                    onDone(false)
                }
            }
        }
    }

    fun setBranchStatus(branchId: Long, status: String, actorName: String, actorRole: String) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.setBranchStatus(branchId, status, actorName, actorRole)) {
                is Stage7Result.Success -> {
                    _message.tryEmit("Branch status updated to $status")
                    refreshDashboard()
                }
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun saveBranchSettings(settings: BranchSettingsEntity, actorName: String, actorRole: String) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.saveBranchSettings(settings, actorName, actorRole)) {
                is Stage7Result.Success -> _message.tryEmit("Branch settings saved.")
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun updateOrganization(org: OrganizationEntity, actorName: String, actorRole: String) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.updateOrganization(org, actorName, actorRole)) {
                is Stage7Result.Success -> _message.tryEmit("Organization profile updated.")
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun assignEmployee(
        employeeId: Long,
        branchId: Long,
        role: String,
        allBranches: Boolean,
        actorName: String,
        actorRole: String
    ) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.assignEmployeeToBranch(employeeId, branchId, role, allBranches, actorName, actorRole)) {
                is Stage7Result.Success -> _message.tryEmit("Employee assignment saved.")
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun transferEmployee(employeeId: Long, newBranchId: Long, actorName: String, actorRole: String) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.transferEmployeeBranch(employeeId, newBranchId, actorName, actorRole)) {
                is Stage7Result.Success -> {
                    _message.tryEmit("Employee transferred to selected branch.")
                    refreshDashboard()
                }
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun createTransfer(
        sourceBranchId: Long,
        destBranchId: Long,
        items: List<TransferItemInput>,
        notes: String,
        actorName: String,
        actorRole: String,
        submitImmediately: Boolean = true,
        onCreated: (StockTransferEntity) -> Unit = {}
    ) {
        viewModelScope.launch {
            when (val res = multiBranchRepo.createTransferDraft(sourceBranchId, destBranchId, items, notes, actorName, actorRole, submitImmediately)) {
                is Stage7Result.Success -> {
                    _message.tryEmit("Created transfer ${res.data.transferNumber}")
                    refreshDashboard()
                    onCreated(res.data)
                }
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun submitTransfer(transferId: Long, actorName: String, actorRole: String) =
        runTransferOp { multiBranchRepo.submitTransferRequest(transferId, actorName, actorRole) }

    fun approveTransfer(transferId: Long, actorName: String, actorRole: String) =
        runTransferOp { multiBranchRepo.approveTransfer(transferId, actorName, actorRole) }

    fun rejectTransfer(transferId: Long, reason: String, actorName: String, actorRole: String) =
        runTransferOp { multiBranchRepo.rejectTransfer(transferId, reason, actorName, actorRole) }

    fun cancelTransfer(transferId: Long, reason: String, actorName: String, actorRole: String) =
        runTransferOp { multiBranchRepo.cancelTransfer(transferId, reason, actorName, actorRole) }

    fun dispatchTransfer(transferId: Long, actorName: String, actorRole: String) =
        runTransferOp { multiBranchRepo.dispatchTransfer(transferId, actorName, actorRole) }

    fun receiveTransfer(
        transferId: Long,
        receipts: List<TransferReceiveInput>,
        actorName: String,
        actorRole: String
    ) = runTransferOp { multiBranchRepo.receiveTransfer(transferId, receipts, actorName, actorRole) }

    private fun runTransferOp(block: suspend () -> Stage7Result<StockTransferEntity>) {
        viewModelScope.launch {
            when (val res = block()) {
                is Stage7Result.Success -> {
                    _message.tryEmit("Transfer ${res.data.transferNumber} → ${res.data.status}")
                    refreshCrossBranchStock()
                    refreshDashboard()
                }
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun refreshDeviceBackups() {
        _deviceBackupFiles.value = cloudSyncRepo.listDeviceBackups()
    }

    fun exportBackupToUri(uri: Uri) {
        viewModelScope.launch {
            _isSyncing.value = true
            cloudSyncRepo.exportLatestBackupToUri(uri)
                .onSuccess { res ->
                    refreshDeviceBackups()
                    _message.tryEmit("Backup saved successfully (${res.totalRecords} records).")
                }
                .onFailure { err ->
                    _message.tryEmit("Backup save failed: ${err.message}")
                }
            _isSyncing.value = false
        }
    }

    fun importBackupFromUri(uri: Uri) {
        viewModelScope.launch {
            _isSyncing.value = true
            cloudSyncRepo.importBackupWithSummaryFromUri(uri)
                .onSuccess { res ->
                    refreshDeviceBackups()
                    refreshDashboard()
                    _message.tryEmit(res.summary)
                }
                .onFailure { err ->
                    _message.tryEmit("Backup restore failed: ${err.message}")
                }
            _isSyncing.value = false
        }
    }

    fun saveLocalDriveBackupNow(manager: com.example.utils.LocalDriveAutoBackupManager) {
        viewModelScope.launch {
            _isSyncing.value = true
            manager.backupNow(force = true)
                .onSuccess { st ->
                    _message.tryEmit("Saved .json + .csv backup (${st.totalRecords} records) to ${st.folderLabel}.")
                }
                .onFailure { err ->
                    _message.tryEmit("Auto-backup save failed: ${err.message}")
                }
            _isSyncing.value = false
        }
    }

    fun exportBackupToGoogleDrive(context: android.content.Context) {
        viewModelScope.launch {
            _isSyncing.value = true
            cloudSyncRepo.createLatestBackupFile()
                .onSuccess { file ->
                    cloudSyncRepo.exportToGoogleDrive(context, file)
                    _message.tryEmit("Opening Google Drive to save backup...")
                }
                .onFailure { err ->
                    _message.tryEmit("Drive backup export failed: ${err.message}")
                }
            _isSyncing.value = false
        }
    }

    fun syncNow() {
        viewModelScope.launch {
            refreshCloudAuthState()
            _isSyncing.value = true
            if (_cloudUid.value.isNullOrBlank()) {
                // Offline / signed out: ALWAYS save a complete backup directly on this device!
                cloudSyncRepo.saveBackupToDevice(updateCheckpoint = true)
                    .onSuccess { res ->
                        refreshDeviceBackups()
                        _message.tryEmit("Saved ${res.totalRecords} records on this device (${res.fileName}). Sign in with Google anytime to also sync to your email.")
                    }
                    .onFailure { err ->
                        _message.tryEmit("Device backup failed: ${err.message}")
                    }
                _isSyncing.value = false
                return@launch
            }
            val result: Result<SyncCycleReport> = cloudSyncRepo.syncNow()
            _isSyncing.value = false
            result.onSuccess { rep ->
                refreshDeviceBackups()
                val note = buildString {
                    if (rep.savedToEmail.isNotBlank()) {
                        append("Synced ${rep.savedRecordCount} records to ${rep.savedToEmail}")
                    } else {
                        append("Sync complete: ${rep.pushedCount} pushed, ${rep.pulledCount} pulled")
                    }
                    if (rep.savedToDevice) append(" & saved on this device")
                    if (rep.conflictsDetected > 0) append(", ${rep.conflictsDetected} conflict(s) need review")
                    if (rep.failedCount > 0) append(", ${rep.failedCount} failed")
                }
                _message.tryEmit(note)
                refreshDashboard()
            }.onFailure { err ->
                // Fall back to saving safely on this device if cloud is unreachable
                cloudSyncRepo.saveBackupToDevice(updateCheckpoint = true)
                    .onSuccess { res ->
                        refreshDeviceBackups()
                        val reason = err.message?.takeIf { it.isNotBlank() } ?: "Offline or unavailable"
                        _message.tryEmit("Cloud unavailable ($reason) — saved ${res.totalRecords} records safely on this device instead.")
                    }
                    .onFailure {
                        val reason = err.message?.takeIf { it.isNotBlank() } ?: "Unable to sync right now. Please try again."
                        _message.tryEmit(reason)
                    }
            }
        }
    }

    fun retryFailedAndSync() {
        viewModelScope.launch {
            val reset = multiBranchRepo.retryFailedSyncRecords()
            if (reset > 0) {
                _message.tryEmit("Queued $reset failed item(s) for retry.")
            }
            CloudSyncWorker.triggerImmediate(context)
            syncNow()
        }
    }

    fun resolveConflict(
        conflictId: Long,
        resolution: String,
        note: String,
        actorName: String,
        actorRole: String
    ) {
        viewModelScope.launch {
            when (val res = cloudSyncRepo.resolveConflict(conflictId, resolution, note, actorName, actorRole)) {
                is Stage7Result.Success -> _message.tryEmit("Conflict resolved ($resolution).")
                is Stage7Result.Error -> _message.tryEmit(res.message)
            }
        }
    }

    fun exportTransferPdf(transfer: StockTransferEntity, items: List<StockTransferItemEntity>, onFile: (File) -> Unit) {
        viewModelScope.launch {
            runCatching {
                val org = organizations.value.firstOrNull()
                val file = StockTransferPdfGenerator.generatePdf(context, org, transfer, items)
                onFile(file)
                _message.tryEmit("Generated PDF: ${file.name}")
            }.onFailure {
                if (it is CancellationException) throw it
                _message.tryEmit("PDF export failed: ${it.message}")
            }
        }
    }

    fun exportBranchComparison(format: String, onFile: (File) -> Unit) {
        val bundle = _dashboardBundle.value ?: return
        viewModelScope.launch {
            runCatching {
                val spec = BranchAnalyticsAggregator.buildBranchComparisonExportSpec(
                    rows = bundle.branchRows,
                    dateRangeLabel = bundle.dateRange.label
                )
                val settings = withContext(Dispatchers.IO) { stage5Repo.loadSnapshot().settings }
                val file = when (format.uppercase()) {
                    "CSV" -> Stage5ExportManager.exportCsv(context, spec)
                    "XLSX" -> Stage5ExportManager.exportXlsx(context, spec)
                    else -> Stage5ExportManager.exportPdf(context, spec, settings)
                }
                onFile(file)
                _message.tryEmit("Exported ${format.uppercase()} report: ${file.name}")
            }.onFailure {
                if (it is CancellationException) throw it
                _message.tryEmit("Export failed: ${it.message}")
            }
        }
    }

    class Factory(
        private val context: Context,
        private val multiBranchRepo: MultiBranchRepository,
        private val cloudSyncRepo: CloudSyncRepository,
        private val stage5Repo: Stage5Repository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return Stage7ViewModel(context.applicationContext, multiBranchRepo, cloudSyncRepo, stage5Repo) as T
        }
    }
}
