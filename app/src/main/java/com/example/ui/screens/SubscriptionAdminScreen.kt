package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.local.BillingConfigEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.domain.PharmacyFormatters
import com.example.domain.SubscriptionEngine
import com.example.ui.theme.JetBrainsMono
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.utils.AdminOrderNotificationHelper
import com.example.utils.BuyerOrderNotificationHelper
import com.example.utils.WhatsAppHelper
import com.example.viewmodel.SubscriptionViewModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SubscriptionAdminScreen(
    viewModel: SubscriptionViewModel,
    adminEmail: String = "",
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val config by viewModel.config.collectAsStateWithLifecycle()
    val plans by viewModel.allPlans.collectAsStateWithLifecycle()
    val orders by viewModel.orders.collectAsStateWithLifecycle()
    val codes by viewModel.activationCodes.collectAsStateWithLifecycle()
    val auditLogs by viewModel.auditLogs.collectAsStateWithLifecycle()
    val appState by viewModel.appState.collectAsStateWithLifecycle()
    val lastIssuedCode by viewModel.lastIssuedCode.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val deviceTelemetry by viewModel.deviceTelemetryList.collectAsStateWithLifecycle()
    val customerLogins by viewModel.customerLoginsList.collectAsStateWithLifecycle()
    val recoveryVault by viewModel.recoveryVaultList.collectAsStateWithLifecycle()
    val expiryNotifications by viewModel.expiryNotificationsList.collectAsStateWithLifecycle()
    val userActivities by viewModel.userActivityList.collectAsStateWithLifecycle()
    val pendingConfirmationOrders by viewModel.pendingConfirmationOrders.collectAsStateWithLifecycle()
    val adminSyncError by viewModel.adminSyncError.collectAsStateWithLifecycle()
    val adminLastSyncAtMillis by viewModel.adminLastSyncAtMillis.collectAsStateWithLifecycle()
    val adminListenerActive by viewModel.adminListenerActive.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val latestAppUpdate by viewModel.latestAppUpdate.collectAsStateWithLifecycle()
    val uploadedAppUpdates by viewModel.uploadedAppUpdates.collectAsStateWithLifecycle()
    val isApkUploading by viewModel.isApkUploading.collectAsStateWithLifecycle()
    val apkUploadProgress by viewModel.apkUploadProgress.collectAsStateWithLifecycle()
    val apkUploadStatusText by viewModel.apkUploadStatusText.collectAsStateWithLifecycle()
    val apkUploadError by viewModel.apkUploadError.collectAsStateWithLifecycle()

    var adminNotifsAllowed by remember {
        mutableStateOf(AdminOrderNotificationHelper.canPostAdminNotifications(context))
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                adminNotifsAllowed = AdminOrderNotificationHelper.canPostAdminNotifications(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0=Config, 1=Plans, 2=Orders & Codes, 3=Audit, 4=Devices, 5=Recovery, 6=Activity(2d), 7=Update APK
    var recoverySearch by remember { mutableStateOf("") }
    var activityFilter by remember { mutableStateOf("ALL") }
    var revealedRecordIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingRemoveAccount by remember { mutableStateOf<Map<String, Any>?>(null) }
    var pendingRemoveVaultEntry by remember { mutableStateOf<Map<String, Any>?>(null) }
    var pendingRemoveDevice by remember { mutableStateOf<Map<String, Any>?>(null) }
    var pendingRemoveOrderRef by remember { mutableStateOf<String?>(null) }
    var editingPlan by remember { mutableStateOf<SubscriptionPlanEntity?>(null) }
    var showPlanEditor by remember { mutableStateOf(false) }
    var selectedApkUri by remember { mutableStateOf<Uri?>(null) }
    var selectedApkName by remember { mutableStateOf("") }
    var selectedApkSizeBytes by remember { mutableStateOf(0L) }
    var updateVersionLabel by remember { mutableStateOf("") }
    var updateReleaseNotes by remember { mutableStateOf("") }
    var directApkUrl by remember { mutableStateOf("") }
    var showRemoveUpdateConfirm by remember { mutableStateOf(false) }
    var pendingRemoveApkRelease by remember { mutableStateOf<com.example.data.repository.AppUpdateInfo?>(null) }

    LaunchedEffect(selectedTab) {
        if (selectedTab == 7) {
            viewModel.refreshUploadedAppUpdates()
        }
    }

    val apkPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val (name, size) = viewModel.queryApkMeta(uri)
            selectedApkUri = uri
            selectedApkName = name
            selectedApkSizeBytes = size
            if (updateVersionLabel.isBlank()) {
                updateVersionLabel = name.removeSuffix(".apk").removeSuffix(".APK")
            }
        }
    }

    val cfg = config ?: BillingConfigEntity()
    var upiId by remember { mutableStateOf(cfg.upiId) }
    var payeeName by remember { mutableStateOf(cfg.payeeName) }
    var contactPhone by remember { mutableStateOf(cfg.contactPhone) }
    var minRupees by remember { mutableStateOf((cfg.minAmountPaise / 100L).toString()) }
    var reminderDays by remember { mutableStateOf(cfg.reminderDaysBefore.toString()) }
    var lifetimeEnabled by remember { mutableStateOf(cfg.lifetimeEnabled) }
    var recurringEnabled by remember { mutableStateOf(cfg.recurringEnabled) }
    var autoRenewReminders by remember { mutableStateOf(cfg.autoRenewRemindersEnabled) }
    var promoEnabled by remember { mutableStateOf(cfg.promoEnabled) }
    var appLockEnabled by remember { mutableStateOf(cfg.appLockEnabled) }

    LaunchedEffect(config?.configVersion, config?.updatedAt) {
        config?.let { c ->
            upiId = c.upiId
            payeeName = c.payeeName
            contactPhone = c.contactPhone
            minRupees = (c.minAmountPaise / 100L).toString()
            reminderDays = c.reminderDaysBefore.toString()
            lifetimeEnabled = c.lifetimeEnabled
            recurringEnabled = c.recurringEnabled
            autoRenewReminders = c.autoRenewRemindersEnabled
            promoEnabled = c.promoEnabled
            appLockEnabled = c.appLockEnabled
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().safeDrawingPadding(),
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("admin_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                title = {
                    Column {
                        Text("Owner Admin Panel", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                        if (adminEmail.isNotBlank()) {
                            Text(
                                text = adminEmail,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            viewModel.syncCatalogFromCloud()
                            viewModel.refreshOrdersFromCloud()
                            viewModel.refreshCustomerLogins()
                        },
                        modifier = Modifier.testTag("admin_sync_cloud_btn")
                    ) {
                        Icon(Icons.Rounded.CloudSync, contentDescription = "Sync Billing Catalog from Cloud")
                    }
                    IconButton(
                        onClick = onSignOut,
                        modifier = Modifier.testTag("admin_sign_out_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = "Sign Out of Admin Panel")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (!errorMessage.isNullOrBlank() || !statusMessage.isNullOrBlank()) {
                val isErr = !errorMessage.isNullOrBlank()
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isErr) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth().widthIn(max = 840.dp).padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = errorMessage ?: statusMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (isErr) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Live Order Alerts Status Strip (shows exact sync errors or confirms active real-time connection)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (!adminSyncError.isNullOrBlank()) {
                    MaterialTheme.colorScheme.errorContainer
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 840.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("admin_live_sync_status_strip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.NotificationsActive,
                        contentDescription = null,
                        tint = if (!adminSyncError.isNullOrBlank()) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp)
                    )
                    val syncStatusText = when {
                        !adminSyncError.isNullOrBlank() -> "Order sync issue: $adminSyncError"
                        adminLastSyncAtMillis > 0L -> {
                            val timeStr = PharmacyFormatters.formatDateTime(adminLastSyncAtMillis).substringAfter(" ")
                            val mode = if (adminListenerActive) "Live Order Alerts Active" else "Polling Order Alerts"
                            "$mode • Checked $timeStr"
                        }
                        else -> "Connecting to live buyer order alerts..."
                    }
                    Text(
                        text = syncStatusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (!adminSyncError.isNullOrBlank()) {
                            MaterialTheme.colorScheme.onErrorContainer
                        } else {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        },
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { viewModel.refreshOrdersFromCloud() },
                        modifier = Modifier.height(48.dp).testTag("admin_order_sync_retry_btn")
                    ) {
                        Text(if (!adminSyncError.isNullOrBlank()) "Retry" else "Check Now")
                    }
                }
            }

            if (!adminNotifsAllowed) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag("admin_notifications_disabled_warning")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Device push notifications are muted or denied. Enable them to receive instant order alerts.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { BuyerOrderNotificationHelper.openAppNotificationSettings(context) },
                            modifier = Modifier.height(48.dp).testTag("admin_enable_notifications_btn")
                        ) {
                            Text("Enable")
                        }
                    }
                }
            }

            // Live Admin Push Alert Banner across all tabs when buyers request order confirmation
            if (pendingConfirmationOrders.isNotEmpty()) {
                val firstPending = pendingConfirmationOrders.first()
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.tertiary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 840.dp)
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("admin_pending_order_push_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = when (firstPending.status) {
                                    "CONFIRMED_FOR_PAYMENT" -> "Issue 18-Digit Code Approval (${pendingConfirmationOrders.size})"
                                    "AWAITING_VERIFICATION" -> "Payment Proof Submitted (${pendingConfirmationOrders.size})"
                                    else -> "New Order Confirmation Request (${pendingConfirmationOrders.size})"
                                },
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Text(
                            text = "${firstPending.orderRef} • ${firstPending.planName} (${SubscriptionEngine.formatPaiseAsInr(firstPending.exactAmountPaise)})",
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = buildString {
                                append("Buyer: ${firstPending.customerName.ifBlank { "Customer" }}")
                                if (firstPending.customerPhone.isNotBlank()) append(" (${firstPending.customerPhone})")
                                if (firstPending.utrReference.isNotBlank()) append("\nUTR / Ref: ${firstPending.utrReference}")
                                if (firstPending.customerEmail.isNotBlank()) append("\nEmail: ${firstPending.customerEmail}")
                                if (firstPending.customerAddress.isNotBlank()) append("\nAddress: ${firstPending.customerAddress}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (firstPending.status in listOf("CONFIRMED_FOR_PAYMENT", "AWAITING_VERIFICATION")) {
                                Button(
                                    onClick = {
                                        AdminOrderNotificationHelper.cancelOrderNotification(context, firstPending.orderRef)
                                        viewModel.approveOrderAndIssueCode(firstPending.id)
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("banner_issue_code_btn")
                                ) {
                                    Text("Issue 18-Digit Code", fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = {
                                        AdminOrderNotificationHelper.cancelOrderNotification(context, firstPending.orderRef)
                                        viewModel.confirmOrder(firstPending.orderRef)
                                    },
                                    enabled = !isBusy,
                                    modifier = Modifier.weight(1f).height(48.dp).testTag("banner_approve_order_btn")
                                ) {
                                    Text("Approve", fontWeight = FontWeight.Bold)
                                }
                            }
                            OutlinedButton(
                                onClick = {
                                    AdminOrderNotificationHelper.cancelOrderNotification(context, firstPending.orderRef)
                                    viewModel.denyOrder(firstPending.orderRef)
                                },
                                enabled = !isBusy,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("banner_deny_order_btn")
                            ) {
                                Text("Deny", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            ScrollableTabRow(
                selectedTabIndex = selectedTab,
                edgePadding = 12.dp,
                modifier = Modifier.fillMaxWidth().widthIn(max = 840.dp)
            ) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("UPI & Rules") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Plans (${plans.size})") })
                Tab(
                    selected = selectedTab == 2,
                    onClick = {
                        selectedTab = 2
                        viewModel.refreshOrdersFromCloud()
                    },
                    text = {
                        Text(
                            if (pendingConfirmationOrders.isNotEmpty()) {
                                "Orders (${pendingConfirmationOrders.size} new)"
                            } else {
                                "Orders (${orders.size})"
                            }
                        )
                    }
                )
                Tab(selected = selectedTab == 3, onClick = { selectedTab = 3 }, text = { Text("Audit") })
                Tab(
                    selected = selectedTab == 4,
                    onClick = {
                        selectedTab = 4
                        viewModel.refreshDeviceTelemetry()
                        viewModel.refreshCustomerLogins()
                        viewModel.refreshExpiryNotifications()
                    },
                    text = { Text("Devices (${deviceTelemetry.size})") }
                )
                Tab(
                    selected = selectedTab == 5,
                    onClick = {
                        selectedTab = 5
                        viewModel.refreshRecoveryVault()
                    },
                    text = { Text("Recovery (${recoveryVault.size})") }
                )
                Tab(
                    selected = selectedTab == 6,
                    onClick = {
                        selectedTab = 6
                        viewModel.refreshUserActivityLogs()
                    },
                    text = { Text("Activity 2d (${userActivities.size})") }
                )
                Tab(
                    selected = selectedTab == 7,
                    onClick = {
                        selectedTab = 7
                        viewModel.refreshLatestAppUpdate()
                    },
                    text = { Text("Update APK") },
                    modifier = Modifier.testTag("admin_tab_update_apk")
                )
            }

            when (selectedTab) {
                // TAB 0: Merchant UPI & Global Billing Rules
                0 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "state_summary", contentType = "summary") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = if (appState?.isUnlocked == true) "Device Status: UNLOCKED (${appState?.activePlanName})" else "Device Status: LOCKED (Awaiting 18-Digit Code)",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (appState?.isUnlocked == true) {
                                        if (appState?.isLifetime == true) {
                                            Text(
                                                "Lifetime Access (No Expiry) • Renewals: ${appState?.renewalCount ?: 0}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        } else {
                                            AdminLiveStatusText(
                                                appState = appState,
                                                nowTickFlow = viewModel.nowTickMillis
                                            )
                                        }
                                    }
                                    Text("Config v${cfg.configVersion} • Changes take effect immediately for new orders without a new APK.", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        item(key = "self_host_config", contentType = "form") {
                            var hostInitial by remember { mutableStateOf(viewModel.getSelfHostConfig()) }
                            var hostUrl by remember { mutableStateOf(hostInitial.hostUrl) }
                            var hostAdminKey by remember { mutableStateOf(hostInitial.adminKey) }
                            var preferSelfHost by remember { mutableStateOf(hostInitial.preferSelfHost) }
                            var showHostKey by remember { mutableStateOf(false) }
                            var testingHost by remember { mutableStateOf(false) }
                            var hostFeedback by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
                            val inQuotaCooldown = remember(selectedTab, testingHost) { viewModel.isInFirestoreQuotaCooldown() }
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.CloudSync,
                                            contentDescription = "Self-Hosted Cloud Server",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                "Free Self-Hosted Cloud Server",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                when {
                                                    hostInitial.isConfigured && preferSelfHost -> "Active: Using your own self-hosted server"
                                                    hostInitial.isConfigured -> "Standby: Self-hosted server ready"
                                                    inQuotaCooldown -> "Rate limit active — connect a free host below"
                                                    else -> "Optional backup host (Google Sheets / Node.js) with zero quota"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (inQuotaCooldown && !hostInitial.isConfigured) {
                                                    MaterialTheme.colorScheme.error
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                        }
                                    }
                                    OutlinedTextField(
                                        value = hostUrl,
                                        onValueChange = { hostUrl = it },
                                        label = { Text("Self-Hosted Web App URL (https://...)") },
                                        placeholder = { Text("https://script.google.com/macros/s/.../exec") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("self_host_url_input")
                                    )
                                    OutlinedTextField(
                                        value = hostAdminKey,
                                        onValueChange = { hostAdminKey = it },
                                        label = { Text("Admin Secret Key (min 8 chars)") },
                                        singleLine = true,
                                        visualTransformation = if (showHostKey) {
                                            androidx.compose.ui.text.input.VisualTransformation.None
                                        } else {
                                            androidx.compose.ui.text.input.PasswordVisualTransformation()
                                        },
                                        trailingIcon = {
                                            IconButton(onClick = { showHostKey = !showHostKey }) {
                                                Icon(
                                                    imageVector = if (showHostKey) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                    contentDescription = if (showHostKey) "Hide key" else "Show key"
                                                )
                                            }
                                        },
                                        modifier = Modifier.fillMaxWidth().testTag("self_host_admin_key_input")
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            "Prefer Self-Hosted Server first",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Switch(
                                            checked = preferSelfHost,
                                            onCheckedChange = { preferSelfHost = it },
                                            modifier = Modifier.testTag("self_host_prefer_switch")
                                        )
                                    }
                                    hostFeedback?.let { (ok, msg) ->
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (ok) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Text(
                                                text = msg,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = if (ok) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(10.dp)
                                            )
                                        }
                                    }
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {
                                                testingHost = true
                                                hostFeedback = null
                                                viewModel.saveAndTestSelfHost(hostUrl, hostAdminKey, preferSelfHost) { res ->
                                                    testingHost = false
                                                    hostInitial = viewModel.getSelfHostConfig()
                                                    hostFeedback = res.fold(
                                                        onSuccess = { true to it },
                                                        onFailure = { false to (it.message ?: "Could not reach host.") }
                                                    )
                                                }
                                            },
                                            enabled = !testingHost,
                                            modifier = Modifier.testTag("self_host_test_button")
                                        ) {
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text(if (testingHost) "Testing..." else "Save & Test")
                                        }
                                        OutlinedButton(
                                            onClick = {
                                                val script = viewModel.loadBundledAppsScript()
                                                if (script.isNotBlank()) {
                                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                                    cm.setPrimaryClip(ClipData.newPlainText("MediCare Pro Host Script", script))
                                                    Toast.makeText(
                                                        context,
                                                        "Copied Code.gs! Paste it into script.google.com and Deploy as Web App.",
                                                        Toast.LENGTH_LONG
                                                    ).show()
                                                } else {
                                                    Toast.makeText(context, "Script asset unavailable.", Toast.LENGTH_SHORT).show()
                                                }
                                            },
                                            modifier = Modifier.testTag("self_host_copy_script_button")
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy Apps Script")
                                        }
                                    }
                                    Text(
                                        "Quota saver is active: activity logs are throttled locally and cloud reads are capped to the latest 100 entries.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        item(key = "upi_fields", contentType = "form") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("Merchant UPI Details", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                    OutlinedTextField(
                                        value = payeeName,
                                        onValueChange = { payeeName = it },
                                        label = { Text("Business / Payee Name") },
                                        supportingText = {
                                            Text("Match the exact bank-verified name on your UPI ID to reduce UPI risk warnings.")
                                        },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("admin_payee_name_input")
                                    )
                                    OutlinedTextField(
                                        value = upiId,
                                        onValueChange = { upiId = it },
                                        label = { Text("UPI ID (VPA)") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("admin_upi_id_input")
                                    )
                                    OutlinedTextField(
                                        value = contactPhone,
                                        onValueChange = { contactPhone = it },
                                        label = { Text("Merchant Contact Phone") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedTextField(
                                            value = minRupees,
                                            onValueChange = { minRupees = it.filter(Char::isDigit) },
                                            label = { Text("Min UPI (₹)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f)
                                        )
                                        OutlinedTextField(
                                            value = reminderDays,
                                            onValueChange = { reminderDays = it.filter(Char::isDigit) },
                                            label = { Text("Remind Before (d)") },
                                            supportingText = { Text("Default: 3d (paid only)") },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier.weight(1f).testTag("admin_reminder_days_input")
                                        )
                                    }
                                }
                            }
                        }

                        item(key = "feature_toggles", contentType = "form") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("Billing Options & Controls", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                                    AdminToggleRow(
                                        label = "Enable App Lock Before Payment",
                                        checked = appLockEnabled,
                                        testTag = "admin_toggle_app_lock"
                                    ) { appLockEnabled = it }
                                    AdminToggleRow(
                                        label = "Enable Lifetime Access Plan",
                                        checked = lifetimeEnabled,
                                        testTag = "admin_toggle_lifetime"
                                    ) { lifetimeEnabled = it }
                                    AdminToggleRow(
                                        label = "Enable Recurring Subscriptions",
                                        checked = recurringEnabled,
                                        testTag = "admin_toggle_recurring"
                                    ) { recurringEnabled = it }
                                    AdminToggleRow(
                                        label = "Auto-Renew Reminder Notifications (< 3d, paid only)",
                                        checked = autoRenewReminders,
                                        testTag = "admin_toggle_reminders"
                                    ) { autoRenewReminders = it }
                                    AdminToggleRow(
                                        label = "Enable Promotional Pricing Globally",
                                        checked = promoEnabled,
                                        subtitle = "Applies plan discounts or 10% off paid plans when enabled",
                                        testTag = "admin_toggle_promo"
                                    ) { promoEnabled = it }
                                    AdminToggleRow(
                                        label = "Enable Free Trial (Permanently Enabled)",
                                        checked = true,
                                        enabled = false,
                                        testTag = "admin_toggle_trial_locked",
                                        onCheckedChange = {}
                                    )
                                    OutlinedTextField(
                                        value = "1",
                                        onValueChange = {},
                                        enabled = false,
                                        readOnly = true,
                                        label = { Text("Free Trial Duration (Days)") },
                                        supportingText = { Text("Permanently locked to 1 day per Google account") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth().testTag("admin_trial_days_locked_input")
                                    )
                                    Button(
                                        onClick = {
                                            val minPaise = (minRupees.toLongOrNull() ?: 1L) * 100L
                                            val remDays = (reminderDays.toIntOrNull() ?: 3).coerceIn(1, 60)
                                            viewModel.saveBillingConfig(
                                                cfg.copy(
                                                    upiId = upiId,
                                                    payeeName = payeeName,
                                                    contactPhone = contactPhone,
                                                    minAmountPaise = minPaise,
                                                    reminderDaysBefore = remDays,
                                                    freeTrialDays = 1,
                                                    lifetimeEnabled = lifetimeEnabled,
                                                    recurringEnabled = recurringEnabled,
                                                    autoRenewRemindersEnabled = autoRenewReminders,
                                                    promoEnabled = promoEnabled,
                                                    freeTrialEnabled = true,
                                                    appLockEnabled = appLockEnabled
                                                )
                                            )
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_save_config_btn")
                                    ) {
                                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Save Billing Configuration")
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 1: Dynamic Plans CRUD
                1 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "add_plan_bar", contentType = "action") {
                            Button(
                                onClick = {
                                    editingPlan = SubscriptionPlanEntity(
                                        planCode = "CUSTOM_${(100..999).random()}",
                                        name = "",
                                        durationDays = 30,
                                        basePricePaise = 0L,
                                        isEnabled = true,
                                        sortOrder = plans.size + 1
                                    )
                                    showPlanEditor = true
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("admin_add_plan_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Add Custom Subscription Plan")
                            }
                        }

                        items(items = plans, key = { "admin_plan_${it.id}" }, contentType = { "plan_row" }) { plan ->
                            val eff = SubscriptionEngine.calculateEffectivePrice(plan, cfg.promoEnabled, cfg.minAmountPaise)
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(plan.name, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                            Text(
                                                "${plan.planCode} • ${if (plan.isLifetime) "Lifetime" else "${plan.durationDays} days"} • ${if (plan.isEnabled) "ENABLED" else "DISABLED"}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (plan.isEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                            )
                                        }
                                        Text(
                                            SubscriptionEngine.formatPaiseAsInr(eff.exactPayablePaise),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono)
                                        )
                                    }
                                    if (eff.isPromoApplied) {
                                        Text(
                                            "Base ${SubscriptionEngine.formatPaiseAsInr(eff.originalPaise)} → Promo Discount ${SubscriptionEngine.formatPaiseAsInr(eff.discountPaise)}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.secondary
                                        )
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                editingPlan = plan
                                                showPlanEditor = true
                                            },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Edit")
                                        }
                                        OutlinedButton(
                                            onClick = { viewModel.savePlan(plan.copy(isEnabled = !plan.isEnabled)) },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Text(if (plan.isEnabled) "Disable" else "Enable")
                                        }
                                        TextButton(
                                            onClick = { viewModel.deletePlan(plan) },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(4.dp))
                                            Text("Delete", color = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 2: Immutable Orders & 18-Digit Unlock Codes
                2 -> {
                    val telemetryByDevice = remember(deviceTelemetry) {
                        deviceTelemetry.associateBy { it["deviceId"]?.toString().orEmpty() }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "orders_hdr", contentType = "hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    "Orders (Immutable Snapshotted Amounts)",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    modifier = Modifier.weight(1f)
                                )
                                OutlinedButton(
                                    onClick = { viewModel.refreshOrdersFromCloud() },
                                    modifier = Modifier.height(48.dp).testTag("admin_refresh_orders_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Sync")
                                }
                            }
                        }
                        if (orders.isEmpty()) {
                            item(key = "orders_empty", contentType = "empty") {
                                Text("No subscription orders yet.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        items(items = orders, key = { "order_${it.id}" }, contentType = { "order_row" }) { order ->
                            val devTelemetry = telemetryByDevice[order.customerDeviceId]
                            val orderLocation = devTelemetry?.get("locationLabel")?.toString().orEmpty()
                            val orderLocationSrc = devTelemetry?.get("locationSource")?.toString().orEmpty()
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text("${order.orderRef} • ${order.planName}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                            Text(
                                                "${order.customerName.ifBlank { "Customer" }} ${if (order.customerPhone.isNotBlank()) "(${order.customerPhone})" else ""} • ${order.status}",
                                                style = MaterialTheme.typography.labelSmall
                                            )
                                            Text(
                                                text = if (order.customerEmail.isNotBlank()) {
                                                    "Email: ${order.customerEmail}"
                                                } else {
                                                    "Email: Not connected via Cloud Sign-In (cannot confirm)"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (order.customerEmail.isNotBlank()) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                }
                                            )
                                            if (order.customerAddress.isNotBlank()) {
                                                Text(
                                                    "Address: ${order.customerAddress}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (orderLocation.isNotBlank()) {
                                                Text(
                                                    "Device Location: $orderLocation${if (orderLocationSrc.isNotBlank()) " ($orderLocationSrc)" else ""}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            if (order.utrReference.isNotBlank()) {
                                                Text("UTR: ${order.utrReference}", style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono))
                                            }
                                            if (order.notes.isNotBlank()) {
                                                Text(
                                                    text = order.notes,
                                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            if (order.createdAt > 0L) {
                                                Text(
                                                    text = "Saved: ${PharmacyFormatters.formatDateTime(order.createdAt)}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                        }
                                        Text(
                                            SubscriptionEngine.formatPaiseAsInr(order.exactAmountPaise),
                                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold, fontFamily = JetBrainsMono)
                                        )
                                    }
                                    if (order.status == "PENDING_PAYMENT") {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Button(
                                                onClick = {
                                                    AdminOrderNotificationHelper.cancelOrderNotification(context, order.orderRef)
                                                    viewModel.confirmOrder(order.orderRef)
                                                },
                                                enabled = order.customerEmail.isNotBlank(),
                                                modifier = Modifier.height(48.dp).testTag("confirm_order_${order.orderRef}")
                                            ) {
                                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Approve")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    AdminOrderNotificationHelper.cancelOrderNotification(context, order.orderRef)
                                                    viewModel.denyOrder(order.orderRef)
                                                },
                                                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                                modifier = Modifier.height(48.dp).testTag("deny_order_${order.orderRef}")
                                            ) {
                                                Text("Deny")
                                            }
                                            OutlinedButton(
                                                onClick = {
                                                    AdminOrderNotificationHelper.cancelOrderNotification(context, order.orderRef)
                                                    viewModel.approveOrderAndIssueCode(order.id)
                                                },
                                                modifier = Modifier.height(48.dp).testTag("approve_order_${order.orderRef}")
                                            ) {
                                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Issue 18-Digit Code")
                                            }
                                        }
                                    } else if (order.status in listOf("CONFIRMED_FOR_PAYMENT", "AWAITING_VERIFICATION")) {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    AdminOrderNotificationHelper.cancelOrderNotification(context, order.orderRef)
                                                    viewModel.approveOrderAndIssueCode(order.id)
                                                },
                                                modifier = Modifier.height(48.dp).testTag("approve_order_${order.orderRef}")
                                            ) {
                                                Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Approve & Generate 18-Digit Code")
                                            }
                                            TextButton(
                                                onClick = {
                                                    AdminOrderNotificationHelper.cancelOrderNotification(context, order.orderRef)
                                                    viewModel.denyOrder(order.orderRef, "Payment not received")
                                                },
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Text("Deny", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    } else {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = if (order.status in listOf("APPROVED", "UNLOCKED", "REDEEMED")) {
                                                    "Saved permanently in Orders"
                                                } else {
                                                    "Status: ${order.status}"
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (order.status in listOf("APPROVED", "UNLOCKED", "REDEEMED")) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.onSurfaceVariant
                                                }
                                            )
                                            TextButton(
                                                onClick = { pendingRemoveOrderRef = order.orderRef },
                                                enabled = !isBusy,
                                                modifier = Modifier
                                                    .height(48.dp)
                                                    .testTag("admin_delete_order_${order.orderRef}")
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Delete,
                                                    contentDescription = "Remove Order",
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Spacer(Modifier.width(4.dp))
                                                Text("Remove", color = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        item(key = "codes_hdr", contentType = "hdr") {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Issued 18-Digit Unlock Codes (${codes.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }
                        items(items = codes, key = { "code_${it.id}" }, contentType = { "code_row" }) { code ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(code.maskedCode, style = MaterialTheme.typography.bodyMedium.copy(fontFamily = JetBrainsMono, fontWeight = FontWeight.Bold))
                                        Text(
                                            "${code.orderRef} • ${code.planName} • ${SubscriptionEngine.formatPaiseAsInr(code.amountPaise)} • ${code.status}",
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    if (code.status == "ISSUED") {
                                        IconButton(onClick = { viewModel.revokeCode(code.id) }) {
                                            Icon(Icons.Rounded.Block, contentDescription = "Revoke Code", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 3: Append-Only Audit Logs
                3 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(items = auditLogs, key = { "audit_${it.id}" }, contentType = { "audit_row" }) { log ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${log.action} • ${log.targetRef}", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                                    Text("${log.actorName} (${log.actorRole}) • ${PharmacyFormatters.formatDateTime(log.timestamp)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    if (log.newValueSummary.isNotBlank()) {
                                        Text(log.newValueSummary, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 4: Connected Devices & IP Telemetry
                4 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "devices_hdr", contentType = "hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Registered Devices & IP Info",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "Captured from local device telemetry",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = {
                                        viewModel.refreshDeviceTelemetry()
                                        viewModel.refreshCustomerLogins()
                                    },
                                    modifier = Modifier.height(48.dp).testTag("admin_refresh_devices_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                        if (deviceTelemetry.isEmpty()) {
                            item(key = "devices_empty", contentType = "empty") {
                                Text(
                                    "No device telemetry records found yet. Ensure you are signed in as a cloud admin and online.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = deviceTelemetry,
                            key = { "dev_${it["deviceId"] ?: it.hashCode()}" },
                            contentType = { "device_row" }
                        ) { entry ->
                            val manufacturer = entry["manufacturer"]?.toString().orEmpty()
                            val model = entry["model"]?.toString().orEmpty()
                            val androidVersion = entry["androidVersion"]?.toString().orEmpty()
                            val sdkInt = entry["sdkInt"]?.toString().orEmpty()
                            val networkType = entry["networkType"]?.toString().orEmpty()
                            val localIp = entry["localIp"]?.toString().orEmpty().ifBlank { "—" }
                            val publicIp = entry["publicIp"]?.toString().orEmpty().ifBlank { "—" }
                            val deviceId = entry["deviceId"]?.toString().orEmpty()
                            val lastEvent = entry["lastEvent"]?.toString().orEmpty().ifBlank { "APP_OPEN" }
                            val capturedAt = (entry["capturedAtMillis"] as? Long) ?: 0L
                            val locationLabel = entry["locationLabel"]?.toString().orEmpty()
                            val locationSource = entry["locationSource"]?.toString().orEmpty()
                            val lat = (entry["latitude"] as? Number)?.toDouble()
                            val lng = (entry["longitude"] as? Number)?.toDouble()

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Text(
                                            text = "$manufacturer $model".trim().ifBlank { "Android Device" },
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                        )
                                    }
                                    Text(
                                        text = "Android $androidVersion (SDK $sdkInt) • Network: ${networkType.ifBlank { "UNKNOWN" }}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (locationLabel.isNotBlank() || (lat != null && lng != null)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                            Icon(
                                                Icons.Rounded.LocationOn,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.secondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = buildString {
                                                    append("Location: ")
                                                    append(locationLabel.ifBlank { "Detected" })
                                                    if (lat != null && lng != null) {
                                                        append(String.format(java.util.Locale.US, " (%.4f, %.4f)", lat, lng))
                                                    }
                                                    if (locationSource.isNotBlank() && locationSource != "UNAVAILABLE") {
                                                        append(" [$locationSource]")
                                                    }
                                                },
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                color = MaterialTheme.colorScheme.secondary
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Local IP: $localIp • Public IP: $publicIp",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = "Device ID: $deviceId",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = "Last Event: $lastEvent${if (capturedAt > 0L) " • ${PharmacyFormatters.formatDateTime(capturedAt)}" else ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = { pendingRemoveDevice = entry },
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("device_remove_btn_$deviceId")
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteForever,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Remove Device")
                                    }
                                }
                            }
                        }
                        item(key = "cloud_logins_hdr", contentType = "hdr") {
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Activated Cloud Accounts & Codes (${customerLogins.size})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "Stored securely (salted SHA-256 password hash + masked code)",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (customerLogins.isEmpty()) {
                            item(key = "cloud_logins_empty", contentType = "empty") {
                                Text(
                                    "No activated cloud login records yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = customerLogins,
                            key = { "login_${it["loginId"] ?: it.hashCode()}" },
                            contentType = { "login_row" }
                        ) { entry ->
                            val loginId = entry["loginId"]?.toString().orEmpty()
                            val maskedCode = entry["activatedCodeMasked"]?.toString().orEmpty().ifBlank { "—" }
                            val planName = entry["planName"]?.toString().orEmpty()
                            val isLifetime = (entry["isLifetime"] as? Boolean) ?: false
                            val expiresAt = (entry["expiresAtMillis"] as? Number)?.toLong() ?: 0L
                            val isLoggedIn = (entry["isLoggedIn"] as? Boolean) ?: false
                            val activeDevName = entry["activeSessionDeviceName"]?.toString().orEmpty()
                            val devName = entry["deviceName"]?.toString().orEmpty().ifBlank { "Android Device" }
                            val phone = entry["customerPhone"]?.toString().orEmpty()
                            val ownerEmail = entry["ownerEmail"]?.toString().orEmpty()
                                .ifBlank { entry["customerEmail"]?.toString().orEmpty() }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(
                                        text = "$loginId • $planName",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JetBrainsMono
                                        )
                                    )
                                    Text(
                                        text = "Activated Code: $maskedCode",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Text(
                                        text = if (isLifetime) "Validity: Lifetime (No Expiry)" else "Expires: ${PharmacyFormatters.formatDateTime(expiresAt)}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    if (ownerEmail.isNotBlank()) {
                                        Text(
                                            text = "Cloud Email: $ownerEmail",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = if (isLoggedIn) "Status: LOGGED IN on ${activeDevName.ifBlank { devName }}" else "Status: Logged out (ready to sign in)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isLoggedIn) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (phone.isNotBlank()) {
                                        Text(
                                            text = "Phone: $phone",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Spacer(Modifier.height(6.dp))
                                    OutlinedButton(
                                        onClick = { pendingRemoveAccount = entry },
                                        enabled = !isBusy,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = MaterialTheme.colorScheme.error
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("remove_account_btn_$loginId")
                                    ) {
                                        Icon(
                                            Icons.Rounded.DeleteForever,
                                            contentDescription = "Remove account $loginId",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Remove Account")
                                    }
                                }
                            }
                        }

                        // Queued Expiry Alerts (< 3 Days, Paid Plans Only)
                        item(key = "expiry_alerts_hdr", contentType = "hdr") {
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Expiry Alerts Queue (${expiryNotifications.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "Auto-queued when paid plans have < ${cfg.reminderDaysBefore}d left (excludes Free Trial & Lifetime)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshExpiryNotifications() },
                                    modifier = Modifier.height(48.dp).testTag("admin_refresh_expiry_alerts_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                        if (expiryNotifications.isEmpty()) {
                            item(key = "expiry_alerts_empty", contentType = "empty") {
                                Text(
                                    "No paid subscriptions are currently under the expiry reminder window.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = expiryNotifications,
                            key = { "exp_alert_${it["notifId"] ?: it.hashCode()}" },
                            contentType = { "expiry_alert_row" }
                        ) { alert ->
                            val notifId = alert["notifId"]?.toString().orEmpty()
                            val planName = alert["planName"]?.toString().orEmpty()
                            val email = alert["recipientEmail"]?.toString().orEmpty()
                            val phone = alert["recipientWhatsApp"]?.toString().orEmpty()
                            val loginId = alert["loginId"]?.toString().orEmpty()
                            val remainingLabel = alert["remainingLabel"]?.toString().orEmpty()
                            val status = alert["status"]?.toString().orEmpty().ifBlank { "QUEUED" }
                            val msg = alert["message"]?.toString().orEmpty()

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Icon(
                                            Icons.Rounded.NotificationsActive,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "${loginId.ifBlank { "Account" }} • $planName",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = status,
                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (status == "SENT") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                                        )
                                    }
                                    if (remainingLabel.isNotBlank()) {
                                        Text("Remaining: $remainingLabel", style = MaterialTheme.typography.bodySmall)
                                    }
                                    if (email.isNotBlank()) {
                                        Text("Email: $email", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    if (phone.isNotBlank()) {
                                        Text("WhatsApp: $phone", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        if (phone.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    WhatsAppHelper.sendMessage(
                                                        context = context,
                                                        rawPhone = phone,
                                                        message = msg,
                                                        chooserTitle = "Send Expiry Reminder on WhatsApp"
                                                    )
                                                },
                                                modifier = Modifier.weight(1f).height(48.dp)
                                            ) {
                                                Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("WhatsApp")
                                            }
                                        }
                                        if (email.isNotBlank()) {
                                            OutlinedButton(
                                                onClick = {
                                                    val emailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:$email")).apply {
                                                        putExtra(Intent.EXTRA_SUBJECT, "MediCare Pro Plan Expiring Soon")
                                                        putExtra(Intent.EXTRA_TEXT, msg)
                                                    }
                                                    runCatching {
                                                        context.startActivity(Intent.createChooser(emailIntent, "Send Expiry Reminder Email"))
                                                    }.onFailure {
                                                        Toast.makeText(context, "No email app found.", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.weight(1f).height(48.dp)
                                            ) {
                                                Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(4.dp))
                                                Text("Email")
                                            }
                                        }
                                        if (status != "SENT" && notifId.isNotBlank()) {
                                            TextButton(
                                                onClick = { viewModel.markExpiryNotificationSent(notifId) },
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Text("Mark Sent")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 5: Owner-Only Credential & 18-Digit Code Recovery Vault
                5 -> {
                    val q = recoverySearch.trim().lowercase()
                    val filteredVault = remember(recoveryVault, q) {
                        if (q.isBlank()) recoveryVault else recoveryVault.filter { entry ->
                            listOf("loginId", "orderRef", "customerPhone", "customerEmail", "ownerEmail", "customerName", "planName", "activationCodeFormatted")
                                .any { key -> entry[key]?.toString()?.lowercase()?.contains(q) == true }
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "vault_hdr", contentType = "hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "Credential & Code Recovery Vault",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "Owner-only recovery store (hidden from buyers in app & database rules)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshRecoveryVault() },
                                    modifier = Modifier.height(48.dp).testTag("admin_refresh_vault_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                        item(key = "vault_search", contentType = "search") {
                            OutlinedTextField(
                                value = recoverySearch,
                                onValueChange = { recoverySearch = it },
                                label = { Text("Search Login ID, Order ID, Email, Phone, or Plan") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("admin_vault_search_input")
                            )
                        }
                        if (filteredVault.isEmpty()) {
                            item(key = "vault_empty", contentType = "empty") {
                                Text(
                                    "No recovery records found yet. When orders are approved or activated online, their linked Login ID, Password, and 18-digit code appear here automatically.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = filteredVault,
                            key = { "vault_${it["recordId"] ?: it.hashCode()}" },
                            contentType = { "vault_row" }
                        ) { entry ->
                            val recId = entry["recordId"]?.toString().orEmpty()
                            val loginId = entry["loginId"]?.toString().orEmpty()
                            val password = entry["recoveryPassword"]?.toString().orEmpty()
                            val codeFormatted = entry["activationCodeFormatted"]?.toString().orEmpty()
                            val codeMasked = entry["activationCodeMasked"]?.toString().orEmpty().ifBlank { "—" }
                            val orderRef = entry["orderRef"]?.toString().orEmpty()
                            val planName = entry["planName"]?.toString().orEmpty()
                            val customerName = entry["customerName"]?.toString().orEmpty()
                            val customerPhone = entry["customerPhone"]?.toString().orEmpty()
                            val customerEmail = entry["customerEmail"]?.toString().orEmpty()
                                .ifBlank { entry["ownerEmail"]?.toString().orEmpty() }
                            val status = entry["status"]?.toString().orEmpty().ifBlank { "ACTIVATED" }
                            val isLifetime = (entry["isLifetime"] as? Boolean) ?: false
                            val expiresAt = (entry["expiresAtMillis"] as? Number)?.toLong() ?: 0L
                            val isRevealed = recId in revealedRecordIds

                            val recoveryMessage = buildString {
                                append("MediCare Pro Account Recovery\n")
                                if (customerName.isNotBlank()) append("Customer: $customerName\n")
                                if (customerEmail.isNotBlank()) append("Email: $customerEmail\n")
                                append("Order ID: $orderRef\n")
                                append("Plan: $planName\n")
                                if (isLifetime) append("Validity: Lifetime (No Expiry)\n")
                                else if (expiresAt > 0L) append("Valid Until: ${PharmacyFormatters.formatDateTime(expiresAt)}\n")
                                if (loginId.isNotBlank()) append("Login ID: $loginId\n")
                                if (password.isNotBlank()) append("Password: $password\n")
                                if (codeFormatted.isNotBlank()) append("Linked 18-Digit Code: $codeFormatted\n")
                                append("\nKeep these details safe. An internet connection is required during activation and login.")
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(
                                                text = loginId.ifBlank { orderRef },
                                                style = MaterialTheme.typography.titleSmall.copy(
                                                    fontWeight = FontWeight.Bold,
                                                    fontFamily = JetBrainsMono
                                                )
                                            )
                                            Text(
                                                text = "$planName • $status${if (customerName.isNotBlank()) " • $customerName" else ""}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = {
                                                revealedRecordIds = if (isRevealed) revealedRecordIds - recId else revealedRecordIds + recId
                                            },
                                            modifier = Modifier.testTag("vault_reveal_$recId")
                                        ) {
                                            Icon(
                                                imageVector = if (isRevealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                                contentDescription = if (isRevealed) "Hide secrets" else "Reveal secrets"
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Order: $orderRef${if (customerPhone.isNotBlank()) " • Phone: $customerPhone" else ""}",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                    if (customerEmail.isNotBlank()) {
                                        Text(
                                            text = "Email: $customerEmail",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    if (password.isNotBlank()) {
                                        Text(
                                            text = "Password: ${if (isRevealed) password else "••••••••••"}",
                                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    Text(
                                        text = "18-Digit Code: ${if (isRevealed && codeFormatted.isNotBlank()) codeFormatted else codeMasked}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.secondary
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cb?.setPrimaryClip(ClipData.newPlainText("MediCare Recovery", recoveryMessage))
                                                Toast.makeText(context, "Recovery details copied", Toast.LENGTH_SHORT).show()
                                            },
                                            modifier = Modifier.height(48.dp)
                                        ) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy All")
                                        }
                                        if (customerPhone.isNotBlank()) {
                                            Button(
                                                onClick = {
                                                    WhatsAppHelper.sendMessage(
                                                        context = context,
                                                        rawPhone = customerPhone,
                                                        message = recoveryMessage,
                                                        chooserTitle = "Resend Recovery Details via WhatsApp"
                                                    )
                                                },
                                                modifier = Modifier.height(48.dp)
                                            ) {
                                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Send on WhatsApp")
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { pendingRemoveVaultEntry = entry },
                                            enabled = !isBusy,
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.75f)),
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            modifier = Modifier
                                                .height(48.dp)
                                                .testTag("vault_remove_btn_$recId")
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteForever,
                                                contentDescription = "Remove recovered credential $recId",
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text("Remove")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 6: 2-Day Activity Feed for New & Old Users (Auto-expires in 48 hours)
                6 -> {
                    val filteredActivities = remember(userActivities, activityFilter) {
                        when (activityFilter) {
                            "NEW_USER" -> userActivities.filter { it["userType"]?.toString() == "NEW_USER" }
                            "OLD_USER" -> userActivities.filter { it["userType"]?.toString() == "OLD_USER" }
                            else -> userActivities
                        }
                    }
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "act_hdr", contentType = "hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "New & Old User Activity (Last 48 Hours)",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "Stored strictly for 2 days (48h) — expired entries auto-delete.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                OutlinedButton(
                                    onClick = { viewModel.refreshUserActivityLogs() },
                                    modifier = Modifier.height(48.dp).testTag("admin_refresh_activity_btn")
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Refresh")
                                }
                            }
                        }
                        item(key = "act_filters", contentType = "filters") {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    "ALL" to "All (${userActivities.size})",
                                    "NEW_USER" to "New Users (${userActivities.count { it["userType"]?.toString() == "NEW_USER" }})",
                                    "OLD_USER" to "Old Users (${userActivities.count { it["userType"]?.toString() == "OLD_USER" }})"
                                ).forEach { (key, label) ->
                                    FilterChip(
                                        selected = activityFilter == key,
                                        onClick = { activityFilter = key },
                                        label = { Text(label) },
                                        modifier = Modifier.testTag("admin_activity_filter_${key.lowercase()}")
                                    )
                                }
                            }
                        }
                        if (filteredActivities.isEmpty()) {
                            item(key = "act_empty", contentType = "empty") {
                                Text(
                                    "No user activity recorded in the last 2 days.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        items(
                            items = filteredActivities,
                            key = { "act_${it["activityId"] ?: it.hashCode()}" },
                            contentType = { "activity_row" }
                        ) { entry ->
                            val userType = entry["userType"]?.toString().orEmpty().ifBlank { "NEW_USER" }
                            val email = entry["actorEmail"]?.toString().orEmpty()
                            val loginId = entry["loginId"]?.toString().orEmpty()
                            val eventType = entry["eventType"]?.toString().orEmpty()
                            val screenName = entry["screenName"]?.toString().orEmpty()
                            val summary = entry["summary"]?.toString().orEmpty()
                            val deviceName = entry["deviceName"]?.toString().orEmpty()
                            val loc = entry["locationLabel"]?.toString().orEmpty()
                            val createdAt = (entry["createdAtMillis"] as? Number)?.toLong() ?: 0L
                            val expiresAt = (entry["expiresAtMillis"] as? Number)?.toLong() ?: 0L

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                            Text(
                                                text = "$eventType${if (screenName.isNotBlank()) " • $screenName" else ""}",
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                            )
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = if (userType == "OLD_USER") MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.tertiaryContainer
                                        ) {
                                            Text(
                                                text = if (userType == "OLD_USER") "OLD USER" else "NEW USER",
                                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    if (summary.isNotBlank()) {
                                        Text(summary, style = MaterialTheme.typography.bodySmall)
                                    }
                                    val actorLine = listOfNotNull(
                                        loginId.takeIf { it.isNotBlank() }?.let { "ID: $it" },
                                        email.takeIf { it.isNotBlank() },
                                        deviceName.takeIf { it.isNotBlank() },
                                        loc.takeIf { it.isNotBlank() }?.let { "Loc: $it" }
                                    ).joinToString(" • ")
                                    if (actorLine.isNotBlank()) {
                                        Text(
                                            text = actorLine,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    if (createdAt > 0L) {
                                        Text(
                                            text = "Time: ${PharmacyFormatters.formatDateTime(createdAt)}${if (expiresAt > 0L) " • Auto-deletes: ${PharmacyFormatters.formatDateTime(expiresAt)}" else ""}",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 7: Upload & Publish App Update APK for Active Buyers
                7 -> {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().widthIn(max = 840.dp),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        item(key = "apk_upload_card", contentType = "apk_upload") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.SystemUpdate,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                        Column {
                                            Text(
                                                "Upload App Update (.apk)",
                                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                            )
                                            Text(
                                                "Uploads directly to free HTTPS CDN. Only active-plan buyers see the update button on Dashboard.",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            apkPickerLauncher.launch(
                                                arrayOf(
                                                    "application/vnd.android.package-archive",
                                                    "application/octet-stream",
                                                    "*/*"
                                                )
                                            )
                                        },
                                        enabled = !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("admin_select_apk_btn")
                                    ) {
                                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            if (selectedApkName.isBlank()) "Choose .apk File"
                                            else "Selected: $selectedApkName"
                                        )
                                    }

                                    if (selectedApkSizeBytes > 0L) {
                                        val mb = selectedApkSizeBytes.toDouble() / (1024.0 * 1024.0)
                                        Text(
                                            text = String.format(java.util.Locale.US, "File size: %.1f MB", mb),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    OutlinedTextField(
                                        value = updateVersionLabel,
                                        onValueChange = { updateVersionLabel = it },
                                        label = { Text("Version Label (Optional)") },
                                        placeholder = { Text("e.g. v2.1.0") },
                                        singleLine = true,
                                        enabled = !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_apk_version_input")
                                    )

                                    OutlinedTextField(
                                        value = updateReleaseNotes,
                                        onValueChange = { updateReleaseNotes = it },
                                        label = { Text("Release Notes (Optional)") },
                                        minLines = 2,
                                        maxLines = 4,
                                        enabled = !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_apk_notes_input")
                                    )

                                    if (isApkUploading) {
                                        val pct = (apkUploadProgress ?: 0).coerceIn(0, 100)
                                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(
                                                text = apkUploadStatusText.ifBlank { "Uploading.. $pct%" },
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            LinearProgressIndicator(
                                                progress = { pct / 100f },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                            OutlinedButton(
                                                onClick = { viewModel.cancelApkUpload() },
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                ),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(48.dp)
                                                    .testTag("admin_cancel_apk_upload_btn")
                                            ) {
                                                Text("Cancel Upload")
                                            }
                                        }
                                    }

                                    if (!apkUploadError.isNullOrBlank()) {
                                        Surface(
                                            shape = RoundedCornerShape(10.dp),
                                            color = MaterialTheme.colorScheme.errorContainer,
                                            modifier = Modifier.fillMaxWidth().testTag("admin_apk_upload_error")
                                        ) {
                                            Text(
                                                text = "Upload Error: ${apkUploadError.orEmpty()}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                                modifier = Modifier.padding(12.dp)
                                            )
                                        }
                                    }

                                    Button(
                                        onClick = {
                                            val uri = selectedApkUri ?: return@Button
                                            viewModel.uploadAppUpdateApk(
                                                apkUri = uri,
                                                versionLabel = updateVersionLabel,
                                                releaseNotes = updateReleaseNotes
                                            ) { ok ->
                                                if (ok) {
                                                    selectedApkUri = null
                                                    selectedApkName = ""
                                                    selectedApkSizeBytes = 0L
                                                    updateVersionLabel = ""
                                                    updateReleaseNotes = ""
                                                }
                                            }
                                        },
                                        enabled = selectedApkUri != null && !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("admin_upload_apk_btn")
                                    ) {
                                        Icon(Icons.Rounded.CloudUpload, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text(if (isApkUploading) "Uploading APK..." else "Upload APK File")
                                    }
                                }
                            }
                        }

                        item(key = "apk_direct_link_card", contentType = "apk_direct_link") {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        "Or Publish via Download Link (Zero Quota)",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "Upload your APK to Google Drive, Dropbox, or GitHub Releases, set sharing to 'Anyone with the link', and paste the link here. Buyers still download in-app with % progress & Install Now.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedTextField(
                                        value = directApkUrl,
                                        onValueChange = { directApkUrl = it },
                                        label = { Text("Google Drive / Dropbox / Direct .apk Link") },
                                        placeholder = { Text("https://drive.google.com/file/d/...") },
                                        singleLine = true,
                                        enabled = !isBusy && !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("admin_direct_apk_url_input")
                                    )
                                    Button(
                                        onClick = {
                                            val url = directApkUrl.trim()
                                            if (url.isNotBlank()) {
                                                viewModel.publishApkByUrl(
                                                    directUrl = url,
                                                    versionLabel = updateVersionLabel,
                                                    releaseNotes = updateReleaseNotes
                                                ) { ok ->
                                                    if (ok) {
                                                        directApkUrl = ""
                                                        updateVersionLabel = ""
                                                        updateReleaseNotes = ""
                                                    }
                                                }
                                            }
                                        },
                                        enabled = directApkUrl.trim().startsWith("http") && !isBusy && !isApkUploading,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("admin_publish_apk_url_btn")
                                    ) {
                                        Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(8.dp))
                                        Text("Publish Update Link")
                                    }
                                }
                            }
                        }

                        item(key = "apk_current_published", contentType = "apk_published") {
                            val current = latestAppUpdate
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (current != null) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = if (current != null) "Currently Published Update" else "No Update APK Published",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    if (current == null) {
                                        Text(
                                            text = "The 'New Update Available' button is currently hidden from all buyer dashboards.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    } else {
                                        Text(
                                            text = "${current.versionLabel.ifBlank { current.fileName }} • ${current.formattedSize()}",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                                        )
                                        Text(
                                            text = "File: ${current.fileName}",
                                            style = MaterialTheme.typography.bodySmall
                                        )
                                        if (current.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = "Notes: ${current.releaseNotes}",
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                        if (current.uploadedAtMillis > 0L) {
                                            Text(
                                                text = "Uploaded: ${PharmacyFormatters.formatDateTime(current.uploadedAtMillis)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        OutlinedButton(
                                            onClick = { showRemoveUpdateConfirm = true },
                                            enabled = !isBusy && !isApkUploading,
                                            colors = ButtonDefaults.outlinedButtonColors(
                                                contentColor = MaterialTheme.colorScheme.error
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("admin_remove_apk_btn")
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Remove Published Update")
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "apk_versions_header", contentType = "apk_versions_header") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Uploaded APK Versions (${uploadedAppUpdates.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                TextButton(
                                    onClick = { viewModel.refreshUploadedAppUpdates() },
                                    modifier = Modifier.height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh Versions", modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Refresh")
                                }
                            }
                        }

                        if (uploadedAppUpdates.isEmpty()) {
                            item(key = "apk_versions_empty", contentType = "apk_versions_empty") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = "All uploaded APKs (new and previous versions) will stay saved here until you manually remove them.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(14.dp)
                                    )
                                }
                            }
                        } else {
                            items(
                                items = uploadedAppUpdates,
                                key = { "apk_rel_${it.updateId}" },
                                contentType = { "apk_release_row" }
                            ) { release ->
                                val isActive = latestAppUpdate?.updateId == release.updateId
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(
                                        width = if (isActive) 1.5.dp else 1.dp,
                                        color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                                    ),
                                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
                                    else MaterialTheme.colorScheme.surface,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = release.versionLabel.ifBlank { release.fileName },
                                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                                                )
                                                Text(
                                                    text = "${release.fileName} • ${release.formattedSize()}",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (isActive) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.surfaceVariant
                                            ) {
                                                Text(
                                                    text = if (isActive) "LIVE" else "PREVIOUS",
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                    color = if (isActive) MaterialTheme.colorScheme.onPrimary
                                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                        if (release.releaseNotes.isNotBlank()) {
                                            Text(
                                                text = release.releaseNotes,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (release.uploadedAtMillis > 0L) {
                                            Text(
                                                text = "Uploaded: ${PharmacyFormatters.formatDateTime(release.uploadedAtMillis)}",
                                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (!isActive) {
                                                Button(
                                                    onClick = { viewModel.publishExistingAppUpdate(release) },
                                                    enabled = !isBusy && !isApkUploading,
                                                    modifier = Modifier
                                                        .weight(1f)
                                                        .height(48.dp)
                                                        .testTag("admin_publish_apk_${release.updateId}")
                                                ) {
                                                    Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(16.dp))
                                                    Spacer(Modifier.width(6.dp))
                                                    Text("Publish")
                                                }
                                            }
                                            OutlinedButton(
                                                onClick = { pendingRemoveApkRelease = release },
                                                enabled = !isBusy && !isApkUploading,
                                                colors = ButtonDefaults.outlinedButtonColors(
                                                    contentColor = MaterialTheme.colorScheme.error
                                                ),
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .height(48.dp)
                                                    .testTag("admin_delete_apk_${release.updateId}")
                                            ) {
                                                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text("Remove")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingRemoveOrderRef?.let { orderRef ->
        AlertDialog(
            onDismissRequest = { pendingRemoveOrderRef = null },
            title = { Text("Remove Order Permanently?") },
            text = {
                Text("Order $orderRef and all saved buyer details will be removed from the Orders section permanently. This cannot be undone.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoveOrderRef = null
                        viewModel.deleteOrderManually(orderRef)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove Order")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveOrderRef = null }) { Text("Cancel") }
            }
        )
    }

    if (showRemoveUpdateConfirm) {
        AlertDialog(
            onDismissRequest = { showRemoveUpdateConfirm = false },
            title = { Text("Remove Published Update?") },
            text = {
                Text("This deletes the active APK from cloud storage and hides the 'New Update Available' button from all buyer dashboards.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showRemoveUpdateConfirm = false
                        viewModel.removePublishedAppUpdate()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveUpdateConfirm = false }) { Text("Cancel") }
            }
        )
    }

    pendingRemoveApkRelease?.let { release ->
        AlertDialog(
            onDismissRequest = { pendingRemoveApkRelease = null },
            title = { Text("Remove APK Version?") },
            text = {
                val extra = if (latestAppUpdate?.updateId == release.updateId) {
                    " It is currently live, so buyers will stop seeing the update button until another version is published."
                } else ""
                Text("Delete ${release.versionLabel.ifBlank { release.fileName }} (${release.formattedSize()}) permanently?$extra")
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingRemoveApkRelease = null
                        viewModel.removeSpecificAppUpdate(release)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Remove")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveApkRelease = null }) { Text("Cancel") }
            }
        )
    }

    // One-time Generated 18-Digit Unlock Code Dialog
    lastIssuedCode?.let { issued ->
        AlertDialog(
            onDismissRequest = viewModel::dismissIssuedCodeDialog,
            icon = { Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
            title = { Text("Unique 18-Digit Unlock Code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Share this code ONLY with the customer for Order ${issued.order.orderRef} (${issued.order.planName} — ${SubscriptionEngine.formatPaiseAsInr(issued.order.exactAmountPaise)}). For security, the full code is shown only once.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = issued.rawCodeFormatted,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMono,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.8.sp
                            ),
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cb?.setPrimaryClip(ClipData.newPlainText("Unlock Code", issued.rawCodeFormatted))
                                Toast.makeText(context, "18-digit code copied", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.weight(1f).height(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Copy")
                        }
                        Button(
                            onClick = {
                                val shareMsg = "MediCare Pro Activation Code\nOrder: ${issued.order.orderRef}\nPlan: ${issued.order.planName}\nAmount Verified: ${SubscriptionEngine.formatPaiseAsInr(issued.order.exactAmountPaise)}\n18-Digit Code: ${issued.rawCodeFormatted}\n\nEnter this single-use code on the MediCare Pro lock screen to unlock. It is automatically destroyed after use."
                                WhatsAppHelper.sendMessage(
                                    context = context,
                                    rawPhone = issued.order.customerPhone,
                                    message = shareMsg,
                                    chooserTitle = "Send Unlock Code on WhatsApp"
                                )
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("send_code_whatsapp_btn")
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("WhatsApp")
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissIssuedCodeDialog) { Text("Done") }
            }
        )
    }

    // Permanent Remove Account Confirmation Dialog
    pendingRemoveAccount?.let { account ->
        val loginId = account["loginId"]?.toString().orEmpty()
        val planName = account["planName"]?.toString().orEmpty()
        val phone = account["customerPhone"]?.toString().orEmpty()
        val orderRef = account["orderRef"]?.toString().orEmpty()
        AlertDialog(
            onDismissRequest = { if (!isBusy) pendingRemoveAccount = null },
            icon = {
                Icon(
                    Icons.Rounded.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Remove Account Permanently?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Account: $loginId${if (planName.isNotBlank()) " • $planName" else ""}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    if (phone.isNotBlank() || orderRef.isNotBlank()) {
                        Text(
                            text = listOfNotNull(
                                phone.takeIf { it.isNotBlank() }?.let { "Phone: $it" },
                                orderRef.takeIf { it.isNotBlank() }?.let { "Order: $it" }
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "This permanently deletes this user's cloud account, order, recovery record, and registered device info, and blocks their Login ID, password, and linked 18-digit activation code from ever being used again anywhere in MediCare Pro.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeCustomerAccount(account) {
                            pendingRemoveAccount = null
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.height(48.dp).testTag("confirm_remove_account_btn")
                ) {
                    Text(if (isBusy) "Removing..." else "Remove Permanently")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveAccount = null },
                    enabled = !isBusy,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Remove Device Telemetry Confirmation Dialog
    pendingRemoveDevice?.let { device ->
        val devId = device["deviceId"]?.toString().orEmpty()
        val devLabel = "${device["manufacturer"] ?: ""} ${device["model"] ?: ""}".trim().ifBlank { devId }
        AlertDialog(
            onDismissRequest = { if (!isBusy) pendingRemoveDevice = null },
            icon = {
                Icon(
                    Icons.Rounded.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Remove Device?") },
            text = {
                Text(
                    "Remove $devLabel ($devId) from the registered devices registry?",
                    style = MaterialTheme.typography.bodySmall
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeDeviceTelemetry(devId) {
                            pendingRemoveDevice = null
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.height(48.dp).testTag("confirm_remove_device_btn")
                ) {
                    Text(if (isBusy) "Removing..." else "Remove Device")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveDevice = null },
                    enabled = !isBusy,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Independent Remove Recovered Credential Confirmation Dialog
    pendingRemoveVaultEntry?.let { entry ->
        val recId = entry["recordId"]?.toString().orEmpty()
        val loginId = entry["loginId"]?.toString().orEmpty()
        val orderRef = entry["orderRef"]?.toString().orEmpty()
        val planName = entry["planName"]?.toString().orEmpty()
        AlertDialog(
            onDismissRequest = { if (!isBusy) pendingRemoveVaultEntry = null },
            icon = {
                Icon(
                    Icons.Rounded.DeleteForever,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
            },
            title = { Text("Remove Recovered Credentials?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "${loginId.ifBlank { orderRef.ifBlank { recId } }}${if (planName.isNotBlank()) " • $planName" else ""}",
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontFamily = JetBrainsMono,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text(
                        text = "This removes this recovered credential record independently from the Recovery Vault if you found it fake or unwanted.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.removeRecoveryVaultEntry(entry) {
                            pendingRemoveVaultEntry = null
                        }
                    },
                    enabled = !isBusy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    ),
                    modifier = Modifier.height(48.dp).testTag("confirm_remove_vault_entry_btn")
                ) {
                    Text(if (isBusy) "Removing..." else "Remove")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRemoveVaultEntry = null },
                    enabled = !isBusy,
                    modifier = Modifier.height(48.dp)
                ) {
                    Text("Cancel")
                }
            }
        )
    }

    // Plan Editor Dialog
    if (showPlanEditor && editingPlan != null) {
        PlanEditorDialog(
            initial = editingPlan!!,
            onDismiss = { showPlanEditor = false },
            onSave = { updated ->
                viewModel.savePlan(updated)
                showPlanEditor = false
            }
        )
    }
}

@Composable
private fun AdminToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean = true,
    subtitle: String? = null,
    testTag: String? = null,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = if (testTag != null) Modifier.testTag(testTag) else Modifier
        )
    }
}

@Composable
private fun PlanEditorDialog(
    initial: SubscriptionPlanEntity,
    onDismiss: () -> Unit,
    onSave: (SubscriptionPlanEntity) -> Unit
) {
    var code by remember { mutableStateOf(initial.planCode) }
    var name by remember { mutableStateOf(initial.name) }
    var description by remember { mutableStateOf(initial.description) }
    var duration by remember { mutableStateOf(if (initial.isLifetime) "0" else initial.durationDays.toString()) }
    var basePrice by remember { mutableStateOf(if (initial.basePricePaise > 0) (initial.basePricePaise / 100.0).toString().removeSuffix(".0") else "") }
    var promoPrice by remember { mutableStateOf(initial.promoPricePaise?.let { (it / 100.0).toString().removeSuffix(".0") }.orEmpty()) }
    var discountPct by remember { mutableStateOf(if (initial.discountPercent > 0) initial.discountPercent.toString() else "") }
    var isLifetime by remember { mutableStateOf(initial.isLifetime) }
    var isPromoActive by remember { mutableStateOf(initial.isPromoActive) }
    var isEnabled by remember { mutableStateOf(initial.isEnabled) }
    var isRecurring by remember { mutableStateOf(initial.isRecurringAllowed) }
    var localError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id == 0L) "Add Custom Plan" else "Edit Subscription Plan") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (localError != null) {
                    Text(localError!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Plan Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = code, onValueChange = { code = it }, label = { Text("Plan Code") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text("Description") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(
                    value = basePrice,
                    onValueChange = { basePrice = it },
                    label = { Text("Price (INR ₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (!isLifetime) {
                    OutlinedTextField(
                        value = duration,
                        onValueChange = { duration = it.filter(Char::isDigit) },
                        label = { Text("Validity Duration (Days)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = promoPrice,
                    onValueChange = { promoPrice = it },
                    label = { Text("Promotional Price ₹ (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = discountPct,
                    onValueChange = { discountPct = it },
                    label = { Text("Discount % (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                AdminToggleRow("Lifetime Access (One-time)", isLifetime) { isLifetime = it }
                AdminToggleRow("Promotional Offer Active", isPromoActive) { isPromoActive = it }
                AdminToggleRow("Allow Recurring Reminders", isRecurring) { isRecurring = it }
                AdminToggleRow("Plan Enabled in App", isEnabled) { isEnabled = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val basePaise = if (basePrice.isBlank() && !isEnabled) 0L else SubscriptionEngine.parseRupeesToPaise(basePrice)
                    if (basePaise == null) {
                        localError = "Enter a valid price in ₹ (no negative or malformed numbers)."
                        return@Button
                    }
                    val promoPaise = if (promoPrice.isNotBlank()) {
                        SubscriptionEngine.parseRupeesToPaise(promoPrice) ?: run {
                            localError = "Invalid promotional price."
                            return@Button
                        }
                    } else null
                    val pct = discountPct.toDoubleOrNull() ?: 0.0
                    val dur = if (isLifetime) 0 else (duration.toIntOrNull() ?: 0)
                    onSave(
                        initial.copy(
                            planCode = code,
                            name = name,
                            description = description,
                            durationDays = dur,
                            isLifetime = isLifetime,
                            basePricePaise = basePaise,
                            promoPricePaise = promoPaise,
                            discountPercent = pct,
                            isPromoActive = isPromoActive,
                            isEnabled = isEnabled,
                            isRecurringAllowed = isRecurring
                        )
                    )
                }
            ) { Text("Save Plan") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AdminLiveStatusText(
    appState: com.example.data.local.AppSubscriptionStateEntity?,
    nowTickFlow: kotlinx.coroutines.flow.StateFlow<Long>
) {
    val nowTick by nowTickFlow.collectAsStateWithLifecycle()
    Text(
        "${SubscriptionEngine.formatRemainingTime(appState, nowTick)} • Expires: ${PharmacyFormatters.formatDateTime(appState?.expiresAtMillis ?: 0L)} • Renewals: ${appState?.renewalCount ?: 0}",
        style = MaterialTheme.typography.bodySmall
    )
}
