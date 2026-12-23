package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerLedgerEntryEntity
import com.example.data.local.InvoiceSequenceEntity
import com.example.data.local.SalesInvoiceEntity
import com.example.data.local.SalesInvoiceFull
import com.example.data.local.SalesInvoiceItemEntity
import com.example.data.local.SalesPaymentEntity
import com.example.data.local.SalesReturnEntity
import com.example.data.local.SalesReturnFull
import com.example.data.local.SalesReturnItemEntity
import com.example.data.local.StockAuditLogEntity
import com.example.data.local.StockMovementEntity
import com.example.data.local.TaxBreakdownEntity
import com.example.domain.GstEngine
import com.example.domain.GstInvoiceCalculation
import com.example.domain.PaymentMode
import com.example.domain.PharmacyFormatters
import com.example.domain.ReturnCondition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.example.data.local.CloudSyncRecordEntity
import com.example.domain.Stage7Constants
import java.math.BigDecimal
import java.util.UUID

data class PaymentSplitInput(
    val mode: PaymentMode,
    val amountPaise: Long,
    val receivedPaise: Long = amountPaise,
    val referenceNumber: String = ""
)

data class ReturnLineRequest(
    val invoiceItemId: Long,
    val returnQty: Int,
    val condition: ReturnCondition
)

sealed class CheckoutResult {
    data class Success(val invoiceFull: SalesInvoiceFull) : CheckoutResult()
    data class Error(val message: String) : CheckoutResult()
}

sealed class ReturnResult {
    data class Success(val creditNoteNumber: String, val refundPaise: Long) : ReturnResult()
    data class Error(val message: String) : ReturnResult()
}

class BillingRepository(private val database: AppDatabase) {
    private val customerDao = database.customerDao()
    private val sequenceDao = database.invoiceSequenceDao()
    private val salesDao = database.salesDao()
    private val batchDao = database.batchDao()
    private val auditDao = database.auditLogDao()
    private val metricsDao = database.metricsDao()
    private val settingsDao = database.settingsDao()
    private val customerStage4Dao = database.customerStage4Dao()

    // In-process mutex prevents duplicate concurrent checkouts from racing sequence or stock
    private val checkoutMutex = Mutex()

    val customers: Flow<List<CustomerEntity>> = customerDao.observeCustomers()
    val allInvoices: Flow<List<SalesInvoiceFull>> = salesDao.observeAllInvoices()
    val allReturns: Flow<List<SalesReturnFull>> = salesDao.observeAllReturns()
    val stockMovements: Flow<List<StockMovementEntity>> = salesDao.observeStockMovements()

    fun observeInvoice(invoiceId: Long): Flow<SalesInvoiceFull?> = salesDao.observeInvoiceById(invoiceId)
    fun observeReturnsForInvoice(invoiceId: Long): Flow<List<SalesReturnFull>> = salesDao.observeReturnsForInvoice(invoiceId)

    suspend fun ensureStage2Seeded() = withContext(Dispatchers.IO) {
        if (customerDao.countCustomers() == 0) {
            customerDao.insertCustomer(
                CustomerEntity(
                    name = "Walk-in Customer",
                    mobile = "",
                    stateName = "Maharashtra",
                    isWalkIn = true
                )
            )
            customerDao.insertCustomer(
                CustomerEntity(
                    name = "Ramesh Kulkarni",
                    mobile = "9822014521",
                    address = "Kothrud, Pune",
                    stateName = "Maharashtra",
                    outstandingBalancePaise = 42000L,
                    totalPurchasesPaise = 384200L
                )
            )
            customerDao.insertCustomer(
                CustomerEntity(
                    name = "Priya Deshmukh",
                    mobile = "9765432109",
                    address = "Baner Road, Pune",
                    stateName = "Maharashtra",
                    totalPurchasesPaise = 512650L
                )
            )
            customerDao.insertCustomer(
                CustomerEntity(
                    name = "Apex Clinic (Inter-State)",
                    mobile = "9819001122",
                    address = "CG Road, Ahmedabad",
                    stateName = "Gujarat",
                    gstin = "24AAECA1234F1Z5",
                    outstandingBalancePaise = 125000L,
                    totalPurchasesPaise = 945000L
                )
            )
        }
        val settings = settingsDao.getSettingsOnce()
        val prefix = settings?.invoicePrefix?.ifBlank { "MCP-26-" } ?: "MCP-26-"
        if (sequenceDao.getSequence(prefix) == null) {
            sequenceDao.upsertSequence(InvoiceSequenceEntity(prefixKey = prefix, lastNumber = 1042L))
        }
        if (sequenceDao.getSequence("CN-26-") == null) {
            sequenceDao.upsertSequence(InvoiceSequenceEntity(prefixKey = "CN-26-", lastNumber = 100L))
        }
    }

    suspend fun saveCustomer(customer: CustomerEntity): Long = withContext(Dispatchers.IO) {
        if (customer.id == 0L) customerDao.insertCustomer(customer)
        else {
            customerDao.updateCustomer(customer)
            customer.id
        }
    }

    /**
     * Atomically validates stock & batch expiry, generates a unique invoice number,
     * creates the invoice + items + tax breakdown + payments, deducts batch stock,
     * writes StockMovement + StockAuditLog + RecentTransaction, and updates customer ledger.
     */
    suspend fun completeCheckout(
        calculation: GstInvoiceCalculation,
        customer: CustomerEntity?,
        placeOfSupply: String,
        payments: List<PaymentSplitInput>,
        invoiceTemplate: String,
        cashierName: String,
        notes: String = "",
        todayMillisForExpiryCheck: Long = PharmacyFormatters.startOfTodayMillis(),
        branchId: Long = 1L
    ): CheckoutResult = withContext(Dispatchers.IO) {
        checkoutMutex.withLock {
            if (calculation.lines.isEmpty()) {
                return@withLock CheckoutResult.Error("Cart is empty. Add at least one medicine.")
            }

            try {
                val createdId = database.withTransaction {
                    val stage7Dao = database.stage7Dao()
                    val branch = stage7Dao.getBranchById(branchId)
                    val branchSettings = stage7Dao.getBranchSettings(branchId)
                    val resolvedBranchId = branch?.id ?: branchId
                    val branchCode = branch?.branchCode ?: Stage7Constants.DEFAULT_BRANCH_CODE

                    // 1. Validate every batch exists, belongs to this branch, is active, NOT expired, and has sufficient stock
                    val resolvedBatches = calculation.lines.map { line ->
                        val batch = batchDao.getBatchById(line.input.batchId)
                            ?: throw IllegalStateException("Batch ${line.input.batchNumber} no longer exists.")
                        if (branch != null && batch.branchId != resolvedBranchId) {
                            throw IllegalStateException(
                                "Branch Isolation Block: Batch ${batch.batchNumber} does not belong to ${branch.branchName}."
                            )
                        }
                        if (batch.isDisposedOrReturned) {
                            throw IllegalStateException("Batch ${batch.batchNumber} is disposed/returned and unavailable.")
                        }
                        if (batch.batchStatus in setOf("QUARANTINED", "DAMAGED", "RETURNED", "EXPIRED")) {
                            throw IllegalStateException("Safety Block: ${line.input.medicineName} (${batch.batchNumber}) is ${batch.batchStatus} and cannot be sold.")
                        }
                        if (batch.expiryDateMillis < todayMillisForExpiryCheck) {
                            throw IllegalStateException("Safety Block: ${line.input.medicineName} (${batch.batchNumber}) is EXPIRED.")
                        }
                        if (line.input.quantity <= 0) {
                            throw IllegalStateException("Quantity for ${line.input.medicineName} must be greater than zero.")
                        }
                        val freeToSell = (batch.availableStock - batch.reservedQty).coerceAtLeast(0)
                        if (freeToSell < line.input.quantity) {
                            throw IllegalStateException(
                                "Insufficient sellable stock for ${line.input.medicineName} (${batch.batchNumber}). Available: $freeToSell"
                            )
                        }
                        batch to line
                    }

                    // 2. Allocate unique per-branch invoice number safely
                    val settings = settingsDao.getSettingsOnce()
                    val prefix = if (resolvedBranchId == 1L) {
                        settings?.invoicePrefix?.ifBlank { "MCP-26-" } ?: "MCP-26-"
                    } else {
                        branchSettings?.invoicePrefix?.ifBlank { "MCP-$branchCode-" } ?: "MCP-$branchCode-"
                    }
                    val seqKey = if (resolvedBranchId == 1L) {
                        prefix
                    } else {
                        Stage7Constants.branchSequenceKey(branchCode, prefix)
                    }
                    val seq = sequenceDao.getSequence(seqKey)
                        ?: InvoiceSequenceEntity(prefixKey = seqKey, lastNumber = 1000L)
                    var nextNum = seq.lastNumber + 1
                    var candidateNo = "$prefix$nextNum"
                    while (salesDao.countByInvoiceNumber(candidateNo) > 0) {
                        nextNum += 1
                        candidateNo = "$prefix$nextNum"
                    }
                    sequenceDao.upsertSequence(seq.copy(lastNumber = nextNum, updatedAt = System.currentTimeMillis()))

                    // 3. Determine payment totals (exclude CREDIT from actual collected cash)
                    val grandTotalPaise = calculation.grandTotalPaise
                    val collectedPaise = payments
                        .filter { it.mode != PaymentMode.CREDIT }
                        .sumOf { it.amountPaise }
                        .coerceAtMost(grandTotalPaise)
                    val balanceDuePaise = (grandTotalPaise - collectedPaise).coerceAtLeast(0L)

                    val paymentStatus = when {
                        balanceDuePaise == 0L -> "PAID"
                        collectedPaise == 0L -> "CREDIT"
                        else -> "PARTIAL"
                    }
                    val primaryMode = when {
                        payments.size > 1 -> "SPLIT"
                        payments.isNotEmpty() -> payments.first().mode.name
                        else -> PaymentMode.CREDIT.name
                    }

                    // 4. Create SalesInvoice
                    val invoice = SalesInvoiceEntity(
                        invoiceNumber = candidateNo,
                        customerId = customer?.takeIf { !it.isWalkIn }?.id,
                        customerName = customer?.name ?: "Walk-in Customer",
                        customerMobile = customer?.mobile ?: "",
                        customerAddress = customer?.address ?: "",
                        customerGstin = customer?.gstin ?: "",
                        placeOfSupply = placeOfSupply.ifBlank { settings?.stateName ?: "Maharashtra" },
                        isInterState = calculation.isInterState,
                        pricingMode = calculation.pricingMode.name,
                        totalItems = calculation.totalItems,
                        totalQuantity = calculation.totalQuantity,
                        subtotalTaxablePaise = calculation.taxableSubtotalPaise,
                        itemDiscountTotalPaise = calculation.itemDiscountTotalPaise,
                        invoiceDiscountPercent = calculation.invoiceDiscountPercent.stripTrailingZeros().toPlainString(),
                        invoiceDiscountPaise = calculation.invoiceDiscountPaise,
                        cgstTotalPaise = calculation.cgstTotalPaise,
                        sgstTotalPaise = calculation.sgstTotalPaise,
                        igstTotalPaise = calculation.igstTotalPaise,
                        taxTotalPaise = calculation.taxTotalPaise,
                        preRoundTotalPaise = calculation.preRoundTotalPaise,
                        roundOffPaise = calculation.roundOffPaise,
                        grandTotalPaise = grandTotalPaise,
                        amountPaidPaise = collectedPaise,
                        balanceDuePaise = balanceDuePaise,
                        paymentStatus = paymentStatus,
                        primaryPaymentMode = primaryMode,
                        invoiceTemplate = invoiceTemplate,
                        cashierName = cashierName,
                        status = "COMPLETED",
                        notes = notes,
                        branchId = resolvedBranchId,
                        syncUuid = UUID.randomUUID().toString()
                    )
                    val invoiceId = salesDao.insertInvoice(invoice)

                    // 5. Insert Invoice Items
                    val itemEntities = resolvedBatches.map { (_, line) ->
                        SalesInvoiceItemEntity(
                            invoiceId = invoiceId,
                            medicineId = line.input.medicineId,
                            batchId = line.input.batchId,
                            medicineName = line.input.medicineName,
                            genericName = line.input.genericName,
                            hsnCode = line.input.hsnCode,
                            batchNumber = line.input.batchNumber,
                            expiryDateMillis = line.input.expiryDateMillis,
                            quantity = line.input.quantity,
                            mrpPaise = GstEngine.toPaise(line.input.mrp),
                            originalPricePaise = GstEngine.toPaise(line.input.originalSellingPrice),
                            sellingPricePaise = GstEngine.toPaise(line.input.sellingPrice),
                            priceOverrideReason = line.input.priceOverrideReason,
                            discountPercent = line.input.discountPercent.stripTrailingZeros().toPlainString(),
                            discountPaise = line.discountPaise,
                            gstPercent = line.input.gstPercent.stripTrailingZeros().toPlainString(),
                            taxableValuePaise = line.taxablePaise,
                            cgstPaise = line.cgstPaise,
                            sgstPaise = line.sgstPaise,
                            igstPaise = line.igstPaise,
                            lineTotalPaise = line.lineTotalPaise,
                            pricingMode = calculation.pricingMode.name
                        )
                    }
                    salesDao.insertItems(itemEntities)

                    // 6. Insert Tax Breakdown rows
                    val taxEntities = calculation.taxGroups.map { tg ->
                        TaxBreakdownEntity(
                            invoiceId = invoiceId,
                            hsnCode = tg.hsnCode,
                            gstPercent = tg.gstPercent.stripTrailingZeros().toPlainString(),
                            taxableAmountPaise = GstEngine.toPaise(tg.taxableAmount),
                            cgstAmountPaise = GstEngine.toPaise(tg.cgstAmount),
                            sgstAmountPaise = GstEngine.toPaise(tg.sgstAmount),
                            igstAmountPaise = GstEngine.toPaise(tg.igstAmount),
                            totalTaxPaise = GstEngine.toPaise(tg.totalTax)
                        )
                    }
                    salesDao.insertTaxBreakdowns(taxEntities)

                    // 7. Record payments
                    val paymentEntities = payments
                        .filter { it.amountPaise > 0L }
                        .map { p ->
                            val change = if (p.mode == PaymentMode.CASH && p.receivedPaise > p.amountPaise) {
                                p.receivedPaise - p.amountPaise
                            } else 0L
                            SalesPaymentEntity(
                                invoiceId = invoiceId,
                                paymentMode = p.mode.name,
                                amountPaise = p.amountPaise,
                                receivedAmountPaise = p.receivedPaise,
                                changeReturnedPaise = change,
                                referenceNumber = p.referenceNumber.trim(),
                                recordedBy = cashierName
                            )
                        }
                    if (paymentEntities.isNotEmpty()) {
                        salesDao.insertPayments(paymentEntities)
                    }

                    // 8. Deduct stock + record StockMovement + Stage 1 AuditLog
                    resolvedBatches.forEach { (batch, line) ->
                        val beforeQty = batch.availableStock
                        val afterQty = beforeQty - line.input.quantity
                        batchDao.updateBatch(
                            batch.copy(availableStock = afterQty, updatedAt = System.currentTimeMillis())
                        )
                        salesDao.insertStockMovement(
                            StockMovementEntity(
                                medicineId = line.input.medicineId,
                                batchId = batch.id,
                                batchNumber = batch.batchNumber,
                                movementType = "SALE",
                                qtyChange = -line.input.quantity,
                                beforeQty = beforeQty,
                                afterQty = afterQty,
                                referenceNumber = candidateNo,
                                notes = "Sold on invoice $candidateNo",
                                performedBy = cashierName,
                                branchId = resolvedBranchId,
                                syncUuid = UUID.randomUUID().toString()
                            )
                        )
                        auditDao.insertLog(
                            StockAuditLogEntity(
                                medicineId = line.input.medicineId,
                                medicineName = line.input.medicineName,
                                batchId = batch.id,
                                batchNumber = batch.batchNumber,
                                actionType = "STOCK_DEDUCTED",
                                previousQty = beforeQty,
                                newQty = afterQty,
                                deltaQty = -line.input.quantity,
                                reason = "Billed on GST Invoice $candidateNo",
                                performedBy = cashierName
                            )
                        )
                    }

                    // 9. Update customer ledger (if registered non-walk-in customer)
                    if (customer != null && !customer.isWalkIn) {
                        customerDao.adjustCustomerLedger(
                            customerId = customer.id,
                            deltaDue = balanceDuePaise,
                            deltaPurchases = grandTotalPaise
                        )
                        val refreshed = customerDao.getCustomerById(customer.id)
                        customerStage4Dao.insertLedgerEntry(
                            CustomerLedgerEntryEntity(
                                customerId = customer.id,
                                entryType = "SALE",
                                referenceNumber = candidateNo,
                                debitPaise = balanceDuePaise,
                                creditPaise = 0L,
                                balanceAfterPaise = refreshed?.outstandingBalancePaise ?: (customer.outstandingBalancePaise + balanceDuePaise),
                                notes = "Invoice $candidateNo (Total ${GstEngine.formatPaise(grandTotalPaise)}, Paid ${GstEngine.formatPaise(collectedPaise)})"
                            )
                        )
                    }

                    // 10. Push into Stage 1 Recent Transactions feed
                    metricsDao.insertTransaction(
                        com.example.data.local.RecentTransactionEntity(
                            invoiceRef = candidateNo,
                            partyName = customer?.name ?: "Walk-in Customer",
                            txnType = "SALE",
                            amount = GstEngine.fromPaise(grandTotalPaise).toDouble(),
                            paymentMode = primaryMode,
                            timestamp = System.currentTimeMillis()
                        )
                    )

                    // 11. Queue idempotent offline cloud sync record (never blocks billing)
                    val syncPayload = "{\"invoiceNumber\":\"$candidateNo\",\"branchCode\":\"$branchCode\",\"grandTotalPaise\":$grandTotalPaise,\"paymentStatus\":\"$paymentStatus\"}"
                    stage7Dao.insertSyncRecordIgnore(
                        CloudSyncRecordEntity(
                            orgId = branch?.orgId ?: 1L,
                            branchId = resolvedBranchId,
                            branchCode = branchCode,
                            entityType = "SALES_INVOICE",
                            entityKey = candidateNo,
                            idempotencyKey = "INV:${invoice.syncUuid}",
                            operation = "CREATE",
                            payloadJson = syncPayload,
                            payloadHash = Stage7Constants.sha256Hex(syncPayload),
                            clientVersion = 1,
                            syncStatus = "PENDING"
                        )
                    )

                    invoiceId
                }

                val full = salesDao.getInvoiceFullById(createdId)
                    ?: return@withLock CheckoutResult.Error("Failed to reload created invoice.")
                CheckoutResult.Success(full)
            } catch (e: Exception) {
                CheckoutResult.Error(e.message ?: "Checkout failed and was rolled back.")
            }
        }
    }

    /**
     * Collects a follow-up payment on a CREDIT / PARTIAL invoice.
     */
    suspend fun recordAdditionalPayment(
        invoiceId: Long,
        mode: PaymentMode,
        amountPaise: Long,
        referenceNumber: String,
        recordedBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        checkoutMutex.withLock {
            try {
                database.withTransaction {
                    val full = salesDao.getInvoiceFullById(invoiceId)
                        ?: throw IllegalStateException("Invoice not found.")
                    val inv = full.invoice
                    if (inv.status == "CANCELLED") throw IllegalStateException("Cannot add payment to cancelled invoice.")
                    if (amountPaise <= 0L) throw IllegalStateException("Payment amount must be greater than zero.")
                    val applied = amountPaise.coerceAtMost(inv.balanceDuePaise)
                    val newPaid = inv.amountPaidPaise + applied
                    val newBalance = (inv.grandTotalPaise - newPaid).coerceAtLeast(0L)
                    val newStatus = if (newBalance == 0L) "PAID" else "PARTIAL"

                    salesDao.insertPayment(
                        SalesPaymentEntity(
                            invoiceId = invoiceId,
                            paymentMode = mode.name,
                            amountPaise = applied,
                            receivedAmountPaise = amountPaise,
                            changeReturnedPaise = (amountPaise - applied).coerceAtLeast(0L),
                            referenceNumber = referenceNumber.trim(),
                            recordedBy = recordedBy
                        )
                    )
                    salesDao.updateInvoice(
                        inv.copy(
                            amountPaidPaise = newPaid,
                            balanceDuePaise = newBalance,
                            paymentStatus = newStatus
                        )
                    )
                    inv.customerId?.let { cid ->
                        customerDao.adjustCustomerLedger(cid, deltaDue = -applied, deltaPurchases = 0L)
                        val refreshed = customerDao.getCustomerById(cid)
                        customerStage4Dao.insertLedgerEntry(
                            CustomerLedgerEntryEntity(
                                customerId = cid,
                                entryType = "PAYMENT",
                                referenceNumber = inv.invoiceNumber,
                                debitPaise = 0L,
                                creditPaise = applied,
                                balanceAfterPaise = refreshed?.outstandingBalancePaise ?: 0L,
                                notes = "Follow-up ${mode.name} payment on ${inv.invoiceNumber}"
                            )
                        )
                    }
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }

    /**
     * Atomic Sales Return + Credit Note workflow.
     * Enforces: returnQty <= (soldQty - returnedQty)
     * Enforces: NEVER restores expired or damaged products to saleable inventory.
     */
    suspend fun processSalesReturn(
        invoiceId: Long,
        requests: List<ReturnLineRequest>,
        reason: String,
        refundMode: String,
        processedBy: String
    ): ReturnResult = withContext(Dispatchers.IO) {
        checkoutMutex.withLock {
            val activeRequests = requests.filter { it.returnQty > 0 }
            if (activeRequests.isEmpty()) {
                return@withLock ReturnResult.Error("Select at least one item quantity to return.")
            }

            try {
                val (cnNumber, totalRefund) = database.withTransaction {
                    val full = salesDao.getInvoiceFullById(invoiceId)
                        ?: throw IllegalStateException("Original invoice not found.")
                    val inv = full.invoice
                    if (inv.status == "CANCELLED") {
                        throw IllegalStateException("Cannot return items from a cancelled invoice.")
                    }

                    val seq = sequenceDao.getSequence("CN-26-")
                        ?: InvoiceSequenceEntity(prefixKey = "CN-26-", lastNumber = 100L)
                    val nextNum = seq.lastNumber + 1
                    val creditNoteNo = "CN-26-$nextNum"
                    sequenceDao.upsertSequence(seq.copy(lastNumber = nextNum, updatedAt = System.currentTimeMillis()))

                    var totalRefundPaise = 0L
                    var restoredUnits = 0
                    var damagedOrExpiredUnits = 0
                    val returnItemsDraft = mutableListOf<SalesReturnItemEntity>()

                    activeRequests.forEach { req ->
                        val origItem = salesDao.getItemById(req.invoiceItemId)
                            ?: throw IllegalStateException("Invoice line item not found.")
                        val eligibleQty = origItem.quantity - origItem.returnedQty
                        if (req.returnQty > eligibleQty) {
                            throw IllegalStateException(
                                "Return qty (${req.returnQty}) exceeds eligible qty ($eligibleQty) for ${origItem.medicineName}."
                            )
                        }

                        val refundLinePaise = GstEngine.calculateReturnRefundPaise(
                            lineTotalPaise = origItem.lineTotalPaise,
                            originalQty = origItem.quantity,
                            returnQty = req.returnQty
                        )
                        totalRefundPaise += refundLinePaise

                        val batch = batchDao.getBatchById(origItem.batchId)
                        val isBatchExpired = batch != null && PharmacyFormatters.daysUntil(batch.expiryDateMillis) < 0
                        val canRestore = req.condition == ReturnCondition.RESELLABLE && batch != null && !isBatchExpired

                        if (canRestore && batch != null) {
                            val before = batch.availableStock
                            val after = before + req.returnQty
                            batchDao.updateBatch(
                                batch.copy(availableStock = after, updatedAt = System.currentTimeMillis())
                            )
                            salesDao.insertStockMovement(
                                StockMovementEntity(
                                    medicineId = origItem.medicineId,
                                    batchId = batch.id,
                                    batchNumber = batch.batchNumber,
                                    movementType = "SALE_RETURN",
                                    qtyChange = req.returnQty,
                                    beforeQty = before,
                                    afterQty = after,
                                    referenceNumber = creditNoteNo,
                                    notes = "Resellable return against ${inv.invoiceNumber}: $reason",
                                    performedBy = processedBy
                                )
                            )
                            auditDao.insertLog(
                                StockAuditLogEntity(
                                    medicineId = origItem.medicineId,
                                    medicineName = origItem.medicineName,
                                    batchId = batch.id,
                                    batchNumber = batch.batchNumber,
                                    actionType = "STOCK_ADDED",
                                    previousQty = before,
                                    newQty = after,
                                    deltaQty = req.returnQty,
                                    reason = "Credit Note $creditNoteNo ($reason)",
                                    performedBy = processedBy
                                )
                            )
                            restoredUnits += req.returnQty
                        } else {
                            damagedOrExpiredUnits += req.returnQty
                            auditDao.insertLog(
                                StockAuditLogEntity(
                                    medicineId = origItem.medicineId,
                                    medicineName = origItem.medicineName,
                                    batchId = origItem.batchId,
                                    batchNumber = origItem.batchNumber,
                                    actionType = "EXPIRED_DISPOSAL",
                                    previousQty = 0,
                                    newQty = 0,
                                    deltaQty = 0,
                                    reason = "Return ${req.condition.label} (NOT restored to stock) • $creditNoteNo",
                                    performedBy = processedBy
                                )
                            )
                        }

                        salesDao.updateItem(origItem.copy(returnedQty = origItem.returnedQty + req.returnQty))
                        returnItemsDraft.add(
                            SalesReturnItemEntity(
                                returnId = 0L,
                                invoiceItemId = origItem.id,
                                medicineId = origItem.medicineId,
                                batchId = origItem.batchId,
                                medicineName = origItem.medicineName,
                                batchNumber = origItem.batchNumber,
                                returnQty = req.returnQty,
                                refundPaise = refundLinePaise,
                                condition = if (isBatchExpired) ReturnCondition.EXPIRED.name else req.condition.name,
                                restoredToStock = canRestore
                            )
                        )
                    }

                    val returnId = salesDao.insertReturn(
                        SalesReturnEntity(
                            creditNoteNumber = creditNoteNo,
                            invoiceId = invoiceId,
                            invoiceNumber = inv.invoiceNumber,
                            customerId = inv.customerId,
                            customerName = inv.customerName,
                            reason = reason.ifBlank { "Customer return" },
                            refundMode = refundMode,
                            totalRefundPaise = totalRefundPaise,
                            restoredUnits = restoredUnits,
                            damagedOrExpiredUnits = damagedOrExpiredUnits,
                            processedBy = processedBy
                        )
                    )
                    salesDao.insertReturnItems(returnItemsDraft.map { it.copy(returnId = returnId) })

                    // Update invoice return status
                    val updatedFull = salesDao.getInvoiceFullById(invoiceId)!!
                    val allFullyReturned = updatedFull.items.all { it.returnedQty >= it.quantity }
                    salesDao.updateInvoice(
                        inv.copy(
                            status = if (allFullyReturned) "RETURNED" else "PARTIAL_RETURN",
                            paymentStatus = if (allFullyReturned) "RETURNED" else inv.paymentStatus
                        )
                    )

                    if (inv.customerId != null && inv.balanceDuePaise > 0L) {
                        val reduceDue = totalRefundPaise.coerceAtMost(inv.balanceDuePaise)
                        customerDao.adjustCustomerLedger(inv.customerId, deltaDue = -reduceDue, deltaPurchases = 0L)
                        val refreshed = customerDao.getCustomerById(inv.customerId)
                        customerStage4Dao.insertLedgerEntry(
                            CustomerLedgerEntryEntity(
                                customerId = inv.customerId,
                                entryType = "RETURN",
                                referenceNumber = creditNoteNo,
                                debitPaise = 0L,
                                creditPaise = reduceDue,
                                balanceAfterPaise = refreshed?.outstandingBalancePaise ?: 0L,
                                notes = "Sales return $creditNoteNo against ${inv.invoiceNumber}"
                            )
                        )
                    }

                    metricsDao.insertTransaction(
                        com.example.data.local.RecentTransactionEntity(
                            invoiceRef = creditNoteNo,
                            partyName = inv.customerName,
                            txnType = "RETURN",
                            amount = GstEngine.fromPaise(totalRefundPaise).toDouble(),
                            paymentMode = refundMode,
                            timestamp = System.currentTimeMillis()
                        )
                    )

                    creditNoteNo to totalRefundPaise
                }
                ReturnResult.Success(cnNumber, totalRefund)
            } catch (e: Exception) {
                ReturnResult.Error(e.message ?: "Sales return failed.")
            }
        }
    }

    /**
     * Never silently deletes an invoice. Cancels with audit reason and restores unexpired batch stock.
     */
    suspend fun cancelInvoice(
        invoiceId: Long,
        reason: String,
        cancelledBy: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        checkoutMutex.withLock {
            try {
                database.withTransaction {
                    val full = salesDao.getInvoiceFullById(invoiceId)
                        ?: throw IllegalStateException("Invoice not found.")
                    val inv = full.invoice
                    if (inv.status == "CANCELLED") {
                        throw IllegalStateException("Invoice is already cancelled.")
                    }

                    full.items.forEach { item ->
                        val qtyToRestore = (item.quantity - item.returnedQty).coerceAtLeast(0)
                        if (qtyToRestore > 0) {
                            val batch = batchDao.getBatchById(item.batchId)
                            if (batch != null && PharmacyFormatters.daysUntil(batch.expiryDateMillis) >= 0) {
                                val before = batch.availableStock
                                val after = before + qtyToRestore
                                batchDao.updateBatch(batch.copy(availableStock = after, updatedAt = System.currentTimeMillis()))
                                salesDao.insertStockMovement(
                                    StockMovementEntity(
                                        medicineId = item.medicineId,
                                        batchId = batch.id,
                                        batchNumber = batch.batchNumber,
                                        movementType = "SALE_CANCEL",
                                        qtyChange = qtyToRestore,
                                        beforeQty = before,
                                        afterQty = after,
                                        referenceNumber = inv.invoiceNumber,
                                        notes = "Invoice cancelled: $reason",
                                        performedBy = cancelledBy
                                    )
                                )
                            }
                        }
                    }

                    salesDao.updateInvoice(
                        inv.copy(
                            status = "CANCELLED",
                            paymentStatus = "CANCELLED",
                            cancelReason = reason.ifBlank { "Cancelled by admin" },
                            cancelledBy = cancelledBy,
                            balanceDuePaise = 0L
                        )
                    )

                    if (inv.customerId != null && inv.balanceDuePaise > 0L) {
                        customerDao.adjustCustomerLedger(inv.customerId, deltaDue = -inv.balanceDuePaise, deltaPurchases = 0L)
                        val refreshed = customerDao.getCustomerById(inv.customerId)
                        customerStage4Dao.insertLedgerEntry(
                            CustomerLedgerEntryEntity(
                                customerId = inv.customerId,
                                entryType = "CANCEL",
                                referenceNumber = inv.invoiceNumber,
                                debitPaise = 0L,
                                creditPaise = inv.balanceDuePaise,
                                balanceAfterPaise = refreshed?.outstandingBalancePaise ?: 0L,
                                notes = "Invoice cancelled: $reason"
                            )
                        )
                    }
                }
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
    }
}
