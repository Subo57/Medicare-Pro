package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.ExpenseEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.RecurringExpenseEntity
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.RolePermissions
import com.example.domain.Stage4Constants
import com.example.ui.components.KpiCard
import com.example.ui.components.SearchBarField
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.Stage4ReportGenerator
import com.example.viewmodel.Stage4UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExpenseManagementScreen(
    state: Stage4UiState,
    settings: PharmacySettingsEntity?,
    activeRole: String,
    onBack: () -> Unit,
    onSaveExpense: (ExpenseEntity, Uri?, Bitmap?) -> Unit,
    onApproveOrReject: (Long, Boolean) -> Unit,
    onDeleteExpense: (Long) -> Unit,
    onSaveRecurring: (RecurringExpenseEntity) -> Unit,
    onToggleRecurring: (RecurringExpenseEntity, Boolean) -> Unit,
    onGenerateDueRecurring: () -> Unit
) {
    val context = LocalContext.current
    val sem = LocalSemanticColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var showAddExpense by remember { mutableStateOf(false) }
    var showAddRecurring by remember { mutableStateOf(false) }

    val canManage = RolePermissions.canManageExpenses(activeRole)
    val canApprove = RolePermissions.canApproveExpenses(activeRole)

    val categoryBreakdown = remember(state.expenses) {
        state.expenses.filter { it.approvalStatus == "APPROVED" }
            .groupBy { it.categoryName }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
            .entries.sortedByDescending { it.value }
    }
    val maxCategoryPaise = categoryBreakdown.firstOrNull()?.value?.coerceAtLeast(1L) ?: 1L

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expenses & Recurring") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    IconButton(onClick = {
                        val pdf = Stage4ReportGenerator.generateExpenseReportPdf(context, settings, state.expenses)
                        Stage4ReportGenerator.shareFile(context, pdf, "application/pdf", "Share Expense Report PDF")
                    }) { Icon(Icons.Rounded.Description, contentDescription = "Export PDF") }
                    IconButton(onClick = {
                        val csv = Stage4ReportGenerator.exportExpensesCsv(context, state.expenses)
                        Stage4ReportGenerator.shareFile(context, csv, "text/csv", "Share Expenses CSV")
                    }) { Icon(Icons.Rounded.Share, contentDescription = "Export CSV") }
                }
            )
        },
        floatingActionButton = {
            if (canManage) {
                FloatingActionButton(
                    onClick = { if (selectedTab == 2) showAddRecurring = true else showAddExpense = true },
                    modifier = Modifier.testTag("add_expense_fab")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = if (selectedTab == 2) "Add Recurring" else "Add Expense")
                }
            }
        }
    ) { inner ->
        Column(Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = selectedTab) {
                listOf("Dashboard", "History (${state.expenses.size})", "Recurring").forEachIndexed { i, title ->
                    Tab(selected = selectedTab == i, onClick = { selectedTab = i }, text = { Text(title, maxLines = 1) })
                }
            }

            when (selectedTab) {
                0 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            KpiCard(
                                label = "Approved This Month",
                                value = GstEngine.formatPaise(state.monthExpensesApprovedPaise),
                                icon = Icons.Rounded.ReceiptLong,
                                accentColor = MaterialTheme.colorScheme.secondary,
                                accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            KpiCard(
                                label = "Pending Approvals",
                                value = state.pendingExpenseApprovals.toString(),
                                icon = Icons.Rounded.Warning,
                                accentColor = sem.warning,
                                accentContainer = sem.warningContainer,
                                onClick = { selectedTab = 1; statusFilter = "DRAFT" },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                    item {
                        OutlinedButton(onClick = onGenerateDueRecurring, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Autorenew, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Due Recurring Drafts")
                        }
                    }
                    item { Text("Top Expense Categories (Approved)", style = MaterialTheme.typography.titleMedium) }
                    if (categoryBreakdown.isEmpty()) {
                        item { Text("No approved expenses yet. Add an expense and approve it to see breakdown.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(categoryBreakdown, key = { it.key }) { (cat, paise) ->
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(cat, style = MaterialTheme.typography.bodyMedium)
                                Text(GstEngine.formatPaise(paise), style = MaterialTheme.typography.labelLarge)
                            }
                            LinearProgressIndicator(
                                progress = { paise.toFloat() / maxCategoryPaise.toFloat() },
                                modifier = Modifier.fillMaxWidth().height(8.dp)
                            )
                        }
                    }
                }

                1 -> {
                    val filtered = remember(state.expenses, search, statusFilter) {
                        val q = search.trim().lowercase()
                        state.expenses.filter { e ->
                            val matchS = statusFilter == "ALL" || e.approvalStatus == statusFilter
                            val matchQ = q.isBlank() || e.title.lowercase().contains(q) ||
                                e.categoryName.lowercase().contains(q) ||
                                e.vendorName.lowercase().contains(q) ||
                                e.expenseNumber.lowercase().contains(q)
                            matchS && matchQ
                        }
                    }
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item { SearchBarField(search, { search = it }, "Search title, vendor, category...") }
                        item {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(listOf("ALL", "DRAFT", "APPROVED", "REJECTED")) { s ->
                                    FilterChip(selected = statusFilter == s, onClick = { statusFilter = s }, label = { Text(s) })
                                }
                            }
                        }
                        if (filtered.isEmpty()) {
                            item { Text("No matching expenses.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        items(filtered, key = { it.id }) { e ->
                            val (bg, fg) = when (e.approvalStatus) {
                                "APPROVED" -> sem.successContainer to sem.onSuccessContainer
                                "REJECTED" -> sem.dangerContainer to sem.onDangerContainer
                                else -> sem.warningContainer to sem.onWarningContainer
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                                            Text("${e.categoryName} • ${e.paymentMode} • ${PharmacyFormatters.formatDate(e.expenseDateMillis)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(GstEngine.formatPaise(e.amountPaise), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                            StatusPill(e.approvalStatus, bg, fg)
                                        }
                                    }
                                    if (e.approvalStatus == "DRAFT") {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            if (canApprove) {
                                                Button(onClick = { onApproveOrReject(e.id, true) }, modifier = Modifier.weight(1f)) {
                                                    Icon(Icons.Rounded.CheckCircle, null, Modifier.size(16.dp))
                                                    Spacer(Modifier.width(4.dp))
                                                    Text("Approve")
                                                }
                                                OutlinedButton(onClick = { onApproveOrReject(e.id, false) }) {
                                                    Icon(Icons.Rounded.Close, null, Modifier.size(16.dp))
                                                    Text("Reject")
                                                }
                                            }
                                            if (canManage) {
                                                IconButton(onClick = { onDeleteExpense(e.id) }) {
                                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete draft expense", tint = sem.danger)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                        item { Spacer(Modifier.height(72.dp)) }
                    }
                }

                2 -> LazyColumn(
                    Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Button(onClick = onGenerateDueRecurring, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.Autorenew, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Generate Due Drafts Now")
                        }
                    }
                    if (state.recurringExpenses.isEmpty()) {
                        item { Text("No recurring expenses configured (e.g., rent, electricity, internet).", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                    items(state.recurringExpenses, key = { it.id }) { rec ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(rec.title, style = MaterialTheme.typography.titleMedium)
                                    Text("${rec.categoryName} • ${rec.frequency} • Next due ${PharmacyFormatters.formatDate(rec.nextDueDateMillis)}", style = MaterialTheme.typography.bodySmall)
                                    Text(GstEngine.formatPaise(rec.amountPaise), style = MaterialTheme.typography.labelLarge)
                                }
                                TextButton(onClick = { onToggleRecurring(rec, !rec.isActive) }) {
                                    Text(if (rec.isActive) "Pause" else "Resume")
                                }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (showAddExpense) {
        AddExpenseDialog(
            onDismiss = { showAddExpense = false },
            onSave = { exp, uri, bmp ->
                onSaveExpense(exp, uri, bmp)
                showAddExpense = false
            }
        )
    }
    if (showAddRecurring) {
        AddRecurringExpenseDialog(
            onDismiss = { showAddRecurring = false },
            onSave = {
                onSaveRecurring(it)
                showAddRecurring = false
            }
        )
    }
}

@Composable
private fun AddExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (ExpenseEntity, Uri?, Bitmap?) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf(Stage4Constants.EXPENSE_CATEGORIES.first()) }
    var amountText by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("CASH") }
    var vendor by remember { mutableStateOf("") }
    var invoiceNo by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var receiptUri by remember { mutableStateOf<Uri?>(null) }
    var receiptBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) { receiptUri = uri; receiptBitmap = null }
    }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) { receiptBitmap = bmp; receiptUri = null }
    }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) camera.launch(null)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Expense (Draft)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amountText, { amountText = it }, label = { Text("Amount (₹) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.EXPENSE_CATEGORIES) { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.EXPENSE_PAYMENT_MODES) { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.replace("_", " ")) })
                    }
                }
                OutlinedTextField(vendor, { vendor = it }, label = { Text("Vendor / Payee") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(invoiceNo, { invoiceNo = it }, label = { Text("Invoice / Bill Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) camera.launch(null)
                        else perm.launch(Manifest.permission.CAMERA)
                    }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.CameraAlt, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Receipt")
                    }
                    OutlinedButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Gallery")
                    }
                }
                if (receiptUri != null || receiptBitmap != null) {
                    StatusPill("Receipt attached (encrypted)", LocalSemanticColors.current.successContainer, LocalSemanticColors.current.onSuccessContainer)
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && (amountText.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L) > 0L,
                onClick = {
                    val paise = GstEngine.toPaise(amountText.toBigDecimal())
                    onSave(
                        ExpenseEntity(
                            expenseNumber = "",
                            title = title.trim(),
                            categoryName = category,
                            amountPaise = paise,
                            expenseDateMillis = System.currentTimeMillis(),
                            paymentMode = mode,
                            vendorName = vendor.trim(),
                            invoiceNumber = invoiceNo.trim(),
                            notes = notes.trim()
                        ),
                        receiptUri,
                        receiptBitmap
                    )
                }
            ) { Text("Save Draft") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun AddRecurringExpenseDialog(
    onDismiss: () -> Unit,
    onSave: (RecurringExpenseEntity) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("Shop Rent") }
    var amountText by remember { mutableStateOf("") }
    var frequency by remember { mutableStateOf("MONTHLY") }
    var vendor by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Recurring Expense") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(title, { title = it }, label = { Text("Title *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(amountText, { amountText = it }, label = { Text("Amount (₹) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.EXPENSE_CATEGORIES) { cat ->
                        FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.RECURRING_FREQUENCIES) { f ->
                        FilterChip(selected = frequency == f, onClick = { frequency = f }, label = { Text(f) })
                    }
                }
                OutlinedTextField(vendor, { vendor = it }, label = { Text("Vendor / Landlord") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = title.isNotBlank() && (amountText.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L) > 0L,
                onClick = {
                    val now = System.currentTimeMillis()
                    onSave(
                        RecurringExpenseEntity(
                            title = title.trim(),
                            categoryName = category,
                            amountPaise = GstEngine.toPaise(amountText.toBigDecimal()),
                            frequency = frequency,
                            vendorName = vendor.trim(),
                            startDateMillis = now,
                            nextDueDateMillis = now
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
