package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AssignmentReturn
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Payments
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SalesInvoiceFull
import com.example.data.local.SalesReturnFull
import com.example.domain.AmountInWords
import com.example.domain.GstEngine
import com.example.domain.PaymentMode
import com.example.domain.PharmacyFormatters
import com.example.ui.components.InfoStatRow
import com.example.ui.components.StatusPill
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import java.math.BigDecimal

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InvoiceDetailScreen(
    invoiceFull: SalesInvoiceFull?,
    returns: List<SalesReturnFull>,
    onBack: () -> Unit,
    onPreviewPdf: (SalesInvoiceFull) -> Unit,
    onShareWhatsApp: (SalesInvoiceFull) -> Unit,
    onPrintPdf: (SalesInvoiceFull) -> Unit,
    onThermalPrint: (SalesInvoiceFull) -> Unit,
    onOpenReturn: (Long) -> Unit,
    onRecordPayment: (Long, PaymentMode, Long, String) -> Unit,
    onRequestCancel: (Long, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var showPaymentDialog by remember { mutableStateOf(false) }
    var showCancelDialog by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(invoiceFull?.invoice?.invoiceNumber ?: "Invoice Detail") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        if (invoiceFull == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) {
                Text("Invoice not found.")
            }
            return@Scaffold
        }
        val inv = invoiceFull.invoice

        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(18.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(inv.invoiceNumber, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                StatusPill(
                                    inv.paymentStatus,
                                    MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.2f),
                                    MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Text(
                                "${inv.customerName} • ${PharmacyFormatters.formatDateTime(inv.createdAt)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                GstEngine.formatPaise(inv.grandTotalPaise),
                                style = MaterialTheme.typography.displaySmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                            )
                            Text(
                                AmountInWords.toIndianWords(inv.grandTotalPaise),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                            )
                        }
                    }
                }

                // Actions: PDF, WhatsApp, Print, Thermal
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onPreviewPdf(invoiceFull) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.PictureAsPdf, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("PDF", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { onShareWhatsApp(invoiceFull) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Share, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Share", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(onClick = { onPrintPdf(invoiceFull) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Print, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Print", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { onThermalPrint(invoiceFull) }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Print, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Thermal ESC/POS", style = MaterialTheme.typography.labelSmall)
                        }
                        if (inv.status != "CANCELLED" && inv.status != "RETURNED") {
                            Button(onClick = { onOpenReturn(inv.id) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.AssignmentReturn, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Return / CN", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }

                if (inv.balanceDuePaise > 0 && inv.status != "CANCELLED") {
                    item {
                        Button(
                            onClick = { showPaymentDialog = true },
                            colors = ButtonDefaults.buttonColors(containerColor = sem.success),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Icon(Icons.Rounded.Payments, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Collect Balance Due (${GstEngine.formatPaise(inv.balanceDuePaise)})")
                        }
                    }
                }

                // Line items
                item { Text("Items (${invoiceFull.items.size})", style = MaterialTheme.typography.titleMedium) }
                items(invoiceFull.items, key = { "iitem_${it.id}" }) { item ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(item.medicineName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Batch ${item.batchNumber} • Exp ${PharmacyFormatters.formatMonthYear(item.expiryDateMillis)} • HSN ${item.hsnCode}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    "${item.quantity} × ${GstEngine.formatPaise(item.sellingPricePaise)} • GST ${item.gstPercent}%" +
                                        if (item.returnedQty > 0) " • Returned: ${item.returnedQty}" else "",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            Text(
                                GstEngine.formatPaise(item.lineTotalPaise),
                                style = MaterialTheme.typography.titleSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold)
                            )
                        }
                    }
                }

                // Totals & Tax breakdown
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text("Tax & Totals Summary", style = MaterialTheme.typography.titleSmall)
                            Spacer(Modifier.height(6.dp))
                            InfoStatRow("Taxable Value", GstEngine.formatPaise(inv.subtotalTaxablePaise))
                            if (inv.isInterState) {
                                InfoStatRow("IGST", GstEngine.formatPaise(inv.igstTotalPaise))
                            } else {
                                InfoStatRow("CGST", GstEngine.formatPaise(inv.cgstTotalPaise))
                                InfoStatRow("SGST", GstEngine.formatPaise(inv.sgstTotalPaise))
                            }
                            InfoStatRow("Round Off", GstEngine.formatPaise(inv.roundOffPaise))
                            HorizontalDivider(Modifier.padding(vertical = 6.dp))
                            InfoStatRow("Grand Total", GstEngine.formatPaise(inv.grandTotalPaise))
                            InfoStatRow("Paid", GstEngine.formatPaise(inv.amountPaidPaise), sem.success)
                            if (inv.balanceDuePaise > 0) InfoStatRow("Balance Due", GstEngine.formatPaise(inv.balanceDuePaise), sem.danger)
                        }
                    }
                }

                // Payment History
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("Payment History (${invoiceFull.payments.size})", style = MaterialTheme.typography.titleSmall)
                            invoiceFull.payments.forEach { p ->
                                InfoStatRow(
                                    "${p.paymentMode}${if (p.referenceNumber.isNotBlank()) " (${p.referenceNumber})" else ""}",
                                    GstEngine.formatPaise(p.amountPaise)
                                )
                            }
                        }
                    }
                }

                // Credit notes linked
                if (returns.isNotEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = sem.warningContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text("Linked Credit Notes", style = MaterialTheme.typography.titleSmall, color = sem.onWarningContainer)
                                returns.forEach { r ->
                                    Text(
                                        "${r.salesReturn.creditNoteNumber}: ${GstEngine.formatPaise(r.salesReturn.totalRefundPaise)} (${r.salesReturn.reason})",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = sem.onWarningContainer
                                    )
                                }
                            }
                        }
                    }
                }

                if (inv.status == "CANCELLED") {
                    item {
                        Surface(shape = RoundedCornerShape(14.dp), color = sem.dangerContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "CANCELLED by ${inv.cancelledBy ?: "Admin"} — Reason: ${inv.cancelReason ?: "—"}",
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                color = sem.onDangerContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                } else {
                    item {
                        OutlinedButton(
                            onClick = { showCancelDialog = true },
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = sem.danger),
                            border = BorderStroke(1.dp, sem.danger.copy(alpha = 0.5f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Cancel, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Cancel Invoice (Requires Admin PIN)")
                        }
                    }
                }
            }
        }
    }

    if (showPaymentDialog && invoiceFull != null) {
        var amountStr by remember { mutableStateOf(GstEngine.fromPaise(invoiceFull.invoice.balanceDuePaise).toPlainString()) }
        var refStr by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf(PaymentMode.UPI) }

        AlertDialog(
            onDismissRequest = { showPaymentDialog = false },
            title = { Text("Record Follow-up Payment") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(PaymentMode.CASH, PaymentMode.UPI, PaymentMode.DEBIT_CARD).forEach { m ->
                            FilterChip(selected = mode == m, onClick = { mode = m }, label = { Text(m.label, style = MaterialTheme.typography.labelSmall) })
                        }
                    }
                    OutlinedTextField(value = amountStr, onValueChange = { amountStr = it }, label = { Text("Amount (₹)") }, singleLine = true)
                    OutlinedTextField(value = refStr, onValueChange = { refStr = it }, label = { Text("Reference / UTR") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(onClick = {
                    val paise = amountStr.toBigDecimalOrNull()?.let { GstEngine.toPaise(it.max(BigDecimal.ZERO)) } ?: 0L
                    if (paise > 0L) {
                        onRecordPayment(invoiceFull.invoice.id, mode, paise, refStr)
                        showPaymentDialog = false
                    }
                }) { Text("Save Payment") }
            },
            dismissButton = { TextButton(onClick = { showPaymentDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCancelDialog && invoiceFull != null) {
        var reason by remember { mutableStateOf("Entered in error") }
        AlertDialog(
            onDismissRequest = { showCancelDialog = false },
            title = { Text("Cancel Invoice?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Completed invoices are never deleted. Cancelling marks it CANCELLED with an audit trail and restores eligible unexpired stock.")
                    OutlinedTextField(value = reason, onValueChange = { reason = it }, label = { Text("Cancellation Reason *") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showCancelDialog = false
                        onRequestCancel(invoiceFull.invoice.id, reason)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = sem.danger)
                ) { Text("Proceed (PIN)") }
            },
            dismissButton = { TextButton(onClick = { showCancelDialog = false }) { Text("Back") } }
        )
    }
}
