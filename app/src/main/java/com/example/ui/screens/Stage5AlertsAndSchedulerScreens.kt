package com.example.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.*
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.RolePermissions
import com.example.ui.components.ExportFolderCard
import com.example.ui.components.LocalExportFolderController
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.Stage5ExportManager
import com.example.viewmodel.Stage5UiState
import java.io.File

/**
 * Modules 14 & 15: Smart Business Alerts & Rule-Based Insights with Threshold Editor.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BusinessAlertsAndInsightsScreen(
    uiState: Stage5UiState,
    userRole: String,
    onBack: () -> Unit,
    onMarkAlertRead: (Long) -> Unit,
    onDismissAlert: (Long) -> Unit,
    onDismissInsight: (Long) -> Unit,
    onSaveThresholds: (Long, Int, Int, Int, Long, Int, Int, Long, Int) -> Unit
) {
    val sem = LocalSemanticColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showThresholds by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Alerts & Insights", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } },
                actions = {
                    if (RolePermissions.canConfigureAlertThresholds(userRole)) {
                        IconButton(onClick = { showThresholds = true }) {
                            Icon(Icons.Rounded.Tune, contentDescription = "Configure thresholds")
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryTabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Alerts (${uiState.activeAlerts.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Insights (${uiState.activeInsights.size})") })
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (selectedTab == 0) {
                    if (uiState.activeAlerts.isEmpty()) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Text("No active smart alerts. All business thresholds look healthy.", Modifier.padding(16.dp))
                            }
                        }
                    } else {
                        items(uiState.activeAlerts, key = { it.id }) { alert ->
                            val bg = when (alert.severity) {
                                "CRITICAL" -> sem.dangerContainer
                                "WARNING" -> sem.warningContainer
                                else -> sem.infoContainer
                            }
                            val fg = when (alert.severity) {
                                "CRITICAL" -> sem.onDangerContainer
                                "WARNING" -> sem.onWarningContainer
                                else -> sem.onInfoContainer
                            }
                            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = bg)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text(alert.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, color = fg, modifier = Modifier.weight(1f))
                                        Text(alert.metricValue, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = fg)
                                    }
                                    Text(alert.body, style = MaterialTheme.typography.bodySmall, color = fg)
                                    Text("Threshold: ${alert.thresholdValue} • ${PharmacyFormatters.formatDateTime(alert.createdAtMillis)}", style = MaterialTheme.typography.labelSmall, color = fg.copy(alpha = 0.8f))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (!alert.isRead) {
                                            TextButton(onClick = { onMarkAlertRead(alert.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Mark Read") }
                                        }
                                        TextButton(onClick = { onDismissAlert(alert.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (uiState.activeInsights.isEmpty()) {
                        item {
                            Card(Modifier.fillMaxWidth()) {
                                Text("Add more sales, purchases, or expense records to unlock data-backed insights.", Modifier.padding(16.dp))
                            }
                        }
                    } else {
                        items(uiState.activeInsights, key = { it.id }) { ins ->
                            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(ins.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(ins.detail, style = MaterialTheme.typography.bodySmall)
                                    Text("Formula: ${ins.calculationNote}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Period: ${ins.comparisonPeriod}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = { onDismissInsight(ins.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Dismiss") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showThresholds) {
        val p = uiState.preferences
        var salesDrop by remember { mutableStateOf(p.salesDropThresholdPct.toString()) }
        var expSpike by remember { mutableStateOf(p.expenseSpikeThresholdPct.toString()) }
        var marginDrop by remember { mutableStateOf(p.marginDropThresholdPct.toString()) }
        var highRec by remember { mutableStateOf((p.highReceivablePaise / 100L).toString()) }
        var overdueDays by remember { mutableStateOf(p.overdueSupplierDays.toString()) }
        var slowDays by remember { mutableStateOf(p.slowMovingDays.toString()) }
        var expVal by remember { mutableStateOf((p.expiredAlertValuePaise / 100L).toString()) }
        var priceInc by remember { mutableStateOf(p.priceIncreaseThresholdPct.toString()) }

        AlertDialog(
            onDismissRequest = { showThresholds = false },
            title = { Text("Smart Alert Thresholds") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(salesDrop, { salesDrop = it }, label = { Text("Sales drop %") }, singleLine = true)
                    OutlinedTextField(expSpike, { expSpike = it }, label = { Text("Expense spike %") }, singleLine = true)
                    OutlinedTextField(marginDrop, { marginDrop = it }, label = { Text("Margin drop pts") }, singleLine = true)
                    OutlinedTextField(highRec, { highRec = it }, label = { Text("High receivable ₹") }, singleLine = true)
                    OutlinedTextField(overdueDays, { overdueDays = it }, label = { Text("Overdue supplier days") }, singleLine = true)
                    OutlinedTextField(slowDays, { slowDays = it }, label = { Text("Slow-moving days") }, singleLine = true)
                    OutlinedTextField(expVal, { expVal = it }, label = { Text("Expired stock alert ₹") }, singleLine = true)
                    OutlinedTextField(priceInc, { priceInc = it }, label = { Text("Purchase price jump %") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveThresholds(
                        p.openingCashPaise,
                        salesDrop.toIntOrNull() ?: p.salesDropThresholdPct,
                        expSpike.toIntOrNull() ?: p.expenseSpikeThresholdPct,
                        marginDrop.toIntOrNull() ?: p.marginDropThresholdPct,
                        (highRec.toLongOrNull() ?: (p.highReceivablePaise / 100L)) * 100L,
                        overdueDays.toIntOrNull() ?: p.overdueSupplierDays,
                        slowDays.toIntOrNull() ?: p.slowMovingDays,
                        (expVal.toLongOrNull() ?: (p.expiredAlertValuePaise / 100L)) * 100L,
                        priceInc.toIntOrNull() ?: p.priceIncreaseThresholdPct
                    )
                    showThresholds = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showThresholds = false }) { Text("Cancel") } }
        )
    }
}

/**
 * Modules 17 & 18: Scheduled Reports, Generation History & Multi-Store Manager.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduledReportsAndHistoryScreen(
    uiState: Stage5UiState,
    onBack: () -> Unit,
    onSaveSchedule: (String, String, String, Int, Int, String, Boolean) -> Unit,
    onToggleSchedule: (ScheduledReportEntity, Boolean) -> Unit,
    onRunNow: (ScheduledReportEntity) -> Unit,
    onDeleteSchedule: (Long) -> Unit,
    onDeleteHistory: (Long) -> Unit,
    onPreviewFile: (File, String) -> Unit,
    onShareFile: (File, String, String) -> Unit,
    onPrintPdf: (File, String) -> Unit,
    onAddStore: (String, String, String, String, String) -> Unit,
    onDeleteStore: (Long) -> Unit
) {
    var tab by remember { mutableIntStateOf(0) }
    var showAddSchedule by remember { mutableStateOf(false) }
    var showAddStore by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Reports Scheduler & Stores", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") } }
            )
        },
        floatingActionButton = {
            if (tab == 0) {
                ExtendedFloatingActionButton(
                    onClick = { showAddSchedule = true },
                    icon = { Icon(Icons.Rounded.Add, null) },
                    text = { Text("Schedule") }
                )
            } else if (tab == 2) {
                ExtendedFloatingActionButton(
                    onClick = { showAddStore = true },
                    icon = { Icon(Icons.Rounded.Store, null) },
                    text = { Text("Add Store") }
                )
            }
        }
    ) { pad ->
        Column(Modifier.fillMaxSize().padding(pad)) {
            PrimaryTabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Schedules") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("History") })
                Tab(selected = tab == 2, onClick = { tab = 2 }, text = { Text("Stores") })
            }
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (tab) {
                    0 -> {
                        item {
                            Text(
                                "Scheduled reports generate offline on-device via WorkManager. Preview before manually sharing — never auto-emailed.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (uiState.scheduledReports.isEmpty()) {
                            item { Card(Modifier.fillMaxWidth()) { Text("No scheduled reports yet. Tap + Schedule to add one.", Modifier.padding(16.dp)) } }
                        } else {
                            items(uiState.scheduledReports, key = { it.id }) { sch ->
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Column(Modifier.weight(1f)) {
                                                Text(sch.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text("${sch.frequency} • ${sch.outputFormat} • Next: ${PharmacyFormatters.formatDateTime(sch.nextRunAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            Switch(checked = sch.isActive, onCheckedChange = { onToggleSchedule(sch, it) })
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = { onRunNow(sch) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Run Now") }
                                            TextButton(onClick = { onDeleteSchedule(sch.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Delete") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        item {
                            val folderController = LocalExportFolderController.current
                            ExportFolderCard(
                                folderPath = folderController?.folderPath ?: uiState.exportFolderPath,
                                isCustom = folderController?.isCustom ?: uiState.hasCustomExportFolder,
                                onChooseFolder = { folderController?.onChooseFolder?.invoke() },
                                onResetFolder = { folderController?.onResetFolder?.invoke() }
                            )
                        }
                        if (uiState.reportHistory.isEmpty()) {
                            item { Card(Modifier.fillMaxWidth()) { Text("No exported reports yet.", Modifier.padding(16.dp)) } }
                        } else {
                            items(uiState.reportHistory, key = { it.id }) { h ->
                                val f = File(h.filePath)
                                val mime = Stage5ExportManager.mimeTypeFor(h.format)
                                Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text("${h.title} (${h.format})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${h.dateRangeLabel} • ${h.rowCount} rows • ${PharmacyFormatters.formatDateTime(h.generatedAtMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        Text("Saved file: ${f.name} (in ${uiState.exportFolderPath})", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            if (f.exists()) {
                                                TextButton(onClick = { onPreviewFile(f, mime) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Open") }
                                                TextButton(onClick = { onShareFile(f, mime, h.title) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Share") }
                                                if (h.format.equals("PDF", true)) {
                                                    TextButton(onClick = { onPrintPdf(f, h.title) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Print") }
                                                }
                                            }
                                            TextButton(onClick = { onDeleteHistory(h.id) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Remove") }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        item {
                            Text(
                                "Single-store reporting works fully offline. Add branch configurations here for future multi-store consolidation.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(uiState.stores, key = { it.id }) { st ->
                            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                                Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${st.storeName} (${st.storeCode})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text("${st.stateName}${if (st.gstin.isNotBlank()) " • GSTIN: ${st.gstin}" else ""}${if (st.isPrimary) " • Primary" else ""}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (!st.isPrimary) {
                                        IconButton(onClick = { onDeleteStore(st.id) }) { Icon(Icons.Rounded.Delete, "Delete store") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddSchedule) {
        val types = listOf("DAILY_SALES", "WEEKLY_SALES", "MONTHLY_BUSINESS", "MONTHLY_EXPENSE", "STOCK_SUMMARY", "EXPIRY_SUMMARY")
        var selectedType by remember { mutableStateOf(types.first()) }
        var freq by remember { mutableStateOf("DAILY") }
        var format by remember { mutableStateOf("PDF") }
        var notify by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showAddSchedule = false },
            title = { Text("New Scheduled Report") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Report Type", style = MaterialTheme.typography.labelSmall)
                    types.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            pair.forEach { t ->
                                FilterChip(selected = selectedType == t, onClick = { selectedType = t }, label = { Text(t.replace('_', ' '), maxLines = 1) })
                            }
                        }
                    }
                    Text("Frequency", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("DAILY", "WEEKLY", "MONTHLY").forEach { f ->
                            FilterChip(selected = freq == f, onClick = { freq = f }, label = { Text(f) })
                        }
                    }
                    Text("Format", style = MaterialTheme.typography.labelSmall)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("PDF", "XLSX", "CSV").forEach { fm ->
                            FilterChip(selected = format == fm, onClick = { format = fm }, label = { Text(fm) })
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Local notification")
                        Switch(checked = notify, onCheckedChange = { notify = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    onSaveSchedule(selectedType, selectedType.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }, freq, 21, 0, format, notify)
                    showAddSchedule = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddSchedule = false }) { Text("Cancel") } }
        )
    }

    if (showAddStore) {
        var code by remember { mutableStateOf("") }
        var name by remember { mutableStateOf("") }
        var city by remember { mutableStateOf("") }
        var state by remember { mutableStateOf("Maharashtra") }
        var gstin by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddStore = false },
            title = { Text("Add Branch Configuration") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(code, { code = it }, label = { Text("Store Code * (e.g. BR2)") }, singleLine = true)
                    OutlinedTextField(name, { name = it }, label = { Text("Store Name *") }, singleLine = true)
                    OutlinedTextField(city, { city = it }, label = { Text("City") }, singleLine = true)
                    OutlinedTextField(state, { state = it }, label = { Text("State") }, singleLine = true)
                    OutlinedTextField(gstin, { gstin = it }, label = { Text("GSTIN (optional)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onAddStore(code, name, city, state, gstin)
                    showAddStore = false
                }) { Text("Add") }
            },
            dismissButton = { TextButton(onClick = { showAddStore = false }) { Text("Cancel") } }
        )
    }
}
