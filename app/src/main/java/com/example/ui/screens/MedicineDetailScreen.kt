package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.StockAuditLogEntity
import com.example.domain.PharmacyFormatters
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.InfoStatRow
import com.example.ui.components.ScheduleBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MedicineDetailScreen(
    mwb: MedicineWithBatches?,
    auditLogs: List<StockAuditLogEntity>,
    onBack: () -> Unit,
    onEditMedicine: (MedicineEntity) -> Unit,
    onDeleteMedicine: (MedicineWithBatches) -> Unit,
    onAddBatch: (MedicineEntity) -> Unit,
    onEditBatch: (MedicineEntity, MedicineBatchEntity) -> Unit,
    onAdjustBatch: (MedicineEntity, MedicineBatchEntity, String) -> Unit,
    onDeleteBatch: (String, MedicineBatchEntity) -> Unit
) {
    val sem = LocalSemanticColors.current
    var showDeleteMedicineDialog by remember { mutableStateOf(false) }
    var batchToDelete by remember { mutableStateOf<MedicineBatchEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = mwb?.medicine?.name ?: "Medicine Details",
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                actions = {
                    if (mwb != null) {
                        IconButton(
                            onClick = { onEditMedicine(mwb.medicine) },
                            modifier = Modifier.testTag("edit_medicine_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.cd_edit))
                        }
                        IconButton(
                            onClick = { showDeleteMedicineDialog = true },
                            modifier = Modifier.testTag("delete_medicine_button")
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.cd_delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { innerPadding ->
        if (mwb == null) {
            Box(
                modifier = Modifier.fillMaxSize().padding(innerPadding),
                contentAlignment = Alignment.Center
            ) {
                Text("Medicine record not found.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }

        val med = mwb.medicine
        val activeBatches = mwb.activeBatches

        Box(
            modifier = Modifier.fillMaxSize().padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header summary card
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ScheduleBadge(med.scheduleType)
                                StatusPill(
                                    text = med.category,
                                    containerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                                StatusPill(
                                    text = "GST ${med.defaultGstPercent.toInt()}%",
                                    containerColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.16f),
                                    contentColor = MaterialTheme.colorScheme.onPrimary,
                                    useMono = true
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = med.name,
                                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = med.genericName,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(14.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.12f))
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column {
                                    Text("Sellable Stock", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(
                                        "${mwb.sellableStock} units",
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                                    )
                                }
                                Column {
                                    Text("Active Batches", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(
                                        "${activeBatches.size}",
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Stock Value", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(
                                        PharmacyFormatters.formatInr(mwb.stockValuePurchase),
                                        style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                                    )
                                }
                            }
                        }
                    }
                }

                // Batch Management section
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Batches (${activeBatches.size})", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "Tracked separately by batch #, expiry & rate",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = { onAddBatch(med) },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("add_batch_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Add Batch")
                        }
                    }
                }

                if (activeBatches.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("No active batches recorded", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Add a batch with expiry date, purchase price, and MRP to track stock.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(activeBatches, key = { "batch_${it.id}" }) { batch ->
                        BatchDetailCard(
                            batch = batch,
                            onEdit = { onEditBatch(med, batch) },
                            onAdjust = { mode -> onAdjustBatch(med, batch, mode) },
                            onDelete = { batchToDelete = batch }
                        )
                    }
                }

                // Master Specifications
                item {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            SectionHeader(title = "Product Specifications")
                            Spacer(Modifier.height(6.dp))
                            InfoStatRow("Brand", med.brandName)
                            InfoStatRow("Manufacturer", med.manufacturer)
                            InfoStatRow("Composition", med.composition.ifBlank { "—" })
                            InfoStatRow("Strength / Form", "${med.strength} • ${med.dosageForm}")
                            InfoStatRow("Pack Size", med.packSize)
                            InfoStatRow("HSN Code", med.hsnCode)
                            InfoStatRow("Barcode / EAN", med.barcode.ifBlank { "—" })
                            InfoStatRow("Rack Number", med.rackNumber.ifBlank { "—" })
                            InfoStatRow("Min Stock Alert", "${med.minStockLevel} units")
                            InfoStatRow("Prescription", if (med.prescriptionRequired) "Required (Schedule ${med.scheduleType})" else "Not Required (OTC)")
                            if (med.notes.isNotBlank()) {
                                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                                Text("Notes", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Text(med.notes, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                // Audit trail for this medicine
                if (auditLogs.isNotEmpty()) {
                    item {
                        SectionHeader(title = "Audit History (${auditLogs.size})")
                    }
                    items(auditLogs.take(15), key = { "med_audit_${it.id}" }) { log ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${log.actionType.replace("_", " ")} • ${log.batchNumber}",
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                    Text(
                                        text = log.reason,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "${log.performedBy} • ${PharmacyFormatters.formatDateTime(log.timestamp)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (log.deltaQty != 0) {
                                    StatusPill(
                                        text = if (log.deltaQty > 0) "+${log.deltaQty}" else "${log.deltaQty}",
                                        containerColor = if (log.deltaQty > 0) sem.successContainer else sem.dangerContainer,
                                        contentColor = if (log.deltaQty > 0) sem.onSuccessContainer else sem.onDangerContainer,
                                        useMono = true
                                    )
                                }
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    if (showDeleteMedicineDialog && mwb != null) {
        ConfirmDeleteDialog(
            title = "Delete ${mwb.medicine.name}?",
            message = "This will remove the medicine and all ${mwb.activeBatches.size} associated batches. An audit entry will be preserved.",
            onConfirm = {
                showDeleteMedicineDialog = false
                onDeleteMedicine(mwb)
            },
            onDismiss = { showDeleteMedicineDialog = false }
        )
    }

    batchToDelete?.let { batch ->
        ConfirmDeleteDialog(
            title = "Delete Batch ${batch.batchNumber}?",
            message = "Remove batch ${batch.batchNumber} (${batch.availableStock} units)? This action is logged in the audit history.",
            onConfirm = {
                val target = batch
                batchToDelete = null
                if (mwb != null) onDeleteBatch(mwb.medicine.name, target)
            },
            onDismiss = { batchToDelete = null }
        )
    }
}

@Composable
private fun BatchDetailCard(
    batch: MedicineBatchEntity,
    onEdit: () -> Unit,
    onAdjust: (String) -> Unit,
    onDelete: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val days = PharmacyFormatters.daysUntil(batch.expiryDateMillis)
    val isExpired = days < 0
    val marginPct = if (batch.sellingPrice > 0) {
        ((batch.sellingPrice - batch.purchasePrice) / batch.sellingPrice) * 100.0
    } else 0.0

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isExpired) sem.danger.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = batch.batchNumber,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        ExpiryBadge(batch.expiryDateMillis)
                    }
                    Text(
                        text = "Exp: ${PharmacyFormatters.formatDate(batch.expiryDateMillis)} • ${batch.supplierName.ifBlank { "Supplier N/A" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "${batch.availableStock}",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isExpired) sem.danger else sem.success
                    )
                    Text("units", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (isExpired) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(sem.dangerContainer)
                        .padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, tint = sem.danger, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Blocked from sale — Expired ${-days} day${if (days == -1) "" else "s"} ago",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = sem.onDangerContainer
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MiniPriceCol("Purchase", PharmacyFormatters.formatInr(batch.purchasePrice, true))
                MiniPriceCol("MRP", PharmacyFormatters.formatInr(batch.mrp, true))
                MiniPriceCol("Selling", PharmacyFormatters.formatInr(batch.sellingPrice, true))
                MiniPriceCol("GST", "${batch.gstPercent.toInt()}%")
                MiniPriceCol("Margin", "${String.format("%.1f", marginPct)}%", valueColor = if (marginPct >= 0) sem.success else sem.danger)
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = { onAdjust(if (isExpired) "EXPIRED_DISPOSAL" else "ADD") },
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (isExpired) "Dispose / Return" else "Adjust Stock", style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = stringResource(R.string.cd_edit), modifier = Modifier.size(20.dp))
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete),
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun MiniPriceCol(
    label: String,
    value: String,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Column {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.SemiBold
            ),
            color = valueColor
        )
    }
}
