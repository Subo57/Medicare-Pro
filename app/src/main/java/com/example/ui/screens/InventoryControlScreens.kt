package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.ReorderSuggestionEntity
import com.example.data.local.StockAdjustmentEntity
import com.example.data.local.StockMovementEntity
import com.example.data.repository.PoLineDraft
import com.example.domain.DetailedExpiryBucket
import com.example.domain.ExpiryClassifier
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.Stage3Constants
import com.example.ui.components.SearchBarField
import com.example.ui.components.SearchableMedicineField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchManagementScreen(
    medicines: List<MedicineWithBatches>,
    allBatches: List<MedicineBatchEntity>,
    movements: List<StockMovementEntity>,
    onBack: () -> Unit,
    onUpdateBatchStatus: (batchId: Long, medName: String, status: String, reason: String) -> Unit,
    onOpenAdjustments: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val medNames = remember(medicines) { medicines.associate { it.medicine.id to "${it.medicine.name} (${it.medicine.brandName})" } }
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    var statusTarget by remember { mutableStateOf<MedicineBatchEntity?>(null) }

    val enriched = remember(allBatches, query, statusFilter, medNames) {
        allBatches.map { b ->
            val derived = ExpiryClassifier.deriveBatchStatus(b)
            b to derived
        }.filter { (b, st) ->
            val medName = medNames[b.medicineId] ?: ""
            val qMatch = query.isBlank() ||
                medName.contains(query, true) ||
                b.batchNumber.contains(query, true) ||
                b.supplierName.contains(query, true)
            val sMatch = statusFilter == "ALL" || st == statusFilter
            qMatch && sMatch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Batch Management (${allBatches.size})", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp)) {
            SearchBarField(query = query, onQueryChange = { query = it }, placeholder = "Search medicine, batch #, supplier...")
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()).padding(vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                (listOf("ALL") + Stage3Constants.BATCH_STATUSES).forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st.replace("_", " "), style = MaterialTheme.typography.labelSmall) })
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(enriched, key = { it.first.id }) { (b, derived) ->
                    val (bg, fg) = when (derived) {
                        "AVAILABLE" -> sem.successContainer to sem.onSuccessContainer
                        "NEAR_EXPIRY", "LOW_STOCK" -> sem.warningContainer to sem.onWarningContainer
                        else -> sem.dangerContainer to sem.onDangerContainer
                    }
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(medNames[b.medicineId] ?: "Medicine #${b.medicineId}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
                                StatusPill(derived.replace("_", " "), bg, fg)
                            }
                            Text("Batch ${b.batchNumber} • MFG ${PharmacyFormatters.formatMonthYear(b.manufacturingDateMillis)} • EXP ${PharmacyFormatters.formatDate(b.expiryDateMillis)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Supplier: ${b.supplierName.ifBlank { "—" }} • Qty ${b.availableStock} (Free ${b.freeQuantity}, Reserved ${b.reservedQty})", style = MaterialTheme.typography.bodySmall)
                            Text("Cost ${PharmacyFormatters.formatInr(b.purchasePrice, true)} • MRP ${PharmacyFormatters.formatInr(b.mrp, true)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                OutlinedButton(onClick = { statusTarget = b }, modifier = Modifier.weight(1f)) { Text("Quarantine / Status") }
                                OutlinedButton(onClick = onOpenAdjustments, modifier = Modifier.weight(1f)) { Text("Adjust Stock") }
                            }
                        }
                    }
                }
                if (movements.isNotEmpty()) {
                    item { SectionHeader(title = "Recent Stock Movements") }
                    items(movements.take(15), key = { "mv_${it.id}" }) { mv ->
                        Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(10.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mv.movementType} • ${mv.batchNumber}", style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono))
                                    Text("${mv.referenceNumber} • ${mv.notes}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text("${mv.beforeQty}→${mv.afterQty}", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }
        }
    }

    statusTarget?.let { b ->
        var chosen by remember { mutableStateOf(b.batchStatus) }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { statusTarget = null },
            title = { Text("Update Status: ${b.batchNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Expired, Quarantined, Damaged, and Returned batches are automatically blocked from sales.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf("AVAILABLE", "QUARANTINED", "DAMAGED", "RETURNED").forEach { opt ->
                        FilterChip(selected = chosen == opt, onClick = { chosen = opt }, label = { Text(opt) })
                    }
                    OutlinedTextField(reason, { reason = it }, label = { Text("Reason *") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateBatchStatus(b.id, medNames[b.medicineId] ?: "Medicine", chosen, reason.trim())
                        statusTarget = null
                    },
                    enabled = reason.isNotBlank()
                ) { Text("Apply Status") }
            },
            dismissButton = { TextButton(onClick = { statusTarget = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StockAdjustmentsScreen(
    medicines: List<MedicineWithBatches>,
    adjustments: List<StockAdjustmentEntity>,
    onBack: () -> Unit,
    onRecordAdjustment: (batchId: Long, medName: String, type: String, adjustedQty: Int, reason: String, notes: String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var medExpanded by remember { mutableStateOf(false) }
    var selectedMed by remember { mutableStateOf(medicines.firstOrNull()) }
    var selectedBatch by remember(selectedMed) { mutableStateOf(selectedMed?.activeBatches?.firstOrNull()) }
    var batchExpanded by remember { mutableStateOf(false) }
    var adjType by remember { mutableStateOf("PHYSICAL_COUNT") }
    var newQtyText by remember(selectedBatch) { mutableStateOf(selectedBatch?.availableStock?.toString() ?: "0") }
    var reason by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Stock Adjustments", fontWeight = FontWeight.Bold) },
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
                        Text("Record Authorized Adjustment", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        SearchableMedicineField(
                            medicines = medicines,
                            selected = selectedMed,
                            label = "Medicine",
                            onSelect = { m -> selectedMed = m }
                        )
                        ExposedDropdownMenuBox(expanded = batchExpanded, onExpandedChange = { batchExpanded = it }) {
                            OutlinedTextField(selectedBatch?.let { "${it.batchNumber} (Current: ${it.availableStock})" } ?: "No active batches", {}, readOnly = true, label = { Text("Batch") }, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(batchExpanded) }, modifier = Modifier.menuAnchor().fillMaxWidth())
                            ExposedDropdownMenu(expanded = batchExpanded, onDismissRequest = { batchExpanded = false }) {
                                selectedMed?.activeBatches?.forEach { b ->
                                    DropdownMenuItem(text = { Text("${b.batchNumber} • Qty ${b.availableStock}") }, onClick = { selectedBatch = b; batchExpanded = false })
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Stage3Constants.ADJUSTMENT_TYPES.forEach { t ->
                                FilterChip(selected = adjType == t, onClick = { adjType = t }, label = { Text(t.replace("_", " "), style = MaterialTheme.typography.labelSmall) })
                            }
                        }
                        val prev = selectedBatch?.availableStock ?: 0
                        val next = newQtyText.toIntOrNull() ?: prev
                        OutlinedTextField(newQtyText, { newQtyText = it }, label = { Text("Adjusted Qty (Prev: $prev, Δ ${next - prev})") }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(reason, { reason = it }, label = { Text("Mandatory Reason *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        OutlinedTextField(notes, { notes = it }, label = { Text("Notes") }, modifier = Modifier.fillMaxWidth())
                        Button(
                            onClick = {
                                val b = selectedBatch ?: return@Button
                                val m = selectedMed?.medicine ?: return@Button
                                onRecordAdjustment(b.id, m.name, adjType, next.coerceAtLeast(0), reason.trim(), notes.trim())
                                reason = ""
                                notes = ""
                            },
                            enabled = selectedBatch != null && reason.isNotBlank(),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Save Adjustment & Log Movement") }
                    }
                }
            }
            item { SectionHeader(title = "Adjustment History (${adjustments.size})") }
            items(adjustments, key = { it.id }) { a ->
                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${a.medicineName} (${a.batchNumber})", style = MaterialTheme.typography.labelLarge)
                            Text("${a.adjustmentType} • ${a.reason}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${a.authorizedBy} • ${PharmacyFormatters.formatDateTime(a.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        StatusPill("${a.previousQty}→${a.adjustedQty}", if (a.qtyDelta >= 0) sem.successContainer else sem.dangerContainer, if (a.qtyDelta >= 0) sem.onSuccessContainer else sem.onDangerContainer, useMono = true)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReorderManagementScreen(
    medicines: List<MedicineWithBatches>,
    suggestions: List<ReorderSuggestionEntity>,
    onBack: () -> Unit,
    onRefreshSuggestions: () -> Unit,
    onCreateDraftPo: (supplierId: Long, expectedDeliveryMillis: Long, lines: List<PoLineDraft>, notes: String) -> Unit,
    onDismissSuggestion: (Long) -> Unit
) {
    val sem = LocalSemanticColors.current
    val lowOrOut = remember(medicines) {
        medicines.filter { it.sellableStock <= it.medicine.minStockLevel }.sortedBy { it.sellableStock }
    }
    var tab by remember { mutableIntStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Low Stock & Reorder", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = { IconButton(onClick = onRefreshSuggestions) { Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Suggestions") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = tab) {
                Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("Suggestions (${suggestions.count { it.status == "OPEN" }})") })
                Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("Low/Out (${lowOrOut.size})") })
            }
            LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (tab == 0) {
                    val open = suggestions.filter { it.status == "OPEN" }
                    if (open.isEmpty()) {
                        item {
                            Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("No open reorder suggestions", style = MaterialTheme.typography.titleSmall)
                                    Spacer(Modifier.height(6.dp))
                                    Button(onClick = onRefreshSuggestions) { Text("Calculate Reorder Needs") }
                                }
                            }
                        }
                    } else {
                        items(open, key = { it.id }) { s ->
                            Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(s.medicineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                        StatusPill("Order ${s.suggestedQty}", sem.warningContainer, sem.onWarningContainer, useMono = true)
                                    }
                                    Text("Stock ${s.currentStock} / Min ${s.minStock} / Max ${s.maxStock} • Avg ${s.avgDailySales}/day • Pending PO ${s.pendingPoQty}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text("Suggested Supplier: ${s.suggestedSupplierName.ifBlank { "Assign manually" }}", style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 6.dp)) {
                                        Button(
                                            onClick = {
                                                val supId = s.suggestedSupplierId ?: return@Button
                                                val med = medicines.firstOrNull { it.medicine.id == s.medicineId }
                                                val price = GstEngine.toPaise(BigDecimal.valueOf(med?.activeBatches?.firstOrNull()?.purchasePrice ?: 20.0))
                                                onCreateDraftPo(
                                                    supId,
                                                    System.currentTimeMillis() + 86_400_000L * 3,
                                                    listOf(PoLineDraft(s.medicineId, s.medicineName, s.suggestedQty, price, BigDecimal.valueOf(med?.medicine?.defaultGstPercent ?: 12.0))),
                                                    "Generated from Reorder Suggestion (manual user approval required)"
                                                )
                                            },
                                            enabled = s.suggestedSupplierId != null,
                                            modifier = Modifier.weight(1f)
                                        ) { Text("Create Draft PO") }
                                        OutlinedButton(onClick = { onDismissSuggestion(s.medicineId) }) { Text("Dismiss") }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    items(lowOrOut, key = { it.medicine.id }) { mwb ->
                        val isOut = mwb.sellableStock <= 0
                        Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Column {
                                    Text(mwb.medicine.name, style = MaterialTheme.typography.titleSmall)
                                    Text("Min ${mwb.medicine.minStockLevel} • Max ${mwb.medicine.preferredMaxStock}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                StatusPill(if (isOut) "OUT (0)" else "LOW (${mwb.sellableStock})", if (isOut) sem.dangerContainer else sem.warningContainer, if (isOut) sem.onDangerContainer else sem.onWarningContainer, useMono = true)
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
fun ExpiryIntelligenceScreen(
    medicines: List<MedicineWithBatches>,
    onBack: () -> Unit,
    onDisposeOrQuarantine: (batchId: Long, medName: String, disposition: String, reason: String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var selectedBucket by remember { mutableStateOf<DetailedExpiryBucket?>(null) }
    var viewTab by remember { mutableIntStateOf(0) } // 0=Buckets, 1=Calendar
    var actionTarget by remember { mutableStateOf<Pair<MedicineWithBatches, com.example.data.local.MedicineBatchEntity>?>(null) }

    val items = remember(medicines) {
        medicines.flatMap { mwb ->
            mwb.activeBatches.filter { it.availableStock > 0 }.map { b ->
                Triple(mwb, b, ExpiryClassifier.classify(b.expiryDateMillis))
            }
        }.sortedBy { it.second.expiryDateMillis }
    }
    val filtered = remember(items, selectedBucket) {
        selectedBucket?.let { b -> items.filter { it.third == b } } ?: items
    }
    val monthFormatter = remember { SimpleDateFormat("MMMM yyyy", Locale.ENGLISH) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Expiry Intelligence", fontWeight = FontWeight.Bold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner)) {
            TabRow(selectedTabIndex = viewTab) {
                Tab(selected = viewTab == 0, onClick = { viewTab = 0 }, text = { Text("7-Tier Buckets") })
                Tab(selected = viewTab == 1, onClick = { viewTab = 1 }, text = { Text("Expiry Calendar") })
            }
            if (viewTab == 0) {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(selected = selectedBucket == null, onClick = { selectedBucket = null }, label = { Text("All (${items.size})") })
                    DetailedExpiryBucket.entries.filter { it != DetailedExpiryBucket.SAFE }.forEach { b ->
                        val count = items.count { it.third == b }
                        FilterChip(selected = selectedBucket == b, onClick = { selectedBucket = b }, label = { Text("${b.shortLabel} ($count)") })
                    }
                }
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(filtered, key = { it.second.id }) { (mwb, b, bucket) ->
                        val costVal = b.availableStock * b.purchasePrice
                        Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                    Text("${mwb.medicine.name} • ${b.batchNumber}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                    StatusPill(bucket.shortLabel, if (bucket == DetailedExpiryBucket.EXPIRED) sem.dangerContainer else sem.warningContainer, if (bucket == DetailedExpiryBucket.EXPIRED) sem.onDangerContainer else sem.onWarningContainer)
                                }
                                Text("Exp ${PharmacyFormatters.formatDate(b.expiryDateMillis)} • Qty ${b.availableStock} • Supplier ${b.supplierName.ifBlank { "—" }}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Cost Value ${PharmacyFormatters.formatInr(costVal, true)} • MRP ${PharmacyFormatters.formatInr(b.mrp, true)} • Status ${b.batchStatus}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
                                    OutlinedButton(onClick = { actionTarget = mwb to b }, modifier = Modifier.weight(1f)) { Text("Quarantine / Return / Dispose") }
                                }
                            }
                        }
                    }
                }
            } else {
                val grouped = remember(items) { items.groupBy { monthFormatter.format(Date(it.second.expiryDateMillis)) } }
                LazyColumn(modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    grouped.forEach { (month, list) ->
                        item(key = "hdr_$month") {
                            SectionHeader(title = "$month (${list.size} batches)", subtitle = "Est. Cost ${PharmacyFormatters.formatInr(list.sumOf { it.second.availableStock * it.second.purchasePrice })}")
                        }
                        items(list, key = { "cal_${it.second.id}" }) { (mwb, b, _) ->
                            Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                                Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column {
                                        Text("${mwb.medicine.name} (${b.batchNumber})", style = MaterialTheme.typography.labelLarge)
                                        Text("Exp ${PharmacyFormatters.formatDate(b.expiryDateMillis)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Text("${b.availableStock} units", style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    actionTarget?.let { (mwb, b) ->
        var disposition by remember { mutableStateOf("QUARANTINED") }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { actionTarget = null },
            title = { Text("Expiry Action: ${b.batchNumber}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("QUARANTINED", "SUPPLIER_RETURN", "DISPOSED").forEach { d ->
                        FilterChip(selected = disposition == d, onClick = { disposition = d }, label = { Text(d.replace("_", " ")) })
                    }
                    OutlinedTextField(reason, { reason = it }, label = { Text("Authorization Reason *") }, modifier = Modifier.fillMaxWidth())
                }
            },
            confirmButton = {
                Button(onClick = { onDisposeOrQuarantine(b.id, mwb.medicine.name, disposition, reason.trim()); actionTarget = null }, enabled = reason.isNotBlank()) { Text("Confirm") }
            },
            dismissButton = { TextButton(onClick = { actionTarget = null }) { Text("Cancel") } }
        )
    }
}
