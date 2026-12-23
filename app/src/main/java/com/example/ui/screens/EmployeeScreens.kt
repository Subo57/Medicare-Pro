package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.EmployeeEntity
import com.example.data.local.EmployeeSalaryEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.domain.BusinessPerformanceSnapshot
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.RolePermissions
import com.example.domain.Stage4Constants
import com.example.ui.components.InfoStatRow
import com.example.ui.components.KpiCard
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.Stage4ReportGenerator
import com.example.viewmodel.Stage4UiState
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EmployeeManagementScreen(
    state: Stage4UiState,
    settings: PharmacySettingsEntity?,
    activeRole: String,
    performance: BusinessPerformanceSnapshot,
    onBack: () -> Unit,
    onSaveEmployee: (EmployeeEntity) -> Unit,
    onSetEmployeeStatus: (EmployeeEntity, Boolean) -> Unit,
    onMarkAttendance: (EmployeeEntity, String, String, String) -> Unit,
    onGenerateSalary: (EmployeeEntity, String, Long, Long, Long, Long, String) -> Unit,
    onPaySalary: (Long, Long, String, String, String) -> Unit,
    onExportBackup: (String) -> Unit,
    onVerifyBackup: (String) -> Unit
) {
    val context = LocalContext.current
    val sem = LocalSemanticColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showAddEmp by remember { mutableStateOf(false) }
    var salaryDialogEmp by remember { mutableStateOf<EmployeeEntity?>(null) }
    var paySalaryTarget by remember { mutableStateOf<EmployeeSalaryEntity?>(null) }
    var showBackupDialog by remember { mutableStateOf(false) }

    val canManage = RolePermissions.canManageEmployees(activeRole)
    val canPayroll = RolePermissions.canManagePayroll(activeRole)
    val todayKey = remember { Stage4Constants.todayDateKey() }
    val monthKey = remember { Stage4Constants.monthKey() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Staff, Payroll & P&L") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (RolePermissions.canManageBackups(activeRole)) {
                        IconButton(onClick = { showBackupDialog = true }) {
                            Icon(Icons.Rounded.Lock, contentDescription = "Encrypted backup")
                        }
                    }
                    IconButton(onClick = {
                        val csv = Stage4ReportGenerator.exportAttendanceCsv(context, state.attendance)
                        Stage4ReportGenerator.shareFile(context, csv, "text/csv", "Share Attendance CSV")
                    }) { Icon(Icons.Rounded.Share, contentDescription = "Export attendance CSV") }
                }
            )
        },
        floatingActionButton = {
            if (canManage && selectedTab == 0) {
                FloatingActionButton(onClick = { showAddEmp = true }, modifier = Modifier.testTag("add_employee_fab")) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Employee")
                }
            }
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Staff", "Attendance", "Payroll", "P&L / Logs").forEachIndexed { i, title ->
                    Tab(selected = selectedTab == i, onClick = { selectedTab = i }, text = { Text(title, maxLines = 1) })
                }
            }

            when (selectedTab) {
                0 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiCard(
                                label = "Active Staff",
                                value = state.activeEmployeeCount.toString(),
                                icon = Icons.Rounded.Badge,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                label = "Pending Salary",
                                value = GstEngine.formatPaise(state.pendingSalaryPaise),
                                icon = Icons.Rounded.Payments,
                                accentColor = sem.warning,
                                accentContainer = sem.warningContainer,
                                onClick = { selectedTab = 2 },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        Text(
                            "Employee records are stored separately from app login roles/PIN security.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (state.employees.isEmpty()) {
                        item { Text("No staff added yet. Tap + to add employees.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(state.employees, key = { it.id }) { emp ->
                        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${emp.fullName} (${emp.employeeCode})", style = MaterialTheme.typography.titleMedium)
                                        Text("${emp.designation} • ${emp.mobile}", style = MaterialTheme.typography.bodySmall)
                                        Text("Base Salary: ${GstEngine.formatPaise(emp.monthlySalaryPaise)}/mo", style = MaterialTheme.typography.labelLarge)
                                    }
                                    StatusPill(
                                        emp.status,
                                        if (emp.status == "ACTIVE") sem.successContainer else sem.dangerContainer,
                                        if (emp.status == "ACTIVE") sem.onSuccessContainer else sem.onDangerContainer
                                    )
                                }
                                if (canManage) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (canPayroll) {
                                            OutlinedButton(onClick = { salaryDialogEmp = emp }, modifier = Modifier.weight(1f)) {
                                                Text("Run Payroll")
                                            }
                                        }
                                        TextButton(onClick = { onSetEmployeeStatus(emp, emp.status != "ACTIVE") }) {
                                            Text(if (emp.status == "ACTIVE") "Deactivate" else "Activate")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }

                1 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item { Text("Daily Attendance • $todayKey", style = MaterialTheme.typography.titleMedium) }
                    val activeStaff = state.employees.filter { it.status == "ACTIVE" }
                    if (activeStaff.isEmpty()) item { Text("No active staff to mark attendance for.") }
                    items(activeStaff, key = { it.id }) { emp ->
                        val todayRec = state.attendance.firstOrNull { it.employeeId == emp.id && it.dateKey == todayKey }
                        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(emp.fullName, style = MaterialTheme.typography.titleSmall)
                                    Text(todayRec?.status ?: "UNMARKED", style = MaterialTheme.typography.labelMedium, color = if (todayRec?.status == "PRESENT") sem.success else sem.warning)
                                }
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(Stage4Constants.ATTENDANCE_STATUSES) { s ->
                                        FilterChip(
                                            selected = todayRec?.status == s,
                                            enabled = canManage,
                                            onClick = { onMarkAttendance(emp, todayKey, s, "") },
                                            label = { Text(s.replace("_", " ")) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item { Text("Payroll Records (Calculated vs Actual Paid)", style = MaterialTheme.typography.titleMedium) }
                    if (state.salaries.isEmpty()) {
                        item { Text("No salary sheets generated yet. Use 'Run Payroll' on any employee.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(state.salaries, key = { it.id }) { sal ->
                        val due = (sal.netPayablePaise - sal.paidPaise).coerceAtLeast(0L)
                        val emp = state.employees.firstOrNull { it.id == sal.employeeId }
                        Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${sal.employeeName} • ${Stage4Constants.formatMonthLabel(sal.monthKey)}", style = MaterialTheme.typography.titleMedium)
                                    StatusPill(
                                        sal.status,
                                        if (sal.status == "PAID") sem.successContainer else sem.warningContainer,
                                        if (sal.status == "PAID") sem.onSuccessContainer else sem.onWarningContainer
                                    )
                                }
                                InfoStatRow("Attendance-Calculated", GstEngine.formatPaise(sal.calculatedSalaryPaise))
                                InfoStatRow("Net Payable (incl. Adj.)", GstEngine.formatPaise(sal.netPayablePaise))
                                InfoStatRow("Actual Amount Paid", GstEngine.formatPaise(sal.paidPaise), sem.success)
                                InfoStatRow("Remaining Due", GstEngine.formatPaise(due), if (due > 0L) sem.danger else sem.success)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (due > 0L && canPayroll) {
                                        Button(onClick = { paySalaryTarget = sal }, modifier = Modifier.weight(1f)) {
                                            Text("Pay Salary")
                                        }
                                    }
                                    OutlinedButton(onClick = {
                                        val pdf = Stage4ReportGenerator.generateSalarySlipPdf(context, settings, emp, sal)
                                        Stage4ReportGenerator.shareFile(context, pdf, "application/pdf", "Share Salary Slip PDF")
                                    }) {
                                        Icon(Icons.Rounded.Description, null, Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Slip PDF")
                                    }
                                }
                            }
                        }
                    }
                }

                3 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    if (RolePermissions.canViewFinancials(activeRole)) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("Business Performance Estimate (No Double-Count)", style = MaterialTheme.typography.titleMedium)
                                    InfoStatRow("Net Sales Revenue", GstEngine.formatPaise(performance.revenuePaise))
                                    InfoStatRow("Est. Gross Profit", GstEngine.formatPaise(performance.grossProfitEstimatePaise))
                                    InfoStatRow("Approved Expenses (ex-Salary)", "- ${GstEngine.formatPaise(performance.operatingExpensesPaise)}")
                                    InfoStatRow("Salary Expenses (Paid)", "- ${GstEngine.formatPaise(performance.salaryExpensesPaise)}")
                                    InfoStatRow(
                                        "Net Operating Profit Est.",
                                        GstEngine.formatPaise(performance.netOperatingProfitEstimatePaise),
                                        if (performance.netOperatingProfitEstimatePaise >= 0L) sem.success else sem.danger
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    InfoStatRow("Customer Receivables", GstEngine.formatPaise(performance.customerReceivablesPaise), sem.warning)
                                    InfoStatRow("Supplier Payables", GstEngine.formatPaise(performance.supplierPayablesPaise), sem.danger)
                                }
                            }
                        }
                    }
                    item {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.History, null, Modifier.size(18.dp))
                            Text("Activity Audit Logs (${state.activityLogs.size})", style = MaterialTheme.typography.titleMedium)
                        }
                    }
                    items(state.activityLogs.take(40), key = { it.id }) { log ->
                        Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp)) {
                                Text("${log.module} • ${log.action} — ${log.actorName}", style = MaterialTheme.typography.labelLarge)
                                Text(log.summary, style = MaterialTheme.typography.bodySmall)
                                Text(PharmacyFormatters.formatDate(log.timestamp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddEmp) {
        var name by remember { mutableStateOf("") }
        var mobile by remember { mutableStateOf("") }
        var designation by remember { mutableStateOf("Pharmacist") }
        var salaryText by remember { mutableStateOf("18000") }
        AlertDialog(
            onDismissRequest = { showAddEmp = false },
            title = { Text("Add Employee") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("Full Name *") }, singleLine = true)
                    OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                    OutlinedTextField(salaryText, { salaryText = it }, label = { Text("Monthly Salary (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(Stage4Constants.EMPLOYEE_DESIGNATIONS) { d ->
                            FilterChip(selected = designation == d, onClick = { designation = d }, label = { Text(d) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(enabled = name.isNotBlank(), onClick = {
                    onSaveEmployee(
                        EmployeeEntity(
                            employeeCode = "",
                            fullName = name.trim(),
                            mobile = mobile.trim(),
                            designation = designation,
                            monthlySalaryPaise = salaryText.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L
                        )
                    )
                    showAddEmp = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddEmp = false }) { Text("Cancel") } }
        )
    }

    salaryDialogEmp?.let { emp ->
        var bonus by remember { mutableStateOf("0") }
        var allowance by remember { mutableStateOf("0") }
        var deduction by remember { mutableStateOf("0") }
        var advance by remember { mutableStateOf("0") }
        AlertDialog(
            onDismissRequest = { salaryDialogEmp = null },
            title = { Text("Generate Payroll • ${emp.fullName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Month: ${Stage4Constants.formatMonthLabel(monthKey)} • Base ${GstEngine.formatPaise(emp.monthlySalaryPaise)}")
                    OutlinedTextField(bonus, { bonus = it }, label = { Text("Bonus (₹)") }, singleLine = true)
                    OutlinedTextField(allowance, { allowance = it }, label = { Text("Allowance (₹)") }, singleLine = true)
                    OutlinedTextField(deduction, { deduction = it }, label = { Text("Deduction (₹)") }, singleLine = true)
                    OutlinedTextField(advance, { advance = it }, label = { Text("Advance Adjusted (₹)") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    onGenerateSalary(
                        emp, monthKey,
                        bonus.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L,
                        allowance.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L,
                        deduction.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L,
                        advance.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L,
                        ""
                    )
                    salaryDialogEmp = null
                }) { Text("Generate") }
            },
            dismissButton = { TextButton(onClick = { salaryDialogEmp = null }) { Text("Cancel") } }
        )
    }

    paySalaryTarget?.let { sal ->
        val due = (sal.netPayablePaise - sal.paidPaise).coerceAtLeast(0L)
        var amount by remember { mutableStateOf(BigDecimal(due).divide(BigDecimal(100)).stripTrailingZeros().toPlainString()) }
        var mode by remember { mutableStateOf("BANK_TRANSFER") }
        var ref by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { paySalaryTarget = null },
            title = { Text("Pay Salary • ${sal.employeeName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    InfoStatRow("Remaining Due", GstEngine.formatPaise(due))
                    OutlinedTextField(amount, { amount = it }, label = { Text("Amount to Pay (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(Stage4Constants.SALARY_PAYMENT_MODES) { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.replace("_", " ")) })
                        }
                    }
                    OutlinedTextField(ref, { ref = it }, label = { Text("Reference / UTR") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = amount.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L
                    if (paise > 0L) onPaySalary(sal.id, paise, mode, ref, "")
                    paySalaryTarget = null
                }) { Text("Confirm Payment") }
            },
            dismissButton = { TextButton(onClick = { paySalaryTarget = null }) { Text("Cancel") } }
        )
    }

    if (showBackupDialog) {
        var passphrase by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showBackupDialog = false },
            title = { Text("Encrypted Offline Backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Uses PBKDF2 + AES-256-GCM to protect customer, prescription metadata, expense, and payroll backups offline.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        passphrase,
                        { passphrase = it },
                        label = { Text("Passphrase (min 6 chars)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(enabled = passphrase.length >= 6, onClick = {
                    onExportBackup(passphrase)
                    showBackupDialog = false
                }) { Text("Export Backup") }
            },
            dismissButton = {
                Row {
                    TextButton(enabled = passphrase.length >= 6, onClick = {
                        onVerifyBackup(passphrase)
                        showBackupDialog = false
                    }) { Text("Verify Latest") }
                    TextButton(onClick = { showBackupDialog = false }) { Text("Close") }
                }
            }
        )
    }
}
