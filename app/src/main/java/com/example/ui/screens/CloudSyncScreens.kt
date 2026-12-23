package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.CloudSyncRecordEntity
import com.example.data.local.DeviceRegistrationEntity
import com.example.data.local.SyncConflictEntity
import com.example.domain.PharmacyFormatters
import com.example.domain.SyncStatusSummary
import com.example.ui.theme.JetBrainsMono
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CloudSyncDashboardScreen(
    summary: SyncStatusSummary,
    isSyncing: Boolean,
    records: List<CloudSyncRecordEntity>,
    devices: List<DeviceRegistrationEntity>,
    onSyncNow: () -> Unit,
    onRetryFailed: () -> Unit,
    onOpenAuth: () -> Unit,
    onOpenConflicts: () -> Unit,
    onBack: () -> Unit,
    deviceBackups: List<File> = emptyList(),
    onSaveToDeviceFolder: () -> Unit = {},
    googleDriveConnected: Boolean = false,
    googleDriveLastBackupMillis: Long = 0L,
    googleDriveRecordCount: Int = 0,
    googleDriveIsWorking: Boolean = false,
    googleDriveStatusMessage: String = "",
    googleDriveLastError: String? = null,
    onBackupToGoogleDrive: () -> Unit = {},
    onRestoreFromGoogleDrive: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Cloud Sync Dashboard") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("cloud_sync_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Icon(
                                if (summary.isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(Modifier.weight(1f)) {
                                Text("Status: ${summary.statusLabel}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    summary.userEmail ?: "Not signed in (Offline-first active)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(onClick = onOpenAuth, modifier = Modifier.heightIn(min = 48.dp).testTag("open_google_auth_btn")) {
                                Text(if (summary.isSignedIn) "Account" else "Sign In")
                            }
                        }
                        Text(
                            "Last Sync: ${summary.lastSyncAtMillis?.let { PharmacyFormatters.formatDateTime(it) } ?: "Never"}",
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            SyncStatChip("Pending", summary.pendingCount)
                            SyncStatChip("Synced", summary.syncedCount)
                            SyncStatChip("Failed", summary.failedCount)
                            SyncStatChip("Conflicts", summary.openConflictsCount)
                        }
                        Text(
                            text = if (summary.isSignedIn) {
                                "Destination: Your Google email (${summary.userEmail}) + this device"
                            } else {
                                "Destination: This device (Sign in with Google to also save to your email)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onSyncNow,
                                enabled = !isSyncing,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sync_now_btn")
                            ) {
                                if (isSyncing) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                                else Text("Sync Now")
                            }
                            OutlinedButton(
                                onClick = onRetryFailed,
                                enabled = summary.failedCount > 0 && !isSyncing,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("retry_sync_btn")
                            ) { Text("Retry Failed") }
                        }
                        OutlinedButton(
                            onClick = onSaveToDeviceFolder,
                            enabled = !isSyncing,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("save_backup_device_btn")
                        ) {
                            Icon(Icons.Rounded.SaveAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save Backup File to Device Folder")
                        }
                        if (summary.openConflictsCount > 0) {
                            FilledTonalButton(
                                onClick = onOpenConflicts,
                                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            ) { Text("Resolve ${summary.openConflictsCount} Conflict(s)") }
                        }
                        if (!summary.lastError.isNullOrBlank()) {
                            Text(summary.lastError, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }

            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("cloud_sync_gdrive_db_card")
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Rounded.CloudUpload, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Google Drive Database",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    "Saves .json + .csv in Drive/Medicare Pro (no Firestore quota)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = when {
                                googleDriveIsWorking && googleDriveStatusMessage.isNotBlank() -> googleDriveStatusMessage
                                googleDriveLastBackupMillis > 0L ->
                                    "Last Drive backup: ${PharmacyFormatters.formatDateTime(googleDriveLastBackupMillis)} · $googleDriveRecordCount records"
                                googleDriveConnected -> "Connected · Ready to back up your pharmacy registers."
                                else -> "Not connected yet · Uses your personal Google Drive (drive.file)."
                            },
                            fontFamily = JetBrainsMono,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (!googleDriveLastError.isNullOrBlank()) {
                            Text(
                                text = googleDriveLastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onBackupToGoogleDrive,
                                enabled = !googleDriveIsWorking,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sync_gdrive_backup_btn")
                            ) {
                                if (googleDriveIsWorking) {
                                    CircularProgressIndicator(
                                        Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Text(if (googleDriveConnected) "Back Up to Drive" else "Connect & Back Up")
                                }
                            }
                            OutlinedButton(
                                onClick = onRestoreFromGoogleDrive,
                                enabled = !googleDriveIsWorking,
                                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("sync_gdrive_restore_btn")
                            ) {
                                Text("Restore Drive")
                            }
                        }
                    }
                }
            }

            if (devices.isNotEmpty()) {
                item { Text("Registered Devices (${devices.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
                items(devices, key = { it.id }) { dev ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text("${dev.deviceName}${if (dev.isCurrentDevice) " (This Device)" else ""}", style = MaterialTheme.typography.labelLarge)
                            Text("Branch: ${dev.activeBranchCode} · Last seen: ${PharmacyFormatters.formatDateTime(dev.lastSeenAtMillis)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            if (deviceBackups.isNotEmpty()) {
                item { Text("Saved Device Backups (${deviceBackups.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
                items(deviceBackups.take(5), key = { it.absolutePath }) { f ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Text(f.name, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${(f.length() / 1024.0).let { if (it < 1.0) "${f.length()} B" else "%.1f KB".format(it) }} · Saved ${PharmacyFormatters.formatDateTime(f.lastModified())}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                }
            }

            item { Text("Recent Outbox Queue (${records.size})", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)) }
            items(records.take(30), key = { it.id }) { r ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${r.entityType} · ${r.entityKey}", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "${r.branchCode} · v${r.clientVersion} · ${r.operation}${if (!r.lastError.isNullOrBlank()) " · ${r.lastError}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (r.syncStatus == "FAILED" || r.syncStatus == "CONFLICT") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(r.syncStatus, fontFamily = JetBrainsMono, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
    }
}

@Composable
private fun SyncStatChip(label: String, count: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(count.toString(), fontFamily = JetBrainsMono, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SyncConflictsScreen(
    conflicts: List<SyncConflictEntity>,
    onResolve: (Long, String, String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    var noteTarget by remember { mutableStateOf<SyncConflictEntity?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Sync Conflicts") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("conflicts_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        if (conflicts.isEmpty()) {
            Box(Modifier.fillMaxSize().padding(padding).padding(24.dp), contentAlignment = Alignment.Center) {
                Text("No synchronization conflicts detected. Your branch data is consistent.")
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(conflicts, key = { it.id }) { c ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, if (c.status == "OPEN") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${c.entityType} · ${c.entityKey}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Text(c.status, style = MaterialTheme.typography.labelSmall)
                            }
                            Text("Local: ${c.localSummary} (v${c.localVersion})", style = MaterialTheme.typography.bodySmall)
                            Text("Cloud: ${c.cloudSummary} (v${c.cloudVersion})", style = MaterialTheme.typography.bodySmall)
                            if (c.status == "OPEN") {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(onClick = { onResolve(c.id, "KEEP_LOCAL", "Kept local version") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Keep Local") }
                                    OutlinedButton(onClick = { onResolve(c.id, "ACCEPT_CLOUD", "Accepted cloud version") }, modifier = Modifier.weight(1f).heightIn(min = 48.dp)) { Text("Use Cloud") }
                                }
                                TextButton(onClick = { noteTarget = c }, modifier = Modifier.heightIn(min = 48.dp)) { Text("Merge with Audit Note") }
                            } else {
                                Text("Resolved by ${c.resolvedBy ?: "User"}: ${c.resolutionNote.orEmpty()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    noteTarget?.let { target ->
        var note by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { noteTarget = null },
            title = { Text("Merge Conflict Note") },
            text = {
                OutlinedTextField(value = note, onValueChange = { note = it }, label = { Text("Resolution note") }, modifier = Modifier.fillMaxWidth())
            },
            confirmButton = {
                Button(onClick = {
                    onResolve(target.id, "MERGE_NOTES", note)
                    noteTarget = null
                }) { Text("Save Merge") }
            },
            dismissButton = { TextButton(onClick = { noteTarget = null }) { Text("Cancel") } }
        )
    }
}
