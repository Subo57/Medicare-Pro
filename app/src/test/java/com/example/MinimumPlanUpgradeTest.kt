package com.example

import com.example.data.local.AppSubscriptionStateEntity
import com.example.domain.SubscriptionEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MinimumPlanUpgradeTest {

    private val now = 1_700_000_000_000L
    private val plans = SubscriptionEngine.defaultSeedPlans(now)

    private fun unlockedState(
        planCode: String,
        planName: String,
        expiresInMillis: Long,
        isFreeTrial: Boolean = false,
        isLifetime: Boolean = false
    ) = AppSubscriptionStateEntity(
        id = 1,
        isUnlocked = true,
        activePlanCode = planCode,
        activePlanName = planName,
        isFreeTrial = isFreeTrial,
        isLifetime = isLifetime,
        expiresAtMillis = now + expiresInMillis
    )

    @Test
    fun findsLowestDurationPlanAsMinimum() {
        val min = SubscriptionEngine.findMinimumPlan(plans)
        assertEquals("MONTHLY_30D", min?.planCode)
    }

    @Test
    fun showsUpgradePlansOnlyWhenMinimumPlanHasThreeDaysOrLessLeft() {
        val threeDaysLeft = unlockedState("MONTHLY_30D", "30 Days Plan", 3L * SubscriptionEngine.DAY_MILLIS)
        val halfDayLeft = unlockedState("MONTHLY_30D", "30 Days Plan", SubscriptionEngine.DAY_MILLIS / 2)
        val fourDaysLeft = unlockedState("MONTHLY_30D", "30 Days Plan", 4L * SubscriptionEngine.DAY_MILLIS)
        val expired = unlockedState("MONTHLY_30D", "30 Days Plan", 0L)
        val higherPlan = unlockedState("QUARTERLY_3M", "3 Months Plan", 2L * SubscriptionEngine.DAY_MILLIS)
        val trial = unlockedState("FREE_TRIAL", "Free Trial", 1L * SubscriptionEngine.DAY_MILLIS, isFreeTrial = true)
        val lifetime = unlockedState("LIFETIME", "Lifetime Plan", 0L, isLifetime = true)

        assertTrue(SubscriptionEngine.isOnMinimumPlanExpiringSoon(threeDaysLeft, plans, now))
        assertTrue(SubscriptionEngine.isOnMinimumPlanExpiringSoon(halfDayLeft, plans, now))
        assertFalse(SubscriptionEngine.isOnMinimumPlanExpiringSoon(fourDaysLeft, plans, now))
        assertFalse(SubscriptionEngine.isOnMinimumPlanExpiringSoon(expired, plans, now))
        assertFalse(SubscriptionEngine.isOnMinimumPlanExpiringSoon(higherPlan, plans, now))
        assertFalse(SubscriptionEngine.isOnMinimumPlanExpiringSoon(trial, plans, now))
        assertFalse(SubscriptionEngine.isOnMinimumPlanExpiringSoon(lifetime, plans, now))
    }

    @Test
    fun nextUpgradePlansExcludeMinimumAndAreSortedAscending() {
        val nextPlans = SubscriptionEngine.nextUpgradePlansAfterMinimum(plans)
        assertEquals(
            listOf("QUARTERLY_3M", "HALF_YEARLY_6M", "YEARLY_1Y", "LIFETIME"),
            nextPlans.map { it.planCode }
        )
    }
}
