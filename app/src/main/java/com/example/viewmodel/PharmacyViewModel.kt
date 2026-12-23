package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.DailyMetricEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.RecentTransactionEntity
import com.example.data.local.StockAuditLogEntity
import com.example.data.repository.PharmacyRepository
import com.example.domain.AppLanguage
import com.example.domain.AppStrings
import com.example.domain.ExpiryBucket
import com.example.domain.PharmacyFormatters
import com.example.domain.StockStatus
import com.example.domain.localizedStringsFor
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class BatchExpiryItem(
    val medicineId: Long,
    val medicineName: String,
    val genericName: String,
    val manufacturer: String,
    val rackNumber: String,
    val scheduleType: String,
    val batch: MedicineBatchEntity,
    val daysRemaining: Int,
    val bucket: ExpiryBucket,
    val stockValuePurchase: Double,
    val stockValueMrp: Double
)

enum class InventoryFilterMode(val label: String) {
    ALL("All"),
    LOW_STOCK("Low Stock"),
    EXPIRING("Expiring Soon"),
    EXPIRED("Expired"),
    RX_ONLY("Rx / H / H1"),
    OUT_OF_STOCK("Out of Stock")
}

data class DashboardSummary(
    val todaySales: Double = 0.0,
    val todayPurchases: Double = 0.0,
    val todayGrossProfit: Double = 0.0,
    val todayBills: Int = 0,
    val totalMedicines: Int = 0,
    val totalActiveBatches: Int = 0,
    val totalUnitsInStock: Int = 0,
    val stockValuationPurchase: Double = 0.0,
    val stockValuationMrp: Double = 0.0,
    val lowStockCount: Int = 0,
    val outOfStockCount: Int = 0,
    val expiringSoonCount: Int = 0,
    val expiredBatchCount: Int = 0,
    val expiredStockValue: Double = 0.0,
    val customerCount: Int = 0,
    val customerDue: Double = 0.0,
    val supplierDue: Double = 0.0
)

data class PharmacyUiState(
    val isLoading: Boolean = true,
    val settings: PharmacySettingsEntity = PharmacySettingsEntity(),
    val language: AppLanguage = AppLanguage.ENGLISH,
    val strings: AppStrings = localizedStringsFor(AppLanguage.ENGLISH),
    val allMedicines: List<MedicineWithBatches> = emptyList(),
    val filteredMedicines: List<MedicineWithBatches> = emptyList(),
    val allExpiryItems: List<BatchExpiryItem> = emptyList(),
    val auditLogs: List<StockAuditLogEntity> = emptyList(),
    val metrics: List<DailyMetricEntity> = emptyList(),
    val recentTransactions: List<RecentTransactionEntity> = emptyList(),
    val summary: DashboardSummary = DashboardSummary(),
    val categories: List<String> = emptyList(),
    val manufacturers: List<String> = emptyList(),
    val searchQuery: String = "",
    val selectedCategory: String = "All",
    val selectedManufacturer: String = "All",
    val filterMode: InventoryFilterMode = InventoryFilterMode.ALL,
    val selectedChartPeriod: String = "DAILY",
    val selectedExpiryBucket: ExpiryBucket? = null
)

class PharmacyViewModel(
    private val repository: PharmacyRepository
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    private val _selectedCategory = MutableStateFlow("All")
    private val _selectedManufacturer = MutableStateFlow("All")
    private val _filterMode = MutableStateFlow(InventoryFilterMode.ALL)
    private val _selectedChartPeriod = MutableStateFlow("DAILY")
    private val _selectedExpiryBucket = MutableStateFlow<ExpiryBucket?>(null)
    private val _isSeeded = MutableStateFlow(false)

    private val _snackbarMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val snackbarMessage: SharedFlow<String> = _snackbarMessage.asSharedFlow()

    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    init {
        viewModelScope.launch {
            try {
                repository.ensureSeeded()
            } catch (_: Throwable) {
            } finally {
                _isSeeded.value = true
            }
        }
    }

    private data class FilterState(
        val query: String,
        val category: String,
        val manufacturer: String,
        val mode: InventoryFilterMode,
        val chartPeriod: String,
        val expiryBucket: ExpiryBucket?
    )

    private val textAndDropdownFilters = combine(
        _searchQuery,
        _selectedCategory,
        _selectedManufacturer
    ) { query, category, manufacturer ->
        Triple(query, category, manufacturer)
    }

    private val modeAndChartFilters = combine(
        _filterMode,
        _selectedChartPeriod,
        _selectedExpiryBucket
    ) { mode, chartPeriod, expiryBucket ->
        Triple(mode, chartPeriod, expiryBucket)
    }

    private val filterFlow = combine(
        textAndDropdownFilters,
        modeAndChartFilters
    ) { left, right ->
        FilterState(
            query = left.first,
            category = left.second,
            manufacturer = left.third,
            mode = right.first,
            chartPeriod = right.second,
            expiryBucket = right.third
        )
    }

    private data class DataSnapshot(
        val medicines: List<MedicineWithBatches>,
        val logs: List<StockAuditLogEntity>,
        val metrics: List<DailyMetricEntity>,
        val txns: List<RecentTransactionEntity>
    )

    private val dataSnapshotFlow = combine(
        repository.medicinesWithBatches,
        repository.recentAuditLogs,
        repository.allMetrics,
        repository.recentTransactions
    ) { medicines, logs, metrics, txns ->
        DataSnapshot(medicines, logs, metrics, txns)
    }

    val uiState: StateFlow<PharmacyUiState> = combine(
        dataSnapshotFlow,
        repository.settings,
        filterFlow,
        _isSeeded
    ) { snapshot, rawSettings, filter, seeded ->
        val medicines = snapshot.medicines
        val logs = snapshot.logs
        val metrics = snapshot.metrics
        val txns = snapshot.txns
        val settings = rawSettings ?: PharmacySettingsEntity()

        val lang = AppLanguage.fromCode(settings.languageCode)
        val strings = localizedStringsFor(lang)
        val nearDays = settings.nearExpiryAlertDays

        val expiryItems = medicines.flatMap { mwb ->
            mwb.activeBatches
                .filter { it.availableStock > 0 }
                .map { batch ->
                    val days = PharmacyFormatters.daysUntil(batch.expiryDateMillis)
                    BatchExpiryItem(
                        medicineId = mwb.medicine.id,
                        medicineName = mwb.medicine.name,
                        genericName = mwb.medicine.genericName,
                        manufacturer = mwb.medicine.manufacturer,
                        rackNumber = mwb.medicine.rackNumber,
                        scheduleType = mwb.medicine.scheduleType,
                        batch = batch,
                        daysRemaining = days,
                        bucket = PharmacyFormatters.expiryBucketFor(batch.expiryDateMillis),
                        stockValuePurchase = batch.availableStock * batch.purchasePrice,
                        stockValueMrp = batch.availableStock * batch.mrp
                    )
                }
        }.sortedBy { it.daysRemaining }

        val todayMetric = metrics.filter { it.periodType == "DAILY" }.maxByOrNull { it.sortOrder }
        val expiredItems = expiryItems.filter { it.daysRemaining < 0 }
        val expiringSoonItems = expiryItems.filter { it.daysRemaining in 0..nearDays }

        val lowStockCount = medicines.count { mwb ->
            val stock = mwb.sellableStock
            stock in 1..mwb.medicine.minStockLevel
        }
        val outOfStockCount = medicines.count { it.sellableStock == 0 }

        val summary = DashboardSummary(
            todaySales = todayMetric?.salesAmount ?: 0.0,
            todayPurchases = todayMetric?.purchaseAmount ?: 0.0,
            todayGrossProfit = todayMetric?.grossProfitEstimate ?: 0.0,
            todayBills = todayMetric?.billCount ?: 0,
            totalMedicines = medicines.size,
            totalActiveBatches = medicines.sumOf { it.activeBatches.size },
            totalUnitsInStock = medicines.sumOf { it.sellableStock },
            stockValuationPurchase = medicines.sumOf { it.stockValuePurchase },
            stockValuationMrp = medicines.sumOf { it.stockValueMrp },
            lowStockCount = lowStockCount,
            outOfStockCount = outOfStockCount,
            expiringSoonCount = expiringSoonItems.size,
            expiredBatchCount = expiredItems.size,
            expiredStockValue = expiredItems.sumOf { it.stockValuePurchase },
            customerCount = settings.customerCount,
            customerDue = settings.customerOutstandingDue,
            supplierDue = settings.supplierOutstandingDue
        )

        val filtered = medicines.filter { mwb ->
            val m = mwb.medicine
            val q = filter.query.trim()
            val matchesQuery = q.isEmpty() ||
                m.name.contains(q, ignoreCase = true) ||
                m.genericName.contains(q, ignoreCase = true) ||
                m.brandName.contains(q, ignoreCase = true) ||
                m.manufacturer.contains(q, ignoreCase = true) ||
                m.barcode.contains(q, ignoreCase = true) ||
                m.hsnCode.contains(q, ignoreCase = true) ||
                mwb.activeBatches.any { it.batchNumber.contains(q, ignoreCase = true) }

            val matchesCategory = filter.category == "All" || m.category.equals(filter.category, ignoreCase = true)
            val matchesMfg = filter.manufacturer == "All" || m.manufacturer.equals(filter.manufacturer, ignoreCase = true)
            val matchesMode = when (filter.mode) {
                InventoryFilterMode.ALL -> true
                InventoryFilterMode.LOW_STOCK -> mwb.sellableStock in 1..m.minStockLevel
                InventoryFilterMode.OUT_OF_STOCK -> mwb.sellableStock == 0
                InventoryFilterMode.EXPIRED -> mwb.hasExpiredStock
                InventoryFilterMode.EXPIRING -> mwb.activeBatches.any {
                    it.availableStock > 0 && PharmacyFormatters.daysUntil(it.expiryDateMillis) in 0..nearDays
                }
                InventoryFilterMode.RX_ONLY -> m.prescriptionRequired || m.scheduleType != "OTC"
            }
            matchesQuery && matchesCategory && matchesMfg && matchesMode
        }

        val categories = listOf("All") + medicines.map { it.medicine.category }.distinct().sorted()
        val manufacturers = listOf("All") + medicines.map { it.medicine.manufacturer }.distinct().sorted()

        PharmacyUiState(
            isLoading = !seeded && medicines.isEmpty(),
            settings = settings,
            language = lang,
            strings = strings,
            allMedicines = medicines,
            filteredMedicines = filtered,
            allExpiryItems = expiryItems,
            auditLogs = logs,
            metrics = metrics,
            recentTransactions = txns,
            summary = summary,
            categories = categories,
            manufacturers = manufacturers,
            searchQuery = filter.query,
            selectedCategory = filter.category,
            selectedManufacturer = filter.manufacturer,
            filterMode = filter.mode,
            selectedChartPeriod = filter.chartPeriod,
            selectedExpiryBucket = filter.expiryBucket
        )
    }.catch {
        emit(PharmacyUiState(isLoading = false))
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = PharmacyUiState()
    )

    private fun PharmacyRepository.auditLogsOrFallback() = this.recentAuditLogs

    private val medicineDetailFlows = mutableMapOf<Long, StateFlow<MedicineWithBatches?>>()
    private val medicineAuditFlows = mutableMapOf<Long, StateFlow<List<StockAuditLogEntity>>>()

    fun observeMedicine(medicineId: Long): StateFlow<MedicineWithBatches?> =
        medicineDetailFlows.getOrPut(medicineId) {
            repository.observeMedicineDetail(medicineId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
        }

    fun observeMedicineAudit(medicineId: Long): StateFlow<List<StockAuditLogEntity>> =
        medicineAuditFlows.getOrPut(medicineId) {
            repository.observeAuditForMedicine(medicineId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        }

    fun stockStatusFor(mwb: MedicineWithBatches): StockStatus {
        val sellable = mwb.sellableStock
        return when {
            sellable <= 0 -> StockStatus.OUT_OF_STOCK
            sellable <= mwb.medicine.minStockLevel -> StockStatus.LOW_STOCK
            else -> StockStatus.IN_STOCK
        }
    }

    fun onSearchQueryChange(query: String) {
        _searchQuery.value = query
    }

    fun onCategorySelect(category: String) {
        _selectedCategory.value = category
    }

    fun onManufacturerSelect(manufacturer: String) {
        _selectedManufacturer.value = manufacturer
    }

    fun onFilterModeSelect(mode: InventoryFilterMode) {
        _filterMode.value = mode
    }

    fun clearAllFilters() {
        _searchQuery.value = ""
        _selectedCategory.value = "All"
        _selectedManufacturer.value = "All"
        _filterMode.value = InventoryFilterMode.ALL
    }

    fun onChartPeriodSelect(period: String) {
        _selectedChartPeriod.value = period
    }

    fun onExpiryBucketSelect(bucket: ExpiryBucket?) {
        _selectedExpiryBucket.value = bucket
    }

    fun saveMedicine(medicine: MedicineEntity, initialBatch: MedicineBatchEntity?) {
        viewModelScope.launch {
            try {
                repository.saveMedicine(medicine, initialBatch)
                val msg = if (medicine.id == 0L) "Added ${medicine.name}" else "Updated ${medicine.name}"
                _snackbarMessage.emit(msg)
            } catch (e: Exception) {
                _snackbarMessage.emit("Error saving medicine: ${e.message}")
            }
        }
    }

    fun deleteMedicine(mwb: MedicineWithBatches) {
        viewModelScope.launch {
            try {
                repository.deleteMedicine(mwb.medicine, mwb.totalPhysicalStock)
                _snackbarMessage.emit("Removed ${mwb.medicine.name}")
            } catch (e: Exception) {
                _snackbarMessage.emit("Error deleting medicine: ${e.message}")
            }
        }
    }

    fun saveBatch(medicineName: String, batch: MedicineBatchEntity) {
        viewModelScope.launch {
            try {
                repository.saveBatch(medicineName, batch)
                val msg = if (batch.id == 0L) "Batch ${batch.batchNumber} added" else "Batch ${batch.batchNumber} updated"
                _snackbarMessage.emit(msg)
            } catch (e: Exception) {
                _snackbarMessage.emit("Error saving batch: ${e.message}")
            }
        }
    }

    fun adjustStock(
        medicineName: String,
        batch: MedicineBatchEntity,
        newQty: Int,
        actionType: String,
        reason: String,
        markDisposedOrReturned: Boolean = false
    ) {
        viewModelScope.launch {
            try {
                repository.adjustBatchStock(
                    medicineName = medicineName,
                    batch = batch,
                    newQty = newQty,
                    actionType = actionType,
                    reason = reason,
                    markDisposedOrReturned = markDisposedOrReturned
                )
                val label = when (actionType) {
                    "EXPIRED_DISPOSAL" -> "Disposal recorded for ${batch.batchNumber}"
                    "SUPPLIER_RETURN" -> "Supplier return recorded for ${batch.batchNumber}"
                    else -> "Stock updated to ${newQty.coerceAtLeast(0)} units"
                }
                _snackbarMessage.emit(label)
            } catch (e: Exception) {
                _snackbarMessage.emit("Error updating stock: ${e.message}")
            }
        }
    }

    fun deleteBatch(medicineName: String, batch: MedicineBatchEntity) {
        viewModelScope.launch {
            try {
                repository.deleteBatch(medicineName, batch)
                _snackbarMessage.emit("Batch ${batch.batchNumber} removed")
            } catch (e: Exception) {
                _snackbarMessage.emit("Error deleting batch: ${e.message}")
            }
        }
    }

    fun saveSettings(settings: PharmacySettingsEntity, toast: String = "Settings saved") {
        viewModelScope.launch {
            repository.updateSettings(settings)
            _snackbarMessage.emit(toast)
        }
    }

    fun updateLanguage(language: AppLanguage) {
        val current = uiState.value.settings
        saveSettings(current.copy(languageCode = language.code), "Language changed to ${language.nativeName}")
    }

    fun updateThemeMode(themeMode: String) {
        val current = uiState.value.settings
        saveSettings(current.copy(themeMode = themeMode), "Theme updated")
    }

    fun buildInventoryCsv(): String = repository.generateInventoryCsv(uiState.value.allMedicines)

    class Factory(private val repository: PharmacyRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PharmacyViewModel(repository) as T
        }
    }
}
