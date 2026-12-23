package com.example.ui.sheets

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
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun MedicineFormSheet(
    existing: MedicineEntity? = null,
    onDismiss: () -> Unit,
    onSave: (MedicineEntity, MedicineBatchEntity?) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val isEditing = existing != null

    var name by remember { mutableStateOf(existing?.name ?: "") }
    var genericName by remember { mutableStateOf(existing?.genericName ?: "") }
    var brandName by remember { mutableStateOf(existing?.brandName ?: "") }
    var manufacturer by remember { mutableStateOf(existing?.manufacturer ?: "") }
    var category by remember { mutableStateOf(existing?.category ?: PharmacyConstants.CATEGORIES.first()) }
    var composition by remember { mutableStateOf(existing?.composition ?: "") }
    var strength by remember { mutableStateOf(existing?.strength ?: "") }
    var dosageForm by remember { mutableStateOf(existing?.dosageForm ?: PharmacyConstants.DOSAGE_FORMS.first()) }
    var packSize by remember { mutableStateOf(existing?.packSize ?: "Strip of 10 Tablets") }
    var hsnCode by remember { mutableStateOf(existing?.hsnCode ?: "30049099") }
    var gstPercent by remember { mutableDoubleStateOf(existing?.defaultGstPercent ?: 12.0) }
    var barcode by remember { mutableStateOf(existing?.barcode ?: "") }
    var minStock by remember { mutableStateOf((existing?.minStockLevel ?: 20).toString()) }
    var rackNumber by remember { mutableStateOf(existing?.rackNumber ?: "") }
    var scheduleType by remember { mutableStateOf(existing?.scheduleType ?: "OTC") }
    var rxRequired by remember { mutableStateOf(existing?.prescriptionRequired ?: false) }
    var notes by remember { mutableStateOf(existing?.notes ?: "") }

    // Optional opening batch when creating new medicine
    var addOpeningBatch by remember { mutableStateOf(!isEditing) }
    var batchNumber by remember { mutableStateOf("") }
    var expiryText by remember {
        val nextYear = Calendar.getInstance().apply { add(Calendar.MONTH, 12) }.timeInMillis
        mutableStateOf(PharmacyFormatters.formatEditableDate(nextYear))
    }
    var purchasePrice by remember { mutableStateOf("") }
    var mrp by remember { mutableStateOf("") }
    var sellingPrice by remember { mutableStateOf("") }
    var openingQty by remember { mutableStateOf("50") }
    var supplierName by remember { mutableStateOf("") }

    var errorText by remember { mutableStateOf<String?>(null) }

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
                    Icon(
                        imageVector = Icons.Rounded.MedicalServices,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            text = if (isEditing) "Edit Medicine" else "Add New Medicine",
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = "Master record • Separate batch tracking enabled",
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
                value = name,
                onValueChange = { name = it; errorText = null },
                label = { Text("Medicine Name *") },
                placeholder = { Text("e.g. Dolo 650") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("medicine_name_input")
            )

            OutlinedTextField(
                value = genericName,
                onValueChange = { genericName = it; errorText = null },
                label = { Text("Generic Name / Salt *") },
                placeholder = { Text("e.g. Paracetamol 650mg") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("generic_name_input")
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = brandName,
                    onValueChange = { brandName = it },
                    label = { Text("Brand") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = manufacturer,
                    onValueChange = { manufacturer = it },
                    label = { Text("Manufacturer") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Category",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PharmacyConstants.CATEGORIES.take(8).forEach { cat ->
                    FilterChip(
                        selected = category == cat,
                        onClick = { category = cat },
                        label = { Text(cat, style = MaterialTheme.typography.labelMedium) }
                    )
                }
            }

            OutlinedTextField(
                value = composition,
                onValueChange = { composition = it },
                label = { Text("Composition") },
                placeholder = { Text("Active ingredients") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = strength,
                    onValueChange = { strength = it },
                    label = { Text("Strength") },
                    placeholder = { Text("500 mg") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = packSize,
                    onValueChange = { packSize = it },
                    label = { Text("Pack Size") },
                    placeholder = { Text("15 Tabs") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = hsnCode,
                    onValueChange = { hsnCode = it },
                    label = { Text("HSN Code") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = rackNumber,
                    onValueChange = { rackNumber = it },
                    label = { Text("Rack No.") },
                    placeholder = { Text("A-01") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = "Applicable GST Slab (%)",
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
                    value = barcode,
                    onValueChange = { barcode = it },
                    label = { Text("Barcode / EAN") },
                    singleLine = true,
                    modifier = Modifier.weight(1.3f)
                )
                OutlinedTextField(
                    value = minStock,
                    onValueChange = { minStock = it.filter { ch -> ch.isDigit() } },
                    label = { Text("Min Stock") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.weight(0.7f)
                )
            }

            Text(
                text = "Drug Schedule Classification",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PharmacyConstants.SCHEDULE_TYPES.forEach { sch ->
                    FilterChip(
                        selected = scheduleType == sch,
                        onClick = {
                            scheduleType = sch
                            rxRequired = sch != "OTC"
                        },
                        label = { Text(if (sch == "OTC") "OTC" else "Schedule $sch") }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Prescription Required (Rx)", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "Flags medicine for pharmacist verification",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = rxRequired,
                    onCheckedChange = { rxRequired = it }
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Storage / Notes") },
                maxLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            if (!isEditing) {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Add Opening Batch Now", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Separate batch with expiry, purchase rate & MRP",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = addOpeningBatch,
                        onCheckedChange = { addOpeningBatch = it }
                    )
                }

                if (addOpeningBatch) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = batchNumber,
                            onValueChange = { batchNumber = it.uppercase(); errorText = null },
                            label = { Text("Batch No. *") },
                            placeholder = { Text("BT26A1") },
                            singleLine = true,
                            modifier = Modifier.weight(1f).testTag("opening_batch_input")
                        )
                        OutlinedTextField(
                            value = expiryText,
                            onValueChange = { expiryText = it; errorText = null },
                            label = { Text("Expiry (dd/MM/yyyy)") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = purchasePrice,
                            onValueChange = { purchasePrice = it; errorText = null },
                            label = { Text("Purchase ₹ *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = mrp,
                            onValueChange = { mrp = it; errorText = null },
                            label = { Text("MRP ₹ *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = sellingPrice,
                            onValueChange = { sellingPrice = it },
                            label = { Text("Sell ₹") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = openingQty,
                            onValueChange = { openingQty = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Stock Qty *") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.weight(0.8f)
                        )
                        OutlinedTextField(
                            value = supplierName,
                            onValueChange = { supplierName = it },
                            label = { Text("Supplier") },
                            singleLine = true,
                            modifier = Modifier.weight(1.2f)
                        )
                    }
                }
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
                        val trimmedName = name.trim()
                        val trimmedGeneric = genericName.trim()
                        if (trimmedName.isEmpty()) {
                            errorText = "Please enter the medicine name."
                            return@Button
                        }
                        if (trimmedGeneric.isEmpty()) {
                            errorText = "Please enter the generic name / salt."
                            return@Button
                        }

                        var batch: MedicineBatchEntity? = null
                        if (!isEditing && addOpeningBatch) {
                            val bNo = batchNumber.trim()
                            val pPrice = purchasePrice.toDoubleOrNull()
                            val mrpVal = mrp.toDoubleOrNull()
                            val qtyVal = openingQty.toIntOrNull()
                            val expMillis = PharmacyFormatters.parseMonthYearToMillis(expiryText)

                            if (bNo.isEmpty()) {
                                errorText = "Enter an opening batch number or turn off Opening Batch."
                                return@Button
                            }
                            if (expMillis == null) {
                                errorText = "Enter valid expiry date as dd/MM/yyyy or MM/yyyy."
                                return@Button
                            }
                            if (pPrice == null || pPrice < 0) {
                                errorText = "Enter a valid purchase price."
                                return@Button
                            }
                            if (mrpVal == null || mrpVal <= 0) {
                                errorText = "Enter a valid MRP."
                                return@Button
                            }
                            if (qtyVal == null || qtyVal < 0) {
                                errorText = "Enter a valid stock quantity."
                                return@Button
                            }
                            batch = MedicineBatchEntity(
                                medicineId = 0L,
                                batchNumber = bNo,
                                manufacturingDateMillis = System.currentTimeMillis(),
                                expiryDateMillis = expMillis,
                                purchasePrice = pPrice,
                                mrp = mrpVal,
                                sellingPrice = sellingPrice.toDoubleOrNull() ?: mrpVal,
                                gstPercent = gstPercent,
                                supplierName = supplierName.trim(),
                                availableStock = qtyVal
                            )
                        }

                        val medEntity = (existing ?: MedicineEntity(
                            name = trimmedName,
                            genericName = trimmedGeneric,
                            brandName = brandName.trim().ifEmpty { trimmedName },
                            manufacturer = manufacturer.trim().ifEmpty { "Unknown" },
                            category = category,
                            composition = composition.trim(),
                            strength = strength.trim(),
                            dosageForm = dosageForm,
                            packSize = packSize.trim(),
                            hsnCode = hsnCode.trim().ifEmpty { "30049099" },
                            defaultGstPercent = gstPercent,
                            barcode = barcode.trim(),
                            minStockLevel = minStock.toIntOrNull() ?: 20,
                            rackNumber = rackNumber.trim().uppercase(),
                            prescriptionRequired = rxRequired,
                            scheduleType = scheduleType,
                            notes = notes.trim()
                        )).copy(
                            name = trimmedName,
                            genericName = trimmedGeneric,
                            brandName = brandName.trim().ifEmpty { trimmedName },
                            manufacturer = manufacturer.trim().ifEmpty { "Unknown" },
                            category = category,
                            composition = composition.trim(),
                            strength = strength.trim(),
                            dosageForm = dosageForm,
                            packSize = packSize.trim(),
                            hsnCode = hsnCode.trim().ifEmpty { "30049099" },
                            defaultGstPercent = gstPercent,
                            barcode = barcode.trim(),
                            minStockLevel = minStock.toIntOrNull() ?: 20,
                            rackNumber = rackNumber.trim().uppercase(),
                            prescriptionRequired = rxRequired,
                            scheduleType = scheduleType,
                            notes = notes.trim(),
                            updatedAt = System.currentTimeMillis()
                        )
                        onSave(medEntity, batch)
                    },
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.weight(1.4f).height(50.dp).testTag("save_medicine_button")
                ) {
                    Text(if (isEditing) "Update Medicine" else "Save Medicine")
                }
            }
        }
    }
}
