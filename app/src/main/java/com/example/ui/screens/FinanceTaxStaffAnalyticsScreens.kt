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
import java.math.BigDecimal

/**
 * Module 9: Expense Analytics Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseAnalyticsScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val ea = uiState.bundle?.expenseAnalytics

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expense Analytics", fontWeight = FontWeight.Bold) },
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
            if (ea != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Combined Outflow", GstEngine.formatPaise(ea.combinedOutflowPaise), "Payroll + approved", sem.danger, Modifier.weight(1f))
                            BiMetricCard("Daily Average", GstEngine.formatPaise(ea.dailyAveragePaise), "MoM ${Stage5Formatters.formatPercent(ea.momGrowthPct)}", sem.warning, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Exp vs Sales", Stage5Formatters.formatPercentPlain(ea.expenseVsSalesRatioPct), "Share of net sales", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                            BiMetricCard("Draft Pending", "${ea.pendingDraftCount}", GstEngine.formatPaise(ea.pendingDraftPaise), MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    val spec = ExportTableSpec(
                        reportType = "EXPENSE_ANALYTICS",
                        title = "Expense Category Breakdown",
                        dateRangeLabel = ea.dateRange.label,
                        columns = listOf("Category", "Entries", "Amount", "% Share"),
                        rows = ea.categoryBreakdown.map { listOf(it.category, it.count.toString(), GstEngine.formatPaise(it.amountPaise), Stage5Formatters.formatPercentPlain(it.percentOfTotal)) },
                        totalsRow = listOf("TOTAL", "", GstEngine.formatPaise(ea.combinedOutflowPaise), "100.0%")
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                item {
                    DonutBreakdownChartCard(
                        title = "Expense Category Share",
                        subtitle = "Payroll paid + approved non-salary expenses",
                        slices = ea.categoryBreakdown.map { ChartSlice(it.category, it.amountPaise, it.count, it.percentOfTotal) }
                    )
                }
                item {
                    TrendLineChartCard(
                        title = "Daily Expense Trend",
                        subtitle = "Operating expenses vs salary payouts",
                        points = ea.dailyTrend,
                        primaryLabel = "Expenses",
                        primaryColor = sem.warning,
                        secondaryLabel = "Payroll",
                        secondaryColor = sem.purple
                    )
                }
            }
        }
    }
}

/**
 * Module 10: Employee Performance Analytics Screen (Owner / Accountant only).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeAnalyticsScreen(
    uiState: Stage5UiState,
    userRole: String,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val emp = uiState.bundle?.employeeAnalytics
    val showSalary = RolePermissions.canViewSalaryDetails(userRole)

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Employee Performance", fontWeight = FontWeight.Bold) },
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
            if (emp != null) {
                item {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Active Staff", emp.activeEmployeesCount.toString(), "${emp.rows.size} total", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        if (showSalary) {
                            BiMetricCard("Payroll Paid", GstEngine.formatPaise(emp.totalSalaryPaidPaise), "Due ${GstEngine.formatPaise(emp.totalSalaryPendingPaise)}", sem.success, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    val cols = if (showSalary) listOf("Employee", "Role", "Present", "Absent", "Bills", "Sales", "Sal. Paid")
                    else listOf("Employee", "Role", "Present", "Absent", "Bills", "Sales")
                    val spec = ExportTableSpec(
                        reportType = "EMPLOYEE_ANALYTICS",
                        title = "Employee Performance Analytics",
                        dateRangeLabel = emp.dateRange.label,
                        columns = cols,
                        rows = emp.rows.map {
                            if (showSalary) listOf(it.fullName, it.designation, it.presentDays.toString(), it.absentDays.toString(), it.associatedBillsCount.toString(), GstEngine.formatPaise(it.associatedSalesPaise), GstEngine.formatPaise(it.salaryPaidPaise))
                            else listOf(it.fullName, it.designation, it.presentDays.toString(), it.absentDays.toString(), it.associatedBillsCount.toString(), GstEngine.formatPaise(it.associatedSalesPaise))
                        },
                        footnote = emp.attributionNote
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                items(emp.rows, key = { it.employeeId }) { row ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${row.fullName} (${row.employeeCode})", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(row.designation, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                            }
                            Text("Present ${row.presentDays} • Half ${row.halfDays} • Leave ${row.leaveDays} • Absent ${row.absentDays}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Bills: ${row.associatedBillsCount} • Sales: ${GstEngine.formatPaise(row.associatedSalesPaise)} • Adj: ${row.authorizedAdjustmentsCount}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                            if (showSalary) {
                                Text("Salary Paid: ${GstEngine.formatPaise(row.salaryPaidPaise)} • Due: ${GstEngine.formatPaise(row.salaryDuePaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold), color = sem.success)
                            }
                        }
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = sem.infoContainer) {
                        Text(emp.attributionNote, Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall, color = sem.onInfoContainer)
                    }
                }
            }
        }
    }
}

/**
 * Module 11: GST & Tax Reporting Screen (with explicit ITC / review disclaimer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GstReportingScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onSelectRateFilter: (String?) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val gst = uiState.bundle?.gstReport

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("GST & Tax Reporting", fontWeight = FontWeight.Bold) },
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
            if (gst != null) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(selected = uiState.gstRateFilter == null, onClick = { onSelectRateFilter(null) }, label = { Text("All Rates") }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                        items(gst.availableRates) { rate ->
                            FilterChip(selected = uiState.gstRateFilter == rate, onClick = { onSelectRateFilter(rate) }, label = { Text("$rate%") }, modifier = Modifier.heightIn(min = 48.dp))
                        }
                    }
                }
                item {
                    Surface(shape = RoundedCornerShape(12.dp), color = sem.warningContainer) {
                        Text(gst.disclaimer, Modifier.padding(12.dp), style = MaterialTheme.typography.labelSmall, color = sem.onWarningContainer)
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Output GST (Sales)", GstEngine.formatPaise(gst.salesTotalTaxPaise), "Taxable ${GstEngine.formatPaise(gst.salesTaxablePaise)}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            BiMetricCard("Input GST (Purch.)", GstEngine.formatPaise(gst.purchaseTotalTaxPaise), "Taxable ${GstEngine.formatPaise(gst.purchaseTaxablePaise)}", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        }
                        BiMetricCard(
                            "Est. Net GST Position",
                            GstEngine.formatPaise(gst.estimatedNetGstLiabilityPaise),
                            "CGST ${GstEngine.formatPaise(gst.salesCgstPaise)} • SGST ${GstEngine.formatPaise(gst.salesSgstPaise)} • IGST ${GstEngine.formatPaise(gst.salesIgstPaise)}",
                            sem.info,
                            Modifier.fillMaxWidth()
                        )
                    }
                }
                item {
                    val spec = ExportTableSpec(
                        reportType = "GST_HSN_SUMMARY",
                        title = "GST HSN Summary",
                        dateRangeLabel = gst.dateRange.label,
                        columns = listOf("HSN", "Rate %", "Qty", "Taxable", "CGST", "SGST", "IGST", "Total Tax"),
                        rows = gst.hsnSalesSummary.map {
                            listOf(it.hsnCode, it.gstRate, it.qty.toString(), GstEngine.formatPaise(it.taxableSalesPaise), GstEngine.formatPaise(it.cgstPaise), GstEngine.formatPaise(it.sgstPaise), GstEngine.formatPaise(it.igstPaise), GstEngine.formatPaise(it.totalTaxPaise))
                        },
                        footnote = gst.disclaimer
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                item { SectionHeader(title = "HSN-Wise Sales Tax (${gst.hsnSalesSummary.size})", subtitle = "Grouped by HSN & GST slab") }
                items(gst.hsnSalesSummary, key = { "${it.hsnCode}_${it.gstRate}" }) { h ->
                    Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("HSN ${h.hsnCode} • ${h.gstRate}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                                Text(GstEngine.formatPaise(h.totalTaxPaise), style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.info)
                            }
                            Text("Qty ${h.qty} • Taxable ${GstEngine.formatPaise(h.taxableSalesPaise)} • C:${GstEngine.formatPaise(h.cgstPaise)} S:${GstEngine.formatPaise(h.sgstPaise)} I:${GstEngine.formatPaise(h.igstPaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

/**
 * Module 12: Cash Flow & Payment Analytics Screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CashFlowScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onUpdateOpeningCash: (Long) -> Unit,
    onExport: (ExportTableSpec, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val cf = uiState.bundle?.cashFlow
    var showOpeningDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cash Flow & Payments", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    TextButton(onClick = { showOpeningDialog = true }, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Opening ₹")
                    }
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
            if (cf != null) {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Opening Cash", GstEngine.formatPaise(cf.openingCashPaise), modifier = Modifier.weight(1f))
                            BiMetricCard("Closing Cash", GstEngine.formatPaise(cf.closingCashPaise), "Net ${GstEngine.formatPaise(cf.netCashFlowPaise)}", if (cf.netCashFlowPaise >= 0) sem.success else sem.danger, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Total Inflows", GstEngine.formatPaise(cf.totalInflowsPaise), "Actual receipts", sem.success, Modifier.weight(1f))
                            BiMetricCard("Total Outflows", GstEngine.formatPaise(cf.totalOutflowsPaise), "Paid out", sem.danger, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Unpaid Sales", GstEngine.formatPaise(cf.unpaidInvoicesInPeriodPaise), "Not in cash!", sem.warning, Modifier.weight(1f))
                            BiMetricCard("Unpaid Purchases", GstEngine.formatPaise(cf.unpaidPurchasesInPeriodPaise), "Payables", sem.warning, Modifier.weight(1f))
                        }
                    }
                }
                item {
                    val spec = ExportTableSpec(
                        reportType = "CASH_FLOW",
                        title = "Cash Flow Statement",
                        dateRangeLabel = cf.dateRange.label,
                        columns = listOf("Item", "Type", "Amount"),
                        rows = listOf(
                            listOf("Opening Cash", "Balance", GstEngine.formatPaise(cf.openingCashPaise)),
                            listOf("Cash Sales Received", "Inflow", GstEngine.formatPaise(cf.cashSalesReceivedPaise)),
                            listOf("UPI Received", "Inflow", GstEngine.formatPaise(cf.upiReceivedPaise)),
                            listOf("Card Received", "Inflow", GstEngine.formatPaise(cf.cardReceivedPaise)),
                            listOf("Bank Received", "Inflow", GstEngine.formatPaise(cf.bankReceivedPaise)),
                            listOf("Customer Credit Collections", "Inflow", GstEngine.formatPaise(cf.customerCreditCollectionsPaise)),
                            listOf("Supplier Payments", "Outflow", GstEngine.formatPaise(cf.supplierPaymentsPaise)),
                            listOf("Operating Expenses", "Outflow", GstEngine.formatPaise(cf.operatingExpenseOutflowsPaise)),
                            listOf("Payroll Paid", "Outflow", GstEngine.formatPaise(cf.salaryOutflowsPaise)),
                            listOf("Cash/UPI Refunds", "Outflow", GstEngine.formatPaise(cf.salesRefundOutflowsPaise)),
                            listOf("Closing Cash", "Balance", GstEngine.formatPaise(cf.closingCashPaise))
                        ),
                        footnote = "Unpaid credit invoices are strictly excluded from cash receipts."
                    )
                    Stage5ExportBar(onPdf = { onExport(spec, "PDF") }, onXlsx = { onExport(spec, "XLSX") }, onCsv = { onExport(spec, "CSV") })
                }
                item {
                    DonutBreakdownChartCard("Receipts by Payment Mode", "Split-payment accurate", cf.paymentModeSlices)
                }
                item {
                    GroupedComparisonBarChartCard(
                        title = "Daily Inflows vs Outflows",
                        subtitle = "Sales receipts vs supplier payments",
                        points = cf.dailyFlowTrend,
                        primaryLabel = "Inflows",
                        primaryColor = sem.success,
                        secondaryLabel = "Outflows",
                        secondaryColor = sem.danger
                    )
                }
            }
        }
    }

    if (showOpeningDialog) {
        var text by remember { mutableStateOf(((cf?.openingCashPaise ?: 0L) / 100.0).toString()) }
        AlertDialog(
            onDismissRequest = { showOpeningDialog = false },
            title = { Text("Set Opening Cash (₹)") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Opening balance in rupees") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val paise = text.trim().toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L
                    onUpdateOpeningCash(paise)
                    showOpeningDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showOpeningDialog = false }) { Text("Cancel") } }
        )
    }
}
