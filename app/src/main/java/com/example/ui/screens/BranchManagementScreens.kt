package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.BranchEntity
import com.example.data.local.BranchSettingsEntity
import com.example.domain.BranchComparisonRow
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchListScreen(
    branches: List<BranchEntity>,
    branchSettings: List<BranchSettingsEntity>,
    activeBranchId: Long,
    onSetActiveBranch: (Long) -> Unit,
    onSaveBranch: (BranchEntity, String?) -> Unit,
    onToggleStatus: (Long, String) -> Unit,
    onSaveBranchSettings: (BranchSettingsEntity) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    var editingBranch by remember { mutableStateOf<BranchEntity?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var settingsTarget by remember { mutableStateOf<BranchEntity?>(null) }

    val settingsByBranchId = remember(branchSettings) { branchSettings.associateBy { it.branchId } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Branches (${branches.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("branches_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { editingBranch = null; showAddDialog = true },
                icon = { Icon(Icons.Rounded.AddBusiness, contentDescription = null) },
                text = { Text("Add Branch") },
                modifier = Modifier.testTag("add_branch_fab")
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(branches, key = { it.id }, contentType = { "branch_card" }) { br ->
                val isCurrent = br.id == activeBranchId
                val bs = settingsByBranchId[br.id]
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(
                        if (isCurrent) 2.dp else 1.dp,
                        if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("branch_card_${br.branchCode}")
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text(br.branchName, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "Code: ${br.branchCode} · Prefix: ${bs?.invoicePrefix ?: "MCP-${br.branchCode}-"}",
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            AssistChip(
                                onClick = {
                                    onToggleStatus(br.id, if (br.status == "ACTIVE") "INACTIVE" else "ACTIVE")
                                },
                                label = { Text(br.status) }
                            )
                        }
                        if (br.address.isNotBlank() || br.city.isNotBlank()) {
                            Text(
                                listOf(br.address, br.city, br.stateName, br.pincode).filter { it.isNotBlank() }.joinToString(", "),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Text(
                            "Manager: ${br.managerName.ifBlank { "Unassigned" }} · Hours: ${br.operatingHours}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (br.gstin.isNotBlank()) {
                            Text("GSTIN: ${br.gstin}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (!isCurrent && br.status == "ACTIVE") {
                                FilledTonalButton(
                                    onClick = { onSetActiveBranch(br.id) },
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("select_branch_${br.branchCode}")
                                ) { Text("Set Active") }
                            } else if (isCurrent) {
                                Text("Active Branch", color = sem.success, style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterVertically))
                            }
                            TextButton(
                                onClick = { editingBranch = br; showAddDialog = true },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Edit") }
                            TextButton(
                                onClick = { settingsTarget = br },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) { Text("Settings") }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        BranchEditDialog(
            initial = editingBranch,
            initialPrefix = editingBranch?.let { b -> branchSettings.firstOrNull { it.branchId == b.id }?.invoicePrefix },
            onDismiss = { showAddDialog = false },
            onSave = { entity, prefix ->
                onSaveBranch(entity, prefix)
                showAddDialog = false
            }
        )
    }

    settingsTarget?.let { target ->
        val current = branchSettings.firstOrNull { it.branchId == target.id }
            ?: BranchSettingsEntity(branchId = target.id, invoicePrefix = "MCP-${target.branchCode}-")
        BranchSettingsDialog(
            branchName = target.branchName,
            initial = current,
            onDismiss = { settingsTarget = null },
            onSave = { updated ->
                onSaveBranchSettings(updated)
                settingsTarget = null
            }
        )
    }
}

@Composable
private fun BranchEditDialog(
    initial: BranchEntity?,
    initialPrefix: String?,
    onDismiss: () -> Unit,
    onSave: (BranchEntity, String?) -> Unit
) {
    var code by remember { mutableStateOf(initial?.branchCode ?: "") }
    var name by remember { mutableStateOf(initial?.branchName ?: "") }
    var city by remember { mutableStateOf(initial?.city ?: "") }
    var state by remember { mutableStateOf(initial?.stateName ?: "Maharashtra") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var pincode by remember { mutableStateOf(initial?.pincode ?: "") }
    var phone by remember { mutableStateOf(initial?.contactNumber ?: "") }
    var email by remember { mutableStateOf(initial?.email ?: "") }
    var gstin by remember { mutableStateOf(initial?.gstin ?: "") }
    var manager by remember { mutableStateOf(initial?.managerName ?: "") }
    var hours by remember { mutableStateOf(initial?.operatingHours ?: "09:00 AM – 10:00 PM") }
    var prefix by remember { mutableStateOf(initialPrefix ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Pharmacy Branch" else "Edit Branch") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(value = code, onValueChange = { code = it.uppercase() }, label = { Text("Branch Code (e.g. BR2)") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("branch_code_input"))
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Branch Name") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("branch_name_input"))
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Invoice Prefix (e.g. MCP-BR2-)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = address, onValueChange = { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = city, onValueChange = { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = pincode, onValueChange = { pincode = it }, label = { Text("Pincode") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact Number") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase() }, label = { Text("GSTIN (optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = manager, onValueChange = { manager = it }, label = { Text("Branch Manager") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = hours, onValueChange = { hours = it }, label = { Text("Operating Hours") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entity = (initial ?: BranchEntity(branchCode = code, branchName = name)).copy(
                        branchCode = code.trim().uppercase(),
                        branchName = name.trim(),
                        city = city.trim(),
                        stateName = state.trim(),
                        address = address.trim(),
                        pincode = pincode.trim(),
                        contactNumber = phone.trim(),
                        email = email.trim(),
                        gstin = gstin.trim(),
                        managerName = manager.trim(),
                        operatingHours = hours.trim().ifBlank { "09:00 AM – 10:00 PM" }
                    )
                    onSave(entity, prefix.takeIf { it.isNotBlank() })
                },
                modifier = Modifier.testTag("save_branch_btn")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BranchSettingsDialog(
    branchName: String,
    initial: BranchSettingsEntity,
    onDismiss: () -> Unit,
    onSave: (BranchSettingsEntity) -> Unit
) {
    var prefix by remember { mutableStateOf(initial.invoicePrefix) }
    var lowStock by remember { mutableStateOf(initial.lowStockThreshold.toString()) }
    var expiryDays by remember { mutableStateOf(initial.nearExpiryAlertDays.toString()) }
    var approvalReq by remember { mutableStateOf(initial.transferApprovalRequired) }
    var stockAlerts by remember { mutableStateOf(initial.stockAlertsEnabled) }
    var expiryAlerts by remember { mutableStateOf(initial.expiryAlertsEnabled) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$branchName Settings") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = prefix, onValueChange = { prefix = it }, label = { Text("Invoice Prefix") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = lowStock, onValueChange = { lowStock = it.filter(Char::isDigit) }, label = { Text("Low-Stock Threshold") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = expiryDays, onValueChange = { expiryDays = it.filter(Char::isDigit) }, label = { Text("Near-Expiry Alert Days") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Transfer Approval Required", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = approvalReq, onCheckedChange = { approvalReq = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Low-Stock Alerts", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = stockAlerts, onCheckedChange = { stockAlerts = it })
                }
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text("Expiry Alerts", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = expiryAlerts, onCheckedChange = { expiryAlerts = it })
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    initial.copy(
                        invoicePrefix = prefix.trim(),
                        lowStockThreshold = lowStock.toIntOrNull() ?: 20,
                        nearExpiryAlertDays = expiryDays.toIntOrNull() ?: 90,
                        transferApprovalRequired = approvalReq,
                        stockAlertsEnabled = stockAlerts,
                        expiryAlertsEnabled = expiryAlerts
                    )
                )
            }) { Text("Save Settings") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchComparisonScreen(
    rows: List<BranchComparisonRow>,
    dateRangeLabel: String,
    onExport: (String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Branch Comparison") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("comparison_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Text(dateRangeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { onExport("PDF") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_compare_pdf")) { Text("PDF") }
                    OutlinedButton(onClick = { onExport("XLSX") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_compare_xlsx")) { Text("XLSX") }
                    OutlinedButton(onClick = { onExport("CSV") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("export_compare_csv")) { Text("CSV") }
                }
            }
            if (rows.isEmpty()) {
                item { Text("No branches available to compare yet.") }
            }
            items(rows, key = { it.branchId }) { r ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${r.branchName} (${r.branchCode})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                            Text("${r.salesSharePct}%", fontFamily = JetBrainsMono, color = MaterialTheme.colorScheme.primary)
                        }
                        CompareMetricLine("Net Sales", GstEngine.formatPaise(r.netSalesPaise))
                        CompareMetricLine("Purchases", GstEngine.formatPaise(r.totalPurchasesPaise))
                        CompareMetricLine("Gross Profit", "${GstEngine.formatPaise(r.grossProfitPaise)} (${r.grossMarginPct}%)")
                        CompareMetricLine("Operating Expenses", GstEngine.formatPaise(r.operatingExpensesPaise))
                        CompareMetricLine("Est. Operating Profit", GstEngine.formatPaise(r.estimatedOperatingProfitPaise))
                        CompareMetricLine("Stock Value (Cost)", "${GstEngine.formatPaise(r.inventoryCostValuationPaise)} · ${r.inventoryUnits} u")
                        CompareMetricLine("Alerts (Low / Near / Exp)", "${r.lowStockCount} / ${r.nearExpiryCount} / ${r.expiredCount}")
                    }
                }
            }
        }
    }
}

@Composable
private fun CompareMetricLine(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, fontFamily = JetBrainsMono, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium))
    }
}
