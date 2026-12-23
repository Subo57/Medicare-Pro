package com.example.license.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.license.data.LicenseDateParser
import com.example.license.data.LicenseEntitlement
import com.example.license.data.LicenseRepository

/**
 * Entitlement gate wrapper placed around main app content.
 * Unlocks immediately from valid cached Keystore credentials while re-verifying in the background.
 */
@Composable
fun LicenseGate(
    viewModel: LicenseViewModel,
    onOpenAdminPanel: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    when (val entitlement = uiState.entitlement) {
        is LicenseEntitlement.Checking -> {
            // Cached check finishes synchronously in ViewModel init; keep fallback clean and lightweight.
            Surface(
                modifier = Modifier.fillMaxSize(),
                color = MaterialTheme.colorScheme.background
            ) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }
        is LicenseEntitlement.Unlocked -> {
            content()
        }
        is LicenseEntitlement.Locked -> {
            LicenseActivationScreen(
                entitlement = entitlement,
                serverBaseUrl = uiState.serverBaseUrl,
                isActivating = uiState.isActivating,
                isRefreshing = uiState.isRefreshing,
                actionError = uiState.actionError,
                actionSuccess = uiState.actionSuccess,
                onActivate = { key, serverUrl -> viewModel.activateLicense(key, serverUrl) },
                onRefresh = { key, serverUrl -> viewModel.refreshStatus(key, serverUrl) },
                onSaveServerUrl = { url -> viewModel.saveServerBaseUrl(url) },
                onClearFeedback = { viewModel.clearFeedback() },
                onOpenAdminPanel = onOpenAdminPanel
            )
        }
    }
}

@Composable
fun LicenseActivationScreen(
    entitlement: LicenseEntitlement.Locked,
    serverBaseUrl: String,
    isActivating: Boolean,
    isRefreshing: Boolean,
    actionError: String?,
    actionSuccess: String?,
    onActivate: (licenseKey: String, serverUrl: String?) -> Unit,
    onRefresh: (licenseKey: String?, serverUrl: String?) -> Unit,
    onSaveServerUrl: (String) -> Boolean,
    onClearFeedback: () -> Unit,
    onOpenAdminPanel: (() -> Unit)? = null
) {
    val focusManager = LocalFocusManager.current
    var licenseKeyInput by remember(entitlement.storedLicenseKey) {
        mutableStateOf(LicenseRepository.formatLicenseKey(entitlement.storedLicenseKey))
    }
    var serverUrlInput by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl) }
    var showServerConfig by remember(serverBaseUrl) { mutableStateOf(serverBaseUrl.isBlank()) }

    val displayedError = actionError ?: entitlement.message.takeIf {
        entitlement.reasonCode != LicenseRepository.REASON_UNLICENSED
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 28.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 500.dp)
                    .testTag("license_activation_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 3.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Icon(
                            imageVector = Icons.Default.VerifiedUser,
                            contentDescription = "License Verification",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(14.dp)
                                .size(34.dp)
                        )
                    }

                    Text(
                        text = "Activate MediCare Pro",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.Center
                    )

                    Text(
                        text = "Enter your license key to unlock this device via your self-hosted verification server.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )

                    if (!displayedError.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("license_error_banner"),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ErrorOutline,
                                    contentDescription = "License Error",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = displayedError,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                            }
                        }
                    }

                    if (!actionSuccess.isNullOrBlank()) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("license_success_banner"),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Success",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = actionSuccess,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }

                    OutlinedTextField(
                        value = licenseKeyInput,
                        onValueChange = { raw ->
                            licenseKeyInput = LicenseRepository.formatLicenseKey(raw)
                            onClearFeedback()
                        },
                        label = { Text("License Key") },
                        placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Key,
                                contentDescription = null
                            )
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            keyboardType = KeyboardType.Ascii,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                onActivate(licenseKeyInput, serverUrlInput.takeIf { it.isNotBlank() })
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("license_key_input")
                    )

                    TextButton(
                        onClick = { showServerConfig = !showServerConfig },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("toggle_server_config_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.size(6.dp))
                        Text(
                            text = if (serverBaseUrl.isBlank()) "Configure Verification Server (HTTPS)" else "Verification Server Settings",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(modifier = Modifier.size(4.dp))
                        Icon(
                            imageVector = if (showServerConfig) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    AnimatedVisibility(visible = showServerConfig) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedTextField(
                                value = serverUrlInput,
                                onValueChange = {
                                    serverUrlInput = it
                                    onClearFeedback()
                                },
                                label = { Text("Server Base URL (HTTPS)") },
                                placeholder = { Text("https://license.yourdomain.com") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Uri,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("license_server_url_input")
                            )
                            Text(
                                text = "App calls POST /v1/licenses/verify over HTTPS only.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = {
                                    focusManager.clearFocus()
                                    onSaveServerUrl(serverUrlInput)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("save_license_server_btn")
                            ) {
                                Text("Save Server URL")
                            }
                        }
                    }

                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            onActivate(licenseKeyInput, serverUrlInput.takeIf { it.isNotBlank() })
                        },
                        enabled = !isActivating && !isRefreshing && licenseKeyInput.trim().length >= 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("activate_license_button")
                    ) {
                        if (isActivating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.size(10.dp))
                            Text("Activating License...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Activate License", fontWeight = FontWeight.Bold)
                        }
                    }

                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            onRefresh(
                                licenseKeyInput.takeIf { it.isNotBlank() },
                                serverUrlInput.takeIf { it.isNotBlank() }
                            )
                        },
                        enabled = !isActivating && !isRefreshing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("check_license_status_button")
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Checking Status...")
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Check Status / Refresh")
                        }
                    }

                    if (onOpenAdminPanel != null) {
                        HorizontalDivider(modifier = Modifier.padding(top = 4.dp))
                        TextButton(
                            onClick = onOpenAdminPanel,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("license_open_admin_panel_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Owner Admin Panel")
                        }
                    }
                }
            }
        }
    }
}

/**
 * Settings/Account card showing the active self-hosted license plan, expiry, and deactivation option.
 */
@Composable
fun LicenseEntitlementSettingsCard(
    viewModel: LicenseViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showDeactivateDialog by remember { mutableStateOf(false) }

    val entitlement = uiState.entitlement
    val planLabel = when (entitlement) {
        is LicenseEntitlement.Unlocked ->
            if (entitlement.plan == LicenseRepository.PLAN_LIFETIME) "Lifetime" else "Recurring"
        else -> "Not Activated"
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .testTag("license_entitlement_settings_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (entitlement is LicenseEntitlement.Unlocked && !entitlement.isOfflineGrace) {
                        Icons.Default.CloudDone
                    } else {
                        Icons.Default.CloudOff
                    },
                    contentDescription = "License Status",
                    tint = MaterialTheme.colorScheme.primary
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Self-Hosted License",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Plan: $planLabel",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            if (entitlement is LicenseEntitlement.Unlocked) {
                Text(
                    text = "Key: ${LicenseRepository.maskLicenseKey(entitlement.licenseKey)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (entitlement.plan == LicenseRepository.PLAN_RECURRING) {
                    Text(
                        text = "Expires: ${LicenseDateParser.formatReadableDate(entitlement.expiresAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "Lifetime access enabled (works offline)",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "Last verified: ${LicenseDateParser.formatTimestamp(entitlement.lastVerifiedAtMillis)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                entitlement.backgroundWarning?.let { warning ->
                    Text(
                        text = warning,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            uiState.actionError?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            uiState.actionSuccess?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { viewModel.refreshStatus() },
                    enabled = !uiState.isRefreshing,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_license_refresh_btn")
                ) {
                    if (uiState.isRefreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("Refresh")
                    }
                }
                Button(
                    onClick = { showDeactivateDialog = true },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("settings_license_deactivate_btn")
                ) {
                    Text("Deactivate / Change Key", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                }
            }
        }
    }

    if (showDeactivateDialog) {
        AlertDialog(
            onDismissRequest = { showDeactivateDialog = false },
            title = { Text("Deactivate License?") },
            text = {
                Text("This will clear your cached license credentials on this device. You can activate another key right away.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeactivateDialog = false
                        viewModel.deactivateLicense()
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    ),
                    modifier = Modifier.testTag("confirm_deactivate_license_btn")
                ) {
                    Text("Deactivate")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeactivateDialog = false },
                    modifier = Modifier.testTag("cancel_deactivate_license_btn")
                ) {
                    Text("Cancel")
                }
            }
        )
    }
}
