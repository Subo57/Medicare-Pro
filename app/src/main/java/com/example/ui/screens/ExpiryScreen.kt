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
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.ExpiryBucket
import com.example.domain.PharmacyFormatters
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.ScheduleBadge
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.BatchExpiryItem
import com.example.viewmodel.PharmacyUiState

@Composable
fun ExpiryScreen(
    uiState: PharmacyUiState,
    onBucketSelect: (ExpiryBucket?) -> Unit,
    onOpenMedicineDetail: (Long) -> Unit,
    onDisposeOrReturn: (BatchExpiryItem, String) -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val s = uiState.strings
    val allItems = uiState.allExpiryItems
    val filtered = uiState.selectedExpiryBucket?.let { bucket ->
        allItems.filter { it.bucket == bucket }
    } ?: allItems

    val expiredCount = allItems.count { it.bucket == ExpiryBucket.EXPIRED }
    val expiredValue = allItems.filter { it.bucket == ExpiryBucket.EXPIRED }.sumOf { it.stockValuePurchase }
    val d30Count = allItems.count { it.bucket == ExpiryBucket.DAYS_30 }
    val d60Count = allItems.count { it.bucket == ExpiryBucket.DAYS_60 }
    val d90Count = allItems.count { it.bucket == ExpiryBucket.DAYS_90 }
    val d180Count = allItems.count { it.bucket == ExpiryBucket.DAYS_180 }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("expiry_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = s.expiryMonitorTitle,
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Batch-wise expiry categorization & safety lock",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Safety Rule Banner
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = sem.dangerContainer,
                border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Security, contentDescription = null, tint = sem.danger, modifier = Modifier.size(22.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = s.expirySafetyRule,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = sem.onDangerContainer
                    )
                }
            }

            Spacer(Modifier.height(10.dp))

            // Expired Stock Valuation summary strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text(s.expiredValue, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            PharmacyFormatters.formatInr(expiredValue),
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = if (expiredValue > 0) sem.danger else sem.success
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Action Needed (≤90d)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            "${expiredCount + d30Count + d60Count + d90Count} batches",
                            style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Bucket filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = uiState.selectedExpiryBucket == null,
                    onClick = { onBucketSelect(null) },
                    label = { Text("All (${allItems.size})") }
                )
                FilterChip(
                    selected = uiState.selectedExpiryBucket == ExpiryBucket.EXPIRED,
                    onClick = { onBucketSelect(ExpiryBucket.EXPIRED) },
                    label = { Text("Expired ($expiredCount)") }
                )
                FilterChip(
                    selected = uiState.selectedExpiryBucket == ExpiryBucket.DAYS_30,
                    onClick = { onBucketSelect(ExpiryBucket.DAYS_30) },
                    label = { Text("≤30d ($d30Count)") }
                )
                FilterChip(
                    selected = uiState.selectedExpiryBucket == ExpiryBucket.DAYS_60,
                    onClick = { onBucketSelect(ExpiryBucket.DAYS_60) },
                    label = { Text("31–60d ($d60Count)") }
                )
                FilterChip(
                    selected = uiState.selectedExpiryBucket == ExpiryBucket.DAYS_90,
                    onClick = { onBucketSelect(ExpiryBucket.DAYS_90) },
                    label = { Text("61–90d ($d90Count)") }
                )
                FilterChip(
                    selected = uiState.selectedExpiryBucket == ExpiryBucket.DAYS_180,
                    onClick = { onBucketSelect(ExpiryBucket.DAYS_180) },
                    label = { Text("91–180d ($d180Count)") }
                )
            }

            if (filtered.isEmpty()) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        Icons.Rounded.CheckCircleOutline,
                        contentDescription = null,
                        tint = sem.success,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(10.dp))
                    Text("No batches in this expiry bucket", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "All monitored medicine batches are in good standing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 92.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(
                        items = filtered,
                        key = { "exp_${it.batch.id}" },
                        contentType = { "expiry_card" }
                    ) { item ->
                        ExpiryBatchCard(
                            item = item,
                            onClick = { onOpenMedicineDetail(item.medicineId) },
                            onDispose = { onDisposeOrReturn(item, "EXPIRED_DISPOSAL") },
                            onReturn = { onDisposeOrReturn(item, "SUPPLIER_RETURN") }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpiryBatchCard(
    item: BatchExpiryItem,
    onClick: () -> Unit,
    onDispose: () -> Unit,
    onReturn: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val isExpired = item.bucket == ExpiryBucket.EXPIRED
    val isUrgent = isExpired || item.bucket == ExpiryBucket.DAYS_30

    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (isExpired) sem.danger.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("expiry_card_${item.batch.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = item.medicineName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        ScheduleBadge(item.scheduleType)
                    }
                    Text(
                        text = "Batch ${item.batch.batchNumber} • Exp ${PharmacyFormatters.formatDate(item.batch.expiryDateMillis)}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${item.batch.supplierName.ifBlank { item.manufacturer }} • Rack ${item.rackNumber.ifBlank { "—" }}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    ExpiryBadge(item.batch.expiryDateMillis)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${item.batch.availableStock} units",
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = PharmacyFormatters.formatInr(item.stockValuePurchase),
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                        color = if (isExpired) sem.danger else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (isExpired) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(sem.dangerContainer)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Block, contentDescription = null, tint = sem.danger, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Sale blocked automatically • Expired ${-item.daysRemaining}d ago",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = sem.onDangerContainer
                    )
                }
            }

            if (isUrgent) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReturn,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.LocalShipping, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Return to Supplier", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(
                        onClick = onDispose,
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = sem.danger),
                        border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.5f)),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Record Disposal", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}
