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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineWithBatches
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.PharmacyConstants
import com.example.domain.PharmacyFormatters
import com.example.domain.PricingMode
import com.example.ui.components.ExpiryBadge
import com.example.ui.components.ScheduleBadge
import com.example.ui.components.SearchableMedicineDialog
import com.example.ui.components.StatusPill
import com.example.ui.components.matchesMedicineKeywords
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.BillingUiState

@Composable
fun BillingScreen(
    uiState: BillingUiState,
    onSearchChange: (String) -> Unit,
    onBarcodeEnterSubmit: (String) -> Unit,
    onOpenScanner: () -> Unit,
    onSelectMedicine: (MedicineWithBatches) -> Unit,
    onOpenCustomerPicker: () -> Unit,
    onNewSale: () -> Unit,
    onPricingModeChange: (PricingMode) -> Unit,
    onPlaceOfSupplyChange: (String) -> Unit,
    onInvoiceDiscountChange: (String) -> Unit,
    onQtyChange: (Long, Int) -> Unit,
    onEditCartItem: (CartLineInput) -> Unit,
    onRemoveCartItem: (Long) -> Unit,
    onProceedToPayment: () -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val calc = uiState.calculation
    val cart = uiState.cart
    var invDiscText by remember(cart.invoiceDiscountPercent) {
        mutableStateOf(
            if (cart.invoiceDiscountPercent.signum() == 0) ""
            else cart.invoiceDiscountPercent.stripTrailingZeros().toPlainString()
        )
    }

    var showMedicinePicker by remember { mutableStateOf(false) }

    val searchMatches = remember(uiState.searchQuery, uiState.medicines) {
        val q = uiState.searchQuery.trim()
        if (q.isEmpty()) emptyList()
        else uiState.medicines.filter { mwb ->
            matchesMedicineKeywords(mwb, q) ||
                mwb.activeBatches.any { it.batchNumber.contains(q, true) }
        }.take(10)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp)
        ) {
            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 8.dp, top = 10.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("billing_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "GST Billing POS",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        if (calc.isInterState) "Inter-State • IGST applicable" else "Intra-State • CGST + SGST",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary
                    )
                }
                TextButton(onClick = onNewSale, modifier = Modifier.testTag("new_sale_button")) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("New Sale")
                }
            }

            // Search + Barcode scan row (supports USB/Bluetooth keyboard scanner via IME Done)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onSearchChange,
                    placeholder = { Text("Search medicine, salt, barcode…", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchChange("") }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (uiState.searchQuery.isNotBlank()) {
                                onBarcodeEnterSubmit(uiState.searchQuery)
                            }
                        }
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    modifier = Modifier.weight(1f).testTag("billing_search_input")
                )
                Surface(
                    onClick = onOpenScanner,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(52.dp).testTag("open_barcode_scanner_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan Barcode")
                    }
                }
            }

            // Customer & Tax Mode quick strip
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = cart.selectedCustomer != null && !cart.selectedCustomer.isWalkIn,
                    onClick = onOpenCustomerPicker,
                    leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text(cart.selectedCustomer?.name ?: "Walk-in Customer", maxLines = 1) },
                    modifier = Modifier.testTag("select_customer_chip")
                )
                FilterChip(
                    selected = cart.pricingMode == PricingMode.INCLUSIVE,
                    onClick = {
                        onPricingModeChange(
                            if (cart.pricingMode == PricingMode.INCLUSIVE) PricingMode.EXCLUSIVE else PricingMode.INCLUSIVE
                        )
                    },
                    label = { Text(if (cart.pricingMode == PricingMode.INCLUSIVE) "Tax Inclusive" else "Tax Exclusive") }
                )
                FilterChip(
                    selected = calc.isInterState,
                    onClick = {
                        val nextState = if (calc.isInterState) uiState.settings.stateName
                        else PharmacyConstants.INDIAN_STATES.firstOrNull { !it.equals(uiState.settings.stateName, true) } ?: "Gujarat"
                        onPlaceOfSupplyChange(nextState)
                    },
                    label = { Text("POS: ${cart.placeOfSupply}") }
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Live search results for instant add
                if (searchMatches.isNotEmpty()) {
                    item {
                        Text(
                            "Search Results (Tap to select FEFO batch)",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                    items(
                        items = searchMatches,
                        key = { "bsearch_${it.medicine.id}" },
                        contentType = { "search_match" }
                    ) { mwb ->
                        Surface(
                            onClick = { onSelectMedicine(mwb) },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(mwb.medicine.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        ScheduleBadge(mwb.medicine.scheduleType)
                                    }
                                    Text(
                                        "${mwb.medicine.genericName} • ${mwb.activeBatches.size} batch(es)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        "${mwb.sellableStock} avail",
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = JetBrainsMono),
                                        color = if (mwb.sellableStock > 0) sem.success else sem.danger
                                    )
                                    Text(
                                        "GST ${mwb.medicine.defaultGstPercent.toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Cart items
                if (calc.lines.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Icon(
                                    Icons.Rounded.ShoppingCart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(44.dp)
                                )
                                Spacer(Modifier.height(10.dp))
                                Text("Billing Cart is Empty", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Search by name, generic salt, or scan a barcode. Batches are prioritized using FEFO and expired stock is blocked.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(14.dp))
                                // Quick pick top medicines for fast counter billing
                                Text(
                                    "Quick Add Medicines",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                Spacer(Modifier.height(8.dp))
                                uiState.medicines.take(4).forEach { mwb ->
                                    Surface(
                                        onClick = { onSelectMedicine(mwb) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(mwb.medicine.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                "${mwb.sellableStock} units • + Add",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = sem.success
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                FilledTonalButton(
                                    onClick = { showMedicinePicker = true },
                                    modifier = Modifier.fillMaxWidth().testTag("billing_browse_medicines_button")
                                ) {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Browse & Add Medicines (${uiState.medicines.size})", maxLines = 1)
                                }
                            }
                        }
                    }
                } else {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Cart (${calc.totalItems} item${if (calc.totalItems == 1) "" else "s"} • ${calc.totalQuantity} qty)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = { showMedicinePicker = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("billing_add_item_button")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Add Item", maxLines = 1)
                            }
                        }
                    }
                    items(
                        items = calc.lines,
                        key = { "cart_${it.input.batchId}" },
                        contentType = { "cart_line" }
                    ) { line ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(line.input.medicineName, style = MaterialTheme.typography.titleSmall)
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                "Batch ${line.input.batchNumber}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                            ExpiryBadge(line.input.expiryDateMillis)
                                        }
                                        Text(
                                            "Rate ${GstEngine.formatBigDecimalInr(line.input.sellingPrice)} • Disc ${line.input.discountPercent}% • GST ${line.input.gstPercent}%",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        GstEngine.formatBigDecimalInr(line.lineTotal),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = JetBrainsMono,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { onQtyChange(line.input.batchId, line.input.quantity - 1) },
                                            modifier = Modifier.testTag("qty_minus_${line.input.batchId}")
                                        ) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity", modifier = Modifier.size(18.dp))
                                        }
                                        Text(
                                            "${line.input.quantity}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                        IconButton(
                                            onClick = { onQtyChange(line.input.batchId, line.input.quantity + 1) },
                                            modifier = Modifier.testTag("qty_plus_${line.input.batchId}")
                                        ) {
                                            Icon(Icons.Rounded.Add, contentDescription = "Increase quantity", modifier = Modifier.size(18.dp))
                                        }
                                        StatusPill(
                                            text = "Max ${line.input.availableStock}",
                                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                            useMono = true
                                        )
                                    }
                                    Row {
                                        IconButton(onClick = { onEditCartItem(line.input) }) {
                                            Icon(Icons.Rounded.Edit, contentDescription = "Edit discount or price", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onRemoveCartItem(line.input.batchId) }) {
                                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedButton(
                            onClick = { showMedicinePicker = true },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("billing_add_another_item_button")
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Add Another Medicine to Sale", maxLines = 1)
                        }
                    }

                    // Bill Discount + GST Summary Breakdown Card
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("Bill Discount (%)", style = MaterialTheme.typography.titleSmall)
                                    OutlinedTextField(
                                        value = invDiscText,
                                        onValueChange = {
                                            invDiscText = it
                                            onInvoiceDiscountChange(it)
                                        },
                                        placeholder = { Text("0") },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                        modifier = Modifier.width(100.dp)
                                    )
                                }
                                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                SummaryLine("Taxable Subtotal", GstEngine.formatBigDecimalInr(calc.taxableSubtotal))
                                if (calc.itemDiscountTotal.signum() > 0) {
                                    SummaryLine("Item Discounts", "- ${GstEngine.formatBigDecimalInr(calc.itemDiscountTotal)}")
                                }
                                if (calc.invoiceDiscountTotal.signum() > 0) {
                                    SummaryLine("Bill Discount", "- ${GstEngine.formatBigDecimalInr(calc.invoiceDiscountTotal)}")
                                }
                                if (calc.isInterState) {
                                    SummaryLine("IGST", GstEngine.formatBigDecimalInr(calc.igstTotal))
                                } else {
                                    SummaryLine("CGST", GstEngine.formatBigDecimalInr(calc.cgstTotal))
                                    SummaryLine("SGST", GstEngine.formatBigDecimalInr(calc.sgstTotal))
                                }
                                SummaryLine("Round Off", GstEngine.formatBigDecimalInr(calc.roundOff))

                                if (calc.taxGroups.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text("GST Slab Breakdown", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.secondary)
                                    calc.taxGroups.forEach { tg ->
                                        Text(
                                            text = if (calc.isInterState) {
                                                "HSN ${tg.hsnCode} @ ${tg.gstPercent}% → Taxable ${GstEngine.formatBigDecimalInr(tg.taxableAmount)} | IGST ${GstEngine.formatBigDecimalInr(tg.igstAmount)}"
                                            } else {
                                                "HSN ${tg.hsnCode} @ ${tg.gstPercent}% → Taxable ${GstEngine.formatBigDecimalInr(tg.taxableAmount)} | C ${GstEngine.formatBigDecimalInr(tg.cgstAmount)} + S ${GstEngine.formatBigDecimalInr(tg.sgstAmount)}"
                                            },
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Sticky Bottom Checkout Bar
            if (calc.lines.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                "${calc.totalItems} item${if (calc.totalItems == 1) "" else "s"} • ${calc.totalQuantity} qty",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                GstEngine.formatBigDecimalInr(calc.grandTotal),
                                style = MaterialTheme.typography.headlineSmall.copy(
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Button(
                            onClick = onProceedToPayment,
                            enabled = !cart.isCheckingOut,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = sem.success),
                            modifier = Modifier.height(50.dp).testTag("proceed_payment_button")
                        ) {
                            Text(
                                "Collect Payment",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }
            }
        }
    }

    if (showMedicinePicker) {
        SearchableMedicineDialog(
            medicines = uiState.medicines,
            selectedId = null,
            onDismiss = { showMedicinePicker = false },
            onSelect = { mwb ->
                showMedicinePicker = false
                onSelectMedicine(mwb)
            }
        )
    }
}

@Composable
private fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.SemiBold)
        )
    }
}
