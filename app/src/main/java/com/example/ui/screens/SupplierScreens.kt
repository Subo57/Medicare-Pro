package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchasePaymentEntity
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierLedgerEntity
import com.example.domain.GstEngine
import com.example.domain.PharmacyConstants
import com.example.domain.PharmacyFormatters
import com.example.domain.Stage3Constants
import com.example.ui.components.SearchBarField
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierListScreen(
    suppliers: List<SupplierEntity>,
    onBack: () -> Unit,
    onSupplierClick: (Long) -> Unit,
    onSaveSupplier: (SupplierEntity) -> Unit
) {
    val sem = LocalSemanticColors.current
    var query by remember { mutableStateOf("") }
    var showForm by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<SupplierEntity?>(null) }

    val filtered = remember(suppliers, query) {
        suppliers.filter {
            query.isBlank() || it.name.contains(query, true) || it.mobile.contains(query, true) || it.city.contains(query, true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Suppliers (${suppliers.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = null; showForm = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add Supplier")
            }
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp)) {
            SearchBarField(query = query, onQueryChange = { query = it }, placeholder = "Search supplier name, mobile, city...")
            Spacer(Modifier.height(10.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 84.dp)) {
                items(filtered, key = { it.id }) { sup ->
                    Surface(
                        onClick = { onSupplierClick(sup.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(sup.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    if (!sup.isActive) StatusPill("INACTIVE", sem.warningContainer, sem.onWarningContainer)
                                }
                                Text("${sup.supplierType} • ${sup.city.ifBlank { sup.stateName }} • ${sup.mobile}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                if (sup.gstin.isNotBlank()) Text("GSTIN: ${sup.gstin}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(GstEngine.formatPaise(sup.currentBalancePaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = if (sup.currentBalancePaise > 0) sem.danger else sem.success)
                                Text(if (sup.currentBalancePaise > 0) "Payable" else if (sup.currentBalancePaise < 0) "Advance" else "Settled", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showForm) {
        SupplierFormDialog(existing = editing, onDismiss = { showForm = false }, onSave = { onSaveSupplier(it); showForm = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierFormDialog(
    existing: SupplierEntity?,
    onDismiss: () -> Unit,
    onSave: (SupplierEntity) -> Unit
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var company by remember { mutableStateOf(existing?.companyName ?: "") }
    var contact by remember { mutableStateOf(existing?.contactPerson ?: "") }
    var mobile by remember { mutableStateOf(existing?.mobile ?: "") }
    var altMobile by remember { mutableStateOf(existing?.altMobile ?: "") }
    var email by remember { mutableStateOf(existing?.email ?: "") }
    var address by remember { mutableStateOf(existing?.address ?: "") }
    var city by remember { mutableStateOf(existing?.city ?: "") }
    var state by remember { mutableStateOf(existing?.stateName ?: "Maharashtra") }
    var pinCode by remember { mutableStateOf(existing?.pinCode ?: "") }
    var gstin by remember { mutableStateOf(existing?.gstin ?: "") }
    var dl by remember { mutableStateOf(existing?.drugLicenseNo ?: "") }
    var type by remember { mutableStateOf(existing?.supplierType ?: "DISTRIBUTOR") }
    var openingBal by remember { mutableStateOf(existing?.let { GstEngine.fromPaise(it.openingBalancePaise).toPlainString() } ?: "0") }
    var terms by remember { mutableStateOf(existing?.paymentTermsDays?.toString() ?: "30") }
    var leadDays by remember { mutableStateOf(existing?.leadTimeDays?.toString() ?: "2") }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }
    var stateExpanded by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Supplier" else "Edit Supplier") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { OutlinedTextField(name, { name = it }, label = { Text("Supplier Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(company, { company = it }, label = { Text("Company Name") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(contact, { contact = it }, label = { Text("Contact Person") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(altMobile, { altMobile = it }, label = { Text("Alt Mobile") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item { OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(address, { address = it }, label = { Text("Address") }, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(city, { city = it }, label = { Text("City") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(pinCode, { pinCode = it }, label = { Text("PIN Code") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    ExposedDropdownMenuBox(expanded = stateExpanded, onExpandedChange = { stateExpanded = it }) {
                        OutlinedTextField(state, {}, readOnly = true, label = { Text("State") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(stateExpanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = stateExpanded, onDismissRequest = { stateExpanded = false }) {
                            PharmacyConstants.INDIAN_STATES.forEach { st ->
                                DropdownMenuItem(text = { Text(st) }, onClick = { state = st; stateExpanded = false })
                            }
                        }
                    }
                }
                item { OutlinedTextField(gstin, { gstin = it }, label = { Text("GSTIN") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(dl, { dl = it }, label = { Text("Drug License (20B/21B)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(openingBal, { openingBal = it }, label = { Text("Opening ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), enabled = existing == null, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(terms, { terms = it }, label = { Text("Terms (d)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(leadDays, { leadDays = it }, label = { Text("Lead (d)") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item { OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val openPaise = GstEngine.toPaise(openingBal.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                    onSave(
                        (existing ?: SupplierEntity(name = name.trim(), mobile = mobile.trim())).copy(
                            name = name.trim(),
                            companyName = company.trim(),
                            contactPerson = contact.trim(),
                            mobile = mobile.trim(),
                            altMobile = altMobile.trim(),
                            email = email.trim(),
                            address = address.trim(),
                            city = city.trim(),
                            stateName = state,
                            pinCode = pinCode.trim(),
                            gstin = gstin.trim(),
                            drugLicenseNo = dl.trim(),
                            supplierType = type,
                            openingBalancePaise = existing?.openingBalancePaise ?: openPaise,
                            paymentTermsDays = terms.toIntOrNull() ?: 30,
                            leadTimeDays = leadDays.toIntOrNull() ?: 2,
                            notes = notes.trim()
                        )
                    )
                },
                enabled = name.isNotBlank() && mobile.isNotBlank()
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierProfileScreen(
    supplier: SupplierEntity?,
    ledger: List<SupplierLedgerEntity>,
    purchases: List<PurchaseInvoiceFull>,
    payments: List<PurchasePaymentEntity>,
    onBack: () -> Unit,
    onEdit: (SupplierEntity) -> Unit,
    onDeleteOrDeactivate: (SupplierEntity) -> Unit,
    onReactivate: (SupplierEntity) -> Unit,
    onRecordPayment: (Long) -> Unit,
    onShareStatementPdf: (SupplierEntity, List<SupplierLedgerEntity>) -> Unit
) {
    val context = LocalContext.current
    val sem = LocalSemanticColors.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var showEdit by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(supplier?.name ?: "Supplier Profile", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (supplier != null) {
                        IconButton(onClick = { onShareStatementPdf(supplier, ledger) }) { Icon(Icons.Rounded.Share, contentDescription = "Share Statement") }
                        IconButton(onClick = { showEdit = true }) { Icon(Icons.Rounded.Edit, contentDescription = "Edit Supplier") }
                        IconButton(onClick = { onDeleteOrDeactivate(supplier) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete or Deactivate", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        if (supplier == null) {
            Box(modifier = Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                Text("Loading supplier...")
            }
            return@Scaffold
        }
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(supplier.companyName.ifBlank { supplier.name }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    Text("${supplier.contactPerson.ifBlank { "Contact N/A" }} • ${supplier.mobile} • ${supplier.stateName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                    Text("GSTIN: ${supplier.gstin.ifBlank { "—" }} • DL: ${supplier.drugLicenseNo.ifBlank { "—" }}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text("Outstanding Balance", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                            Text(GstEngine.formatPaise(supplier.currentBalancePaise), style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                        }
                        if (!supplier.isActive) {
                            OutlinedButton(onClick = { onReactivate(supplier) }) { Text("Reactivate", color = MaterialTheme.colorScheme.onPrimary) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${supplier.mobile}"))) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Call", color = MaterialTheme.colorScheme.onPrimary)
                        }
                        OutlinedButton(
                            onClick = {
                                val num = supplier.mobile.filter { it.isDigit() }.let { if (it.length == 10) "91$it" else it }
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$num"))) }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Chat, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WhatsApp", color = MaterialTheme.colorScheme.onPrimary)
                        }
                        Button(onClick = { onRecordPayment(supplier.id) }, modifier = Modifier.weight(1f)) {
                            Text("Pay")
                        }
                    }
                }
            }

            TabRow(selectedTabIndex = tabIndex) {
                Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Ledger (${ledger.size})") })
                Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Purchases (${purchases.size})") })
                Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Payments (${payments.size})") })
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                when (tabIndex) {
                    0 -> items(ledger, key = { it.id }) { e ->
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${e.entryType} • ${e.referenceNumber}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono))
                                    Text("${PharmacyFormatters.formatDate(e.timestamp)} • ${e.notes}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    if (e.creditPaise > 0) Text("+${GstEngine.formatPaise(e.creditPaise)}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono), color = sem.danger)
                                    if (e.debitPaise > 0) Text("-${GstEngine.formatPaise(e.debitPaise)}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono), color = sem.success)
                                    Text("Bal ${GstEngine.formatPaise(e.balanceAfterPaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    1 -> items(purchases, key = { it.invoice.id }) { pf ->
                        PurchaseInvoiceRowCard(full = pf, onClick = {})
                    }
                    else -> items(payments, key = { it.id }) { pay ->
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("${pay.paymentNumber} (${pay.paymentMode})", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono))
                                    Text("${PharmacyFormatters.formatDate(pay.paymentDateMillis)} • Ref ${pay.referenceNumber.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(GstEngine.formatPaise(pay.amountPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.success)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEdit && supplier != null) {
        SupplierFormDialog(existing = supplier, onDismiss = { showEdit = false }, onSave = { onEdit(it); showEdit = false })
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SupplierPaymentsScreen(
    suppliers: List<SupplierEntity>,
    purchases: List<PurchaseInvoiceFull>,
    payments: List<PurchasePaymentEntity>,
    initialSupplierId: Long? = null,
    onBack: () -> Unit,
    onRecordPayment: (supplierId: Long, amountPaise: Long, mode: String, ref: String, dateMillis: Long, notes: String, allocations: Map<Long, Long>) -> Unit,
    onExportReceiptPdf: (PurchasePaymentEntity, SupplierEntity?) -> Unit
) {
    val sem = LocalSemanticColors.current
    var selectedSupplier by remember(suppliers, initialSupplierId) {
        mutableStateOf(suppliers.firstOrNull { it.id == initialSupplierId } ?: suppliers.firstOrNull())
    }
    var supExpanded by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("UPI") }
    var refNo by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var selectedInvoiceIds by remember { mutableStateOf<Set<Long>>(emptySet()) }

    val openInvoices = remember(purchases, selectedSupplier) {
        purchases.filter { it.invoice.supplierId == selectedSupplier?.id && it.invoice.balanceDuePaise > 0 }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Supplier Payments", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Record Payment", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        ExposedDropdownMenuBox(expanded = supExpanded, onExpandedChange = { supExpanded = it }) {
                            OutlinedTextField(
                                value = selectedSupplier?.let { "${it.name} (Due ${GstEngine.formatPaise(it.currentBalancePaise)})" } ?: "Select supplier",
                                onValueChange = {}, readOnly = true, label = { Text("Supplier") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = supExpanded, onDismissRequest = { supExpanded = false }) {
                                suppliers.forEach { s ->
                                    DropdownMenuItem(text = { Text("${s.name} • ${GstEngine.formatPaise(s.currentBalancePaise)}") }, onClick = {
                                        selectedSupplier = s
                                        selectedInvoiceIds = emptySet()
                                        supExpanded = false
                                    })
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage3Constants.SUPPLIER_PAYMENT_MODES.forEach { m ->
                                FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.replace("_", " ")) })
                            }
                        }
                        OutlinedTextField(amountText, { amountText = it }, label = { Text("Amount (₹) *") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(refNo, { refNo = it }, label = { Text("UTR / Cheque / Ref #") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, singleLine = true, modifier = Modifier.fillMaxWidth())

                        if (openInvoices.isNotEmpty()) {
                            Text("Allocate to Open Invoices (optional)", style = MaterialTheme.typography.labelLarge)
                            openInvoices.forEach { pf ->
                                val inv = pf.invoice
                                val checked = inv.id in selectedInvoiceIds
                                FilterChip(
                                    selected = checked,
                                    onClick = {
                                        selectedInvoiceIds = if (checked) selectedInvoiceIds - inv.id else selectedInvoiceIds + inv.id
                                    },
                                    label = { Text("${inv.purchaseEntryNumber} • Due ${GstEngine.formatPaise(inv.balanceDuePaise)}") }
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val sup = selectedSupplier ?: return@Button
                                val amt = GstEngine.toPaise(amountText.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                                var remaining = amt
                                val allocMap = mutableMapOf<Long, Long>()
                                openInvoices.filter { it.invoice.id in selectedInvoiceIds }.forEach { pf ->
                                    if (remaining > 0) {
                                        val take = minOf(remaining, pf.invoice.balanceDuePaise)
                                        allocMap[pf.invoice.id] = take
                                        remaining -= take
                                    }
                                }
                                onRecordPayment(sup.id, amt, mode, refNo, System.currentTimeMillis(), notes, allocMap)
                                amountText = ""
                                refNo = ""
                                notes = ""
                                selectedInvoiceIds = emptySet()
                            },
                            enabled = selectedSupplier != null && (amountText.toDoubleOrNull() ?: 0.0) > 0.0,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Record Supplier Payment") }
                    }
                }
            }
            item { Text("Payment History (${payments.size})", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)) }
            items(payments, key = { it.id }) { pay ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${pay.paymentNumber} • ${pay.supplierName}", style = MaterialTheme.typography.labelLarge)
                            Text("${pay.paymentMode} • ${PharmacyFormatters.formatDate(pay.paymentDateMillis)} • Ref ${pay.referenceNumber.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(GstEngine.formatPaise(pay.amountPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.success)
                        IconButton(onClick = { onExportReceiptPdf(pay, suppliers.firstOrNull { it.id == pay.supplierId }) }) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Receipt PDF")
                        }
                    }
                }
            }
        }
    }
}
