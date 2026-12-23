package com.example.domain

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

enum class PricingMode {
    INCLUSIVE,
    EXCLUSIVE
}

enum class PaymentMode(val label: String) {
    CASH("Cash"),
    UPI("UPI"),
    DEBIT_CARD("Debit Card"),
    CREDIT_CARD("Credit Card"),
    BANK_TRANSFER("Bank Transfer"),
    CREDIT("Credit / Pay Later")
}

enum class InvoiceTemplate(val label: String) {
    TAX_INVOICE_A4("Classic Tax Invoice (A4)"),
    MODERN_A4("Modern Clean (A4)"),
    THERMAL_80MM("Thermal Receipt (80mm)")
}

enum class ReturnCondition(val label: String) {
    RESELLABLE("Resellable"),
    DAMAGED("Damaged"),
    EXPIRED("Expired")
}

data class CartLineInput(
    val medicineId: Long,
    val batchId: Long,
    val medicineName: String,
    val genericName: String,
    val hsnCode: String,
    val batchNumber: String,
    val expiryDateMillis: Long,
    val availableStock: Int,
    val quantity: Int,
    val mrp: BigDecimal,
    val originalSellingPrice: BigDecimal,
    val sellingPrice: BigDecimal,
    val priceOverrideReason: String? = null,
    val discountPercent: BigDecimal = BigDecimal.ZERO,
    val gstPercent: BigDecimal
)

data class CalculatedLine(
    val input: CartLineInput,
    val grossBeforeDiscount: BigDecimal,
    val itemDiscountAmount: BigDecimal,
    val invoiceDiscountShare: BigDecimal,
    val totalDiscountAmount: BigDecimal,
    val taxableValue: BigDecimal,
    val cgstRate: BigDecimal,
    val cgstAmount: BigDecimal,
    val sgstRate: BigDecimal,
    val sgstAmount: BigDecimal,
    val igstRate: BigDecimal,
    val igstAmount: BigDecimal,
    val taxAmount: BigDecimal,
    val lineTotal: BigDecimal
) {
    val lineTotalPaise: Long get() = GstEngine.toPaise(lineTotal)
    val taxablePaise: Long get() = GstEngine.toPaise(taxableValue)
    val discountPaise: Long get() = GstEngine.toPaise(totalDiscountAmount)
    val cgstPaise: Long get() = GstEngine.toPaise(cgstAmount)
    val sgstPaise: Long get() = GstEngine.toPaise(sgstAmount)
    val igstPaise: Long get() = GstEngine.toPaise(igstAmount)
}

data class TaxSummaryGroup(
    val hsnCode: String,
    val gstPercent: BigDecimal,
    val taxableAmount: BigDecimal,
    val cgstAmount: BigDecimal,
    val sgstAmount: BigDecimal,
    val igstAmount: BigDecimal,
    val totalTax: BigDecimal
)

data class GstInvoiceCalculation(
    val lines: List<CalculatedLine>,
    val taxGroups: List<TaxSummaryGroup>,
    val isInterState: Boolean,
    val pricingMode: PricingMode,
    val totalItems: Int,
    val totalQuantity: Int,
    val grossSubtotal: BigDecimal,
    val itemDiscountTotal: BigDecimal,
    val invoiceDiscountPercent: BigDecimal,
    val invoiceDiscountTotal: BigDecimal,
    val taxableSubtotal: BigDecimal,
    val cgstTotal: BigDecimal,
    val sgstTotal: BigDecimal,
    val igstTotal: BigDecimal,
    val taxTotal: BigDecimal,
    val preRoundTotal: BigDecimal,
    val roundOff: BigDecimal,
    val grandTotal: BigDecimal
) {
    val taxableSubtotalPaise: Long get() = GstEngine.toPaise(taxableSubtotal)
    val itemDiscountTotalPaise: Long get() = GstEngine.toPaise(itemDiscountTotal)
    val invoiceDiscountPaise: Long get() = GstEngine.toPaise(invoiceDiscountTotal)
    val cgstTotalPaise: Long get() = GstEngine.toPaise(cgstTotal)
    val sgstTotalPaise: Long get() = GstEngine.toPaise(sgstTotal)
    val igstTotalPaise: Long get() = GstEngine.toPaise(igstTotal)
    val taxTotalPaise: Long get() = GstEngine.toPaise(taxTotal)
    val preRoundTotalPaise: Long get() = GstEngine.toPaise(preRoundTotal)
    val roundOffPaise: Long get() = GstEngine.toPaise(roundOff)
    val grandTotalPaise: Long get() = GstEngine.toPaise(grandTotal)
}

/**
 * Pure BigDecimal Indian GST calculation engine.
 * Supports:
 * - CGST + SGST (intra-state) and IGST (inter-state)
 * - GST-Inclusive and GST-Exclusive pricing
 * - Multiple GST slabs (0%, 5%, 12%, 18%, 28%)
 * - Item-level and proportional invoice-level discounts
 * - Indian rupee round-off to nearest whole rupee
 * Zero floating-point arithmetic is used in any monetary path.
 */
object GstEngine {
    private val HUNDRED = BigDecimal("100")
    private val TWO = BigDecimal("2")
    private val ONE = BigDecimal.ONE
    private val SCALE_INTERMEDIATE = 6
    private val SCALE_CURRENCY = 2
    private val RM = RoundingMode.HALF_UP

    fun toPaise(amount: BigDecimal): Long =
        amount.setScale(SCALE_CURRENCY, RM).movePointRight(2).longValueExact()

    fun fromPaise(paise: Long): BigDecimal =
        BigDecimal.valueOf(paise, 2)

    private val indianLocale = Locale("en", "IN")
    private val inrWithDecimals: ThreadLocal<NumberFormat> = object : ThreadLocal<NumberFormat>() {
        override fun initialValue(): NumberFormat =
            NumberFormat.getCurrencyInstance(indianLocale).apply {
                maximumFractionDigits = 2
                minimumFractionDigits = 2
            }
    }
    private val inrNoDecimals: ThreadLocal<NumberFormat> = object : ThreadLocal<NumberFormat>() {
        override fun initialValue(): NumberFormat =
            NumberFormat.getCurrencyInstance(indianLocale).apply {
                maximumFractionDigits = 0
                minimumFractionDigits = 0
            }
    }

    fun formatPaise(paise: Long, showDecimals: Boolean = true): String {
        val bd = fromPaise(paise)
        val formatter = if (showDecimals) inrWithDecimals.get() else inrNoDecimals.get()
        return formatter!!.format(bd)
    }

    fun formatBigDecimalInr(amount: BigDecimal, showDecimals: Boolean = true): String {
        val formatter = if (showDecimals) inrWithDecimals.get() else inrNoDecimals.get()
        return formatter!!.format(amount.setScale(SCALE_CURRENCY, RM))
    }

    fun isInterStateSupply(pharmacyState: String, placeOfSupply: String): Boolean {
        val a = pharmacyState.trim()
        val b = placeOfSupply.trim()
        if (a.isEmpty() || b.isEmpty()) return false
        return !a.equals(b, ignoreCase = true)
    }

    fun calculateInvoice(
        items: List<CartLineInput>,
        pharmacyState: String,
        placeOfSupply: String,
        pricingMode: PricingMode,
        invoiceDiscountPercent: BigDecimal = BigDecimal.ZERO
    ): GstInvoiceCalculation {
        val isInterState = isInterStateSupply(pharmacyState, placeOfSupply)
        val safeInvDiscPct = invoiceDiscountPercent
            .coerceAtLeast(BigDecimal.ZERO)
            .coerceAtMost(HUNDRED)

        if (items.isEmpty()) {
            val zero = BigDecimal.ZERO.setScale(SCALE_CURRENCY, RM)
            return GstInvoiceCalculation(
                lines = emptyList(),
                taxGroups = emptyList(),
                isInterState = isInterState,
                pricingMode = pricingMode,
                totalItems = 0,
                totalQuantity = 0,
                grossSubtotal = zero,
                itemDiscountTotal = zero,
                invoiceDiscountPercent = safeInvDiscPct,
                invoiceDiscountTotal = zero,
                taxableSubtotal = zero,
                cgstTotal = zero,
                sgstTotal = zero,
                igstTotal = zero,
                taxTotal = zero,
                preRoundTotal = zero,
                roundOff = zero,
                grandTotal = zero
            )
        }

        data class Intermediate(
            val input: CartLineInput,
            val gross: BigDecimal,
            val itemDisc: BigDecimal,
            val afterItemDisc: BigDecimal
        )

        val intermediates = items.map { item ->
            val qty = BigDecimal.valueOf(item.quantity.toLong())
            val gross = item.sellingPrice.multiply(qty).setScale(SCALE_INTERMEDIATE, RM)
            val discPct = item.discountPercent.coerceAtLeast(BigDecimal.ZERO).coerceAtMost(HUNDRED)
            val itemDisc = gross.multiply(discPct).divide(HUNDRED, SCALE_INTERMEDIATE, RM)
            val afterItemDisc = gross.subtract(itemDisc).max(BigDecimal.ZERO)
            Intermediate(item, gross, itemDisc, afterItemDisc)
        }

        val totalAfterItemDisc = intermediates.fold(BigDecimal.ZERO) { acc, it -> acc.add(it.afterItemDisc) }
        val totalInvoiceDiscTarget = totalAfterItemDisc
            .multiply(safeInvDiscPct)
            .divide(HUNDRED, SCALE_CURRENCY, RM)

        var distributedInvDisc = BigDecimal.ZERO
        val calculatedLines = intermediates.mapIndexed { idx, inter ->
            val invShare = if (totalAfterItemDisc.compareTo(BigDecimal.ZERO) == 0 || safeInvDiscPct.compareTo(BigDecimal.ZERO) == 0) {
                BigDecimal.ZERO.setScale(SCALE_CURRENCY, RM)
            } else if (idx == intermediates.lastIndex) {
                totalInvoiceDiscTarget.subtract(distributedInvDisc).max(BigDecimal.ZERO).setScale(SCALE_CURRENCY, RM)
            } else {
                val share = totalInvoiceDiscTarget
                    .multiply(inter.afterItemDisc)
                    .divide(totalAfterItemDisc, SCALE_CURRENCY, RM)
                distributedInvDisc = distributedInvDisc.add(share)
                share
            }

            val netAfterAllDiscounts = inter.afterItemDisc
                .subtract(invShare)
                .max(BigDecimal.ZERO)

            val gstRate = inter.input.gstPercent.coerceAtLeast(BigDecimal.ZERO)
            val halfRate = gstRate.divide(TWO, SCALE_INTERMEDIATE, RM)

            val taxableValue: BigDecimal
            val taxAmount: BigDecimal
            val lineTotal: BigDecimal

            if (pricingMode == PricingMode.INCLUSIVE) {
                // netAfterAllDiscounts already includes GST: taxable = net / (1 + rate/100)
                val divisor = ONE.add(gstRate.divide(HUNDRED, SCALE_INTERMEDIATE, RM))
                taxableValue = netAfterAllDiscounts.divide(divisor, SCALE_CURRENCY, RM)
                lineTotal = netAfterAllDiscounts.setScale(SCALE_CURRENCY, RM)
                taxAmount = lineTotal.subtract(taxableValue).setScale(SCALE_CURRENCY, RM)
            } else {
                // GST-Exclusive: taxable = netAfterAllDiscounts, tax added on top
                taxableValue = netAfterAllDiscounts.setScale(SCALE_CURRENCY, RM)
                taxAmount = taxableValue.multiply(gstRate).divide(HUNDRED, SCALE_CURRENCY, RM)
                lineTotal = taxableValue.add(taxAmount).setScale(SCALE_CURRENCY, RM)
            }

            val cgstAmt: BigDecimal
            val sgstAmt: BigDecimal
            val igstAmt: BigDecimal
            val cgstRate: BigDecimal
            val sgstRate: BigDecimal
            val igstRate: BigDecimal

            if (isInterState) {
                cgstRate = BigDecimal.ZERO
                sgstRate = BigDecimal.ZERO
                igstRate = gstRate
                cgstAmt = BigDecimal.ZERO.setScale(SCALE_CURRENCY, RM)
                sgstAmt = BigDecimal.ZERO.setScale(SCALE_CURRENCY, RM)
                igstAmt = taxAmount
            } else {
                cgstRate = halfRate
                sgstRate = halfRate
                igstRate = BigDecimal.ZERO
                // Split tax cleanly so cgst + sgst == taxAmount even on odd paise
                cgstAmt = taxAmount.divide(TWO, SCALE_CURRENCY, RoundingMode.HALF_DOWN)
                sgstAmt = taxAmount.subtract(cgstAmt).setScale(SCALE_CURRENCY, RM)
                igstAmt = BigDecimal.ZERO.setScale(SCALE_CURRENCY, RM)
            }

            val itemDiscRounded = inter.itemDisc.setScale(SCALE_CURRENCY, RM)

            CalculatedLine(
                input = inter.input,
                grossBeforeDiscount = inter.gross.setScale(SCALE_CURRENCY, RM),
                itemDiscountAmount = itemDiscRounded,
                invoiceDiscountShare = invShare,
                totalDiscountAmount = itemDiscRounded.add(invShare).setScale(SCALE_CURRENCY, RM),
                taxableValue = taxableValue,
                cgstRate = cgstRate.stripTrailingZeros(),
                cgstAmount = cgstAmt,
                sgstRate = sgstRate.stripTrailingZeros(),
                sgstAmount = sgstAmt,
                igstRate = igstRate.stripTrailingZeros(),
                igstAmount = igstAmt,
                taxAmount = taxAmount,
                lineTotal = lineTotal
            )
        }

        val taxGroups = calculatedLines
            .groupBy { it.input.hsnCode.ifBlank { "3004" } to it.input.gstPercent.stripTrailingZeros() }
            .map { (key, groupLines) ->
                val taxableSum = groupLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.taxableValue) }.setScale(SCALE_CURRENCY, RM)
                val cgstSum = groupLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.cgstAmount) }.setScale(SCALE_CURRENCY, RM)
                val sgstSum = groupLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.sgstAmount) }.setScale(SCALE_CURRENCY, RM)
                val igstSum = groupLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.igstAmount) }.setScale(SCALE_CURRENCY, RM)
                TaxSummaryGroup(
                    hsnCode = key.first,
                    gstPercent = key.second,
                    taxableAmount = taxableSum,
                    cgstAmount = cgstSum,
                    sgstAmount = sgstSum,
                    igstAmount = igstSum,
                    totalTax = cgstSum.add(sgstSum).add(igstSum).setScale(SCALE_CURRENCY, RM)
                )
            }
            .sortedWith(compareBy({ it.gstPercent }, { it.hsnCode }))

        val grossSub = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.grossBeforeDiscount) }.setScale(SCALE_CURRENCY, RM)
        val itemDiscTotal = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.itemDiscountAmount) }.setScale(SCALE_CURRENCY, RM)
        val invDiscTotal = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.invoiceDiscountShare) }.setScale(SCALE_CURRENCY, RM)
        val taxableSub = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.taxableValue) }.setScale(SCALE_CURRENCY, RM)
        val cgstTotal = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.cgstAmount) }.setScale(SCALE_CURRENCY, RM)
        val sgstTotal = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.sgstAmount) }.setScale(SCALE_CURRENCY, RM)
        val igstTotal = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.igstAmount) }.setScale(SCALE_CURRENCY, RM)
        val taxTotal = cgstTotal.add(sgstTotal).add(igstTotal).setScale(SCALE_CURRENCY, RM)
        val preRound = calculatedLines.fold(BigDecimal.ZERO) { a, l -> a.add(l.lineTotal) }.setScale(SCALE_CURRENCY, RM)
        val roundedTotal = preRound.setScale(0, RM).setScale(SCALE_CURRENCY, RM)
        val roundOff = roundedTotal.subtract(preRound).setScale(SCALE_CURRENCY, RM)

        return GstInvoiceCalculation(
            lines = calculatedLines,
            taxGroups = taxGroups,
            isInterState = isInterState,
            pricingMode = pricingMode,
            totalItems = calculatedLines.size,
            totalQuantity = calculatedLines.sumOf { it.input.quantity },
            grossSubtotal = grossSub,
            itemDiscountTotal = itemDiscTotal,
            invoiceDiscountPercent = safeInvDiscPct,
            invoiceDiscountTotal = invDiscTotal,
            taxableSubtotal = taxableSub,
            cgstTotal = cgstTotal,
            sgstTotal = sgstTotal,
            igstTotal = igstTotal,
            taxTotal = taxTotal,
            preRoundTotal = preRound,
            roundOff = roundOff,
            grandTotal = roundedTotal
        )
    }

    /**
     * Proportional return refund calculation in exact paise for a given line item.
     */
    fun calculateReturnRefundPaise(lineTotalPaise: Long, originalQty: Int, returnQty: Int): Long {
        if (originalQty <= 0 || returnQty <= 0) return 0L
        val unitTotal = BigDecimal.valueOf(lineTotalPaise)
            .multiply(BigDecimal.valueOf(returnQty.toLong()))
            .divide(BigDecimal.valueOf(originalQty.toLong()), 0, RM)
        return unitTotal.longValueExact()
    }
}

object AmountInWords {
    private val units = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val tens = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    fun toIndianWords(paise: Long): String {
        val absPaise = kotlin.math.abs(paise)
        val rupees = absPaise / 100
        val remPaise = (absPaise % 100).toInt()
        if (rupees == 0L && remPaise == 0) return "Rupees Zero Only"
        val rupeePart = if (rupees > 0) "Rupees ${convertNumber(rupees)}" else ""
        val paisePart = if (remPaise > 0) "${convertBelowThousand(remPaise)} Paise" else ""
        return when {
            rupeePart.isNotEmpty() && paisePart.isNotEmpty() -> "$rupeePart and $paisePart Only"
            rupeePart.isNotEmpty() -> "$rupeePart Only"
            else -> "$paisePart Only"
        }.trim()
    }

    private fun convertNumber(n: Long): String {
        val parts = mutableListOf<String>()
        var rem = n
        val crore = rem / 10_000_000
        if (crore > 0) {
            parts.add("${convertNumber(crore)} Crore")
            rem %= 10_000_000
        }
        val lakh = rem / 100_000
        if (lakh > 0) {
            parts.add("${convertBelowThousand(lakh.toInt())} Lakh")
            rem %= 100_000
        }
        val thousand = rem / 1_000
        if (thousand > 0) {
            parts.add("${convertBelowThousand(thousand.toInt())} Thousand")
            rem %= 1_000
        }
        if (rem > 0) {
            parts.add(convertBelowThousand(rem.toInt()))
        }
        return parts.joinToString(" ")
    }

    private fun convertBelowThousand(n: Int): String {
        val parts = mutableListOf<String>()
        val hundred = n / 100
        val rem = n % 100
        if (hundred > 0) parts.add("${units[hundred]} Hundred")
        if (rem > 0) {
            if (rem < 20) {
                parts.add(units[rem])
            } else {
                val t = tens[rem / 10]
                val u = units[rem % 10]
                parts.add(if (u.isNotEmpty()) "$t $u" else t)
            }
        }
        return parts.joinToString(" ")
    }
}
