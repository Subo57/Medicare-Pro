package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Singleton merchant billing & app-lock configuration.
 * Editable from the secure Admin Dashboard without requiring a new APK release.
 * All currency amounts are stored strictly in integer INR paise (1 ₹ = 100 paise).
 */
@Entity(tableName = "billing_config")
data class BillingConfigEntity(
    @PrimaryKey val id: Int = 1,
    val upiId: String = "9096333822-1@okbizaxis",
    val payeeName: String = "Trendy Mobiles",
    val contactPhone: String = "+91 90963 33822",
    val currency: String = "INR",
    val minAmountPaise: Long = 100L, // UPI minimum ₹1.00
    val lifetimeEnabled: Boolean = true,
    val recurringEnabled: Boolean = true,
    val autoRenewRemindersEnabled: Boolean = true,
    val promoEnabled: Boolean = false,
    val freeTrialEnabled: Boolean = true,
    val freeTrialDays: Int = 1,
    val reminderDaysBefore: Int = 3,
    val requireManualRenewal: Boolean = true,
    val appLockEnabled: Boolean = true,
    val configVersion: Int = 1,
    val updatedBy: String = "Owner / Admin",
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Configurable subscription plan catalog.
 * Default seeded prices match owner configuration:
 * 30 days ₹199 | 3 months ₹499 | 6 months ₹1,299 | 1 year ₹1,999 | Lifetime ₹19,999.
 * Weekly plan is seeded disabled by default (admin must set a valid price >= ₹1 before enabling).
 */
@Entity(
    tableName = "subscription_plans",
    indices = [
        Index(value = ["planCode"], unique = true),
        Index(value = ["isEnabled", "sortOrder"])
    ]
)
data class SubscriptionPlanEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val planCode: String,
    val name: String,
    val description: String = "",
    val durationDays: Int, // 0 when isLifetime = true
    val isLifetime: Boolean = false,
    val basePricePaise: Long,
    val promoPricePaise: Long? = null,
    val discountPercent: Double = 0.0,
    val discountAmountPaise: Long = 0L,
    val isPromoActive: Boolean = false,
    val isEnabled: Boolean = true,
    val isRecurringAllowed: Boolean = true,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Immutable payment order snapshot.
 * Once created, originalAmountPaise, appliedDiscountPaise, exactAmountPaise,
 * upiIdSnapshot, payeeNameSnapshot, and upiUriSnapshot are NEVER modified
 * even if the admin subsequently changes plan prices.
 */
@Entity(
    tableName = "subscription_orders",
    indices = [
        Index(value = ["orderRef"], unique = true),
        Index(value = ["status", "createdAt"]),
        Index(value = ["planCode"])
    ]
)
data class SubscriptionOrderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orderRef: String,
    val planId: Long,
    val planCode: String,
    val planName: String,
    val durationDays: Int,
    val isLifetime: Boolean,
    val originalAmountPaise: Long,
    val appliedDiscountPaise: Long,
    val exactAmountPaise: Long,
    val currency: String = "INR",
    val upiIdSnapshot: String,
    val payeeNameSnapshot: String,
    val upiUriSnapshot: String,
    val customerName: String = "",
    val customerPhone: String = "",
    val customerEmail: String = "",
    val customerAddress: String = "",
    val customerDeviceId: String = "",
    val utrReference: String = "",
    val status: String = "PENDING_PAYMENT", // PENDING_PAYMENT, AWAITING_VERIFICATION, APPROVED, UNLOCKED, REJECTED, CANCELLED
    val autoRenewEnabled: Boolean = false,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/**
 * Unique 18-digit unlock code record.
 * Raw 18-digit code is shown ONCE to the admin for sharing; only the SHA-256 hash
 * and a masked preview (e.g. XXXXXX-XXXXXX-XX1234) are persisted.
 */
@Entity(
    tableName = "activation_codes",
    foreignKeys = [
        ForeignKey(
            entity = SubscriptionOrderEntity::class,
            parentColumns = ["id"],
            childColumns = ["orderId"],
            onDelete = ForeignKey.RESTRICT
        )
    ],
    indices = [
        Index(value = ["codeHash"], unique = true),
        Index(value = ["orderId"]),
        Index(value = ["status"])
    ]
)
data class ActivationCodeEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val orderId: Long,
    val orderRef: String,
    val codeHash: String,
    val maskedCode: String,
    val planName: String,
    val durationDays: Int,
    val isLifetime: Boolean,
    val amountPaise: Long,
    val status: String = "ISSUED", // ISSUED, REDEEMED, REVOKED, EXPIRED
    val issuedBy: String = "Owner / Admin",
    val issuedAt: Long = System.currentTimeMillis(),
    val redeemedByDeviceId: String = "",
    val redeemedAt: Long? = null,
    val expiresAt: Long? = null
)

/**
 * Local device subscription & app-lock entitlement state (singleton id = 1).
 * Includes an integrityHash derived from state + boundDeviceId to detect casual tampering.
 */
@Entity(tableName = "app_subscription_state")
data class AppSubscriptionStateEntity(
    @PrimaryKey val id: Int = 1,
    val isUnlocked: Boolean = false,
    val activePlanCode: String = "",
    val activePlanName: String = "",
    val isLifetime: Boolean = false,
    val activeOrderRef: String = "",
    val isFreeTrial: Boolean = false,
    val trialUsed: Boolean = false,
    val activatedAtMillis: Long = 0L,
    val expiresAtMillis: Long = 0L, // 0 when isLifetime = true
    val autoRenewEnabled: Boolean = true,
    val renewalCount: Int = 0,
    val lastReminderAtMillis: Long = 0L,
    val boundDeviceId: String = "",
    val integrityHash: String = ""
)

/**
 * Append-only billing & unlock audit log.
 */
@Entity(
    tableName = "billing_audit_logs",
    indices = [
        Index(value = ["timestamp"]),
        Index(value = ["action"])
    ]
)
data class BillingAuditLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val action: String,
    val actorName: String,
    val actorRole: String,
    val targetRef: String,
    val oldValueSummary: String = "",
    val newValueSummary: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * Tracks all user actions inside the app (both new and existing users) for a strict 2-day (48h)
 * retention window, surfaced in the Owner Admin Panel.
 */
@Entity(
    tableName = "user_activity_logs",
    indices = [
        Index(value = ["expiresAtMillis"]),
        Index(value = ["createdAtMillis"])
    ]
)
data class UserActivityEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val activityId: String,
    val actorUid: String = "",
    val actorEmail: String = "",
    val loginId: String = "",
    val userType: String = "NEW_USER", // NEW_USER or OLD_USER
    val eventType: String,
    val screenName: String = "",
    val summary: String,
    val deviceId: String = "",
    val deviceName: String = "",
    val locationLabel: String = "",
    val createdAtMillis: Long = System.currentTimeMillis(),
    val expiresAtMillis: Long = System.currentTimeMillis() + 172_800_000L // Strictly 2 days (48 hours)
)
