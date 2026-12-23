package com.example.license.data

import kotlinx.serialization.json.Json
import okhttp3.ConnectionSpec
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import java.io.IOException
import java.net.URI
import java.util.concurrent.TimeUnit

interface LicenseApiService {
    @POST("v1/licenses/verify")
    suspend fun verifyLicense(@Body request: LicenseVerifyRequest): retrofit2.Response<LicenseVerifyResponse>
}

class InsecureTransportException(message: String) : IOException(message)

/**
 * Interceptor enforcing HTTPS-only transport on every license verification call.
 */
class HttpsOnlyInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        if (!request.url.isHttps) {
            throw InsecureTransportException("HTTPS connection is required for license verification.")
        }
        return chain.proceed(request)
    }
}

object LicenseApiFactory {
    val json: Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        explicitNulls = false
    }

    /**
     * Normalizes a user-supplied server URL into an HTTPS base URL ending with `/`,
     * or returns `null` if invalid or non-HTTPS.
     */
    fun normalizeAndValidateBaseUrl(rawUrl: String): String? {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return null
        val candidate = if (trimmed.contains("://")) trimmed else "https://$trimmed"
        val uri = try {
            URI(candidate)
        } catch (_: Throwable) {
            return null
        }
        if (!uri.scheme.equals("https", ignoreCase = true)) return null
        val host = uri.host?.trim().orEmpty()
        if (host.isEmpty() || host.contains(" ")) return null
        val portPart = if (uri.port > 0) ":${uri.port}" else ""
        val pathRaw = uri.rawPath.orEmpty()
            .removeSuffix("/v1/licenses/verify")
            .removeSuffix("v1/licenses/verify")
            .trimEnd('/')
        val pathPart = if (pathRaw.isEmpty()) "/" else "$pathRaw/"
        return "https://$host$portPart$pathPart"
    }

    fun createOkHttpClient(): OkHttpClient =
        OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS, ConnectionSpec.COMPATIBLE_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .addInterceptor(HttpsOnlyInterceptor())
            .build()

    fun createService(
        rawBaseUrl: String,
        okHttpClient: OkHttpClient = createOkHttpClient()
    ): LicenseApiService {
        val normalized = normalizeAndValidateBaseUrl(rawBaseUrl)
            ?: throw InsecureTransportException("Please configure a valid HTTPS verification server URL.")
        val contentType = "application/json".toMediaType()
        return Retrofit.Builder()
            .baseUrl(normalized)
            .client(okHttpClient)
            .addConverterFactory(json.asConverterFactory(contentType))
            .build()
            .create(LicenseApiService::class.java)
    }
}
