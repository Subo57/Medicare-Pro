package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.local.BillingAuthManager
import com.example.data.local.PharmacySettingsEntity
import com.example.domain.AppLanguage
import com.example.domain.RolePermissions
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.utils.ThermalPrinterDevice
import com.example.utils.ThermalPrinterManager
import com.example.viewmodel.PharmacyUiState
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    uiState: PharmacyUiState,
    onSaveSettings: (PharmacySettingsEntity) -> Unit,
    onLanguageSelect: (AppLanguage) -> Unit,
    onThemeSelect: (String) -> Unit,
    onExportCsv: () -> Unit,
    activeRole: String = "OWNER",
    onRoleChangeWithPassword: (role: String, password: String) -> Result<String> = { _, _ ->
        Result.failure(SecurityException("Admin password required to change roles."))
    },
    onUpdateAdminPassword: (currentPass: String, newPass: String) -> Result<Unit> = { _, _ ->
        Result.failure(SecurityException("Unable to update admin password."))
    },
    onExportLocalBackup: () -> Unit = {},
    onExportDriveBackup: () -> Unit = {},
    onImportLocalBackup: () -> Unit = {},
    onImportDriveBackup: () -> Unit = {},
    localBackupFolderLabel: String = "Documents/Medicare Pro",
    localBackupLastSavedMillis: Long = 0L,
    localBackupRecordCount: Int = 0,
    localBackupIsSaving: Boolean = false,
    onSaveLocalDriveBackupNow: () -> Unit = {},
    onChooseLocalBackupFolder: () -> Unit = {},
    onRoleChangeWithAdmin: (role: String, verifiedEmail: String?, isEmailVerified: Boolean) -> Result<String> = { _, _, _ ->
        Result.failure(SecurityException("Admin password required to change roles."))
    },
    onUpdatePinWithAdmin: (newPin: String, verifiedEmail: String?, isEmailVerified: Boolean) -> Result<Unit> = { _, _, _ ->
        Result.failure(SecurityException("Admin password required to update Admin PIN."))
    },
    registeredOwnerEmail: String = "",
    lastVerifiedAdminEmail: String = "",
    savedPrinterName: String = "",
    savedPrinterAddress: String = "",
    savedPrinterWidth: Int = 58,
    onSavePrinter: (String, String, Int) -> Unit = { _, _, _ -> },
    expiryAlertsEnabled: Boolean = true,
    lowStockAlertsEnabled: Boolean = true,
    paymentAlertsEnabled: Boolean = true,
    onSaveAlertSettings: (Boolean, Boolean, Boolean) -> Unit = { _, _, _ -> },
    onOpenOrgDashboard: () -> Unit = {},
    onOpenBranches: () -> Unit = {},
    onOpenCloudSync: () -> Unit = {},
    onOpenTransfers: () -> Unit = {},
    onOpenNotificationCenter: () -> Unit = {},
    onBack: () -> Unit = {},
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
    val s = uiState.strings
    val sem = LocalSemanticColors.current
    val current = uiState.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var pharmacyName by remember { mutableStateOf(current.pharmacyName) }
    var address by remember { mutableStateOf(current.address) }
    var contact by remember { mutableStateOf(current.contactNumber) }
    var gstin by remember { mutableStateOf(current.gstin) }
    var dl20B by remember { mutableStateOf(current.drugLicense20B) }
    var dl21B by remember { mutableStateOf(current.drugLicense21B) }
    var invoicePrefix by remember { mutableStateOf(current.invoicePrefix) }
    var nearExpiryDays by remember { mutableStateOf(current.nearExpiryAlertDays.toString()) }

    var currentPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var showCurrentPassword by remember { mutableStateOf(false) }
    var showNewPassword by remember { mutableStateOf(false) }
    var passwordFeedback by remember { mutableStateOf<String?>(null) }
    var passwordFeedbackIsError by remember { mutableStateOf(false) }

    var roleFeedback by remember { mutableStateOf<String?>(null) }
    var roleFeedbackIsError by remember { mutableStateOf(false) }
    var pendingRoleTarget by remember { mutableStateOf<String?>(null) }
    var localLastAdminEmail by remember(lastVerifiedAdminEmail) { mutableStateOf(lastVerifiedAdminEmail) }

    var discoveredPrinters by remember { mutableStateOf<List<ThermalPrinterDevice>>(emptyList()) }
    var printerStatus by remember { mutableStateOf<String?>(null) }
    var paperWidth by remember { mutableIntStateOf(savedPrinterWidth) }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        ThermalPrinterManager.listPairedPrinters(context)
            .onSuccess {
                discoveredPrinters = it
                printerStatus = if (it.isEmpty()) "No paired Bluetooth printers found." else "Found ${it.size} paired printer(s)."
            }
            .onFailure { printerStatus = it.message }
    }

    LaunchedEffect(current.pharmacyName, current.gstin, current.address, current.drugLicense20B) {
        pharmacyName = current.pharmacyName
        address = current.address
        contact = current.contactNumber
        gstin = current.gstin
        dl20B = current.drugLicense20B
        dl21B = current.drugLicense21B
        invoicePrefix = current.invoicePrefix
        nearExpiryDays = current.nearExpiryAlertDays.toString()
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("settings_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = s.navSettings,
                            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Text(
                            text = "Store compliance, EN/MR/HI language, thermal printer & backup",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Stage 7: Multi-Branch & Cloud Control Hub
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
                            Spacer(Modifier.width(8.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Multi-Branch & Cloud Control", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                Text(
                                    "Centralized dashboard, branches, stock transfers & offline-first cloud sync",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(onClick = onOpenOrgDashboard, modifier = Modifier.testTag("open_org_dashboard_btn")) {
                                Text("Branch Hub")
                            }
                            OutlinedButton(onClick = onOpenBranches, modifier = Modifier.testTag("open_branches_btn")) {
                                Text("Branches")
                            }
                            OutlinedButton(onClick = onOpenTransfers, modifier = Modifier.testTag("open_transfers_btn")) {
                                Text("Transfers")
                            }
                            OutlinedButton(onClick = onOpenCloudSync, modifier = Modifier.testTag("open_cloud_sync_btn")) {
                                Text("Cloud Sync")
                            }
                        }

                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                Icons.Rounded.Backup,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "Database Backup & Restore (Local / Google Drive)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Text(
                            "Auto-Backup Active (Survives Uninstall & Data Clear)",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth().testTag("local_auto_backup_status_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "Folder: $localBackupFolderLabel (.json + .csv)",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        localBackupIsSaving -> "Saving latest inventory & registers in background..."
                                        localBackupLastSavedMillis > 0L -> "Last saved: ${com.example.domain.PharmacyFormatters.formatDateTime(localBackupLastSavedMillis)} • $localBackupRecordCount records"
                                        else -> "Waiting for first auto-save (or tap Save Now below)."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onSaveLocalDriveBackupNow,
                                enabled = !localBackupIsSaving,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("local_auto_backup_save_now_btn")
                            ) {
                                Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (localBackupIsSaving) "Saving..." else "Save Now",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            OutlinedButton(
                                onClick = onChooseLocalBackupFolder,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("local_auto_backup_folder_btn")
                            ) {
                                Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Choose Folder", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text(
                            "Export your pharmacy database to device/Drive or restore from any saved .json or .csv backup:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.9f)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onExportLocalBackup,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("branch_export_local_btn")
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export Local", style = MaterialTheme.typography.labelSmall)
                            }
                            Button(
                                onClick = onExportDriveBackup,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("branch_export_drive_btn")
                            ) {
                                Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Export Drive", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onImportLocalBackup,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("branch_import_local_btn")
                            ) {
                                Icon(Icons.Rounded.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Import JSON/CSV", style = MaterialTheme.typography.labelSmall)
                            }
                            OutlinedButton(
                                onClick = onImportDriveBackup,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("branch_import_drive_btn")
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Import Drive", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 4.dp),
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.2f)
                        )
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(
                                Icons.Rounded.CloudUpload,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                "Google Drive Database (Free Personal Cloud)",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth().testTag("google_drive_db_status_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = if (googleDriveConnected) {
                                        "Connected · Google Drive / Medicare Pro (.json + .csv)"
                                    } else {
                                        "Not connected · Uses your free Google Drive (drive.file)"
                                    },
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = when {
                                        googleDriveIsWorking && googleDriveStatusMessage.isNotBlank() -> googleDriveStatusMessage
                                        googleDriveLastBackupMillis > 0L -> "Last Drive backup: ${com.example.domain.PharmacyFormatters.formatDateTime(googleDriveLastBackupMillis)} • $googleDriveRecordCount records"
                                        else -> "Tap Back Up to Drive to create your personal cloud database."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (!googleDriveLastError.isNullOrBlank()) {
                                    Text(
                                        text = googleDriveLastError,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onBackupToGoogleDrive,
                                enabled = !googleDriveIsWorking,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("google_drive_backup_now_btn")
                            ) {
                                if (googleDriveIsWorking) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                } else {
                                    Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    if (googleDriveConnected) "Back Up to Drive" else "Connect & Back Up",
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            OutlinedButton(
                                onClick = onRestoreFromGoogleDrive,
                                enabled = !googleDriveIsWorking,
                                modifier = Modifier.weight(1f).height(48.dp).testTag("google_drive_restore_btn")
                            ) {
                                Icon(Icons.Rounded.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Restore Drive DB", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // Thermal Printer (Bluetooth ESC/POS 58mm / 80mm)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Print, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text("Thermal Printer (ESC/POS)", style = MaterialTheme.typography.titleMedium)
                        }
                        Text(
                            text = if (savedPrinterAddress.isNotBlank()) "Saved: $savedPrinterName ($savedPrinterWidth mm)" else "No printer configured (PDF export still works)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(58, 80).forEach { w ->
                                FilterChip(
                                    selected = paperWidth == w,
                                    onClick = {
                                        paperWidth = w
                                        if (savedPrinterAddress.isNotBlank()) onSavePrinter(savedPrinterName, savedPrinterAddress, w)
                                    },
                                    label = { Text("${w}mm Roll") }
                                )
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        btPermLauncher.launch(arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN))
                                    } else {
                                        ThermalPrinterManager.listPairedPrinters(context)
                                            .onSuccess {
                                                discoveredPrinters = it
                                                printerStatus = if (it.isEmpty()) "No paired Bluetooth printers found." else "Found ${it.size} printer(s)."
                                            }
                                            .onFailure { printerStatus = it.message }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Discover Paired") }
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        val bytes = ThermalPrinterManager.buildTestPrintBytes(current, paperWidth)
                                        ThermalPrinterManager.sendBytesToPrinter(context, savedPrinterAddress, bytes)
                                            .onSuccess { printerStatus = "Test receipt sent!" }
                                            .onFailure { printerStatus = it.message }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) { Text("Test Print") }
                        }
                        if (discoveredPrinters.isNotEmpty()) {
                            discoveredPrinters.forEach { dev ->
                                Surface(
                                    onClick = { onSavePrinter(dev.name, dev.address, paperWidth) },
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(dev.name, style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold))
                                        Text(dev.address, style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                                    }
                                }
                            }
                        }
                        if (printerStatus != null) {
                            Text(printerStatus!!, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.secondary)
                        }
                    }
                }
            }

            // Billing Security & Admin PIN (Protected by Email Admin Rights)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("billing_security_role_card")
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Billing Security & Role", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Active: ${RolePermissions.displayName(activeRole)}",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("active_role_label")
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.VerifiedUser,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        "Admin Password",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                        }
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (activeRole.equals("OWNER", ignoreCase = true)) {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            } else {
                                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (activeRole.equals("OWNER", ignoreCase = true)) {
                                        "Admin password verification is required to switch roles or authorize sensitive changes. Only Pharmacist / Owner Admin has rights to change the admin password."
                                    } else {
                                        "Staff mode active (${RolePermissions.displayName(activeRole)}). Modifying saved records or switching roles requires Admin Password authorization."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (activeRole.equals("OWNER", ignoreCase = true)) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                )
                            }
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            listOf(
                                "OWNER" to "Owner / Admin",
                                "INVENTORY_MANAGER" to "Inventory Manager",
                                "PHARMACIST" to "Pharmacist",
                                "CASHIER" to "Cashier",
                                "ACCOUNTANT" to "Accountant"
                            ).forEach { (role, label) ->
                                FilterChip(
                                    selected = activeRole.equals(role, ignoreCase = true),
                                    onClick = {
                                        if (!activeRole.equals(role, ignoreCase = true)) {
                                            roleFeedback = null
                                            roleFeedbackIsError = false
                                            pendingRoleTarget = role
                                        }
                                    },
                                    label = { Text(label) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("role_chip_$role")
                                )
                            }
                        }
                        if (roleFeedback != null) {
                            Text(
                                text = roleFeedback!!,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (roleFeedbackIsError) MaterialTheme.colorScheme.error else sem.success,
                                modifier = Modifier.testTag("role_feedback_text")
                            )
                        }

                        // Pharmacist / Owner Admin Password Management
                        val canChangePassword = RolePermissions.canChangeAdminPassword(activeRole)
                        if (canChangePassword) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 4.dp),
                                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                            )
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.Key, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                Text(
                                    "Change Admin Password",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            Text(
                                "Enter your current pharmacy admin password to set a new one:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = currentPassword,
                                onValueChange = { currentPassword = it; passwordFeedback = null },
                                label = { Text("Current Admin Password") },
                                singleLine = true,
                                visualTransformation = if (showCurrentPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { showCurrentPassword = !showCurrentPassword }) {
                                        Icon(
                                            imageVector = if (showCurrentPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("admin_current_password_input")
                            )
                            OutlinedTextField(
                                value = newPassword,
                                onValueChange = { newPassword = it; passwordFeedback = null },
                                label = { Text("New Admin Password") },
                                singleLine = true,
                                visualTransformation = if (showNewPassword) VisualTransformation.None else PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                trailingIcon = {
                                    IconButton(onClick = { showNewPassword = !showNewPassword }) {
                                        Icon(
                                            imageVector = if (showNewPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                            contentDescription = null
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().testTag("admin_new_password_input")
                            )
                            Button(
                                onClick = {
                                    if (currentPassword.isBlank()) {
                                        passwordFeedback = "Please enter your current password."
                                        passwordFeedbackIsError = true
                                    } else if (newPassword.trim().length < 4) {
                                        passwordFeedback = "New password must be at least 4 characters."
                                        passwordFeedbackIsError = true
                                    } else {
                                        onUpdateAdminPassword(currentPassword, newPassword)
                                            .onSuccess {
                                                passwordFeedback = "Admin password updated successfully."
                                                passwordFeedbackIsError = false
                                                currentPassword = ""
                                                newPassword = ""
                                            }
                                            .onFailure { err ->
                                                passwordFeedback = err.message ?: "Failed to update admin password."
                                                passwordFeedbackIsError = true
                                            }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_password_update_btn")
                            ) {
                                Text("Update Admin Password")
                            }
                            if (passwordFeedback != null) {
                                Text(
                                    text = passwordFeedback!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (passwordFeedbackIsError) MaterialTheme.colorScheme.error else sem.success,
                                    modifier = Modifier.testTag("password_feedback_text")
                                )
                            }
                        } else {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Only Pharmacist Admin / Owner has rights to change the admin password. Switch role to Pharmacist or Owner to update.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(10.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Language Switcher Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Language, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text(s.language, style = MaterialTheme.typography.titleMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AppLanguage.entries.forEach { lang ->
                                FilterChip(
                                    selected = uiState.language == lang,
                                    onClick = { onLanguageSelect(lang) },
                                    label = { Text(lang.nativeName) },
                                    modifier = Modifier.testTag("lang_chip_${lang.code.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Theme Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Palette, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text(s.appearance, style = MaterialTheme.typography.titleMedium)
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("SYSTEM" to "System Default", "LIGHT" to "Light Mode", "DARK" to "Dark Mode").forEach { (key, label) ->
                                FilterChip(
                                    selected = current.themeMode == key,
                                    onClick = { onThemeSelect(key) },
                                    label = { Text(label) },
                                    modifier = Modifier.testTag("theme_chip_${key.lowercase()}")
                                )
                            }
                        }
                    }
                }
            }

            // Pharmacy Profile & Indian Compliance Details
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Storefront, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                            Spacer(Modifier.width(8.dp))
                            Text(s.pharmacyProfile, style = MaterialTheme.typography.titleMedium)
                        }

                        OutlinedTextField(
                            value = pharmacyName,
                            onValueChange = { pharmacyName = it },
                            label = { Text("Pharmacy Name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("settings_pharmacy_name")
                        )
                        OutlinedTextField(
                            value = address,
                            onValueChange = { address = it },
                            label = { Text("Store Address") },
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = contact,
                            onValueChange = { contact = it },
                            label = { Text("Contact Number") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = gstin,
                            onValueChange = { gstin = it.uppercase() },
                            label = { Text("GSTIN (15 characters)") },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = dl20B,
                                onValueChange = { dl20B = it.uppercase() },
                                label = { Text("Drug Lic. 20B") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = dl21B,
                                onValueChange = { dl21B = it.uppercase() },
                                label = { Text("Drug Lic. 21B") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedTextField(
                                value = invoicePrefix,
                                onValueChange = { invoicePrefix = it.uppercase() },
                                label = { Text("Invoice Prefix") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = nearExpiryDays,
                                onValueChange = { nearExpiryDays = it.filter { c -> c.isDigit() } },
                                label = { Text("Expiry Alert (days)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Button(
                            onClick = {
                                onSaveSettings(
                                    current.copy(
                                        pharmacyName = pharmacyName.trim().ifBlank { current.pharmacyName },
                                        address = address.trim(),
                                        contactNumber = contact.trim(),
                                        gstin = gstin.trim(),
                                        drugLicense20B = dl20B.trim(),
                                        drugLicense21B = dl21B.trim(),
                                        invoicePrefix = invoicePrefix.trim().ifBlank { "MCP-26-" },
                                        nearExpiryAlertDays = nearExpiryDays.toIntOrNull()?.coerceIn(15, 365) ?: 90
                                    )
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("save_settings_button")
                        ) {
                            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Save Store Profile")
                        }
                    }
                }
            }

            // Export CSV & Database Info Card
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        val notifPermLauncher = rememberLauncherForActivityResult(
                            ActivityResultContracts.RequestPermission()
                        ) { }
                        var expAlert by remember(expiryAlertsEnabled) { mutableStateOf(expiryAlertsEnabled) }
                        var lowAlert by remember(lowStockAlertsEnabled) { mutableStateOf(lowStockAlertsEnabled) }
                        var payAlert by remember(paymentAlertsEnabled) { mutableStateOf(paymentAlertsEnabled) }

                        Text("Offline Alerts (WorkManager)", style = MaterialTheme.typography.titleSmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = expAlert,
                                onClick = {
                                    expAlert = !expAlert
                                    if (expAlert && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    onSaveAlertSettings(expAlert, lowAlert, payAlert)
                                },
                                label = { Text("Expiry Alerts") }
                            )
                            FilterChip(
                                selected = lowAlert,
                                onClick = {
                                    lowAlert = !lowAlert
                                    if (lowAlert && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    onSaveAlertSettings(expAlert, lowAlert, payAlert)
                                },
                                label = { Text("Low Stock") }
                            )
                            FilterChip(
                                selected = payAlert,
                                onClick = {
                                    payAlert = !payAlert
                                    if (payAlert && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                    onSaveAlertSettings(expAlert, lowAlert, payAlert)
                                },
                                label = { Text("Supplier Dues") }
                            )
                        }

                        Text("Export Inventory & Batch", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Export your inventory and batch records anytime as a CSV file.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onExportCsv,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("settings_export_csv_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("Export Inventory & Batches (CSV)")
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = sem.infoContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Privacy & Compliance Notice: Prescriptions are AES-256 encrypted in app-private storage (never saved to public Gallery). No automated medical approval or auto-sent messages. Verify GST & Schedule H/H1/X compliance with current rules.",
                                style = MaterialTheme.typography.labelSmall,
                                color = sem.onInfoContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(84.dp)) }
        }
    }

    pendingRoleTarget?.let { targetRole ->
        AdminPasswordVerificationDialog(
            targetRole = targetRole,
            currentRole = activeRole,
            onDismiss = { pendingRoleTarget = null },
            onVerify = { password ->
                onRoleChangeWithPassword(targetRole, password)
                    .onSuccess { appliedRole ->
                        roleFeedback = "Role changed to ${RolePermissions.displayName(appliedRole)} (authorized by Admin Password)."
                        roleFeedbackIsError = false
                        pendingRoleTarget = null
                    }
            }
        )
    }
}

@Composable
private fun AdminPasswordVerificationDialog(
    targetRole: String,
    currentRole: String,
    onDismiss: () -> Unit,
    onVerify: (password: String) -> Result<*>
) {
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text("Verify Admin Password", modifier = Modifier.testTag("admin_password_verify_dialog_title"))
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Switching role from ${RolePermissions.displayName(currentRole)} to ${RolePermissions.displayName(targetRole)} requires Admin Password authorization.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorText = null
                    },
                    label = { Text("Admin Password") },
                    singleLine = true,
                    visualTransformation = if (showPassword) androidx.compose.ui.text.input.VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    trailingIcon = {
                        IconButton(onClick = { showPassword = !showPassword }) {
                            Icon(
                                imageVector = if (showPassword) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                contentDescription = null
                            )
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_verify_password_input")
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("admin_verify_password_error")
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (password.isBlank()) {
                        errorText = "Please enter Admin Password"
                        return@Button
                    }
                    val result = onVerify(password)
                    result.onFailure {
                        errorText = it.message ?: "Incorrect Admin Password"
                    }
                },
                modifier = Modifier
                    .height(48.dp)
                    .testTag("admin_verify_password_confirm_btn")
            ) {
                Text("Verify & Switch")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.height(48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}

