package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Stage 4 Domain Constants & Pure BigDecimal Engines.
 * Zero floating-point arithmetic for monetary calculations.
 */
object Stage4Constants {
    val CUSTOMER_TYPES = listOf("REGULAR", "WALK_IN", "WHOLESALE", "BUSINESS")

    fun customerTypeLabel(type: String): String = when (type.uppercase()) {
        "WALK_IN" -> "Walk-in"
        "WHOLESALE" -> "Wholesale"
        "BUSINESS" -> "Business"
        else -> "Regular"
    }

    val CUSTOMER_PAYMENT_MODES = listOf("CASH", "UPI", "BANK_TRANSFER", "CARD", "CHEQUE", "ADVANCE", "OTHER")

    val PRESCRIPTION_CATEGORIES = listOf(
        "NEW",
        "REFILL",
        "PENDING_VERIFICATION",
        "VERIFIED",
        "REJECTED",
        "ARCHIVED"
    )

    val PRESCRIPTION_STATUSES = listOf(
        "PENDING_VERIFICATION",
        "VERIFIED",
        "REJECTED",
        "ARCHIVED"
    )

    val REFILL_FREQUENCIES = listOf(7, 15, 30, 45, 60, 90)

    val EXPENSE_CATEGORIES = listOf(
        "Shop Rent",
        "Electricity",
        "Water",
        "Internet",
        "Telephone",
        "Staff Salaries",
        "Transportation",
        "Packaging",
        "Cleaning",
        "Maintenance",
        "Software",
        "Marketing",
        "Miscellaneous"
    )

    val EXPENSE_PAYMENT_MODES = listOf("CASH", "UPI", "BANK_TRANSFER", "CARD", "CHEQUE", "OTHER")
    val RECURRING_FREQUENCIES = listOf("WEEKLY", "MONTHLY", "QUARTERLY", "YEARLY")

    val EMPLOYEE_DESIGNATIONS = listOf(
        "Pharmacy Owner",
        "Pharmacist",
        "Assistant Pharmacist",
        "Cashier",
        "Inventory Manager",
        "Sales Assistant",
        "Accountant",
        "Other"
    )

    val ATTENDANCE_STATUSES = listOf("PRESENT", "ABSENT", "HALF_DAY", "LEAVE", "WEEKLY_OFF")
    val SALARY_PAYMENT_MODES = listOf("CASH", "UPI", "BANK_TRANSFER", "CHEQUE")

    private val dayKeyFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
    }
    private val monthKeyFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("yyyy-MM", Locale.ENGLISH)
    }
    private val monthLabelFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MMM yyyy", Locale.ENGLISH)
    }

    fun todayDateKey(millis: Long = System.currentTimeMillis()): String =
        dayKeyFmt.get()!!.format(Date(millis))

    fun monthKey(millis: Long = System.currentTimeMillis()): String =
        monthKeyFmt.get()!!.format(Date(millis))

    fun formatMonthLabel(monthKey: String): String {
        return runCatching {
            val parsed = monthKeyFmt.get()!!.parse(monthKey) ?: return monthKey
            monthLabelFmt.get()!!.format(parsed)
        }.getOrDefault(monthKey)
    }

    fun nextDueDate(currentMillis: Long, frequency: String): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = currentMillis }
        when (frequency.uppercase()) {
            "WEEKLY" -> cal.add(Calendar.DAY_OF_YEAR, 7)
            "QUARTERLY" -> cal.add(Calendar.MONTH, 3)
            "YEARLY" -> cal.add(Calendar.YEAR, 1)
            else -> cal.add(Calendar.MONTH, 1)
        }
        return cal.timeInMillis
    }

    fun periodKeyFor(dueMillis: Long, frequency: String): String {
        val cal = Calendar.getInstance().apply { timeInMillis = dueMillis }
        return when (frequency.uppercase()) {
            "WEEKLY" -> "${cal.get(Calendar.YEAR)}-W${cal.get(Calendar.WEEK_OF_YEAR).toString().padStart(2, '0')}"
            "QUARTERLY" -> "${cal.get(Calendar.YEAR)}-Q${(cal.get(Calendar.MONTH) / 3) + 1}"
            "YEARLY" -> "${cal.get(Calendar.YEAR)}"
            else -> monthKeyFmt.get()!!.format(Date(dueMillis))
        }
    }

    fun startOfMonthMillis(millis: Long = System.currentTimeMillis()): Long {
        return Calendar.getInstance().apply {
            timeInMillis = millis
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    fun daysInMonth(monthKey: String): Int {
        return runCatching {
            val parsed = monthKeyFmt.get()!!.parse(monthKey) ?: return 30
            Calendar.getInstance().apply { time = parsed }.getActualMaximum(Calendar.DAY_OF_MONTH)
        }.getOrDefault(30)
    }
}

data class CreditLimitCheck(
    val projectedBalancePaise: Long,
    val limitPaise: Long,
    val isExceeded: Boolean,
    val excessPaise: Long,
    val warningMessage: String?
)

/**
 * Checks whether a new credit exposure breaches a customer's configured credit limit.
 * Never mutates transactions silently — returns an advisory warning for the cashier/owner.
 */
object CustomerCreditEngine {
    fun evaluate(
        currentBalancePaise: Long,
        newCreditAmountPaise: Long,
        creditLimitPaise: Long
    ): CreditLimitCheck {
        val projected = (currentBalancePaise + newCreditAmountPaise).coerceAtLeast(0L)
        if (creditLimitPaise <= 0L) {
            return CreditLimitCheck(projected, creditLimitPaise, false, 0L, null)
        }
        val excess = (projected - creditLimitPaise).coerceAtLeast(0L)
        val exceeded = projected > creditLimitPaise
        val msg = if (exceeded) {
            "Credit limit warning: Projected balance ${GstEngine.formatPaise(projected)} exceeds limit ${GstEngine.formatPaise(creditLimitPaise)} by ${GstEngine.formatPaise(excess)}."
        } else {
            null
        }
        return CreditLimitCheck(
            projectedBalancePaise = projected,
            limitPaise = creditLimitPaise,
            isExceeded = exceeded,
            excessPaise = excess,
            warningMessage = msg
        )
    }
}

data class PayrollCalculationResult(
    val workingDaysBasis: Int,
    val payableDaysTimesTen: Int, // e.g. 265 = 26.5 days
    val calculatedSalaryPaise: Long,
    val netPayablePaise: Long,
    val remainingDuePaise: Long
)

/**
 * Pure BigDecimal payroll calculator.
 * Clearly separates attendance-calculated salary, net payable (with bonus/allowance/deduction/advance),
 * and actual paid amount so unpaid liabilities are always transparent.
 */
object PayrollCalculationEngine {
    fun calculate(
        monthlyBaseSalaryPaise: Long,
        workingDaysBasis: Int,
        presentDays: Int,
        halfDays: Int,
        leaveDays: Int,
        weeklyOffDays: Int,
        bonusPaise: Long = 0L,
        allowancePaise: Long = 0L,
        deductionPaise: Long = 0L,
        advanceAdjustedPaise: Long = 0L,
        alreadyPaidPaise: Long = 0L
    ): PayrollCalculationResult {
        val basis = workingDaysBasis.coerceAtLeast(1)
        val paidUnits = BigDecimal(presentDays + leaveDays + weeklyOffDays)
            .add(BigDecimal(halfDays).multiply(BigDecimal("0.5")))
            .coerceAtMost(BigDecimal(basis))

        val perDay = BigDecimal(monthlyBaseSalaryPaise.coerceAtLeast(0L))
            .divide(BigDecimal(basis), 6, RoundingMode.HALF_UP)

        val calculated = perDay.multiply(paidUnits)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()

        val net = (calculated + bonusPaise + allowancePaise - deductionPaise - advanceAdjustedPaise)
            .coerceAtLeast(0L)
        val remaining = (net - alreadyPaidPaise.coerceAtLeast(0L)).coerceAtLeast(0L)

        return PayrollCalculationResult(
            workingDaysBasis = basis,
            payableDaysTimesTen = paidUnits.multiply(BigDecimal("10")).setScale(0, RoundingMode.HALF_UP).toInt(),
            calculatedSalaryPaise = calculated,
            netPayablePaise = net,
            remainingDuePaise = remaining
        )
    }
}

data class BusinessPerformanceSnapshot(
    val revenuePaise: Long,
    val estimatedCogsPaise: Long,
    val grossProfitEstimatePaise: Long,
    val operatingExpensesPaise: Long, // Excludes "Staff Salaries" to prevent double-counting with payroll
    val salaryExpensesPaise: Long,    // Actual paid or net payroll expense
    val customerReceivablesPaise: Long,
    val supplierPayablesPaise: Long,
    val netOperatingProfitEstimatePaise: Long
)

/**
 * Computes Pharmacy P&L overview without double-counting Staff Salaries between Expenses & Payroll.
 * Clearly distinguishes estimates from finalized bank/tax filings.
 */
object BusinessPerformanceEngine {
    fun compute(
        salesRevenuePaise: Long,
        salesReturnPaise: Long,
        estimatedCogsPaise: Long,
        approvedExpensesExcludingSalariesPaise: Long,
        salaryExpensesPaise: Long,
        customerReceivablesPaise: Long,
        supplierPayablesPaise: Long
    ): BusinessPerformanceSnapshot {
        val netRevenue = (salesRevenuePaise - salesReturnPaise).coerceAtLeast(0L)
        val grossProfit = netRevenue - estimatedCogsPaise
        val netOperating = grossProfit - approvedExpensesExcludingSalariesPaise - salaryExpensesPaise
        return BusinessPerformanceSnapshot(
            revenuePaise = netRevenue,
            estimatedCogsPaise = estimatedCogsPaise,
            grossProfitEstimatePaise = grossProfit,
            operatingExpensesPaise = approvedExpensesExcludingSalariesPaise,
            salaryExpensesPaise = salaryExpensesPaise,
            customerReceivablesPaise = customerReceivablesPaise,
            supplierPayablesPaise = supplierPayablesPaise,
            netOperatingProfitEstimatePaise = netOperating
        )
    }
}

/**
 * Ready-to-share customer message templates.
 * Strict rule: User MUST manually approve/send via WhatsApp/Share sheet; zero automated sending.
 */
object MessageTemplateBuilder {
    fun invoiceMessage(pharmacyName: String, customerName: String, invoiceNo: String, amountPaise: Long, duePaise: Long): String {
        val dueLine = if (duePaise > 0L) "\nBalance Due: ${GstEngine.formatPaise(duePaise)}" else "\nStatus: Paid in Full"
        return """
            Hello ${customerName.ifBlank { "Valued Customer" }},
            Thank you for shopping at $pharmacyName!
            Invoice No: $invoiceNo
            Total Amount: ${GstEngine.formatPaise(amountPaise)}$dueLine
            Wishing you good health!
        """.trimIndent()
    }

    fun paymentReceiptMessage(pharmacyName: String, customerName: String, receiptNo: String, paidPaise: Long, remainingPaise: Long, mode: String): String = """
        Hello $customerName,
        We received your payment of ${GstEngine.formatPaise(paidPaise)} via $mode.
        Receipt No: $receiptNo
        Updated Balance Due: ${GstEngine.formatPaise(remainingPaise)}
        Thank you — $pharmacyName
    """.trimIndent()

    fun statementMessage(pharmacyName: String, customerName: String, outstandingPaise: Long): String = """
        Hello $customerName,
        Please find your account statement from $pharmacyName attached.
        Current Outstanding Balance: ${GstEngine.formatPaise(outstandingPaise)}
        Kindly reach out if you have any questions.
    """.trimIndent()

    fun paymentReminderMessage(pharmacyName: String, customerName: String, outstandingPaise: Long, upiId: String = ""): String {
        val upiLine = if (upiId.isNotBlank()) "\nUPI ID: $upiId" else ""
        return """
            Dear $customerName,
            This is a friendly reminder from $pharmacyName regarding your pending balance of ${GstEngine.formatPaise(outstandingPaise)}.$upiLine
            Thank you for your prompt attention.
        """.trimIndent()
    }

    fun refillReminderMessage(pharmacyName: String, customerName: String, medicineName: String, dueDateMillis: Long): String = """
        Hello $customerName,
        Friendly reminder from $pharmacyName: your medicine refill${if (medicineName.isNotBlank()) " ($medicineName)" else ""} is due around ${PharmacyFormatters.formatDate(dueDateMillis)}.
        Please visit or call us when you're ready to refill.
    """.trimIndent()
}
