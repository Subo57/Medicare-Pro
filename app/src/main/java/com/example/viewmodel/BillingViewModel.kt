package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.BillingAuthManager
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.SalesInvoiceFull
import com.example.data.local.SalesReturnFull
import com.example.data.local.StockMovementEntity
import com.example.data.repository.BillingRepository
import com.example.data.repository.CheckoutResult
import com.example.data.repository.PaymentSplitInput
import com.example.data.repository.PharmacyRepository
import com.example.data.repository.ReturnLineRequest
import com.example.data.repository.ReturnResult
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.GstInvoiceCalculation
import com.example.domain.InvoiceTemplate
import com.example.domain.PaymentMode
import com.example.domain.PharmacyFormatters
import com.example.domain.PricingMode
import com.example.domain.RolePermissions
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.math.BigDecimal

data class BillingCartState(
    val items: List<CartLineInput> = emptyList(),
    val selectedCustomer: CustomerEntity? = null,
    val placeOfSupply: String = "Maharashtra",
    val pricingMode: PricingMode = PricingMode.INCLUSIVE,
    val invoiceDiscountPercent: BigDecimal = BigDecimal.ZERO,
    val invoiceTemplate: InvoiceTemplate = InvoiceTemplate.TAX_INVOICE_A4,
    val isCheckingOut: Boolean = false,
    val notes: String = ""
)

sealed class BillingEvent {
    data class Toast(val message: String) : BillingEvent()
    data class CheckoutSuccess(val invoiceFull: SalesInvoiceFull) : BillingEvent()
    data class ReturnSuccess(val creditNoteNumber: String, val refundPaise: Long) : BillingEvent()
    data class RequireBatchSelection(val medicineWithBatches: MedicineWithBatches) : BillingEvent()
}

data class BillingUiState(
    val cart: BillingCartState = BillingCartState(),
    val calculation: GstInvoiceCalculation = GstEngine.calculateInvoice(emptyList(), "Maharashtra", "Maharashtra", PricingMode.INCLUSIVE),
    val settings: PharmacySettingsEntity = PharmacySettingsEntity(),
    val medicines: List<MedicineWithBatches> = emptyList(),
    val customers: List<CustomerEntity> = emptyList(),
    val invoices: List<SalesInvoiceFull> = emptyList(),
    val returns: List<SalesReturnFull> = emptyList(),
    val movements: List<StockMovementEntity> = emptyList(),
    val searchQuery: String = "",
    val salesSearchQuery: String = "",
    val salesStatusFilter: String = "ALL",
    val activeRole: String = "OWNER"
)

class BillingViewModel(
    private val pharmacyRepository: PharmacyRepository,
    private val billingRepository: BillingRepository,
    private val authManager: BillingAuthManager
) : ViewModel() {

    private val _cart = MutableStateFlow(
        BillingCartState(
            invoiceTemplate = InvoiceTemplate.entries.firstOrNull {
                it.name == authManager.getDefaultTemplate()
            } ?: InvoiceTemplate.TAX_INVOICE_A4
        )
    )
    private val _searchQuery = MutableStateFlow("")
    private val _salesSearchQuery = MutableStateFlow("")
    private val _salesStatusFilter = MutableStateFlow("ALL")
    private val _activeRole = MutableStateFlow(authManager.getCurrentRole())

    private val _events = MutableSharedFlow<BillingEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<BillingEvent> = _events.asSharedFlow()

    val currentRole: StateFlow<String> = _activeRole.asStateFlow()

    private var lastScanCode: String = ""
    private var lastScanMillis: Long = 0L

    init {
        viewModelScope.launch {
            pharmacyRepository.ensureSeeded()
            billingRepository.ensureStage2Seeded()
        }
    }

    private data class RepoSnapshot(
        val settings: PharmacySettingsEntity,
        val medicines: List<MedicineWithBatches>,
        val customers: List<CustomerEntity>,
        val invoices: List<SalesInvoiceFull>,
        val returns: List<SalesReturnFull>
    )

    private val repoSnapshotFlow = combine(
        pharmacyRepository.settings,
        pharmacyRepository.medicinesWithBatches,
        billingRepository.customers,
        billingRepository.allInvoices,
        billingRepository.allReturns
    ) { rawSettings, medicines, customers, invoices, returns ->
        RepoSnapshot(
            settings = rawSettings ?: PharmacySettingsEntity(),
            medicines = medicines,
            customers = customers,
            invoices = invoices,
            returns = returns
        )
    }

    private data class FilterAndRoleSnapshot(
        val searchQuery: String,
        val salesSearchQuery: String,
        val salesStatusFilter: String,
        val activeRole: String
    )

    private val filterAndRoleFlow = combine(
        _searchQuery,
        _salesSearchQuery,
        _salesStatusFilter,
        _activeRole
    ) { query, salesQuery, statusFilter, role ->
        FilterAndRoleSnapshot(
            searchQuery = query,
            salesSearchQuery = salesQuery,
            salesStatusFilter = statusFilter,
            activeRole = role
        )
    }

    val uiState: StateFlow<BillingUiState> = combine(
        repoSnapshotFlow,
        _cart,
        filterAndRoleFlow
    ) { snap, cart, fr ->
        val effectiveCustomer = cart.selectedCustomer ?: snap.customers.firstOrNull { it.isWalkIn }
        val effectiveSupply = cart.placeOfSupply.ifBlank { snap.settings.stateName }
        val calc = GstEngine.calculateInvoice(
            items = cart.items,
            pharmacyState = snap.settings.stateName,
            placeOfSupply = effectiveSupply,
            pricingMode = cart.pricingMode,
            invoiceDiscountPercent = cart.invoiceDiscountPercent
        )
        BillingUiState(
            cart = cart.copy(selectedCustomer = effectiveCustomer, placeOfSupply = effectiveSupply),
            calculation = calc,
            settings = snap.settings,
            medicines = snap.medicines,
            customers = snap.customers,
            invoices = snap.invoices,
            returns = snap.returns,
            searchQuery = fr.searchQuery,
            salesSearchQuery = fr.salesSearchQuery,
            salesStatusFilter = fr.salesStatusFilter,
            activeRole = fr.activeRole
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), BillingUiState())

    private val invoiceFlows = mutableMapOf<Long, StateFlow<SalesInvoiceFull?>>()
    private val invoiceReturnFlows = mutableMapOf<Long, StateFlow<List<SalesReturnFull>>>()

    fun observeInvoice(invoiceId: Long): StateFlow<SalesInvoiceFull?> =
        invoiceFlows.getOrPut(invoiceId) {
            billingRepository.observeInvoice(invoiceId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
        }

    fun observeReturnsForInvoice(invoiceId: Long): StateFlow<List<SalesReturnFull>> =
        invoiceReturnFlows.getOrPut(invoiceId) {
            billingRepository.observeReturnsForInvoice(invoiceId)
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
        }

    fun onSearchQueryChange(q: String) {
        _searchQuery.value = q
    }

    fun onSalesSearchChange(q: String) {
        _salesSearchQuery.value = q
    }

    fun onSalesStatusFilterChange(status: String) {
        _salesStatusFilter.value = status
    }

    fun startNewSale() {
        val defaultState = uiState.value.settings.stateName
        val walkIn = uiState.value.customers.firstOrNull { it.isWalkIn }
        _cart.value = BillingCartState(
            selectedCustomer = walkIn,
            placeOfSupply = defaultState,
            invoiceTemplate = InvoiceTemplate.entries.firstOrNull {
                it.name == authManager.getDefaultTemplate()
            } ?: InvoiceTemplate.TAX_INVOICE_A4
        )
        _searchQuery.value = ""
    }

    fun selectCustomer(customer: CustomerEntity) {
        _cart.value = _cart.value.copy(
            selectedCustomer = customer,
            placeOfSupply = customer.stateName.ifBlank { uiState.value.settings.stateName }
        )
    }

    fun setPlaceOfSupply(stateName: String) {
        _cart.value = _cart.value.copy(placeOfSupply = stateName)
    }

    fun setPricingMode(mode: PricingMode) {
        _cart.value = _cart.value.copy(pricingMode = mode)
    }

    fun setInvoiceDiscount(percentText: String) {
        val parsed = percentText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        _cart.value = _cart.value.copy(
            invoiceDiscountPercent = parsed.coerceAtLeast(BigDecimal.ZERO).coerceAtMost(BigDecimal("100"))
        )
    }

    fun setInvoiceTemplate(template: InvoiceTemplate) {
        authManager.setDefaultTemplate(template.name)
        _cart.value = _cart.value.copy(invoiceTemplate = template)
    }

    fun addOrLookupBarcode(rawCode: String, isCameraScan: Boolean = true): Boolean {
        val code = rawCode.trim()
        if (code.isEmpty()) return false

        // Duplicate scan prevention (2.2s cooldown for identical barcode)
        val now = System.currentTimeMillis()
        if (isCameraScan && code == lastScanCode && now - lastScanMillis < 2200L) {
            return false
        }
        lastScanCode = code
        lastScanMillis = now

        val matched = uiState.value.medicines.firstOrNull { mwb ->
            mwb.medicine.barcode.equals(code, ignoreCase = true) ||
                mwb.activeBatches.any { it.batchNumber.equals(code, ignoreCase = true) }
        }
        if (matched == null) {
            viewModelScope.launch {
                _events.emit(BillingEvent.Toast("No medicine found for barcode: $code"))
            }
            return false
        }

        val eligibleBatches = matched.activeBatches.filter {
            it.availableStock > 0 && PharmacyFormatters.daysUntil(it.expiryDateMillis) >= 0
        }.sortedBy { it.expiryDateMillis } // FEFO

        if (eligibleBatches.isEmpty()) {
            viewModelScope.launch {
                _events.emit(BillingEvent.Toast("${matched.medicine.name}: No unexpired stock available."))
            }
            return false
        }

        // Always require explicit batch verification & selection when barcode matches a product
        viewModelScope.launch {
            _events.emit(BillingEvent.RequireBatchSelection(matched))
        }
        return true
    }

    fun addBatchToCart(medicine: MedicineEntity, batch: MedicineBatchEntity, qtyToAdd: Int = 1) {
        if (batch.isDisposedOrReturned || PharmacyFormatters.daysUntil(batch.expiryDateMillis) < 0) {
            viewModelScope.launch {
                _events.emit(BillingEvent.Toast("Safety Lock: Expired batch ${batch.batchNumber} cannot be billed."))
            }
            return
        }
        if (batch.availableStock <= 0) {
            viewModelScope.launch {
                _events.emit(BillingEvent.Toast("Out of stock for batch ${batch.batchNumber}."))
            }
            return
        }

        val currentItems = _cart.value.items.toMutableList()
        val existingIdx = currentItems.indexOfFirst { it.batchId == batch.id }
        if (existingIdx >= 0) {
            val existing = currentItems[existingIdx]
            val newQty = (existing.quantity + qtyToAdd).coerceAtMost(batch.availableStock)
            if (existing.quantity == batch.availableStock) {
                viewModelScope.launch {
                    _events.emit(BillingEvent.Toast("Max available stock (${batch.availableStock}) already in cart."))
                }
                return
            }
            currentItems[existingIdx] = existing.copy(quantity = newQty, availableStock = batch.availableStock)
        } else {
            val safeQty = qtyToAdd.coerceAtLeast(1).coerceAtMost(batch.availableStock)
            val sellPrice = BigDecimal.valueOf(batch.sellingPrice).setScale(2, java.math.RoundingMode.HALF_UP)
            val mrp = BigDecimal.valueOf(batch.mrp).setScale(2, java.math.RoundingMode.HALF_UP)
            val gst = BigDecimal.valueOf(batch.gstPercent)
            currentItems.add(
                CartLineInput(
                    medicineId = medicine.id,
                    batchId = batch.id,
                    medicineName = medicine.name,
                    genericName = medicine.genericName,
                    hsnCode = medicine.hsnCode,
                    batchNumber = batch.batchNumber,
                    expiryDateMillis = batch.expiryDateMillis,
                    availableStock = batch.availableStock,
                    quantity = safeQty,
                    mrp = mrp,
                    originalSellingPrice = sellPrice,
                    sellingPrice = sellPrice,
                    gstPercent = gst
                )
            )
        }
        _cart.value = _cart.value.copy(items = currentItems)
        viewModelScope.launch {
            _events.emit(BillingEvent.Toast("Added ${medicine.name} (${batch.batchNumber})"))
        }
    }

    fun updateCartItemQty(batchId: Long, newQty: Int) {
        val currentItems = _cart.value.items.toMutableList()
        val idx = currentItems.indexOfFirst { it.batchId == batchId }
        if (idx < 0) return
        if (newQty <= 0) {
            currentItems.removeAt(idx)
        } else {
            val item = currentItems[idx]
            if (newQty > item.availableStock) {
                viewModelScope.launch {
                    _events.emit(BillingEvent.Toast("Only ${item.availableStock} units available in ${item.batchNumber}."))
                }
                currentItems[idx] = item.copy(quantity = item.availableStock)
            } else {
                currentItems[idx] = item.copy(quantity = newQty)
            }
        }
        _cart.value = _cart.value.copy(items = currentItems)
    }

    fun updateCartItemDiscount(batchId: Long, discountPercent: BigDecimal) {
        val clamped = discountPercent.coerceAtLeast(BigDecimal.ZERO).coerceAtMost(BigDecimal("100"))
        _cart.value = _cart.value.copy(
            items = _cart.value.items.map {
                if (it.batchId == batchId) it.copy(discountPercent = clamped) else it
            }
        )
    }

    fun overrideCartItemPrice(batchId: Long, newPrice: BigDecimal, reason: String) {
        if (newPrice < BigDecimal.ZERO) return
        _cart.value = _cart.value.copy(
            items = _cart.value.items.map {
                if (it.batchId == batchId) {
                    it.copy(
                        sellingPrice = newPrice.setScale(2, java.math.RoundingMode.HALF_UP),
                        priceOverrideReason = reason.ifBlank { "Authorized override" }
                    )
                } else it
            }
        )
        viewModelScope.launch { _events.emit(BillingEvent.Toast("Price updated with authorization.")) }
    }

    fun removeCartItem(batchId: Long) {
        _cart.value = _cart.value.copy(items = _cart.value.items.filterNot { it.batchId == batchId })
    }

    fun saveCustomer(customer: CustomerEntity, selectAfterSave: Boolean = true) {
        viewModelScope.launch {
            val id = billingRepository.saveCustomer(customer)
            val saved = customer.copy(id = id)
            if (selectAfterSave) {
                selectCustomer(saved)
            }
            _events.emit(BillingEvent.Toast("Customer ${customer.name} saved."))
        }
    }

    fun completeCheckout(payments: List<PaymentSplitInput>, notes: String = "") {
        val state = uiState.value
        if (state.cart.isCheckingOut) return
        _cart.value = _cart.value.copy(isCheckingOut = true)

        viewModelScope.launch {
            val result = billingRepository.completeCheckout(
                calculation = state.calculation,
                customer = state.cart.selectedCustomer,
                placeOfSupply = state.cart.placeOfSupply,
                payments = payments,
                invoiceTemplate = state.cart.invoiceTemplate.name,
                cashierName = RolePermissions.displayName(_activeRole.value),
                notes = notes
            )
            _cart.value = _cart.value.copy(isCheckingOut = false)
            when (result) {
                is CheckoutResult.Success -> {
                    startNewSale()
                    _events.emit(BillingEvent.CheckoutSuccess(result.invoiceFull))
                }
                is CheckoutResult.Error -> {
                    _events.emit(BillingEvent.Toast(result.message))
                }
            }
        }
    }

    fun recordPayment(invoiceId: Long, mode: PaymentMode, amountPaise: Long, reference: String) {
        viewModelScope.launch {
            val res = billingRepository.recordAdditionalPayment(
                invoiceId = invoiceId,
                mode = mode,
                amountPaise = amountPaise,
                referenceNumber = reference,
                recordedBy = RolePermissions.displayName(_activeRole.value)
            )
            if (res.isSuccess) _events.emit(BillingEvent.Toast("Payment recorded successfully."))
            else _events.emit(BillingEvent.Toast(res.exceptionOrNull()?.message ?: "Payment failed."))
        }
    }

    fun processReturn(
        invoiceId: Long,
        requests: List<ReturnLineRequest>,
        reason: String,
        refundMode: String
    ) {
        viewModelScope.launch {
            when (val res = billingRepository.processSalesReturn(
                invoiceId = invoiceId,
                requests = requests,
                reason = reason,
                refundMode = refundMode,
                processedBy = RolePermissions.displayName(_activeRole.value)
            )) {
                is ReturnResult.Success -> _events.emit(BillingEvent.ReturnSuccess(res.creditNoteNumber, res.refundPaise))
                is ReturnResult.Error -> _events.emit(BillingEvent.Toast(res.message))
            }
        }
    }

    fun cancelInvoice(invoiceId: Long, reason: String) {
        viewModelScope.launch {
            val res = billingRepository.cancelInvoice(
                invoiceId = invoiceId,
                reason = reason,
                cancelledBy = RolePermissions.displayName(_activeRole.value)
            )
            if (res.isSuccess) _events.emit(BillingEvent.Toast("Invoice cancelled & eligible stock restored."))
            else _events.emit(BillingEvent.Toast(res.exceptionOrNull()?.message ?: "Cancel failed."))
        }
    }

    fun verifyPin(pin: String): Boolean = authManager.verifyPin(pin)

    fun lastAdminVerifiedByEmail(): String = authManager.getLastAdminVerifiedByEmail()

    fun updatePinWithEmailAdmin(
        newPin: String,
        verifiedEmail: String?,
        isEmailVerified: Boolean,
        registeredOwnerEmail: String?
    ): Result<Unit> {
        val cleanPin = newPin.trim()
        if (!BillingAuthManager.isValidPin(cleanPin)) {
            return Result.failure(IllegalArgumentException("PIN must be 4 to 6 digits."))
        }
        if (!BillingAuthManager.isAuthorizedEmailAdmin(verifiedEmail, isEmailVerified, registeredOwnerEmail)) {
            return Result.failure(
                SecurityException("Email admin rights required to update the Admin PIN.")
            )
        }
        authManager.updatePin(cleanPin)
        authManager.setLastAdminVerifiedByEmail(verifiedEmail.orEmpty())
        viewModelScope.launch { _events.emit(BillingEvent.Toast("Admin PIN updated (SHA-256 hashed).")) }
        return Result.success(Unit)
    }

    fun verifyAdminPassword(password: String): Boolean = authManager.verifyAdminPassword(password)

    fun setActiveRoleWithAdminPassword(
        role: String,
        password: String
    ): Result<String> {
        val normalized = role.trim().uppercase()
        if (!BillingAuthManager.isValidRole(normalized)) {
            return Result.failure(IllegalArgumentException("Unsupported role: $role"))
        }
        if (!authManager.verifyAdminPassword(password)) {
            return Result.failure(
                SecurityException("Incorrect Admin Password. Unable to switch role.")
            )
        }
        authManager.setCurrentRole(normalized)
        _activeRole.value = normalized
        val label = RolePermissions.displayName(normalized)
        viewModelScope.launch { _events.emit(BillingEvent.Toast("Active role changed to $label")) }
        return Result.success(normalized)
    }

    fun setActiveRoleWithEmailAdmin(
        role: String,
        verifiedEmail: String?,
        isEmailVerified: Boolean,
        registeredOwnerEmail: String?
    ): Result<String> {
        val normalized = role.trim().uppercase()
        if (!BillingAuthManager.isValidRole(normalized)) {
            return Result.failure(IllegalArgumentException("Unsupported role: $role"))
        }
        if (!BillingAuthManager.isAuthorizedEmailAdmin(verifiedEmail, isEmailVerified, registeredOwnerEmail)) {
            return Result.failure(
                SecurityException("Email admin rights required to change roles.")
            )
        }
        authManager.setCurrentRole(normalized)
        authManager.setLastAdminVerifiedByEmail(verifiedEmail.orEmpty())
        _activeRole.value = normalized
        val label = RolePermissions.displayName(normalized)
        viewModelScope.launch { _events.emit(BillingEvent.Toast("Active role changed to $label")) }
        return Result.success(normalized)
    }

    fun savedPrinterName(): String = authManager.getSavedPrinterName()
    fun savedPrinterAddress(): String = authManager.getSavedPrinterAddress()
    fun savedPrinterWidth(): Int = authManager.getPrinterPaperWidth()
    fun savePrinter(name: String, address: String, widthMm: Int) {
        authManager.savePrinter(name, address, widthMm)
        viewModelScope.launch { _events.emit(BillingEvent.Toast("Saved printer: $name (${widthMm}mm)")) }
    }

    class Factory(
        private val pharmacyRepository: PharmacyRepository,
        private val billingRepository: BillingRepository,
        private val authManager: BillingAuthManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return BillingViewModel(pharmacyRepository, billingRepository, authManager) as T
        }
    }
}
