package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Save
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PurchaseOrderFull
import com.example.data.local.SupplierEntity
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.domain.PurchaseCalculationEngine
import com.example.domain.PurchaseLineInput
import com.example.domain.Stage3Constants
import com.example.ui.components.SearchableMedicineField
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewPurchaseScreen(
    suppliers: List<SupplierEntity>,
    medicines: List<MedicineWithBatches>,
    pharmacyState: String,
    linkedPo: PurchaseOrderFull? = null,
    preselectedMedicineId: Long? = null,
    onConsumePreselection: () -> Unit = {},
    onBack: () -> Unit,
    onScanBarcode: () -> Unit,
    onSavePurchase: (
        supplierId: Long,
        supplierInvoiceNo: String,
        purchaseDateMillis: Long,
        invoiceDateMillis: Long,
        lines: List<PurchaseLineInput>,
        paymentMode: String,
        amountPaidPaise: Long,
        notes: String,
        linkedPoId: Long?
    ) -> Unit
) {
    val sem = LocalSemanticColors.current
    var selectedSupplier by remember(suppliers, linkedPo) {
        mutableStateOf(
            linkedPo?.let { po -> suppliers.firstOrNull { it.id == po.order.supplierId } }
                ?: suppliers.firstOrNull()
        )
    }
    var supplierMenuExpanded by remember { mutableStateOf(false) }
    var supplierInvNo by remember { mutableStateOf("") }
    var purchaseDateText by remember { mutableStateOf(PharmacyFormatters.formatEditableDate(System.currentTimeMillis())) }
    var invoiceDateText by remember { mutableStateOf(PharmacyFormatters.formatEditableDate(System.currentTimeMillis())) }
    var paymentMode by remember { mutableStateOf("CREDIT") }
    var amountPaidText by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(linkedPo?.order?.let { "Received against ${it.poNumber}" } ?: "") }

    var nextTempId by remember { mutableLongStateOf(1L) }
    var lines by remember(linkedPo) {
        mutableStateOf(
            linkedPo?.items?.mapIndexedNotNull { idx, poItem ->
                val med = medicines.firstOrNull { it.medicine.id == poItem.medicineId }?.medicine ?: return@mapIndexedNotNull null
                val rem = (poItem.requestedQty - poItem.receivedQty).coerceAtLeast(1)
                PurchaseLineInput(
                    tempId = (idx + 1).toLong(),
                    medicineId = med.id,
                    medicineName = med.name,
                    manufacturer = med.manufacturer,
                    hsnCode = med.hsnCode,
                    batchNumber = "",
                    mfgDateMillis = System.currentTimeMillis() - 86_400_000L * 30,
                    expiryDateMillis = System.currentTimeMillis() + 86_400_000L * 365,
                    quantity = rem,
                    freeQuantity = 0,
                    purchasePrice = GstEngine.fromPaise(poItem.expectedPricePaise),
                    mrp = GstEngine.fromPaise(poItem.expectedPricePaise).multiply(BigDecimal("1.3")),
                    sellingPrice = GstEngine.fromPaise(poItem.expectedPricePaise).multiply(BigDecimal("1.2")),
                    discountPercent = BigDecimal.ZERO,
                    gstPercent = BigDecimal(poItem.gstPercent.ifBlank { "12" })
                )
            } ?: emptyList()
        )
    }

    var showLineEditor by remember { mutableStateOf(false) }
    var editingLine by remember { mutableStateOf<PurchaseLineInput?>(null) }
    var preselectedForDialog by remember { mutableStateOf<MedicineWithBatches?>(null) }

    LaunchedEffect(preselectedMedicineId, medicines) {
        if (preselectedMedicineId != null) {
            val found = medicines.firstOrNull { it.medicine.id == preselectedMedicineId }
            if (found != null) {
                editingLine = null
                preselectedForDialog = found
                showLineEditor = true
            }
            onConsumePreselection()
        }
    }

    val isInterState = selectedSupplier != null && !selectedSupplier!!.stateName.equals(pharmacyState, true)
    val calc = remember(lines, isInterState) { PurchaseCalculationEngine.calculate(lines, isInterState) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (linkedPo != null) "Receive ${linkedPo.order.poNumber}" else "New Purchase Entry", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    IconButton(onClick = onScanBarcode) { Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan Barcode") }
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
            // Supplier & Invoice Header
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ExposedDropdownMenuBox(expanded = supplierMenuExpanded, onExpandedChange = { supplierMenuExpanded = it }) {
                            OutlinedTextField(
                                value = selectedSupplier?.let { "${it.name} (${it.stateName})" } ?: "Select supplier",
                                onValueChange = {},
                                readOnly = true,
                                label = { Text("Supplier *") },
                                trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = supplierMenuExpanded) },
                                modifier = Modifier.menuAnchor().fillMaxWidth()
                            )
                            ExposedDropdownMenu(expanded = supplierMenuExpanded, onDismissRequest = { supplierMenuExpanded = false }) {
                                suppliers.forEach { s ->
                                    DropdownMenuItem(
                                        text = { Text("${s.name} • ${s.stateName}") },
                                        onClick = {
                                            selectedSupplier = s
                                            supplierMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }
                        if (selectedSupplier != null) {
                            Text(
                                text = "Tax Mode: ${if (isInterState) "Inter-State (IGST)" else "Intra-State (CGST + SGST)"}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = if (isInterState) sem.purple else sem.success
                            )
                        }
                        OutlinedTextField(
                            value = supplierInvNo,
                            onValueChange = { supplierInvNo = it },
                            label = { Text("Supplier Invoice Number *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = purchaseDateText,
                                onValueChange = { purchaseDateText = it },
                                label = { Text("Purchase Date", maxLines = 1) },
                                placeholder = { Text("DD/MM/YYYY") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = invoiceDateText,
                                onValueChange = { invoiceDateText = it },
                                label = { Text("Invoice Date", maxLines = 1) },
                                placeholder = { Text("DD/MM/YYYY") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            // Items Header
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Medicine Items (${lines.size})",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            editingLine = null
                            preselectedForDialog = null
                            showLineEditor = true
                        },
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("purchase_add_item_button")
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Item", maxLines = 1)
                    }
                }
            }

            if (lines.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                editingLine = null
                                preselectedForDialog = null
                                showLineEditor = true
                            }
                            .testTag("purchase_empty_add_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "No medicines added yet. Tap 'Add Item' to enter batch, qty, free qty, cost & GST.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                if (medicines.isEmpty()) {
                                    "Add a medicine in Inventory first, then return here."
                                } else {
                                    "Tap here to pick from ${medicines.size} medicine(s) in Inventory."
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            } else {
                items(calc.lines, key = { it.input.tempId }) { lc ->
                    val inp = lc.input
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(inp.medicineName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "Batch: ${inp.batchNumber.ifBlank { "⚠ REQUIRED" }} • Exp ${PharmacyFormatters.formatMonthYear(inp.expiryDateMillis)} • Qty ${inp.quantity}+${inp.freeQuantity} free",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (inp.batchNumber.isBlank()) sem.danger else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Rate ₹${inp.purchasePrice} • MRP ₹${inp.mrp} • Disc ${inp.discountPercent}% • GST ${inp.gstPercent}%",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "Line Total: ${GstEngine.formatPaise(lc.lineTotalPaise)}  (Eff. ₹${GstEngine.fromPaise(lc.effectiveUnitCostPaise)}/u)",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(onClick = { editingLine = inp; showLineEditor = true }) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit Item")
                            }
                            IconButton(onClick = { lines = lines.filterNot { it.tempId == inp.tempId } }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove Item", tint = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }

            // GST & Payment Summary
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Taxable Subtotal")
                            Text(GstEngine.formatPaise(calc.subtotalTaxablePaise), fontFamily = JetBrainsMono)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Discount Total")
                            Text("-${GstEngine.formatPaise(calc.discountTotalPaise)}", fontFamily = JetBrainsMono, color = sem.success)
                        }
                        if (isInterState) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("IGST")
                                Text(GstEngine.formatPaise(calc.igstTotalPaise), fontFamily = JetBrainsMono)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("CGST / SGST")
                                Text("${GstEngine.formatPaise(calc.cgstTotalPaise)} + ${GstEngine.formatPaise(calc.sgstTotalPaise)}", fontFamily = JetBrainsMono)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Grand Total", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            Text(GstEngine.formatPaise(calc.grandTotalPaise), style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                        }

                        Spacer(Modifier.height(4.dp))
                        Text("Payment Mode", style = MaterialTheme.typography.labelLarge)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage3Constants.PURCHASE_PAYMENT_MODES.forEach { mode ->
                                FilterChip(
                                    selected = paymentMode == mode,
                                    onClick = {
                                        paymentMode = mode
                                        if (mode != "CREDIT" && amountPaidText.isBlank()) {
                                            amountPaidText = GstEngine.fromPaise(calc.grandTotalPaise).toPlainString()
                                        }
                                    },
                                    label = { Text(mode.replace("_", " ")) }
                                )
                            }
                        }
                        if (paymentMode != "CREDIT") {
                            OutlinedTextField(
                                value = amountPaidText,
                                onValueChange = { amountPaidText = it },
                                label = { Text("Amount Paid (₹)") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        OutlinedTextField(
                            value = notes,
                            onValueChange = { notes = it },
                            label = { Text("Purchase Notes") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            item {
                val canSave = selectedSupplier != null && supplierInvNo.isNotBlank() && lines.isNotEmpty() && lines.all { it.batchNumber.isNotBlank() && it.quantity > 0 }
                Button(
                    onClick = {
                        val s = selectedSupplier ?: return@Button
                        val pDate = PharmacyFormatters.parseMonthYearToMillis(purchaseDateText) ?: System.currentTimeMillis()
                        val iDate = PharmacyFormatters.parseMonthYearToMillis(invoiceDateText) ?: pDate
                        val paidPaise = if (paymentMode == "CREDIT") 0L else {
                            GstEngine.toPaise(amountPaidText.toBigDecimalOrNull() ?: BigDecimal.ZERO)
                        }
                        onSavePurchase(s.id, supplierInvNo, pDate, iDate, lines, paymentMode, paidPaise, notes, linkedPo?.order?.id)
                    },
                    enabled = canSave,
                    modifier = Modifier.fillMaxWidth().height(52.dp)
                ) {
                    Icon(Icons.Rounded.Save, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Save Purchase & Update Stock (${GstEngine.formatPaise(calc.grandTotalPaise)})")
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    if (showLineEditor) {
        PurchaseLineEditorDialog(
            medicines = medicines,
            existing = editingLine,
            initialMedicine = preselectedForDialog,
            onDismiss = {
                showLineEditor = false
                preselectedForDialog = null
            },
            onSave = { updated ->
                lines = if (editingLine == null) {
                    lines + updated.copy(tempId = nextTempId++)
                } else {
                    lines.map { if (it.tempId == editingLine!!.tempId) updated else it }
                }
                showLineEditor = false
                preselectedForDialog = null
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseLineEditorDialog(
    medicines: List<MedicineWithBatches>,
    existing: PurchaseLineInput?,
    initialMedicine: MedicineWithBatches? = null,
    onDismiss: () -> Unit,
    onSave: (PurchaseLineInput) -> Unit
) {
    var selectedMed by remember(initialMedicine, existing) {
        mutableStateOf(
            existing?.let { e -> medicines.firstOrNull { it.medicine.id == e.medicineId } }
                ?: initialMedicine
                ?: medicines.firstOrNull()
        )
    }
    var batchNo by remember { mutableStateOf(existing?.batchNumber ?: "") }
    var mfgText by remember { mutableStateOf(PharmacyFormatters.formatEditableDate(existing?.mfgDateMillis ?: (System.currentTimeMillis() - 86_400_000L * 30))) }
    var expText by remember { mutableStateOf(PharmacyFormatters.formatEditableDate(existing?.expiryDateMillis ?: (System.currentTimeMillis() + 86_400_000L * 365))) }
    var qty by remember { mutableStateOf(existing?.quantity?.toString() ?: "10") }
    var freeQty by remember { mutableStateOf(existing?.freeQuantity?.toString() ?: "0") }
    var rate by remember { mutableStateOf(existing?.purchasePrice?.toPlainString() ?: (selectedMed?.activeBatches?.firstOrNull()?.purchasePrice?.toString() ?: "20.0")) }
    var mrp by remember { mutableStateOf(existing?.mrp?.toPlainString() ?: (selectedMed?.activeBatches?.firstOrNull()?.mrp?.toString() ?: "30.0")) }
    var selling by remember { mutableStateOf(existing?.sellingPrice?.toPlainString() ?: (selectedMed?.activeBatches?.firstOrNull()?.sellingPrice?.toString() ?: "28.0")) }
    var discount by remember { mutableStateOf(existing?.discountPercent?.toPlainString() ?: "0") }
    var gst by remember { mutableStateOf(existing?.gstPercent?.toPlainString() ?: (selectedMed?.medicine?.defaultGstPercent?.toString() ?: "12")) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "Add Purchase Item" else "Edit Purchase Item") },
        text = {
            LazyColumn(
                modifier = Modifier.heightIn(max = 460.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    if (medicines.isEmpty()) {
                        Text(
                            "No medicines found in Inventory yet. Please add a medicine first.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    } else {
                        SearchableMedicineField(
                            medicines = medicines,
                            selected = selectedMed,
                            onSelect = { m ->
                                selectedMed = m
                                gst = m.medicine.defaultGstPercent.toString()
                                m.activeBatches.firstOrNull()?.let { b ->
                                    rate = b.purchasePrice.toString()
                                    mrp = b.mrp.toString()
                                    selling = b.sellingPrice.toString()
                                }
                            }
                        )
                    }
                }
                item {
                    OutlinedTextField(value = batchNo, onValueChange = { batchNo = it }, label = { Text("Batch Number *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = mfgText, onValueChange = { mfgText = it }, label = { Text("MFG Date", maxLines = 1) }, placeholder = { Text("DD/MM/YYYY") }, singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = expText, onValueChange = { expText = it }, label = { Text("EXP Date", maxLines = 1) }, placeholder = { Text("DD/MM/YYYY") }, singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = qty, onValueChange = { qty = it }, label = { Text("Qty *", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = freeQty, onValueChange = { freeQty = it }, label = { Text("Free Qty", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = rate, onValueChange = { rate = it }, label = { Text("Purchase ₹", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = mrp, onValueChange = { mrp = it }, label = { Text("MRP ₹", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = selling, onValueChange = { selling = it }, label = { Text("Sell ₹", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = discount, onValueChange = { discount = it }, label = { Text("Disc %", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.weight(1f))
                    }
                }
                item {
                    OutlinedTextField(value = gst, onValueChange = { gst = it }, label = { Text("GST %", maxLines = 1) }, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true, modifier = Modifier.fillMaxWidth())
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val m = selectedMed?.medicine ?: return@Button
                    val parsedQty = qty.toIntOrNull()?.coerceAtLeast(1) ?: 1
                    val expMillis = PharmacyFormatters.parseMonthYearToMillis(expText) ?: (System.currentTimeMillis() + 86_400_000L * 365)
                    val mfgMillis = PharmacyFormatters.parseMonthYearToMillis(mfgText) ?: (System.currentTimeMillis() - 86_400_000L * 30)
                    onSave(
                        PurchaseLineInput(
                            tempId = existing?.tempId ?: 0L,
                            medicineId = m.id,
                            medicineName = m.name,
                            manufacturer = m.manufacturer,
                            hsnCode = m.hsnCode,
                            batchNumber = batchNo.trim(),
                            mfgDateMillis = mfgMillis,
                            expiryDateMillis = expMillis,
                            quantity = parsedQty,
                            freeQuantity = freeQty.toIntOrNull()?.coerceAtLeast(0) ?: 0,
                            purchasePrice = rate.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                            mrp = mrp.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                            sellingPrice = selling.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                            discountPercent = discount.toBigDecimalOrNull() ?: BigDecimal.ZERO,
                            gstPercent = gst.toBigDecimalOrNull() ?: BigDecimal("12")
                        )
                    )
                },
                enabled = selectedMed != null && batchNo.isNotBlank()
            ) { Text("Save Item") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
