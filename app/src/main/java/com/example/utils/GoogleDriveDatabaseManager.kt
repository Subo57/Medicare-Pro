package com.example.utils

import android.app.Activity
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.example.data.local.AppDatabase
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import com.google.android.gms.tasks.Task
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.UUID

data class GoogleDriveStatus(
    val isConnected: Boolean = false,
    val accountEmail: String = "",
    val folderId: String = "",
    val lastBackupAtMillis: Long = 0L,
    val totalRecords: Int = 0,
    val jsonSizeBytes: Long = 0L,
    val remoteFileCount: Int = 0,
    val isWorking: Boolean = false,
    val statusMessage: String = "",
    val lastError: String? = null
)

data class DriveBackupFileInfo(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val modifiedTimeIso: String
)

sealed class DriveAuthOutcome {
    data class Authorized(val accessToken: String) : DriveAuthOutcome()
    data class NeedsConsent(val pendingIntent: PendingIntent) : DriveAuthOutcome()
    data class Failed(val message: String) : DriveAuthOutcome()
}

/**
 * Play-policy compliant Google Drive database backup & restore engine.
 *
 * Uses the least-privilege `drive.file` scope (accesses ONLY the `Medicare Pro` folder and files
 * created by this app inside the buyer's own Google Drive — zero Firestore quota consumption,
 * zero broad Drive permissions, zero broad storage permissions).
 * Access tokens are NEVER persisted to disk.
 */
class GoogleDriveDatabaseManager(
    private val context: Context,
    private val databaseProvider: () -> AppDatabase
) {
    private val prefs by lazy {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }
    private val _status = MutableStateFlow(loadInitialStatus())
    val status: StateFlow<GoogleDriveStatus> = _status.asStateFlow()

    private fun loadInitialStatus(): GoogleDriveStatus = GoogleDriveStatus(
        isConnected = prefs.getBoolean(KEY_CONNECTED, false),
        accountEmail = prefs.getString(KEY_EMAIL, "").orEmpty(),
        folderId = prefs.getString(KEY_FOLDER_ID, "").orEmpty(),
        lastBackupAtMillis = prefs.getLong(KEY_LAST_BACKUP_AT, 0L),
        totalRecords = prefs.getInt(KEY_TOTAL_RECORDS, 0),
        jsonSizeBytes = prefs.getLong(KEY_JSON_SIZE, 0L),
        remoteFileCount = prefs.getInt(KEY_REMOTE_COUNT, 0)
    )

    fun clearError() {
        _status.value = _status.value.copy(lastError = null)
    }

    fun disconnect() {
        prefs.edit().clear().apply()
        _status.value = GoogleDriveStatus()
    }

    suspend fun authorize(activity: Activity): DriveAuthOutcome {
        return try {
            val request = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(DRIVE_FILE_SCOPE)))
                .build()
            val result = Identity.getAuthorizationClient(activity).authorize(request).awaitResult()
            val token = result.accessToken
            when {
                result.hasResolution() && result.pendingIntent != null -> {
                    DriveAuthOutcome.NeedsConsent(result.pendingIntent!!)
                }
                !token.isNullOrBlank() -> {
                    DriveAuthOutcome.Authorized(token)
                }
                else -> {
                    DriveAuthOutcome.Failed("Google Drive did not return an access token. Please try again.")
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() }
                ?: "Unable to connect Google Drive. Check Play Services & OAuth setup."
            _status.value = _status.value.copy(lastError = msg, isWorking = false)
            DriveAuthOutcome.Failed(msg)
        }
    }

    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value ->
            if (cont.isActive) cont.resume(value)
        }
        addOnFailureListener { error ->
            if (cont.isActive) cont.resumeWithException(error)
        }
        addOnCanceledListener {
            if (cont.isActive) cont.cancel()
        }
    }

    fun extractAccessTokenFromIntent(activity: Activity, data: Intent?): Result<String> {
        if (data == null) {
            return Result.failure(Exception("Google Drive permission was cancelled."))
        }
        return runCatching {
            val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
            result.accessToken?.takeIf { it.isNotBlank() }
                ?: throw IllegalStateException("Google Drive permission did not grant access.")
        }
    }

    /**
     * Exports ALL buyer pharmacy inventory & register tables into the buyer's Google Drive
     * `Medicare Pro` folder in both lossless `.json` and universal `.csv` formats.
     * Updates existing files in place so Drive stays clean without duplicate copies.
     */
    suspend fun backupDatabaseToDrive(
        accessToken: String,
        accountEmail: String = ""
    ): Result<GoogleDriveStatus> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Missing Google Drive authorization token."))
        }
        _status.value = _status.value.copy(
            isWorking = true,
            statusMessage = "Connecting to Google Drive...",
            lastError = null
        )
        try {
            val db = databaseProvider()
            val bundle = LocalDriveAutoBackupManager.buildFullBackupBundle(db)
            val jsonBytes = bundle.masterJson.toByteArray(Charsets.UTF_8)
            val csvBytes = bundle.masterCsv.toByteArray(Charsets.UTF_8)

            _status.value = _status.value.copy(statusMessage = "Preparing Medicare Pro folder in Google Drive...")
            val folderId = ensureMedicareProFolder(accessToken)

            _status.value = _status.value.copy(statusMessage = "Uploading master JSON database...")
            uploadOrUpdateFile(
                accessToken = accessToken,
                folderId = folderId,
                fileName = MASTER_JSON_NAME,
                mimeType = "application/json",
                bytes = jsonBytes
            )

            _status.value = _status.value.copy(statusMessage = "Uploading universal CSV backup...")
            uploadOrUpdateFile(
                accessToken = accessToken,
                folderId = folderId,
                fileName = MASTER_CSV_NAME,
                mimeType = "text/csv",
                bytes = csvBytes
            )

            val remoteFiles = listBackupsInternal(accessToken, folderId)
            val now = System.currentTimeMillis()
            val resolvedEmail = accountEmail.trim().ifBlank { _status.value.accountEmail }

            prefs.edit()
                .putBoolean(KEY_CONNECTED, true)
                .putString(KEY_EMAIL, resolvedEmail)
                .putString(KEY_FOLDER_ID, folderId)
                .putLong(KEY_LAST_BACKUP_AT, now)
                .putInt(KEY_TOTAL_RECORDS, bundle.totalRecords)
                .putLong(KEY_JSON_SIZE, jsonBytes.size.toLong())
                .putInt(KEY_REMOTE_COUNT, remoteFiles.size)
                .apply()

            val updated = GoogleDriveStatus(
                isConnected = true,
                accountEmail = resolvedEmail,
                folderId = folderId,
                lastBackupAtMillis = now,
                totalRecords = bundle.totalRecords,
                jsonSizeBytes = jsonBytes.size.toLong(),
                remoteFileCount = remoteFiles.size,
                isWorking = false,
                statusMessage = "Backed up ${bundle.totalRecords} records to Google Drive/$FOLDER_NAME.",
                lastError = null
            )
            _status.value = updated
            Result.success(updated)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Google Drive backup failed."
            _status.value = _status.value.copy(
                isWorking = false,
                statusMessage = "",
                lastError = msg
            )
            Result.failure(Exception(msg, t))
        }
    }

    suspend fun listBackups(accessToken: String): Result<List<DriveBackupFileInfo>> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Missing Google Drive authorization token."))
        }
        runCatching {
            val folderId = findMedicareProFolderId(accessToken)
                ?: return@runCatching emptyList()
            listBackupsInternal(accessToken, folderId)
        }
    }

    /**
     * Downloads the latest backup from the buyer's Google Drive `Medicare Pro` folder and
     * restores it idempotently into Room with foreign-key remapping and zero duplicates.
     */
    suspend fun restoreLatestFromDrive(
        accessToken: String,
        fileId: String? = null
    ): Result<LocalRestoreResult> = withContext(Dispatchers.IO) {
        if (accessToken.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Missing Google Drive authorization token."))
        }
        _status.value = _status.value.copy(
            isWorking = true,
            statusMessage = "Looking for Medicare Pro backup in Google Drive...",
            lastError = null
        )
        try {
            val targetFileId: String
            val targetName: String
            if (!fileId.isNullOrBlank()) {
                targetFileId = fileId
                targetName = MASTER_JSON_NAME
            } else {
                val folderId = findMedicareProFolderId(accessToken)
                    ?: throw IllegalStateException("No '$FOLDER_NAME' backup folder found in your Google Drive yet.")
                val files = listBackupsInternal(accessToken, folderId)
                val chosen = files.firstOrNull { it.name.equals(MASTER_JSON_NAME, ignoreCase = true) }
                    ?: files.firstOrNull { it.name.endsWith(".json", ignoreCase = true) }
                    ?: throw IllegalStateException("No JSON database backup found inside Google Drive/$FOLDER_NAME.")
                targetFileId = chosen.id
                targetName = chosen.name
                prefs.edit()
                    .putBoolean(KEY_CONNECTED, true)
                    .putString(KEY_FOLDER_ID, folderId)
                    .putInt(KEY_REMOTE_COUNT, files.size)
                    .apply()
            }

            _status.value = _status.value.copy(statusMessage = "Downloading $targetName from Google Drive...")
            val rawText = downloadFileText(accessToken, targetFileId)
            val root = JSONObject(rawText)

            _status.value = _status.value.copy(statusMessage = "Restoring inventory & registers...")
            val restored = LocalDriveAutoBackupManager.restoreFromJsonObject(
                db = databaseProvider(),
                root = root,
                sourceFormat = "Google Drive JSON"
            )
            _status.value = _status.value.copy(
                isConnected = true,
                isWorking = false,
                statusMessage = "Restored ${restored.totalRestored} records from Google Drive.",
                lastError = null
            )
            Result.success(restored)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message?.takeIf { it.isNotBlank() } ?: "Google Drive restore failed."
            _status.value = _status.value.copy(
                isWorking = false,
                statusMessage = "",
                lastError = msg
            )
            Result.failure(Exception(msg, t))
        }
    }

    private fun ensureMedicareProFolder(accessToken: String): String {
        val cachedId = prefs.getString(KEY_FOLDER_ID, "").orEmpty()
        if (cachedId.isNotBlank() && fileExistsAndNotTrashed(accessToken, cachedId)) {
            return cachedId
        }
        findMedicareProFolderId(accessToken)?.let { existing ->
            prefs.edit().putString(KEY_FOLDER_ID, existing).apply()
            return existing
        }
        val meta = JSONObject().apply {
            put("name", FOLDER_NAME)
            put("mimeType", FOLDER_MIME_TYPE)
        }
        val conn = openDriveConnection(
            urlStr = "$DRIVE_API_BASE/files?fields=id,name",
            method = "POST",
            accessToken = accessToken,
            contentType = "application/json; charset=UTF-8"
        )
        conn.doOutput = true
        conn.outputStream.use { it.write(meta.toString().toByteArray(Charsets.UTF_8)) }
        val responseBody = readResponseOrThrow(conn, "Create Drive folder")
        val id = JSONObject(responseBody).optString("id", "").trim()
        if (id.isBlank()) {
            throw IllegalStateException("Google Drive did not return a folder ID.")
        }
        prefs.edit().putString(KEY_FOLDER_ID, id).apply()
        return id
    }

    private fun fileExistsAndNotTrashed(accessToken: String, fileId: String): Boolean {
        return runCatching {
            val conn = openDriveConnection(
                urlStr = "$DRIVE_API_BASE/files/${URLEncoder.encode(fileId, "UTF-8")}?fields=id,trashed",
                method = "GET",
                accessToken = accessToken
            )
            val code = conn.responseCode
            if (code !in 200..299) return false
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            !JSONObject(body).optBoolean("trashed", false)
        }.getOrDefault(false)
    }

    private fun findMedicareProFolderId(accessToken: String): String? {
        val q = URLEncoder.encode(buildFolderQuery(), "UTF-8")
        val conn = openDriveConnection(
            urlStr = "$DRIVE_API_BASE/files?q=$q&fields=files(id,name)&pageSize=10",
            method = "GET",
            accessToken = accessToken
        )
        val body = readResponseOrThrow(conn, "Find Drive folder")
        val files = parseDriveFileList(body)
        return files.firstOrNull()?.id
    }

    private fun findFileIdInFolder(accessToken: String, folderId: String, fileName: String): String? {
        val q = URLEncoder.encode(buildFileInFolderQuery(folderId, fileName), "UTF-8")
        val conn = openDriveConnection(
            urlStr = "$DRIVE_API_BASE/files?q=$q&fields=files(id,name)&pageSize=5",
            method = "GET",
            accessToken = accessToken
        )
        val body = readResponseOrThrow(conn, "Find Drive file")
        return parseDriveFileList(body).firstOrNull()?.id
    }

    private fun listBackupsInternal(accessToken: String, folderId: String): List<DriveBackupFileInfo> {
        val q = URLEncoder.encode("'$folderId' in parents and trashed = false", "UTF-8")
        val conn = openDriveConnection(
            urlStr = "$DRIVE_API_BASE/files?q=$q&fields=files(id,name,mimeType,size,modifiedTime)&orderBy=modifiedTime%20desc&pageSize=25",
            method = "GET",
            accessToken = accessToken
        )
        val body = readResponseOrThrow(conn, "List Drive backups")
        return parseDriveFileList(body)
    }

    private fun uploadOrUpdateFile(
        accessToken: String,
        folderId: String,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): String {
        val existingId = findFileIdInFolder(accessToken, folderId, fileName)
        val boundary = "medicare_${UUID.randomUUID().toString().replace("-", "")}"
        val metadata = JSONObject().apply {
            put("name", fileName)
            put("mimeType", mimeType)
            if (existingId == null) {
                put("parents", JSONArray().put(folderId))
            }
        }
        val body = buildMultipartRelatedBody(
            boundary = boundary,
            metadataJson = metadata.toString(),
            contentType = mimeType,
            payloadBytes = bytes
        )
        val url = if (existingId == null) {
            "$DRIVE_UPLOAD_BASE/files?uploadType=multipart&fields=id,name,size,modifiedTime"
        } else {
            "$DRIVE_UPLOAD_BASE/files/${URLEncoder.encode(existingId, "UTF-8")}?uploadType=multipart&fields=id,name,size,modifiedTime"
        }
        val method = if (existingId == null) "POST" else "PATCH"
        val conn = openDriveConnection(
            urlStr = url,
            method = method,
            accessToken = accessToken,
            contentType = "multipart/related; boundary=$boundary"
        )
        conn.doOutput = true
        conn.setFixedLengthStreamingMode(body.size)
        conn.outputStream.use { out ->
            out.write(body)
            out.flush()
        }
        val responseBody = readResponseOrThrow(conn, "Upload $fileName to Drive")
        return JSONObject(responseBody).optString("id", existingId.orEmpty())
    }

    private fun downloadFileText(accessToken: String, fileId: String): String {
        val conn = openDriveConnection(
            urlStr = "$DRIVE_API_BASE/files/${URLEncoder.encode(fileId, "UTF-8")}?alt=media",
            method = "GET",
            accessToken = accessToken
        )
        return readResponseOrThrow(conn, "Download backup from Drive")
    }

    private fun openDriveConnection(
        urlStr: String,
        method: String,
        accessToken: String,
        contentType: String? = null
    ): HttpURLConnection {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            useCaches = false
            setRequestProperty("Authorization", "Bearer $accessToken")
            setRequestProperty("Accept", "application/json")
            if (!contentType.isNullOrBlank()) {
                setRequestProperty("Content-Type", contentType)
            }
        }
        return conn
    }

    private fun readResponseOrThrow(conn: HttpURLConnection, operation: String): String {
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
        if (code in 200..299) return text
        throw IllegalStateException(parseDriveErrorMessage(text, code, operation))
    }

    companion object {
        const val DRIVE_FILE_SCOPE = "https://www.googleapis.com/auth/drive.file"
        const val FOLDER_NAME = "Medicare Pro"
        const val FOLDER_MIME_TYPE = "application/vnd.google-apps.folder"
        const val MASTER_JSON_NAME = "medicare_pro_master_backup.json"
        const val MASTER_CSV_NAME = "medicare_pro_master_backup.csv"

        private const val DRIVE_API_BASE = "https://www.googleapis.com/drive/v3"
        private const val DRIVE_UPLOAD_BASE = "https://www.googleapis.com/upload/drive/v3"
        private const val CONNECT_TIMEOUT_MS = 15_000
        private const val READ_TIMEOUT_MS = 30_000

        private const val PREFS_NAME = "medicare_google_drive_db"
        private const val KEY_CONNECTED = "is_connected"
        private const val KEY_EMAIL = "account_email"
        private const val KEY_FOLDER_ID = "folder_id"
        private const val KEY_LAST_BACKUP_AT = "last_backup_at"
        private const val KEY_TOTAL_RECORDS = "total_records"
        private const val KEY_JSON_SIZE = "json_size_bytes"
        private const val KEY_REMOTE_COUNT = "remote_file_count"

        fun buildFolderQuery(): String =
            "mimeType = '$FOLDER_MIME_TYPE' and name = '$FOLDER_NAME' and trashed = false"

        fun buildFileInFolderQuery(folderId: String, fileName: String): String {
            val safeFolder = folderId.replace("'", "")
            val safeName = fileName.replace("'", "\\'")
            return "'$safeFolder' in parents and name = '$safeName' and trashed = false"
        }

        fun buildMultipartRelatedBody(
            boundary: String,
            metadataJson: String,
            contentType: String,
            payloadBytes: ByteArray
        ): ByteArray {
            val out = ByteArrayOutputStream()
            val header1 = buildString {
                append("--$boundary\r\n")
                append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
                append(metadataJson)
                append("\r\n--$boundary\r\n")
                append("Content-Type: $contentType\r\n\r\n")
            }
            out.write(header1.toByteArray(Charsets.UTF_8))
            out.write(payloadBytes)
            out.write("\r\n--$boundary--\r\n".toByteArray(Charsets.UTF_8))
            return out.toByteArray()
        }

        fun parseDriveFileList(jsonText: String): List<DriveBackupFileInfo> {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("files") ?: return emptyList()
            val list = ArrayList<DriveBackupFileInfo>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id", "").trim()
                val name = obj.optString("name", "").trim()
                if (id.isBlank() || name.isBlank()) continue
                list.add(
                    DriveBackupFileInfo(
                        id = id,
                        name = name,
                        mimeType = obj.optString("mimeType", ""),
                        sizeBytes = obj.optString("size", "0").toLongOrNull() ?: 0L,
                        modifiedTimeIso = obj.optString("modifiedTime", "")
                    )
                )
            }
            return list
        }

        fun parseDriveErrorMessage(body: String, httpCode: Int, operation: String = "Google Drive"): String {
            val parsedMsg = runCatching {
                val err = JSONObject(body).optJSONObject("error")
                err?.optString("message", "").orEmpty()
            }.getOrDefault("")
            val lower = (parsedMsg + " " + body).lowercase()
            return when {
                lower.contains("accessnotconfigured") ||
                    lower.contains("drive api has not been used") ||
                    lower.contains("is disabled") ->
                    "Google Drive API is not enabled on the Cloud project yet. Enable Google Drive API in Google Cloud Console, or use Export Drive / Import Drive."
                httpCode == 401 ->
                    "Google Drive session expired. Tap Connect & Back Up to authorize again."
                httpCode == 403 && lower.contains("storagequotaexceeded") ->
                    "Your Google Drive storage is full. Free up space and retry."
                parsedMsg.isNotBlank() ->
                    "$operation failed (HTTP $httpCode): $parsedMsg"
                else ->
                    "$operation failed (HTTP $httpCode)."
            }
        }
    }
}
