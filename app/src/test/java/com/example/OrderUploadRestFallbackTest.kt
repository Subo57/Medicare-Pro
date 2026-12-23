package com.example

import com.example.data.repository.SubscriptionRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException

class OrderUploadRestFallbackTest {

    @Test
    fun buildOrderCommitRestUrl_usesProvidedOrDefaultIds() {
        val url = SubscriptionRepository.buildOrderCommitRestUrl(
            projectId = "my-proj",
            databaseId = "my-db"
        )
        assertEquals(
            "https://firestore.googleapis.com/v1/projects/my-proj/databases/my-db/documents:commit",
            url
        )

        val fallbackUrl = SubscriptionRepository.buildOrderCommitRestUrl(
            projectId = "   ",
            databaseId = ""
        )
        assertEquals(
            "https://firestore.googleapis.com/v1/projects/${SubscriptionRepository.DEFAULT_PROJECT_ID}/databases/${SubscriptionRepository.DEFAULT_DATABASE_ID}/documents:commit",
            fallbackUrl
        )
    }

    @Test
    fun isOrderAlreadyExistsRestError_detectsConflictAndAlreadyExistsMessages() {
        assertTrue(SubscriptionRepository.isOrderAlreadyExistsRestError(409, ""))
        assertTrue(
            SubscriptionRepository.isOrderAlreadyExistsRestError(
                400,
                """{"error":{"status":"ALREADY_EXISTS","message":"Document already exists"}}"""
            )
        )
        assertTrue(
            SubscriptionRepository.isOrderAlreadyExistsRestError(
                412,
                """{"error":{"status":"FAILED_PRECONDITION","message":"Document already exists"}}"""
            )
        )
        assertFalse(
            SubscriptionRepository.isOrderAlreadyExistsRestError(
                429,
                """{"error":{"status":"RESOURCE_EXHAUSTED","message":"Quota exceeded"}}"""
            )
        )
        assertFalse(
            SubscriptionRepository.isOrderAlreadyExistsRestError(
                403,
                """{"error":{"status":"PERMISSION_DENIED","message":"Missing or insufficient permissions"}}"""
            )
        )
    }

    @Test
    fun formatOrderUploadErrorMessage_returnsClearActionableMessages() {
        val timeoutMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            IllegalStateException("Timed out waiting for 10000 ms")
        )
        assertTrue(timeoutMsg.contains("slow", ignoreCase = true))
        assertFalse(timeoutMsg.contains("sign in again", ignoreCase = true))
        assertFalse(timeoutMsg.contains("10000 ms", ignoreCase = true))

        val socketTimeoutMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            SocketTimeoutException("Read timed out")
        )
        assertTrue(socketTimeoutMsg.contains("Generate Order again", ignoreCase = true))

        val networkMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            IllegalStateException("Unable to resolve host firestore.googleapis.com")
        )
        assertTrue(networkMsg.contains("internet connection", ignoreCase = true))

        val quotaMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            IllegalStateException("HTTP 429 RESOURCE_EXHAUSTED: Quota exceeded.")
        )
        assertTrue(quotaMsg.contains("daily free limit", ignoreCase = true))
        assertTrue(quotaMsg.contains("WhatsApp", ignoreCase = true))
        assertFalse(quotaMsg.contains("sign in again", ignoreCase = true))

        val authMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            IllegalStateException("HTTP 401 UNAUTHENTICATED: Request had invalid authentication credentials.")
        )
        assertTrue(authMsg.contains("session expired", ignoreCase = true))
        assertTrue(authMsg.contains("sign in with Google again", ignoreCase = true))

        val permMsg = SubscriptionRepository.formatOrderUploadErrorMessage(
            IllegalStateException("HTTP 403 PERMISSION_DENIED: Missing or insufficient permissions.")
        )
        assertTrue(permMsg.contains("permission error", ignoreCase = true))
    }
}
