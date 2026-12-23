package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BillingAuthManager
import com.example.data.local.ExpiryDisposalEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.NotificationEventEntity
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchaseOrderEntity
import com.example.data.local.PurchaseOrderFull
import com.example.data.local.PurchasePaymentEntity
import com.example.data.local.PurchaseReturnEntity
import com.example.data.local.PurchaseReturnFull
import com.example.data.local.ReorderSuggestionEntity
import com.example.data.local.StockAdjustmentEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierLedgerEntity
import com.example.data.repository.PharmacyRepository
import com.example.data.repository.PoLineDraft
import com.example.data.repository.PurchaseRepository
import com.example.data.repository.PurchaseReturnLineReq
import com.example.data.repository.Stage3Result
import com.example.domain.ExpiryClassifier
import com.example.domain.PurchaseLineInput
import com.example.domain.RolePermissions
import com.example.domain.ValuationMethod
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar

data class Stage3UiState(
    val suppliers: List<SupplierEntity> = emptyList(),
    val activeSuppliers: List<SupplierEntity> = emptyList(),
    val totalPayablePaise: Long = 0L,
    val purchases: List<PurchaseInvoiceFull> = emptyList(),
    val payments: List<PurchasePaymentEntity> = emptyList(),
    val purchaseReturns: List<PurchaseReturnFull> = emptyList(),
    val purchaseOrders: List<PurchaseOrderFull> = emptyList(),
    val allBatches: List<MedicineBatchEntity> = emptyList(),
    val adjustments: List<StockAdjustmentEntity> = emptyList(),
    val disposals: List<ExpiryDisposalEntity> = emptyList(),
    val reorderSuggestions: List<ReorderSuggestionEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val notifications: List<NotificationEventEntity> = emptyList(),
    val valuationMethod: ValuationMethod = ValuationMethod.WEIGHTED_AVERAGE,
    val todayPurchasePaise: Long = 0L,
    val monthPurchasePaise: Long = 0L,
    val totalPurchasePaise: Long = 0L,
    val totalReturnPaise: Long = 0L,
    val pendingPoCount: Int = 0
)

private data class Stage3Core(
    val suppliers: List<SupplierEntity>,
    val payable: Long,
    val purchases: List<PurchaseInvoiceFull>,
    val payments: List<PurchasePaymentEntity>
)

private data class Stage3Ops(
    val returns: List<PurchaseReturnFull>,
    val pos: List<PurchaseOrderFull>,
    val batches: List<MedicineBatchEntity>,
    val adjustments: List<StockAdjustmentEntity>
)

private data class Stage3Meta(
    val disposals: List<ExpiryDisposalEntity>,
    val suggestions: List<ReorderSuggestionEntity>,
    val movements: List<StockMovementEntity>,
    val notifications: List<NotificationEventEntity>
)

sealed class Stage3Event {
    data class Toast(val message: String) : Stage3Event()
    data class PurchaseSaved(val purchase: PurchaseInvoiceFull) : Stage3Event()
    data class PaymentSaved(val payment: PurchasePaymentEntity) : Stage3Event()
    data class ReturnSaved(val returnFull: PurchaseReturnFull) : Stage3Event()
}

class PurchaseViewModel(
    private val purchaseRepository: PurchaseRepository,
    private val pharmacyRepository: PharmacyRepository,
    private val authManager: BillingAuthManager
) : ViewModel() {

    private val _events = MutableSharedFlow<Stage3Event>()
    val events: SharedFlow<Stage3Event> = _events.asSharedFlow()

    private val _valuationMethod = MutableStateFlow(ValuationMethod.WEIGHTED_AVERAGE)

    init {
        viewModelScope.launch {
            purchaseRepository.ensureSeeded()
        }
    }

    private val coreFlow = combine(
        purchaseRepository.allSuppliers,
        purchaseRepository.totalPayablePaise,
        purchaseRepository.allPurchases,
        purchaseRepository.allPayments
    ) { s, p, pur, pay -> Stage3Core(s, p, pur, pay) }

    private val opsFlow = combine(
        purchaseRepository.allPurchaseReturns,
        purchaseRepository.allPurchaseOrders,
        purchaseRepository.allBatches,
        purchaseRepository.allAdjustments
    ) { r, po, b, adj -> Stage3Ops(r, po, b, adj) }

    private val metaFlow = combine(
        purchaseRepository.allDisposals,
        purchaseRepository.reorderSuggestions,
        purchaseRepository.stockMovements,
        purchaseRepository.recentNotifications
    ) { d, sug, mv, n -> Stage3Meta(d, sug, mv, n) }

    val uiState: StateFlow<Stage3UiState> = combine(
        coreFlow,
        opsFlow,
        metaFlow,
        _valuationMethod
    ) { core, ops, meta, method ->
        val startToday = ExpiryClassifier.startOfToday()
        val startMonth = Calendar.getInstance().apply {
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        Stage3UiState(
            suppliers = core.suppliers,
            activeSuppliers = core.suppliers.filter { it.isActive },
            totalPayablePaise = core.payable,
            purchases = core.purchases,
            payments = core.payments,
            purchaseReturns = ops.returns,
            purchaseOrders = ops.pos,
            allBatches = ops.batches,
            adjustments = ops.adjustments,
            disposals = meta.disposals,
            reorderSuggestions = meta.suggestions,
            stockMovements = meta.movements,
            notifications = meta.notifications,
            valuationMethod = method,
            todayPurchasePaise = core.purchases.filter { it.invoice.purchaseDateMillis >= startToday }.sumOf { it.invoice.grandTotalPaise },
            monthPurchasePaise = core.purchases.filter { it.invoice.purchaseDateMillis >= startMonth }.sumOf { it.invoice.grandTotalPaise },
            totalPurchasePaise = core.purchases.sumOf { it.invoice.grandTotalPaise },
            totalReturnPaise = ops.returns.sumOf { it.purchaseReturn.totalReturnPaise },
            pendingPoCount = ops.pos.count { it.order.status in setOf("DRAFT", "APPROVED", "SENT", "PARTIAL_RECEIVED") }
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stage3UiState())

    // Cached per-ID StateFlows (prevents Compose recomposition flicker!)
    private val supplierFlows = mutableMapOf<Long, StateFlow<SupplierEntity?>>()
    private val supplierLedgerFlows = mutableMapOf<Long, StateFlow<List<SupplierLedgerEntity>>>()
    private val supplierPurchaseFlows = mutableMapOf<Long, StateFlow<List<PurchaseInvoiceFull>>>()
    private val supplierPaymentFlows = mutableMapOf<Long, StateFlow<List<PurchasePaymentEntity>>>()
    private val purchaseFlows = mutableMapOf<Long, StateFlow<PurchaseInvoiceFull?>>()
    private val purchaseReturnFlows = mutableMapOf<Long, StateFlow<List<PurchaseReturnFull>>>()

    fun observeSupplier(id: Long): StateFlow<SupplierEntity?> = supplierFlows.getOrPut(id) {
        purchaseRepository.observeSupplier(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun observeSupplierLedger(id: Long): StateFlow<List<SupplierLedgerEntity>> = supplierLedgerFlows.getOrPut(id) {
        purchaseRepository.observeSupplierLedger(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observePurchasesForSupplier(id: Long): StateFlow<List<PurchaseInvoiceFull>> = supplierPurchaseFlows.getOrPut(id) {
        purchaseRepository.observePurchasesForSupplier(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observePaymentsForSupplier(id: Long): StateFlow<List<PurchasePaymentEntity>> = supplierPaymentFlows.getOrPut(id) {
        purchaseRepository.observePaymentsForSupplier(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observePurchase(id: Long): StateFlow<PurchaseInvoiceFull?> = purchaseFlows.getOrPut(id) {
        purchaseRepository.observePurchase(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun observeReturnsForPurchase(id: Long): StateFlow<List<PurchaseReturnFull>> = purchaseReturnFlows.getOrPut(id) {
        purchaseRepository.observeReturnsForPurchase(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    private fun actorName(): String = RolePermissions.displayName(authManager.getCurrentRole())

    fun setValuationMethod(method: ValuationMethod) {
        _valuationMethod.value = method
    }

    fun saveSupplier(supplier: SupplierEntity) {
        if (!RolePermissions.canManageSuppliers(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (val r = purchaseRepository.saveSupplier(supplier)) {
                is Stage3Result.Success -> emitToast(if (supplier.id == 0L) "Supplier added!" else "Supplier updated!")
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun deleteOrDeactivateSupplier(supplier: SupplierEntity) {
        if (!RolePermissions.canManageSuppliers(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (val r = purchaseRepository.deleteOrDeactivateSupplier(supplier)) {
                is Stage3Result.Success -> emitToast(r.data)
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun reactivateSupplier(supplier: SupplierEntity) {
        viewModelScope.launch {
            purchaseRepository.reactivateSupplier(supplier)
            emitToast("Supplier reactivated.")
        }
    }

    fun savePurchase(
        supplierId: Long,
        supplierInvoiceNumber: String,
        purchaseDateMillis: Long,
        invoiceDateMillis: Long,
        lines: List<PurchaseLineInput>,
        paymentMode: String,
        amountPaidPaise: Long,
        notes: String,
        linkedPoId: Long? = null,
        allowPoOverReceive: Boolean = false
    ) {
        if (!RolePermissions.canManagePurchases(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (
                val r = purchaseRepository.savePurchaseInvoice(
                    supplierId, supplierInvoiceNumber, purchaseDateMillis, invoiceDateMillis,
                    lines, paymentMode, amountPaidPaise, notes, actorName(), linkedPoId, allowPoOverReceive
                )
            ) {
                is Stage3Result.Success -> {
                    _events.emit(Stage3Event.Toast("Purchase ${r.data.invoice.purchaseEntryNumber} saved & stock updated!"))
                    _events.emit(Stage3Event.PurchaseSaved(r.data))
                }
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun recordPayment(
        supplierId: Long,
        amountPaise: Long,
        paymentMode: String,
        referenceNumber: String,
        paymentDateMillis: Long,
        notes: String,
        allocations: Map<Long, Long>
    ) {
        if (!RolePermissions.canManagePayments(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (
                val r = purchaseRepository.recordSupplierPayment(
                    supplierId, amountPaise, paymentMode, referenceNumber, paymentDateMillis, notes, actorName(), allocations
                )
            ) {
                is Stage3Result.Success -> {
                    _events.emit(Stage3Event.Toast("Payment ${r.data.paymentNumber} recorded!"))
                    _events.emit(Stage3Event.PaymentSaved(r.data))
                }
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun createPurchaseReturn(
        purchaseId: Long,
        requests: List<PurchaseReturnLineReq>,
        overallReason: String,
        supplierCreditNoteRef: String,
        refundStatus: String,
        notes: String
    ) {
        if (!RolePermissions.canReturnPurchase(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (
                val r = purchaseRepository.createPurchaseReturn(
                    purchaseId, requests, overallReason, supplierCreditNoteRef, refundStatus, notes, actorName()
                )
            ) {
                is Stage3Result.Success -> {
                    _events.emit(Stage3Event.Toast("Debit Note ${r.data.purchaseReturn.debitNoteNumber} issued."))
                    _events.emit(Stage3Event.ReturnSaved(r.data))
                }
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun updatePurchaseReturnStatus(ret: PurchaseReturnEntity, creditNoteRef: String, status: String) {
        viewModelScope.launch {
            purchaseRepository.updatePurchaseReturnStatus(ret, creditNoteRef, status)
            emitToast("Return status updated to $status.")
        }
    }

    fun createPo(supplierId: Long, expectedDeliveryMillis: Long, lines: List<PoLineDraft>, notes: String) {
        if (!RolePermissions.canManagePurchases(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            when (val r = purchaseRepository.createPurchaseOrder(supplierId, expectedDeliveryMillis, lines, notes, actorName())) {
                is Stage3Result.Success -> emitToast("Draft PO ${r.data.order.poNumber} created.")
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun updatePoStatus(po: PurchaseOrderEntity, newStatus: String, cancelReason: String? = null) {
        if (newStatus == "APPROVED" && !RolePermissions.canApprovePo(authManager.getCurrentRole())) {
            emitToast("Access denied: PO approval requires Owner or Inventory Manager role.")
            return
        }
        viewModelScope.launch {
            purchaseRepository.updatePoStatus(po, newStatus, actorName(), cancelReason)
            emitToast("${po.poNumber} marked as $newStatus.")
        }
    }

    fun recordStockAdjustment(
        batchId: Long,
        medicineName: String,
        adjustmentType: String,
        adjustedQty: Int,
        reason: String,
        notes: String = "",
        newBatchStatus: String? = null
    ) {
        if (!RolePermissions.canAdjustStock(authManager.getCurrentRole())) {
            emitToast("Access denied: Cashiers cannot adjust stock.")
            return
        }
        viewModelScope.launch {
            when (
                val r = purchaseRepository.recordStockAdjustment(
                    batchId, medicineName, adjustmentType, adjustedQty, reason, actorName(), notes, newBatchStatus
                )
            ) {
                is Stage3Result.Success -> emitToast("Stock adjusted & movement logged.")
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun updateBatchStatus(batchId: Long, medicineName: String, newStatus: String, reason: String) {
        if (!RolePermissions.canManageExpiry(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Pharmacist, Manager, or Owner role.")
            return
        }
        viewModelScope.launch {
            when (val r = purchaseRepository.updateBatchStatus(batchId, medicineName, newStatus, reason, actorName())) {
                is Stage3Result.Success -> emitToast("Batch marked as $newStatus.")
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun recordExpiryDisposal(batchId: Long, medicineName: String, disposition: String, reason: String) {
        if (!RolePermissions.canManageExpiry(authManager.getCurrentRole())) {
            emitToast("Access denied: requires Pharmacist, Manager, or Owner role.")
            return
        }
        viewModelScope.launch {
            when (val r = purchaseRepository.recordExpiryDisposal(batchId, medicineName, disposition, reason, actorName())) {
                is Stage3Result.Success -> emitToast("Expiry action recorded: $disposition.")
                is Stage3Result.Error -> emitToast(r.message)
            }
        }
    }

    fun refreshReorderSuggestions(medicines: List<MedicineWithBatches>) {
        viewModelScope.launch {
            purchaseRepository.refreshReorderSuggestions(medicines)
            emitToast("Reorder suggestions refreshed.")
        }
    }

    fun dismissSuggestion(medicineId: Long) {
        viewModelScope.launch {
            purchaseRepository.dismissSuggestion(medicineId)
        }
    }

    fun alertSettings(): Triple<Boolean, Boolean, Boolean> = Triple(
        authManager.isExpiryAlertEnabled(),
        authManager.isLowStockAlertEnabled(),
        authManager.isPaymentAlertEnabled()
    )

    fun saveAlertSettings(expiry: Boolean, lowStock: Boolean, payment: Boolean) {
        authManager.setAlertsEnabled(expiry || lowStock || payment)
        authManager.setExpiryAlertEnabled(expiry)
        authManager.setLowStockAlertEnabled(lowStock)
        authManager.setPaymentAlertEnabled(payment)
    }

    private fun emitToast(msg: String) {
        viewModelScope.launch { _events.emit(Stage3Event.Toast(msg)) }
    }

    class Factory(
        private val purchaseRepository: PurchaseRepository,
        private val pharmacyRepository: PharmacyRepository,
        private val authManager: BillingAuthManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PurchaseViewModel(purchaseRepository, pharmacyRepository, authManager) as T
        }
    }
}
