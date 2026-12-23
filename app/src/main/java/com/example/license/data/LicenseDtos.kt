package com.example.license.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for `POST /v1/licenses/verify`.
 */
@Serializable
data class LicenseVerifyRequest(
    @SerialName("licenseKey")
    val licenseKey: String,
    @SerialName("deviceHash")
    val deviceHash: String,
    @SerialName("nonce")
    val nonce: String
)

/**
 * Response body from `POST /v1/licenses/verify`.
 */
@Serializable
data class LicenseVerifyResponse(
    @SerialName("valid")
    val valid: Boolean = false,
    @SerialName("plan")
    val plan: String? = null,
    @SerialName("expiresAt")
    val expiresAt: String? = null,
    @SerialName("token")
    val token: String? = null,
    @SerialName("reason")
    val reason: String? = null
)

/**
 * Decoded JSON payload stored in the Base64URL segment before `.` in [LicenseVerifyResponse.token].
 */
@Serializable
data class LicenseTokenPayload(
    @SerialName("plan")
    val plan: String? = null,
    @SerialName("exp")
    val exp: String? = null,
    @SerialName("dev")
    val dev: String? = null,
    @SerialName("nonce")
    val nonce: String? = null,
    @SerialName("iat")
    val iat: String? = null,
    @SerialName("sub")
    val sub: String? = null
)
