package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.example.data.local.*
import com.example.domain.*
import com.example.ui.theme.JetBrainsMono

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizationUsersScreen(
    employees: List<EmployeeEntity>,
    branches: List<BranchEntity>,
    assignments: List<BranchUserAssignmentEntity>,
    onAssign: (Long, Long, String, Boolean) -> Unit,
    onTransferEmployee: (Long, Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var assignTarget by remember { mutableStateOf<EmployeeEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff & Branch Access") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("org_users_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        if (employees.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Add employees in Stage 4 HR & Staff module to assign them across branches.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(employees, key = { it.id }) { emp ->
                    val br = branches.firstOrNull { it.id == emp.branchId }
                    val assignment = assignments.firstOrNull { it.employeeId == emp.id }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(emp.fullName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "${assignment?.role ?: emp.designation} · ${br?.branchName ?: "Main Branch"}${if (emp.allBranchesAccess) " (All Branches)" else ""}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = { assignTarget = emp }, modifier = Modifier.heightIn(min = 48.dp)) {
                                Text("Assign / Transfer")
                            }
                        }
                    }
                }
            }
        }
    }

    assignTarget?.let { emp ->
        var selectedBranchId by remember { mutableStateOf(emp.branchId) }
        var selectedRole by remember { mutableStateOf(assignments.firstOrNull { it.employeeId == emp.id }?.role ?: "CASHIER") }
        var allBr by remember { mutableStateOf(emp.allBranchesAccess) }

        AlertDialog(
            onDismissRequest = { assignTarget = null },
            title = { Text("Assign ${emp.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Branch", style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        branches.forEach { br ->
                            FilterChip(selected = selectedBranchId == br.id, onClick = { selectedBranchId = br.id }, label = { Text(br.branchCode) })
                        }
                    }
                    Text("Role", style = MaterialTheme.typography.labelSmall)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Stage7Constants.ROLES.forEach { role ->
                            FilterChip(selected = selectedRole == role, onClick = { selectedRole = role }, label = { Text(role) })
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("All Branches Access", Modifier.weight(1f))
                        Switch(checked = allBr, onCheckedChange = { allBr = it })
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (selectedBranchId != emp.branchId) {
                        onTransferEmployee(emp.id, selectedBranchId)
                    }
                    onAssign(emp.id, selectedBranchId, selectedRole, allBr)
                    assignTarget = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { assignTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizationSettingsAndControlsScreen(
    organization: OrganizationEntity?,
    duplicates: List<CustomerDuplicateCandidate>,
    priceComparisons: List<MedicinePriceComparisonRow>,
    catalogHistory: List<MedicineCatalogHistoryEntity>,
    auditLogs: List<OrganizationAuditLogEntity>,
    onUpdateOrg: (OrganizationEntity) -> Unit,
    onRefreshInsights: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Organization", "Duplicates", "Prices", "Catalog", "Audit")

    LaunchedEffect(Unit) { onRefreshInsights() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Organization Controls") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("org_settings_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ScrollableTabRow(selectedTabIndex = selectedTab) {
                tabs.forEachIndexed { idx, label ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label) })
                }
            }
            when (selectedTab) {
                0 -> OrgProfileTab(organization, onUpdateOrg)
                1 -> DuplicatesTab(duplicates)
                2 -> PriceCompareTab(priceComparisons)
                3 -> CatalogHistoryTab(catalogHistory)
                4 -> AuditLogTab(auditLogs)
            }
        }
    }
}

@Composable
private fun OrgProfileTab(org: OrganizationEntity?, onUpdate: (OrganizationEntity) -> Unit) {
    var name by remember(org?.id) { mutableStateOf(org?.name ?: "") }
    var gstin by remember(org?.id) { mutableStateOf(org?.gstin ?: "") }
    var phone by remember(org?.id) { mutableStateOf(org?.contactPhone ?: "") }
    var email by remember(org?.id) { mutableStateOf(org?.contactEmail ?: "") }
    var state by remember(org?.id) { mutableStateOf(org?.stateName ?: "Maharashtra") }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Organization Code: ${org?.orgCode ?: "ORG-DEFAULT-001"}", fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Organization Name") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = gstin, onValueChange = { gstin = it.uppercase() }, label = { Text("Head Office GSTIN") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = phone, onValueChange = { phone = it }, label = { Text("Contact Phone") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Contact Email") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = state, onValueChange = { state = it }, label = { Text("State") }, modifier = Modifier.fillMaxWidth())
        Button(
            onClick = {
                org?.let {
                    onUpdate(it.copy(name = name, gstin = gstin, contactPhone = phone, contactEmail = email, stateName = state))
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
        ) { Text("Save Organization") }
    }
}

@Composable
private fun DuplicatesTab(duplicates: List<CustomerDuplicateCandidate>) {
    if (duplicates.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No potential duplicate customers detected. Records are never auto-merged.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(duplicates) { d ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Match ${d.matchScore}% (${d.confidence})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    Text("${d.customerA.name} (${d.customerA.mobile}) ↔ ${d.customerB.name} (${d.customerB.mobile})", style = MaterialTheme.typography.bodyMedium)
                    Text("${d.reason} · Manual review required before merging.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PriceCompareTab(rows: List<MedicinePriceComparisonRow>) {
    if (rows.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Record purchase invoices across branches to compare supplier purchase prices.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        items(rows, key = { it.medicineId }) { r ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r.medicineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text("Δ ${r.variancePct}%", fontFamily = JetBrainsMono, color = MaterialTheme.colorScheme.primary)
                    }
                    r.branchPrices.forEach { bp ->
                        Text(
                            "${bp.branchCode} (${bp.supplierName}): ${GstEngine.formatPaise(bp.lastPurchasePricePaise)}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogHistoryTab(history: List<MedicineCatalogHistoryEntity>) {
    if (history.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("No centralized medicine catalog updates logged yet.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(history, key = { it.id }) { h ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("${h.medicineName} · v${h.versionNumber}", style = MaterialTheme.typography.labelLarge)
                    Text("${h.changedFieldsSummary} · by ${h.updatedBy}", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun AuditLogTab(logs: List<OrganizationAuditLogEntity>) {
    if (logs.isEmpty()) {
        Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
            Text("Organization audit log is empty.")
        }
        return
    }
    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        items(logs, key = { it.id }) { log ->
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp)) {
                    Text("${log.module} · ${log.action} [${log.branchCode}]", style = MaterialTheme.typography.labelLarge)
                    Text(log.summary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${log.actorName} (${log.actorRole}) · ${PharmacyFormatters.formatDateTime(log.timestamp)} · ${if (log.syncedToCloud) "Synced" else "Local"}",
                        fontFamily = JetBrainsMono,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
