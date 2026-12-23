package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.SupplierEntity
import com.example.data.repository.BillingRepository
import com.example.data.repository.CheckoutResult
import com.example.data.repository.PaymentSplitInput
import com.example.data.repository.PoLineDraft
import com.example.data.repository.PurchaseRepository
import com.example.data.repository.PurchaseReturnLineReq
import com.example.data.repository.Stage3Result
import com.example.domain.CartLineInput
import com.example.domain.DetailedExpiryBucket
import com.example.domain.ExpiryClassifier
import com.example.domain.GstEngine
import com.example.domain.InventoryValuationEngine
import com.example.domain.PaymentMode
import com.example.domain.PricingMode
import com.example.domain.PurchaseCalculationEngine
import com.example.domain.PurchaseLineInput
import com.example.domain.RolePermissions
import com.example.domain.ValuationMethod
import com.example.utils.Stage3ReportGenerator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage3RobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var purchaseRepo: PurchaseRepository
    private lateinit var billingRepo: BillingRepository

    private var med1Id: Long = 0L
    private var med2Id: Long = 0L
    private var supplierId: Long = 0L
    private lateinit var customer: CustomerEntity

    private val dayMs = 86_400_000L
    private val today = ExpiryClassifier.startOfToday()

    @Before
    fun setup() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        purchaseRepo = PurchaseRepository(db)
        billingRepo = BillingRepository(db)

        db.settingsDao().upsertSettings(PharmacySettingsEntity(stateName = "Maharashtra"))
        med1Id = db.medicineDao().insertMedicine(
            MedicineEntity(
                name = "Augmentin 625 Duo",
                genericName = "Amoxicillin + Clavulanic Acid",
                brandName = "Augmentin",
                manufacturer = "GSK",
                category = "Antibiotics",
                composition = "500mg + 125mg",
                strength = "625mg",
                dosageForm = "Tablet",
                packSize = "10 Tabs",
                hsnCode = "3004",
                defaultGstPercent = 12.0,
                barcode = "8901526204011",
                minStockLevel = 20,
                preferredMaxStock = 100,
                rackNumber = "B2",
                prescriptionRequired = true,
                scheduleType = "H1",
                unitsSoldMonth = 60
            )
        )
        med2Id = db.medicineDao().insertMedicine(
            MedicineEntity(
                name = "Pan-D Capsule",
                genericName = "Pantoprazole + Domperidone",
                brandName = "Pan-D",
                manufacturer = "Alkem",
                category = "Capsules",
                composition = "40mg + 30mg",
                strength = "70mg",
                dosageForm = "Capsule",
                packSize = "15 Caps",
                hsnCode = "3004",
                defaultGstPercent = 12.0,
                barcode = "8904091112345",
                minStockLevel = 15,
                preferredMaxStock = 80,
                rackNumber = "A3",
                prescriptionRequired = true,
                scheduleType = "H",
                unitsSoldMonth = 30
            )
        )
        val supRes = purchaseRepo.saveSupplier(
            SupplierEntity(
                name = "Sahyadri Pharma",
                companyName = "Sahyadri Healthcare Pvt Ltd",
                contactPerson = "Rajesh",
                mobile = "9822011223",
                city = "Pune",
                stateName = "Maharashtra",
                gstin = "27AABCS4412D1Z8",
                openingBalancePaise = 0L,
                currentBalancePaise = 0L,
                leadTimeDays = 3
            )
        )
        supplierId = (supRes as Stage3Result.Success).data

        val custId = db.customerDao().insertCustomer(
            CustomerEntity(
                name = "Walk-in Customer",
                mobile = "0000000000",
                address = "Local",
                stateName = "Maharashtra",
                isWalkIn = true
            )
        )
        customer = db.customerDao().getCustomerById(custId)!!
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun test01_purchaseCalculationEngine_intraAndInterStateWithFreeQty() {
        val line = PurchaseLineInput(
            tempId = 1L,
            medicineId = med1Id,
            medicineName = "Augmentin 625",
            manufacturer = "GSK",
            hsnCode = "3004",
            batchNumber = "AUG1",
            mfgDateMillis = today - 30 * dayMs,
            expiryDateMillis = today + 300 * dayMs,
            quantity = 10,
            freeQuantity = 2,
            purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("150.00"),
            sellingPrice = BigDecimal("135.00"),
            discountPercent = BigDecimal("10"),
            gstPercent = BigDecimal("12")
        )
        val intra = PurchaseCalculationEngine.calculate(listOf(line), isInterState = false)
        assertEquals(100000L, intra.lines.first().grossPaise)
        assertEquals(10000L, intra.lines.first().discountPaise)
        assertEquals(90000L, intra.subtotalTaxablePaise)
        assertEquals(5400L, intra.cgstTotalPaise)
        assertEquals(5400L, intra.sgstTotalPaise)
        assertEquals(0L, intra.igstTotalPaise)
        assertEquals(100800L, intra.grandTotalPaise)
        // Effective unit cost spreads taxable ₹900 across 10 paid + 2 free = 12 units = ₹75.00
        assertEquals(7500L, intra.lines.first().effectiveUnitCostPaise)

        val inter = PurchaseCalculationEngine.calculate(listOf(line), isInterState = true)
        assertEquals(0L, inter.cgstTotalPaise)
        assertEquals(0L, inter.sgstTotalPaise)
        assertEquals(10800L, inter.igstTotalPaise)
        assertEquals(100800L, inter.grandTotalPaise)
    }

    @Test
    fun test02_multiItemPurchase_updatesStockBatchesLedgerAndMovements() = runTest {
        val lines = listOf(
            PurchaseLineInput(
                tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
                manufacturer = "GSK", hsnCode = "3004", batchNumber = "B101",
                mfgDateMillis = today - 20 * dayMs, expiryDateMillis = today + 240 * dayMs,
                quantity = 20, freeQuantity = 5, purchasePrice = BigDecimal("100.00"),
                mrp = BigDecimal("160.00"), sellingPrice = BigDecimal("140.00"),
                discountPercent = BigDecimal.ZERO, gstPercent = BigDecimal("12")
            ),
            PurchaseLineInput(
                tempId = 2L, medicineId = med2Id, medicineName = "Pan-D Capsule",
                manufacturer = "Alkem", hsnCode = "3004", batchNumber = "P202",
                mfgDateMillis = today - 20 * dayMs, expiryDateMillis = today + 300 * dayMs,
                quantity = 10, freeQuantity = 0, purchasePrice = BigDecimal("50.00"),
                mrp = BigDecimal("90.00"), sellingPrice = BigDecimal("80.00"),
                discountPercent = BigDecimal.ZERO, gstPercent = BigDecimal("12")
            )
        )
        val res = purchaseRepo.savePurchaseInvoice(
            supplierId = supplierId, supplierInvoiceNumber = "SUP-INV-001",
            purchaseDateMillis = today, invoiceDateMillis = today,
            lines = lines, paymentMode = "UPI", amountPaidPaise = 100000L,
            notes = "Initial stock", createdBy = "Owner / Admin"
        )
        assertTrue("Expected success, got $res", res is Stage3Result.Success)
        val full = (res as Stage3Result.Success).data
        assertEquals(280000L, full.invoice.grandTotalPaise) // (2000 + 500) * 1.12 = 2800
        assertEquals(100000L, full.invoice.amountPaidPaise)
        assertEquals(180000L, full.invoice.balanceDuePaise)
        assertEquals("PARTIAL", full.invoice.paymentStatus)

        val b1 = db.purchaseDao().findBatchByMedAndNumber(med1Id, "B101")!!
        assertEquals(25, b1.availableStock)
        assertEquals(5, b1.freeQuantity)
        assertEquals(100.0, b1.purchasePrice, 0.001)

        val sup = db.supplierDao().getSupplierById(supplierId)!!
        assertEquals(180000L, sup.currentBalancePaise)

        val movements = db.salesDao().observeStockMovements().first()
        assertTrue(movements.any { it.movementType == "PURCHASE" && it.batchNumber == "B101" && it.qtyChange == 25 })
    }

    @Test
    fun test03_multiBatchPreservedAndConflictingBatchRejectedAtomically() = runTest {
        val baseLine = PurchaseLineInput(
            tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
            manufacturer = "GSK", hsnCode = "3004", batchNumber = "B-SAME",
            mfgDateMillis = today - 10 * dayMs, expiryDateMillis = today + 200 * dayMs,
            quantity = 10, freeQuantity = 0, purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("150.00"), sellingPrice = BigDecimal("140.00")
        )
        val r1 = purchaseRepo.savePurchaseInvoice(
            supplierId, "INV-1", today, today, listOf(baseLine), "CREDIT", 0L, "", "Owner"
        )
        assertTrue(r1 is Stage3Result.Success)

        // Different batch number creates a separate batch record
        val diffBatch = baseLine.copy(batchNumber = "B-DIFF", expiryDateMillis = today + 300 * dayMs)
        val r2 = purchaseRepo.savePurchaseInvoice(
            supplierId, "INV-2", today, today, listOf(diffBatch), "CREDIT", 0L, "", "Owner"
        )
        assertTrue(r2 is Stage3Result.Success)
        assertEquals(2, db.batchDao().observeBatchesForMedicine(med1Id).first().size)

        // Same batch with different expiry must be rejected without mutating existing batch
        val conflict = baseLine.copy(expiryDateMillis = today + 400 * dayMs)
        val r3 = purchaseRepo.savePurchaseInvoice(
            supplierId, "INV-3", today, today, listOf(conflict), "CREDIT", 0L, "", "Owner"
        )
        assertTrue("Conflicting expiry on same batch must fail", r3 is Stage3Result.Error)
        assertEquals(10, db.purchaseDao().findBatchByMedAndNumber(med1Id, "B-SAME")!!.availableStock)
    }

    @Test
    fun test04_supplierPayment_allocationAndDuplicatePrevention() = runTest {
        val line = PurchaseLineInput(
            tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
            manufacturer = "GSK", hsnCode = "3004", batchNumber = "BPAY",
            mfgDateMillis = today - 10 * dayMs, expiryDateMillis = today + 200 * dayMs,
            quantity = 10, purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("150.00"), sellingPrice = BigDecimal("140.00")
        )
        val pur = (purchaseRepo.savePurchaseInvoice(
            supplierId, "INV-PAY", today, today, listOf(line), "CREDIT", 0L, "", "Owner"
        ) as Stage3Result.Success).data
        assertEquals(112000L, pur.invoice.balanceDuePaise)

        val payRes = purchaseRepo.recordSupplierPayment(
            supplierId = supplierId, amountPaise = 60000L, paymentMode = "BANK_TRANSFER",
            referenceNumber = "UTR-12345", paymentDateMillis = today, notes = "Partial",
            recordedBy = "Owner", allocations = mapOf(pur.invoice.id to 60000L),
            idempotencyKey = "FIXED-KEY-001"
        )
        assertTrue(payRes is Stage3Result.Success)
        assertEquals(52000L, db.purchaseDao().getPurchaseFullById(pur.invoice.id)!!.invoice.balanceDuePaise)
        assertEquals(52000L, db.supplierDao().getSupplierById(supplierId)!!.currentBalancePaise)

        // Same idempotency key must be blocked
        val dupRes = purchaseRepo.recordSupplierPayment(
            supplierId = supplierId, amountPaise = 60000L, paymentMode = "BANK_TRANSFER",
            referenceNumber = "UTR-12345", paymentDateMillis = today, notes = "Dup",
            recordedBy = "Owner", allocations = mapOf(pur.invoice.id to 60000L),
            idempotencyKey = "FIXED-KEY-001"
        )
        assertTrue("Duplicate payment must be rejected", dupRes is Stage3Result.Error)
        assertEquals(52000L, db.supplierDao().getSupplierById(supplierId)!!.currentBalancePaise)
    }

    @Test
    fun test05_supplierSafeDeleteVsDeactivation() = runTest {
        val freshId = (purchaseRepo.saveSupplier(
            SupplierEntity(name = "Temp Dist", companyName = "Temp", contactPerson = "X", mobile = "9999999999", city = "Pune", stateName = "Maharashtra")
        ) as Stage3Result.Success).data
        val freshSup = db.supplierDao().getSupplierById(freshId)!!
        val delRes = purchaseRepo.deleteOrDeactivateSupplier(freshSup)
        assertTrue(delRes is Stage3Result.Success)
        assertEquals(null, db.supplierDao().getSupplierById(freshId))

        // Supplier with history must be deactivated, not deleted
        val line = PurchaseLineInput(
            tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
            manufacturer = "GSK", hsnCode = "3004", batchNumber = "BSUP",
            mfgDateMillis = today - 10 * dayMs, expiryDateMillis = today + 200 * dayMs,
            quantity = 5, purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("150.00"), sellingPrice = BigDecimal("140.00")
        )
        purchaseRepo.savePurchaseInvoice(supplierId, "INV-S1", today, today, listOf(line), "CREDIT", 0L, "", "Owner")
        val supWithHist = db.supplierDao().getSupplierById(supplierId)!!
        val deactRes = purchaseRepo.deleteOrDeactivateSupplier(supWithHist)
        assertTrue(deactRes is Stage3Result.Success)
        val reloaded = db.supplierDao().getSupplierById(supplierId)
        assertNotNull(reloaded)
        assertFalse(reloaded!!.isActive)
    }

    @Test
    fun test06_purchaseReturn_debitNoteQuarantineAndGuards() = runTest {
        val line = PurchaseLineInput(
            tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
            manufacturer = "GSK", hsnCode = "3004", batchNumber = "BRET",
            mfgDateMillis = today - 10 * dayMs, expiryDateMillis = today + 200 * dayMs,
            quantity = 10, purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("150.00"), sellingPrice = BigDecimal("140.00")
        )
        val pur = (purchaseRepo.savePurchaseInvoice(
            supplierId, "INV-RET", today, today, listOf(line), "CREDIT", 0L, "", "Owner"
        ) as Stage3Result.Success).data
        val item = pur.items.first()
        val batch = db.purchaseDao().findBatchByMedAndNumber(med1Id, "BRET")!!

        // Sell 6 units in Stage 2 billing so only 4 remain physically
        val med = db.medicineDao().getMedicineById(med1Id)!!
        val calc = GstEngine.calculateInvoice(
            items = listOf(
                CartLineInput(
                    medicineId = med.id, medicineName = med.name, genericName = med.genericName,
                    hsnCode = med.hsnCode, batchId = batch.id,
                    batchNumber = batch.batchNumber, expiryDateMillis = batch.expiryDateMillis,
                    availableStock = batch.availableStock, mrp = BigDecimal("150.00"),
                    originalSellingPrice = BigDecimal("140.00"), sellingPrice = BigDecimal("140.00"),
                    quantity = 6, gstPercent = BigDecimal("12.0"), discountPercent = BigDecimal.ZERO
                )
            ),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.EXCLUSIVE
        )
        val checkout = billingRepo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise, calc.grandTotalPaise)),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Cashier"
        )
        assertTrue(checkout is CheckoutResult.Success)

        // Attempting to return 6 units when only 4 remain must fail
        val overRet = purchaseRepo.createPurchaseReturn(
            pur.invoice.id, listOf(PurchaseReturnLineReq(item.id, 6, "Damaged packaging")),
            "Damaged packaging", "", "PENDING", "", "Owner"
        )
        assertTrue("Returning more than available stock must fail", overRet is Stage3Result.Error)

        // Returning 3 units succeeds, issues debit note & quarantines batch
        val okRet = purchaseRepo.createPurchaseReturn(
            pur.invoice.id, listOf(PurchaseReturnLineReq(item.id, 3, "Damaged packaging")),
            "Damaged packaging", "CN-77", "CREDIT_NOTE_RECEIVED", "Claimed", "Owner"
        )
        assertTrue("Expected return success, got $okRet", okRet is Stage3Result.Success)
        val retFull = (okRet as Stage3Result.Success).data
        assertEquals(33600L, retFull.purchaseReturn.totalReturnPaise) // 3 * 100 * 1.12
        val updatedBatch = db.batchDao().getBatchById(batch.id)!!
        assertEquals(1, updatedBatch.availableStock)
        assertEquals("QUARANTINED", updatedBatch.batchStatus)

        // Attempting to return 2 more (exceeding remaining 1) must fail
        val excess = purchaseRepo.createPurchaseReturn(
            pur.invoice.id, listOf(PurchaseReturnLineReq(item.id, 2, "Other")),
            "Other", "", "PENDING", "", "Owner"
        )
        assertTrue(excess is Stage3Result.Error)
    }

    @Test
    fun test07_expiredQuarantinedAndDamagedBatchesBlockedFromBilling() = runTest {
        val med = db.medicineDao().getMedicineById(med1Id)!!
        val statuses = listOf(
            "EXPIRED" to (today - 2 * dayMs),
            "QUARANTINED" to (today + 180 * dayMs),
            "DAMAGED" to (today + 180 * dayMs)
        )
        for ((status, exp) in statuses) {
            val bid = db.batchDao().insertBatch(
                MedicineBatchEntity(
                    medicineId = med1Id, batchNumber = "BLK-$status",
                    manufacturingDateMillis = today - 60 * dayMs, expiryDateMillis = exp,
                    purchasePrice = 50.0, mrp = 100.0, sellingPrice = 90.0, gstPercent = 12.0,
                    supplierName = "S", availableStock = 10, batchStatus = status
                )
            )
            val calc = GstEngine.calculateInvoice(
                items = listOf(
                    CartLineInput(
                        medicineId = med.id, medicineName = med.name, genericName = med.genericName,
                        hsnCode = med.hsnCode, batchId = bid,
                        batchNumber = "BLK-$status", expiryDateMillis = exp,
                        availableStock = 10, mrp = BigDecimal("100.00"),
                        originalSellingPrice = BigDecimal("90.00"), sellingPrice = BigDecimal("90.00"),
                        quantity = 1, gstPercent = BigDecimal("12.0"), discountPercent = BigDecimal.ZERO
                    )
                ),
                pharmacyState = "Maharashtra",
                placeOfSupply = "Maharashtra",
                pricingMode = PricingMode.EXCLUSIVE
            )
            val res = billingRepo.completeCheckout(
                calculation = calc,
                customer = customer,
                placeOfSupply = "Maharashtra",
                payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise, calc.grandTotalPaise)),
                invoiceTemplate = "TAX_INVOICE_A4",
                cashierName = "Cashier"
            )
            assertTrue("Batch status $status must be blocked from sale", res is CheckoutResult.Error)
        }
    }

    @Test
    fun test08_expiryClassifier_allSevenBucketsPlusSafe() {
        assertEquals(DetailedExpiryBucket.EXPIRED, ExpiryClassifier.classify(today - 1 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_7, ExpiryClassifier.classify(today + 5 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_15, ExpiryClassifier.classify(today + 12 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_30, ExpiryClassifier.classify(today + 25 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_60, ExpiryClassifier.classify(today + 45 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_90, ExpiryClassifier.classify(today + 75 * dayMs, today))
        assertEquals(DetailedExpiryBucket.DAYS_180, ExpiryClassifier.classify(today + 150 * dayMs, today))
        assertEquals(DetailedExpiryBucket.SAFE, ExpiryClassifier.classify(today + 250 * dayMs, today))
    }

    @Test
    fun test09_poLifecycle_partialReceiveAndOverReceiveBlocked() = runTest {
        val poRes = purchaseRepo.createPurchaseOrder(
            supplierId = supplierId,
            expectedDeliveryMillis = today + 5 * dayMs,
            lines = listOf(PoLineDraft(med1Id, "Augmentin 625 Duo", requestedQty = 20, expectedPricePaise = 10000L)),
            notes = "Monthly PO",
            createdBy = "Owner"
        )
        assertTrue(poRes is Stage3Result.Success)
        val po = (poRes as Stage3Result.Success).data.order
        assertEquals("DRAFT", po.status)

        purchaseRepo.updatePoStatus(po, "APPROVED", "Owner")
        assertEquals("APPROVED", db.purchaseDao().getPurchaseOrderFull(po.id)!!.order.status)

        // Receive 12 of 20 -> PARTIAL_RECEIVED
        val partLine = PurchaseLineInput(
            tempId = 1L, medicineId = med1Id, medicineName = "Augmentin 625 Duo",
            manufacturer = "GSK", hsnCode = "3004", batchNumber = "BPO1",
            mfgDateMillis = today - 10 * dayMs, expiryDateMillis = today + 250 * dayMs,
            quantity = 12, purchasePrice = BigDecimal("100.00"),
            mrp = BigDecimal("160.00"), sellingPrice = BigDecimal("140.00")
        )
        val rPart = purchaseRepo.savePurchaseInvoice(
            supplierId, "PO-INV-1", today, today, listOf(partLine), "CREDIT", 0L, "", "Owner",
            linkedPoId = po.id, allowPoOverReceive = false
        )
        assertTrue(rPart is Stage3Result.Success)
        assertEquals("PARTIAL_RECEIVED", db.purchaseDao().getPurchaseOrderFull(po.id)!!.order.status)

        // Over-receive 15 more (12 + 15 = 27 > 20) without authorization -> blocked
        val overLine = partLine.copy(batchNumber = "BPO2", quantity = 15)
        val rOver = purchaseRepo.savePurchaseInvoice(
            supplierId, "PO-INV-2", today, today, listOf(overLine), "CREDIT", 0L, "", "Owner",
            linkedPoId = po.id, allowPoOverReceive = false
        )
        assertTrue("Over-receive without authorization must fail", rOver is Stage3Result.Error)

        // Receive remaining 8 -> RECEIVED
        val finalLine = partLine.copy(batchNumber = "BPO2", quantity = 8)
        val rDone = purchaseRepo.savePurchaseInvoice(
            supplierId, "PO-INV-2", today, today, listOf(finalLine), "CREDIT", 0L, "", "Owner",
            linkedPoId = po.id, allowPoOverReceive = false
        )
        assertTrue(rDone is Stage3Result.Success)
        assertEquals("RECEIVED", db.purchaseDao().getPurchaseOrderFull(po.id)!!.order.status)
    }

    @Test
    fun test10_stockAdjustmentReorderValuationReportsAndRbac() = runTest {
        val bid = db.batchDao().insertBatch(
            MedicineBatchEntity(
                medicineId = med1Id, batchNumber = "BVAL",
                manufacturingDateMillis = today - 15 * dayMs, expiryDateMillis = today + 200 * dayMs,
                purchasePrice = 100.0, mrp = 160.0, sellingPrice = 140.0, gstPercent = 12.0,
                supplierName = "Sahyadri", supplierId = supplierId,
                availableStock = 12, freeQuantity = 2
            )
        )
        val adjRes = purchaseRepo.recordStockAdjustment(bid, "Augmentin 625 Duo", "PHYSICAL_COUNT", 10, "Audit check", "Owner")
        assertTrue(adjRes is Stage3Result.Success)
        assertEquals(10, db.batchDao().getBatchById(bid)!!.availableStock)

        val meds = db.medicineDao().observeMedicinesWithBatches().first()
        val wa = InventoryValuationEngine.evaluate(meds, ValuationMethod.WEIGHTED_AVERAGE)
        val fifo = InventoryValuationEngine.evaluate(meds, ValuationMethod.FIFO)
        // Weighted average subtracts 2 free units (8 paid * 100 = ₹800) vs FIFO (10 * 100 = ₹1000)
        assertEquals(80000L, wa.totalCostPaise)
        assertEquals(100000L, fifo.totalCostPaise)

        purchaseRepo.refreshReorderSuggestions(meds)
        val suggestions = db.inventoryControlDao().observeReorderSuggestions().first()
        assertTrue("Low-stock medicines should generate reorder suggestions", suggestions.isNotEmpty())

        // CSV report sanity check
        val csv = Stage3ReportGenerator.generateCsvString(listOf("Medicine", "Qty"), listOf(listOf("Augmentin", "10")))
        assertTrue(csv.contains("Augmentin") && csv.contains("10"))

        // RBAC matrix sanity check
        assertTrue(RolePermissions.canManagePurchases("OWNER"))
        assertTrue(RolePermissions.canManagePurchases("INVENTORY_MANAGER"))
        assertFalse(RolePermissions.canManagePurchases("CASHIER"))
        assertTrue(RolePermissions.canAdjustStock("PHARMACIST"))
        assertFalse(RolePermissions.canAdjustStock("CASHIER"))
    }

    @Test
    fun test11_migration2To3_preservesStage1And2DataAndValidatesSchema() = runTest {
        val dbFile = File(context.cacheDir, "migration_2_3_test.db").apply { delete() }
        // Create genuine v2 SQLite database via public FrameworkSQLiteOpenHelperFactory
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        // Populated below
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val support: SupportSQLiteDatabase = helper.writableDatabase

        // Stage 1 tables (v2 shape — without preferredMaxStock / freeQuantity / reservedQty / supplierId / batchStatus)
        support.execSQL(
            """
            CREATE TABLE `medicines` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL, `genericName` TEXT NOT NULL, `brandName` TEXT NOT NULL,
                `manufacturer` TEXT NOT NULL, `category` TEXT NOT NULL, `composition` TEXT NOT NULL,
                `strength` TEXT NOT NULL, `dosageForm` TEXT NOT NULL, `packSize` TEXT NOT NULL,
                `hsnCode` TEXT NOT NULL, `defaultGstPercent` REAL NOT NULL, `barcode` TEXT NOT NULL,
                `minStockLevel` INTEGER NOT NULL, `rackNumber` TEXT NOT NULL,
                `prescriptionRequired` INTEGER NOT NULL, `scheduleType` TEXT NOT NULL,
                `unitsSoldMonth` INTEGER NOT NULL, `notes` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicines_name` ON `medicines` (`name`)")
        support.execSQL("CREATE INDEX `index_medicines_genericName` ON `medicines` (`genericName`)")
        support.execSQL("CREATE INDEX `index_medicines_barcode` ON `medicines` (`barcode`)")
        support.execSQL("CREATE INDEX `index_medicines_category` ON `medicines` (`category`)")

        support.execSQL(
            """
            CREATE TABLE `medicine_batches` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `medicineId` INTEGER NOT NULL, `batchNumber` TEXT NOT NULL,
                `manufacturingDateMillis` INTEGER NOT NULL, `expiryDateMillis` INTEGER NOT NULL,
                `purchasePrice` REAL NOT NULL, `mrp` REAL NOT NULL, `sellingPrice` REAL NOT NULL,
                `gstPercent` REAL NOT NULL, `supplierName` TEXT NOT NULL,
                `availableStock` INTEGER NOT NULL, `isDisposedOrReturned` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                FOREIGN KEY(`medicineId`) REFERENCES `medicines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicine_batches_medicineId` ON `medicine_batches` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_batchNumber` ON `medicine_batches` (`batchNumber`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_expiryDateMillis` ON `medicine_batches` (`expiryDateMillis`)")

        support.execSQL(
            """
            CREATE TABLE `stock_audit_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `medicineId` INTEGER,
                `medicineName` TEXT NOT NULL, `batchId` INTEGER, `batchNumber` TEXT NOT NULL,
                `actionType` TEXT NOT NULL, `previousQty` INTEGER NOT NULL, `newQty` INTEGER NOT NULL,
                `deltaQty` INTEGER NOT NULL, `reason` TEXT NOT NULL, `performedBy` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_stock_audit_logs_medicineId` ON `stock_audit_logs` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_stock_audit_logs_timestamp` ON `stock_audit_logs` (`timestamp`)")

        support.execSQL(
            """
            CREATE TABLE `daily_metrics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayLabel` TEXT NOT NULL,
                `periodType` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL,
                `salesAmount` REAL NOT NULL, `purchaseAmount` REAL NOT NULL,
                `grossProfitEstimate` REAL NOT NULL, `billCount` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `recent_transactions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceRef` TEXT NOT NULL,
                `partyName` TEXT NOT NULL, `txnType` TEXT NOT NULL,
                `amount` REAL NOT NULL, `paymentMode` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `pharmacy_settings` (
                `id` INTEGER PRIMARY KEY NOT NULL, `pharmacyName` TEXT NOT NULL,
                `tagline` TEXT NOT NULL, `address` TEXT NOT NULL,
                `stateName` TEXT NOT NULL, `contactNumber` TEXT NOT NULL,
                `email` TEXT NOT NULL, `gstin` TEXT NOT NULL,
                `drugLicense20B` TEXT NOT NULL, `drugLicense21B` TEXT NOT NULL,
                `invoicePrefix` TEXT NOT NULL, `languageCode` TEXT NOT NULL,
                `themeMode` TEXT NOT NULL, `nearExpiryAlertDays` INTEGER NOT NULL,
                `defaultLowStockThreshold` INTEGER NOT NULL, `customerCount` INTEGER NOT NULL,
                `customerOutstandingDue` REAL NOT NULL, `supplierOutstandingDue` REAL NOT NULL
            )
            """.trimIndent()
        )

        // Reuse actual MIGRATION_1_2 to create Stage 2 tables identically!
        AppDatabase.MIGRATION_1_2.migrate(support)

        // Seed Stage 1 medicine + batch before migrating v2 -> v3
        support.execSQL(
            "INSERT INTO medicines (id, name, genericName, brandName, manufacturer, category, composition, strength, dosageForm, packSize, hsnCode, defaultGstPercent, barcode, minStockLevel, rackNumber, prescriptionRequired, scheduleType, unitsSoldMonth, notes, createdAt, updatedAt) VALUES (1, 'Legacy Dolo', 'Paracetamol', 'Dolo', 'Micro', 'Tablets', '650mg', '650mg', 'Tab', '15', '3004', 12.0, '123456', 10, 'A1', 0, 'OTC', 20, '', 1000, 1000)"
        )
        support.execSQL(
            "INSERT INTO medicine_batches (id, medicineId, batchNumber, manufacturingDateMillis, expiryDateMillis, purchasePrice, mrp, sellingPrice, gstPercent, supplierName, availableStock, isDisposedOrReturned, updatedAt) VALUES (1, 1, 'LEG01', 1000, ${today + 180 * dayMs}, 20.0, 32.0, 30.0, 12.0, 'Old Dist', 42, 0, 1000)"
        )
        helper.close()

        // Re-open via Room v3 with MIGRATION_2_3 (Room strictly verifies EVERY column/index/FK on open!)
        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9, AppDatabase.MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()

        try {
            val med = migratedDb.medicineDao().getMedicineById(1L)
            assertNotNull("Legacy medicine must survive MIGRATION_2_3", med)
            assertEquals("Legacy Dolo", med!!.name)
            assertEquals(200, med.preferredMaxStock)

            val batch = migratedDb.batchDao().getBatchById(1L)
            assertNotNull("Legacy batch must survive MIGRATION_2_3", batch)
            assertEquals(42, batch!!.availableStock)
            assertEquals("AVAILABLE", batch.batchStatus)
            assertEquals(0, batch.freeQuantity)

            // Confirm Stage 3 tables accept writes cleanly
            val supId = migratedDb.supplierDao().insertSupplier(
                SupplierEntity(name = "Post-Mig Dist", companyName = "PM", contactPerson = "A", mobile = "9123456789", city = "Pune", stateName = "Maharashtra")
            )
            assertTrue(supId > 0L)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
