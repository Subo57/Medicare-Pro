package com.example.license.data

import android.annotation.SuppressLint
import android.content.Context
import android.content.SharedPreferences
import android.provider.Settings
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.json.Json
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

data class CachedLicenseRecord(
    val licenseKey: String,
    val token: String,
    val plan: String,
    val expiresAt: String?,
    val lastVerifiedAtMillis: Long
)

interface LicenseStore {
    fun readCached(): CachedLicenseRecord?
    fun writeCached(record: CachedLicenseRecord)
    fun clearCached()
    fun readServerBaseUrl(): String
    fun writeServerBaseUrl(url: String)
}

/**
 * Android Keystore backed [EncryptedSharedPreferences] storage for activated license credentials.
 */
class LicenseCryptoStore(context: Context) : LicenseStore {
    private val appContext = context.applicationContext
    private val prefs: SharedPreferences = createEncryptedPrefs(appContext)

    override fun readCached(): CachedLicenseRecord? {
        val licenseKey = prefs.getString(KEY_LICENSE_KEY, null)?.trim().orEmpty()
        val token = prefs.getString(KEY_TOKEN, null)?.trim().orEmpty()
        val plan = prefs.getString(KEY_PLAN, null)?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val expiresAt = prefs.getString(KEY_EXPIRES_AT, null)?.trim()?.takeIf { it.isNotEmpty() }
        val lastVerifiedAt = prefs.getLong(KEY_LAST_VERIFIED_AT, 0L)
        if (licenseKey.isEmpty() || token.isEmpty() || plan.isEmpty()) return null
        return CachedLicenseRecord(
            licenseKey = licenseKey,
            token = token,
            plan = plan,
            expiresAt = expiresAt,
            lastVerifiedAtMillis = lastVerifiedAt
        )
    }

    override fun writeCached(record: CachedLicenseRecord) {
        prefs.edit()
            .putString(KEY_LICENSE_KEY, record.licenseKey.trim())
            .putString(KEY_TOKEN, record.token.trim())
            .putString(KEY_PLAN, record.plan.trim().lowercase(Locale.ROOT))
            .putString(KEY_EXPIRES_AT, record.expiresAt?.trim())
            .putLong(KEY_LAST_VERIFIED_AT, record.lastVerifiedAtMillis)
            .apply()
    }

    override fun clearCached() {
        prefs.edit()
            .remove(KEY_LICENSE_KEY)
            .remove(KEY_TOKEN)
            .remove(KEY_PLAN)
            .remove(KEY_EXPIRES_AT)
            .remove(KEY_LAST_VERIFIED_AT)
            .apply()
    }

    override fun readServerBaseUrl(): String {
        val stored = prefs.getString(KEY_SERVER_BASE_URL, null)?.trim().orEmpty()
        if (stored.isNotEmpty()) return stored
        // Fall back to existing self-hosted URL preference if user already configured one.
        val legacyUrl = try {
            appContext.getSharedPreferences("medicare_self_host_prefs", Context.MODE_PRIVATE)
                .getString("server_base_url", null)?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        return LicenseApiFactory.normalizeAndValidateBaseUrl(legacyUrl).orEmpty()
    }

    override fun writeServerBaseUrl(url: String) {
        prefs.edit().putString(KEY_SERVER_BASE_URL, url.trim()).apply()
    }

    companion object {
        private const val PREFS_NAME = "medicare_license_secure_store"
        private const val KEY_LICENSE_KEY = "license_key"
        private const val KEY_TOKEN = "license_token"
        private const val KEY_PLAN = "license_plan"
        private const val KEY_EXPIRES_AT = "license_expires_at"
        private const val KEY_LAST_VERIFIED_AT = "last_verified_at"
        private const val KEY_SERVER_BASE_URL = "server_base_url"

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            return try {
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (_: Throwable) {
                // Recover once from corrupted keystore state (e.g. restored backup across devices).
                try {
                    context.deleteSharedPreferences(PREFS_NAME)
                } catch (_: Throwable) {
                }
                val masterKey = MasterKey.Builder(context)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    context,
                    PREFS_NAME,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            }
        }
    }
}

object LicenseDeviceIdProvider {
    @SuppressLint("HardwareIds")
    fun computeDeviceHash(context: Context): String {
        val androidId = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
                ?.trim().orEmpty()
        } catch (_: Throwable) {
            ""
        }
        val pkg = context.packageName.orEmpty()
        return sha256Hex("$pkg:$androidId")
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(String.format(Locale.US, "%02x", b))
        }
        return sb.toString()
    }
}

/**
 * Pure-JVM RFC 4648 Base64URL payload parser compatible with Android API 24+ and unit tests.
 */
object LicenseTokenParser {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    private val decodeTable = IntArray(128) { -1 }.apply {
        for (i in 'A'..'Z') this[i.code] = i - 'A'
        for (i in 'a'..'z') this[i.code] = i - 'a' + 26
        for (i in '0'..'9') this[i.code] = i - '0' + 52
        this['-'.code] = 62
        this['_'.code] = 63
        this['+'.code] = 62
        this['/'.code] = 63
    }

    fun parsePayload(token: String): LicenseTokenPayload? {
        val trimmed = token.trim()
        val dotIndex = trimmed.indexOf('.')
        if (dotIndex <= 0) return null
        val payloadSegment = trimmed.substring(0, dotIndex)
        val decodedBytes = decodeBase64Url(payloadSegment) ?: return null
        val payloadJson = String(decodedBytes, Charsets.UTF_8)
        return try {
            json.decodeFromString(LicenseTokenPayload.serializer(), payloadJson)
        } catch (_: Throwable) {
            null
        }
    }

    fun decodeBase64Url(input: String): ByteArray? {
        val clean = input.trim().trimEnd('=')
        if (clean.isEmpty()) return null
        val out = ArrayList<Byte>((clean.length * 3) / 4)
        var buffer = 0
        var bitsCollected = 0
        for (ch in clean) {
            if (ch.code >= 128) return null
            val value = decodeTable[ch.code]
            if (value < 0) return null
            buffer = (buffer shl 6) or value
            bitsCollected += 6
            if (bitsCollected >= 8) {
                bitsCollected -= 8
                out.add(((buffer shr bitsCollected) and 0xFF).toByte())
            }
        }
        return out.toByteArray()
    }
}

/**
 * Pure-JVM ISO-8601 UTC timestamp parser safe on Android API 24+.
 */
object LicenseDateParser {
    private val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSX",
        "yyyy-MM-dd'T'HH:mm:ssX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd"
    )

    fun parseIsoToEpochMillis(iso: String?): Long? {
        val raw = iso?.trim().orEmpty()
        if (raw.isEmpty()) return null
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = sdf.parse(raw)
                if (parsed != null) return parsed.time
            } catch (_: Throwable) {
            }
        }
        return null
    }

    fun formatReadableDate(isoOrNull: String?): String {
        val millis = parseIsoToEpochMillis(isoOrNull) ?: return isoOrNull?.trim().orEmpty().ifEmpty { "—" }
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return sdf.format(millis)
    }

    fun formatTimestamp(millis: Long): String {
        if (millis <= 0L) return "Not yet verified"
        val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())
        return sdf.format(millis)
    }
}
