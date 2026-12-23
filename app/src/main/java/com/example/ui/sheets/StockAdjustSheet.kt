package com.example.ui.sheets

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MedicineBatchEntity
import com.example.domain.PharmacyConstants
import com.example.domain.PharmacyFormatters
import com.example.ui.components.ExpiryBadge
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StockAdjustSheet(
    medicineName: String,
    batch: MedicineBatchEntity,
    initialMode: String = "ADD", // ADD, DEDUCT, SET, EXPIRED_DISPOSAL, SUPPLIER_RETURN
    onDismiss: () -> Unit,
    onConfirm: (newQty: Int, actionType: String, reason: String, markClosed: Boolean) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = LocalSemanticColors.current
    val isExpired = PharmacyFormatters.daysUntil(batch.expiryDateMillis) < 0

    var mode by remember { mutableStateOf(initialMode) }
    var qtyInput by remember {
        mutableStateOf(
            if (initialMode == "EXPIRED_DISPOSAL" || initialMode == "SUPPLIER_RETURN") {
                batch.availableStock.toString()
            } else {
                ""
            }
        )
    }
    var reason by remember {
        mutableStateOf(
            when (initialMode) {
                "EXPIRED_DISPOSAL" -> "Expired stock disposal"
                "SUPPLIER_RETURN" -> "Returned to supplier"
                else -> "Physical count correction"
            }
        )
    }
    var errorText by remember { mutableStateOf<String?>(null) }

    val numericInput = qtyInput.toIntOrNull() ?: 0
    val previewNewQty = when (mode) {
        "ADD" -> batch.availableStock + numericInput
        "DEDUCT" -> (batch.availableStock - numericInput).coerceAtLeast(0)
        "SET" -> numericInput.coerceAtLeast(0)
        "EXPIRED_DISPOSAL", "SUPPLIER_RETURN" -> 0
        else -> batch.availableStock
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text("Adjust Batch Stock", style = MaterialTheme.typography.headlineSmall)
                        Text(
                            "$medicineName • ${batch.batchNumber}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_back))
                }
            }

            if (isExpired) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(sem.dangerContainer)
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Expired batch blocked from sale. Record disposal or supplier return.",
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = sem.onDangerContainer,
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    ExpiryBadge(expiryMillis = batch.expiryDateMillis)
                }
            }

            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val options = listOf(
                    "ADD" to "+ Add",
                    "DEDUCT" to "− Deduct",
                    "SET" to "Set Exact",
                    "SUPPLIER_RETURN" to "Return",
                    "EXPIRED_DISPOSAL" to "Dispose"
                )
                options.forEach { (key, label) ->
                    FilterChip(
                        selected = mode == key,
                        onClick = {
                            mode = key
                            if (key == "EXPIRED_DISPOSAL") {
                                reason = "Expired stock disposal"
                                qtyInput = batch.availableStock.toString()
                            } else if (key == "SUPPLIER_RETURN") {
                                reason = "Returned to supplier"
                                qtyInput = batch.availableStock.toString()
                            }
                        },
                        label = { Text(label) }
                    )
                }
            }

            // Live quantity delta readout
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Current Qty", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "${batch.availableStock} units",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono)
                    )
                }
                Text("→", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Column(horizontalAlignment = Alignment.End) {
                    Text("New Qty", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        "$previewNewQty units",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (mode == "EXPIRED_DISPOSAL") sem.danger else MaterialTheme.colorScheme.secondary
                    )
                }
            }

            if (mode != "EXPIRED_DISPOSAL" && mode != "SUPPLIER_RETURN") {
                OutlinedTextField(
                    value = qtyInput,
                    onValueChange = { qtyInput = it.filter { ch -> ch.isDigit() }; errorText = null },
                    label = {
                        Text(
                            when (mode) {
                                "ADD" -> "Quantity to Add *"
                                "DEDUCT" -> "Quantity to Deduct *"
                                else -> "New Exact Quantity *"
                            }
                        )
                    },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth().testTag("adjust_qty_input")
                )
            }

            Text(
                text = "Audit Reason *",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PharmacyConstants.ADJUSTMENT_REASONS.forEach { preset ->
                    FilterChip(
                        selected = reason == preset,
                        onClick = { reason = preset; errorText = null },
                        label = { Text(preset, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            OutlinedTextField(
                value = reason,
                onValueChange = { reason = it; errorText = null },
                label = { Text("Reason / Note for Audit Log") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("adjust_reason_input")
            )

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f).height(50.dp)
                ) {
                    Text("Cancel")
                }
                val isDestructive = mode == "EXPIRED_DISPOSAL"
                Button(
                    onClick = {
                        if (mode != "EXPIRED_DISPOSAL" && mode != "SUPPLIER_RETURN" && qtyInput.isBlank()) {
                            errorText = "Please enter a quantity."
                            return@Button
                        }
                        if (reason.isBlank()) {
                            errorText = "Please provide an audit reason."
                            return@Button
                        }
                        val actionType = when (mode) {
                            "ADD" -> "STOCK_ADDED"
                            "DEDUCT" -> "STOCK_DEDUCTED"
                            "SET" -> "STOCK_ADJUSTED"
                            "EXPIRED_DISPOSAL" -> "EXPIRED_DISPOSAL"
                            "SUPPLIER_RETURN" -> "SUPPLIER_RETURN"
                            else -> "STOCK_ADJUSTED"
                        }
                        val closeBatch = mode == "EXPIRED_DISPOSAL" || mode == "SUPPLIER_RETURN"
                        onConfirm(previewNewQty, actionType, reason.trim(), closeBatch)
                    },
                    colors = if (isDestructive) {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    } else {
                        ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f).height(50.dp).testTag("confirm_adjust_button")
                ) {
                    Text(
                        when (mode) {
                            "EXPIRED_DISPOSAL" -> "Record Disposal"
                            "SUPPLIER_RETURN" -> "Record Return"
                            else -> "Save Adjustment"
                        }
                    )
                }
            }
        }
    }
}
