package com.example.utils

import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.local.PharmacySettingsEntity
import com.example.domain.ChartPoint
import com.example.domain.ExportTableSpec
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Offline Stage 5 Professional Export Engine.
 * Supports:
 * - Multi-page A4 PDF (portrait/landscape auto-fit) with header, GSTIN, KPIs, totals & page numbers
 * - Pure-Kotlin valid OOXML `.xlsx` workbook (zero heavy Apache POI dependency)
 * - RFC-4180 CSV with selectable columns & privacy-safe PII stripping
 * - High-DPI PNG chart exports
 * All generation runs on Dispatchers.IO and writes strictly into app cache (`reports/`).
 */
object Stage5ExportManager {

    private fun reportsDir(context: Context): File =
        File(context.cacheDir, "reports").apply { mkdirs() }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[^A-Za-z0-9_-]"), "_").take(48).ifBlank { "report" }

    private fun timestampSlug(): String =
        SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ENGLISH).format(Date())

    suspend fun exportCsv(
        context: Context,
        spec: ExportTableSpec,
        selectedColumnIndices: List<Int> = spec.columns.indices.toList(),
        privacySafe: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        val file = File(reportsDir(context), "${sanitizeFileName(spec.reportType)}_${timestampSlug()}.csv")
        val cols = selectedColumnIndices.filter { it in spec.columns.indices }
        val filteredCols = if (privacySafe) filterOutPiiColumns(cols, spec.columns) else cols

        val sb = StringBuilder()
        sb.append(csvRow(listOf(spec.title, spec.dateRangeLabel, "Generated: ${PharmacyFormatters.formatDateTime(System.currentTimeMillis())}"))).append("\r\n")
        if (spec.summaryItems.isNotEmpty()) {
            spec.summaryItems.forEach { (k, v) -> sb.append(csvRow(listOf(k, v))).append("\r\n") }
            sb.append("\r\n")
        }
        sb.append(csvRow(filteredCols.map { spec.columns[it] })).append("\r\n")
        spec.rows.forEach { row ->
            sb.append(csvRow(filteredCols.map { idx -> row.getOrElse(idx) { "" } })).append("\r\n")
        }
        spec.totalsRow?.let { tot ->
            sb.append(csvRow(filteredCols.map { idx -> tot.getOrElse(idx) { "" } })).append("\r\n")
        }
        if (spec.footnote.isNotBlank()) {
            sb.append("\r\n").append(csvRow(listOf("Note", spec.footnote))).append("\r\n")
        }
        file.writeText(sb.toString(), StandardCharsets.UTF_8)
        file
    }

    /**
     * Pure-Kotlin OOXML `.xlsx` generator creating a standards-compliant ZIP archive
     * readable in Microsoft Excel, Google Sheets, and LibreOffice Calc.
     */
    suspend fun exportXlsx(
        context: Context,
        spec: ExportTableSpec,
        selectedColumnIndices: List<Int> = spec.columns.indices.toList(),
        privacySafe: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        val file = File(reportsDir(context), "${sanitizeFileName(spec.reportType)}_${timestampSlug()}.xlsx")
        val cols = selectedColumnIndices.filter { it in spec.columns.indices }
        val filteredCols = if (privacySafe) filterOutPiiColumns(cols, spec.columns) else cols
        val headers = filteredCols.map { spec.columns[it] }
        val rows = spec.rows.map { r -> filteredCols.map { idx -> r.getOrElse(idx) { "" } } }
        val totals = spec.totalsRow?.let { t -> filteredCols.map { idx -> t.getOrElse(idx) { "" } } }

        writeXlsxFile(file, spec.title, spec.dateRangeLabel, spec.summaryItems, headers, rows, totals, spec.footnote)
        file
    }

    /** Exposed synchronously for Robolectric unit tests verifying pure OOXML generation. */
    fun writeXlsxFile(
        outputFile: File,
        title: String,
        dateRangeLabel: String,
        summaryItems: List<Pair<String, String>>,
        headers: List<String>,
        rows: List<List<String>>,
        totalsRow: List<String>?,
        footnote: String
    ) {
        val contentTypes = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
</Types>"""

        val rels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

        val workbook = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="${xmlEscape(title.take(28).ifBlank { "Report" }.replace(Regex("[\\\\/?*\\[\\]:]"), " "))}" sheetId="1" r:id="rId1"/>
  </sheets>
</workbook>"""

        val wbRels = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
</Relationships>"""

        // Styles: 0=default, 1=title bold, 2=header navy fill white bold, 3=totals bold gray fill
        val styles = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="3">
    <font><sz val="10"/><name val="Calibri"/></font>
    <font><b/><sz val="13"/><color rgb="FF0B2545"/><name val="Calibri"/></font>
    <font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
  </fonts>
  <fills count="4">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0B2545"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE2E8F0"/></patternFill></fill>
  </fills>
  <borders count="1"><border><left/><right/><top/><bottom/><diagonal/></border></borders>
  <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
  <cellXfs count="4">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>
    <xf numFmtId="0" fontId="2" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
    <xf numFmtId="0" fontId="1" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
  </cellXfs>
</styleSheet>"""

        val sheetXml = StringBuilder()
        sheetXml.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sheetXml.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        // Auto-width column definitions
        sheetXml.append("<cols>")
        headers.forEachIndexed { idx, h ->
            val maxLen = (rows.maxOfOrNull { it.getOrElse(idx) { "" }.length } ?: 10).coerceAtLeast(h.length)
            val width = (maxLen + 4).coerceIn(10, 42)
            sheetXml.append("""<col min="${idx + 1}" max="${idx + 1}" width="$width" customWidth="1"/>""")
        }
        sheetXml.append("</cols>")
        sheetXml.append("<sheetData>")

        var rowNum = 1
        fun addRow(cells: List<String>, styleId: Int = 0) {
            sheetXml.append("""<row r="$rowNum">""")
            cells.forEachIndexed { colIdx, raw ->
                val ref = "${excelColName(colIdx)}$rowNum"
                val cleanedNum = raw.replace("₹", "").replace(",", "").trim()
                val isNumeric = styleId != 2 && cleanedNum.matches(Regex("^-?\\d+(\\.\\d+)?$")) && raw.trim().length <= 16 && !raw.startsWith("0")
                if (isNumeric && !raw.contains("-")) {
                    sheetXml.append("""<c r="$ref" s="$styleId"><v>$cleanedNum</v></c>""")
                } else {
                    sheetXml.append("""<c r="$ref" s="$styleId" t="inlineStr"><is><t xml:space="preserve">${xmlEscape(raw)}</t></is></c>""")
                }
            }
            sheetXml.append("</row>")
            rowNum++
        }

        addRow(listOf(title), styleId = 1)
        addRow(listOf("Period: $dateRangeLabel", "Generated: ${PharmacyFormatters.formatDateTime(System.currentTimeMillis())}"))
        summaryItems.forEach { (k, v) -> addRow(listOf(k, v)) }
        rowNum++ // blank spacer row
        addRow(headers, styleId = 2)
        rows.forEach { r -> addRow(r, styleId = 0) }
        totalsRow?.let { t -> addRow(t, styleId = 3) }
        if (footnote.isNotBlank()) {
            rowNum++
            addRow(listOf("Note: $footnote"))
        }

        sheetXml.append("</sheetData></worksheet>")

        ZipOutputStream(FileOutputStream(outputFile)).use { zos ->
            fun put(name: String, content: String) {
                zos.putNextEntry(ZipEntry(name))
                zos.write(content.toByteArray(StandardCharsets.UTF_8))
                zos.closeEntry()
            }
            put("[Content_Types].xml", contentTypes)
            put("_rels/.rels", rels)
            put("xl/workbook.xml", workbook)
            put("xl/_rels/workbook.xml.rels", wbRels)
            put("xl/styles.xml", styles)
            put("xl/worksheets/sheet1.xml", sheetXml.toString())
        }
    }

    suspend fun exportPdf(
        context: Context,
        spec: ExportTableSpec,
        settings: PharmacySettingsEntity,
        selectedColumnIndices: List<Int> = spec.columns.indices.toList(),
        privacySafe: Boolean = false
    ): File = withContext(Dispatchers.IO) {
        val file = File(reportsDir(context), "${sanitizeFileName(spec.reportType)}_${timestampSlug()}.pdf")
        val cols = selectedColumnIndices.filter { it in spec.columns.indices }
        val filteredCols = if (privacySafe) filterOutPiiColumns(cols, spec.columns) else cols
        val headers = filteredCols.map { spec.columns[it] }
        val dataRows = spec.rows.map { r -> filteredCols.map { idx -> r.getOrElse(idx) { "" } } }
        val totals = spec.totalsRow?.let { t -> filteredCols.map { idx -> t.getOrElse(idx) { "" } } }

        val landscape = headers.size >= 6
        val pageWidth = if (landscape) 842 else 595
        val pageHeight = if (landscape) 595 else 842
        val margin = 24f
        val contentWidth = pageWidth - margin * 2f
        val colWidth = contentWidth / headers.size.coerceAtLeast(1).toFloat()

        val navy = Color.rgb(11, 37, 69)
        val teal = Color.rgb(15, 118, 110)
        val zebra = Color.rgb(241, 245, 249)
        val slate = Color.rgb(71, 85, 105)
        val border = Color.rgb(203, 213, 225)

        val rowsPerPageFirst = if (landscape) 18 else 28
        val rowsPerPageNext = if (landscape) 24 else 36
        val totalPages = if (dataRows.isEmpty()) 1 else {
            val remaining = (dataRows.size - rowsPerPageFirst).coerceAtLeast(0)
            1 + ((remaining + rowsPerPageNext - 1) / rowsPerPageNext)
        }

        val doc = PdfDocument()
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        var rowIndex = 0

        for (pageNum in 1..totalPages) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNum).create()
            val page = doc.startPage(pageInfo)
            val c: Canvas = page.canvas
            var y = 26f

            if (pageNum == 1) {
                // Header banner
                paint.color = navy
                c.drawRoundRect(RectF(margin, 16f, pageWidth - margin, 86f), 8f, 8f, paint)
                paint.color = Color.WHITE
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 14f
                c.drawText(settings.pharmacyName, margin + 12f, 38f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.textSize = 8f
                paint.color = Color.rgb(203, 213, 225)
                c.drawText("GSTIN: ${settings.gstin}  |  DL: ${settings.drugLicense20B}  |  Ph: ${settings.contactNumber}", margin + 12f, 52f, paint)
                c.drawText(settings.address.take(80), margin + 12f, 65f, paint)

                paint.textAlign = Paint.Align.RIGHT
                paint.color = Color.rgb(110, 231, 183)
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 11f
                c.drawText(spec.title.take(36), pageWidth - margin - 12f, 38f, paint)
                paint.typeface = Typeface.DEFAULT
                paint.color = Color.WHITE
                paint.textSize = 8f
                c.drawText(spec.dateRangeLabel.take(44), pageWidth - margin - 12f, 53f, paint)
                c.drawText("Generated: ${PharmacyFormatters.formatDateTime(System.currentTimeMillis())}", pageWidth - margin - 12f, 66f, paint)
                paint.textAlign = Paint.Align.LEFT
                y = 98f

                // Summary band
                if (spec.summaryItems.isNotEmpty()) {
                    val items = spec.summaryItems.take(4)
                    val cardW = (contentWidth - (items.size - 1) * 6f) / items.size
                    items.forEachIndexed { idx, (k, v) ->
                        val lx = margin + idx * (cardW + 6f)
                        paint.color = zebra
                        c.drawRoundRect(RectF(lx, y, lx + cardW, y + 34f), 6f, 6f, paint)
                        paint.color = slate
                        paint.typeface = Typeface.DEFAULT
                        paint.textSize = 7f
                        c.drawText(k.take(22), lx + 8f, y + 12f, paint)
                        paint.color = teal
                        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                        paint.textSize = 9.5f
                        c.drawText(v.take(20), lx + 8f, y + 26f, paint)
                    }
                    y += 44f
                }
            } else {
                paint.color = navy
                paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                paint.textSize = 10f
                c.drawText("${spec.title} (cont.)", margin, y + 10f, paint)
                y += 20f
            }

            // Table header row
            paint.color = navy
            c.drawRect(margin, y, pageWidth - margin, y + 19f, paint)
            paint.color = Color.WHITE
            paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            paint.textSize = 7.5f
            headers.forEachIndexed { idx, h ->
                c.drawText(truncateForWidth(h, colWidth - 8f, paint), margin + idx * colWidth + 4f, y + 12.5f, paint)
            }
            y += 19f

            val pageRowLimit = if (pageNum == 1) rowsPerPageFirst else rowsPerPageNext
            var drawn = 0
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 7.2f
            while (rowIndex < dataRows.size && drawn < pageRowLimit) {
                val r = dataRows[rowIndex]
                if (drawn % 2 == 1) {
                    paint.color = zebra
                    c.drawRect(margin, y, pageWidth - margin, y + 16f, paint)
                }
                paint.color = Color.rgb(30, 41, 59)
                r.forEachIndexed { idx, cell ->
                    c.drawText(truncateForWidth(cell, colWidth - 8f, paint), margin + idx * colWidth + 4f, y + 11f, paint)
                }
                paint.color = border
                paint.strokeWidth = 0.5f
                c.drawLine(margin, y + 16f, pageWidth - margin, y + 16f, paint)
                y += 16f
                rowIndex++
                drawn++
            }

            if (dataRows.isEmpty()) {
                paint.color = slate
                paint.textSize = 9f
                c.drawText("No transactions recorded for this date range.", margin + 10f, y + 22f, paint)
                y += 32f
            }

            if (pageNum == totalPages) {
                totals?.let { tot ->
                    paint.color = Color.rgb(226, 232, 240)
                    c.drawRect(margin, y, pageWidth - margin, y + 18f, paint)
                    paint.color = navy
                    paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                    paint.textSize = 7.8f
                    tot.forEachIndexed { idx, cell ->
                        c.drawText(truncateForWidth(cell, colWidth - 8f, paint), margin + idx * colWidth + 4f, y + 12f, paint)
                    }
                    y += 24f
                }
                if (spec.footnote.isNotBlank()) {
                    paint.color = slate
                    paint.typeface = Typeface.DEFAULT
                    paint.textSize = 6.8f
                    wrapLines(spec.footnote, contentWidth, paint).take(3).forEach { line ->
                        c.drawText(line, margin, y + 8f, paint)
                        y += 9.5f
                    }
                }
            }

            // Footer page number
            paint.color = slate
            paint.typeface = Typeface.DEFAULT
            paint.textSize = 7.5f
            paint.textAlign = Paint.Align.CENTER
            c.drawText("MediCare Pro • Page $pageNum of $totalPages", pageWidth / 2f, pageHeight - 12f, paint)
            paint.textAlign = Paint.Align.LEFT

            doc.finishPage(page)
        }

        FileOutputStream(file).use { doc.writeTo(it) }
        doc.close()
        file
    }

    /**
     * Exports a high-resolution PNG image of any trend chart series for sharing/archiving.
     */
    suspend fun exportChartPng(
        context: Context,
        chartTitle: String,
        subtitle: String,
        points: List<ChartPoint>,
        primaryLabel: String,
        secondaryLabel: String? = null
    ): File = withContext(Dispatchers.IO) {
        val width = 1080
        val height = 620
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bitmap)
        c.drawColor(Color.WHITE)

        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val navy = Color.rgb(11, 37, 69)
        val teal = Color.rgb(15, 118, 110)
        val coral = Color.rgb(220, 38, 38)
        val grid = Color.rgb(226, 232, 240)
        val slate = Color.rgb(100, 116, 139)

        paint.color = navy
        paint.typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        paint.textSize = 30f
        c.drawText(chartTitle, 48f, 64f, paint)
        paint.color = slate
        paint.typeface = Typeface.DEFAULT
        paint.textSize = 18f
        c.drawText(subtitle, 48f, 94f, paint)

        val left = 110f
        val top = 140f
        val right = width - 48f
        val bottom = height - 96f
        val chartW = right - left
        val chartH = bottom - top

        val maxVal = points.maxOfOrNull { maxOf(it.valuePaise, if (secondaryLabel != null) it.secondaryValuePaise else 0L) }
            ?.coerceAtLeast(100L) ?: 100L

        for (i in 0..4) {
            val gy = bottom - (chartH * i / 4f)
            paint.color = grid
            paint.strokeWidth = 1.5f
            c.drawLine(left, gy, right, gy, paint)
            paint.color = slate
            paint.textSize = 16f
            paint.textAlign = Paint.Align.RIGHT
            c.drawText(GstEngine.formatPaise((maxVal * i) / 4L), left - 12f, gy + 5f, paint)
        }
        paint.textAlign = Paint.Align.LEFT

        if (points.isNotEmpty()) {
            val stepX = if (points.size > 1) chartW / (points.size - 1) else 0f
            paint.color = teal
            paint.strokeWidth = 5f
            points.forEachIndexed { idx, p ->
                val x = if (points.size > 1) left + idx * stepX else left + chartW / 2f
                val y = bottom - (p.valuePaise.coerceAtLeast(0L).toFloat() / maxVal.toFloat()) * chartH
                if (idx > 0) {
                    val prevP = points[idx - 1]
                    val px = left + (idx - 1) * stepX
                    val py = bottom - (prevP.valuePaise.coerceAtLeast(0L).toFloat() / maxVal.toFloat()) * chartH
                    c.drawLine(px, py, x, y, paint)
                }
                c.drawCircle(x, y, 6f, paint)
                if (points.size <= 10 || idx % ((points.size / 6).coerceAtLeast(1)) == 0) {
                    paint.color = slate
                    paint.textSize = 14f
                    paint.textAlign = Paint.Align.CENTER
                    c.drawText(p.label, x, bottom + 28f, paint)
                    paint.textAlign = Paint.Align.LEFT
                    paint.color = teal
                }
            }
            if (secondaryLabel != null) {
                paint.color = coral
                paint.strokeWidth = 4f
                points.forEachIndexed { idx, p ->
                    val x = if (points.size > 1) left + idx * stepX else left + chartW / 2f
                    val y = bottom - (p.secondaryValuePaise.coerceAtLeast(0L).toFloat() / maxVal.toFloat()) * chartH
                    if (idx > 0) {
                        val prevP = points[idx - 1]
                        val px = left + (idx - 1) * stepX
                        val py = bottom - (prevP.secondaryValuePaise.coerceAtLeast(0L).toFloat() / maxVal.toFloat()) * chartH
                        c.drawLine(px, py, x, y, paint)
                    }
                }
            }
        }

        // Legend
        paint.color = teal
        c.drawCircle(left, height - 34f, 8f, paint)
        paint.color = navy
        paint.textSize = 18f
        c.drawText(primaryLabel, left + 16f, height - 28f, paint)
        if (secondaryLabel != null) {
            paint.color = coral
            c.drawCircle(left + 240f, height - 34f, 8f, paint)
            paint.color = navy
            c.drawText(secondaryLabel, left + 256f, height - 28f, paint)
        }

        val file = File(reportsDir(context), "${sanitizeFileName(chartTitle)}_${timestampSlug()}.png")
        FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
        bitmap.recycle()
        file
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, "Share $title"))
        }
    }

    fun previewFile(context: Context, file: File, mimeType: String): Boolean {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            shareFile(context, file, mimeType, file.name)
            false
        }
    }

    fun printPdf(context: Context, file: File, jobName: String) {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
        val adapter = object : PrintDocumentAdapter() {
            override fun onLayout(
                oldAttributes: PrintAttributes?,
                newAttributes: PrintAttributes,
                cancellationSignal: CancellationSignal?,
                callback: LayoutResultCallback,
                extras: Bundle?
            ) {
                if (cancellationSignal?.isCanceled == true) {
                    callback.onLayoutCancelled()
                    return
                }
                val info = PrintDocumentInfo.Builder(file.name)
                    .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                    .build()
                callback.onLayoutFinished(info, true)
            }

            override fun onWrite(
                pages: Array<out PageRange>?,
                destination: ParcelFileDescriptor,
                cancellationSignal: CancellationSignal?,
                callback: WriteResultCallback
            ) {
                try {
                    FileInputStream(file).use { input ->
                        FileOutputStream(destination.fileDescriptor).use { output ->
                            input.copyTo(output)
                        }
                    }
                    callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
                } catch (e: Exception) {
                    callback.onWriteFailed(e.message)
                }
            }
        }
        runCatching { printManager.print(jobName, adapter, null) }
    }

    fun mimeTypeFor(format: String): String = when (format.uppercase()) {
        "PDF" -> "application/pdf"
        "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        "CSV" -> "text/csv"
        "PNG" -> "image/png"
        else -> "*/*"
    }

    data class SavedExportLocation(
        val displayPath: String,
        val uriString: String,
        val usedFallback: Boolean = false
    )

    private const val PREFS_EXPORT = "medicare_pro_export_prefs"
    private const val KEY_TREE_URI = "export_tree_uri"
    private const val KEY_DISPLAY_PATH = "export_display_path"
    const val DEFAULT_DOWNLOAD_FOLDER = "Downloads/MediCarePro"

    fun getSavedFolderUri(context: Context): Uri? {
        val raw = context.getSharedPreferences(PREFS_EXPORT, Context.MODE_PRIVATE)
            .getString(KEY_TREE_URI, null)
            ?.takeIf { it.isNotBlank() }
        return raw?.let { runCatching { Uri.parse(it) }.getOrNull() }
    }

    fun getDisplayFolderPath(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS_EXPORT, Context.MODE_PRIVATE)
        return prefs.getString(KEY_DISPLAY_PATH, null)?.takeIf { it.isNotBlank() }
            ?: DEFAULT_DOWNLOAD_FOLDER
    }

    fun hasCustomFolder(context: Context): Boolean = getSavedFolderUri(context) != null

    fun saveCustomFolderUri(context: Context, treeUri: Uri): String {
        runCatching {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(treeUri, flags)
        }
        val display = formatTreeUriDisplayPath(treeUri)
        context.getSharedPreferences(PREFS_EXPORT, Context.MODE_PRIVATE).edit()
            .putString(KEY_TREE_URI, treeUri.toString())
            .putString(KEY_DISPLAY_PATH, display)
            .apply()
        return display
    }

    fun clearCustomFolder(context: Context) {
        context.getSharedPreferences(PREFS_EXPORT, Context.MODE_PRIVATE).edit()
            .remove(KEY_TREE_URI)
            .remove(KEY_DISPLAY_PATH)
            .apply()
    }

    /**
     * Converts a SAF document tree URI into a readable folder path for display.
     */
    fun formatTreeUriDisplayPath(treeUri: Uri): String {
        val decoded = Uri.decode(treeUri.lastPathSegment ?: treeUri.toString())
        return when {
            decoded.startsWith("primary:") -> {
                val rel = decoded.removePrefix("primary:").trim('/')
                if (rel.isEmpty()) "Internal Storage" else "Internal Storage/$rel"
            }
            decoded.contains(":") -> {
                val parts = decoded.split(":", limit = 2)
                val rel = parts.getOrNull(1)?.trim('/').orEmpty()
                if (rel.isEmpty()) "Selected Storage (${parts[0]})" else "${parts[0]}/$rel"
            }
            else -> decoded.ifBlank { DEFAULT_DOWNLOAD_FOLDER }
        }
    }

    /**
     * Copies a generated cache report file into the user's selected SAF download folder
     * (zero broad storage permissions) or defaults to public Downloads/MediCarePro via MediaStore.
     */
    suspend fun saveToUserFolder(
        context: Context,
        sourceFile: File,
        mimeType: String
    ): SavedExportLocation = withContext(Dispatchers.IO) {
        val treeUri = getSavedFolderUri(context)
        if (treeUri != null) {
            val saved = runCatching {
                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                val createdUri = DocumentsContract.createDocument(
                    context.contentResolver,
                    parentUri,
                    mimeType,
                    sourceFile.name
                ) ?: error("Could not create file in selected folder")
                context.contentResolver.openOutputStream(createdUri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Could not open output stream")
                val folderLabel = getDisplayFolderPath(context)
                SavedExportLocation(
                    displayPath = "$folderLabel/${sourceFile.name}",
                    uriString = createdUri.toString(),
                    usedFallback = false
                )
            }.getOrNull()
            if (saved != null) return@withContext saved
        }

        // Default zero-permission save to public Downloads/MediCarePro on Android 10+
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val msSaved = runCatching {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, sourceFile.name)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/MediCarePro")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val itemUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: error("MediaStore insert returned null")
                resolver.openOutputStream(itemUri)?.use { out ->
                    sourceFile.inputStream().use { input -> input.copyTo(out) }
                } ?: error("Could not write to Downloads")
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
                SavedExportLocation(
                    displayPath = "$DEFAULT_DOWNLOAD_FOLDER/${sourceFile.name}",
                    uriString = itemUri.toString(),
                    usedFallback = treeUri != null
                )
            }.getOrNull()
            if (msSaved != null) return@withContext msSaved
        }

        // Fallback to app-specific Downloads folder (API 24–28 or JVM tests)
        val baseDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
        val targetDir = File(baseDir, "MediCarePro").apply { mkdirs() }
        val targetFile = File(targetDir, sourceFile.name)
        sourceFile.copyTo(targetFile, overwrite = true)
        SavedExportLocation(
            displayPath = "$DEFAULT_DOWNLOAD_FOLDER/${sourceFile.name}",
            uriString = targetFile.absolutePath,
            usedFallback = treeUri != null
        )
    }

    private fun filterOutPiiColumns(indices: List<Int>, columns: List<String>): List<Int> {
        val piiKeywords = listOf("mobile", "phone", "address", "email", "contact")
        val kept = indices.filter { idx ->
            val name = columns.getOrElse(idx) { "" }.lowercase()
            piiKeywords.none { kw -> name.contains(kw) }
        }
        return kept.ifEmpty { indices }
    }

    private fun csvRow(values: List<String>): String = values.joinToString(",") { v ->
        if (v.contains(",") || v.contains("\"") || v.contains("\n") || v.contains("\r")) {
            "\"${v.replace("\"", "\"\"")}\""
        } else {
            v
        }
    }

    private fun xmlEscape(raw: String): String = raw
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")

    private fun excelColName(index: Int): String {
        var i = index
        val sb = StringBuilder()
        while (i >= 0) {
            sb.append(('A'.code + (i % 26)).toChar())
            i = (i / 26) - 1
        }
        return sb.reverse().toString()
    }

    private fun truncateForWidth(text: String, maxWidth: Float, paint: Paint): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end) + "…"
    }

    private fun wrapLines(text: String, maxWidth: Float, paint: Paint): List<String> {
        val words = text.split(" ")
        val lines = mutableListOf<String>()
        var current = ""
        for (w in words) {
            val candidate = if (current.isEmpty()) w else "$current $w"
            if (paint.measureText(candidate) <= maxWidth) {
                current = candidate
            } else {
                if (current.isNotEmpty()) lines.add(current)
                current = w
            }
        }
        if (current.isNotEmpty()) lines.add(current)
        return lines
    }
}
