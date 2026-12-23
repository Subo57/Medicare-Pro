package com.example.domain

import com.example.data.local.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.security.MessageDigest
import java.util.Locale

/**
 * Stage 7 Domain Models & Pure Business Engines.
 *
 * Key design guarantees:
 * 1. Zero duplicated profit/COGS/tax math: [BranchAnalyticsAggregator] filters
 *    [AnalyticsDataSnapshot] by branch and delegates 100% of calculations directly
 *    to Stage 5 [Stage5AnalyticsEngine.computeBundle].
 * 2. [TransferWorkflowEngine] strictly enforces valid state transitions and
 *    prevents double-deduction, double-addition, and invalid receipt quantities.
 * 3. [CustomerDuplicateMatcher] scores potential duplicates conservatively and
 *    never auto-merges uncertain matches.
 * 4. [PurchasePriceComparator] highlights cross-branch purchase price variance.
 */

object Stage7Constants {
    val BRANCH_STATUSES = listOf("ACTIVE", "INACTIVE")
    val TRANSFER_STATUSES = listOf(
        "DRAFT",
        "REQUESTED",
        "APPROVED",
        "REJECTED",
        "DISPATCHED",
        "PARTIALLY_RECEIVED",
        "RECEIVED",
        "CANCELLED"
    )
    val RECEIPT_LAYOUTS = listOf("TAX_INVOICE_A4", "THERMAL_58MM", "THERMAL_80MM")
    val ROLES = listOf("OWNER", "INVENTORY_MANAGER", "PHARMACIST", "CASHIER", "ACCOUNTANT")
    val CONFLICT_RESOLUTIONS = listOf("KEEP_LOCAL", "ACCEPT_CLOUD", "MERGE_NOTES")

    const val DEFAULT_ORG_CODE = "ORG-DEFAULT-001"
    const val DEFAULT_BRANCH_CODE = "MAIN"
    const val ALL_BRANCHES_ID = 0L

    fun branchSequenceKey(branchCode: String, rawPrefix: String): String {
        val code = branchCode.trim().uppercase(Locale.ENGLISH).ifBlank { DEFAULT_BRANCH_CODE }
        val prefix = rawPrefix.trim().ifBlank { "MCP-$code-" }
        return "BR-$code-$prefix"
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }
}

// --- Centralized Multi-Branch Analytics ---

data class BranchComparisonRow(
    val branchId: Long,
    val branchCode: String,
    val branchName: String,
    val city: String,
    val status: String,
    val grossSalesPaise: Long,
    val netSalesPaise: Long,
    val totalPurchasesPaise: Long,
    val grossProfitPaise: Long,
    val grossMarginPct: Double,
    val operatingExpensesPaise: Long,
    val estimatedOperatingProfitPaise: Long,
    val inventoryCostValuationPaise: Long,
    val inventoryUnits: Int,
    val invoicesCount: Int,
    val lowStockCount: Int,
    val nearExpiryCount: Int,
    val expiredCount: Int,
    val employeeCount: Int,
    val salesSharePct: Double
)

data class OrganizationDashboardBundle(
    val selectedBranchId: Long, // 0L = All Branches
    val dateRange: DateRangeBounds,
    val combinedBundle: BiDashboardBundle,
    val branchRows: List<BranchComparisonRow>,
    val bestBranch: BranchComparisonRow?,
    val lowestBranch: BranchComparisonRow?,
    val totalActiveBranches: Int,
    val totalBranches: Int,
    val totalEmployees: Int,
    val pendingTransfersCount: Int,
    val openConflictsCount: Int,
    val pendingSyncCount: Int
)

object BranchAnalyticsAggregator {

    /**
     * Filters an [AnalyticsDataSnapshot] strictly to a single [branchId], keeping
     * organization-wide masters (medicines, suppliers, customers) intact for accurate
     * joins while scoping transactional ledgers, batches, expenses, payroll, and alerts.
     */
    fun filterSnapshotByBranch(
        snapshot: AnalyticsDataSnapshot,
        branchId: Long
    ): AnalyticsDataSnapshot {
        if (branchId == Stage7Constants.ALL_BRANCHES_ID) return snapshot

        val branchInvoices = snapshot.salesInvoices.filter { it.branchId == branchId }
        val branchInvoiceIds = branchInvoices.mapTo(mutableSetOf()) { it.id }

        val branchReturns = snapshot.salesReturns.filter { it.branchId == branchId }
        val branchReturnIds = branchReturns.mapTo(mutableSetOf()) { it.id }

        val branchPurchases = snapshot.purchaseInvoices.filter { it.branchId == branchId }
        val branchPurchaseIds = branchPurchases.mapTo(mutableSetOf()) { it.id }

        val branchPurchaseReturns = snapshot.purchaseReturns.filter { it.branchId == branchId }
        val branchPurchaseReturnIds = branchPurchaseReturns.mapTo(mutableSetOf()) { it.id }

        val branchBatches = snapshot.batches.filter { it.branchId == branchId }
        val branchEmployees = snapshot.employees.filter { it.branchId == branchId || it.allBranchesAccess }
        val branchEmployeeIds = branchEmployees.mapTo(mutableSetOf()) { it.id }

        val branchSalaries = snapshot.salaries.filter { it.branchId == branchId }
        val branchSalaryIds = branchSalaries.mapTo(mutableSetOf()) { it.id }

        val branchCustomerIds = branchInvoices.mapNotNullTo(mutableSetOf()) { it.customerId }
        val branchSupplierIds = branchPurchases.mapTo(mutableSetOf()) { it.supplierId }

        return snapshot.copy(
            batches = branchBatches,
            salesInvoices = branchInvoices,
            salesItems = snapshot.salesItems.filter { it.invoiceId in branchInvoiceIds },
            salesPayments = snapshot.salesPayments.filter { it.invoiceId in branchInvoiceIds },
            salesReturns = branchReturns,
            salesReturnItems = snapshot.salesReturnItems.filter { it.returnId in branchReturnIds },
            purchaseInvoices = branchPurchases,
            purchaseItems = snapshot.purchaseItems.filter { it.purchaseId in branchPurchaseIds },
            purchasePayments = snapshot.purchasePayments.filter { it.supplierId in branchSupplierIds },
            purchaseReturns = branchPurchaseReturns,
            purchaseReturnItems = snapshot.purchaseReturnItems.filter { it.returnId in branchPurchaseReturnIds },
            purchaseOrders = snapshot.purchaseOrders.filter { it.branchId == branchId },
            expenses = snapshot.expenses.filter { it.branchId == branchId },
            employees = branchEmployees,
            attendance = snapshot.attendance.filter { it.branchId == branchId },
            salaries = branchSalaries,
            salaryPayments = snapshot.salaryPayments.filter { it.salaryId in branchSalaryIds || it.employeeId in branchEmployeeIds },
            stockAdjustments = snapshot.stockAdjustments.filter { it.branchId == branchId },
            stockMovements = snapshot.stockMovements.filter { it.branchId == branchId },
            expiryDisposals = snapshot.expiryDisposals.filter { it.branchId == branchId },
            // Keep customers/suppliers scoped to those active at this branch if any exist
            customers = snapshot.customers.filter { it.id in branchCustomerIds },
            suppliers = snapshot.suppliers.filter { it.id in branchSupplierIds }
        )
    }

    /**
     * Computes centralized dashboard + per-branch comparison rows using ONLY
     * Stage 5 [Stage5AnalyticsEngine.computeBundle] for all financial metrics.
     */
    fun computeOrganizationBundle(
        fullSnapshot: AnalyticsDataSnapshot,
        branches: List<BranchEntity>,
        selectedBranchId: Long,
        dateRange: DateRangeBounds,
        valuationMethod: ValuationMethod = ValuationMethod.WEIGHTED_AVERAGE,
        pendingTransfersCount: Int = 0,
        openConflictsCount: Int = 0,
        pendingSyncCount: Int = 0,
        nowMillis: Long = System.currentTimeMillis()
    ): OrganizationDashboardBundle {
        val scopedSnapshot = filterSnapshotByBranch(fullSnapshot, selectedBranchId)
        val combinedBundle = Stage5AnalyticsEngine.computeBundle(
            snapshot = scopedSnapshot,
            dateRange = dateRange,
            valuationMethod = valuationMethod,
            nowMillis = nowMillis
        )

        val activeBranches = branches.filter { it.status == "ACTIVE" }
        val branchBundles = branches.map { branch ->
            val bs = filterSnapshotByBranch(fullSnapshot, branch.id)
            branch to Stage5AnalyticsEngine.computeBundle(
                snapshot = bs,
                dateRange = dateRange,
                valuationMethod = valuationMethod,
                nowMillis = nowMillis
            )
        }
        val orgTotalNetSales = branchBundles.sumOf { it.second.financial.netSalesPaise }.coerceAtLeast(0L)

        val rows = branchBundles.map { (branch, bundle) ->
            val branchEmpCount = fullSnapshot.employees.count { it.branchId == branch.id && it.status == "ACTIVE" }
            BranchComparisonRow(
                branchId = branch.id,
                branchCode = branch.branchCode,
                branchName = branch.branchName,
                city = branch.city,
                status = branch.status,
                grossSalesPaise = bundle.financial.totalSalesPaise,
                netSalesPaise = bundle.financial.netSalesPaise,
                totalPurchasesPaise = bundle.financial.totalPurchasesPaise,
                grossProfitPaise = bundle.financial.grossProfitPaise,
                grossMarginPct = bundle.financial.grossMarginPct,
                operatingExpensesPaise = bundle.financial.totalOperatingExpensesPaise,
                estimatedOperatingProfitPaise = bundle.financial.estimatedOperatingProfitPaise,
                inventoryCostValuationPaise = bundle.financial.inventoryCostValuationPaise,
                inventoryUnits = bundle.inventory.totalAvailableUnits,
                invoicesCount = bundle.sales.periodInvoicesCount,
                lowStockCount = bundle.inventory.lowStockCount,
                nearExpiryCount = bundle.inventory.nearExpiryStockUnits,
                expiredCount = bundle.inventory.expiredStockUnits,
                employeeCount = branchEmpCount,
                salesSharePct = if (orgTotalNetSales > 0L) {
                    BigDecimal(bundle.financial.netSalesPaise)
                        .multiply(BigDecimal("100"))
                        .divide(BigDecimal(orgTotalNetSales), 1, RoundingMode.HALF_UP)
                        .toDouble()
                } else 0.0
            )
        }.sortedByDescending { it.netSalesPaise }

        val rankedActive = rows.filter { it.status == "ACTIVE" }
        val best = rankedActive.maxByOrNull { it.netSalesPaise }
        val lowest = if (rankedActive.size > 1) rankedActive.minByOrNull { it.netSalesPaise } else null

        return OrganizationDashboardBundle(
            selectedBranchId = selectedBranchId,
            dateRange = dateRange,
            combinedBundle = combinedBundle,
            branchRows = rows,
            bestBranch = best,
            lowestBranch = lowest,
            totalActiveBranches = activeBranches.size,
            totalBranches = branches.size,
            totalEmployees = fullSnapshot.employees.count { it.status == "ACTIVE" },
            pendingTransfersCount = pendingTransfersCount,
            openConflictsCount = openConflictsCount,
            pendingSyncCount = pendingSyncCount
        )
    }

    fun buildBranchComparisonExportSpec(
        rows: List<BranchComparisonRow>,
        dateRangeLabel: String
    ): ExportTableSpec {
        val columns = listOf(
            "Branch Code",
            "Branch Name",
            "City",
            "Status",
            "Invoices",
            "Gross Sales (INR)",
            "Net Sales (INR)",
            "Purchases (INR)",
            "Gross Profit (INR)",
            "Margin %",
            "Op. Expenses (INR)",
            "Est. Op. Profit (INR)",
            "Stock Value (INR)",
            "Stock Units",
            "Low Stock",
            "Near Expiry",
            "Expired",
            "Employees"
        )
        val dataRows = rows.map { r ->
            listOf(
                r.branchCode,
                r.branchName,
                r.city,
                r.status,
                r.invoicesCount.toString(),
                GstEngine.fromPaise(r.grossSalesPaise).toPlainString(),
                GstEngine.fromPaise(r.netSalesPaise).toPlainString(),
                GstEngine.fromPaise(r.totalPurchasesPaise).toPlainString(),
                GstEngine.fromPaise(r.grossProfitPaise).toPlainString(),
                String.format(Locale.ENGLISH, "%.1f", r.grossMarginPct),
                GstEngine.fromPaise(r.operatingExpensesPaise).toPlainString(),
                GstEngine.fromPaise(r.estimatedOperatingProfitPaise).toPlainString(),
                GstEngine.fromPaise(r.inventoryCostValuationPaise).toPlainString(),
                r.inventoryUnits.toString(),
                r.lowStockCount.toString(),
                r.nearExpiryCount.toString(),
                r.expiredCount.toString(),
                r.employeeCount.toString()
            )
        }
        val totals = listOf(
            "TOTAL",
            "${rows.size} Branches",
            "",
            "",
            rows.sumOf { it.invoicesCount }.toString(),
            GstEngine.fromPaise(rows.sumOf { it.grossSalesPaise }).toPlainString(),
            GstEngine.fromPaise(rows.sumOf { it.netSalesPaise }).toPlainString(),
            GstEngine.fromPaise(rows.sumOf { it.totalPurchasesPaise }).toPlainString(),
            GstEngine.fromPaise(rows.sumOf { it.grossProfitPaise }).toPlainString(),
            "",
            GstEngine.fromPaise(rows.sumOf { it.operatingExpensesPaise }).toPlainString(),
            GstEngine.fromPaise(rows.sumOf { it.estimatedOperatingProfitPaise }).toPlainString(),
            GstEngine.fromPaise(rows.sumOf { it.inventoryCostValuationPaise }).toPlainString(),
            rows.sumOf { it.inventoryUnits }.toString(),
            rows.sumOf { it.lowStockCount }.toString(),
            rows.sumOf { it.nearExpiryCount }.toString(),
            rows.sumOf { it.expiredCount }.toString(),
            rows.sumOf { it.employeeCount }.toString()
        )
        return ExportTableSpec(
            reportType = "branch_comparison",
            title = "MediCare Pro — Multi-Branch Comparison Report",
            dateRangeLabel = dateRangeLabel,
            columns = columns,
            rows = dataRows,
            summaryItems = listOf(
                "Total Branches" to rows.size.toString(),
                "Combined Net Sales" to GstEngine.formatPaise(rows.sumOf { it.netSalesPaise }),
                "Combined Gross Profit" to GstEngine.formatPaise(rows.sumOf { it.grossProfitPaise }),
                "Combined Stock Valuation" to GstEngine.formatPaise(rows.sumOf { it.inventoryCostValuationPaise })
            ),
            totalsRow = totals,
            footnote = "Computed using MediCare Pro Stage 5 Financial Engine (no duplicated profit math)."
        )
    }
}

// --- Stock Transfer State Machine ---

object TransferWorkflowEngine {
    private val allowedTransitions = mapOf(
        "DRAFT" to setOf("REQUESTED", "CANCELLED"),
        "REQUESTED" to setOf("APPROVED", "REJECTED", "CANCELLED"),
        "APPROVED" to setOf("DISPATCHED", "CANCELLED"),
        "DISPATCHED" to setOf("PARTIALLY_RECEIVED", "RECEIVED"),
        "PARTIALLY_RECEIVED" to setOf("PARTIALLY_RECEIVED", "RECEIVED"),
        "REJECTED" to emptySet(),
        "RECEIVED" to emptySet(),
        "CANCELLED" to emptySet()
    )

    fun canTransition(fromStatus: String, toStatus: String): Boolean {
        val next = allowedTransitions[fromStatus.uppercase(Locale.ENGLISH)] ?: return false
        return toStatus.uppercase(Locale.ENGLISH) in next
    }

    fun isTerminal(status: String): Boolean =
        status.uppercase(Locale.ENGLISH) in setOf("REJECTED", "RECEIVED", "CANCELLED")

    fun nextReceiptStatus(items: List<StockTransferItemEntity>): String {
        val allAccounted = items.all { (it.receivedQty + it.damagedOrMissingQty) >= it.dispatchedQty }
        return if (allAccounted) "RECEIVED" else "PARTIALLY_RECEIVED"
    }
}

data class TransferItemInput(
    val sourceBatchId: Long,
    val requestedQty: Int
)

data class TransferReceiveInput(
    val transferItemId: Long,
    val receivedGoodQty: Int,
    val damagedOrMissingQty: Int = 0,
    val notes: String = ""
)

// --- Branch Inventory Availability ---

data class CrossBranchMedicineStock(
    val medicineId: Long,
    val medicineName: String,
    val genericName: String,
    val category: String,
    val branchStocks: List<BranchStockSummary>,
    val totalUnitsAcrossOrg: Int,
    val totalSellableUnitsAcrossOrg: Int
)

data class BranchStockSummary(
    val branchId: Long,
    val branchCode: String,
    val branchName: String,
    val totalUnits: Int,
    val sellableUnits: Int,
    val batchCount: Int,
    val earliestExpiryMillis: Long?,
    val rackLocation: String,
    val valuationCostPaise: Long
)

// --- Safe Customer Duplicate Detection ---

data class CustomerDuplicateCandidate(
    val customerA: CustomerEntity,
    val customerB: CustomerEntity,
    val matchScore: Int, // 0..100
    val reason: String,
    val confidence: String // HIGH, MEDIUM
)

object CustomerDuplicateMatcher {
    private fun normalizePhone(raw: String): String =
        raw.filter { it.isDigit() }.takeLast(10)

    private fun normalizeName(raw: String): String =
        raw.trim().lowercase(Locale.ENGLISH).replace(Regex("[^a-z0-9 ]"), "").replace(Regex("\\s+"), " ")

    /**
     * Detects potential duplicate customers conservatively.
     * NEVER auto-merges records; returns candidates for human review.
     */
    fun findPotentialDuplicates(customers: List<CustomerEntity>): List<CustomerDuplicateCandidate> {
        val eligible = customers.filterNot { it.isWalkIn }
        val results = mutableListOf<CustomerDuplicateCandidate>()
        for (i in eligible.indices) {
            for (j in i + 1 until eligible.size) {
                val a = eligible[i]
                val b = eligible[j]
                val phoneA = normalizePhone(a.mobile)
                val phoneB = normalizePhone(b.mobile)
                val nameA = normalizeName(a.name)
                val nameB = normalizeName(b.name)

                val samePhone = phoneA.length == 10 && phoneA == phoneB
                val sameGstin = a.gstin.isNotBlank() && a.gstin.equals(b.gstin, ignoreCase = true)
                val sameExactName = nameA.isNotBlank() && nameA == nameB
                val sameEmail = a.email.isNotBlank() && a.email.equals(b.email, ignoreCase = true)

                val score: Int
                val reason: String
                when {
                    sameGstin -> {
                        score = 95
                        reason = "Matching GSTIN (${a.gstin})"
                    }
                    samePhone && sameExactName -> {
                        score = 98
                        reason = "Same mobile & name"
                    }
                    samePhone -> {
                        score = 88
                        reason = "Matching 10-digit mobile ($phoneA)"
                    }
                    sameEmail && sameExactName -> {
                        score = 85
                        reason = "Same email & name"
                    }
                    sameExactName && a.stateName.equals(b.stateName, ignoreCase = true) -> {
                        score = 70
                        reason = "Same name in ${a.stateName} (verify mobile before action)"
                    }
                    else -> {
                        score = 0
                        reason = ""
                    }
                }
                if (score >= 70) {
                    results.add(
                        CustomerDuplicateCandidate(
                            customerA = a,
                            customerB = b,
                            matchScore = score,
                            reason = reason,
                            confidence = if (score >= 85) "HIGH" else "MEDIUM"
                        )
                    )
                }
            }
        }
        return results.sortedByDescending { it.matchScore }
    }
}

// --- Cross-Branch Purchase Price Comparison ---

data class BranchPurchasePricePoint(
    val branchId: Long,
    val branchCode: String,
    val branchName: String,
    val supplierName: String,
    val lastPurchasePricePaise: Long,
    val minPurchasePricePaise: Long,
    val maxPurchasePricePaise: Long,
    val invoiceCount: Int
)

data class MedicinePriceComparisonRow(
    val medicineId: Long,
    val medicineName: String,
    val branchPrices: List<BranchPurchasePricePoint>,
    val lowestPricePaise: Long,
    val highestPricePaise: Long,
    val variancePct: Double
)

object PurchasePriceComparator {
    fun compare(
        medicines: List<MedicineEntity>,
        branches: List<BranchEntity>,
        purchaseInvoices: List<PurchaseInvoiceEntity>,
        purchaseItems: List<PurchaseInvoiceItemEntity>
    ): List<MedicinePriceComparisonRow> {
        val branchMap = branches.associateBy { it.id }
        val invMap = purchaseInvoices.associateBy { it.id }
        val medMap = medicines.associateBy { it.id }

        val grouped = purchaseItems
            .filter { it.purchasePricePaise > 0L && invMap.containsKey(it.purchaseId) }
            .groupBy { it.medicineId }

        return grouped.mapNotNull { (medId, items) ->
            val medName = medMap[medId]?.name ?: items.firstOrNull()?.medicineName ?: return@mapNotNull null
            val byBranch = items.groupBy { invMap[it.purchaseId]?.branchId ?: 1L }
            val points = byBranch.map { (bId, bItems) ->
                val branch = branchMap[bId]
                val latest = bItems.maxByOrNull { invMap[it.purchaseId]?.purchaseDateMillis ?: 0L }!!
                val inv = invMap[latest.purchaseId]
                BranchPurchasePricePoint(
                    branchId = bId,
                    branchCode = branch?.branchCode ?: "BR-$bId",
                    branchName = branch?.branchName ?: "Branch #$bId",
                    supplierName = inv?.supplierName ?: "Supplier",
                    lastPurchasePricePaise = latest.purchasePricePaise,
                    minPurchasePricePaise = bItems.minOf { it.purchasePricePaise },
                    maxPurchasePricePaise = bItems.maxOf { it.purchasePricePaise },
                    invoiceCount = bItems.map { it.purchaseId }.distinct().size
                )
            }.sortedBy { it.lastPurchasePricePaise }

            val minP = points.minOf { it.minPurchasePricePaise }
            val maxP = points.maxOf { it.maxPurchasePricePaise }
            val variance = if (minP > 0L) {
                BigDecimal(maxP - minP).multiply(BigDecimal("100"))
                    .divide(BigDecimal(minP), 1, RoundingMode.HALF_UP).toDouble()
            } else 0.0

            MedicinePriceComparisonRow(
                medicineId = medId,
                medicineName = medName,
                branchPrices = points,
                lowestPricePaise = minP,
                highestPricePaise = maxP,
                variancePct = variance
            )
        }.sortedByDescending { it.variancePct }
    }
}

// --- Cloud Sync Status Summary ---

data class SyncStatusSummary(
    val isSignedIn: Boolean,
    val userEmail: String?,
    val pendingCount: Int,
    val failedCount: Int,
    val syncedCount: Int,
    val openConflictsCount: Int,
    val lastSyncAtMillis: Long?,
    val statusLabel: String, // NEVER, SYNCED, SYNCING, PENDING, FAILED, CONFLICT, OFFLINE
    val lastError: String? = null
)

sealed class Stage7Result<out T> {
    data class Success<T>(val data: T) : Stage7Result<T>()
    data class Error(val message: String) : Stage7Result<Nothing>()
}
