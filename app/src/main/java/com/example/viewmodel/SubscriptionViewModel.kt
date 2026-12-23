package com.example.viewmodel

import android.content.Context
import android.net.Uri
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.ActivationCodeEntity
import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.local.BillingAuditLogEntity
import com.example.data.local.BillingAuthManager
import com.example.data.local.BillingConfigEntity
import com.example.data.local.SubscriptionOrderEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.repository.AppUpdateDownloadState
import com.example.data.repository.AppUpdateInfo
import com.example.data.repository.AppUpdateManager
import com.example.data.repository.IssuedUnlockCodeResult
import com.example.data.repository.SubscriptionRepository
import com.example.domain.BuyerVerificationOutcome
import com.example.domain.IssuedLoginCredentials
import com.example.domain.SubscriptionEngine
import com.example.utils.NetworkChecker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable

import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class SubscriptionViewModel(
    private val repository: SubscriptionRepository,
    private val authManager: BillingAuthManager
) : ViewModel() {

    val config: StateFlow<BillingConfigEntity?> = repository.configFlow
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val allPlans: StateFlow<List<SubscriptionPlanEntity>> = repository.allPlansFlow
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val enabledPlans: StateFlow<List<SubscriptionPlanEntity>> = repository.enabledPlansFlow
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val orders: StateFlow<List<SubscriptionOrderEntity>> = repository.ordersFlow
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activationCodes: StateFlow<List<ActivationCodeEntity>> = repository.codesFlow
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val appState: StateFlow<AppSubscriptionStateEntity?> = repository.appStateFlow
        .catch { emit(null) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val auditLogs: StateFlow<List<BillingAuditLogEntity>> = repository.auditLogsFlow
        .catch { emit(emptyList()) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isInitialized = MutableStateFlow(false)
    val isInitialized: StateFlow<Boolean> = _isInitialized.asStateFlow()

    private val _isCloudAdmin = MutableStateFlow(false)
    val isCloudAdmin: StateFlow<Boolean> = _isCloudAdmin.asStateFlow()

    private val _cloudUserEmail = MutableStateFlow<String?>(repository.currentCloudEmail())
    val cloudUserEmail: StateFlow<String?> = _cloudUserEmail.asStateFlow()

    private val _isCloudSignedIn = MutableStateFlow(repository.isCloudSignedIn())
    val isCloudSignedIn: StateFlow<Boolean> = _isCloudSignedIn.asStateFlow()

    private val _activeOrder = MutableStateFlow<SubscriptionOrderEntity?>(null)
    val activeOrder: StateFlow<SubscriptionOrderEntity?> = _activeOrder.asStateFlow()

    private val _lastIssuedCode = MutableStateFlow<IssuedUnlockCodeResult?>(null)
    val lastIssuedCode: StateFlow<IssuedUnlockCodeResult?> = _lastIssuedCode.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _isTrialStatusChecking = MutableStateFlow(false)
    val isTrialStatusChecking: StateFlow<Boolean> = _isTrialStatusChecking.asStateFlow()

    private val _deviceTelemetryList = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val deviceTelemetryList: StateFlow<List<Map<String, Any>>> = _deviceTelemetryList.asStateFlow()

    private val _customerLoginsList = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val customerLoginsList: StateFlow<List<Map<String, Any>>> = _customerLoginsList.asStateFlow()

    private val _recoveryVaultList = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val recoveryVaultList: StateFlow<List<Map<String, Any>>> = _recoveryVaultList.asStateFlow()

    private val _expiryNotificationsList = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val expiryNotificationsList: StateFlow<List<Map<String, Any>>> = _expiryNotificationsList.asStateFlow()

    private val _userActivityList = MutableStateFlow<List<Map<String, Any>>>(emptyList())
    val userActivityList: StateFlow<List<Map<String, Any>>> = _userActivityList.asStateFlow()

    private val _pendingConfirmationOrders = MutableStateFlow<List<SubscriptionOrderEntity>>(emptyList())
    val pendingConfirmationOrders: StateFlow<List<SubscriptionOrderEntity>> = _pendingConfirmationOrders.asStateFlow()

    private val _adminSyncError = MutableStateFlow<String?>(null)
    val adminSyncError: StateFlow<String?> = _adminSyncError.asStateFlow()

    private val _adminLastSyncAtMillis = MutableStateFlow(0L)
    val adminLastSyncAtMillis: StateFlow<Long> = _adminLastSyncAtMillis.asStateFlow()

    private val _adminListenerActive = MutableStateFlow(false)
    val adminListenerActive: StateFlow<Boolean> = _adminListenerActive.asStateFlow()

    private val _orderConfirmationDialogVisible = MutableStateFlow(false)
    val orderConfirmationDialogVisible: StateFlow<Boolean> = _orderConfirmationDialogVisible.asStateFlow()

    private val _orderDraftName = MutableStateFlow("")
    val orderDraftName: StateFlow<String> = _orderDraftName.asStateFlow()

    private val _orderDraftPhone = MutableStateFlow("")
    val orderDraftPhone: StateFlow<String> = _orderDraftPhone.asStateFlow()

    private val _orderDraftAddress = MutableStateFlow("")
    val orderDraftAddress: StateFlow<String> = _orderDraftAddress.asStateFlow()

    private val _orderDraftEmail = MutableStateFlow(repository.currentCloudEmail().orEmpty())
    val orderDraftEmail: StateFlow<String> = _orderDraftEmail.asStateFlow()

    private var activeOrderListener: AutoCloseable? = null
    private var adminOrdersListener: AutoCloseable? = null
    private var buyerDeviceListener: AutoCloseable? = null
    private var buyerLoginListener: AutoCloseable? = null
    private var buyerListenerLoginId: String = ""

    private val _deviceResetCounter = MutableStateFlow(0)
    val deviceResetCounter: StateFlow<Int> = _deviceResetCounter.asStateFlow()

    val pendingLoginCredentials: StateFlow<IssuedLoginCredentials?> = repository.pendingCredentials

    private val _requiresCustomerLogin = MutableStateFlow(repository.hasActiveLoginRequirement())
    val requiresCustomerLogin: StateFlow<Boolean> = _requiresCustomerLogin.asStateFlow()

    val customerLoginId: String get() = repository.getStoredLoginId()
    val customerPhone: String get() = repository.getStoredCustomerPhone()

    private val _isInternetOnline = MutableStateFlow(repository.isInternetConnected())
    val isInternetOnline: StateFlow<Boolean> = _isInternetOnline.asStateFlow()

    private val _buyerVerificationOutcome = MutableStateFlow<BuyerVerificationOutcome>(BuyerVerificationOutcome.Idle)
    val buyerVerificationOutcome: StateFlow<BuyerVerificationOutcome> = _buyerVerificationOutcome.asStateFlow()
    private val verificationInFlight = java.util.concurrent.atomic.AtomicBoolean(false)

    private val appUpdateManager = AppUpdateManager(
        context = repository.appContext
    )
    private var appUpdateListener: AutoCloseable? = null

    private val _latestAppUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val latestAppUpdate: StateFlow<AppUpdateInfo?> = _latestAppUpdate.asStateFlow()

    private val _uploadedAppUpdates = MutableStateFlow<List<AppUpdateInfo>>(emptyList())
    val uploadedAppUpdates: StateFlow<List<AppUpdateInfo>> = _uploadedAppUpdates.asStateFlow()

    private val _visibleBuyerAppUpdate = MutableStateFlow<AppUpdateInfo?>(null)
    val visibleBuyerAppUpdate: StateFlow<AppUpdateInfo?> = _visibleBuyerAppUpdate.asStateFlow()

    private val _buyerUpdateState = MutableStateFlow<AppUpdateDownloadState?>(null)
    val buyerUpdateState: StateFlow<AppUpdateDownloadState?> = _buyerUpdateState.asStateFlow()

    private val _isApkUploading = MutableStateFlow(false)
    val isApkUploading: StateFlow<Boolean> = _isApkUploading.asStateFlow()

    private val _apkUploadProgress = MutableStateFlow<Int?>(null)
    val apkUploadProgress: StateFlow<Int?> = _apkUploadProgress.asStateFlow()

    private val _apkUploadStatusText = MutableStateFlow("")
    val apkUploadStatusText: StateFlow<String> = _apkUploadStatusText.asStateFlow()

    private val _apkUploadError = MutableStateFlow<String?>(null)
    val apkUploadError: StateFlow<String?> = _apkUploadError.asStateFlow()

    private var apkUploadJob: Job? = null
    private var apkDownloadJob: Job? = null

    private val _nowTickMillis = MutableStateFlow(System.currentTimeMillis())
    val nowTickMillis: StateFlow<Long> = _nowTickMillis.asStateFlow()



    init {
        startObservingAppUpdate()
        // Continuous connectivity observer
        viewModelScope.launch {
            repository.observeConnectivity().collect { online ->
                _isInternetOnline.value = online
                if (online) {
                    if (!_isCloudAdmin.value) {
                        triggerAutomaticBuyerVerification(silent = hasActiveBuyerSessionNow())
                    }
                } else {
                    _buyerVerificationOutcome.value = BuyerVerificationOutcome.Offline(
                        "Active internet connection required to verify your license."
                    )
                }
            }
        }

        // Phase 1: Instant local-first startup (never blocked by network).
        viewModelScope.launch {

            var trackedBuyerRef = ""
            try {
                withContext(Dispatchers.IO) {
                    try {
                        repository.ensureSeeded()
                    } catch (_: Throwable) {
                    }
                    try {
                        repository.checkExpiryAndAutoLock()
                    } catch (_: Throwable) {
                    }
                    _requiresCustomerLogin.value = try {
                        repository.hasActiveLoginRequirement()
                    } catch (_: Throwable) {
                        false
                    }
                    val orderWasReset = try {
                        repository.ensureOrderCopyFreshForSession()
                    } catch (_: Throwable) {
                        false
                    }
                    if (orderWasReset) {
                        resetLocalGeneratedOrderUiState(clearDraftEmail = false)
                        trackedBuyerRef = ""
                    } else {
                        trackedBuyerRef = try {
                            repository.getActiveBuyerOrderRef()
                        } catch (_: Throwable) {
                            ""
                        }
                        if (trackedBuyerRef.isNotBlank()) {
                            val localOrder = try {
                                repository.getOrderByRefOnce(trackedBuyerRef)
                            } catch (_: Throwable) {
                                null
                            }
                            if (localOrder != null && localOrder.status != "UNLOCKED") {
                                _activeOrder.value = localOrder
                                if (localOrder.status in listOf("PENDING_PAYMENT", "CONFIRMED_FOR_PAYMENT", "REJECTED")) {
                                    _orderConfirmationDialogVisible.value = true
                                }
                            }
                        }
                    }
                }
            } finally {
                // Always unblock the UI immediately after local initialization.
                _isInitialized.value = true
            }

            // Phase 2: Non-blocking background cloud sync with strict per-call timeouts.
            _activeOrder.value?.let { localActive ->
                startObservingActiveOrder(localActive.orderRef)
            }
            launch(Dispatchers.IO) {
                runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.syncCatalogFromCloud() }
                val kickedAtStartup = runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.checkCloudRevocationAndAutoLock() } == true
                if (kickedAtStartup) {
                    handleDeviceRemovedReset()
                    return@launch
                }
                runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.syncLocalLicenseToCloudBestEffort() }
                val restoreSummary = runCloudStep(CLOUD_OP_TIMEOUT_MS) {
                    repository.restoreLicenseSummaryFromCloud().getOrNull()
                }
                try { repository.checkExpiryAndAutoLock() } catch (_: Throwable) {}
                runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.checkAndSendExpiryReminderIfEligible() }
                _requiresCustomerLogin.value = try {
                    repository.hasActiveLoginRequirement()
                } catch (_: Throwable) {
                    _requiresCustomerLogin.value
                }
                if (restoreSummary != null) {
                    if (restoreSummary.unlocked && restoreSummary.isFreeTrial) {
                        _statusMessage.value = null
                    } else if (!restoreSummary.message.isNullOrBlank()) {
                        if (restoreSummary.unlocked) {
                            _statusMessage.value = restoreSummary.message
                        } else if (restoreSummary.isExpired) {
                            _errorMessage.value = restoreSummary.message
                        }
                    }
                }
                if (trackedBuyerRef.isNotBlank()) {
                    val refreshedOrder = runCloudStep(CLOUD_OP_TIMEOUT_MS) {
                        repository.refreshTrackedActiveBuyerOrderFromCloud()
                    }
                    if (refreshedOrder != null && refreshedOrder.status != "UNLOCKED") {
                        _activeOrder.value = refreshedOrder
                        startObservingActiveOrder(refreshedOrder.orderRef)
                        if (refreshedOrder.status in listOf("PENDING_PAYMENT", "CONFIRMED_FOR_PAYMENT", "REJECTED")) {
                            _orderConfirmationDialogVisible.value = true
                        }
                    }
                }
                runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.captureAndUploadDeviceTelemetry("APP_OPEN") }
                withContext(Dispatchers.Main) { updateBuyerRemovalListeners() }
                runCloudStep(CLOUD_OP_TIMEOUT_MS) {
                    repository.logUserActivity("APP_OPEN", "App", "Opened MediCare Pro")
                }
            }

            // Live 1-second countdown ticker + fast 3s pending-order poll + auto-lock expiry & cloud revocation check
            launch {
                var ticks = 0
                var pollTicks = 0
                while (isActive) {
                    delay(1_000L)
                    val now = System.currentTimeMillis()
                    _nowTickMillis.value = now
                    ticks++
                    pollTicks++

                    // Instant auto-logout when plan expires or free trial ends
                    val currentSubState = appState.value
                    if (currentSubState != null &&
                        currentSubState.isUnlocked &&
                        !currentSubState.isLifetime &&
                        currentSubState.expiresAtMillis > 0L &&
                        currentSubState.expiresAtMillis <= now
                    ) {
                        val wasTrial = currentSubState.isFreeTrial
                        withContext(Dispatchers.IO) {
                            try { repository.checkExpiryAndAutoLock(now) } catch (_: Throwable) {}
                            try { repository.logoutCustomer() } catch (_: Throwable) {}
                        }
                        _requiresCustomerLogin.value = if (wasTrial) false else repository.hasActiveLoginRequirement()
                        _statusMessage.value = null
                        _errorMessage.value = if (wasTrial) {
                            "Your free trial has ended. Please choose a plan to continue."
                        } else {
                            "Your plan has expired. You have been logged out automatically."
                        }
                    }

                    val tracked = _activeOrder.value
                    if (pollTicks >= 3 && _isCloudAdmin.value) {
                        pollTicks = 0
                        if (adminOrdersListener == null) {
                            updateAdminOrderListener(true)
                        }
                        withContext(Dispatchers.IO) {
                            val result = runCloudStep(CLOUD_POLL_TIMEOUT_MS) {
                                repository.syncOrdersFromCloudForAdmin()
                            }
                            if (result != null) {
                                result
                                    .onSuccess { list -> handleAdminOrdersSynced(list) }
                                    .onFailure { err -> handleAdminOrdersSyncError(err) }
                            }
                        }
                    } else if (pollTicks >= 3 && tracked != null && SubscriptionEngine.isIncomingOrderStatus(tracked.status)) {
                        pollTicks = 0
                        val refreshed = withContext(Dispatchers.IO) {
                            if (!repository.isOrderCloudSynced(tracked.orderRef)) {
                                runCloudStep(CLOUD_POLL_TIMEOUT_MS) {
                                    repository.ensureOrderUploadedToCloud(tracked)
                                }
                            }
                            runCloudStep(CLOUD_POLL_TIMEOUT_MS) {
                                repository.refreshTrackedActiveBuyerOrderFromCloud()
                            }
                        }
                        if (refreshed != null &&
                            (refreshed.status != tracked.status || refreshed.updatedAt != tracked.updatedAt)
                        ) {
                            _activeOrder.value = refreshed
                            val statusUpper = refreshed.status.uppercase()
                            if (statusUpper == "REJECTED" || statusUpper == "DENIED") {
                                _orderConfirmationDialogVisible.value = true
                                if (!_isCloudAdmin.value) {
                                    withContext(Dispatchers.IO) {
                                        try { repository.logoutCustomer() } catch (_: Throwable) {}
                                    }
                                    _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
                                    _errorMessage.value = "Admin denied your order approval. You have been logged out automatically."
                                }
                            } else if (statusUpper == "CONFIRMED_FOR_PAYMENT") {
                                _orderConfirmationDialogVisible.value = true
                            }
                        }
                    } else if (pollTicks >= 3) {
                        pollTicks = 0
                    }
                    if (ticks >= 5) {
                        ticks = 0
                        val revokedOrRemoved = withContext(Dispatchers.IO) {
                            val kicked = runCloudStep(CLOUD_POLL_TIMEOUT_MS) {
                                repository.checkCloudRevocationAndAutoLock()
                            } == true
                            try { repository.checkExpiryAndAutoLock() } catch (_: Throwable) {}
                            kicked
                        }
                        if (revokedOrRemoved) {
                            handleDeviceRemovedReset()
                        } else {
                            _requiresCustomerLogin.value = try {
                                repository.hasActiveLoginRequirement()
                            } catch (_: Throwable) {
                                _requiresCustomerLogin.value
                            }
                        }
                    }
                }
            }
        }
        refreshAdminStatus()
    }

    fun forceMarkInitializedIfNeeded() {
        if (!_isInitialized.value) {
            _isInitialized.value = true
        }
    }

    private suspend fun <T> runCloudStep(timeoutMs: Long, block: suspend () -> T): T? {
        return try {
            withTimeoutOrNull(timeoutMs) { block() }
        } catch (_: Throwable) {
            null
        }
    }

    fun currentDeviceId(): String = repository.currentDeviceId()

    fun refreshDeviceTelemetry() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.fetchAllDeviceTelemetryForAdmin()
                .onSuccess { _deviceTelemetryList.value = it }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load device telemetry." }
            _isBusy.value = false
        }
    }

    fun refreshCustomerLogins() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.fetchAllCustomerLoginsForAdmin()
                .onSuccess { _customerLoginsList.value = it }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load activated accounts." }
            _isBusy.value = false
        }
    }

    fun refreshRecoveryVault() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.fetchAdminRecoveryVault()
                .onSuccess { _recoveryVaultList.value = it }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load recovery vault." }
            _isBusy.value = false
        }
    }

    fun refreshExpiryNotifications() {
        viewModelScope.launch {
            repository.fetchExpiryNotificationsForAdmin()
                .onSuccess { _expiryNotificationsList.value = it }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load expiry alerts." }
        }
    }

    fun refreshUserActivityLogs() {
        viewModelScope.launch {
            _isBusy.value = true
            repository.fetchUserActivityLogsForAdmin()
                .onSuccess { _userActivityList.value = it }
                .onFailure { _errorMessage.value = it.message ?: "Failed to load 2-day user activity logs." }
            _isBusy.value = false
        }
    }

    fun logActivity(eventType: String, screenName: String = "", summary: String) {
        viewModelScope.launch {
            runCatching { repository.logUserActivity(eventType, screenName, summary) }
        }
    }

    fun refreshTelemetrySnapshot(triggerEvent: String = "PERMISSION_UPDATED") {
        viewModelScope.launch {
            runCatching { repository.captureAndUploadDeviceTelemetry(triggerEvent) }
        }
    }

    fun markExpiryNotificationSent(notifId: String) {
        viewModelScope.launch {
            repository.markExpiryNotificationSent(notifId)
                .onSuccess {
                    _expiryNotificationsList.value = _expiryNotificationsList.value.map { entry ->
                        if (entry["notifId"]?.toString() == notifId) entry.toMutableMap().apply { put("status", "SENT") } else entry
                    }
                    _statusMessage.value = "Expiry alert marked as sent."
                }
                .onFailure { _errorMessage.value = it.message ?: "Failed to update alert status." }
        }
    }

    fun removeCustomerAccount(accountEntry: Map<String, Any>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.removeCustomerAccount(accountEntry)
                .onSuccess { summary ->
                    _customerLoginsList.value = _customerLoginsList.value.filterNot {
                        it["loginId"]?.toString().equals(summary.loginId, ignoreCase = true)
                    }
                    _activeOrder.value = null
                    _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
                    _statusMessage.value = buildString {
                        append("Account ${summary.loginId} permanently removed. ")
                        append("Login credentials and ${summary.revokedCodeCount} activation code(s) are blocked permanently.")
                    }
                    refreshCustomerLogins()
                    refreshDeviceTelemetry()
                    refreshRecoveryVault()
                    onDone()
                }
                .onFailure {
                    _errorMessage.value = it.message ?: "Failed to remove account."
                }
            _isBusy.value = false
        }
    }

    fun removeRecoveryVaultEntry(entry: Map<String, Any>, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.removeRecoveryVaultEntry(entry)
                .onSuccess { deletedRecordId ->
                    _recoveryVaultList.value = _recoveryVaultList.value.filterNot {
                        it["recordId"]?.toString() == deletedRecordId
                    }
                    _statusMessage.value = "Recovered credential record removed permanently."
                    refreshRecoveryVault()
                    onDone()
                }
                .onFailure {
                    _errorMessage.value = it.message ?: "Failed to remove recovered credential record."
                }
            _isBusy.value = false
        }
    }

    fun isOnline(): Boolean = repository.isInternetConnected()

    fun onCloudAuthChanged(onResult: (Boolean) -> Unit = {}) {
        val signedInNow = repository.isCloudSignedIn()
        _isCloudSignedIn.value = signedInNow
        val email = repository.currentCloudEmail()
        _cloudUserEmail.value = email
        if (!email.isNullOrBlank() && _orderDraftEmail.value.isBlank()) {
            _orderDraftEmail.value = email
        }
        if (!signedInNow) {
            _isCloudAdmin.value = false
            updateAdminOrderListener(false)
            removeBuyerRemovalListeners()
            _buyerVerificationOutcome.value = BuyerVerificationOutcome.NeedsCloudAuth(
                "Please sign in with your Google account to verify your cloud license."
            )
            _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
            onResult(false)
            return
        }
        repository.checkIfAdmin { admin ->
            _isCloudAdmin.value = admin
            updateAdminOrderListener(admin)
            // Immediately unblock caller UI navigation
            onResult(admin)
            if (!admin) {
                viewModelScope.launch {
                    _isTrialStatusChecking.value = true
                    try {
                        withContext(Dispatchers.IO) {
                            val emailConflict = runCloudStep(AUTH_SYNC_TIMEOUT_MS) {
                                repository.checkSingleDeviceEmailConflict()
                            }
                            if (!emailConflict.isNullOrBlank()) {
                                withContext(NonCancellable) {
                                    runCatching { SubscriptionRepository.clearCachedCloudUserEmails(repository.appContext) }
                                    runCatching { repository.markLocalSessionSignedOut() }
                                    runCatching {
                                        CredentialManager.create(repository.appContext)
                                            .clearCredentialState(ClearCredentialStateRequest())
                                    }
                                }
                                _isCloudSignedIn.value = false
                                _cloudUserEmail.value = null
                                _buyerVerificationOutcome.value = BuyerVerificationOutcome.Denied(
                                    reason = "Session Active Elsewhere",
                                    detail = emailConflict,
                                    canPurchasePlan = false
                                )
                                _statusMessage.value = null
                                _errorMessage.value = emailConflict
                                return@withContext
                            }
                            runCloudStep(AUTH_SYNC_TIMEOUT_MS) { repository.syncCatalogFromCloud() }
                            val kickedOnAuth = runCloudStep(AUTH_SYNC_TIMEOUT_MS) { repository.checkCloudRevocationAndAutoLock() } == true
                            if (kickedOnAuth) {
                                handleDeviceRemovedReset()
                                return@withContext
                            }
                            runCloudStep(AUTH_SYNC_TIMEOUT_MS) { repository.syncLocalLicenseToCloudBestEffort() }
                            runCloudStep(AUTH_SYNC_TIMEOUT_MS) { repository.syncPendingLocalOrdersToCloudBestEffort() }
                            val summary = runCloudStep(AUTH_SYNC_TIMEOUT_MS) {
                                repository.restoreLicenseSummaryFromCloud(allowInstantCloudLogin = true).getOrNull()
                            }
                            try { repository.checkExpiryAndAutoLock() } catch (_: Throwable) {}
                            runCloudStep(AUTH_SYNC_TIMEOUT_MS) { repository.checkAndSendExpiryReminderIfEligible() }
                            _requiresCustomerLogin.value = try {
                                repository.hasActiveLoginRequirement()
                            } catch (_: Throwable) {
                                _requiresCustomerLogin.value
                            }
                            if (repository.isCloudSignedIn()) {
                                withContext(Dispatchers.Main) { updateBuyerRemovalListeners() }
                                runCloudStep(AUTH_SYNC_TIMEOUT_MS) {
                                    repository.logUserActivity(
                                        eventType = "CLOUD_SIGN_IN",
                                        screenName = "CloudAuth",
                                        summary = "Google Cloud Sign-In (${repository.currentCloudEmail().orEmpty().ifBlank { "user" }})"
                                    )
                                }
                            }
                            if (summary != null) {
                                if (summary.unlocked && summary.isFreeTrial) {
                                    _statusMessage.value = null
                                } else if (!summary.message.isNullOrBlank()) {
                                    if (summary.unlocked) {
                                        _statusMessage.value = summary.message
                                    } else if (summary.isExpired || summary.blockedByDeviceName.isNotBlank()) {
                                        _errorMessage.value = summary.message
                                    } else {
                                        _statusMessage.value = summary.message
                                    }
                                }
                            }
                            val resolvedEmail = repository.currentCloudEmail()
                            if (!resolvedEmail.isNullOrBlank()) {
                                _cloudUserEmail.value = resolvedEmail
                                if (_orderDraftEmail.value.isBlank()) {
                                    _orderDraftEmail.value = resolvedEmail
                                }
                            }
                        }
                    } finally {
                        _isTrialStatusChecking.value = false
                    }
                }
            } else {
                removeBuyerRemovalListeners()
                clearStaleBuyerLogoutBannerForAdmin()
                refreshCustomerLogins()
                refreshRecoveryVault()
                refreshExpiryNotifications()
                refreshUserActivityLogs()
                refreshDeviceTelemetry()
                refreshOrdersFromCloud()
            }
        }
    }

    fun refreshAdminStatus(onResult: (Boolean) -> Unit = {}) {
        _isCloudSignedIn.value = repository.isCloudSignedIn()
        val email = repository.currentCloudEmail()
        _cloudUserEmail.value = email
        if (!email.isNullOrBlank() && _orderDraftEmail.value.isBlank()) {
            _orderDraftEmail.value = email
        }
        repository.checkIfAdmin { admin ->
            _isCloudAdmin.value = admin
            updateAdminOrderListener(admin)
            startObservingAppUpdate()
            if (admin) {
                removeBuyerRemovalListeners()
                clearStaleBuyerLogoutBannerForAdmin()
            } else {
                updateBuyerRemovalListeners()
                if (_isInternetOnline.value) {
                    triggerAutomaticBuyerVerification(silent = hasActiveBuyerSessionNow())
                }
            }
            onResult(admin)
        }
    }

    private fun hasActiveBuyerSessionNow(): Boolean =
        _buyerVerificationOutcome.value is BuyerVerificationOutcome.Valid ||
            appState.value?.isUnlocked == true ||
            repository.hasLocallyActiveBuyerLicense()

    fun unblockStuckVerificationIfNeeded() {
        if (_buyerVerificationOutcome.value !is BuyerVerificationOutcome.Checking) return
        verificationInFlight.set(false)
        if (!repository.isInternetConnected()) {
            _isInternetOnline.value = false
            _buyerVerificationOutcome.value = BuyerVerificationOutcome.Offline(
                "Active internet connection required to verify your license."
            )
            return
        }
        viewModelScope.launch {
            val fallback = withContext(Dispatchers.IO) {
                repository.tryVerifyQuotaFallbackAutomatically()
            }
            _buyerVerificationOutcome.value = fallback ?: BuyerVerificationOutcome.Denied(
                reason = SubscriptionRepository.QUOTA_FALLBACK_REASON,
                detail = "Cloud license check took too long. Verify online using your linked Email, Login ID, and 18-digit unlock code.",
                canPurchasePlan = false
            )
        }
    }

    fun triggerAutomaticBuyerVerification(silent: Boolean = false) {
        if (_isCloudAdmin.value) return
        if (!verificationInFlight.compareAndSet(false, true)) return
        viewModelScope.launch {
            try {
                if (!repository.isInternetConnected()) {
                    _isInternetOnline.value = false
                    _buyerVerificationOutcome.value = BuyerVerificationOutcome.Offline(
                        "Active internet connection required to verify your license."
                    )
                    return@launch
                }
                _isInternetOnline.value = true
                if (!repository.isCloudSignedIn()) {
                    _buyerVerificationOutcome.value = BuyerVerificationOutcome.NeedsCloudAuth(
                        "Please sign in with your Google account to verify your cloud license."
                    )
                    return@launch
                }
                val alreadyActive = hasActiveBuyerSessionNow()
                val runSilently = silent || alreadyActive
                if (!runSilently) {
                    _buyerVerificationOutcome.value = BuyerVerificationOutcome.Checking
                }
                val outcome = withContext(Dispatchers.IO) {
                    kotlinx.coroutines.withTimeoutOrNull(BUYER_VERIFY_HARD_TIMEOUT_MS) {
                        repository.verifyBuyerLicenseAutomatically()
                    } ?: repository.tryVerifyQuotaFallbackAutomatically()
                        ?: BuyerVerificationOutcome.Denied(
                            reason = SubscriptionRepository.QUOTA_FALLBACK_REASON,
                            detail = "Cloud license check timed out. Verify online using your linked Email, Login ID, and 18-digit unlock code.",
                            canPurchasePlan = false
                        )
                }
                if (runSilently &&
                    outcome is BuyerVerificationOutcome.Denied &&
                    (outcome.reason == "Verification Error" ||
                        outcome.reason == SubscriptionRepository.QUOTA_FALLBACK_REASON) &&
                    alreadyActive
                ) {
                    // Preserve the buyer's active page on transient background verification or quota hiccups
                    return@launch
                }
                _buyerVerificationOutcome.value = outcome
                if (outcome is BuyerVerificationOutcome.Valid) {
                    if (!runSilently) {
                        _statusMessage.value = null
                        _errorMessage.value = null
                    }
                } else if (outcome is BuyerVerificationOutcome.Denied) {
                    if (outcome.reason == "Session Active Elsewhere") {
                        withContext(NonCancellable) {
                            runCatching { SubscriptionRepository.clearCachedCloudUserEmails(repository.appContext) }
                            runCatching { repository.markLocalSessionSignedOut() }
                            runCatching {
                                CredentialManager.create(repository.appContext)
                                    .clearCredentialState(ClearCredentialStateRequest())
                            }
                        }
                        _isCloudSignedIn.value = false
                        _cloudUserEmail.value = null
                    }
                    if (!runSilently || outcome.reason != "No License Found") {
                        _errorMessage.value = "${outcome.reason}: ${outcome.detail}"
                    }
                }
            } finally {
                verificationInFlight.set(false)
            }
        }
    }

    fun getLinkedEmailForQuotaVerification(): String =
        _cloudUserEmail.value?.takeIf { it.isNotBlank() } ?: repository.getStoredCustomerEmail()

    fun getLinkedLoginIdForQuotaVerification(): String = repository.getStoredLoginId()

    fun verifyWithLinkedDetailsOnQuota(
        email: String,
        loginId: String,
        code18: String,
        onComplete: (success: Boolean, errorMessage: String?) -> Unit = { _, _ -> }
    ) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                repository.verifyLicenseViaLinkedBuyerDetails(
                    enteredEmail = email,
                    enteredLoginId = loginId,
                    enteredCode18 = code18
                )
            }
            result.onSuccess { valid ->
                _statusMessage.value = valid.message
                _errorMessage.value = null
                _buyerVerificationOutcome.value = valid
                onComplete(true, null)
            }.onFailure { err ->
                val msg = err.message ?: "Unable to verify license details online."
                _errorMessage.value = msg
                onComplete(false, msg)
            }
        }
    }

    fun recheckInternetAndLicense(silent: Boolean = false) {
        val online = repository.isInternetConnected()
        _isInternetOnline.value = online
        if (online) {
            triggerAutomaticBuyerVerification(silent = silent)
        } else {
            _buyerVerificationOutcome.value = BuyerVerificationOutcome.Offline(
                "Active internet connection required to verify your license."
            )
        }
    }

    fun signOutBuyerAccount() {
        viewModelScope.launch {
            removeBuyerRemovalListeners()
            resetLocalGeneratedOrderUiState(clearDraftEmail = true)
            clearMessages()
            clearPendingCredentials()
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        kotlinx.coroutines.withTimeoutOrNull(SubscriptionRepository.SIGN_OUT_CLOUD_TIMEOUT_MS) {
                            repository.onBeforeCloudSignOut()
                        }
                    }
                    runCatching { repository.markLocalSessionSignedOut() }
                }
                runCatching { SubscriptionRepository.clearCachedCloudUserEmails(repository.appContext) }
                runCatching { repository.markLocalSessionSignedOut() }
                runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(SubscriptionRepository.SIGN_OUT_CLOUD_TIMEOUT_MS) {
                        CredentialManager.create(repository.appContext)
                            .clearCredentialState(ClearCredentialStateRequest())
                    }
                }
            }
            _isCloudSignedIn.value = false
            _cloudUserEmail.value = null
            _isCloudAdmin.value = false
            updateAdminOrderListener(false)
            _buyerVerificationOutcome.value = BuyerVerificationOutcome.NeedsCloudAuth(
                "Please sign in with your Google account to verify your cloud license."
            )
            _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
            _statusMessage.value = "Signed out of your cloud account."
            refreshAdminStatus()
        }
    }



    private fun handleAdminOrdersSynced(list: List<SubscriptionOrderEntity>) {
        _pendingConfirmationOrders.value = list.filter { SubscriptionEngine.isAwaitingAdminApprovalAction(it.status) }
        _adminLastSyncAtMillis.value = System.currentTimeMillis()
        _adminSyncError.value = null
    }

    private fun handleAdminOrdersSyncError(error: Throwable) {
        _adminSyncError.value = friendlyErrorMessage(error, "Unable to sync buyer orders from cloud.").ifBlank { null }
    }

    private fun updateAdminOrderListener(isAdmin: Boolean) {
        if (!isAdmin) {
            try { adminOrdersListener?.close() } catch (_: Throwable) {}
            adminOrdersListener = null
            _adminListenerActive.value = false
            _adminSyncError.value = null
            _pendingConfirmationOrders.value = emptyList()
            return
        }
        if (adminOrdersListener != null) return
        adminOrdersListener = repository.observeAllOrdersForAdmin(
            onError = { err ->
                try { adminOrdersListener?.close() } catch (_: Throwable) {}
                adminOrdersListener = null
                _adminListenerActive.value = false
                handleAdminOrdersSyncError(err)
            },
            onOrdersChanged = { allCloudOrders ->
                _adminListenerActive.value = true
                handleAdminOrdersSynced(allCloudOrders)
            }
        )
        _adminListenerActive.value = adminOrdersListener != null
        refreshOrdersFromCloud()
    }

    fun refreshOrdersFromCloud() {
        viewModelScope.launch {
            if (_isCloudAdmin.value && adminOrdersListener == null) {
                adminOrdersListener = repository.observeAllOrdersForAdmin(
                    onError = { err ->
                        try { adminOrdersListener?.close() } catch (_: Throwable) {}
                        adminOrdersListener = null
                        _adminListenerActive.value = false
                        handleAdminOrdersSyncError(err)
                    },
                    onOrdersChanged = { allCloudOrders ->
                        _adminListenerActive.value = true
                        handleAdminOrdersSynced(allCloudOrders)
                    }
                )
                _adminListenerActive.value = adminOrdersListener != null
            }
            repository.syncOrdersFromCloudForAdmin()
                .onSuccess { list -> handleAdminOrdersSynced(list) }
                .onFailure { err -> handleAdminOrdersSyncError(err) }
        }
    }

    private fun clearStaleBuyerLogoutBannerForAdmin() {
        val currentStatus = _statusMessage.value.orEmpty()
        if (currentStatus.equals("Logged out from this device.", ignoreCase = true) ||
            currentStatus.contains("free trial", ignoreCase = true)
        ) {
            _statusMessage.value = null
        }
    }

    private fun handleDeviceRemovedReset() {
        removeBuyerRemovalListeners()
        _activeOrder.value = null
        _orderConfirmationDialogVisible.value = false
        _requiresCustomerLogin.value = false
        _statusMessage.value = null
        _buyerVerificationOutcome.value = BuyerVerificationOutcome.Denied(
            reason = "No License Found",
            detail = "This device was removed by admin. All plans including the free trial have been reset.",
            canPurchasePlan = true
        )
        _errorMessage.value = "This device was removed by admin. All plans including the free trial have been reset — please choose a plan to continue."
        _deviceResetCounter.value = _deviceResetCounter.value + 1
    }

    private fun removeBuyerRemovalListeners() {
        try { buyerDeviceListener?.close() } catch (_: Throwable) {}
        buyerDeviceListener = null
        try { buyerLoginListener?.close() } catch (_: Throwable) {}
        buyerLoginListener = null
        buyerListenerLoginId = ""
    }

    private fun updateBuyerRemovalListeners() {
        if (_isCloudAdmin.value || !repository.isCloudSignedIn()) {
            removeBuyerRemovalListeners()
            return
        }
        if (buyerDeviceListener == null) {
            buyerDeviceListener = repository.observeDeviceRemovalForBuyer(
                deviceId = repository.currentDeviceId(),
                onDeviceRemoved = { handleDeviceRemovedReset() }
            )
        }
        val currentLogin = repository.getStoredLoginId().trim().uppercase()
        if (currentLogin.isBlank()) {
            try { buyerLoginListener?.close() } catch (_: Throwable) {}
            buyerLoginListener = null
            buyerListenerLoginId = ""
        } else if (buyerLoginListener == null || buyerListenerLoginId != currentLogin) {
            try { buyerLoginListener?.close() } catch (_: Throwable) {}
            buyerListenerLoginId = currentLogin
            buyerLoginListener = repository.observeCustomerLoginRemovalForBuyer(
                loginId = currentLogin,
                deviceId = repository.currentDeviceId(),
                onRemovedOrSuperseded = { wasDeleted ->
                    if (wasDeleted) {
                        handleDeviceRemovedReset()
                    } else {
                        _activeOrder.value = null
                        _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
                        _statusMessage.value = null
                        _errorMessage.value = "Your session was signed out because it was disconnected or opened on another device."
                    }
                }
            )
        }
    }

    override fun onCleared() {
        try { activeOrderListener?.close() } catch (_: Throwable) {}
        activeOrderListener = null
        try { adminOrdersListener?.close() } catch (_: Throwable) {}
        adminOrdersListener = null
        try { appUpdateListener?.close() } catch (_: Throwable) {}
        appUpdateListener = null
        removeBuyerRemovalListeners()
        super.onCleared()
    }

    private fun syncBuyerStateForInfo(info: AppUpdateInfo?) {
        _latestAppUpdate.value = info
        val current = _buyerUpdateState.value
        if (info == null) {
            _visibleBuyerAppUpdate.value = null
            _buyerUpdateState.value = null
            return
        }
        // Preserve active download or retry state for the SAME release
        if (current != null && current.info.updateId == info.updateId &&
            (current is AppUpdateDownloadState.Downloading || current is AppUpdateDownloadState.Failed)
        ) {
            return
        }
        val resolved = appUpdateManager.getInitialBuyerState(info)
        _buyerUpdateState.value = resolved
        _visibleBuyerAppUpdate.value = when (resolved) {
            is AppUpdateDownloadState.Available,
            is AppUpdateDownloadState.Downloading,
            is AppUpdateDownloadState.Failed -> info
            else -> null
        }
    }

    private fun startObservingAppUpdate() {
        try { appUpdateListener?.close() } catch (_: Throwable) {}
        appUpdateListener = null
        if (!repository.isCloudSignedIn()) return
        appUpdateListener = appUpdateManager.observeLatestUpdate { info ->
            syncBuyerStateForInfo(info)
        }
    }

    fun refreshLatestAppUpdate() {
        viewModelScope.launch {
            val info = appUpdateManager.fetchLatestUpdate()
            syncBuyerStateForInfo(info)
            if (_isCloudAdmin.value) {
                _uploadedAppUpdates.value = appUpdateManager.fetchAllUploadedReleases()
            }
        }
    }

    fun refreshUploadedAppUpdates() {
        viewModelScope.launch {
            if (_isCloudAdmin.value || repository.isCloudSignedIn()) {
                _uploadedAppUpdates.value = appUpdateManager.fetchAllUploadedReleases()
            }
        }
    }

    fun refreshBuyerUpdateState() {
        val current = _buyerUpdateState.value
        if (current is AppUpdateDownloadState.Downloading) return
        val info = _latestAppUpdate.value ?: return
        syncBuyerStateForInfo(info)
    }

    fun queryApkMeta(uri: Uri): Pair<String, Long> = appUpdateManager.queryFileMeta(uri)

    fun cancelApkUpload() {
        appUpdateManager.abortActiveUploads()
        apkUploadJob?.cancel()
        apkUploadJob = null
        _isApkUploading.value = false
        _apkUploadProgress.value = null
        _apkUploadStatusText.value = ""
        _apkUploadError.value = null
        _statusMessage.value = "APK upload cancelled."
    }

    fun uploadAppUpdateApk(
        apkUri: Uri,
        versionLabel: String,
        releaseNotes: String,
        onFinished: (Boolean) -> Unit = {}
    ) {
        if (_isApkUploading.value) return
        apkUploadJob = viewModelScope.launch {
            _isApkUploading.value = true
            _apkUploadProgress.value = 1
            _apkUploadStatusText.value = "Preparing APK file..."
            _apkUploadError.value = null
            clearMessages()
            try {
                appUpdateManager.uploadApkUpdate(
                    apkUri = apkUri,
                    versionLabel = versionLabel,
                    releaseNotes = releaseNotes,
                    onProgress = { pct, status ->
                        _apkUploadProgress.value = pct
                        _apkUploadStatusText.value = status
                    }
                ).onSuccess { info ->
                    syncBuyerStateForInfo(info)
                    // Immediately reflect new release while keeping all previous versions in list
                    val updatedList = (listOf(info) + _uploadedAppUpdates.value.filter { it.updateId != info.updateId })
                        .sortedByDescending { it.uploadedAtMillis }
                    _uploadedAppUpdates.value = updatedList
                    _uploadedAppUpdates.value = appUpdateManager.fetchAllUploadedReleases().ifEmpty { updatedList }
                    _statusMessage.value = "APK update published (${info.versionLabel}). Previous versions remain saved below."
                    onFinished(true)
                }.onFailure { err ->
                    val msg = err.message ?: "Failed to upload APK update."
                    _apkUploadError.value = msg
                    _errorMessage.value = msg
                    onFinished(false)
                }
            } catch (_: CancellationException) {
                // Already handled by cancelApkUpload()
            } finally {
                _isApkUploading.value = false
                _apkUploadProgress.value = null
                _apkUploadStatusText.value = ""
                apkUploadJob = null
            }
        }
    }

    fun publishApkByUrl(
        directUrl: String,
        versionLabel: String,
        releaseNotes: String,
        onFinished: (Boolean) -> Unit = {}
    ) {
        if (_isBusy.value || _isApkUploading.value) return
        viewModelScope.launch {
            _isBusy.value = true
            _apkUploadError.value = null
            clearMessages()
            appUpdateManager.publishApkFromDirectUrl(
                rawUrl = directUrl,
                versionLabel = versionLabel,
                releaseNotes = releaseNotes
            ).onSuccess { info ->
                syncBuyerStateForInfo(info)
                val updatedList = (listOf(info) + _uploadedAppUpdates.value.filter { it.updateId != info.updateId })
                    .sortedByDescending { it.uploadedAtMillis }
                _uploadedAppUpdates.value = updatedList
                _statusMessage.value = "Update link published (${info.versionLabel}). Buyers with active plans can download it directly."
                onFinished(true)
            }.onFailure { err ->
                val msg = err.message ?: "Failed to publish update link."
                _apkUploadError.value = msg
                _errorMessage.value = msg
                onFinished(false)
            }
            _isBusy.value = false
        }
    }

    fun publishExistingAppUpdate(info: AppUpdateInfo) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            _apkUploadError.value = null
            appUpdateManager.publishExistingRelease(info)
                .onSuccess { published ->
                    syncBuyerStateForInfo(published)
                    _statusMessage.value = "Version ${published.versionLabel.ifBlank { published.fileName }} is now live for buyers."
                }
                .onFailure { err ->
                    val msg = err.message ?: "Failed to publish selected APK version."
                    _apkUploadError.value = msg
                    _errorMessage.value = msg
                }
            _isBusy.value = false
        }
    }

    fun removeSpecificAppUpdate(target: AppUpdateInfo) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            appUpdateManager.removeRelease(target, _latestAppUpdate.value)
                .onSuccess { wasActive ->
                    _uploadedAppUpdates.value = _uploadedAppUpdates.value.filter { it.updateId != target.updateId }
                    if (wasActive) {
                        _latestAppUpdate.value = null
                        _visibleBuyerAppUpdate.value = null
                        _buyerUpdateState.value = null
                        _statusMessage.value = "Removed active APK (${target.versionLabel.ifBlank { target.fileName }}). Buyers no longer see an update button."
                    } else {
                        _statusMessage.value = "Removed previous APK (${target.versionLabel.ifBlank { target.fileName }})."
                    }
                }
                .onFailure { err ->
                    _errorMessage.value = err.message ?: "Failed to remove APK version."
                }
            _isBusy.value = false
        }
    }

    fun removePublishedAppUpdate() {
        val current = _latestAppUpdate.value
        if (current != null) {
            removeSpecificAppUpdate(current)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            appUpdateManager.removePublishedUpdate(null)
                .onSuccess {
                    _latestAppUpdate.value = null
                    _visibleBuyerAppUpdate.value = null
                    _buyerUpdateState.value = null
                    _statusMessage.value = "Published APK update removed."
                }
                .onFailure { err ->
                    _errorMessage.value = err.message ?: "Failed to remove published update."
                }
            _isBusy.value = false
        }
    }

    fun downloadAvailableAppUpdate(info: AppUpdateInfo) {
        if (_buyerUpdateState.value is AppUpdateDownloadState.Downloading) return
        _buyerUpdateState.value = AppUpdateDownloadState.Downloading(info, 0)
        _visibleBuyerAppUpdate.value = info
        apkDownloadJob = viewModelScope.launch {
            appUpdateManager.downloadApkWithNotifications(
                info = info,
                onProgress = { pct ->
                    if (pct in 0..99) {
                        _buyerUpdateState.value = AppUpdateDownloadState.Downloading(info, pct)
                    }
                }
            ).onSuccess { (apkPath, displayLocation) ->
                // Download hit 100% and passed checksum — switch to Install Now button!
                _visibleBuyerAppUpdate.value = null
                _buyerUpdateState.value = AppUpdateDownloadState.ReadyToInstall(
                    info = info,
                    apkFilePath = apkPath,
                    displayLocation = displayLocation
                )
                _statusMessage.value = "Update downloaded (100%). Tap Install Now to install."
            }.onFailure { err ->
                // Keep retry button visible instead of hiding the update prompt
                _visibleBuyerAppUpdate.value = info
                _buyerUpdateState.value = AppUpdateDownloadState.Failed(
                    info = info,
                    errorMessage = err.message?.takeIf { it.isNotBlank() } ?: "Download failed. Tap to retry."
                )
                _errorMessage.value = err.message ?: "Update download failed."
            }
            apkDownloadJob = null
        }
    }

    fun installDownloadedUpdate(context: Context, state: AppUpdateDownloadState.ReadyToInstall): Boolean {
        if (!appUpdateManager.canInstallPackages()) {
            runCatching { context.startActivity(appUpdateManager.buildUnknownSourcesSettingsIntent()) }
            return false
        }
        return runCatching {
            context.startActivity(appUpdateManager.buildInstallIntent(state.apkFilePath))
            true
        }.getOrElse { err ->
            _errorMessage.value = err.message ?: "Unable to launch APK installer."
            false
        }
    }

    fun verifyAdminPin(pin: String): Boolean = authManager.verifyPin(pin)

    fun verifyAdminPassword(password: String): Boolean = repository.verifyAdminPassword(password)

    fun changeAdminPasswordWithCredentials(loginId: String, currentPass: String, newPass: String): Result<Unit> =
        repository.verifyCredentialsAndChangePassword(loginId, currentPass, newPass)

    /** Returns the pharmacy's registered owner email recorded during activation/order/restore. */
    fun registeredOwnerEmail(): String = repository.getRegisteredOwnerEmail()

    fun clearMessages() {
        _statusMessage.value = null
        _errorMessage.value = null
    }

    fun dismissIssuedCodeDialog() {
        _lastIssuedCode.value = null
    }

    fun clearPendingCredentials() {
        repository.clearPendingCredentials()
    }

    fun updateOrderDraftName(value: String) {
        _orderDraftName.value = value
    }

    fun updateOrderDraftPhone(value: String) {
        _orderDraftPhone.value = value
    }

    fun updateOrderDraftAddress(value: String) {
        _orderDraftAddress.value = value
    }

    fun updateOrderDraftEmail(value: String) {
        _orderDraftEmail.value = value
    }

    fun clearActiveOrder() {
        activeOrderListener?.close()
        activeOrderListener = null
        repository.setActiveBuyerOrderRef(null)
        _activeOrder.value = null
        _orderConfirmationDialogVisible.value = false
    }

    fun openBuyerOrderByRef(orderRef: String) {
        val clean = orderRef.trim()
        if (clean.isBlank()) return
        viewModelScope.launch {
            val loaded = runCatching {
                repository.getOrderByRefOnce(clean) ?: repository.refreshTrackedActiveBuyerOrderFromCloud()
            }.getOrNull()
            if (loaded != null) {
                _activeOrder.value = loaded
                _orderConfirmationDialogVisible.value = true
                startObservingActiveOrder(loaded.orderRef)
            }
        }
    }

    fun dismissOrderConfirmationDialog() {
        _orderConfirmationDialogVisible.value = false
    }

    fun showOrderConfirmationDialog() {
        if (_activeOrder.value != null) {
            _orderConfirmationDialogVisible.value = true
        }
    }

    private fun startObservingActiveOrder(orderRef: String) {
        try { activeOrderListener?.close() } catch (_: Throwable) {}
        activeOrderListener = try {
            repository.observeOrderStatusInCloud(orderRef) { updated ->
                _activeOrder.value = updated
                val statusUpper = updated.status.uppercase()
                if (statusUpper == "REJECTED" || statusUpper == "DENIED") {
                    _orderConfirmationDialogVisible.value = true
                    if (!_isCloudAdmin.value) {
                        viewModelScope.launch {
                            withContext(Dispatchers.IO) {
                                try { repository.logoutCustomer() } catch (_: Throwable) {}
                            }
                            _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
                            _errorMessage.value = "Admin denied your order approval. You have been logged out automatically."
                        }
                    }
                } else if (statusUpper == "CONFIRMED_FOR_PAYMENT") {
                    _orderConfirmationDialogVisible.value = true
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    fun refreshExpiryCheck() {
        viewModelScope.launch(Dispatchers.IO) {
            val orderWasReset = try {
                repository.ensureOrderCopyFreshForSession("Cache cleared, data cleared, or app reinstalled")
            } catch (_: Throwable) {
                false
            }
            if (orderWasReset) {
                resetLocalGeneratedOrderUiState(clearDraftEmail = false)
            }
            runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.syncCatalogFromCloud() }
            if (_isCloudAdmin.value) {
                if (adminOrdersListener == null) {
                    withContext(Dispatchers.Main) { updateAdminOrderListener(true) }
                }
                val result = runCloudStep(CLOUD_OP_TIMEOUT_MS) {
                    repository.syncOrdersFromCloudForAdmin()
                }
                if (result != null) {
                    result
                        .onSuccess { list -> handleAdminOrdersSynced(list) }
                        .onFailure { err -> handleAdminOrdersSyncError(err) }
                }
            }
            runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.checkCloudRevocationAndAutoLock() }
            try { repository.checkExpiryAndAutoLock() } catch (_: Throwable) {}
            runCloudStep(CLOUD_OP_TIMEOUT_MS) { repository.checkAndSendExpiryReminderIfEligible() }
            _requiresCustomerLogin.value = try {
                repository.hasActiveLoginRequirement()
            } catch (_: Throwable) {
                _requiresCustomerLogin.value
            }
        }
    }

    private fun resetLocalGeneratedOrderUiState(clearDraftEmail: Boolean) {
        try { activeOrderListener?.close() } catch (_: Throwable) {}
        activeOrderListener = null
        _activeOrder.value = null
        _orderConfirmationDialogVisible.value = false
        _orderDraftName.value = ""
        _orderDraftPhone.value = ""
        _orderDraftAddress.value = ""
        _orderDraftEmail.value = if (clearDraftEmail) "" else repository.currentCloudEmail().orEmpty()
    }

    private fun friendlyErrorMessage(error: Throwable, fallback: String): String {
        if (error is CancellationException) return ""
        val raw = error.message.orEmpty()
        val lower = raw.lowercase()
        if (lower.contains("request cancelled") ||
            lower.contains("request canceled") ||
            lower.contains("cancelled from medicare") ||
            lower.contains("canceled from medicare") ||
            lower.contains("cancelled by medicare") ||
            lower.contains("canceled by medicare")
        ) {
            return ""
        }
        return when {
            raw.contains("App Check", ignoreCase = true) ||
                raw.contains("app check token", ignoreCase = true) ||
                raw.contains("Recaptcha", ignoreCase = true) ->
                "Could not verify this app session with the server. Please check your internet connection, update Google Play Services, enable automatic date/time, and try again."
            raw.contains("PERMISSION_DENIED", ignoreCase = true) ->
                "Cloud permission denied. Please sign out and sign back in with your verified Google account, then try again."
            raw.contains("UNAUTHENTICATED", ignoreCase = true) ->
                "Your Google Cloud Sign-In session expired. Please sign in again and retry."
            raw.contains("UNAVAILABLE", ignoreCase = true) ->
                "Cloud server is temporarily unreachable. Check your internet connection and retry."
            else -> raw.ifBlank { fallback }
        }
    }

    fun loginWithGeneratedCredentials(
        loginId: String,
        password: String,
        activationCode: String = "",
        onSuccess: () -> Unit = {}
    ) {
        val codeDigits = SubscriptionEngine.sanitizeCodeDigits(activationCode)
        if (codeDigits.length != SubscriptionEngine.UNLOCK_CODE_DIGITS) {
            _errorMessage.value = "Please enter all 18 digits of your linked activation code."
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.verifyCustomerLogin(
                loginIdInput = loginId,
                passwordInput = password,
                activationCodeInput = codeDigits
            )
                .onSuccess {
                    runCatching { repository.checkAndSendExpiryReminderIfEligible() }
                    _requiresCustomerLogin.value = false
                    updateBuyerRemovalListeners()
                    _statusMessage.value = "Login successful. Welcome to MediCare Pro!"
                    onSuccess()
                }
                .onFailure {
                    _errorMessage.value = it.message ?: "Invalid Login ID, Password, or 18-digit activation code."
                }
            _isBusy.value = false
        }
    }

    suspend fun prepareForCloudSignOut() {
        removeBuyerRemovalListeners()
        resetLocalGeneratedOrderUiState(clearDraftEmail = true)
        clearMessages()
        clearPendingCredentials()
        withContext(Dispatchers.IO) {
            runCatching { repository.markLocalSessionSignedOut() }
            runCatching {
                kotlinx.coroutines.withTimeoutOrNull(SubscriptionRepository.SIGN_OUT_CLOUD_TIMEOUT_MS) {
                    repository.onBeforeCloudSignOut()
                }
            }
        }
    }

    fun logoutCustomer() {
        viewModelScope.launch {
            _isBusy.value = true
            removeBuyerRemovalListeners()
            resetLocalGeneratedOrderUiState(clearDraftEmail = true)
            clearMessages()
            clearPendingCredentials()
            withContext(NonCancellable) {
                withContext(Dispatchers.IO) {
                    runCatching { repository.markLocalSessionSignedOut() }
                    runCatching {
                        kotlinx.coroutines.withTimeoutOrNull(SubscriptionRepository.SIGN_OUT_CLOUD_TIMEOUT_MS) {
                            repository.logoutCustomer()
                        }
                    }
                }
                runCatching { SubscriptionRepository.clearCachedCloudUserEmails(repository.appContext) }
                runCatching { repository.markLocalSessionSignedOut() }
                runCatching {
                    kotlinx.coroutines.withTimeoutOrNull(SubscriptionRepository.SIGN_OUT_CLOUD_TIMEOUT_MS) {
                        CredentialManager.create(repository.appContext)
                            .clearCredentialState(ClearCredentialStateRequest())
                    }
                }
            }
            _isCloudSignedIn.value = false
            _cloudUserEmail.value = null
            _isCloudAdmin.value = false
            updateAdminOrderListener(false)
            _buyerVerificationOutcome.value = BuyerVerificationOutcome.NeedsCloudAuth(
                "Please sign in with your Google account to verify your cloud license."
            )
            _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
            _statusMessage.value = "Logged out from this device."
            _isBusy.value = false
        }
    }

    fun handleFreeTrialExpiredInstantLogout(nowMillis: Long = System.currentTimeMillis()) {
        val current = appState.value
        if (current != null && current.expiresAtMillis > nowMillis) return
        viewModelScope.launch {
            withContext(Dispatchers.IO) {
                try { repository.checkExpiryAndAutoLock(nowMillis) } catch (_: Throwable) {}
                try { repository.logoutCustomer() } catch (_: Throwable) {}
            }
            _requiresCustomerLogin.value = false
            _statusMessage.value = null
            _errorMessage.value = "Your free trial has ended. Please choose a plan to continue."
        }
    }

    fun deleteOwnAccountAndCloudData(onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.deleteOwnAccountAndCloudData()
                .onSuccess {
                    resetLocalGeneratedOrderUiState(clearDraftEmail = true)
                    _isCloudSignedIn.value = false
                    _cloudUserEmail.value = null
                    _isCloudAdmin.value = false
                    _requiresCustomerLogin.value = false
                    _activeOrder.value = null
                    _statusMessage.value = "Your account and cloud records have been permanently deleted."
                    onDone()
                }
                .onFailure {
                    _errorMessage.value = it.message ?: "Unable to remove account right now. Please try again."
                }
            _isBusy.value = false
        }
    }

    fun removeDeviceTelemetry(deviceId: String, onDone: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.removeDeviceTelemetry(deviceId)
                .onSuccess {
                    _deviceTelemetryList.value = _deviceTelemetryList.value.filterNot {
                        it["deviceId"]?.toString() == deviceId
                    }
                    _statusMessage.value = "Removed device $deviceId from cloud registry."
                    onDone()
                }
                .onFailure {
                    _errorMessage.value = it.message ?: "Failed to remove device."
                }
            _isBusy.value = false
        }
    }

    fun createOrder(
        planId: Long,
        customerName: String,
        customerPhone: String,
        autoRenewRequested: Boolean,
        customerAddress: String = "",
        customerEmail: String = _orderDraftEmail.value
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.createOrder(
                planId = planId,
                customerName = customerName,
                customerPhone = customerPhone,
                autoRenewRequested = autoRenewRequested,
                customerAddress = customerAddress,
                customerEmail = customerEmail
            )
                .onSuccess {
                    _activeOrder.value = it
                    _orderConfirmationDialogVisible.value = true
                    startObservingActiveOrder(it.orderRef)
                    _statusMessage.value = "Order ${it.orderRef} sent for confirmation (${SubscriptionEngine.formatPaiseAsInr(it.exactAmountPaise)})."
                }
                .onFailure {
                    _errorMessage.value = friendlyErrorMessage(it, "Failed to create order.").ifBlank { null }
                }
            _isBusy.value = false
        }
    }

    fun submitUtr(
        orderId: Long,
        utr: String,
        onSuccess: (String) -> Unit = {},
        onError: (String) -> Unit = {}
    ) {
        val clean = utr.trim()
        if (clean.isEmpty()) {
            val msg = "Please enter your UTR / UPI Ref. No."
            _errorMessage.value = msg
            onError(msg)
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.submitUtrReference(orderId, clean)
                .onSuccess {
                    val updated = _activeOrder.value?.let { cur ->
                        if (cur.id == orderId) cur.copy(utrReference = clean, status = "AWAITING_VERIFICATION") else cur
                    }
                    _activeOrder.value = updated
                    _statusMessage.value = "UTR submitted. Share this Order ID with Trendy Mobiles to receive your 18-digit unlock code."
                    onSuccess(clean)
                }
                .onFailure { err ->
                    val msg = err.message ?: "Unable to submit UTR / UPI Ref. No."
                    _errorMessage.value = msg
                    onError(msg)
                }
            _isBusy.value = false
        }
    }

    fun redeemUnlockCode(
        rawCode: String,
        expectedPlanCode: String? = null,
        expectedOrderRef: String? = null,
        onUnlocked: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.redeem18DigitCode(
                rawInput = rawCode,
                expectedPlanCode = expectedPlanCode,
                expectedOrderRef = expectedOrderRef
            )
                .onSuccess { state ->
                    _activeOrder.value = null
                    _requiresCustomerLogin.value = repository.hasActiveLoginRequirement()
                    updateBuyerRemovalListeners()
                    _statusMessage.value = "Plan activated (${state.activePlanName}). Your unique Login ID & Password have been generated — check WhatsApp and sign in."
                    onUnlocked()
                }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun startFreeTrial(
        onUnlocked: () -> Unit = {},
        onRequireCloudSignIn: () -> Unit = {}
    ) {
        if (!repository.isCloudSignedIn()) {
            _isCloudSignedIn.value = false
            _cloudUserEmail.value = null
            _errorMessage.value = "Please sign in with Google (Cloud Sign-In) first before starting your free trial."
            onRequireCloudSignIn()
            return
        }
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.startFreeTrial()
                .onSuccess {
                    updateBuyerRemovalListeners()
                    _statusMessage.value = "${it.activePlanName} activated!"
                    onUnlocked()
                }
                .onFailure {
                    _errorMessage.value = it.message
                    if (it is IllegalStateException) {
                        onRequireCloudSignIn()
                    }
                }
            _isBusy.value = false
        }
    }

    fun toggleAutoRenew(enabled: Boolean) {
        viewModelScope.launch {
            repository.toggleAutoRenew(enabled)
                .onSuccess { _statusMessage.value = if (enabled) "Auto-renew reminders enabled." else "Auto-renew reminders paused." }
        }
    }

    fun saveBillingConfig(updated: BillingConfigEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.updateBillingConfig(updated)
                .onSuccess { _statusMessage.value = "Billing settings saved (v${it.configVersion}). New orders use these values immediately." }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun savePlan(plan: SubscriptionPlanEntity) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.savePlan(plan)
                .onSuccess { _statusMessage.value = "Saved plan '${it.name}' (${SubscriptionEngine.formatPaiseAsInr(it.basePricePaise)}). Existing orders stay unchanged." }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun deletePlan(plan: SubscriptionPlanEntity) {
        viewModelScope.launch {
            repository.deletePlan(plan)
                .onSuccess { _statusMessage.value = "Deleted plan '${plan.name}'. Historical orders remain intact." }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun confirmOrder(orderRef: String) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.adminConfirmOrder(orderRef)
                .onSuccess { confirmed ->
                    val current = _pendingConfirmationOrders.value
                    val replaced = current.any { o -> o.orderRef == orderRef }
                    _pendingConfirmationOrders.value = if (replaced) {
                        current.map { o -> if (o.orderRef == orderRef) confirmed else o }
                    } else {
                        listOf(confirmed) + current
                    }
                    _statusMessage.value = "Order $orderRef confirmed. Tap 'Issue 18-Digit Code' below once payment is verified."
                }
                .onFailure { _errorMessage.value = it.message ?: "Failed to confirm order." }
            _isBusy.value = false
        }
    }

    fun denyOrder(orderRef: String, reason: String = "Your order has been denied.") {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.adminDenyOrder(orderRef, reason)
                .onSuccess {
                    _pendingConfirmationOrders.value = _pendingConfirmationOrders.value.filterNot { o ->
                        o.orderRef == orderRef
                    }
                    _statusMessage.value = "Order $orderRef denied."
                }
                .onFailure { _errorMessage.value = it.message ?: "Failed to deny order." }
            _isBusy.value = false
        }
    }

    fun approveOrderAndIssueCode(orderId: Long, adminNote: String = "") {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.approveOrderAndGenerateCode(orderId, adminNote)
                .onSuccess { issued ->
                    _pendingConfirmationOrders.value = _pendingConfirmationOrders.value.filterNot { o ->
                        o.orderRef == issued.order.orderRef || o.id == issued.order.id
                    }
                    _lastIssuedCode.value = issued
                    _statusMessage.value = "Approved & saved permanently in Orders with buyer details and unique 18-digit license code."
                }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun deleteOrderManually(orderRef: String) {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.adminDeleteOrderManually(orderRef)
                .onSuccess {
                    _pendingConfirmationOrders.value = _pendingConfirmationOrders.value.filterNot { o ->
                        o.orderRef == orderRef
                    }
                    _statusMessage.value = "Order $orderRef removed from Orders."
                }
                .onFailure { _errorMessage.value = it.message ?: "Failed to remove order." }
            _isBusy.value = false
        }
    }

    fun rejectOrder(orderId: Long, reason: String) {
        viewModelScope.launch {
            repository.rejectOrder(orderId, reason)
                .onSuccess { _statusMessage.value = "Order rejected." }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun revokeCode(codeId: Long) {
        viewModelScope.launch {
            repository.revokeActivationCode(codeId)
                .onSuccess { _statusMessage.value = "Activation code revoked." }
                .onFailure { _errorMessage.value = it.message }
        }
    }

    fun syncCatalogFromCloud() {
        viewModelScope.launch {
            _isBusy.value = true
            clearMessages()
            repository.syncCatalogFromCloud()
                .onSuccess { _statusMessage.value = it }
                .onFailure { _errorMessage.value = it.message }
            _isBusy.value = false
        }
    }

    fun getSelfHostConfig() = repository.getSelfHostConfig()

    fun isInFirestoreQuotaCooldown(): Boolean = repository.isInFirestoreQuotaCooldown()

    fun loadBundledAppsScript(): String = repository.loadBundledAppsScript()

    fun saveAndTestSelfHost(
        hostUrl: String,
        adminKey: String,
        preferSelfHost: Boolean,
        onResult: (Result<String>) -> Unit
    ) {
        viewModelScope.launch {
            val saved = repository.saveSelfHostConfig(hostUrl, adminKey, preferSelfHost)
            if (saved.isFailure) {
                onResult(Result.failure(saved.exceptionOrNull() ?: IllegalStateException("Invalid host settings.")))
                return@launch
            }
            val cfg = saved.getOrThrow()
            if (!cfg.isConfigured) {
                onResult(Result.success("Self-hosted server URL cleared."))
                return@launch
            }
            repository.pingSelfHost(cfg.hostUrl)
                .onSuccess { ping ->
                    val detail = buildString {
                        append("Connected to ${ping.hostName}")
                        if (ping.extraInfo.isNotBlank()) append(" (${ping.extraInfo})")
                        if (!ping.adminKeyConfigured) append(". Reminder: run setAdminKey() once in Apps Script.")
                    }
                    onResult(Result.success(detail))
                }
                .onFailure { err ->
                    onResult(Result.failure(err))
                }
        }
    }

    companion object {
        const val CLOUD_OP_TIMEOUT_MS = 8_000L
        const val BUYER_VERIFY_HARD_TIMEOUT_MS = 9_000L
        const val CLOUD_POLL_TIMEOUT_MS = 6_000L
        const val AUTH_SYNC_TIMEOUT_MS = 10_000L
    }

    class Factory(
        private val repository: SubscriptionRepository,
        private val authManager: BillingAuthManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SubscriptionViewModel(repository, authManager) as T
        }
    }
}
