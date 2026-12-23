package com.example.viewmodel

import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.BillingAuthManager
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerLedgerEntryEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.EmployeeActivityLogEntity
import com.example.data.local.EmployeeAttendanceEntity
import com.example.data.local.EmployeeEntity
import com.example.data.local.EmployeeSalaryEntity
import com.example.data.local.EmployeeSalaryPaymentEntity
import com.example.data.local.ExpenseCategoryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.PrescriptionDispensingRecordEntity
import com.example.data.local.PrescriptionEntity
import com.example.data.local.PrescriptionFull
import com.example.data.local.RecurringExpenseEntity
import com.example.data.local.RefillReminderEntity
import com.example.data.local.SalesInvoiceEntity
import com.example.data.repository.InvoiceAllocationRequest
import com.example.data.repository.Stage4Repository
import com.example.domain.Stage4Constants
import com.example.utils.EncryptedBackupManager
import com.example.utils.SecureAttachmentStore
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class Stage4UiState(
    val customers: List<CustomerEntity> = emptyList(),
    val customerPayments: List<CustomerPaymentEntity> = emptyList(),
    val recentCustomerLedger: List<CustomerLedgerEntryEntity> = emptyList(),
    val totalReceivablePaise: Long = 0L,
    val prescriptions: List<PrescriptionFull> = emptyList(),
    val dispensingRecords: List<PrescriptionDispensingRecordEntity> = emptyList(),
    val refillReminders: List<RefillReminderEntity> = emptyList(),
    val expenseCategories: List<ExpenseCategoryEntity> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val recurringExpenses: List<RecurringExpenseEntity> = emptyList(),
    val employees: List<EmployeeEntity> = emptyList(),
    val attendance: List<EmployeeAttendanceEntity> = emptyList(),
    val salaries: List<EmployeeSalaryEntity> = emptyList(),
    val salaryPayments: List<EmployeeSalaryPaymentEntity> = emptyList(),
    val activityLogs: List<EmployeeActivityLogEntity> = emptyList(),
    val newCustomersThisMonth: Int = 0,
    val customersWithBalance: Int = 0,
    val pendingRxCount: Int = 0,
    val dueRefillCount: Int = 0,
    val monthExpensesApprovedPaise: Long = 0L,
    val pendingExpenseApprovals: Int = 0,
    val activeEmployeeCount: Int = 0,
    val pendingSalaryPaise: Long = 0L
)

private data class S4CustGroup(
    val customers: List<CustomerEntity>,
    val payments: List<CustomerPaymentEntity>,
    val ledger: List<CustomerLedgerEntryEntity>,
    val receivable: Long
)

private data class S4RxGroup(
    val prescriptions: List<PrescriptionFull>,
    val dispensing: List<PrescriptionDispensingRecordEntity>,
    val reminders: List<RefillReminderEntity>
)

private data class S4ExpGroup(
    val categories: List<ExpenseCategoryEntity>,
    val expenses: List<ExpenseEntity>,
    val recurring: List<RecurringExpenseEntity>
)

private data class S4EmpGroup(
    val employees: List<EmployeeEntity>,
    val attendance: List<EmployeeAttendanceEntity>,
    val salaries: List<EmployeeSalaryEntity>,
    val salaryPayments: List<EmployeeSalaryPaymentEntity>,
    val logs: List<EmployeeActivityLogEntity>
)

sealed class Stage4Event {
    data class Toast(val message: String) : Stage4Event()
    data class CustomerPaymentSaved(val payment: CustomerPaymentEntity) : Stage4Event()
    data class BackupReady(val file: File) : Stage4Event()
    data class BackupVerified(val summary: Map<String, Int>) : Stage4Event()
}

class Stage4ViewModel(
    private val repository: Stage4Repository,
    private val database: AppDatabase,
    val authManager: BillingAuthManager,
    val secureStore: SecureAttachmentStore,
    private val backupManager: EncryptedBackupManager
) : ViewModel() {

    private val _events = MutableSharedFlow<Stage4Event>()
    val events: SharedFlow<Stage4Event> = _events.asSharedFlow()

    private val _activeRole = MutableStateFlow(authManager.getCurrentRole())
    val activeRole: StateFlow<String> = _activeRole

    // Per-ID cached StateFlows (prevents Compose collector recreation & flickering)
    private val customerFlows = mutableMapOf<Long, StateFlow<CustomerEntity?>>()
    private val customerInvoicesFlows = mutableMapOf<Long, StateFlow<List<SalesInvoiceEntity>>>()
    private val customerPaymentsFlows = mutableMapOf<Long, StateFlow<List<CustomerPaymentEntity>>>()
    private val customerLedgerFlows = mutableMapOf<Long, StateFlow<List<CustomerLedgerEntryEntity>>>()
    private val customerRemindersFlows = mutableMapOf<Long, StateFlow<List<RefillReminderEntity>>>()
    private val prescriptionFlows = mutableMapOf<Long, StateFlow<PrescriptionFull?>>()
    private val employeeFlows = mutableMapOf<Long, StateFlow<EmployeeEntity?>>()
    private val employeeAttendanceFlows = mutableMapOf<Long, StateFlow<List<EmployeeAttendanceEntity>>>()

    init {
        viewModelScope.launch {
            repository.ensureStage4Seeded()
        }
    }

    fun refreshRole() {
        _activeRole.value = authManager.getCurrentRole()
    }

    private val custFlow = combine(
        repository.allCustomers,
        repository.allCustomerPayments,
        repository.recentCustomerLedger,
        repository.totalReceivablePaise
    ) { c, p, l, r -> S4CustGroup(c, p, l, r) }

    private val rxFlow = combine(
        repository.allPrescriptions,
        repository.allDispensingRecords,
        repository.allRefillReminders
    ) { rx, d, rem -> S4RxGroup(rx, d, rem) }

    private val expFlow = combine(
        repository.expenseCategories,
        repository.allExpenses,
        repository.recurringExpenses
    ) { cat, exp, rec -> S4ExpGroup(cat, exp, rec) }

    private val empCoreFlow = combine(
        repository.allEmployees,
        repository.allAttendance,
        repository.allSalaries
    ) { e, a, s -> Triple(e, a, s) }

    private val empFlow = combine(
        empCoreFlow,
        repository.allSalaryPayments,
        repository.activityLogs
    ) { (e, a, s), sp, logs -> S4EmpGroup(e, a, s, sp, logs) }

    val uiState: StateFlow<Stage4UiState> = combine(
        custFlow, rxFlow, expFlow, empFlow
    ) { cg, rg, eg, emg ->
        val monthStart = Stage4Constants.startOfMonthMillis()
        val now = System.currentTimeMillis()
        val newCustMonth = cg.customers.count { !it.isWalkIn && it.createdAt >= monthStart }
        val custWithBal = cg.customers.count { !it.isWalkIn && it.outstandingBalancePaise > 0L }
        val pendingRx = rg.prescriptions.count { it.prescription.status == "PENDING_VERIFICATION" && !it.prescription.isArchived }
        val dueRefills = rg.reminders.count { it.status == "PENDING" && it.reminderDateMillis <= now + 3L * 86_400_000L }
        val monthExp = eg.expenses.filter { it.approvalStatus == "APPROVED" && it.expenseDateMillis >= monthStart }.sumOf { it.amountPaise }
        val pendExp = eg.expenses.count { it.approvalStatus == "DRAFT" }
        val activeEmp = emg.employees.count { it.status == "ACTIVE" }
        val pendSal = emg.salaries.filter { it.status in setOf("PENDING", "PARTIAL") }.sumOf { (it.netPayablePaise - it.paidPaise).coerceAtLeast(0L) }

        Stage4UiState(
            customers = cg.customers,
            customerPayments = cg.payments,
            recentCustomerLedger = cg.ledger,
            totalReceivablePaise = cg.receivable,
            prescriptions = rg.prescriptions,
            dispensingRecords = rg.dispensing,
            refillReminders = rg.reminders,
            expenseCategories = eg.categories,
            expenses = eg.expenses,
            recurringExpenses = eg.recurring,
            employees = emg.employees,
            attendance = emg.attendance,
            salaries = emg.salaries,
            salaryPayments = emg.salaryPayments,
            activityLogs = emg.logs,
            newCustomersThisMonth = newCustMonth,
            customersWithBalance = custWithBal,
            pendingRxCount = pendingRx,
            dueRefillCount = dueRefills,
            monthExpensesApprovedPaise = monthExp,
            pendingExpenseApprovals = pendExp,
            activeEmployeeCount = activeEmp,
            pendingSalaryPaise = pendSal
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), Stage4UiState())

    fun observeCustomer(id: Long): StateFlow<CustomerEntity?> = customerFlows.getOrPut(id) {
        repository.observeCustomer(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun observeCustomerInvoices(id: Long): StateFlow<List<SalesInvoiceEntity>> = customerInvoicesFlows.getOrPut(id) {
        repository.observeCustomerInvoices(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observeCustomerPayments(id: Long): StateFlow<List<CustomerPaymentEntity>> = customerPaymentsFlows.getOrPut(id) {
        repository.observeCustomerPayments(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observeCustomerLedger(id: Long): StateFlow<List<CustomerLedgerEntryEntity>> = customerLedgerFlows.getOrPut(id) {
        repository.observeCustomerLedger(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observeCustomerReminders(id: Long): StateFlow<List<RefillReminderEntity>> = customerRemindersFlows.getOrPut(id) {
        repository.observeCustomerReminders(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    fun observePrescription(id: Long): StateFlow<PrescriptionFull?> = prescriptionFlows.getOrPut(id) {
        repository.observePrescription(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun observeEmployee(id: Long): StateFlow<EmployeeEntity?> = employeeFlows.getOrPut(id) {
        repository.observeEmployee(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)
    }

    fun observeEmployeeAttendance(id: Long): StateFlow<List<EmployeeAttendanceEntity>> = employeeAttendanceFlows.getOrPut(id) {
        repository.observeEmployeeAttendance(id).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    }

    private fun emitToast(msg: String) {
        viewModelScope.launch { _events.emit(Stage4Event.Toast(msg)) }
    }

    // ---- Customers ----
    fun saveCustomer(customer: CustomerEntity, onDone: (Long) -> Unit = {}) = viewModelScope.launch {
        repository.saveCustomer(customer, authManager.getCurrentRole())
            .onSuccess {
                emitToast("Customer saved")
                onDone(it)
            }
            .onFailure { emitToast(it.message ?: "Failed to save customer") }
    }

    fun deleteOrDeactivateCustomer(customerId: Long, onDone: () -> Unit = {}) = viewModelScope.launch {
        repository.deleteOrDeactivateCustomer(customerId, authManager.getCurrentRole())
            .onSuccess {
                emitToast(it)
                onDone()
            }
            .onFailure { emitToast(it.message ?: "Action blocked") }
    }

    fun updateCreditLimit(customerId: Long, limitPaise: Long) = viewModelScope.launch {
        repository.updateCustomerCreditLimit(customerId, limitPaise, authManager.getCurrentRole())
            .onSuccess { emitToast("Credit limit updated") }
            .onFailure { emitToast(it.message ?: "Permission denied") }
    }

    fun recordCustomerPayment(
        customerId: Long,
        amountPaise: Long,
        mode: String,
        reference: String,
        notes: String,
        allocations: List<InvoiceAllocationRequest>,
        onDone: (CustomerPaymentEntity) -> Unit = {}
    ) = viewModelScope.launch {
        repository.recordCustomerPayment(
            customerId = customerId,
            amountPaise = amountPaise,
            paymentMode = mode,
            referenceNumber = reference,
            notes = notes,
            allocations = allocations,
            actorRole = authManager.getCurrentRole()
        ).onSuccess {
            emitToast("Payment ${it.paymentNumber} recorded")
            _events.emit(Stage4Event.CustomerPaymentSaved(it))
            onDone(it)
        }.onFailure { emitToast(it.message ?: "Payment failed") }
    }

    // ---- Prescriptions ----
    fun createPrescription(
        rx: PrescriptionEntity,
        imageUri: Uri? = null,
        bitmap: Bitmap? = null,
        rotationDegrees: Int = 0,
        onDone: (Long) -> Unit = {}
    ) = viewModelScope.launch {
        repository.createPrescription(rx, imageUri, bitmap, rotationDegrees, authManager.getCurrentRole())
            .onSuccess {
                emitToast("Prescription saved (pending manual verification)")
                onDone(it)
            }
            .onFailure { emitToast(it.message ?: "Could not save prescription") }
    }

    fun addAttachmentToPrescription(rxId: Long, uri: Uri? = null, bitmap: Bitmap? = null) = viewModelScope.launch {
        repository.addAttachmentToPrescription(rxId, uri, bitmap, authManager.getCurrentRole())
            .onSuccess { emitToast("Attachment encrypted and saved") }
            .onFailure { emitToast(it.message ?: "Failed to attach image") }
    }

    fun rotateAttachment(attId: Long) = viewModelScope.launch {
        repository.rotateAttachment(attId, authManager.getCurrentRole())
            .onSuccess { emitToast("Image rotated 90°") }
            .onFailure { emitToast(it.message ?: "Rotate failed") }
    }

    fun cropAttachment(attId: Long) = viewModelScope.launch {
        repository.cropAttachmentCenter(attId, authManager.getCurrentRole())
            .onSuccess { emitToast("Image cropped") }
            .onFailure { emitToast(it.message ?: "Crop failed") }
    }

    fun updatePrescriptionStatus(rxId: Long, status: String, notes: String = "") = viewModelScope.launch {
        repository.updatePrescriptionStatus(rxId, status, notes, authManager.getCurrentRole())
            .onSuccess { emitToast("Prescription marked $status") }
            .onFailure { emitToast(it.message ?: "Verification blocked") }
    }

    fun deletePrescription(rxId: Long, onDone: () -> Unit = {}) = viewModelScope.launch {
        repository.deletePrescription(rxId, authManager.getCurrentRole())
            .onSuccess {
                emitToast("Prescription securely deleted")
                onDone()
            }
            .onFailure { emitToast(it.message ?: "Cannot delete prescription") }
    }

    fun logPrescriptionView(rxNumber: String) = viewModelScope.launch {
        repository.logActivity(authManager.getCurrentRole(), "PRESCRIPTION", "VIEW", "Prescription", rxNumber, "Viewed encrypted prescription $rxNumber")
    }

    fun recordDispensing(
        rxId: Long,
        invoiceId: Long?,
        invoiceNumber: String,
        medicineId: Long,
        medicineName: String,
        batchId: Long,
        batchNumber: String,
        quantity: Int,
        notes: String
    ) = viewModelScope.launch {
        repository.recordDispensing(
            rxId, invoiceId, invoiceNumber, medicineId, medicineName, batchId, batchNumber, quantity, notes,
            authManager.getCurrentRole()
        ).onSuccess { emitToast("Dispensing record linked") }
            .onFailure { emitToast(it.message ?: "Could not link dispensing") }
    }

    fun saveRefillReminder(reminder: RefillReminderEntity) = viewModelScope.launch {
        repository.saveRefillReminder(reminder, authManager.getCurrentRole())
            .onSuccess { emitToast("Refill reminder saved") }
            .onFailure { emitToast(it.message ?: "Failed to save reminder") }
    }

    fun updateReminderStatus(reminder: RefillReminderEntity, status: String) = viewModelScope.launch {
        repository.updateReminderStatus(reminder, status, authManager.getCurrentRole())
            .onSuccess { emitToast("Reminder marked $status") }
    }

    // ---- Expenses ----
    fun saveExpense(expense: ExpenseEntity, receiptUri: Uri? = null, receiptBitmap: Bitmap? = null, onDone: () -> Unit = {}) = viewModelScope.launch {
        repository.saveExpense(expense, receiptUri, receiptBitmap, authManager.getCurrentRole())
            .onSuccess {
                emitToast("Expense saved as draft")
                onDone()
            }
            .onFailure { emitToast(it.message ?: "Failed to save expense") }
    }

    fun approveOrRejectExpense(expenseId: Long, approve: Boolean) = viewModelScope.launch {
        repository.approveOrRejectExpense(expenseId, approve, authManager.getCurrentRole())
            .onSuccess { emitToast(if (approve) "Expense approved & locked" else "Expense rejected") }
            .onFailure { emitToast(it.message ?: "Action denied") }
    }

    fun deleteExpense(expenseId: Long) = viewModelScope.launch {
        repository.deleteExpense(expenseId, authManager.getCurrentRole())
            .onSuccess { emitToast("Draft expense deleted") }
            .onFailure { emitToast(it.message ?: "Cannot delete expense") }
    }

    fun saveRecurringExpense(rec: RecurringExpenseEntity) = viewModelScope.launch {
        repository.saveRecurringExpense(rec, authManager.getCurrentRole())
            .onSuccess { emitToast("Recurring expense saved") }
            .onFailure { emitToast(it.message ?: "Failed to save recurring expense") }
    }

    fun toggleRecurringActive(rec: RecurringExpenseEntity, active: Boolean) = viewModelScope.launch {
        repository.toggleRecurringActive(rec, active, authManager.getCurrentRole())
    }

    fun generateDueRecurring() = viewModelScope.launch {
        repository.generateDueRecurringExpenses(authManager.getCurrentRole())
            .onSuccess { count ->
                emitToast(if (count > 0) "Generated $count draft recurring expense(s)" else "No due recurring expenses pending")
            }
            .onFailure { emitToast(it.message ?: "Failed to generate recurring expenses") }
    }

    // ---- Employees & Payroll ----
    fun saveEmployee(emp: EmployeeEntity, onDone: () -> Unit = {}) = viewModelScope.launch {
        repository.saveEmployee(emp, authManager.getCurrentRole())
            .onSuccess {
                emitToast("Employee saved")
                onDone()
            }
            .onFailure { emitToast(it.message ?: "Failed to save employee") }
    }

    fun setEmployeeStatus(emp: EmployeeEntity, active: Boolean) = viewModelScope.launch {
        repository.setEmployeeStatus(emp, active, authManager.getCurrentRole())
            .onSuccess { emitToast("${emp.fullName} marked ${if (active) "Active" else "Inactive"}") }
    }

    fun markAttendance(emp: EmployeeEntity, dateKey: String, status: String, notes: String = "") = viewModelScope.launch {
        repository.markAttendance(emp, dateKey, status, notes, authManager.getCurrentRole())
            .onSuccess { emitToast("Attendance marked: $status") }
            .onFailure { emitToast(it.message ?: "Failed to mark attendance") }
    }

    fun generateSalary(
        emp: EmployeeEntity,
        monthKey: String,
        bonusPaise: Long = 0L,
        allowancePaise: Long = 0L,
        deductionPaise: Long = 0L,
        advancePaise: Long = 0L,
        notes: String = ""
    ) = viewModelScope.launch {
        repository.generateMonthlySalary(emp, monthKey, bonusPaise, allowancePaise, deductionPaise, advancePaise, notes, authManager.getCurrentRole())
            .onSuccess { emitToast("Payroll generated for ${emp.fullName} ($monthKey)") }
            .onFailure { emitToast(it.message ?: "Payroll failed") }
    }

    fun paySalary(salaryId: Long, amountPaise: Long, mode: String, ref: String, notes: String) = viewModelScope.launch {
        repository.recordSalaryPayment(salaryId, amountPaise, mode, ref, notes, authManager.getCurrentRole())
            .onSuccess { emitToast("Salary payment ${it.paymentNumber} recorded") }
            .onFailure { emitToast(it.message ?: "Salary payment failed") }
    }

    // ---- Encrypted Backup ----
    fun exportBackup(passphrase: String) = viewModelScope.launch {
        if (!com.example.domain.RolePermissions.canManageBackups(authManager.getCurrentRole())) {
            emitToast("Only Owner / Admin can create encrypted backups.")
            return@launch
        }
        runCatching { backupManager.exportEncryptedBackup(database, passphrase) }
            .onSuccess {
                repository.logActivity(authManager.getCurrentRole(), "SECURITY", "BACKUP", "EncryptedBackup", it.name, "Created AES-256 encrypted backup")
                _events.emit(Stage4Event.BackupReady(it))
                emitToast("Encrypted backup saved: ${it.name}")
            }
            .onFailure { emitToast(it.message ?: "Backup failed") }
    }

    fun verifyLatestBackup(passphrase: String) = viewModelScope.launch {
        val latest = backupManager.listBackups().firstOrNull()
        if (latest == null) {
            emitToast("No backup files found yet.")
            return@launch
        }
        runCatching { backupManager.verifyAndSummarizeBackup(latest, passphrase) }
            .onSuccess {
                _events.emit(Stage4Event.BackupVerified(it))
                emitToast("Backup decrypted & verified (${it["customers"]} customers, ${it["expenses"]} expenses)")
            }
            .onFailure { emitToast("Wrong passphrase or corrupt backup.") }
    }

    fun listBackups(): List<File> = backupManager.listBackups()

    class Factory(
        private val repository: Stage4Repository,
        private val database: AppDatabase,
        private val authManager: BillingAuthManager,
        private val secureStore: SecureAttachmentStore,
        private val backupManager: EncryptedBackupManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return Stage4ViewModel(repository, database, authManager, secureStore, backupManager) as T
        }
    }
}
