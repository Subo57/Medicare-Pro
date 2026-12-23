package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.NotificationEventEntity
import com.example.data.local.SubscriptionPlanEntity
import com.example.data.repository.SubscriptionRepository
import com.example.domain.BuyerVerificationOutcome
import com.example.domain.SubscriptionEngine
import com.example.ui.screens.InboxTarget
import com.example.ui.screens.resolveInboxTarget
import com.example.utils.DeviceTelemetryCollector
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.ResolveInfo
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.Manifest
import androidx.core.app.NotificationCompat
import com.example.utils.AdminOrderNotificationHelper
import com.example.utils.BuyerOrderNotificationHelper
import com.example.utils.InstalledUpiAppsHelper
import com.example.utils.NotificationCenterPreferences
import com.example.utils.NotificationCenterState
import com.example.utils.SubscriptionReminderWorker
import com.example.utils.UpiQrGenerator
import com.example.utils.WhatsAppHelper
import kotlinx.coroutines.test.runTest
import org.robolectric.Shadows
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SubscriptionBillingRobolectricTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: SubscriptionRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("medicare_unlock_guard", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-default-buyer" to "buyer@medicare.in" },
            onlineChecker = { true }
        )
    }

    @After
    fun teardown() {
        AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        db.close()
    }

    @Test
    fun seedsExactOwnerMerchantAndPlanPrices() = runTest {
        repo.ensureSeeded()
        val cfg = db.subscriptionDao().getConfigOnce()
        assertNotNull(cfg)
        assertEquals("9096333822-1@okbizaxis", cfg!!.upiId)
        assertEquals("Trendy Mobiles", cfg.payeeName)
        assertEquals("+91 90963 33822", cfg.contactPhone)
        assertEquals("INR", cfg.currency)
        assertTrue(cfg.lifetimeEnabled)
        assertTrue(cfg.recurringEnabled)
        assertTrue(cfg.autoRenewRemindersEnabled)
        assertTrue(cfg.appLockEnabled)

        val plans = db.subscriptionDao().getAllPlansOnce().associateBy { it.planCode }
        assertEquals(19900L, plans["MONTHLY_30D"]!!.basePricePaise)
        assertEquals(30, plans["MONTHLY_30D"]!!.durationDays)
        assertTrue(plans["MONTHLY_30D"]!!.isEnabled)

        assertEquals(49900L, plans["QUARTERLY_3M"]!!.basePricePaise)
        assertEquals(90, plans["QUARTERLY_3M"]!!.durationDays)

        assertEquals(129900L, plans["HALF_YEARLY_6M"]!!.basePricePaise)
        assertEquals(180, plans["HALF_YEARLY_6M"]!!.durationDays)

        assertEquals(199900L, plans["YEARLY_1Y"]!!.basePricePaise)
        assertEquals(365, plans["YEARLY_1Y"]!!.durationDays)

        // Lifetime plan MUST be restored and enabled at ₹19,999
        val lifetime = plans["LIFETIME"]
        assertNotNull(lifetime)
        assertEquals(1999900L, lifetime!!.basePricePaise)
        assertTrue(lifetime.isLifetime)
        assertTrue(lifetime.isEnabled)

        assertFalse(plans["WEEKLY_7D"]!!.isEnabled)

        // Fresh install must start LOCKED
        val state = db.subscriptionDao().getAppStateOnce()
        assertNotNull(state)
        assertFalse(state!!.isUnlocked)
    }

    @Test
    fun billingValidationRejectsZeroNegativeAndInvalidPrices() {
        assertNull(SubscriptionEngine.parseRupeesToPaise("0"))
        assertEquals(0L, SubscriptionEngine.parseRupeesToPaise("0") ?: 0L)
        assertNull(SubscriptionEngine.parseRupeesToPaise("-199"))
        assertNull(SubscriptionEngine.parseRupeesToPaise("abc"))
        assertEquals(19900L, SubscriptionEngine.parseRupeesToPaise("199"))
        assertEquals(1999900L, SubscriptionEngine.parseRupeesToPaise("19999"))
        assertEquals(19950L, SubscriptionEngine.parseRupeesToPaise("199.50"))

        assertNotNull(SubscriptionEngine.validatePricePaise(0L))
        assertNotNull(SubscriptionEngine.validatePricePaise(-500L))
        assertNotNull(SubscriptionEngine.validatePricePaise(50L)) // Below ₹1 UPI minimum
        assertNull(SubscriptionEngine.validatePricePaise(100L)) // ₹1 exact minimum OK

        assertNull(SubscriptionEngine.validateUpiId("9096333822-1@okbizaxis"))
        assertNotNull(SubscriptionEngine.validateUpiId("invalid-upi"))
        assertNotNull(SubscriptionEngine.validateUpiId(""))
    }

    @Test
    fun dynamicPriceUpdatePreservesExistingOrderAmount() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order1 = repo.createOrder(monthly.id, "Sharma Medical", "9876543210", true, "MG Road, Pune", "sharma@medicare.in").getOrThrow()
        assertEquals(19900L, order1.exactAmountPaise)
        assertEquals("9096333822-1@okbizaxis", order1.upiIdSnapshot)
        assertEquals("Trendy Mobiles", order1.payeeNameSnapshot)
        assertTrue(order1.upiUriSnapshot.contains("am=199.00"))
        assertTrue(order1.upiUriSnapshot.contains("cu=INR"))

        // Admin updates Monthly plan from ₹199 -> ₹249
        repo.savePlan(monthly.copy(basePricePaise = 24900L)).getOrThrow()

        // Existing order MUST stay immutable at ₹199
        val reloadedOrder1 = db.subscriptionDao().getOrderById(order1.id)!!
        assertEquals(19900L, reloadedOrder1.exactAmountPaise)

        // New order MUST use updated ₹249
        val order2 = repo.createOrder(monthly.id, "Patel Pharma", "9876543211", true, "Station Road, Surat", "patel@medicare.in").getOrThrow()
        assertEquals(24900L, order2.exactAmountPaise)
        assertTrue(order2.upiUriSnapshot.contains("am=249.00"))
    }

    @Test
    fun generatesDynamicUpiQrBitmapOffline() {
        val uri = SubscriptionEngine.buildUpiPaymentUri(
            upiId = "9096333822-1@okbizaxis",
            payeeName = "Trendy Mobiles",
            amountPaise = 49900L,
            orderRef = "MCP-123456-7890",
            note = "MediCare Pro 3 Months Plan"
        )
        assertTrue(uri.startsWith("upi://pay?pa="))
        assertTrue(uri.contains("am=499.00"))
        val bmp = UpiQrGenerator.generateQrBitmap(uri, 256)
        assertNotNull(bmp)
        assertEquals(256, bmp!!.width)
        assertEquals(256, bmp.height)
    }

    @Test
    fun unique18DigitCodeUnlocksAutoDestroysAndExtendsRenewal() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "City Care", "9999988888", true, "FC Road, Pune", "citycare@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()

        assertEquals(18, issued.rawCodeDigits.length)
        assertTrue(issued.rawCodeDigits.all { it.isDigit() })
        assertTrue(issued.rawCodeFormatted.count { it == '-' } == 2)
        // Raw code must never be stored in plaintext
        assertNotEquals(issued.rawCodeDigits, issued.codeEntity.maskedCode)

        // Non-decoy random wrong code fails without triggering immediate decoy lockout
        assertTrue(repo.redeem18DigitCode("482910374651928374").isFailure)

        // First redemption unlocks app for 30 days and permanently destroys the code
        val unlocked = repo.redeem18DigitCode(issued.rawCodeFormatted).getOrThrow()
        assertTrue(unlocked.isUnlocked)
        assertFalse(unlocked.isLifetime)
        assertTrue(SubscriptionEngine.isSubscriptionActive(unlocked))
        assertNull(db.subscriptionDao().getCodeByHash(issued.codeEntity.codeHash))

        // Reusing the destroyed code fails
        assertTrue(repo.redeem18DigitCode(issued.rawCodeDigits).isFailure)

        // Renewal with another 30-day code extends expiry (does not lose remaining days)
        val firstExpiry = unlocked.expiresAtMillis
        val order2 = repo.createOrder(monthly.id, "City Care", "9999988888", true, "FC Road, Pune", "citycare@medicare.in").getOrThrow()
        val issued2 = repo.approveOrderAndGenerateCode(order2.id).getOrThrow()
        val renewed = repo.redeem18DigitCode(issued2.rawCodeDigits).getOrThrow()
        assertTrue(renewed.expiresAtMillis >= firstExpiry + 29L * SubscriptionEngine.DAY_MILLIS)
        assertEquals(1, renewed.renewalCount)
        assertNull(db.subscriptionDao().getCodeByHash(issued2.codeEntity.codeHash))

        // Revoked code cannot unlock
        val order3 = repo.createOrder(monthly.id, "City Care", "9999988888", false, "FC Road, Pune", "citycare@medicare.in").getOrThrow()
        val issued3 = repo.approveOrderAndGenerateCode(order3.id).getOrThrow()
        repo.revokeActivationCode(issued3.codeEntity.id).getOrThrow()
        assertTrue(repo.redeem18DigitCode(issued3.rawCodeDigits).isFailure)

        // Expiry auto-locks
        val expiredCheck = repo.checkExpiryAndAutoLock(nowMillis = renewed.expiresAtMillis + 5000L)
        assertFalse(expiredCheck.isUnlocked)
    }

    @Test
    fun decoyFakeCodesAreBlockedLoggedAndTriggerCooldown() = runTest {
        repo.ensureSeeded()
        val decoyResult = repo.redeem18DigitCode("123456789012345678")
        assertTrue(decoyResult.isFailure)

        val secondAttempt = repo.redeem18DigitCode("000000000000000000")
        assertTrue(secondAttempt.isFailure)

        val actions = db.subscriptionDao().getAuditLogsOnce().map { it.action }.toSet()
        assertTrue(actions.contains("HONEYPOT_DECOY_BLOCKED"))
    }

    @Test
    fun auditLogCapturesConfigPlanOrderAndUnlockEvents() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Audit Pharmacy", "9111122222", false, "Main Bazar, Nagpur", "audit@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()

        val actions = db.subscriptionDao().getAuditLogsOnce().map { it.action }.toSet()
        assertTrue(actions.contains("INITIAL_BILLING_SETUP"))
        assertTrue(actions.contains("ORDER_CREATED"))
        assertTrue(actions.contains("PAYMENT_APPROVED_CODE_ISSUED"))
        assertTrue(actions.contains("APP_UNLOCKED_CODE_DESTROYED"))
    }

    @Test
    fun whatsappHelperNormalizesIndianPhoneNumbers() {
        assertEquals("919876543210", WhatsAppHelper.normalizePhoneDigits("9876543210"))
        assertEquals("919096333822", WhatsAppHelper.normalizePhoneDigits("+91 90963 33822"))
        assertEquals("919876543210", WhatsAppHelper.normalizePhoneDigits("09876543210"))
    }

    @Test
    fun deviceTelemetryCollectsLocalSnapshotSafely() {
        val snap = DeviceTelemetryCollector.collectLocalSnapshot(context)
        assertTrue(snap.deviceId.isNotBlank())
        assertTrue(snap.androidVersion.isNotBlank())
        assertTrue(snap.sdkInt > 0)
    }

    @Test
    fun checkIfAdmin_whenOfflineOrSignedOut_returnsFalse() {
        var result: Boolean? = null
        repo.checkIfAdmin { result = it }
        assertEquals(false, result)
    }

    @Test
    fun verifiedOwnerEmailCheckEnforcesExactVerifiedEmail() {
        assertTrue(SubscriptionRepository.isVerifiedOwnerAdminEmail("subhashalase7@gmail.com", true))
        assertTrue(SubscriptionRepository.isVerifiedOwnerAdminEmail(" SUBHASHALASE7@GMAIL.COM ", true))
        assertFalse(SubscriptionRepository.isVerifiedOwnerAdminEmail("subhashalase7@gmail.com", false))
        assertFalse(SubscriptionRepository.isVerifiedOwnerAdminEmail("other@gmail.com", true))
        assertFalse(SubscriptionRepository.isVerifiedOwnerAdminEmail(null, true))
    }

    @Test
    fun activationGeneratesUniqueLoginCredentialsAndExpiryRelocks() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Care Plus", "9876543210", true, "JM Road, Pune", "careplus@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()

        // Redeem unlocks subscription AND requires login with newly generated unique credentials
        val unlocked = repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()
        assertTrue(unlocked.isUnlocked)
        assertTrue(repo.hasActiveLoginRequirement())

        val creds = repo.pendingCredentials.value
        assertNotNull(creds)
        assertTrue(creds!!.loginId.startsWith("MCP-"))
        assertTrue(creds.rawPassword.length >= 10)
        assertEquals("9876543210", creds.customerPhone)

        // Wrong password fails
        assertTrue(repo.verifyCustomerLogin(creds.loginId, "WrongPass1@").isFailure)
        assertTrue(repo.hasActiveLoginRequirement())

        // Correct Login ID & Password unlocks login gate on Device A and clears plaintext from memory
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-A",
                deviceNameOverride = "Samsung Galaxy S24"
            ).isSuccess
        )
        assertFalse(repo.hasActiveLoginRequirement())
        assertNull(repo.pendingCredentials.value)

        // Second device attempting to sign in MUST be rejected with the active device name
        val secondDeviceAttempt = repo.verifyCustomerLogin(
            loginIdInput = creds.loginId,
            passwordInput = creds.rawPassword,
            deviceIdOverride = "dev-B",
            deviceNameOverride = "OnePlus 12"
        )
        assertTrue(secondDeviceAttempt.isFailure)
        val errMsg = secondDeviceAttempt.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected logout message, got: $errMsg", errMsg.contains("Please logout from the other device"))
        assertTrue("Expected active device name, got: $errMsg", errMsg.contains("Samsung Galaxy S24"))

        // After Device A logs out, Device B can sign in
        repo.logoutCustomer()
        assertTrue(repo.hasActiveLoginRequirement())
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-B",
                deviceNameOverride = "OnePlus 12"
            ).isSuccess
        )
        assertFalse(repo.hasActiveLoginRequirement())

        // Expiry automatically locks app and requires renewal
        val expired = repo.checkExpiryAndAutoLock(nowMillis = unlocked.expiresAtMillis + 1000L)
        assertFalse(expired.isUnlocked)
    }

    @Test
    fun lifetimePlanPurchaseUnlockAndLoginCredentials() = runTest {
        repo.ensureSeeded()
        val lifetime = db.subscriptionDao().getPlanByCode("LIFETIME")!!
        val order = repo.createOrder(lifetime.id, "Apex Meds", "9876501234", false, "Sector 9, Noida", "apex@medicare.in").getOrThrow()
        assertEquals(1999900L, order.exactAmountPaise)
        assertTrue(order.isLifetime)
        assertTrue(order.upiUriSnapshot.contains("am=19999.00"))

        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        val unlocked = repo.redeem18DigitCode(issued.rawCodeFormatted).getOrThrow()
        assertTrue(unlocked.isUnlocked)
        assertTrue(unlocked.isLifetime)
        assertNull(db.subscriptionDao().getCodeByHash(issued.codeEntity.codeHash))

        assertTrue(repo.hasActiveLoginRequirement())
        val creds = repo.pendingCredentials.value
        assertNotNull(creds)
        assertTrue(creds!!.isLifetime)
        assertTrue(creds.loginId.startsWith("MCP-"))
        assertTrue(creds.rawPassword.length >= 10)
        assertEquals("Lifetime Access (No Expiry)", SubscriptionEngine.formatRemainingTime(unlocked))
    }

    @Test
    fun formatRemainingTimeFormatsDaysHoursMinutesAndLifetime() = runTest {
        repo.ensureSeeded()
        val now = 1_700_000_000_000L
        val base = db.subscriptionDao().getAppStateOnce()!!.copy(
            isUnlocked = true,
            activeOrderRef = "MCP-TEST",
            boundDeviceId = "dev-1"
        )
        val overOneDay = base.copy(
            isLifetime = false,
            expiresAtMillis = now + 2L * 86_400_000L + 5L * 3_600_000L + 17L * 60_000L
        )
        assertEquals("2d 5h 17m left", SubscriptionEngine.formatRemainingTime(overOneDay, now))

        val underOneDay = base.copy(
            isLifetime = false,
            expiresAtMillis = now + 4L * 3_600_000L + 9L * 60_000L + 8_000L
        )
        assertEquals("4h 9m 08s left", SubscriptionEngine.formatRemainingTime(underOneDay, now))

        val lifetime = base.copy(isLifetime = true, expiresAtMillis = 0L)
        assertEquals("Lifetime Access (No Expiry)", SubscriptionEngine.formatRemainingTime(lifetime, now))
    }

    @Test
    fun activationStoresHashedCodeAndPasswordNeverPlaintext() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Safe Pharma", "9876500001", true, "Civil Lines, Jaipur", "safe@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()

        val creds = repo.pendingCredentials.value!!
        val prefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        val allValues = prefs.all.values.map { it.toString() }

        // Must store login ID + hashed/masked activation code + salted password hash
        assertEquals(creds.loginId, prefs.getString("login_id", ""))
        assertEquals(issued.codeEntity.codeHash, prefs.getString("activated_code_hash", ""))
        assertEquals(issued.codeEntity.maskedCode, prefs.getString("activated_code_masked", ""))
        assertEquals("MONTHLY_30D", prefs.getString("plan_code", ""))
        assertTrue(prefs.getString("password_hash", "").orEmpty().length == 64)
        assertTrue(prefs.getString("password_salt", "").orEmpty().isNotBlank())

        // Must NEVER store plaintext password or raw 18-digit activation code
        assertFalse(allValues.any { it.contains(creds.rawPassword) })
        assertFalse(allValues.any { it.contains(issued.rawCodeDigits) })
    }

    @Test
    fun freeTrialRequiresCloudSignInBeforeActivating() = runTest {
        repo.ensureSeeded()
        val cfg = db.subscriptionDao().getConfigOnce()!!
        repo.updateBillingConfig(cfg.copy(freeTrialEnabled = true, freeTrialDays = 7)).getOrThrow()

        val signedOutRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { null },
            onlineChecker = { true }
        )
        // Signed-out user MUST be rejected and remain locked with trialUsed = false
        val signedOutResult = signedOutRepo.startFreeTrial()
        assertTrue(signedOutResult.isFailure)
        assertTrue(
            signedOutResult.exceptionOrNull()!!.message!!.contains("Cloud Sign-In", ignoreCase = true)
        )
        val lockedState = db.subscriptionDao().getAppStateOnce()!!
        assertFalse(lockedState.isUnlocked)
        assertFalse(lockedState.trialUsed)

        // Signed-in user can activate free trial once
        val signedInRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-buyer-1" to "buyer@example.com" },
            onlineChecker = { true }
        )
        val trialState = signedInRepo.startFreeTrial().getOrThrow()
        assertTrue(trialState.isUnlocked)
        assertTrue(trialState.isFreeTrial)
        assertTrue(trialState.trialUsed)
        assertEquals("FREE_TRIAL", trialState.activePlanCode)

        // Re-using free trial fails
        assertTrue(signedInRepo.startFreeTrial().isFailure)
    }

    @Test
    fun offlineActivationIsStrictlyBlockedAnd3WayCodeLoginMatches() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // Offline repository MUST reject order creation, code redemption, login & free trial
        val offlineRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-1" to "u@example.com" },
            onlineChecker = { false }
        )
        assertTrue(offlineRepo.createOrder(monthly.id, "Test", "9876543210", false, "Street 1, Delhi", "test@example.com").isFailure)
        assertTrue(offlineRepo.redeem18DigitCode("583920471625384910").isFailure)
        assertTrue(offlineRepo.verifyCustomerLogin("MCP-TEST01", "Pass@12345").isFailure)
        assertTrue(offlineRepo.startFreeTrial().isFailure)

        // Online activation generates Login ID, Password, AND linked formatted 18-digit code
        val order = repo.createOrder(monthly.id, "Sync Pharmacy", "9876543210", true, "Ring Road, Indore", "sync@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()

        val creds = repo.pendingCredentials.value!!
        assertEquals(issued.rawCodeFormatted, creds.activationCodeFormatted)

        // Mismatched 18-digit code MUST fail even when Login ID & Password are correct
        val wrongCodeAttempt = repo.verifyCustomerLogin(
            loginIdInput = creds.loginId,
            passwordInput = creds.rawPassword,
            deviceIdOverride = "dev-sync-1",
            deviceNameOverride = "Pixel 9",
            activationCodeInput = "583920471625384910"
        )
        assertTrue(wrongCodeAttempt.isFailure)
        assertTrue(wrongCodeAttempt.exceptionOrNull()!!.message!!.contains("does not match", ignoreCase = true))

        // Matching Login ID + Password + linked 18-digit code succeeds & unlocks
        val validAttempt = repo.verifyCustomerLogin(
            loginIdInput = creds.loginId,
            passwordInput = creds.rawPassword,
            deviceIdOverride = "dev-sync-1",
            deviceNameOverride = "Pixel 9",
            activationCodeInput = issued.rawCodeFormatted
        )
        assertTrue(validAttempt.isSuccess)
        assertFalse(repo.hasActiveLoginRequirement())
    }

    @Test
    fun revokedAccountAndCodeCannotBeReusedAnywhereInApp() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Fake Buyer", "9876543210", false, "Fake Street 10", "fake@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        val codeHash = SubscriptionEngine.hashActivationCode(issued.rawCodeDigits)
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()

        val creds = repo.pendingCredentials.value!!
        // Verify initially logged in after verifying credentials
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-fake",
                deviceNameOverride = "Fake Phone",
                activationCodeInput = issued.rawCodeFormatted
            ).isSuccess
        )
        assertTrue(db.subscriptionDao().getAppStateOnce()!!.isUnlocked)

        // Simulate revocation recorded locally (as done during removeCustomerAccount or cloud sync detection)
        val revokedPrefs = context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
        revokedPrefs.edit()
            .putStringSet("revoked_login_ids", setOf(creds.loginId))
            .putStringSet("revoked_code_hashes", setOf(codeHash))
            .commit()

        // checkExpiryAndAutoLock immediately locks app and wipes credentials
        val lockedState = repo.checkExpiryAndAutoLock()
        assertFalse(lockedState.isUnlocked)
        assertTrue(repo.getStoredLoginId().isBlank())

        // Login with the removed Login ID + password MUST fail
        val loginAttempt = repo.verifyCustomerLogin(
            loginIdInput = creds.loginId,
            passwordInput = creds.rawPassword,
            deviceIdOverride = "dev-fake",
            deviceNameOverride = "Fake Phone"
        )
        assertTrue(loginAttempt.isFailure)
        assertTrue(loginAttempt.exceptionOrNull()!!.message!!.contains("removed", ignoreCase = true))

        // Re-using the revoked 18-digit code MUST fail
        val codeAttempt = repo.redeem18DigitCode(issued.rawCodeDigits)
        assertTrue(codeAttempt.isFailure)
        assertTrue(codeAttempt.exceptionOrNull()!!.message!!.contains("revoked", ignoreCase = true))

        // Non-admin user calling removeCustomerAccount MUST fail with SecurityException
        val nonAdminResult = repo.removeCustomerAccount(mapOf("loginId" to creds.loginId))
        assertTrue(nonAdminResult.isFailure)
    }

    @Test
    fun expiredPaidCredentialsAndCodeCannotLoginWhileLifetimeRemainsPermanent() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Expired User", "9876543210", false, "Laxmi Nagar, Delhi", "expired@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()
        val creds = repo.pendingCredentials.value!!

        // Force local subscription credentials to be expired
        val credPrefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        val expiredTime = System.currentTimeMillis() - SubscriptionEngine.DAY_MILLIS
        credPrefs.edit()
            .putLong("expires_at_millis", expiredTime)
            .putBoolean("is_lifetime", false)
            .putBoolean("is_logged_in", false)
            .commit()

        // Logging in with expired credentials MUST fail
        val expiredLogin = repo.verifyCustomerLogin(
            loginIdInput = creds.loginId,
            passwordInput = creds.rawPassword,
            deviceIdOverride = "dev-exp",
            deviceNameOverride = "Old Phone",
            activationCodeInput = issued.rawCodeFormatted
        )
        assertTrue(expiredLogin.isFailure)
        assertTrue(expiredLogin.exceptionOrNull()!!.message!!.contains("expired", ignoreCase = true))

        // Re-entering the expired 18-digit activation code MUST fail with expiry message
        val expiredCode = repo.redeem18DigitCode(issued.rawCodeDigits)
        assertTrue(expiredCode.isFailure)
        assertTrue(expiredCode.exceptionOrNull()!!.message!!.contains("expired", ignoreCase = true))

        // Lifetime plan MUST remain permanently unlocked and allow login anytime
        val lifetime = db.subscriptionDao().getPlanByCode("LIFETIME")!!
        val lifeOrder = repo.createOrder(lifetime.id, "Lifetime Buyer", "9876543210", false, "Banjara Hills, Hyd", "life@medicare.in").getOrThrow()
        val lifeIssued = repo.approveOrderAndGenerateCode(lifeOrder.id).getOrThrow()
        val lifeState = repo.redeem18DigitCode(lifeIssued.rawCodeDigits).getOrThrow()
        assertTrue(lifeState.isLifetime)
        assertTrue(lifeState.isUnlocked)
        assertEquals(0L, lifeState.expiresAtMillis)

        val lifeCreds = repo.pendingCredentials.value!!
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = lifeCreds.loginId,
                passwordInput = lifeCreds.rawPassword,
                deviceIdOverride = "dev-life",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = lifeIssued.rawCodeFormatted
            ).isSuccess
        )
        // Far-future expiry check still keeps Lifetime active
        val farFuture = System.currentTimeMillis() + 3650L * SubscriptionEngine.DAY_MILLIS
        assertTrue(repo.checkExpiryAndAutoLock(farFuture).isUnlocked)
    }

    @Test
    fun removedUserCanSignInAndRepurchaseWhileOldCredentialsStayBlocked() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // 1. Original purchase & activation for buyer
        val oldOrder = repo.createOrder(monthly.id, "Removed Buyer", "9876543210", false, "Park Street, Kolkata", "removed@medicare.in").getOrThrow()
        val oldIssued = repo.approveOrderAndGenerateCode(oldOrder.id).getOrThrow()
        val oldCodeHash = SubscriptionEngine.hashActivationCode(oldIssued.rawCodeDigits)
        repo.redeem18DigitCode(oldIssued.rawCodeDigits).getOrThrow()
        val oldCreds = repo.pendingCredentials.value!!
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = oldCreds.loginId,
                passwordInput = oldCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = oldIssued.rawCodeFormatted
            ).isSuccess
        )

        // 2. Simulate permanent removal of old Login ID, password hash & 18-digit code
        val oldPasswordHash = SubscriptionEngine.hashActivationCode("pw:${oldCreds.rawPassword}")
        val revokedPrefs = context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
        revokedPrefs.edit()
            .putStringSet("revoked_login_ids", setOf(oldCreds.loginId))
            .putStringSet("revoked_code_hashes", setOf(oldCodeHash))
            .putStringSet("revoked_password_hashes", setOf(oldPasswordHash))
            .commit()
        assertFalse(repo.checkExpiryAndAutoLock().isUnlocked)
        assertTrue(repo.getStoredLoginId().isBlank())

        // 3. Old credentials MUST stay blocked even when the user wants to reuse them
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = oldCreds.loginId,
                passwordInput = oldCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = oldIssued.rawCodeFormatted
            ).isFailure
        )
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = oldCreds.loginId,
                passwordInput = oldCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone"
            ).isFailure
        )
        assertTrue(repo.redeem18DigitCode(oldIssued.rawCodeDigits).isFailure)

        // 4. Same user CAN buy a brand-new plan again and receive fresh non-revoked credentials
        val newOrder = repo.createOrder(monthly.id, "Removed Buyer", "9876543210", false, "Park Street, Kolkata", "removed@medicare.in").getOrThrow()
        val newIssued = repo.approveOrderAndGenerateCode(newOrder.id).getOrThrow()
        assertNotEquals(oldIssued.rawCodeDigits, newIssued.rawCodeDigits)
        val newState = repo.redeem18DigitCode(newIssued.rawCodeDigits).getOrThrow()
        assertTrue(newState.isUnlocked)
        val newCreds = repo.pendingCredentials.value!!
        assertNotEquals(oldCreds.loginId, newCreds.loginId)
        assertNotEquals(oldCreds.rawPassword, newCreds.rawPassword)

        // 5. Mixing old revoked 18-digit code or old password with the new Login ID MUST fail
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = newCreds.loginId,
                passwordInput = newCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = oldIssued.rawCodeFormatted
            ).isFailure
        )
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = newCreds.loginId,
                passwordInput = oldCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = newIssued.rawCodeFormatted
            ).isFailure
        )

        // 6. Logging in with the brand-new credentials succeeds cleanly
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = newCreds.loginId,
                passwordInput = newCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = newIssued.rawCodeFormatted
            ).isSuccess
        )

        // 7. Old credentials remain blocked WITHOUT wiping the new active plan
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = oldCreds.loginId,
                passwordInput = oldCreds.rawPassword,
                deviceIdOverride = "dev-repurchase",
                deviceNameOverride = "Buyer Phone",
                activationCodeInput = oldIssued.rawCodeFormatted
            ).isFailure
        )
        assertTrue(db.subscriptionDao().getAppStateOnce()!!.isUnlocked)
        assertEquals(newCreds.loginId, repo.getStoredLoginId())
    }

    @Test
    fun signedOutUserMustReenterFullCredentialsToAccessDashboard() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "SignOut Buyer", "9876543210", false, "Anna Nagar, Chennai", "signout@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        val codeHash = SubscriptionEngine.hashActivationCode(issued.rawCodeDigits)
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()
        val creds = repo.pendingCredentials.value!!

        // Sign in initially with all 3 credentials
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-signout",
                deviceNameOverride = "User Phone",
                activationCodeInput = issued.rawCodeFormatted
            ).isSuccess
        )
        assertFalse(repo.hasActiveLoginRequirement())

        // User signs out
        repo.logoutCustomer()
        assertTrue(repo.hasActiveLoginRequirement())

        // Filling out Unique Login ID, Password & 18-digit code logs back in to dashboard cleanly
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-signout",
                deviceNameOverride = "User Phone",
                activationCodeInput = issued.rawCodeFormatted
            ).isSuccess
        )
        assertFalse(repo.hasActiveLoginRequirement())
    }

    @Test
    fun freeTrialIsPermanentlyEnabledForOneDayAndAllBillingControlsWork() = runTest {
        repo.ensureSeeded()
        val seededCfg = db.subscriptionDao().getConfigOnce()!!
        assertTrue(seededCfg.freeTrialEnabled)
        assertEquals(1, seededCfg.freeTrialDays)
        assertEquals(3, seededCfg.reminderDaysBefore)

        // Attempting to disable free trial or change duration via updateBillingConfig stays locked to true / 1 day
        val savedCfg = repo.updateBillingConfig(
            seededCfg.copy(
                freeTrialEnabled = false,
                freeTrialDays = 0,
                appLockEnabled = false,
                lifetimeEnabled = false,
                recurringEnabled = false,
                autoRenewRemindersEnabled = false,
                promoEnabled = true,
                reminderDaysBefore = 3
            )
        ).getOrThrow()

        assertTrue(savedCfg.freeTrialEnabled)
        assertEquals(1, savedCfg.freeTrialDays)
        assertFalse(savedCfg.appLockEnabled)
        assertFalse(savedCfg.lifetimeEnabled)
        assertFalse(savedCfg.recurringEnabled)
        assertFalse(savedCfg.autoRenewRemindersEnabled)
        assertTrue(savedCfg.promoEnabled)

        // Signed-in user starting free trial gets strictly 1 day duration
        val signedInRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-1d-trial" to "trial1d@example.com" },
            onlineChecker = { true }
        )
        val trialState = signedInRepo.startFreeTrial().getOrThrow()
        assertTrue(trialState.isFreeTrial)
        assertEquals("1-Day Free Trial", trialState.activePlanName)
        val trialDuration = trialState.expiresAtMillis - trialState.activatedAtMillis
        assertEquals(SubscriptionEngine.DAY_MILLIS, trialDuration)

        // lifetimeEnabled = false blocks creating Lifetime orders
        val lifetime = db.subscriptionDao().getPlanByCode("LIFETIME")!!
        val lifetimeAttempt = repo.createOrder(lifetime.id, "Blocked Life", "9876543210", false, "Link Road, Mumbai", "blocked@medicare.in")
        assertTrue(lifetimeAttempt.isFailure)

        // promoEnabled = true applies promotional pricing and recurringEnabled = false forces autoRenewEnabled = false
        val promoPlan = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val promoBreakdown = SubscriptionEngine.calculateEffectivePrice(promoPlan, globalPromoEnabled = true, minAmountPaise = 100L)
        assertTrue(promoBreakdown.isPromoApplied)
        assertTrue(promoBreakdown.exactPayablePaise < promoPlan.basePricePaise)
        val promoOrder = repo.createOrder(promoPlan.id, "Promo Buyer", "9876543210", autoRenewRequested = true, customerAddress = "CG Road, Ahmedabad", customerEmail = "promo@medicare.in").getOrThrow()
        assertEquals(promoBreakdown.exactPayablePaise, promoOrder.exactAmountPaise)
        assertFalse(promoOrder.autoRenewEnabled)
    }

    @Test
    fun automaticExpiryReminderTriggersOnlyUnder3DaysForPaidPlansExcludingTrialAndLifetime() = runTest {
        repo.ensureSeeded()
        val now = 1_780_000_000_000L
        val cfg = db.subscriptionDao().getConfigOnce()!! // reminderDaysBefore = 3, autoRenewRemindersEnabled = true

        val paidBase = db.subscriptionDao().getAppStateOnce()!!.copy(
            isUnlocked = true,
            activePlanCode = "MONTHLY_30D",
            activePlanName = "30 Days Plan",
            activeOrderRef = "MCP-PAID-01",
            isLifetime = false,
            isFreeTrial = false,
            lastReminderAtMillis = 0L
        )

        // 1. >= 3 days remaining (e.g. 3 days + 1 hour left) -> NO reminder
        assertNull(
            SubscriptionReminderWorker.evaluateEligibility(
                config = cfg,
                state = paidBase.copy(expiresAtMillis = now + 3L * SubscriptionEngine.DAY_MILLIS + 3_600_000L),
                recipientEmail = "pharmacy@example.com",
                recipientWhatsApp = "9876543210",
                nowMillis = now
            )
        )

        // 2. < 3 days remaining on PAID plan -> MUST trigger with email & WhatsApp contact details
        val under3DaysState = paidBase.copy(expiresAtMillis = now + 2L * SubscriptionEngine.DAY_MILLIS + 4L * 3_600_000L)
        val payload = SubscriptionReminderWorker.evaluateEligibility(
            config = cfg,
            state = under3DaysState,
            recipientEmail = "pharmacy@example.com",
            recipientWhatsApp = "9876543210",
            nowMillis = now
        )
        assertNotNull(payload)
        assertEquals("pharmacy@example.com", payload!!.recipientEmail)
        assertEquals("9876543210", payload.recipientWhatsApp)
        assertTrue(payload.body.contains("pharmacy@example.com"))
        assertTrue(payload.body.contains("9876543210"))

        // 3. Deduplicates within 20 hours once lastReminderAtMillis is stamped
        assertNull(
            SubscriptionReminderWorker.evaluateEligibility(
                config = cfg,
                state = under3DaysState.copy(lastReminderAtMillis = now),
                recipientEmail = "pharmacy@example.com",
                recipientWhatsApp = "9876543210",
                nowMillis = now + 2L * 3_600_000L
            )
        )

        // 4. Free Trial user (< 1 day left) -> MUST NEVER receive expiry reminder
        assertNull(
            SubscriptionReminderWorker.evaluateEligibility(
                config = cfg,
                state = paidBase.copy(
                    activePlanCode = "FREE_TRIAL",
                    activePlanName = "1-Day Free Trial",
                    isFreeTrial = true,
                    expiresAtMillis = now + 12L * 3_600_000L
                ),
                recipientEmail = "trial@example.com",
                recipientWhatsApp = "9876543210",
                nowMillis = now
            )
        )

        // 5. Lifetime plan user -> MUST NEVER receive expiry reminder
        assertNull(
            SubscriptionReminderWorker.evaluateEligibility(
                config = cfg,
                state = paidBase.copy(
                    activePlanCode = "LIFETIME",
                    activePlanName = "Lifetime App Unlock",
                    isLifetime = true,
                    expiresAtMillis = 0L
                ),
                recipientEmail = "life@example.com",
                recipientWhatsApp = "9876543210",
                nowMillis = now
            )
        )

        // 6. When admin disables autoRenewRemindersEnabled -> NO reminder
        assertNull(
            SubscriptionReminderWorker.evaluateEligibility(
                config = cfg.copy(autoRenewRemindersEnabled = false),
                state = under3DaysState,
                recipientEmail = "pharmacy@example.com",
                recipientWhatsApp = "9876543210",
                nowMillis = now
            )
        )

        // 7. Full repository checkAndSendExpiryReminderIfEligible updates lastReminderAtMillis & logs audit
        val signedInRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-paid-1" to "paidbuyer@example.com" },
            onlineChecker = { true }
        )
        val expirySoon = System.currentTimeMillis() + 2L * SubscriptionEngine.DAY_MILLIS
        val hash = SubscriptionEngine.computeStateIntegrityHash(true, "MCP-PAID-02", false, expirySoon, signedInRepo.currentDeviceId())
        db.subscriptionDao().upsertAppState(
            under3DaysState.copy(
                activeOrderRef = "MCP-PAID-02",
                expiresAtMillis = expirySoon,
                boundDeviceId = signedInRepo.currentDeviceId(),
                integrityHash = hash
            )
        )
        assertTrue(signedInRepo.checkAndSendExpiryReminderIfEligible())
        assertFalse(signedInRepo.checkAndSendExpiryReminderIfEligible()) // immediate second call deduplicated
    }

    @Test
    fun orderAddressConfirmationDenialAndPostConfirmUtrLifecycle() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // 1. Order created with customerAddress persists cleanly in Room
        val order1 = repo.createOrder(
            planId = monthly.id,
            customerName = "Metro Medico",
            customerPhone = "9876543210",
            autoRenewRequested = true,
            customerAddress = "Shop 12, FC Road, Pune 411004",
            customerEmail = "metro@medicare.in"
        ).getOrThrow()
        assertEquals("PENDING_PAYMENT", order1.status)
        assertEquals("Shop 12, FC Road, Pune 411004", order1.customerAddress)

        // 2. Admin approves order for payment -> status becomes CONFIRMED_FOR_PAYMENT
        val confirmed = repo.adminConfirmOrder(order1.orderRef).getOrThrow()
        assertEquals("CONFIRMED_FOR_PAYMENT", confirmed.status)
        assertEquals("CONFIRMED_FOR_PAYMENT", db.subscriptionDao().getOrderByRef(order1.orderRef)!!.status)

        // 3. Buyer can submit UTR after confirmation -> AWAITING_VERIFICATION
        assertTrue(repo.submitUtrReference(order1.id, "412398765432").isSuccess)
        val afterUtr = db.subscriptionDao().getOrderByRef(order1.orderRef)!!
        assertEquals("AWAITING_VERIFICATION", afterUtr.status)
        assertEquals("412398765432", afterUtr.utrReference)

        // 4. Second order denied by admin -> status becomes REJECTED with denial message
        val order2 = repo.createOrder(
            planId = monthly.id,
            customerName = "Test Reject",
            customerPhone = "9999999999",
            autoRenewRequested = false,
            customerAddress = "Line 2",
            customerEmail = "reject@medicare.in"
        ).getOrThrow()
        val denied = repo.adminDenyOrder(order2.orderRef, "Your order has been denied.").getOrThrow()
        assertEquals("REJECTED", denied.status)
        assertEquals("Your order has been denied.", denied.notes)
    }

    @Test
    fun installedUpiHelperShowsOnlyInstalledNonResolverAppsAndBuildsDirectIntent() {
        val resolverSystem = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = "android" }
        }
        val resolverAndroid = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = "com.android.intentresolver" }
        }
        val gpay = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = "com.google.android.apps.nbu.paisa.user" }
            nonLocalizedLabel = "Google Pay"
        }
        val phonepe = ResolveInfo().apply {
            activityInfo = ActivityInfo().apply { packageName = "com.phonepe.app" }
            nonLocalizedLabel = "PhonePe"
        }

        val apps = InstalledUpiAppsHelper.normalizeResolveInfos(
            resolves = listOf(resolverSystem, resolverAndroid, phonepe, gpay, gpay),
            pm = context.packageManager
        )
        assertEquals(2, apps.size)
        assertEquals(listOf("com.google.android.apps.nbu.paisa.user", "com.phonepe.app"), apps.map { it.packageName })
        assertFalse(apps.any { it.packageName == "android" || it.packageName == "com.android.intentresolver" })

        val intent = InstalledUpiAppsHelper.buildDirectUpiLaunchIntent(
            upiUri = "upi://pay?pa=9096333822-1@okbizaxis&am=199.00",
            packageName = "com.phonepe.app"
        )
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("com.phonepe.app", intent.`package`)
        assertTrue(intent.dataString!!.contains("am=199.00"))
    }

    @Test
    fun adminOrderNotificationDeduplicatesAndRespectsPendingStatus() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val pendingOrder = repo.createOrder(
            planId = monthly.id,
            customerName = "Notif Buyer",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "Sector 5",
            customerEmail = "notif@medicare.in"
        ).getOrThrow()

        // First trigger fires notification for signed-in Owner Admin; immediate duplicate is skipped
        AdminOrderNotificationHelper.adminSessionVerifier = { true }
        try {
            assertTrue(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))

            // Confirmed / rejected orders never dispatch pending-order notifications
            val confirmed = pendingOrder.copy(status = "CONFIRMED_FOR_PAYMENT")
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, confirmed, forceNotify = true))
        } finally {
            AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        }
    }

    @Test
    fun loggedOutOldUserRoutesToPlansScreenAndRecoveryRemoveRequiresAdmin() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Old User", "9876543210", false, "Old User Road, Pune", "olduser@medicare.in").getOrThrow()
        val issued = repo.approveOrderAndGenerateCode(order.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()
        val creds = repo.pendingCredentials.value!!

        // Complete login cleanly (clears pendingCredentials)
        assertTrue(
            repo.verifyCustomerLogin(
                loginIdInput = creds.loginId,
                passwordInput = creds.rawPassword,
                deviceIdOverride = "dev-old",
                deviceNameOverride = "Pixel",
                activationCodeInput = issued.rawCodeFormatted
            ).isSuccess
        )

        // When old user logs out, pendingCredentials stays null while requiresCustomerLogin becomes true
        // -> MainActivity shows Plans screen (SubscriptionLockScreen) rather than jumping directly to Login screen
        repo.logoutCustomer()
        assertTrue(repo.hasActiveLoginRequirement())
        assertNull(repo.pendingCredentials.value)

        // Non-admin user cannot remove recovered credentials independently
        val removeAttempt = repo.removeRecoveryVaultEntry(mapOf("recordId" to "LOGIN_${creds.loginId}"))
        assertTrue(removeAttempt.isFailure)
        assertTrue(removeAttempt.exceptionOrNull() is SecurityException)
    }

    @Test
    fun generateOrderRejectsMissingNamePhoneOrAddress() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // Missing Name
        val missingName = repo.createOrder(monthly.id, "  ", "9876543210", false, "MG Road, Pune", "buyer@medicare.in")
        assertTrue(missingName.isFailure)
        assertTrue(missingName.exceptionOrNull()!!.message!!.contains("Name", ignoreCase = true))

        // Invalid / short Mobile Number
        val missingPhone = repo.createOrder(monthly.id, "Med Care", "12345", false, "MG Road, Pune", "buyer@medicare.in")
        assertTrue(missingPhone.isFailure)
        assertTrue(missingPhone.exceptionOrNull()!!.message!!.contains("Mobile", ignoreCase = true))

        // Blank / short Address
        val missingAddress = repo.createOrder(monthly.id, "Med Care", "9876543210", false, " ", "buyer@medicare.in")
        assertTrue(missingAddress.isFailure)
        assertTrue(missingAddress.exceptionOrNull()!!.message!!.contains("Address", ignoreCase = true))

        assertNotNull(SubscriptionEngine.validateOrderInputs("", "9876543210", "MG Road, Pune", "buyer@medicare.in"))
        assertNotNull(SubscriptionEngine.validateOrderInputs("Med Care", "987", "MG Road, Pune", "buyer@medicare.in"))
        assertNotNull(SubscriptionEngine.validateOrderInputs("Med Care", "9876543210", "MG Road, Pune", ""))
        assertNotNull(SubscriptionEngine.validateOrderInputs("Med Care", "9876543210", "MG Road, Pune", "not-an-email"))
        assertNotNull(SubscriptionEngine.validateOrderInputs("Med Care", "9876543210", " ", "buyer@medicare.in"))
        assertNull(SubscriptionEngine.validateOrderInputs("Med Care", "9876543210", "MG Road, Pune", "buyer@medicare.in"))
    }

    @Test
    fun buyerOrderNotificationHelperPostsConfirmedAndDeniedAndDeduplicates() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)

        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(monthly.id, "Alert Buyer", "9876543210", false, "Kothrud, Pune", "alert@medicare.in").getOrThrow()

        // First confirmed dispatch posts; duplicate is suppressed
        val confirmed = order.copy(status = "CONFIRMED_FOR_PAYMENT")
        assertTrue(BuyerOrderNotificationHelper.notifyOrderConfirmed(context, confirmed))
        assertFalse(BuyerOrderNotificationHelper.notifyOrderConfirmed(context, confirmed))

        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val posted = Shadows.shadowOf(notifManager).allNotifications
        assertTrue(posted.any { it.extras.getString(android.app.Notification.EXTRA_TITLE).orEmpty().contains("Order Confirmed") })

        // Denial dispatch works as a distinct status alert
        val denied = order.copy(status = "REJECTED", notes = "Your order has been denied.")
        assertTrue(BuyerOrderNotificationHelper.notifyOrderDenied(context, denied))
        assertFalse(BuyerOrderNotificationHelper.notifyOrderDenied(context, denied))
    }

    @Test
    fun logoutAndCloudSignOutDeleteGeneratedNonUnlockedOrdersForGuestsAndCloudUsers() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // 1. Signed-in user creates PENDING_PAYMENT and CONFIRMED_FOR_PAYMENT orders
        val pendingOrder = repo.createOrder(monthly.id, "Pending Buyer", "9876543210", false, "Line 1, Pune", "buyer@medicare.in").getOrThrow()
        val confirmedOrder = repo.createOrder(monthly.id, "Confirmed Buyer", "9876543210", false, "Line 2, Pune", "buyer@medicare.in").getOrThrow()
        repo.adminConfirmOrder(confirmedOrder.orderRef).getOrThrow()
        assertEquals(2, db.subscriptionDao().getGeneratedNonUnlockedOrdersOnce().size)

        // Logging out deletes both unactivated orders
        repo.logoutCustomer()
        assertEquals(0, db.subscriptionDao().getAllOrdersOnce().size)

        // 2. Cloud user creates a pending order + has a separate already-UNLOCKED order
        val cloudRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-cloud-del" to "buyer@cloud.in" },
            onlineChecker = { true }
        )
        val cloudUnlocked = cloudRepo.createOrder(monthly.id, "Cloud Unlocked", "9876543210", false, "Road A", "buyer@cloud.in").getOrThrow()
        val unlockedIssued = cloudRepo.approveOrderAndGenerateCode(cloudUnlocked.id).getOrThrow()
        cloudRepo.redeem18DigitCode(unlockedIssued.rawCodeDigits).getOrThrow() // marks order status = UNLOCKED
        val cloudPending = cloudRepo.createOrder(monthly.id, "Cloud Pending", "9876543210", false, "Road B", "buyer@cloud.in").getOrThrow()

        // Calling onBeforeCloudSignOut() deletes pending generated order while keeping already-UNLOCKED history
        cloudRepo.onBeforeCloudSignOut()
        assertNull(db.subscriptionDao().getOrderByRef(cloudPending.orderRef))
        assertNotNull(db.subscriptionDao().getOrderByRef(cloudUnlocked.orderRef))
    }

    @Test
    fun activityLogsCaptureNewAndOldUsersAndPruneAfterTwoDays() = runTest {
        repo.ensureSeeded()
        val now = 1_785_000_000_000L

        // Log NEW_USER activity (should survive within 48h window)
        repo.logUserActivity(
            eventType = "SCREEN_VISIT",
            screenName = "Plans",
            summary = "Opened Plans screen",
            nowMillis = now - 6L * 3_600_000L // 6h ago -> expires in 42h
        )
        // Simulate an already expired (> 48h old) activity row directly in Room
        db.subscriptionDao().insertUserActivity(
            com.example.data.local.UserActivityEntity(
                activityId = "EXPIRED_ACT_1",
                userType = "OLD_USER",
                actorEmail = "old@chemist.in",
                eventType = "SCREEN_VISIT",
                screenName = "Dashboard",
                summary = "Visited 3 days ago",
                createdAtMillis = now - 72L * 3_600_000L,
                expiresAtMillis = now - 24L * 3_600_000L
            )
        )
        // Unlock user so next logged activity is recorded as OLD_USER
        val stateNow = db.subscriptionDao().getAppStateOnce()!!
        db.subscriptionDao().upsertAppState(
            stateNow.copy(isUnlocked = true, activatedAtMillis = now - 3_600_000L)
        )
        // Log fresh OLD_USER activity
        repo.logUserActivity(
            eventType = "BILLING_SALE",
            screenName = "Billing",
            summary = "Created bill INV-99",
            nowMillis = now
        )

        val retained = db.subscriptionDao().getActiveUserActivitiesOnce(nowMillis = now)
        assertEquals(2, retained.size)
        assertTrue(retained.none { it.activityId == "EXPIRED_ACT_1" })
        assertTrue(retained.all { it.expiresAtMillis - it.createdAtMillis == SubscriptionRepository.ACTIVITY_RETENTION_MILLIS })
        assertTrue(retained.any { it.userType == "NEW_USER" && it.screenName == "Plans" })
        assertTrue(retained.any { it.userType == "OLD_USER" && it.eventType == "BILLING_SALE" })
    }

    @Test
    fun telemetrySnapshotExposesLocationFieldsSafelyWithoutLocationPermission() {
        val locPrefs = context.getSharedPreferences("medicare_device_location_cache", Context.MODE_PRIVATE)
        locPrefs.edit().clear().commit()
        val snap = DeviceTelemetryCollector.collectLocalSnapshot(context)
        assertFalse(DeviceTelemetryCollector.hasCoarseLocationPermission(context))
        assertEquals("", snap.locationLabel)
        assertEquals("UNAVAILABLE", snap.locationSource)

        // Once cached from IP/Coarse geo, subsequent telemetry snapshots carry location safely
        locPrefs.edit()
            .putString("last_location_label", "Pune, Maharashtra, India")
            .putString("last_location_source", "IP_GEOLOCATION")
            .commit()
        val cachedSnap = DeviceTelemetryCollector.collectLocalSnapshot(context)
        assertEquals("Pune, Maharashtra, India", cachedSnap.locationLabel)
        assertEquals("IP_GEOLOCATION", cachedSnap.locationSource)
        assertTrue(cachedSnap.summaryLine().contains("Pune, Maharashtra, India"))
    }

    @Test
    fun notificationCenterPersistsAllPermissionTogglesAndControlsDispatch() {
        context.getSharedPreferences(NotificationCenterPreferences.PREFS_NAME, Context.MODE_PRIVATE)
            .edit().clear().commit()
        val app = context as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifMgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        Shadows.shadowOf(notifMgr).allNotifications.clear()

        // 1. Custom permissions state round-trips through SharedPreferences and syncs OS channels
        val custom = NotificationCenterState(
            showNotifications = true,
            notificationSpotlight = true,
            notificationBadges = false,
            floatingNotifications = false,
            lockScreenNotifications = false,
            soundEnabled = false,
            vibrationEnabled = false,
            permanentNotifications = true,
            downloadProgressEnabled = true,
            orderUpdatesEnabled = true,
            subscriptionRemindersEnabled = true,
            expiryAlertsEnabled = false,
            inventoryAlertsEnabled = true,
            payablesAlertsEnabled = true
        )
        NotificationCenterPreferences.saveAndSync(context, custom)
        val loaded = NotificationCenterPreferences.load(context)
        assertEquals(custom, loaded)
        assertTrue(NotificationCenterPreferences.isChannelDispatchAllowed(context, NotificationCenterPreferences.CHANNEL_DOWNLOAD_PROGRESS))
        assertFalse(NotificationCenterPreferences.isChannelDispatchAllowed(context, com.example.utils.InventoryAlertWorker.CHANNEL_EXPIRY))

        // 2. Permanent notifications toggle sets FLAG_ONGOING_EVENT on built Notification
        val built = NotificationCenterPreferences.applyPreferencesToBuilder(
            context = context,
            builder = NotificationCompat.Builder(context, NotificationCenterPreferences.CHANNEL_DOWNLOAD_PROGRESS)
                .setSmallIcon(com.example.R.drawable.ic_launcher_foreground)
                .setContentTitle("Invoice PDF")
                .setContentText("Saved"),
            title = "Invoice PDF",
            body = "Saved"
        ).build()
        assertTrue((built.flags and Notification.FLAG_ONGOING_EVENT) != 0)

        // 3. Download Progress category posts notification when enabled, and suppresses when disabled
        assertTrue(
            NotificationCenterPreferences.notifyFileDownloadProgress(
                context = context,
                fileName = "Inventory_Export.csv",
                completed = true
            )
        )
        NotificationCenterPreferences.saveAndSync(
            context,
            custom.copy(downloadProgressEnabled = false)
        )
        assertFalse(
            NotificationCenterPreferences.notifyFileDownloadProgress(
                context = context,
                fileName = "Inventory_Export.csv",
                completed = true
            )
        )

        // 4. Master Show notifications = false disables all channels including buyer order alerts
        NotificationCenterPreferences.saveAndSync(
            context,
            NotificationCenterState(showNotifications = false)
        )
        assertFalse(NotificationCenterPreferences.isChannelDispatchAllowed(context, BuyerOrderNotificationHelper.CHANNEL_ID))
        val sampleOrder = com.example.data.local.SubscriptionOrderEntity(
            orderRef = "MCP-NOTIF-OFF",
            planId = 1L,
            planCode = "MONTHLY_30D",
            planName = "30 Days Plan",
            durationDays = 30,
            isLifetime = false,
            originalAmountPaise = 29900L,
            appliedDiscountPaise = 0L,
            exactAmountPaise = 29900L,
            upiIdSnapshot = "test@upi",
            payeeNameSnapshot = "MediCare",
            upiUriSnapshot = "upi://pay?pa=test@upi",
            status = "CONFIRMED_FOR_PAYMENT",
            customerName = "Test",
            customerPhone = "9876543210"
        )
        assertFalse(
            BuyerOrderNotificationHelper.notifyOrderConfirmed(
                context = context,
                order = sampleOrder,
                forceNotify = true
            )
        )
    }

    @Test
    fun orderCreationAndConfirmationRequireCloudEmailAndSyncToCredentials() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // 1. Disconnected user (no Cloud Sign-In) cannot buy a plan or generate an order
        val signedOutRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { null },
            onlineChecker = { true }
        )
        val blockedCreate = signedOutRepo.createOrder(
            monthly.id, "Guest User", "9876543210", false, "MG Road, Pune", "guest@example.com"
        )
        assertTrue(blockedCreate.isFailure)
        assertTrue(blockedCreate.exceptionOrNull()!!.message!!.contains("Cloud Sign-In", ignoreCase = true))

        // 2. Signed-in user with blank or invalid email is rejected
        val blankEmail = repo.createOrder(monthly.id, "Email Buyer", "9876543210", false, "MG Road, Pune", "  ")
        assertTrue(blankEmail.isFailure)
        val invalidEmail = repo.createOrder(monthly.id, "Email Buyer", "9876543210", false, "MG Road, Pune", "bad-email")
        assertTrue(invalidEmail.isFailure)

        // 3. Legacy order without connected email cannot be confirmed by admin
        val legacyNoEmail = com.example.data.local.SubscriptionOrderEntity(
            orderRef = "MCP-NO-EMAIL-1",
            planId = monthly.id,
            planCode = monthly.planCode,
            planName = monthly.name,
            durationDays = monthly.durationDays,
            isLifetime = false,
            originalAmountPaise = monthly.basePricePaise,
            appliedDiscountPaise = 0L,
            exactAmountPaise = monthly.basePricePaise,
            upiIdSnapshot = "9096333822-1@okbizaxis",
            payeeNameSnapshot = "Trendy Mobiles",
            upiUriSnapshot = "upi://pay?pa=9096333822-1@okbizaxis&am=199.00",
            customerName = "No Email Buyer",
            customerPhone = "9876543210",
            customerEmail = "",
            customerAddress = "Street 1"
        )
        db.subscriptionDao().insertOrder(legacyNoEmail)
        val blockedConfirm = repo.adminConfirmOrder("MCP-NO-EMAIL-1")
        assertTrue(blockedConfirm.isFailure)
        assertTrue(blockedConfirm.exceptionOrNull()!!.message!!.contains("email", ignoreCase = true))

        // 4. Valid order with connected Cloud Sign-In email persists, syncs, and flows to IssuedLoginCredentials
        val validOrder = repo.createOrder(
            monthly.id, "Email Buyer", "9876543210", true, "MG Road, Pune", "verified.buyer@gmail.com"
        ).getOrThrow()
        assertEquals("verified.buyer@gmail.com", validOrder.customerEmail)
        assertEquals("verified.buyer@gmail.com", db.subscriptionDao().getOrderByRef(validOrder.orderRef)!!.customerEmail)

        val confirmed = repo.adminConfirmOrder(validOrder.orderRef).getOrThrow()
        assertEquals("CONFIRMED_FOR_PAYMENT", confirmed.status)
        assertEquals("verified.buyer@gmail.com", confirmed.customerEmail)

        val issued = repo.approveOrderAndGenerateCode(validOrder.id).getOrThrow()
        repo.redeem18DigitCode(issued.rawCodeDigits).getOrThrow()
        assertEquals("verified.buyer@gmail.com", repo.pendingCredentials.value?.customerEmail)
        assertEquals("verified.buyer@gmail.com", repo.getStoredCustomerEmail())
    }

    @Test
    fun generatedOrderCopyPersistsThroughCacheCleanupsAndResetsOnDataClearOrReinstall() = runTest {
        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!

        // 1. Normal session keeps generated order intact when install sentinel matches
        val order1 = repo.createOrder(
            monthly.id, "Session Buyer", "9876543210", false, "MG Road, Pune", "session@medicare.in"
        ).getOrThrow()
        assertFalse(repo.ensureOrderCopyFreshForSession())
        assertEquals(order1.orderRef, repo.getActiveBuyerOrderRef())
        assertNotNull(db.subscriptionDao().getOrderByRef(order1.orderRef))

        // 2. Background OS cache cleanup (cacheDir wiped) MUST NOT delete active incoming orders/notifications
        java.io.File(context.cacheDir, "medicare_order_cache.token").delete()
        assertFalse(repo.ensureOrderCopyFreshForSession("OS cache trim"))
        assertEquals(order1.orderRef, repo.getActiveBuyerOrderRef())
        assertNotNull(db.subscriptionDao().getOrderByRef(order1.orderRef))

        // 3. Simulating Clear Data / Reinstall (noBackupFilesDir sentinel deleted) automatically resets generated order copy
        java.io.File(context.noBackupFilesDir, "medicare_order_install.token").delete()
        assertTrue(repo.ensureOrderCopyFreshForSession("Reinstall detected"))
        assertEquals("", repo.getActiveBuyerOrderRef())
        assertNull(db.subscriptionDao().getOrderByRef(order1.orderRef))
    }

    @Test
    fun adminOrderNotificationRetriesAfterPermissionGranted() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val pendingOrder = repo.createOrder(
            planId = monthly.id,
            customerName = "Perm Retry Buyer",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "Station Road",
            customerEmail = "retry@medicare.in"
        ).getOrThrow()

        AdminOrderNotificationHelper.adminSessionVerifier = { true }
        try {
            // 1. Permission NOT yet granted -> returns false AND must NOT permanently suppress the order
            Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))

            // 2. Once admin grants POST_NOTIFICATIONS -> notification fires cleanly WITHOUT forceNotify
            Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
            assertTrue(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))
            // 3. Subsequent duplicate call is now deduplicated
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))
        } finally {
            AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        }
    }

    @Test
    fun upiChooserIntentShowsAllInstalledUpiAppsWithoutLockingPackage() {
        val uri = "upi://pay?pa=9096333822-1@okbizaxis&pn=Trendy+Mobiles&am=199.00"
        val chooser = InstalledUpiAppsHelper.buildUpiChooserIntent(uri, context = null)
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val inner = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            chooser.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            chooser.getParcelableExtra(Intent.EXTRA_INTENT)
        }
        assertNotNull(inner)
        assertEquals(Intent.ACTION_VIEW, inner!!.action)
        assertNull("Chooser base intent must not lock to a single UPI package", inner.`package`)
        assertEquals("upi://pay?pa=9096333822-1@okbizaxis&am=199.00", inner.dataString)
        // Non-activity context gets FLAG_ACTIVITY_NEW_TASK
        assertTrue((chooser.flags and Intent.FLAG_ACTIVITY_NEW_TASK) != 0)
    }

    @Test
    fun buyerOrderNotificationRetriesAfterPermissionGranted() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(
            planId = monthly.id,
            customerName = "Buyer Retry",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "Main Road",
            customerEmail = "buyer.retry@medicare.in"
        ).getOrThrow()
        val confirmed = order.copy(status = "CONFIRMED_FOR_PAYMENT")

        // Denied first -> must NOT permanently suppress future delivery
        Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(BuyerOrderNotificationHelper.notifyOrderConfirmed(context, confirmed))

        // Granted next -> fires cleanly without forceNotify
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(BuyerOrderNotificationHelper.notifyOrderConfirmed(context, confirmed))
        assertFalse(BuyerOrderNotificationHelper.notifyOrderConfirmed(context, confirmed))
    }

    @Test
    fun adminCanPostNotificationsRespectsPermissionAndChannelToggle() {
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        AdminOrderNotificationHelper.adminSessionVerifier = { true }
        try {
            NotificationCenterPreferences.saveAndSync(context, NotificationCenterState(showNotifications = true, orderUpdatesEnabled = true))
            assertTrue(AdminOrderNotificationHelper.canPostAdminNotifications(context))

            NotificationCenterPreferences.saveAndSync(context, NotificationCenterState(showNotifications = true, orderUpdatesEnabled = false))
            assertFalse(AdminOrderNotificationHelper.canPostAdminNotifications(context))

            NotificationCenterPreferences.saveAndSync(context, NotificationCenterState(showNotifications = true, orderUpdatesEnabled = true))
            Shadows.shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
            assertFalse(AdminOrderNotificationHelper.canPostAdminNotifications(context))
        } finally {
            AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        }
    }

    @Test
    fun ensureOrderUploadedFailsClearlyWithoutCloudAndAdminEmailIsCaseInsensitive() = runTest {
        assertTrue(SubscriptionRepository.isVerifiedOwnerAdminEmail("Subhashalase7@gmail.com", true))
        assertTrue(SubscriptionRepository.isVerifiedOwnerAdminEmail("subhashalase7@gmail.com", true))
        assertFalse(SubscriptionRepository.isVerifiedOwnerAdminEmail("Subhashalase7@gmail.com", false))
        assertFalse(SubscriptionRepository.isVerifiedOwnerAdminEmail("other@gmail.com", true))

        repo.ensureSeeded()
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(
            planId = monthly.id,
            customerName = "Sync Check",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "Market Road",
            customerEmail = "sync@medicare.in"
        ).getOrThrow()
        assertFalse(repo.isOrderCloudSynced(order.orderRef))
        assertTrue(repo.ensureOrderUploadedToCloud(order).isFailure)
        assertTrue(repo.syncOrdersFromCloudForAdmin().isFailure)
    }

    @Test
    fun strictNotificationIsolationBetweenAdminAndUserSessions() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        NotificationCenterPreferences.saveAndSync(
            context,
            NotificationCenterState(
                showNotifications = true,
                orderUpdatesEnabled = true,
                downloadProgressEnabled = true
            )
        )
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val order = repo.createOrder(
            planId = monthly.id,
            customerName = "Iso Buyer",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "Iso Street, Pune",
            customerEmail = "iso@medicare.in"
        ).getOrThrow()

        try {
            // 1. Non-admin session: admin notifications strictly blocked; buyer notifications allowed
            AdminOrderNotificationHelper.adminSessionVerifier = { false }
            assertFalse(AdminOrderNotificationHelper.canPostAdminNotifications(context))
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, order, forceNotify = true))
            assertTrue(
                BuyerOrderNotificationHelper.notifyOrderConfirmed(
                    context,
                    order.copy(status = "CONFIRMED_FOR_PAYMENT"),
                    forceNotify = true
                )
            )

            // 2. Admin session: buyer & download notifications strictly blocked; admin notifications allowed
            AdminOrderNotificationHelper.adminSessionVerifier = { true }
            assertTrue(AdminOrderNotificationHelper.canPostAdminNotifications(context))
            assertFalse(
                BuyerOrderNotificationHelper.notifyOrderConfirmed(
                    context,
                    order.copy(status = "CONFIRMED_FOR_PAYMENT"),
                    forceNotify = true
                )
            )
            assertFalse(
                BuyerOrderNotificationHelper.notifyOrderDenied(
                    context,
                    order.copy(status = "REJECTED", notes = "Denied"),
                    forceNotify = true
                )
            )
            assertFalse(
                NotificationCenterPreferences.notifyFileDownloadProgress(
                    context = context,
                    fileName = "Admin_Blocked_Export.csv",
                    completed = true
                )
            )
        } finally {
            AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        }
    }

    @Test
    fun inboxTargetRoutesEveryNotificationCategoryToCorrectDestination() {
        fun ev(cat: String, title: String = "T", body: String = "B") =
            NotificationEventEntity(dedupeKey = "k-$cat-$title", category = cat, title = title, body = body)

        assertEquals(InboxTarget.INVENTORY_LOW_STOCK, resolveInboxTarget(ev("LOW_STOCK")))
        assertEquals(InboxTarget.INVENTORY_OUT_OF_STOCK, resolveInboxTarget(ev("OUT_OF_STOCK")))
        assertEquals(InboxTarget.EXPIRY, resolveInboxTarget(ev("EXPIRY_30")))
        assertEquals(InboxTarget.EXPIRY, resolveInboxTarget(ev("EXPIRED")))
        assertEquals(InboxTarget.ALERTS_INSIGHTS, resolveInboxTarget(ev("EXPIRED_VALUE")))
        assertEquals(InboxTarget.ALERTS_INSIGHTS, resolveInboxTarget(ev("SLOW_MOVING")))
        assertEquals(InboxTarget.SUPPLIER_PAYMENTS, resolveInboxTarget(ev("SUPPLIER_DUE")))
        assertEquals(InboxTarget.PURCHASE_ORDERS, resolveInboxTarget(ev("PO_DUE")))
        assertEquals(InboxTarget.PURCHASE_RETURNS, resolveInboxTarget(ev("RETURN_PENDING")))
        assertEquals(InboxTarget.CUSTOMERS_OVERDUE, resolveInboxTarget(ev("CUSTOMER_DUE")))
        assertEquals(InboxTarget.PRESCRIPTIONS, resolveInboxTarget(ev("RX_PENDING")))
        assertEquals(InboxTarget.REFILL_REMINDERS, resolveInboxTarget(ev("REFILL_DUE")))
        assertEquals(InboxTarget.EXPENSES, resolveInboxTarget(ev("RECURRING_EXPENSE_DUE")))
        assertEquals(InboxTarget.EMPLOYEES, resolveInboxTarget(ev("SALARY_DUE")))
        assertEquals(InboxTarget.TRANSFERS, resolveInboxTarget(ev("STOCK_TRANSFER")))
        assertEquals(InboxTarget.SETTINGS, resolveInboxTarget(ev("SUBSCRIPTION_REMINDER")))
    }

    @Test
    fun upiIntentSanitizerStripsRiskyAndUnsignedParamsAndPreservesMinimalPaymentFields() {
        val raw = "upi://pay?pa=9096333822-1@okbizaxis&pn=Trendy%20Mobiles&am=199.00&cu=INR&tn=Order1&tr=MCP-12345&mc=5411&sign=abc&url=https://x"
        val clean = InstalledUpiAppsHelper.sanitizeUpiUriForIntent(raw)
        assertTrue(clean.contains("pa=9096333822-1@okbizaxis"))
        assertTrue(clean.contains("am=199.00"))
        assertTrue(clean.contains("cu=INR"))
        assertFalse(clean.contains("pn="))
        assertFalse(clean.contains("tn="))
        assertFalse(clean.contains("tr="))
        assertFalse(clean.contains("mc="))
        assertFalse(clean.contains("sign="))
        assertFalse(clean.contains("url="))
        assertEquals("9096333822-1@okbizaxis", InstalledUpiAppsHelper.extractUpiParam(raw, "pa"))
        assertEquals("199.00", InstalledUpiAppsHelper.extractUpiParam(raw, "am"))
        assertEquals("Trendy Mobiles", InstalledUpiAppsHelper.extractUpiParam(raw, "pn"))
    }

    @Test
    fun upiPrintableQrCardAndManualLauncherHandleInputsSafely() {
        val cleanUri = InstalledUpiAppsHelper.sanitizeUpiUriForIntent(
            "upi://pay?pa=9096333822-1@okbizaxis&pn=Trendy%20Mobiles&am=199.00&cu=INR&tr=MCP-1&tn=Order"
        )
        val qr = UpiQrGenerator.generateQrBitmap(cleanUri, 256)
        assertNotNull(qr)
        val card = InstalledUpiAppsHelper.buildPrintableQrCard(qr!!, "9096333822-1@okbizaxis", "₹199")
        assertEquals(720, card.width)
        assertEquals(880, card.height)
        assertFalse(InstalledUpiAppsHelper.openInstalledUpiAppNormally(context, "com.nonexistent.upi.app"))
    }

    @Test
    fun freeTrialLogoutLocksAppWhilePreservingTrialUsedAndExpiry() = runTest {
        repo.ensureSeeded()
        val now = System.currentTimeMillis()
        val expiry = now + 86_400_000L
        db.subscriptionDao().upsertAppState(
            com.example.data.local.AppSubscriptionStateEntity(
                id = 1,
                isUnlocked = true,
                activePlanCode = "FREE_TRIAL",
                activePlanName = "1-Day Free Trial",
                isLifetime = false,
                activeOrderRef = "TRIAL-1D",
                isFreeTrial = true,
                trialUsed = true,
                activatedAtMillis = now,
                expiresAtMillis = expiry,
                boundDeviceId = repo.currentDeviceId(),
                integrityHash = "hash"
            )
        )

        repo.logoutCustomer()

        val after = db.subscriptionDao().getAppStateOnce()!!
        assertFalse("Free trial logout must lock the app", after.isUnlocked)
        assertTrue("Free trial logout must preserve trialUsed flag", after.trialUsed)
        assertEquals(expiry, after.expiresAtMillis)
        assertEquals("", after.integrityHash)
    }

    @Test
    fun adminOrderNotificationPersistsAndUpdatesWhenUtrSubmittedForWhatsApp() = runTest {
        repo.ensureSeeded()
        val app = context.applicationContext as Application
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val monthly = db.subscriptionDao().getPlanByCode("MONTHLY_30D")!!
        val pendingOrder = repo.createOrder(
            planId = monthly.id,
            customerName = "WhatsApp Buyer",
            customerPhone = "9876543210",
            autoRenewRequested = false,
            customerAddress = "MG Road",
            customerEmail = "wa.buyer@medicare.in"
        ).getOrThrow()

        AdminOrderNotificationHelper.adminSessionVerifier = { true }
        try {
            assertTrue(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, pendingOrder))
            // Submitting UTR / clicking Send Order on WhatsApp moves status to AWAITING_VERIFICATION ->
            // incoming order notification MUST stay active and fire updated UTR notification!
            val awaitingOrder = pendingOrder.copy(
                status = "AWAITING_VERIFICATION",
                utrReference = "UTR987654321",
                updatedAt = System.currentTimeMillis() + 500L
            )
            assertTrue(SubscriptionEngine.isIncomingOrderStatus(awaitingOrder.status))
            assertTrue(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, awaitingOrder))
            assertFalse(AdminOrderNotificationHelper.notifyPendingOrderForAdmin(context, awaitingOrder))
        } finally {
            AdminOrderNotificationHelper.adminSessionVerifier = AdminOrderNotificationHelper::isSignedInOwnerAdmin
        }
    }

    @Test
    fun cloudEmailCachePersistsResolvedGoogleEmailForUid() {
        val uid = "uid_google_123"
        val prefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        assertNull(prefs.getString("cloud_email_$uid", null))
        SubscriptionRepository.cacheCloudUserEmail(context, uid, "Buyer.Clinic@Gmail.com")
        assertEquals("Buyer.Clinic@Gmail.com", prefs.getString("cloud_email_$uid", null))
        assertEquals("Buyer.Clinic@Gmail.com", prefs.getString("customer_email", null))
        SubscriptionRepository.clearCachedCloudUserEmails(context)
        assertNull(prefs.getString("cloud_email_$uid", null))
    }

    @Test
    fun buyerLicenseVerificationRequiresInternetAndCloudAuth() = runTest {
        // Offline test:
        val offlineRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { "uid-buyer" to "buyer@test.com" },
            onlineChecker = { false }
        )
        val offlineOutcome = offlineRepo.verifyBuyerLicenseAutomatically()
        assertTrue(offlineOutcome is BuyerVerificationOutcome.Offline)

        // Signed out test:
        val signedOutRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { null },
            onlineChecker = { true }
        )
        val signedOutOutcome = signedOutRepo.verifyBuyerLicenseAutomatically()
        assertTrue(signedOutOutcome is BuyerVerificationOutcome.NeedsCloudAuth)

        // Denied when no active cloud records found:
        repo.ensureSeeded()
        val deniedOutcome = repo.verifyBuyerLicenseAutomatically()
        assertTrue(deniedOutcome is BuyerVerificationOutcome.Denied)
        val state = db.subscriptionDao().getAppStateOnce()
        assertNotNull(state)
        assertFalse(state!!.isUnlocked)
    }


}




