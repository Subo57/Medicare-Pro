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
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Button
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
import androidx.compose.runtime.mutableDoubleStateOf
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
import com.example.data.local.MedicineEntity
import com.example.domain.PharmacyConstants
import com.example.domain.PharmacyFormatters
import com.example.ui.components.ExpiryBadge
import com.example.ui.theme.LocalSemanticColors
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun BatchFormSheet(
    medicine: MedicineEntity,
    existing: MedicineBatchEntity? = null,
    onDismiss: () -> Unit,
    onSave: (MedicineBatchEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = existing != null
    val sem = LocalSemanticColors.current

    var batchNumber by remember { mutableStateOf(existing?.batchNumber ?: "") }
    var mfgText by remember {
        mutableStateOf(
            PharmacyFormatters.formatEditableDate(
                existing?.manufacturingDateMillis ?: System.currentTimeMillis()
            )
        )
    }
    var expiryText by remember {
        val defaultExp = Calendar.getInstance().apply { add(Calendar.MONTH, 12) }.timeInMillis
        mutableStateOf(PharmacyFormatters.formatEditableDate(existing?.expiryDateMillis ?: defaultExp))
    }
    var purchasePrice by remember { mutableStateOf(existing?.purchasePrice?.toString() ?: "") }
    var mrp by remember { mutableStateOf(existing?.mrp?.toString() ?: "") }
    var sellingPrice by remember { mutableStateOf(existing?.sellingPrice?.toString() ?: "") }
    var gstPercent by remember { mutableDoubleStateOf(existing?.gstPercent ?: medicine.defaultGstPercent) }
    var supplierName by remember { mutableStateOf(existing?.supplierName ?: "") }
    var availableStock by remember { mutableStateOf((existing?.availableStock ?: 0).toString()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedExpiry = remember(expiryText) { PharmacyFormatters.parseMonthYearToMillis(expiryText) }
    val marginPercent = remember(purchasePrice, sellingPrice, mrp) {
        val p = purchasePrice.toDoubleOrNull() ?: 0.0
        val s = sellingPrice.toDoubleOrNull() ?: mrp.toDoubleOrNull() ?: 0.0
        if (s > 0 && p > 0) ((s - p) / s) * 100.0 else null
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
                    Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isEditing) "Edit Batch" else "Add New Batch",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = medicine.name,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_back))
                }
            }

            if (errorText != null) {
                Text(
                    text = errorText!!,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                )
            }

            OutlinedTextField(
                value = batchNumber,
                onValueChange = { batchNumber = it.uppercase(); errorText = null },
                label = { Text("Batch Number *") },
                placeholder = { Text("e.g. DL26B09") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("batch_number_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = mfgText,
                    onValueChange = { mfgText = it },
                    label = { Text("Mfg Date") },
                    placeholder = { Text("dd/MM/yyyy") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = expiryText,
                    onValueChange = { expiryText = it; errorText = null },
                    label = { Text("Expiry Date *") },
                    placeholder = { Text("dd/MM/yyyy or MM/yy") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("batch_expiry_input")
                )
            }

            if (parsedExpiry != null || marginPercent != null) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (parsedExpiry != null) {
                        ExpiryBadge(expiryMillis = parsedExpiry)
                    } else {
                        Spacer(Modifier.width(1.dp))
                    }
                    if (marginPercent != null) {
                        Text(
                            text = "Est. Margin: ${String.format("%.1f", marginPercent)}%",
                            style = MaterialTheme.typography.labelLarge,
                            color = if (marginPercent >= 0) sem.success else sem.danger
                        )
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = purchasePrice,
                    onValueChange = { purchasePrice = it; errorText = null },
                    label = { Text("Purchase ₹ *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("batch_purchase_input")
                )
                OutlinedTextField(
                    value = mrp,
                    onValueChange = { mrp = it; errorText = null },
                    label = { Text("MRP ₹ *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f).testTag("batch_mrp_input")
                )
                OutlinedTextField(
                    value = sellingPrice,
                    onValueChange = { sellingPrice = it },
                    label = { Text("Selling ₹") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Batch GST Slab (%)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PharmacyConstants.GST_SLABS.forEach { slab ->
                    FilterChip(
                        selected = gstPercent == slab,
                        onClick = { gstPercent = slab },
                        label = { Text("${slab.toInt()}%") }
                    )
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = availableStock,
                    onValueChange = { availableStock = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Stock Qty *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.8f).testTag("batch_qty_input")
                )
                OutlinedTextField(
                    value = supplierName,
                    onValueChange = { supplierName = it },
                    label = { Text("Supplier Name") },
                    singleLine = true,
                    modifier = Modifier.weight(1.2f)
                )
            }

            Spacer(Modifier.height(6.dp))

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
                Button(
                    onClick = {
                        val bNo = batchNumber.trim()
                        val exp = PharmacyFormatters.parseMonthYearToMillis(expiryText)
                        val mfg = PharmacyFormatters.parseMonthYearToMillis(mfgText) ?: System.currentTimeMillis()
                        val pVal = purchasePrice.toDoubleOrNull()
                        val mVal = mrp.toDoubleOrNull()
                        val qVal = availableStock.toIntOrNull()

                        if (bNo.isEmpty()) {
                            errorText = "Please enter a valid batch number."
                            return@Button
                        }
                        if (exp == null) {
                            errorText = "Enter valid expiry date (dd/MM/yyyy or MM/yy)."
                            return@Button
                        }
                        if (pVal == null || pVal < 0) {
                            errorText = "Enter a valid purchase rate."
                            return@Button
                        }
                        if (mVal == null || mVal <= 0) {
                            errorText = "Enter a valid MRP."
                            return@Button
                        }
                        if (qVal == null || qVal < 0) {
                            errorText = "Enter a valid stock quantity."
                            return@Button
                        }

                        onSave(
                            (existing ?: MedicineBatchEntity(
                                medicineId = medicine.id,
                                batchNumber = bNo,
                                manufacturingDateMillis = mfg,
                                expiryDateMillis = exp,
                                purchasePrice = pVal,
                                mrp = mVal,
                                sellingPrice = sellingPrice.toDoubleOrNull() ?: mVal,
                                gstPercent = gstPercent,
                                supplierName = supplierName.trim(),
                                availableStock = qVal
                            )).copy(
                                batchNumber = bNo,
                                manufacturingDateMillis = mfg,
                                expiryDateMillis = exp,
                                purchasePrice = pVal,
                                mrp = mVal,
                                sellingPrice = sellingPrice.toDoubleOrNull() ?: mVal,
                                gstPercent = gstPercent,
                                supplierName = supplierName.trim(),
                                availableStock = qVal,
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.4f).height(50.dp).testTag("save_batch_button")
                ) {
                    Text(if (isEditing) "Update Batch" else "Save Batch")
                }
            }
        }
    }
}
