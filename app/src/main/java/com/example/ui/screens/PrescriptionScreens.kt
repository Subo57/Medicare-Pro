package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.data.local.CustomerEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PrescriptionEntity
import com.example.data.local.PrescriptionFull
import com.example.data.local.RefillReminderEntity
import com.example.domain.PharmacyFormatters
import com.example.domain.RolePermissions
import com.example.domain.Stage4Constants
import com.example.ui.components.KpiCard
import com.example.ui.components.SearchBarField
import com.example.ui.components.SearchableMedicineField
import com.example.ui.components.StatusPill
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.SecureAttachmentStore
import com.example.viewmodel.Stage4UiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrescriptionDashboardScreen(
    state: Stage4UiState,
    activeRole: String,
    onBack: () -> Unit,
    onOpenPrescription: (Long) -> Unit,
    onOpenAdd: () -> Unit,
    onOpenRefills: () -> Unit
) {
    val sem = LocalSemanticColors.current
    val allowed = RolePermissions.canViewPrescriptions(activeRole)
    var search by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf("ALL") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Prescriptions (Encrypted)") },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") }
                },
                actions = {
                    TextButton(onClick = onOpenRefills) { Text("Refills (${state.dueRefillCount})") }
                }
            )
        },
        floatingActionButton = {
            if (allowed) {
                FloatingActionButton(onClick = onOpenAdd, modifier = Modifier.testTag("add_rx_fab")) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add Prescription")
                }
            }
        }
    ) { inner ->
        if (!allowed) {
            Column(
                Modifier.fillMaxSize().padding(inner).padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(48.dp), tint = sem.danger)
                Spacer(Modifier.height(12.dp))
                Text("Restricted Medical Records", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Current role (${RolePermissions.displayName(activeRole)}) does not have access to encrypted patient prescriptions. Switch to Pharmacist or Owner in Settings.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@Scaffold
        }

        val filtered = remember(state.prescriptions, search, statusFilter) {
            val q = search.trim().lowercase()
            state.prescriptions.filter { pf ->
                val rx = pf.prescription
                val matchStatus = statusFilter == "ALL" || rx.status == statusFilter
                val matchQ = q.isBlank() ||
                    rx.prescriptionNumber.lowercase().contains(q) ||
                    rx.patientName.lowercase().contains(q) ||
                    rx.doctorName.lowercase().contains(q)
                matchStatus && matchQ
            }
        }

        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(color = sem.infoContainer, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Lock, null, tint = sem.onInfoContainer, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "AES-256 encrypted app-private storage. All prescriptions require manual pharmacist verification (no automated approval).",
                            style = MaterialTheme.typography.bodySmall,
                            color = sem.onInfoContainer
                        )
                    }
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KpiCard(
                        label = "Pending Verification",
                        value = state.pendingRxCount.toString(),
                        icon = Icons.Rounded.Warning,
                        accentColor = sem.warning,
                        accentContainer = sem.warningContainer,
                        modifier = Modifier.weight(1f)
                    )
                    KpiCard(
                        label = "Refills Due",
                        value = state.dueRefillCount.toString(),
                        icon = Icons.Rounded.Alarm,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                        onClick = onOpenRefills,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item {
                SearchBarField(query = search, onQueryChange = { search = it }, placeholder = "Search Rx #, patient, doctor...")
            }
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("ALL") + Stage4Constants.PRESCRIPTION_STATUSES) { s ->
                        FilterChip(
                            selected = statusFilter == s,
                            onClick = { statusFilter = s },
                            label = { Text(s.replace("_", " ")) }
                        )
                    }
                }
            }
            if (filtered.isEmpty()) {
                item { Text("No prescriptions found. Tap + to securely capture or upload a prescription.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(filtered, key = { it.prescription.id }) { pf ->
                val rx = pf.prescription
                val (bg, fg) = when (rx.status) {
                    "VERIFIED" -> sem.successContainer to sem.onSuccessContainer
                    "REJECTED" -> sem.dangerContainer to sem.onDangerContainer
                    "ARCHIVED" -> sem.infoContainer to sem.onInfoContainer
                    else -> sem.warningContainer to sem.onWarningContainer
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().clickable { onOpenPrescription(rx.id) }
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${rx.prescriptionNumber} • ${rx.patientName}", style = MaterialTheme.typography.titleMedium)
                            Text("Dr. ${rx.doctorName} • ${PharmacyFormatters.formatDate(rx.prescriptionDateMillis)}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("${pf.attachments.size} attachment(s) • ${pf.dispensingRecords.size} dispense link(s)", style = MaterialTheme.typography.labelSmall)
                        }
                        StatusPill(rx.status.replace("_", " "), bg, fg)
                    }
                }
            }
            item { Spacer(Modifier.height(72.dp)) }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddPrescriptionScreen(
    customers: List<CustomerEntity>,
    onBack: () -> Unit,
    onSave: (PrescriptionEntity, Uri?, Bitmap?, Int) -> Unit
) {
    val context = LocalContext.current
    var patientName by remember { mutableStateOf("") }
    var patientAge by remember { mutableStateOf("") }
    var doctorName by remember { mutableStateOf("") }
    var doctorRegNo by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("NEW") }
    var notes by remember { mutableStateOf("") }
    var selectedCustomer by remember { mutableStateOf<CustomerEntity?>(null) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var capturedBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val galleryPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            capturedBitmap = null
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
        if (bmp != null) {
            capturedBitmap = bmp
            selectedUri = null
        }
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) cameraLauncher.launch(null)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Add Prescription") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        }
    ) { inner ->
        Column(
            Modifier.fillMaxSize().padding(inner).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(patientName, { patientName = it }, label = { Text("Patient Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(patientAge, { patientAge = it }, label = { Text("Patient Age (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(doctorName, { doctorName = it }, label = { Text("Prescribing Doctor Name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(doctorRegNo, { doctorRegNo = it }, label = { Text("Doctor Reg. No. (Optional)") }, singleLine = true, modifier = Modifier.fillMaxWidth())

            Text("Link Customer (Optional)", style = MaterialTheme.typography.labelLarge)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(selected = selectedCustomer == null, onClick = { selectedCustomer = null }, label = { Text("None") })
                }
                items(customers.filter { !it.isWalkIn }) { c ->
                    FilterChip(selected = selectedCustomer?.id == c.id, onClick = { selectedCustomer = c; if (patientName.isBlank()) patientName = c.name }, label = { Text(c.name) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("NEW", "REFILL").forEach { cat ->
                    FilterChip(selected = category == cat, onClick = { category = cat }, label = { Text(cat) })
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
                            cameraLauncher.launch(null)
                        } else {
                            permLauncher.launch(Manifest.permission.CAMERA)
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.CameraAlt, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Capture")
                }
                OutlinedButton(
                    onClick = { galleryPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Photo Picker")
                }
            }

            if (capturedBitmap != null) {
                Image(
                    bitmap = capturedBitmap!!.asImageBitmap(),
                    contentDescription = "Captured prescription preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                )
            } else if (selectedUri != null) {
                StatusPill("Photo selected — will be encrypted on save", LocalSemanticColors.current.successContainer, LocalSemanticColors.current.onSuccessContainer)
            }

            OutlinedTextField(notes, { notes = it }, label = { Text("Pharmacist Notes") }, modifier = Modifier.fillMaxWidth(), minLines = 2)

            Button(
                enabled = patientName.isNotBlank() && doctorName.isNotBlank(),
                onClick = {
                    onSave(
                        PrescriptionEntity(
                            prescriptionNumber = "",
                            customerId = selectedCustomer?.id,
                            customerName = selectedCustomer?.name ?: "",
                            patientName = patientName,
                            patientAge = patientAge,
                            doctorName = doctorName,
                            doctorRegNo = doctorRegNo,
                            category = category,
                            notes = notes
                        ),
                        selectedUri,
                        capturedBitmap,
                        0
                    )
                },
                modifier = Modifier.fillMaxWidth().testTag("save_rx_btn")
            ) {
                Text("Save Encrypted Prescription")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrescriptionViewerScreen(
    rxFull: PrescriptionFull?,
    medicines: List<MedicineWithBatches>,
    secureStore: SecureAttachmentStore,
    activeRole: String,
    onBack: () -> Unit,
    onLogView: (String) -> Unit,
    onRotate: (Long) -> Unit,
    onCrop: (Long) -> Unit,
    onUpdateStatus: (Long, String, String) -> Unit,
    onDelete: (Long) -> Unit,
    onDispense: (Long, Long, String, Long, String, Int, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var showDispenseDialog by remember { mutableStateOf(false) }

    LaunchedEffect(rxFull?.prescription?.prescriptionNumber) {
        rxFull?.prescription?.prescriptionNumber?.let { onLogView(it) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(rxFull?.prescription?.prescriptionNumber ?: "Prescription") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } },
                actions = {
                    if (rxFull != null && RolePermissions.canVerifyPrescriptions(activeRole)) {
                        IconButton(onClick = { onDelete(rxFull.prescription.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Delete prescription")
                        }
                    }
                }
            )
        }
    ) { inner ->
        if (rxFull == null) {
            Box(Modifier.fillMaxSize().padding(inner), contentAlignment = Alignment.Center) { Text("Prescription not found.") }
            return@Scaffold
        }
        val rx = rxFull.prescription
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("${rx.patientName} ${if (rx.patientAge.isNotBlank()) "(${rx.patientAge}y)" else ""}", style = MaterialTheme.typography.titleLarge)
                        Text("Dr. ${rx.doctorName} ${if (rx.doctorRegNo.isNotBlank()) "• Reg ${rx.doctorRegNo}" else ""}", style = MaterialTheme.typography.bodyMedium)
                        Text("Status: ${rx.status.replace("_", " ")} • Date: ${PharmacyFormatters.formatDate(rx.prescriptionDateMillis)}", style = MaterialTheme.typography.bodySmall)
                        if (!rx.verifiedBy.isNullOrBlank()) {
                            Text("Verified by ${rx.verifiedBy}", style = MaterialTheme.typography.labelMedium, color = sem.success)
                        }
                        if (rx.notes.isNotBlank()) Text("Notes: ${rx.notes}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

            if (RolePermissions.canVerifyPrescriptions(activeRole)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Button(
                            onClick = { onUpdateStatus(rx.id, "VERIFIED", "") },
                            enabled = rx.status != "VERIFIED",
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.VerifiedUser, null, Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Verify")
                        }
                        OutlinedButton(
                            onClick = { onUpdateStatus(rx.id, "REJECTED", "") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Reject") }
                        OutlinedButton(
                            onClick = { onUpdateStatus(rx.id, "ARCHIVED", "") },
                            modifier = Modifier.weight(1f)
                        ) { Text("Archive") }
                    }
                }
                if (rx.status == "VERIFIED") {
                    item {
                        Button(onClick = { showDispenseDialog = true }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Rounded.MedicalServices, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Link Dispensed Medicine")
                        }
                    }
                }
            }

            items(rxFull.attachments, key = { it.id }) { att ->
                val bmp = remember(att.encryptedFileName) { secureStore.decodeBitmap(att.encryptedFileName, isPrescription = true) }
                Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Decrypted prescription scan",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(10.dp))
                            )
                        } else {
                            Text("Encrypted file unavailable.", color = sem.danger)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { onRotate(att.id) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.AutoMirrored.Rounded.RotateRight, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Rotate 90°")
                            }
                            OutlinedButton(onClick = { onCrop(att.id) }, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Rounded.Crop, null, Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Crop")
                            }
                        }
                    }
                }
            }

            if (rxFull.dispensingRecords.isNotEmpty()) {
                item { Text("Dispensing History", style = MaterialTheme.typography.titleMedium) }
                items(rxFull.dispensingRecords, key = { it.id }) { rec ->
                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${rec.medicineName} × ${rec.quantity}", style = MaterialTheme.typography.titleSmall)
                                Text("Batch ${rec.batchNumber} • ${rec.verifiedBy} • ${PharmacyFormatters.formatDate(rec.dispensedAt)}", style = MaterialTheme.typography.bodySmall)
                            }
                            if (rec.invoiceNumber.isNotBlank()) StatusPill(rec.invoiceNumber, sem.successContainer, sem.onSuccessContainer)
                        }
                    }
                }
            }
        }
    }

    if (showDispenseDialog && rxFull != null) {
        var selectedMed by remember { mutableStateOf<MedicineWithBatches?>(null) }
        var qtyText by remember { mutableStateOf("1") }
        var notes by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showDispenseDialog = false },
            title = { Text("Record Dispensed Medicine") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SearchableMedicineField(
                        medicines = medicines,
                        selected = selectedMed,
                        onSelect = { selectedMed = it }
                    )
                    OutlinedTextField(qtyText, { qtyText = it }, label = { Text("Quantity Dispensed") }, singleLine = true)
                    OutlinedTextField(notes, { notes = it }, label = { Text("Notes / Invoice Ref") })
                }
            },
            confirmButton = {
                Button(
                    enabled = selectedMed != null && selectedMed!!.activeBatches.isNotEmpty(),
                    onClick = {
                        val med = selectedMed!!
                        val batch = med.activeBatches.first()
                        onDispense(rxFull.prescription.id, med.medicine.id, med.medicine.name, batch.id, batch.batchNumber, qtyText.toIntOrNull() ?: 1, notes)
                        showDispenseDialog = false
                    }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showDispenseDialog = false }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RefillRemindersScreen(
    state: Stage4UiState,
    medicines: List<MedicineWithBatches>,
    onBack: () -> Unit,
    onSaveReminder: (RefillReminderEntity) -> Unit,
    onUpdateStatus: (RefillReminderEntity, String) -> Unit
) {
    val sem = LocalSemanticColors.current
    var showAdd by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Refill Reminders") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back") } }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { showAdd = true }) { Icon(Icons.Rounded.Add, contentDescription = "Add Reminder") }
        }
    ) { inner ->
        LazyColumn(
            Modifier.fillMaxSize().padding(inner),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (state.refillReminders.isEmpty()) {
                item { Text("No refill reminders scheduled yet.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(state.refillReminders, key = { it.id }) { rem ->
                Surface(shape = RoundedCornerShape(14.dp), border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${rem.customerName} • ${rem.medicineName.ifBlank { "Refill" }}", style = MaterialTheme.typography.titleMedium)
                            Text("Due ${PharmacyFormatters.formatDate(rem.reminderDateMillis)} (every ${rem.frequencyDays}d)", style = MaterialTheme.typography.bodySmall)
                            StatusPill(rem.status, if (rem.status == "COMPLETED") sem.successContainer else sem.warningContainer, if (rem.status == "COMPLETED") sem.onSuccessContainer else sem.onWarningContainer)
                        }
                        if (rem.status == "PENDING") {
                            IconButton(onClick = { onUpdateStatus(rem, "COMPLETED") }) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = "Mark completed", tint = sem.success)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAdd) {
        var customerName by remember { mutableStateOf("") }
        var mobile by remember { mutableStateOf("") }
        var selectedMed by remember { mutableStateOf<MedicineWithBatches?>(null) }
        var freqDays by remember { mutableStateOf(30) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("New Refill Reminder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(customerName, { customerName = it }, label = { Text("Customer Name *") }, singleLine = true)
                    OutlinedTextField(mobile, { mobile = it }, label = { Text("Mobile") }, singleLine = true)
                    SearchableMedicineField(medicines = medicines, selected = selectedMed, onSelect = { selectedMed = it })
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(Stage4Constants.REFILL_FREQUENCIES) { f ->
                            FilterChip(selected = freqDays == f, onClick = { freqDays = f }, label = { Text("${f}d") })
                        }
                    }
                }
            },
            confirmButton = {
                Button(enabled = customerName.isNotBlank(), onClick = {
                    onSaveReminder(
                        RefillReminderEntity(
                            customerName = customerName.trim(),
                            customerMobile = mobile.trim(),
                            medicineId = selectedMed?.medicine?.id,
                            medicineName = selectedMed?.medicine?.name ?: "",
                            reminderDateMillis = System.currentTimeMillis() + freqDays.toLong() * 86_400_000L,
                            frequencyDays = freqDays
                        )
                    )
                    showAdd = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}
