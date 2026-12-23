package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.utils.GoogleDriveDatabaseManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class GoogleDriveDatabaseManagerTest {

    @Test
    fun buildsValidDriveQueriesAndMultipartPayload() {
        val folderQuery = GoogleDriveDatabaseManager.buildFolderQuery()
        assertTrue(folderQuery.contains("application/vnd.google-apps.folder"))
        assertTrue(folderQuery.contains("Medicare Pro"))
        assertTrue(folderQuery.contains("trashed = false"))

        val fileQuery = GoogleDriveDatabaseManager.buildFileInFolderQuery("folder_123", "medicare_pro_master_backup.json")
        assertTrue(fileQuery.contains("'folder_123' in parents"))
        assertTrue(fileQuery.contains("medicare_pro_master_backup.json"))

        val bodyBytes = GoogleDriveDatabaseManager.buildMultipartRelatedBody(
            boundary = "test_boundary",
            metadataJson = """{"name":"medicare_pro_master_backup.json"}""",
            contentType = "application/json",
            payloadBytes = """{"ok":true}""".toByteArray(Charsets.UTF_8)
        )
        val body = bodyBytes.toString(Charsets.UTF_8)
        assertTrue(body.contains("--test_boundary\r\n"))
        assertTrue(body.contains("Content-Type: application/json; charset=UTF-8"))
        assertTrue(body.contains("""{"ok":true}"""))
        assertTrue(body.contains("--test_boundary--"))
    }

    @Test
    fun parsesDriveFileListAndFriendlyErrors() {
        val json = """
            {
              "files": [
                {
                  "id": "abc_1",
                  "name": "medicare_pro_master_backup.json",
                  "mimeType": "application/json",
                  "size": "4096",
                  "modifiedTime": "2026-12-23T12:00:00.000Z"
                },
                {
                  "id": "abc_2",
                  "name": "medicare_pro_master_backup.csv",
                  "mimeType": "text/csv",
                  "size": "2048",
                  "modifiedTime": "2026-12-23T11:59:00.000Z"
                }
              ]
            }
        """.trimIndent()
        val files = GoogleDriveDatabaseManager.parseDriveFileList(json)
        assertEquals(2, files.size)
        assertEquals("abc_1", files[0].id)
        assertEquals(4096L, files[0].sizeBytes)
        assertEquals("medicare_pro_master_backup.csv", files[1].name)

        val disabledErr = GoogleDriveDatabaseManager.parseDriveErrorMessage(
            """{"error":{"code":403,"message":"Google Drive API has not been used in project 123","errors":[{"reason":"accessNotConfigured"}]}}""",
            403
        )
        assertTrue(disabledErr.contains("not enabled", ignoreCase = true))

        val authErr = GoogleDriveDatabaseManager.parseDriveErrorMessage("", 401)
        assertTrue(authErr.contains("expired", ignoreCase = true))

        val quotaErr = GoogleDriveDatabaseManager.parseDriveErrorMessage(
            """{"error":{"code":403,"message":"The user's Drive storage quota has been exceeded.","errors":[{"reason":"storageQuotaExceeded"}]}}""",
            403
        )
        assertTrue(quotaErr.contains("full", ignoreCase = true))
    }

    @Test
    fun disconnectClearsSavedDriveMetadata() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(ctx, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            ctx.getSharedPreferences("medicare_google_drive_db", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("is_connected", true)
                .putString("folder_id", "drv_folder_1")
                .putInt("total_records", 42)
                .commit()

            val mgr = GoogleDriveDatabaseManager(ctx) { db }
            assertTrue(mgr.status.value.isConnected)
            assertEquals(42, mgr.status.value.totalRecords)

            mgr.disconnect()
            assertFalse(mgr.status.value.isConnected)
            assertEquals(0, mgr.status.value.totalRecords)
            assertEquals("", mgr.status.value.folderId)
        } finally {
            db.close()
        }
    }
}
