package com.example.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.MediCareApplication
import com.example.data.local.*
import com.example.domain.*
import com.example.utils.Stage5ExportManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Stage5UiState(
    val isLoading: Boolean = true,
    val isExporting: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null,
    val lastExportedFile: File? = null,
    val lastExportedFormat: String? = null,
    val selectedPreset: ReportDatePreset = ReportDatePreset.THIS_MONTH,
    val customStartMillis: Long? = null,
    val customEndMillis: Long? = null,
    val valuationMethod: ValuationMethod = ValuationMethod.WEIGHTED_AVERAGE,
    val selectedSalesReport: SalesReportType = SalesReportType.DAILY_SALES,
    val salesSearchQuery: String = "",
    val salesReportResult: SalesReportResult? = null,
    val gstRateFilter: String? = null,
    val privacySafeExports: Boolean = false,
    val bundle: BiDashboardBundle? = null,
    val snapshot: AnalyticsDataSnapshot? = null,
    val preferences: ReportingFilterPreferencesEntity = ReportingFilterPreferencesEntity(),
    val activeInsights: List<BusinessInsightEntity> = emptyList(),
    val activeAlerts: List<BusinessAlertEntity> = emptyList(),
    val unreadAlertCount: Int = 0,
    val scheduledReports: List<ScheduledReportEntity> = emptyList(),
    val reportHistory: List<ReportGenerationHistoryEntity> = emptyList(),
    val stores: List<StoreReportConfigurationEntity> = emptyList(),
    val exportFolderPath: String = Stage5ExportManager.DEFAULT_DOWNLOAD_FOLDER,
    val hasCustomExportFolder: Boolean = false
)

class Stage5ViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as MediCareApplication
    private val repo = app.stage5Repository
    private val auth = app.authManager

    private val _uiState = MutableStateFlow(Stage5UiState())
    val uiState: StateFlow<Stage5UiState> = _uiState.asStateFlow()

    init {
        // Observe persisted Stage 5 metadata
        viewModelScope.launch {
            repo.ensureDefaultsSeeded()
            val prefs = repo.getPreferencesOnce()
            val initialPreset = ReportDatePreset.fromName(prefs.defaultDateRangePreset)
            val initialMethod = ValuationMethod.entries.firstOrNull { it.name == prefs.defaultValuationMethod }
                ?: ValuationMethod.WEIGHTED_AVERAGE
            _uiState.update {
                it.copy(
                    preferences = prefs,
                    selectedPreset = initialPreset,
                    valuationMethod = initialMethod,
                    privacySafeExports = prefs.privacySafeExports,
                    exportFolderPath = Stage5ExportManager.getDisplayFolderPath(app),
                    hasCustomExportFolder = Stage5ExportManager.hasCustomFolder(app)
                )
            }
            refreshAnalytics()
        }

        // Reactive live refresh whenever ANY Stage 1-4 transactional table changes
        viewModelScope.launch {
            repo.dataChangeToken.drop(1).collectLatest {
                refreshAnalytics()
            }
        }

        viewModelScope.launch {
            repo.activeInsightsFlow.collect { list ->
                _uiState.update { it.copy(activeInsights = list) }
            }
        }
        viewModelScope.launch {
            repo.activeAlertsFlow.collect { list ->
                _uiState.update { it.copy(activeAlerts = list) }
            }
        }
        viewModelScope.launch {
            repo.unreadAlertCountFlow.collect { c ->
                _uiState.update { it.copy(unreadAlertCount = c) }
            }
        }
        viewModelScope.launch {
            repo.scheduledReportsFlow.collect { list ->
                _uiState.update { it.copy(scheduledReports = list) }
            }
        }
        viewModelScope.launch {
            repo.reportHistoryFlow.collect { list ->
                _uiState.update { it.copy(reportHistory = list) }
            }
        }
        viewModelScope.launch {
            repo.storesFlow.collect { list ->
                _uiState.update { it.copy(stores = list) }
            }
        }
    }

    fun clearMessages() {
        _uiState.update { it.copy(statusMessage = null, errorMessage = null) }
    }

    fun clearExportedFile() {
        _uiState.update { it.copy(lastExportedFile = null, lastExportedFormat = null) }
    }

    fun selectDatePreset(preset: ReportDatePreset) {
        _uiState.update { it.copy(selectedPreset = preset) }
        viewModelScope.launch {
            val prefs = _uiState.value.preferences.copy(defaultDateRangePreset = preset.name)
            repo.savePreferences(prefs)
            _uiState.update { it.copy(preferences = prefs) }
            refreshAnalytics()
        }
    }

    fun setCustomDateRange(startMillis: Long, endMillis: Long) {
        _uiState.update {
            it.copy(
                selectedPreset = ReportDatePreset.CUSTOM,
                customStartMillis = startMillis,
                customEndMillis = endMillis
            )
        }
        refreshAnalytics()
    }

    fun setValuationMethod(method: ValuationMethod) {
        _uiState.update { it.copy(valuationMethod = method) }
        viewModelScope.launch {
            val prefs = _uiState.value.preferences.copy(defaultValuationMethod = method.name)
            repo.savePreferences(prefs)
            _uiState.update { it.copy(preferences = prefs) }
            refreshAnalytics()
        }
    }

    fun setGstRateFilter(rate: String?) {
        _uiState.update { it.copy(gstRateFilter = rate) }
        refreshAnalytics()
    }

    fun togglePrivacySafeExports(enabled: Boolean) {
        _uiState.update { it.copy(privacySafeExports = enabled) }
        viewModelScope.launch {
            val prefs = _uiState.value.preferences.copy(privacySafeExports = enabled)
            repo.savePreferences(prefs)
            _uiState.update { it.copy(preferences = prefs) }
        }
    }

    fun selectSalesReport(type: SalesReportType) {
        _uiState.update { it.copy(selectedSalesReport = type) }
        rebuildSalesReportOnly()
    }

    fun updateSalesSearch(query: String) {
        _uiState.update { it.copy(salesSearchQuery = query) }
        rebuildSalesReportOnly()
    }

    private fun rebuildSalesReportOnly() {
        val state = _uiState.value
        val snap = state.snapshot ?: return
        val range = ReportDateRangeCalculator.resolve(state.selectedPreset, state.customStartMillis, state.customEndMillis)
        viewModelScope.launch {
            val res = withContext(Dispatchers.Default) {
                Stage5AnalyticsEngine.buildSalesReport(state.selectedSalesReport, snap, range, state.salesSearchQuery)
            }
            _uiState.update { it.copy(salesReportResult = res) }
        }
    }

    fun refreshAnalytics() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                val snap = repo.loadSnapshot()
                val st = _uiState.value
                val range = ReportDateRangeCalculator.resolve(st.selectedPreset, st.customStartMillis, st.customEndMillis)
                val computed = withContext(Dispatchers.Default) {
                    val bundle = Stage5AnalyticsEngine.computeBundle(
                        snapshot = snap,
                        dateRange = range,
                        valuationMethod = st.valuationMethod,
                        gstRateFilter = st.gstRateFilter
                    )
                    val salesRes = Stage5AnalyticsEngine.buildSalesReport(
                        type = st.selectedSalesReport,
                        snapshot = snap,
                        dateRange = range,
                        searchQuery = st.salesSearchQuery
                    )
                    bundle to salesRes
                }
                repo.persistInsightsAndAlerts(computed.first.generatedInsights, computed.first.generatedAlerts)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        snapshot = snap,
                        preferences = snap.preferences,
                        bundle = computed.first,
                        salesReportResult = computed.second,
                        errorMessage = null
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isLoading = false, errorMessage = err.message ?: "Failed to compute analytics.") }
            }
        }
    }

    fun setExportFolder(treeUri: Uri) {
        val display = Stage5ExportManager.saveCustomFolderUri(app, treeUri)
        _uiState.update {
            it.copy(
                exportFolderPath = display,
                hasCustomExportFolder = true,
                statusMessage = "Download folder set to: $display"
            )
        }
    }

    fun resetExportFolder() {
        Stage5ExportManager.clearCustomFolder(app)
        _uiState.update {
            it.copy(
                exportFolderPath = Stage5ExportManager.DEFAULT_DOWNLOAD_FOLDER,
                hasCustomExportFolder = false,
                statusMessage = "Download folder reset to ${Stage5ExportManager.DEFAULT_DOWNLOAD_FOLDER}"
            )
        }
    }

    fun exportTable(spec: ExportTableSpec, format: String, shareAfter: Boolean = false) {
        val snap = _uiState.value.snapshot ?: return
        val privacySafe = _uiState.value.privacySafeExports
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            runCatching {
                val file = when (format.uppercase()) {
                    "XLSX" -> Stage5ExportManager.exportXlsx(app, spec, privacySafe = privacySafe)
                    "CSV" -> Stage5ExportManager.exportCsv(app, spec, privacySafe = privacySafe)
                    else -> Stage5ExportManager.exportPdf(app, spec, snap.settings, privacySafe = privacySafe)
                }
                val saved = Stage5ExportManager.saveToUserFolder(
                    app,
                    file,
                    Stage5ExportManager.mimeTypeFor(format)
                )
                repo.recordReportHistory(
                    ReportGenerationHistoryEntity(
                        reportType = spec.reportType,
                        title = spec.title,
                        format = format.uppercase(),
                        dateRangeLabel = spec.dateRangeLabel,
                        filePath = file.absolutePath,
                        rowCount = spec.rows.size,
                        generatedBy = RolePermissions.displayName(auth.getCurrentRole()),
                        isScheduled = false,
                        storeId = _uiState.value.preferences.activeStoreId
                    )
                )
                file to saved
            }.onSuccess { (file, saved) ->
                val fallbackNote = if (saved.usedFallback) " (custom folder unavailable, used default)" else ""
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExportedFile = file,
                        lastExportedFormat = format.uppercase(),
                        statusMessage = "Saved to ${saved.displayPath}$fallbackNote"
                    )
                }
                if (shareAfter) {
                    Stage5ExportManager.shareFile(app, file, Stage5ExportManager.mimeTypeFor(format), spec.title)
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isExporting = false, errorMessage = err.message ?: "Export failed") }
            }
        }
    }

    fun exportChartPng(title: String, points: List<ChartPoint>, primaryLabel: String, secondaryLabel: String? = null) {
        val bundle = _uiState.value.bundle ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            runCatching {
                val file = Stage5ExportManager.exportChartPng(app, title, bundle.dateRange.label, points, primaryLabel, secondaryLabel)
                val saved = Stage5ExportManager.saveToUserFolder(app, file, "image/png")
                repo.recordReportHistory(
                    ReportGenerationHistoryEntity(
                        reportType = "CHART_PNG",
                        title = title,
                        format = "PNG",
                        dateRangeLabel = bundle.dateRange.label,
                        filePath = file.absolutePath,
                        rowCount = points.size,
                        generatedBy = RolePermissions.displayName(auth.getCurrentRole()),
                        isScheduled = false,
                        storeId = _uiState.value.preferences.activeStoreId
                    )
                )
                file to saved
            }.onSuccess { (file, saved) ->
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExportedFile = file,
                        lastExportedFormat = "PNG",
                        statusMessage = "Chart saved to ${saved.displayPath}"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isExporting = false, errorMessage = err.message ?: "Chart export failed") }
            }
        }
    }

    fun saveThresholdsAndOpeningCash(
        openingCashPaise: Long,
        salesDropPct: Int,
        expenseSpikePct: Int,
        marginDropPct: Int,
        highReceivablePaise: Long,
        overdueSupplierDays: Int,
        slowMovingDays: Int,
        expiredAlertValuePaise: Long,
        priceIncreasePct: Int
    ) {
        viewModelScope.launch {
            val updated = _uiState.value.preferences.copy(
                openingCashPaise = openingCashPaise.coerceAtLeast(0L),
                salesDropThresholdPct = salesDropPct.coerceIn(5, 90),
                expenseSpikeThresholdPct = expenseSpikePct.coerceIn(5, 200),
                marginDropThresholdPct = marginDropPct.coerceIn(1, 50),
                highReceivablePaise = highReceivablePaise.coerceAtLeast(0L),
                overdueSupplierDays = overdueSupplierDays.coerceIn(1, 365),
                slowMovingDays = slowMovingDays.coerceIn(7, 365),
                expiredAlertValuePaise = expiredAlertValuePaise.coerceAtLeast(0L),
                priceIncreaseThresholdPct = priceIncreasePct.coerceIn(1, 100)
            )
            repo.savePreferences(updated)
            _uiState.update { it.copy(preferences = updated, statusMessage = "Thresholds updated.") }
            refreshAnalytics()
        }
    }

    fun updateOpeningCash(openingCashPaise: Long) {
        viewModelScope.launch {
            val updated = _uiState.value.preferences.copy(openingCashPaise = openingCashPaise.coerceAtLeast(0L))
            repo.savePreferences(updated)
            _uiState.update { it.copy(preferences = updated, statusMessage = "Opening cash updated.") }
            refreshAnalytics()
        }
    }

    fun dismissInsight(id: Long) {
        viewModelScope.launch { repo.dismissInsight(id) }
    }

    fun markAlertRead(id: Long) {
        viewModelScope.launch { repo.markAlertRead(id) }
    }

    fun dismissAlert(id: Long) {
        viewModelScope.launch { repo.dismissAlert(id) }
    }

    fun saveScheduledReport(
        id: Long = 0L,
        reportType: String,
        title: String,
        frequency: String,
        hour: Int,
        minute: Int,
        format: String,
        notifyEnabled: Boolean,
        isActive: Boolean
    ) {
        viewModelScope.launch {
            repo.saveScheduledReport(
                ScheduledReportEntity(
                    id = id,
                    reportType = reportType,
                    title = title.ifBlank { reportType.replace('_', ' ') },
                    frequency = frequency,
                    preferredHour = hour,
                    preferredMinute = minute,
                    outputFormat = format,
                    notifyEnabled = notifyEnabled,
                    isActive = isActive,
                    createdBy = RolePermissions.displayName(auth.getCurrentRole())
                )
            )
            _uiState.update { it.copy(statusMessage = "Scheduled report saved.") }
        }
    }

    fun toggleScheduledReport(report: ScheduledReportEntity, active: Boolean) {
        viewModelScope.launch {
            repo.saveScheduledReport(report.copy(isActive = active))
        }
    }

    fun deleteScheduledReport(id: Long) {
        viewModelScope.launch { repo.deleteScheduledReport(id) }
    }

    fun runScheduledReportNow(report: ScheduledReportEntity) {
        val snap = _uiState.value.snapshot ?: return
        val bundle = _uiState.value.bundle ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true) }
            runCatching {
                val spec = repo.buildScheduledExportSpec(report.reportType, snap, bundle)
                val file = when (report.outputFormat.uppercase()) {
                    "XLSX" -> Stage5ExportManager.exportXlsx(app, spec, privacySafe = _uiState.value.privacySafeExports)
                    "CSV" -> Stage5ExportManager.exportCsv(app, spec, privacySafe = _uiState.value.privacySafeExports)
                    else -> Stage5ExportManager.exportPdf(app, spec, snap.settings, privacySafe = _uiState.value.privacySafeExports)
                }
                val saved = Stage5ExportManager.saveToUserFolder(
                    app,
                    file,
                    Stage5ExportManager.mimeTypeFor(report.outputFormat)
                )
                repo.recordReportHistory(
                    ReportGenerationHistoryEntity(
                        reportType = report.reportType,
                        title = report.title,
                        format = report.outputFormat.uppercase(),
                        dateRangeLabel = spec.dateRangeLabel,
                        filePath = file.absolutePath,
                        rowCount = spec.rows.size,
                        generatedBy = RolePermissions.displayName(auth.getCurrentRole()),
                        isScheduled = false,
                        storeId = _uiState.value.preferences.activeStoreId
                    )
                )
                repo.markScheduledReportExecuted(report, file.absolutePath)
                file to saved
            }.onSuccess { (file, saved) ->
                val fallbackNote = if (saved.usedFallback) " (custom folder unavailable, used default)" else ""
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        lastExportedFile = file,
                        lastExportedFormat = report.outputFormat.uppercase(),
                        statusMessage = "Saved to ${saved.displayPath}$fallbackNote"
                    )
                }
            }.onFailure { err ->
                _uiState.update { it.copy(isExporting = false, errorMessage = err.message ?: "Run failed") }
            }
        }
    }

    fun deleteHistoryEntry(id: Long) {
        viewModelScope.launch { repo.deleteReportHistory(id) }
    }

    fun saveStore(storeCode: String, storeName: String, city: String, stateName: String, gstin: String) {
        viewModelScope.launch {
            if (storeCode.isBlank() || storeName.isBlank()) {
                _uiState.update { it.copy(errorMessage = "Store code and name are required.") }
                return@launch
            }
            repo.saveStore(
                StoreReportConfigurationEntity(
                    storeCode = storeCode.trim().uppercase(),
                    storeName = storeName.trim(),
                    city = city.trim(),
                    stateName = stateName.trim().ifBlank { "Maharashtra" },
                    gstin = gstin.trim().uppercase(),
                    isPrimary = false,
                    isActive = true
                )
            )
            _uiState.update { it.copy(statusMessage = "Store configuration saved.") }
        }
    }

    fun selectActiveStore(storeId: Long) {
        viewModelScope.launch {
            val prefs = _uiState.value.preferences.copy(activeStoreId = storeId)
            repo.savePreferences(prefs)
            _uiState.update { it.copy(preferences = prefs, statusMessage = "Active store updated.") }
        }
    }

    fun deleteStore(id: Long) {
        viewModelScope.launch { repo.deleteStore(id) }
    }
}
