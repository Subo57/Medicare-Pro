package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.MedicineWithBatches
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

/**
 * Matches a medicine against multi-word keywords across name, generic/salt, brand,
 * manufacturer, composition, barcode, category, and HSN code.
 */
fun matchesMedicineKeywords(mwb: MedicineWithBatches, rawQuery: String): Boolean {
    val tokens = rawQuery.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (tokens.isEmpty()) return true
    val m = mwb.medicine
    val haystack = buildString {
        append(m.name).append(' ')
        append(m.genericName).append(' ')
        append(m.brandName).append(' ')
        append(m.manufacturer).append(' ')
        append(m.composition).append(' ')
        append(m.strength).append(' ')
        append(m.category).append(' ')
        append(m.barcode).append(' ')
        append(m.hsnCode)
    }.lowercase()
    return tokens.all { haystack.contains(it) }
}

/**
 * Outlined selector field that opens a dedicated keyword-searchable medicine picker dialog.
 * Avoids ExposedDropdownMenu keyboard overlap inside AlertDialogs and works reliably at
 * large system font scales.
 */
@Composable
fun SearchableMedicineField(
    medicines: List<MedicineWithBatches>,
    selected: MedicineWithBatches?,
    onSelect: (MedicineWithBatches) -> Unit,
    label: String = "Medicine *",
    modifier: Modifier = Modifier
) {
    var showPicker by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selected?.medicine?.name ?: "",
            onValueChange = {},
            readOnly = true,
            singleLine = true,
            label = { Text(label, maxLines = 1) },
            placeholder = { Text("Tap to search medicine", maxLines = 1) },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                Icon(
                    Icons.Rounded.ArrowDropDown,
                    contentDescription = "Select Medicine"
                )
            },
            supportingText = if (selected != null) {
                {
                    Text(
                        "${selected.medicine.genericName} • ${selected.medicine.manufacturer}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            } else null,
            modifier = Modifier.fillMaxWidth()
        )
        // Transparent click overlay so tapping anywhere on the readOnly OutlinedTextField opens picker
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable(enabled = medicines.isNotEmpty()) { showPicker = true }
                .testTag("searchable_medicine_field")
        )
    }

    if (showPicker) {
        SearchableMedicineDialog(
            medicines = medicines,
            selectedId = selected?.medicine?.id,
            onDismiss = { showPicker = false },
            onSelect = { med ->
                onSelect(med)
                showPicker = false
            }
        )
    }
}

@Composable
fun SearchableMedicineDialog(
    medicines: List<MedicineWithBatches>,
    selectedId: Long?,
    onDismiss: () -> Unit,
    onSelect: (MedicineWithBatches) -> Unit
) {
    val sem = LocalSemanticColors.current
    var query by remember { mutableStateOf("") }
    val filtered = remember(medicines, query) {
        medicines.filter { matchesMedicineKeywords(it, query) }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "Select Medicine",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    placeholder = { Text("Search name, salt, brand, barcode...") },
                    leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                    },
                    trailingIcon = {
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("medicine_picker_search_input")
                )

                Text(
                    text = if (query.isBlank()) {
                        "Showing all ${medicines.size} medicine(s)"
                    } else {
                        "Found ${filtered.size} of ${medicines.size} matching \"$query\""
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (filtered.isEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "No medicines match \"$query\"",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = { query = "" }) {
                                Text("Clear search")
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(filtered, key = { it.medicine.id }) { mwb ->
                            val m = mwb.medicine
                            val isSelected = m.id == selectedId
                            Surface(
                                onClick = { onSelect(mwb) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    }
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("medicine_picker_item_${m.id}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = m.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "${m.genericName} • ${m.manufacturer}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(Modifier.height(2.dp))
                                        Text(
                                            text = "Stock: ${mwb.sellableStock} • GST ${m.defaultGstPercent}% • ${m.packSize}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = if (mwb.sellableStock <= m.minStockLevel) sem.warning else sem.success,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (isSelected) {
                                        Spacer(Modifier.width(8.dp))
                                        Icon(
                                            Icons.Rounded.CheckCircle,
                                            contentDescription = "Selected",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
