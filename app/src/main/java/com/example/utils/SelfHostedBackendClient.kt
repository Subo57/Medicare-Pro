package com.example.utils

import android.content.Context
import com.example.data.local.ActivationCodeEntity
import com.example.data.local.SubscriptionOrderEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class SelfHostConfig(
    val hostUrl: String = "",
    val adminKey: String = "",
    val preferSelfHost: Boolean = false
) {
    val isConfigured: Boolean
        get() = SelfHostedBackendClient.isValidHostUrl(hostUrl)

    val hasAdminAccess: Boolean
        get() = isConfigured && adminKey.trim().length >= 8
}

data class SelfHostPingResult(
    val hostName: String,
    val adminKeyConfigured: Boolean,
    val extraInfo: String = ""
)

/**
 * Real HTTPS client for MediCare Pro's free self-hosted backend
 * (Google Apps Script + Google Sheets OR standalone Node.js server).
 * Automatically handles Google Apps Script 302 redirects on POST/GET responses.
 */
class SelfHostedBackendClient(private val context: Context) {

    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    fun getConfig(): SelfHostConfig {
        val url = prefs.getString(KEY_HOST_URL, "").orEmpty().trim()
        val adminKey = prefs.getString(KEY_ADMIN_KEY, "").orEmpty().trim()
        val prefer = prefs.getBoolean(KEY_PREFER_SELF_HOST, false)
        return SelfHostConfig(
            hostUrl = url,
            adminKey = adminKey,
            preferSelfHost = prefer
        )
    }

    fun saveConfig(
        hostUrl: String,
        adminKey: String,
        preferSelfHost: Boolean
    ): Result<SelfHostConfig> {
        val cleanUrl = normalizeHostUrl(hostUrl)
        if (cleanUrl.isNotBlank() && !isValidHostUrl(cleanUrl)) {
            return Result.failure(
                IllegalArgumentException("Host URL must start with https:// (for example your Google Apps Script Web App URL).")
            )
        }
        val cleanKey = adminKey.trim()
        val effectivePrefer = if (cleanUrl.isBlank()) false else preferSelfHost
        prefs.edit()
            .putString(KEY_HOST_URL, cleanUrl)
            .putString(KEY_ADMIN_KEY, cleanKey)
            .putBoolean(KEY_PREFER_SELF_HOST, effectivePrefer)
            .apply()
        return Result.success(SelfHostConfig(cleanUrl, cleanKey, effectivePrefer))
    }

    fun loadBundledAppsScript(): String {
        return runCatching {
            context.assets.open(SCRIPT_ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        }.getOrDefault("")
    }

    suspend fun ping(overrideUrl: String? = null): Result<SelfHostPingResult> {
        val targetUrl = normalizeHostUrl(overrideUrl ?: getConfig().hostUrl)
        if (!isValidHostUrl(targetUrl)) {
            return Result.failure(IllegalArgumentException("Enter a valid https:// host URL first."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val sep = if (targetUrl.contains('?')) '&' else '?'
                val body = httpRequest("${targetUrl}${sep}action=ping", "GET", null)
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Host ping failed." })
                }
                val hostName = json.optString("host").ifBlank { "Self-Hosted Server" }
                val adminReady = json.optBoolean("adminKeyConfigured", false)
                val extra = json.optString("spreadsheetName").ifBlank {
                    if (json.has("orderCount")) "${json.optInt("orderCount")} orders" else ""
                }
                SelfHostPingResult(
                    hostName = hostName,
                    adminKeyConfigured = adminReady,
                    extraInfo = extra
                )
            }
        }
    }

    suspend fun uploadOrder(order: SubscriptionOrderEntity, effectiveEmail: String): Result<Unit> {
        val cfg = getConfig()
        if (!cfg.isConfigured) {
            return Result.failure(IllegalStateException("Self-hosted backend URL is not configured."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val orderJson = JSONObject()
                    .put("orderRef", order.orderRef)
                    .put("planCode", order.planCode)
                    .put("planName", order.planName)
                    .put("durationDays", order.durationDays)
                    .put("isLifetime", order.isLifetime)
                    .put("originalAmountPaise", order.originalAmountPaise)
                    .put("appliedDiscountPaise", order.appliedDiscountPaise)
                    .put("exactAmountPaise", order.exactAmountPaise)
                    .put("currency", order.currency.ifBlank { "INR" })
                    .put("upiIdSnapshot", order.upiIdSnapshot)
                    .put("payeeNameSnapshot", order.payeeNameSnapshot)
                    .put("upiUriSnapshot", order.upiUriSnapshot)
                    .put("customerName", order.customerName)
                    .put("customerPhone", order.customerPhone)
                    .put("customerEmail", effectiveEmail.ifBlank { order.customerEmail })
                    .put("customerAddress", order.customerAddress)
                    .put("customerDeviceId", order.customerDeviceId)
                    .put("utrReference", order.utrReference)
                    .put("autoRenewEnabled", order.autoRenewEnabled)
                    .put("notes", order.notes)
                    .put("createdAt", order.createdAt)
                    .put("updatedAt", order.updatedAt)

                val payload = JSONObject()
                    .put("action", "create_order")
                    .put("order", orderJson)
                val body = httpRequest(cfg.hostUrl, "POST", payload.toString())
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Failed creating order on self-hosted server." })
                }
                Unit
            }
        }
    }

    suspend fun listOrdersForAdmin(): Result<List<SubscriptionOrderEntity>> {
        val cfg = getConfig()
        if (!cfg.hasAdminAccess) {
            return Result.failure(IllegalStateException("Configure your self-hosted URL and Admin Key (min 8 chars)."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val sep = if (cfg.hostUrl.contains('?')) '&' else '?'
                val encodedKey = URLEncoder.encode(cfg.adminKey, "UTF-8")
                val body = httpRequest("${cfg.hostUrl}${sep}action=list_orders&adminKey=$encodedKey", "GET", null)
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Failed reading orders from host." })
                }
                val arr = json.optJSONArray("orders") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val orderRef = obj.optString("orderRef").trim()
                        if (orderRef.isBlank()) continue
                        val exactPaise = obj.optLong("exactAmountPaise", 0L)
                        val now = System.currentTimeMillis()
                        val createdAt = obj.optLong("createdAt", now).takeIf { it > 0L } ?: now
                        val updatedAt = obj.optLong("updatedAt", createdAt).takeIf { it > 0L } ?: createdAt
                        add(
                            SubscriptionOrderEntity(
                                orderRef = orderRef,
                                planId = 0L,
                                planCode = obj.optString("planCode").ifBlank { "SELF_HOST" },
                                planName = obj.optString("planName").ifBlank { "Subscription" },
                                durationDays = obj.optInt("durationDays", 30),
                                isLifetime = obj.optBoolean("isLifetime", false),
                                originalAmountPaise = obj.optLong("originalAmountPaise", exactPaise),
                                appliedDiscountPaise = obj.optLong("appliedDiscountPaise", 0L),
                                exactAmountPaise = exactPaise,
                                currency = obj.optString("currency").ifBlank { "INR" },
                                upiIdSnapshot = obj.optString("upiIdSnapshot"),
                                payeeNameSnapshot = obj.optString("payeeNameSnapshot").ifBlank { "Trendy Mobiles" },
                                upiUriSnapshot = obj.optString("upiUriSnapshot"),
                                customerName = obj.optString("customerName"),
                                customerPhone = obj.optString("customerPhone"),
                                customerEmail = obj.optString("customerEmail"),
                                customerAddress = obj.optString("customerAddress"),
                                customerDeviceId = obj.optString("customerDeviceId"),
                                utrReference = obj.optString("utrReference"),
                                status = obj.optString("status").ifBlank { "PENDING_PAYMENT" },
                                autoRenewEnabled = obj.optBoolean("autoRenewEnabled", false),
                                notes = obj.optString("notes"),
                                createdAt = createdAt,
                                updatedAt = updatedAt
                            )
                        )
                    }
                }.sortedByDescending { it.createdAt }
            }
        }
    }

    suspend fun updateOrderStatusBestEffort(orderRef: String, status: String, notes: String): Result<Unit> {
        val cfg = getConfig()
        if (!cfg.hasAdminAccess) return Result.failure(IllegalStateException("Self-host admin key not configured."))
        return withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("action", "update_order_status")
                    .put("adminKey", cfg.adminKey)
                    .put("orderRef", orderRef)
                    .put("status", status.uppercase(Locale.US))
                    .put("notes", notes)
                val body = httpRequest(cfg.hostUrl, "POST", payload.toString())
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Failed updating order status on host." })
                }
                Unit
            }
        }
    }

    suspend fun issueActivationCodeHashBestEffort(code: ActivationCodeEntity): Result<Unit> {
        val cfg = getConfig()
        if (!cfg.hasAdminAccess) return Result.failure(IllegalStateException("Self-host admin key not configured."))
        return withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("action", "issue_code")
                    .put("adminKey", cfg.adminKey)
                    .put("codeHash", code.codeHash.lowercase(Locale.US))
                    .put("orderRef", code.orderRef)
                    .put("planName", code.planName)
                    .put("durationDays", code.durationDays)
                    .put("isLifetime", code.isLifetime)
                    .put("amountPaise", code.amountPaise)
                    .put("maskedCode", code.maskedCode)
                    .put("issuedBy", code.issuedBy)
                val body = httpRequest(cfg.hostUrl, "POST", payload.toString())
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Failed saving code hash on host." })
                }
                Unit
            }
        }
    }

    suspend fun verifyAndConsumeCodeHash(
        codeHash: String,
        deviceId: String,
        email: String
    ): Result<ActivationCodeEntity> {
        val cfg = getConfig()
        if (!cfg.isConfigured) {
            return Result.failure(IllegalStateException("Self-hosted backend URL is not configured."))
        }
        return withContext(Dispatchers.IO) {
            runCatching {
                val payload = JSONObject()
                    .put("action", "verify_and_consume_code")
                    .put("codeHash", codeHash.lowercase(Locale.US))
                    .put("deviceId", deviceId)
                    .put("email", email)
                val body = httpRequest(cfg.hostUrl, "POST", payload.toString())
                val json = JSONObject(body)
                if (!json.optBoolean("ok", false)) {
                    throw IllegalStateException(json.optString("error").ifBlank { "Invalid or used activation code." })
                }
                val c = json.optJSONObject("code")
                    ?: throw IllegalStateException("Host returned empty code record.")
                ActivationCodeEntity(
                    orderId = 0L,
                    orderRef = c.optString("orderRef"),
                    codeHash = c.optString("codeHash").ifBlank { codeHash },
                    maskedCode = c.optString("maskedCode").ifBlank { "••••••-••••••-••••" },
                    planName = c.optString("planName").ifBlank { "Plan" },
                    durationDays = c.optInt("durationDays", 30),
                    isLifetime = c.optBoolean("isLifetime", false),
                    amountPaise = c.optLong("amountPaise", 0L),
                    status = "ISSUED",
                    issuedBy = c.optString("issuedBy").ifBlank { "Owner" },
                    issuedAt = c.optLong("issuedAt", System.currentTimeMillis()),
                    redeemedByDeviceId = deviceId
                )
            }
        }
    }

    private fun httpRequest(urlStr: String, method: String, jsonBody: String?): String {
        var currentUrl = urlStr
        var currentMethod = method
        var currentBody = jsonBody
        var redirects = 0

        while (redirects < 4) {
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = currentMethod
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                instanceFollowRedirects = false
                useCaches = false
                setRequestProperty("Accept", "application/json")
                if (currentBody != null && currentMethod == "POST") {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                    val bytes = currentBody.toByteArray(Charsets.UTF_8)
                    setFixedLengthStreamingMode(bytes.size)
                }
            }
            try {
                if (currentBody != null && currentMethod == "POST") {
                    conn.outputStream.use { out ->
                        out.write(currentBody.toByteArray(Charsets.UTF_8))
                        out.flush()
                    }
                }
                val code = conn.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val loc = conn.getHeaderField("Location").orEmpty().trim()
                    if (loc.isBlank()) throw IllegalStateException("Redirect missing Location header (HTTP $code).")
                    if (!loc.startsWith("https://", ignoreCase = true)) {
                        throw IllegalStateException("Refused insecure redirect URL.")
                    }
                    currentUrl = loc
                    // Google Apps Script responds to POST with 302 pointing to GET echo JSON URL
                    if (code in listOf(301, 302, 303)) {
                        currentMethod = "GET"
                        currentBody = null
                    }
                    redirects++
                    continue
                }
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
                if (code !in 200..299 && text.isBlank()) {
                    throw IllegalStateException("Host returned HTTP $code.")
                }
                return text
            } finally {
                runCatching { conn.disconnect() }
            }
        }
        throw IllegalStateException("Too many redirects from host.")
    }

    companion object {
        private const val PREFS_NAME = "medicare_self_host_prefs"
        private const val KEY_HOST_URL = "host_url"
        private const val KEY_ADMIN_KEY = "admin_key"
        private const val KEY_PREFER_SELF_HOST = "prefer_self_host"
        private const val SCRIPT_ASSET_NAME = "medicare_self_host_script.gs"
        private const val CONNECT_TIMEOUT_MS = 10_000
        private const val READ_TIMEOUT_MS = 15_000

        fun normalizeHostUrl(raw: String): String = raw.trim().trimEnd('/')

        fun isValidHostUrl(raw: String): Boolean {
            val clean = normalizeHostUrl(raw)
            if (!clean.startsWith("https://", ignoreCase = true)) return false
            if (clean.length < 12) return false
            return runCatching {
                val parsed = URL(clean)
                parsed.protocol.equals("https", ignoreCase = true) && !parsed.host.isNullOrBlank()
            }.getOrDefault(false)
        }
    }
}
