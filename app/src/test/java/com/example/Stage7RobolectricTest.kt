package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.*
import com.example.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Stage7RobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var multiBranchRepo: MultiBranchRepository
    private lateinit var billingRepo: BillingRepository
    private lateinit var stage5Repo: Stage5Repository

    private val dayMs = 86_400_000L
    private val today = PharmacyFormatters.startOfTodayMillis()

    private var medId: Long = 0L
    private var mainBatchId: Long = 0L
    private var branch2Id: Long = 0L

    @Before
    fun setUp() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        multiBranchRepo = MultiBranchRepository(db)
        billingRepo = BillingRepository(db)
        stage5Repo = Stage5Repository(db)

        db.settingsDao().upsertSettings(PharmacySettingsEntity())
        multiBranchRepo.ensureSeeded()
        billingRepo.ensureStage2Seeded()

        medId = db.medicineDao().insertMedicine(
            MedicineEntity(
                name = "Dolo 650",
                genericName = "Paracetamol",
                brandName = "Dolo",
                manufacturer = "Micro Labs",
                category = "Tablets",
                composition = "Paracetamol 650mg",
                strength = "650mg",
                dosageForm = "Tablet",
                packSize = "15 tabs",
                hsnCode = "300490",
                defaultGstPercent = 12.0,
                barcode = "8901234567890",
                minStockLevel = 10,
                rackNumber = "A1",
                prescriptionRequired = false,
                scheduleType = "OTC",
                unitsSoldMonth = 120,
                notes = ""
            )
        )
        mainBatchId = db.batchDao().insertBatch(
            MedicineBatchEntity(
                medicineId = medId,
                branchId = 1L,
                batchNumber = "DLO-001",
                manufacturingDateMillis = today - 30 * dayMs,
                expiryDateMillis = today + 240 * dayMs,
                purchasePrice = 20.0,
                mrp = 35.0,
                sellingPrice = 30.0,
                gstPercent = 12.0,
                supplierName = "Sahyadri Distributors",
                availableStock = 100,
                batchStatus = "AVAILABLE"
            )
        )

        val br2Res = multiBranchRepo.saveBranch(
            BranchEntity(branchCode = "BR2", branchName = "Kothrud Branch", city = "Pune", stateName = "Maharashtra"),
            invoicePrefix = "MCP-BR2-",
            actorName = "Owner",
            actorRole = "OWNER"
        )
        assertTrue(br2Res is Stage7Result.Success)
        branch2Id = (br2Res as Stage7Result.Success).data.id
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun test01_branchCrud_preventsDuplicateCodesAndProtectsLastActive() = runTest {
        val dup = multiBranchRepo.saveBranch(
            BranchEntity(branchCode = "br2", branchName = "Duplicate Branch"),
            invoicePrefix = "DUP-",
            actorName = "Owner",
            actorRole = "OWNER"
        )
        assertTrue("Duplicate branch code (case-insensitive) must be rejected", dup is Stage7Result.Error)

        // Deactivate BR2 succeeds
        val deactBr2 = multiBranchRepo.setBranchStatus(branch2Id, "INACTIVE", "Owner", "OWNER")
        assertTrue(deactBr2 is Stage7Result.Success)

        // Cannot deactivate the ONLY remaining active branch (MAIN)
        val deactMain = multiBranchRepo.setBranchStatus(1L, "INACTIVE", "Owner", "OWNER")
        assertTrue("Must block deactivating the only active branch", deactMain is Stage7Result.Error)

        // RBAC check: CASHIER cannot create branches
        val cashierAttempt = multiBranchRepo.saveBranch(
            BranchEntity(branchCode = "BR3", branchName = "Unauthorized"),
            invoicePrefix = null,
            actorName = "Cashier",
            actorRole = "CASHIER"
        )
        assertTrue(cashierAttempt is Stage7Result.Error)
    }

    @Test
    fun test02_stockTransfer_fullLifecycle_partialReceiveAndDoubleGuard() = runTest {
        // 1. Create transfer draft for 40 units from MAIN -> BR2
        val createdRes = multiBranchRepo.createTransferDraft(
            sourceBranchId = 1L,
            destinationBranchId = branch2Id,
            items = listOf(TransferItemInput(mainBatchId, 40)),
            notes = "Replenish Kothrud",
            actorName = "Owner",
            actorRole = "OWNER",
            submitImmediately = true
        )
        assertTrue(createdRes is Stage7Result.Success)
        val trf = (createdRes as Stage7Result.Success).data
        assertEquals("REQUESTED", trf.status)

        // 2. Dispatch before approval must fail
        val earlyDisp = multiBranchRepo.dispatchTransfer(trf.id, "Owner", "OWNER")
        assertTrue(earlyDisp is Stage7Result.Error)

        // 3. Approve then dispatch
        assertTrue(multiBranchRepo.approveTransfer(trf.id, "Owner", "OWNER") is Stage7Result.Success)
        val dispRes = multiBranchRepo.dispatchTransfer(trf.id, "Owner", "OWNER")
        assertTrue(dispRes is Stage7Result.Success)
        assertEquals(60, db.batchDao().getBatchById(mainBatchId)!!.availableStock)

        // 4. Double dispatch must be blocked!
        val doubleDisp = multiBranchRepo.dispatchTransfer(trf.id, "Owner", "OWNER")
        assertTrue(doubleDisp is Stage7Result.Error)
        assertEquals(60, db.batchDao().getBatchById(mainBatchId)!!.availableStock)

        // 5. Partial receive: 25 good units first
        val items = multiBranchRepo.observeTransferItems(trf.id).first()
        val itemId = items.first().id
        val partRes = multiBranchRepo.receiveTransfer(
            trf.id,
            listOf(TransferReceiveInput(itemId, receivedGoodQty = 25, damagedOrMissingQty = 0)),
            "Pharmacist",
            "PHARMACIST"
        )
        assertTrue(partRes is Stage7Result.Success)
        assertEquals("PARTIALLY_RECEIVED", (partRes as Stage7Result.Success).data.status)

        // 6. Final receive: 13 good + 2 damaged/missing -> RECEIVED
        val finalRes = multiBranchRepo.receiveTransfer(
            trf.id,
            listOf(TransferReceiveInput(itemId, receivedGoodQty = 13, damagedOrMissingQty = 2, notes = "2 crushed strips")),
            "Pharmacist",
            "PHARMACIST"
        )
        assertTrue(finalRes is Stage7Result.Success)
        val done = (finalRes as Stage7Result.Success).data
        assertEquals("RECEIVED", done.status)
        assertEquals(38, done.totalReceivedQty)
        assertEquals(2, done.totalDamagedOrMissingQty)

        // Verify destination branch received exact batch number & expiry date
        val br2Batch = db.stage7Dao().findBatchInBranch(branch2Id, medId, "DLO-001")
        assertNotNull(br2Batch)
        assertEquals(38, br2Batch!!.availableStock)
        assertEquals(db.batchDao().getBatchById(mainBatchId)!!.expiryDateMillis, br2Batch.expiryDateMillis)

        // 7. Double receive must be blocked!
        val doubleRecv = multiBranchRepo.receiveTransfer(
            trf.id,
            listOf(TransferReceiveInput(itemId, receivedGoodQty = 1)),
            "Pharmacist",
            "PHARMACIST"
        )
        assertTrue(doubleRecv is Stage7Result.Error)
        assertEquals(38, db.stage7Dao().findBatchInBranch(branch2Id, medId, "DLO-001")!!.availableStock)
    }

    @Test
    fun test03_billingBranchIsolationAndSeparateSequences() = runTest {
        val calcMain = GstEngine.calculateInvoice(
            items = listOf(
                CartLineInput(
                    medicineId = medId,
                    medicineName = "Dolo 650",
                    genericName = "Paracetamol",
                    hsnCode = "300490",
                    batchId = mainBatchId,
                    batchNumber = "DLO-001",
                    expiryDateMillis = today + 240 * dayMs,
                    availableStock = 100,
                    quantity = 2,
                    mrp = BigDecimal("35.00"),
                    originalSellingPrice = BigDecimal("30.00"),
                    sellingPrice = BigDecimal("30.00"),
                    discountPercent = BigDecimal.ZERO,
                    gstPercent = BigDecimal("12")
                )
            ),
            pricingMode = PricingMode.EXCLUSIVE,
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            invoiceDiscountPercent = BigDecimal.ZERO
        )

        // Attempt to bill MAIN batch from BR2 must be blocked!
        val wrongBranch = billingRepo.completeCheckout(
            calculation = calcMain,
            customer = null,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calcMain.grandTotalPaise)),
            invoiceTemplate = "THERMAL_58MM",
            cashierName = "Owner",
            branchId = branch2Id
        )
        assertTrue("Branch isolation must reject billing stock from another branch", wrongBranch is CheckoutResult.Error)

        // Billing MAIN batch from MAIN succeeds and queues sync record
        val okMain = billingRepo.completeCheckout(
            calculation = calcMain,
            customer = null,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calcMain.grandTotalPaise)),
            invoiceTemplate = "THERMAL_58MM",
            cashierName = "Owner",
            branchId = 1L
        )
        assertTrue(okMain is CheckoutResult.Success)
        val pendingCount = db.stage7Dao().observePendingSyncCount().first()
        assertTrue("Checkout must enqueue offline sync record", pendingCount >= 1)
    }

    @Test
    fun test04_centralizedAnalyticsReusesStage5EngineAndBranchComparison() = runTest {
        val calcMain = GstEngine.calculateInvoice(
            items = listOf(
                CartLineInput(
                    medicineId = medId,
                    medicineName = "Dolo 650",
                    genericName = "Paracetamol",
                    hsnCode = "300490",
                    batchId = mainBatchId,
                    batchNumber = "DLO-001",
                    expiryDateMillis = today + 240 * dayMs,
                    availableStock = 100,
                    quantity = 5,
                    mrp = BigDecimal("35.00"),
                    originalSellingPrice = BigDecimal("30.00"),
                    sellingPrice = BigDecimal("30.00"),
                    discountPercent = BigDecimal.ZERO,
                    gstPercent = BigDecimal("12")
                )
            ),
            pricingMode = PricingMode.EXCLUSIVE,
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            invoiceDiscountPercent = BigDecimal.ZERO
        )
        billingRepo.completeCheckout(
            calcMain, null, "Maharashtra",
            listOf(PaymentSplitInput(PaymentMode.CASH, calcMain.grandTotalPaise)),
            "THERMAL_58MM", "Owner", branchId = 1L
        )

        val snapshot = stage5Repo.loadSnapshot()
        val branches = db.stage7Dao().getAllBranchesOnce()
        val range = ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH)
        val orgBundle = BranchAnalyticsAggregator.computeOrganizationBundle(snapshot, branches, 0L, range)
        val directStage5 = Stage5AnalyticsEngine.computeBundle(snapshot, range)

        assertEquals(directStage5.financial.netSalesPaise, orgBundle.combinedBundle.financial.netSalesPaise)
        assertEquals(directStage5.financial.grossProfitPaise, orgBundle.combinedBundle.financial.grossProfitPaise)
        assertEquals(2, orgBundle.branchRows.size)
        assertEquals("MAIN", orgBundle.bestBranch?.branchCode)
        assertEquals("BR2", orgBundle.lowestBranch?.branchCode)
    }

    @Test
    fun test05_duplicateCustomerMatcherAndCatalogHistory() = runTest {
        val c1 = CustomerEntity(id = 10, name = "Asha Patil", mobile = "+91 98220 11223", stateName = "Maharashtra")
        val c2 = CustomerEntity(id = 11, name = "Asha Patil", mobile = "9822011223", stateName = "Maharashtra")
        val c3 = CustomerEntity(id = 12, name = "Vikram Joshi", mobile = "9766001122", stateName = "Maharashtra")
        val dupes = CustomerDuplicateMatcher.findPotentialDuplicates(listOf(c1, c2, c3))
        assertEquals(1, dupes.size)
        assertEquals("HIGH", dupes.first().confidence)

        val med = db.medicineDao().getMedicineById(medId)!!
        val res = multiBranchRepo.updateCatalogMedicineWithHistory(
            med.copy(minStockLevel = 25),
            changedFieldsSummary = "minStockLevel 10 -> 25",
            actorName = "Owner",
            actorRole = "OWNER"
        )
        assertTrue(res is Stage7Result.Success)
        val history = multiBranchRepo.observeCatalogHistory(medId).first()
        assertEquals(1, history.size)
        assertEquals(1, history.first().versionNumber)
    }

    @Test
    fun test06_stage7RbacPermissionsMatrix() {
        assertTrue(RolePermissions.canManageOrganizations("OWNER"))
        assertFalse(RolePermissions.canManageOrganizations("CASHIER"))
        assertTrue(RolePermissions.canApproveStockTransfer("INVENTORY_MANAGER"))
        assertFalse(RolePermissions.canApproveStockTransfer("CASHIER"))
        assertTrue(RolePermissions.canResolveSyncConflicts("OWNER"))
        assertFalse(RolePermissions.canResolveSyncConflicts("PHARMACIST"))
        assertTrue(RolePermissions.canCompareBranches("ACCOUNTANT"))
    }
}
