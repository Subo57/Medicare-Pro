package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.ExpiryDisposalEntity
import com.example.data.local.InvoiceSequenceEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PurchaseInvoiceEntity
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchaseInvoiceItemEntity
import com.example.data.local.PurchaseOrderEntity
import com.example.data.local.PurchaseOrderFull
import com.example.data.local.PurchaseOrderItemEntity
import com.example.data.local.PurchasePaymentEntity
import com.example.data.local.PurchaseReturnEntity
import com.example.data.local.PurchaseReturnFull
import com.example.data.local.PurchaseReturnItemEntity
import com.example.data.local.RecentTransactionEntity
import com.example.data.local.ReorderSuggestionEntity
import com.example.data.local.StockAdjustmentEntity
import com.example.data.local.StockAuditLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierLedgerEntity
import com.example.data.local.SupplierPaymentAllocationEntity
import com.example.domain.ExpiryClassifier
import com.example.domain.GstEngine
import com.example.domain.PurchaseCalculationEngine
import com.example.domain.PurchaseInvoiceCalc
import com.example.domain.PurchaseLineInput
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.UUID

sealed class Stage3Result<out T> {
    data class Success<T>(val data: T) : Stage3Result<T>()
    data class Error(val message: String) : Stage3Result<Nothing>()
}

data class PoLineDraft(
    val medicineId: Long,
    val medicineName: String,
    val requestedQty: Int,
    val expectedPricePaise: Long,
    val gstPercent: BigDecimal = BigDecimal("12")
)

data class PurchaseReturnLineReq(
    val purchaseItemId: Long,
    val returnQty: Int,
    val reason: String
)

class PurchaseRepository(private val database: AppDatabase) {
    private val supplierDao = database.supplierDao()
    private val purchaseDao = database.purchaseDao()
    private val controlDao = database.inventoryControlDao()
    private val medicineDao = database.medicineDao()
    private val batchDao = database.batchDao()
    private val salesDao = database.salesDao()
    private val auditDao = database.auditLogDao()
    private val metricsDao = database.metricsDao()
    private val settingsDao = database.settingsDao()
    private val sequenceDao = database.invoiceSequenceDao()

    private val sequenceMutex = Mutex()

    val allSuppliers: Flow<List<SupplierEntity>> = supplierDao.observeAllSuppliers()
    val activeSuppliers: Flow<List<SupplierEntity>> = supplierDao.observeActiveSuppliers()
    val totalPayablePaise: Flow<Long> = supplierDao.observeTotalPayablePaise()
    val allPurchases: Flow<List<PurchaseInvoiceFull>> = purchaseDao.observeAllPurchases()
    val allPayments: Flow<List<PurchasePaymentEntity>> = purchaseDao.observeAllPayments()
    val allPurchaseReturns: Flow<List<PurchaseReturnFull>> = purchaseDao.observeAllPurchaseReturns()
    val allPurchaseOrders: Flow<List<PurchaseOrderFull>> = purchaseDao.observeAllPurchaseOrders()
    val allBatches: Flow<List<MedicineBatchEntity>> = purchaseDao.observeAllBatchesIncludingClosed()
    val allAdjustments: Flow<List<StockAdjustmentEntity>> = controlDao.observeAllAdjustments()
    val allDisposals: Flow<List<ExpiryDisposalEntity>> = controlDao.observeAllDisposals()
    val reorderSuggestions: Flow<List<ReorderSuggestionEntity>> = controlDao.observeReorderSuggestions()
    val stockMovements: Flow<List<StockMovementEntity>> = salesDao.observeStockMovements()
    val recentNotifications = controlDao.observeRecentNotifications()

    fun observeSupplier(id: Long): Flow<SupplierEntity?> = supplierDao.observeSupplierById(id)
    fun observeSupplierLedger(supplierId: Long): Flow<List<SupplierLedgerEntity>> = supplierDao.observeLedgerForSupplier(supplierId)
    fun observePurchasesForSupplier(supplierId: Long): Flow<List<PurchaseInvoiceFull>> = purchaseDao.observePurchasesForSupplier(supplierId)
    fun observePaymentsForSupplier(supplierId: Long): Flow<List<PurchasePaymentEntity>> = purchaseDao.observePaymentsForSupplier(supplierId)
    fun observePurchase(id: Long): Flow<PurchaseInvoiceFull?> = purchaseDao.observePurchaseById(id)
    fun observeReturnsForPurchase(purchaseId: Long): Flow<List<PurchaseReturnFull>> = purchaseDao.observeReturnsForPurchase(purchaseId)

    suspend fun ensureSeeded() = withContext(Dispatchers.IO) {
        if (supplierDao.countSuppliers() > 0) return@withContext
        database.withTransaction {
            val s1Id = supplierDao.insertSupplier(
                SupplierEntity(
                    name = "Sahyadri Pharma Distributors",
                    companyName = "Sahyadri Healthcare Pvt Ltd",
                    contactPerson = "Rajesh Kulkarni",
                    mobile = "9822044551",
                    altMobile = "02024455667",
                    email = "orders@sahyadripharma.in",
                    address = "Plot 18, Timber Market Road, Gultekdi",
                    city = "Pune",
                    stateName = "Maharashtra",
                    pinCode = "411037",
                    gstin = "27AABCS4412D1Z8",
                    drugLicenseNo = "MH-PZ4-20B-221908 / 21B-221909",
                    supplierType = "DISTRIBUTOR",
                    openingBalancePaise = 2450000L,
                    currentBalancePaise = 2450000L,
                    paymentTermsDays = 30,
                    leadTimeDays = 2,
                    notes = "Primary ethical medicines wholesaler (Tue/Fri delivery)"
                )
            )
            supplierDao.insertLedgerEntry(
                SupplierLedgerEntity(
                    supplierId = s1Id,
                    entryType = "OPENING",
                    referenceNumber = "OPEN-BAL",
                    creditPaise = 2450000L,
                    balanceAfterPaise = 2450000L,
                    notes = "Opening payable balance"
                )
            )

            val s2Id = supplierDao.insertSupplier(
                SupplierEntity(
                    name = "Deccan Medico Agencies",
                    companyName = "Deccan Agencies LLP",
                    contactPerson = "Sandeep Patil",
                    mobile = "9890112233",
                    email = "billing@deccanmedico.in",
                    address = "Shop 4, Laxmi Road, Narayan Peth",
                    city = "Pune",
                    stateName = "Maharashtra",
                    pinCode = "411030",
                    gstin = "27ADEPD9912E1Z4",
                    drugLicenseNo = "MH-PZ4-20B-119044",
                    supplierType = "WHOLESALER",
                    openingBalancePaise = 1810000L,
                    currentBalancePaise = 1810000L,
                    paymentTermsDays = 21,
                    leadTimeDays = 1,
                    notes = "Fast delivery for antibiotics & chronic care"
                )
            )
            supplierDao.insertLedgerEntry(
                SupplierLedgerEntity(
                    supplierId = s2Id,
                    entryType = "OPENING",
                    referenceNumber = "OPEN-BAL",
                    creditPaise = 1810000L,
                    balanceAfterPaise = 1810000L,
                    notes = "Opening payable balance"
                )
            )

            val s3Id = supplierDao.insertSupplier(
                SupplierEntity(
                    name = "Bharat Generics & Surgical",
                    companyName = "Bharat Health Corp",
                    contactPerson = "Meera Deshmukh",
                    mobile = "9921455678",
                    email = "dispatch@bharatgenerics.in",
                    address = "GIDC Phase 2, Vapi",
                    city = "Vapi",
                    stateName = "Gujarat",
                    pinCode = "396195",
                    gstin = "24BBCPB7765H1Z1",
                    drugLicenseNo = "GJ-VP-20B-88712",
                    supplierType = "GENERIC",
                    openingBalancePaise = 0L,
                    currentBalancePaise = 0L,
                    paymentTermsDays = 45,
                    leadTimeDays = 4,
                    notes = "Inter-state IGST billing for generics & surgical consumables"
                )
            )

            // Link existing seeded batches to matching suppliers without modifying stock/prices
            val existingBatches = batchDao.observeAllActiveBatches().first()
            existingBatches.forEach { b ->
                val matchedId = when {
                    b.supplierName.contains("Sahyadri", true) -> s1Id
                    b.supplierName.contains("Deccan", true) -> s2Id
                    else -> s3Id
                }
                if (b.supplierId == null) {
                    batchDao.updateBatch(
                        b.copy(
                            supplierId = matchedId,
                            batchStatus = ExpiryClassifier.deriveBatchStatus(b)
                        )
                    )
                }
            }

            if (sequenceDao.getSequence("PUR-26-") == null) {
                sequenceDao.upsertSequence(InvoiceSequenceEntity("PUR-26-", 100L))
            }
            if (sequenceDao.getSequence("PAY-26-") == null) {
                sequenceDao.upsertSequence(InvoiceSequenceEntity("PAY-26-", 100L))
            }
            if (sequenceDao.getSequence("DN-26-") == null) {
                sequenceDao.upsertSequence(InvoiceSequenceEntity("DN-26-", 100L))
            }
            if (sequenceDao.getSequence("PO-26-") == null) {
                sequenceDao.upsertSequence(InvoiceSequenceEntity("PO-26-", 100L))
            }
        }
    }

    private suspend fun nextSequence(prefix: String, initial: Long = 100L): String {
        val seq = sequenceDao.getSequence(prefix) ?: InvoiceSequenceEntity(prefix, initial)
        val next = seq.lastNumber + 1
        sequenceDao.upsertSequence(seq.copy(lastNumber = next, updatedAt = System.currentTimeMillis()))
        return "$prefix$next"
    }

    // ─── SUPPLIER MANAGEMENT ─────────────────────────────────────────────────

    suspend fun saveSupplier(supplier: SupplierEntity): Stage3Result<Long> = withContext(Dispatchers.IO) {
        if (supplier.name.isBlank()) return@withContext Stage3Result.Error("Supplier name is required.")
        if (supplier.mobile.isBlank()) return@withContext Stage3Result.Error("Mobile number is required.")
        try {
            val id = database.withTransaction {
                if (supplier.id == 0L) {
                    val newId = supplierDao.insertSupplier(
                        supplier.copy(
                            currentBalancePaise = supplier.openingBalancePaise,
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                    if (supplier.openingBalancePaise != 0L) {
                        supplierDao.insertLedgerEntry(
                            SupplierLedgerEntity(
                                supplierId = newId,
                                entryType = "OPENING",
                                referenceNumber = "OPEN-BAL",
                                creditPaise = if (supplier.openingBalancePaise > 0) supplier.openingBalancePaise else 0L,
                                debitPaise = if (supplier.openingBalancePaise < 0) -supplier.openingBalancePaise else 0L,
                                balanceAfterPaise = supplier.openingBalancePaise,
                                notes = "Opening balance recorded"
                            )
                        )
                    }
                    newId
                } else {
                    supplierDao.updateSupplier(supplier.copy(updatedAt = System.currentTimeMillis()))
                    supplier.id
                }
            }
            Stage3Result.Success(id)
        } catch (e: Exception) {
            Stage3Result.Error(e.message ?: "Failed to save supplier.")
        }
    }

    suspend fun deleteOrDeactivateSupplier(supplier: SupplierEntity): Stage3Result<String> = withContext(Dispatchers.IO) {
        try {
            val message = database.withTransaction {
                val hasHistory =
                    supplierDao.countPurchasesForSupplier(supplier.id) > 0 ||
                        supplierDao.countPaymentsForSupplier(supplier.id) > 0 ||
                        supplierDao.countOrdersForSupplier(supplier.id) > 0 ||
                        supplierDao.countNonOpeningLedgerEntries(supplier.id) > 0
                if (hasHistory) {
                    supplierDao.updateSupplier(supplier.copy(isActive = false, updatedAt = System.currentTimeMillis()))
                    "Supplier has transaction history and was deactivated safely instead of deleted."
                } else {
                    supplierDao.deleteSupplier(supplier)
                    "Supplier deleted permanently."
                }
            }
            Stage3Result.Success(message)
        } catch (e: Exception) {
            Stage3Result.Error(e.message ?: "Could not delete/deactivate supplier.")
        }
    }

    suspend fun reactivateSupplier(supplier: SupplierEntity) = withContext(Dispatchers.IO) {
        supplierDao.updateSupplier(supplier.copy(isActive = true, updatedAt = System.currentTimeMillis()))
    }

    // ─── PURCHASE INVOICE CREATION (ATOMIC) ──────────────────────────────────

    suspend fun savePurchaseInvoice(
        supplierId: Long,
        supplierInvoiceNumber: String,
        purchaseDateMillis: Long,
        invoiceDateMillis: Long,
        lines: List<PurchaseLineInput>,
        paymentMode: String,
        amountPaidPaise: Long,
        notes: String,
        createdBy: String,
        linkedPoId: Long? = null,
        allowPoOverReceive: Boolean = false
    ): Stage3Result<PurchaseInvoiceFull> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext Stage3Result.Error("Add at least one medicine line item.")
        if (supplierInvoiceNumber.isBlank()) return@withContext Stage3Result.Error("Supplier invoice number is required.")
        if (lines.any { it.batchNumber.isBlank() || it.quantity <= 0 }) {
            return@withContext Stage3Result.Error("Every item requires a batch number and quantity > 0.")
        }

        sequenceMutex.withLock {
            try {
                val savedId = database.withTransaction {
                    val supplier = supplierDao.getSupplierById(supplierId)
                        ?: throw IllegalStateException("Selected supplier not found.")
                    val settings = settingsDao.getSettingsOnce()
                    val pharmacyState = settings?.stateName ?: "Maharashtra"
                    val isInterState = !supplier.stateName.equals(pharmacyState, ignoreCase = true)

                    val calc: PurchaseInvoiceCalc = PurchaseCalculationEngine.calculate(lines, isInterState)
                    val entryNo = generateUniquePurchaseEntryNo()

                    // Validate linked PO over-receiving rule
                    if (linkedPoId != null && !allowPoOverReceive) {
                        val poItems = purchaseDao.getPurchaseOrderItems(linkedPoId)
                        calc.lines.forEach { lc ->
                            val poLine = poItems.firstOrNull { it.medicineId == lc.input.medicineId }
                            if (poLine != null && (poLine.receivedQty + lc.input.quantity) > poLine.requestedQty) {
                                throw IllegalStateException(
                                    "Over-receiving ${lc.input.medicineName}: requested ${poLine.requestedQty}, already received ${poLine.receivedQty}."
                                )
                            }
                        }
                    }

                    val clampedPaid = if (paymentMode == "CREDIT") 0L else amountPaidPaise.coerceIn(0L, calc.grandTotalPaise)
                    val balanceDue = (calc.grandTotalPaise - clampedPaid).coerceAtLeast(0L)
                    val payStatus = when {
                        balanceDue == 0L -> "PAID"
                        clampedPaid == 0L -> "CREDIT"
                        else -> "PARTIAL"
                    }

                    val purchaseId = purchaseDao.insertPurchase(
                        PurchaseInvoiceEntity(
                            purchaseEntryNumber = entryNo,
                            supplierInvoiceNumber = supplierInvoiceNumber.trim(),
                            supplierId = supplier.id,
                            supplierName = supplier.name,
                            supplierGstin = supplier.gstin,
                            supplierState = supplier.stateName,
                            isInterState = isInterState,
                            purchaseDateMillis = purchaseDateMillis,
                            invoiceDateMillis = invoiceDateMillis,
                            totalItems = calc.totalItems,
                            totalQuantity = calc.totalQuantity,
                            totalFreeQty = calc.totalFreeQty,
                            subtotalTaxablePaise = calc.subtotalTaxablePaise,
                            discountTotalPaise = calc.discountTotalPaise,
                            cgstTotalPaise = calc.cgstTotalPaise,
                            sgstTotalPaise = calc.sgstTotalPaise,
                            igstTotalPaise = calc.igstTotalPaise,
                            taxTotalPaise = calc.taxTotalPaise,
                            preRoundTotalPaise = calc.preRoundTotalPaise,
                            roundOffPaise = calc.roundOffPaise,
                            grandTotalPaise = calc.grandTotalPaise,
                            amountPaidPaise = clampedPaid,
                            balanceDuePaise = balanceDue,
                            paymentStatus = payStatus,
                            primaryPaymentMode = paymentMode,
                            linkedPoId = linkedPoId,
                            notes = notes.trim(),
                            createdBy = createdBy
                        )
                    )

                    val savedItems = mutableListOf<PurchaseInvoiceItemEntity>()
                    calc.lines.forEach { lc ->
                        val inp = lc.input
                        val totalReceivedUnits = inp.quantity + inp.freeQuantity
                        val existingBatch = purchaseDao.findBatchByMedAndNumber(inp.medicineId, inp.batchNumber.trim())

                        val batchId: Long
                        val beforeQty: Int
                        val afterQty: Int

                        if (existingBatch != null) {
                            // Never overwrite existing batch expiry or purchase price silently
                            val sameBatchIdentity =
                                existingBatch.expiryDateMillis == inp.expiryDateMillis &&
                                    GstEngine.toPaise(BigDecimal.valueOf(existingBatch.purchasePrice)) == GstEngine.toPaise(inp.purchasePrice)
                            if (!sameBatchIdentity) {
                                throw IllegalStateException(
                                    "Batch ${inp.batchNumber} for ${inp.medicineName} already exists with different expiry/purchase price. Use a distinct batch number."
                                )
                            }
                            beforeQty = existingBatch.availableStock
                            afterQty = beforeQty + totalReceivedUnits
                            val updatedBatch = existingBatch.copy(
                                availableStock = afterQty,
                                freeQuantity = existingBatch.freeQuantity + inp.freeQuantity,
                                supplierId = supplier.id,
                                supplierName = supplier.name,
                                batchStatus = ExpiryClassifier.deriveBatchStatus(existingBatch.copy(availableStock = afterQty)),
                                isDisposedOrReturned = false,
                                updatedAt = System.currentTimeMillis()
                            )
                            batchDao.updateBatch(updatedBatch)
                            batchId = existingBatch.id
                        } else {
                            beforeQty = 0
                            afterQty = totalReceivedUnits
                            val newBatch = MedicineBatchEntity(
                                medicineId = inp.medicineId,
                                batchNumber = inp.batchNumber.trim(),
                                manufacturingDateMillis = inp.mfgDateMillis,
                                expiryDateMillis = inp.expiryDateMillis,
                                purchasePrice = inp.purchasePrice.toDouble(),
                                mrp = inp.mrp.toDouble(),
                                sellingPrice = inp.sellingPrice.toDouble(),
                                gstPercent = inp.gstPercent.toDouble(),
                                supplierName = supplier.name,
                                availableStock = totalReceivedUnits,
                                freeQuantity = inp.freeQuantity,
                                supplierId = supplier.id,
                                batchStatus = "AVAILABLE"
                            )
                            val derived = ExpiryClassifier.deriveBatchStatus(newBatch)
                            batchId = batchDao.insertBatch(newBatch.copy(batchStatus = derived))
                        }

                        salesDao.insertStockMovement(
                            StockMovementEntity(
                                medicineId = inp.medicineId,
                                batchId = batchId,
                                batchNumber = inp.batchNumber.trim(),
                                movementType = "PURCHASE",
                                qtyChange = totalReceivedUnits,
                                beforeQty = beforeQty,
                                afterQty = afterQty,
                                referenceNumber = entryNo,
                                notes = "Purchase from ${supplier.name} (Qty ${inp.quantity} + Free ${inp.freeQuantity})",
                                performedBy = createdBy
                            )
                        )
                        auditDao.insertLog(
                            StockAuditLogEntity(
                                medicineId = inp.medicineId,
                                medicineName = inp.medicineName,
                                batchId = batchId,
                                batchNumber = inp.batchNumber.trim(),
                                actionType = "PURCHASE_RECEIVED",
                                previousQty = beforeQty,
                                newQty = afterQty,
                                deltaQty = totalReceivedUnits,
                                reason = "Invoice $supplierInvoiceNumber ($entryNo) from ${supplier.name}",
                                performedBy = createdBy
                            )
                        )

                        savedItems.add(
                            PurchaseInvoiceItemEntity(
                                purchaseId = purchaseId,
                                medicineId = inp.medicineId,
                                batchId = batchId,
                                medicineName = inp.medicineName,
                                manufacturer = inp.manufacturer,
                                hsnCode = inp.hsnCode,
                                batchNumber = inp.batchNumber.trim(),
                                mfgDateMillis = inp.mfgDateMillis,
                                expiryDateMillis = inp.expiryDateMillis,
                                quantity = inp.quantity,
                                freeQuantity = inp.freeQuantity,
                                purchasePricePaise = GstEngine.toPaise(inp.purchasePrice),
                                mrpPaise = GstEngine.toPaise(inp.mrp),
                                sellingPricePaise = GstEngine.toPaise(inp.sellingPrice),
                                discountPercent = inp.discountPercent.stripTrailingZeros().toPlainString(),
                                discountPaise = lc.discountPaise,
                                gstPercent = inp.gstPercent.stripTrailingZeros().toPlainString(),
                                taxableValuePaise = lc.taxablePaise,
                                cgstPaise = lc.cgstPaise,
                                sgstPaise = lc.sgstPaise,
                                igstPaise = lc.igstPaise,
                                lineTotalPaise = lc.lineTotalPaise
                            )
                        )
                    }
                    purchaseDao.insertPurchaseItems(savedItems)

                    // Update supplier ledger: credit invoice total
                    var runningBal = supplier.currentBalancePaise + calc.grandTotalPaise
                    supplierDao.insertLedgerEntry(
                        SupplierLedgerEntity(
                            supplierId = supplier.id,
                            entryType = "PURCHASE",
                            referenceNumber = entryNo,
                            creditPaise = calc.grandTotalPaise,
                            balanceAfterPaise = runningBal,
                            notes = "Supplier Inv #$supplierInvoiceNumber"
                        )
                    )

                    // If paid immediately (partial or full), record PurchasePayment + Allocation
                    if (clampedPaid > 0L) {
                        val payNo = generateUniquePaymentNo()
                        val payId = purchaseDao.insertPayment(
                            PurchasePaymentEntity(
                                paymentNumber = payNo,
                                supplierId = supplier.id,
                                supplierName = supplier.name,
                                paymentMode = paymentMode,
                                amountPaise = clampedPaid,
                                unallocatedPaise = 0L,
                                referenceNumber = supplierInvoiceNumber.trim(),
                                paymentDateMillis = purchaseDateMillis,
                                notes = "Paid against $entryNo",
                                recordedBy = createdBy,
                                idempotencyKey = "PUR_INIT_${entryNo}_${UUID.randomUUID()}"
                            )
                        )
                        purchaseDao.insertAllocation(
                            SupplierPaymentAllocationEntity(
                                paymentId = payId,
                                purchaseId = purchaseId,
                                allocatedAmountPaise = clampedPaid
                            )
                        )
                        runningBal -= clampedPaid
                        supplierDao.insertLedgerEntry(
                            SupplierLedgerEntity(
                                supplierId = supplier.id,
                                entryType = "PAYMENT",
                                referenceNumber = payNo,
                                debitPaise = clampedPaid,
                                balanceAfterPaise = runningBal,
                                notes = "$paymentMode payment allocated to $entryNo"
                            )
                        )
                    }

                    supplierDao.updateSupplier(supplier.copy(currentBalancePaise = runningBal, updatedAt = System.currentTimeMillis()))

                    // Sync linked PO if provided
                    if (linkedPoId != null) {
                        val poFull = purchaseDao.getPurchaseOrderFull(linkedPoId)
                        if (poFull != null) {
                            poFull.items.forEach { poItem ->
                                val rec = calc.lines.filter { it.input.medicineId == poItem.medicineId }.sumOf { it.input.quantity }
                                if (rec > 0) {
                                    purchaseDao.updatePurchaseOrderItem(poItem.copy(receivedQty = poItem.receivedQty + rec))
                                }
                            }
                            val updatedItems = purchaseDao.getPurchaseOrderItems(linkedPoId)
                            val allDone = updatedItems.all { it.receivedQty >= it.requestedQty }
                            val anyRec = updatedItems.any { it.receivedQty > 0 }
                            val newStatus = when {
                                allDone -> "RECEIVED"
                                anyRec -> "PARTIAL_RECEIVED"
                                else -> poFull.order.status
                            }
                            purchaseDao.updatePurchaseOrder(
                                poFull.order.copy(status = newStatus, updatedAt = System.currentTimeMillis())
                            )
                        }
                    }

                    metricsDao.insertTransaction(
                        RecentTransactionEntity(
                            invoiceRef = entryNo,
                            partyName = supplier.name,
                            txnType = "PURCHASE",
                            amount = GstEngine.fromPaise(calc.grandTotalPaise).toDouble(),
                            paymentMode = paymentMode,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    purchaseId
                }

                val full = purchaseDao.getPurchaseFullById(savedId)
                    ?: return@withLock Stage3Result.Error("Purchase saved but could not be reloaded.")
                Stage3Result.Success(full)
            } catch (e: Exception) {
                Stage3Result.Error(e.message ?: "Purchase transaction failed and was rolled back.")
            }
        }
    }

    private suspend fun generateUniquePurchaseEntryNo(): String {
        var candidate = nextSequence("PUR-26-")
        while (purchaseDao.countByEntryNumber(candidate) > 0) {
            candidate = nextSequence("PUR-26-")
        }
        return candidate
    }

    private suspend fun generateUniquePaymentNo(): String {
        var candidate = nextSequence("PAY-26-")
        while (purchaseDao.countPaymentByNumber(candidate) > 0) {
            candidate = nextSequence("PAY-26-")
        }
        return candidate
    }

    private suspend fun generateUniqueDebitNoteNo(): String {
        var candidate = nextSequence("DN-26-")
        while (purchaseDao.countReturnByDebitNote(candidate) > 0) {
            candidate = nextSequence("DN-26-")
        }
        return candidate
    }

    private suspend fun generateUniquePoNo(): String {
        var candidate = nextSequence("PO-26-")
        while (purchaseDao.countPoByNumber(candidate) > 0) {
            candidate = nextSequence("PO-26-")
        }
        return candidate
    }

    // ─── SUPPLIER PAYMENTS & ALLOCATIONS ─────────────────────────────────────

    suspend fun recordSupplierPayment(
        supplierId: Long,
        amountPaise: Long,
        paymentMode: String,
        referenceNumber: String,
        paymentDateMillis: Long,
        notes: String,
        recordedBy: String,
        allocations: Map<Long, Long>, // purchaseId -> allocatedPaise
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Stage3Result<PurchasePaymentEntity> = withContext(Dispatchers.IO) {
        if (amountPaise <= 0L) return@withContext Stage3Result.Error("Payment amount must be greater than zero.")
        val totalAllocated = allocations.values.sum()
        if (totalAllocated > amountPaise) {
            return@withContext Stage3Result.Error("Allocated total exceeds payment amount.")
        }

        sequenceMutex.withLock {
            try {
                val payment = database.withTransaction {
                    if (purchaseDao.countPaymentByIdempotencyKey(idempotencyKey) > 0) {
                        throw IllegalStateException("Duplicate payment prevented. This payment was already recorded.")
                    }
                    val supplier = supplierDao.getSupplierById(supplierId)
                        ?: throw IllegalStateException("Supplier not found.")
                    val payNo = generateUniquePaymentNo()
                    val unallocated = (amountPaise - totalAllocated).coerceAtLeast(0L)

                    val entity = PurchasePaymentEntity(
                        paymentNumber = payNo,
                        supplierId = supplier.id,
                        supplierName = supplier.name,
                        paymentMode = paymentMode,
                        amountPaise = amountPaise,
                        unallocatedPaise = unallocated,
                        referenceNumber = referenceNumber.trim(),
                        paymentDateMillis = paymentDateMillis,
                        notes = notes.trim(),
                        recordedBy = recordedBy,
                        idempotencyKey = idempotencyKey
                    )
                    val payId = purchaseDao.insertPayment(entity)

                    allocations.forEach { (purchaseId, allocAmt) ->
                        if (allocAmt <= 0L) return@forEach
                        val full = purchaseDao.getPurchaseFullById(purchaseId)
                            ?: throw IllegalStateException("Purchase invoice #$purchaseId not found.")
                        val inv = full.invoice
                        if (allocAmt > inv.balanceDuePaise) {
                            throw IllegalStateException(
                                "Allocation (${GstEngine.formatPaise(allocAmt)}) exceeds due balance (${GstEngine.formatPaise(inv.balanceDuePaise)}) on ${inv.purchaseEntryNumber}."
                            )
                        }
                        purchaseDao.insertAllocation(
                            SupplierPaymentAllocationEntity(
                                paymentId = payId,
                                purchaseId = inv.id,
                                allocatedAmountPaise = allocAmt
                            )
                        )
                        val newPaid = inv.amountPaidPaise + allocAmt
                        val newDue = (inv.grandTotalPaise - newPaid).coerceAtLeast(0L)
                        val newStatus = if (newDue == 0L) "PAID" else "PARTIAL"
                        purchaseDao.updatePurchase(
                            inv.copy(
                                amountPaidPaise = newPaid,
                                balanceDuePaise = newDue,
                                paymentStatus = newStatus
                            )
                        )
                    }

                    val newBal = supplier.currentBalancePaise - amountPaise
                    supplierDao.updateSupplier(supplier.copy(currentBalancePaise = newBal, updatedAt = System.currentTimeMillis()))
                    supplierDao.insertLedgerEntry(
                        SupplierLedgerEntity(
                            supplierId = supplier.id,
                            entryType = if (paymentMode == "ADVANCE" || unallocated == amountPaise) "ADVANCE" else "PAYMENT",
                            referenceNumber = payNo,
                            debitPaise = amountPaise,
                            balanceAfterPaise = newBal,
                            notes = "$paymentMode payment ${if (referenceNumber.isNotBlank()) "($referenceNumber)" else ""}".trim()
                        )
                    )
                    entity.copy(id = payId)
                }
                Stage3Result.Success(payment)
            } catch (e: Exception) {
                Stage3Result.Error(e.message ?: "Failed to record payment.")
            }
        }
    }

    // ─── PURCHASE RETURNS / DEBIT NOTES ──────────────────────────────────────

    suspend fun createPurchaseReturn(
        purchaseId: Long,
        requests: List<PurchaseReturnLineReq>,
        overallReason: String,
        supplierCreditNoteRef: String,
        refundStatus: String,
        notes: String,
        processedBy: String
    ): Stage3Result<PurchaseReturnFull> = withContext(Dispatchers.IO) {
        val activeReqs = requests.filter { it.returnQty > 0 }
        if (activeReqs.isEmpty()) return@withContext Stage3Result.Error("Select at least one item to return.")

        sequenceMutex.withLock {
            try {
                val retId = database.withTransaction {
                    val full = purchaseDao.getPurchaseFullById(purchaseId)
                        ?: throw IllegalStateException("Purchase invoice not found.")
                    val inv = full.invoice
                    val supplier = supplierDao.getSupplierById(inv.supplierId)
                        ?: throw IllegalStateException("Supplier not found.")
                    val dnNo = generateUniqueDebitNoteNo()

                    var sumTaxable = 0L
                    var sumCgst = 0L
                    var sumSgst = 0L
                    var sumIgst = 0L
                    var sumTotal = 0L
                    var sumUnits = 0
                    val returnItems = mutableListOf<PurchaseReturnItemEntity>()

                    activeReqs.forEach { req ->
                        val item = purchaseDao.getPurchaseItemById(req.purchaseItemId)
                            ?: throw IllegalStateException("Purchase item not found.")
                        val maxEligible = (item.quantity + item.freeQuantity - item.returnedQty).coerceAtLeast(0)
                        if (req.returnQty > maxEligible) {
                            throw IllegalStateException(
                                "Cannot return ${req.returnQty} of ${item.medicineName}. Max eligible remaining: $maxEligible."
                            )
                        }
                        val batch = batchDao.getBatchById(item.batchId)
                            ?: throw IllegalStateException("Batch ${item.batchNumber} not found.")
                        val availablePhysical = (batch.availableStock - batch.reservedQty).coerceAtLeast(0)
                        if (req.returnQty > availablePhysical) {
                            throw IllegalStateException(
                                "Cannot return ${req.returnQty} of ${item.medicineName} (${batch.batchNumber}). Only $availablePhysical available (rest already sold/unavailable)."
                            )
                        }

                        val taxCalc = PurchaseCalculationEngine.calculateReturnLine(
                            unitPurchasePricePaise = item.purchasePricePaise,
                            returnQty = req.returnQty,
                            gstPercent = BigDecimal(item.gstPercent.ifBlank { "0" }),
                            isInterState = inv.isInterState
                        )
                        sumTaxable += taxCalc.taxablePaise
                        sumCgst += taxCalc.cgstPaise
                        sumSgst += taxCalc.sgstPaise
                        sumIgst += taxCalc.igstPaise
                        sumTotal += taxCalc.totalPaise
                        sumUnits += req.returnQty

                        val newBatchQty = batch.availableStock - req.returnQty
                        batchDao.updateBatch(
                            batch.copy(
                                availableStock = newBatchQty,
                                batchStatus = "QUARANTINED", // Quarantined until disposition confirmed
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        purchaseDao.updatePurchaseItem(
                            item.copy(returnedQty = item.returnedQty + req.returnQty)
                        )
                        salesDao.insertStockMovement(
                            StockMovementEntity(
                                medicineId = item.medicineId,
                                batchId = batch.id,
                                batchNumber = batch.batchNumber,
                                movementType = "PURCHASE_RETURN",
                                qtyChange = -req.returnQty,
                                beforeQty = batch.availableStock,
                                afterQty = newBatchQty,
                                referenceNumber = dnNo,
                                notes = "Purchase return (${req.reason}) — quarantined pending credit note",
                                performedBy = processedBy
                            )
                        )
                        auditDao.insertLog(
                            StockAuditLogEntity(
                                medicineId = item.medicineId,
                                medicineName = item.medicineName,
                                batchId = batch.id,
                                batchNumber = batch.batchNumber,
                                actionType = "PURCHASE_RETURN",
                                previousQty = batch.availableStock,
                                newQty = newBatchQty,
                                deltaQty = -req.returnQty,
                                reason = "$dnNo: ${req.reason}",
                                performedBy = processedBy
                            )
                        )

                        returnItems.add(
                            PurchaseReturnItemEntity(
                                returnId = 0L,
                                purchaseItemId = item.id,
                                medicineId = item.medicineId,
                                batchId = batch.id,
                                medicineName = item.medicineName,
                                batchNumber = batch.batchNumber,
                                returnQty = req.returnQty,
                                unitPurchasePricePaise = item.purchasePricePaise,
                                gstPercent = item.gstPercent,
                                taxablePaise = taxCalc.taxablePaise,
                                cgstPaise = taxCalc.cgstPaise,
                                sgstPaise = taxCalc.sgstPaise,
                                igstPaise = taxCalc.igstPaise,
                                lineTotalPaise = taxCalc.totalPaise,
                                reason = req.reason
                            )
                        )
                    }

                    val rId = purchaseDao.insertPurchaseReturn(
                        PurchaseReturnEntity(
                            debitNoteNumber = dnNo,
                            purchaseId = inv.id,
                            purchaseEntryNumber = inv.purchaseEntryNumber,
                            supplierId = supplier.id,
                            supplierName = supplier.name,
                            supplierCreditNoteRef = supplierCreditNoteRef.trim(),
                            refundStatus = refundStatus,
                            reason = overallReason,
                            totalTaxablePaise = sumTaxable,
                            totalCgstPaise = sumCgst,
                            totalSgstPaise = sumSgst,
                            totalIgstPaise = sumIgst,
                            totalReturnPaise = sumTotal,
                            totalReturnedUnits = sumUnits,
                            processedBy = processedBy,
                            notes = notes.trim()
                        )
                    )
                    purchaseDao.insertPurchaseReturnItems(returnItems.map { it.copy(returnId = rId) })

                    // Update purchase invoice status (never delete original record)
                    val refreshedItems = purchaseDao.getPurchaseFullById(inv.id)?.items.orEmpty()
                    val allReturned = refreshedItems.all { it.returnedQty >= (it.quantity + it.freeQuantity) }
                    purchaseDao.updatePurchase(inv.copy(status = if (allReturned) "RETURNED" else "PARTIAL_RETURN"))

                    // Update supplier balance via Debit Note
                    val newBal = supplier.currentBalancePaise - sumTotal
                    supplierDao.updateSupplier(supplier.copy(currentBalancePaise = newBal, updatedAt = System.currentTimeMillis()))
                    supplierDao.insertLedgerEntry(
                        SupplierLedgerEntity(
                            supplierId = supplier.id,
                            entryType = "DEBIT_NOTE",
                            referenceNumber = dnNo,
                            debitPaise = sumTotal,
                            balanceAfterPaise = newBal,
                            notes = "Purchase return against ${inv.purchaseEntryNumber}: $overallReason"
                        )
                    )
                    metricsDao.insertTransaction(
                        RecentTransactionEntity(
                            invoiceRef = dnNo,
                            partyName = supplier.name,
                            txnType = "RETURN",
                            amount = GstEngine.fromPaise(sumTotal).toDouble(),
                            paymentMode = "Debit Note",
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    rId
                }
                val created = purchaseDao.observeReturnsForPurchase(purchaseId).first().first { it.purchaseReturn.id == retId }
                Stage3Result.Success(created)
            } catch (e: Exception) {
                Stage3Result.Error(e.message ?: "Purchase return failed.")
            }
        }
    }

    suspend fun updatePurchaseReturnStatus(ret: PurchaseReturnEntity, creditNoteRef: String, refundStatus: String) =
        withContext(Dispatchers.IO) {
            purchaseDao.updatePurchaseReturn(ret.copy(supplierCreditNoteRef = creditNoteRef.trim(), refundStatus = refundStatus))
        }

    // ─── PURCHASE ORDERS ─────────────────────────────────────────────────────

    suspend fun createPurchaseOrder(
        supplierId: Long,
        expectedDeliveryMillis: Long,
        lines: List<PoLineDraft>,
        notes: String,
        createdBy: String
    ): Stage3Result<PurchaseOrderFull> = withContext(Dispatchers.IO) {
        if (lines.isEmpty()) return@withContext Stage3Result.Error("Add at least one medicine to the PO.")
        sequenceMutex.withLock {
            try {
                val poId = database.withTransaction {
                    val supplier = supplierDao.getSupplierById(supplierId)
                        ?: throw IllegalStateException("Supplier not found.")
                    val poNo = generateUniquePoNo()
                    val estTotal = lines.sumOf { line ->
                        val base = BigDecimal(line.expectedPricePaise).multiply(BigDecimal(line.requestedQty))
                        val withTax = base.multiply(BigDecimal.ONE.add(line.gstPercent.divide(BigDecimal("100"), 4, RoundingMode.HALF_UP)))
                        withTax.setScale(0, RoundingMode.HALF_UP).longValueExact()
                    }
                    val id = purchaseDao.insertPurchaseOrder(
                        PurchaseOrderEntity(
                            poNumber = poNo,
                            supplierId = supplier.id,
                            supplierName = supplier.name,
                            status = "DRAFT",
                            expectedDeliveryMillis = expectedDeliveryMillis,
                            estimatedTotalPaise = estTotal,
                            notes = notes.trim(),
                            createdBy = createdBy
                        )
                    )
                    purchaseDao.insertPurchaseOrderItems(
                        lines.map { line ->
                            val base = BigDecimal(line.expectedPricePaise).multiply(BigDecimal(line.requestedQty))
                            val withTax = base.multiply(BigDecimal.ONE.add(line.gstPercent.divide(BigDecimal("100"), 4, RoundingMode.HALF_UP)))
                            PurchaseOrderItemEntity(
                                poId = id,
                                medicineId = line.medicineId,
                                medicineName = line.medicineName,
                                requestedQty = line.requestedQty,
                                expectedPricePaise = line.expectedPricePaise,
                                gstPercent = line.gstPercent.stripTrailingZeros().toPlainString(),
                                lineTotalPaise = withTax.setScale(0, RoundingMode.HALF_UP).longValueExact()
                            )
                        }
                    )
                    lines.forEach { line ->
                        controlDao.updateSuggestionStatus(line.medicineId, "PO_CREATED")
                    }
                    id
                }
                val po = purchaseDao.getPurchaseOrderFull(poId)!!
                Stage3Result.Success(po)
            } catch (e: Exception) {
                Stage3Result.Error(e.message ?: "Could not create purchase order.")
            }
        }
    }

    suspend fun updatePoStatus(po: PurchaseOrderEntity, newStatus: String, actor: String, cancelReason: String? = null) =
        withContext(Dispatchers.IO) {
            purchaseDao.updatePurchaseOrder(
                po.copy(
                    status = newStatus,
                    approvedBy = if (newStatus == "APPROVED") actor else po.approvedBy,
                    cancelReason = cancelReason ?: po.cancelReason,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }

    // ─── STOCK ADJUSTMENT & BATCH CONTROL ────────────────────────────────────

    suspend fun recordStockAdjustment(
        batchId: Long,
        medicineName: String,
        adjustmentType: String,
        adjustedQty: Int,
        reason: String,
        authorizedBy: String,
        notes: String = "",
        newBatchStatus: String? = null
    ): Stage3Result<Unit> = withContext(Dispatchers.IO) {
        if (adjustedQty < 0) return@withContext Stage3Result.Error("Adjusted quantity cannot be negative.")
        if (reason.isBlank()) return@withContext Stage3Result.Error("Reason is mandatory for stock adjustments.")
        try {
            database.withTransaction {
                val batch = batchDao.getBatchById(batchId)
                    ?: throw IllegalStateException("Batch not found.")
                val prev = batch.availableStock
                val delta = adjustedQty - prev
                val derivedStatus = newBatchStatus ?: when (adjustmentType) {
                    "DAMAGED" -> "DAMAGED"
                    "EXPIRED" -> "EXPIRED"
                    "RETURNED" -> "RETURNED"
                    else -> ExpiryClassifier.deriveBatchStatus(batch.copy(availableStock = adjustedQty))
                }
                val isClosed = derivedStatus in setOf("RETURNED") && adjustedQty == 0
                batchDao.updateBatch(
                    batch.copy(
                        availableStock = adjustedQty,
                        batchStatus = derivedStatus,
                        isDisposedOrReturned = isClosed || batch.isDisposedOrReturned,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                controlDao.insertAdjustment(
                    StockAdjustmentEntity(
                        medicineId = batch.medicineId,
                        medicineName = medicineName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        adjustmentType = adjustmentType,
                        previousQty = prev,
                        adjustedQty = adjustedQty,
                        qtyDelta = delta,
                        reason = reason.trim(),
                        authorizedBy = authorizedBy,
                        notes = notes.trim()
                    )
                )
                salesDao.insertStockMovement(
                    StockMovementEntity(
                        medicineId = batch.medicineId,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        movementType = "ADJUSTMENT_$adjustmentType",
                        qtyChange = delta,
                        beforeQty = prev,
                        afterQty = adjustedQty,
                        referenceNumber = "ADJ-${batch.batchNumber}",
                        notes = reason.trim(),
                        performedBy = authorizedBy
                    )
                )
                auditDao.insertLog(
                    StockAuditLogEntity(
                        medicineId = batch.medicineId,
                        medicineName = medicineName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        actionType = "STOCK_ADJUSTMENT_$adjustmentType",
                        previousQty = prev,
                        newQty = adjustedQty,
                        deltaQty = delta,
                        reason = reason.trim(),
                        performedBy = authorizedBy
                    )
                )
            }
            Stage3Result.Success(Unit)
        } catch (e: Exception) {
            Stage3Result.Error(e.message ?: "Stock adjustment failed.")
        }
    }

    suspend fun updateBatchStatus(
        batchId: Long,
        medicineName: String,
        newStatus: String,
        reason: String,
        authorizedBy: String
    ): Stage3Result<Unit> = withContext(Dispatchers.IO) {
        try {
            database.withTransaction {
                val batch = batchDao.getBatchById(batchId)
                    ?: throw IllegalStateException("Batch not found.")
                batchDao.updateBatch(
                    batch.copy(
                        batchStatus = newStatus,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                auditDao.insertLog(
                    StockAuditLogEntity(
                        medicineId = batch.medicineId,
                        medicineName = medicineName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        actionType = "BATCH_STATUS_$newStatus",
                        previousQty = batch.availableStock,
                        newQty = batch.availableStock,
                        deltaQty = 0,
                        reason = reason.ifBlank { "Status changed to $newStatus" },
                        performedBy = authorizedBy
                    )
                )
                if (newStatus in setOf("QUARANTINED", "SUPPLIER_RETURN")) {
                    controlDao.insertDisposal(
                        ExpiryDisposalEntity(
                            medicineId = batch.medicineId,
                            medicineName = medicineName,
                            batchId = batch.id,
                            batchNumber = batch.batchNumber,
                            expiryDateMillis = batch.expiryDateMillis,
                            disposedQty = batch.availableStock,
                            purchaseValuePaise = GstEngine.toPaise(BigDecimal.valueOf(batch.purchasePrice)) * batch.availableStock,
                            disposition = newStatus,
                            reason = reason.ifBlank { "Marked $newStatus" },
                            authorizedBy = authorizedBy
                        )
                    )
                }
            }
            Stage3Result.Success(Unit)
        } catch (e: Exception) {
            Stage3Result.Error(e.message ?: "Could not update batch status.")
        }
    }

    suspend fun recordExpiryDisposal(
        batchId: Long,
        medicineName: String,
        disposition: String,
        reason: String,
        authorizedBy: String
    ): Stage3Result<Unit> = withContext(Dispatchers.IO) {
        try {
            database.withTransaction {
                val batch = batchDao.getBatchById(batchId)
                    ?: throw IllegalStateException("Batch not found.")
                val qty = batch.availableStock
                val costValue = GstEngine.toPaise(BigDecimal.valueOf(batch.purchasePrice)) * qty
                val newQty = if (disposition == "QUARANTINED") qty else 0
                val isClosed = disposition != "QUARANTINED"
                batchDao.updateBatch(
                    batch.copy(
                        availableStock = newQty,
                        batchStatus = if (disposition == "SUPPLIER_RETURN") "RETURNED" else disposition,
                        isDisposedOrReturned = isClosed,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                controlDao.insertDisposal(
                    ExpiryDisposalEntity(
                        medicineId = batch.medicineId,
                        medicineName = medicineName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        expiryDateMillis = batch.expiryDateMillis,
                        disposedQty = qty,
                        purchaseValuePaise = costValue,
                        disposition = disposition,
                        reason = reason.ifBlank { "Expiry $disposition" },
                        authorizedBy = authorizedBy
                    )
                )
                salesDao.insertStockMovement(
                    StockMovementEntity(
                        medicineId = batch.medicineId,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        movementType = "EXPIRY_$disposition",
                        qtyChange = newQty - qty,
                        beforeQty = qty,
                        afterQty = newQty,
                        referenceNumber = "EXP-${batch.batchNumber}",
                        notes = reason.ifBlank { disposition },
                        performedBy = authorizedBy
                    )
                )
                auditDao.insertLog(
                    StockAuditLogEntity(
                        medicineId = batch.medicineId,
                        medicineName = medicineName,
                        batchId = batch.id,
                        batchNumber = batch.batchNumber,
                        actionType = "EXPIRY_$disposition",
                        previousQty = qty,
                        newQty = newQty,
                        deltaQty = newQty - qty,
                        reason = reason.ifBlank { disposition },
                        performedBy = authorizedBy
                    )
                )
            }
            Stage3Result.Success(Unit)
        } catch (e: Exception) {
            Stage3Result.Error(e.message ?: "Failed to record expiry disposition.")
        }
    }

    // ─── REORDER SUGGESTIONS ─────────────────────────────────────────────────

    suspend fun refreshReorderSuggestions(medicines: List<MedicineWithBatches>) = withContext(Dispatchers.IO) {
        val openPos = purchaseDao.observeAllPurchaseOrders().first()
            .filter { it.order.status in setOf("DRAFT", "APPROVED", "SENT", "PARTIAL_RECEIVED") }
        val suppliers = supplierDao.observeActiveSuppliers().first()

        database.withTransaction {
            medicines.forEach { mwb ->
                val med = mwb.medicine
                val currentSellable = mwb.sellableStock
                val pendingPoQty = openPos.flatMap { it.items }
                    .filter { it.medicineId == med.id }
                    .sumOf { (it.requestedQty - it.receivedQty).coerceAtLeast(0) }

                val avgDaily = BigDecimal(med.unitsSoldMonth).divide(BigDecimal("30"), 2, RoundingMode.HALF_UP)
                val lastSupplierId = mwb.activeBatches.firstNotNullOfOrNull { it.supplierId }
                val supplier = suppliers.firstOrNull { it.id == lastSupplierId } ?: suppliers.firstOrNull()
                val leadDays = supplier?.leadTimeDays ?: 2
                val safetyLeadQty = avgDaily.multiply(BigDecimal(leadDays)).setScale(0, RoundingMode.CEILING).toInt()

                if (currentSellable + pendingPoQty <= med.minStockLevel + safetyLeadQty) {
                    val target = med.preferredMaxStock.coerceAtLeast(med.minStockLevel * 2)
                    val suggested = (target - currentSellable - pendingPoQty).coerceAtLeast(10)
                    val existing = controlDao.getSuggestionForMedicine(med.id)
                    controlDao.upsertReorderSuggestion(
                        ReorderSuggestionEntity(
                            id = existing?.id ?: 0L,
                            medicineId = med.id,
                            medicineName = med.name,
                            currentStock = currentSellable,
                            minStock = med.minStockLevel,
                            maxStock = target,
                            avgDailySales = avgDaily.toPlainString(),
                            pendingPoQty = pendingPoQty,
                            suggestedQty = suggested,
                            suggestedSupplierId = supplier?.id,
                            suggestedSupplierName = supplier?.name ?: "",
                            status = existing?.status?.takeIf { it == "PO_CREATED" } ?: "OPEN",
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                }
            }
        }
    }

    suspend fun dismissSuggestion(medicineId: Long) = withContext(Dispatchers.IO) {
        controlDao.updateSuggestionStatus(medicineId, "DISMISSED")
    }
}
