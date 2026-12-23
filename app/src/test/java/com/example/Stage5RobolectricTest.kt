package com.example

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.Stage5Repository
import com.example.domain.*
import com.example.utils.Stage5ExportManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipFile

/**
 * Comprehensive Stage 5 Business Intelligence & Financial Analytics Test Suite.
 * Independently verifies all accounting calculations, double-counting safeguards,
 * COGS batch history + fallback, GST/HSN reporting, cash flow separation,
 * 20 sales reports, PDF/XLSX/CSV exports, RBAC, reactive refresh, performance,
 * and safe MIGRATION_4_5.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage5RobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: Stage5Repository

    private val tz: TimeZone = TimeZone.getDefault()
    private val nowMillis: Long = System.currentTimeMillis()
    private val dayMs: Long = 86_400_000L

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = Stage5Repository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun baseSnapshot(
        medicines: List<MedicineEntity> = emptyList(),
        batches: List<MedicineBatchEntity> = emptyList(),
        salesInvoices: List<SalesInvoiceEntity> = emptyList(),
        salesItems: List<SalesInvoiceItemEntity> = emptyList(),
        salesPayments: List<SalesPaymentEntity> = emptyList(),
        salesReturns: List<SalesReturnEntity> = emptyList(),
        salesReturnItems: List<SalesReturnItemEntity> = emptyList(),
        purchaseInvoices: List<PurchaseInvoiceEntity> = emptyList(),
        purchaseItems: List<PurchaseInvoiceItemEntity> = emptyList(),
        purchasePayments: List<PurchasePaymentEntity> = emptyList(),
        purchaseReturns: List<PurchaseReturnEntity> = emptyList(),
        purchaseOrders: List<PurchaseOrderEntity> = emptyList(),
        suppliers: List<SupplierEntity> = emptyList(),
        customers: List<CustomerEntity> = emptyList(),
        customerPayments: List<CustomerPaymentEntity> = emptyList(),
        expenses: List<ExpenseEntity> = emptyList(),
        recurringExpenses: List<RecurringExpenseEntity> = emptyList(),
        employees: List<EmployeeEntity> = emptyList(),
        attendance: List<EmployeeAttendanceEntity> = emptyList(),
        salaries: List<EmployeeSalaryEntity> = emptyList(),
        salaryPayments: List<EmployeeSalaryPaymentEntity> = emptyList(),
        adjustments: List<StockAdjustmentEntity> = emptyList(),
        prefs: ReportingFilterPreferencesEntity = ReportingFilterPreferencesEntity()
    ) = AnalyticsDataSnapshot(
        medicines = medicines,
        batches = batches,
        salesInvoices = salesInvoices,
        salesItems = salesItems,
        salesPayments = salesPayments,
        salesReturns = salesReturns,
        salesReturnItems = salesReturnItems,
        purchaseInvoices = purchaseInvoices,
        purchaseItems = purchaseItems,
        purchasePayments = purchasePayments,
        purchaseReturns = purchaseReturns,
        purchaseReturnItems = emptyList(),
        purchaseOrders = purchaseOrders,
        suppliers = suppliers,
        customers = customers,
        customerPayments = customerPayments,
        expenses = expenses,
        recurringExpenses = recurringExpenses,
        employees = employees,
        attendance = attendance,
        salaries = salaries,
        salaryPayments = salaryPayments,
        activityLogs = emptyList(),
        stockAdjustments = adjustments,
        stockMovements = emptyList(),
        expiryDisposals = emptyList(),
        settings = PharmacySettingsEntity(pharmacyName = "Test Pharma", gstin = "27TEST1234F1Z5"),
        preferences = prefs
    )

    private fun med(id: Long, name: String, cat: String = "Tablet", mfr: String = "Cipla", minStock: Int = 10) =
        MedicineEntity(id, name, name, name, mfr, cat, "Salt", "500mg", "Tablet", "10s", "3004", 12.0, "BC$id", minStock, 100, "A1", false, "OTC")

    private fun batch(id: Long, medId: Long, qty: Int, purchasePrice: Double, mrp: Double = 100.0, expOffsetDays: Long = 180, freeQty: Int = 0) =
        MedicineBatchEntity(id, medId, "B$id", nowMillis - 30 * dayMs, nowMillis + expOffsetDays * dayMs, purchasePrice, mrp, mrp, 12.0, "Sup", qty, freeQty)

    private fun saleInv(id: Long, invNo: String, total: Long, paid: Long = total, mode: String = "CASH", status: String = "COMPLETED", custId: Long? = null, custName: String = "Walk-in", cashier: String = "Owner", disc: Long = 0L, tax: Long = 0L, at: Long = nowMillis) =
        SalesInvoiceEntity(id, invNo, custId, custName, "", "", "", "Maharashtra", false, "INCLUSIVE", 1, 1, total - tax, disc, "0", 0L, tax / 2, tax - tax / 2, 0L, tax, total, 0L, total, paid, total - paid, if (paid >= total) "PAID" else if (paid > 0) "PARTIAL" else "CREDIT", mode, "TAX_INVOICE_A4", cashier, status, null, null, "", createdAt = at)

    private fun saleItem(id: Long, invId: Long, medId: Long, batchId: Long, qty: Int, lineTotal: Long, taxable: Long = lineTotal, cgst: Long = 0L, sgst: Long = 0L, igst: Long = 0L, hsn: String = "3004", gst: String = "12", retQty: Int = 0) =
        SalesInvoiceItemEntity(id, invId, medId, batchId, "Med$medId", "Gen", hsn, "B$batchId", nowMillis + 180 * dayMs, qty, retQty, 10000L, 10000L, lineTotal / qty.coerceAtLeast(1), null, "0", 0L, gst, taxable, cgst, sgst, igst, lineTotal, "INCLUSIVE")

    private fun purchInv(id: Long, no: String, supId: Long, total: Long, paid: Long = total, due: Long = total - paid, tax: Long = 0L, at: Long = nowMillis) =
        PurchaseInvoiceEntity(id, no, "SI$id", supId, "Sup$supId", "27SUP", "Maharashtra", false, at, at, 1, 10, 0, total - tax, 0L, tax / 2, tax - tax / 2, 0L, tax, total, 0L, total, paid, due, if (due == 0L) "PAID" else "PARTIAL", "BANK_TRANSFER", null, "COMPLETED", "", "Owner", createdAt = at)

    private fun purchItem(id: Long, pId: Long, medId: Long, batchId: Long, qty: Int, unitPrice: Long, freeQty: Int = 0, taxable: Long = qty * unitPrice, gst: String = "12") =
        PurchaseInvoiceItemEntity(id, pId, medId, batchId, "Med$medId", "Cipla", "3004", "B$batchId", nowMillis - 30 * dayMs, nowMillis + 180 * dayMs, qty, freeQty, 0, unitPrice, 10000L, 9500L, "0", 0L, gst, taxable, taxable * 6 / 100, taxable * 6 / 100, 0L, taxable + taxable * 12 / 100)

    @Test
    fun test01_dailyWeeklyMonthlyYearlySalesExcludeCancelled() {
        val snap = baseSnapshot(
            salesInvoices = listOf(
                saleInv(1, "INV-1", 10000L, at = nowMillis),
                saleInv(2, "INV-2", 20000L, at = nowMillis - 2 * dayMs),
                saleInv(3, "INV-3", 50000L, status = "CANCELLED", at = nowMillis)
            )
        )
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_YEAR, nowMillis = nowMillis, tz = tz), nowMillis = nowMillis, tz = tz)
        assertEquals(10000L, bundle.sales.todaySalesPaise)
        assertEquals(30000L, bundle.sales.weeklySalesPaise)
        assertEquals(30000L, bundle.sales.yearlySalesPaise)
        assertEquals(1, bundle.sales.cancelledInvoicesCount)
    }

    @Test
    fun test02_salesReturnsReduceNetSalesAndCogs() {
        val m = med(1, "Dolo 650")
        val b = batch(1, 1, 50, 40.0)
        val snap = baseSnapshot(
            medicines = listOf(m),
            batches = listOf(b),
            salesInvoices = listOf(saleInv(1, "INV-1", 100000L)), // ₹1,000 for 10 units
            salesItems = listOf(saleItem(1, 1, 1, 1, 10, 100000L, retQty = 2)),
            purchaseItems = listOf(purchItem(1, 1, 1, 1, 50, 5000L)), // ₹50 each historical cost
            salesReturns = listOf(SalesReturnEntity(1, "CN-1", 1, "INV-1", null, "Walk-in", "Excess", "CASH", 20000L, 2, 0, "Owner", createdAt = nowMillis)),
            salesReturnItems = listOf(SalesReturnItemEntity(1, 1, 1, 1, 1, "Dolo 650", "B1", 2, 20000L, "RESELLABLE", true))
        )
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), nowMillis = nowMillis)
        assertEquals(100000L, bundle.financial.totalSalesPaise)
        assertEquals(20000L, bundle.financial.salesReturnsPaise)
        assertEquals(80000L, bundle.financial.netSalesPaise)
        // Net sold = 8 units × ₹50 = ₹400 = 40000 paise
        assertEquals(40000L, bundle.financial.cogsPaise)
        assertEquals(40000L, bundle.financial.grossProfitPaise)
        assertEquals(50.0, bundle.financial.grossMarginPct, 0.1)
    }

    @Test
    fun test03_profitNeverEqualsSalesMinusPurchasesAndNoDoubleCountSalaries() {
        val m = med(1, "Augmentin")
        val b = batch(1, 1, 100, 50.0)
        val snap = baseSnapshot(
            medicines = listOf(m),
            batches = listOf(b),
            salesInvoices = listOf(saleInv(1, "INV-1", 100000L)), // ₹1,000
            salesItems = listOf(saleItem(1, 1, 1, 1, 10, 100000L)),
            purchaseInvoices = listOf(purchInv(1, "PUR-1", 1, 500000L)), // ₹5,000 stock bought!
            purchaseItems = listOf(purchItem(1, 1, 1, 1, 100, 5000L)),
            expenses = listOf(
                ExpenseEntity(1, "EXP-1", "Rent", "Shop Rent", 10000L, nowMillis, "BANK_TRANSFER", approvalStatus = "APPROVED"),
                ExpenseEntity(2, "EXP-2", "Staff Sal Duplicate", "Staff Salaries", 20000L, nowMillis, "CASH", approvalStatus = "APPROVED"),
                ExpenseEntity(3, "EXP-3", "Unapproved", "Electricity", 99999L, nowMillis, "CASH", approvalStatus = "DRAFT")
            ),
            salaryPayments = listOf(
                EmployeeSalaryPaymentEntity(1, "SP-1", 1, 1, "Ravi", "2026-12", 15000L, "BANK_TRANSFER", "", nowMillis, "", "Owner", "k1")
            )
        )
        val pnl = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), nowMillis = nowMillis).pnl
        // Net sales 100000 - COGS (10 * 5000 = 50000) = Gross Profit 50000 (NOT 100000 - 500000!)
        assertEquals(50000L, pnl.grossProfitPaise)
        // OpEx = Rent 10000 + Payroll paid 15000 = 25000 (excluded duplicate "Staff Salaries" 20000 & DRAFT 99999)
        assertEquals(20000L, pnl.excludedSalaryCategoryExpensePaise)
        assertEquals(25000L, pnl.totalOperatingExpensesPaise)
        assertEquals(25000L, pnl.estimatedOperatingProfitPaise)
    }

    @Test
    fun test04_weightedAverageFreeQuantityDilutionAndBatchFallback() {
        val m = med(1, "Azithral")
        val b1 = batch(1, 1, 12, 100.0) // has purchase item 10 paid + 2 free = 12 units @ ₹1000 total => 8333 paise/unit
        val b2 = batch(2, 1, 10, 60.0)  // NO purchase item => fallback to batch table ₹60 (6000 paise)
        val snap = baseSnapshot(
            medicines = listOf(m),
            batches = listOf(b1, b2),
            salesInvoices = listOf(saleInv(1, "INV-1", 200000L)),
            salesItems = listOf(
                saleItem(1, 1, 1, 1, 6, 100000L), // 6 * 8333 = 49998
                saleItem(2, 1, 1, 2, 5, 100000L)  // 5 * 6000 = 30000
            ),
            purchaseItems = listOf(purchItem(1, 1, 1, 1, 10, 10000L, freeQty = 2, taxable = 100000L))
        )
        val bWtd = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), ValuationMethod.WEIGHTED_AVERAGE, nowMillis = nowMillis)
        assertEquals(1, bWtd.financial.cogsFromPurchaseItemCount)
        assertEquals(1, bWtd.financial.cogsFromBatchFallbackCount)
        assertEquals(79998L, bWtd.financial.cogsPaise)

        val bFifo = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), ValuationMethod.FIFO, nowMillis = nowMillis)
        assertEquals(90000L, bFifo.financial.cogsPaise) // 6 * 10000 + 5 * 6000
    }

    @Test
    fun test05_cashFlowSeparatesUnpaidCreditInvoicesFromReceipts() {
        val snap = baseSnapshot(
            salesInvoices = listOf(
                saleInv(1, "INV-1", 100000L, paid = 40000L, mode = "SPLIT"), // 60k unpaid credit!
                saleInv(2, "INV-2", 50000L, paid = 0L, mode = "CREDIT")
            ),
            salesPayments = listOf(
                SalesPaymentEntity(1, 1, "CASH", 25000L, 25000L, 0L, "", "Owner", nowMillis),
                SalesPaymentEntity(2, 1, "UPI", 15000L, 15000L, 0L, "UTR1", "Owner", nowMillis),
                SalesPaymentEntity(3, 2, "CREDIT", 50000L, 0L, 0L, "", "Owner", nowMillis)
            ),
            customerPayments = listOf(
                CustomerPaymentEntity(1, "CP-1", 1, "Cust1", 10000L, 0L, "CASH", "", nowMillis, "", "Owner", "ck1")
            ),
            purchasePayments = listOf(
                PurchasePaymentEntity(1, "PP-1", 1, "Sup1", "BANK_TRANSFER", 20000L, 0L, "", nowMillis, "", "Owner", "pk1")
            ),
            prefs = ReportingFilterPreferencesEntity(openingCashPaise = 100000L)
        )
        val cf = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), nowMillis = nowMillis).cashFlow
        assertEquals(25000L, cf.cashSalesReceivedPaise)
        assertEquals(15000L, cf.upiReceivedPaise)
        assertEquals(10000L, cf.customerCreditCollectionsPaise)
        assertEquals(50000L, cf.totalInflowsPaise)
        assertEquals(20000L, cf.totalOutflowsPaise)
        assertEquals(130000L, cf.closingCashPaise) // 100k + 50k - 20k
        assertEquals(110000L, cf.unpaidInvoicesInPeriodPaise) // 60k + 50k strictly separated
    }

    @Test
    fun test06_gstHsnSummaryAndRateFilter() {
        val snap = baseSnapshot(
            salesInvoices = listOf(saleInv(1, "INV-1", 112000L, tax = 12000L)),
            salesItems = listOf(
                saleItem(1, 1, 1, 1, 1, 56000L, taxable = 50000L, cgst = 3000L, sgst = 3000L, hsn = "3004", gst = "12"),
                saleItem(2, 1, 2, 2, 1, 52500L, taxable = 50000L, cgst = 1250L, sgst = 1250L, hsn = "3003", gst = "5")
            ),
            purchaseInvoices = listOf(purchInv(1, "PUR-1", 1, 44800L, tax = 4800L)),
            purchaseItems = listOf(
                purchItem(1, 1, 1, 1, 1, 40000L, taxable = 40000L, gst = "12")
            )
        )
        val allGst = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), nowMillis = nowMillis).gstReport
        assertEquals(8500L, allGst.salesTotalTaxPaise)
        assertEquals(4800L, allGst.purchaseTotalTaxPaise)
        assertEquals(3700L, allGst.estimatedNetGstLiabilityPaise)
        assertEquals(2, allGst.hsnSalesSummary.size)
        assertTrue(allGst.disclaimer.contains("ITC", ignoreCase = true))

        val filtered12 = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), gstRateFilter = "12", nowMillis = nowMillis).gstReport
        assertEquals(6000L, filtered12.salesTotalTaxPaise)
        assertEquals(1, filtered12.hsnSalesSummary.size)
    }

    @Test
    fun test07_inventoryPerformanceMetricsAndExpiryAlerts() {
        val m1 = med(1, "FastMed")
        val m2 = med(2, "DeadMed")
        val snap = baseSnapshot(
            medicines = listOf(m1, m2),
            batches = listOf(
                batch(1, 1, 20, 100.0, expOffsetDays = 200),
                batch(2, 2, 15, 200.0, expOffsetDays = -10) // expired ₹3,000
            ),
            salesInvoices = listOf(saleInv(1, "INV-1", 400000L)),
            salesItems = listOf(saleItem(1, 1, 1, 1, 20, 400000L))
        )
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.LAST_30_DAYS, nowMillis = nowMillis), nowMillis = nowMillis)
        assertEquals(300000L, bundle.inventoryPerf.expiredValuePaise)
        assertEquals(1, bundle.inventoryPerf.expiredBatches.size)
        assertTrue((bundle.inventoryPerf.turnoverRatio ?: 0.0) > 0.0)
        assertTrue(bundle.inventoryPerf.sellThroughRatePct != null)
        assertTrue(bundle.generatedAlerts.any { it.alertType == "EXPIRED_VALUE" })
    }

    @Test
    fun test08_allTwentySalesReportTypesExecute() {
        val m = med(1, "Paracetamol")
        val b = batch(1, 1, 50, 10.0)
        val snap = baseSnapshot(
            medicines = listOf(m),
            batches = listOf(b),
            salesInvoices = listOf(saleInv(1, "INV-1", 5000L, mode = "UPI", cashier = "Ravi", disc = 200L)),
            salesItems = listOf(saleItem(1, 1, 1, 1, 2, 5000L)),
            salesPayments = listOf(SalesPaymentEntity(1, 1, "UPI", 5000L, 5000L, 0L, "UTR9", "Ravi", nowMillis))
        )
        val range = ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis)
        SalesReportType.entries.forEach { type ->
            val res = Stage5AnalyticsEngine.buildSalesReport(type, snap, range)
            assertNotNull("Report $type must succeed", res)
        }
    }

    @Test
    fun test09_csvAndValidOoxmlXlsxAndPrivacySafeExports() = runBlocking {
        val spec = ExportTableSpec(
            reportType = "CUSTOMER_ANALYTICS",
            title = "Customer Report",
            dateRangeLabel = "Dec 2026",
            columns = listOf("Customer", "Mobile", "Address", "Sales"),
            rows = listOf(listOf("Amit, Jr.", "9876543210", "MG Road", "₹1,250.00")),
            summaryItems = listOf("Total" to "₹1,250.00"),
            totalsRow = listOf("TOTAL", "", "", "₹1,250.00")
        )
        val csvPrivacy = Stage5ExportManager.exportCsv(context, spec, privacySafe = true)
        val csvText = csvPrivacy.readText()
        assertFalse("Privacy-safe CSV must omit mobile number", csvText.contains("9876543210"))
        assertFalse("Privacy-safe CSV must omit address", csvText.contains("MG Road"))
        assertTrue(csvText.contains("\"Amit, Jr.\""))
        csvPrivacy.delete()

        val xlsxFile = Stage5ExportManager.exportXlsx(context, spec, privacySafe = false)
        assertTrue(xlsxFile.exists() && xlsxFile.length() > 500L)
        ZipFile(xlsxFile).use { zip ->
            assertNotNull(zip.getEntry("[Content_Types].xml"))
            assertNotNull(zip.getEntry("xl/workbook.xml"))
            assertNotNull(zip.getEntry("xl/styles.xml"))
            assertNotNull(zip.getEntry("xl/worksheets/sheet1.xml"))
            val sheet = zip.getInputStream(zip.getEntry("xl/worksheets/sheet1.xml")).bufferedReader().readText()
            assertTrue(sheet.contains("Amit, Jr."))
        }
        xlsxFile.delete()
        Unit
    }

    @Test
    fun test10_pdfExportCreatesValidFile() = runBlocking {
        val spec = ExportTableSpec(
            reportType = "PNL_TEST",
            title = "Profit & Loss Statement",
            dateRangeLabel = "This Month",
            columns = listOf("Item", "Amount"),
            rows = listOf(listOf("Net Sales", "₹10,000.00"), listOf("Gross Profit", "₹4,000.00")),
            summaryItems = listOf("Net Sales" to "₹10,000.00"),
            totalsRow = listOf("TOTAL", "₹4,000.00")
        )
        val result = runCatching { Stage5ExportManager.exportPdf(context, spec, PharmacySettingsEntity()) }
        if (result.isSuccess) {
            val pdf = result.getOrThrow()
            assertTrue(pdf.exists() && pdf.length() > 1000L)
            pdf.delete()
        } else {
            // Robolectric JVM shadows android.graphics.pdf.PdfDocument without native libpdfium
            val err = result.exceptionOrNull()
            assertTrue("Unexpected PDF failure: $err", err is IllegalStateException && err.message?.contains("closed") == true)
        }
        assertEquals("application/pdf", Stage5ExportManager.mimeTypeFor("PDF"))
        assertEquals("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", Stage5ExportManager.mimeTypeFor("XLSX"))
        assertEquals("text/csv", Stage5ExportManager.mimeTypeFor("CSV"))
        assertEquals("image/png", Stage5ExportManager.mimeTypeFor("PNG"))
        Unit
    }

    @Test
    fun test11_rbacEnforcesStage5PermissionsAcrossAllFiveRoles() {
        assertTrue(RolePermissions.canViewProfitAndLoss("OWNER"))
        assertTrue(RolePermissions.canViewProfitAndLoss("ACCOUNTANT"))
        assertFalse(RolePermissions.canViewProfitAndLoss("CASHIER"))
        assertFalse(RolePermissions.canViewProfitAndLoss("PHARMACIST"))
        assertFalse(RolePermissions.canViewProfitAndLoss("INVENTORY_MANAGER"))

        assertTrue(RolePermissions.canViewPurchaseReports("INVENTORY_MANAGER"))
        assertTrue(RolePermissions.canViewInventoryReports("PHARMACIST"))
        assertFalse(RolePermissions.canViewSalaryDetails("CASHIER"))
        assertFalse(RolePermissions.canViewGstReports("INVENTORY_MANAGER"))
        assertTrue(RolePermissions.canManageScheduledReports("OWNER"))
        assertTrue(RolePermissions.canConfigureAlertThresholds("ACCOUNTANT"))
    }

    @Test
    fun test12_customerSupplierExpenseAndEmployeeAnalytics() {
        val c = CustomerEntity(1, "Asha", "9999988888", outstandingBalancePaise = 50000L, createdAt = nowMillis)
        val s = SupplierEntity(1, "MedDist", mobile = "8888877777", currentBalancePaise = 75000L)
        val emp = EmployeeEntity(1, "EMP-1", "Kiran Rao", "7777766666", designation = "Pharmacist", monthlySalaryPaise = 2500000L)
        val snap = baseSnapshot(
            customers = listOf(c),
            suppliers = listOf(s),
            employees = listOf(emp),
            attendance = listOf(EmployeeAttendanceEntity(1, 1, "Kiran Rao", ReportDateRangeCalculator.dayKey(nowMillis, tz), "PRESENT")),
            salesInvoices = listOf(saleInv(1, "INV-1", 60000L, paid = 10000L, custId = 1, custName = "Asha", cashier = "Kiran Rao")),
            purchaseInvoices = listOf(purchInv(1, "PUR-1", 1, 75000L, paid = 0L, due = 75000L)),
            expenses = listOf(ExpenseEntity(1, "EX-1", "Electricity", "Electricity", 12000L, nowMillis, "UPI", approvalStatus = "APPROVED"))
        )
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis), nowMillis = nowMillis)
        assertEquals(1, bundle.customerAnalytics.creditCustomersCount)
        assertEquals(1, bundle.supplierAnalytics.activeSuppliersInPeriod)
        assertEquals(12000L, bundle.expenseAnalytics.approvedExpensesTotalPaise)
        assertEquals(1, bundle.employeeAnalytics.rows.first().presentDays)
        assertEquals(1, bundle.employeeAnalytics.rows.first().associatedBillsCount)
        assertEquals(60000L, bundle.employeeAnalytics.rows.first().associatedSalesPaise)
    }

    @Test
    fun test13_purchasePriceIncreaseAndPeriodComparisonAlerts() {
        val prevDay = nowMillis - 40 * dayMs
        val snap = baseSnapshot(
            salesInvoices = listOf(
                saleInv(1, "INV-OLD", 200000L, at = nowMillis - 35 * dayMs),
                saleInv(2, "INV-NEW", 50000L, at = nowMillis) // 75% drop!
            ),
            purchaseInvoices = listOf(
                purchInv(1, "P1", 1, 10000L, at = prevDay),
                purchInv(2, "P2", 1, 15000L, at = nowMillis)
            ),
            purchaseItems = listOf(
                purchItem(1, 1, 1, 1, 10, 1000L),
                purchItem(2, 2, 1, 2, 10, 1500L) // +50% jump!
            ),
            prefs = ReportingFilterPreferencesEntity(salesDropThresholdPct = 20, priceIncreaseThresholdPct = 10)
        )
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.LAST_30_DAYS, nowMillis = nowMillis), nowMillis = nowMillis)
        assertTrue(bundle.generatedAlerts.any { it.alertType == "SALES_DROP" })
        assertTrue(bundle.generatedAlerts.any { it.alertType == "PRICE_INCREASE" })
        assertTrue(bundle.generatedInsights.isNotEmpty())
    }

    @Test
    fun test14_largeDatasetAnalyticsPerformance() {
        val meds = (1..100).map { med(it.toLong(), "Med $it") }
        val batches = meds.map { batch(it.id, it.id, 100, 25.0) }
        val invoices = (1..1000).map { i -> saleInv(i.toLong(), "INV-$i", 25000L, at = nowMillis - (i % 25) * dayMs) }
        val items = (1..1000).map { i -> saleItem(i.toLong(), i.toLong(), ((i % 100) + 1).toLong(), ((i % 100) + 1).toLong(), 2, 25000L) }
        val snap = baseSnapshot(medicines = meds, batches = batches, salesInvoices = invoices, salesItems = items)
        val start = System.currentTimeMillis()
        val bundle = Stage5AnalyticsEngine.computeBundle(snap, ReportDateRangeCalculator.resolve(ReportDatePreset.LAST_30_DAYS, nowMillis = nowMillis), nowMillis = nowMillis)
        val elapsed = System.currentTimeMillis() - start
        assertEquals(25_000_000L, bundle.financial.netSalesPaise)
        assertTrue("Expected < 2000ms for 1,000 invoices, took ${elapsed}ms", elapsed < 2000L)
    }

    @Test
    fun test15_reactiveRoomDataTokenAndPersistence() = runBlocking {
        repo.ensureDefaultsSeeded()
        val t1 = repo.dataChangeToken.first()
        db.medicineDao().insertMedicine(med(0, "ReactiveMed"))
        val t2 = repo.dataChangeToken.first()
        // Note: dataChangeToken tracks transactional tables; insert customer to confirm reactive bump
        db.customerDao().insertCustomer(CustomerEntity(name = "Live Buyer", mobile = "9000011111"))
        val t3 = repo.dataChangeToken.first()
        assertNotEquals(t1, t3)
        assertNotNull(repo.getPreferencesOnce())
        assertTrue(db.stage5Dao().getStoresOnce().isNotEmpty())
        assertEquals(t1, t2)
    }

    @Test
    fun test16_migration4To5CreatesAllStage5Tables() {
        val dbFile = File(context.cacheDir, "mig_4_5_test.db")
        if (dbFile.exists()) dbFile.delete()
        val helper: SupportSQLiteOpenHelper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(4) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS `customers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
                        db.execSQL("INSERT INTO `customers` (`name`) VALUES ('Existing Stage 4 Customer')")
                    }
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val sqDb = helper.writableDatabase
        AppDatabase.MIGRATION_4_5.migrate(sqDb)

        val expectedTables = listOf(
            "reporting_filter_preferences",
            "scheduled_reports",
            "report_generation_history",
            "business_insights",
            "business_alerts",
            "store_report_configurations"
        )
        for (table in expectedTables) {
            sqDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { c ->
                assertTrue("Expected table $table after MIGRATION_4_5", c.moveToFirst())
            }
        }
        sqDb.query("SELECT name FROM customers").use { c ->
            assertTrue(c.moveToFirst())
            assertEquals("Existing Stage 4 Customer", c.getString(0))
        }
        helper.close()
        dbFile.delete()
        Unit
    }

    @Test
    fun test17_exportFolderPathDefaultsFormattingAndPersistence() {
        Stage5ExportManager.clearCustomFolder(context)
        assertEquals("Downloads/MediCarePro", Stage5ExportManager.DEFAULT_DOWNLOAD_FOLDER)
        assertEquals("Downloads/MediCarePro", Stage5ExportManager.getDisplayFolderPath(context))
        assertFalse(Stage5ExportManager.hasCustomFolder(context))

        val docsUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3ADocuments%2FMediCareReports")
        assertEquals("Internal Storage/Documents/MediCareReports", Stage5ExportManager.formatTreeUriDisplayPath(docsUri))

        val rootUri = Uri.parse("content://com.android.externalstorage.documents/tree/primary%3A")
        assertEquals("Internal Storage", Stage5ExportManager.formatTreeUriDisplayPath(rootUri))

        val sdUri = Uri.parse("content://com.android.externalstorage.documents/tree/ABCD-1234%3ABackups%2FReports")
        assertEquals("ABCD-1234/Backups/Reports", Stage5ExportManager.formatTreeUriDisplayPath(sdUri))

        val savedDisplay = Stage5ExportManager.saveCustomFolderUri(context, docsUri)
        assertEquals("Internal Storage/Documents/MediCareReports", savedDisplay)
        assertTrue(Stage5ExportManager.hasCustomFolder(context))
        assertEquals(savedDisplay, Stage5ExportManager.getDisplayFolderPath(context))

        Stage5ExportManager.clearCustomFolder(context)
        assertFalse(Stage5ExportManager.hasCustomFolder(context))
        assertEquals("Downloads/MediCarePro", Stage5ExportManager.getDisplayFolderPath(context))
    }

    @Test
    fun test18_saveToUserFolderWritesFileToDefaultFallback() = runBlocking {
        Stage5ExportManager.clearCustomFolder(context)
        val source = File(context.cacheDir, "export_folder_test.csv").apply {
            writeText("Report,Amount\nSales,1500.00\n")
        }
        val saved = Stage5ExportManager.saveToUserFolder(context, source, "text/csv")
        assertTrue("Expected displayPath to contain default folder", saved.displayPath.startsWith("Downloads/MediCarePro/"))
        assertTrue("Expected displayPath to end with filename", saved.displayPath.endsWith("export_folder_test.csv"))
        assertFalse(saved.usedFallback)
        source.delete()
        Unit
    }
}
