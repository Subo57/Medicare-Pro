package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Logout
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.BuyerVerificationOutcome

import androidx.lifecycle.withStateAtLeast
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.repository.SubscriptionRepository
import com.example.domain.PharmacyFormatters
import com.example.domain.SubscriptionEngine
import com.example.ui.components.AnimatedSplashScreen
import com.example.ui.navigation.MediCareApp
import com.example.ui.screens.CustomerLoginScreen
import com.example.ui.screens.Stage7CloudAuthScreen
import com.example.ui.screens.SubscriptionAdminScreen
import com.example.ui.screens.SubscriptionLockScreen
import com.example.ui.theme.MediCareProTheme
import com.example.utils.AdminOrderNotificationHelper
import com.example.utils.AdminOrderWatcherWorker
import com.example.utils.AppIntegrityGuard
import com.example.utils.BuyerOrderNotificationHelper
import com.example.utils.BuyerOrderWatcherWorker
import com.example.utils.DeviceTelemetryCollector
import com.example.utils.InventoryAlertWorker
import com.example.utils.NotificationCenterPreferences
import com.example.utils.ScheduledReportWorker
import com.example.utils.SubscriptionReminderWorker
import com.example.license.ui.LicenseGate
import com.example.license.ui.LicenseViewModel
import com.example.viewmodel.BillingViewModel
import com.example.viewmodel.PharmacyViewModel
import com.example.viewmodel.PurchaseViewModel
import com.example.viewmodel.Stage4ViewModel
import com.example.viewmodel.Stage5ViewModel
import com.example.viewmodel.Stage7ViewModel
import com.example.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private var pendingBuyerOrderRefState by mutableStateOf<String?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val tappedRef = intent.getStringExtra(BuyerOrderNotificationHelper.EXTRA_BUYER_ORDER_REF)
        if (!tappedRef.isNullOrBlank()) {
            pendingBuyerOrderRefState = tappedRef
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        pendingBuyerOrderRefState = intent?.getStringExtra(BuyerOrderNotificationHelper.EXTRA_BUYER_ORDER_REF)
        try {
            enableEdgeToEdge()
        } catch (_: Throwable) {
        }
        val app = application as MediCareApplication
        setContent {
            val subscriptionVm: SubscriptionViewModel = viewModel(
                factory = SubscriptionViewModel.Factory(
                    app.subscriptionRepository,
                    app.authManager
                )
            )
            val licenseVm: LicenseViewModel = viewModel(
                factory = LicenseViewModel.Factory(app)
            )
            val isSubInit by subscriptionVm.isInitialized.collectAsStateWithLifecycle()
            val subState by subscriptionVm.appState.collectAsStateWithLifecycle()
            val subConfig by subscriptionVm.config.collectAsStateWithLifecycle()
            val isCloudAdmin by subscriptionVm.isCloudAdmin.collectAsStateWithLifecycle()
            val isInternetOnline by subscriptionVm.isInternetOnline.collectAsStateWithLifecycle()
            val isCloudSignedIn by subscriptionVm.isCloudSignedIn.collectAsStateWithLifecycle()
            val buyerVerificationOutcome by subscriptionVm.buyerVerificationOutcome.collectAsStateWithLifecycle()
            val requiresCustomerLogin by subscriptionVm.requiresCustomerLogin.collectAsStateWithLifecycle()
            val pendingLoginCreds by subscriptionVm.pendingLoginCredentials.collectAsStateWithLifecycle()
            val pendingAdminOrders by subscriptionVm.pendingConfirmationOrders.collectAsStateWithLifecycle()
            val deviceResetCounter by subscriptionVm.deviceResetCounter.collectAsStateWithLifecycle()
            val scope = rememberCoroutineScope()
            var showCloudAuthFromGate by remember { mutableStateOf(false) }
            var showCustomerLoginFromGate by remember { mutableStateOf(false) }
            var forceShowPlansScreen by remember { mutableStateOf(false) }
            var manualTrialLogoutActive by remember { mutableStateOf(false) }

            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            subscriptionVm.refreshExpiryCheck()
                            subscriptionVm.recheckInternetAndLicense(silent = true)
                            subscriptionVm.refreshBuyerUpdateState()
                        }
                        Lifecycle.Event.ON_STOP -> {
                            app.localDriveAutoBackupManager.flushPendingBackupAsync {
                                try {
                                    AdminOrderNotificationHelper.isCurrentlyAdminSession(this@MainActivity)
                                } catch (_: Throwable) {
                                    false
                                }
                            }
                        }
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }


            LaunchedEffect(Unit) {
                delay(2_500L)
                subscriptionVm.forceMarkInitializedIfNeeded()
                delay(7_500L)
                subscriptionVm.unblockStuckVerificationIfNeeded()
            }

            LaunchedEffect(isSubInit, pendingBuyerOrderRefState) {
                val ref = pendingBuyerOrderRefState
                if (isSubInit && !ref.isNullOrBlank()) {
                    subscriptionVm.openBuyerOrderByRef(ref)
                    pendingBuyerOrderRefState = null
                }
            }

            val vm: PharmacyViewModel = viewModel(
                factory = PharmacyViewModel.Factory(app.repository)
            )
            val uiState by vm.uiState.collectAsStateWithLifecycle()

            val lockEnabled = subConfig?.appLockEnabled ?: true
            val integrityResult = remember { AppIntegrityGuard.checkIntegrity(this@MainActivity) }
            val currentSubState = subState
            var trialExpiredSignal by remember(currentSubState?.activeOrderRef, currentSubState?.expiresAtMillis, currentSubState?.isFreeTrial, currentSubState?.isUnlocked) {
                val now = System.currentTimeMillis()
                mutableStateOf(
                    currentSubState != null &&
                        currentSubState.isFreeTrial &&
                        !currentSubState.isLifetime &&
                        currentSubState.expiresAtMillis in 1L..now
                )
            }
            val nowAtCheck = remember(currentSubState, trialExpiredSignal) { System.currentTimeMillis() }
            val isUnlocked = !lockEnabled || SubscriptionEngine.isSubscriptionActive(currentSubState, nowAtCheck)
            val isTrialStillActive = currentSubState != null &&
                currentSubState.isUnlocked &&
                currentSubState.isFreeTrial &&
                !currentSubState.isLifetime &&
                SubscriptionEngine.isSubscriptionActive(currentSubState, nowAtCheck)
            val isTrialExpiredNow = trialExpiredSignal

            LaunchedEffect(currentSubState?.isFreeTrial, currentSubState?.isLifetime, currentSubState?.expiresAtMillis, currentSubState?.isUnlocked) {
                if (currentSubState != null && currentSubState.isFreeTrial && !currentSubState.isLifetime && currentSubState.expiresAtMillis > 0L) {
                    val waitMillis = currentSubState.expiresAtMillis - System.currentTimeMillis()
                    if (waitMillis > 0L) {
                        delay(waitMillis + 150L)
                    }
                    trialExpiredSignal = true
                }
            }

            LaunchedEffect(isTrialStillActive, isTrialExpiredNow, currentSubState?.isUnlocked, currentSubState?.expiresAtMillis, manualTrialLogoutActive) {
                when {
                    isTrialExpiredNow -> {
                        manualTrialLogoutActive = false
                        showCustomerLoginFromGate = false
                        forceShowPlansScreen = true
                        if (currentSubState?.isUnlocked == true) {
                            subscriptionVm.handleFreeTrialExpiredInstantLogout(System.currentTimeMillis())
                        }
                    }
                    isTrialStillActive && !manualTrialLogoutActive -> {
                        forceShowPlansScreen = false
                        showCustomerLoginFromGate = false
                    }
                }
            }

            LaunchedEffect(deviceResetCounter) {
                if (deviceResetCounter > 0) {
                    manualTrialLogoutActive = false
                    showCustomerLoginFromGate = false
                    showCloudAuthFromGate = false
                    forceShowPlansScreen = true
                }
            }

            fun signOutAdmin() {
                AdminOrderWatcherWorker.cancel(this@MainActivity)
                AdminOrderNotificationHelper.cancelAllAdminNotifications(this@MainActivity)
                scope.launch {
                    withContext(NonCancellable) {
                        try {
                            getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
                                .edit().clear().apply()
                        } catch (_: Throwable) {}
                        try {
                            CredentialManager.create(this@MainActivity)
                                .clearCredentialState(ClearCredentialStateRequest())
                        } catch (_: Throwable) {}
                    }
                    showCloudAuthFromGate = false
                    subscriptionVm.refreshAdminStatus()
                }
            }

            when {
                // Anti-Clone / Anti-APK-Sharing Guard: blocks Dual App, Parallel Space, repackaged or re-signed copies
                !integrityResult.allowed -> {
                    BackHandler { moveTaskToBack(true) }
                    MediCareProTheme(themeMode = uiState.settings.themeMode) {
                        CloneBlockedScreen(reason = integrityResult.reason)
                    }
                }
                // Standalone Admin Panel: shown ONLY and AUTOMATICALLY for verified subhashalase7@gmail.com
                isCloudAdmin -> {
                    val adminNotifPermLauncher = rememberLauncherForActivityResult(
                        contract = ActivityResultContracts.RequestPermission()
                    ) { granted ->
                        if (granted) {
                            pendingAdminOrders.forEach { pendingOrder ->
                                AdminOrderNotificationHelper.notifyPendingOrderForAdmin(
                                    context = this@MainActivity,
                                    order = pendingOrder,
                                    forceNotify = true
                                )
                            }
                        }
                    }
                    LaunchedEffect(lifecycleOwner) {
                        // Strict isolation: Admin Panel receives ONLY admin order alerts, never buyer/pharmacy alerts.
                        runCatching { InventoryAlertWorker.cancel(this@MainActivity) }
                        runCatching { ScheduledReportWorker.cancel(this@MainActivity) }
                        runCatching { SubscriptionReminderWorker.cancel(this@MainActivity) }
                        runCatching { BuyerOrderWatcherWorker.cancelWatcher(this@MainActivity) }
                        runCatching { NotificationCenterPreferences.cancelAllUserNotifications(this@MainActivity) }
                        runCatching { AdminOrderWatcherWorker.schedulePeriodic(this@MainActivity) }
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            lifecycleOwner.lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {}
                            delay(600L)
                            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                val granted = runCatching {
                                    ContextCompat.checkSelfPermission(
                                        this@MainActivity,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) == PackageManager.PERMISSION_GRANTED
                                }.getOrDefault(true)
                                if (!granted) {
                                    runCatching { adminNotifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                                }
                            }
                        }
                    }
                    LaunchedEffect(pendingAdminOrders) {
                        pendingAdminOrders.forEach { pendingOrder ->
                            AdminOrderNotificationHelper.notifyPendingOrderForAdmin(
                                context = this@MainActivity,
                                order = pendingOrder
                            )
                        }
                    }
                    BackHandler { moveTaskToBack(true) }
                    MediCareProTheme(themeMode = uiState.settings.themeMode) {
                        SubscriptionAdminScreen(
                            viewModel = subscriptionVm,
                            adminEmail = SubscriptionRepository.OWNER_ADMIN_EMAIL,
                            onSignOut = ::signOutAdmin
                        )
                    }
                }
                showCloudAuthFromGate -> {
                    BackHandler {
                        showCloudAuthFromGate = false
                        subscriptionVm.refreshAdminStatus()
                    }
                    MediCareProTheme(themeMode = uiState.settings.themeMode) {
                        Stage7CloudAuthScreen(
                            onBack = {
                                showCloudAuthFromGate = false
                                subscriptionVm.refreshAdminStatus()
                            },
                            onBeforeSignOut = {
                                subscriptionVm.prepareForCloudSignOut()
                            },
                            onAuthChanged = {
                                val signedIn = try {
                                    getSharedPreferences("medicare_cloud_auth_prefs", Context.MODE_PRIVATE)
                                        .getString("verified_email", null).isNullOrBlank().not()
                                } catch (_: Throwable) {
                                    false
                                }
                                if (signedIn) {
                                    manualTrialLogoutActive = false
                                    showCloudAuthFromGate = false
                                }
                                subscriptionVm.onCloudAuthChanged {
                                    if (signedIn) {
                                        manualTrialLogoutActive = false
                                        showCloudAuthFromGate = false
                                    }
                                }
                            }
                        )
                    }
                }
                // Self-hosted LicenseGate wraps the entire buyer app experience:
                // instant cached unlock, lifetime offline unlock, 72h recurring offline grace,
                // activation screen with mapped reason errors, and silent background re-verify.
                else -> {
                    MediCareProTheme(themeMode = uiState.settings.themeMode) {
                        LicenseGate(
                            viewModel = licenseVm,
                            onOpenAdminPanel = { showCloudAuthFromGate = true }
                        ) {
                            val buyerPermLauncher = rememberLauncherForActivityResult(
                                contract = ActivityResultContracts.RequestMultiplePermissions()
                            ) { results ->
                                if (results[Manifest.permission.POST_NOTIFICATIONS] == true) {
                                    subscriptionVm.refreshExpiryCheck()
                                }
                                if (results[Manifest.permission.ACCESS_COARSE_LOCATION] == true) {
                                    subscriptionVm.refreshTelemetrySnapshot("LOCATION_GRANTED")
                                }
                            }
                            LaunchedEffect(lifecycleOwner) {
                                runCatching { AdminOrderWatcherWorker.cancel(this@MainActivity) }
                                runCatching { InventoryAlertWorker.schedulePeriodic(this@MainActivity) }
                                runCatching { ScheduledReportWorker.schedulePeriodic(this@MainActivity) }
                                runCatching { SubscriptionReminderWorker.schedulePeriodic(this@MainActivity) }
                                val permPrefs = runCatching {
                                    getSharedPreferences("medicare_perm_prompts", Context.MODE_PRIVATE)
                                }.getOrNull()
                                val alreadyPrompted = runCatching {
                                    permPrefs?.getBoolean("prompted_buyer_perms", false) ?: true
                                }.getOrDefault(true)
                                if (permPrefs != null && !alreadyPrompted) {
                                    lifecycleOwner.lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {}
                                    delay(600L)
                                    if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                        val toRequest = mutableListOf<String>()
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                            runCatching {
                                                ContextCompat.checkSelfPermission(
                                                    this@MainActivity,
                                                    Manifest.permission.POST_NOTIFICATIONS
                                                ) != PackageManager.PERMISSION_GRANTED
                                            }.getOrDefault(false)
                                        ) {
                                            toRequest += Manifest.permission.POST_NOTIFICATIONS
                                        }
                                        if (runCatching { !DeviceTelemetryCollector.hasCoarseLocationPermission(this@MainActivity) }.getOrDefault(false)) {
                                            toRequest += Manifest.permission.ACCESS_COARSE_LOCATION
                                        }
                                        if (toRequest.isNotEmpty()) {
                                            val launched = runCatching {
                                                buyerPermLauncher.launch(toRequest.toTypedArray())
                                                true
                                            }.getOrDefault(false)
                                            if (launched) {
                                                runCatching { permPrefs.edit().putBoolean("prompted_buyer_perms", true).apply() }
                                            }
                                        } else {
                                            runCatching { permPrefs.edit().putBoolean("prompted_buyer_perms", true).apply() }
                                        }
                                    }
                                }
                            }
                            val billingVm: BillingViewModel = viewModel(
                                factory = BillingViewModel.Factory(
                                    app.repository,
                                    app.billingRepository,
                                    app.authManager
                                )
                            )
                            val purchaseVm: PurchaseViewModel = viewModel(
                                factory = PurchaseViewModel.Factory(
                                    app.purchaseRepository,
                                    app.repository,
                                    app.authManager
                                )
                            )
                            val stage4Vm: Stage4ViewModel = viewModel(
                                factory = Stage4ViewModel.Factory(
                                    app.stage4Repository,
                                    app.database,
                                    app.authManager,
                                    app.secureAttachmentStore,
                                    app.encryptedBackupManager
                                )
                            )
                            val stage5Vm: Stage5ViewModel = viewModel()
                            val stage7Vm: Stage7ViewModel = viewModel(
                                factory = Stage7ViewModel.Factory(
                                    app,
                                    app.multiBranchRepository,
                                    app.cloudSyncRepository,
                                    app.stage5Repository
                                )
                            )
                            val licenseUiState by licenseVm.uiState.collectAsStateWithLifecycle()
                            val licenseEntitlement = licenseUiState.entitlement
                            val staticSummaryText = remember(licenseEntitlement) {
                                when (licenseEntitlement) {
                                    is com.example.license.data.LicenseEntitlement.Unlocked -> {
                                        if (licenseEntitlement.plan == com.example.license.data.LicenseRepository.PLAN_LIFETIME) {
                                            "Lifetime License Active (Works Offline)"
                                        } else {
                                            "Recurring Plan • Expires: ${com.example.license.data.LicenseDateParser.formatReadableDate(licenseEntitlement.expiresAt)}"
                                        }
                                    }
                                    else -> "Self-Hosted License Required"
                                }
                            }
                            MediCareApp(
                                viewModel = vm,
                                billingViewModel = billingVm,
                                purchaseViewModel = purchaseVm,
                                stage4ViewModel = stage4Vm,
                                stage5ViewModel = stage5Vm,
                                stage7ViewModel = stage7Vm,
                                subscriptionSummaryText = staticSummaryText,
                                autoRenewEnabled = subState?.autoRenewEnabled ?: true,
                                onToggleAutoRenew = subscriptionVm::toggleAutoRenew,
                                showCustomerLogout = true,
                                onLogoutCustomer = {
                                    runCatching { app.googleDriveDatabaseManager.disconnect() }
                                    licenseVm.deactivateLicense()
                                    subscriptionVm.logoutCustomer()
                                },
                                subscriptionViewModel = subscriptionVm,
                                isReadOnly = false
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineBlockScreen(onRetry: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .testTag("offline_error_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.4f)
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = "Offline",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = "Internet Connection Required",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "MediCare Pro requires an active internet connection to authenticate and verify your cloud license. Please connect to Wi-Fi or mobile data to use the app.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = onRetry,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("retry_internet_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Check Connection & Retry")
                    }
                }
            }
        }
    }
}

@Composable
private fun LicenseDeniedScreen(
    reason: String,
    detail: String,
    canPurchasePlan: Boolean = false,
    prefillEmail: String = "",
    prefillLoginId: String = "",
    onVerifyLinkedDetails: ((email: String, loginId: String, code18: String, onComplete: (Boolean, String?) -> Unit) -> Unit)? = null,
    onViewPlans: (() -> Unit)? = null,
    onRetry: () -> Unit,
    onSignOut: () -> Unit
) {
    val showQuotaVerifyForm = onVerifyLinkedDetails != null && (
        reason == SubscriptionRepository.QUOTA_FALLBACK_REASON ||
            (reason == "Verification Error" && SubscriptionRepository.isQuotaExceededMessage(detail))
        )
    var verifyEmail by remember(prefillEmail) { mutableStateOf(prefillEmail) }
    var verifyLoginId by remember(prefillLoginId) { mutableStateOf(prefillLoginId) }
    var verifyCode18 by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var verifyError by remember { mutableStateOf<String?>(null) }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .testTag("license_denied_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.35f)
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = if (showQuotaVerifyForm) Icons.Default.VerifiedUser else Icons.Default.Lock,
                        contentDescription = if (showQuotaVerifyForm) "Verify License Online" else "Access Denied",
                        tint = if (showQuotaVerifyForm) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(56.dp)
                    )
                    Text(
                        text = reason,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = if (showQuotaVerifyForm) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    if (showQuotaVerifyForm && onVerifyLinkedDetails != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        OutlinedTextField(
                            value = verifyEmail,
                            onValueChange = {
                                verifyEmail = it
                                verifyError = null
                            },
                            label = { Text("Linked Google Email") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quota_verify_email_input")
                        )
                        OutlinedTextField(
                            value = verifyLoginId,
                            onValueChange = {
                                verifyLoginId = it.uppercase()
                                verifyError = null
                            },
                            label = { Text("Login ID (e.g., MCP-XXXXXX)") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quota_verify_login_id_input")
                        )
                        OutlinedTextField(
                            value = verifyCode18,
                            onValueChange = { input ->
                                val digits = input.filter { it.isDigit() }.take(18)
                                verifyCode18 = SubscriptionEngine.format18DigitCode(digits)
                                verifyError = null
                            },
                            label = { Text("18-Digit Unlock Code") },
                            placeholder = { Text("000000-000000-000000") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("quota_verify_code_input")
                        )
                        verifyError?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("quota_verify_error_text")
                            )
                        }
                        Button(
                            onClick = {
                                isVerifying = true
                                verifyError = null
                                onVerifyLinkedDetails(
                                    verifyEmail,
                                    verifyLoginId,
                                    verifyCode18
                                ) { success, errorMsg ->
                                    isVerifying = false
                                    if (!success) {
                                        verifyError = errorMsg ?: "Verification failed. Please check your details."
                                    }
                                }
                            },
                            enabled = !isVerifying &&
                                verifyEmail.isNotBlank() &&
                                verifyLoginId.isNotBlank() &&
                                verifyCode18.count { it.isDigit() } == 18,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("quota_verify_linked_btn")
                        ) {
                            if (isVerifying) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Verifying Online...")
                            } else {
                                Icon(Icons.Default.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.size(8.dp))
                                Text("Verify Online", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    if (canPurchasePlan && onViewPlans != null) {
                        Button(
                            onClick = onViewPlans,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("denied_view_plans_btn")
                        ) {
                            Text("Choose Subscription Plan & Order", fontWeight = FontWeight.Bold)
                        }
                    }
                    if (showQuotaVerifyForm) {
                        OutlinedButton(
                            onClick = onRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("retry_license_verification_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Retry Cloud Verification")
                        }
                    } else {
                        Button(
                            onClick = onRetry,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("retry_license_verification_btn")
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(8.dp))
                            Text("Retry Verification")
                        }
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("switch_account_btn")
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("Sign Out / Switch Account")
                    }
                }
            }
        }
    }
}

@Composable
private fun CloneBlockedScreen(reason: String) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 480.dp)
                    .testTag("clone_blocked_card"),
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.45f)
                )
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Blocked",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "App Cloning & Sharing Blocked",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = reason.ifBlank {
                            "MediCare Pro cannot run inside Dual App / Cloner environments or as a copied APK."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}


