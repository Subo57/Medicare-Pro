package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.ShoppingCartCheckout
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchaseReturnFull
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.ui.components.KpiCard
import com.example.ui.components.SearchBarField
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.Stage3UiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun PurchaseDashboardScreen(
    state: Stage3UiState,
    onBack: () -> Unit,
    onNewPurchase: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSuppliers: () -> Unit,
    onOpenPayments: () -> Unit,
    onOpenReturns: () -> Unit,
    onOpenPurchaseOrders: () -> Unit,
    onOpenBatches: () -> Unit,
    onOpenExpiry: () -> Unit,
    onOpenReorder: () -> Unit,
    onOpenAdjustments: () -> Unit,
    onOpenReports: () -> Unit,
    onOpenValuation: () -> Unit,
    onPurchaseClick: (Long) -> Unit
) {
    val sem = LocalSemanticColors.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchase & Operations", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("purchase_dash_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewPurchase,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("fab_new_purchase")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New Purchase")
            }
        }
    ) { inner ->
        Box(modifier = Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Hero summary
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Text("PURCHASES & PAYABLES", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f))
                            Spacer(Modifier.height(6.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Column {
                                    Text("Today", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(GstEngine.formatPaise(state.todayPurchasePaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                }
                                Column {
                                    Text("This Month", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(GstEngine.formatPaise(state.monthPurchasePaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text("Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f))
                                    Text(GstEngine.formatPaise(state.totalPurchasePaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                }
                            }
                        }
                    }
                }

                // KPI Grid
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = "Pending Payables",
                            value = GstEngine.formatPaise(state.totalPayablePaise),
                            subtext = "${state.activeSuppliers.size} active suppliers",
                            icon = Icons.Rounded.AccountBalanceWallet,
                            accentColor = sem.danger,
                            accentContainer = sem.dangerContainer,
                            onClick = onOpenPayments,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            label = "Purchase Returns",
                            value = GstEngine.formatPaise(state.totalReturnPaise),
                            subtext = "${state.purchaseReturns.size} debit notes",
                            icon = Icons.AutoMirrored.Rounded.AssignmentReturn,
                            accentColor = sem.warning,
                            accentContainer = sem.warningContainer,
                            onClick = onOpenReturns,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                // Module Launcher Grid (all 12 Stage 3 modules accessible)
                item {
                    SectionHeader(title = "Operations Suite", subtitle = "Stage 3 supply chain & inventory control")
                    Spacer(Modifier.height(8.dp))
                    val tiles = listOf(
                        OpsTile("New Purchase", Icons.Rounded.ShoppingCartCheckout, sem.success, sem.successContainer, onNewPurchase),
                        OpsTile("Purchases", Icons.Rounded.History, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, onOpenHistory),
                        OpsTile("Suppliers", Icons.Rounded.LocalShipping, sem.info, sem.infoContainer, onOpenSuppliers),
                        OpsTile("Payments", Icons.Rounded.Payments, sem.purple, sem.purpleContainer, onOpenPayments),
                        OpsTile("Returns", Icons.AutoMirrored.Rounded.AssignmentReturn, sem.warning, sem.warningContainer, onOpenReturns),
                        OpsTile("Purchase Orders", Icons.Rounded.FactCheck, MaterialTheme.colorScheme.secondary, MaterialTheme.colorScheme.secondaryContainer, onOpenPurchaseOrders),
                        OpsTile("Batches", Icons.Rounded.Layers, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, onOpenBatches),
                        OpsTile("Expiry Hub", Icons.Rounded.EventBusy, sem.danger, sem.dangerContainer, onOpenExpiry),
                        OpsTile("Reorder", Icons.Rounded.WarningAmber, sem.warning, sem.warningContainer, onOpenReorder),
                        OpsTile("Adjustments", Icons.Rounded.Tune, sem.info, sem.infoContainer, onOpenAdjustments),
                        OpsTile("Reports (18)", Icons.Rounded.Assessment, sem.success, sem.successContainer, onOpenReports),
                        OpsTile("Valuation", Icons.Rounded.AutoGraph, sem.purple, sem.purpleContainer, onOpenValuation)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        tiles.chunked(3).forEach { row ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                row.forEach { t ->
                                    OpsTileCard(tile = t, modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }

                // Recently Received Stock
                if (state.stockMovements.any { it.movementType == "PURCHASE" }) {
                    item { SectionHeader(title = "Recently Received Stock") }
                    items(state.stockMovements.filter { it.movementType == "PURCHASE" }.take(4), key = { "rcv_${it.id}" }) { mv ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = sem.success, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("${mv.referenceNumber} • Batch ${mv.batchNumber}", style = MaterialTheme.typography.labelLarge)
                                    Text(mv.notes, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                StatusPill("+${mv.qtyChange}", sem.successContainer, sem.onSuccessContainer, useMono = true)
                            }
                        }
                    }
                }

                // Recent Purchase Invoices
                item {
                    SectionHeader(title = "Recent Purchase Invoices", actionLabel = "View All", onAction = onOpenHistory)
                }
                if (state.purchases.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text("No purchase invoices yet", style = MaterialTheme.typography.titleSmall)
                                Spacer(Modifier.height(4.dp))
                                Text("Tap + to record your first supplier purchase.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                } else {
                    items(state.purchases.take(6), key = { "pur_${it.invoice.id}" }) { full ->
                        PurchaseInvoiceRowCard(full = full, onClick = { onPurchaseClick(full.invoice.id) })
                    }
                }
                item { Spacer(Modifier.height(72.dp)) }
            }
        }
    }
}

private data class OpsTile(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val bg: Color,
    val onClick: () -> Unit
)

@Composable
private fun OpsTileCard(tile: OpsTile, modifier: Modifier = Modifier) {
    Surface(
        onClick = tile.onClick,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(shape = RoundedCornerShape(10.dp), color = tile.bg, modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(tile.icon, contentDescription = tile.title, tint = tile.tint, modifier = Modifier.size(20.dp))
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(tile.title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun PurchaseInvoiceRowCard(full: PurchaseInvoiceFull, onClick: () -> Unit) {
    val inv = full.invoice
    val sem = LocalSemanticColors.current
    val (bg, fg) = when (inv.paymentStatus) {
        "PAID" -> sem.successContainer to sem.onSuccessContainer
        "PARTIAL" -> sem.warningContainer to sem.onWarningContainer
        else -> sem.dangerContainer to sem.onDangerContainer
    }
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("purchase_card_${inv.id}")
    ) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(inv.purchaseEntryNumber, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                    StatusPill(inv.paymentStatus, bg, fg)
                }
                Text(inv.supplierName, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Inv #${inv.supplierInvoiceNumber} • ${PharmacyFormatters.formatDate(inv.purchaseDateMillis)} • ${inv.totalItems} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(GstEngine.formatPaise(inv.grandTotalPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                if (inv.balanceDuePaise > 0) {
                    Text("Due ${GstEngine.formatPaise(inv.balanceDuePaise)}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = sem.danger)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseHistoryScreen(
    purchases: List<PurchaseInvoiceFull>,
    onBack: () -> Unit,
    onNewPurchase: () -> Unit,
    onPurchaseClick: (Long) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }
    val filtered = remember(purchases, query, statusFilter) {
        purchases.filter { pf ->
            val inv = pf.invoice
            val qMatch = query.isBlank() ||
                inv.supplierName.contains(query, true) ||
                inv.supplierInvoiceNumber.contains(query, true) ||
                inv.purchaseEntryNumber.contains(query, true)
            val sMatch = statusFilter == "ALL" || inv.paymentStatus == statusFilter
            qMatch && sMatch
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Purchase History", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = onNewPurchase, containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                Icon(Icons.Rounded.Add, contentDescription = "New Purchase")
            }
        }
    ) { inner ->
        Column(modifier = Modifier.fillMaxSize().padding(inner).padding(horizontal = 16.dp)) {
            SearchBarField(query = query, onQueryChange = { query = it }, placeholder = "Search supplier or invoice #...")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 8.dp)) {
                listOf("ALL", "PAID", "PARTIAL", "CREDIT").forEach { st ->
                    FilterChip(selected = statusFilter == st, onClick = { statusFilter = st }, label = { Text(st) })
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(bottom = 84.dp)) {
                items(filtered, key = { it.invoice.id }) { pf ->
                    PurchaseInvoiceRowCard(full = pf, onClick = { onPurchaseClick(pf.invoice.id) })
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseDetailScreen(
    purchase: PurchaseInvoiceFull?,
    returns: List<PurchaseReturnFull>,
    onBack: () -> Unit,
    onExportPdf: (PurchaseInvoiceFull) -> Unit,
    onPrintPdf: (PurchaseInvoiceFull) -> Unit,
    onOpenReturn: (Long) -> Unit,
    onOpenPayments: (Long) -> Unit
) {
    val sem = LocalSemanticColors.current
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(purchase?.invoice?.purchaseEntryNumber ?: "Purchase Detail", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    if (purchase != null) {
                        IconButton(onClick = { onExportPdf(purchase) }) { Icon(Icons.Rounded.PictureAsPdf, contentDescription = "Share PDF") }
                        IconButton(onClick = { onPrintPdf(purchase) }) { Icon(Icons.Rounded.Print, contentDescription = "Print Receipt") }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background)
            )
        }
    ) { inner ->
        if (purchase == null) {
            Box(modifier = Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) {
                Text("Loading purchase invoice...", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            return@Scaffold
        }
        val inv = purchase.invoice
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(inv.supplierName, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                        Text("Supplier Inv: ${inv.supplierInvoiceNumber} • ${PharmacyFormatters.formatDate(inv.invoiceDateMillis)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f))
                        Spacer(Modifier.height(10.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("Grand Total", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                                Text(GstEngine.formatPaise(inv.grandTotalPaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text("Balance Due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.7f))
                                Text(GstEngine.formatPaise(inv.balanceDuePaise), style = MaterialTheme.typography.titleLarge.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                            }
                        }
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (inv.balanceDuePaise > 0) {
                        Button(onClick = { onOpenPayments(inv.supplierId) }, modifier = Modifier.weight(1f)) {
                            Text("Record Payment")
                        }
                    }
                    OutlinedButton(onClick = { onOpenReturn(inv.id) }, modifier = Modifier.weight(1f)) {
                        Text("Purchase Return")
                    }
                }
            }
            item { SectionHeader(title = "Items (${purchase.items.size})") }
            items(purchase.items, key = { it.id }) { item ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(item.medicineName, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                            Text(GstEngine.formatPaise(item.lineTotalPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                        }
                        Text("Batch ${item.batchNumber} • Exp ${PharmacyFormatters.formatDate(item.expiryDateMillis)} • Qty ${item.quantity}+${item.freeQuantity} free", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Rate ${GstEngine.formatPaise(item.purchasePricePaise)} • MRP ${GstEngine.formatPaise(item.mrpPaise)} • GST ${item.gstPercent}%${if (item.returnedQty > 0) " • Returned: ${item.returnedQty}" else ""}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Taxable Subtotal")
                            Text(GstEngine.formatPaise(inv.subtotalTaxablePaise), fontFamily = JetBrainsMono)
                        }
                        if (inv.discountTotalPaise > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("Discount")
                                Text("-${GstEngine.formatPaise(inv.discountTotalPaise)}", fontFamily = JetBrainsMono, color = sem.success)
                            }
                        }
                        if (inv.isInterState) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("IGST")
                                Text(GstEngine.formatPaise(inv.igstTotalPaise), fontFamily = JetBrainsMono)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("CGST + SGST")
                                Text("${GstEngine.formatPaise(inv.cgstTotalPaise)} + ${GstEngine.formatPaise(inv.sgstTotalPaise)}", fontFamily = JetBrainsMono)
                            }
                        }
                        HorizontalDivider(Modifier.padding(vertical = 4.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Paid (${inv.primaryPaymentMode})")
                            Text(GstEngine.formatPaise(inv.amountPaidPaise), fontFamily = JetBrainsMono, color = sem.success)
                        }
                    }
                }
            }
            if (returns.isNotEmpty()) {
                item { SectionHeader(title = "Linked Debit Notes (${returns.size})") }
                items(returns, key = { "ret_${it.purchaseReturn.id}" }) { rf ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = sem.warningContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(modifier = Modifier.padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text(rf.purchaseReturn.debitNoteNumber, style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono))
                                Text("${rf.purchaseReturn.reason} • ${rf.purchaseReturn.refundStatus}", style = MaterialTheme.typography.labelSmall)
                            }
                            Text(GstEngine.formatPaise(rf.purchaseReturn.totalReturnPaise), style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                        }
                    }
                }
            }
        }
    }
}
