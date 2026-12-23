package com.example

import com.example.license.data.CachedLicenseRecord
import com.example.license.data.LicenseApiFactory
import com.example.license.data.LicenseApiService
import com.example.license.data.LicenseEntitlement
import com.example.license.data.LicenseRepository
import com.example.license.data.LicenseStore
import com.example.license.data.LicenseTokenParser
import com.example.license.data.LicenseVerifyRequest
import com.example.license.data.LicenseVerifyResponse
import com.example.license.data.LicenseVerifyResult
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import retrofit2.Response
import java.io.IOException
import java.util.Base64

class LicenseSystemUnitTest {

    private class InMemoryLicenseStore(
        var cached: CachedLicenseRecord? = null,
        var baseUrl: String = "https://license.example.com/"
    ) : LicenseStore {
        override fun readCached(): CachedLicenseRecord? = cached
        override fun writeCached(record: CachedLicenseRecord) { cached = record }
        override fun clearCached() { cached = null }
        override fun readServerBaseUrl(): String = baseUrl
        override fun writeServerBaseUrl(url: String) { baseUrl = url }
    }

    private fun makeToken(plan: String, dev: String, nonce: String, exp: String? = null): String {
        val expField = if (exp != null) ""","exp":"$exp"""" else ""
        val json = """{"plan":"$plan","dev":"$dev","nonce":"$nonce"$expField}"""
        val encoded = Base64.getUrlEncoder().withoutPadding().encodeToString(json.toByteArray(Charsets.UTF_8))
        return "$encoded.fakeSignature"
    }

    @Test
    fun formatLicenseKey_trimsAndGroupsByFour() {
        assertEquals("ABCD-1234-EFGH-5678", LicenseRepository.formatLicenseKey(" abcd 1234-efgh5678 "))
    }

    @Test
    fun normalizeAndValidateBaseUrl_rejectsHttpAndNormalizesHttps() {
        assertNull(LicenseApiFactory.normalizeAndValidateBaseUrl("http://insecure.example.com"))
        assertEquals(
            "https://license.example.com/",
            LicenseApiFactory.normalizeAndValidateBaseUrl("https://license.example.com/v1/licenses/verify")
        )
        assertEquals(
            "https://license.example.com/api/",
            LicenseApiFactory.normalizeAndValidateBaseUrl("license.example.com/api")
        )
    }

    @Test
    fun tokenParser_decodesBase64UrlPayload() {
        val token = makeToken("lifetime", "dev-hash-1", "nonce-1")
        val payload = LicenseTokenParser.parsePayload(token)
        assertNotNull(payload)
        assertEquals("lifetime", payload?.plan)
        assertEquals("dev-hash-1", payload?.dev)
        assertEquals("nonce-1", payload?.nonce)
    }

    @Test
    fun lifetimeLicense_unlocksOfflineIndefinitely() {
        val store = InMemoryLicenseStore(
            cached = CachedLicenseRecord(
                licenseKey = "LIFE-1111-2222",
                token = makeToken("lifetime", "dev-abc", "n1"),
                plan = "lifetime",
                expiresAt = null,
                lastVerifiedAtMillis = 1_000L
            )
        )
        val repo = LicenseRepository(store, { "dev-abc" }, clock = { 999_999_999_999L })
        val state = repo.evaluateCachedEntitlement()
        assertTrue(state is LicenseEntitlement.Unlocked)
        assertEquals("lifetime", (state as LicenseEntitlement.Unlocked).plan)
    }

    @Test
    fun recurringLicense_allowsWithin72hGraceAndLocksAfter() {
        val now = 1_800_000_000_000L // ~2027-01-15
        val futureIso = "2030-01-01T00:00:00Z"
        val store = InMemoryLicenseStore(
            cached = CachedLicenseRecord(
                licenseKey = "REC1-2222-3333",
                token = makeToken("recurring", "dev-abc", "n1", futureIso),
                plan = "recurring",
                expiresAt = futureIso,
                lastVerifiedAtMillis = now - (71L * 60L * 60L * 1000L)
            )
        )
        val repo = LicenseRepository(store, { "dev-abc" }, clock = { now })
        assertTrue(repo.evaluateCachedEntitlement() is LicenseEntitlement.Unlocked)

        store.cached = store.cached!!.copy(lastVerifiedAtMillis = now - (73L * 60L * 60L * 1000L))
        val locked = repo.evaluateCachedEntitlement()
        assertTrue(locked is LicenseEntitlement.Locked)
        assertEquals(LicenseRepository.REASON_OFFLINE_GRACE_EXPIRED, (locked as LicenseEntitlement.Locked).reasonCode)
    }

    @Test
    fun verifyOnline_locksAndClearsLifetimeCacheOnRevocation() = runBlocking {
        val store = InMemoryLicenseStore(
            cached = CachedLicenseRecord(
                licenseKey = "LIFE-1111-2222",
                token = makeToken("lifetime", "dev-abc", "old"),
                plan = "lifetime",
                expiresAt = null,
                lastVerifiedAtMillis = 100L
            )
        )
        val fakeApi = object : LicenseApiService {
            override suspend fun verifyLicense(request: LicenseVerifyRequest): Response<LicenseVerifyResponse> {
                return Response.success(
                    LicenseVerifyResponse(valid = false, reason = "invalid_or_revoked")
                )
            }
        }
        val repo = LicenseRepository(store, { "dev-abc" }, { fakeApi }, { "nonce-x" })
        val result = repo.verifyOnline("LIFE-1111-2222")
        assertTrue(result is LicenseVerifyResult.Rejected)
        assertNull(store.readCached())
    }

    @Test
    fun verifyOnline_rejectsNonceMismatchAndHandles429() = runBlocking {
        val store = InMemoryLicenseStore()
        val mismatchApi = object : LicenseApiService {
            override suspend fun verifyLicense(request: LicenseVerifyRequest): Response<LicenseVerifyResponse> {
                return Response.success(
                    LicenseVerifyResponse(
                        valid = true,
                        plan = "lifetime",
                        token = makeToken("lifetime", "dev-abc", "wrong-nonce")
                    )
                )
            }
        }
        val repoMismatch = LicenseRepository(store, { "dev-abc" }, { mismatchApi }, { "expected-nonce" })
        val mismatch = repoMismatch.verifyOnline("ABCD-EFGH-1234")
        assertTrue(mismatch is LicenseVerifyResult.Rejected)
        assertEquals(LicenseRepository.REASON_NONCE_MISMATCH, (mismatch as LicenseVerifyResult.Rejected).reasonCode)

        val rateLimitApi = object : LicenseApiService {
            override suspend fun verifyLicense(request: LicenseVerifyRequest): Response<LicenseVerifyResponse> {
                return Response.error(429, "Too Many Requests".toResponseBody("text/plain".toMediaType()))
            }
        }
        val repo429 = LicenseRepository(store, { "dev-abc" }, { rateLimitApi })
        val limited = repo429.verifyOnline("ABCD-EFGH-1234")
        assertTrue(limited is LicenseVerifyResult.TransientError)
        assertEquals(LicenseRepository.REASON_RATE_LIMITED, (limited as LicenseVerifyResult.TransientError).reasonCode)
    }

    @Test
    fun verifyOnline_handlesOfflineIoGracefully() = runBlocking {
        val store = InMemoryLicenseStore()
        val offlineApi = object : LicenseApiService {
            override suspend fun verifyLicense(request: LicenseVerifyRequest): Response<LicenseVerifyResponse> {
                throw IOException("Network unreachable")
            }
        }
        val repo = LicenseRepository(store, { "dev-abc" }, { offlineApi })
        val result = repo.verifyOnline("ABCD-EFGH-1234")
        assertTrue(result is LicenseVerifyResult.TransientError)
        assertEquals(LicenseRepository.REASON_OFFLINE, (result as LicenseVerifyResult.TransientError).reasonCode)
    }
}
