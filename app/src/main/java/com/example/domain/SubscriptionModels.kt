package com.example.domain

import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.local.BillingConfigEntity
import com.example.data.local.SubscriptionPlanEntity
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.roundToLong

data class PlanPriceBreakdown(
    val originalPaise: Long,
    val discountPaise: Long,
    val exactPayablePaise: Long,
    val isPromoApplied: Boolean
)

data class IssuedLoginCredentials(
    val loginId: String,
    val rawPassword: String,
    val customerPhone: String,
    val customerEmail: String = "",
    val planName: String,
    val orderRef: String,
    val expiresAtMillis: Long,
    val isLifetime: Boolean = false,
    val activationCodeFormatted: String = ""
)

/**
 * Pure domain billing engine, UPI URI builder, 18-digit SecureRandom unlock code utility,
 * and subscription integrity/expiry helpers.
 */
object SubscriptionEngine {
    const val CURRENCY_INR = "INR"
    const val DEFAULT_MIN_AMOUNT_PAISE = 100L // ₹1.00 UPI minimum
    const val UNLOCK_CODE_DIGITS = 18
    const val DAY_MILLIS = 86_400_000L

    private val secureRandom = SecureRandom()
    private val inrRegex = Regex("""^\d{1,7}(\.\d{1,2})?$""")
    private val upiRegex = Regex("""^[a-zA-Z0-9._\-]{2,256}@[a-zA-Z]{2,64}$""")

    /**
     * Parses a user-entered rupee string (e.g. "199", "199.50") strictly into integer paise.
     * Returns null if invalid, zero, negative, or malformed.
     */
    fun parseRupeesToPaise(input: String): Long? {
        val cleaned = input.trim().replace(",", "").replace("₹", "").trim()
        if (cleaned.isEmpty() || !inrRegex.matches(cleaned)) return null
        val parts = cleaned.split(".")
        val rupees = parts[0].toLongOrNull() ?: return null
        val paisePart = if (parts.size == 2) {
            parts[1].padEnd(2, '0').take(2).toLongOrNull() ?: return null
        } else 0L
        val total = rupees * 100L + paisePart
        return if (total > 0L) total else null
    }

    fun formatPaiseAsInr(paise: Long, includeDecimalsIfNeeded: Boolean = false): String {
        val abs = kotlin.math.abs(paise)
        val rupees = abs / 100L
        val rem = abs % 100L
        val sign = if (paise < 0) "-" else ""
        val formattedRupees = formatIndianInteger(rupees)
        return if (includeDecimalsIfNeeded || rem != 0L) {
            "$sign₹$formattedRupees.${rem.toString().padStart(2, '0')}"
        } else {
            "$sign₹$formattedRupees"
        }
    }

    fun formatPaisePlainForUpi(paise: Long): String {
        val symbols = DecimalFormatSymbols(Locale.US)
        val df = DecimalFormat("0.00", symbols)
        return df.format(paise / 100.0)
    }

    private fun formatIndianInteger(value: Long): String {
        val s = value.toString()
        if (s.length <= 3) return s
        val last3 = s.takeLast(3)
        val rest = s.dropLast(3)
        val grouped = rest.reversed().chunked(2).joinToString(",").reversed()
        return "$grouped,$last3"
    }

    fun validateUpiId(upiId: String): String? {
        val trimmed = upiId.trim()
        return when {
            trimmed.isBlank() -> "UPI ID is required."
            !upiRegex.matches(trimmed) -> "Enter a valid UPI ID (e.g. 9096333822-1@okbizaxis)."
            else -> null
        }
    }

    private val emailRegex = Regex("""^[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}$""")

    fun isValidEmail(email: String): Boolean {
        val clean = email.trim()
        return clean.isNotBlank() && emailRegex.matches(clean)
    }

    fun validateOrderInputs(
        customerName: String,
        customerPhone: String,
        customerAddress: String,
        customerEmail: String = ""
    ): String? {
        val cleanName = customerName.trim()
        val phoneDigits = customerPhone.filter { it.isDigit() }
        val cleanAddress = customerAddress.trim()
        val cleanEmail = customerEmail.trim()
        return when {
            cleanName.isBlank() -> "Please enter your full name before generating an order."
            cleanName.length < 2 -> "Full name must be at least 2 characters."
            customerPhone.trim().isBlank() -> "Please enter your mobile / WhatsApp number."
            phoneDigits.length < 10 -> "Please enter a valid 10-digit mobile / WhatsApp number."
            cleanEmail.isBlank() -> "Please enter your email address before generating an order."
            !isValidEmail(cleanEmail) -> "Please enter a valid email address (e.g. name@gmail.com)."
            cleanAddress.isBlank() -> "Please enter your full address before generating an order."
            cleanAddress.length < 3 -> "Please enter a valid full address."
            else -> null
        }
    }

    fun validatePricePaise(paise: Long, minAmountPaise: Long = DEFAULT_MIN_AMOUNT_PAISE): String? {
        val floor = maxOf(DEFAULT_MIN_AMOUNT_PAISE, minAmountPaise)
        return when {
            paise <= 0L -> "Price must be greater than ₹0."
            paise < floor -> "Minimum UPI payment amount is ${formatPaiseAsInr(floor)}."
            else -> null
        }
    }

    fun validatePlan(plan: SubscriptionPlanEntity, config: BillingConfigEntity): String? {
        if (plan.name.trim().length < 2) return "Plan name must be at least 2 characters."
        if (!plan.isLifetime && plan.durationDays <= 0) return "Duration must be at least 1 day for non-lifetime plans."
        if (plan.isEnabled) {
            validatePricePaise(plan.basePricePaise, config.minAmountPaise)?.let { return it }
            val breakdown = calculateEffectivePrice(plan, config.promoEnabled, config.minAmountPaise)
            validatePricePaise(breakdown.exactPayablePaise, config.minAmountPaise)?.let {
                return "Discounted/promotional price invalid: $it"
            }
        } else if (plan.basePricePaise < 0L) {
            return "Base price cannot be negative."
        }
        if (plan.discountPercent < 0.0 || plan.discountPercent >= 100.0) {
            return "Discount percentage must be between 0% and 99.99%."
        }
        if (plan.discountAmountPaise < 0L) {
            return "Discount amount cannot be negative."
        }
        return null
    }

    const val DEFAULT_GLOBAL_PROMO_PERCENT = 10.0

    /**
     * Computes exact payable amount for a plan honoring promo toggle, explicit promo price,
     * percentage discount, and flat rupee discount while never going below minimum UPI amount.
     */
    fun calculateEffectivePrice(
        plan: SubscriptionPlanEntity,
        globalPromoEnabled: Boolean,
        minAmountPaise: Long = DEFAULT_MIN_AMOUNT_PAISE
    ): PlanPriceBreakdown {
        val base = plan.basePricePaise.coerceAtLeast(0L)
        val promoApplies = globalPromoEnabled || plan.isPromoActive
        if (!promoApplies) {
            return PlanPriceBreakdown(base, 0L, base, false)
        }
        var candidate = base
        if (plan.promoPricePaise != null && plan.promoPricePaise > 0L && plan.promoPricePaise < base) {
            candidate = plan.promoPricePaise.coerceAtLeast(minAmountPaise)
        } else if (plan.discountPercent > 0.0) {
            val pctDiscount = ((base * plan.discountPercent) / 100.0).roundToLong()
            candidate = (base - pctDiscount).coerceAtLeast(minAmountPaise)
        } else if (plan.discountAmountPaise > 0L) {
            candidate = (base - plan.discountAmountPaise).coerceAtLeast(minAmountPaise)
        } else if (globalPromoEnabled && !plan.isLifetime && base > minAmountPaise) {
            val pctDiscount = ((base * DEFAULT_GLOBAL_PROMO_PERCENT) / 100.0).roundToLong()
            candidate = (base - pctDiscount).coerceAtLeast(minAmountPaise)
        }
        val discount = (base - candidate).coerceAtLeast(0L)
        return PlanPriceBreakdown(
            originalPaise = base,
            discountPaise = discount,
            exactPayablePaise = candidate,
            isPromoApplied = discount > 0L
        )
    }

    /**
     * Builds a standard NPCI BHIM UPI payment URI for dynamic exact-amount QR codes and intents.
     */
    fun buildUpiPaymentUri(
        upiId: String,
        payeeName: String,
        amountPaise: Long,
        orderRef: String,
        note: String
    ): String {
        require(amountPaise >= DEFAULT_MIN_AMOUNT_PAISE) { "UPI amount must be at least ₹1.00" }
        val enc = { s: String -> URLEncoder.encode(s, StandardCharsets.UTF_8.name()).replace("+", "%20") }
        val am = formatPaisePlainForUpi(amountPaise)
        val cleanNote = note.take(60)
        // Note: Do not pass unsigned 'tr' as NPCI/Google Pay rejects unsigned merchant ref with "Request cancelled by <Payee>"
        return "upi://pay?pa=${enc(upiId.trim())}&pn=${enc(payeeName.trim())}&am=$am&cu=INR&tn=${enc(cleanNote)}"
    }

    /**
     * Generates a cryptographically strong unique 18-digit numeric unlock code.
     * First digit is always non-zero (1..9) so it strictly contains 18 significant digits.
     */
    fun generate18DigitUnlockCode(): String {
        val sb = StringBuilder(UNLOCK_CODE_DIGITS)
        sb.append(1 + secureRandom.nextInt(9))
        repeat(UNLOCK_CODE_DIGITS - 1) {
            sb.append(secureRandom.nextInt(10))
        }
        return sb.toString()
    }

    fun sanitizeCodeDigits(raw: String): String = raw.filter { it.isDigit() }

    fun isValid18DigitCode(raw: String): Boolean {
        val digits = sanitizeCodeDigits(raw)
        return digits.length == UNLOCK_CODE_DIGITS
    }

    fun format18DigitCode(raw: String): String {
        val digits = sanitizeCodeDigits(raw).take(UNLOCK_CODE_DIGITS)
        return digits.chunked(6).joinToString("-")
    }

    fun mask18DigitCode(raw: String): String {
        val digits = sanitizeCodeDigits(raw)
        val last4 = digits.takeLast(4).padStart(4, '*')
        return "••••••-••••••-••$last4"
    }

    fun hashActivationCode(rawCode: String): String {
        val digits = sanitizeCodeDigits(rawCode)
        val digest = MessageDigest.getInstance("SHA-256")
        val salted = "medicare_pro_unlock_v1:$digits"
        return digest.digest(salted.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** Constant-time hash comparison to prevent timing side-channel leaks. */
    fun constantTimeHashEquals(hashA: String, hashB: String): Boolean {
        if (hashA.length != hashB.length) return false
        return MessageDigest.isEqual(
            hashA.toByteArray(StandardCharsets.UTF_8),
            hashB.toByteArray(StandardCharsets.UTF_8)
        )
    }

    /**
     * Decoy/honeypot fake 18-digit code hashes.
     * These codes NEVER unlock the app — entering one triggers a security alert
     * and anti-brute-force cooldown lockout.
     */
    private val decoyFakeCodeHashes: Set<String> by lazy {
        listOf(
            "000000000000000000",
            "111111111111111111",
            "222222222222222222",
            "333333333333333333",
            "444444444444444444",
            "555555555555555555",
            "666666666666666666",
            "777777777777777777",
            "888888888888888888",
            "999999999999999999",
            "123456789012345678",
            "123456123456123456",
            "987654321098765432",
            "102938475610293847",
            "112233445566778899",
            "998877665544332211"
        ).map { hashActivationCode(it) }.toSet()
    }

    /** Returns true if input matches a decoy/honeypot fake code or trivial repeated/sequential pattern. */
    fun isDecoyOrFakeCode(rawCode: String): Boolean {
        val digits = sanitizeCodeDigits(rawCode)
        if (digits.length != UNLOCK_CODE_DIGITS) return false
        val hash = hashActivationCode(digits)
        if (decoyFakeCodeHashes.any { constantTimeHashEquals(it, hash) }) return true
        // Repeated single digit or strict ascending/descending run
        if (digits.toSet().size <= 2) return true
        return false
    }

    /** Generates decoy fake activation hashes stored alongside real codes so scraping attempts hit decoys. */
    fun generateDecoyCodeHash(): Pair<String, String> {
        val fakeDigits = generate18DigitUnlockCode()
        return hashActivationCode(fakeDigits) to mask18DigitCode(fakeDigits)
    }

    fun generateOrderRef(nowMillis: Long = System.currentTimeMillis()): String {
        val suffix = 1000 + secureRandom.nextInt(9000)
        val tsPart = (nowMillis / 1000L).toString().takeLast(6)
        return "MCP-$tsPart-$suffix"
    }

    private const val LOGIN_ID_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
    private const val PASS_UPPER = "ABCDEFGHJKLMNPQRSTUVWXYZ"
    private const val PASS_LOWER = "abcdefghjkmnpqrstuvwxyz"
    private const val PASS_DIGITS = "23456789"
    private const val PASS_SYMBOLS = "@#*$%&"

    fun generateUniqueLoginId(): String {
        val sb = StringBuilder("MCP-")
        repeat(6) {
            sb.append(LOGIN_ID_CHARS[secureRandom.nextInt(LOGIN_ID_CHARS.length)])
        }
        return sb.toString()
    }

    fun generateStrongPassword(length: Int = 10): String {
        val pool = PASS_UPPER + PASS_LOWER + PASS_DIGITS + PASS_SYMBOLS
        val chars = mutableListOf(
            PASS_UPPER[secureRandom.nextInt(PASS_UPPER.length)],
            PASS_LOWER[secureRandom.nextInt(PASS_LOWER.length)],
            PASS_DIGITS[secureRandom.nextInt(PASS_DIGITS.length)],
            PASS_SYMBOLS[secureRandom.nextInt(PASS_SYMBOLS.length)]
        )
        while (chars.size < length) {
            chars.add(pool[secureRandom.nextInt(pool.length)])
        }
        chars.shuffle(secureRandom)
        return chars.joinToString("")
    }

    fun generateCredentialSalt(): String {
        val bytes = ByteArray(16)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun hashLoginPassword(salt: String, password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val payload = "medicare_login_v1:$salt:${password.trim()}"
        return digest.digest(payload.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun computeStateIntegrityHash(
        isUnlocked: Boolean,
        orderRef: String,
        isLifetime: Boolean,
        expiresAtMillis: Long,
        boundDeviceId: String
    ): String {
        val payload = "mcp_state_v1|$isUnlocked|$orderRef|$isLifetime|$expiresAtMillis|$boundDeviceId"
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(payload.toByteArray(StandardCharsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    fun verifyStateIntegrity(state: AppSubscriptionStateEntity): Boolean {
        if (!state.isUnlocked) return true
        if (state.integrityHash.isBlank()) return false
        val expected = computeStateIntegrityHash(
            isUnlocked = state.isUnlocked,
            orderRef = state.activeOrderRef,
            isLifetime = state.isLifetime,
            expiresAtMillis = state.expiresAtMillis,
            boundDeviceId = state.boundDeviceId
        )
        return expected == state.integrityHash
    }

    fun isSubscriptionActive(
        state: AppSubscriptionStateEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (state == null || !state.isUnlocked) return false
        if (!verifyStateIntegrity(state)) return false
        if (state.isLifetime) return true
        return state.expiresAtMillis > nowMillis
    }

    fun remainingDays(
        state: AppSubscriptionStateEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        if (state == null || !state.isUnlocked || state.isLifetime) return Int.MAX_VALUE
        val diff = state.expiresAtMillis - nowMillis
        return if (diff <= 0L) 0 else ((diff + DAY_MILLIS - 1L) / DAY_MILLIS).toInt()
    }

    /** Formats exact remaining subscription time with days, hours, minutes (and seconds under 1 day). */
    fun formatRemainingTime(
        state: AppSubscriptionStateEntity?,
        nowMillis: Long = System.currentTimeMillis()
    ): String {
        if (state == null || !state.isUnlocked) return "Locked"
        if (state.isLifetime) return "Lifetime Access (No Expiry)"
        val diff = state.expiresAtMillis - nowMillis
        if (diff <= 0L) return "Expired"
        val totalSeconds = diff / 1000L
        val days = totalSeconds / 86_400L
        val hours = (totalSeconds % 86_400L) / 3_600L
        val minutes = (totalSeconds % 3_600L) / 60L
        val seconds = totalSeconds % 60L
        return if (days > 0L) {
            "${days}d ${hours}h ${minutes}m left"
        } else {
            "${hours}h ${minutes}m ${seconds.toString().padStart(2, '0')}s left"
        }
    }

    val INCOMING_ORDER_STATUSES: Set<String> = setOf("PENDING_PAYMENT", "AWAITING_VERIFICATION")

    fun isIncomingOrderStatus(status: String?): Boolean =
        status?.trim()?.uppercase(Locale.US) in INCOMING_ORDER_STATUSES

    /** Statuses that remain visible in the Owner Admin approval banner until the 18-digit code is issued or denied. */
    val ADMIN_APPROVAL_QUEUE_STATUSES: Set<String> = setOf("PENDING_PAYMENT", "CONFIRMED_FOR_PAYMENT", "AWAITING_VERIFICATION")

    fun isAwaitingAdminApprovalAction(status: String?): Boolean =
        status?.trim()?.uppercase(Locale.US) in ADMIN_APPROVAL_QUEUE_STATUSES

    /** Returns the lowest-tier (shortest duration, then lowest price) enabled non-lifetime plan from [plans]. */
    fun findMinimumPlan(plans: List<SubscriptionPlanEntity>): SubscriptionPlanEntity? {
        val enabled = plans.filter { it.isEnabled }
        if (enabled.isEmpty()) return null
        val sorted = enabled.sortedWith(
            compareBy<SubscriptionPlanEntity>(
                { if (it.isLifetime) Int.MAX_VALUE else it.durationDays },
                { it.basePricePaise }
            )
        )
        return sorted.firstOrNull { !it.isLifetime } ?: sorted.firstOrNull()
    }

    /** Returns true when the buyer holds the minimum paid plan and <= [thresholdDays] days remain. */
    fun isOnMinimumPlanExpiringSoon(
        state: AppSubscriptionStateEntity?,
        plans: List<SubscriptionPlanEntity>,
        nowMillis: Long = System.currentTimeMillis(),
        thresholdDays: Long = 3L
    ): Boolean {
        if (state == null || !state.isUnlocked || state.isFreeTrial || state.isLifetime) return false
        val minPlan = findMinimumPlan(plans) ?: return false
        val onMinPlan = state.activePlanCode.equals(minPlan.planCode, ignoreCase = true) ||
            state.activePlanName.equals(minPlan.name, ignoreCase = true)
        if (!onMinPlan) return false
        val remainingMillis = state.expiresAtMillis - nowMillis
        return remainingMillis in 1L..(thresholdDays * DAY_MILLIS)
    }

    /** Returns all enabled plans strictly higher than the minimum plan, ordered ascending by tier. */
    fun nextUpgradePlansAfterMinimum(plans: List<SubscriptionPlanEntity>): List<SubscriptionPlanEntity> {
        val enabled = plans.filter { it.isEnabled }
        val minPlan = findMinimumPlan(enabled) ?: return emptyList()
        return enabled
            .filter { plan ->
                !plan.planCode.equals(minPlan.planCode, ignoreCase = true) &&
                    (plan.isLifetime || plan.durationDays > minPlan.durationDays || plan.basePricePaise > minPlan.basePricePaise)
            }
            .sortedWith(
                compareBy<SubscriptionPlanEntity>(
                    { if (it.isLifetime) Int.MAX_VALUE else it.durationDays },
                    { it.basePricePaise }
                )
            )
    }

    fun defaultSeedPlans(now: Long = System.currentTimeMillis()): List<SubscriptionPlanEntity> = listOf(
        SubscriptionPlanEntity(
            planCode = "MONTHLY_30D",
            name = "30 Days Plan",
            description = "Full access to MediCare Pro for 30 days with auto-renew reminders",
            durationDays = 30,
            isLifetime = false,
            basePricePaise = 19900L,
            isEnabled = true,
            isRecurringAllowed = true,
            sortOrder = 1,
            createdAt = now,
            updatedAt = now
        ),
        SubscriptionPlanEntity(
            planCode = "QUARTERLY_3M",
            name = "3 Months Plan",
            description = "Full access for 90 days — save compared to monthly billing",
            durationDays = 90,
            isLifetime = false,
            basePricePaise = 49900L,
            isEnabled = true,
            isRecurringAllowed = true,
            sortOrder = 2,
            createdAt = now,
            updatedAt = now
        ),
        SubscriptionPlanEntity(
            planCode = "HALF_YEARLY_6M",
            name = "6 Months Plan",
            description = "Full access for 180 days with recurring renewal tracking",
            durationDays = 180,
            isLifetime = false,
            basePricePaise = 129900L,
            isEnabled = true,
            isRecurringAllowed = true,
            sortOrder = 3,
            createdAt = now,
            updatedAt = now
        ),
        SubscriptionPlanEntity(
            planCode = "YEARLY_1Y",
            name = "1 Year Plan",
            description = "Best recurring value — 365 days full pharmacy & multi-branch suite",
            durationDays = 365,
            isLifetime = false,
            basePricePaise = 199900L,
            isEnabled = true,
            isRecurringAllowed = true,
            sortOrder = 4,
            createdAt = now,
            updatedAt = now
        ),
        SubscriptionPlanEntity(
            planCode = "LIFETIME",
            name = "Lifetime App Unlock",
            description = "One-time payment for permanent unlimited app unlock",
            durationDays = 0,
            isLifetime = true,
            basePricePaise = 1999900L,
            isEnabled = true,
            isRecurringAllowed = false,
            sortOrder = 5,
            createdAt = now,
            updatedAt = now
        ),
        SubscriptionPlanEntity(
            planCode = "WEEKLY_7D",
            name = "Weekly Plan (Disabled)",
            description = "Optional 7-day plan — set a valid price >= ₹1 before enabling",
            durationDays = 7,
            isLifetime = false,
            basePricePaise = 0L,
            isEnabled = false,
            isRecurringAllowed = true,
            sortOrder = 6,
            createdAt = now,
            updatedAt = now
        )
    )
}

sealed interface BuyerVerificationOutcome {
    object Idle : BuyerVerificationOutcome
    object Checking : BuyerVerificationOutcome
    data class Valid(
        val planName: String,
        val isLifetime: Boolean,
        val expiresAtMillis: Long,
        val message: String
    ) : BuyerVerificationOutcome

    data class Denied(
        val reason: String,
        val detail: String,
        val canRetry: Boolean = true,
        val canPurchasePlan: Boolean = false
    ) : BuyerVerificationOutcome

    data class NoLicenseYet(
        val email: String,
        val message: String
    ) : BuyerVerificationOutcome

    data class NeedsCloudAuth(
        val message: String
    ) : BuyerVerificationOutcome

    data class Offline(
        val message: String
    ) : BuyerVerificationOutcome
}

