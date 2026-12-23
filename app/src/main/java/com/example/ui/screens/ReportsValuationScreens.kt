package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PharmacySettingsEntity
import com.example.domain.ExpiryClassifier
import com.example.domain.GstEngine
import com.example.domain.InventoryValuationEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.ValuationMethod
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.Stage3ReportGenerator
import com.example.viewmodel.Stage3UiState

enum class StockReportType(val title: String) {
    CURRENT_STOCK("Current Stock"),
    BATCH_WISE("Batch-Wise Stock"),
    LOW_STOCK("Low Stock"),
    OUT_OF_STOCK("Out of Stock"),
    EXPIRY("Expiry Report"),
    EXPIRED("Expired Stock"),
    VALUATION("Stock Valuation"),
    PURCHASES("Purchase Report"),
    SUPPLIER_PURCHASE("Supplier-Wise Purchase"),
    PURCHASE_RETURNS("Purchase Returns"),
    SUPPLIER_DUE("Supplier Outstanding"),
    ADJUSTMENTS("Stock Adjustments"),
    FAST_MOVING("Fast-Moving"),
    SLOW_MOVING("Slow-Moving"),
    NON_MOVING("Non-Moving"),
    REORDER("Reorder Report"),
    PRICE_COMPARE("Purchase Price Compare"),
    MOVEMENTS("Stock Movements")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockReportsScreen(
    medicines: List<MedicineWithBatches>,
    stage3: Stage3UiState,
    settings: PharmacySettingsEntity,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var selected by remember { mutableStateOf(StockReportType.CURRENT_STOCK) }
    var categoryFilter by remember { mutableStateOf("All") }

    val categories = remember(medicines) { listOf("All") + medicines.map { it.medicine.category }.distinct().sorted() }
    val filteredMeds = remember(medicines, categoryFilter) {
        if (categoryFilter == "All") medicines else medicines.filter { it.medicine.category == categoryFilter }
    }

    val (headers, rows) = remember(selected, filteredMeds, stage3) {
        buildReportData(selected, filteredMeds, stage3)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Inventory & Purchase Reports", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StockReportType.entries.forEach { rt ->
                    FilterChip(selected = selected == rt, onClick = { selected = rt }, label = { Text(rt.title, style = MaterialTheme.typography.labelSmall) })
                }
            }
            if (selected in setOf(StockReportType.CURRENT_STOCK, StockReportType.BATCH_WISE, StockReportType.LOW_STOCK, StockReportType.VALUATION)) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    categories.forEach { c ->
                        FilterChip(selected = categoryFilter == c, onClick = { categoryFilter = c }, label = { Text(c, style = MaterialTheme.typography.labelSmall) })
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        val file = Stage3ReportGenerator.generateTabularReportPdf(context, selected.title, headers, rows, settings)
                        Stage3ReportGenerator.shareFile(context, file, "application/pdf", "Share ${selected.title} PDF")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export PDF")
                }
                OutlinedButton(
                    onClick = {
                        val csv = Stage3ReportGenerator.generateCsvString(headers, rows)
                        Stage3ReportGenerator.shareText(context, csv, "${settings.pharmacyName} - ${selected.title}", "Export ${selected.title} CSV")
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Download, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("Export CSV")
                }
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("${selected.title} • ${rows.size} rows", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.secondary)
                }
                items(rows) { r ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(r.firstOrNull().orEmpty(), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            val details = headers.drop(1).zip(r.drop(1)).joinToString(" • ") { (h, v) -> "$h: $v" }
                            Text(details, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

private fun buildReportData(
    type: StockReportType,
    medicines: List<MedicineWithBatches>,
    stage3: Stage3UiState
): Pair<List<String>, List<List<String>>> {
    return when (type) {
        StockReportType.CURRENT_STOCK -> listOf("Medicine", "Category", "Sellable", "Min", "Cost Value") to
            medicines.map { listOf(it.medicine.name, it.medicine.category, "${it.sellableStock}", "${it.medicine.minStockLevel}", PharmacyFormatters.formatInr(it.stockValuePurchase)) }
        StockReportType.BATCH_WISE -> listOf("Medicine", "Batch", "Expiry", "Qty", "Status") to
            medicines.flatMap { m -> m.activeBatches.map { b -> listOf(m.medicine.name, b.batchNumber, PharmacyFormatters.formatDate(b.expiryDateMillis), "${b.availableStock}", ExpiryClassifier.deriveBatchStatus(b)) } }
        StockReportType.LOW_STOCK -> listOf("Medicine", "Current", "Min", "Max") to
            medicines.filter { it.sellableStock in 1..it.medicine.minStockLevel }.map { listOf(it.medicine.name, "${it.sellableStock}", "${it.medicine.minStockLevel}", "${it.medicine.preferredMaxStock}") }
        StockReportType.OUT_OF_STOCK -> listOf("Medicine", "Category", "Min", "Last Sold/Mo") to
            medicines.filter { it.sellableStock <= 0 }.map { listOf(it.medicine.name, it.medicine.category, "${it.medicine.minStockLevel}", "${it.medicine.unitsSoldMonth}") }
        StockReportType.EXPIRY -> listOf("Medicine", "Batch", "Expiry", "Tier", "Value") to
            medicines.flatMap { m -> m.activeBatches.filter { it.availableStock > 0 }.map { b -> listOf(m.medicine.name, b.batchNumber, PharmacyFormatters.formatDate(b.expiryDateMillis), ExpiryClassifier.classify(b.expiryDateMillis).shortLabel, PharmacyFormatters.formatInr(b.availableStock * b.purchasePrice)) } }
        StockReportType.EXPIRED -> listOf("Medicine", "Batch", "Expired On", "Qty", "Cost Loss") to
            medicines.flatMap { m -> m.activeBatches.filter { ExpiryClassifier.daysUntil(it.expiryDateMillis) < 0 && it.availableStock > 0 }.map { b -> listOf(m.medicine.name, b.batchNumber, PharmacyFormatters.formatDate(b.expiryDateMillis), "${b.availableStock}", PharmacyFormatters.formatInr(b.availableStock * b.purchasePrice)) } }
        StockReportType.VALUATION -> {
            val summary = InventoryValuationEngine.evaluate(medicines, stage3.valuationMethod)
            listOf("Medicine", "Units", "Cost Value", "MRP Value", "Margin") to
                summary.rows.map { listOf(it.medicineName, "${it.totalUnits}", GstEngine.formatPaise(it.costValuePaise), GstEngine.formatPaise(it.mrpValuePaise), GstEngine.formatPaise(it.potentialMarginPaise)) }
        }
        StockReportType.PURCHASES -> listOf("Entry #", "Supplier", "Date", "Total", "Due") to
            stage3.purchases.map { listOf(it.invoice.purchaseEntryNumber, it.invoice.supplierName, PharmacyFormatters.formatDate(it.invoice.purchaseDateMillis), GstEngine.formatPaise(it.invoice.grandTotalPaise), GstEngine.formatPaise(it.invoice.balanceDuePaise)) }
        StockReportType.SUPPLIER_PURCHASE -> listOf("Supplier", "Invoices", "Total Purchased", "Outstanding") to
            stage3.suppliers.map { s ->
                val pur = stage3.purchases.filter { it.invoice.supplierId == s.id }
                listOf(s.name, "${pur.size}", GstEngine.formatPaise(pur.sumOf { it.invoice.grandTotalPaise }), GstEngine.formatPaise(s.currentBalancePaise))
            }
        StockReportType.PURCHASE_RETURNS -> listOf("Debit Note", "Supplier", "Reason", "Units", "Value") to
            stage3.purchaseReturns.map { listOf(it.purchaseReturn.debitNoteNumber, it.purchaseReturn.supplierName, it.purchaseReturn.reason, "${it.purchaseReturn.totalReturnedUnits}", GstEngine.formatPaise(it.purchaseReturn.totalReturnPaise)) }
        StockReportType.SUPPLIER_DUE -> listOf("Supplier", "Mobile", "Terms", "Due Balance") to
            stage3.suppliers.filter { it.currentBalancePaise > 0 }.map { listOf(it.name, it.mobile, "${it.paymentTermsDays}d", GstEngine.formatPaise(it.currentBalancePaise)) }
        StockReportType.ADJUSTMENTS -> listOf("Medicine", "Batch", "Type", "Change", "By") to
            stage3.adjustments.map { listOf(it.medicineName, it.batchNumber, it.adjustmentType, "${it.previousQty}->${it.adjustedQty}", it.authorizedBy) }
        StockReportType.FAST_MOVING -> listOf("Medicine", "Sold/Mo", "Stock", "Category") to
            medicines.sortedByDescending { it.medicine.unitsSoldMonth }.take(15).map { listOf(it.medicine.name, "${it.medicine.unitsSoldMonth}", "${it.sellableStock}", it.medicine.category) }
        StockReportType.SLOW_MOVING -> listOf("Medicine", "Sold/Mo", "Stock", "Category") to
            medicines.filter { it.medicine.unitsSoldMonth in 1..30 }.sortedBy { it.medicine.unitsSoldMonth }.map { listOf(it.medicine.name, "${it.medicine.unitsSoldMonth}", "${it.sellableStock}", it.medicine.category) }
        StockReportType.NON_MOVING -> listOf("Medicine", "Stock", "Cost Tied", "Category") to
            medicines.filter { it.medicine.unitsSoldMonth == 0 && it.sellableStock > 0 }.map { listOf(it.medicine.name, "${it.sellableStock}", PharmacyFormatters.formatInr(it.stockValuePurchase), it.medicine.category) }
        StockReportType.REORDER -> listOf("Medicine", "Stock", "Min", "Suggested", "Supplier") to
            stage3.reorderSuggestions.map { listOf(it.medicineName, "${it.currentStock}", "${it.minStock}", "${it.suggestedQty}", it.suggestedSupplierName) }
        StockReportType.PRICE_COMPARE -> listOf("Medicine", "Batch", "Supplier", "Cost", "MRP") to
            medicines.flatMap { m -> m.activeBatches.map { b -> listOf(m.medicine.name, b.batchNumber, b.supplierName, PharmacyFormatters.formatInr(b.purchasePrice, true), PharmacyFormatters.formatInr(b.mrp, true)) } }
        StockReportType.MOVEMENTS -> listOf("Type", "Batch", "Change", "Ref", "By") to
            stage3.stockMovements.map { listOf(it.movementType, it.batchNumber, "${it.beforeQty}->${it.afterQty}", it.referenceNumber, it.performedBy) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryValuationScreen(
    medicines: List<MedicineWithBatches>,
    method: ValuationMethod,
    onMethodChange: (ValuationMethod) -> Unit,
    onBack: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val summary = remember(medicines, method) { InventoryValuationEngine.evaluate(medicines, method) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Inventory Valuation", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        LazyColumn(modifier = Modifier.fillMaxSize().padding(inner), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ValuationMethod.entries.forEach { vm ->
                        FilterChip(selected = method == vm, onClick = { onMethodChange(vm) }, label = { Text(vm.label) })
                    }
                }
            }
            item {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(method.label.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Inventory Cost", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                Text(GstEngine.formatPaise(summary.totalCostPaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                            }
                            Column {
                                Text("Retail MRP Value", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                Text(GstEngine.formatPaise(summary.totalMrpPaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text("Potential Margin: ${GstEngine.formatPaise(summary.totalMarginPaise)} • ${summary.totalUnits} units (${summary.totalFreeUnits} free)", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f))
                    }
                }
            }
            items(summary.rows, key = { it.medicineId }) { r ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(r.medicineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text(GstEngine.formatPaise(r.costValuePaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                        }
                        Text("${r.totalUnits} units (${r.freeUnits} free) • Avg Cost ${GstEngine.formatPaise(r.avgCostPaise)} • MRP ${GstEngine.formatPaise(r.mrpValuePaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Margin: ${GstEngine.formatPaise(r.potentialMarginPaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold), color = sem.success)
                    }
                }
            }
        }
    }
}
