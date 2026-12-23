package com.example.utils

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.example.BuildConfig
import java.security.MessageDigest
import java.util.Locale

/**
 * Runtime protection against APK cloning, Dual App / Parallel Space sandboxes,
 * repackaged package names, and re-signed APK copies.
 */
object AppIntegrityGuard {
    data class IntegrityResult(
        val allowed: Boolean,
        val reason: String = ""
    )

    private const val PREF_NAME = "medicare_unlock_guard"
    private const val KEY_EXPECTED_CERT_HASH = "expected_apk_cert_sha256"

    private val CLONE_PATH_MARKERS = listOf(
        "parallel",
        "dualspace",
        "dual_space",
        "dualapp",
        "superclone",
        "multiapp",
        "virtualapp",
        "virtualxposed",
        "excelliance",
        "lbe.parallel",
        "com.lbe.",
        "com.ludashi.",
        "com.excelliance.",
        "com.polestar.",
        "com.bly.dkplat",
        "net.typeblog.shelter",
        "com.oasisfeng.island",
        "vxp"
    )

    fun checkIntegrity(context: Context): IntegrityResult {
        val pkgName = context.packageName
        val expectedPkg = BuildConfig.APPLICATION_ID
        if (pkgName.isNotBlank() && expectedPkg.isNotBlank() && pkgName != expectedPkg) {
            return IntegrityResult(
                allowed = false,
                reason = "This copy of MediCare Pro has a modified package identity ($pkgName) and cannot be used."
            )
        }

        val dataPath = runCatching { context.filesDir.absolutePath }.getOrDefault("")
        val pathCheck = checkDataDirectoryPath(dataPath)
        if (!pathCheck.allowed) return pathCheck

        val certHash = computeSigningCertificateSha256(context)
        if (certHash.isNotBlank()) {
            val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            val savedHash = prefs.getString(KEY_EXPECTED_CERT_HASH, "").orEmpty()
            if (savedHash.isBlank()) {
                prefs.edit().putString(KEY_EXPECTED_CERT_HASH, certHash).apply()
            } else if (!savedHash.equals(certHash, ignoreCase = true)) {
                return IntegrityResult(
                    allowed = false,
                    reason = "APK signature mismatch detected. MediCare Pro cannot run as a modified or cloned APK."
                )
            }
        }
        return IntegrityResult(allowed = true)
    }

    internal fun checkDataDirectoryPath(rawPath: String): IntegrityResult {
        if (rawPath.isBlank()) return IntegrityResult(allowed = true)
        val lower = rawPath.lowercase(Locale.US)

        // Allow local JVM / Robolectric temporary directories during tests
        if (lower.contains("robolectric") || lower.startsWith("/tmp/")) {
            return IntegrityResult(allowed = true)
        }

        // Detect vendor Dual App / Second Space / Clone profiles (e.g. /data/user/999/<pkg>)
        val userMatch = Regex("""/data/user/(\d+)/""").find(lower)
        if (userMatch != null) {
            val userId = userMatch.groupValues[1].toIntOrNull() ?: 0
            if (userId >= 900) {
                return IntegrityResult(
                    allowed = false,
                    reason = "Cloned / Dual App profile detected. MediCare Pro cannot be cloned or duplicated."
                )
            }
        }

        // Detect known virtual/cloner container paths
        if (CLONE_PATH_MARKERS.any { lower.contains(it) }) {
            return IntegrityResult(
                allowed = false,
                reason = "App cloner sandbox detected. Please install and run the official MediCare Pro app directly."
            )
        }

        // Detect multiple package copies inside nested /data/data/<other>/<pkg>
        val pkgSegments = Regex("""/com\.[a-z0-9._]+""").findAll(lower).count()
        if (pkgSegments >= 2 && !lower.contains("robolectric")) {
            return IntegrityResult(
                allowed = false,
                reason = "Virtual cloned environment detected. Sharing or cloning MediCare Pro is not allowed."
            )
        }

        return IntegrityResult(allowed = true)
    }

    @Suppress("DEPRECATION")
    private fun computeSigningCertificateSha256(context: Context): String {
        return runCatching {
            val pm = context.packageManager
            val certBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pkgInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNING_CERTIFICATES
                )
                val info = pkgInfo.signingInfo ?: return ""
                val sigs = if (info.hasMultipleSigners()) info.apkContentsSigners else info.signingCertificateHistory
                sigs?.firstOrNull()?.toByteArray()
            } else {
                val pkgInfo = pm.getPackageInfo(
                    context.packageName,
                    PackageManager.GET_SIGNATURES
                )
                pkgInfo.signatures?.firstOrNull()?.toByteArray()
            } ?: return ""
            MessageDigest.getInstance("SHA-256")
                .digest(certBytes)
                .joinToString("") { "%02x".format(it) }
        }.getOrDefault("")
    }
}
