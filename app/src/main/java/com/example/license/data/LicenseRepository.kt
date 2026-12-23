package com.example.license.data

import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.UUID

sealed interface LicenseEntitlement {
    data object Checking : LicenseEntitlement

    data class Unlocked(
        val licenseKey: String,
        val plan: String,
        val expiresAt: String?,
        val lastVerifiedAtMillis: Long,
        val isOfflineGrace: Boolean = false,
        val backgroundWarning: String? = null
    ) : LicenseEntitlement

    data class Locked(
        val reasonCode: String,
        val message: String,
        val storedLicenseKey: String = "",
        val isTransientError: Boolean = false
    ) : LicenseEntitlement
}

sealed interface LicenseVerifyResult {
    data class Valid(val entitlement: LicenseEntitlement.Unlocked) : LicenseVerifyResult
    data class Rejected(val reasonCode: String, val message: String) : LicenseVerifyResult
    data class TransientError(val reasonCode: String, val message: String) : LicenseVerifyResult
}

/**
 * Coordinates encrypted local entitlement checks, offline grace rules, and live HTTPS verification.
 */
class LicenseRepository(
    private val store: LicenseStore,
    private val deviceHashProvider: () -> String,
    private val apiProvider: (baseUrl: String) -> LicenseApiService = { LicenseApiFactory.createService(it) },
    private val nonceGenerator: () -> String = { UUID.randomUUID().toString() },
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    fun getDeviceHash(): String = deviceHashProvider()

    fun getServerBaseUrl(): String = store.readServerBaseUrl()

    fun saveServerBaseUrl(rawUrl: String): String? {
        val normalized = LicenseApiFactory.normalizeAndValidateBaseUrl(rawUrl) ?: return null
        store.writeServerBaseUrl(normalized)
        return normalized
    }

    fun getStoredLicenseKey(): String = store.readCached()?.licenseKey.orEmpty()

    /**
     * Evaluates local cached entitlement immediately on launch with zero network blocking.
     */
    fun evaluateCachedEntitlement(nowMillis: Long = clock()): LicenseEntitlement {
        val cached = store.readCached()
            ?: return LicenseEntitlement.Locked(
                reasonCode = REASON_UNLICENSED,
                message = "Enter your license key to activate MediCare Pro."
            )

        val payload = LicenseTokenParser.parsePayload(cached.token)
            ?: return LicenseEntitlement.Locked(
                reasonCode = REASON_INVALID_OR_REVOKED,
                message = mapReasonToUserMessage(REASON_INVALID_OR_REVOKED),
                storedLicenseKey = cached.licenseKey
            )

        val expectedDeviceHash = deviceHashProvider()
        if (payload.dev.isNullOrBlank() || payload.dev != expectedDeviceHash) {
            store.clearCached()
            return LicenseEntitlement.Locked(
                reasonCode = REASON_DEVICE_LIMIT_REACHED,
                message = "This cached license does not belong to this device. Please activate again."
            )
        }

        val effectivePlan = (payload.plan ?: cached.plan).trim().lowercase(Locale.ROOT)
        val effectiveExpiresAt = cached.expiresAt ?: payload.exp

        return when (effectivePlan) {
            PLAN_LIFETIME -> {
                LicenseEntitlement.Unlocked(
                    licenseKey = cached.licenseKey,
                    plan = PLAN_LIFETIME,
                    expiresAt = null,
                    lastVerifiedAtMillis = cached.lastVerifiedAtMillis,
                    isOfflineGrace = false
                )
            }
            PLAN_RECURRING -> {
                val expiresMillis = LicenseDateParser.parseIsoToEpochMillis(effectiveExpiresAt)
                if (expiresMillis == null || expiresMillis <= nowMillis) {
                    LicenseEntitlement.Locked(
                        reasonCode = REASON_EXPIRED,
                        message = mapReasonToUserMessage(REASON_EXPIRED),
                        storedLicenseKey = cached.licenseKey
                    )
                } else {
                    val elapsedSinceVerify = nowMillis - cached.lastVerifiedAtMillis
                    if (cached.lastVerifiedAtMillis <= 0L || elapsedSinceVerify > OFFLINE_GRACE_MILLIS) {
                        LicenseEntitlement.Locked(
                            reasonCode = REASON_OFFLINE_GRACE_EXPIRED,
                            message = mapReasonToUserMessage(REASON_OFFLINE_GRACE_EXPIRED),
                            storedLicenseKey = cached.licenseKey,
                            isTransientError = true
                        )
                    } else {
                        LicenseEntitlement.Unlocked(
                            licenseKey = cached.licenseKey,
                            plan = PLAN_RECURRING,
                            expiresAt = effectiveExpiresAt,
                            lastVerifiedAtMillis = cached.lastVerifiedAtMillis,
                            isOfflineGrace = elapsedSinceVerify > 5L * 60L * 1000L
                        )
                    }
                }
            }
            else -> {
                store.clearCached()
                LicenseEntitlement.Locked(
                    reasonCode = REASON_INVALID_OR_REVOKED,
                    message = mapReasonToUserMessage(REASON_INVALID_OR_REVOKED)
                )
            }
        }
    }

    /**
     * Performs a live `POST /v1/licenses/verify` check with nonce and deviceHash validation.
     */
    suspend fun verifyOnline(
        rawLicenseKey: String,
        serverUrlOverride: String? = null,
        nowMillis: Long = clock()
    ): LicenseVerifyResult {
        val cleanedKey = formatLicenseKey(rawLicenseKey)
        if (cleanedKey.length < 4) {
            return LicenseVerifyResult.Rejected(
                reasonCode = REASON_INVALID_OR_REVOKED,
                message = "Please enter a valid license key."
            )
        }

        val effectiveBaseUrl = LicenseApiFactory.normalizeAndValidateBaseUrl(
            serverUrlOverride ?: store.readServerBaseUrl()
        ) ?: return LicenseVerifyResult.TransientError(
            reasonCode = REASON_SERVER_NOT_CONFIGURED,
            message = "Please enter a valid HTTPS verification server URL."
        )

        val nonce = nonceGenerator()
        val deviceHash = deviceHashProvider()

        val httpResponse = try {
            val service = apiProvider(effectiveBaseUrl)
            service.verifyLicense(
                LicenseVerifyRequest(
                    licenseKey = cleanedKey,
                    deviceHash = deviceHash,
                    nonce = nonce
                )
            )
        } catch (e: InsecureTransportException) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_INSECURE_URL,
                message = e.message ?: "HTTPS connection is required."
            )
        } catch (_: SocketTimeoutException) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_TIMEOUT,
                message = "Verification server timed out. Please check your connection and try again."
            )
        } catch (_: UnknownHostException) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_OFFLINE,
                message = "No internet connection or verification server unreachable."
            )
        } catch (_: IOException) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_OFFLINE,
                message = "Unable to reach the license server right now."
            )
        } catch (_: Throwable) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_SERVER_ERROR,
                message = "Unexpected error while contacting the license server."
            )
        }

        if (httpResponse.code() == 429) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_RATE_LIMITED,
                message = "Too many verification attempts. Please wait a moment and try again."
            )
        }

        if (!httpResponse.isSuccessful) {
            return LicenseVerifyResult.TransientError(
                reasonCode = REASON_SERVER_ERROR,
                message = "License server returned HTTP ${httpResponse.code()}. Please try again shortly."
            )
        }

        val body = httpResponse.body()
            ?: return LicenseVerifyResult.TransientError(
                reasonCode = REASON_SERVER_ERROR,
                message = "Empty response from license server."
            )

        if (!body.valid) {
            val reasonCode = body.reason?.trim()?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotEmpty() } ?: REASON_INVALID_OR_REVOKED
            // Immediately lock and clear cache on explicit revocation/invalid/expired/device limit.
            if (reasonCode == REASON_INVALID_OR_REVOKED ||
                reasonCode == REASON_EXPIRED ||
                reasonCode == REASON_DEVICE_LIMIT_REACHED
            ) {
                store.clearCached()
            }
            return LicenseVerifyResult.Rejected(
                reasonCode = reasonCode,
                message = mapReasonToUserMessage(reasonCode)
            )
        }

        val token = body.token?.trim().orEmpty()
        val payload = LicenseTokenParser.parsePayload(token)
            ?: return LicenseVerifyResult.Rejected(
                reasonCode = REASON_INVALID_OR_REVOKED,
                message = "Server returned an invalid license token. Please contact support."
            )

        if (payload.nonce != nonce) {
            return LicenseVerifyResult.Rejected(
                reasonCode = REASON_NONCE_MISMATCH,
                message = "Security check failed (nonce mismatch). Please try activating again."
            )
        }

        if (payload.dev != deviceHash) {
            return LicenseVerifyResult.Rejected(
                reasonCode = REASON_DEVICE_LIMIT_REACHED,
                message = "License token does not match this device."
            )
        }

        val resolvedPlan = (body.plan ?: payload.plan ?: PLAN_RECURRING).trim().lowercase(Locale.ROOT)
        val resolvedExpiresAt = if (resolvedPlan == PLAN_LIFETIME) {
            null
        } else {
            body.expiresAt?.trim()?.takeIf { it.isNotEmpty() } ?: payload.exp?.trim()?.takeIf { it.isNotEmpty() }
        }

        if (resolvedPlan == PLAN_RECURRING) {
            val expiresMillis = LicenseDateParser.parseIsoToEpochMillis(resolvedExpiresAt)
            if (expiresMillis == null || expiresMillis <= nowMillis) {
                store.clearCached()
                return LicenseVerifyResult.Rejected(
                    reasonCode = REASON_EXPIRED,
                    message = mapReasonToUserMessage(REASON_EXPIRED)
                )
            }
        }

        store.writeServerBaseUrl(effectiveBaseUrl)
        store.writeCached(
            CachedLicenseRecord(
                licenseKey = cleanedKey,
                token = token,
                plan = resolvedPlan,
                expiresAt = resolvedExpiresAt,
                lastVerifiedAtMillis = nowMillis
            )
        )

        return LicenseVerifyResult.Valid(
            LicenseEntitlement.Unlocked(
                licenseKey = cleanedKey,
                plan = resolvedPlan,
                expiresAt = resolvedExpiresAt,
                lastVerifiedAtMillis = nowMillis,
                isOfflineGrace = false
            )
        )
    }

    fun deactivateAndClearKey() {
        store.clearCached()
    }

    companion object {
        const val PLAN_LIFETIME = "lifetime"
        const val PLAN_RECURRING = "recurring"
        const val OFFLINE_GRACE_MILLIS = 72L * 60L * 60L * 1000L

        const val REASON_UNLICENSED = "unlicensed"
        const val REASON_INVALID_OR_REVOKED = "invalid_or_revoked"
        const val REASON_EXPIRED = "expired"
        const val REASON_DEVICE_LIMIT_REACHED = "device_limit_reached"
        const val REASON_OFFLINE_GRACE_EXPIRED = "offline_grace_expired"
        const val REASON_NONCE_MISMATCH = "nonce_mismatch"
        const val REASON_RATE_LIMITED = "rate_limited"
        const val REASON_TIMEOUT = "timeout"
        const val REASON_OFFLINE = "offline"
        const val REASON_SERVER_ERROR = "server_error"
        const val REASON_SERVER_NOT_CONFIGURED = "server_not_configured"
        const val REASON_INSECURE_URL = "insecure_url"

        /**
         * Trims, uppercases, strips non-alphanumeric characters, and groups as XXXX-XXXX-XXXX-...
         */
        fun formatLicenseKey(raw: String): String {
            val cleaned = raw.trim().uppercase(Locale.ROOT).filter { it.isLetterOrDigit() }
            if (cleaned.isEmpty()) return ""
            return cleaned.chunked(4).joinToString("-")
        }

        fun maskLicenseKey(key: String): String {
            val formatted = formatLicenseKey(key)
            val alnum = formatted.filter { it.isLetterOrDigit() }
            if (alnum.length <= 4) return "****"
            return "••••-••••-${alnum.takeLast(4)}"
        }

        fun mapReasonToUserMessage(reason: String?): String {
            return when (reason?.trim()?.lowercase(Locale.ROOT)) {
                REASON_INVALID_OR_REVOKED ->
                    "This license key is invalid or has been revoked. Please check your key or contact support."
                REASON_EXPIRED ->
                    "Your subscription plan has expired. Please renew your license and tap Check Status."
                REASON_DEVICE_LIMIT_REACHED ->
                    "Maximum device limit reached for this license key. Deactivate another device or contact support."
                REASON_OFFLINE_GRACE_EXPIRED ->
                    "Your 72-hour offline grace period has ended. Connect to the internet and tap Check Status to continue."
                REASON_RATE_LIMITED ->
                    "Too many requests right now. Please wait a minute and try again."
                REASON_NONCE_MISMATCH ->
                    "Response integrity verification failed. Please retry on a trusted network."
                REASON_SERVER_NOT_CONFIGURED ->
                    "Set your HTTPS verification server URL before activating a license key."
                REASON_INSECURE_URL ->
                    "Only HTTPS server URLs are permitted for license verification."
                REASON_OFFLINE ->
                    "You appear to be offline. Connect to Wi-Fi or mobile data and try again."
                REASON_TIMEOUT ->
                    "The verification server took too long to respond. Please try again."
                else ->
                    "Unable to verify your license right now. Please check your key and try again."
            }
        }
    }
}
