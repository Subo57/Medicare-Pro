package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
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
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BranchInventoryScreen(
    items: List<CrossBranchMedicineStock>,
    branches: List<BranchEntity>,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var query by remember { mutableStateOf("") }
    var branchFilterId by remember { mutableStateOf(0L) }
    val filtered = remember(items, query) {
        if (query.isBlank()) items
        else items.filter {
            it.medicineName.contains(query, ignoreCase = true) ||
                it.genericName.contains(query, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cross-Branch Inventory") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("branch_inv_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh stock")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search medicines across branches...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = branchFilterId == 0L, onClick = { branchFilterId = 0L }, label = { Text("All Branches") })
                branches.forEach { br ->
                    FilterChip(selected = branchFilterId == br.id, onClick = { branchFilterId = br.id }, label = { Text(br.branchCode) })
                }
            }
            LazyColumn(
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(filtered, key = { it.medicineId }, contentType = { "cross_branch_med" }) { med ->
                    val visibleBranches = remember(med.branchStocks, branchFilterId) {
                        if (branchFilterId == 0L) med.branchStocks else med.branchStocks.filter { it.branchId == branchFilterId }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(Modifier.weight(1f)) {
                                    Text(med.medicineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    Text(med.genericName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    "${med.totalSellableUnitsAcrossOrg} sellable",
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            visibleBranches.forEach { bs ->
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text(
                                        "${bs.branchCode} · Rack ${bs.rackLocation.ifBlank { "-" }}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "${bs.sellableUnits}/${bs.totalUnits} u · ${GstEngine.formatPaise(bs.valuationCostPaise)}",
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockTransferListScreen(
    transfers: List<StockTransferEntity>,
    branches: List<BranchEntity>,
    loadSellableBatches: suspend (Long) -> List<MedicineBatchEntity>,
    onCreateTransfer: (Long, Long, List<TransferItemInput>, String, Boolean) -> Unit,
    onOpenTransfer: (Long) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showCreate by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stock Transfers (${transfers.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("transfers_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreate = true },
                icon = { Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null) },
                text = { Text("New Transfer") },
                modifier = Modifier.testTag("new_transfer_fab")
            )
        },
        modifier = modifier
    ) { padding ->
        if (transfers.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No inter-branch transfers yet. Tap 'New Transfer' to move batches safely between branches.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(transfers, key = { it.id }) { t ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth().clickable { onOpenTransfer(t.id) }.testTag("transfer_card_${t.transferNumber}")
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(t.transferNumber, fontFamily = JetBrainsMono, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text(t.status, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                            Text("${t.sourceBranchCode} → ${t.destinationBranchCode} · ${t.totalItems} item(s)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Req: ${t.totalRequestedQty} · Disp: ${t.totalDispatchedQty} · Recv: ${t.totalReceivedQty} · Value: ${GstEngine.formatPaise(t.estimatedValuePaise)}",
                                fontFamily = JetBrainsMono,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreate) {
        CreateTransferDialog(
            branches = branches.filter { it.status == "ACTIVE" },
            loadSellableBatches = loadSellableBatches,
            onDismiss = { showCreate = false },
            onCreate = { src, dst, items, notes, submit ->
                onCreateTransfer(src, dst, items, notes, submit)
                showCreate = false
            }
        )
    }
}

@Composable
private fun CreateTransferDialog(
    branches: List<BranchEntity>,
    loadSellableBatches: suspend (Long) -> List<MedicineBatchEntity>,
    onDismiss: () -> Unit,
    onCreate: (Long, Long, List<TransferItemInput>, String, Boolean) -> Unit
) {
    var srcId by remember { mutableStateOf(branches.firstOrNull()?.id ?: 1L) }
    var dstId by remember { mutableStateOf(branches.getOrNull(1)?.id ?: branches.firstOrNull()?.id ?: 1L) }
    var availableBatches by remember { mutableStateOf<List<MedicineBatchEntity>>(emptyList()) }
    var selectedBatchId by remember { mutableStateOf<Long?>(null) }
    var qtyText by remember { mutableStateOf("1") }
    var notes by remember { mutableStateOf("") }

    LaunchedEffect(srcId) {
        availableBatches = loadSellableBatches(srcId)
        selectedBatchId = availableBatches.firstOrNull()?.id
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Inter-Branch Transfer") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (branches.size < 2) {
                    Text(
                        "Add at least 2 active branches before creating a stock transfer.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Text("Source Branch", style = MaterialTheme.typography.labelSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    branches.forEach { br ->
                        FilterChip(selected = srcId == br.id, onClick = { srcId = br.id }, label = { Text(br.branchCode) })
                    }
                }
                Text("Destination Branch", style = MaterialTheme.typography.labelSmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    branches.forEach { br ->
                        FilterChip(selected = dstId == br.id, onClick = { dstId = br.id }, label = { Text(br.branchCode) })
                    }
                }
                Text("Select Sellable Batch (FEFO)", style = MaterialTheme.typography.labelSmall)
                if (availableBatches.isEmpty()) {
                    Text("No sellable batches in selected source branch.", style = MaterialTheme.typography.bodySmall)
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        availableBatches.take(5).forEach { b ->
                            val free = (b.availableStock - b.reservedQty).coerceAtLeast(0)
                            FilterChip(
                                selected = selectedBatchId == b.id,
                                onClick = { selectedBatchId = b.id },
                                label = { Text("${b.batchNumber} ($free avail)") },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = qtyText,
                    onValueChange = { qtyText = it.filter(Char::isDigit) },
                    label = { Text("Transfer Quantity") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("transfer_qty_input")
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes / Reason") },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = branches.size >= 2 && srcId != dstId && selectedBatchId != null && (qtyText.toIntOrNull() ?: 0) > 0,
                onClick = {
                    val bId = selectedBatchId ?: return@Button
                    val q = qtyText.toIntOrNull() ?: return@Button
                    onCreate(srcId, dstId, listOf(TransferItemInput(bId, q)), notes, true)
                },
                modifier = Modifier.testTag("submit_transfer_btn")
            ) { Text("Submit Request") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockTransferDetailScreen(
    transfer: StockTransferEntity?,
    items: List<StockTransferItemEntity>,
    approvals: List<StockTransferApprovalEntity>,
    onSubmit: () -> Unit,
    onApprove: () -> Unit,
    onReject: (String) -> Unit,
    onCancel: (String) -> Unit,
    onDispatch: () -> Unit,
    onReceive: (List<TransferReceiveInput>) -> Unit,
    onExportPdf: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    var showReceiveDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(transfer?.transferNumber ?: "Transfer Detail") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("transfer_detail_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (transfer != null) {
                        IconButton(onClick = onExportPdf, modifier = Modifier.testTag("transfer_pdf_btn")) {
                            Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Export Transfer PDF")
                        }
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        if (transfer == null) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                Text("Transfer record not found.")
            }
            return@Scaffold
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${transfer.sourceBranchName} → ${transfer.destinationBranchName}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        Text("Status: ${transfer.status}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                        Text(
                            "Requested: ${transfer.totalRequestedQty} · Dispatched: ${transfer.totalDispatchedQty} · Received: ${transfer.totalReceivedQty} · Dmg/Miss: ${transfer.totalDamagedOrMissingQty}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (transfer.notes.isNotBlank()) {
                            Text("Notes: ${transfer.notes}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            // Workflow action bar
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (transfer.status) {
                        "DRAFT" -> {
                            Button(onClick = onSubmit, modifier = Modifier.heightIn(min = 48.dp)) { Text("Submit") }
                            OutlinedButton(onClick = { onCancel("Cancelled by user") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                        }
                        "REQUESTED" -> {
                            Button(onClick = onApprove, modifier = Modifier.heightIn(min = 48.dp).testTag("approve_transfer_btn")) { Text("Approve") }
                            OutlinedButton(onClick = { onReject("Insufficient priority") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Reject") }
                            OutlinedButton(onClick = { onCancel("Cancelled") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                        }
                        "APPROVED" -> {
                            Button(onClick = onDispatch, modifier = Modifier.heightIn(min = 48.dp).testTag("dispatch_transfer_btn")) { Text("Dispatch Stock") }
                            OutlinedButton(onClick = { onCancel("Cancelled pre-dispatch") }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Cancel") }
                        }
                        "DISPATCHED", "PARTIALLY_RECEIVED" -> {
                            Button(onClick = { showReceiveDialog = true }, modifier = Modifier.heightIn(min = 48.dp).testTag("receive_transfer_btn")) { Text("Confirm Receipt") }
                        }
                        "RECEIVED" -> {
                            Text("Transfer fully received.", color = sem.success, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            item { Text("Batches (${items.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(items, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(item.medicineName, style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Batch: ${item.batchNumber} · Exp: ${PharmacyFormatters.formatDate(item.expiryDateMillis)}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            "Req: ${item.requestedQty} · Disp: ${item.dispatchedQty} · Recv: ${item.receivedQty} · Dmg/Miss: ${item.damagedOrMissingQty}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            item { Text("Approval & Audit History", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(approvals, key = { it.id }) { log ->
                Text(
                    "${log.action} · ${log.actorName} (${log.actorRole}) · ${PharmacyFormatters.formatDateTime(log.timestamp)}\n${log.comment}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showReceiveDialog && transfer != null) {
        val pendingItems = items.filter { (it.receivedQty + it.damagedOrMissingQty) < it.dispatchedQty }
        val goodMap = remember(pendingItems) { mutableStateMapOf<Long, String>().apply { pendingItems.forEach { put(it.id, (it.dispatchedQty - it.receivedQty - it.damagedOrMissingQty).toString()) } } }
        val dmgMap = remember(pendingItems) { mutableStateMapOf<Long, String>().apply { pendingItems.forEach { put(it.id, "0") } } }
        AlertDialog(
            onDismissRequest = { showReceiveDialog = false },
            title = { Text("Receive Stock at ${transfer.destinationBranchCode}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pendingItems.forEach { item ->
                        Text("${item.medicineName} (${item.batchNumber})", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = goodMap[item.id] ?: "0",
                                onValueChange = { goodMap[item.id] = it.filter(Char::isDigit) },
                                label = { Text("Good Qty") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = dmgMap[item.id] ?: "0",
                                onValueChange = { dmgMap[item.id] = it.filter(Char::isDigit) },
                                label = { Text("Dmg/Miss") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    val inputs = pendingItems.map { item ->
                        TransferReceiveInput(
                            transferItemId = item.id,
                            receivedGoodQty = goodMap[item.id]?.toIntOrNull() ?: 0,
                            damagedOrMissingQty = dmgMap[item.id]?.toIntOrNull() ?: 0
                        )
                    }
                    onReceive(inputs)
                    showReceiveDialog = false
                }) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { showReceiveDialog = false }) { Text("Cancel") } }
        )
    }
}
