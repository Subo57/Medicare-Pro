package com.example

import com.example.data.repository.SubscriptionRepository
import com.example.utils.SelfHostedBackendClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfHostedAndQuotaSaverTest {

    @Test
    fun isValidHostUrl_enforcesHttpsOnly() {
        assertTrue(SelfHostedBackendClient.isValidHostUrl("https://script.google.com/macros/s/abc123/exec"))
        assertTrue(SelfHostedBackendClient.isValidHostUrl("  https://my-host.example.com/  "))
        assertFalse(SelfHostedBackendClient.isValidHostUrl("http://insecure.example.com"))
        assertFalse(SelfHostedBackendClient.isValidHostUrl("not-a-url"))
        assertFalse(SelfHostedBackendClient.isValidHostUrl(""))
        assertEquals(
            "https://my-host.example.com",
            SelfHostedBackendClient.normalizeHostUrl("  https://my-host.example.com/// ")
        )
    }

    @Test
    fun shouldUploadActivityEventToCloud_throttlesNoisyEventsAndRespectsCooldown() {
        val now = 1_000_000_000L
        val sixHours = SubscriptionRepository.ACTIVITY_CLOUD_DEDUP_MILLIS

        // Critical order events always upload when not in cooldown
        assertTrue(
            SubscriptionRepository.shouldUploadActivityEventToCloud(
                eventType = "ORDER_CREATED",
                lastUploadedMillis = now - 1_000L,
                nowMillis = now,
                inQuotaCooldown = false
            )
        )

        // During quota cooldown, ALL activity uploads are paused to save quota
        assertFalse(
            SubscriptionRepository.shouldUploadActivityEventToCloud(
                eventType = "ORDER_CREATED",
                lastUploadedMillis = 0L,
                nowMillis = now,
                inQuotaCooldown = true
            )
        )

        // Noisy custom events stay local-only
        assertFalse(
            SubscriptionRepository.shouldUploadActivityEventToCloud(
                eventType = "SCREEN_VIEW",
                lastUploadedMillis = 0L,
                nowMillis = now,
                inQuotaCooldown = false
            )
        )

        // APP_OPEN deduplicated for 6 hours
        assertFalse(
            SubscriptionRepository.shouldUploadActivityEventToCloud(
                eventType = "APP_OPEN",
                lastUploadedMillis = now - (sixHours - 60_000L),
                nowMillis = now,
                inQuotaCooldown = false
            )
        )
        assertTrue(
            SubscriptionRepository.shouldUploadActivityEventToCloud(
                eventType = "APP_OPEN",
                lastUploadedMillis = now - sixHours,
                nowMillis = now,
                inQuotaCooldown = false
            )
        )
    }
}
