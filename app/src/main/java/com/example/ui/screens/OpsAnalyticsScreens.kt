package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.*
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.Stage5UiState

/**
 * Module 4: Purchase Analytics Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseAnalyticsScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val pa = uiState.bundle?.purchaseAnalytics

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchase Analytics", fontWeight = FontWeight.Bold) },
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
            if (pa != null) {
                item {
                    val spec = ExportTableSpec(
                        reportType = "PURCHASE_ANALYTICS",
                        title = "Purchase Analytics (Suppliers)",
                        dateRangeLabel = pa.dateRange.label,
                        columns = listOf("Supplier", "Info", "Units", "Total", "Due"),
                        rows = pa.supplierBreakdown.map { listOf(it.title, it.subtitle, it.quantity.toString(), GstEngine.formatPaise(it.primaryAmountPaise), GstEngine.formatPaise(it.secondaryAmountPaise)) },
                        summaryItems = listOf("Net Purchases" to GstEngine.formatPaise(pa.netPurchasesPaise), "Outstanding" to GstEngine.formatPaise(pa.totalOutstandingPaise))
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Gross Purchases", GstEngine.formatPaise(pa.totalPurchasesPaise), "${pa.totalInvoices} invoices", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            BiMetricCard("Returns", GstEngine.formatPaise(pa.totalReturnsPaise), "Net ${GstEngine.formatPaise(pa.netPurchasesPaise)}", sem.warning, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("GST / Discounts", GstEngine.formatPaise(pa.totalTaxPaise), "Disc ${GstEngine.formatPaise(pa.totalDiscountsPaise)}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                            BiMetricCard("PO Fulfilled", "${pa.poFulfilledCount} / ${pa.poTotalCount}", "${pa.poPendingCount} pending", sem.purple, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    TrendLineChartCard(
                        title = "Purchase Trend",
                        subtitle = "Invoice value over period",
                        points = pa.dailyTrend,
                        primaryLabel = "Purchases",
                        primaryColor = MaterialTheme.colorScheme.primary
                    )
                }
                item {
                    HorizontalRankBarChartCard("Supplier-Wise Purchases", pa.supplierBreakdown.map { Triple(it.title, it.subtitle, it.primaryAmountPaise) }, MaterialTheme.colorScheme.primary)
                }
                item {
                    HorizontalRankBarChartCard("Medicine-Wise Purchases", pa.medicineBreakdown.take(8).map { Triple(it.title, it.subtitle, it.primaryAmountPaise) }, MaterialTheme.colorScheme.secondary)
                }
                if (pa.priceHistory.isNotEmpty()) {
                    item { SectionHeader(title = "Purchase Price History", subtitle = "Min / Avg / Max unit cost per medicine") }
                    items(pa.priceHistory.take(15), key = { it.medicineId }) { ph ->
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(ph.medicineName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        Stage5Formatters.formatPercent(ph.changePctFromPrev),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                        color = if ((ph.changePctFromPrev ?: 0.0) > 0) sem.danger else sem.success
                                    )
                                }
                                Text(
                                    "Min ${GstEngine.formatPaise(ph.minPricePaise)} • Avg ${GstEngine.formatPaise(ph.avgPricePaise)} • Max ${GstEngine.formatPaise(ph.maxPricePaise)} • Latest ${GstEngine.formatPaise(ph.latestPricePaise)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Module 6: Inventory Performance Analytics Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryAnalyticsScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectValuation: (ValuationMethod) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val ip = uiState.bundle?.inventoryPerf

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Inventory Performance", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            )
        }
    ) { pad ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(pad),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = uiState.valuationMethod == ValuationMethod.WEIGHTED_AVERAGE, onClick = { onSelectValuation(ValuationMethod.WEIGHTED_AVERAGE) }, label = { Text("Weighted Avg") }, modifier = Modifier.heightIn(min = 48.dp))
                    FilterChip(selected = uiState.valuationMethod == ValuationMethod.FIFO, onClick = { onSelectValuation(ValuationMethod.FIFO) }, label = { Text("FIFO Cost") }, modifier = Modifier.heightIn(min = 48.dp))
                }
            }
            if (ip != null) {
                item {
                    val spec = ExportTableSpec(
                        reportType = "INVENTORY_PERFORMANCE",
                        title = "Inventory Valuation & Ageing",
                        dateRangeLabel = "Current Snapshot (${ip.valuationMethod.label})",
                        columns = listOf("Medicine", "Category", "Units", "Cost Value", "MRP Value"),
                        rows = ip.valuationSummary.rows.map { listOf(it.medicineName, it.category, it.totalUnits.toString(), GstEngine.formatPaise(it.costValuePaise), GstEngine.formatPaise(it.mrpValuePaise)) },
                        footnote = ip.formulaDisclosure
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Turnover Ratio", Stage5Formatters.formatDouble(ip.turnoverRatio, 2) + "x", "COGS / Inventory", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                            BiMetricCard("Avg Holding Days", Stage5Formatters.formatDouble(ip.avgHoldingDays, 1) + " d", "Est. cycle", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Sell-Through", Stage5Formatters.formatPercentPlain(ip.sellThroughRatePct), "Period velocity", sem.success, Modifier.weight(1f))
                            BiMetricCard("Days Remaining", Stage5Formatters.formatDouble(ip.daysOfStockRemaining, 0) + " d", "${ip.availableUnits} units", sem.warning, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Expired Val.", GstEngine.formatPaise(ip.expiredValuePaise), "${ip.expiredBatches.size} batches", sem.danger, Modifier.weight(1f))
                            BiMetricCard("Near-Expiry Val.", GstEngine.formatPaise(ip.nearExpiryValuePaise), "${ip.nearExpiryBatches.size} batches", sem.warning, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    val totalAgeVal = ip.ageingBuckets.sumOf { it.valuePaise }.coerceAtLeast(1L)
                    DonutBreakdownChartCard(
                        title = "Inventory Ageing (by Mfg Date)",
                        subtitle = "Batch cost distribution across age buckets",
                        slices = ip.ageingBuckets.filter { it.valuePaise > 0L }.map {
                            ChartSlice(it.label, it.valuePaise, it.batchCount, Stage5Formatters.safeDividePct(it.valuePaise, totalAgeVal))
                        }
                    )
                }
                if (ip.deadStockMedicines.isNotEmpty()) {
                    item { SectionHeader(title = "Dead / Non-Moving Stock (${ip.deadStockMedicines.size})", subtitle = "Zero recent sales") }
                    items(ip.deadStockMedicines.take(10), key = { it.id }) { row ->
                        Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                            Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(row.col1, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text("${row.col2} • ${row.col3}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(GstEngine.formatPaise(row.amountPaise), style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.danger)
                            }
                        }
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = sem.infoContainer) {
                        Text(ip.formulaDisclosure, Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall, color = sem.onInfoContainer)
                    }
                }
            }
        }
    }
}

/**
 * Module 7: Customer Analytics & Segmentation Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerAnalyticsScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onTogglePrivacySafe: (Boolean) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val ca = uiState.bundle?.customerAnalytics
    var seg by remember { mutableStateOf(CustomerSegment.ALL) }
    val filtered = remember(ca, seg) {
        val list = ca?.rows.orEmpty()
        if (seg == CustomerSegment.ALL) list else list.filter { it.segment == seg }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Customer Analytics", fontWeight = FontWeight.Bold) },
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
            if (ca != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Customers", ca.totalCustomers.toString(), "${ca.activeCustomers} active • ${ca.newCustomersInPeriod} new", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        BiMetricCard("Credit / Overdue", "${ca.creditCustomersCount} / ${ca.overdueCustomersCount}", GstEngine.formatPaise(ca.totalOutstandingPaise), sem.danger, Modifier.weight(1f))
                    }
                }
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(CustomerSegment.entries) { s ->
                            FilterChip(selected = seg == s, onClick = { seg = s }, label = { Text(s.label) }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                item {
                    val spec = ExportTableSpec(
                        reportType = "CUSTOMER_ANALYTICS",
                        title = "Customer Analytics (${seg.label})",
                        dateRangeLabel = uiState.bundle.dateRange.label,
                        columns = listOf("Customer", "Mobile", "Segment", "Bills", "Sales", "Profit", "Due"),
                        rows = filtered.map {
                            listOf(it.name, it.mobile, it.segment.label, it.invoiceCount.toString(), GstEngine.formatPaise(it.totalSalesPaise), GstEngine.formatPaise(it.totalProfitContributionPaise), GstEngine.formatPaise(it.outstandingPaise))
                        }
                    )
                    Stage5ExportBar(
                        onPdf = { onExport(spec, "PDF") },
                        onXlsx = { onExport(spec, "XLSX") },
                        onCsv = { onExport(spec, "CSV") },
                        privacySafe = uiState.privacySafeExports,
                        onTogglePrivacySafe = onTogglePrivacySafe
                    )
                }
                items(filtered, key = { it.customerId }) { row ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(row.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(row.segment.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            Text(
                                "${row.invoiceCount} bills • Sales ${GstEngine.formatPaise(row.totalSalesPaise)} • Profit ${GstEngine.formatPaise(row.totalProfitContributionPaise)}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (row.outstandingPaise > 0L) {
                                Text("Due: ${GstEngine.formatPaise(row.outstandingPaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.danger)
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Module 8: Supplier Analytics Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierAnalyticsScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val sa = uiState.bundle?.supplierAnalytics

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Supplier Analytics", fontWeight = FontWeight.Bold) },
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
            if (sa != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Suppliers", sa.totalSuppliers.toString(), "${sa.activeSuppliersInPeriod} active", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        BiMetricCard("Total Payable", GstEngine.formatPaise(sa.totalPayablePaise), "Outstanding dues", sem.warning, Modifier.weight(1f))
                    }
                }
                item {
                    val spec = ExportTableSpec(
                        reportType = "SUPPLIER_ANALYTICS",
                        title = "Supplier Performance Analytics",
                        dateRangeLabel = uiState.bundle.dateRange.label,
                        columns = listOf("Supplier", "GSTIN", "Invoices", "Purchases", "Returns", "Payable", "PO Status"),
                        rows = sa.rows.map {
                            listOf(it.name, it.gstin, it.invoiceCount.toString(), GstEngine.formatPaise(it.totalPurchasePaise), GstEngine.formatPaise(it.totalReturnsPaise), GstEngine.formatPaise(it.pendingPayablePaise), it.deliveryNote)
                        },
                        footnote = sa.dataCompletenessNote
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                items(sa.rows, key = { it.supplierId }) { row ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(row.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                                Text(GstEngine.formatPaise(row.totalPurchasePaise), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.primary)
                            }
                            Text("${row.invoiceCount} bills • Returns ${Stage5Formatters.formatPercentPlain(row.returnRatePct)} • ${row.deliveryNote}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            if (row.pendingPayablePaise > 0L) {
                                Text("Payable: ${GstEngine.formatPaise(row.pendingPayablePaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = sem.warning)
                            }
                        }
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = sem.infoContainer) {
                        Text(sa.dataCompletenessNote, Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall, color = sem.onInfoContainer)
                    }
                }
            }
        }
    }
}
