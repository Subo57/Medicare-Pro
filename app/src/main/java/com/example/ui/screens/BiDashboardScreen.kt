package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.*
import com.example.ui.components.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.Stage5UiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Module 1: Advanced Business Intelligence Dashboard.
 * Displays real-time offline Financial, Sales, and Inventory overviews, interactive charts,
 * period comparisons, insights, alerts, and RBAC-gated launchers to all Stage 5 reports.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BiDashboardScreen(
    uiState: Stage5UiState,
    userRole: String,
    onBack: () -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onSelectCustomRange: (Long, Long) -> Unit,
    onSelectValuation: (ValuationMethod) -> Unit,
    onSelectStore: (Long) -> Unit,
    onRefresh: () -> Unit,
    onExportChartPng: (String, List<ChartPoint>, String, String?) -> Unit,
    onOpenSalesReports: () -> Unit,
    onOpenPnl: () -> Unit,
    onOpenMedicineProfit: () -> Unit,
    onOpenPurchaseAnalytics: () -> Unit,
    onOpenInventoryAnalytics: () -> Unit,
    onOpenCustomerAnalytics: () -> Unit,
    onOpenSupplierAnalytics: () -> Unit,
    onOpenExpenseAnalytics: () -> Unit,
    onOpenEmployeeAnalytics: () -> Unit,
    onOpenGstReports: () -> Unit,
    onOpenCashFlow: () -> Unit,
    onOpenAlertsInsights: () -> Unit,
    onOpenScheduler: () -> Unit
) {
    val sem = LocalSemanticColors.current
    var showCustomPicker by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Business Intelligence", fontWeight = FontWeight.Bold)
                        Text(
                            uiState.bundle?.dateRange?.label ?: "Offline Analytics",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("bi_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    BadgedBox(
                        badge = {
                            if (uiState.unreadAlertCount > 0) {
                                Badge { Text(uiState.unreadAlertCount.toString()) }
                            }
                        }
                    ) {
                        IconButton(onClick = onOpenAlertsInsights, modifier = Modifier.testTag("bi_alerts_button")) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = "Smart Alerts")
                        }
                    }
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("bi_refresh_button")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh analytics")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (uiState.isLoading && uiState.bundle == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        val bundle = uiState.bundle
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Date Filter Bar
            item {
                Stage5DateFilterRow(
                    selected = uiState.selectedPreset,
                    onSelect = { preset ->
                        if (preset == ReportDatePreset.CUSTOM) showCustomPicker = true
                        else onSelectPreset(preset)
                    }
                )
            }

            // Valuation & Store Selector Row
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = uiState.valuationMethod == ValuationMethod.WEIGHTED_AVERAGE,
                        onClick = { onSelectValuation(ValuationMethod.WEIGHTED_AVERAGE) },
                        label = { Text("Wtd Avg Cost", maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    FilterChip(
                        selected = uiState.valuationMethod == ValuationMethod.FIFO,
                        onClick = { onSelectValuation(ValuationMethod.FIFO) },
                        label = { Text("FIFO Cost", maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                    if (uiState.stores.size > 1) {
                        val activeStore = uiState.stores.firstOrNull { it.id == uiState.preferences.activeStoreId } ?: uiState.stores.first()
                        var expanded by remember { mutableStateOf(false) }
                        Box {
                            AssistChip(
                                onClick = { expanded = true },
                                label = { Text(activeStore.storeCode, maxLines = 1) },
                                leadingIcon = { Icon(Icons.Rounded.Store, null, Modifier.size(16.dp)) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                                uiState.stores.forEach { st ->
                                    DropdownMenuItem(
                                        text = { Text("${st.storeName} (${st.storeCode})") },
                                        onClick = {
                                            expanded = false
                                            onSelectStore(st.id)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (bundle == null) {
                item {
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "No analytics available yet. Record sales or purchases to populate charts.",
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                return@LazyColumn
            }

            // Hero Operating Profit / Net Sales Summary Banner (RBAC safe)
            item {
                val showProfit = RolePermissions.canViewProfitAndLoss(userRole)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(22.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.secondary)
                            )
                        )
                        .padding(18.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            if (showProfit) "NET SALES & EST. OPERATING PROFIT" else "SALES SUMMARY (${RolePermissions.displayName(userRole).uppercase()})",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Bottom
                        ) {
                            Column {
                                Text("Net Sales", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                                Text(
                                    GstEngine.formatPaise(bundle.financial.netSalesPaise),
                                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                    color = Color.White
                                )
                            }
                            if (showProfit) {
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Est. Op. Profit", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.8f))
                                    Text(
                                        GstEngine.formatPaise(bundle.financial.estimatedOperatingProfitPaise),
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                        color = if (bundle.financial.estimatedOperatingProfitPaise >= 0) Color(0xFF86EFAC) else Color(0xFFFCA5A5)
                                    )
                                }
                            }
                        }
                        if (showProfit) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Gross Margin: ${Stage5Formatters.formatPercentPlain(bundle.financial.grossMarginPct)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                                Text(
                                    "COGS: ${GstEngine.formatPaise(bundle.financial.cogsPaise)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.9f)
                                )
                            }
                        }
                    }
                }
            }

            // Financial Overview (Owner / Accountant only)
            if (RolePermissions.canViewProfitAndLoss(userRole)) {
                item {
                    SectionHeader(title = "Financial Overview", subtitle = "Exact batch-cost accounting (excl. double-counted salaries)")
                }
                item {
                    val f = bundle.financial
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Total Sales", GstEngine.formatPaise(f.totalSalesPaise), "Gross billed", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            BiMetricCard("Net Sales", GstEngine.formatPaise(f.netSalesPaise), "After returns", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Purchases", GstEngine.formatPaise(f.totalPurchasesPaise), "Net ${GstEngine.formatPaise(f.netPurchasesPaise)}", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                            BiMetricCard("Gross Profit", GstEngine.formatPaise(f.grossProfitPaise), Stage5Formatters.formatPercentPlain(f.grossMarginPct), if (f.grossProfitPaise >= 0) sem.success else sem.danger, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Op. Expenses", GstEngine.formatPaise(f.totalOperatingExpensesPaise), "Incl. payroll paid", sem.warning, Modifier.weight(1f))
                            BiMetricCard("Cash Received", GstEngine.formatPaise(f.cashReceivedPaise), "Actual receipts", sem.success, Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BiMetricCard("Customer Due", GstEngine.formatPaise(f.customerOutstandingPaise), "Receivables", sem.danger, Modifier.weight(1f))
                            BiMetricCard("Supplier Due", GstEngine.formatPaise(f.supplierOutstandingPaise), "Payables", sem.warning, Modifier.weight(1f))
                        }
                        BiMetricCard(
                            "Inventory Valuation (Cost / MRP)",
                            "${GstEngine.formatPaise(f.inventoryCostValuationPaise)} / ${GstEngine.formatPaise(f.inventoryMrpValuationPaise)}",
                            bundle.valuationMethod.label,
                            MaterialTheme.colorScheme.secondary,
                            Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // Sales Overview
            item {
                SectionHeader(title = "Sales Overview", subtitle = "Real-time invoice register totals")
            }
            item {
                val s = bundle.sales
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Today", GstEngine.formatPaise(s.todaySalesPaise), modifier = Modifier.weight(1f))
                        BiMetricCard("Last 7 Days", GstEngine.formatPaise(s.weeklySalesPaise), modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("This Month", GstEngine.formatPaise(s.monthlySalesPaise), modifier = Modifier.weight(1f))
                        BiMetricCard("This Year", GstEngine.formatPaise(s.yearlySalesPaise), modifier = Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Avg Bill", GstEngine.formatPaise(s.averageBillValuePaise), "${s.periodInvoicesCount} invoices", MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
                        BiMetricCard("Returns", GstEngine.formatPaise(s.salesReturnsPaise), "${s.salesReturnsCount} notes • ${s.uniqueCustomersCount} buyers", sem.warning, Modifier.weight(1f))
                    }
                }
            }

            // Inventory Overview
            item {
                SectionHeader(title = "Inventory Overview", subtitle = "Current live batch snapshot")
            }
            item {
                val inv = bundle.inventory
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Medicines", inv.totalMedicines.toString(), "${inv.totalAvailableUnits} sellable units", MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                        BiMetricCard("Low / Out", "${inv.lowStockCount} / ${inv.outOfStockCount}", "Reorder watch", sem.warning, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Expired", "${inv.expiredStockUnits} units", GstEngine.formatPaise(inv.expiredStockValuePaise), sem.danger, Modifier.weight(1f))
                        BiMetricCard("Near Expiry", "${inv.nearExpiryStockUnits} units", GstEngine.formatPaise(inv.nearExpiryStockValuePaise), sem.warning, Modifier.weight(1f))
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BiMetricCard("Fast-Moving", inv.fastMovingCount.toString(), "High velocity", sem.success, Modifier.weight(1f))
                        BiMetricCard("Slow / Idle", "${inv.slowMovingCount} / ${inv.nonMovingCount}", "Dead stock watch", MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                    }
                }
            }

            // Interactive Charts
            item {
                TrendLineChartCard(
                    title = "Sales Trend",
                    subtitle = "Gross sales vs refunds • Tap to inspect",
                    points = bundle.salesTrend,
                    primaryLabel = "Sales",
                    primaryColor = MaterialTheme.colorScheme.secondary,
                    secondaryLabel = "Returns",
                    secondaryColor = sem.danger,
                    onExportPng = { onExportChartPng("Sales Trend", bundle.salesTrend, "Sales", "Returns") }
                )
            }

            if (RolePermissions.canViewProfitAndLoss(userRole)) {
                item {
                    TrendLineChartCard(
                        title = "Profit Trend",
                        subtitle = "Gross profit vs est. operating profit",
                        points = bundle.profitTrend,
                        primaryLabel = "Gross Profit",
                        primaryColor = sem.success,
                        secondaryLabel = "Op. Profit",
                        secondaryColor = MaterialTheme.colorScheme.primary,
                        onExportPng = { onExportChartPng("Profit Trend", bundle.profitTrend, "Gross Profit", "Op. Profit") }
                    )
                }
                item {
                    GroupedComparisonBarChartCard(
                        title = "Purchases vs Expenses",
                        subtitle = "Outflow comparison across period",
                        points = bundle.purchaseTrend.zip(bundle.expenseTrend) { p, e ->
                            ChartPoint(p.label, p.valuePaise, e.valuePaise + e.secondaryValuePaise)
                        },
                        primaryLabel = "Purchases",
                        primaryColor = MaterialTheme.colorScheme.primary,
                        secondaryLabel = "Expenses",
                        secondaryColor = sem.warning
                    )
                }
            }

            item {
                DonutBreakdownChartCard(
                    title = "Payment Method Mix",
                    subtitle = "Actual recorded invoice payment splits",
                    slices = bundle.paymentSlices
                )
            }

            // Period Comparisons
            if (RolePermissions.canViewProfitAndLoss(userRole)) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Period-over-Period Comparison", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text("Current vs ${bundle.dateRange.previousPeriod().label}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            bundle.comparisons.forEach { cmp ->
                                val isPositive = (cmp.deltaPaise >= 0L && !cmp.label.contains("Expense", true)) ||
                                    (cmp.deltaPaise <= 0L && cmp.label.contains("Expense", true))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(cmp.label, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                                    Text(
                                        GstEngine.formatPaise(cmp.currentPaise),
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = if (isPositive) sem.successContainer else sem.dangerContainer
                                    ) {
                                        Row(modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                if (cmp.deltaPaise >= 0) Icons.AutoMirrored.Rounded.TrendingUp else Icons.AutoMirrored.Rounded.TrendingDown,
                                                null,
                                                modifier = Modifier.size(12.dp),
                                                tint = if (isPositive) sem.onSuccessContainer else sem.onDangerContainer
                                            )
                                            Spacer(Modifier.width(2.dp))
                                            Text(
                                                Stage5Formatters.formatPercent(cmp.growthPct),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (isPositive) sem.onSuccessContainer else sem.onDangerContainer
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Rankings
            item {
                HorizontalRankBarChartCard(
                    title = "Best-Selling Medicines",
                    items = bundle.topMedicines.map { Triple(it.title, it.subtitle, it.primaryAmountPaise) },
                    barColor = MaterialTheme.colorScheme.secondary
                )
            }
            if (RolePermissions.canViewCustomerAnalytics(userRole)) {
                item {
                    HorizontalRankBarChartCard(
                        title = "Top Customers",
                        items = bundle.topCustomers.map { Triple(it.title, it.subtitle, it.primaryAmountPaise) },
                        barColor = MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (RolePermissions.canViewSupplierAnalytics(userRole)) {
                item {
                    HorizontalRankBarChartCard(
                        title = "Top Suppliers",
                        items = bundle.topSuppliers.map { Triple(it.title, it.subtitle, it.primaryAmountPaise) },
                        barColor = sem.purple
                    )
                }
            }

            // Specialized Analytics Launchers (RBAC gated)
            item {
                SectionHeader(title = "All Reports & Analytics", subtitle = "Tap any module for full tables & PDF / Excel / CSV exports")
            }
            item {
                val folderController = LocalExportFolderController.current
                ExportFolderCard(
                    folderPath = folderController?.folderPath ?: uiState.exportFolderPath,
                    isCustom = folderController?.isCustom ?: uiState.hasCustomExportFolder,
                    onChooseFolder = { folderController?.onChooseFolder?.invoke() },
                    onResetFolder = { folderController?.onResetFolder?.invoke() }
                )
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (RolePermissions.canViewSalesReports(userRole)) {
                        BiModuleLauncher("Sales Reports (20 Types)", "Daily, invoice, medicine, mode, returns, hourly", Icons.AutoMirrored.Rounded.ReceiptLong, MaterialTheme.colorScheme.secondary, onOpenSalesReports, "open_sales_reports")
                    }
                    if (RolePermissions.canViewProfitAndLoss(userRole)) {
                        BiModuleLauncher("Profit & Loss Statement", "Exact COGS, gross & operating profit breakdown", Icons.AutoMirrored.Rounded.TrendingUp, sem.success, onOpenPnl, "open_pnl_report")
                    }
                    if (RolePermissions.canViewInventoryReports(userRole)) {
                        BiModuleLauncher("Medicine Profitability", "Margin %, fast/slow/non-moving analysis", Icons.Rounded.Medication, MaterialTheme.colorScheme.primary, onOpenMedicineProfit, "open_med_profit")
                    }
                    if (RolePermissions.canViewPurchaseReports(userRole)) {
                        BiModuleLauncher("Purchase Analytics", "Suppliers, price history, PO fulfilment", Icons.Rounded.LocalShipping, sem.purple, onOpenPurchaseAnalytics, "open_purchase_analytics")
                    }
                    if (RolePermissions.canViewInventoryReports(userRole)) {
                        BiModuleLauncher("Inventory Performance", "Turnover, holding days, ageing, dead stock", Icons.Rounded.Inventory2, sem.warning, onOpenInventoryAnalytics, "open_inventory_analytics")
                    }
                    if (RolePermissions.canViewCustomerAnalytics(userRole)) {
                        BiModuleLauncher("Customer Analytics", "Segments, profit contribution, overdue", Icons.Rounded.People, MaterialTheme.colorScheme.secondary, onOpenCustomerAnalytics, "open_customer_analytics")
                    }
                    if (RolePermissions.canViewSupplierAnalytics(userRole)) {
                        BiModuleLauncher("Supplier Analytics", "Volume, return rate, payables & delivery", Icons.Rounded.Business, MaterialTheme.colorScheme.primary, onOpenSupplierAnalytics, "open_supplier_analytics")
                    }
                    if (RolePermissions.canViewExpenseAnalytics(userRole)) {
                        BiModuleLauncher("Expense Analytics", "Category mix, MoM growth, recurring", Icons.Rounded.AccountBalanceWallet, sem.danger, onOpenExpenseAnalytics, "open_expense_analytics")
                    }
                    if (RolePermissions.canViewEmployeeAnalytics(userRole)) {
                        BiModuleLauncher("Employee Performance", "Attendance, payroll paid, staff billing", Icons.Rounded.Badge, sem.purple, onOpenEmployeeAnalytics, "open_employee_analytics")
                    }
                    if (RolePermissions.canViewGstReports(userRole)) {
                        BiModuleLauncher("GST & Tax Reporting", "CGST/SGST/IGST, HSN summary & disclaimer", Icons.Rounded.Gavel, sem.info, onOpenGstReports, "open_gst_reports")
                    }
                    if (RolePermissions.canViewCashFlow(userRole)) {
                        BiModuleLauncher("Cash Flow & Payments", "Opening/closing cash, inflows vs outflows", Icons.Rounded.Payments, sem.success, onOpenCashFlow, "open_cash_flow")
                    }
                    BiModuleLauncher("Smart Alerts & Insights", "${uiState.activeAlerts.size} active alerts • ${uiState.activeInsights.size} insights", Icons.Rounded.Lightbulb, sem.warning, onOpenAlertsInsights, "open_alerts_insights")
                    if (RolePermissions.canManageScheduledReports(userRole)) {
                        BiModuleLauncher("Scheduled Reports & History", "Auto PDF/XLSX/CSV & multi-store settings", Icons.Rounded.Schedule, MaterialTheme.colorScheme.primary, onOpenScheduler, "open_scheduler")
                    }
                }
            }
        }
    }

    if (showCustomPicker) {
        CustomDateRangeDialog(
            initialStart = uiState.customStartMillis ?: (System.currentTimeMillis() - 6L * 86_400_000L),
            initialEnd = uiState.customEndMillis ?: System.currentTimeMillis(),
            onDismiss = { showCustomPicker = false },
            onApply = { s, e ->
                showCustomPicker = false
                onSelectCustomRange(s, e)
            }
        )
    }
}

@Composable
fun Stage5DateFilterRow(
    selected: ReportDatePreset,
    onSelect: (ReportDatePreset) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(ReportDatePreset.entries) { preset ->
            FilterChip(
                selected = selected == preset,
                onClick = { onSelect(preset) },
                label = { Text(preset.shortLabel, maxLines = 1) },
                modifier = Modifier.heightIn(min = 48.dp).testTag("date_filter_${preset.name.lowercase()}")
            )
        }
    }
}

@Composable
private fun BiModuleLauncher(
    title: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    onClick: () -> Unit,
    tag: String
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag(tag),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun CustomDateRangeDialog(
    initialStart: Long,
    initialEnd: Long,
    onDismiss: () -> Unit,
    onApply: (Long, Long) -> Unit
) {
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH) }
    var startText by remember { mutableStateOf(fmt.format(Date(initialStart))) }
    var endText by remember { mutableStateOf(fmt.format(Date(initialEnd))) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom Date Range") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = startText,
                    onValueChange = { startText = it; error = null },
                    label = { Text("Start Date (DD/MM/YYYY)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = endText,
                    onValueChange = { endText = it; error = null },
                    label = { Text("End Date (DD/MM/YYYY)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val s = runCatching { fmt.parse(startText.trim())?.time }.getOrNull()
                    val e = runCatching { fmt.parse(endText.trim())?.time }.getOrNull()
                    if (s == null || e == null) {
                        error = "Use DD/MM/YYYY format (e.g. 01/12/2026)"
                    } else {
                        onApply(s, e)
                    }
                }
            ) { Text("Apply") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
