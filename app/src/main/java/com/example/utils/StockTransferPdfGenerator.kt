package com.example.utils

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import com.example.data.local.OrganizationEntity
import com.example.data.local.StockTransferEntity
import com.example.data.local.StockTransferItemEntity
import com.example.domain.PharmacyFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Generates an A4 Stock Transfer Challan PDF document for inter-branch transfers.
 * Works 100% offline and saves into app cache `exports/` directory.
 */
object StockTransferPdfGenerator {

    suspend fun generatePdf(
        context: Context,
        org: OrganizationEntity?,
        transfer: StockTransferEntity,
        items: List<StockTransferItemEntity>
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val safeNo = transfer.transferNumber.replace(Regex("[^A-Za-z0-9_-]"), "_")
        val file = File(dir, "Transfer_${safeNo}.pdf")

        val doc = PdfDocument()
        val pageWidth = 595
        val pageHeight = 842
        val margin = 36f

        val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
        val page = doc.startPage(pageInfo)
        val c = page.canvas

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F766E")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#334155")
            textSize = 10f
        }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#64748B")
            textSize = 8.5f
        }
        val linePaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }
        val headerBg = Paint().apply {
            color = Color.parseColor("#F1F5F9")
        }

        var y = 48f
        c.drawText(org?.name ?: "MediCare Pro Pharmacy Group", margin, y, titlePaint)
        y += 16f
        c.drawText("INTER-BRANCH STOCK TRANSFER CHALLAN", margin, y, boldPaint)
        c.drawText("Status: ${transfer.status}", pageWidth - margin - 140f, y, boldPaint)
        y += 14f
        c.drawLine(margin, y, pageWidth - margin, y, linePaint)
        y += 18f

        c.drawText("Transfer No: ${transfer.transferNumber}", margin, y, boldPaint)
        c.drawText("Date: ${PharmacyFormatters.formatDateTime(transfer.createdAt)}", pageWidth - margin - 180f, y, bodyPaint)
        y += 16f
        c.drawText("From Branch: ${transfer.sourceBranchName} (${transfer.sourceBranchCode})", margin, y, bodyPaint)
        y += 14f
        c.drawText("To Branch: ${transfer.destinationBranchName} (${transfer.destinationBranchCode})", margin, y, bodyPaint)
        y += 14f
        c.drawText("Requested By: ${transfer.requestedBy.ifBlank { "-" }}  |  Approved By: ${transfer.approvedBy ?: "-"}", margin, y, smallPaint)
        y += 12f
        c.drawText("Dispatched By: ${transfer.dispatchedBy ?: "-"}  |  Received By: ${transfer.receivedBy ?: "-"}", margin, y, smallPaint)
        y += 18f

        // Table header
        c.drawRect(margin, y, pageWidth - margin, y + 22f, headerBg)
        val ty = y + 14f
        c.drawText("Medicine", margin + 6f, ty, boldPaint)
        c.drawText("Batch", margin + 210f, ty, boldPaint)
        c.drawText("Expiry", margin + 285f, ty, boldPaint)
        c.drawText("Req", margin + 355f, ty, boldPaint)
        c.drawText("Disp", margin + 395f, ty, boldPaint)
        c.drawText("Recv", margin + 435f, ty, boldPaint)
        c.drawText("Dmg/Miss", margin + 472f, ty, boldPaint)
        y += 28f

        for (item in items) {
            if (y > pageHeight - 90f) break
            c.drawText(item.medicineName.take(30), margin + 6f, y, bodyPaint)
            c.drawText(item.batchNumber.take(12), margin + 210f, y, bodyPaint)
            c.drawText(PharmacyFormatters.formatDate(item.expiryDateMillis), margin + 285f, y, bodyPaint)
            c.drawText(item.requestedQty.toString(), margin + 355f, y, bodyPaint)
            c.drawText(item.dispatchedQty.toString(), margin + 395f, y, bodyPaint)
            c.drawText(item.receivedQty.toString(), margin + 435f, y, bodyPaint)
            c.drawText(item.damagedOrMissingQty.toString(), margin + 475f, y, bodyPaint)
            y += 16f
            c.drawLine(margin, y - 4f, pageWidth - margin, y - 4f, linePaint)
        }

        y += 14f
        c.drawText("Total Items: ${transfer.totalItems}  |  Requested Qty: ${transfer.totalRequestedQty}  |  Dispatched: ${transfer.totalDispatchedQty}  |  Received: ${transfer.totalReceivedQty}", margin, y, boldPaint)
        y += 14f
        c.drawText("Estimated Value (Cost): ${com.example.domain.GstEngine.formatPaise(transfer.estimatedValuePaise)}", margin, y, bodyPaint)
        if (transfer.notes.isNotBlank()) {
            y += 16f
            c.drawText("Notes: ${transfer.notes}", margin, y, smallPaint)
        }

        // Signature footer
        val footY = pageHeight - 64f
        c.drawLine(margin, footY, margin + 140f, footY, linePaint)
        c.drawText("Dispatched By (Source)", margin, footY + 12f, smallPaint)
        c.drawLine(pageWidth - margin - 140f, footY, pageWidth - margin, footY, linePaint)
        c.drawText("Received By (Destination)", pageWidth - margin - 140f, footY + 12f, smallPaint)

        doc.finishPage(page)
        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        file
    }
}
