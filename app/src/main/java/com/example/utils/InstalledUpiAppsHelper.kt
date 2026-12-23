package com.example.utils

import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.nio.charset.StandardCharsets

data class InstalledUpiApp(
    val packageName: String,
    val label: String,
    val icon: Drawable? = null
)

object InstalledUpiAppsHelper {

    private val SYSTEM_RESOLVER_PACKAGES = setOf(
        "android",
        "com.android.intentresolver",
        "com.google.android.intentresolver"
    )

    private val SAFE_UPI_INTENT_KEYS = setOf("pa", "am", "cu")

    private fun unwrapActivity(context: Context?): Activity? {
        var ctx = context
        while (ctx is ContextWrapper) {
            if (ctx is Activity) return ctx
            ctx = ctx.baseContext
        }
        return null
    }

    /**
     * Keeps only the minimal NPCI parameters (`pa`, `am`, `cu`) on `upi://pay` URIs
     * before launching installed UPI apps or rendering scannable QR codes.
     *
     * Stripping unsigned `tr`, `sign`, `mc`, `url` prevents "Request cancelled by <AppName>".
     * Stripping `pn` (which can mismatch the bank-verified account name) and `tn` (order-ref
     * note text) reduces false-positive "This transaction may be risky" blocks on Google Pay,
     * PhonePe, and Paytm while letting the UPI app display the verified bank account name directly.
     */
    fun sanitizeUpiUriForIntent(upiUri: String): String {
        val raw = upiUri.trim()
        if (raw.isBlank()) return raw
        val qIdx = raw.indexOf('?')
        if (qIdx < 0) return raw
        val scheme = raw.substring(0, qIdx)
        val query = raw.substring(qIdx + 1)
        val kept = query.split('&').filter { part ->
            val key = part.substringBefore('=').lowercase()
            part.isNotBlank() && key in SAFE_UPI_INTENT_KEYS
        }
        return if (kept.isEmpty()) raw else "$scheme?${kept.joinToString("&")}"
    }

    fun extractUpiParam(upiUri: String, key: String): String {
        val raw = upiUri.trim()
        val qIdx = raw.indexOf('?')
        if (qIdx < 0) return ""
        val target = key.lowercase()
        val match = raw.substring(qIdx + 1)
            .split('&')
            .firstOrNull { it.substringBefore('=').equals(target, ignoreCase = true) }
            ?: return ""
        val encoded = match.substringAfter('=', "")
        return runCatching {
            URLDecoder.decode(encoded.replace("+", "%20"), StandardCharsets.UTF_8.name())
        }.getOrDefault(encoded).trim()
    }

    /**
     * Queries Android PackageManager for ONLY the UPI apps currently installed on this device
     * that can handle `upi://pay?...` URIs. Never returns uninstalled or hardcoded apps.
     */
    fun queryInstalledUpiApps(context: Context, upiUri: String): List<InstalledUpiApp> {
        val sanitized = sanitizeUpiUriForIntent(upiUri)
        if (sanitized.isBlank()) return emptyList()
        val uri = runCatching { Uri.parse(sanitized) }.getOrNull() ?: return emptyList()
        val probe = Intent(Intent.ACTION_VIEW, uri)
        val pm = context.packageManager
        val resolves: List<ResolveInfo> = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(
                    probe,
                    PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong())
                )
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            }
        }.getOrDefault(emptyList())

        return normalizeResolveInfos(resolves, pm)
    }

    internal fun normalizeResolveInfos(
        resolves: List<ResolveInfo>,
        pm: PackageManager
    ): List<InstalledUpiApp> {
        val seen = linkedMapOf<String, InstalledUpiApp>()
        for (info in resolves) {
            val pkg = info.activityInfo?.packageName?.trim().orEmpty()
            if (pkg.isBlank() || pkg in SYSTEM_RESOLVER_PACKAGES) continue
            if (pkg !in seen) {
                val label = runCatching { info.loadLabel(pm).toString().trim() }
                    .getOrNull()
                    ?.ifBlank { pkg }
                    ?: pkg
                val icon = runCatching { info.loadIcon(pm) }.getOrNull()
                seen[pkg] = InstalledUpiApp(
                    packageName = pkg,
                    label = label,
                    icon = icon
                )
            }
        }
        return seen.values.sortedBy { it.label.lowercase() }
    }

    private fun applyContextFlags(intent: Intent, context: Context?): Intent {
        if (unwrapActivity(context) == null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return intent
    }

    fun buildDirectUpiLaunchIntent(upiUri: String, packageName: String, context: Context? = null): Intent {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        return applyContextFlags(
            Intent(Intent.ACTION_VIEW, Uri.parse(cleanUri)).apply {
                setPackage(packageName)
            },
            context
        )
    }

    fun buildUpiChooserIntent(
        upiUri: String,
        chooserTitle: String = "Pay using an installed UPI app",
        context: Context? = null
    ): Intent {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        val base = Intent(Intent.ACTION_VIEW, Uri.parse(cleanUri))
        val chooser = Intent.createChooser(base, chooserTitle)
        return applyContextFlags(chooser, context)
    }

    fun buildBestUpiLaunchIntent(
        context: Context,
        upiUri: String,
        chooserTitle: String = "Pay using an installed UPI app"
    ): Intent? {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        if (cleanUri.isBlank()) return null
        val installed = queryInstalledUpiApps(context, cleanUri)
        return if (installed.size == 1) {
            buildDirectUpiLaunchIntent(cleanUri, installed.first().packageName, context)
        } else {
            buildUpiChooserIntent(cleanUri, chooserTitle, context)
        }
    }

    fun launchInstalledUpiApp(
        context: Context,
        upiUri: String,
        app: InstalledUpiApp,
        onLaunchIntent: ((Intent) -> Unit)? = null
    ): Boolean {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        if (cleanUri.isBlank()) return false
        val activity = unwrapActivity(context)
        val intent = buildDirectUpiLaunchIntent(cleanUri, app.packageName, activity ?: context)
        return runCatching {
            if (onLaunchIntent != null) {
                onLaunchIntent(intent)
            } else {
                (activity ?: context).startActivity(intent)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Opens an installed UPI app normally via its launcher intent (NO `upi://pay` URI attached)
     * so users can pay manually or scan the saved QR from Gallery without triggering app-to-app
     * intent risk warnings.
     */
    fun openInstalledUpiAppNormally(context: Context, packageName: String): Boolean {
        val launchIntent = runCatching {
            context.packageManager.getLaunchIntentForPackage(packageName)
        }.getOrNull() ?: return false
        val activity = unwrapActivity(context)
        applyContextFlags(launchIntent, activity ?: context)
        return runCatching {
            (activity ?: context).startActivity(launchIntent)
            true
        }.getOrDefault(false)
    }

    /**
     * Redirects directly to installed UPI apps only:
     * - 1 installed app -> launches it directly via package intent.
     * - 2+ installed apps -> opens Android's system chooser populated strictly with installed UPI apps.
     * - 0 reported by queryIntentActivities -> still attempts a direct UPI chooser on OEM ROMs with
     *   strict package-visibility filtering, returning false only if no UPI handler can start.
     */
    fun launchBestUpiPaymentRedirect(
        context: Context,
        upiUri: String,
        chooserTitle: String = "Pay using an installed UPI app",
        onLaunchIntent: ((Intent) -> Unit)? = null
    ): Boolean {
        val intent = buildBestUpiLaunchIntent(context, upiUri, chooserTitle) ?: return false
        val activity = unwrapActivity(context)
        return runCatching {
            if (onLaunchIntent != null) {
                onLaunchIntent(intent)
            } else {
                (activity ?: context).startActivity(intent)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Wraps a raw QR bitmap in a padded white card with amount & UPI ID captions so it scans
     * reliably when uploaded from Gallery inside Google Pay, PhonePe, or Paytm.
     */
    fun buildPrintableQrCard(qrBitmap: Bitmap, upiId: String, amountLabel: String): Bitmap {
        val cardW = 720
        val cardH = 880
        val card = Bitmap.createBitmap(cardW, cardH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(card)
        canvas.drawColor(Color.WHITE)

        val qrSize = 580
        val qrLeft = (cardW - qrSize) / 2
        val qrTop = 72
        canvas.drawBitmap(
            qrBitmap,
            null,
            Rect(qrLeft, qrTop, qrLeft + qrSize, qrTop + qrSize),
            Paint(Paint.FILTER_BITMAP_FLAG)
        )

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            textAlign = Paint.Align.CENTER
            textSize = 40f
            isFakeBoldText = true
        }
        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.DKGRAY
            textAlign = Paint.Align.CENTER
            textSize = 30f
        }
        val hintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.GRAY
            textAlign = Paint.Align.CENTER
            textSize = 24f
        }
        canvas.drawText(
            if (amountLabel.isNotBlank()) "Pay $amountLabel" else "Scan & Pay via UPI",
            cardW / 2f,
            715f,
            titlePaint
        )
        if (upiId.isNotBlank()) {
            canvas.drawText(upiId, cardW / 2f, 765f, subtitlePaint)
        }
        canvas.drawText("MediCare Pro • Upload from Gallery to pay", cardW / 2f, 822f, hintPaint)
        return card
    }

    /**
     * Saves a scannable UPI QR card PNG into Pictures/MediCarePro via MediaStore (zero storage
     * permission required on Android 10+). Returns true on success.
     */
    fun saveQrBitmapToGallery(
        context: Context,
        upiUri: String,
        amountLabel: String,
        fileSuffix: String = "payment"
    ): Boolean {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        if (cleanUri.isBlank()) return false
        val rawQr = UpiQrGenerator.generateQrBitmap(cleanUri, 640) ?: return false
        val upiId = extractUpiParam(cleanUri, "pa")
        val card = buildPrintableQrCard(rawQr, upiId, amountLabel)
        val safeSuffix = fileSuffix.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "payment" }
        val fileName = "MediCarePro_QR_${safeSuffix}_${System.currentTimeMillis()}.png"

        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(
                        MediaStore.Images.Media.RELATIVE_PATH,
                        "${Environment.DIRECTORY_PICTURES}/MediCarePro"
                    )
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@runCatching false
            val stream = resolver.openOutputStream(uri) ?: run {
                runCatching { resolver.delete(uri, null, null) }
                return@runCatching false
            }
            stream.use { out ->
                card.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            }
            true
        }.getOrDefault(false)
    }

    /**
     * Shares a scannable UPI QR card PNG through Android's share sheet using FileProvider.
     */
    fun shareQrBitmap(
        context: Context,
        upiUri: String,
        amountLabel: String,
        fileSuffix: String = "payment"
    ): Boolean {
        val cleanUri = sanitizeUpiUriForIntent(upiUri)
        if (cleanUri.isBlank()) return false
        val rawQr = UpiQrGenerator.generateQrBitmap(cleanUri, 640) ?: return false
        val upiId = extractUpiParam(cleanUri, "pa")
        val card = buildPrintableQrCard(rawQr, upiId, amountLabel)
        val safeSuffix = fileSuffix.replace(Regex("[^A-Za-z0-9_-]"), "").ifBlank { "payment" }
        return runCatching {
            val dir = File(context.cacheDir, "upi_qr").apply { mkdirs() }
            val file = File(dir, "MediCarePro_QR_${safeSuffix}.png")
            FileOutputStream(file).use { out ->
                card.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/png"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(
                    Intent.EXTRA_TEXT,
                    "Pay $amountLabel to $upiId (MediCare Pro)"
                )
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(sendIntent, "Share or scan UPI QR")
            applyContextFlags(chooser, context)
            (unwrapActivity(context) ?: context).startActivity(chooser)
            true
        }.getOrDefault(false)
    }
}
