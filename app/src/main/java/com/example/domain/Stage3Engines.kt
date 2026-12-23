package com.example.domain

import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineWithBatches
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone

/**
 * Pure BigDecimal calculation engine for purchase entries, GST, discounts, free qty cost basis,
 * purchase returns/debit notes, and inventory valuation. Zero floating-point arithmetic.
 */
data class PurchaseLineInput(
    val tempId: Long,
    val medicineId: Long,
    val medicineName: String,
    val manufacturer: String,
    val hsnCode: String,
    val batchNumber: String,
    val mfgDateMillis: Long,
    val expiryDateMillis: Long,
    val quantity: Int,
    val freeQuantity: Int = 0,
    val purchasePrice: BigDecimal,
    val mrp: BigDecimal,
    val sellingPrice: BigDecimal,
    val discountPercent: BigDecimal = BigDecimal.ZERO,
    val gstPercent: BigDecimal = BigDecimal("12")
)

data class PurchaseLineCalc(
    val input: PurchaseLineInput,
    val grossPaise: Long,
    val discountPaise: Long,
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val lineTotalPaise: Long,
    val effectiveUnitCostPaise: Long // Includes free qty dilution for accurate cost valuation
)

data class PurchaseInvoiceCalc(
    val lines: List<PurchaseLineCalc>,
    val isInterState: Boolean,
    val totalItems: Int,
    val totalQuantity: Int,
    val totalFreeQty: Int,
    val subtotalTaxablePaise: Long,
    val discountTotalPaise: Long,
    val cgstTotalPaise: Long,
    val sgstTotalPaise: Long,
    val igstTotalPaise: Long,
    val taxTotalPaise: Long,
    val preRoundTotalPaise: Long,
    val roundOffPaise: Long,
    val grandTotalPaise: Long
)

object PurchaseCalculationEngine {
    private val HUNDRED = BigDecimal("100")

    fun calculate(lines: List<PurchaseLineInput>, isInterState: Boolean): PurchaseInvoiceCalc {
        val computed = lines.map { line ->
            val qtyBd = BigDecimal(line.quantity.coerceAtLeast(0))
            val gross = line.purchasePrice.multiply(qtyBd).setScale(2, RoundingMode.HALF_UP)
            val discPct = line.discountPercent.coerceIn(BigDecimal.ZERO, HUNDRED)
            val discount = gross.multiply(discPct).divide(HUNDRED, 2, RoundingMode.HALF_UP)
            val taxable = gross.subtract(discount).coerceAtLeast(BigDecimal.ZERO)
            val totalTax = taxable.multiply(line.gstPercent).divide(HUNDRED, 2, RoundingMode.HALF_UP)

            val cgst: BigDecimal
            val sgst: BigDecimal
            val igst: BigDecimal
            if (isInterState) {
                cgst = BigDecimal.ZERO
                sgst = BigDecimal.ZERO
                igst = totalTax
            } else {
                cgst = totalTax.divide(BigDecimal("2"), 2, RoundingMode.HALF_UP)
                sgst = totalTax.subtract(cgst)
                igst = BigDecimal.ZERO
            }
            val lineTotal = taxable.add(cgst).add(sgst).add(igst)
            val totalUnits = (line.quantity + line.freeQuantity).coerceAtLeast(1)
            val effectiveUnitPaise = GstEngine.toPaise(
                taxable.divide(BigDecimal(totalUnits), 4, RoundingMode.HALF_UP)
            )

            PurchaseLineCalc(
                input = line,
                grossPaise = GstEngine.toPaise(gross),
                discountPaise = GstEngine.toPaise(discount),
                taxablePaise = GstEngine.toPaise(taxable),
                cgstPaise = GstEngine.toPaise(cgst),
                sgstPaise = GstEngine.toPaise(sgst),
                igstPaise = GstEngine.toPaise(igst),
                lineTotalPaise = GstEngine.toPaise(lineTotal),
                effectiveUnitCostPaise = effectiveUnitPaise
            )
        }

        val taxableSum = computed.sumOf { it.taxablePaise }
        val discountSum = computed.sumOf { it.discountPaise }
        val cgstSum = computed.sumOf { it.cgstPaise }
        val sgstSum = computed.sumOf { it.sgstPaise }
        val igstSum = computed.sumOf { it.igstPaise }
        val taxSum = cgstSum + sgstSum + igstSum
        val preRound = taxableSum + taxSum

        val roundedRupees = BigDecimal(preRound).divide(HUNDRED, 0, RoundingMode.HALF_UP)
        val grandPaise = roundedRupees.multiply(HUNDRED).longValueExact()
        val roundOff = grandPaise - preRound

        return PurchaseInvoiceCalc(
            lines = computed,
            isInterState = isInterState,
            totalItems = computed.size,
            totalQuantity = computed.sumOf { it.input.quantity },
            totalFreeQty = computed.sumOf { it.input.freeQuantity },
            subtotalTaxablePaise = taxableSum,
            discountTotalPaise = discountSum,
            cgstTotalPaise = cgstSum,
            sgstTotalPaise = sgstSum,
            igstTotalPaise = igstSum,
            taxTotalPaise = taxSum,
            preRoundTotalPaise = preRound,
            roundOffPaise = roundOff,
            grandTotalPaise = grandPaise
        )
    }

    fun calculateReturnLine(
        unitPurchasePricePaise: Long,
        returnQty: Int,
        gstPercent: BigDecimal,
        isInterState: Boolean
    ): ReturnLineTaxCalc {
        val taxable = BigDecimal(unitPurchasePricePaise).multiply(BigDecimal(returnQty.coerceAtLeast(0)))
            .divide(HUNDRED, 2, RoundingMode.HALF_UP)
        val totalTax = taxable.multiply(gstPercent).divide(HUNDRED, 2, RoundingMode.HALF_UP)
        val cgst = if (isInterState) BigDecimal.ZERO else totalTax.divide(BigDecimal("2"), 2, RoundingMode.HALF_UP)
        val sgst = if (isInterState) BigDecimal.ZERO else totalTax.subtract(cgst)
        val igst = if (isInterState) totalTax else BigDecimal.ZERO
        val total = taxable.add(cgst).add(sgst).add(igst)
        return ReturnLineTaxCalc(
            taxablePaise = GstEngine.toPaise(taxable),
            cgstPaise = GstEngine.toPaise(cgst),
            sgstPaise = GstEngine.toPaise(sgst),
            igstPaise = GstEngine.toPaise(igst),
            totalPaise = GstEngine.toPaise(total)
        )
    }
}

data class ReturnLineTaxCalc(
    val taxablePaise: Long,
    val cgstPaise: Long,
    val sgstPaise: Long,
    val igstPaise: Long,
    val totalPaise: Long
)

/**
 * 7-tier Expiry Management classification (plus Safe >180d) using consistent local start-of-day.
 */
enum class DetailedExpiryBucket(val label: String, val shortLabel: String, val minDays: Int, val maxDays: Int) {
    EXPIRED("Already Expired", "Expired", Int.MIN_VALUE, -1),
    DAYS_7("Expiring ≤ 7 Days", "≤7d", 0, 7),
    DAYS_15("Expiring 8–15 Days", "≤15d", 8, 15),
    DAYS_30("Expiring 16–30 Days", "≤30d", 16, 30),
    DAYS_60("Expiring 31–60 Days", "≤60d", 31, 60),
    DAYS_90("Expiring 61–90 Days", "≤90d", 61, 90),
    DAYS_180("Expiring 91–180 Days", "≤180d", 91, 180),
    SAFE("Safe (>180 Days)", "Safe", 181, Int.MAX_VALUE)
}

object ExpiryClassifier {
    fun startOfToday(tz: TimeZone = TimeZone.getDefault()): Long =
        Calendar.getInstance(tz).apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

    fun daysUntil(expiryMillis: Long, referenceMillis: Long = startOfToday()): Int {
        val diff = expiryMillis - referenceMillis
        return Math.floorDiv(diff, 86_400_000L).toInt()
    }

    fun classify(expiryMillis: Long, referenceMillis: Long = startOfToday()): DetailedExpiryBucket {
        val d = daysUntil(expiryMillis, referenceMillis)
        return DetailedExpiryBucket.entries.firstOrNull { d in it.minDays..it.maxDays }
            ?: DetailedExpiryBucket.SAFE
    }

    fun deriveBatchStatus(batch: MedicineBatchEntity, nearExpiryDays: Int = 90): String {
        if (batch.batchStatus in setOf("QUARANTINED", "DAMAGED", "RETURNED")) {
            return batch.batchStatus
        }
        if (batch.isDisposedOrReturned) return "RETURNED"
        val days = daysUntil(batch.expiryDateMillis)
        return when {
            days < 0 -> "EXPIRED"
            days <= nearExpiryDays -> "NEAR_EXPIRY"
            batch.availableStock <= 0 -> "LOW_STOCK"
            else -> "AVAILABLE"
        }
    }

    fun isBatchSellable(batch: MedicineBatchEntity, referenceMillis: Long = startOfToday()): Boolean {
        if (batch.isDisposedOrReturned) return false
        if (batch.batchStatus in setOf("QUARANTINED", "DAMAGED", "RETURNED", "EXPIRED")) return false
        if (daysUntil(batch.expiryDateMillis, referenceMillis) < 0) return false
        return (batch.availableStock - batch.reservedQty) > 0
    }
}

/**
 * Inventory Valuation Engine supporting Weighted Average Cost and FIFO Cost methods.
 * Strictly separates inventory cost, retail MRP value, and potential margin.
 */
enum class ValuationMethod(val label: String) {
    WEIGHTED_AVERAGE("Weighted Average Cost"),
    FIFO("FIFO Cost")
}

data class MedicineValuationRow(
    val medicineId: Long,
    val medicineName: String,
    val category: String,
    val totalUnits: Int,
    val freeUnits: Int,
    val avgCostPaise: Long,
    val costValuePaise: Long,
    val mrpValuePaise: Long,
    val potentialMarginPaise: Long
)

data class InventoryValuationSummary(
    val method: ValuationMethod,
    val rows: List<MedicineValuationRow>,
    val totalUnits: Int,
    val totalFreeUnits: Int,
    val totalCostPaise: Long,
    val totalMrpPaise: Long,
    val totalMarginPaise: Long
)

object InventoryValuationEngine {
    fun evaluate(
        medicines: List<MedicineWithBatches>,
        method: ValuationMethod
    ): InventoryValuationSummary {
        val rows = medicines.map { mwb ->
            val batches = mwb.activeBatches.filter { it.availableStock > 0 }
                .sortedBy { it.expiryDateMillis }
            val totalUnits = batches.sumOf { it.availableStock }
            val freeUnits = batches.sumOf { it.freeQuantity }

            val totalCostPaise = when (method) {
                ValuationMethod.WEIGHTED_AVERAGE -> {
                    // Effective paid cost spread across available + free units
                    batches.sumOf { b ->
                        val paidQty = (b.availableStock - b.freeQuantity).coerceAtLeast(0)
                        GstEngine.toPaise(BigDecimal.valueOf(b.purchasePrice)) * paidQty
                    }
                }
                ValuationMethod.FIFO -> {
                    // Explicit FIFO lot cost basis ordered earliest-expiry first
                    batches.sumOf { b ->
                        GstEngine.toPaise(BigDecimal.valueOf(b.purchasePrice)) * b.availableStock
                    }
                }
            }
            val avgCostPaise = if (totalUnits > 0) totalCostPaise / totalUnits else 0L
            val totalMrpPaise = batches.sumOf { b ->
                GstEngine.toPaise(BigDecimal.valueOf(b.mrp)) * b.availableStock
            }
            MedicineValuationRow(
                medicineId = mwb.medicine.id,
                medicineName = mwb.medicine.name,
                category = mwb.medicine.category,
                totalUnits = totalUnits,
                freeUnits = freeUnits,
                avgCostPaise = avgCostPaise,
                costValuePaise = totalCostPaise,
                mrpValuePaise = totalMrpPaise,
                potentialMarginPaise = totalMrpPaise - totalCostPaise
            )
        }.filter { it.totalUnits > 0 || method == ValuationMethod.WEIGHTED_AVERAGE }

        val sumCost = rows.sumOf { it.costValuePaise }
        val sumMrp = rows.sumOf { it.mrpValuePaise }
        return InventoryValuationSummary(
            method = method,
            rows = rows.sortedByDescending { it.costValuePaise },
            totalUnits = rows.sumOf { it.totalUnits },
            totalFreeUnits = rows.sumOf { it.freeUnits },
            totalCostPaise = sumCost,
            totalMrpPaise = sumMrp,
            totalMarginPaise = sumMrp - sumCost
        )
    }
}

/**
 * Role-Based Access Control (RBAC) for Stage 3 & Stage 4 operations.
 * Roles: OWNER, INVENTORY_MANAGER, PHARMACIST, CASHIER, ACCOUNTANT
 */
object RolePermissions {
    val ALL_ROLES = listOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST", "CASHIER", "ACCOUNTANT")

    fun displayName(role: String): String = when (role.uppercase()) {
        "OWNER" -> "Owner / Admin"
        "INVENTORY_MANAGER" -> "Inventory Manager"
        "PHARMACIST" -> "Pharmacist"
        "ACCOUNTANT" -> "Accountant"
        else -> "Cashier"
    }

    fun canManagePurchases(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canManageSuppliers(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canManagePayments(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "ACCOUNTANT")

    fun canReturnPurchase(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canApprovePo(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canAdjustStock(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST")

    fun canManageExpiry(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST")

    fun canViewReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST", "ACCOUNTANT")

    // Stage 4 permissions
    fun canManageCustomers(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "CASHIER", "PHARMACIST", "ACCOUNTANT")

    fun canEditCreditLimit(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canCollectCustomerPayments(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "CASHIER", "ACCOUNTANT", "PHARMACIST")

    fun canViewPrescriptions(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "PHARMACIST")

    fun canVerifyPrescriptions(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "PHARMACIST")

    fun canManageExpenses(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT", "INVENTORY_MANAGER")

    fun canApproveExpenses(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canManageEmployees(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canManagePayroll(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewFinancials(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canManagePermissions(role: String): Boolean =
        role.uppercase() == "OWNER"

    fun canChangeAdminPassword(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "PHARMACIST")

    fun canModifySavedRecords(role: String): Boolean =
        role.uppercase() == "OWNER"

    fun requiresAdminPasswordToModify(role: String): Boolean =
        role.uppercase() != "OWNER"

    fun canManageBackups(role: String): Boolean =
        role.uppercase() == "OWNER"

    // Stage 5 BI & Reporting permissions
    fun canViewBiDashboard(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT", "INVENTORY_MANAGER", "PHARMACIST", "CASHIER")

    fun canViewProfitAndLoss(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewGstReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewCashFlow(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewSalesReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT", "PHARMACIST", "CASHIER")

    fun canViewFullSalesReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewPurchaseReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "ACCOUNTANT")

    fun canViewInventoryReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST", "ACCOUNTANT")

    fun canViewCustomerAnalytics(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewSupplierAnalytics(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "ACCOUNTANT")

    fun canViewExpenseAnalytics(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewEmployeeAnalytics(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canViewSalaryDetails(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canManageScheduledReports(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canConfigureAlertThresholds(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    // Stage 7 Multi-Branch & Cloud Sync permissions
    fun canManageOrganizations(role: String): Boolean =
        role.uppercase() == "OWNER"

    fun canManageBranches(role: String): Boolean =
        role.uppercase() == "OWNER"

    fun canAssignBranchUsers(role: String): Boolean =
        role.uppercase() == "OWNER"

    fun canViewAllBranches(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT")

    fun canRequestStockTransfer(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST")

    fun canApproveStockTransfer(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canDispatchOrReceiveTransfer(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST")

    fun canManageCatalog(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canManageCloudSync(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER", "ACCOUNTANT")

    fun canResolveSyncConflicts(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "INVENTORY_MANAGER")

    fun canCompareBranches(role: String): Boolean =
        role.uppercase() in setOf("OWNER", "ACCOUNTANT", "INVENTORY_MANAGER")
}

object Stage3Constants {
    val PURCHASE_PAYMENT_MODES = listOf("CASH", "UPI", "BANK_TRANSFER", "CHEQUE", "CREDIT")
    val SUPPLIER_PAYMENT_MODES = listOf("CASH", "UPI", "BANK_TRANSFER", "CHEQUE", "ADVANCE")
    val SUPPLIER_TYPES = listOf("WHOLESALER", "DISTRIBUTOR", "MANUFACTURER", "C&F", "GENERIC")
    val BATCH_STATUSES = listOf("AVAILABLE", "LOW_STOCK", "NEAR_EXPIRY", "EXPIRED", "RETURNED", "DAMAGED", "QUARANTINED")
    val PURCHASE_RETURN_REASONS = listOf(
        "Near-expiry products",
        "Expired products",
        "Damaged packaging",
        "Incorrect products",
        "Excess stock",
        "Incorrect batch",
        "Quality issues",
        "Other"
    )
    val ADJUSTMENT_TYPES = listOf(
        "DAMAGED",
        "EXPIRED",
        "PHYSICAL_COUNT",
        "MISSING",
        "RETURNED",
        "INTERNAL",
        "OTHER"
    )
    val REFUND_STATUSES = listOf("PENDING", "CREDIT_NOTE_RECEIVED", "REFUNDED", "ADJUSTED")
    val PO_STATUSES = listOf("DRAFT", "APPROVED", "SENT", "PARTIAL_RECEIVED", "RECEIVED", "CANCELLED")
}
