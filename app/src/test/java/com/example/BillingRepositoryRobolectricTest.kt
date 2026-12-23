package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.data.repository.BillingRepository
import com.example.data.repository.CheckoutResult
import com.example.data.repository.PaymentSplitInput
import com.example.data.repository.ReturnLineRequest
import com.example.data.repository.ReturnResult
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.PaymentMode
import com.example.domain.PricingMode
import com.example.domain.ReturnCondition
import com.example.utils.ThermalPrinterManager
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.math.BigDecimal

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BillingRepositoryRobolectricTest {

    private lateinit var db: AppDatabase
    private lateinit var repo: BillingRepository
    private lateinit var context: Context

    private var medId: Long = 0L
    private var activeBatchId: Long = 0L
    private var expiredBatchId: Long = 0L
    private lateinit var customer: CustomerEntity

    @Before
    fun setup() = runTest {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = BillingRepository(db)

        db.settingsDao().upsertSettings(PharmacySettingsEntity())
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
                packSize = "15 Tabs",
                hsnCode = "3004",
                defaultGstPercent = 12.0,
                barcode = "8901117021045",
                minStockLevel = 5,
                rackNumber = "A1",
                prescriptionRequired = false,
                scheduleType = "OTC"
            )
        )
        val future = System.currentTimeMillis() + 86_400_000L * 180
        val past = System.currentTimeMillis() - 86_400_000L * 15

        activeBatchId = db.batchDao().insertBatch(
            MedicineBatchEntity(
                medicineId = medId,
                batchNumber = "ACT01",
                manufacturingDateMillis = System.currentTimeMillis() - 86_400_000L * 30,
                expiryDateMillis = future,
                purchasePrice = 20.0,
                mrp = 33.0,
                sellingPrice = 30.0,
                gstPercent = 12.0,
                supplierName = "Test Dist",
                availableStock = 10
            )
        )
        expiredBatchId = db.batchDao().insertBatch(
            MedicineBatchEntity(
                medicineId = medId,
                batchNumber = "EXP01",
                manufacturingDateMillis = past - 86_400_000L * 200,
                expiryDateMillis = past,
                purchasePrice = 18.0,
                mrp = 30.0,
                sellingPrice = 28.0,
                gstPercent = 12.0,
                supplierName = "Test Dist",
                availableStock = 5
            )
        )
        repo.ensureStage2Seeded()
        val cid = repo.saveCustomer(CustomerEntity(name = "Test Buyer", mobile = "9999999999", stateName = "Maharashtra"))
        customer = db.customerDao().getCustomerById(cid)!!
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun buildCalc(batchId: Long, batchNo: String, qty: Int, price: String = "100.00") =
        GstEngine.calculateInvoice(
            items = listOf(
                CartLineInput(
                    medicineId = medId,
                    batchId = batchId,
                    medicineName = "Dolo 650",
                    genericName = "Paracetamol",
                    hsnCode = "3004",
                    batchNumber = batchNo,
                    expiryDateMillis = System.currentTimeMillis() + 86_400_000L * 180,
                    availableStock = 10,
                    quantity = qty,
                    mrp = BigDecimal(price),
                    originalSellingPrice = BigDecimal(price),
                    sellingPrice = BigDecimal(price),
                    gstPercent = BigDecimal("12")
                )
            ),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.INCLUSIVE
        )

    @Test
    fun `cash checkout deducts stock and marks PAID`() = runTest {
        val calc = buildCalc(activeBatchId, "ACT01", qty = 2)
        val res = repo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise, 25000L)),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Owner"
        )
        assertTrue(res is CheckoutResult.Success)
        val inv = (res as CheckoutResult.Success).invoiceFull.invoice
        assertEquals("PAID", inv.paymentStatus)
        assertEquals(8, db.batchDao().getBatchById(activeBatchId)!!.availableStock)
    }

    @Test
    fun `split payment and credit update customer ledger accurately`() = runTest {
        val calc = buildCalc(activeBatchId, "ACT01", qty = 2, price = "100.00") // 200.00
        val res = repo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(
                PaymentSplitInput(PaymentMode.UPI, 8000L, 8000L, "UTR12345"),
                PaymentSplitInput(PaymentMode.CREDIT, 12000L, 0L)
            ),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Cashier"
        )
        assertTrue(res is CheckoutResult.Success)
        val inv = (res as CheckoutResult.Success).invoiceFull.invoice
        assertEquals("PARTIAL", inv.paymentStatus)
        assertEquals(8000L, inv.amountPaidPaise)
        assertEquals(12000L, inv.balanceDuePaise)
        val refreshed = db.customerDao().getCustomerById(customer.id)!!
        assertEquals(12000L, refreshed.outstandingBalancePaise)
    }

    @Test
    fun `insufficient stock rolls back cleanly`() = runTest {
        val calc = buildCalc(activeBatchId, "ACT01", qty = 25)
        val res = repo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise)),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Owner"
        )
        assertTrue(res is CheckoutResult.Error)
        assertEquals(10, db.batchDao().getBatchById(activeBatchId)!!.availableStock)
        assertEquals(0, repo.allInvoices.first().size)
    }

    @Test
    fun `expired batch is strictly blocked from billing`() = runTest {
        val calc = buildCalc(expiredBatchId, "EXP01", qty = 1)
        val res = repo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise)),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Owner"
        )
        assertTrue(res is CheckoutResult.Error)
        assertEquals(5, db.batchDao().getBatchById(expiredBatchId)!!.availableStock)
    }

    @Test
    fun `partial and full sales returns prevent over return and damaged stock stays un-restored`() = runTest {
        val calc = buildCalc(activeBatchId, "ACT01", qty = 3, price = "100.00")
        val sale = repo.completeCheckout(
            calculation = calc,
            customer = customer,
            placeOfSupply = "Maharashtra",
            payments = listOf(PaymentSplitInput(PaymentMode.UPI, calc.grandTotalPaise, referenceNumber = "UPI99")),
            invoiceTemplate = "TAX_INVOICE_A4",
            cashierName = "Owner"
        ) as CheckoutResult.Success

        val itemId = sale.invoiceFull.items.first().id
        // Stock after selling 3 from 10 -> 7
        assertEquals(7, db.batchDao().getBatchById(activeBatchId)!!.availableStock)

        // Return 1 resellable -> stock 8
        val r1 = repo.processSalesReturn(
            sale.invoiceFull.invoice.id,
            listOf(ReturnLineRequest(itemId, 1, ReturnCondition.RESELLABLE)),
            "Unused",
            "CASH",
            "Owner"
        )
        assertTrue(r1 is ReturnResult.Success)
        assertEquals(8, db.batchDao().getBatchById(activeBatchId)!!.availableStock)

        // Return 1 damaged -> stock stays 8!
        val r2 = repo.processSalesReturn(
            sale.invoiceFull.invoice.id,
            listOf(ReturnLineRequest(itemId, 1, ReturnCondition.DAMAGED)),
            "Broken seal",
            "CASH",
            "Owner"
        )
        assertTrue(r2 is ReturnResult.Success)
        assertEquals(8, db.batchDao().getBatchById(activeBatchId)!!.availableStock)

        // Over-return 2 when only 1 eligible left -> error!
        val rBad = repo.processSalesReturn(
            sale.invoiceFull.invoice.id,
            listOf(ReturnLineRequest(itemId, 2, ReturnCondition.RESELLABLE)),
            "Mistake",
            "CASH",
            "Owner"
        )
        assertTrue(rBad is ReturnResult.Error)

        // Return final 1 -> invoice becomes RETURNED
        val r3 = repo.processSalesReturn(
            sale.invoiceFull.invoice.id,
            listOf(ReturnLineRequest(itemId, 1, ReturnCondition.RESELLABLE)),
            "Final return",
            "CASH",
            "Owner"
        )
        assertTrue(r3 is ReturnResult.Success)
        assertEquals("RETURNED", db.salesDao().getInvoiceFullById(sale.invoiceFull.invoice.id)!!.invoice.status)
    }

    @Test
    fun `concurrent checkouts generate unique sequential invoices without losing stock`() = runTest {
        val calc = buildCalc(activeBatchId, "ACT01", qty = 1, price = "50.00")
        val jobs = (1..3).map {
            async {
                repo.completeCheckout(
                    calculation = calc,
                    customer = customer,
                    placeOfSupply = "Maharashtra",
                    payments = listOf(PaymentSplitInput(PaymentMode.CASH, calc.grandTotalPaise)),
                    invoiceTemplate = "TAX_INVOICE_A4",
                    cashierName = "Cashier"
                )
            }
        }
        val results = jobs.awaitAll()
        assertTrue(results.all { it is CheckoutResult.Success })
        val invoiceNumbers = results.map { (it as CheckoutResult.Success).invoiceFull.invoice.invoiceNumber }.toSet()
        assertEquals(3, invoiceNumbers.size)
        assertEquals(7, db.batchDao().getBatchById(activeBatchId)!!.availableStock)
    }

    @Test
    fun `thermal printer unavailable fails gracefully`() = runTest {
        val res = ThermalPrinterManager.sendBytesToPrinter(context, "", byteArrayOf(0x1B, 0x40))
        assertTrue(res.isFailure)
    }
}
