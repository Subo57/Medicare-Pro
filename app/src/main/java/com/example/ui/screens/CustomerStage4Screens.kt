package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Payments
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.CustomerEntity
import com.example.data.local.CustomerLedgerEntryEntity
import com.example.data.local.CustomerPaymentEntity
import com.example.data.local.PharmacySettingsEntity
import com.example.data.local.RefillReminderEntity
import com.example.data.local.SalesInvoiceEntity
import com.example.data.repository.InvoiceAllocationRequest
import com.example.domain.CustomerCreditEngine
import com.example.domain.GstEngine
import com.example.domain.MessageTemplateBuilder
import com.example.domain.PharmacyFormatters
import com.example.domain.RolePermissions
import com.example.domain.Stage4Constants
import com.example.ui.components.InfoStatRow
import com.example.ui.components.KpiCard
import com.example.ui.components.SearchBarField
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.Stage4ReportGenerator
import com.example.viewmodel.Stage4UiState
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerDashboardScreen(
    state: Stage4UiState,
    activeRole: String,
    onBack: () -> Unit,
    onOpenCustomer: (Long) -> Unit,
    onOpenOverdue: () -> Unit,
    onSaveCustomer: (CustomerEntity) -> Unit
) {
    val sem = LocalSemanticColors.current
    var search by remember { mutableStateOf("") }
    var typeFilter by remember { mutableStateOf("ALL") }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(state.customers, search, typeFilter) {
        val q = search.trim().lowercase()
        state.customers.filter { c ->
            val matchType = typeFilter == "ALL" || c.customerType == typeFilter || (typeFilter == "DUE" && c.outstandingBalancePaise > 0L)
            val matchQuery = q.isBlank() ||
                c.name.lowercase().contains(q) ||
                c.mobile.contains(q) ||
                c.city.lowercase().contains(q)
            matchType && matchQuery
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Customers & Credit") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onOpenOverdue, modifier = Modifier.testTag("open_overdue_customers_btn")) {
                        Text("Overdue")
                    }
                }
            )
        },
        floatingActionButton = {
            if (RolePermissions.canManageCustomers(activeRole)) {
                FloatingActionButton(
                    onClick = { showAddDialog = true },
                    modifier = Modifier.testTag("add_customer_fab")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Customer")
                }
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    KpiCard(
                        label = "Total Customers",
                        value = state.customers.count { !it.isWalkIn }.toString(),
                        subtext = "+${state.newCustomersThisMonth} this mo",
                        icon = Icons.Rounded.Group,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        label = "Total Receivable",
                        value = GstEngine.formatPaise(state.totalReceivablePaise),
                        subtext = "${state.customersWithBalance} due",
                        icon = Icons.Rounded.AccountBalanceWallet,
                        accentColor = sem.warning,
                        accentContainer = sem.warningContainer,
                        onClick = onOpenOverdue,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                SearchBarField(
                    query = search,
                    onQueryChange = { search = it },
                    placeholder = "Search customer name, mobile, city..."
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val chips = listOf("ALL" to "All", "DUE" to "With Balance") +
                        Stage4Constants.CUSTOMER_TYPES.map { it to Stage4Constants.customerTypeLabel(it) }
                    items(chips) { (key, label) ->
                        FilterChip(
                            selected = typeFilter == key,
                            onClick = { typeFilter = key },
                            label = { Text(label) }
                        )
                    }
                }
            }

            items(filtered, key = { it.id }) { cust ->
                val check = CustomerCreditEngine.evaluate(cust.outstandingBalancePaise, 0L, cust.creditLimitPaise)
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenCustomer(cust.id) }
                        .testTag("customer_card_${cust.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    cust.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (!cust.isActive) {
                                    StatusPill("Inactive", sem.dangerContainer, sem.onDangerContainer)
                                }
                            }
                            Text(
                                buildString {
                                    append(Stage4Constants.customerTypeLabel(cust.customerType))
                                    if (cust.mobile.isNotBlank()) append(" • ${cust.mobile}")
                                    if (cust.city.isNotBlank()) append(" • ${cust.city}")
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (check.isExceeded) {
                                Spacer(Modifier.height(4.dp))
                                StatusPill("Limit Exceeded", sem.dangerContainer, sem.onDangerContainer)
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                GstEngine.formatPaise(cust.outstandingBalancePaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (cust.outstandingBalancePaise > 0L) sem.danger else sem.success
                            )
                            Text(
                                if (cust.outstandingBalancePaise < 0L) "Advance" else "Balance Due",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (state.recentCustomerLedger.isNotEmpty()) {
                item {
                    Spacer(Modifier.height(8.dp))
                    Text("Recent Customer Transactions", style = MaterialTheme.typography.titleMedium)
                }
                items(state.recentCustomerLedger.take(8), key = { "led_${it.id}" }) { e ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${e.entryType} • ${e.referenceNumber}", style = MaterialTheme.typography.labelLarge)
                                Text(e.notes.ifBlank { PharmacyFormatters.formatDate(e.timestamp) }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(
                                if (e.debitPaise > 0) "+${GstEngine.formatPaise(e.debitPaise)}" else "-${GstEngine.formatPaise(e.creditPaise)}",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (e.debitPaise > 0) sem.warning else sem.success
                            )
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }

    if (showAddDialog) {
        CustomerEditDialog(
            initial = null,
            canEditCreditLimit = RolePermissions.canEditCreditLimit(activeRole),
            onDismiss = { showAddDialog = false },
            onSave = {
                onSaveCustomer(it)
                showAddDialog = false
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomerProfileScreen(
    customer: CustomerEntity?,
    invoices: List<SalesInvoiceEntity>,
    payments: List<CustomerPaymentEntity>,
    ledger: List<CustomerLedgerEntryEntity>,
    reminders: List<RefillReminderEntity>,
    settings: PharmacySettingsEntity?,
    activeRole: String,
    onBack: () -> Unit,
    onSaveCustomer: (CustomerEntity) -> Unit,
    onDeleteOrDeactivate: (Long) -> Unit,
    onUpdateCreditLimit: (Long, Long) -> Unit,
    onRecordPayment: (Long, Long, String, String, String, List<InvoiceAllocationRequest>) -> Unit,
    onOpenInvoice: (Long) -> Unit
) {
    val context = LocalContext.current
    val sem = LocalSemanticColors.current
    var selectedTab by remember { mutableIntStateOf(0) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showPayDialog by remember { mutableStateOf(false) }
    var showLimitDialog by remember { mutableStateOf(false) }
    val pharmacyName = settings?.pharmacyName ?: "MediCare Pro Pharmacy"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(customer?.name ?: "Customer Profile") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (customer != null && !customer.isWalkIn && RolePermissions.canManageCustomers(activeRole)) {
                        IconButton(onClick = { showEditDialog = true }) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Edit Customer")
                        }
                        IconButton(onClick = { onDeleteOrDeactivate(customer.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete or deactivate")
                        }
                    }
                }
            )
        }
    ) { inner ->
        if (customer == null) {
            Column(Modifier.fillMaxSize().padding(inner), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Customer not found.")
            }
            return@Scaffold
        }

        val creditCheck = CustomerCreditEngine.evaluate(customer.outstandingBalancePaise, 0L, customer.creditLimitPaise)

        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(customer.name, style = MaterialTheme.typography.titleLarge)
                            Text(
                                "${Stage4Constants.customerTypeLabel(customer.customerType)} • ${customer.mobile.ifBlank { "No mobile" }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (customer.gstin.isNotBlank()) {
                                Text("GSTIN: ${customer.gstin}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                GstEngine.formatPaise(customer.outstandingBalancePaise),
                                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (customer.outstandingBalancePaise > 0L) sem.danger else sem.success
                            )
                            Text("Credit Limit: ${GstEngine.formatPaise(customer.creditLimitPaise)}", style = MaterialTheme.typography.labelSmall)
                        }
                    }

                    if (creditCheck.isExceeded) {
                        Surface(color = sem.dangerContainer, shape = RoundedCornerShape(10.dp), modifier = Modifier.fillMaxWidth()) {
                            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Warning, null, tint = sem.onDangerContainer, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(creditCheck.warningMessage ?: "Credit limit exceeded.", style = MaterialTheme.typography.bodySmall, color = sem.onDangerContainer)
                            }
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { Stage4ReportGenerator.dialNumber(context, customer.mobile) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Call, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Call")
                        }
                        OutlinedButton(
                            onClick = {
                                val msg = MessageTemplateBuilder.paymentReminderMessage(
                                    pharmacyName, customer.name, customer.outstandingBalancePaise
                                )
                                Stage4ReportGenerator.openWhatsAppChat(context, customer.mobile, msg)
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Chat, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WhatsApp")
                        }
                        Button(
                            onClick = { showPayDialog = true },
                            enabled = !customer.isWalkIn && RolePermissions.canCollectCustomerPayments(activeRole),
                            modifier = Modifier.weight(1f).testTag("collect_customer_payment_btn")
                        ) {
                            Text("Pay")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = {
                                val pdf = Stage4ReportGenerator.generateCustomerStatementPdf(context, settings, customer, ledger)
                                Stage4ReportGenerator.shareFile(context, pdf, "application/pdf", "Share Statement PDF")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Description, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Statement PDF")
                        }
                        if (RolePermissions.canEditCreditLimit(activeRole) && !customer.isWalkIn) {
                            OutlinedButton(onClick = { showLimitDialog = true }, modifier = Modifier.weight(1f)) {
                                Text("Credit Limit")
                            }
                        }
                    }
                }
            }

            TabRow(selectedTabIndex = selectedTab) {
                listOf("Ledger", "Sales (${invoices.size})", "Payments (${payments.size})", "Reminders").forEachIndexed { idx, label ->
                    Tab(selected = selectedTab == idx, onClick = { selectedTab = idx }, text = { Text(label, maxLines = 1) })
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when (selectedTab) {
                    0 -> {
                        if (ledger.isEmpty()) item { Text("No ledger entries yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(ledger, key = { it.id }) { e ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${e.entryType} • ${e.referenceNumber}", style = MaterialTheme.typography.titleSmall)
                                        Text("${PharmacyFormatters.formatDate(e.timestamp)} • ${e.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            if (e.debitPaise > 0) "Dr ${GstEngine.formatPaise(e.debitPaise)}" else "Cr ${GstEngine.formatPaise(e.creditPaise)}",
                                            color = if (e.debitPaise > 0) sem.warning else sem.success,
                                            style = MaterialTheme.typography.labelLarge
                                        )
                                        Text("Bal ${GstEngine.formatPaise(e.balanceAfterPaise)}", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                    }
                    1 -> {
                        if (invoices.isEmpty()) item { Text("No sales invoices linked yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(invoices, key = { it.id }) { inv ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().clickable { onOpenInvoice(inv.id) }
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(inv.invoiceNumber, style = MaterialTheme.typography.titleSmall)
                                        Text("${PharmacyFormatters.formatDate(inv.createdAt)} • ${inv.paymentStatus}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(GstEngine.formatPaise(inv.grandTotalPaise), style = MaterialTheme.typography.labelLarge)
                                        if (inv.balanceDuePaise > 0L) {
                                            Text("Due ${GstEngine.formatPaise(inv.balanceDuePaise)}", style = MaterialTheme.typography.labelSmall, color = sem.danger)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    2 -> {
                        if (payments.isEmpty()) item { Text("No customer payments recorded yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(payments, key = { it.id }) { pay ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text("${pay.paymentNumber} • ${pay.paymentMode}", style = MaterialTheme.typography.titleSmall)
                                        Text("${PharmacyFormatters.formatDate(pay.paymentDateMillis)}${if (pay.referenceNumber.isNotBlank()) " • Ref ${pay.referenceNumber}" else ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text(GstEngine.formatPaise(pay.amountPaise), style = MaterialTheme.typography.labelLarge, color = sem.success)
                                    IconButton(onClick = {
                                        val pdf = Stage4ReportGenerator.generateCustomerPaymentReceiptPdf(context, settings, customer, pay)
                                        Stage4ReportGenerator.shareFile(context, pdf, "application/pdf", "Share Payment Receipt")
                                    }) {
                                        Icon(Icons.Rounded.Share, contentDescription = "Share Receipt PDF")
                                    }
                                }
                            }
                        }
                    }
                    3 -> {
                        if (reminders.isEmpty()) item { Text("No refill reminders for this customer.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        items(reminders, key = { it.id }) { r ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.medicineName.ifBlank { "Prescription Refill" }, style = MaterialTheme.typography.titleSmall)
                                        Text("Due ${PharmacyFormatters.formatDate(r.reminderDateMillis)} • ${r.status}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    IconButton(onClick = {
                                        val msg = MessageTemplateBuilder.refillReminderMessage(pharmacyName, customer.name, r.medicineName, r.reminderDateMillis)
                                        Stage4ReportGenerator.openWhatsAppChat(context, customer.mobile, msg)
                                    }) {
                                        Icon(Icons.Rounded.Chat, contentDescription = "Share refill reminder")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        CustomerEditDialog(
            initial = customer,
            canEditCreditLimit = RolePermissions.canEditCreditLimit(activeRole),
            onDismiss = { showEditDialog = false },
            onSave = {
                onSaveCustomer(it)
                showEditDialog = false
            }
        )
    }
    if (showPayDialog && customer != null) {
        CustomerPaymentDialog(
            customer = customer,
            unpaidInvoices = invoices.filter { it.balanceDuePaise > 0L && it.status != "CANCELLED" },
            onDismiss = { showPayDialog = false },
            onConfirm = { amount, mode, ref, notes, allocs ->
                onRecordPayment(customer.id, amount, mode, ref, notes, allocs)
                showPayDialog = false
            }
        )
    }
    if (showLimitDialog && customer != null) {
        var text by remember { mutableStateOf(BigDecimal(customer.creditLimitPaise).divide(BigDecimal(100)).stripTrailingZeros().toPlainString()) }
        AlertDialog(
            onDismissRequest = { showLimitDialog = false },
            title = { Text("Update Credit Limit") },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    label = { Text("Credit Limit (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    val paise = text.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: customer.creditLimitPaise
                    onUpdateCreditLimit(customer.id, paise)
                    showLimitDialog = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showLimitDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverdueCustomersScreen(
    state: Stage4UiState,
    settings: PharmacySettingsEntity?,
    onBack: () -> Unit,
    onOpenCustomer: (Long) -> Unit
) {
    val context = LocalContext.current
    val sem = LocalSemanticColors.current
    val overdue = remember(state.customers) {
        state.customers.filter { !it.isWalkIn && it.outstandingBalancePaise > 0L }
            .sortedByDescending { it.outstandingBalancePaise }
    }
    val pharmacyName = settings?.pharmacyName ?: "MediCare Pro Pharmacy"

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Overdue Balances (${overdue.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                KpiCard(
                    label = "Total Overdue Receivable",
                    value = GstEngine.formatPaise(overdue.sumOf { it.outstandingBalancePaise }),
                    icon = Icons.Rounded.Payments,
                    accentColor = sem.danger,
                    accentContainer = sem.dangerContainer,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (overdue.isEmpty()) {
                item { Text("All customer accounts are settled!", color = sem.success) }
            }
            items(overdue, key = { it.id }) { cust ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { onOpenCustomer(cust.id) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(cust.name, style = MaterialTheme.typography.titleMedium)
                            Text("Due: ${GstEngine.formatPaise(cust.outstandingBalancePaise)} • Limit: ${GstEngine.formatPaise(cust.creditLimitPaise)}", style = MaterialTheme.typography.bodySmall, color = sem.danger)
                        }
                        IconButton(onClick = { Stage4ReportGenerator.dialNumber(context, cust.mobile) }) {
                            Icon(Icons.Rounded.Call, contentDescription = "Call customer")
                        }
                        IconButton(onClick = {
                            val msg = MessageTemplateBuilder.paymentReminderMessage(pharmacyName, cust.name, cust.outstandingBalancePaise)
                            Stage4ReportGenerator.openWhatsAppChat(context, cust.mobile, msg)
                        }) {
                            Icon(Icons.Rounded.Chat, contentDescription = "Send WhatsApp reminder")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerEditDialog(
    initial: CustomerEntity?,
    canEditCreditLimit: Boolean,
    onDismiss: () -> Unit,
    onSave: (CustomerEntity) -> Unit
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var mobile by remember { mutableStateOf(initial?.mobile ?: "") }
    var altMobile by remember { mutableStateOf(initial?.altMobile ?: "") }
    var email by remember { mutableStateOf(initial?.email ?: "") }
    var address by remember { mutableStateOf(initial?.address ?: "") }
    var city by remember { mutableStateOf(initial?.city ?: "") }
    var stateName by remember { mutableStateOf(initial?.stateName ?: "Maharashtra") }
    var pinCode by remember { mutableStateOf(initial?.pinCode ?: "") }
    var gstin by remember { mutableStateOf(initial?.gstin ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var type by remember { mutableStateOf(initial?.customerType ?: "REGULAR") }
    var limitText by remember {
        mutableStateOf(
            BigDecimal(initial?.creditLimitPaise ?: 500000L).divide(BigDecimal(100)).stripTrailingZeros().toPlainString()
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Add Customer" else "Edit Customer") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("Full Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile Number") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(altMobile, { altMobile = it }, label = { Text("Alternate Mobile") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(address, { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(city, { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(pinCode, { pinCode = it }, label = { Text("PIN") }, singleLine = true, modifier = Modifier.weight(1f))
                }
                OutlinedTextField(stateName, { stateName = it }, label = { Text("State") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(gstin, { gstin = it }, label = { Text("GSTIN (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (canEditCreditLimit) {
                    OutlinedTextField(limitText, { limitText = it }, label = { Text("Credit Limit (₹)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.CUSTOMER_TYPES.filter { it != "WALK_IN" }) { t ->
                        FilterChip(selected = type == t, onClick = { type = t }, label = { Text(Stage4Constants.customerTypeLabel(t)) })
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = name.isNotBlank(),
                onClick = {
                    val limitPaise = limitText.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: (initial?.creditLimitPaise ?: 500000L)
                    onSave(
                        (initial ?: CustomerEntity(name = name, mobile = mobile)).copy(
                            name = name.trim(),
                            mobile = mobile.trim(),
                            altMobile = altMobile.trim(),
                            email = email.trim(),
                            address = address.trim(),
                            city = city.trim(),
                            stateName = stateName.trim().ifBlank { "Maharashtra" },
                            pinCode = pinCode.trim(),
                            gstin = gstin.trim(),
                            customerType = type,
                            creditLimitPaise = limitPaise,
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun CustomerPaymentDialog(
    customer: CustomerEntity,
    unpaidInvoices: List<SalesInvoiceEntity>,
    onDismiss: () -> Unit,
    onConfirm: (Long, String, String, String, List<InvoiceAllocationRequest>) -> Unit
) {
    var amountText by remember {
        mutableStateOf(
            if (customer.outstandingBalancePaise > 0L) BigDecimal(customer.outstandingBalancePaise).divide(BigDecimal(100)).stripTrailingZeros().toPlainString()
            else ""
        )
    }
    var mode by remember { mutableStateOf("CASH") }
    var reference by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    val allocations = remember { mutableStateMapOf<Long, Boolean>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Collect Customer Payment") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoStatRow("Current Balance", GstEngine.formatPaise(customer.outstandingBalancePaise))
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = { Text("Amount Received (₹) *") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(Stage4Constants.CUSTOMER_PAYMENT_MODES) { m ->
                        FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.replace("_", " ")) })
                    }
                }
                OutlinedTextField(reference, { reference = it }, label = { Text("Reference / UTR No.") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                if (unpaidInvoices.isNotEmpty()) {
                    Text("Allocate to Unpaid Invoices", style = MaterialTheme.typography.labelLarge)
                    unpaidInvoices.forEach { inv ->
                        val checked = allocations[inv.id] ?: false
                        FilterChip(
                            selected = checked,
                            onClick = { allocations[inv.id] = !checked },
                            label = { Text("${inv.invoiceNumber} (Due ${GstEngine.formatPaise(inv.balanceDuePaise)})") }
                        )
                    }
                }
                OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val paise = amountText.toBigDecimalOrNull()?.let { GstEngine.toPaise(it) } ?: 0L
                    if (paise > 0L) {
                        var remaining = paise
                        val reqs = unpaidInvoices.filter { allocations[it.id] == true }.mapNotNull { inv ->
                            if (remaining <= 0L) null else {
                                val take = minOf(remaining, inv.balanceDuePaise)
                                remaining -= take
                                InvoiceAllocationRequest(inv.id, inv.invoiceNumber, take)
                            }
                        }
                        onConfirm(paise, mode, reference, notes, reqs)
                    }
                }
            ) { Text("Record Payment") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
