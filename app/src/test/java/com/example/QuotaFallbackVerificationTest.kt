package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.repository.SubscriptionRepository
import com.example.domain.BuyerVerificationOutcome
import com.example.domain.SubscriptionEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuotaFallbackVerificationTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private val validCodeDigits = "482917305624819372"
    private val validCodeFormatted = SubscriptionEngine.format18DigitCode(validCodeDigits)
    private val validEmail = "buyer@example.com"
    private val validLoginId = "MCP-842190"
    private val nowMillis = 1_800_000_000_000L
    private val futureExpiry = nowMillis + 30L * SubscriptionEngine.DAY_MILLIS

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun seedBuyerLicense(
        email: String = validEmail,
        loginId: String = validLoginId,
        codeDigits: String = validCodeDigits,
        isLifetime: Boolean = false,
        expiresAt: Long = futureExpiry
    ) {
        val codeHash = SubscriptionEngine.hashActivationCode(codeDigits)
        context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
            .edit()
            .putString("customer_email", email)
            .putString("licensed_owner_email", email.lowercase())
            .putString("login_id", loginId)
            .putString("activated_code_hash", codeHash)
            .putString("plan_code", "PRO_1M")
            .putString("plan_name", "1 Month Pro")
            .putString("order_ref", "ORD-QUOTA-01")
            .putBoolean("is_lifetime", isLifetime)
            .putLong("activated_at_millis", nowMillis - 10_000L)
            .putLong("expires_at_millis", expiresAt)
            .putBoolean("is_logged_in", false)
            .commit()
    }

    private fun createRepo(
        online: Boolean = true,
        cloudEmail: String? = validEmail
    ): SubscriptionRepository {
        return SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = {
                cloudEmail?.let { "uid-buyer-1" to it }
            },
            onlineChecker = { online }
        )
    }

    @Test
    fun detectsFirestoreQuotaExceededErrorsAccurately() {
        val resourceExhausted = RuntimeException("RESOURCE_EXHAUSTED: Quota exceeded.")
        assertTrue(SubscriptionRepository.isFirestoreQuotaExceeded(resourceExhausted))
        assertTrue(SubscriptionRepository.isFirestoreQuotaExceeded(RuntimeException("Wrapped", resourceExhausted)))
        assertTrue(SubscriptionRepository.isFirestoreQuotaExceeded(Exception("HTTP 429: RESOURCE_EXHAUSTED")))
        assertTrue(SubscriptionRepository.isFirestoreQuotaExceeded(Exception("Daily quota limit reached")))
        assertFalse(SubscriptionRepository.isFirestoreQuotaExceeded(Exception("Network timeout")))
        assertFalse(SubscriptionRepository.isFirestoreQuotaExceeded(Exception("Permission denied")))
    }

    @Test
    fun automaticQuotaFallbackVerifiesValidActiveBuyer() = runBlocking {
        seedBuyerLicense()
        val repo = createRepo(online = true, cloudEmail = validEmail)

        val outcome = repo.tryVerifyQuotaFallbackAutomatically(
            deviceIdOverride = "dev-test-1",
            nowMillis = nowMillis
        )

        assertTrue(outcome is BuyerVerificationOutcome.Valid)
        val valid = outcome as BuyerVerificationOutcome.Valid
        assertEquals("1 Month Pro", valid.planName)
        assertTrue(valid.message.contains("quota fallback", ignoreCase = true))

        val state = db.subscriptionDao().getAppStateOnce()
        assertTrue(state?.isUnlocked == true)
        assertTrue(state?.integrityHash?.isNotBlank() == true)
        val prefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        assertTrue(prefs.getBoolean("is_logged_in", false))
    }

    @Test
    fun automaticQuotaFallbackRejectsMismatchedRevokedOrExpired() = runBlocking {
        seedBuyerLicense()

        // Different signed-in Google email -> must NOT auto-unlock
        val otherEmailRepo = createRepo(online = true, cloudEmail = "other@example.com")
        assertNull(otherEmailRepo.tryVerifyQuotaFallbackAutomatically("dev-test-1", nowMillis))

        // Revoked Login ID -> denied
        context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("revoked_login_ids", setOf(validLoginId.uppercase()))
            .commit()
        val repo = createRepo(online = true, cloudEmail = validEmail)
        val revokedOutcome = repo.tryVerifyQuotaFallbackAutomatically("dev-test-1", nowMillis)
        assertTrue(revokedOutcome is BuyerVerificationOutcome.Denied)
        assertEquals("License Revoked", (revokedOutcome as BuyerVerificationOutcome.Denied).reason)

        // Revoked code hash -> denied
        context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
            .edit()
            .clear()
            .putStringSet(
                "revoked_code_hashes",
                setOf(SubscriptionEngine.hashActivationCode(validCodeDigits).lowercase())
            )
            .commit()
        val revokedCodeOutcome = repo.tryVerifyQuotaFallbackAutomatically("dev-test-1", nowMillis)
        assertTrue(revokedCodeOutcome is BuyerVerificationOutcome.Denied)
        assertEquals("License Revoked", (revokedCodeOutcome as BuyerVerificationOutcome.Denied).reason)

        // Expired plan -> denied with canPurchasePlan = true
        context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE).edit().clear().commit()
        seedBuyerLicense(isLifetime = false, expiresAt = nowMillis - 1_000L)
        db.subscriptionDao().upsertAppState(AppSubscriptionStateEntity(id = 1, isUnlocked = true))
        val expiredOutcome = repo.tryVerifyQuotaFallbackAutomatically("dev-test-1", nowMillis)
        assertTrue(expiredOutcome is BuyerVerificationOutcome.Denied)
        assertEquals("License Expired", (expiredOutcome as BuyerVerificationOutcome.Denied).reason)
        assertTrue(expiredOutcome.canPurchasePlan)
        assertFalse(db.subscriptionDao().getAppStateOnce()?.isUnlocked == true)
    }

    @Test
    fun coldStartActiveLicenseCheckPreventsSplashLockup() {
        seedBuyerLicense(isLifetime = false, expiresAt = futureExpiry)
        // Not logged in yet -> false
        val repo = createRepo(online = true, cloudEmail = validEmail)
        assertFalse(repo.hasLocallyActiveBuyerLicense(nowMillis))

        // Logged in with active matching credentials -> true (opens straight to dashboard, checks silently)
        val prefs = context.getSharedPreferences("medicare_user_credentials", Context.MODE_PRIVATE)
        prefs.edit().putBoolean("is_logged_in", true).commit()
        assertTrue(repo.hasLocallyActiveBuyerLicense(nowMillis))

        // Mismatched signed-in Google email -> false
        assertFalse(createRepo(online = true, cloudEmail = "other@example.com").hasLocallyActiveBuyerLicense(nowMillis))

        // Expired plan -> false
        prefs.edit().putLong("expires_at_millis", nowMillis - 5_000L).commit()
        assertFalse(repo.hasLocallyActiveBuyerLicense(nowMillis))

        // Lifetime plan -> true even with zero expiry
        prefs.edit().putBoolean("is_lifetime", true).putLong("expires_at_millis", 0L).commit()
        assertTrue(repo.hasLocallyActiveBuyerLicense(nowMillis))

        // Revoked Login ID -> false
        context.getSharedPreferences("medicare_revoked_credentials", Context.MODE_PRIVATE)
            .edit()
            .putStringSet("revoked_login_ids", setOf(validLoginId.uppercase()))
            .commit()
        assertFalse(repo.hasLocallyActiveBuyerLicense(nowMillis))
    }

    @Test
    fun manualLinkedVerificationChecksAllCredentialsOnline() = runBlocking {
        seedBuyerLicense()

        // Offline must fail
        val offlineRepo = createRepo(online = false, cloudEmail = validEmail)
        assertTrue(
            offlineRepo.verifyLicenseViaLinkedBuyerDetails(
                validEmail, validLoginId, validCodeFormatted, "dev-test-1", nowMillis
            ).isFailure
        )

        val repo = createRepo(online = true, cloudEmail = validEmail)

        // Wrong Login ID
        assertTrue(
            repo.verifyLicenseViaLinkedBuyerDetails(
                validEmail, "MCP-000000", validCodeFormatted, "dev-test-1", nowMillis
            ).isFailure
        )

        // Wrong 18-digit code
        assertTrue(
            repo.verifyLicenseViaLinkedBuyerDetails(
                validEmail, validLoginId, "918273-645512-345678", "dev-test-1", nowMillis
            ).isFailure
        )

        // Decoy code
        assertTrue(
            repo.verifyLicenseViaLinkedBuyerDetails(
                validEmail, validLoginId, "111111-111111-111111", "dev-test-1", nowMillis
            ).isFailure
        )

        // Wrong email
        assertTrue(
            repo.verifyLicenseViaLinkedBuyerDetails(
                "wrong@example.com", validLoginId, validCodeFormatted, "dev-test-1", nowMillis
            ).isFailure
        )

        // Exact matching Email + Login ID + formatted 18-digit code -> success
        val ok = repo.verifyLicenseViaLinkedBuyerDetails(
            enteredEmail = validEmail.uppercase(),
            enteredLoginId = validLoginId.lowercase(),
            enteredCode18 = validCodeFormatted,
            deviceIdOverride = "dev-test-1",
            nowMillis = nowMillis
        )
        assertTrue(ok.isSuccess)
        assertEquals("1 Month Pro", ok.getOrThrow().planName)
        assertTrue(db.subscriptionDao().getAppStateOnce()?.isUnlocked == true)
    }
}
