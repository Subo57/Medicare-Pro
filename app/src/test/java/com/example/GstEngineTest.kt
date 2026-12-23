package com.example

import com.example.domain.AmountInWords
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.PricingMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal

class GstEngineTest {

    private fun line(
        id: Long,
        price: String,
        qty: Int,
        gst: String,
        disc: String = "0",
        hsn: String = "3004"
    ) = CartLineInput(
        medicineId = id,
        batchId = id * 10,
        medicineName = "Med $id",
        genericName = "Salt $id",
        hsnCode = hsn,
        batchNumber = "B$id",
        expiryDateMillis = System.currentTimeMillis() + 86_400_000L * 180,
        availableStock = 100,
        quantity = qty,
        mrp = BigDecimal(price),
        originalSellingPrice = BigDecimal(price),
        sellingPrice = BigDecimal(price),
        discountPercent = BigDecimal(disc),
        gstPercent = BigDecimal(gst)
    )

    @Test
    fun `intra state GST exclusive splits CGST and SGST evenly`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(line(1, "100.00", 2, "12")),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.EXCLUSIVE
        )
        assertFalse(calc.isInterState)
        assertEquals(BigDecimal("200.00"), calc.taxableSubtotal)
        assertEquals(BigDecimal("12.00"), calc.cgstTotal)
        assertEquals(BigDecimal("12.00"), calc.sgstTotal)
        assertEquals(BigDecimal("0.00"), calc.igstTotal)
        assertEquals(BigDecimal("224.00"), calc.grandTotal)
    }

    @Test
    fun `inter state supply applies IGST only`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(line(1, "100.00", 2, "18")),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Gujarat",
            pricingMode = PricingMode.EXCLUSIVE
        )
        assertTrue(calc.isInterState)
        assertEquals(BigDecimal("0.00"), calc.cgstTotal)
        assertEquals(BigDecimal("0.00"), calc.sgstTotal)
        assertEquals(BigDecimal("36.00"), calc.igstTotal)
        assertEquals(BigDecimal("236.00"), calc.grandTotal)
    }

    @Test
    fun `GST inclusive extracts taxable value accurately`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(line(1, "112.00", 1, "12")),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.INCLUSIVE
        )
        assertEquals(BigDecimal("100.00"), calc.taxableSubtotal)
        assertEquals(BigDecimal("6.00"), calc.cgstTotal)
        assertEquals(BigDecimal("6.00"), calc.sgstTotal)
        assertEquals(BigDecimal("112.00"), calc.grandTotal)
    }

    @Test
    fun `multiple GST slabs group separately in tax summary`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(
                line(1, "100.00", 1, "5", hsn = "30041"),
                line(2, "200.00", 1, "12", hsn = "30042"),
                line(3, "100.00", 1, "18", hsn = "30043")
            ),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.EXCLUSIVE
        )
        assertEquals(3, calc.taxGroups.size)
        assertEquals(BigDecimal("400.00"), calc.taxableSubtotal)
        // Tax = 5 + 24 + 18 = 47
        assertEquals(BigDecimal("47.00"), calc.taxTotal)
        assertEquals(BigDecimal("447.00"), calc.grandTotal)
    }

    @Test
    fun `item discount and invoice discount calculate with round off`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(line(1, "100.00", 1, "12", disc = "10")),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.EXCLUSIVE,
            invoiceDiscountPercent = BigDecimal("5")
        )
        // 100 - 10% = 90; 90 - 5% = 85.50; tax 12% = 10.26; total = 95.76 -> rounds to 96.00 (+0.24)
        assertEquals(BigDecimal("10.00"), calc.itemDiscountTotal)
        assertEquals(BigDecimal("4.50"), calc.invoiceDiscountTotal)
        assertEquals(BigDecimal("85.50"), calc.taxableSubtotal)
        assertEquals(BigDecimal("10.26"), calc.taxTotal)
        assertEquals(BigDecimal("95.76"), calc.preRoundTotal)
        assertEquals(BigDecimal("0.24"), calc.roundOff)
        assertEquals(BigDecimal("96.00"), calc.grandTotal)
    }

    @Test
    fun `odd paise tax splits cleanly with zero loss`() {
        val calc = GstEngine.calculateInvoice(
            items = listOf(line(1, "10.05", 1, "5")),
            pharmacyState = "Maharashtra",
            placeOfSupply = "Maharashtra",
            pricingMode = PricingMode.EXCLUSIVE
        )
        assertEquals(calc.taxTotal, calc.cgstTotal.add(calc.sgstTotal))
    }

    @Test
    fun `indian amount in words formats lakh and paise`() {
        assertEquals(
            "Rupees One Lakh Twenty Three Thousand Four Hundred Fifty Six and Seventy Eight Paise Only",
            AmountInWords.toIndianWords(12345678L)
        )
        assertEquals("Rupees Zero Only", AmountInWords.toIndianWords(0L))
    }

    @Test
    fun `proportional return refund paise is exact`() {
        assertEquals(22400L, GstEngine.calculateReturnRefundPaise(44800L, 4, 2))
        assertEquals(11200L, GstEngine.calculateReturnRefundPaise(44800L, 4, 1))
    }
}
