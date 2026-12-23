package com.example.utils

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerLedgerEntryEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.EmployeeAttendanceEntity
import com.example.data.local.EmployeeEntity
import com.example.data.local.EmployeeSalaryEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.Stage4Constants
import java.io.File
import java.io.FileOutputStream

/**
 * Generates clean A4 PDFs (Customer Payment Receipt, Customer Statement, Expense Report,
 * Salary Slip, Attendance Report), CSV exports, and safe manual share/call/WhatsApp intents.
 */
object Stage4ReportGenerator {

    private fun reportsDir(context: Context): File = File(context.cacheDir, "reports").apply { mkdirs() }
    private fun exportsDir(context: Context): File = File(context.filesDir, "exports").apply { mkdirs() }

    private fun titlePaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(15, 76, 92)
        textSize = 18f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun headerPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(30, 41, 59)
        textSize = 11f
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }

    private fun bodyPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(51, 65, 85)
        textSize = 10f
    }

    private fun mutedPaint() = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(100, 116, 139)
        textSize = 9f
    }

    private fun linePaint() = Paint().apply {
        color = Color.rgb(203, 213, 225)
        strokeWidth = 1f
    }

    fun generateCustomerPaymentReceiptPdf(
        context: Context,
        settings: PharmacySettingsEntity?,
        customer: CustomerEntity,
        payment: CustomerPaymentEntity
    ): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        var y = 48f
        c.drawText(settings?.pharmacyName ?: "MediCare Pro Pharmacy", 40f, y, titlePaint())
        y += 16f
        c.drawText(settings?.address ?: "", 40f, y, mutedPaint())
        y += 14f
        c.drawText("CUSTOMER PAYMENT RECEIPT", 40f, y, headerPaint())
        y += 10f
        c.drawLine(40f, y, 555f, y, linePaint())
        y += 24f

        val rows = listOf(
            "Receipt Number" to payment.paymentNumber,
            "Payment Date" to PharmacyFormatters.formatDate(payment.paymentDateMillis),
            "Customer Name" to customer.name,
            "Mobile" to customer.mobile.ifBlank { "—" },
            "Payment Mode" to payment.paymentMode,
            "Reference No." to payment.referenceNumber.ifBlank { "—" },
            "Amount Received" to GstEngine.formatPaise(payment.amountPaise),
            "Advance / Unallocated" to GstEngine.formatPaise(payment.unallocatedPaise),
            "Updated Balance Due" to GstEngine.formatPaise(customer.outstandingBalancePaise),
            "Recorded By" to payment.recordedBy,
            "Notes" to payment.notes.ifBlank { "—" }
        )
        rows.forEach { (k, v) ->
            c.drawText(k, 40f, y, mutedPaint())
            c.drawText(v, 220f, y, if (k == "Amount Received") headerPaint() else bodyPaint())
            y += 22f
        }
        y += 20f
        c.drawLine(40f, y, 555f, y, linePaint())
        y += 18f
        c.drawText("Generated offline by MediCare Pro — Authorized receipt.", 40f, y, mutedPaint())
        doc.finishPage(page)

        val file = File(reportsDir(context), "receipt_${payment.paymentNumber.replace("/", "_")}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateCustomerStatementPdf(
        context: Context,
        settings: PharmacySettingsEntity?,
        customer: CustomerEntity,
        ledger: List<CustomerLedgerEntryEntity>
    ): File {
        val doc = PdfDocument()
        val ordered = ledger.sortedBy { it.timestamp }
        val pageSize = 28
        val chunks = ordered.ifEmpty { emptyList() }.chunked(pageSize).ifEmpty { listOf(emptyList()) }
        chunks.forEachIndexed { idx, rows ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, idx + 1).create())
            val c = page.canvas
            var y = 44f
            c.drawText(settings?.pharmacyName ?: "MediCare Pro Pharmacy", 40f, y, titlePaint())
            y += 18f
            c.drawText("CUSTOMER STATEMENT — ${customer.name} (${customer.mobile.ifBlank { "No mobile" }})", 40f, y, headerPaint())
            y += 15f
            c.drawText("Current Outstanding: ${GstEngine.formatPaise(customer.outstandingBalancePaise)}   |   Credit Limit: ${GstEngine.formatPaise(customer.creditLimitPaise)}", 40f, y, bodyPaint())
            y += 10f
            c.drawLine(40f, y, 555f, y, linePaint())
            y += 18f
            c.drawText("Date", 40f, y, headerPaint())
            c.drawText("Type", 115f, y, headerPaint())
            c.drawText("Ref", 180f, y, headerPaint())
            c.drawText("Debit", 300f, y, headerPaint())
            c.drawText("Credit", 380f, y, headerPaint())
            c.drawText("Balance", 460f, y, headerPaint())
            y += 16f
            rows.forEach { e ->
                c.drawText(PharmacyFormatters.formatDate(e.timestamp), 40f, y, bodyPaint())
                c.drawText(e.entryType.take(10), 115f, y, bodyPaint())
                c.drawText(e.referenceNumber.take(16), 180f, y, bodyPaint())
                c.drawText(if (e.debitPaise > 0) GstEngine.formatPaise(e.debitPaise) else "—", 300f, y, bodyPaint())
                c.drawText(if (e.creditPaise > 0) GstEngine.formatPaise(e.creditPaise) else "—", 380f, y, bodyPaint())
                c.drawText(GstEngine.formatPaise(e.balanceAfterPaise), 460f, y, bodyPaint())
                y += 19f
            }
            doc.finishPage(page)
        }
        val file = File(reportsDir(context), "statement_${customer.id}_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateExpenseReportPdf(
        context: Context,
        settings: PharmacySettingsEntity?,
        expenses: List<ExpenseEntity>,
        titleSuffix: String = "All"
    ): File {
        val doc = PdfDocument()
        val chunks = expenses.chunked(22).ifEmpty { listOf(emptyList()) }
        val totalApproved = expenses.filter { it.approvalStatus == "APPROVED" }.sumOf { it.amountPaise }
        chunks.forEachIndexed { idx, rows ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(842, 595, idx + 1).create())
            val c = page.canvas
            var y = 40f
            c.drawText("${settings?.pharmacyName ?: "MediCare Pro"} — Expense Report ($titleSuffix)", 36f, y, titlePaint())
            y += 18f
            c.drawText("Entries: ${expenses.size}  |  Approved Total: ${GstEngine.formatPaise(totalApproved)}", 36f, y, headerPaint())
            y += 10f
            c.drawLine(36f, y, 806f, y, linePaint())
            y += 18f
            c.drawText("Date", 36f, y, headerPaint())
            c.drawText("Exp #", 110f, y, headerPaint())
            c.drawText("Title", 190f, y, headerPaint())
            c.drawText("Category", 390f, y, headerPaint())
            c.drawText("Mode", 520f, y, headerPaint())
            c.drawText("Status", 610f, y, headerPaint())
            c.drawText("Amount", 710f, y, headerPaint())
            y += 16f
            rows.forEach { e ->
                c.drawText(PharmacyFormatters.formatDate(e.expenseDateMillis), 36f, y, bodyPaint())
                c.drawText(e.expenseNumber.take(12), 110f, y, bodyPaint())
                c.drawText(e.title.take(30), 190f, y, bodyPaint())
                c.drawText(e.categoryName.take(18), 390f, y, bodyPaint())
                c.drawText(e.paymentMode.take(10), 520f, y, bodyPaint())
                c.drawText(e.approvalStatus, 610f, y, bodyPaint())
                c.drawText(GstEngine.formatPaise(e.amountPaise), 710f, y, bodyPaint())
                y += 18f
            }
            doc.finishPage(page)
        }
        val file = File(reportsDir(context), "expense_report_${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateSalarySlipPdf(
        context: Context,
        settings: PharmacySettingsEntity?,
        employee: EmployeeEntity?,
        salary: EmployeeSalaryEntity
    ): File {
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        var y = 48f
        c.drawText(settings?.pharmacyName ?: "MediCare Pro Pharmacy", 40f, y, titlePaint())
        y += 18f
        c.drawText("SALARY SLIP — ${Stage4Constants.formatMonthLabel(salary.monthKey)}", 40f, y, headerPaint())
        y += 12f
        c.drawLine(40f, y, 555f, y, linePaint())
        y += 22f

        val lines = listOf(
            "Employee" to salary.employeeName,
            "Code / Designation" to "${employee?.employeeCode ?: "—"} / ${employee?.designation ?: "Staff"}",
            "Month" to Stage4Constants.formatMonthLabel(salary.monthKey),
            "Base Monthly Salary" to GstEngine.formatPaise(salary.baseSalaryPaise),
            "Attendance" to "Present ${salary.presentDays} • Half ${salary.halfDays} • Leave ${salary.leaveDays} • Absent ${salary.absentDays} • Off ${salary.weeklyOffDays}",
            "Working Days Basis" to "${salary.workingDaysBasis} days",
            "Attendance-Calculated" to GstEngine.formatPaise(salary.calculatedSalaryPaise),
            "Bonus" to GstEngine.formatPaise(salary.bonusPaise),
            "Allowance" to GstEngine.formatPaise(salary.allowancePaise),
            "Deduction" to "- ${GstEngine.formatPaise(salary.deductionPaise)}",
            "Advance Adjusted" to "- ${GstEngine.formatPaise(salary.advanceAdjustedPaise)}",
            "Net Payable Salary" to GstEngine.formatPaise(salary.netPayablePaise),
            "Actual Amount Paid" to GstEngine.formatPaise(salary.paidPaise),
            "Remaining Due" to GstEngine.formatPaise((salary.netPayablePaise - salary.paidPaise).coerceAtLeast(0L)),
            "Status" to salary.status
        )
        lines.forEach { (k, v) ->
            c.drawText(k, 40f, y, mutedPaint())
            c.drawText(v, 220f, y, if (k in listOf("Net Payable Salary", "Actual Amount Paid")) headerPaint() else bodyPaint())
            y += 21f
        }
        doc.finishPage(page)
        val file = File(reportsDir(context), "salary_${salary.employeeId}_${salary.monthKey}.pdf")
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun exportExpensesCsv(context: Context, expenses: List<ExpenseEntity>): File {
        val file = File(exportsDir(context), "expenses_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder("ExpenseNo,Date,Title,Category,Vendor,Mode,Status,Amount\n")
        expenses.forEach { e ->
            sb.append(
                listOf(
                    e.expenseNumber,
                    PharmacyFormatters.formatDate(e.expenseDateMillis),
                    csvEscape(e.title),
                    csvEscape(e.categoryName),
                    csvEscape(e.vendorName),
                    e.paymentMode,
                    e.approvalStatus,
                    String.format(java.util.Locale.ENGLISH, "%.2f", e.amountPaise / 100.0)
                ).joinToString(",")
            ).append("\n")
        }
        file.writeText(sb.toString())
        return file
    }

    fun exportAttendanceCsv(context: Context, attendance: List<EmployeeAttendanceEntity>): File {
        val file = File(exportsDir(context), "attendance_${System.currentTimeMillis()}.csv")
        val sb = StringBuilder("Date,Employee,Status,Shift,Notes,MarkedBy\n")
        attendance.forEach { a ->
            sb.append(
                listOf(a.dateKey, csvEscape(a.employeeName), a.status, csvEscape(a.shiftName), csvEscape(a.notes), csvEscape(a.markedBy))
                    .joinToString(",")
            ).append("\n")
        }
        file.writeText(sb.toString())
        return file
    }

    private fun csvEscape(value: String): String =
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) "\"${value.replace("\"", "\"\"")}\"" else value

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mimeType
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, chooserTitle))
        }.onFailure {
            Toast.makeText(context, "Could not share file: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareText(context: Context, text: String, chooserTitle: String = "Share message") {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun openWhatsAppChat(context: Context, mobile: String, message: String) {
        val digits = mobile.filter { it.isDigit() }
        val normalized = when {
            digits.length == 10 -> "91$digits"
            digits.isNotEmpty() -> digits
            else -> ""
        }
        val uri = if (normalized.isNotEmpty()) {
            Uri.parse("https://api.whatsapp.com/send?phone=$normalized&text=${Uri.encode(message)}")
        } else {
            Uri.parse("https://api.whatsapp.com/send?text=${Uri.encode(message)}")
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        }.onFailure {
            shareText(context, message, "Share via WhatsApp / Apps")
        }
    }

    fun dialNumber(context: Context, mobile: String) {
        val clean = mobile.filter { it.isDigit() || it == '+' }
        if (clean.isBlank()) {
            Toast.makeText(context, "No phone number saved.", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        }.onFailure {
            Toast.makeText(context, "No dialer app available.", Toast.LENGTH_SHORT).show()
        }
    }
}
