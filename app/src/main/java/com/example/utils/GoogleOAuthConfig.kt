package com.example.utils

import android.content.Context

/**
 * Shared helper for storing and resolving an optional Google OAuth 2.0 Web Client ID
 * used for Google Account sign-in and Google Drive backup.
 */
object GoogleOAuthConfig {
    const val CLOUD_AUTH_PREFS = "medicare_cloud_auth_prefs"
    private const val OAUTH_CONFIG_PREFS = "medicare_google_oauth_config"
    const val KEY_OAUTH_WEB_CLIENT_ID = "google_oauth_web_client_id"
    const val KEY_VERIFIED_EMAIL = "verified_email"
    const val KEY_LOCAL_UID = "local_uid"
    const val KEY_EMAIL_VERIFIED = "email_verified"
    const val KEY_SIGNED_IN_AT = "signed_in_at_millis"

    private const val WEB_CLIENT_ID_SUFFIX = ".apps.googleusercontent.com"

    fun normalizeWebClientId(raw: String): String = raw.trim()

    fun isValidWebClientId(raw: String): Boolean {
        val candidate = normalizeWebClientId(raw)
        if (candidate.isEmpty() || candidate.any { it.isWhitespace() }) return false
        if (!candidate.endsWith(WEB_CLIENT_ID_SUFFIX, ignoreCase = true)) return false
        val prefix = candidate.dropLast(WEB_CLIENT_ID_SUFFIX.length)
        return prefix.length >= 12 && prefix.all { it.isLetterOrDigit() || it == '-' || it == '_' }
    }

    fun isValidEmail(email: String): Boolean {
        val trimmed = email.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return false
        val at = trimmed.indexOf('@')
        if (at <= 0 || at != trimmed.lastIndexOf('@')) return false
        val domain = trimmed.substring(at + 1)
        return domain.contains('.') && !domain.startsWith('.') && !domain.endsWith('.')
    }

    fun resolveWebClientId(context: Context): String {
        val saved = runCatching {
            context.getSharedPreferences(OAUTH_CONFIG_PREFS, Context.MODE_PRIVATE)
                .getString(KEY_OAUTH_WEB_CLIENT_ID, "")
                .orEmpty()
        }.getOrDefault("")
        val normalizedSaved = normalizeWebClientId(saved)
        if (isValidWebClientId(normalizedSaved)) return normalizedSaved

        val resId = context.resources.getIdentifier(
            "default_web_client_id",
            "string",
            context.packageName
        )
        if (resId != 0) {
            val fromRes = runCatching { context.getString(resId) }.getOrDefault("")
            val normalizedRes = normalizeWebClientId(fromRes)
            if (isValidWebClientId(normalizedRes)) return normalizedRes
        }
        return ""
    }

    fun saveWebClientId(context: Context, raw: String): Result<String> {
        val clean = normalizeWebClientId(raw)
        if (!isValidWebClientId(clean)) {
            return Result.failure(
                IllegalArgumentException(
                    "Enter a valid Google OAuth Web Client ID ending in .apps.googleusercontent.com"
                )
            )
        }
        context.getSharedPreferences(OAUTH_CONFIG_PREFS, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_OAUTH_WEB_CLIENT_ID, clean)
            .apply()
        return Result.success(clean)
    }

    fun cacheCloudUserEmail(context: Context, uid: String, email: String) {
        val cleanUid = uid.trim()
        val cleanEmail = email.trim()
        if (cleanUid.isBlank() || !isValidEmail(cleanEmail)) return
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
