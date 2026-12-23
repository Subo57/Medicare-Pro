package com.example.utils

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import androidx.core.content.FileProvider
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.SalesInvoiceFull
import com.example.domain.AmountInWords
import com.example.domain.GstEngine
import com.example.domain.InvoiceTemplate
import com.example.domain.PharmacyFormatters
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

object InvoicePdfGenerator {

    fun generateInvoicePdf(
        context: Context,
        invoiceFull: SalesInvoiceFull,
        settings: PharmacySettingsEntity,
        template: InvoiceTemplate = InvoiceTemplate.entries.firstOrNull {
            it.name == invoiceFull.invoice.invoiceTemplate
        } ?: InvoiceTemplate.TAX_INVOICE_A4
    ): File {
        val dir = File(context.cacheDir, "invoices").apply { mkdirs() }
        val safeNo = invoiceFull.invoice.invoiceNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "Invoice_${safeNo}_${template.name}.pdf")

        val doc = PdfDocument()
        if (template == InvoiceTemplate.THERMAL_80MM) {
            drawThermalPdf(doc, invoiceFull, settings)
        } else {
            drawA4Pdf(doc, invoiceFull, settings, modern = template == InvoiceTemplate.MODERN_A4)
        }

        FileOutputStream(file).use { out -> doc.writeTo(out) }
        doc.close()
        return file
    }

    private fun drawA4Pdf(
        doc: PdfDocument,
        full: SalesInvoiceFull,
        settings: PharmacySettingsEntity,
        modern: Boolean
    ) {
        val inv = full.invoice
        val pageWidth = 595
        val pageHeight = 842
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c: Canvas = page.canvas

        val navy = Color.rgb(11, 37, 69)
        val teal = Color.rgb(15, 118, 110)
        val slate = Color.rgb(71, 85, 105)
        val lightBg = Color.rgb(241, 245, 249)
        val border = Color.rgb(203, 213, 225)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var y = 36f

        // Header Banner
        if (modern) {
            paint.color = navy
            c.drawRoundRect(24f, 20f, pageWidth - 24f, 112f, 12f, 12f, paint)
            paint.color = Color.WHITE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 18f
            c.drawText(settings.pharmacyName, 38f, 48f, paint)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9.5f
            paint.color = Color.rgb(203, 213, 225)
            c.drawText(settings.address, 38f, 64f, paint)
            c.drawText("Ph: ${settings.contactNumber}  |  GSTIN: ${settings.gstin}", 38f, 78f, paint)
            c.drawText("DL 20B: ${settings.drugLicense20B}  |  DL 21B: ${settings.drugLicense21B}", 38f, 92f, paint)

            paint.color = Color.rgb(110, 231, 183)
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 12f
            paint.textAlign = Paint.Align.RIGHT
            c.drawText("TAX INVOICE", pageWidth - 38f, 48f, paint)
            paint.color = Color.WHITE
            paint.textSize = 10f
            c.drawText(inv.invoiceNumber, pageWidth - 38f, 66f, paint)
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 8.5f
            c.drawText(PharmacyFormatters.formatDateTime(inv.createdAt), pageWidth - 38f, 80f, paint)
            c.drawText(if (inv.isInterState) "INTER-STATE (IGST)" else "INTRA-STATE (CGST+SGST)", pageWidth - 38f, 94f, paint)
            paint.textAlign = Paint.Align.LEFT
            y = 128f
        } else {
            paint.color = navy
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 17f
            c.drawText(settings.pharmacyName, 28f, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = teal
            paint.textSize = 12f
            c.drawText("GST TAX INVOICE", pageWidth - 28f, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += 14f
            paint.color = slate
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 9f
            c.drawText(settings.address, 28f, y, paint)
            y += 12f
            c.drawText("Phone: ${settings.contactNumber}  •  GSTIN: ${settings.gstin}  •  State: ${settings.stateName}", 28f, y, paint)
            y += 12f
            c.drawText("Drug Lic. 20B: ${settings.drugLicense20B}  •  21B: ${settings.drugLicense21B}", 28f, y, paint)
            y += 10f
            paint.color = navy
            paint.strokeWidth = 1.5f
            c.drawLine(28f, y, pageWidth - 28f, y, paint)
            y += 16f
        }

        // Bill To + Invoice Metadata Box
        paint.color = lightBg
        c.drawRoundRect(28f, y, pageWidth - 28f, y + 54f, 6f, 6f, paint)
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8.5f
        c.drawText("BILL TO:", 38f, y + 14f, paint)
        c.drawText("INVOICE DETAILS:", 340f, y + 14f, paint)

        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 10f
        c.drawText(inv.customerName, 38f, y + 29f, paint)
        paint.typeface = Typeface.DEFAULT
        paint.color = slate
        paint.textSize = 8.5f
        val custSub = buildString {
            if (inv.customerMobile.isNotBlank()) append("Mob: ${inv.customerMobile}")
            if (inv.customerGstin.isNotBlank()) {
                if (isNotEmpty()) append("  |  ")
                append("GSTIN: ${inv.customerGstin}")
            }
        }.ifBlank { "Walk-in / Retail Customer" }
        c.drawText(custSub, 38f, y + 43f, paint)

        paint.color = Color.BLACK
        c.drawText("No: ${inv.invoiceNumber}   Date: ${PharmacyFormatters.formatDate(inv.createdAt)}", 340f, y + 29f, paint)
        c.drawText("Place of Supply: ${inv.placeOfSupply}  •  ${inv.pricingMode}", 340f, y + 43f, paint)
        y += 66f

        // Table Header
        paint.color = navy
        c.drawRect(28f, y, pageWidth - 28f, y + 20f, paint)
        paint.color = Color.WHITE
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 7.6f
        c.drawText("#", 33f, y + 13f, paint)
        c.drawText("MEDICINE / HSN", 48f, y + 13f, paint)
        c.drawText("BATCH", 188f, y + 13f, paint)
        c.drawText("EXP", 240f, y + 13f, paint)
        c.drawText("QTY", 282f, y + 13f, paint)
        c.drawText("MRP", 312f, y + 13f, paint)
        c.drawText("RATE", 356f, y + 13f, paint)
        c.drawText("DISC", 402f, y + 13f, paint)
        c.drawText("GST%", 442f, y + 13f, paint)
        paint.textAlign = Paint.Align.RIGHT
        c.drawText("AMOUNT (₹)", pageWidth - 34f, y + 13f, paint)
        paint.textAlign = Paint.Align.LEFT
        y += 22f

        // Items
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 7.5f
        full.items.forEachIndexed { idx, item ->
            if (idx % 2 == 1) {
                paint.color = Color.rgb(248, 250, 252)
                c.drawRect(28f, y - 2f, pageWidth - 28f, y + 19f, paint)
            }
            paint.color = Color.BLACK
            c.drawText("${idx + 1}", 33f, y + 9f, paint)
            val nameTrunc = if (item.medicineName.length > 26) item.medicineName.take(25) + "…" else item.medicineName
            c.drawText(nameTrunc, 48f, y + 8f, paint)
            paint.color = slate
            paint.textSize = 6.5f
            c.drawText("HSN: ${item.hsnCode}", 48f, y + 16f, paint)
            paint.textSize = 7.5f
            paint.color = Color.BLACK
            c.drawText(item.batchNumber.take(10), 188f, y + 10f, paint)
            c.drawText(PharmacyFormatters.formatMonthYear(item.expiryDateMillis), 240f, y + 10f, paint)
            c.drawText("${item.quantity}", 286f, y + 10f, paint)
            c.drawText(GstEngine.fromPaise(item.mrpPaise).toPlainString(), 312f, y + 10f, paint)
            c.drawText(GstEngine.fromPaise(item.sellingPricePaise).toPlainString(), 356f, y + 10f, paint)
            c.drawText("${item.discountPercent}%", 402f, y + 10f, paint)
            c.drawText("${item.gstPercent}%", 442f, y + 10f, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            c.drawText(GstEngine.fromPaise(item.lineTotalPaise).toPlainString(), pageWidth - 34f, y + 10f, paint)
            paint.typeface = Typeface.DEFAULT
            paint.textAlign = Paint.Align.LEFT
            y += 22f
            if (y > 600f) return@forEachIndexed
        }

        paint.color = border
        paint.strokeWidth = 0.8f
        c.drawLine(28f, y, pageWidth - 28f, y, paint)
        y += 12f

        // Bottom Left: Tax Breakdown table + Amount in words
        val summaryStartY = y
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 8f
        c.drawText("GST SUMMARY", 28f, y, paint)
        y += 8f
        paint.color = lightBg
        c.drawRect(28f, y, 336f, y + 16f, paint)
        paint.color = navy
        paint.textSize = 6.8f
        c.drawText("HSN", 33f, y + 11f, paint)
        c.drawText("GST%", 92f, y + 11f, paint)
        c.drawText("TAXABLE", 132f, y + 11f, paint)
        if (inv.isInterState) {
            c.drawText("IGST", 215f, y + 11f, paint)
        } else {
            c.drawText("CGST", 198f, y + 11f, paint)
            c.drawText("SGST", 252f, y + 11f, paint)
        }
        c.drawText("TOTAL TAX", 292f, y + 11f, paint)
        y += 18f

        paint.typeface = Typeface.DEFAULT
        paint.color = Color.BLACK
        full.taxBreakdowns.forEach { tg ->
            c.drawText(tg.hsnCode, 33f, y + 9f, paint)
            c.drawText("${tg.gstPercent}%", 92f, y + 9f, paint)
            c.drawText(GstEngine.fromPaise(tg.taxableAmountPaise).toPlainString(), 132f, y + 9f, paint)
            if (inv.isInterState) {
                c.drawText(GstEngine.fromPaise(tg.igstAmountPaise).toPlainString(), 215f, y + 9f, paint)
            } else {
                c.drawText(GstEngine.fromPaise(tg.cgstAmountPaise).toPlainString(), 198f, y + 9f, paint)
                c.drawText(GstEngine.fromPaise(tg.sgstAmountPaise).toPlainString(), 252f, y + 9f, paint)
            }
            c.drawText(GstEngine.fromPaise(tg.totalTaxPaise).toPlainString(), 292f, y + 9f, paint)
            y += 14f
        }

        // Amount in words
        val wordsY = maxOf(y + 12f, summaryStartY + 95f)
        paint.color = slate
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 7.5f
        c.drawText("AMOUNT IN WORDS:", 28f, wordsY, paint)
        paint.color = navy
        paint.textSize = 8.5f
        c.drawText(AmountInWords.toIndianWords(inv.grandTotalPaise), 28f, wordsY + 13f, paint)

        // Bottom Right: Totals Box
        var ty = summaryStartY
        val labelX = 362f
        val valX = pageWidth - 34f
        fun totalRow(label: String, value: String, bold: Boolean = false, color: Int = Color.BLACK) {
            paint.typeface = if (bold) Typeface.create(Typeface.DEFAULT, Typeface.BOLD) else Typeface.DEFAULT
            paint.textSize = if (bold) 10f else 8.2f
            paint.color = slate
            if (bold) paint.color = color
            c.drawText(label, labelX, ty, paint)
            paint.textAlign = Paint.Align.RIGHT
            paint.color = color
            c.drawText(value, valX, ty, paint)
            paint.textAlign = Paint.Align.LEFT
            ty += if (bold) 17f else 13f
        }

        totalRow("Taxable Value", GstEngine.formatPaise(inv.subtotalTaxablePaise))
        if (inv.itemDiscountTotalPaise > 0) totalRow("Item Discount", "- ${GstEngine.formatPaise(inv.itemDiscountTotalPaise)}")
        if (inv.invoiceDiscountPaise > 0) totalRow("Bill Discount (${inv.invoiceDiscountPercent}%)", "- ${GstEngine.formatPaise(inv.invoiceDiscountPaise)}")
        if (inv.isInterState) {
            totalRow("IGST", GstEngine.formatPaise(inv.igstTotalPaise))
        } else {
            totalRow("CGST", GstEngine.formatPaise(inv.cgstTotalPaise))
            totalRow("SGST", GstEngine.formatPaise(inv.sgstTotalPaise))
        }
        totalRow("Round Off", GstEngine.formatPaise(inv.roundOffPaise))
        paint.color = navy
        c.drawLine(labelX, ty - 6f, valX, ty - 6f, paint)
        ty += 4f
        totalRow("GRAND TOTAL", GstEngine.formatPaise(inv.grandTotalPaise), bold = true, color = navy)
        totalRow("Received (${inv.primaryPaymentMode})", GstEngine.formatPaise(inv.amountPaidPaise), color = teal)
        if (inv.balanceDuePaise > 0) {
            totalRow("Balance Due", GstEngine.formatPaise(inv.balanceDuePaise), bold = true, color = Color.rgb(220, 38, 38))
        }

        // Footer
        paint.color = border
        c.drawLine(28f, pageHeight - 62f, pageWidth - 28f, pageHeight - 62f, paint)
        paint.color = slate
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 7.5f
        c.drawText("Payment Status: ${inv.paymentStatus}   •   Cashier: ${inv.cashierName}", 28f, pageHeight - 46f, paint)
        c.drawText("Get Well Soon! Medicines sold only on valid pharmacist verification. Subject to local jurisdiction.", 28f, pageHeight - 32f, paint)
        paint.textAlign = Paint.Align.RIGHT
        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        c.drawText("Authorized Signatory", pageWidth - 28f, pageHeight - 32f, paint)

        doc.finishPage(page)
    }

    private fun drawThermalPdf(
        doc: PdfDocument,
        full: SalesInvoiceFull,
        settings: PharmacySettingsEntity
    ) {
        val inv = full.invoice
        val pageWidth = 226 // ~80mm at 72dpi
        val pageHeight = (290 + full.items.size * 28 + full.taxBreakdowns.size * 14).coerceAtLeast(360)
        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            typeface = Typeface.MONOSPACE
        }
        var y = 20f

        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 10f
        paint.isFakeBoldText = true
        c.drawText(settings.pharmacyName.take(26), pageWidth / 2f, y, paint)
        y += 12f
        paint.isFakeBoldText = false
        paint.textSize = 7f
        c.drawText("GSTIN: ${settings.gstin}", pageWidth / 2f, y, paint)
        y += 10f
        c.drawText("DL: ${settings.drugLicense20B}", pageWidth / 2f, y, paint)
        y += 10f
        c.drawText("Ph: ${settings.contactNumber}", pageWidth / 2f, y, paint)
        y += 10f
        c.drawText("--------------------------------", pageWidth / 2f, y, paint)
        y += 11f
        paint.textAlign = Paint.Align.LEFT
        c.drawText("Inv: ${inv.invoiceNumber}", 10f, y, paint)
        y += 10f
        c.drawText("Date: ${PharmacyFormatters.formatDateTime(inv.createdAt)}", 10f, y, paint)
        y += 10f
        c.drawText("Cust: ${inv.customerName.take(24)}", 10f, y, paint)
        y += 10f
        c.drawText("--------------------------------", 10f, y, paint)
        y += 11f

        full.items.forEach { item ->
            paint.isFakeBoldText = true
            c.drawText(item.medicineName.take(24), 10f, y, paint)
            y += 9f
            paint.isFakeBoldText = false
            val line = "${item.batchNumber.take(8)} ${item.quantity}x${GstEngine.fromPaise(item.sellingPricePaise)}"
            c.drawText(line, 10f, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            c.drawText(GstEngine.fromPaise(item.lineTotalPaise).toPlainString(), pageWidth - 10f, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += 12f
        }

        c.drawText("--------------------------------", 10f, y, paint)
        y += 11f
        fun row(l: String, r: String, bold: Boolean = false) {
            paint.isFakeBoldText = bold
            paint.textSize = if (bold) 9f else 7.2f
            c.drawText(l, 10f, y, paint)
            paint.textAlign = Paint.Align.RIGHT
            c.drawText(r, pageWidth - 10f, y, paint)
            paint.textAlign = Paint.Align.LEFT
            y += if (bold) 13f else 10f
        }
        row("Taxable:", GstEngine.formatPaise(inv.subtotalTaxablePaise))
        if (inv.isInterState) row("IGST:", GstEngine.formatPaise(inv.igstTotalPaise))
        else {
            row("CGST:", GstEngine.formatPaise(inv.cgstTotalPaise))
            row("SGST:", GstEngine.formatPaise(inv.sgstTotalPaise))
        }
        row("Round Off:", GstEngine.formatPaise(inv.roundOffPaise))
        row("TOTAL:", GstEngine.formatPaise(inv.grandTotalPaise), bold = true)
        row("Paid (${inv.primaryPaymentMode}):", GstEngine.formatPaise(inv.amountPaidPaise))
        if (inv.balanceDuePaise > 0) row("Due:", GstEngine.formatPaise(inv.balanceDuePaise), bold = true)
        y += 6f
        paint.textAlign = Paint.Align.CENTER
        paint.textSize = 7f
        c.drawText("Thank you! Get well soon.", pageWidth / 2f, y, paint)

        doc.finishPage(page)
    }

    fun getShareUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)

    fun sharePdf(context: Context, file: File, targetWhatsApp: Boolean = false): Result<Unit> {
        return try {
            val uri = getShareUri(context, file)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_TEXT, "Thank you for your purchase! Please find your GST pharmacy invoice attached.")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (targetWhatsApp) {
                    setPackage("com.whatsapp")
                }
            }
            try {
                context.startActivity(
                    if (targetWhatsApp) intent else Intent.createChooser(intent, "Share GST Invoice PDF")
                )
            } catch (_: ActivityNotFoundException) {
                // Fallback to generic chooser if WhatsApp is not installed
                val fallback = Intent(Intent.ACTION_SEND).apply {
                    type = "application/pdf"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(fallback, "Share GST Invoice PDF"))
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun openPdfPreview(context: Context, file: File): Result<Unit> {
        return try {
            val uri = getShareUri(context, file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Preview Invoice PDF"))
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun printPdf(context: Context, file: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes?,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback?,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback?.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(jobName)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback?.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor?,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback?
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination?.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback?.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback?.onWriteFailed(e.message)
                }
            }
        }
        printManager.print(jobName, adapter, PrintAttributes.Builder().build())
    }
}
