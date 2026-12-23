package com.example

import android.app.Application
import android.content.Context
import android.util.Base64
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BillingAuthManager
import com.example.data.repository.BillingRepository
import com.example.data.repository.PharmacyRepository
import com.example.viewmodel.BillingViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class BillingSecurityRoleTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var authManager: BillingAuthManager
    private lateinit var billingVm: BillingViewModel

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("medicare_auth_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        authManager = BillingAuthManager(context)
        val pharmacyRepo = PharmacyRepository(db)
        val billingRepo = BillingRepository(db)
        billingVm = BillingViewModel(pharmacyRepo, billingRepo, authManager)
    }

    @After
    fun tearDown() {
        db.close()
        Dispatchers.resetMain()
    }

    @Test
    fun emailAdminPolicyAllowsOnlyVerifiedOwnerOrAppAdmin() {
        val owner = "shopowner@gmail.com"
        assertTrue(BillingAuthManager.isAuthorizedEmailAdmin(owner, true, owner))
        assertTrue(BillingAuthManager.isAuthorizedEmailAdmin("SHOPOWNER@GMAIL.COM", true, owner))
        assertTrue(
            BillingAuthManager.isAuthorizedEmailAdmin(
                BillingAuthManager.DEFAULT_OWNER_ADMIN_EMAIL,
                true,
                owner
            )
        )
        assertFalse("Unverified owner email must be denied", BillingAuthManager.isAuthorizedEmailAdmin(owner, false, owner))
        assertFalse("Staff email must be denied", BillingAuthManager.isAuthorizedEmailAdmin("cashier@gmail.com", true, owner))
        assertFalse("Blank email must be denied", BillingAuthManager.isAuthorizedEmailAdmin("", true, owner))
        assertFalse("Null email must be denied", BillingAuthManager.isAuthorizedEmailAdmin(null, true, owner))
    }

    @Test
    fun googleIdTokenParserValidatesClaimsStrictly() {
        val now = 1_800_000_000L
        fun jwt(payloadJson: String): String {
            val h = Base64.encodeToString("""{"alg":"RS256"}""".toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            val p = Base64.encodeToString(payloadJson.toByteArray(), Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP)
            return "$h.$p.sig"
        }

        val valid = jwt("""{"iss":"https://accounts.google.com","aud":"client-123","exp":${now + 300},"email":"owner@pharmacy.in","email_verified":true}""")
        val parsed = BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(valid, "client-123", now)
        assertNotNull(parsed)
        assertEquals("owner@pharmacy.in", parsed!!.first)
        assertTrue(parsed.second)

        val wrongAud = jwt("""{"iss":"https://accounts.google.com","aud":"other-client","exp":${now + 300},"email":"owner@pharmacy.in","email_verified":true}""")
        assertNull(BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(wrongAud, "client-123", now))

        val expired = jwt("""{"iss":"https://accounts.google.com","aud":"client-123","exp":${now - 10},"email":"owner@pharmacy.in","email_verified":true}""")
        assertNull(BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(expired, "client-123", now))

        val wrongIss = jwt("""{"iss":"https://evil.example","aud":"client-123","exp":${now + 300},"email":"owner@pharmacy.in","email_verified":true}""")
        assertNull(BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(wrongIss, "client-123", now))

        val unverified = jwt("""{"iss":"https://accounts.google.com","aud":"client-123","exp":${now + 300},"email":"owner@pharmacy.in","email_verified":false}""")
        val unverifiedParsed = BillingAuthManager.extractVerifiedEmailFromGoogleIdToken(unverified, "client-123", now)
        assertNotNull(unverifiedParsed)
        assertFalse(unverifiedParsed!!.second)
    }

    @Test
    fun roleSwitchRequiresEmailAdminAndUpdatesUiStateReactively() = runTest {
        val collector = backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            billingVm.uiState.collect()
        }
        advanceUntilIdle()
        assertEquals("OWNER", billingVm.currentRole.value)
        assertEquals("OWNER", billingVm.uiState.value.activeRole)

        // Staff email denied -> role remains OWNER
        val denied = billingVm.setActiveRoleWithEmailAdmin(
            role = "CASHIER",
            verifiedEmail = "staff@gmail.com",
            isEmailVerified = true,
            registeredOwnerEmail = "owner@pharmacy.in"
        )
        assertTrue(denied.isFailure)
        advanceUntilIdle()
        assertEquals("OWNER", billingVm.currentRole.value)
        assertEquals("OWNER", billingVm.uiState.value.activeRole)
        assertEquals("OWNER", authManager.getCurrentRole())

        // Verified owner email allowed -> currentRole and uiState.activeRole update immediately!
        val allowed = billingVm.setActiveRoleWithEmailAdmin(
            role = "CASHIER",
            verifiedEmail = "owner@pharmacy.in",
            isEmailVerified = true,
            registeredOwnerEmail = "owner@pharmacy.in"
        )
        assertTrue(allowed.isSuccess)
        assertEquals("CASHIER", billingVm.currentRole.value)
        assertEquals("CASHIER", authManager.getCurrentRole())
        assertEquals("owner@pharmacy.in", billingVm.lastAdminVerifiedByEmail())
        var waitedMs = 0L
        while (billingVm.uiState.value.activeRole != "CASHIER" && waitedMs < 5_000L) {
            Thread.sleep(25L)
            waitedMs += 25L
            testScheduler.runCurrent()
        }
        assertEquals("CASHIER", billingVm.uiState.value.activeRole)

        // Switching back to OWNER also requires verified email admin
        val backDenied = billingVm.setActiveRoleWithEmailAdmin(
            role = "OWNER",
            verifiedEmail = "owner@pharmacy.in",
            isEmailVerified = false,
            registeredOwnerEmail = "owner@pharmacy.in"
        )
        assertTrue(backDenied.isFailure)
        advanceUntilIdle()
        assertEquals("CASHIER", billingVm.currentRole.value)
        assertEquals("CASHIER", billingVm.uiState.value.activeRole)

        val invalidRole = billingVm.setActiveRoleWithEmailAdmin(
            role = "SUPER_HACKER",
            verifiedEmail = "owner@pharmacy.in",
            isEmailVerified = true,
            registeredOwnerEmail = "owner@pharmacy.in"
        )
        assertTrue(invalidRole.isFailure)
        collector.cancel()
    }

    @Test
    fun adminPinUpdateRequiresValidPinAndEmailAdminRights() = runTest {
        assertTrue(billingVm.verifyPin(BillingAuthManager.DEFAULT_PIN))

        // Short PIN rejected
        assertTrue(
            billingVm.updatePinWithEmailAdmin(
                newPin = "12",
                verifiedEmail = "owner@pharmacy.in",
                isEmailVerified = true,
                registeredOwnerEmail = "owner@pharmacy.in"
            ).isFailure
        )
        // Staff email rejected
        assertTrue(
            billingVm.updatePinWithEmailAdmin(
                newPin = "5678",
                verifiedEmail = "cashier@pharmacy.in",
                isEmailVerified = true,
                registeredOwnerEmail = "owner@pharmacy.in"
            ).isFailure
        )
        assertTrue(billingVm.verifyPin(BillingAuthManager.DEFAULT_PIN))

        // Verified owner email succeeds
        assertTrue(
            billingVm.updatePinWithEmailAdmin(
                newPin = "5678",
                verifiedEmail = "owner@pharmacy.in",
                isEmailVerified = true,
                registeredOwnerEmail = "owner@pharmacy.in"
            ).isSuccess
        )
        assertFalse(billingVm.verifyPin(BillingAuthManager.DEFAULT_PIN))
        assertTrue(billingVm.verifyPin("5678"))
        assertEquals("owner@pharmacy.in", billingVm.lastAdminVerifiedByEmail())
    }
}
