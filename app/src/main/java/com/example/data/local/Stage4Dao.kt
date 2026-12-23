package com.example.data.local

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class PrescriptionFull(
    @Embedded val prescription: PrescriptionEntity,
    @Relation(parentColumn = "id", entityColumn = "prescriptionId")
    val attachments: List<PrescriptionAttachmentEntity>,
    @Relation(parentColumn = "id", entityColumn = "prescriptionId")
    val dispensingRecords: List<PrescriptionDispensingRecordEntity>
)

@Dao
interface CustomerStage4Dao {
    @Query("SELECT * FROM customers ORDER BY isWalkIn DESC, name ASC")
    fun observeAllCustomers(): Flow<List<CustomerEntity>>

    @Query("SELECT * FROM customers WHERE id = :id")
    fun observeCustomerById(id: Long): Flow<CustomerEntity?>

    @Query("SELECT COUNT(*) FROM sales_invoices WHERE customerId = :customerId")
    suspend fun countInvoicesForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM customer_payments WHERE customerId = :customerId")
    suspend fun countPaymentsForCustomer(customerId: Long): Int

    @Query("SELECT COUNT(*) FROM customer_ledger_entries WHERE customerId = :customerId")
    suspend fun countLedgerForCustomer(customerId: Long): Int

    @Query("DELETE FROM customers WHERE id = :customerId")
    suspend fun deleteCustomerById(customerId: Long)

    @Query("SELECT * FROM customer_payments ORDER BY paymentDateMillis DESC, id DESC")
    fun observeAllPayments(): Flow<List<CustomerPaymentEntity>>

    @Query("SELECT * FROM customer_payments WHERE customerId = :customerId ORDER BY paymentDateMillis DESC, id DESC")
    fun observePaymentsForCustomer(customerId: Long): Flow<List<CustomerPaymentEntity>>

    @Query("SELECT * FROM customer_ledger_entries WHERE customerId = :customerId ORDER BY timestamp DESC, id DESC")
    fun observeLedgerForCustomer(customerId: Long): Flow<List<CustomerLedgerEntryEntity>>

    @Query("SELECT * FROM customer_ledger_entries ORDER BY timestamp DESC, id DESC LIMIT 100")
    fun observeRecentLedgerEntries(): Flow<List<CustomerLedgerEntryEntity>>

    @Query("SELECT COUNT(*) FROM customer_payments WHERE idempotencyKey = :key")
    suspend fun countPaymentByIdempotencyKey(key: String): Int

    @Query("SELECT COUNT(*) FROM customer_payments WHERE paymentNumber = :no")
    suspend fun countPaymentByNumber(no: String): Int

    @Insert
    suspend fun insertPayment(payment: CustomerPaymentEntity): Long

    @Insert
    suspend fun insertAllocations(allocations: List<CustomerPaymentAllocationEntity>)

    @Insert
    suspend fun insertLedgerEntry(entry: CustomerLedgerEntryEntity): Long

    @Query("SELECT COALESCE(SUM(outstandingBalancePaise), 0) FROM customers WHERE isWalkIn = 0 AND isActive = 1")
    fun observeTotalReceivablePaise(): Flow<Long>

    @Query("SELECT * FROM sales_invoices WHERE customerId = :customerId ORDER BY createdAt DESC")
    fun observeInvoicesForCustomer(customerId: Long): Flow<List<SalesInvoiceEntity>>

    @Query("SELECT * FROM customer_payments")
    suspend fun getAllPaymentsOnce(): List<CustomerPaymentEntity>

    @Query("SELECT * FROM customer_ledger_entries")
    suspend fun getAllLedgerOnce(): List<CustomerLedgerEntryEntity>
}

@Dao
interface PrescriptionDao {
    @Transaction
    @Query("SELECT * FROM prescriptions ORDER BY createdAt DESC, id DESC")
    fun observeAllPrescriptions(): Flow<List<PrescriptionFull>>

    @Transaction
    @Query("SELECT * FROM prescriptions WHERE id = :id")
    fun observePrescriptionById(id: Long): Flow<PrescriptionFull?>

    @Transaction
    @Query("SELECT * FROM prescriptions WHERE id = :id")
    suspend fun getPrescriptionFullById(id: Long): PrescriptionFull?

    @Query("SELECT * FROM prescriptions WHERE customerId = :customerId ORDER BY createdAt DESC")
    fun observePrescriptionsForCustomer(customerId: Long): Flow<List<PrescriptionEntity>>

    @Query("SELECT COUNT(*) FROM prescriptions WHERE prescriptionNumber = :no")
    suspend fun countByNumber(no: String): Int

    @Insert
    suspend fun insertPrescription(rx: PrescriptionEntity): Long

    @Update
    suspend fun updatePrescription(rx: PrescriptionEntity)

    @Delete
    suspend fun deletePrescription(rx: PrescriptionEntity)

    @Insert
    suspend fun insertAttachment(att: PrescriptionAttachmentEntity): Long

    @Query("SELECT * FROM prescription_attachments WHERE id = :id")
    suspend fun getAttachmentById(id: Long): PrescriptionAttachmentEntity?

    @Delete
    suspend fun deleteAttachment(att: PrescriptionAttachmentEntity)

    @Query("SELECT COUNT(*) FROM prescription_dispensing_records WHERE prescriptionId = :rxId")
    suspend fun countDispensingForPrescription(rxId: Long): Int

    @Query("SELECT * FROM prescription_dispensing_records ORDER BY dispensedAt DESC")
    fun observeAllDispensingRecords(): Flow<List<PrescriptionDispensingRecordEntity>>

    @Insert
    suspend fun insertDispensingRecord(rec: PrescriptionDispensingRecordEntity): Long

    @Query("SELECT * FROM refill_reminders ORDER BY CASE status WHEN 'PENDING' THEN 0 ELSE 1 END, reminderDateMillis ASC")
    fun observeAllRefillReminders(): Flow<List<RefillReminderEntity>>

    @Query("SELECT * FROM refill_reminders WHERE customerId = :customerId ORDER BY reminderDateMillis ASC")
    fun observeRemindersForCustomer(customerId: Long): Flow<List<RefillReminderEntity>>

    @Insert
    suspend fun insertRefillReminder(reminder: RefillReminderEntity): Long

    @Update
    suspend fun updateRefillReminder(reminder: RefillReminderEntity)

    @Query("SELECT * FROM prescriptions")
    suspend fun getAllPrescriptionsOnce(): List<PrescriptionEntity>

    @Query("SELECT * FROM refill_reminders")
    suspend fun getAllRemindersOnce(): List<RefillReminderEntity>
}

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expense_categories WHERE isActive = 1 ORDER BY name ASC")
    fun observeCategories(): Flow<List<ExpenseCategoryEntity>>

    @Query("SELECT COUNT(*) FROM expense_categories")
    suspend fun countCategories(): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCategories(categories: List<ExpenseCategoryEntity>)

    @Query("SELECT * FROM expenses ORDER BY expenseDateMillis DESC, id DESC")
    fun observeAllExpenses(): Flow<List<ExpenseEntity>>

    @Query("SELECT * FROM expenses WHERE id = :id")
    suspend fun getExpenseById(id: Long): ExpenseEntity?

    @Query("SELECT COUNT(*) FROM expenses WHERE expenseNumber = :no")
    suspend fun countByNumber(no: String): Int

    @Query("SELECT COUNT(*) FROM expenses WHERE recurringId = :recId AND recurringPeriodKey = :periodKey")
    suspend fun countRecurringForPeriod(recId: Long, periodKey: String): Int

    @Insert
    suspend fun insertExpense(expense: ExpenseEntity): Long

    @Update
    suspend fun updateExpense(expense: ExpenseEntity)

    @Delete
    suspend fun deleteExpense(expense: ExpenseEntity)

    @Query("SELECT * FROM recurring_expenses ORDER BY isActive DESC, nextDueDateMillis ASC")
    fun observeRecurringExpenses(): Flow<List<RecurringExpenseEntity>>

    @Insert
    suspend fun insertRecurring(rec: RecurringExpenseEntity): Long

    @Update
    suspend fun updateRecurring(rec: RecurringExpenseEntity)

    @Query("SELECT * FROM expenses")
    suspend fun getAllExpensesOnce(): List<ExpenseEntity>

    @Query("SELECT * FROM recurring_expenses")
    suspend fun getAllRecurringOnce(): List<RecurringExpenseEntity>
}

@Dao
interface EmployeeDao {
    @Query("SELECT * FROM employees ORDER BY status ASC, fullName ASC")
    fun observeAllEmployees(): Flow<List<EmployeeEntity>>

    @Query("SELECT * FROM employees WHERE id = :id")
    fun observeEmployeeById(id: Long): Flow<EmployeeEntity?>

    @Query("SELECT * FROM employees WHERE id = :id")
    suspend fun getEmployeeById(id: Long): EmployeeEntity?

    @Query("SELECT COUNT(*) FROM employees WHERE employeeCode = :code")
    suspend fun countByCode(code: String): Int

    @Insert
    suspend fun insertEmployee(employee: EmployeeEntity): Long

    @Update
    suspend fun updateEmployee(employee: EmployeeEntity)

    @Query("SELECT * FROM employee_attendance ORDER BY dateKey DESC, employeeName ASC")
    fun observeAllAttendance(): Flow<List<EmployeeAttendanceEntity>>

    @Query("SELECT * FROM employee_attendance WHERE employeeId = :employeeId AND dateKey = :dateKey LIMIT 1")
    suspend fun getAttendance(employeeId: Long, dateKey: String): EmployeeAttendanceEntity?

    @Query("SELECT * FROM employee_attendance WHERE employeeId = :employeeId AND dateKey LIKE :monthPrefix ORDER BY dateKey ASC")
    suspend fun getAttendanceForMonth(employeeId: Long, monthPrefix: String): List<EmployeeAttendanceEntity>

    @Query("SELECT * FROM employee_attendance WHERE employeeId = :employeeId ORDER BY dateKey DESC")
    fun observeAttendanceForEmployee(employeeId: Long): Flow<List<EmployeeAttendanceEntity>>

    @Insert
    suspend fun insertAttendance(att: EmployeeAttendanceEntity): Long

    @Update
    suspend fun updateAttendance(att: EmployeeAttendanceEntity)

    @Query("SELECT * FROM employee_salaries ORDER BY monthKey DESC, employeeName ASC")
    fun observeAllSalaries(): Flow<List<EmployeeSalaryEntity>>

    @Query("SELECT * FROM employee_salaries WHERE employeeId = :employeeId AND monthKey = :monthKey LIMIT 1")
    suspend fun getSalaryForMonth(employeeId: Long, monthKey: String): EmployeeSalaryEntity?

    @Query("SELECT * FROM employee_salaries WHERE id = :id")
    suspend fun getSalaryById(id: Long): EmployeeSalaryEntity?

    @Insert
    suspend fun insertSalary(salary: EmployeeSalaryEntity): Long

    @Update
    suspend fun updateSalary(salary: EmployeeSalaryEntity)

    @Query("SELECT * FROM employee_salary_payments ORDER BY paymentDateMillis DESC, id DESC")
    fun observeAllSalaryPayments(): Flow<List<EmployeeSalaryPaymentEntity>>

    @Query("SELECT COUNT(*) FROM employee_salary_payments WHERE idempotencyKey = :key")
    suspend fun countSalaryPaymentByIdempotencyKey(key: String): Int

    @Query("SELECT COUNT(*) FROM employee_salary_payments WHERE paymentNumber = :no")
    suspend fun countSalaryPaymentByNumber(no: String): Int

    @Insert
    suspend fun insertSalaryPayment(payment: EmployeeSalaryPaymentEntity): Long

    @Query("SELECT * FROM employee_activity_logs ORDER BY timestamp DESC, id DESC LIMIT 200")
    fun observeActivityLogs(): Flow<List<EmployeeActivityLogEntity>>

    @Insert
    suspend fun insertActivityLog(log: EmployeeActivityLogEntity): Long

    @Query("SELECT * FROM employees")
    suspend fun getAllEmployeesOnce(): List<EmployeeEntity>

    @Query("SELECT * FROM employee_attendance")
    suspend fun getAllAttendanceOnce(): List<EmployeeAttendanceEntity>

    @Query("SELECT * FROM employee_salaries")
    suspend fun getAllSalariesOnce(): List<EmployeeSalaryEntity>

    @Query("SELECT * FROM employee_salary_payments")
    suspend fun getAllSalaryPaymentsOnce(): List<EmployeeSalaryPaymentEntity>
}
