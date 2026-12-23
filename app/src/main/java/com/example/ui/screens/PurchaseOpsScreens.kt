package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PictureAsPdf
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchaseOrderEntity
import com.example.data.local.PurchaseOrderFull
import com.example.data.local.PurchaseReturnEntity
import com.example.data.local.PurchaseReturnFull
import com.example.data.local.SupplierEntity
import com.example.data.repository.PoLineDraft
import com.example.data.repository.PurchaseReturnLineReq
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.Stage3Constants
import com.example.ui.components.SearchableMedicineField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PurchaseReturnsScreen(
    purchases: List<PurchaseInvoiceFull>,
    returns: List<PurchaseReturnFull>,
    initialPurchaseId: Long? = null,
    onBack: () -> Unit,
    onCreateReturn: (purchaseId: Long, reqs: List<PurchaseReturnLineReq>, reason: String, creditNoteRef: String, refundStatus: String, notes: String) -> Unit,
    onUpdateReturnStatus: (PurchaseReturnEntity, String, String) -> Unit,
    onExportDebitNotePdf: (PurchaseReturnFull) -> Unit
) {
    val sem = LocalSemanticColors.current
    var selectedPurchase by remember(purchases, initialPurchaseId) {
        mutableStateOf(purchases.firstOrNull { it.invoice.id == initialPurchaseId } ?: purchases.firstOrNull())
    }
    var purExpanded by remember { mutableStateOf(false) }
    var reason by remember { mutableStateOf(Stage3Constants.PURCHASE_RETURN_REASONS.first()) }
    var reasonExpanded by remember { mutableStateOf(false) }
    var creditNoteRef by remember { mutableStateOf("") }
    var refundStatus by remember { mutableStateOf("PENDING") }
    var notes by remember { mutableStateOf("") }
    var qtyMap by remember(selectedPurchase) { mutableStateOf<Map<Long, String>>(emptyMap()) }
    var editingReturn by remember { mutableStateOf<PurchaseReturnEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchase Returns", fontWeight = FontWeight.Bold) },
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
                        Text("Issue Debit Note / Return", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        ExposedDropdownMenuBox(expanded = purExpanded, onExpandedChange = { purExpanded = it }) {
                            OutlinedTextField(
                                value = selectedPurchase?.let { "${it.invoice.purchaseEntryNumber} • ${it.invoice.supplierName}" } ?: "No purchase invoices found",
                                onValueChange = {}, readOnly = true, label = { Text("Original Purchase Invoice") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(purExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = purExpanded, onDismissRequest = { purExpanded = false }) {
                                purchases.forEach { pf ->
                                    DropdownMenuItem(text = { Text("${pf.invoice.purchaseEntryNumber} • ${pf.invoice.supplierName}") }, onClick = {
                                        selectedPurchase = pf
                                        purExpanded = false
                                    })
                                }
                            }
                        }

                        selectedPurchase?.items?.forEach { item ->
                            val maxEligible = (item.quantity + item.freeQuantity - item.returnedQty).coerceAtLeast(0)
                            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.medicineName, style = MaterialTheme.typography.labelLarge)
                                    Text("Batch ${item.batchNumber} • Eligible: $maxEligible • Rate ${GstEngine.formatPaise(item.purchasePricePaise)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                OutlinedTextField(
                                    value = qtyMap[item.id] ?: "",
                                    onValueChange = { qtyMap = qtyMap + (item.id to it) },
                                    label = { Text("Ret") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    enabled = maxEligible > 0,
                                    modifier = Modifier.width(82.dp)
                                )
                            }
                        }

                        ExposedDropdownMenuBox(expanded = reasonExpanded, onExpandedChange = { reasonExpanded = it }) {
                            OutlinedTextField(
                                value = reason, onValueChange = {}, readOnly = true, label = { Text("Return Reason") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(reasonExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = reasonExpanded, onDismissRequest = { reasonExpanded = false }) {
                                Stage3Constants.PURCHASE_RETURN_REASONS.forEach { r ->
                                    DropdownMenuItem(text = { Text(r) }, onClick = { reason = r; reasonExpanded = false })
                                }
                            }
                        }
                        OutlinedTextField(creditNoteRef, { creditNoteRef = it }, label = { Text("Supplier Credit Note # (if received)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Stage3Constants.REFUND_STATUSES.forEach { st ->
                                FilterChip(selected = refundStatus == st, onClick = { refundStatus = st }, label = { Text(st.replace("_", " "), style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                        OutlinedTextField(notes, { notes = it }, label = { Text("Return Notes") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                val pur = selectedPurchase ?: return@Button
                                val reqs = qtyMap.mapNotNull { (itemId, qStr) ->
                                    val q = qStr.toIntOrNull() ?: 0
                                    if (q > 0) PurchaseReturnLineReq(itemId, q, reason) else null
                                }
                                onCreateReturn(pur.invoice.id, reqs, reason, creditNoteRef, refundStatus, notes)
                                qtyMap = emptyMap()
                                creditNoteRef = ""
                                notes = ""
                            },
                            enabled = selectedPurchase != null && qtyMap.values.any { (it.toIntOrNull() ?: 0) > 0 },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Generate Debit Note & Quarantine Returned Stock") }
                    }
                }
            }

            item { SectionHeader(title = "Purchase Returns (${returns.size})") }
            items(returns, key = { it.purchaseReturn.id }) { rf ->
                val r = rf.purchaseReturn
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("${r.debitNoteNumber} • ${r.supplierName}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono))
                                Text("Ref ${r.purchaseEntryNumber} • ${r.reason} • ${r.totalReturnedUnits} units", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("CN Ref: ${r.supplierCreditNoteRef.ifBlank { "Pending" }}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(GstEngine.formatPaise(r.totalReturnPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold), color = sem.warning)
                                StatusPill(r.refundStatus.replace("_", " "), sem.warningContainer, sem.onWarningContainer)
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { editingReturn = r }, modifier = Modifier.weight(1f)) { Text("Update CN Status") }
                            OutlinedButton(onClick = { onExportDebitNotePdf(rf) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                                Spacer(Modifier.width(4.dp))
                                Text("Debit Note PDF")
                            }
                        }
                    }
                }
            }
        }
    }

    editingReturn?.let { target ->
        var cn by remember { mutableStateOf(target.supplierCreditNoteRef) }
        var st by remember { mutableStateOf(target.refundStatus) }
        AlertDialog(
            onDismissRequest = { editingReturn = null },
            title = { Text("Update ${target.debitNoteNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(cn, { cn = it }, label = { Text("Supplier Credit Note Ref") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Stage3Constants.REFUND_STATUSES.forEach { opt ->
                        FilterChip(selected = st == opt, onClick = { st = opt }, label = { Text(opt.replace("_", " ")) })
                    }
                }
            },
            confirmButton = {
                Button(onClick = { onUpdateReturnStatus(target, cn, st); editingReturn = null }) { Text("Update") }
            },
            dismissButton = { TextButton(onClick = { editingReturn = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseOrdersScreen(
    orders: List<PurchaseOrderFull>,
    suppliers: List<SupplierEntity>,
    medicines: List<MedicineWithBatches>,
    onBack: () -> Unit,
    onCreatePo: (supplierId: Long, expectedDeliveryMillis: Long, lines: List<PoLineDraft>, notes: String) -> Unit,
    onUpdatePoStatus: (PurchaseOrderEntity, String, String?) -> Unit,
    onReceiveIntoPurchase: (Long) -> Unit
) {
    val sem = LocalSemanticColors.current
    var showCreate by remember { mutableStateOf(false) }
    var cancelTarget by remember { mutableStateOf<PurchaseOrderEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchase Orders (${orders.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showCreate = true }, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Rounded.Add, contentDescription = "Create PO")
            }
        }
    ) { inner ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (orders.isEmpty()) {
                item {
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Text("No purchase orders yet. Create a draft PO manually or from Reorder Management.", modifier = Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            } else {
                items(orders, key = { it.order.id }) { pf ->
                    val po = pf.order
                    val (bg, fg) = when (po.status) {
                        "RECEIVED" -> sem.successContainer to sem.onSuccessContainer
                        "CANCELLED" -> sem.dangerContainer to sem.onDangerContainer
                        "APPROVED", "SENT" -> sem.infoContainer to sem.onInfoContainer
                        else -> sem.warningContainer to sem.onWarningContainer
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(po.poNumber, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                StatusPill(po.status.replace("_", " "), bg, fg)
                            }
                            Text(po.supplierName, style = MaterialTheme.typography.bodyMedium)
                            Text("Est. ${GstEngine.formatPaise(po.estimatedTotalPaise)} • Delivery ${PharmacyFormatters.formatDate(po.expectedDeliveryMillis)} • ${pf.items.size} items", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            pf.items.forEach { item ->
                                Text("• ${item.medicineName}: ${item.receivedQty}/${item.requestedQty} received", style = MaterialTheme.typography.bodySmall)
                            }
                            if (po.cancelReason != null) {
                                Text("Cancelled: ${po.cancelReason}", style = MaterialTheme.typography.labelSmall, color = sem.danger)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (po.status == "DRAFT") {
                                    Button(onClick = { onUpdatePoStatus(po, "APPROVED", null) }, modifier = Modifier.weight(1f)) { Text("Approve") }
                                    OutlinedButton(onClick = { cancelTarget = po }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                                } else if (po.status == "APPROVED") {
                                    Button(onClick = { onUpdatePoStatus(po, "SENT", null) }, modifier = Modifier.weight(1f)) { Text("Mark Sent") }
                                    OutlinedButton(onClick = { onReceiveIntoPurchase(po.id) }, modifier = Modifier.weight(1f)) { Text("Receive") }
                                } else if (po.status in setOf("SENT", "PARTIAL_RECEIVED")) {
                                    Button(onClick = { onReceiveIntoPurchase(po.id) }, modifier = Modifier.weight(1f)) { Text("Receive Stock") }
                                    OutlinedButton(onClick = { cancelTarget = po }, modifier = Modifier.weight(1f)) { Text("Cancel") }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreatePoDialog(suppliers = suppliers, medicines = medicines, onDismiss = { showCreate = false }) { sid, delMillis, lines, notes ->
            onCreatePo(sid, delMillis, lines, notes)
            showCreate = false
        }
    }

    cancelTarget?.let { po ->
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { cancelTarget = null },
            title = { Text("Cancel ${po.poNumber}?") },
            text = { OutlinedTextField(reason, { reason = it }, label = { Text("Cancellation reason *") }, modifier = Modifier.fillMaxWidth()) },
            confirmButton = {
                Button(onClick = { onUpdatePoStatus(po, "CANCELLED", reason.trim()); cancelTarget = null }, enabled = reason.isNotBlank()) { Text("Confirm Cancel") }
            },
            dismissButton = { TextButton(onClick = { cancelTarget = null }) { Text("Keep PO") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CreatePoDialog(
    suppliers: List<SupplierEntity>,
    medicines: List<MedicineWithBatches>,
    onDismiss: () -> Unit,
    onCreate: (Long, Long, List<PoLineDraft>, String) -> Unit
) {
    var selectedSup by remember { mutableStateOf(suppliers.firstOrNull()) }
    var supExpanded by remember { mutableStateOf(false) }
    var selectedMed by remember { mutableStateOf(medicines.firstOrNull()) }
    var medExpanded by remember { mutableStateOf(false) }
    var reqQty by remember { mutableStateOf("50") }
    var expPrice by remember { mutableStateOf(selectedMed?.activeBatches?.firstOrNull()?.purchasePrice?.toString() ?: "20") }
    var delDate by remember { mutableStateOf(PharmacyFormatters.formatEditableDate(System.currentTimeMillis() + 86_400_000L * 3)) }
    var notes by remember { mutableStateOf("") }
    var draftLines by remember { mutableStateOf<List<PoLineDraft>>(emptyList()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Draft Purchase Order") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    ExposedDropdownMenuBox(expanded = supExpanded, onExpandedChange = { supExpanded = it }) {
                        OutlinedTextField(selectedSup?.name ?: "Select supplier", {}, readOnly = true, label = { Text("Supplier") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(supExpanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                        ExposedDropdownMenu(expanded = supExpanded, onDismissRequest = { supExpanded = false }) {
                            suppliers.forEach { s -> DropdownMenuItem(text = { Text(s.name) }, onClick = { selectedSup = s; supExpanded = false }) }
                        }
                    }
                }
                item {
                    SearchableMedicineField(
                        medicines = medicines,
                        selected = selectedMed,
                        label = "Medicine",
                        onSelect = { m ->
                            selectedMed = m
                            expPrice = m.activeBatches.firstOrNull()?.purchasePrice?.toString() ?: "20"
                        }
                    )
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(reqQty, { reqQty = it }, label = { Text("Qty") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(expPrice, { expPrice = it }, label = { Text("Rate ₹") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        Button(onClick = {
                            val m = selectedMed?.medicine ?: return@Button
                            draftLines = draftLines + PoLineDraft(
                                medicineId = m.id,
                                medicineName = m.name,
                                requestedQty = reqQty.toIntOrNull()?.coerceAtLeast(1) ?: 10,
                                expectedPricePaise = GstEngine.toPaise(expPrice.toBigDecimalOrNull() ?: BigDecimal.ZERO),
                                gstPercent = BigDecimal.valueOf(m.defaultGstPercent)
                            )
                        }) { Text("Add") }
                    }
                }
                items(draftLines) { l ->
                    Text("• ${l.medicineName}: ${l.requestedQty} @ ${GstEngine.formatPaise(l.expectedPricePaise)}", style = MaterialTheme.typography.bodySmall)
                }
                item { OutlinedTextField(delDate, { delDate = it }, label = { Text("Expected Delivery (DD/MM/YYYY)") }, singleLine = true, modifier = Modifier.fillMaxWidth()) }
                item { OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth()) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val sid = selectedSup?.id ?: return@Button
                    val del = PharmacyFormatters.parseMonthYearToMillis(delDate) ?: (System.currentTimeMillis() + 86_400_000L * 3)
                    onCreate(sid, del, draftLines, notes)
                },
                enabled = selectedSup != null && draftLines.isNotEmpty()
            ) { Text("Save Draft PO") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
