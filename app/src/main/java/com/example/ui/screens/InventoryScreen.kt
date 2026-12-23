package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MedicineWithBatches
import com.example.domain.PharmacyFormatters
import com.example.ui.components.DotSeparator
import com.example.ui.components.EmptyInventoryState
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.ScheduleBadge
import com.example.ui.components.SearchBarField
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.InventoryFilterMode
import com.example.viewmodel.PharmacyUiState

@Composable
fun InventoryScreen(
    uiState: PharmacyUiState,
    onSearchChange: (String) -> Unit,
    onCategorySelect: (String) -> Unit,
    onFilterModeSelect: (InventoryFilterMode) -> Unit,
    onClearFilters: () -> Unit,
    onAddMedicineClick: () -> Unit,
    onMedicineClick: (Long) -> Unit,
    onExportCsv: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val s = uiState.strings
    val itemsList = uiState.filteredMedicines
    val hasActiveFilter = uiState.searchQuery.isNotBlank() ||
        uiState.selectedCategory != "All" ||
        uiState.filterMode != InventoryFilterMode.ALL

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
        ) {
            // Top bar header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("inventory_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.navInventory,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "${uiState.summary.totalMedicines} medicines • ${uiState.summary.totalActiveBatches} separate batches",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = onExportCsv,
                    modifier = Modifier.testTag("inventory_export_csv_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.cd_export_csv),
                        tint = MaterialTheme.colorScheme.secondary
                    )
                }
            }

            // Search bar
            SearchBarField(
                query = uiState.searchQuery,
                onQueryChange = onSearchChange,
                placeholder = s.searchHint,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            // Status Filter Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                InventoryFilterMode.entries.forEach { mode ->
                    FilterChip(
                        selected = uiState.filterMode == mode,
                        onClick = { onFilterModeSelect(mode) },
                        label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            // Category Filter Chips
            if (uiState.categories.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    uiState.categories.forEach { cat ->
                        FilterChip(
                            selected = uiState.selectedCategory == cat,
                            onClick = { onCategorySelect(cat) },
                            label = {
                                Text(
                                    if (cat == "All") s.allCategories else cat,
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        )
                    }
                }
            }

            // Stock Valuation Summary Ribbon
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Showing ${itemsList.size} of ${uiState.allMedicines.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val totalPurchaseValue = remember(itemsList) { itemsList.sumOf { it.stockValuePurchase } }
                        Text(
                            text = "Cost ${PharmacyFormatters.formatInr(totalPurchaseValue)}",
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    if (hasActiveFilter) {
                        TextButton(onClick = onClearFilters) {
                            Text("Reset")
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "MRP Value",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            val totalMrpValue = remember(itemsList) { itemsList.sumOf { it.stockValueMrp } }
                            Text(
                                text = PharmacyFormatters.formatInr(totalMrpValue),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                color = sem.success
                            )
                        }
                    }
                }
            }

            if (itemsList.isEmpty()) {
                EmptyInventoryState(
                    title = s.noMedicinesTitle,
                    description = s.noMedicinesDesc,
                    actionLabel = if (hasActiveFilter) "Clear Filters" else s.addMedicine,
                    onAction = if (hasActiveFilter) onClearFilters else onAddMedicineClick
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(itemsList, key = { it.medicine.id }, contentType = { "medicine_card" }) { mwb ->
                        MedicineInventoryCard(
                            mwb = mwb,
                            onClick = { onMedicineClick(mwb.medicine.id) }
                        )
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = onAddMedicineClick,
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 18.dp, bottom = 18.dp)
                .testTag("fab_add_medicine")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_add_medicine)
            )
        }
    }
}

@Composable
private fun MedicineInventoryCard(
    mwb: MedicineWithBatches,
    onClick: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val med = mwb.medicine
    val sellable = mwb.sellableStock
    val isLow = sellable in 1..med.minStockLevel
    val isOut = sellable <= 0
    val batchCount = mwb.activeBatches.size

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (mwb.hasExpiredStock) sem.danger.copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant
        ),
        tonalElevation = 1.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("medicine_card_${med.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(
                            if (med.prescriptionRequired) sem.warningContainer else MaterialTheme.colorScheme.secondaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (med.prescriptionRequired) Icons.Rounded.Medication else Icons.Rounded.Inventory2,
                        contentDescription = null,
                        tint = if (med.prescriptionRequired) sem.warning else MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = med.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = med.genericName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        Text(
                            text = med.manufacturer,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (med.rackNumber.isNotBlank()) {
                            DotSeparator()
                            Text(
                                text = "Rack ${med.rackNumber}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.secondary
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "$sellable",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = when {
                            isOut -> sem.danger
                            isLow -> sem.warning
                            else -> sem.success
                        }
                    )
                    Text(
                        text = if (isOut) "Out" else if (isLow) "Low" else "In Stock",
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            isOut -> sem.danger
                            isLow -> sem.warning
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ScheduleBadge(med.scheduleType)
                    StatusPill(
                        text = "$batchCount ${if (batchCount == 1) "batch" else "batches"}",
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    StatusPill(
                        text = "GST ${med.defaultGstPercent.toInt()}%",
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        useMono = true
                    )
                    val earliest = mwb.earliestExpiryMillis
                    if (earliest != null) {
                        ExpiryBadge(expiryMillis = earliest)
                    }
                }
                Text(
                    text = if (mwb.lowestMrp > 0) PharmacyFormatters.formatInr(mwb.lowestMrp, showDecimals = true) else "—",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = JetBrainsMono,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            if (med.barcode.isNotBlank() || mwb.hasExpiredStock) {
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (med.barcode.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                Icons.Rounded.QrCode2,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = med.barcode,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (mwb.hasExpiredStock) {
                        Text(
                            text = "Has expired batch blocked",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = sem.danger
                        )
                    }
                }
            }
        }
    }
}
