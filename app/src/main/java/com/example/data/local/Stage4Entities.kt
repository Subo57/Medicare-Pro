package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Stage 4 Entities:
 * Customer payments/allocations/ledger, Prescriptions & encrypted attachments,
 * Dispensing records, Refill reminders, Expenses & Recurring expenses,
 * Employees, Attendance, Salaries/Payroll, and Activity Audit Logs.
 * All monetary fields use exact Long paise (100 paise = ₹1.00).
 */

@Entity(
    tableName = "customer_payments",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["paymentNumber"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["customerId"]),
        Index(value = ["paymentDateMillis"])
    ]
)
data class CustomerPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val paymentNumber: String,
    val customerId: Long,
    val customerName: String,
    val amountPaise: Long,
    val unallocatedPaise: Long = 0L,
    val paymentMode: String, // CASH, UPI, BANK_TRANSFER, CARD, CHEQUE, ADVANCE, OTHER
    val referenceNumber: String = "",
    val paymentDateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val recordedBy: String = "Owner / Admin",
    val idempotencyKey: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "customer_payment_allocations",
    foreignKeys = [
        ForeignKey(
            entity = CustomerPaymentEntity::class,
            parentColumns = ["id"],
            childColumns = ["paymentId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["paymentId"]),
        Index(value = ["invoiceId"])
    ]
)
data class CustomerPaymentAllocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val paymentId: Long,
    val invoiceId: Long,
    val invoiceNumber: String,
    val allocatedPaise: Long
)

@Entity(
    tableName = "customer_ledger_entries",
    foreignKeys = [
        ForeignKey(
            entity = CustomerEntity::class,
            parentColumns = ["id"],
            childColumns = ["customerId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["timestamp"]),
        Index(value = ["referenceNumber"])
    ]
)
data class CustomerLedgerEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val customerId: Long,
    val entryType: String, // SALE, PAYMENT, RETURN, CANCEL, OPENING, ADJUSTMENT
    val referenceNumber: String,
    val debitPaise: Long = 0L,   // Increases customer receivable balance (e.g. credit sale)
    val creditPaise: Long = 0L,  // Decreases customer receivable balance (e.g. payment/return)
    val balanceAfterPaise: Long,
    val notes: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "prescriptions",
    indices = [
        Index(value = ["prescriptionNumber"], unique = true),
        Index(value = ["customerId"]),
        Index(value = ["status"]),
        Index(value = ["category"]),
        Index(value = ["prescriptionDateMillis"])
    ]
)
data class PrescriptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val prescriptionNumber: String,
    val customerId: Long? = null,
    val customerName: String = "",
    val patientName: String,
    val patientAge: String = "",
    val doctorName: String,
    val doctorRegNo: String = "",
    val prescriptionDateMillis: Long = System.currentTimeMillis(),
    val validUntilMillis: Long? = null,
    val category: String = "NEW", // NEW, REFILL, PENDING_VERIFICATION, VERIFIED, REJECTED, ARCHIVED
    val status: String = "PENDING_VERIFICATION", // PENDING_VERIFICATION, VERIFIED, REJECTED, ARCHIVED
    val verifiedBy: String? = null,
    val verifiedAtMillis: Long? = null,
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdBy: String = "Pharmacist",
    val branchId: Long = 1L,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "prescription_attachments",
    foreignKeys = [
        ForeignKey(
            entity = PrescriptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["prescriptionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["prescriptionId"])]
)
data class PrescriptionAttachmentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val prescriptionId: Long,
    val encryptedFileName: String, // Stored strictly in app-private encrypted storage
    val mimeType: String = "image/jpeg",
    val originalSizeBytes: Long = 0L,
    val rotationDegrees: Int = 0,
    val sha256Checksum: String = "",
    val uploadedBy: String = "Pharmacist",
    val uploadedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "prescription_dispensing_records",
    foreignKeys = [
        ForeignKey(
            entity = PrescriptionEntity::class,
            parentColumns = ["id"],
            childColumns = ["prescriptionId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["prescriptionId"]),
        Index(value = ["invoiceId"]),
        Index(value = ["medicineId"])
    ]
)
data class PrescriptionDispensingRecordEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val prescriptionId: Long,
    val prescriptionNumber: String,
    val invoiceId: Long? = null,
    val invoiceNumber: String = "",
    val medicineId: Long,
    val medicineName: String,
    val batchId: Long,
    val batchNumber: String,
    val quantity: Int,
    val verifiedBy: String,
    val notes: String = "",
    val dispensedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "refill_reminders",
    indices = [
        Index(value = ["customerId"]),
        Index(value = ["reminderDateMillis"]),
        Index(value = ["status"])
    ]
)
data class RefillReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val customerId: Long? = null,
    val customerName: String,
    val customerMobile: String = "",
    val prescriptionId: Long? = null,
    val medicineId: Long? = null,
    val medicineName: String = "",
    val reminderDateMillis: Long,
    val frequencyDays: Int = 30,
    val status: String = "PENDING", // PENDING, COMPLETED, CANCELLED
    val notes: String = "",
    val approvedBy: String = "Pharmacist",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "expense_categories",
    indices = [Index(value = ["name"], unique = true)]
)
data class ExpenseCategoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val description: String = "",
    val isSystem: Boolean = true,
    val isActive: Boolean = true
)

@Entity(
    tableName = "expenses",
    indices = [
        Index(value = ["expenseNumber"], unique = true),
        Index(value = ["categoryName"]),
        Index(value = ["expenseDateMillis"]),
        Index(value = ["approvalStatus"]),
        Index(value = ["recurringId"])
    ]
)
data class ExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val expenseNumber: String,
    val title: String,
    val categoryName: String,
    val amountPaise: Long,
    val expenseDateMillis: Long,
    val paymentMode: String, // CASH, UPI, BANK_TRANSFER, CARD, CHEQUE, OTHER
    val vendorName: String = "",
    val invoiceNumber: String = "",
    val description: String = "",
    val receiptFileName: String? = null, // Encrypted app-private file if attached
    val notes: String = "",
    val approvalStatus: String = "DRAFT", // DRAFT, APPROVED, REJECTED
    val createdBy: String = "Owner / Admin",
    val approvedBy: String? = null,
    val approvedAt: Long? = null,
    val recurringId: Long? = null,
    val recurringPeriodKey: String? = null, // Prevents duplicate recurring generation
    val branchId: Long = 1L,
    val syncUuid: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "recurring_expenses",
    indices = [
        Index(value = ["nextDueDateMillis"]),
        Index(value = ["isActive"])
    ]
)
data class RecurringExpenseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val categoryName: String,
    val amountPaise: Long,
    val paymentMode: String = "BANK_TRANSFER",
    val vendorName: String = "",
    val frequency: String = "MONTHLY", // WEEKLY, MONTHLY, QUARTERLY, YEARLY
    val startDateMillis: Long,
    val endDateMillis: Long? = null,
    val nextDueDateMillis: Long,
    val lastGeneratedPeriodKey: String? = null,
    val isActive: Boolean = true,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employees",
    indices = [
        Index(value = ["employeeCode"], unique = true),
        Index(value = ["mobile"]),
        Index(value = ["status"])
    ]
)
data class EmployeeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val employeeCode: String,
    val fullName: String,
    val mobile: String,
    val email: String = "",
    val address: String = "",
    val joiningDateMillis: Long = System.currentTimeMillis(),
    val designation: String, // Pharmacy Owner, Pharmacist, Assistant Pharmacist, Cashier, Inventory Manager, Sales Assistant, Other
    val monthlySalaryPaise: Long = 0L,
    val shiftName: String = "General (9AM–9PM)",
    val emergencyContact: String = "",
    val status: String = "ACTIVE", // ACTIVE, INACTIVE
    val notes: String = "",
    val branchId: Long = 1L,
    val allBranchesAccess: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employee_attendance",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employeeId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["employeeId", "dateKey"], unique = true),
        Index(value = ["dateKey"])
    ]
)
data class EmployeeAttendanceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val employeeId: Long,
    val employeeName: String,
    val dateKey: String, // yyyy-MM-dd
    val status: String, // PRESENT, ABSENT, HALF_DAY, LEAVE, WEEKLY_OFF
    val shiftName: String = "General",
    val notes: String = "",
    val markedBy: String = "Owner / Admin",
    val branchId: Long = 1L,
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employee_salaries",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeEntity::class,
            parentColumns = ["id"],
            childColumns = ["employeeId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["employeeId", "monthKey"], unique = true),
        Index(value = ["monthKey"]),
        Index(value = ["status"])
    ]
)
data class EmployeeSalaryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val employeeId: Long,
    val employeeName: String,
    val monthKey: String, // yyyy-MM
    val baseSalaryPaise: Long,
    val workingDaysBasis: Int = 30,
    val presentDays: Int = 0,
    val halfDays: Int = 0,
    val leaveDays: Int = 0,
    val absentDays: Int = 0,
    val weeklyOffDays: Int = 0,
    val calculatedSalaryPaise: Long,
    val bonusPaise: Long = 0L,
    val allowancePaise: Long = 0L,
    val deductionPaise: Long = 0L,
    val advanceAdjustedPaise: Long = 0L,
    val netPayablePaise: Long,
    val paidPaise: Long = 0L,
    val status: String = "PENDING", // PENDING, PARTIAL, PAID
    val notes: String = "",
    val branchId: Long = 1L,
    val generatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employee_salary_payments",
    foreignKeys = [
        ForeignKey(
            entity = EmployeeSalaryEntity::class,
            parentColumns = ["id"],
            childColumns = ["salaryId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["paymentNumber"], unique = true),
        Index(value = ["idempotencyKey"], unique = true),
        Index(value = ["salaryId"]),
        Index(value = ["employeeId"])
    ]
)
data class EmployeeSalaryPaymentEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val paymentNumber: String,
    val salaryId: Long,
    val employeeId: Long,
    val employeeName: String,
    val monthKey: String,
    val amountPaise: Long,
    val paymentMode: String, // CASH, UPI, BANK_TRANSFER, CHEQUE
    val referenceNumber: String = "",
    val paymentDateMillis: Long = System.currentTimeMillis(),
    val notes: String = "",
    val paidBy: String = "Owner / Admin",
    val idempotencyKey: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "employee_activity_logs",
    indices = [
        Index(value = ["module"]),
        Index(value = ["timestamp"]),
        Index(value = ["actorRole"])
    ]
)
data class EmployeeActivityLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val actorName: String,
    val actorRole: String,
    val module: String, // CUSTOMER, PRESCRIPTION, EXPENSE, EMPLOYEE, PAYROLL, SECURITY
    val action: String, // VIEW, CREATE, UPDATE, DELETE, VERIFY, REJECT, APPROVE, PAY, EXPORT, BACKUP, RESTORE
    val targetType: String,
    val targetId: String,
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)
