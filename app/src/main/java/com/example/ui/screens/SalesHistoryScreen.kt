package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.GstEngine
import com.example.domain.PharmacyFormatters
import com.example.ui.components.SearchBarField
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.viewmodel.BillingUiState

@Composable
fun SalesHistoryScreen(
    uiState: BillingUiState,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (String) -> Unit,
    onInvoiceClick: (Long) -> Unit,
    onBack: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    var showReturnsTab by remember { mutableStateOf(false) }

    val filteredInvoices = remember(uiState.invoices, uiState.salesSearchQuery, uiState.salesStatusFilter) {
        val q = uiState.salesSearchQuery.trim()
        uiState.invoices.filter { full ->
            val inv = full.invoice
            val matchesQ = q.isEmpty() ||
                inv.invoiceNumber.contains(q, true) ||
                inv.customerName.contains(q, true) ||
                inv.customerMobile.contains(q, true)
            val matchesStatus = uiState.salesStatusFilter == "ALL" || inv.paymentStatus == uiState.salesStatusFilter
            matchesQ && matchesStatus
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(modifier = Modifier.fillMaxSize().widthIn(max = 840.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("sales_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Back"
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Sales & Credit Notes",
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        "${uiState.invoices.size} GST invoices • ${uiState.returns.size} credit notes",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = !showReturnsTab,
                    onClick = { showReturnsTab = false },
                    label = { Text("Invoices (${uiState.invoices.size})") }
                )
                FilterChip(
                    selected = showReturnsTab,
                    onClick = { showReturnsTab = true },
                    label = { Text("Returns / CN (${uiState.returns.size})") }
                )
            }

            if (!showReturnsTab) {
                SearchBarField(
                    query = uiState.salesSearchQuery,
                    onQueryChange = onSearchChange,
                    placeholder = "Search invoice #, customer or mobile…",
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf("ALL", "PAID", "PARTIAL", "CREDIT", "RETURNED", "CANCELLED").forEach { st ->
                        FilterChip(
                            selected = uiState.salesStatusFilter == st,
                            onClick = { onStatusFilterChange(st) },
                            label = { Text(st, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                if (filteredInvoices.isEmpty()) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.ReceiptLong,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(48.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text("No invoices yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Completed GST bills from the Billing tab will appear here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = filteredInvoices,
                            key = { "inv_${it.invoice.id}" },
                            contentType = { "invoice_card" }
                        ) { full ->
                            val inv = full.invoice
                            val (bg, fg) = when (inv.paymentStatus) {
                                "PAID" -> sem.successContainer to sem.onSuccessContainer
                                "PARTIAL" -> sem.warningContainer to sem.onWarningContainer
                                "CREDIT" -> sem.infoContainer to sem.onInfoContainer
                                "CANCELLED", "RETURNED" -> sem.dangerContainer to sem.onDangerContainer
                                else -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
                            }
                            Surface(
                                onClick = { onInvoiceClick(inv.id) },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth().testTag("invoice_card_${inv.id}")
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            inv.invoiceNumber,
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                fontFamily = JetBrainsMono,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                        StatusPill(inv.paymentStatus, bg, fg)
                                    }
                                    Spacer(Modifier.height(4.dp))
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                inv.customerName,
                                                style = MaterialTheme.typography.bodyMedium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                "${PharmacyFormatters.formatDateTime(inv.createdAt)} • ${inv.primaryPaymentMode} • ${inv.totalItems} item(s)",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text(
                                                GstEngine.formatPaise(inv.grandTotalPaise),
                                                style = MaterialTheme.typography.titleMedium.copy(
                                                    fontFamily = JetBrainsMono,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            )
                                            if (inv.balanceDuePaise > 0) {
                                                Text(
                                                    "Due ${GstEngine.formatPaise(inv.balanceDuePaise, false)}",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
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
            } else {
                // Returns / Credit Notes Tab
                if (uiState.returns.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No sales returns / credit notes recorded.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(
                            items = uiState.returns,
                            key = { "ret_${it.salesReturn.id}" },
                            contentType = { "return_card" }
                        ) { retFull ->
                            val ret = retFull.salesReturn
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            ret.creditNoteNumber,
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                                        )
                                        Text(
                                            GstEngine.formatPaise(ret.totalRefundPaise),
                                            style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                            color = sem.danger
                                        )
                                    }
                                    Text(
                                        "Against ${ret.invoiceNumber} • ${ret.customerName}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        "Reason: ${ret.reason} • Restored: ${ret.restoredUnits} | Non-restored: ${ret.damagedOrExpiredUnits}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
