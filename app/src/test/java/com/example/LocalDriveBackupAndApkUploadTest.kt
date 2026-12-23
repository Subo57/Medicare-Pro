package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.*
import com.example.data.repository.AppUpdateInfo
import com.example.data.repository.AppUpdateManager
import com.example.utils.LocalDriveAutoBackupManager
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LocalDriveBackupAndApkUploadTest {

    @Test
    fun updateUrlAndErrorFormattingWorkWithoutFirestore() {
        val apk24Mb = (24.1 * 1024 * 1024).toLong()
        val count = AppUpdateManager.computeChunkCount(apk24Mb, AppUpdateInfo.DEFAULT_CHUNK_SIZE_BYTES)
        assertTrue("Expected > 100 chunks for 24.1 MB @ 128 KB, got $count", count in 190..200)
        assertTrue("Must stay well within MAX_CHUNK_INDEX=1500", count <= AppUpdateManager.MAX_CHUNK_INDEX)

        val err = AppUpdateManager.parseRestErrorMessage(
            """{"error":{"code":403,"message":"Missing or insufficient permissions."}}""",
            403
        )
        assertEquals("HTTP 403: Missing or insufficient permissions.", err)

        val quotaErr = AppUpdateManager.parseRestErrorMessage(
            """{"error":{"code":429,"message":"Quota exceeded.","status":"RESOURCE_EXHAUSTED"}}""",
            429
        )
        assertTrue(quotaErr.contains("free daily quota", ignoreCase = true))

        assertEquals(
            "https://drive.google.com/uc?export=download&id=1AbCdEfGhIjKlMnOp&confirm=t",
            AppUpdateManager.normalizeDownloadUrl("https://drive.google.com/file/d/1AbCdEfGhIjKlMnOp/view?usp=sharing")
        )
        assertEquals(
            "https://www.dropbox.com/s/xyz/app.apk?dl=1",
            AppUpdateManager.normalizeDownloadUrl("https://www.dropbox.com/s/xyz/app.apk?dl=0")
        )
        assertEquals(
            "https://files.catbox.moe/abc123.apk",
            AppUpdateManager.normalizeDownloadUrl("https://files.catbox.moe/abc123.apk")
        )

        val driveHtml = """
            <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
              <input type="hidden" name="id" value="1AbC">
              <input type="hidden" name="confirm" value="t">
              <input type="hidden" name="uuid" value="xyz-999">
            </form>
        """.trimIndent()
        val confirmUrl = AppUpdateManager.extractGoogleDriveConfirmUrl(driveHtml)
        assertNotNull(confirmUrl)
        assertTrue(confirmUrl!!.startsWith("https://drive.usercontent.google.com/download?"))
        assertTrue(confirmUrl.contains("uuid=xyz-999"))

        // UPLOADING drafts must never be shown to buyers
        val draft = AppUpdateInfo(
            updateId = "upd_1",
            fileName = "test.apk",
            chunkCount = 10,
            status = AppUpdateInfo.STATUS_UPLOADING
        )
        assertFalse(draft.isAvailable())
        val ready = draft.copy(status = AppUpdateInfo.STATUS_READY)
        assertTrue(ready.isAvailable())
    }

    @Test
    fun fullJsonAndCsvBackupRestoreSurvivesDataWipeWithoutDuplicates() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val srcDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dstDb = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()

        try {
            val now = System.currentTimeMillis()
            val medId = srcDb.medicineDao().insertMedicine(
                MedicineEntity(
                    name = "Dolo 650, Extra",
                    genericName = "Paracetamol",
                    brandName = "Dolo",
                    manufacturer = "Micro Labs",
                    category = "Fever",
                    composition = "Paracetamol 650mg",
                    strength = "650mg",
                    dosageForm = "Tablet",
                    packSize = "15s",
                    hsnCode = "3004",
                    defaultGstPercent = 12.0,
                    barcode = "8901234567890",
                    minStockLevel = 20,
                    rackNumber = "B2",
                    prescriptionRequired = false,
                    scheduleType = "OTC"
                )
            )
            val batchId = srcDb.batchDao().insertBatch(
                MedicineBatchEntity(
                    medicineId = medId,
                    batchNumber = "DL-2026A",
                    manufacturingDateMillis = now - 30L * 86_400_000L,
                    expiryDateMillis = now + 300L * 86_400_000L,
                    purchasePrice = 22.0,
                    mrp = 35.0,
                    sellingPrice = 30.0,
                    gstPercent = 12.0,
                    supplierName = "Pune Pharma",
                    availableStock = 50
                )
            )
            val custId = srcDb.customerDao().insertCustomer(
                CustomerEntity(name = "Ramesh Joshi", mobile = "9822001122")
            )
            val supId = srcDb.supplierDao().insertSupplier(
                SupplierEntity(name = "Pune Pharma", mobile = "9822334455", gstin = "27ABCDE1234F1Z5")
            )
            val invId = srcDb.salesDao().insertInvoice(
                SalesInvoiceEntity(
                    invoiceNumber = "MCP-26-0001",
                    customerId = custId,
                    customerName = "Ramesh Joshi",
                    placeOfSupply = "Maharashtra",
                    isInterState = false,
                    pricingMode = "INCLUSIVE",
                    totalItems = 1,
                    totalQuantity = 2,
                    subtotalTaxablePaise = 5357L,
                    itemDiscountTotalPaise = 0L,
                    cgstTotalPaise = 321L,
                    sgstTotalPaise = 322L,
                    igstTotalPaise = 0L,
                    taxTotalPaise = 643L,
                    preRoundTotalPaise = 6000L,
                    roundOffPaise = 0L,
                    grandTotalPaise = 6000L,
                    amountPaidPaise = 6000L,
                    balanceDuePaise = 0L,
                    paymentStatus = "PAID",
                    primaryPaymentMode = "CASH"
                )
            )
            srcDb.salesDao().insertItems(
                listOf(
                    SalesInvoiceItemEntity(
                        invoiceId = invId,
                        medicineId = medId,
                        batchId = batchId,
                        medicineName = "Dolo 650, Extra",
                        genericName = "Paracetamol",
                        hsnCode = "3004",
                        batchNumber = "DL-2026A",
                        expiryDateMillis = now + 300L * 86_400_000L,
                        quantity = 2,
                        mrpPaise = 3500L,
                        originalPricePaise = 3000L,
                        sellingPricePaise = 3000L,
                        gstPercent = "12",
                        taxableValuePaise = 5357L,
                        cgstPaise = 321L,
                        sgstPaise = 322L,
                        igstPaise = 0L,
                        lineTotalPaise = 6000L,
                        pricingMode = "INCLUSIVE"
                    )
                )
            )
            srcDb.purchaseDao().insertPurchase(
                PurchaseInvoiceEntity(
                    purchaseEntryNumber = "PUR-26-0001",
                    supplierInvoiceNumber = "SUP-77",
                    supplierId = supId,
                    supplierName = "Pune Pharma",
                    purchaseDateMillis = now,
                    invoiceDateMillis = now,
                    totalItems = 1,
                    totalQuantity = 50,
                    subtotalTaxablePaise = 110000L,
                    discountTotalPaise = 0L,
                    cgstTotalPaise = 6600L,
                    sgstTotalPaise = 6600L,
                    igstTotalPaise = 0L,
                    taxTotalPaise = 13200L,
                    preRoundTotalPaise = 123200L,
                    roundOffPaise = 0L,
                    grandTotalPaise = 123200L,
                    amountPaidPaise = 123200L,
                    balanceDuePaise = 0L,
                    paymentStatus = "PAID",
                    primaryPaymentMode = "BANK_TRANSFER"
                )
            )
            srcDb.expenseDao().insertExpense(
                ExpenseEntity(
                    expenseNumber = "EXP-001",
                    title = "Shop Electricity",
                    categoryName = "Utilities",
                    amountPaise = 150000L,
                    expenseDateMillis = now,
                    paymentMode = "UPI"
                )
            )
            srcDb.prescriptionDao().insertPrescription(
                PrescriptionEntity(
                    prescriptionNumber = "RX-001",
                    customerId = custId,
                    customerName = "Ramesh Joshi",
                    patientName = "Ramesh Joshi",
                    doctorName = "Dr. Kulkarni"
                )
            )
            srcDb.employeeDao().insertEmployee(
                EmployeeEntity(
                    employeeCode = "EMP-01",
                    fullName = "Anita Deshmukh",
                    mobile = "9800112233",
                    designation = "Pharmacist",
                    monthlySalaryPaise = 1800000L
                )
            )

            // Export full bundle (JSON + universal multi-section CSV + individual CSVs)
            val bundle = LocalDriveAutoBackupManager.buildFullBackupBundle(srcDb)
            assertTrue(bundle.totalRecords >= 8)
            assertTrue(bundle.masterCsv.contains("[TABLE:medicines]"))
            assertTrue(bundle.masterCsv.contains("[TABLE:salesInvoices]"))
            assertTrue(bundle.masterCsv.contains("\"Dolo 650, Extra\""))
            assertTrue(bundle.individualCsvs.containsKey(LocalDriveAutoBackupManager.FILE_INVENTORY_CSV))
            assertTrue(bundle.individualCsvs.containsKey(LocalDriveAutoBackupManager.FILE_SALES_CSV))

            // Restore from UNIVERSAL CSV into clean empty DB (simulates uninstall + reinstall!)
            val csvJson = LocalDriveAutoBackupManager.parseCsvToBackupJson(bundle.masterCsv)
            val resCsv = LocalDriveAutoBackupManager.restoreFromJsonObject(dstDb, csvJson, "CSV")
            assertTrue("Expected >= 9 restored records, got ${resCsv.totalRestored}", resCsv.totalRestored >= 9)
            assertEquals(1, dstDb.medicineDao().getAllMedicinesOnce().size)
            assertEquals("Dolo 650, Extra", dstDb.medicineDao().getAllMedicinesOnce().first().name)
            assertEquals(1, dstDb.batchDao().getAllBatchesOnce().size)
            assertEquals(50, dstDb.batchDao().getAllBatchesOnce().first().availableStock)
            assertEquals(1, dstDb.customerDao().getAllCustomersOnce().size)
            assertEquals(1, dstDb.supplierDao().getAllSuppliersOnce().size)
            assertEquals(1, dstDb.analyticsQueryDao().getAllSalesInvoices().size)
            assertEquals(1, dstDb.analyticsQueryDao().getAllPurchaseInvoices().size)
            assertEquals(1, dstDb.expenseDao().getAllExpensesOnce().size)
            assertEquals(1, dstDb.prescriptionDao().getAllPrescriptionsOnce().size)
            assertEquals(1, dstDb.employeeDao().getAllEmployeesOnce().size)

            // Re-import JSON into same DB -> must be 100% idempotent (0 duplicates)
            val resJsonDup = LocalDriveAutoBackupManager.restoreFromJsonObject(dstDb, JSONObject(bundle.masterJson), "JSON")
            assertEquals(0, resJsonDup.totalRestored)
            assertEquals(1, dstDb.medicineDao().getAllMedicinesOnce().size)
            assertEquals(1, dstDb.batchDao().getAllBatchesOnce().size)
        } finally {
            srcDb.close()
            dstDb.close()
        }
    }

    @Test
    fun plainInventoryCsvImportsCleanly() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val csv = """
                name,genericName,batchNumber,quantity,mrp,sellingPrice,purchasePrice
                "Azithral 500",Azithromycin,AZ-01,25,120.0,110.0,80.0
            """.trimIndent()
            val parsed = LocalDriveAutoBackupManager.parseCsvToBackupJson(csv)
            val res = LocalDriveAutoBackupManager.restoreFromJsonObject(db, parsed, "CSV")
            assertEquals(2, res.totalRestored) // 1 med + 1 batch
            assertEquals("Azithral 500", db.medicineDao().getAllMedicinesOnce().first().name)
            assertEquals("AZ-01", db.batchDao().getAllBatchesOnce().first().batchNumber)
            assertEquals(25, db.batchDao().getAllBatchesOnce().first().availableStock)
        } finally {
            db.close()
        }
    }
}
