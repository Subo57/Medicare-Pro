package com.example.data.repository

import android.graphics.Bitmap
import android.net.Uri
import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerLedgerEntryEntity
import com.example.data.local.CustomerPaymentAllocationEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.EmployeeActivityLogEntity
import com.example.data.local.EmployeeAttendanceEntity
import com.example.data.local.EmployeeEntity
import com.example.data.local.EmployeeSalaryEntity
import com.example.data.local.EmployeeSalaryPaymentEntity
import com.example.data.local.ExpenseCategoryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.InvoiceSequenceEntity
import com.example.data.local.PrescriptionAttachmentEntity
import com.example.data.local.PrescriptionDispensingRecordEntity
import com.example.data.local.PrescriptionEntity
import com.example.data.local.PrescriptionFull
import com.example.data.local.RecurringExpenseEntity
import com.example.data.local.RefillReminderEntity
import com.example.data.local.SalesInvoiceEntity
import com.example.domain.GstEngine
import com.example.domain.PayrollCalculationEngine
import com.example.domain.RolePermissions
import com.example.domain.Stage4Constants
import com.example.utils.SecureAttachmentStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

data class InvoiceAllocationRequest(
    val invoiceId: Long,
    val invoiceNumber: String,
    val amountPaise: Long
)

class Stage4Repository(
    private val database: AppDatabase,
    private val secureStore: SecureAttachmentStore
) {
    private val customerDao = database.customerDao()
    private val customerStage4Dao = database.customerStage4Dao()
    private val salesDao = database.salesDao()
    private val seqDao = database.invoiceSequenceDao()
    private val rxDao = database.prescriptionDao()
    private val expenseDao = database.expenseDao()
    private val employeeDao = database.employeeDao()

    val allCustomers: Flow<List<CustomerEntity>> = customerStage4Dao.observeAllCustomers()
    val allCustomerPayments: Flow<List<CustomerPaymentEntity>> = customerStage4Dao.observeAllPayments()
    val recentCustomerLedger: Flow<List<CustomerLedgerEntryEntity>> = customerStage4Dao.observeRecentLedgerEntries()
    val totalReceivablePaise: Flow<Long> = customerStage4Dao.observeTotalReceivablePaise()

    val allPrescriptions: Flow<List<PrescriptionFull>> = rxDao.observeAllPrescriptions()
    val allDispensingRecords: Flow<List<PrescriptionDispensingRecordEntity>> = rxDao.observeAllDispensingRecords()
    val allRefillReminders: Flow<List<RefillReminderEntity>> = rxDao.observeAllRefillReminders()

    val expenseCategories: Flow<List<ExpenseCategoryEntity>> = expenseDao.observeCategories()
    val allExpenses: Flow<List<ExpenseEntity>> = expenseDao.observeAllExpenses()
    val recurringExpenses: Flow<List<RecurringExpenseEntity>> = expenseDao.observeRecurringExpenses()

    val allEmployees: Flow<List<EmployeeEntity>> = employeeDao.observeAllEmployees()
    val allAttendance: Flow<List<EmployeeAttendanceEntity>> = employeeDao.observeAllAttendance()
    val allSalaries: Flow<List<EmployeeSalaryEntity>> = employeeDao.observeAllSalaries()
    val allSalaryPayments: Flow<List<EmployeeSalaryPaymentEntity>> = employeeDao.observeAllSalaryPayments()
    val activityLogs: Flow<List<EmployeeActivityLogEntity>> = employeeDao.observeActivityLogs()

    fun observeCustomer(id: Long): Flow<CustomerEntity?> = customerStage4Dao.observeCustomerById(id)
    fun observeCustomerInvoices(id: Long): Flow<List<SalesInvoiceEntity>> = customerStage4Dao.observeInvoicesForCustomer(id)
    fun observeCustomerPayments(id: Long): Flow<List<CustomerPaymentEntity>> = customerStage4Dao.observePaymentsForCustomer(id)
    fun observeCustomerLedger(id: Long): Flow<List<CustomerLedgerEntryEntity>> = customerStage4Dao.observeLedgerForCustomer(id)
    fun observeCustomerPrescriptions(id: Long): Flow<List<PrescriptionEntity>> = rxDao.observePrescriptionsForCustomer(id)
    fun observeCustomerReminders(id: Long): Flow<List<RefillReminderEntity>> = rxDao.observeRemindersForCustomer(id)
    fun observePrescription(id: Long): Flow<PrescriptionFull?> = rxDao.observePrescriptionById(id)
    fun observeEmployee(id: Long): Flow<EmployeeEntity?> = employeeDao.observeEmployeeById(id)
    fun observeEmployeeAttendance(id: Long): Flow<List<EmployeeAttendanceEntity>> = employeeDao.observeAttendanceForEmployee(id)

    suspend fun ensureStage4Seeded() = withContext(Dispatchers.IO) {
        if (expenseDao.countCategories() == 0) {
            expenseDao.insertCategories(
                Stage4Constants.EXPENSE_CATEGORIES.map {
                    ExpenseCategoryEntity(name = it, description = "Standard pharmacy operating expense", isSystem = true)
                }
            )
        }
        listOf(
            "CPAY-26-" to 100L,
            "RX-26-" to 1000L,
            "EXP-26-" to 1000L,
            "SAL-26-" to 100L,
            "EMP-26-" to 100L
        ).forEach { (prefix, start) ->
            if (seqDao.getSequence(prefix) == null) {
                seqDao.upsertSequence(InvoiceSequenceEntity(prefixKey = prefix, lastNumber = start))
            }
        }
    }

    private suspend fun nextSequence(prefix: String, defaultStart: Long, exists: suspend (String) -> Boolean): String {
        val seq = seqDao.getSequence(prefix) ?: InvoiceSequenceEntity(prefixKey = prefix, lastNumber = defaultStart)
        var num = seq.lastNumber + 1
        var candidate = "$prefix$num"
        while (exists(candidate)) {
            num += 1
            candidate = "$prefix$num"
        }
        seqDao.upsertSequence(seq.copy(lastNumber = num, updatedAt = System.currentTimeMillis()))
        return candidate
    }

    suspend fun logActivity(
        actorRole: String,
        module: String,
        action: String,
        targetType: String,
        targetId: String,
        summary: String
    ): Unit = withContext(Dispatchers.IO) {
        employeeDao.insertActivityLog(
            EmployeeActivityLogEntity(
                actorName = RolePermissions.displayName(actorRole),
                actorRole = actorRole.uppercase(),
                module = module,
                action = action,
                targetType = targetType,
                targetId = targetId,
                summary = summary
            )
        )
    }

    // ==================== CUSTOMERS & CREDIT LEDGER ====================

    suspend fun saveCustomer(customer: CustomerEntity, actorRole: String): Result<Long> = withContext(Dispatchers.IO) {
        if (customer.name.isBlank()) return@withContext Result.failure(IllegalArgumentException("Customer name is required."))
        runCatching {
            val isNew = customer.id == 0L
            val stamped = customer.copy(
                name = customer.name.trim(),
                mobile = customer.mobile.trim(),
                altMobile = customer.altMobile.trim(),
                updatedAt = System.currentTimeMillis()
            )
            val id = if (isNew) customerDao.insertCustomer(stamped) else {
                customerDao.updateCustomer(stamped)
                stamped.id
            }
            logActivity(
                actorRole = actorRole,
                module = "CUSTOMER",
                action = if (isNew) "CREATE" else "UPDATE",
                targetType = "Customer",
                targetId = id.toString(),
                summary = "${if (isNew) "Added" else "Updated"} customer ${stamped.name}"
            )
            id
        }
    }

    suspend fun deleteOrDeactivateCustomer(customerId: Long, actorRole: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cust = customerDao.getCustomerById(customerId) ?: throw IllegalStateException("Customer not found.")
            if (cust.isWalkIn) throw IllegalStateException("Walk-in Customer system profile cannot be deleted.")
            val hasHistory = customerStage4Dao.countInvoicesForCustomer(customerId) > 0 ||
                customerStage4Dao.countPaymentsForCustomer(customerId) > 0 ||
                customerStage4Dao.countLedgerForCustomer(customerId) > 0
            if (hasHistory) {
                customerDao.updateCustomer(cust.copy(isActive = false, updatedAt = System.currentTimeMillis()))
                logActivity(actorRole, "CUSTOMER", "UPDATE", "Customer", customerId.toString(), "Deactivated customer ${cust.name} (history preserved)")
                "Customer has financial history and was safely deactivated instead of deleted."
            } else {
                customerStage4Dao.deleteCustomerById(customerId)
                logActivity(actorRole, "CUSTOMER", "DELETE", "Customer", customerId.toString(), "Deleted customer ${cust.name}")
                "Customer deleted successfully."
            }
        }
    }

    suspend fun updateCustomerCreditLimit(customerId: Long, newLimitPaise: Long, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canEditCreditLimit(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can modify credit limits."))
        }
        runCatching {
            val cust = customerDao.getCustomerById(customerId) ?: throw IllegalStateException("Customer not found.")
            customerDao.updateCustomer(cust.copy(creditLimitPaise = newLimitPaise.coerceAtLeast(0L), updatedAt = System.currentTimeMillis()))
            logActivity(
                actorRole, "CUSTOMER", "UPDATE", "CustomerCreditLimit", customerId.toString(),
                "Updated credit limit for ${cust.name} to ${GstEngine.formatPaise(newLimitPaise.coerceAtLeast(0L))}"
            )
        }
    }

    suspend fun recordCustomerPayment(
        customerId: Long,
        amountPaise: Long,
        paymentMode: String,
        referenceNumber: String,
        notes: String,
        allocations: List<InvoiceAllocationRequest>,
        actorRole: String,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<CustomerPaymentEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canCollectCustomerPayments(actorRole)) {
            return@withContext Result.failure(SecurityException("Role cannot collect customer payments."))
        }
        if (amountPaise <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Payment amount must be greater than zero."))
        }
        runCatching {
            database.withTransaction {
                if (customerStage4Dao.countPaymentByIdempotencyKey(idempotencyKey) > 0) {
                    throw IllegalStateException("Duplicate payment prevented.")
                }
                val cust = customerDao.getCustomerById(customerId) ?: throw IllegalStateException("Customer not found.")
                val payNo = nextSequence("CPAY-26-", 100L) { customerStage4Dao.countPaymentByNumber(it) > 0 }

                val totalAllocated = allocations.filter { it.amountPaise > 0L }.sumOf { it.amountPaise }
                if (totalAllocated > amountPaise) {
                    throw IllegalArgumentException("Allocated total exceeds payment amount.")
                }
                val unallocated = (amountPaise - totalAllocated).coerceAtLeast(0L)

                val entity = CustomerPaymentEntity(
                    paymentNumber = payNo,
                    customerId = customerId,
                    customerName = cust.name,
                    amountPaise = amountPaise,
                    unallocatedPaise = unallocated,
                    paymentMode = paymentMode,
                    referenceNumber = referenceNumber.trim(),
                    notes = notes.trim(),
                    recordedBy = RolePermissions.displayName(actorRole),
                    idempotencyKey = idempotencyKey
                )
                val paymentId = customerStage4Dao.insertPayment(entity)

                val allocEntities = allocations.filter { it.amountPaise > 0L }.map { req ->
                    val invFull = salesDao.getInvoiceFullById(req.invoiceId)
                    if (invFull != null && invFull.invoice.status != "CANCELLED") {
                        val inv = invFull.invoice
                        val applied = req.amountPaise.coerceAtMost(inv.balanceDuePaise)
                        val newPaid = inv.amountPaidPaise + applied
                        val newDue = (inv.grandTotalPaise - newPaid).coerceAtLeast(0L)
                        salesDao.updateInvoice(
                            inv.copy(
                                amountPaidPaise = newPaid,
                                balanceDuePaise = newDue,
                                paymentStatus = if (newDue == 0L) "PAID" else "PARTIAL"
                            )
                        )
                    }
                    CustomerPaymentAllocationEntity(
                        paymentId = paymentId,
                        invoiceId = req.invoiceId,
                        invoiceNumber = req.invoiceNumber,
                        allocatedPaise = req.amountPaise
                    )
                }
                if (allocEntities.isNotEmpty()) {
                    customerStage4Dao.insertAllocations(allocEntities)
                }

                // Update customer balance (advance payments reduce balance below zero as credit)
                val newBalance = cust.outstandingBalancePaise - amountPaise
                customerDao.updateCustomer(
                    cust.copy(
                        outstandingBalancePaise = newBalance,
                        updatedAt = System.currentTimeMillis()
                    )
                )
                customerStage4Dao.insertLedgerEntry(
                    CustomerLedgerEntryEntity(
                        customerId = customerId,
                        entryType = "PAYMENT",
                        referenceNumber = payNo,
                        debitPaise = 0L,
                        creditPaise = amountPaise,
                        balanceAfterPaise = newBalance,
                        notes = "$paymentMode payment${if (unallocated > 0) " (Unallocated/Advance: ${GstEngine.formatPaise(unallocated)})" else ""}"
                    )
                )
                employeeDao.insertActivityLog(
                    EmployeeActivityLogEntity(
                        actorName = RolePermissions.displayName(actorRole),
                        actorRole = actorRole.uppercase(),
                        module = "CUSTOMER",
                        action = "PAY",
                        targetType = "CustomerPayment",
                        targetId = payNo,
                        summary = "Collected ${GstEngine.formatPaise(amountPaise)} from ${cust.name} via $paymentMode"
                    )
                )
                entity.copy(id = paymentId)
            }
        }
    }

    // ==================== PRESCRIPTIONS & REFILL REMINDERS ====================

    suspend fun createPrescription(
        rx: PrescriptionEntity,
        imageUri: Uri? = null,
        capturedBitmap: Bitmap? = null,
        rotationDegrees: Int = 0,
        actorRole: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canViewPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Pharmacist or Owner can record prescriptions."))
        }
        if (rx.patientName.isBlank() || rx.doctorName.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Patient name and doctor name are required."))
        }
        runCatching {
            val stored = when {
                capturedBitmap != null -> secureStore.saveBitmap(capturedBitmap, isPrescription = true)
                imageUri != null -> secureStore.saveImageFromUri(imageUri, isPrescription = true, rotationDegrees = rotationDegrees)
                else -> null
            }
            database.withTransaction {
                val rxNo = nextSequence("RX-26-", 1000L) { rxDao.countByNumber(it) > 0 }
                val id = rxDao.insertPrescription(
                    rx.copy(
                        prescriptionNumber = rxNo,
                        patientName = rx.patientName.trim(),
                        doctorName = rx.doctorName.trim(),
                        status = "PENDING_VERIFICATION",
                        category = if (rx.category in listOf("REFILL", "NEW")) rx.category else "PENDING_VERIFICATION",
                        createdBy = RolePermissions.displayName(actorRole),
                        updatedAt = System.currentTimeMillis()
                    )
                )
                if (stored != null) {
                    rxDao.insertAttachment(
                        PrescriptionAttachmentEntity(
                            prescriptionId = id,
                            encryptedFileName = stored.fileName,
                            originalSizeBytes = stored.sizeBytes,
                            rotationDegrees = rotationDegrees,
                            sha256Checksum = stored.sha256Checksum,
                            uploadedBy = RolePermissions.displayName(actorRole)
                        )
                    )
                }
                employeeDao.insertActivityLog(
                    EmployeeActivityLogEntity(
                        actorName = RolePermissions.displayName(actorRole),
                        actorRole = actorRole.uppercase(),
                        module = "PRESCRIPTION",
                        action = "CREATE",
                        targetType = "Prescription",
                        targetId = rxNo,
                        summary = "Saved prescription $rxNo for ${rx.patientName} (Dr. ${rx.doctorName}) — manual verification pending"
                    )
                )
                id
            }
        }
    }

    suspend fun addAttachmentToPrescription(
        rxId: Long,
        imageUri: Uri? = null,
        bitmap: Bitmap? = null,
        actorRole: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canViewPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Access denied to prescriptions."))
        }
        runCatching {
            val stored = when {
                bitmap != null -> secureStore.saveBitmap(bitmap, isPrescription = true)
                imageUri != null -> secureStore.saveImageFromUri(imageUri, isPrescription = true)
                else -> throw IllegalArgumentException("No image provided.")
            } ?: throw IllegalStateException("Could not encrypt attachment.")
            rxDao.insertAttachment(
                PrescriptionAttachmentEntity(
                    prescriptionId = rxId,
                    encryptedFileName = stored.fileName,
                    originalSizeBytes = stored.sizeBytes,
                    sha256Checksum = stored.sha256Checksum,
                    uploadedBy = RolePermissions.displayName(actorRole)
                )
            )
            logActivity(actorRole, "PRESCRIPTION", "UPDATE", "PrescriptionAttachment", rxId.toString(), "Added encrypted attachment to prescription #$rxId")
        }
    }

    suspend fun rotateAttachment(attachmentId: Long, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canViewPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Access denied."))
        }
        runCatching {
            val att = rxDao.getAttachmentById(attachmentId) ?: throw IllegalStateException("Attachment not found.")
            val rotated = secureStore.rotateStoredImage(att.encryptedFileName, isPrescription = true, addDegrees = 90)
                ?: throw IllegalStateException("Could not rotate image.")
            rxDao.deleteAttachment(att)
            rxDao.insertAttachment(
                att.copy(
                    id = 0L,
                    encryptedFileName = rotated.fileName,
                    originalSizeBytes = rotated.sizeBytes,
                    rotationDegrees = (att.rotationDegrees + 90) % 360,
                    sha256Checksum = rotated.sha256Checksum
                )
            )
            logActivity(actorRole, "PRESCRIPTION", "UPDATE", "PrescriptionAttachment", att.prescriptionId.toString(), "Rotated prescription image 90°")
        }
    }

    suspend fun cropAttachmentCenter(attachmentId: Long, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canViewPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Access denied."))
        }
        runCatching {
            val att = rxDao.getAttachmentById(attachmentId) ?: throw IllegalStateException("Attachment not found.")
            val cropped = secureStore.cropStoredImageCenter(att.encryptedFileName, isPrescription = true)
                ?: throw IllegalStateException("Could not crop image.")
            rxDao.deleteAttachment(att)
            rxDao.insertAttachment(
                att.copy(
                    id = 0L,
                    encryptedFileName = cropped.fileName,
                    originalSizeBytes = cropped.sizeBytes,
                    sha256Checksum = cropped.sha256Checksum
                )
            )
            logActivity(actorRole, "PRESCRIPTION", "UPDATE", "PrescriptionAttachment", att.prescriptionId.toString(), "Cropped prescription image")
        }
    }

    /**
     * Manual pharmacist verification ONLY — zero automated/AI approval.
     */
    suspend fun updatePrescriptionStatus(
        rxId: Long,
        newStatus: String,
        notes: String,
        actorRole: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canVerifyPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Pharmacist or Owner can verify/reject prescriptions."))
        }
        runCatching {
            val full = rxDao.getPrescriptionFullById(rxId) ?: throw IllegalStateException("Prescription not found.")
            val rx = full.prescription
            val verifiedBy = if (newStatus == "VERIFIED") RolePermissions.displayName(actorRole) else rx.verifiedBy
            val verifiedAt = if (newStatus == "VERIFIED") System.currentTimeMillis() else rx.verifiedAtMillis
            rxDao.updatePrescription(
                rx.copy(
                    status = newStatus,
                    category = when (newStatus) {
                        "ARCHIVED" -> "ARCHIVED"
                        "VERIFIED" -> "VERIFIED"
                        "REJECTED" -> "REJECTED"
                        else -> rx.category
                    },
                    isArchived = newStatus == "ARCHIVED",
                    verifiedBy = verifiedBy,
                    verifiedAtMillis = verifiedAt,
                    notes = notes.ifBlank { rx.notes },
                    updatedAt = System.currentTimeMillis()
                )
            )
            logActivity(
                actorRole, "PRESCRIPTION",
                if (newStatus == "VERIFIED") "VERIFY" else if (newStatus == "REJECTED") "REJECT" else "UPDATE",
                "Prescription", rx.prescriptionNumber,
                "Marked ${rx.prescriptionNumber} as $newStatus"
            )
        }
    }

    suspend fun deletePrescription(rxId: Long, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canVerifyPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Pharmacist or Owner can delete prescriptions."))
        }
        runCatching {
            val full = rxDao.getPrescriptionFullById(rxId) ?: throw IllegalStateException("Prescription not found.")
            if (rxDao.countDispensingForPrescription(rxId) > 0) {
                throw IllegalStateException("Prescription has dispensing history and cannot be deleted. Archive it instead.")
            }
            full.attachments.forEach { secureStore.secureDelete(it.encryptedFileName, isPrescription = true) }
            rxDao.deletePrescription(full.prescription)
            logActivity(actorRole, "PRESCRIPTION", "DELETE", "Prescription", full.prescription.prescriptionNumber, "Securely deleted prescription and encrypted images")
        }
    }

    suspend fun recordDispensing(
        rxId: Long,
        invoiceId: Long?,
        invoiceNumber: String,
        medicineId: Long,
        medicineName: String,
        batchId: Long,
        batchNumber: String,
        quantity: Int,
        notes: String,
        actorRole: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canVerifyPrescriptions(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Pharmacist or Owner can link dispensing records."))
        }
        runCatching {
            val full = rxDao.getPrescriptionFullById(rxId) ?: throw IllegalStateException("Prescription not found.")
            if (full.prescription.status != "VERIFIED") {
                throw IllegalStateException("Prescription must be manually verified before recording dispensing.")
            }
            rxDao.insertDispensingRecord(
                PrescriptionDispensingRecordEntity(
                    prescriptionId = rxId,
                    prescriptionNumber = full.prescription.prescriptionNumber,
                    invoiceId = invoiceId,
                    invoiceNumber = invoiceNumber,
                    medicineId = medicineId,
                    medicineName = medicineName,
                    batchId = batchId,
                    batchNumber = batchNumber,
                    quantity = quantity,
                    verifiedBy = RolePermissions.displayName(actorRole),
                    notes = notes
                )
            )
            logActivity(
                actorRole, "PRESCRIPTION", "CREATE", "DispensingRecord", full.prescription.prescriptionNumber,
                "Dispensed $quantity × $medicineName ($batchNumber) under ${full.prescription.prescriptionNumber}"
            )
        }
    }

    suspend fun saveRefillReminder(reminder: RefillReminderEntity, actorRole: String): Result<Long> = withContext(Dispatchers.IO) {
        runCatching {
            val id = if (reminder.id == 0L) rxDao.insertRefillReminder(reminder) else {
                rxDao.updateRefillReminder(reminder)
                reminder.id
            }
            logActivity(actorRole, "PRESCRIPTION", "CREATE", "RefillReminder", id.toString(), "Set refill reminder for ${reminder.customerName}")
            id
        }
    }

    suspend fun updateReminderStatus(reminder: RefillReminderEntity, newStatus: String, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            rxDao.updateRefillReminder(reminder.copy(status = newStatus))
            logActivity(actorRole, "PRESCRIPTION", "UPDATE", "RefillReminder", reminder.id.toString(), "Marked refill reminder $newStatus for ${reminder.customerName}")
        }
    }

    // ==================== EXPENSES & RECURRING EXPENSES ====================

    suspend fun saveExpense(
        expense: ExpenseEntity,
        receiptUri: Uri? = null,
        receiptBitmap: Bitmap? = null,
        actorRole: String
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageExpenses(actorRole)) {
            return@withContext Result.failure(SecurityException("Role cannot manage expenses."))
        }
        if (expense.title.isBlank() || expense.amountPaise <= 0L) {
            return@withContext Result.failure(IllegalArgumentException("Enter a valid expense title and amount."))
        }
        runCatching {
            val storedReceipt = when {
                receiptBitmap != null -> secureStore.saveBitmap(receiptBitmap, isPrescription = false)
                receiptUri != null -> secureStore.saveImageFromUri(receiptUri, isPrescription = false)
                else -> null
            }
            database.withTransaction {
                if (expense.id == 0L) {
                    val expNo = nextSequence("EXP-26-", 1000L) { expenseDao.countByNumber(it) > 0 }
                    val id = expenseDao.insertExpense(
                        expense.copy(
                            expenseNumber = expNo,
                            title = expense.title.trim(),
                            receiptFileName = storedReceipt?.fileName ?: expense.receiptFileName,
                            approvalStatus = "DRAFT",
                            createdBy = RolePermissions.displayName(actorRole)
                        )
                    )
                    logActivity(actorRole, "EXPENSE", "CREATE", "Expense", expNo, "Added draft expense ${expense.title} (${GstEngine.formatPaise(expense.amountPaise)})")
                    id
                } else {
                    val existing = expenseDao.getExpenseById(expense.id) ?: throw IllegalStateException("Expense not found.")
                    if (existing.approvalStatus == "APPROVED") {
                        throw IllegalStateException("Approved expenses cannot be silently edited.")
                    }
                    expenseDao.updateExpense(
                        expense.copy(
                            receiptFileName = storedReceipt?.fileName ?: existing.receiptFileName
                        )
                    )
                    logActivity(actorRole, "EXPENSE", "UPDATE", "Expense", existing.expenseNumber, "Updated draft expense ${expense.title}")
                    expense.id
                }
            }
        }
    }

    suspend fun approveOrRejectExpense(expenseId: Long, approve: Boolean, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canApproveExpenses(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can approve/reject expenses."))
        }
        runCatching {
            val existing = expenseDao.getExpenseById(expenseId) ?: throw IllegalStateException("Expense not found.")
            expenseDao.updateExpense(
                existing.copy(
                    approvalStatus = if (approve) "APPROVED" else "REJECTED",
                    approvedBy = RolePermissions.displayName(actorRole),
                    approvedAt = System.currentTimeMillis()
                )
            )
            logActivity(
                actorRole, "EXPENSE", if (approve) "APPROVE" else "REJECT",
                "Expense", existing.expenseNumber,
                "${if (approve) "Approved" else "Rejected"} expense ${existing.title} (${GstEngine.formatPaise(existing.amountPaise)})"
            )
        }
    }

    suspend fun deleteExpense(expenseId: Long, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageExpenses(actorRole)) {
            return@withContext Result.failure(SecurityException("Role cannot delete expenses."))
        }
        runCatching {
            val existing = expenseDao.getExpenseById(expenseId) ?: throw IllegalStateException("Expense not found.")
            if (existing.approvalStatus == "APPROVED") {
                throw IllegalStateException("Approved expenses are locked and cannot be deleted.")
            }
            existing.receiptFileName?.let { secureStore.secureDelete(it, isPrescription = false) }
            expenseDao.deleteExpense(existing)
            logActivity(actorRole, "EXPENSE", "DELETE", "Expense", existing.expenseNumber, "Deleted draft expense ${existing.title}")
        }
    }

    suspend fun saveRecurringExpense(rec: RecurringExpenseEntity, actorRole: String): Result<Long> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageExpenses(actorRole)) {
            return@withContext Result.failure(SecurityException("Role cannot configure recurring expenses."))
        }
        runCatching {
            val id = if (rec.id == 0L) expenseDao.insertRecurring(rec) else {
                expenseDao.updateRecurring(rec)
                rec.id
            }
            logActivity(actorRole, "EXPENSE", if (rec.id == 0L) "CREATE" else "UPDATE", "RecurringExpense", id.toString(), "Saved recurring expense ${rec.title} (${rec.frequency})")
            id
        }
    }

    suspend fun toggleRecurringActive(rec: RecurringExpenseEntity, active: Boolean, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            expenseDao.updateRecurring(rec.copy(isActive = active))
            logActivity(actorRole, "EXPENSE", "UPDATE", "RecurringExpense", rec.id.toString(), "${if (active) "Resumed" else "Paused"} recurring expense ${rec.title}")
        }
    }

    /**
     * Generates draft expense entries for recurring items due on or before today without creating duplicates.
     */
    suspend fun generateDueRecurringExpenses(actorRole: String, upToMillis: Long = System.currentTimeMillis()): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            database.withTransaction {
                val activeList = expenseDao.getAllRecurringOnce().filter {
                    it.isActive && it.nextDueDateMillis <= upToMillis && (it.endDateMillis == null || it.nextDueDateMillis <= it.endDateMillis)
                }
                var createdCount = 0
                activeList.forEach { rec ->
                    val periodKey = Stage4Constants.periodKeyFor(rec.nextDueDateMillis, rec.frequency)
                    if (expenseDao.countRecurringForPeriod(rec.id, periodKey) == 0) {
                        val expNo = nextSequence("EXP-26-", 1000L) { expenseDao.countByNumber(it) > 0 }
                        expenseDao.insertExpense(
                            ExpenseEntity(
                                expenseNumber = expNo,
                                title = "${rec.title} ($periodKey)",
                                categoryName = rec.categoryName,
                                amountPaise = rec.amountPaise,
                                expenseDateMillis = rec.nextDueDateMillis,
                                paymentMode = rec.paymentMode,
                                vendorName = rec.vendorName,
                                description = "Auto-generated recurring draft — confirm & approve when paid",
                                approvalStatus = "DRAFT",
                                createdBy = RolePermissions.displayName(actorRole),
                                recurringId = rec.id,
                                recurringPeriodKey = periodKey
                            )
                        )
                        expenseDao.updateRecurring(
                            rec.copy(
                                lastGeneratedPeriodKey = periodKey,
                                nextDueDateMillis = Stage4Constants.nextDueDate(rec.nextDueDateMillis, rec.frequency)
                            )
                        )
                        createdCount += 1
                    }
                }
                if (createdCount > 0) {
                    logActivity(actorRole, "EXPENSE", "CREATE", "RecurringBatch", createdCount.toString(), "Generated $createdCount due recurring draft expense(s)")
                }
                createdCount
            }
        }
    }

    // ==================== EMPLOYEES, ATTENDANCE & PAYROLL ====================

    suspend fun saveEmployee(emp: EmployeeEntity, actorRole: String): Result<Long> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageEmployees(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can manage employees."))
        }
        if (emp.fullName.isBlank()) return@withContext Result.failure(IllegalArgumentException("Employee name is required."))
        runCatching {
            database.withTransaction {
                val id = if (emp.id == 0L) {
                    val code = nextSequence("EMP-26-", 100L) { employeeDao.countByCode(it) > 0 }
                    employeeDao.insertEmployee(
                        emp.copy(
                            employeeCode = code,
                            fullName = emp.fullName.trim(),
                            mobile = emp.mobile.trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                    )
                } else {
                    employeeDao.updateEmployee(emp.copy(updatedAt = System.currentTimeMillis()))
                    emp.id
                }
                logActivity(actorRole, "EMPLOYEE", if (emp.id == 0L) "CREATE" else "UPDATE", "Employee", id.toString(), "Saved employee ${emp.fullName} (${emp.designation})")
                id
            }
        }
    }

    suspend fun setEmployeeStatus(emp: EmployeeEntity, active: Boolean, actorRole: String): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageEmployees(actorRole)) {
            return@withContext Result.failure(SecurityException("Access denied."))
        }
        runCatching {
            employeeDao.updateEmployee(emp.copy(status = if (active) "ACTIVE" else "INACTIVE", updatedAt = System.currentTimeMillis()))
            logActivity(actorRole, "EMPLOYEE", "UPDATE", "Employee", emp.employeeCode, "Marked ${emp.fullName} as ${if (active) "ACTIVE" else "INACTIVE"}")
        }
    }

    /**
     * Prevents duplicate attendance for the same employee on the same dateKey (updates existing row).
     */
    suspend fun markAttendance(
        employee: EmployeeEntity,
        dateKey: String,
        status: String,
        notes: String,
        actorRole: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManageEmployees(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can mark attendance."))
        }
        runCatching {
            val existing = employeeDao.getAttendance(employee.id, dateKey)
            if (existing == null) {
                employeeDao.insertAttendance(
                    EmployeeAttendanceEntity(
                        employeeId = employee.id,
                        employeeName = employee.fullName,
                        dateKey = dateKey,
                        status = status,
                        shiftName = employee.shiftName,
                        notes = notes.trim(),
                        markedBy = RolePermissions.displayName(actorRole)
                    )
                )
            } else {
                employeeDao.updateAttendance(
                    existing.copy(
                        status = status,
                        notes = notes.trim(),
                        markedBy = RolePermissions.displayName(actorRole),
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
            Unit
        }
    }

    suspend fun generateMonthlySalary(
        employee: EmployeeEntity,
        monthKey: String,
        bonusPaise: Long = 0L,
        allowancePaise: Long = 0L,
        deductionPaise: Long = 0L,
        advanceAdjustedPaise: Long = 0L,
        notes: String = "",
        actorRole: String
    ): Result<EmployeeSalaryEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManagePayroll(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can run payroll."))
        }
        runCatching {
            database.withTransaction {
                val monthAtt = employeeDao.getAttendanceForMonth(employee.id, "$monthKey-%")
                val present = monthAtt.count { it.status == "PRESENT" }
                val half = monthAtt.count { it.status == "HALF_DAY" }
                val leave = monthAtt.count { it.status == "LEAVE" }
                val absent = monthAtt.count { it.status == "ABSENT" }
                val weekOff = monthAtt.count { it.status == "WEEKLY_OFF" }
                val basis = Stage4Constants.daysInMonth(monthKey)

                val existing = employeeDao.getSalaryForMonth(employee.id, monthKey)
                val alreadyPaid = existing?.paidPaise ?: 0L
                val calc = PayrollCalculationEngine.calculate(
                    monthlyBaseSalaryPaise = employee.monthlySalaryPaise,
                    workingDaysBasis = basis,
                    presentDays = present,
                    halfDays = half,
                    leaveDays = leave,
                    weeklyOffDays = weekOff,
                    bonusPaise = bonusPaise,
                    allowancePaise = allowancePaise,
                    deductionPaise = deductionPaise,
                    advanceAdjustedPaise = advanceAdjustedPaise,
                    alreadyPaidPaise = alreadyPaid
                )
                val newStatus = when {
                    calc.remainingDuePaise == 0L && calc.netPayablePaise > 0L -> "PAID"
                    alreadyPaid > 0L -> "PARTIAL"
                    else -> "PENDING"
                }
                val record = EmployeeSalaryEntity(
                    id = existing?.id ?: 0L,
                    employeeId = employee.id,
                    employeeName = employee.fullName,
                    monthKey = monthKey,
                    baseSalaryPaise = employee.monthlySalaryPaise,
                    workingDaysBasis = basis,
                    presentDays = present,
                    halfDays = half,
                    leaveDays = leave,
                    absentDays = absent,
                    weeklyOffDays = weekOff,
                    calculatedSalaryPaise = calc.calculatedSalaryPaise,
                    bonusPaise = bonusPaise,
                    allowancePaise = allowancePaise,
                    deductionPaise = deductionPaise,
                    advanceAdjustedPaise = advanceAdjustedPaise,
                    netPayablePaise = calc.netPayablePaise,
                    paidPaise = alreadyPaid,
                    status = newStatus,
                    notes = notes.trim()
                )
                val id = if (existing == null) employeeDao.insertSalary(record) else {
                    employeeDao.updateSalary(record)
                    existing.id
                }
                logActivity(actorRole, "PAYROLL", if (existing == null) "CREATE" else "UPDATE", "Salary", "$monthKey:${employee.employeeCode}", "Generated payroll for ${employee.fullName} ($monthKey): Net ${GstEngine.formatPaise(calc.netPayablePaise)}")
                record.copy(id = id)
            }
        }
    }

    suspend fun recordSalaryPayment(
        salaryId: Long,
        amountPaise: Long,
        paymentMode: String,
        referenceNumber: String,
        notes: String,
        actorRole: String,
        idempotencyKey: String = UUID.randomUUID().toString()
    ): Result<EmployeeSalaryPaymentEntity> = withContext(Dispatchers.IO) {
        if (!RolePermissions.canManagePayroll(actorRole)) {
            return@withContext Result.failure(SecurityException("Only Owner or Accountant can pay salaries."))
        }
        if (amountPaise <= 0L) return@withContext Result.failure(IllegalArgumentException("Enter a positive payment amount."))
        runCatching {
            database.withTransaction {
                if (employeeDao.countSalaryPaymentByIdempotencyKey(idempotencyKey) > 0) {
                    throw IllegalStateException("Duplicate salary payment prevented.")
                }
                val sal = employeeDao.getSalaryById(salaryId) ?: throw IllegalStateException("Salary record not found.")
                val remaining = (sal.netPayablePaise - sal.paidPaise).coerceAtLeast(0L)
                if (amountPaise > remaining) {
                    throw IllegalArgumentException("Payment exceeds remaining salary due (${GstEngine.formatPaise(remaining)}).")
                }
                val payNo = nextSequence("SAL-26-", 100L) { employeeDao.countSalaryPaymentByNumber(it) > 0 }
                val payment = EmployeeSalaryPaymentEntity(
                    paymentNumber = payNo,
                    salaryId = salaryId,
                    employeeId = sal.employeeId,
                    employeeName = sal.employeeName,
                    monthKey = sal.monthKey,
                    amountPaise = amountPaise,
                    paymentMode = paymentMode,
                    referenceNumber = referenceNumber.trim(),
                    notes = notes.trim(),
                    paidBy = RolePermissions.displayName(actorRole),
                    idempotencyKey = idempotencyKey
                )
                val pid = employeeDao.insertSalaryPayment(payment)
                val newPaid = sal.paidPaise + amountPaise
                val newStatus = if (newPaid >= sal.netPayablePaise) "PAID" else "PARTIAL"
                employeeDao.updateSalary(sal.copy(paidPaise = newPaid, status = newStatus))
                logActivity(actorRole, "PAYROLL", "PAY", "SalaryPayment", payNo, "Paid ${GstEngine.formatPaise(amountPaise)} to ${sal.employeeName} (${sal.monthKey})")
                payment.copy(id = pid)
            }
        }
    }
}
