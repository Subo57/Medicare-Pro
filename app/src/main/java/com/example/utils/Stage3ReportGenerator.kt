package com.example.utils

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchasePaymentEntity
import com.example.data.local.PurchaseReturnFull
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierLedgerEntity
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import java.io.File
import java.io.FileOutputStream

/**
 * Generates A4 PDF documents for Purchases, Payment Receipts, Debit Notes (Purchase Returns),
 * Supplier Statements, and all 18 Stage 3 Inventory/Purchase reports, plus Excel-ready CSV exports.
 */
object Stage3ReportGenerator {

    private val navy = Color.rgb(11, 37, 69)
    private val teal = Color.rgb(15, 118, 110)
    private val slate = Color.rgb(71, 85, 105)
    private val lightBg = Color.rgb(241, 245, 249)
    private val border = Color.rgb(203, 213, 225)

    private fun reportsDir(context: Context): File =
        File(context.cacheDir, "reports").apply { mkdirs() }

    private fun drawHeader(
        c: Canvas,
        pageWidth: Int,
        title: String,
        subtitle: String,
        settings: PharmacySettingsEntity
    ): Float {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = navy
        c.drawRoundRect(24f, 20f, pageWidth - 24f, 98f, 10f, 10f, paint)

        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 15f
        c.drawText(settings.pharmacyName, 36f, 44f, paint)

        paint.typeface = Typeface.DEFAULT
        paint.textSize = 8.5f
        paint.color = Color.rgb(203, 213, 225)
        c.drawText("${settings.address}  |  Ph: ${settings.contactNumber}", 36f, 60f, paint)
        c.drawText("GSTIN: ${settings.gstin}  |  DL 20B: ${settings.drugLicense20B}", 36f, 74f, paint)

        paint.textAlign = Paint.Align.RIGHT
        paint.color = Color.rgb(110, 231, 183)
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 11.5f
        c.drawText(title, pageWidth - 36f, 46f, paint)
        paint.color = Color.WHITE
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 9f
        c.drawText(subtitle, pageWidth - 36f, 64f, paint)
        paint.textAlign = Paint.Align.LEFT
        return 116f
    }

    fun generatePurchaseReceiptPdf(
        context: Context,
        full: PurchaseInvoiceFull,
        settings: PharmacySettingsEntity
    ): File {
        val inv = full.invoice
        val file = File(reportsDir(context), "Purchase_${inv.purchaseEntryNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf")
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        var y = drawHeader(c, 595, "PURCHASE RECEIPT", "${inv.purchaseEntryNumber} | ${PharmacyFormatters.formatDate(inv.purchaseDateMillis)}", settings)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        paint.textSize = 9.5f
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        c.drawText("Supplier: ${inv.supplierName}", 28f, y, paint)
        paint.typeface = Typeface.DEFAULT
        c.drawText("Supplier Inv #: ${inv.supplierInvoiceNumber}   |   Inv Date: ${PharmacyFormatters.formatDate(inv.invoiceDateMillis)}", 28f, y + 14f, paint)
        c.drawText("GSTIN: ${inv.supplierGstin.ifBlank { "N/A" }}   |   State: ${inv.supplierState} (${if (inv.isInterState) "IGST" else "CGST+SGST"})", 28f, y + 28f, paint)
        y += 46f

        val cols = listOf("Medicine", "Batch", "Exp", "Qty+Free", "Rate", "GST%", "Total")
        val xs = listOf(28f, 185f, 250f, 308f, 370f, 435f, 495f)
        paint.color = lightBg
        c.drawRect(24f, y - 12f, 571f, y + 6f, paint)
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8.5f
        cols.forEachIndexed { idx, label -> c.drawText(label, xs[idx], y, paint) }
        y += 18f

        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        full.items.forEach { item ->
            if (y > 760f) return@forEach
            c.drawText(item.medicineName.take(26), xs[0], y, paint)
            c.drawText(item.batchNumber.take(10), xs[1], y, paint)
            c.drawText(PharmacyFormatters.formatMonthYear(item.expiryDateMillis), xs[2], y, paint)
            c.drawText("${item.quantity}+${item.freeQuantity}", xs[3], y, paint)
            c.drawText(GstEngine.formatPaise(item.purchasePricePaise), xs[4], y, paint)
            c.drawText("${item.gstPercent}%", xs[5], y, paint)
            c.drawText(GstEngine.formatPaise(item.lineTotalPaise), xs[6], y, paint)
            paint.color = border
            c.drawLine(24f, y + 5f, 571f, y + 5f, paint)
            paint.color = Color.BLACK
            y += 18f
        }

        y += 10f
        paint.color = lightBg
        c.drawRoundRect(310f, y, 571f, y + 104f, 8f, 8f, paint)
        paint.color = slate
        paint.textSize = 9f
        var sy = y + 18f
        val rows = listOf(
            "Taxable Value" to GstEngine.formatPaise(inv.subtotalTaxablePaise),
            "Discount" to GstEngine.formatPaise(inv.discountTotalPaise),
            if (inv.isInterState) "IGST" to GstEngine.formatPaise(inv.igstTotalPaise)
            else "CGST + SGST" to "${GstEngine.formatPaise(inv.cgstTotalPaise)} + ${GstEngine.formatPaise(inv.sgstTotalPaise)}",
            "Paid (${inv.primaryPaymentMode})" to GstEngine.formatPaise(inv.amountPaidPaise),
            "Balance Due" to GstEngine.formatPaise(inv.balanceDuePaise)
        )
        rows.forEach { (k, v) ->
            paint.textAlign = Paint.Align.LEFT
            c.drawText(k, 322f, sy, paint)
            paint.textAlign = Paint.Align.RIGHT
            c.drawText(v, 558f, sy, paint)
            sy += 14f
        }
        paint.textAlign = Paint.Align.LEFT
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 11f
        c.drawText("Grand Total", 322f, sy + 6f, paint)
        paint.textAlign = Paint.Align.RIGHT
        c.drawText(GstEngine.formatPaise(inv.grandTotalPaise), 558f, sy + 6f, paint)
        paint.textAlign = Paint.Align.LEFT

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generatePaymentReceiptPdf(
        context: Context,
        payment: PurchasePaymentEntity,
        supplier: SupplierEntity?,
        settings: PharmacySettingsEntity
    ): File {
        val file = File(reportsDir(context), "Payment_${payment.paymentNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf")
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 420, 1).create())
        val c = page.canvas
        var y = drawHeader(c, 595, "PAYMENT VOUCHER", "${payment.paymentNumber} | ${PharmacyFormatters.formatDate(payment.paymentDateMillis)}", settings)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        paint.textSize = 10f
        c.drawText("Paid To: ${payment.supplierName}", 32f, y + 10f, paint)
        c.drawText("Payment Mode: ${payment.paymentMode}   |   Ref: ${payment.referenceNumber.ifBlank { "—" }}", 32f, y + 28f, paint)
        c.drawText("Amount Paid: ${GstEngine.formatPaise(payment.amountPaise)}", 32f, y + 48f, paint)
        c.drawText("Unallocated / Advance: ${GstEngine.formatPaise(payment.unallocatedPaise)}", 32f, y + 66f, paint)
        if (supplier != null) {
            c.drawText("Updated Payable Balance: ${GstEngine.formatPaise(supplier.currentBalancePaise)}", 32f, y + 86f, paint)
        }
        c.drawText("Notes: ${payment.notes.ifBlank { "—" }}", 32f, y + 106f, paint)
        paint.color = slate
        paint.textSize = 8.5f
        c.drawText("Recorded by: ${payment.recordedBy}", 32f, y + 140f, paint)

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateDebitNotePdf(
        context: Context,
        retFull: PurchaseReturnFull,
        settings: PharmacySettingsEntity
    ): File {
        val r = retFull.purchaseReturn
        val file = File(reportsDir(context), "DebitNote_${r.debitNoteNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")}.pdf")
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        var y = drawHeader(c, 595, "DEBIT NOTE (RETURN)", "${r.debitNoteNumber} | Ref ${r.purchaseEntryNumber}", settings)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        paint.textSize = 9.5f
        c.drawText("Supplier: ${r.supplierName}   |   Status: ${r.refundStatus}", 28f, y, paint)
        c.drawText("Reason: ${r.reason}   |   Credit Note Ref: ${r.supplierCreditNoteRef.ifBlank { "Pending" }}", 28f, y + 15f, paint)
        y += 38f

        paint.color = lightBg
        c.drawRect(24f, y - 12f, 571f, y + 6f, paint)
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8.5f
        c.drawText("Medicine", 28f, y, paint)
        c.drawText("Batch", 210f, y, paint)
        c.drawText("Qty", 290f, y, paint)
        c.drawText("GST%", 340f, y, paint)
        c.drawText("Total", 470f, y, paint)
        y += 18f

        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        retFull.items.forEach { item ->
            c.drawText(item.medicineName.take(28), 28f, y, paint)
            c.drawText(item.batchNumber.take(12), 210f, y, paint)
            c.drawText("${item.returnQty}", 290f, y, paint)
            c.drawText("${item.gstPercent}%", 340f, y, paint)
            c.drawText(GstEngine.formatPaise(item.lineTotalPaise), 470f, y, paint)
            y += 18f
        }

        y += 16f
        paint.color = teal
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 11f
        c.drawText("Total Debit Note Value: ${GstEngine.formatPaise(r.totalReturnPaise)}  (${r.totalReturnedUnits} units)", 28f, y, paint)

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateSupplierStatementPdf(
        context: Context,
        supplier: SupplierEntity,
        ledger: List<SupplierLedgerEntity>,
        settings: PharmacySettingsEntity
    ): File {
        val file = File(reportsDir(context), "Statement_${supplier.id}_${System.currentTimeMillis() % 10000}.pdf")
        val doc = PdfDocument()
        val page = doc.startPage(PdfDocument.PageInfo.Builder(595, 842, 1).create())
        val c = page.canvas
        var y = drawHeader(c, 595, "SUPPLIER STATEMENT", supplier.name, settings)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        paint.color = Color.BLACK
        paint.textSize = 9f
        c.drawText("Mobile: ${supplier.mobile} | GSTIN: ${supplier.gstin.ifBlank { "N/A" }} | Balance: ${GstEngine.formatPaise(supplier.currentBalancePaise)}", 28f, y, paint)
        y += 24f

        paint.color = lightBg
        c.drawRect(24f, y - 12f, 571f, y + 6f, paint)
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8f
        c.drawText("Date", 28f, y, paint)
        c.drawText("Type", 105f, y, paint)
        c.drawText("Ref", 180f, y, paint)
        c.drawText("Debit (Paid)", 295f, y, paint)
        c.drawText("Credit (Bill)", 385f, y, paint)
        c.drawText("Balance", 485f, y, paint)
        y += 16f

        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        ledger.take(36).forEach { entry ->
            c.drawText(PharmacyFormatters.formatDate(entry.timestamp), 28f, y, paint)
            c.drawText(entry.entryType, 105f, y, paint)
            c.drawText(entry.referenceNumber.take(16), 180f, y, paint)
            c.drawText(if (entry.debitPaise > 0) GstEngine.formatPaise(entry.debitPaise) else "—", 295f, y, paint)
            c.drawText(if (entry.creditPaise > 0) GstEngine.formatPaise(entry.creditPaise) else "—", 385f, y, paint)
            c.drawText(GstEngine.formatPaise(entry.balanceAfterPaise), 485f, y, paint)
            y += 16f
        }

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateTabularReportPdf(
        context: Context,
        title: String,
        headers: List<String>,
        rows: List<List<String>>,
        settings: PharmacySettingsEntity
    ): File {
        val safeTitle = title.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(reportsDir(context), "Report_${safeTitle}.pdf")
        val doc = PdfDocument()
        val pageWidth = 842 // A4 Landscape for wide reports
        val pageHeight = 595
        val rowsPerPage = 24
        val chunks = if (rows.isEmpty()) listOf(emptyList()) else rows.chunked(rowsPerPage)

        chunks.forEachIndexed { pageIdx, chunk ->
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIdx + 1).create())
            val c = page.canvas
            var y = drawHeader(c, pageWidth, title.uppercase(), "Page ${pageIdx + 1}/${chunks.size} | ${PharmacyFormatters.formatDate(System.currentTimeMillis())}", settings)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val colWidth = (pageWidth - 56f) / headers.size.coerceAtLeast(1)

            paint.color = lightBg
            c.drawRect(24f, y - 12f, pageWidth - 24f, y + 6f, paint)
            paint.color = navy
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 8f
            headers.forEachIndexed { i, h ->
                c.drawText(h.take(18), 28f + i * colWidth, y, paint)
            }
            y += 16f

            paint.typeface = Typeface.DEFAULT
            paint.color = Color.BLACK
            paint.textSize = 7.5f
            chunk.forEach { row ->
                row.forEachIndexed { i, cell ->
                    c.drawText(cell.take(20), 28f + i * colWidth, y, paint)
                }
                y += 16f
            }
            doc.finishPage(page)
        }

        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        return file
    }

    fun generateCsvString(headers: List<String>, rows: List<List<String>>): String {
        fun esc(v: String) = if (v.contains(",") || v.contains("\"") || v.contains("\n")) {
            "\"${v.replace("\"", "\"\"")}\""
        } else v
        val sb = StringBuilder()
        sb.appendLine(headers.joinToString(",") { esc(it) })
        rows.forEach { row -> sb.appendLine(row.joinToString(",") { esc(it) }) }
        return sb.toString()
    }

    fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }

    fun shareText(context: Context, text: String, subject: String, chooserTitle: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }
}
