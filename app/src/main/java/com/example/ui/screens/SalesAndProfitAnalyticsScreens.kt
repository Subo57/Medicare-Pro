package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.*
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.Stage5UiState

/**
 * Module 2: Complete Sales Reports (20 report types).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesAnalyticsScreen(
    uiState: Stage5UiState,
    userRole: String,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onSelectReportType: (SalesReportType) -> Unit,
    onSearchChange: (String) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val allowedTypes = remember(userRole) {
        if (RolePermissions.canViewFullSalesReports(userRole)) SalesReportType.entries
        else listOf(
            SalesReportType.DAILY_SALES, SalesReportType.INVOICE_WISE,
            SalesReportType.CASH_SALES, SalesReportType.UPI_SALES,
            SalesReportType.CARD_SALES, SalesReportType.MEDICINE_WISE
        )
    }
    val res = uiState.salesReportResult

    fun toExportSpec(): ExportTableSpec? = res?.let { r ->
        ExportTableSpec(
            reportType = "SALES_${r.type.name}",
            title = r.type.title,
            dateRangeLabel = r.dateRange.label,
            columns = listOf("Item", "Detail", "Info", "Count", "Amount"),
            rows = r.rows.map { listOf(it.col1, it.col2, it.col3, it.count.toString(), GstEngine.formatPaise(it.amountPaise)) },
            summaryItems = listOf("Rows" to r.rows.size.toString(), "Total Count" to r.totalCount.toString(), "Total Amount" to GstEngine.formatPaise(r.totalAmountPaise)),
            totalsRow = listOf("TOTAL", "", "", r.totalCount.toString(), GstEngine.formatPaise(r.totalAmountPaise)),
            footnote = r.footnote
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sales Reports", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Stage5DateFilterRow(uiState.selectedPreset, onSelectPreset) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(allowedTypes) { t ->
                        FilterChip(
                            selected = uiState.selectedSalesReport == t,
                            onClick = { onSelectReportType(t) },
                            label = { Text(t.shortLabel, maxLines = 1) },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("sales_type_${t.name.lowercase()}")
                        )
                    }
                }
            }
            item {
                OutlinedTextField(
                    value = uiState.salesSearchQuery,
                    onValueChange = onSearchChange,
                    leadingIcon = { Icon(Icons.Rounded.Search, null) },
                    placeholder = { Text("Search invoice, medicine, customer...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sales_report_search")
                )
            }
            if (res != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard(res.type.shortLabel, GstEngine.formatPaise(res.totalAmountPaise), "${res.rows.size} rows", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        BiMetricCard("Count / Units", res.totalCount.toString(), "Tax ${GstEngine.formatPaise(res.totalTaxPaise)}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                    }
                }
                item {
                    Stage5ExportBar(
                        onPdf = { toExportSpec()?.let { onExport(it, "PDF") } },
                        onXlsx = { toExportSpec()?.let { onExport(it, "XLSX") } },
                        onCsv = { toExportSpec()?.let { onExport(it, "CSV") } }
                    )
                }
                if (res.footnote.isNotBlank()) {
                    item {
                        Text(res.footnote, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (res.rows.isEmpty()) {
                    item {
                        Card(Modifier.fillMaxWidth()) {
                            Text("No records matched this report filter.", modifier = Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                } else {
                    items(res.rows, key = { it.id }) { row ->
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(row.col1, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    val meta = listOf(row.col2, row.col3, row.col4).filter { it.isNotBlank() }.joinToString(" • ")
                                    if (meta.isNotBlank()) {
                                        Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        GstEngine.formatPaise(row.amountPaise),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    if (row.count > 0) {
                                        Text("Qty/Cnt: ${row.count}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Module 3: Accurate Profit & Loss Analytics Statement.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfitAndLossScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onSelectValuation: (ValuationMethod) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val pnl = uiState.bundle?.pnl

    fun toExportSpec(): ExportTableSpec? = pnl?.let { p ->
        ExportTableSpec(
            reportType = "PROFIT_AND_LOSS",
            title = "Profit & Loss Statement",
            dateRangeLabel = p.dateRange.label,
            columns = listOf("Line Item", "Amount"),
            rows = listOf(
                listOf("Gross Sales", GstEngine.formatPaise(p.grossSalesPaise)),
                listOf("Less: Discounts Given", GstEngine.formatPaise(p.totalDiscountsPaise)),
                listOf("Less: Sales Returns", GstEngine.formatPaise(p.salesReturnsPaise)),
                listOf("Net Sales Revenue", GstEngine.formatPaise(p.netSalesPaise)),
                listOf("Less: COGS (${p.valuationMethod.label})", GstEngine.formatPaise(p.cogsPaise)),
                listOf("Gross Profit", GstEngine.formatPaise(p.grossProfitPaise)),
                listOf("Staff Salaries (Payroll Paid)", GstEngine.formatPaise(p.salaryExpensesPaise)),
                listOf("Shop Rent", GstEngine.formatPaise(p.rentExpensesPaise)),
                listOf("Electricity", GstEngine.formatPaise(p.electricityExpensesPaise)),
                listOf("Transportation", GstEngine.formatPaise(p.transportExpensesPaise)),
                listOf("Other Operating Expenses", GstEngine.formatPaise(p.otherExpensesPaise)),
                listOf("Total Operating Expenses", GstEngine.formatPaise(p.totalOperatingExpensesPaise)),
                listOf("Estimated Operating Profit", GstEngine.formatPaise(p.estimatedOperatingProfitPaise))
            ),
            summaryItems = listOf(
                "Net Sales" to GstEngine.formatPaise(p.netSalesPaise),
                "Gross Margin" to Stage5Formatters.formatPercentPlain(p.grossMarginPct),
                "Op. Profit" to GstEngine.formatPaise(p.estimatedOperatingProfitPaise)
            ),
            footnote = p.methodologyDisclosure
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Profit & Loss Statement", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Stage5DateFilterRow(uiState.selectedPreset, onSelectPreset) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = uiState.valuationMethod == ValuationMethod.WEIGHTED_AVERAGE, onClick = { onSelectValuation(ValuationMethod.WEIGHTED_AVERAGE) }, label = { Text("Weighted Avg") }, modifier = Modifier.heightIn(min = 48.dp))
                    FilterChip(selected = uiState.valuationMethod == ValuationMethod.FIFO, onClick = { onSelectValuation(ValuationMethod.FIFO) }, label = { Text("FIFO Cost") }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            if (pnl != null) {
                item {
                    Stage5ExportBar(
                        onPdf = { toExportSpec()?.let { onExport(it, "PDF") } },
                        onXlsx = { toExportSpec()?.let { onExport(it, "XLSX") } },
                        onCsv = { toExportSpec()?.let { onExport(it, "CSV") } }
                    )
                }
                item {
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Revenue & Gross Profit", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            PnlLine("Gross Sales", pnl.grossSalesPaise)
                            PnlLine("Discounts (informational)", pnl.totalDiscountsPaise, subtle = true)
                            PnlLine("Less: Sales Returns", -pnl.salesReturnsPaise, color = sem.warning)
                            HorizontalDivider()
                            PnlLine("Net Sales", pnl.netSalesPaise, bold = true)
                            PnlLine("Less: Historical Batch COGS", -pnl.cogsPaise, color = sem.danger)
                            HorizontalDivider()
                            PnlLine("Gross Profit (${Stage5Formatters.formatPercentPlain(pnl.grossMarginPct)})", pnl.grossProfitPaise, bold = true, color = if (pnl.grossProfitPaise >= 0) sem.success else sem.danger)
                        }
                    }
                }
                item {
                    Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Operating Expenses", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            PnlLine("Staff Salaries (Payroll Paid)", pnl.salaryExpensesPaise)
                            PnlLine("Shop Rent", pnl.rentExpensesPaise)
                            PnlLine("Electricity", pnl.electricityExpensesPaise)
                            PnlLine("Transportation", pnl.transportExpensesPaise)
                            PnlLine("Other Approved Expenses", pnl.otherExpensesPaise)
                            HorizontalDivider()
                            PnlLine("Total Operating Expenses", pnl.totalOperatingExpensesPaise, bold = true, color = sem.warning)
                            HorizontalDivider()
                            PnlLine(
                                "Est. Operating Profit (${Stage5Formatters.formatPercentPlain(pnl.netMarginPct)})",
                                pnl.estimatedOperatingProfitPaise,
                                bold = true,
                                color = if (pnl.estimatedOperatingProfitPaise >= 0) sem.success else sem.danger
                            )
                        }
                    }
                }
                if (pnl.expenseBreakdown.isNotEmpty()) {
                    item {
                        DonutBreakdownChartCard(
                            title = "Operating Expense Share",
                            subtitle = "Deduplicated payroll + approved expenses",
                            slices = pnl.expenseBreakdown.map { ChartSlice(it.category, it.amountPaise, it.count, it.percentOfTotal) }
                        )
                    }
                }
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = sem.infoContainer
                    ) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("Accounting Methodology & Accuracy Disclosure", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = sem.onInfoContainer)
                            Text(pnl.methodologyDisclosure, style = MaterialTheme.typography.bodySmall, color = sem.onInfoContainer)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PnlLine(label: String, amountPaise: Long, bold: Boolean = false, subtle: Boolean = false, color: androidx.compose.ui.graphics.Color? = null) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = if (subtle) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
        Text(
            GstEngine.formatPaise(amountPaise),
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = JetBrainsMono,
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium
            ),
            color = color ?: if (subtle) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Module 5: Medicine-Wise Profit & Margin Analysis.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineProfitScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var filter by remember { mutableStateOf(MedicineProfitFilter.MOST_PROFITABLE) }
    val all = uiState.bundle?.medicineProfits.orEmpty()
    val filtered = remember(all, filter) {
        when (filter) {
            MedicineProfitFilter.ALL -> all
            MedicineProfitFilter.MOST_PROFITABLE -> all.sortedByDescending { it.grossProfitPaise }
            MedicineProfitFilter.HIGHEST_REVENUE -> all.sortedByDescending { it.salesRevenuePaise }
            MedicineProfitFilter.LOWEST_MARGIN -> all.filter { it.salesRevenuePaise > 0L }.sortedBy { it.marginPct }
            MedicineProfitFilter.FAST_MOVING -> all.filter { it.velocityTag == "FAST" }.sortedByDescending { it.netUnitsSold }
            MedicineProfitFilter.SLOW_MOVING -> all.filter { it.velocityTag == "SLOW" }
            MedicineProfitFilter.NON_MOVING -> all.filter { it.velocityTag == "NON_MOVING" }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Medicine Profitability", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Stage5DateFilterRow(uiState.selectedPreset, onSelectPreset) }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(MedicineProfitFilter.entries) { f ->
                        FilterChip(selected = filter == f, onClick = { filter = f }, label = { Text(f.label) }, modifier = Modifier.heightIn(min = 48.dp))
                    }
                }
            }
            item {
                val spec = ExportTableSpec(
                    reportType = "MEDICINE_PROFIT",
                    title = "Medicine Profitability (${filter.label})",
                    dateRangeLabel = uiState.bundle?.dateRange?.label ?: "",
                    columns = listOf("Medicine", "Net Sold", "Revenue", "COGS", "Profit", "Margin %", "Velocity"),
                    rows = filtered.map {
                        listOf(it.medicineName, it.netUnitsSold.toString(), GstEngine.formatPaise(it.salesRevenuePaise), GstEngine.formatPaise(it.cogsPaise), GstEngine.formatPaise(it.grossProfitPaise), Stage5Formatters.formatPercentPlain(it.marginPct), it.velocityTag)
                    }
                )
                Stage5ExportBar(
                    onPdf = { onExport(spec, "PDF") },
                    onXlsx = { onExport(spec, "XLSX") },
                    onCsv = { onExport(spec, "CSV") }
                )
            }
            items(filtered, key = { it.medicineId }) { row ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(row.medicineName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("${row.category} • Stock: ${row.currentStock} • Sold: ${row.netUnitsSold}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = when (row.velocityTag) {
                                    "FAST" -> sem.successContainer
                                    "NON_MOVING" -> sem.dangerContainer
                                    "SLOW" -> sem.warningContainer
                                    else -> MaterialTheme.colorScheme.surfaceContainerHighest
                                }
                            ) {
                                Text(row.velocityTag.replace('_', ' '), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Rev ${GstEngine.formatPaise(row.salesRevenuePaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                            Text("COGS ${GstEngine.formatPaise(row.cogsPaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                            Text(
                                "Profit ${GstEngine.formatPaise(row.grossProfitPaise)} (${Stage5Formatters.formatPercentPlain(row.marginPct)})",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                color = if (row.grossProfitPaise >= 0) sem.success else sem.danger
                            )
                        }
                        if (row.hasMissingCost) {
                            Text("Cost fallback/missing on one or more batches", style = MaterialTheme.typography.labelSmall, color = sem.warning)
                        }
                    }
                }
            }
        }
    }
}
