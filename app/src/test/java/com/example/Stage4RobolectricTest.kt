package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.EmployeeEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.PrescriptionEntity
import com.example.data.local.RecurringExpenseEntity
import com.example.data.local.RefillReminderEntity
import com.example.data.repository.Stage4Repository
import com.example.domain.BusinessPerformanceEngine
import com.example.domain.CustomerCreditEngine
import com.example.domain.MessageTemplateBuilder
import com.example.domain.PayrollCalculationEngine
import com.example.domain.RolePermissions
import com.example.utils.EncryptedBackupManager
import com.example.utils.SecureAttachmentStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Stage4RobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var secureStore: SecureAttachmentStore
    private lateinit var backupManager: EncryptedBackupManager
    private lateinit var repo: Stage4Repository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        secureStore = SecureAttachmentStore(context)
        backupManager = EncryptedBackupManager(context)
        repo = Stage4Repository(db, secureStore)
        runBlocking { repo.ensureStage4Seeded() }
    }

    @After
    fun teardown() {
        db.close()
    }

    @Test
    fun test01_expenseCategoriesSeeded() = runBlocking {
        val cats = repo.expenseCategories.first()
        assertEquals(13, cats.size)
        assertTrue(cats.any { it.name == "Shop Rent" })
        assertTrue(cats.any { it.name == "Staff Salaries" })
    }

    @Test
    fun test02_customerCrudAndSafeDelete() = runBlocking {
        val cid = repo.saveCustomer(
            CustomerEntity(name = "Asha Patil", mobile = "9822001100", city = "Pune", customerType = "REGULAR"),
            "OWNER"
        ).getOrThrow()
        assertTrue(cid > 0L)

        // No financial history -> deleted cleanly
        val msg = repo.deleteOrDeactivateCustomer(cid, "OWNER").getOrThrow()
        assertTrue(msg.contains("deleted", ignoreCase = true))
        assertNull(db.customerDao().getCustomerById(cid))
    }

    @Test
    fun test03_customerPaymentUpdatesBalanceAndPreventsDuplicates() = runBlocking {
        val cid = repo.saveCustomer(
            CustomerEntity(name = "Suresh Joshi", mobile = "9822002200", outstandingBalancePaise = 100000L),
            "OWNER"
        ).getOrThrow()

        val payRes = repo.recordCustomerPayment(
            customerId = cid,
            amountPaise = 40000L,
            paymentMode = "UPI",
            referenceNumber = "UTR123",
            notes = "Part payment",
            allocations = emptyList(),
            actorRole = "CASHIER",
            idempotencyKey = "idem-cust-1"
        )
        assertTrue(payRes.isSuccess)
        assertEquals(60000L, db.customerDao().getCustomerById(cid)?.outstandingBalancePaise)

        // Duplicate idempotencyKey blocked
        val dupRes = repo.recordCustomerPayment(
            customerId = cid,
            amountPaise = 40000L,
            paymentMode = "UPI",
            referenceNumber = "UTR123",
            notes = "Duplicate",
            allocations = emptyList(),
            actorRole = "CASHIER",
            idempotencyKey = "idem-cust-1"
        )
        assertTrue(dupRes.isFailure)

        // Customer now has payment history -> deactivate instead of delete
        val deactivateMsg = repo.deleteOrDeactivateCustomer(cid, "OWNER").getOrThrow()
        assertTrue(deactivateMsg.contains("deactivated", ignoreCase = true))
        assertFalse(db.customerDao().getCustomerById(cid)!!.isActive)
    }

    @Test
    fun test04_creditLimitWarningWithoutMutation() {
        val check = CustomerCreditEngine.evaluate(
            currentBalancePaise = 450000L,
            newCreditAmountPaise = 150000L,
            creditLimitPaise = 500000L
        )
        assertTrue(check.isExceeded)
        assertEquals(600000L, check.projectedBalancePaise)
        assertEquals(100000L, check.excessPaise)
        assertNotNull(check.warningMessage)
    }

    @Test
    fun test05_rbacEnforcedForAccountantAndCashier() = runBlocking {
        // Cashier cannot view/verify prescriptions
        assertFalse(RolePermissions.canViewPrescriptions("CASHIER"))
        assertFalse(RolePermissions.canVerifyPrescriptions("CASHIER"))
        assertFalse(RolePermissions.canViewPrescriptions("ACCOUNTANT"))

        // Accountant can approve expenses, manage payroll, view financials, NOT manage backups or prescriptions
        assertTrue(RolePermissions.canApproveExpenses("ACCOUNTANT"))
        assertTrue(RolePermissions.canManagePayroll("ACCOUNTANT"))
        assertTrue(RolePermissions.canViewFinancials("ACCOUNTANT"))
        assertFalse(RolePermissions.canManageBackups("ACCOUNTANT"))

        // Pharmacist can view & verify prescriptions
        assertTrue(RolePermissions.canViewPrescriptions("PHARMACIST"))
        assertTrue(RolePermissions.canVerifyPrescriptions("PHARMACIST"))

        val rxDenied = repo.createPrescription(
            PrescriptionEntity(prescriptionNumber = "", patientName = "Test", doctorName = "Dr. X"),
            actorRole = "CASHIER"
        )
        assertTrue(rxDenied.isFailure)
    }

    @Test
    fun test06_prescriptionManualVerificationAndDispensingGate() = runBlocking {
        val rxId = repo.createPrescription(
            PrescriptionEntity(prescriptionNumber = "", patientName = "Meera Rao", doctorName = "Dr. Kulkarni"),
            actorRole = "PHARMACIST"
        ).getOrThrow()

        // Dispensing MUST fail before manual verification
        val blockedDispense = repo.recordDispensing(
            rxId = rxId, invoiceId = null, invoiceNumber = "",
            medicineId = 1L, medicineName = "Crocin", batchId = 1L, batchNumber = "B1",
            quantity = 1, notes = "", actorRole = "PHARMACIST"
        )
        assertTrue(blockedDispense.isFailure)

        // Manually verify -> now dispensing succeeds
        assertTrue(repo.updatePrescriptionStatus(rxId, "VERIFIED", "Checked signature", "PHARMACIST").isSuccess)
        assertTrue(
            repo.recordDispensing(
                rxId = rxId, invoiceId = null, invoiceNumber = "INV-1",
                medicineId = 1L, medicineName = "Crocin", batchId = 1L, batchNumber = "B1",
                quantity = 2, notes = "", actorRole = "PHARMACIST"
            ).isSuccess
        )

        // Deleting dispensed Rx is blocked
        assertTrue(repo.deletePrescription(rxId, "OWNER").isFailure)
    }

    @Test
    fun test07_secureAttachmentEncryptDecryptAndSecureDelete() {
        val payload = "sensitive-rx-image-bytes-12345".toByteArray()
        val stored = secureStore.encryptAndSave(payload, isPrescription = true)
        val decrypted = secureStore.decryptBytes(stored.fileName, isPrescription = true)
        assertNotNull(decrypted)
        assertTrue(payload.contentEquals(decrypted))
        assertEquals(secureStore.sha256(payload), stored.sha256Checksum)

        assertTrue(secureStore.secureDelete(stored.fileName, isPrescription = true))
        assertNull(secureStore.decryptBytes(stored.fileName, isPrescription = true))
    }

    @Test
    fun test08_expenseApprovalLockAndRecurringDedupe() = runBlocking {
        val expId = repo.saveExpense(
            ExpenseEntity(
                expenseNumber = "",
                title = "Shop Electricity",
                categoryName = "Electricity",
                amountPaise = 250000L,
                expenseDateMillis = System.currentTimeMillis(),
                paymentMode = "UPI"
            ),
            actorRole = "ACCOUNTANT"
        ).getOrThrow()

        // Approve expense -> cannot delete afterward
        assertTrue(repo.approveOrRejectExpense(expId, true, "OWNER").isSuccess)
        assertTrue(repo.deleteExpense(expId, "OWNER").isFailure)

        // Recurring generation prevents duplicates
        val now = System.currentTimeMillis()
        repo.saveRecurringExpense(
            RecurringExpenseEntity(
                title = "Monthly Rent",
                categoryName = "Shop Rent",
                amountPaise = 1500000L,
                frequency = "MONTHLY",
                startDateMillis = now,
                nextDueDateMillis = now
            ),
            "OWNER"
        ).getOrThrow()

        val firstGen = repo.generateDueRecurringExpenses("OWNER", now).getOrThrow()
        assertEquals(1, firstGen)
        val secondGen = repo.generateDueRecurringExpenses("OWNER", now).getOrThrow()
        assertEquals(0, secondGen)
    }

    @Test
    fun test09_employeeAttendanceDedupeAndPayrollCalcVsPaid() = runBlocking {
        val empId = repo.saveEmployee(
            EmployeeEntity(
                employeeCode = "",
                fullName = "Rohan Desai",
                mobile = "9822998877",
                designation = "Pharmacist",
                monthlySalaryPaise = 3000000L // ₹30,000
            ),
            "OWNER"
        ).getOrThrow()
        val emp = db.employeeDao().getEmployeeById(empId)!!

        // Duplicate attendance for same day updates existing instead of adding a second row
        repo.markAttendance(emp, "2026-12-01", "PRESENT", "", "OWNER").getOrThrow()
        repo.markAttendance(emp, "2026-12-01", "HALF_DAY", "Morning only", "OWNER").getOrThrow()
        val monthAtt = db.employeeDao().getAttendanceForMonth(empId, "2026-12-%")
        assertEquals(1, monthAtt.size)
        assertEquals("HALF_DAY", monthAtt.first().status)

        val calc = PayrollCalculationEngine.calculate(
            monthlyBaseSalaryPaise = 3000000L,
            workingDaysBasis = 30,
            presentDays = 20,
            halfDays = 2,
            leaveDays = 2,
            weeklyOffDays = 4,
            bonusPaise = 100000L,
            allowancePaise = 50000L,
            deductionPaise = 50000L,
            advanceAdjustedPaise = 200000L,
            alreadyPaidPaise = 1000000L
        )
        // 27 payable days * ₹1,000 = ₹27,000 + 1,000 + 500 - 500 - 2,000 = ₹26,000 net; ₹16,000 remaining
        assertEquals(2700000L, calc.calculatedSalaryPaise)
        assertEquals(2600000L, calc.netPayablePaise)
        assertEquals(1600000L, calc.remainingDuePaise)
    }

    @Test
    fun test10_businessPerformanceNoDoubleCount() {
        val perf = BusinessPerformanceEngine.compute(
            salesRevenuePaise = 1000000L,
            salesReturnPaise = 50000L,
            estimatedCogsPaise = 650000L,
            approvedExpensesExcludingSalariesPaise = 100000L,
            salaryExpensesPaise = 150000L,
            customerReceivablesPaise = 200000L,
            supplierPayablesPaise = 120000L
        )
        assertEquals(950000L, perf.revenuePaise)
        assertEquals(300000L, perf.grossProfitEstimatePaise)
        assertEquals(50000L, perf.netOperatingProfitEstimatePaise)
    }

    @Test
    fun test11_encryptedBackupRoundTripAndTemplates() = runBlocking {
        repo.saveCustomer(CustomerEntity(name = "Backup Test", mobile = "9999999999"), "OWNER").getOrThrow()
        val file = backupManager.exportEncryptedBackup(db, "StrongPass123")
        assertTrue(file.exists())
        val summary = backupManager.verifyAndSummarizeBackup(file, "StrongPass123")
        assertEquals(1, summary["customers"])

        // Wrong password must fail
        val bad = runCatching { backupManager.verifyAndSummarizeBackup(file, "WrongPass") }
        assertTrue(bad.isFailure)

        // Message template smoke check
        val tpl = MessageTemplateBuilder.paymentReminderMessage("MediCare Pro", "Ramesh", 50000L)
        assertTrue(tpl.contains("₹500.00"))
        file.delete()
        Unit
    }

    @Test
    fun test12_refillReminderLifecycleAndAuditLogs() = runBlocking {
        val id = repo.saveRefillReminder(
            RefillReminderEntity(
                customerName = "Sunita",
                customerMobile = "9822112233",
                medicineName = "Telma 40",
                reminderDateMillis = System.currentTimeMillis()
            ),
            "PHARMACIST"
        ).getOrThrow()
        val rem = repo.allRefillReminders.first().first { it.id == id }
        repo.updateReminderStatus(rem, "COMPLETED", "PHARMACIST").getOrThrow()
        val updated = repo.allRefillReminders.first().first { it.id == id }
        assertEquals("COMPLETED", updated.status)
        assertTrue(repo.activityLogs.first().isNotEmpty())
    }

    @Test
    fun test13_migration3To4PreservesExistingCustomerRows() {
        val dbName = "migration_v3_v4_test.db"
        context.deleteDatabase(dbName)

        // Create a minimal v3 customers table matching Stage 2/3 columns
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(3) {
                    override fun onCreate(sqLiteDb: SupportSQLiteDatabase) {
                        sqLiteDb.execSQL(
                            """
                            CREATE TABLE IF NOT EXISTS customers (
                                id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                                name TEXT NOT NULL,
                                mobile TEXT NOT NULL,
                                address TEXT NOT NULL,
                                stateName TEXT NOT NULL,
                                gstin TEXT NOT NULL,
                                email TEXT NOT NULL,
                                outstandingBalancePaise INTEGER NOT NULL,
                                totalPurchasesPaise INTEGER NOT NULL,
                                isWalkIn INTEGER NOT NULL,
                                createdAt INTEGER NOT NULL
                            )
                            """.trimIndent()
                        )
                        sqLiteDb.execSQL(
                            "INSERT INTO customers (name, mobile, address, stateName, gstin, email, outstandingBalancePaise, totalPurchasesPaise, isWalkIn, createdAt) VALUES ('Legacy Customer', '9800000000', 'Pune', 'Maharashtra', '', '', 12000, 55000, 0, 1700000000000)"
                        )
                    }

                    override fun onUpgrade(sqLiteDb: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val db = helper.writableDatabase
        AppDatabase.MIGRATION_3_4.migrate(db)
        db.query("SELECT name, customerType, creditLimitPaise, isActive FROM customers").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("Legacy Customer", cursor.getString(0))
            assertEquals("REGULAR", cursor.getString(1))
            assertEquals(500000L, cursor.getLong(2))
            assertEquals(1, cursor.getInt(3))
        }
        listOf(
            "customer_payments",
            "customer_payment_allocations",
            "customer_ledger_entries",
            "prescriptions",
            "prescription_attachments",
            "prescription_dispensing_records",
            "refill_reminders",
            "expense_categories",
            "expenses",
            "recurring_expenses",
            "employees",
            "employee_attendance",
            "employee_salaries",
            "employee_salary_payments",
            "employee_activity_logs"
        ).forEach { table ->
            db.query("SELECT name FROM sqlite_master WHERE type='table' AND name='$table'").use { cursor ->
                assertTrue("Expected table $table to exist after MIGRATION_3_4", cursor.moveToFirst())
            }
        }
        helper.close()
        context.deleteDatabase(dbName)
    }
}
