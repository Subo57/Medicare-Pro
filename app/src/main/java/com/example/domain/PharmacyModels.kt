package com.example.domain

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class AppLanguage(val code: String, val nativeName: String, val shortLabel: String) {
    ENGLISH("EN", "English", "EN"),
    MARATHI("MR", "मराठी", "मर"),
    HINDI("HI", "हिन्दी", "हिं");

    companion object {
        fun fromCode(code: String): AppLanguage =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) } ?: ENGLISH
    }
}

enum class ExpiryBucket(val label: String, val shortLabel: String, val maxDays: Int) {
    EXPIRED("Expired", "Expired", -1),
    DAYS_30("≤ 30 Days", "30d", 30),
    DAYS_60("31–60 Days", "60d", 60),
    DAYS_90("61–90 Days", "90d", 90),
    DAYS_180("91–180 Days", "180d", 180),
    SAFE("Safe (>180d)", "Safe", Int.MAX_VALUE)
}

enum class StockStatus {
    OUT_OF_STOCK,
    LOW_STOCK,
    IN_STOCK
}

object PharmacyFormatters {
    private val indianLocale = Locale("en", "IN")

    private val inrNoDecimals: ThreadLocal<NumberFormat> = object : ThreadLocal<NumberFormat>() {
        override fun initialValue(): NumberFormat =
            NumberFormat.getCurrencyInstance(indianLocale).apply {
                maximumFractionDigits = 0
                minimumFractionDigits = 0
            }
    }

    private val inrWithDecimals: ThreadLocal<NumberFormat> = object : ThreadLocal<NumberFormat>() {
        override fun initialValue(): NumberFormat =
            NumberFormat.getCurrencyInstance(indianLocale).apply {
                maximumFractionDigits = 2
                minimumFractionDigits = 2
            }
    }

    private val dateFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM yyyy", Locale.ENGLISH)
    }

    private val monthYearFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("MM/yy", Locale.ENGLISH)
    }

    private val dateTimeFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH)
    }

    private val editableDateFmt: ThreadLocal<SimpleDateFormat> = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat = SimpleDateFormat("dd/MM/yyyy", Locale.ENGLISH)
    }

    @Volatile private var cachedStartOfToday: Long = 0L
    @Volatile private var cachedEndOfToday: Long = 0L
    @Volatile private var cachedTzOffset: Int = Int.MIN_VALUE

    fun formatInr(amount: Double, showDecimals: Boolean = false): String {
        val formatter = if (showDecimals) inrWithDecimals.get() else inrNoDecimals.get()
        return formatter!!.format(amount)
    }

    fun formatInrCompact(amount: Double): String {
        return when {
            amount >= 10_000_000 -> String.format(indianLocale, "₹%.2fCr", amount / 10_000_000)
            amount >= 100_000 -> String.format(indianLocale, "₹%.2fL", amount / 100_000)
            amount >= 1_000 -> String.format(indianLocale, "₹%.1fK", amount / 1_000)
            else -> formatInr(amount, showDecimals = false)
        }
    }

    fun formatDate(millis: Long): String {
        if (millis <= 0L) return "—"
        return dateFmt.get()!!.format(Date(millis))
    }

    fun formatMonthYear(millis: Long): String {
        if (millis <= 0L) return "—"
        return monthYearFmt.get()!!.format(Date(millis))
    }

    fun formatDateTime(millis: Long): String {
        if (millis <= 0L) return "—"
        return dateTimeFmt.get()!!.format(Date(millis))
    }

    fun daysUntil(targetMillis: Long): Int {
        val today = startOfTodayMillis()
        val diff = targetMillis - today
        return TimeUnit.MILLISECONDS.toDays(diff).toInt()
    }

    fun startOfTodayMillis(): Long {
        val now = System.currentTimeMillis()
        val tzOffset = java.util.TimeZone.getDefault().getOffset(now)
        val start = cachedStartOfToday
        val end = cachedEndOfToday
        if (start > 0L && now in start until end && tzOffset == cachedTzOffset) {
            return start
        }
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val computedStart = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        cachedStartOfToday = computedStart
        cachedEndOfToday = cal.timeInMillis
        cachedTzOffset = tzOffset
        return computedStart
    }

    fun expiryBucketFor(expiryMillis: Long): ExpiryBucket {
        return expiryBucketForDays(daysUntil(expiryMillis))
    }

    fun expiryBucketForDays(days: Int): ExpiryBucket {
        return when {
            days < 0 -> ExpiryBucket.EXPIRED
            days <= 30 -> ExpiryBucket.DAYS_30
            days <= 60 -> ExpiryBucket.DAYS_60
            days <= 90 -> ExpiryBucket.DAYS_90
            days <= 180 -> ExpiryBucket.DAYS_180
            else -> ExpiryBucket.SAFE
        }
    }

    fun parseMonthYearToMillis(input: String): Long? {
        val cleaned = input.trim()
        val formats = listOf("dd/MM/yyyy", "MM/yyyy", "MM/yy", "yyyy-MM-dd", "dd-MM-yyyy")
        for (pattern in formats) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = false }
                val parsed = sdf.parse(cleaned) ?: continue
                if (pattern == "MM/yyyy" || pattern == "MM/yy") {
                    val cal = Calendar.getInstance().apply {
                        time = parsed
                        set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                    }
                    return cal.timeInMillis
                }
                return parsed.time
            } catch (_: Exception) {
                // try next pattern
            }
        }
        return null
    }

    fun formatEditableDate(millis: Long): String {
        if (millis <= 0L) return ""
        return editableDateFmt.get()!!.format(Date(millis))
    }
}

object PharmacyConstants {
    val CATEGORIES = listOf(
        "Tablets",
        "Capsules",
        "Syrups",
        "Injections",
        "Ointments",
        "Drops",
        "Antibiotics",
        "Cardiology",
        "Diabetes",
        "Paediatric",
        "OTC & Wellness",
        "Surgical"
    )

    val DOSAGE_FORMS = listOf(
        "Tablet", "Capsule", "Syrup", "Injection", "Gel", "Cream",
        "Eye Drops", "Oral Suspension", "Inhaler", "Powder", "Patch", "Other"
    )

    val GST_SLABS = listOf(0.0, 5.0, 12.0, 18.0, 28.0)

    val SCHEDULE_TYPES = listOf("OTC", "H", "H1", "X")

    val ADJUSTMENT_REASONS = listOf(
        "New stock received",
        "Physical count correction",
        "Damaged in storage",
        "Expired stock disposal",
        "Returned to supplier",
        "Customer return (resellable)",
        "Sample / internal use"
    )

    val INDIAN_STATES = listOf(
        "Maharashtra", "Karnataka", "Gujarat", "Delhi", "Tamil Nadu",
        "Uttar Pradesh", "Rajasthan", "West Bengal", "Telangana",
        "Kerala", "Madhya Pradesh", "Punjab", "Haryana", "Other"
    )
}
