package com.example.data.local

import android.content.Context
import java.security.MessageDigest

import com.example.domain.SubscriptionEngine

/**
 * Local hashed authorization manager for privileged actions:
 * - Admin password verification for modifying saved records & switching roles
 * - Pricing / discount authorization
 * - Price modification
 * - Invoice cancellation
 * - Sales return approval
 */
class BillingAuthManager(context: Context) {
    private val prefs = context.getSharedPreferences("medicare_auth_prefs", Context.MODE_PRIVATE)
    private val credPrefs = context.getSharedPreferences("medicare_credentials_prefs", Context.MODE_PRIVATE)

    fun isPinConfigured(): Boolean = prefs.contains(KEY_PIN_HASH)

    fun hasCustomAdminPassword(): Boolean = prefs.contains(KEY_ADMIN_PASSWORD_HASH)

    fun updateAdminPassword(newPassword: String) {
        prefs.edit().putString(KEY_ADMIN_PASSWORD_HASH, hashPin(newPassword.trim())).apply()
    }

    fun verifyAdminPassword(enteredPassword: String): Boolean {
        val trimmed = enteredPassword.trim()
        if (trimmed.isBlank()) return false
        val customHash = prefs.getString(KEY_ADMIN_PASSWORD_HASH, null)
        if (customHash != null && hashPin(trimmed) == customHash) return true

        // Verify against issued / stored buyer customer login password if present
        val salt = credPrefs.getString("password_salt", "").orEmpty()
        val hash = credPrefs.getString("password_hash", "").orEmpty()
        if (salt.isNotBlank() && hash.isNotBlank()) {
            val computed = SubscriptionEngine.hashLoginPassword(salt, trimmed)
            if (SubscriptionEngine.constantTimeHashEquals(hash, computed)) return true
        }

        // Fallbacks: default admin password or PIN hash
        val savedPinHash = prefs.getString(KEY_PIN_HASH, null) ?: hashPin(DEFAULT_PIN)
        if (hashPin(trimmed) == savedPinHash) return true
        if (trimmed.equals("Admin@123", ignoreCase = false)) return true
        return false
    }

    fun verifyPin(enteredPin: String): Boolean {
        if (verifyAdminPassword(enteredPin)) return true
        val savedHash = prefs.getString(KEY_PIN_HASH, null) ?: hashPin(DEFAULT_PIN)
        return hashPin(enteredPin.trim()) == savedHash
    }

    fun updatePin(newPin: String) {
        prefs.edit().putString(KEY_PIN_HASH, hashPin(newPin.trim())).apply()
    }

    fun getCurrentRole(): String = prefs.getString(KEY_ACTIVE_ROLE, "OWNER") ?: "OWNER"

    fun setCurrentRole(role: String) {
        prefs.edit().putString(KEY_ACTIVE_ROLE, role).apply()
    }

    fun getDefaultTemplate(): String =
        prefs.getString(KEY_DEFAULT_TEMPLATE, "TAX_INVOICE_A4") ?: "TAX_INVOICE_A4"

    fun setDefaultTemplate(template: String) {
        prefs.edit().putString(KEY_DEFAULT_TEMPLATE, template).apply()
    }

    fun getSavedPrinterAddress(): String = prefs.getString(KEY_PRINTER_ADDRESS, "") ?: ""
    fun getSavedPrinterName(): String = prefs.getString(KEY_PRINTER_NAME, "") ?: ""
    fun getPrinterPaperWidth(): Int = prefs.getInt(KEY_PRINTER_WIDTH, 58)

    fun savePrinter(name: String, address: String, widthMm: Int) {
        prefs.edit()
            .putString(KEY_PRINTER_NAME, name)
            .putString(KEY_PRINTER_ADDRESS, address)
            .putInt(KEY_PRINTER_WIDTH, widthMm)
            .apply()
    }

    fun areAlertsEnabled(): Boolean = prefs.getBoolean(KEY_ALERTS_ENABLED, true)
    fun setAlertsEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_ALERTS_ENABLED, enabled).apply() }

    fun isExpiryAlertEnabled(): Boolean = prefs.getBoolean(KEY_EXPIRY_ALERTS, true)
    fun setExpiryAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_EXPIRY_ALERTS, enabled).apply() }

    fun isLowStockAlertEnabled(): Boolean = prefs.getBoolean(KEY_LOW_STOCK_ALERTS, true)
    fun setLowStockAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_LOW_STOCK_ALERTS, enabled).apply() }

    fun isPaymentAlertEnabled(): Boolean = prefs.getBoolean(KEY_PAYMENT_ALERTS, true)
    fun setPaymentAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_PAYMENT_ALERTS, enabled).apply() }

    fun isCustomerOverdueAlertEnabled(): Boolean = prefs.getBoolean(KEY_CUSTOMER_ALERTS, true)
    fun setCustomerOverdueAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_CUSTOMER_ALERTS, enabled).apply() }

    fun isRxAlertEnabled(): Boolean = prefs.getBoolean(KEY_RX_ALERTS, true)
    fun setRxAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_RX_ALERTS, enabled).apply() }

    fun isExpenseAlertEnabled(): Boolean = prefs.getBoolean(KEY_EXPENSE_ALERTS, true)
    fun setExpenseAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_EXPENSE_ALERTS, enabled).apply() }

    fun isStaffAlertEnabled(): Boolean = prefs.getBoolean(KEY_STAFF_ALERTS, true)
    fun setStaffAlertEnabled(enabled: Boolean) { prefs.edit().putBoolean(KEY_STAFF_ALERTS, enabled).apply() }

    fun getLastAdminVerifiedByEmail(): String = prefs.getString(KEY_LAST_ADMIN_EMAIL, "") ?: ""
    fun setLastAdminVerifiedByEmail(email: String) {
        prefs.edit().putString(KEY_LAST_ADMIN_EMAIL, email.trim()).apply()
    }

    private fun hashPin(pin: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val salted = "medicare_pro_v2:$pin"
        return digest.digest(salted.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEFAULT_PIN = "1234"
        const val DEFAULT_OWNER_ADMIN_EMAIL = "subhashalase7@gmail.com"
        private const val KEY_PIN_HASH = "admin_pin_hash"
        private const val KEY_ADMIN_PASSWORD_HASH = "admin_password_hash"
        private const val KEY_ACTIVE_ROLE = "active_role"
        private const val KEY_LAST_ADMIN_EMAIL = "last_role_admin_email"
        private const val KEY_DEFAULT_TEMPLATE = "default_invoice_template"
        private const val KEY_PRINTER_NAME = "printer_name"
        private const val KEY_PRINTER_ADDRESS = "printer_address"
        private const val KEY_PRINTER_WIDTH = "printer_paper_width"
        private const val KEY_ALERTS_ENABLED = "alerts_enabled"
        private const val KEY_EXPIRY_ALERTS = "expiry_alerts_enabled"
        private const val KEY_LOW_STOCK_ALERTS = "low_stock_alerts_enabled"
        private const val KEY_PAYMENT_ALERTS = "payment_alerts_enabled"
        private const val KEY_CUSTOMER_ALERTS = "customer_overdue_alerts_enabled"
        private const val KEY_RX_ALERTS = "rx_alerts_enabled"
        private const val KEY_EXPENSE_ALERTS = "expense_alerts_enabled"
        private const val KEY_STAFF_ALERTS = "staff_alerts_enabled"

        val VALID_ROLES = setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST", "CASHIER", "ACCOUNTANT")

        fun isValidRole(role: String): Boolean = role.uppercase() in VALID_ROLES

        fun isValidPin(pin: String): Boolean = pin.length in 4..6 && pin.all { it.isDigit() }

        /**
         * Returns true ONLY when the email is verified AND matches either the app's
         * owner admin email or this pharmacy device's registered owner email.
         */
        fun isAuthorizedEmailAdmin(
            signedInEmail: String?,
            isEmailVerified: Boolean,
            registeredOwnerEmail: String?,
            ownerAdminEmail: String = DEFAULT_OWNER_ADMIN_EMAIL
        ): Boolean {
            if (!isEmailVerified || signedInEmail.isNullOrBlank()) return false
            val candidate = signedInEmail.trim()
            if (candidate.equals(ownerAdminEmail.trim(), ignoreCase = true)) return true
            val regOwner = registeredOwnerEmail?.trim().orEmpty()
            return regOwner.isNotBlank() && candidate.equals(regOwner, ignoreCase = true)
        }

        /**
         * Parses a Google ID token JWT payload returned by Android Credential Manager to
         * verify `iss`, `aud` (when supplied), `exp`, and `email_verified == true` without
         * verifying the user's Google account email locally.
         */
        fun extractVerifiedEmailFromGoogleIdToken(
            idToken: String,
            expectedAudience: String = "",
            nowEpochSeconds: Long = System.currentTimeMillis() / 1000L
        ): Pair<String, Boolean>? {
            val parts = idToken.split('.')
            if (parts.size < 2) return null
            return runCatching {
                val payloadBytes = android.util.Base64.decode(
                    parts[1],
                    android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP
                )
                val json = org.json.JSONObject(String(payloadBytes, Charsets.UTF_8))
                val iss = json.optString("iss", "")
                if (iss != "accounts.google.com" && iss != "https://accounts.google.com") return null
                val aud = json.optString("aud", "")
                if (expectedAudience.isNotBlank() && aud != expectedAudience) return null
                val exp = json.optLong("exp", 0L)
                if (exp > 0L && exp < nowEpochSeconds) return null
                val email = json.optString("email", "").trim()
                if (email.isBlank()) return null
                val emailVerified = json.optBoolean("email_verified", false)
                email to emailVerified
            }.getOrNull()
        }
    }
}
