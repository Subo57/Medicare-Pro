package com.example

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.printToString
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupUiCrashTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    @Test
    fun coldStart_rendersSubscriptionLockScreenAndScrollsWithoutCrashing() {
        val uncaught = CopyOnWriteArrayList<Throwable>()
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, t -> uncaught.add(t) }
        try {
            composeRule.waitUntil(timeoutMillis = 4_000L) {
                val nodes = composeRule.onAllNodes(hasTestTag("subscription_lock_list")).fetchSemanticsNodes()
                if (nodes.isEmpty()) {
                    System.err.println("WAITING_ROOT:\n" + runCatching { composeRule.onRoot().printToString() }.getOrNull())
                }
                nodes.isNotEmpty()
            }


            composeRule.onNodeWithTag("subscription_lock_list")

                .performScrollToNode(hasTestTag("lock_cloud_sign_in_btn"))
            composeRule.waitForIdle()
            assertTrue(
                "Unexpected uncaught exceptions: ${uncaught.map { it.stackTraceToString() }}",
                uncaught.isEmpty()
            )
        } finally {
            Thread.setDefaultUncaughtExceptionHandler(prev)
        }
    }

    @Test
    fun corruptedDatabaseHeader_isCleanedUpOnReinstallWhileValidSqliteIsPreserved() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val corruptName = "test_corrupt_restore_db"
        val corruptFile = context.getDatabasePath(corruptName)
        corruptFile.parentFile?.mkdirs()
        corruptFile.writeText("NOT_A_VALID_SQLITE_FILE")
        val walFile = File(corruptFile.path + "-wal").apply { writeText("stale") }
        val shmFile = File(corruptFile.path + "-shm").apply { writeText("stale") }

        val deleted = AppDatabase.removeCorruptedDatabaseIfNeeded(context, corruptName)
        assertTrue("Corrupt DB must be removed so Room recreates cleanly", deleted)
        assertFalse(corruptFile.exists())
        assertFalse(walFile.exists())
        assertFalse(shmFile.exists())

        val validName = "test_valid_sqlite_db"
        val validFile = context.getDatabasePath(validName)
        validFile.parentFile?.mkdirs()
        validFile.writeBytes("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII) + ByteArray(64))
        try {
            val removedValid = AppDatabase.removeCorruptedDatabaseIfNeeded(context, validName)
            assertFalse("Valid SQLite DB must never be removed", removedValid)
            assertTrue(validFile.exists())
        } finally {
            validFile.delete()
        }
    }
}
