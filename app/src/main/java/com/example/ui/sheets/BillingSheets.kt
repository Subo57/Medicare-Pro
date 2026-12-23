package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.SalesInvoiceFull
import com.example.data.repository.PaymentSplitInput
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.InvoiceTemplate
import com.example.domain.PaymentMode
import com.example.domain.PharmacyConstants
import com.example.domain.PharmacyFormatters
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchSelectionSheet(
    mwb: MedicineWithBatches,
    onDismiss: () -> Unit,
    onSelectBatch: (MedicineBatchEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = LocalSemanticColors.current
    val orderedBatches = remember(mwb) {
        mwb.activeBatches.sortedWith(
            compareBy<MedicineBatchEntity> {
                // Eligible unexpired batches first (FEFO), expired at bottom
                if (PharmacyFormatters.daysUntil(it.expiryDateMillis) < 0) 1 else 0
            }.thenBy { it.expiryDateMillis }
        )
    }
    val recommendedId = orderedBatches.firstOrNull {
        it.availableStock > 0 && PharmacyFormatters.daysUntil(it.expiryDateMillis) >= 0
    }?.id

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(mwb.medicine.name, style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "${mwb.medicine.genericName} • FEFO prioritized",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (orderedBatches.isEmpty()) {
                Text(
                    "No batches recorded for this medicine.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 16.dp)
                )
            } else {
                orderedBatches.forEach { batch ->
                    val isExpired = PharmacyFormatters.daysUntil(batch.expiryDateMillis) < 0
                    val isOut = batch.availableStock <= 0
                    val isBlocked = isExpired || isOut
                    val isFefo = batch.id == recommendedId

                    Surface(
                        onClick = { if (!isBlocked) onSelectBatch(batch) },
                        enabled = !isBlocked,
                        shape = RoundedCornerShape(16.dp),
                        color = if (isBlocked) MaterialTheme.colorScheme.surfaceContainerLow else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = if (isFefo) 1.5.dp else 1.dp,
                            color = when {
                                isExpired -> sem.danger.copy(alpha = 0.45f)
                                isFefo -> sem.success
                                else -> MaterialTheme.colorScheme.outlineVariant
                            }
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("select_batch_${batch.id}")
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        batch.batchNumber,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMono,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    if (isFefo) {
                                        StatusPill("FEFO", sem.successContainer, sem.onSuccessContainer)
                                    }
                                    ExpiryBadge(batch.expiryDateMillis)
                                }
                                Text(
                                    "${batch.availableStock} left",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                    color = if (isBlocked) sem.danger else sem.success
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "MRP ${PharmacyFormatters.formatInr(batch.mrp, true)} • Sell ${PharmacyFormatters.formatInr(batch.sellingPrice, true)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono)
                                )
                                Text(
                                    "GST ${batch.gstPercent.toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isExpired) {
                                Spacer(Modifier.height(6.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Block, contentDescription = null, tint = sem.danger, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        "Blocked from billing — Expired batch",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = sem.danger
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CustomerPickerSheet(
    customers: List<CustomerEntity>,
    selectedId: Long?,
    defaultState: String,
    onDismiss: () -> Unit,
    onSelect: (CustomerEntity) -> Unit,
    onAddCustomer: (CustomerEntity) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var search by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(false) }

    var name by remember { mutableStateOf("") }
    var mobile by remember { mutableStateOf("") }
    var address by remember { mutableStateOf("") }
    var stateName by remember { mutableStateOf(defaultState) }
    var gstin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    val filtered = customers.filter {
        search.isBlank() ||
            it.name.contains(search, ignoreCase = true) ||
            it.mobile.contains(search, ignoreCase = true)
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
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (showAddForm) "Add New Customer" else "Select Customer",
                    style = MaterialTheme.typography.headlineSmall
                )
                TextButton(onClick = { showAddForm = !showAddForm }) {
                    Icon(if (showAddForm) Icons.Rounded.Close else Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (showAddForm) "List" else "New")
                }
            }

            if (showAddForm) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    label = { Text("Customer Name *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = mobile,
                    onValueChange = { mobile = it.filter { c -> c.isDigit() }.take(10) },
                    label = { Text("Mobile Number") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = address,
                    onValueChange = { address = it },
                    label = { Text("Address") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = gstin,
                    onValueChange = { gstin = it.uppercase() },
                    label = { Text("Customer GSTIN (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Place of Supply (State)", style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    PharmacyConstants.INDIAN_STATES.take(8).forEach { st ->
                        FilterChip(
                            selected = stateName == st,
                            onClick = { stateName = st },
                            label = { Text(st, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
                if (error != null) Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Button(
                    onClick = {
                        if (name.trim().isEmpty()) {
                            error = "Enter customer name."
                            return@Button
                        }
                        onAddCustomer(
                            CustomerEntity(
                                name = name.trim(),
                                mobile = mobile.trim(),
                                address = address.trim(),
                                stateName = stateName,
                                gstin = gstin.trim()
                            )
                        )
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().height(48.dp)
                ) {
                    Text("Save & Select Customer")
                }
            } else {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    label = { Text("Search name or mobile") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                filtered.forEach { customer ->
                    val isSelected = customer.id == selectedId
                    Surface(
                        onClick = {
                            onSelect(customer)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(customer.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    buildString {
                                        if (customer.mobile.isNotBlank()) append(customer.mobile)
                                        if (customer.stateName.isNotBlank()) {
                                            if (isNotEmpty()) append(" • ")
                                            append(customer.stateName)
                                        }
                                        if (customer.gstin.isNotBlank()) append(" • ${customer.gstin}")
                                    }.ifBlank { "No customer profile required" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (customer.outstandingBalancePaise > 0) {
                                Text(
                                    "Due ${GstEngine.formatPaise(customer.outstandingBalancePaise, false)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PaymentCheckoutSheet(
    grandTotalPaise: Long,
    isWalkIn: Boolean,
    selectedTemplate: InvoiceTemplate,
    onTemplateChange: (InvoiceTemplate) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: (List<PaymentSplitInput>) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sem = LocalSemanticColors.current
    val grandTotalStr = remember(grandTotalPaise) { GstEngine.fromPaise(grandTotalPaise).toPlainString() }

    data class DraftSplit(
        val id: Int,
        val mode: PaymentMode,
        val amountText: String,
        val refText: String
    )

    val splits = remember {
        mutableStateListOf(DraftSplit(1, PaymentMode.CASH, grandTotalStr, ""))
    }
    var cashReceivedText by remember { mutableStateOf(grandTotalStr) }
    var nextId by remember { mutableStateOf(2) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val totalAllocatedPaise = splits.sumOf { row ->
        val bd = row.amountText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        runCatching { GstEngine.toPaise(bd.max(BigDecimal.ZERO)) }.getOrDefault(0L)
    }
    val cashPortionPaise = splits.filter { it.mode == PaymentMode.CASH }.sumOf { row ->
        val bd = row.amountText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        runCatching { GstEngine.toPaise(bd.max(BigDecimal.ZERO)) }.getOrDefault(0L)
    }
    val cashReceivedPaise = cashReceivedText.toBigDecimalOrNull()?.let {
        runCatching { GstEngine.toPaise(it.max(BigDecimal.ZERO)) }.getOrDefault(0L)
    } ?: 0L
    val changePaise = (cashReceivedPaise - cashPortionPaise).coerceAtLeast(0L)
    val creditPortionPaise = splits.filter { it.mode == PaymentMode.CREDIT }.sumOf { row ->
        val bd = row.amountText.toBigDecimalOrNull() ?: BigDecimal.ZERO
        runCatching { GstEngine.toPaise(bd.max(BigDecimal.ZERO)) }.getOrDefault(0L)
    }
    val actualPaidPaise = (totalAllocatedPaise - creditPortionPaise).coerceAtMost(grandTotalPaise)
    val remainingDuePaise = (grandTotalPaise - actualPaidPaise).coerceAtLeast(0L)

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
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Collect Payment", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Payable: ${GstEngine.formatPaise(grandTotalPaise)}",
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                        color = sem.success
                    )
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = "Close") }
            }

            splits.forEachIndexed { idx, row ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Payment ${idx + 1}", style = MaterialTheme.typography.labelLarge)
                            if (splits.size > 1) {
                                IconButton(onClick = { splits.removeAt(idx) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove payment", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            PaymentMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = row.mode == mode,
                                    onClick = {
                                        splits[idx] = row.copy(mode = mode)
                                        errorText = null
                                    },
                                    label = { Text(mode.label, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = row.amountText,
                                onValueChange = {
                                    splits[idx] = row.copy(amountText = it)
                                    if (splits.size == 1 && row.mode == PaymentMode.CASH) cashReceivedText = it
                                    errorText = null
                                },
                                label = { Text("Amount (₹)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                modifier = Modifier.weight(1f).testTag("payment_amount_$idx")
                            )
                            if (row.mode != PaymentMode.CASH && row.mode != PaymentMode.CREDIT) {
                                OutlinedTextField(
                                    value = row.refText,
                                    onValueChange = { splits[idx] = row.copy(refText = it) },
                                    label = { Text("Ref / UTR") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            if (cashPortionPaise > 0) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = cashReceivedText,
                        onValueChange = { cashReceivedText = it },
                        label = { Text("Cash Received (₹)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f)
                    )
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Change Return", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            GstEngine.formatPaise(changePaise),
                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                            color = sem.info
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = {
                    val left = (grandTotalPaise - totalAllocatedPaise).coerceAtLeast(0L)
                    splits.add(DraftSplit(nextId++, PaymentMode.UPI, GstEngine.fromPaise(left).toPlainString(), ""))
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Add Split Payment")
            }

            HorizontalDivider()

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text("Collecting Now", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        GstEngine.formatPaise(actualPaidPaise),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                        color = sem.success
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Balance / Credit Due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        GstEngine.formatPaise(remainingDuePaise),
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                        color = if (remainingDuePaise > 0) sem.danger else MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Text("Invoice Template", style = MaterialTheme.typography.labelLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                InvoiceTemplate.entries.forEach { tpl ->
                    FilterChip(
                        selected = selectedTemplate == tpl,
                        onClick = { onTemplateChange(tpl) },
                        label = { Text(tpl.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            if (errorText != null) {
                Text(errorText!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = {
                    if (isWalkIn && remainingDuePaise > 0) {
                        errorText = "Select a registered customer for Credit / Partial billing."
                        return@Button
                    }
                    val mapped = splits.mapNotNull { row ->
                        val amt = row.amountText.toBigDecimalOrNull() ?: return@mapNotNull null
                        val paise = runCatching { GstEngine.toPaise(amt.max(BigDecimal.ZERO)) }.getOrDefault(0L)
                        if (paise <= 0L) return@mapNotNull null
                        PaymentSplitInput(
                            mode = row.mode,
                            amountPaise = paise,
                            receivedPaise = if (row.mode == PaymentMode.CASH) maxOf(cashReceivedPaise, paise) else paise,
                            referenceNumber = row.refText
                        )
                    }
                    if (mapped.isEmpty() && grandTotalPaise > 0L) {
                        errorText = "Enter at least one valid payment amount."
                        return@Button
                    }
                    onConfirm(mapped)
                },
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = sem.success),
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("complete_checkout_button")
            ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (remainingDuePaise == 0L) "Complete & Generate Invoice" else "Save Credit / Partial Bill",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CartItemEditSheet(
    item: CartLineInput,
    onDismiss: () -> Unit,
    onApplyDiscount: (BigDecimal) -> Unit,
    onRequestPriceOverride: (BigDecimal, String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var discountText by remember { mutableStateOf(item.discountPercent.stripTrailingZeros().toPlainString()) }
    var priceText by remember { mutableStateOf(item.sellingPrice.toPlainString()) }
    var reasonText by remember { mutableStateOf(item.priceOverrideReason ?: "") }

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
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(item.medicineName, style = MaterialTheme.typography.headlineSmall)
            Text(
                "Batch ${item.batchNumber} • MRP ${GstEngine.formatBigDecimalInr(item.mrp)} • GST ${item.gstPercent}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = discountText,
                onValueChange = { discountText = it },
                label = { Text("Item Discount (%)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = priceText,
                onValueChange = { priceText = it },
                label = { Text("Selling Price ₹ (Admin PIN if changed)") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = reasonText,
                onValueChange = { reasonText = it },
                label = { Text("Override Reason (if price modified)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Button(
                onClick = {
                    val disc = discountText.toBigDecimalOrNull() ?: BigDecimal.ZERO
                    onApplyDiscount(disc)
                    val newPrice = priceText.toBigDecimalOrNull() ?: item.sellingPrice
                    if (newPrice.compareTo(item.sellingPrice) != 0) {
                        onRequestPriceOverride(newPrice, reasonText)
                    } else {
                        onDismiss()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Text("Apply Changes")
            }
        }
    }
}

@Composable
fun PinAuthDialog(
    title: String,
    subtitle: String,
    onVerify: (String) -> Boolean,
    onSuccess: () -> Unit,
    onDismiss: () -> Unit
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Lock, contentDescription = null) },
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = pin,
                    onValueChange = { pin = it; error = null },
                    label = { Text("Admin Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("admin_pin_input")
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (onVerify(pin)) onSuccess()
                    else error = "Invalid Admin Password."
                },
                modifier = Modifier.testTag("confirm_pin_button")
            ) { Text("Authorize") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
fun CheckoutSuccessDialog(
    invoiceFull: SalesInvoiceFull,
    onPreviewPdf: () -> Unit,
    onShareWhatsApp: () -> Unit,
    onPrintPdf: () -> Unit,
    onThermalPrint: () -> Unit,
    onViewDetails: () -> Unit,
    onDone: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val inv = invoiceFull.invoice
    AlertDialog(
        onDismissRequest = onDone,
        icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = sem.success, modifier = Modifier.size(40.dp)) },
        title = { Text("Invoice ${inv.invoiceNumber} Saved!") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Total: ${GstEngine.formatPaise(inv.grandTotalPaise)} • Paid: ${GstEngine.formatPaise(inv.amountPaidPaise)} (${inv.paymentStatus})",
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                if (inv.balanceDuePaise > 0) {
                    Text(
                        "Balance Due: ${GstEngine.formatPaise(inv.balanceDuePaise)}",
                        color = sem.danger,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPreviewPdf, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("PDF", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onShareWhatsApp, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("WhatsApp", style = MaterialTheme.typography.labelSmall)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onPrintPdf, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Print", style = MaterialTheme.typography.labelSmall)
                    }
                    OutlinedButton(onClick = onThermalPrint, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Thermal", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDone) { Text("New Sale") }
        },
        dismissButton = {
            TextButton(onClick = onViewDetails) { Text("View Invoice") }
        }
    )
}
