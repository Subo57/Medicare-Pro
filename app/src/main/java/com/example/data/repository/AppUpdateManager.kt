package com.example.data.repository

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.provider.Settings
import androidx.core.content.FileProvider
import com.example.utils.NotificationCenterPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.Collections
import java.util.Locale
import java.util.regex.Pattern

data class AppUpdateInfo(
    val updateId: String = "",
    val versionLabel: String = "",
    val fileName: String = "",
    val storagePath: String = "",
    val downloadUrl: String = "",
    val fileSizeBytes: Long = 0L,
    val releaseNotes: String = "",
    val uploadedAtMillis: Long = 0L,
    val storageMode: String = STORAGE_MODE_HTTPS_URL,
    val chunkCount: Int = 0,
    val chunkSizeBytes: Int = DEFAULT_CHUNK_SIZE_BYTES,
    val sha256: String = "",
    val status: String = STATUS_READY
) {
    fun formattedSize(): String {
        if (fileSizeBytes <= 0L) return "APK"
        val mb = fileSizeBytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
        else "${(fileSizeBytes / 1024L).coerceAtLeast(1L)} KB"
    }

    fun isAvailable(): Boolean =
        updateId.isNotBlank() &&
            fileName.isNotBlank() &&
            status != STATUS_UPLOADING &&
            (chunkCount > 0 || downloadUrl.startsWith("http://") || downloadUrl.startsWith("https://"))

    companion object {
        const val STORAGE_MODE_FIRESTORE_CHUNKS = "FIRESTORE_CHUNKS"
        const val STORAGE_MODE_HTTPS_URL = "HTTPS_URL"
        const val STATUS_UPLOADING = "UPLOADING"
        const val STATUS_READY = "READY"
        const val DEFAULT_CHUNK_SIZE_BYTES = 128 * 1024
    }
}

sealed interface AppUpdateDownloadState {
    val info: AppUpdateInfo

    data class Available(override val info: AppUpdateInfo) : AppUpdateDownloadState
    data class Downloading(override val info: AppUpdateInfo, val percent: Int) : AppUpdateDownloadState
    data class Failed(override val info: AppUpdateInfo, val errorMessage: String) : AppUpdateDownloadState
    data class ReadyToInstall(
        override val info: AppUpdateInfo,
        val apkFilePath: String,
        val displayLocation: String
    ) : AppUpdateDownloadState
}

/**
 * Manages app APK updates using free HTTPS CDN hosting (Catbox) or direct HTTPS links
 * (Google Drive, Dropbox, GitHub Release), with local release history caching and APK verification.
 */
class AppUpdateManager(
    private val context: Context
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val activeConnections: MutableSet<HttpURLConnection> =
        Collections.synchronizedSet(HashSet())

    fun getLastCompletedUpdateId(): String =
        prefs.getString(KEY_COMPLETED_UPDATE_ID, "").orEmpty()

    fun getCompletedApkPath(): String =
        prefs.getString(KEY_COMPLETED_APK_PATH, "").orEmpty()

    fun getCompletedDownloadedAtMillis(): Long =
        prefs.getLong(KEY_COMPLETED_DOWNLOADED_AT, 0L)

    fun markUpdateDownloadCompleted(
        updateId: String,
        apkFilePath: String,
        downloadedAtMillis: Long = System.currentTimeMillis()
    ) {
        if (updateId.isBlank()) return
        prefs.edit()
            .putString(KEY_COMPLETED_UPDATE_ID, updateId)
            .putString(KEY_COMPLETED_APK_PATH, apkFilePath)
            .putLong(KEY_COMPLETED_DOWNLOADED_AT, downloadedAtMillis)
            .apply()
    }

    fun clearCompletedUpdateRecord() {
        prefs.edit()
            .remove(KEY_COMPLETED_UPDATE_ID)
            .remove(KEY_COMPLETED_APK_PATH)
            .remove(KEY_COMPLETED_DOWNLOADED_AT)
            .apply()
    }

    fun markUpdateDownloadStarted(updateId: String) {
        if (updateId.isBlank()) return
        prefs.edit().putString(KEY_COMPLETED_UPDATE_ID, updateId).apply()
    }

    fun shouldShowUpdateButton(info: AppUpdateInfo?): Boolean {
        if (info == null || !info.isAvailable()) return false
        return info.updateId != getLastCompletedUpdateId()
    }

    private fun getCurrentAppLastUpdateTime(): Long {
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.lastUpdateTime
        }.getOrDefault(0L)
    }

    fun getInitialBuyerState(info: AppUpdateInfo?): AppUpdateDownloadState? {
        if (info == null || !info.isAvailable()) return null
        val completedId = getLastCompletedUpdateId()
        if (completedId == info.updateId) {
            val downloadedAt = getCompletedDownloadedAtMillis()
            val lastInstalledAt = getCurrentAppLastUpdateTime()
            if (downloadedAt > 0L && lastInstalledAt > downloadedAt) {
                return null
            }
            val path = getCompletedApkPath()
            if (path.isNotBlank()) {
                val file = File(path)
                if (file.exists() && file.length() > 0L) {
                    return AppUpdateDownloadState.ReadyToInstall(
                        info = info,
                        apkFilePath = path,
                        displayLocation = "Downloads/${info.fileName}"
                    )
                }
            }
            return AppUpdateDownloadState.Available(info)
        }
        return AppUpdateDownloadState.Available(info)
    }

    fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { context.packageManager.canRequestPackageInstalls() }.getOrDefault(false)
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(): Intent {
        return Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    fun buildInstallIntent(apkFilePath: String): Intent {
        val file = File(apkFilePath)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun queryFileMeta(uri: Uri): Pair<String, Long> {
        var name = "MediCarePro-update.apk"
        var size = 0L
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0 && !c.isNull(nameIdx)) name = c.getString(nameIdx)
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun saveLocalHistory(list: List<AppUpdateInfo>) {
        runCatching {
            val arr = JSONArray()
            list.sortedByDescending { it.uploadedAtMillis }.take(30).forEach { info ->
                arr.put(
                    JSONObject().apply {
                        put("updateId", info.updateId)
                        put("versionLabel", info.versionLabel)
                        put("fileName", info.fileName)
                        put("storagePath", info.storagePath)
                        put("downloadUrl", info.downloadUrl)
                        put("fileSizeBytes", info.fileSizeBytes)
                        put("releaseNotes", info.releaseNotes)
                        put("uploadedAtMillis", info.uploadedAtMillis)
                        put("storageMode", info.storageMode)
                        put("chunkCount", info.chunkCount)
                        put("sha256", info.sha256)
                    }
                )
            }
            prefs.edit().putString(KEY_LOCAL_HISTORY_JSON, arr.toString()).apply()
        }
    }

    private fun loadLocalHistory(): List<AppUpdateInfo> {
        val raw = prefs.getString(KEY_LOCAL_HISTORY_JSON, "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<AppUpdateInfo>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val info = AppUpdateInfo(
                    updateId = obj.optString("updateId"),
                    versionLabel = obj.optString("versionLabel"),
                    fileName = obj.optString("fileName"),
                    storagePath = obj.optString("storagePath"),
                    downloadUrl = obj.optString("downloadUrl"),
                    fileSizeBytes = obj.optLong("fileSizeBytes", 0L),
                    releaseNotes = obj.optString("releaseNotes"),
                    uploadedAtMillis = obj.optLong("uploadedAtMillis", 0L),
                    storageMode = obj.optString("storageMode", AppUpdateInfo.STORAGE_MODE_HTTPS_URL),
                    chunkCount = obj.optInt("chunkCount", 0),
                    sha256 = obj.optString("sha256")
                )
                if (info.isAvailable()) out.add(info)
            }
            out
        }.getOrDefault(emptyList())
    }

    private fun addToLocalHistory(info: AppUpdateInfo) {
        val merged = (listOf(info) + loadLocalHistory().filter { it.updateId != info.updateId })
            .sortedByDescending { it.uploadedAtMillis }
        saveLocalHistory(merged)
    }

    private fun removeFromLocalHistory(updateId: String) {
        saveLocalHistory(loadLocalHistory().filter { it.updateId != updateId })
    }

    fun observeLatestUpdate(onUpdateChanged: (AppUpdateInfo?) -> Unit): AutoCloseable? {
        onUpdateChanged(loadLocalHistory().firstOrNull())
        return null
    }

    suspend fun fetchLatestUpdate(): AppUpdateInfo? = withContext(Dispatchers.IO) {
        loadLocalHistory().firstOrNull()
    }

    suspend fun fetchAllUploadedReleases(): List<AppUpdateInfo> = withContext(Dispatchers.IO) {
        loadLocalHistory()
    }

    fun abortActiveUploads() {
        val copy = synchronized(activeConnections) { activeConnections.toList() }
        copy.forEach { conn -> runCatching { conn.disconnect() } }
        activeConnections.clear()
    }



    private fun sanitizeFileName(name: String): String {
        val clean = name.trim().replace(Regex("[^a-zA-Z0-9._-]+"), "_")
        return clean.ifBlank { "MediCarePro-update.apk" }.let {
            if (it.lowercase(Locale.US).endsWith(".apk")) it else "$it.apk"
        }
    }

    /**
     * Streams the `.apk` file directly to Catbox permanent HTTPS CDN, reporting progress 0% → 92%.
     */
    private fun uploadFileToCatbox(
        apkFile: File,
        uploadFileName: String,
        onProgress: (percent: Int, statusText: String) -> Unit
    ): String {
        val boundary = "----MediCareBoundary${System.currentTimeMillis()}"
        val lineEnd = "\r\n"
        val twoHyphens = "--"

        val headerBuilder = StringBuilder()
        headerBuilder.append(twoHyphens).append(boundary).append(lineEnd)
        headerBuilder.append("Content-Disposition: form-data; name=\"reqtype\"").append(lineEnd)
        headerBuilder.append(lineEnd)
        headerBuilder.append("fileupload").append(lineEnd)
        headerBuilder.append(twoHyphens).append(boundary).append(lineEnd)
        headerBuilder.append("Content-Disposition: form-data; name=\"fileToUpload\"; filename=\"")
            .append(uploadFileName.replace("\"", ""))
            .append("\"").append(lineEnd)
        headerBuilder.append("Content-Type: application/vnd.android.package-archive").append(lineEnd)
        headerBuilder.append(lineEnd)
        val headerBytes = headerBuilder.toString().toByteArray(Charsets.UTF_8)
        val footerBytes = (lineEnd + twoHyphens + boundary + twoHyphens + lineEnd).toByteArray(Charsets.UTF_8)

        val fileSize = apkFile.length()
        val totalBodyBytes = headerBytes.size.toLong() + fileSize + footerBytes.size.toLong()
        val totalMb = fileSize.toDouble() / (1024.0 * 1024.0)

        val conn = (URL(CATBOX_UPLOAD_ENDPOINT).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 180_000
            doInput = true
            doOutput = true
            useCaches = false
            setRequestProperty("User-Agent", "MediCarePro-Android/1.0")
            setRequestProperty("Content-Type", "multipart/form-data; boundary=$boundary")
            setRequestProperty("Accept", "text/plain")
            setFixedLengthStreamingMode(totalBodyBytes)
        }
        activeConnections.add(conn)
        try {
            conn.outputStream.use { rawOut ->
                rawOut.write(headerBytes)
                var sentBytes = 0L
                var lastPct = 2
                val buf = ByteArray(32 * 1024)
                FileInputStream(apkFile).use { input ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        rawOut.write(buf, 0, read)
                        sentBytes += read
                        val pct = ((sentBytes * 90L) / fileSize.coerceAtLeast(1L)).toInt().coerceIn(3, 92)
                        if (pct >= lastPct + 1 || sentBytes == fileSize) {
                            lastPct = pct
                            val sentMb = sentBytes.toDouble() / (1024.0 * 1024.0)
                            onProgress(
                                pct,
                                String.format(Locale.US, "Uploading APK... %d%% (%.1f / %.1f MB)", pct, sentMb, totalMb)
                            )
                        }
                    }
                }
                rawOut.write(footerBytes)
                rawOut.flush()
            }

            onProgress(94, "Finalizing download link...")
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }?.trim().orEmpty()
            if (code !in 200..299 || !body.startsWith("https://")) {
                val hint = body.take(160).ifBlank { "HTTP $code" }
                throw IllegalStateException(
                    "Free APK host upload failed ($hint). You can upload to Google Drive and paste the link below."
                )
            }
            return body
        } finally {
            activeConnections.remove(conn)
            runCatching { conn.disconnect() }
        }
    }

    /**
     * Uploads the `.apk` directly to Catbox permanent HTTPS hosting (zero Firestore chunk quota!)
     * and saves ONLY 1 tiny metadata doc (~350 bytes) to Firestore. Keeps all previous versions intact.
     */
    suspend fun uploadApkUpdate(
        apkUri: Uri,
        versionLabel: String,
        releaseNotes: String,
        onProgress: (percent: Int, statusText: String) -> Unit
    ): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        val (rawName, reportedSize) = queryFileMeta(apkUri)
        val displayName = rawName.trim().ifBlank { "MediCarePro-update.apk" }
        if (!displayName.lowercase(Locale.US).endsWith(".apk")) {
            return@withContext Result.failure(IllegalArgumentException("Please select a valid .apk file."))
        }
        if (reportedSize > MAX_APK_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException("APK is too large (${reportedSize / (1024 * 1024)} MB). Max supported size is 100 MB.")
            )
        }

        val uploadedAt = System.currentTimeMillis()
        val releaseId = "upd_$uploadedAt"
        val safeName = sanitizeFileName(displayName)
        val tempFile = File(context.cacheDir, "upload_${releaseId}.apk")

        try {
            onProgress(1, "Preparing APK file...")
            val digest = MessageDigest.getInstance("SHA-256")
            var totalBytes = 0L
            val copyBuf = ByteArray(32 * 1024)
            val input = context.contentResolver.openInputStream(apkUri)
                ?: throw IllegalStateException("Could not read the selected APK file.")
            input.use { src ->
                FileOutputStream(tempFile).use { dst ->
                    while (true) {
                        val read = src.read(copyBuf)
                        if (read <= 0) break
                        dst.write(copyBuf, 0, read)
                        digest.update(copyBuf, 0, read)
                        totalBytes += read
                        if (totalBytes > MAX_APK_BYTES) {
                            throw IllegalArgumentException("APK exceeds maximum supported size (100 MB).")
                        }
                    }
                    dst.flush()
                }
            }
            if (totalBytes <= 0L) {
                throw IllegalStateException("Selected APK file is empty.")
            }
            val sha256Hex = digest.digest().joinToString("") { "%02x".format(it) }

            onProgress(2, "Uploading to free HTTPS CDN...")
            val hostedUrl = uploadFileToCatbox(tempFile, safeName, onProgress)

            val resolvedVersion = versionLabel.trim()
                .ifBlank { displayName.removeSuffix(".apk").removeSuffix(".APK") }

            val info = AppUpdateInfo(
                updateId = releaseId,
                versionLabel = resolvedVersion,
                fileName = displayName,
                storagePath = "external_https",
                downloadUrl = hostedUrl,
                fileSizeBytes = totalBytes,
                releaseNotes = releaseNotes.trim(),
                uploadedAtMillis = uploadedAt,
                storageMode = AppUpdateInfo.STORAGE_MODE_HTTPS_URL,
                chunkCount = 0,
                chunkSizeBytes = 0,
                sha256 = sha256Hex,
                status = AppUpdateInfo.STATUS_READY
            )

            addToLocalHistory(info)

            onProgress(100, "Published! Direct HTTPS link saved.")
            Result.success(info)
        } catch (ce: CancellationException) {
            abortActiveUploads()
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            runCatching { tempFile.delete() }
        }
    }

    /**
     * Publishes an APK update from any direct HTTPS URL (Google Drive share link, Dropbox share link,
     * GitHub Release `.apk`, or Catbox URL) using ZERO file upload & only 1–2 tiny Firestore docs.
     */
    suspend fun publishApkFromDirectUrl(
        rawUrl: String,
        versionLabel: String,
        releaseNotes: String,
        fileNameHint: String = ""
    ): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val normalized = normalizeDownloadUrl(rawUrl)
            if (!normalized.startsWith("https://") && !normalized.startsWith("http://")) {
                throw IllegalArgumentException("Please enter a valid https:// download link (Google Drive, GitHub, Dropbox, etc.).")
            }

            val uploadedAt = System.currentTimeMillis()
            val releaseId = "lnk_$uploadedAt"
            val resolvedVersion = versionLabel.trim().ifBlank { "Update ${releaseId.takeLast(6)}" }
            val safeFileName = sanitizeFileName(
                fileNameHint.trim().ifBlank {
                    val lastSeg = runCatching { Uri.parse(normalized).lastPathSegment.orEmpty() }.getOrDefault("")
                    if (lastSeg.lowercase(Locale.US).endsWith(".apk")) lastSeg
                    else "${resolvedVersion.replace(Regex("[^a-zA-Z0-9._-]+"), "_")}.apk"
                }
            )

            val info = AppUpdateInfo(
                updateId = releaseId,
                versionLabel = resolvedVersion,
                fileName = safeFileName,
                storagePath = "direct_link",
                downloadUrl = normalized,
                // Firestore rule requires fileSizeBytes > 0
                fileSizeBytes = 1L,
                releaseNotes = releaseNotes.trim(),
                uploadedAtMillis = uploadedAt,
                storageMode = AppUpdateInfo.STORAGE_MODE_HTTPS_URL,
                chunkCount = 0,
                chunkSizeBytes = 0,
                sha256 = "",
                status = AppUpdateInfo.STATUS_READY
            )

            addToLocalHistory(info)
            info
        }
    }

    suspend fun publishExistingRelease(info: AppUpdateInfo): Result<AppUpdateInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val ready = info.copy(status = AppUpdateInfo.STATUS_READY)
            addToLocalHistory(ready)
            ready
        }
    }

    suspend fun removeRelease(target: AppUpdateInfo, currentLatest: AppUpdateInfo?): Result<Boolean> =
        withContext(Dispatchers.IO) {
            runCatching {
                val wasActive = currentLatest?.updateId == target.updateId
                removeFromLocalHistory(target.updateId)
                wasActive
            }
        }

    suspend fun removePublishedUpdate(current: AppUpdateInfo?): Result<Unit> = withContext(Dispatchers.IO) {
        val active = current ?: fetchLatestUpdate()
        if (active != null) {
            return@withContext removeRelease(active, active).map { }
        }
        Result.success(Unit)
    }

    suspend fun downloadApkWithNotifications(
        info: AppUpdateInfo,
        onProgress: (Int) -> Unit = {}
    ): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        val displayName = info.fileName.ifBlank { "MediCarePro-update.apk" }
        val safeName = sanitizeFileName(displayName)
        val updatesDir = File(context.filesDir, SUBCOLLECTION_UPDATES_DIR).apply { mkdirs() }
        val installFile = File(updatesDir, safeName)

        runCatching {
            updatesDir.listFiles()?.forEach { f ->
                if (f.isFile && f.absolutePath != installFile.absolutePath) f.delete()
            }
        }

        NotificationCenterPreferences.notifyApkDownloadProgress(
            context = context,
            fileName = displayName,
            percent = 0,
            completed = false
        )
        onProgress(0)

        runCatching {
            downloadFromHttpsUrl(info, displayName, installFile, onProgress)

            copyToPublicDownloadsBestEffort(installFile, displayName)

            markUpdateDownloadCompleted(
                updateId = info.updateId,
                apkFilePath = installFile.absolutePath,
                downloadedAtMillis = System.currentTimeMillis()
            )
            onProgress(100)
            NotificationCenterPreferences.notifyApkDownloadProgress(
                context = context,
                fileName = displayName,
                percent = 100,
                completed = true
            )
            installFile.absolutePath to "Downloads/$displayName"
        }.onFailure { err ->
            runCatching { installFile.delete() }
            NotificationCenterPreferences.notifyApkDownloadProgress(
                context = context,
                fileName = displayName,
                percent = 0,
                completed = false,
                failed = true,
                errorMessage = err.message
            )
        }
    }

    private fun copyToPublicDownloadsBestEffort(sourceFile: File, displayName: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, displayName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.android.package-archive")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val destUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: return
            try {
                resolver.openOutputStream(destUri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                        out.flush()
                    }
                }
                values.clear()
                values.put(MediaStore.Downloads.IS_PENDING, 0)
                resolver.update(destUri, values, null, null)
            } catch (_: Throwable) {
                runCatching { resolver.delete(destUri, null, null) }
            }
        }
    }



    /**
     * Downloads APK over HTTPS with support for redirects, Google Drive large-file confirmation
     * interstitial pages, PK/ZIP magic header check, and optional SHA-256 verification.
     */
    private suspend fun downloadFromHttpsUrl(
        info: AppUpdateInfo,
        displayName: String,
        targetFile: File,
        onProgress: (Int) -> Unit
    ) {
        var currentUrl = normalizeDownloadUrl(info.downloadUrl)
        val expectedHash = info.sha256.trim().lowercase(Locale.US)
        val digest = if (expectedHash.isNotBlank()) MessageDigest.getInstance("SHA-256") else null

        for (hop in 0..4) {
            val connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 20_000
                readTimeout = 90_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "MediCarePro-Android/1.0")
            }
            try {
                connection.connect()
                val code = connection.responseCode
                if (code in listOf(301, 302, 303, 307, 308)) {
                    val location = connection.getHeaderField("Location").orEmpty()
                    if (location.isNotBlank()) {
                        currentUrl = location
                        continue
                    }
                }
                if (code !in 200..299) {
                    throw IllegalStateException("Server returned HTTP $code while downloading update.")
                }

                val contentType = connection.contentType.orEmpty().lowercase(Locale.US)
                if (contentType.contains("text/html")) {
                    val html = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val confirmUrl = extractGoogleDriveConfirmUrl(html)
                    if (confirmUrl != null && hop < 4) {
                        currentUrl = confirmUrl
                        continue
                    }
                    throw IllegalStateException(
                        "Download link returned a webpage instead of an .apk file. Make sure the file is shared as 'Anyone with the link'."
                    )
                }

                val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                    ?: info.fileSizeBytes.takeIf { it > 1024L } ?: 0L
                var downloaded = 0L
                var lastReportedPct = 0
                val headerBytes = ByteArray(2)
                var headerFilled = 0

                FileOutputStream(targetFile).use { out ->
                    connection.inputStream.use { input ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            if (headerFilled < 2) {
                                val take = minOf(2 - headerFilled, read)
                                System.arraycopy(buffer, 0, headerBytes, headerFilled, take)
                                headerFilled += take
                            }
                            out.write(buffer, 0, read)
                            digest?.update(buffer, 0, read)
                            downloaded += read
                            if (totalBytes > 0L) {
                                val pct = ((downloaded * 99L) / totalBytes).toInt().coerceIn(1, 99)
                                if (pct >= lastReportedPct + 1 || pct == 99) {
                                    lastReportedPct = pct
                                    onProgress(pct)
                                    NotificationCenterPreferences.notifyApkDownloadProgress(
                                        context = context,
                                        fileName = displayName,
                                        percent = pct,
                                        completed = false
                                    )
                                }
                            } else if (downloaded > 0L && lastReportedPct < 50) {
                                lastReportedPct = (lastReportedPct + 2).coerceAtMost(95)
                                onProgress(lastReportedPct)
                            }
                        }
                    }
                    out.flush()
                }

                // Every valid Android APK is a ZIP archive starting with 'P' 'K' (0x50 0x4B)
                if (headerFilled < 2 || headerBytes[0] != 0x50.toByte() || headerBytes[1] != 0x4B.toByte()) {
                    throw IllegalStateException("Downloaded file is not a valid APK package. Please check the update link.")
                }

                if (digest != null) {
                    val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
                    if (actualHash != expectedHash) {
                        throw IllegalStateException("Downloaded APK checksum mismatch. Tap Retry Download.")
                    }
                }
                return
            } finally {
                connection.disconnect()
            }
        }
        throw IllegalStateException("Too many redirects while downloading APK.")
    }

    companion object {
        const val PREFS_NAME = "medicare_app_updates"
        const val KEY_COMPLETED_UPDATE_ID = "last_downloaded_update_id"
        const val KEY_COMPLETED_APK_PATH = "last_downloaded_apk_path"
        const val KEY_COMPLETED_DOWNLOADED_AT = "last_downloaded_at_millis"
        const val KEY_LOCAL_HISTORY_JSON = "admin_apk_local_history_json"
        const val COLLECTION_UPDATES = "app_updates"
        const val SUBCOLLECTION_CHUNKS = "chunks"
        const val SUBCOLLECTION_UPDATES_DIR = "app_updates"
        const val DOC_LATEST = "latest"
        const val DEFAULT_PROJECT_ID = "gen-lang-client-0738737913"
        const val DEFAULT_DATABASE_ID = "ai-studio-android-medicare-86684102-78e0-47ca-aff2-9c289a891c97"
        const val CATBOX_UPLOAD_ENDPOINT = "https://catbox.moe/user/api.php"
        const val MAX_APK_BYTES = 100L * 1024L * 1024L
        const val MAX_CHUNK_INDEX = 1500
        const val PARALLEL_CHUNK_BATCH = 3
        const val CHUNK_TIMEOUT_MS = 25_000L
        const val REST_CONNECT_TIMEOUT_MS = 15_000

        /**
         * Auto-converts Google Drive and Dropbox share links into direct HTTPS download links.
         */
        fun normalizeDownloadUrl(rawUrl: String): String {
            val trimmed = rawUrl.trim()
            if (trimmed.isBlank()) return ""

            // Google Drive: /file/d/<ID>/view or /open?id=<ID> or /uc?id=<ID>
            val driveFileMatcher = Pattern.compile("drive\\.google\\.com/file/d/([a-zA-Z0-9_-]+)").matcher(trimmed)
            if (driveFileMatcher.find()) {
                val id = driveFileMatcher.group(1)
                return "https://drive.google.com/uc?export=download&id=$id&confirm=t"
            }
            val driveIdMatcher = Pattern.compile("drive\\.google\\.com/(?:open|uc)\\?[^\\s]*[?&]?id=([a-zA-Z0-9_-]+)").matcher(trimmed)
            if (driveIdMatcher.find() && !trimmed.contains("drive.usercontent.google.com")) {
                val id = driveIdMatcher.group(1)
                return "https://drive.google.com/uc?export=download&id=$id&confirm=t"
            }

            // Dropbox: swap dl=0 -> dl=1
            if (trimmed.contains("dropbox.com")) {
                return when {
                    trimmed.contains("dl=0") -> trimmed.replace("dl=0", "dl=1")
                    trimmed.contains("dl=1") -> trimmed
                    trimmed.contains("?") -> "$trimmed&dl=1"
                    else -> "$trimmed?dl=1"
                }
            }

            return trimmed
        }

        /**
         * Parses Google Drive's large-file virus-scan confirmation form to obtain the real APK download URL.
         */
        fun extractGoogleDriveConfirmUrl(html: String): String? {
            val formActionMatcher = Pattern.compile("action=\"(https://drive\\.usercontent\\.google\\.com/download[^\"]*)\"").matcher(html)
            if (formActionMatcher.find()) {
                val action = formActionMatcher.group(1) ?: return null
                val params = mutableListOf<String>()
                val inputMatcher = Pattern.compile("<input[^>]*name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"").matcher(html)
                while (inputMatcher.find()) {
                    val k = inputMatcher.group(1) ?: continue
                    val v = inputMatcher.group(2) ?: ""
                    params.add("${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}")
                }
                return if (params.isNotEmpty()) {
                    val sep = if (action.contains("?")) "&" else "?"
                    action + sep + params.joinToString("&")
                } else action
            }
            val directMatcher = Pattern.compile("href=\"(/uc\\?export=download[^\"]+)\"").matcher(html)
            if (directMatcher.find()) {
                val rel = directMatcher.group(1)?.replace("&amp;", "&") ?: return null
                return "https://drive.google.com$rel"
            }
            return null
        }

        fun computeChunkCount(totalBytes: Long, chunkSizeBytes: Int): Int {
            if (totalBytes <= 0L || chunkSizeBytes <= 0) return 0
            return ((totalBytes + chunkSizeBytes.toLong() - 1L) / chunkSizeBytes.toLong()).toInt()
        }

        fun parseRestErrorMessage(errorBody: String, httpCode: Int): String {
            val parsed = runCatching {
                val err = JSONObject(errorBody).optJSONObject("error")
                err?.optString("message").orEmpty()
            }.getOrDefault("").trim()
            if (httpCode == 429 || parsed.contains("Quota exceeded", ignoreCase = true) || parsed.contains("RESOURCE_EXHAUSTED", ignoreCase = true)) {
                return "Server rate limit reached. Try again later (your APK link is saved locally)."
            }
            return if (parsed.isNotBlank()) "HTTP $httpCode: $parsed"
            else "HTTP $httpCode while saving update."
        }
    }
}
