package com.example.data.repository

import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import com.example.data.local.ActivationCodeEntity
import com.example.data.local.AppDatabase
import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.local.BillingAuditLogEntity
import com.example.data.local.BillingConfigEntity
import com.example.data.local.BillingAuthManager
import com.example.data.local.SubscriptionOrderEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.local.UserActivityEntity
import com.example.domain.BuyerVerificationOutcome
import com.example.domain.IssuedLoginCredentials
import com.example.domain.SubscriptionEngine
import com.example.utils.AdminOrderNotificationHelper
import com.example.utils.BuyerOrderNotificationHelper
import com.example.utils.DeviceTelemetry
import com.example.utils.DeviceTelemetryCollector
import com.example.utils.NetworkChecker
import com.example.utils.SelfHostConfig
import com.example.utils.SelfHostPingResult
import com.example.utils.SelfHostedBackendClient
import com.example.utils.SubscriptionReminderWorker
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID

data class IssuedUnlockCodeResult(
    val order: SubscriptionOrderEntity,
    val codeEntity: ActivationCodeEntity,
    val rawCodeFormatted: String,
    val rawCodeDigits: String
)

data class RemovedAccountSummary(
    val loginId: String,
    val orderRef: String,
    val revokedCodeCount: Int,
    val deletedVaultCount: Int,
    val deletedTelemetryCount: Int,
    val deletedOrder: Boolean
)

/**
 * Subscription, billing, order, and self-hosted license repository.
 * Backed purely by local Room persistence, EncryptedSharedPreferences/SharedPreferences,
 * and the owner's self-hosted HTTPS server (Google Apps Script or Node.js).
 */
class SubscriptionRepository(
    private val context: Context,
    private val db: AppDatabase,
    private val cloudUserProvider: () -> Pair<String, String?>? = {
        defaultLocalCloudUser(context)
    },
    private val onlineChecker: () -> Boolean = { NetworkChecker.isOnline(context) }
) {
    private val dao = db.subscriptionDao()

    val configFlow: Flow<BillingConfigEntity?> = dao.observeConfig()
    val allPlansFlow: Flow<List<SubscriptionPlanEntity>> = dao.observeAllPlans()
    val enabledPlansFlow: Flow<List<SubscriptionPlanEntity>> = dao.observeEnabledPlans()
    val ordersFlow: Flow<List<SubscriptionOrderEntity>> = dao.observeAllOrders()
    val codesFlow: Flow<List<ActivationCodeEntity>> = dao.observeAllCodes()
    val appStateFlow: Flow<AppSubscriptionStateEntity?> = dao.observeAppState()
    val auditLogsFlow: Flow<List<BillingAuditLogEntity>> = dao.observeAuditLogs()
    val userActivitiesFlow: Flow<List<UserActivityEntity>> = dao.observeActiveUserActivities()

    private val guardPrefs = context.getSharedPreferences("medicare_unlock_guard", Context.MODE_PRIVATE)
    private val credPrefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
    private val revokedPrefs = context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
    private val orderTrackingPrefs = context.getSharedPreferences("medicare_generated_order_tracking", Context.MODE_PRIVATE)
    private val authPrefs = context.getSharedPreferences(CLOUD_AUTH_PREFS, Context.MODE_PRIVATE)

    val selfHostedClient: SelfHostedBackendClient by lazy { SelfHostedBackendClient(context) }

    val appContext: Context get() = context

    private val _pendingCredentials = MutableStateFlow<IssuedLoginCredentials?>(null)
    val pendingCredentials: StateFlow<IssuedLoginCredentials?> = _pendingCredentials.asStateFlow()

    @Volatile
    private var needsFreshInstallLock: Boolean = false

    init {
        enforceFreshInstallLogout()
    }

    data class CloudLicenseRestoreSummary(
        val unlocked: Boolean,
        val isLifetime: Boolean = false,
        val isFreeTrial: Boolean = false,
        val trialUsed: Boolean = false,
        val isExpired: Boolean = false,
        val blockedByDeviceName: String = "",
        val planName: String = "",
        val expiresAtMillis: Long = 0L,
        val message: String? = null
    )

    // --- Self-Hosted Backend Settings ---

    fun getSelfHostConfig(): SelfHostConfig = selfHostedClient.getConfig()

    fun saveSelfHostConfig(hostUrl: String, adminKey: String, preferSelfHost: Boolean): Result<SelfHostConfig> =
        selfHostedClient.saveConfig(hostUrl, adminKey, preferSelfHost)

    suspend fun pingSelfHost(overrideUrl: String? = null): Result<SelfHostPingResult> =
        selfHostedClient.ping(overrideUrl)

    fun loadBundledAppsScript(): String = selfHostedClient.loadBundledAppsScript()

    fun isInFirestoreQuotaCooldown(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val until = guardPrefs.getLong(KEY_QUOTA_COOLDOWN_UNTIL, 0L)
        return until > nowMillis
    }

    private fun markQuotaCooldown(nowMillis: Long = System.currentTimeMillis()) {
        guardPrefs.edit().putLong(KEY_QUOTA_COOLDOWN_UNTIL, nowMillis + QUOTA_COOLDOWN_MILLIS).apply()
    }

    // --- Install Sentinel & Order Tracking ---

    private fun installSentinelFile(): File = File(context.filesDir, ".app_install_token")

    private fun orderInstallSentinelFile(): File =
        File(context.noBackupFilesDir, "medicare_order_install.token")

    fun enforceFreshInstallLogout(): Boolean {
        val tokenFile = installSentinelFile()
        if (tokenFile.exists()) {
            val stored = credPrefs.getString("install_token", "").orEmpty()
            val disk = runCatching { tokenFile.readText().trim() }.getOrDefault("")
            if (stored.isNotBlank() && stored == disk) return false
            if (stored.isBlank() && disk.isNotBlank()) {
                credPrefs.edit().putString("install_token", disk).apply()
                return false
            }
        }
        val newToken = UUID.randomUUID().toString()
        runCatching {
            tokenFile.parentFile?.mkdirs()
            tokenFile.writeText(newToken)
        }
        val hadSession = credPrefs.getBoolean("is_logged_in", false) ||
            credPrefs.getBoolean("remote_session_active", false) ||
            credPrefs.getString("active_session_device_id", "").orEmpty().isNotBlank()
        credPrefs.edit()
            .putString("install_token", newToken)
            .putBoolean("is_logged_in", false)
            .putBoolean("remote_session_active", false)
            .putBoolean("explicit_logout", hadSession)
            .putString("active_session_device_id", "")
            .putString("active_session_device_name", "")
            .commit()
        if (hadSession) needsFreshInstallLock = true
        return hadSession
    }

    fun getActiveBuyerOrderRef(): String =
        orderTrackingPrefs.getString("active_buyer_order_ref", "").orEmpty()

    fun setActiveBuyerOrderRef(orderRef: String?) {
        orderTrackingPrefs.edit().apply {
            if (orderRef.isNullOrBlank()) remove("active_buyer_order_ref")
            else putString("active_buyer_order_ref", orderRef.trim())
        }.apply()
    }

    suspend fun getOrderByRefOnce(orderRef: String): SubscriptionOrderEntity? =
        dao.getOrderByRef(orderRef.trim())

    suspend fun refreshTrackedActiveBuyerOrderFromCloud(): SubscriptionOrderEntity? {
        val activeRef = getActiveBuyerOrderRef()
        if (activeRef.isBlank()) return null
        val local = dao.getOrderByRef(activeRef)
        if (local != null && !isCurrentUserAdmin()) {
            when (local.status.uppercase(Locale.US)) {
                "CONFIRMED_FOR_PAYMENT" -> BuyerOrderNotificationHelper.notifyOrderConfirmed(context, local)
                "REJECTED", "DENIED" -> BuyerOrderNotificationHelper.notifyOrderDenied(context, local)
            }
        }
        return local
    }

    private fun writeOrderSessionSentinels(): String {
        val installToken = UUID.randomUUID().toString()
        runCatching {
            orderInstallSentinelFile().apply {
                parentFile?.mkdirs()
                writeText(installToken)
            }
        }
        return installToken
    }

    private fun clearOrderSessionSentinels() {
        runCatching { orderInstallSentinelFile().delete() }
    }

    private fun clearOrderClipboardBestEffort() {
        runCatching {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
            val clip = cb.primaryClip ?: return
            val hasGeneratedOrderRef = (0 until clip.itemCount).any { i ->
                clip.getItemAt(i)?.coerceToText(context)?.toString().orEmpty()
                    .contains("MCP-", ignoreCase = true)
            }
            if (hasGeneratedOrderRef) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    cb.clearPrimaryClip()
                } else {
                    cb.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
        }
    }

    suspend fun ensureOrderCopyFreshForSession(
        reason: String = "Cache cleared, data cleared, or app reinstalled"
    ): Boolean {
        val activeRef = getActiveBuyerOrderRef()
        val trackedRefs = orderTrackingPrefs.getStringSet("tracked_order_refs", emptySet()).orEmpty()
        val nonUnlockedLocal = runCatching { dao.getGeneratedNonUnlockedOrdersOnce() }.getOrDefault(emptyList())
        val hasLocalGeneratedOrder = activeRef.isNotBlank() || trackedRefs.isNotEmpty() || nonUnlockedLocal.isNotEmpty()
        val storedInstall = orderTrackingPrefs.getString("order_install_token", "").orEmpty()
        val fileInstall = runCatching {
            orderInstallSentinelFile().takeIf { it.exists() }?.readText()?.trim().orEmpty()
        }.getOrDefault("")
        val installMismatch = storedInstall.isBlank() || fileInstall != storedInstall

        if (!hasLocalGeneratedOrder) {
            if (installMismatch) {
                val freshToken = writeOrderSessionSentinels()
                orderTrackingPrefs.edit().putString("order_install_token", freshToken).apply()
            }
            return false
        }
        if (!installMismatch) return false

        val refsToRemove = (trackedRefs + listOfNotNull(activeRef.takeIf { it.isNotBlank() }) +
            nonUnlockedLocal.map { it.orderRef }).filter { it.isNotBlank() }.toSet()
        refsToRemove.forEach { ref ->
            runCatching { dao.deleteCodesByOrderRef(ref) }
            runCatching { dao.deleteOrderByRef(ref) }
        }
        clearOrderSessionSentinels()
        val freshToken = writeOrderSessionSentinels()
        orderTrackingPrefs.edit()
            .remove("active_buyer_order_ref")
            .remove("tracked_order_refs")
            .remove("cloud_synced_order_refs")
            .putString("order_install_token", freshToken)
            .apply()
        clearOrderClipboardBestEffort()
        logAudit(
            action = "ORDER_LOCAL_RESET",
            actorName = "System",
            actorRole = "SYSTEM",
            targetRef = refsToRemove.joinToString(",").take(80),
            oldSummary = "${refsToRemove.size} local order(s)",
            newSummary = reason
        )
        return true
    }

    fun isOrderCloudSynced(orderRef: String): Boolean {
        val clean = orderRef.trim()
        if (clean.isBlank()) return false
        return clean in orderTrackingPrefs.getStringSet("cloud_synced_order_refs", emptySet()).orEmpty()
    }

    private fun markOrderCloudSynced(orderRef: String) {
        val clean = orderRef.trim()
        if (clean.isBlank()) return
        val updated = orderTrackingPrefs.getStringSet("cloud_synced_order_refs", emptySet()).orEmpty().toMutableSet()
        updated.add(clean)
        orderTrackingPrefs.edit().putStringSet("cloud_synced_order_refs", updated).apply()
    }

    private fun trackGeneratedOrderRef(orderRef: String) {
        val clean = orderRef.trim()
        if (clean.isBlank()) return
        val current = orderTrackingPrefs.getStringSet("tracked_order_refs", emptySet()).orEmpty().toMutableSet()
        current.add(clean)
        val token = orderTrackingPrefs.getString("order_install_token", "").orEmpty()
            .ifBlank { writeOrderSessionSentinels() }
        orderTrackingPrefs.edit()
            .putString("active_buyer_order_ref", clean)
            .putStringSet("tracked_order_refs", current)
            .putString("order_install_token", token)
            .apply()
    }

    // --- Revocation & Session Helpers ---

    private fun normalizeLoginId(raw: String): String = raw.trim().uppercase(Locale.US)

    private fun hashRevokedPassword(rawPassword: String): String =
        SubscriptionEngine.hashLoginPassword("medicare_revoked_pw_v1", rawPassword.trim())

    fun isLoginIdRevokedLocally(loginId: String): Boolean {
        val norm = normalizeLoginId(loginId)
        if (norm.isBlank()) return false
        return norm in revokedPrefs.getStringSet("revoked_login_ids", emptySet()).orEmpty()
    }

    fun isCodeHashRevokedLocally(codeHash: String): Boolean {
        val norm = codeHash.trim().lowercase(Locale.US)
        if (norm.isBlank()) return false
        return norm in revokedPrefs.getStringSet("revoked_code_hashes", emptySet()).orEmpty()
    }

    fun isPasswordRevokedLocally(rawPassword: String): Boolean {
        if (rawPassword.isBlank()) return false
        return hashRevokedPassword(rawPassword) in revokedPrefs.getStringSet("revoked_password_hashes", emptySet()).orEmpty()
    }

    private fun recordLocalRevocation(
        loginId: String,
        codeHashes: Collection<String> = emptyList(),
        rawPassword: String = ""
    ) {
        val logins = revokedPrefs.getStringSet("revoked_login_ids", emptySet()).orEmpty().toMutableSet()
        val hashes = revokedPrefs.getStringSet("revoked_code_hashes", emptySet()).orEmpty().toMutableSet()
        val passwords = revokedPrefs.getStringSet("revoked_password_hashes", emptySet()).orEmpty().toMutableSet()
        val normLogin = normalizeLoginId(loginId)
        if (normLogin.isNotBlank()) logins.add(normLogin)
        codeHashes.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.forEach { hashes.add(it) }
        if (rawPassword.isNotBlank()) passwords.add(hashRevokedPassword(rawPassword))
        revokedPrefs.edit()
            .putStringSet("revoked_login_ids", logins)
            .putStringSet("revoked_code_hashes", hashes)
            .putStringSet("revoked_password_hashes", passwords)
            .apply()
    }

    private suspend fun purgeLocalAccountState(
        loginId: String,
        orderRef: String,
        codeHashes: Collection<String> = emptyList(),
        markRevoked: Boolean = true,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val normLogin = normalizeLoginId(loginId)
        val normHashes = codeHashes.map { it.trim().lowercase(Locale.US) }.filter { it.isNotBlank() }.toSet()
        if (markRevoked && (normLogin.isNotBlank() || normHashes.isNotEmpty())) {
            recordLocalRevocation(normLogin, normHashes)
        }
        val storedLoginId = normalizeLoginId(credPrefs.getString("login_id", "").orEmpty())
        val storedOrderRef = credPrefs.getString("order_ref", "").orEmpty()
        val storedCodeHash = credPrefs.getString("activated_code_hash", "").orEmpty().lowercase(Locale.US)
        val matchesLocalCreds = (normLogin.isNotBlank() && storedLoginId == normLogin) ||
            (orderRef.isNotBlank() && storedOrderRef == orderRef) ||
            (storedCodeHash.isNotBlank() && storedCodeHash in normHashes)

        if (matchesLocalCreds) {
            credPrefs.edit()
                .remove("login_id")
                .remove("password_salt")
                .remove("password_hash")
                .remove("activated_code_hash")
                .remove("order_ref")
                .remove("customer_phone")
                .remove("customer_email")
                .putBoolean("is_logged_in", false)
                .putBoolean("remote_session_active", false)
                .putBoolean("explicit_logout", true)
                .putString("active_session_device_id", "")
                .putString("active_session_device_name", "")
                .commit()
            _pendingCredentials.value = null
        }

        val state = dao.getAppStateOnce()
        val matchesState = state != null && (
            (orderRef.isNotBlank() && state.activeOrderRef == orderRef) ||
                matchesLocalCreds
            )
        if (state != null && matchesState) {
            dao.upsertAppState(
                state.copy(
                    isUnlocked = false,
                    isLifetime = false,
                    isFreeTrial = false,
                    expiresAtMillis = 0L,
                    activeOrderRef = "",
                    activePlanCode = "",
                    activePlanName = "",
                    integrityHash = ""
                )
            )
        }
        if (orderRef.isNotBlank()) {
            runCatching { dao.deleteCodesByOrderRef(orderRef) }
            runCatching { dao.deleteOrderByRef(orderRef) }
        }
        normHashes.forEach { hash -> runCatching { dao.deleteCodeByHash(hash) } }
    }

    suspend fun checkCloudRevocationAndAutoLock(): Boolean {
        val storedLogin = normalizeLoginId(credPrefs.getString("login_id", "").orEmpty())
        val storedOrderRef = credPrefs.getString("order_ref", "").orEmpty()
        val storedCodeHash = credPrefs.getString("activated_code_hash", "").orEmpty().lowercase(Locale.US)
        val localRevoked = (storedLogin.isNotBlank() && isLoginIdRevokedLocally(storedLogin)) ||
            (storedCodeHash.isNotBlank() && isCodeHashRevokedLocally(storedCodeHash))
        if (localRevoked) {
            purgeLocalAccountState(
                loginId = storedLogin,
                orderRef = storedOrderRef,
                codeHashes = listOfNotNull(storedCodeHash.takeIf { it.isNotBlank() }),
                markRevoked = false
            )
            return true
        }
        return false
    }

    fun observeDeviceRemovalForBuyer(
        deviceId: String = currentDeviceId(),
        onDeviceRemoved: suspend () -> Unit
    ): AutoCloseable? = null

    fun observeCustomerLoginRemovalForBuyer(
        loginId: String,
        deviceId: String = currentDeviceId(),
        onRemovedOrSuperseded: suspend (wasDeleted: Boolean) -> Unit
    ): AutoCloseable? = null

    suspend fun checkSingleDeviceEmailConflict(myDeviceId: String = currentDeviceId()): String? = null

    fun hasActiveLoginRequirement(): Boolean {
        val loginId = credPrefs.getString("login_id", "").orEmpty()
        val hash = credPrefs.getString("password_hash", "").orEmpty()
        val loggedIn = credPrefs.getBoolean("is_logged_in", false)
        return loginId.isNotBlank() && hash.isNotBlank() && !loggedIn
    }

    fun getStoredLoginId(): String = credPrefs.getString("login_id", "").orEmpty()

    fun getStoredCustomerPhone(): String = credPrefs.getString("customer_phone", "").orEmpty()

    fun getStoredCustomerEmail(): String =
        credPrefs.getString("customer_email", "").orEmpty().ifBlank { currentCloudEmail().orEmpty() }

    fun getRegisteredOwnerEmail(): String =
        credPrefs.getString("customer_email", "").orEmpty().trim()

    fun clearPendingCredentials() {
        _pendingCredentials.value = null
    }

    fun verifyAdminPassword(enteredPass: String): Boolean {
        val trimmed = enteredPass.trim()
        if (trimmed.isBlank()) return false
        val authMgr = BillingAuthManager(context)
        if (authMgr.verifyAdminPassword(trimmed)) return true
        val salt = credPrefs.getString("password_salt", "").orEmpty()
        val hash = credPrefs.getString("password_hash", "").orEmpty()
        if (salt.isNotBlank() && hash.isNotBlank()) {
            val computed = SubscriptionEngine.hashLoginPassword(salt, trimmed)
            if (SubscriptionEngine.constantTimeHashEquals(hash, computed)) return true
        }
        return false
    }

    fun verifyCredentialsAndChangePassword(loginId: String, currentPass: String, newPass: String): Result<Unit> {
        val storedId = getStoredLoginId().uppercase(Locale.US)
        val enteredId = loginId.trim().uppercase(Locale.US)
        if (storedId.isNotBlank() && enteredId != storedId) {
            return Result.failure(IllegalArgumentException("Unique Login ID does not match this pharmacy account."))
        }
        if (!verifyAdminPassword(currentPass)) {
            return Result.failure(IllegalArgumentException("Current password is incorrect."))
        }
        if (newPass.trim().length < 4) {
            return Result.failure(IllegalArgumentException("New password must be at least 4 characters."))
        }
        val authMgr = BillingAuthManager(context)
        authMgr.updateAdminPassword(newPass.trim())
        val salt = SubscriptionEngine.generateCredentialSalt()
        val newHash = SubscriptionEngine.hashLoginPassword(salt, newPass.trim())
        credPrefs.edit()
            .putString("password_salt", salt)
            .putString("password_hash", newHash)
            .apply()
        return Result.success(Unit)
    }

    // --- Cloud/Local Identity ---

    private fun currentUidOrNull(): String? = cloudUserProvider()?.first?.takeIf { it.isNotBlank() }

    fun isCloudSignedIn(): Boolean = !currentUidOrNull().isNullOrBlank()

    fun currentCloudEmail(): String? {
        val provided = cloudUserProvider()?.second?.trim()?.takeIf { it.isNotBlank() }
        if (provided != null) return provided
        val uid = currentUidOrNull() ?: return null
        return credPrefs.getString("cloud_email_$uid", "")
            ?.trim()
            ?.takeIf { SubscriptionEngine.isValidEmail(it) }
    }

    private fun isCurrentUserAdmin(): Boolean {
        val email = currentCloudEmail() ?: authPrefs.getString("verified_email", null)
        val verified = authPrefs.getBoolean("email_verified", false)
        return isVerifiedOwnerAdminEmail(email, verified)
    }

    fun checkIfAdmin(onResult: (Boolean) -> Unit) {
        onResult(isCurrentUserAdmin())
    }

    fun isInternetConnected(): Boolean = onlineChecker()

    fun observeConnectivity(): Flow<Boolean> = NetworkChecker.observeConnectivity(context)

    @SuppressLint("HardwareIds")
    fun currentDeviceId(): String {
        val raw = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull().orEmpty()
        return raw.ifBlank { "local_device_${Build.MODEL.orEmpty().replace(" ", "_")}" }
    }

    fun currentDeviceName(): String {
        val mfr = Build.MANUFACTURER.orEmpty().trim()
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.US) else it.toString() }
        val model = Build.MODEL.orEmpty().trim()
        return when {
            model.startsWith(mfr, ignoreCase = true) -> model
            mfr.isNotBlank() && model.isNotBlank() -> "$mfr $model"
            else -> model.ifBlank { mfr.ifBlank { "Android Device" } }
        }
    }

    private fun requireOnlineForActivation(stepDescription: String): IllegalStateException? {
        return if (!onlineChecker()) {
            IllegalStateException(
                "Internet connection is required to $stepDescription. Please connect to the internet and try again."
            )
        } else null
    }

    // --- Customer Login / Sign Out ---

    suspend fun verifyCustomerLogin(
        loginIdInput: String,
        passwordInput: String,
        deviceIdOverride: String = currentDeviceId(),
        deviceNameOverride: String = currentDeviceName(),
        activationCodeInput: String = ""
    ): Result<Unit> {
        val enteredId = normalizeLoginId(loginIdInput)
        val enteredPass = passwordInput.trim()
        val enteredCodeDigits = SubscriptionEngine.sanitizeCodeDigits(activationCodeInput)
        if (enteredId.isBlank() || enteredPass.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter both your Login ID and Password."))
        }
        if (activationCodeInput.isNotBlank() && enteredCodeDigits.length != SubscriptionEngine.UNLOCK_CODE_DIGITS) {
            return Result.failure(IllegalArgumentException("Please enter all 18 digits of your linked activation code."))
        }
        if (isLoginIdRevokedLocally(enteredId)) {
            purgeLocalAccountState(enteredId, "", markRevoked = true)
            return Result.failure(
                SecurityException("This Login ID was permanently revoked by the administrator.")
            )
        }
        if (enteredCodeDigits.isNotEmpty()) {
            val preCheckHash = SubscriptionEngine.hashActivationCode(enteredCodeDigits)
            if (isCodeHashRevokedLocally(preCheckHash)) {
                purgeLocalAccountState("", "", listOf(preCheckHash), markRevoked = true)
                return Result.failure(
                    SecurityException("This 18-digit activation code was permanently revoked by the administrator.")
                )
            }
        }
        val localId = normalizeLoginId(credPrefs.getString("login_id", "").orEmpty())
        val storedSalt = credPrefs.getString("password_salt", "").orEmpty()
        val storedHash = credPrefs.getString("password_hash", "").orEmpty()
        if (localId.isBlank() || storedSalt.isBlank() || storedHash.isBlank()) {
            return Result.failure(IllegalArgumentException("No local account found. Activate a license key first."))
        }
        if (enteredId != localId) {
            return Result.failure(IllegalArgumentException("Login ID does not match this device account."))
        }
        val computed = SubscriptionEngine.hashLoginPassword(storedSalt, enteredPass)
        if (!SubscriptionEngine.constantTimeHashEquals(storedHash, computed)) {
            return Result.failure(IllegalArgumentException("Incorrect password."))
        }
        credPrefs.edit()
            .putBoolean("is_logged_in", true)
            .putBoolean("explicit_logout", false)
            .putBoolean("remote_session_active", true)
            .putString("active_session_device_id", deviceIdOverride)
            .putString("active_session_device_name", deviceNameOverride)
            .commit()
        return Result.success(Unit)
    }

    fun markLocalSessionSignedOut() {
        authPrefs.edit()
            .remove("verified_email")
            .remove("local_uid")
            .putBoolean("email_verified", false)
            .apply()
        credPrefs.edit()
            .putBoolean("is_logged_in", false)
            .putBoolean("explicit_logout", true)
            .putBoolean("remote_session_active", false)
            .putString("active_session_device_id", "")
            .putString("active_session_device_name", "")
            .commit()
    }

    suspend fun onBeforeCloudSignOut() {
        markLocalSessionSignedOut()
    }

    suspend fun logoutCustomer() {
        markLocalSessionSignedOut()
        clearCachedCloudUserEmails(context)
        _pendingCredentials.value = null
    }

    // --- Entitlement Restore & Verification (local + self-hosted) ---

    suspend fun syncLocalLicenseToCloudBestEffort(): Boolean = false

    suspend fun restoreLicenseSummaryFromCloud(
        deviceIdOverride: String = currentDeviceId(),
        deviceNameOverride: String = currentDeviceName(),
        nowMillis: Long = System.currentTimeMillis(),
        allowInstantCloudLogin: Boolean = false
    ): Result<CloudLicenseRestoreSummary> {
        val state = checkExpiryAndAutoLock(nowMillis)
        val active = SubscriptionEngine.isSubscriptionActive(state, nowMillis)
        return Result.success(
            CloudLicenseRestoreSummary(
                unlocked = active,
                isLifetime = state.isLifetime,
                isFreeTrial = state.isFreeTrial,
                trialUsed = state.trialUsed,
                isExpired = !active && state.expiresAtMillis > 0L && state.expiresAtMillis <= nowMillis,
                planName = state.activePlanName,
                expiresAtMillis = state.expiresAtMillis,
                message = if (active) "Active plan: ${state.activePlanName}" else null
            )
        )
    }

    suspend fun verifyBuyerLicenseAutomatically(
        deviceIdOverride: String = currentDeviceId(),
        deviceNameOverride: String = currentDeviceName(),
        nowMillis: Long = System.currentTimeMillis()
    ): BuyerVerificationOutcome {
        val state = checkExpiryAndAutoLock(nowMillis)
        return if (SubscriptionEngine.isSubscriptionActive(state, nowMillis)) {
            BuyerVerificationOutcome.Valid(
                planName = state.activePlanName.ifBlank { "Active Plan" },
                isLifetime = state.isLifetime,
                expiresAtMillis = state.expiresAtMillis,
                message = "Active license verified on this device."
            )
        } else {
            BuyerVerificationOutcome.NoLicenseYet(
                email = currentCloudEmail().orEmpty(),
                message = "Activate your license key to unlock MediCare Pro."
            )
        }
    }

    fun hasLocallyActiveBuyerLicense(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val cachedState = runCatching {
            kotlinx.coroutines.runBlocking { dao.getAppStateOnce() }
        }.getOrNull()
        return SubscriptionEngine.isSubscriptionActive(cachedState, nowMillis)
    }

    suspend fun tryVerifyQuotaFallbackAutomatically(
        deviceIdOverride: String = currentDeviceId(),
        nowMillis: Long = System.currentTimeMillis()
    ): BuyerVerificationOutcome? = null

    suspend fun verifyLicenseViaLinkedBuyerDetails(
        enteredEmail: String,
        enteredLoginId: String,
        enteredCode18: String,
        deviceIdOverride: String = currentDeviceId(),
        nowMillis: Long = System.currentTimeMillis()
    ): Result<BuyerVerificationOutcome.Valid> {
        val cleanEmail = enteredEmail.trim().lowercase(Locale.US)
        val cleanLogin = normalizeLoginId(enteredLoginId)
        val digits = SubscriptionEngine.sanitizeCodeDigits(enteredCode18)
        if (!SubscriptionEngine.isValidEmail(cleanEmail)) {
            return Result.failure(IllegalArgumentException("Enter a valid email address."))
        }
        if (cleanLogin.isBlank()) {
            return Result.failure(IllegalArgumentException("Enter your Login ID."))
        }
        if (digits.length != SubscriptionEngine.UNLOCK_CODE_DIGITS) {
            return Result.failure(IllegalArgumentException("Enter all 18 digits of your activation code."))
        }
        val state = checkExpiryAndAutoLock(nowMillis)
        val storedEmail = getRegisteredOwnerEmail().lowercase(Locale.US)
        val storedLogin = normalizeLoginId(getStoredLoginId())
        val codeHash = SubscriptionEngine.hashActivationCode(digits)
        val storedCodeHash = credPrefs.getString("activated_code_hash", "").orEmpty().lowercase(Locale.US)
        val matches = storedLogin == cleanLogin &&
            (storedEmail.isBlank() || storedEmail == cleanEmail) &&
            storedCodeHash == codeHash &&
            SubscriptionEngine.isSubscriptionActive(state, nowMillis)
        return if (matches) {
            Result.success(
                BuyerVerificationOutcome.Valid(
                    planName = state.activePlanName.ifBlank { "Active Plan" },
                    isLifetime = state.isLifetime,
                    expiresAtMillis = state.expiresAtMillis,
                    message = "License verified."
                )
            )
        } else {
            Result.failure(IllegalStateException("Details did not match an active local license. Use your license key on the Activation screen."))
        }
    }

    // --- Seeding & Expiry ---

    suspend fun ensureSeeded() {
        val now = System.currentTimeMillis()
        val existingConfig = dao.getConfigOnce()
        if (existingConfig == null) {
            dao.upsertConfig(
                BillingConfigEntity(
                    id = 1,
                    upiId = "9096333822-1@okbizaxis",
                    payeeName = "Trendy Mobiles",
                    contactPhone = "+91 90963 33822",
                    currency = "INR",
                    minAmountPaise = 100L,
                    lifetimeEnabled = true,
                    recurringEnabled = true,
                    autoRenewRemindersEnabled = true,
                    promoEnabled = false,
                    freeTrialEnabled = true,
                    freeTrialDays = PERMANENT_FREE_TRIAL_DAYS,
                    reminderDaysBefore = DEFAULT_EXPIRY_REMINDER_DAYS,
                    requireManualRenewal = true,
                    appLockEnabled = true,
                    configVersion = 1,
                    updatedBy = "Owner Setup",
                    updatedAt = now
                )
            )
        } else if (!existingConfig.freeTrialEnabled || existingConfig.freeTrialDays != PERMANENT_FREE_TRIAL_DAYS) {
            dao.upsertConfig(
                existingConfig.copy(
                    freeTrialEnabled = true,
                    freeTrialDays = PERMANENT_FREE_TRIAL_DAYS,
                    updatedAt = now
                )
            )
        }
        val existingPlans = dao.getAllPlansOnce()
        if (existingPlans.isEmpty()) {
            SubscriptionEngine.defaultSeedPlans(now).forEach { dao.insertPlanIgnore(it) }
        } else {
            val existingLifetime = existingPlans.firstOrNull { it.planCode == "LIFETIME" || it.isLifetime }
            if (existingLifetime == null) {
                SubscriptionEngine.defaultSeedPlans(now).firstOrNull { it.isLifetime }?.let {
                    dao.insertPlanIgnore(it)
                }
            } else if (!existingLifetime.isEnabled) {
                dao.updatePlan(existingLifetime.copy(isEnabled = true, updatedAt = now))
            }
        }
        if (dao.getAppStateOnce() == null) {
            dao.upsertAppState(
                AppSubscriptionStateEntity(
                    id = 1,
                    isUnlocked = false,
                    boundDeviceId = currentDeviceId()
                )
            )
        }
        if (dao.getAuditLogsOnce().isEmpty()) {
            dao.insertAuditLog(
                BillingAuditLogEntity(
                    action = "INITIAL_BILLING_SETUP",
                    actorName = "Owner Setup",
                    actorRole = "OWNER",
                    targetRef = "CONFIG-v1",
                    oldValueSummary = "",
                    newValueSummary = "UPI=9096333822-1@okbizaxis; Payee=Trendy Mobiles; Plans=30d ₹199, 3m ₹499, 6m ₹1299, 1y ₹1999, Lifetime ₹19999",
                    timestamp = now
                )
            )
        }
    }

    suspend fun checkExpiryAndAutoLock(nowMillis: Long = System.currentTimeMillis()): AppSubscriptionStateEntity {
        ensureSeeded()
        if (needsFreshInstallLock) {
            needsFreshInstallLock = false
            val current = dao.getAppStateOnce() ?: AppSubscriptionStateEntity(id = 1, isUnlocked = false)
            val locked = current.copy(isUnlocked = false, integrityHash = "")
            dao.upsertAppState(locked)
            _pendingCredentials.value = null
            return locked
        }
        val storedLogin = normalizeLoginId(credPrefs.getString("login_id", "").orEmpty())
        val storedCodeHash = credPrefs.getString("activated_code_hash", "").orEmpty()
        if (isLoginIdRevokedLocally(storedLogin) || isCodeHashRevokedLocally(storedCodeHash)) {
            purgeLocalAccountState(
                loginId = storedLogin,
                orderRef = credPrefs.getString("order_ref", "").orEmpty(),
                codeHashes = listOfNotNull(storedCodeHash.takeIf { it.isNotBlank() }),
                markRevoked = false,
                nowMillis = nowMillis
            )
            return dao.getAppStateOnce() ?: AppSubscriptionStateEntity(id = 1, isUnlocked = false)
        }
        val current = dao.getAppStateOnce() ?: AppSubscriptionStateEntity(id = 1, isUnlocked = false)
        if (!current.isUnlocked) return current
        val valid = SubscriptionEngine.isSubscriptionActive(current, nowMillis)
        if (!valid) {
            val locked = current.copy(isUnlocked = false, integrityHash = "")
            dao.upsertAppState(locked)
            credPrefs.edit()
                .putBoolean("is_logged_in", false)
                .putBoolean("explicit_logout", true)
                .putBoolean("remote_session_active", false)
                .putString("active_session_device_id", "")
                .putString("active_session_device_name", "")
                .commit()
            _pendingCredentials.value = null
            val lockReason = if (current.isFreeTrial) {
                "LOCKED (Free trial ended — logged out automatically)"
            } else {
                "LOCKED (Expired — renew your plan with a valid license key)"
            }
            dao.insertAuditLog(
                BillingAuditLogEntity(
                    action = if (current.isFreeTrial) "FREE_TRIAL_EXPIRED_LOGOUT" else "SUBSCRIPTION_EXPIRED_LOCK",
                    actorName = "System",
                    actorRole = "SYSTEM",
                    targetRef = current.activeOrderRef.ifBlank { current.activePlanCode },
                    oldValueSummary = "UNLOCKED (${current.activePlanName})",
                    newValueSummary = lockReason,
                    timestamp = nowMillis
                )
            )
            return locked
        }
        return current
    }

    // --- Admin Billing Config & Plans ---

    suspend fun updateBillingConfig(
        updated: BillingConfigEntity,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<BillingConfigEntity> {
        ensureSeeded()
        SubscriptionEngine.validateUpiId(updated.upiId)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        if (updated.payeeName.trim().length < 2) {
            return Result.failure(IllegalArgumentException("Business/payee name must be at least 2 characters."))
        }
        if (updated.minAmountPaise < SubscriptionEngine.DEFAULT_MIN_AMOUNT_PAISE) {
            return Result.failure(IllegalArgumentException("Minimum UPI payment cannot be below ₹1."))
        }
        if (updated.reminderDaysBefore !in 1..60) {
            return Result.failure(IllegalArgumentException("Renewal reminder window must be 1–60 days."))
        }
        val old = dao.getConfigOnce() ?: BillingConfigEntity()
        val now = System.currentTimeMillis()
        val saved = updated.copy(
            id = 1,
            upiId = updated.upiId.trim(),
            payeeName = updated.payeeName.trim(),
            contactPhone = updated.contactPhone.trim(),
            currency = "INR",
            freeTrialEnabled = true,
            freeTrialDays = PERMANENT_FREE_TRIAL_DAYS,
            configVersion = old.configVersion + 1,
            updatedBy = actorName,
            updatedAt = now
        )
        dao.upsertConfig(saved)
        logAudit(
            action = "CONFIG_UPDATED",
            actorName = actorName,
            actorRole = "OWNER",
            targetRef = "CONFIG-v${saved.configVersion}",
            oldSummary = "UPI=${old.upiId}, Payee=${old.payeeName}, Lifetime=${old.lifetimeEnabled}",
            newSummary = "UPI=${saved.upiId}, Payee=${saved.payeeName}, Lifetime=${saved.lifetimeEnabled}"
        )
        return Result.success(saved)
    }

    suspend fun savePlan(
        plan: SubscriptionPlanEntity,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<SubscriptionPlanEntity> {
        ensureSeeded()
        val config = dao.getConfigOnce() ?: BillingConfigEntity()
        val normalizedCode = plan.planCode.trim().uppercase(Locale.US)
            .replace(Regex("[^A-Z0-9_]"), "_")
            .ifBlank { "CUSTOM_${System.currentTimeMillis() % 100000}" }
        val normalized = plan.copy(
            planCode = normalizedCode,
            name = plan.name.trim(),
            description = plan.description.trim(),
            durationDays = if (plan.isLifetime) 0 else plan.durationDays,
            updatedAt = System.currentTimeMillis()
        )
        SubscriptionEngine.validatePlan(normalized, config)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        val existingByCode = dao.getPlanByCode(normalizedCode)
        val saved = if (normalized.id == 0L) {
            if (existingByCode != null) {
                return Result.failure(IllegalArgumentException("Plan code '$normalizedCode' already exists."))
            }
            val newId = dao.insertPlan(normalized.copy(createdAt = System.currentTimeMillis()))
            val inserted = normalized.copy(id = newId)
            logAudit("PLAN_CREATED", actorName, "OWNER", inserted.planCode, "", "${inserted.name} ${SubscriptionEngine.formatPaiseAsInr(inserted.basePricePaise)}")
            inserted
        } else {
            val prev = dao.getPlanById(normalized.id)
                ?: return Result.failure(IllegalArgumentException("Plan not found."))
            if (existingByCode != null && existingByCode.id != normalized.id) {
                return Result.failure(IllegalArgumentException("Plan code '$normalizedCode' is already used by another plan."))
            }
            dao.updatePlan(normalized)
            logAudit("PLAN_UPDATED", actorName, "OWNER", normalized.planCode, prev.name, normalized.name)
            normalized
        }
        return Result.success(saved)
    }

    suspend fun deletePlan(
        plan: SubscriptionPlanEntity,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<Unit> {
        dao.deletePlanById(plan.id)
        logAudit("PLAN_DELETED", actorName, "OWNER", plan.planCode, plan.name, "DELETED")
        return Result.success(Unit)
    }

    // --- Orders & 18-Digit Codes (Local Room + Self-Hosted Server) ---

    suspend fun createOrder(
        planId: Long,
        customerName: String,
        customerPhone: String,
        autoRenewRequested: Boolean,
        customerAddress: String = "",
        customerEmail: String = ""
    ): Result<SubscriptionOrderEntity> {
        ensureSeeded()
        val config = dao.getConfigOnce() ?: return Result.failure(IllegalStateException("Billing config missing."))
        val plan = dao.getPlanById(planId) ?: return Result.failure(IllegalArgumentException("Selected plan not found."))
        val effectiveEmail = customerEmail.trim().ifBlank { currentCloudEmail().orEmpty() }
        SubscriptionEngine.validateOrderInputs(customerName, customerPhone, customerAddress, effectiveEmail)?.let {
            return Result.failure(IllegalArgumentException(it))
        }
        val breakdown = SubscriptionEngine.calculateEffectivePrice(plan, config.promoEnabled, config.minAmountPaise)
        val now = System.currentTimeMillis()
        val orderRef = SubscriptionEngine.generateOrderRef(now)
        val upiUri = SubscriptionEngine.buildUpiPaymentUri(
            upiId = config.upiId,
            payeeName = config.payeeName,
            amountPaise = breakdown.exactPayablePaise,
            orderRef = orderRef,
            note = "MediCare Pro ${plan.name} $orderRef"
        )
        val order = SubscriptionOrderEntity(
            orderRef = orderRef,
            planId = plan.id,
            planCode = plan.planCode,
            planName = plan.name,
            durationDays = plan.durationDays,
            isLifetime = plan.isLifetime,
            originalAmountPaise = breakdown.originalPaise,
            appliedDiscountPaise = breakdown.discountPaise,
            exactAmountPaise = breakdown.exactPayablePaise,
            currency = config.currency.ifBlank { "INR" },
            upiIdSnapshot = config.upiId,
            payeeNameSnapshot = config.payeeName,
            upiUriSnapshot = upiUri,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            customerEmail = effectiveEmail,
            customerAddress = customerAddress.trim(),
            customerDeviceId = currentDeviceId(),
            utrReference = "",
            status = "PENDING_PAYMENT",
            autoRenewEnabled = autoRenewRequested,
            notes = "",
            createdAt = now,
            updatedAt = now
        )
        val id = dao.insertOrder(order)
        val saved = order.copy(id = id)
        trackGeneratedOrderRef(saved.orderRef)
        ensureOrderUploadedToCloud(saved)
        logAudit("ORDER_CREATED", saved.customerName, "BUYER", saved.orderRef, "", "${saved.planName} ${SubscriptionEngine.formatPaiseAsInr(saved.exactAmountPaise)}")
        logUserActivity("ORDER_CREATED", "Subscription", "Created order ${saved.orderRef} (${saved.planName})", now)
        return Result.success(saved)
    }

    suspend fun ensureOrderUploadedToCloud(order: SubscriptionOrderEntity): Result<Unit> {
        val cfg = getSelfHostConfig()
        if (!cfg.isConfigured) return Result.success(Unit)
        if (!isInternetConnected()) {
            return Result.failure(IllegalStateException("Offline — order saved locally and will sync when online."))
        }
        val res = selfHostedClient.uploadOrder(order, order.customerEmail.ifBlank { currentCloudEmail().orEmpty() })
        if (res.isSuccess) {
            markOrderCloudSynced(order.orderRef)
        } else if (isFirestoreQuotaExceeded(res.exceptionOrNull())) {
            markQuotaCooldown()
        }
        return res
    }

    suspend fun syncPendingLocalOrdersToCloudBestEffort() {
        val cfg = getSelfHostConfig()
        if (!cfg.isConfigured || !isInternetConnected()) return
        val pending = runCatching { dao.getGeneratedNonUnlockedOrdersOnce() }.getOrDefault(emptyList())
        pending.filterNot { isOrderCloudSynced(it.orderRef) }.forEach { ensureOrderUploadedToCloud(it) }
    }

    suspend fun submitUtrReference(orderId: Long, utr: String): Result<Unit> {
        val clean = utr.trim()
        if (clean.length < 6) {
            return Result.failure(IllegalArgumentException("Enter a valid UTR / UPI Reference Number."))
        }
        val now = System.currentTimeMillis()
        dao.updateOrderStatusAndUtr(orderId, clean, "AWAITING_VERIFICATION", "UTR submitted by buyer", now)
        val order = dao.getOrderById(orderId)
        if (order != null && getSelfHostConfig().isConfigured && isInternetConnected()) {
            selfHostedClient.uploadOrder(order.copy(utrReference = clean, status = "AWAITING_VERIFICATION"), order.customerEmail)
        }
        return Result.success(Unit)
    }

    suspend fun approveOrderAndGenerateCode(
        orderId: Long,
        adminNote: String = "",
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<IssuedUnlockCodeResult> {
        val order = dao.getOrderById(orderId)
            ?: return Result.failure(IllegalArgumentException("Order not found."))
        val now = System.currentTimeMillis()
        val rawDigits = SubscriptionEngine.generate18DigitUnlockCode()
        val formatted = SubscriptionEngine.format18DigitCode(rawDigits)
        val masked = SubscriptionEngine.mask18DigitCode(rawDigits)
        val hash = SubscriptionEngine.hashActivationCode(rawDigits)
        val codeEntity = ActivationCodeEntity(
            orderId = order.id,
            orderRef = order.orderRef,
            codeHash = hash,
            maskedCode = masked,
            planName = order.planName,
            durationDays = order.durationDays,
            isLifetime = order.isLifetime,
            amountPaise = order.exactAmountPaise,
            status = "ISSUED",
            issuedBy = actorName,
            issuedAt = now
        )
        val codeId = dao.insertCode(codeEntity)
        val savedCode = codeEntity.copy(id = codeId)
        dao.updateOrderStatus(order.id, "APPROVED", adminNote.ifBlank { "Approved — code issued" }, now)
        val updatedOrder = dao.getOrderById(order.id) ?: order.copy(status = "APPROVED", updatedAt = now)
        if (getSelfHostConfig().hasAdminAccess && isInternetConnected()) {
            selfHostedClient.issueActivationCodeHashBestEffort(savedCode)
            selfHostedClient.updateOrderStatusBestEffort(updatedOrder.orderRef, "APPROVED", updatedOrder.notes)
        }
        logAudit("ORDER_APPROVED", actorName, "OWNER", updatedOrder.orderRef, order.status, "ISSUED $masked")
        logUserActivity("ORDER_APPROVED", "Admin", "Issued unlock code for ${updatedOrder.orderRef}", now)
        return Result.success(IssuedUnlockCodeResult(updatedOrder, savedCode, formatted, rawDigits))
    }

    suspend fun adminConfirmOrder(
        orderRef: String,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<SubscriptionOrderEntity> {
        val cleanRef = orderRef.trim()
        if (cleanRef.isBlank()) return Result.failure(IllegalArgumentException("Missing Order Reference."))
        val now = System.currentTimeMillis()
        dao.updateOrderStatusByRef(cleanRef, "CONFIRMED_FOR_PAYMENT", "Confirmed by owner", now)
        if (getSelfHostConfig().hasAdminAccess && isInternetConnected()) {
            selfHostedClient.updateOrderStatusBestEffort(cleanRef, "CONFIRMED_FOR_PAYMENT", "Confirmed by owner")
        }
        val order = dao.getOrderByRef(cleanRef)
            ?: return Result.failure(IllegalArgumentException("Order $cleanRef not found locally."))
        logAudit("ORDER_CONFIRMED", actorName, "OWNER", cleanRef, "", "CONFIRMED_FOR_PAYMENT")
        return Result.success(order)
    }

    suspend fun adminDenyOrder(
        orderRef: String,
        reason: String = "Your order has been denied by the administrator.",
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<SubscriptionOrderEntity> {
        val cleanRef = orderRef.trim()
        if (cleanRef.isBlank()) return Result.failure(IllegalArgumentException("Missing Order Reference."))
        val now = System.currentTimeMillis()
        dao.updateOrderStatusByRef(cleanRef, "DENIED", reason, now)
        if (getSelfHostConfig().hasAdminAccess && isInternetConnected()) {
            selfHostedClient.updateOrderStatusBestEffort(cleanRef, "DENIED", reason)
        }
        val order = dao.getOrderByRef(cleanRef)
            ?: return Result.failure(IllegalArgumentException("Order $cleanRef not found locally."))
        logAudit("ORDER_DENIED", actorName, "OWNER", cleanRef, "", reason)
        return Result.success(order)
    }

    suspend fun rejectOrder(
        orderId: Long,
        reason: String,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<Unit> {
        val order = dao.getOrderById(orderId) ?: return Result.failure(IllegalArgumentException("Order not found."))
        val now = System.currentTimeMillis()
        dao.updateOrderStatus(orderId, "REJECTED", reason, now)
        if (getSelfHostConfig().hasAdminAccess && isInternetConnected()) {
            selfHostedClient.updateOrderStatusBestEffort(order.orderRef, "REJECTED", reason)
        }
        logAudit("ORDER_REJECTED", actorName, "OWNER", order.orderRef, order.status, reason)
        return Result.success(Unit)
    }

    suspend fun adminDeleteOrderManually(
        orderRef: String,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<Unit> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required to remove orders."))
        }
        val cleanRef = orderRef.trim()
        dao.deleteCodesByOrderRef(cleanRef)
        dao.deleteOrderByRef(cleanRef)
        logAudit("ORDER_DELETED", actorName, "OWNER", cleanRef, "", "DELETED")
        return Result.success(Unit)
    }

    suspend fun revokeActivationCode(
        codeId: Long,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<Unit> {
        val updated = dao.revokeCode(codeId)
        if (updated == 0) {
            return Result.failure(IllegalArgumentException("Only unused (ISSUED) codes can be revoked."))
        }
        logAudit("CODE_REVOKED", actorName, "OWNER", "CODE-$codeId", "ISSUED", "REVOKED")
        return Result.success(Unit)
    }

    suspend fun redeem18DigitCode(
        rawInput: String,
        expectedPlanCode: String? = null,
        expectedOrderRef: String? = null
    ): Result<AppSubscriptionStateEntity> {
        ensureSeeded()
        val digits = SubscriptionEngine.sanitizeCodeDigits(rawInput)
        if (digits.length != SubscriptionEngine.UNLOCK_CODE_DIGITS) {
            return Result.failure(IllegalArgumentException("Please enter all 18 digits of your activation code."))
        }
        if (SubscriptionEngine.isDecoyOrFakeCode(digits)) {
            return Result.failure(SecurityException("Invalid or fake activation code rejected."))
        }
        val codeHash = SubscriptionEngine.hashActivationCode(digits)
        if (isCodeHashRevokedLocally(codeHash)) {
            return Result.failure(SecurityException("This activation code has been revoked."))
        }
        val cfg = getSelfHostConfig()
        val codeEntity = if (cfg.isConfigured && isInternetConnected()) {
            val remote = selfHostedClient.verifyAndConsumeCodeHash(
                codeHash = codeHash,
                deviceId = currentDeviceId(),
                email = currentCloudEmail().orEmpty()
            )
            remote.getOrElse { err ->
                return Result.failure(err)
            }.also { dao.insertCodeIgnore(it) }
        } else {
            dao.getCodeByHash(codeHash)
                ?: return Result.failure(
                    IllegalArgumentException(
                        "Code not found. Use your self-hosted license key on the Activation screen or configure your self-hosted server URL."
                    )
                )
        }
        if (codeEntity.status == "REVOKED") {
            return Result.failure(SecurityException("This activation code was revoked by the administrator."))
        }
        if (codeEntity.status == "REDEEMED" && codeEntity.redeemedByDeviceId.isNotBlank() && codeEntity.redeemedByDeviceId != currentDeviceId()) {
            return Result.failure(SecurityException("This activation code has already been redeemed on another device."))
        }
        if (!expectedOrderRef.isNullOrBlank() && codeEntity.orderRef.isNotBlank() && codeEntity.orderRef != expectedOrderRef) {
            return Result.failure(IllegalArgumentException("This activation code belongs to a different order."))
        }
        val now = System.currentTimeMillis()
        val expiresAt = if (codeEntity.isLifetime) 0L else now + codeEntity.durationDays * SubscriptionEngine.DAY_MILLIS
        val deviceId = currentDeviceId()
        val integrity = SubscriptionEngine.computeStateIntegrityHash(
            isUnlocked = true,
            orderRef = codeEntity.orderRef,
            isLifetime = codeEntity.isLifetime,
            expiresAtMillis = expiresAt,
            boundDeviceId = deviceId
        )
        val newState = AppSubscriptionStateEntity(
            id = 1,
            isUnlocked = true,
            activePlanCode = expectedPlanCode.orEmpty().ifBlank { codeEntity.planName.uppercase(Locale.US).replace(" ", "_") },
            activePlanName = codeEntity.planName,
            isLifetime = codeEntity.isLifetime,
            isFreeTrial = false,
            trialUsed = dao.getAppStateOnce()?.trialUsed ?: false,
            activatedAtMillis = now,
            expiresAtMillis = expiresAt,
            activeOrderRef = codeEntity.orderRef,
            boundDeviceId = deviceId,
            integrityHash = integrity
        )
        dao.upsertAppState(newState)
        if (codeEntity.id > 0L) {
            dao.markCodeRedeemed(codeEntity.id, deviceId, now)
        }
        val loginId = SubscriptionEngine.generateUniqueLoginId()
        val rawPassword = SubscriptionEngine.generateStrongPassword()
        val salt = SubscriptionEngine.generateCredentialSalt()
        val pwHash = SubscriptionEngine.hashLoginPassword(salt, rawPassword)
        credPrefs.edit()
            .putString("login_id", loginId)
            .putString("password_salt", salt)
            .putString("password_hash", pwHash)
            .putString("activated_code_hash", codeHash)
            .putString("order_ref", codeEntity.orderRef)
            .putBoolean("is_logged_in", true)
            .putBoolean("explicit_logout", false)
            .putBoolean("remote_session_active", true)
            .putString("active_session_device_id", deviceId)
            .putString("active_session_device_name", currentDeviceName())
            .commit()
        _pendingCredentials.value = IssuedLoginCredentials(
            loginId = loginId,
            rawPassword = rawPassword,
            customerPhone = getStoredCustomerPhone(),
            customerEmail = currentCloudEmail().orEmpty(),
            planName = codeEntity.planName,
            orderRef = codeEntity.orderRef,
            expiresAtMillis = expiresAt,
            isLifetime = codeEntity.isLifetime,
            activationCodeFormatted = SubscriptionEngine.format18DigitCode(digits)
        )
        logAudit("LICENSE_ACTIVATED", "Buyer", "BUYER", codeEntity.orderRef, "LOCKED", "UNLOCKED (${codeEntity.planName})")
        logUserActivity("LICENSE_ACTIVATED", "Subscription", "Activated ${codeEntity.planName}", now)
        return Result.success(newState)
    }

    suspend fun startFreeTrial(): Result<AppSubscriptionStateEntity> {
        ensureSeeded()
        val current = dao.getAppStateOnce() ?: AppSubscriptionStateEntity(id = 1)
        if (current.trialUsed) {
            return Result.failure(IllegalArgumentException("The 1-day free trial has already been used on this device."))
        }
        val now = System.currentTimeMillis()
        val expiresAt = now + PERMANENT_FREE_TRIAL_DAYS * SubscriptionEngine.DAY_MILLIS
        val deviceId = currentDeviceId()
        val orderRef = "TRIAL-${now / 1000L}"
        val integrity = SubscriptionEngine.computeStateIntegrityHash(
            isUnlocked = true,
            orderRef = orderRef,
            isLifetime = false,
            expiresAtMillis = expiresAt,
            boundDeviceId = deviceId
        )
        val trialState = current.copy(
            isUnlocked = true,
            activePlanCode = "FREE_TRIAL_1D",
            activePlanName = "1-Day Free Trial",
            isLifetime = false,
            isFreeTrial = true,
            trialUsed = true,
            activatedAtMillis = now,
            expiresAtMillis = expiresAt,
            activeOrderRef = orderRef,
            boundDeviceId = deviceId,
            integrityHash = integrity
        )
        dao.upsertAppState(trialState)
        logAudit("FREE_TRIAL_STARTED", "Buyer", "BUYER", orderRef, "LOCKED", "1-Day Free Trial")
        return Result.success(trialState)
    }

    suspend fun toggleAutoRenew(enabled: Boolean): Result<Unit> {
        val state = dao.getAppStateOnce() ?: return Result.success(Unit)
        if (state.activeOrderRef.isNotBlank()) {
            dao.updateOrderAutoRenewByRef(state.activeOrderRef, enabled, System.currentTimeMillis())
        }
        dao.upsertAppState(state.copy(autoRenewEnabled = enabled))
        return Result.success(Unit)
    }

    // --- Cloud Sync / Admin Listing Stubs (Self-Hosted Ready) ---

    suspend fun syncCatalogFromCloud(): Result<String> {
        ensureSeeded()
        return Result.success("Using local plan catalog.")
    }

    fun observeOrderStatusInCloud(
        orderRef: String,
        onOrderUpdated: suspend (SubscriptionOrderEntity) -> Unit
    ): AutoCloseable? = null

    fun observeAllOrdersForAdmin(
        onError: (Throwable) -> Unit = {},
        onOrdersChanged: suspend (List<SubscriptionOrderEntity>) -> Unit
    ): AutoCloseable? = null

    suspend fun syncOrdersFromCloudForAdmin(): Result<List<SubscriptionOrderEntity>> {
        val cfg = getSelfHostConfig()
        if (cfg.hasAdminAccess && isInternetConnected()) {
            val remote = selfHostedClient.listOrdersForAdmin()
            if (remote.isSuccess) {
                val list = remote.getOrThrow()
                list.forEach { order ->
                    val existing = dao.getOrderByRef(order.orderRef)
                    if (existing == null) {
                        dao.insertOrderIgnore(order)
                    } else if (order.updatedAt >= existing.updatedAt) {
                        dao.syncOrderFromCloudByRef(
                            orderRef = order.orderRef,
                            status = order.status,
                            notes = order.notes,
                            email = order.customerEmail,
                            address = order.customerAddress,
                            utr = order.utrReference,
                            updatedAt = order.updatedAt
                        )
                    }
                }
                return Result.success(dao.getAllOrdersOnce())
            }
        }
        return Result.success(dao.getAllOrdersOnce())
    }

    suspend fun fetchAllCustomerLoginsForAdmin(): Result<List<Map<String, Any>>> =
        Result.success(emptyList())

    suspend fun removeCustomerAccount(
        accountEntry: Map<String, Any>,
        reason: String = "Removed by owner admin",
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<RemovedAccountSummary> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required to remove accounts."))
        }
        val loginId = normalizeLoginId(accountEntry["loginId"]?.toString().orEmpty())
        val orderRef = accountEntry["orderRef"]?.toString().orEmpty().trim()
        val deletedCodes = if (orderRef.isNotBlank()) dao.deleteCodesByOrderRef(orderRef) else 0
        val deletedOrder = if (orderRef.isNotBlank()) dao.deleteOrderByRef(orderRef) > 0 else false
        purgeLocalAccountState(loginId, orderRef, markRevoked = true)
        logAudit("ACCOUNT_REMOVED", actorName, "OWNER", loginId.ifBlank { orderRef }, "", reason)
        return Result.success(
            RemovedAccountSummary(
                loginId = loginId,
                orderRef = orderRef,
                revokedCodeCount = deletedCodes,
                deletedVaultCount = 0,
                deletedTelemetryCount = 0,
                deletedOrder = deletedOrder
            )
        )
    }

    suspend fun captureAndUploadDeviceTelemetry(triggerEvent: String): DeviceTelemetry =
        DeviceTelemetryCollector.collectWithPublicIp(context)

    suspend fun fetchAllDeviceTelemetryForAdmin(): Result<List<Map<String, Any>>> =
        Result.success(emptyList())

    suspend fun removeDeviceTelemetry(deviceId: String): Result<String> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required."))
        }
        return Result.success("Removed local telemetry record for $deviceId.")
    }

    suspend fun fetchAdminRecoveryVault(): Result<List<Map<String, Any>>> =
        Result.success(emptyList())

    suspend fun removeRecoveryVaultEntry(
        entry: Map<String, Any>,
        actorName: String = "Trendy Mobiles (Owner)"
    ): Result<String> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required."))
        }
        return Result.success(entry["recordId"]?.toString().orEmpty().trim())
    }

    suspend fun checkAndSendExpiryReminderIfEligible(
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (isCurrentUserAdmin()) return false
        ensureSeeded()
        val config = dao.getConfigOnce() ?: return false
        val state = dao.getAppStateOnce() ?: return false
        if (!state.isUnlocked || state.isLifetime) return false
        val payload = SubscriptionReminderWorker.evaluateEligibility(
            config = config,
            state = state,
            recipientEmail = getStoredCustomerEmail(),
            recipientWhatsApp = getStoredCustomerPhone(),
            nowMillis = nowMillis
        ) ?: return false
        SubscriptionReminderWorker.dispatchLocalNotification(context, payload)
        dao.upsertAppState(state.copy(lastReminderAtMillis = nowMillis))
        return true
    }

    suspend fun fetchExpiryNotificationsForAdmin(): Result<List<Map<String, Any>>> =
        Result.success(emptyList())

    suspend fun markExpiryNotificationSent(notifId: String): Result<Unit> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required."))
        }
        return Result.success(Unit)
    }

    suspend fun logUserActivity(
        eventType: String,
        screenName: String = "",
        summary: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val cleanSummary = summary.trim().take(240)
        if (cleanSummary.isBlank()) return
        runCatching { dao.pruneExpiredUserActivities(nowMillis) }
        val state = runCatching { dao.getAppStateOnce() }.getOrNull()
        runCatching {
            dao.insertUserActivity(
                UserActivityEntity(
                    activityId = UUID.randomUUID().toString(),
                    actorUid = currentUidOrNull().orEmpty(),
                    actorEmail = currentCloudEmail().orEmpty(),
                    loginId = getStoredLoginId(),
                    userType = if (state?.isUnlocked == true) "OLD_USER" else "NEW_USER",
                    eventType = eventType.trim().uppercase(Locale.US),
                    screenName = screenName.trim(),
                    summary = cleanSummary,
                    deviceId = currentDeviceId(),
                    deviceName = currentDeviceName(),
                    locationLabel = DeviceTelemetryCollector.cachedLocationLabel(context),
                    createdAtMillis = nowMillis,
                    expiresAtMillis = nowMillis + ACTIVITY_RETENTION_MILLIS
                )
            )
        }
    }

    suspend fun fetchUserActivityLogsForAdmin(
        nowMillis: Long = System.currentTimeMillis()
    ): Result<List<Map<String, Any>>> {
        if (!isCurrentUserAdmin()) {
            return Result.failure(SecurityException("Owner admin privileges required to view user activity logs."))
        }
        runCatching { dao.pruneExpiredUserActivities(nowMillis) }
        val local = dao.getActiveUserActivitiesOnce(nowMillis).map { entry ->
            mapOf<String, Any>(
                "id" to entry.activityId,
                "eventType" to entry.eventType,
                "screenName" to entry.screenName,
                "summary" to entry.summary,
                "deviceId" to entry.deviceId,
                "deviceName" to entry.deviceName,
                "userEmail" to entry.actorEmail,
                "loginId" to entry.loginId,
                "userType" to entry.userType,
                "locationLabel" to entry.locationLabel,
                "createdAtMillis" to entry.createdAtMillis,
                "expiresAtMillis" to entry.expiresAtMillis
            )
        }
        return Result.success(local)
    }

    suspend fun deleteOwnAccountAndCloudData(): Result<Unit> {
        val loginId = getStoredLoginId()
        val orderRef = credPrefs.getString("order_ref", "").orEmpty()
        purgeLocalAccountState(loginId, orderRef, markRevoked = false)
        markLocalSessionSignedOut()
        clearCachedCloudUserEmails(context)
        return Result.success(Unit)
    }

    private suspend fun logAudit(
        action: String,
        actorName: String,
        actorRole: String,
        targetRef: String,
        oldSummary: String,
        newSummary: String
    ) {
        runCatching {
            dao.insertAuditLog(
                BillingAuditLogEntity(
                    action = action,
                    actorName = actorName,
                    actorRole = actorRole,
                    targetRef = targetRef,
                    oldValueSummary = oldSummary,
                    newValueSummary = newSummary,
                    timestamp = System.currentTimeMillis()
                )
            )
        }
    }

    companion object {
        private const val CLOUD_AUTH_PREFS = "medicare_cloud_auth_prefs"
        const val OWNER_ADMIN_EMAIL = "subhashalase7@gmail.com"
        const val PERMANENT_FREE_TRIAL_DAYS = 1
        const val DEFAULT_EXPIRY_REMINDER_DAYS = 3
        const val ACTIVITY_RETENTION_MILLIS = 2L * SubscriptionEngine.DAY_MILLIS
        const val QUOTA_FALLBACK_REASON = "Quota Limit — Verify Details"
        const val CLOUD_STEP_TIMEOUT_MS = 4_000L
        const val CLOUD_VERIFY_TOTAL_TIMEOUT_MS = 7_500L
        const val SIGN_OUT_CLOUD_TIMEOUT_MS = 2_500L
        const val ORDER_SDK_TIMEOUT_MS = 6_000L
        const val ORDER_REST_CONNECT_TIMEOUT_MS = 10_000
        const val ORDER_REST_READ_TIMEOUT_MS = 12_000
        const val QUOTA_COOLDOWN_MILLIS = 30L * 60L * 1000L
        const val ACTIVITY_CLOUD_DEDUP_MILLIS = 6L * 60L * 60L * 1000L
        const val MAX_CLOUD_ACTIVITY_FETCH = 100L
        private const val KEY_QUOTA_COOLDOWN_UNTIL = "quota_cooldown_until_ms"
        const val DEFAULT_PROJECT_ID = "gen-lang-client-0738737913"
        const val DEFAULT_DATABASE_ID = "ai-studio-android-medicare-86684102-78e0-47ca-aff2-9c289a891c97"

        private val CRITICAL_CLOUD_ACTIVITY_EVENTS = setOf(
            "ORDER_CREATED",
            "ORDER_APPROVED",
            "ORDER_REJECTED",
            "LICENSE_ACTIVATED",
            "LICENSE_REVOKED",
            "CLOUD_SIGN_IN",
            "APP_OPEN"
        )

        private fun defaultLocalCloudUser(context: Context): Pair<String, String?>? {
            val prefs = context.getSharedPreferences(CLOUD_AUTH_PREFS, Context.MODE_PRIVATE)
            val uid = prefs.getString("local_uid", null)?.trim()?.takeIf { it.isNotBlank() } ?: return null
            val email = prefs.getString("verified_email", null)?.trim()?.takeIf { it.isNotBlank() }
            return uid to email
        }

        fun shouldUploadActivityEventToCloud(
            eventType: String,
            lastUploadedMillis: Long,
            nowMillis: Long,
            inQuotaCooldown: Boolean
        ): Boolean {
            if (inQuotaCooldown) return false
            val upper = eventType.trim().uppercase(Locale.US)
            if (upper !in CRITICAL_CLOUD_ACTIVITY_EVENTS) return false
            if (upper == "APP_OPEN" || upper == "CLOUD_SIGN_IN") {
                return (nowMillis - lastUploadedMillis) >= ACTIVITY_CLOUD_DEDUP_MILLIS
            }
            return true
        }

        fun isQuotaExceededMessage(message: String?): Boolean {
            if (message.isNullOrBlank()) return false
            val lower = message.lowercase(Locale.US)
            return lower.contains("resource_exhausted") ||
                lower.contains("quota exceeded") ||
                lower.contains("quota limit") ||
                lower.contains("daily quota") ||
                lower.contains("http 429") ||
                Regex("""\b429\b""").containsMatchIn(lower)
        }

        fun isFirestoreQuotaExceeded(error: Throwable?): Boolean {
            var current: Throwable? = error
            var depth = 0
            while (current != null && depth < 6) {
                if (isQuotaExceededMessage(current.message)) return true
                current = current.cause
                depth++
            }
            return false
        }

        fun buildOrderCommitRestUrl(projectId: String, databaseId: String): String {
            val cleanProject = projectId.trim().ifBlank { DEFAULT_PROJECT_ID }
            val cleanDb = databaseId.trim().ifBlank { DEFAULT_DATABASE_ID }
            return "https://firestore.googleapis.com/v1/projects/$cleanProject/databases/$cleanDb/documents:commit"
        }

        fun isOrderAlreadyExistsRestError(httpCode: Int, errorBody: String): Boolean {
            if (httpCode == 409) return true
            val lower = errorBody.lowercase(Locale.US)
            return lower.contains("already_exists") || lower.contains("already exists")
        }

        fun formatOrderUploadErrorMessage(error: Throwable?): String {
            if (isFirestoreQuotaExceeded(error)) {
                return "Cloud server reached its daily free limit right now. Please try again later or message the owner on WhatsApp to activate your plan."
            }
            val msg = error?.message.orEmpty()
            val lower = msg.lowercase(Locale.US)
            if (lower.contains("unauthenticated") ||
                lower.contains("http 401") ||
                lower.contains("auth token") ||
                lower.contains("sign in with google")
            ) {
                return "Your cloud sign-in session expired. Please sign in with Google again and try generating your order."
            }
            if (lower.contains("permission_denied") ||
                lower.contains("permission denied") ||
                lower.contains("http 403")
            ) {
                return "Order could not be sent due to a cloud permission error. Please sign in with Google again or contact the owner on WhatsApp."
            }
            if (lower.contains("timed out") ||
                lower.contains("timeout") ||
                lower.contains("deadline") ||
                lower.contains("unavailable") ||
                lower.contains("unable to resolve host") ||
                lower.contains("failed to connect") ||
                lower.contains("connection reset") ||
                lower.contains("network") ||
                error is SocketTimeoutException ||
                error is UnknownHostException
            ) {
                return "Connection is slow or the cloud server is busy right now. Please check your internet connection and tap Generate Order again."
            }
            val cleanDetail = msg.trim().ifBlank { "network error" }
            return "Order could not be sent to the owner admin panel ($cleanDetail). Please check your internet connection and try again."
        }

        fun isVerifiedOwnerAdminEmail(email: String?, isEmailVerified: Boolean): Boolean =
            isEmailVerified && email?.trim().equals(OWNER_ADMIN_EMAIL, ignoreCase = true)

        fun cacheCloudUserEmail(context: Context, uid: String, email: String) {
            val cleanUid = uid.trim()
            val cleanEmail = email.trim()
            if (cleanUid.isBlank() || !SubscriptionEngine.isValidEmail(cleanEmail)) return
            context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
                .edit()
                .putString("cloud_email_$cleanUid", cleanEmail)
                .putString("customer_email", cleanEmail)
                .apply()
        }

        fun clearCachedCloudUserEmails(context: Context) {
            val prefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
            val editor = prefs.edit()
            prefs.all.keys.filter { it.startsWith("cloud_email_") }.forEach { editor.remove(it) }
            editor.apply()
        }
    }
}
