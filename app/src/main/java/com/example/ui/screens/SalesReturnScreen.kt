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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SalesInvoiceFull
import com.example.data.repository.ReturnLineRequest
import com.example.domain.GstEngine
import com.example.domain.ReturnCondition
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SalesReturnScreen(
    invoiceFull: SalesInvoiceFull?,
    onBack: () -> Unit,
    onRequestSubmitReturn: (List<ReturnLineRequest>, String, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    val qtyMap = remember { mutableStateMapOf<Long, Int>() }
    val condMap = remember { mutableStateMapOf<Long, ReturnCondition>() }
    var reason by remember { mutableStateOf("Customer returned unused strip") }
    var refundMode by remember { mutableStateOf("CASH") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Return • ${invoiceFull?.invoice?.invoiceNumber ?: ""}") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                }
            )
        }
    ) { innerPadding ->
        if (invoiceFull == null) {
            Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.Center) { Text("Invoice not found.") }
            return@Scaffold
        }

        val totalRefundPaise = invoiceFull.items.sumOf { item ->
            val rQty = qtyMap[item.id] ?: 0
            GstEngine.calculateReturnRefundPaise(item.lineTotalPaise, item.quantity, rQty)
        }

        Box(Modifier.fillMaxSize().padding(innerPadding), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxSize().widthIn(max = 840.dp)) {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        Surface(shape = RoundedCornerShape(14.dp), color = sem.warningContainer, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                "Safety Rule: Only Resellable & unexpired batches are restored to inventory. Damaged/Expired returns are logged separately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = sem.onWarningContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }

                    items(invoiceFull.items, key = { "ritem_${it.id}" }) { item ->
                        val maxEligible = (item.quantity - item.returnedQty).coerceAtLeast(0)
                        val selectedQty = qtyMap[item.id] ?: 0
                        val selectedCond = condMap[item.id] ?: ReturnCondition.RESELLABLE

                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.medicineName, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            "Batch ${item.batchNumber} • Eligible: $maxEligible / ${item.quantity}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(onClick = { qtyMap[item.id] = (selectedQty - 1).coerceAtLeast(0) }) {
                                            Icon(Icons.Rounded.Remove, contentDescription = "Less")
                                        }
                                        Text("$selectedQty", style = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMono))
                                        IconButton(onClick = { qtyMap[item.id] = (selectedQty + 1).coerceAtMost(maxEligible) }) {
                                            Icon(Icons.Rounded.Add, contentDescription = "More")
                                        }
                                    }
                                }
                                if (selectedQty > 0) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        ReturnCondition.entries.forEach { cond ->
                                            FilterChip(
                                                selected = selectedCond == cond,
                                                onClick = { condMap[item.id] = cond },
                                                label = { Text(cond.label, style = MaterialTheme.typography.labelSmall) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = reason,
                            onValueChange = { reason = it },
                            label = { Text("Return Reason *") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(8.dp))
                        Text("Refund Mode", style = MaterialTheme.typography.labelLarge)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("CASH", "UPI", "CREDIT_NOTE").forEach { m ->
                                FilterChip(selected = refundMode == m, onClick = { refundMode = m }, label = { Text(m.replace("_", " ")) })
                            }
                        }
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Refund / Credit Note", style = MaterialTheme.typography.labelSmall)
                            Text(
                                GstEngine.formatPaise(totalRefundPaise),
                                style = MaterialTheme.typography.headlineSmall.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold),
                                color = sem.danger
                            )
                        }
                        Button(
                            onClick = {
                                val reqs = invoiceFull.items.mapNotNull { item ->
                                    val q = qtyMap[item.id] ?: 0
                                    if (q <= 0) null
                                    else ReturnLineRequest(item.id, q, condMap[item.id] ?: ReturnCondition.RESELLABLE)
                                }
                                onRequestSubmitReturn(reqs, reason, refundMode)
                            },
                            enabled = totalRefundPaise > 0L,
                            colors = ButtonDefaults.buttonColors(containerColor = sem.danger),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Process Return (PIN)")
                        }
                    }
                }
            }
        }
    }
}
