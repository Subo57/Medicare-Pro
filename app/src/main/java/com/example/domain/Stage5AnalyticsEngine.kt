package com.example.domain

import com.example.data.local.*
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Pure deterministic Stage 5 Business Intelligence & Financial Analytics Engine.
 *
 * Accounting integrity guarantees:
 * 1. Exact integer paise (100 paise = ₹1.00) & BigDecimal arithmetic everywhere.
 * 2. Profit is NEVER computed as `sales - purchases`.
 * 3. COGS joins sold `batchId` -> historical `purchase_invoice_items` (with fallback
 *    to `medicine_batches.purchasePrice`), explicitly counting fallback/missing lines.
 * 4. "Staff Salaries" in `expenses` is excluded whenever `employee_salary_payments`
 *    are included so payroll is NEVER double-counted.
 * 5. Cash receipts (`sales_payments` + `customer_payments`) are strictly separated
 *    from unpaid credit invoices (`balanceDuePaise`).
 * 6. Cancelled invoices are excluded from sales, tax, and profit totals (shown only in Cancelled report).
 */
object Stage5AnalyticsEngine {

    private const val SALARY_CATEGORY_LOWER = "staff salaries"
    private const val DAY_MS = 86_400_000L

    private data class BatchCostBasis(
        val effectiveUnitPaise: Long,
        val rawUnitPaise: Long,
        val source: CostSource
    )

    private enum class CostSource { PURCHASE_ITEM, BATCH_TABLE, MISSING }

    private fun buildBatchCostMap(
        purchaseItems: List<PurchaseInvoiceItemEntity>,
        batches: List<MedicineBatchEntity>,
        method: ValuationMethod
    ): Map<Long, BatchCostBasis> {
        val map = mutableMapOf<Long, BatchCostBasis>()
        // Index historical purchase items by batchId (take latest if duplicated)
        val latestPurchaseByBatch = purchaseItems.groupBy { it.batchId }
            .mapValues { (_, list) -> list.maxByOrNull { it.id }!! }

        for (b in batches) {
            val pi = latestPurchaseByBatch[b.id]
            if (pi != null && pi.purchasePricePaise > 0L) {
                val paidUnits = pi.quantity.coerceAtLeast(1)
                val totalUnits = (pi.quantity + pi.freeQuantity).coerceAtLeast(1)
                val netLineCostPaise = (pi.taxableValuePaise).takeIf { it > 0L }
                    ?: (pi.purchasePricePaise * paidUnits - pi.discountPaise).coerceAtLeast(0L)
                val effective = when (method) {
                    ValuationMethod.WEIGHTED_AVERAGE ->
                        BigDecimal(netLineCostPaise).divide(BigDecimal(totalUnits), 0, RoundingMode.HALF_UP).toLong()
                    ValuationMethod.FIFO ->
                        BigDecimal(netLineCostPaise).divide(BigDecimal(paidUnits), 0, RoundingMode.HALF_UP).toLong()
                }
                map[b.id] = BatchCostBasis(effective, pi.purchasePricePaise, CostSource.PURCHASE_ITEM)
            } else if (b.purchasePrice > 0.0) {
                val rawPaise = GstEngine.toPaise(BigDecimal.valueOf(b.purchasePrice))
                val effective = if (method == ValuationMethod.WEIGHTED_AVERAGE && b.freeQuantity > 0 && b.availableStock > 0) {
                    val paidUnits = (b.availableStock - b.freeQuantity).coerceAtLeast(0)
                    BigDecimal(rawPaise).multiply(BigDecimal(paidUnits))
                        .divide(BigDecimal(b.availableStock.coerceAtLeast(1)), 0, RoundingMode.HALF_UP).toLong()
                } else {
                    rawPaise
                }
                map[b.id] = BatchCostBasis(effective, rawPaise, CostSource.BATCH_TABLE)
            } else {
                map[b.id] = BatchCostBasis(0L, 0L, CostSource.MISSING)
            }
        }
        // Also cover any purchase item whose batch was removed/archived
        latestPurchaseByBatch.forEach { (batchId, pi) ->
            if (!map.containsKey(batchId) && pi.purchasePricePaise > 0L) {
                val totalUnits = (pi.quantity + pi.freeQuantity).coerceAtLeast(1)
                val eff = if (method == ValuationMethod.WEIGHTED_AVERAGE) {
                    BigDecimal(pi.taxableValuePaise.takeIf { it > 0L } ?: (pi.purchasePricePaise * pi.quantity))
                        .divide(BigDecimal(totalUnits), 0, RoundingMode.HALF_UP).toLong()
                } else {
                    pi.purchasePricePaise
                }
                map[batchId] = BatchCostBasis(eff, pi.purchasePricePaise, CostSource.PURCHASE_ITEM)
            }
        }
        return map
    }

    fun computeBundle(
        snapshot: AnalyticsDataSnapshot,
        dateRange: DateRangeBounds,
        valuationMethod: ValuationMethod = ValuationMethod.WEIGHTED_AVERAGE,
        gstRateFilter: String? = null,
        nowMillis: Long = System.currentTimeMillis(),
        tz: TimeZone = TimeZone.getDefault()
    ): BiDashboardBundle {
        val prefs = snapshot.preferences
        val medicineMap = snapshot.medicines.associateBy { it.id }
        val batchCostMap = buildBatchCostMap(snapshot.purchaseItems, snapshot.batches, valuationMethod)
        val medicinesWithBatches = snapshot.medicines.map { med ->
            MedicineWithBatches(
                medicine = med,
                batches = snapshot.batches.filter { it.medicineId == med.id }
            )
        }
        val valuationSummary = InventoryValuationEngine.evaluate(medicinesWithBatches, valuationMethod)

        val prevRange = dateRange.previousPeriod()
        val activeInvoicesAll = snapshot.salesInvoices.filter { it.status != "CANCELLED" }
        val cancelledInPeriod = snapshot.salesInvoices.filter { it.status == "CANCELLED" && dateRange.contains(it.createdAt) }
        val invoicesInPeriod = activeInvoicesAll.filter { dateRange.contains(it.createdAt) }
        val invoicesInPrev = activeInvoicesAll.filter { prevRange.contains(it.createdAt) }
        val invoiceIdsInPeriod = invoicesInPeriod.mapTo(mutableSetOf()) { it.id }
        val invoiceIdsInPrev = invoicesInPrev.mapTo(mutableSetOf()) { it.id }

        val returnsInPeriod = snapshot.salesReturns.filter { dateRange.contains(it.createdAt) }
        val returnsInPrev = snapshot.salesReturns.filter { prevRange.contains(it.createdAt) }
        val returnItemsInPeriod = snapshot.salesReturnItems.filter { retItem ->
            returnsInPeriod.any { it.id == retItem.returnId }
        }
        val returnItemsInPrev = snapshot.salesReturnItems.filter { retItem ->
            returnsInPrev.any { it.id == retItem.returnId }
        }

        val purchasesInPeriod = snapshot.purchaseInvoices.filter { dateRange.contains(it.purchaseDateMillis) }
        val purchasesInPrev = snapshot.purchaseInvoices.filter { prevRange.contains(it.purchaseDateMillis) }
        val purchaseReturnsInPeriod = snapshot.purchaseReturns.filter { dateRange.contains(it.createdAt) }

        val approvedExpensesInPeriod = snapshot.expenses.filter {
            it.approvalStatus == "APPROVED" && dateRange.contains(it.expenseDateMillis)
        }
        val approvedExpensesInPrev = snapshot.expenses.filter {
            it.approvalStatus == "APPROVED" && prevRange.contains(it.expenseDateMillis)
        }
        val salaryPaymentsInPeriod = snapshot.salaryPayments.filter { dateRange.contains(it.paymentDateMillis) }
        val salaryPaymentsInPrev = snapshot.salaryPayments.filter { prevRange.contains(it.paymentDateMillis) }

        val salesPaymentsInPeriod = snapshot.salesPayments.filter { sp ->
            dateRange.contains(sp.paidAt) && activeInvoicesAll.any { it.id == sp.invoiceId }
        }
        val customerPaymentsInPeriod = snapshot.customerPayments.filter { dateRange.contains(it.paymentDateMillis) }
        val purchasePaymentsInPeriod = snapshot.purchasePayments.filter { dateRange.contains(it.paymentDateMillis) }

        // --- COGS Calculation (Current & Prev) ---
        var cogsPurchaseLines = 0
        var cogsFallbackLines = 0
        var cogsMissingLines = 0

        val itemsInPeriod = snapshot.salesItems.filter { it.invoiceId in invoiceIdsInPeriod }
        val itemsInPrev = snapshot.salesItems.filter { it.invoiceId in invoiceIdsInPrev }

        val returnedQtyByItemPeriod = returnItemsInPeriod.filter { it.restoredToStock }
            .groupBy { it.invoiceItemId }
            .mapValues { (_, list) -> list.sumOf { it.returnQty } }

        val rawCogsPeriod = itemsInPeriod.sumOf { item ->
            val basis = batchCostMap[item.batchId]
            when (basis?.source) {
                CostSource.PURCHASE_ITEM -> cogsPurchaseLines++
                CostSource.BATCH_TABLE -> cogsFallbackLines++
                else -> cogsMissingLines++
            }
            val effectiveSoldQty = (item.quantity - (returnedQtyByItemPeriod[item.id] ?: 0)).coerceAtLeast(0)
            (basis?.effectiveUnitPaise ?: 0L) * effectiveSoldQty
        }

        val returnedQtyByItemPrev = returnItemsInPrev.filter { it.restoredToStock }
            .groupBy { it.invoiceItemId }
            .mapValues { (_, list) -> list.sumOf { it.returnQty } }
        val rawCogsPrev = itemsInPrev.sumOf { item ->
            val basis = batchCostMap[item.batchId]
            val effectiveSoldQty = (item.quantity - (returnedQtyByItemPrev[item.id] ?: 0)).coerceAtLeast(0)
            (basis?.effectiveUnitPaise ?: 0L) * effectiveSoldQty
        }

        // --- Core Financial Totals ---
        val grossSalesPaise = invoicesInPeriod.sumOf { it.grandTotalPaise }
        val salesReturnsPaise = returnsInPeriod.sumOf { it.totalRefundPaise }
        val netSalesPaise = (grossSalesPaise - salesReturnsPaise).coerceAtLeast(0L)
        val totalDiscountsPaise = invoicesInPeriod.sumOf { it.itemDiscountTotalPaise + it.invoiceDiscountPaise }

        val grossSalesPrev = invoicesInPrev.sumOf { it.grandTotalPaise }
        val returnsPrev = returnsInPrev.sumOf { it.totalRefundPaise }
        val netSalesPrev = (grossSalesPrev - returnsPrev).coerceAtLeast(0L)

        val grossProfitPaise = netSalesPaise - rawCogsPeriod
        val grossProfitPrev = netSalesPrev - rawCogsPrev
        val grossMarginPct = Stage5Formatters.safeDividePct(grossProfitPaise, netSalesPaise)
        val grossMarginPrevPct = Stage5Formatters.safeDividePct(grossProfitPrev, netSalesPrev)

        val totalPurchasesPaise = purchasesInPeriod.sumOf { it.grandTotalPaise }
        val purchaseReturnsPaise = purchaseReturnsInPeriod.sumOf { it.totalReturnPaise }
        val netPurchasesPaise = (totalPurchasesPaise - purchaseReturnsPaise).coerceAtLeast(0L)
        val totalPurchasesPrev = purchasesInPrev.sumOf { it.grandTotalPaise }

        // Prevent double-counting "Staff Salaries" between Expenses and Payroll
        val excludedSalaryCatExpense = approvedExpensesInPeriod
            .filter { it.categoryName.equals(SALARY_CATEGORY_LOWER, ignoreCase = true) }
            .sumOf { it.amountPaise }
        val operatingExpensesExclSalary = approvedExpensesInPeriod
            .filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, ignoreCase = true) }
            .sumOf { it.amountPaise }
        val operatingExpensesPrevExclSalary = approvedExpensesInPrev
            .filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, ignoreCase = true) }
            .sumOf { it.amountPaise }

        val payrollPaidPaise = salaryPaymentsInPeriod.sumOf { it.amountPaise }
        val payrollPaidPrev = salaryPaymentsInPrev.sumOf { it.amountPaise }

        val totalOpExpenses = operatingExpensesExclSalary + payrollPaidPaise
        val totalOpExpensesPrev = operatingExpensesPrevExclSalary + payrollPaidPrev
        val estOperatingProfit = grossProfitPaise - totalOpExpenses
        val operatingMarginPct = Stage5Formatters.safeDividePct(estOperatingProfit, netSalesPaise)

        // Cash received strictly from actual payment records (never unpaid credit invoices)
        val invoiceCashReceived = salesPaymentsInPeriod
            .filter { !it.paymentMode.equals("CREDIT", ignoreCase = true) }
            .sumOf { it.amountPaise }
        val creditCollections = customerPaymentsInPeriod.sumOf { it.amountPaise }
        val cashReceivedPaise = invoiceCashReceived + creditCollections

        val customerOutstandingPaise = snapshot.customers.sumOf { it.outstandingBalancePaise.coerceAtLeast(0L) }
        val supplierOutstandingPaise = snapshot.suppliers.sumOf { it.currentBalancePaise.coerceAtLeast(0L) }

        val financialOverview = FinancialOverview(
            totalSalesPaise = grossSalesPaise,
            salesReturnsPaise = salesReturnsPaise,
            netSalesPaise = netSalesPaise,
            totalPurchasesPaise = totalPurchasesPaise,
            purchaseReturnsPaise = purchaseReturnsPaise,
            netPurchasesPaise = netPurchasesPaise,
            cogsPaise = rawCogsPeriod,
            grossProfitPaise = grossProfitPaise,
            grossMarginPct = grossMarginPct,
            totalOperatingExpensesPaise = totalOpExpenses,
            payrollPaidPaise = payrollPaidPaise,
            estimatedOperatingProfitPaise = estOperatingProfit,
            operatingMarginPct = operatingMarginPct,
            cashReceivedPaise = cashReceivedPaise,
            customerOutstandingPaise = customerOutstandingPaise,
            supplierOutstandingPaise = supplierOutstandingPaise,
            inventoryCostValuationPaise = valuationSummary.totalCostPaise,
            inventoryMrpValuationPaise = valuationSummary.totalMrpPaise,
            cogsFromPurchaseItemCount = cogsPurchaseLines,
            cogsFromBatchFallbackCount = cogsFallbackLines,
            cogsMissingCostCount = cogsMissingLines
        )

        // --- Sales Overview (Fixed rolling reference periods) ---
        val todayBounds = ReportDateRangeCalculator.resolve(ReportDatePreset.TODAY, nowMillis = nowMillis, tz = tz)
        val weekBounds = ReportDateRangeCalculator.resolve(ReportDatePreset.LAST_7_DAYS, nowMillis = nowMillis, tz = tz)
        val monthBounds = ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_MONTH, nowMillis = nowMillis, tz = tz)
        val yearBounds = ReportDateRangeCalculator.resolve(ReportDatePreset.THIS_YEAR, nowMillis = nowMillis, tz = tz)

        val periodInvCount = invoicesInPeriod.size
        val avgBill = if (periodInvCount > 0) grossSalesPaise / periodInvCount else 0L
        val uniqueCusts = invoicesInPeriod.map { it.customerId?.toString() ?: it.customerName.trim().lowercase() }
            .filter { it.isNotBlank() }.toSet().size

        val salesOverview = SalesOverview(
            todaySalesPaise = activeInvoicesAll.filter { todayBounds.contains(it.createdAt) }.sumOf { it.grandTotalPaise },
            weeklySalesPaise = activeInvoicesAll.filter { weekBounds.contains(it.createdAt) }.sumOf { it.grandTotalPaise },
            monthlySalesPaise = activeInvoicesAll.filter { monthBounds.contains(it.createdAt) }.sumOf { it.grandTotalPaise },
            yearlySalesPaise = activeInvoicesAll.filter { yearBounds.contains(it.createdAt) }.sumOf { it.grandTotalPaise },
            periodInvoicesCount = periodInvCount,
            averageBillValuePaise = avgBill,
            uniqueCustomersCount = uniqueCusts,
            salesReturnsCount = returnsInPeriod.size,
            salesReturnsPaise = salesReturnsPaise,
            cancelledInvoicesCount = cancelledInPeriod.size
        )

        // --- Medicine Profitability & Velocity ---
        val last90Start = nowMillis - (90L * DAY_MS)
        val slowDaysCutoff = nowMillis - (prefs.slowMovingDays.coerceAtLeast(15) * DAY_MS)
        val active90Invoices = activeInvoicesAll.filter { it.createdAt >= last90Start }.mapTo(mutableSetOf()) { it.id }
        val activeSlowInvoices = activeInvoicesAll.filter { it.createdAt >= slowDaysCutoff }.mapTo(mutableSetOf()) { it.id }

        val salesItemsByMedPeriod = itemsInPeriod.groupBy { it.medicineId }
        val returnItemsByMedPeriod = returnItemsInPeriod.groupBy { it.medicineId }
        val unitsSold90ByMed = snapshot.salesItems
            .filter { it.invoiceId in active90Invoices }
            .groupBy { it.medicineId }
            .mapValues { (_, list) -> list.sumOf { (it.quantity - it.returnedQty).coerceAtLeast(0) } }
        val soldSinceSlowCutoff = snapshot.salesItems
            .filter { it.invoiceId in activeSlowInvoices }
            .mapTo(mutableSetOf()) { it.medicineId }

        val stockByMed = snapshot.batches
            .filter { !it.isDisposedOrReturned && it.batchStatus !in setOf("DAMAGED", "QUARANTINED", "RETURNED") }
            .groupBy { it.medicineId }
        val valByMed = valuationSummary.rows.associateBy { it.medicineId }

        val medicineProfits = snapshot.medicines.map { med ->
            val soldItems = salesItemsByMedPeriod[med.id].orEmpty()
            val retItems = returnItemsByMedPeriod[med.id].orEmpty()
            val unitsSold = soldItems.sumOf { it.quantity }
            val returnedUnits = retItems.sumOf { it.returnQty }
            val netUnits = (unitsSold - returnedUnits).coerceAtLeast(0)
            val rev = (soldItems.sumOf { it.lineTotalPaise } - retItems.sumOf { it.refundPaise }).coerceAtLeast(0L)
            var missing = false
            val cogs = soldItems.sumOf { si ->
                val b = batchCostMap[si.batchId]
                if (b == null || b.source == CostSource.MISSING) missing = true
                val effQty = (si.quantity - (returnedQtyByItemPeriod[si.id] ?: 0)).coerceAtLeast(0)
                (b?.effectiveUnitPaise ?: 0L) * effQty
            }
            val profit = rev - cogs
            val margin = Stage5Formatters.safeDividePct(profit, rev)
            val currentStock = stockByMed[med.id].orEmpty().sumOf { it.availableStock }
            val stockCost = valByMed[med.id]?.costValuePaise ?: 0L
            val sold90 = unitsSold90ByMed[med.id] ?: 0
            val velocityTag = when {
                sold90 >= 30 || unitsSold >= 15 -> "FAST"
                sold90 == 0 && med.id !in soldSinceSlowCutoff -> "NON_MOVING"
                med.id !in soldSinceSlowCutoff || sold90 <= 3 -> "SLOW"
                else -> "NORMAL"
            }
            MedicineProfitRow(
                medicineId = med.id,
                medicineName = med.name,
                category = med.category,
                manufacturer = med.manufacturer,
                unitsSold = unitsSold,
                returnedUnits = returnedUnits,
                netUnitsSold = netUnits,
                salesRevenuePaise = rev,
                cogsPaise = cogs,
                grossProfitPaise = profit,
                marginPct = margin,
                currentStock = currentStock,
                stockCostValuePaise = stockCost,
                velocityTag = velocityTag,
                hasMissingCost = missing
            )
        }.sortedByDescending { it.grossProfitPaise }

        // --- Inventory Overview & Performance ---
        val refStartOfToday = ExpiryClassifier.startOfToday(tz)
        val nearExpiryDays = snapshot.settings.nearExpiryAlertDays.coerceAtLeast(30)

        val liveBatches = snapshot.batches.filter { !it.isDisposedOrReturned && it.availableStock > 0 }
        val expiredBatchList = liveBatches.filter { ExpiryClassifier.daysUntil(it.expiryDateMillis, refStartOfToday) < 0 }
        val nearExpiryBatchList = liveBatches.filter {
            val d = ExpiryClassifier.daysUntil(it.expiryDateMillis, refStartOfToday)
            d in 0..nearExpiryDays
        }
        val damagedBatchList = snapshot.batches.filter { it.batchStatus == "DAMAGED" && it.availableStock > 0 }

        fun batchValue(b: MedicineBatchEntity): Long =
            (batchCostMap[b.id]?.effectiveUnitPaise ?: GstEngine.toPaise(BigDecimal.valueOf(b.purchasePrice))) * b.availableStock

        val expiredVal = expiredBatchList.sumOf(::batchValue)
        val nearExpiryVal = nearExpiryBatchList.sumOf(::batchValue)
        val damagedVal = damagedBatchList.sumOf(::batchValue)

        val lowStockRows = mutableListOf<GenericReportRow>()
        val outOfStockRows = mutableListOf<GenericReportRow>()
        for (med in snapshot.medicines) {
            val avail = stockByMed[med.id].orEmpty()
                .filter { ExpiryClassifier.daysUntil(it.expiryDateMillis, refStartOfToday) >= 0 }
                .sumOf { it.availableStock }
            if (avail == 0) {
                outOfStockRows.add(GenericReportRow("oos_${med.id}", med.name, med.category, "Min: ${med.minStockLevel}", count = 0, status = "OUT"))
            } else if (avail <= med.minStockLevel) {
                lowStockRows.add(GenericReportRow("low_${med.id}", med.name, med.category, "Min: ${med.minStockLevel}", count = avail, status = "LOW"))
            }
        }

        val ageingBuckets = listOf(
            "0–30 Days" to (0..30),
            "31–90 Days" to (31..90),
            "91–180 Days" to (91..180),
            "181–365 Days" to (181..365),
            "> 1 Year" to (366..Int.MAX_VALUE)
        ).map { (label, range) ->
            val matched = liveBatches.filter { b ->
                val ageDays = ((nowMillis - b.manufacturingDateMillis) / DAY_MS).toInt().coerceAtLeast(0)
                ageDays in range
            }
            InventoryAgeingBucket(
                label = label,
                units = matched.sumOf { it.availableStock },
                valuePaise = matched.sumOf(::batchValue),
                batchCount = matched.size
            )
        }

        val avgInventoryValue = valuationSummary.totalCostPaise // best available offline single-snapshot basis
        val turnoverRatio = if (avgInventoryValue > 0L && rawCogsPeriod > 0L) {
            BigDecimal(rawCogsPeriod).divide(BigDecimal(avgInventoryValue), 2, RoundingMode.HALF_UP).toDouble()
        } else null
        val avgHoldingDays = if (turnoverRatio != null && turnoverRatio > 0.0) {
            BigDecimal(dateRange.daysCount).divide(BigDecimal.valueOf(turnoverRatio), 1, RoundingMode.HALF_UP).toDouble()
        } else null
        val netUnitsSoldPeriod = medicineProfits.sumOf { it.netUnitsSold }
        val totalAvailUnits = liveBatches.filter { ExpiryClassifier.daysUntil(it.expiryDateMillis, refStartOfToday) >= 0 }.sumOf { it.availableStock }
        val sellThroughPct = if (netUnitsSoldPeriod + totalAvailUnits > 0) {
            Stage5Formatters.safeDividePct(netUnitsSoldPeriod.toLong(), (netUnitsSoldPeriod + totalAvailUnits).toLong())
        } else null
        val avgDailyUnitsSold = if (dateRange.daysCount > 0) netUnitsSoldPeriod.toDouble() / dateRange.daysCount.toDouble() else 0.0
        val daysStockRemaining = if (avgDailyUnitsSold > 0.0) totalAvailUnits.toDouble() / avgDailyUnitsSold else null

        val inventoryOverview = InventoryOverview(
            totalMedicines = snapshot.medicines.size,
            totalAvailableUnits = totalAvailUnits,
            lowStockCount = lowStockRows.size,
            outOfStockCount = outOfStockRows.size,
            expiredStockUnits = expiredBatchList.sumOf { it.availableStock },
            expiredStockValuePaise = expiredVal,
            nearExpiryStockUnits = nearExpiryBatchList.sumOf { it.availableStock },
            nearExpiryStockValuePaise = nearExpiryVal,
            fastMovingCount = medicineProfits.count { it.velocityTag == "FAST" },
            slowMovingCount = medicineProfits.count { it.velocityTag == "SLOW" },
            nonMovingCount = medicineProfits.count { it.velocityTag == "NON_MOVING" }
        )

        val inventoryPerf = InventoryPerformanceReport(
            valuationMethod = valuationMethod,
            valuationSummary = valuationSummary,
            totalMedicines = snapshot.medicines.size,
            availableUnits = totalAvailUnits,
            lowStockMedicines = lowStockRows,
            outOfStockMedicines = outOfStockRows,
            expiredBatches = expiredBatchList.map { b ->
                val medName = medicineMap[b.medicineId]?.name ?: "Unknown"
                GenericReportRow("exp_${b.id}", medName, "Batch ${b.batchNumber}", "Exp: ${PharmacyFormatters.formatDate(b.expiryDateMillis)}", count = b.availableStock, amountPaise = batchValue(b), status = "EXPIRED")
            },
            nearExpiryBatches = nearExpiryBatchList.map { b ->
                val medName = medicineMap[b.medicineId]?.name ?: "Unknown"
                val daysLeft = ExpiryClassifier.daysUntil(b.expiryDateMillis, refStartOfToday)
                GenericReportRow("ne_${b.id}", medName, "Batch ${b.batchNumber}", "$daysLeft days left", count = b.availableStock, amountPaise = batchValue(b), status = "NEAR_EXPIRY")
            },
            expiredValuePaise = expiredVal,
            nearExpiryValuePaise = nearExpiryVal,
            damagedValuePaise = damagedVal,
            deadStockMedicines = medicineProfits.filter { it.velocityTag == "NON_MOVING" && it.currentStock > 0 }
                .map { GenericReportRow("dead_${it.medicineId}", it.medicineName, it.category, "Stock: ${it.currentStock}", count = it.currentStock, amountPaise = it.stockCostValuePaise, status = "DEAD") },
            fastMoving = medicineProfits.filter { it.velocityTag == "FAST" }.sortedByDescending { it.netUnitsSold },
            slowMoving = medicineProfits.filter { it.velocityTag == "SLOW" }.sortedBy { it.netUnitsSold },
            nonMoving = medicineProfits.filter { it.velocityTag == "NON_MOVING" }.sortedByDescending { it.stockCostValuePaise },
            ageingBuckets = ageingBuckets,
            cogsInPeriodPaise = rawCogsPeriod,
            avgInventoryValuePaise = avgInventoryValue,
            turnoverRatio = turnoverRatio,
            avgHoldingDays = avgHoldingDays,
            sellThroughRatePct = sellThroughPct,
            daysOfStockRemaining = daysStockRemaining,
            recentAdjustments = snapshot.stockAdjustments.filter { dateRange.contains(it.timestamp) }.take(50),
            recentMovements = snapshot.stockMovements.filter { dateRange.contains(it.timestamp) }.take(100),
            formulaDisclosure = "Turnover = Period COGS ÷ Current Cost Valuation (single-snapshot basis). Holding Days = Period Days ÷ Turnover. Sell-Through = Net Units Sold ÷ (Net Units Sold + Closing Units). Days Remaining = Available Units ÷ Avg Daily Units Sold."
        )

        // --- Profit & Loss Statement ---
        val rentPaise = approvedExpensesInPeriod.filter { it.categoryName.equals("Shop Rent", true) }.sumOf { it.amountPaise }
        val elecPaise = approvedExpensesInPeriod.filter { it.categoryName.equals("Electricity", true) }.sumOf { it.amountPaise }
        val transportPaise = approvedExpensesInPeriod.filter { it.categoryName.equals("Transportation", true) }.sumOf { it.amountPaise }
        val otherExpPaise = approvedExpensesInPeriod.filterNot {
            it.categoryName.equals(SALARY_CATEGORY_LOWER, true) ||
                it.categoryName.equals("Shop Rent", true) ||
                it.categoryName.equals("Electricity", true) ||
                it.categoryName.equals("Transportation", true)
        }.sumOf { it.amountPaise }

        val breakdownMap = approvedExpensesInPeriod
            .filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, true) }
            .groupBy { it.categoryName }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } to list.size }
            .toMutableMap()
        if (payrollPaidPaise > 0L) {
            breakdownMap["Staff Salaries (Payroll)"] = payrollPaidPaise to salaryPaymentsInPeriod.size
        }
        val expBreakdown = breakdownMap.entries
            .map { (cat, pair) ->
                ExpenseCategoryBreakdown(
                    category = cat,
                    amountPaise = pair.first,
                    count = pair.second,
                    percentOfTotal = Stage5Formatters.safeDividePct(pair.first, totalOpExpenses)
                )
            }
            .sortedByDescending { it.amountPaise }

        val pnl = ProfitAndLossReport(
            dateRange = dateRange,
            valuationMethod = valuationMethod,
            grossSalesPaise = grossSalesPaise,
            totalDiscountsPaise = totalDiscountsPaise,
            salesReturnsPaise = salesReturnsPaise,
            netSalesPaise = netSalesPaise,
            cogsPaise = rawCogsPeriod,
            grossProfitPaise = grossProfitPaise,
            grossMarginPct = grossMarginPct,
            salaryExpensesPaise = payrollPaidPaise,
            rentExpensesPaise = rentPaise,
            electricityExpensesPaise = elecPaise,
            transportExpensesPaise = transportPaise,
            otherExpensesPaise = otherExpPaise,
            totalOperatingExpensesPaise = totalOpExpenses,
            expenseBreakdown = expBreakdown,
            estimatedOperatingProfitPaise = estOperatingProfit,
            netMarginPct = operatingMarginPct,
            cogsPurchaseItemLines = cogsPurchaseLines,
            cogsBatchFallbackLines = cogsFallbackLines,
            cogsMissingCostLines = cogsMissingLines,
            excludedSalaryCategoryExpensePaise = excludedSalaryCatExpense,
            methodologyDisclosure = "COGS uses actual historical purchase batch costs (${valuationMethod.label}; $cogsPurchaseLines lines from purchase invoices, $cogsFallbackLines from batch cost fallback, $cogsMissingLines missing cost). Profit is never computed as Sales − Purchases. Approved 'Staff Salaries' expense entries (${GstEngine.formatPaise(excludedSalaryCatExpense)}) are excluded to avoid double-counting payroll payments. Operating profit is an operational estimate and does not replace formal accounting or tax filings."
        )

        // --- Trend Charts ---
        val useMonthlyBuckets = dateRange.daysCount > 62
        val salesTrend = buildTrendSeries(
            dateRange, useMonthlyBuckets, tz,
            primaryByBucket = invoicesInPeriod.groupBy { bucketKey(it.createdAt, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.grandTotalPaise } to list.size },
            secondaryByBucket = returnsInPeriod.groupBy { bucketKey(it.createdAt, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.totalRefundPaise } }
        )
        val purchaseTrend = buildTrendSeries(
            dateRange, useMonthlyBuckets, tz,
            primaryByBucket = purchasesInPeriod.groupBy { bucketKey(it.purchaseDateMillis, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.grandTotalPaise } to list.size },
            secondaryByBucket = purchaseReturnsInPeriod.groupBy { bucketKey(it.createdAt, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.totalReturnPaise } }
        )
        val expenseTrend = buildTrendSeries(
            dateRange, useMonthlyBuckets, tz,
            primaryByBucket = approvedExpensesInPeriod
                .filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, true) }
                .groupBy { bucketKey(it.expenseDateMillis, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.amountPaise } to list.size },
            secondaryByBucket = salaryPaymentsInPeriod
                .groupBy { bucketKey(it.paymentDateMillis, useMonthlyBuckets, tz) }
                .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
        )
        val profitTrend = buildProfitTrendSeries(
            dateRange, useMonthlyBuckets, tz,
            invoicesInPeriod, returnsInPeriod, itemsInPeriod, batchCostMap,
            approvedExpensesInPeriod.filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, true) },
            salaryPaymentsInPeriod
        )

        // --- Payment Method Slices ---
        val modeTotals = mutableMapOf<String, Pair<Long, Int>>()
        salesPaymentsInPeriod.forEach { sp ->
            val key = normalizePaymentMode(sp.paymentMode)
            val prev = modeTotals[key] ?: (0L to 0)
            modeTotals[key] = (prev.first + sp.amountPaise) to (prev.second + 1)
        }
        val totalPaymentModeSum = modeTotals.values.sumOf { it.first }
        val paymentSlices = modeTotals.entries
            .map { (mode, pair) ->
                ChartSlice(
                    label = mode,
                    valuePaise = pair.first,
                    count = pair.second,
                    percent = Stage5Formatters.safeDividePct(pair.first, totalPaymentModeSum)
                )
            }
            .sortedByDescending { it.valuePaise }

        // --- Purchase Analytics ---
        val purchaseItemsInPeriod = snapshot.purchaseItems.filter { pi ->
            purchasesInPeriod.any { it.id == pi.purchaseId }
        }
        val supplierBreakdown = purchasesInPeriod.groupBy { it.supplierId }
            .map { (supId, list) ->
                RankedEntityRow(
                    id = supId,
                    title = list.first().supplierName,
                    subtitle = "${list.size} invoices",
                    primaryAmountPaise = list.sumOf { it.grandTotalPaise },
                    secondaryAmountPaise = list.sumOf { it.balanceDuePaise },
                    quantity = list.sumOf { it.totalQuantity }
                )
            }
            .sortedByDescending { it.primaryAmountPaise }

        val medPurchaseBreakdown = purchaseItemsInPeriod.groupBy { it.medicineId }
            .map { (medId, list) ->
                RankedEntityRow(
                    id = medId,
                    title = list.first().medicineName,
                    subtitle = "${list.sumOf { it.quantity }} paid + ${list.sumOf { it.freeQuantity }} free",
                    primaryAmountPaise = list.sumOf { it.lineTotalPaise },
                    quantity = list.sumOf { it.quantity + it.freeQuantity }
                )
            }
            .sortedByDescending { it.primaryAmountPaise }

        val mfrPurchaseBreakdown = purchaseItemsInPeriod.groupBy { it.manufacturer.ifBlank { "Unspecified" } }
            .entries.mapIndexed { idx, (mfr, list) ->
                RankedEntityRow(
                    id = idx.toLong(),
                    title = mfr,
                    subtitle = "${list.size} line items",
                    primaryAmountPaise = list.sumOf { it.lineTotalPaise },
                    quantity = list.sumOf { it.quantity }
                )
            }
            .sortedByDescending { it.primaryAmountPaise }

        val batchPurchaseRows = purchaseItemsInPeriod.map { pi ->
            GenericReportRow(
                id = "pb_${pi.id}",
                col1 = pi.medicineName,
                col2 = "Batch ${pi.batchNumber}",
                col3 = "Exp ${PharmacyFormatters.formatDate(pi.expiryDateMillis)}",
                count = pi.quantity + pi.freeQuantity,
                amountPaise = pi.lineTotalPaise,
                taxPaise = pi.cgstPaise + pi.sgstPaise + pi.igstPaise
            )
        }

        // Price History across ALL historical purchase items for trend detection
        val purchaseDateById = snapshot.purchaseInvoices.associate { it.id to it.purchaseDateMillis }
        val priceHistory = snapshot.purchaseItems.groupBy { it.medicineId }
            .map { (medId, list) ->
                val sorted = list.sortedBy { purchaseDateById[it.purchaseId] ?: it.id }
                val prices = sorted.map { it.purchasePricePaise }.filter { it > 0L }
                val latest = prices.lastOrNull() ?: 0L
                val prev = if (prices.size >= 2) prices[prices.size - 2] else null
                val changePct = if (prev != null && prev > 0L) {
                    Stage5Formatters.safeDividePct(latest - prev, prev)
                } else null
                val avg = if (prices.isNotEmpty()) prices.sum() / prices.size else 0L
                MedicinePriceHistoryRow(
                    medicineId = medId,
                    medicineName = sorted.last().medicineName,
                    purchaseCount = prices.size,
                    minPricePaise = prices.minOrNull() ?: 0L,
                    avgPricePaise = avg,
                    maxPricePaise = prices.maxOrNull() ?: 0L,
                    latestPricePaise = latest,
                    changePctFromPrev = changePct
                )
            }
            .sortedByDescending { kotlin.math.abs(it.changePctFromPrev ?: 0.0) }

        val avgPurchaseFreq = if (purchasesInPeriod.size >= 2) {
            dateRange.daysCount.toDouble() / purchasesInPeriod.size.toDouble()
        } else 0.0

        val purchaseAnalytics = PurchaseAnalyticsReport(
            dateRange = dateRange,
            totalInvoices = purchasesInPeriod.size,
            totalPurchasesPaise = totalPurchasesPaise,
            totalReturnsPaise = purchaseReturnsPaise,
            netPurchasesPaise = netPurchasesPaise,
            totalDiscountsPaise = purchasesInPeriod.sumOf { it.discountTotalPaise },
            totalTaxPaise = purchasesInPeriod.sumOf { it.taxTotalPaise },
            totalPaidOnInvoicesPaise = purchasesInPeriod.sumOf { it.amountPaidPaise },
            totalOutstandingPaise = purchasesInPeriod.sumOf { it.balanceDuePaise },
            dailyTrend = buildTrendSeries(
                dateRange, false, tz,
                purchasesInPeriod.groupBy { bucketKey(it.purchaseDateMillis, false, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.grandTotalPaise } to list.size },
                emptyMap()
            ).takeLast(14),
            monthlyTrend = buildTrendSeries(
                dateRange, true, tz,
                snapshot.purchaseInvoices.groupBy { bucketKey(it.purchaseDateMillis, true, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.grandTotalPaise } to list.size },
                emptyMap()
            ),
            supplierBreakdown = supplierBreakdown,
            medicineBreakdown = medPurchaseBreakdown,
            manufacturerBreakdown = mfrPurchaseBreakdown,
            batchBreakdown = batchPurchaseRows,
            priceHistory = priceHistory,
            poTotalCount = snapshot.purchaseOrders.size,
            poFulfilledCount = snapshot.purchaseOrders.count { it.status == "RECEIVED" },
            poPendingCount = snapshot.purchaseOrders.count { it.status in setOf("DRAFT", "APPROVED", "SENT", "PARTIAL_RECEIVED") },
            avgPurchaseFrequencyDays = avgPurchaseFreq
        )

        // --- Customer Analytics ---
        val customerProfitById = mutableMapOf<Long, Long>()
        itemsInPeriod.forEach { si ->
            val inv = invoicesInPeriod.firstOrNull { it.id == si.invoiceId }
            val cid = inv?.customerId ?: return@forEach
            val basis = batchCostMap[si.batchId]?.effectiveUnitPaise ?: 0L
            val effQty = (si.quantity - (returnedQtyByItemPeriod[si.id] ?: 0)).coerceAtLeast(0)
            val lineProfit = si.lineTotalPaise - (basis * effQty)
            customerProfitById[cid] = (customerProfitById[cid] ?: 0L) + lineProfit
        }

        val allInvByCust = activeInvoicesAll.filter { it.customerId != null }.groupBy { it.customerId!! }
        val periodInvByCust = invoicesInPeriod.filter { it.customerId != null }.groupBy { it.customerId!! }
        val highValueThresholdPaise = 500_000L // ₹5,000+ in selected period

        val custRows = snapshot.customers.filter { !it.isWalkIn }.map { cust ->
            val pInvs = periodInvByCust[cust.id].orEmpty()
            val allInvs = allInvByCust[cust.id].orEmpty()
            val totalSales = pInvs.sumOf { it.grandTotalPaise }
            val invCount = pInvs.size
            val lastMillis = allInvs.maxOfOrNull { it.createdAt }
            val daysSince = lastMillis?.let { ((nowMillis - it) / DAY_MS).toInt().coerceAtLeast(0) }
            val isOverdue = cust.outstandingBalancePaise > 0L && allInvs.any {
                it.balanceDuePaise > 0L && ((nowMillis - it.createdAt) / DAY_MS) >= prefs.overdueSupplierDays
            }
            val segment = when {
                isOverdue -> CustomerSegment.OVERDUE
                cust.outstandingBalancePaise > 0L -> CustomerSegment.CREDIT
                totalSales >= highValueThresholdPaise -> CustomerSegment.HIGH_VALUE
                dateRange.contains(cust.createdAt) -> CustomerSegment.NEW
                daysSince == null || daysSince >= 60 -> CustomerSegment.INACTIVE
                else -> CustomerSegment.REGULAR
            }
            CustomerAnalyticsRow(
                customerId = cust.id,
                name = cust.name,
                mobile = cust.mobile,
                customerType = cust.customerType,
                segment = segment,
                invoiceCount = invCount,
                totalSalesPaise = totalSales,
                totalProfitContributionPaise = customerProfitById[cust.id] ?: 0L,
                avgBillValuePaise = if (invCount > 0) totalSales / invCount else 0L,
                outstandingPaise = cust.outstandingBalancePaise,
                lastPurchaseMillis = lastMillis,
                daysSinceLastPurchase = daysSince
            )
        }.sortedByDescending { it.totalSalesPaise }

        val customerAnalytics = CustomerAnalyticsReport(
            totalCustomers = custRows.size,
            activeCustomers = custRows.count { it.invoiceCount > 0 },
            newCustomersInPeriod = snapshot.customers.count { !it.isWalkIn && dateRange.contains(it.createdAt) },
            creditCustomersCount = custRows.count { it.outstandingPaise > 0L },
            overdueCustomersCount = custRows.count { it.segment == CustomerSegment.OVERDUE },
            inactiveCustomersCount = custRows.count { it.segment == CustomerSegment.INACTIVE },
            totalOutstandingPaise = custRows.sumOf { it.outstandingPaise.coerceAtLeast(0L) },
            rows = custRows
        )

        val topCustomers = custRows.filter { it.totalSalesPaise > 0L }.take(8).map {
            RankedEntityRow(it.customerId, it.name, "${it.invoiceCount} bills • ${it.segment.label}", it.totalSalesPaise, it.outstandingPaise, it.invoiceCount)
        }

        // --- Supplier Analytics ---
        val supRows = snapshot.suppliers.map { sup ->
            val pInvs = purchasesInPeriod.filter { it.supplierId == sup.id }
            val pRets = purchaseReturnsInPeriod.filter { it.supplierId == sup.id }
            val pPos = snapshot.purchaseOrders.filter { it.supplierId == sup.id }
            val totPurch = pInvs.sumOf { it.grandTotalPaise }
            val totRet = pRets.sumOf { it.totalReturnPaise }
            val avgFreq = if (pInvs.size >= 2) dateRange.daysCount.toDouble() / pInvs.size else null
            val fulfilled = pPos.count { it.status == "RECEIVED" }
            val pending = pPos.count { it.status in setOf("DRAFT", "APPROVED", "SENT", "PARTIAL_RECEIVED") }
            val deliveryNote = when {
                pPos.isEmpty() -> "No PO history yet"
                fulfilled == 0 -> "No completed POs yet"
                else -> "$fulfilled/${pPos.size} POs received"
            }
            SupplierAnalyticsRow(
                supplierId = sup.id,
                name = sup.name,
                gstin = sup.gstin,
                invoiceCount = pInvs.size,
                totalPurchasePaise = totPurch,
                totalReturnsPaise = totRet,
                returnRatePct = Stage5Formatters.safeDividePct(totRet, totPurch),
                pendingPayablePaise = sup.currentBalancePaise.coerceAtLeast(0L),
                poCompletedCount = fulfilled,
                poPendingCount = pending,
                avgFrequencyDays = avgFreq,
                deliveryNote = deliveryNote
            )
        }.sortedByDescending { it.totalPurchasePaise }

        val supplierAnalytics = SupplierAnalyticsReport(
            totalSuppliers = supRows.size,
            activeSuppliersInPeriod = supRows.count { it.invoiceCount > 0 },
            totalPayablePaise = supRows.sumOf { it.pendingPayablePaise },
            rows = supRows,
            dataCompletenessNote = "Delivery performance is displayed only when Purchase Orders have completed receipts. Suppliers are not auto-ranked when historical delivery data is incomplete."
        )

        // --- Expense Analytics ---
        val pendingDrafts = snapshot.expenses.filter { it.approvalStatus == "DRAFT" }
        val activeRecurring = snapshot.recurringExpenses.filter { it.isActive }
        val estRecurringMonthly = activeRecurring.sumOf { rec ->
            when (rec.frequency.uppercase()) {
                "WEEKLY" -> rec.amountPaise * 4L
                "QUARTERLY" -> rec.amountPaise / 3L
                "YEARLY" -> rec.amountPaise / 12L
                else -> rec.amountPaise
            }
        }
        val momExpenseGrowth = if (totalOpExpensesPrev > 0L) {
            Stage5Formatters.safeDividePct(totalOpExpenses - totalOpExpensesPrev, totalOpExpensesPrev)
        } else null
        val expVsSalesPct = if (netSalesPaise > 0L) Stage5Formatters.safeDividePct(totalOpExpenses, netSalesPaise) else null

        val expenseAnalytics = ExpenseAnalyticsReport(
            dateRange = dateRange,
            approvedExpensesTotalPaise = operatingExpensesExclSalary,
            payrollPaidInPeriodPaise = payrollPaidPaise,
            combinedOutflowPaise = totalOpExpenses,
            pendingDraftCount = pendingDrafts.size,
            pendingDraftPaise = pendingDrafts.sumOf { it.amountPaise },
            recurringActiveCount = activeRecurring.size,
            recurringMonthlyEstPaise = estRecurringMonthly,
            dailyAveragePaise = totalOpExpenses / dateRange.daysCount.coerceAtLeast(1),
            expenseVsSalesRatioPct = expVsSalesPct,
            momGrowthPct = momExpenseGrowth,
            categoryBreakdown = expBreakdown,
            dailyTrend = buildTrendSeries(
                dateRange, false, tz,
                approvedExpensesInPeriod.filterNot { it.categoryName.equals(SALARY_CATEGORY_LOWER, true) }
                    .groupBy { bucketKey(it.expenseDateMillis, false, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.amountPaise } to list.size },
                salaryPaymentsInPeriod.groupBy { bucketKey(it.paymentDateMillis, false, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
            ).takeLast(14),
            monthlyTrend = buildTrendSeries(
                dateRange, true, tz,
                snapshot.expenses.filter { it.approvalStatus == "APPROVED" && !it.categoryName.equals(SALARY_CATEGORY_LOWER, true) }
                    .groupBy { bucketKey(it.expenseDateMillis, true, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.amountPaise } to list.size },
                snapshot.salaryPayments.groupBy { bucketKey(it.paymentDateMillis, true, tz) }
                    .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
            ),
            topExpenses = approvedExpensesInPeriod.sortedByDescending { it.amountPaise }.take(15)
        )

        // --- Employee Performance Analytics ---
        val startDateKey = ReportDateRangeCalculator.dayKey(dateRange.startMillis, tz)
        val endDateKey = ReportDateRangeCalculator.dayKey(dateRange.endMillis, tz)
        val attendanceInPeriod = snapshot.attendance.filter { it.dateKey in startDateKey..endDateKey }
        val startMonthKey = ReportDateRangeCalculator.monthKey(dateRange.startMillis, tz)
        val endMonthKey = ReportDateRangeCalculator.monthKey(dateRange.endMillis, tz)
        val salariesInPeriod = snapshot.salaries.filter { it.monthKey in startMonthKey..endMonthKey }

        val empRows = snapshot.employees.map { emp ->
            val att = attendanceInPeriod.filter { it.employeeId == emp.id }
            val salPaid = salaryPaymentsInPeriod.filter { it.employeeId == emp.id }.sumOf { it.amountPaise }
            val salDue = salariesInPeriod.filter { it.employeeId == emp.id }
                .sumOf { (it.netPayablePaise - it.paidPaise).coerceAtLeast(0L) }
            // Match invoices strictly when cashierName matches employee full name (case-insensitive)
            val assocBills = invoicesInPeriod.filter {
                it.cashierName.trim().equals(emp.fullName.trim(), ignoreCase = true)
            }
            val assocSales = assocBills.sumOf { it.grandTotalPaise }
            val assocAdj = snapshot.stockAdjustments.count {
                dateRange.contains(it.timestamp) && it.authorizedBy.trim().equals(emp.fullName.trim(), ignoreCase = true)
            }
            EmployeeAnalyticsRow(
                employeeId = emp.id,
                employeeCode = emp.employeeCode,
                fullName = emp.fullName,
                designation = emp.designation,
                presentDays = att.count { it.status == "PRESENT" },
                halfDays = att.count { it.status == "HALF_DAY" },
                leaveDays = att.count { it.status == "LEAVE" },
                absentDays = att.count { it.status == "ABSENT" },
                salaryPaidPaise = salPaid,
                salaryDuePaise = salDue,
                associatedBillsCount = assocBills.size,
                associatedSalesPaise = assocSales,
                avgBillValuePaise = if (assocBills.isNotEmpty()) assocSales / assocBills.size else 0L,
                authorizedAdjustmentsCount = assocAdj
            )
        }

        val employeeAnalytics = EmployeeAnalyticsReport(
            dateRange = dateRange,
            activeEmployeesCount = snapshot.employees.count { it.status == "ACTIVE" },
            totalSalaryPaidPaise = empRows.sumOf { it.salaryPaidPaise },
            totalSalaryPendingPaise = empRows.sumOf { it.salaryDuePaise },
            rows = empRows,
            recentLogs = snapshot.activityLogs.filter { dateRange.contains(it.timestamp) }.take(60),
            attributionNote = "Sales bills & stock adjustments are attributed to an employee only when the invoice cashier name or adjustment author matches the employee's full name. Salary figures are restricted to Owner & Accountant roles."
        )

        // --- GST & Tax Reporting ---
        val gstReport = computeGstReport(
            dateRange = dateRange,
            rateFilter = gstRateFilter,
            invoicesInPeriod = invoicesInPeriod,
            itemsInPeriod = itemsInPeriod,
            returnsInPeriod = returnsInPeriod,
            returnItemsInPeriod = returnItemsInPeriod,
            purchasesInPeriod = purchasesInPeriod,
            purchaseItemsInPeriod = purchaseItemsInPeriod,
            purchaseReturnsInPeriod = purchaseReturnsInPeriod
        )

        // --- Cash Flow & Payment Analytics ---
        val cashSalesIn = salesPaymentsInPeriod.filter { normalizePaymentMode(it.paymentMode) == "CASH" }.sumOf { it.amountPaise }
        val upiIn = salesPaymentsInPeriod.filter { normalizePaymentMode(it.paymentMode) == "UPI" }.sumOf { it.amountPaise }
        val cardIn = salesPaymentsInPeriod.filter { normalizePaymentMode(it.paymentMode) == "CARD" }.sumOf { it.amountPaise }
        val bankIn = salesPaymentsInPeriod.filter { normalizePaymentMode(it.paymentMode) == "BANK" }.sumOf { it.amountPaise }
        val totalInflows = cashSalesIn + upiIn + cardIn + bankIn + creditCollections

        val supplierOut = purchasePaymentsInPeriod.sumOf { it.amountPaise }
        val expOut = operatingExpensesExclSalary
        val salOut = payrollPaidPaise
        val refundOut = returnsInPeriod.filter { !it.refundMode.equals("CREDIT_NOTE", true) }.sumOf { it.totalRefundPaise }
        val totalOutflows = supplierOut + expOut + salOut + refundOut
        val netFlow = totalInflows - totalOutflows
        val closingCash = prefs.openingCashPaise + netFlow

        val dailyFlowTrend = buildTrendSeries(
            dateRange, false, tz,
            primaryByBucket = (salesPaymentsInPeriod.filter { !it.paymentMode.equals("CREDIT", true) }
                .groupBy { bucketKey(it.paidAt, false, tz) }
                .mapValues { (_, list) -> list.sumOf { it.amountPaise } to list.size }),
            secondaryByBucket = purchasePaymentsInPeriod
                .groupBy { bucketKey(it.paymentDateMillis, false, tz) }
                .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
        ).takeLast(14)

        val cashFlow = CashFlowReport(
            dateRange = dateRange,
            openingCashPaise = prefs.openingCashPaise,
            cashSalesReceivedPaise = cashSalesIn,
            upiReceivedPaise = upiIn,
            cardReceivedPaise = cardIn,
            bankReceivedPaise = bankIn,
            customerCreditCollectionsPaise = creditCollections,
            totalInflowsPaise = totalInflows,
            supplierPaymentsPaise = supplierOut,
            operatingExpenseOutflowsPaise = expOut,
            salaryOutflowsPaise = salOut,
            salesRefundOutflowsPaise = refundOut,
            totalOutflowsPaise = totalOutflows,
            netCashFlowPaise = netFlow,
            closingCashPaise = closingCash,
            unpaidInvoicesInPeriodPaise = invoicesInPeriod.sumOf { it.balanceDuePaise },
            unpaidPurchasesInPeriodPaise = purchasesInPeriod.sumOf { it.balanceDuePaise },
            paymentModeSlices = paymentSlices,
            dailyFlowTrend = dailyFlowTrend
        )

        // --- Period Comparisons ---
        val comparisons = listOf(
            makeComparison("Net Sales", netSalesPaise, netSalesPrev),
            makeComparison("Gross Profit", grossProfitPaise, grossProfitPrev),
            makeComparison("Purchases", totalPurchasesPaise, totalPurchasesPrev),
            makeComparison("Operating Expenses", totalOpExpenses, totalOpExpensesPrev),
            makeComparison("Est. Operating Profit", estOperatingProfit, grossProfitPrev - totalOpExpensesPrev)
        )

        val topMedicines = medicineProfits.filter { it.salesRevenuePaise > 0L }.take(8).map {
            RankedEntityRow(it.medicineId, it.medicineName, "${it.netUnitsSold} units • ${Stage5Formatters.formatPercentPlain(it.marginPct)} margin", it.salesRevenuePaise, it.grossProfitPaise, it.netUnitsSold)
        }

        // --- Rule-Based Insights & Smart Alerts (strictly backed by actual DB numbers) ---
        val periodTag = "${dateRange.preset.name}_${dateRange.startMillis / DAY_MS}"
        val insights = generateInsights(
            periodTag, dateRange, netSalesPaise, netSalesPrev, grossMarginPct, grossMarginPrevPct,
            totalOpExpenses, totalOpExpensesPrev, topMedicines, medicineProfits, expiredVal, nowMillis
        )
        val alerts = generateAlerts(
            periodTag, prefs, netSalesPaise, netSalesPrev, totalOpExpenses, totalOpExpensesPrev,
            grossMarginPct, grossMarginPrevPct, customerOutstandingPaise,
            snapshot.purchaseInvoices, expiredVal, outOfStockRows.size, lowStockRows.size,
            snapshot.stockAdjustments, priceHistory, medicineProfits, nowMillis
        )

        return BiDashboardBundle(
            dateRange = dateRange,
            valuationMethod = valuationMethod,
            generatedAtMillis = nowMillis,
            financial = financialOverview,
            sales = salesOverview,
            inventory = inventoryOverview,
            salesTrend = salesTrend,
            profitTrend = profitTrend,
            expenseTrend = expenseTrend,
            purchaseTrend = purchaseTrend,
            paymentSlices = paymentSlices,
            topMedicines = topMedicines,
            topCustomers = topCustomers,
            topSuppliers = supplierBreakdown.take(8),
            comparisons = comparisons,
            generatedInsights = insights,
            generatedAlerts = alerts,
            pnl = pnl,
            purchaseAnalytics = purchaseAnalytics,
            medicineProfits = medicineProfits,
            inventoryPerf = inventoryPerf,
            customerAnalytics = customerAnalytics,
            supplierAnalytics = supplierAnalytics,
            expenseAnalytics = expenseAnalytics,
            employeeAnalytics = employeeAnalytics,
            gstReport = gstReport,
            cashFlow = cashFlow
        )
    }

    /**
     * Builds any of the 20 Sales Reports dynamically from real Room records.
     */
    fun buildSalesReport(
        type: SalesReportType,
        snapshot: AnalyticsDataSnapshot,
        dateRange: DateRangeBounds,
        searchQuery: String = "",
        tz: TimeZone = TimeZone.getDefault()
    ): SalesReportResult {
        val medMap = snapshot.medicines.associateBy { it.id }
        val activeInvoices = snapshot.salesInvoices.filter { it.status != "CANCELLED" && dateRange.contains(it.createdAt) }
        val activeIds = activeInvoices.mapTo(mutableSetOf()) { it.id }
        val items = snapshot.salesItems.filter { it.invoiceId in activeIds }
        val returns = snapshot.salesReturns.filter { dateRange.contains(it.createdAt) }
        val cancelled = snapshot.salesInvoices.filter { it.status == "CANCELLED" && dateRange.contains(it.createdAt) }
        val payments = snapshot.salesPayments.filter { sp -> sp.invoiceId in activeIds && dateRange.contains(sp.paidAt) }

        fun matchesQuery(vararg texts: String): Boolean {
            if (searchQuery.isBlank()) return true
            val q = searchQuery.trim().lowercase()
            return texts.any { it.lowercase().contains(q) }
        }

        val (headers, rows, footnote) = when (type) {
            SalesReportType.DAILY_SALES, SalesReportType.DATE_WISE -> {
                val grouped = activeInvoices.groupBy { ReportDateRangeCalculator.dayKey(it.createdAt, tz) }.toSortedMap(reverseOrder())
                Triple(
                    listOf("Date", "Invoices", "Discount", "GST", "Total"),
                    grouped.map { (day, list) ->
                        GenericReportRow(
                            day, day, "${list.size} bills",
                            count = list.size,
                            amountPaise = list.sumOf { it.grandTotalPaise },
                            discountPaise = list.sumOf { it.itemDiscountTotalPaise + it.invoiceDiscountPaise },
                            taxPaise = list.sumOf { it.taxTotalPaise }
                        )
                    }.filter { matchesQuery(it.col1) },
                    "Active non-cancelled invoices grouped by local calendar date."
                )
            }
            SalesReportType.WEEKLY_SALES -> {
                val cal = Calendar.getInstance(tz)
                val grouped = activeInvoices.groupBy {
                    cal.timeInMillis = it.createdAt
                    "${cal.get(Calendar.YEAR)}-W${cal.get(Calendar.WEEK_OF_YEAR).toString().padStart(2, '0')}"
                }.toSortedMap(reverseOrder())
                Triple(
                    listOf("Week", "Invoices", "Tax", "Total"),
                    grouped.map { (wk, list) ->
                        GenericReportRow(wk, wk, "${list.size} bills", count = list.size, amountPaise = list.sumOf { it.grandTotalPaise }, taxPaise = list.sumOf { it.taxTotalPaise })
                    }.filter { matchesQuery(it.col1) },
                    "ISO-style local week buckets."
                )
            }
            SalesReportType.MONTHLY_SALES -> {
                val grouped = activeInvoices.groupBy { ReportDateRangeCalculator.monthKey(it.createdAt, tz) }.toSortedMap(reverseOrder())
                Triple(
                    listOf("Month", "Invoices", "Tax", "Total"),
                    grouped.map { (mk, list) ->
                        GenericReportRow(mk, ReportDateRangeCalculator.shortMonthLabel(mk), "${list.size} bills", count = list.size, amountPaise = list.sumOf { it.grandTotalPaise }, taxPaise = list.sumOf { it.taxTotalPaise })
                    }.filter { matchesQuery(it.col1) },
                    "Monthly totals excluding cancelled bills."
                )
            }
            SalesReportType.YEARLY_SALES -> {
                val cal = Calendar.getInstance(tz)
                val grouped = activeInvoices.groupBy {
                    cal.timeInMillis = it.createdAt
                    cal.get(Calendar.YEAR).toString()
                }.toSortedMap(reverseOrder())
                Triple(
                    listOf("Year", "Invoices", "Tax", "Total"),
                    grouped.map { (yr, list) ->
                        GenericReportRow(yr, yr, "${list.size} bills", count = list.size, amountPaise = list.sumOf { it.grandTotalPaise }, taxPaise = list.sumOf { it.taxTotalPaise })
                    }.filter { matchesQuery(it.col1) },
                    "Calendar year summary."
                )
            }
            SalesReportType.INVOICE_WISE -> Triple(
                listOf("Invoice #", "Customer", "Mode", "Status", "Amount"),
                activeInvoices.filter { matchesQuery(it.invoiceNumber, it.customerName, it.primaryPaymentMode) }
                    .map {
                        GenericReportRow(
                            "inv_${it.id}", it.invoiceNumber, it.customerName, it.primaryPaymentMode,
                            PharmacyFormatters.formatDate(it.createdAt),
                            count = it.totalQuantity, amountPaise = it.grandTotalPaise,
                            discountPaise = it.itemDiscountTotalPaise + it.invoiceDiscountPaise,
                            taxPaise = it.taxTotalPaise, status = it.paymentStatus
                        )
                    },
                "Complete invoice register for selected date range."
            )
            SalesReportType.MEDICINE_WISE -> {
                val grouped = items.groupBy { it.medicineId }
                Triple(
                    listOf("Medicine", "Qty", "Tax", "Revenue"),
                    grouped.map { (medId, list) ->
                        val name = list.first().medicineName
                        GenericReportRow(
                            "med_$medId", name, list.first().hsnCode,
                            count = list.sumOf { (it.quantity - it.returnedQty).coerceAtLeast(0) },
                            amountPaise = list.sumOf { it.lineTotalPaise },
                            discountPaise = list.sumOf { it.discountPaise },
                            taxPaise = list.sumOf { it.cgstPaise + it.sgstPaise + it.igstPaise }
                        )
                    }.filter { matchesQuery(it.col1, it.col2) }.sortedByDescending { it.amountPaise },
                    "Net sold quantities adjusted for returned items."
                )
            }
            SalesReportType.CATEGORY_WISE -> {
                val grouped = items.groupBy { medMap[it.medicineId]?.category?.ifBlank { "Uncategorized" } ?: "Uncategorized" }
                Triple(
                    listOf("Category", "Units", "Tax", "Revenue"),
                    grouped.map { (cat, list) ->
                        GenericReportRow("cat_$cat", cat, "${list.size} lines", count = list.sumOf { it.quantity }, amountPaise = list.sumOf { it.lineTotalPaise }, taxPaise = list.sumOf { it.cgstPaise + it.sgstPaise + it.igstPaise })
                    }.filter { matchesQuery(it.col1) }.sortedByDescending { it.amountPaise },
                    "Grouped by medicine category."
                )
            }
            SalesReportType.MANUFACTURER_WISE -> {
                val grouped = items.groupBy { medMap[it.medicineId]?.manufacturer?.ifBlank { "Unspecified" } ?: "Unspecified" }
                Triple(
                    listOf("Manufacturer", "Units", "Tax", "Revenue"),
                    grouped.map { (mfr, list) ->
                        GenericReportRow("mfr_$mfr", mfr, "${list.size} lines", count = list.sumOf { it.quantity }, amountPaise = list.sumOf { it.lineTotalPaise }, taxPaise = list.sumOf { it.cgstPaise + it.sgstPaise + it.igstPaise })
                    }.filter { matchesQuery(it.col1) }.sortedByDescending { it.amountPaise },
                    "Grouped by medicine manufacturer/brand."
                )
            }
            SalesReportType.CUSTOMER_WISE -> {
                val grouped = activeInvoices.groupBy { it.customerId?.toString() ?: it.customerName }
                Triple(
                    listOf("Customer", "Bills", "Due", "Sales"),
                    grouped.map { (key, list) ->
                        GenericReportRow(
                            "cust_$key", list.first().customerName, "${list.size} bills",
                            count = list.size, amountPaise = list.sumOf { it.grandTotalPaise },
                            secondaryAmountPaise = list.sumOf { it.balanceDuePaise }
                        )
                    }.filter { matchesQuery(it.col1) }.sortedByDescending { it.amountPaise },
                    "Shows period sales and remaining due on those invoices."
                )
            }
            SalesReportType.CASH_SALES -> paymentModeReport("CASH", payments, activeInvoices, searchQuery)
            SalesReportType.UPI_SALES -> paymentModeReport("UPI", payments, activeInvoices, searchQuery)
            SalesReportType.CARD_SALES -> paymentModeReport("CARD", payments, activeInvoices, searchQuery)
            SalesReportType.CREDIT_SALES -> Triple(
                listOf("Invoice #", "Customer", "Paid", "Due"),
                activeInvoices.filter { it.balanceDuePaise > 0L || it.primaryPaymentMode.equals("CREDIT", true) }
                    .filter { matchesQuery(it.invoiceNumber, it.customerName) }
                    .map {
                        GenericReportRow("cr_${it.id}", it.invoiceNumber, it.customerName, PharmacyFormatters.formatDate(it.createdAt), count = 1, amountPaise = it.balanceDuePaise, secondaryAmountPaise = it.amountPaidPaise, status = it.paymentStatus)
                    },
                "Unpaid/partial credit invoices in selected range (not counted as cash receipts)."
            )
            SalesReportType.SALES_RETURNS -> Triple(
                listOf("Credit Note", "Invoice #", "Customer", "Refund"),
                returns.filter { matchesQuery(it.creditNoteNumber, it.invoiceNumber, it.customerName, it.reason) }
                    .map {
                        GenericReportRow("ret_${it.id}", it.creditNoteNumber, it.invoiceNumber, it.customerName, it.reason, count = it.restoredUnits + it.damagedOrExpiredUnits, amountPaise = it.totalRefundPaise, status = it.refundMode)
                    },
                "Issued sales return credit notes."
            )
            SalesReportType.DISCOUNT_REPORT -> Triple(
                listOf("Invoice #", "Customer", "Bill Amt", "Discount"),
                activeInvoices.filter { (it.itemDiscountTotalPaise + it.invoiceDiscountPaise) > 0L }
                    .filter { matchesQuery(it.invoiceNumber, it.customerName) }
                    .map {
                        val disc = it.itemDiscountTotalPaise + it.invoiceDiscountPaise
                        GenericReportRow("dsc_${it.id}", it.invoiceNumber, it.customerName, PharmacyFormatters.formatDate(it.createdAt), count = 1, amountPaise = disc, secondaryAmountPaise = it.grandTotalPaise, discountPaise = disc)
                    }.sortedByDescending { it.amountPaise },
                "Combines line-item and invoice-level discounts."
            )
            SalesReportType.AVERAGE_BILL_VALUE -> {
                val grouped = activeInvoices.groupBy { ReportDateRangeCalculator.dayKey(it.createdAt, tz) }.toSortedMap(reverseOrder())
                Triple(
                    listOf("Date", "Bills", "Total", "Avg Bill"),
                    grouped.map { (day, list) ->
                        val total = list.sumOf { it.grandTotalPaise }
                        val avg = if (list.isNotEmpty()) total / list.size else 0L
                        GenericReportRow("abv_$day", day, "${list.size} bills", count = list.size, amountPaise = avg, secondaryAmountPaise = total)
                    }.filter { matchesQuery(it.col1) },
                    "Average Bill Value = Day Gross Sales ÷ Day Invoice Count."
                )
            }
            SalesReportType.HOURLY_TREND -> {
                val cal = Calendar.getInstance(tz)
                val grouped = activeInvoices.groupBy {
                    cal.timeInMillis = it.createdAt
                    cal.get(Calendar.HOUR_OF_DAY)
                }.toSortedMap()
                Triple(
                    listOf("Hour", "Bills", "Total"),
                    grouped.map { (hr, list) ->
                        val label = String.format(Locale.ENGLISH, "%02d:00–%02d:59", hr, hr)
                        GenericReportRow("hr_$hr", label, "${list.size} bills", count = list.size, amountPaise = list.sumOf { it.grandTotalPaise })
                    }.filter { matchesQuery(it.col1) },
                    "Peak billing hours in local device timezone."
                )
            }
            SalesReportType.SALESPERSON_WISE -> {
                val grouped = activeInvoices.groupBy { it.cashierName.ifBlank { "Unassigned" } }
                Triple(
                    listOf("Staff / Cashier", "Bills", "Avg", "Sales"),
                    grouped.map { (staff, list) ->
                        val sum = list.sumOf { it.grandTotalPaise }
                        GenericReportRow("sp_$staff", staff, "${list.size} bills", count = list.size, amountPaise = sum, secondaryAmountPaise = if (list.isNotEmpty()) sum / list.size else 0L)
                    }.filter { matchesQuery(it.col1) }.sortedByDescending { it.amountPaise },
                    "Attributed using invoice cashier field."
                )
            }
            SalesReportType.CANCELLED_INVOICES -> Triple(
                listOf("Invoice #", "Customer", "Reason", "Amount"),
                cancelled.filter { matchesQuery(it.invoiceNumber, it.customerName, it.cancelReason.orEmpty()) }
                    .map {
                        GenericReportRow("can_${it.id}", it.invoiceNumber, it.customerName, it.cancelReason ?: "Cancelled", PharmacyFormatters.formatDate(it.createdAt), count = 1, amountPaise = it.grandTotalPaise, status = "CANCELLED")
                    },
                "Excluded from revenue, GST, and P&L totals."
            )
        }

        return SalesReportResult(
            type = type,
            dateRange = dateRange,
            headers = headers,
            rows = rows,
            totalCount = rows.sumOf { it.count },
            totalAmountPaise = rows.sumOf { it.amountPaise },
            totalSecondaryPaise = rows.sumOf { it.secondaryAmountPaise },
            totalDiscountPaise = rows.sumOf { it.discountPaise },
            totalTaxPaise = rows.sumOf { it.taxPaise },
            footnote = footnote
        )
    }

    private fun paymentModeReport(
        modeKey: String,
        payments: List<SalesPaymentEntity>,
        invoices: List<SalesInvoiceEntity>,
        query: String
    ): Triple<List<String>, List<GenericReportRow>, String> {
        val invMap = invoices.associateBy { it.id }
        val filtered = payments.filter { normalizePaymentMode(it.paymentMode) == modeKey }
            .map { sp ->
                val inv = invMap[sp.invoiceId]
                GenericReportRow(
                    "pm_${sp.id}", inv?.invoiceNumber ?: "#${sp.invoiceId}",
                    inv?.customerName ?: "Walk-in",
                    sp.referenceNumber.ifBlank { sp.paymentMode },
                    PharmacyFormatters.formatDate(sp.paidAt),
                    count = 1, amountPaise = sp.amountPaise, status = sp.paymentMode
                )
            }
            .filter {
                query.isBlank() || it.col1.contains(query, true) || it.col2.contains(query, true) || it.col3.contains(query, true)
            }
        return Triple(
            listOf("Invoice #", "Customer", "Ref", "Amount"),
            filtered,
            "Actual collected $modeKey payment entries (split-payment aware)."
        )
    }

    private fun computeGstReport(
        dateRange: DateRangeBounds,
        rateFilter: String?,
        invoicesInPeriod: List<SalesInvoiceEntity>,
        itemsInPeriod: List<SalesInvoiceItemEntity>,
        returnsInPeriod: List<SalesReturnEntity>,
        returnItemsInPeriod: List<SalesReturnItemEntity>,
        purchasesInPeriod: List<PurchaseInvoiceEntity>,
        purchaseItemsInPeriod: List<PurchaseInvoiceItemEntity>,
        purchaseReturnsInPeriod: List<PurchaseReturnEntity>
    ): GstReportSummary {
        val allRates = (itemsInPeriod.map { normalizeGstRate(it.gstPercent) } +
            purchaseItemsInPeriod.map { normalizeGstRate(it.gstPercent) })
            .distinct().sortedBy { it.toDoubleOrNull() ?: 0.0 }

        val fSalesItems = if (rateFilter.isNullOrBlank()) itemsInPeriod else itemsInPeriod.filter { normalizeGstRate(it.gstPercent) == rateFilter }
        val fPurchItems = if (rateFilter.isNullOrBlank()) purchaseItemsInPeriod else purchaseItemsInPeriod.filter { normalizeGstRate(it.gstPercent) == rateFilter }

        val sTaxable = fSalesItems.sumOf { it.taxableValuePaise }
        val sCgst = fSalesItems.sumOf { it.cgstPaise }
        val sSgst = fSalesItems.sumOf { it.sgstPaise }
        val sIgst = fSalesItems.sumOf { it.igstPaise }
        val sTotalTax = sCgst + sSgst + sIgst

        val pTaxable = fPurchItems.sumOf { it.taxableValuePaise }
        val pCgst = fPurchItems.sumOf { it.cgstPaise }
        val pSgst = fPurchItems.sumOf { it.sgstPaise }
        val pIgst = fPurchItems.sumOf { it.igstPaise }
        val pTotalTax = pCgst + pSgst + pIgst

        // Estimate return tax adjustment proportionally from original line item tax
        val invItemMap = itemsInPeriod.associateBy { it.id }
        val sRetTaxAdj = returnItemsInPeriod.sumOf { ri ->
            val orig = invItemMap[ri.invoiceItemId]
            if (orig != null && orig.quantity > 0) {
                val origTax = orig.cgstPaise + orig.sgstPaise + orig.igstPaise
                BigDecimal(origTax).multiply(BigDecimal(ri.returnQty))
                    .divide(BigDecimal(orig.quantity), 0, RoundingMode.HALF_UP).toLong()
            } else 0L
        }
        val pRetTaxAdj = purchaseReturnsInPeriod.sumOf { it.totalCgstPaise + it.totalSgstPaise + it.totalIgstPaise }

        val netLiability = (sTotalTax - sRetTaxAdj) - (pTotalTax - pRetTaxAdj)

        val hsnSummary = fSalesItems.groupBy { (it.hsnCode.ifBlank { "UNSPEC" }) to normalizeGstRate(it.gstPercent) }
            .map { (key, list) ->
                val c = list.sumOf { it.cgstPaise }
                val s = list.sumOf { it.sgstPaise }
                val i = list.sumOf { it.igstPaise }
                HsnTaxSummaryRow(
                    hsnCode = key.first,
                    gstRate = key.second,
                    taxableSalesPaise = list.sumOf { it.taxableValuePaise },
                    cgstPaise = c, sgstPaise = s, igstPaise = i,
                    totalTaxPaise = c + s + i,
                    qty = list.sumOf { it.quantity }
                )
            }
            .sortedByDescending { it.taxableSalesPaise }

        val sTxns = invoicesInPeriod.map {
            GenericReportRow("gs_${it.id}", it.invoiceNumber, it.customerName, if (it.isInterState) "IGST" else "CGST+SGST", PharmacyFormatters.formatDate(it.createdAt), count = it.totalItems, amountPaise = it.subtotalTaxablePaise, taxPaise = it.taxTotalPaise)
        }
        val pTxns = purchasesInPeriod.map {
            GenericReportRow("gp_${it.id}", it.purchaseEntryNumber, it.supplierName, if (it.isInterState) "IGST" else "CGST+SGST", PharmacyFormatters.formatDate(it.purchaseDateMillis), count = it.totalItems, amountPaise = it.subtotalTaxablePaise, taxPaise = it.taxTotalPaise)
        }

        return GstReportSummary(
            dateRange = dateRange,
            rateFilter = rateFilter,
            salesTaxablePaise = sTaxable,
            salesCgstPaise = sCgst,
            salesSgstPaise = sSgst,
            salesIgstPaise = sIgst,
            salesTotalTaxPaise = sTotalTax,
            salesReturnTaxAdjPaise = sRetTaxAdj,
            purchaseTaxablePaise = pTaxable,
            purchaseCgstPaise = pCgst,
            purchaseSgstPaise = pSgst,
            purchaseIgstPaise = pIgst,
            purchaseTotalTaxPaise = pTotalTax,
            purchaseReturnTaxAdjPaise = pRetTaxAdj,
            estimatedNetGstLiabilityPaise = netLiability,
            hsnSalesSummary = hsnSummary,
            salesTaxTransactions = sTxns,
            purchaseTaxTransactions = pTxns,
            availableRates = allRates,
            disclaimer = "Important: This GST summary is an operational estimate generated from recorded transactions. It does NOT replace professional CA/GST filing review and does NOT guarantee full Input Tax Credit (ITC) eligibility on every purchase (blocked credits, exempt supplies, or supplier GSTR-2B mismatches may apply)."
        )
    }

    private fun generateInsights(
        periodTag: String,
        dateRange: DateRangeBounds,
        netSales: Long,
        prevNetSales: Long,
        grossMarginPct: Double,
        prevGrossMarginPct: Double,
        totalExp: Long,
        prevExp: Long,
        topMeds: List<RankedEntityRow>,
        medProfits: List<MedicineProfitRow>,
        expiredVal: Long,
        nowMillis: Long
    ): List<BusinessInsightEntity> {
        val list = mutableListOf<BusinessInsightEntity>()
        if (prevNetSales > 0L && netSales > 0L) {
            val pct = Stage5Formatters.safeDividePct(netSales - prevNetSales, prevNetSales)
            val sev = if (pct >= 0.0) "POSITIVE" else "WARNING"
            list.add(
                BusinessInsightEntity(
                    insightKey = "sales_cmp_$periodTag",
                    category = "SALES",
                    title = if (pct >= 0) "Net sales up ${Stage5Formatters.formatPercent(pct)}" else "Net sales down ${Stage5Formatters.formatPercent(pct)}",
                    detail = "Current net sales ${GstEngine.formatPaise(netSales)} vs prior period ${GstEngine.formatPaise(prevNetSales)}.",
                    calculationNote = "(${GstEngine.formatPaise(netSales)} − ${GstEngine.formatPaise(prevNetSales)}) ÷ ${GstEngine.formatPaise(prevNetSales)}",
                    comparisonPeriod = dateRange.previousPeriod().label,
                    severity = sev,
                    detectedAtMillis = nowMillis
                )
            )
        }
        if (topMeds.isNotEmpty()) {
            val top = topMeds.first()
            list.add(
                BusinessInsightEntity(
                    insightKey = "top_med_$periodTag",
                    category = "SALES",
                    title = "Top medicine: ${top.title}",
                    detail = "Generated ${GstEngine.formatPaise(top.primaryAmountPaise)} revenue (${top.quantity} units sold).",
                    calculationNote = "Sum of net line totals in selected range",
                    comparisonPeriod = dateRange.label,
                    severity = "INFO",
                    detectedAtMillis = nowMillis
                )
            )
        }
        if (prevExp > 0L && totalExp > 0L) {
            val expPct = Stage5Formatters.safeDividePct(totalExp - prevExp, prevExp)
            if (kotlin.math.abs(expPct) >= 10.0) {
                list.add(
                    BusinessInsightEntity(
                        insightKey = "exp_cmp_$periodTag",
                        category = "EXPENSE",
                        title = if (expPct > 0) "Operating expenses rose ${Stage5Formatters.formatPercent(expPct)}" else "Operating expenses dropped ${Stage5Formatters.formatPercent(expPct)}",
                        detail = "${GstEngine.formatPaise(totalExp)} vs ${GstEngine.formatPaise(prevExp)} in prior period (excl. duplicate salary entries).",
                        calculationNote = "Approved non-salary expenses + salary payments",
                        comparisonPeriod = dateRange.previousPeriod().label,
                        severity = if (expPct > 0) "WARNING" else "POSITIVE",
                        detectedAtMillis = nowMillis
                    )
                )
            }
        }
        if (netSales > 0L && prevNetSales > 0L && kotlin.math.abs(grossMarginPct - prevGrossMarginPct) >= 2.0) {
            val diff = grossMarginPct - prevGrossMarginPct
            list.add(
                BusinessInsightEntity(
                    insightKey = "margin_cmp_$periodTag",
                    category = "PROFIT",
                    title = "Gross margin shifted ${Stage5Formatters.formatPercent(diff)} pts",
                    detail = "Current gross margin ${Stage5Formatters.formatPercentPlain(grossMarginPct)} vs ${Stage5Formatters.formatPercentPlain(prevGrossMarginPct)} prior.",
                    calculationNote = "(Net Sales − Historical Batch COGS) ÷ Net Sales",
                    comparisonPeriod = dateRange.previousPeriod().label,
                    severity = if (diff >= 0) "POSITIVE" else "WARNING",
                    detectedAtMillis = nowMillis
                )
            )
        }
        val slowWithStock = medProfits.filter { it.velocityTag == "NON_MOVING" && it.stockCostValuePaise > 0L }
        if (slowWithStock.isNotEmpty()) {
            val lockedVal = slowWithStock.sumOf { it.stockCostValuePaise }
            list.add(
                BusinessInsightEntity(
                    insightKey = "dead_stock_$periodTag",
                    category = "INVENTORY",
                    title = "${slowWithStock.size} non-moving medicines lock ${GstEngine.formatPaise(lockedVal)}",
                    detail = "No sales recorded in the configured slow-moving window for these stocked items.",
                    calculationNote = "Sum of available stock cost across medicines with 0 recent sales",
                    comparisonPeriod = dateRange.label,
                    severity = "WARNING",
                    detectedAtMillis = nowMillis
                )
            )
        }
        if (expiredVal > 0L) {
            list.add(
                BusinessInsightEntity(
                    insightKey = "exp_stock_$periodTag",
                    category = "INVENTORY",
                    title = "Expired stock on hand worth ${GstEngine.formatPaise(expiredVal)}",
                    detail = "Quarantine or return expired batches to prevent accidental dispensing.",
                    calculationNote = "Available units of expired batches × batch purchase cost",
                    comparisonPeriod = "Current Snapshot",
                    severity = "WARNING",
                    detectedAtMillis = nowMillis
                )
            )
        }
        return list
    }

    private fun generateAlerts(
        periodTag: String,
        prefs: ReportingFilterPreferencesEntity,
        netSales: Long,
        prevNetSales: Long,
        totalExp: Long,
        prevExp: Long,
        grossMarginPct: Double,
        prevGrossMarginPct: Double,
        customerOutstandingPaise: Long,
        allPurchases: List<PurchaseInvoiceEntity>,
        expiredVal: Long,
        outOfStockCount: Int,
        lowStockCount: Int,
        adjustments: List<StockAdjustmentEntity>,
        priceHistory: List<MedicinePriceHistoryRow>,
        medProfits: List<MedicineProfitRow>,
        nowMillis: Long
    ): List<BusinessAlertEntity> {
        val alerts = mutableListOf<BusinessAlertEntity>()
        if (prevNetSales > 0L) {
            val dropPct = Stage5Formatters.safeDividePct(prevNetSales - netSales, prevNetSales)
            if (dropPct >= prefs.salesDropThresholdPct) {
                alerts.add(
                    BusinessAlertEntity(
                        dedupeKey = "SALES_DROP_$periodTag",
                        alertType = "SALES_DROP",
                        title = "Significant Sales Drop",
                        body = "Net sales fell ${Stage5Formatters.formatPercentPlain(dropPct)} vs prior period (${GstEngine.formatPaise(netSales)} vs ${GstEngine.formatPaise(prevNetSales)}).",
                        metricValue = Stage5Formatters.formatPercentPlain(dropPct),
                        thresholdValue = "${prefs.salesDropThresholdPct}%",
                        severity = "CRITICAL",
                        createdAtMillis = nowMillis
                    )
                )
            }
        }
        if (prevExp > 0L) {
            val spikePct = Stage5Formatters.safeDividePct(totalExp - prevExp, prevExp)
            if (spikePct >= prefs.expenseSpikeThresholdPct) {
                alerts.add(
                    BusinessAlertEntity(
                        dedupeKey = "EXPENSE_SPIKE_$periodTag",
                        alertType = "EXPENSE_SPIKE",
                        title = "Unusual Expense Spike",
                        body = "Operating expenses increased ${Stage5Formatters.formatPercentPlain(spikePct)} (${GstEngine.formatPaise(totalExp)} vs ${GstEngine.formatPaise(prevExp)}).",
                        metricValue = Stage5Formatters.formatPercentPlain(spikePct),
                        thresholdValue = "${prefs.expenseSpikeThresholdPct}%",
                        severity = "WARNING",
                        createdAtMillis = nowMillis
                    )
                )
            }
        }
        if (prevNetSales > 0L && netSales > 0L) {
            val marginDrop = prevGrossMarginPct - grossMarginPct
            if (marginDrop >= prefs.marginDropThresholdPct) {
                alerts.add(
                    BusinessAlertEntity(
                        dedupeKey = "MARGIN_DROP_$periodTag",
                        alertType = "MARGIN_DROP",
                        title = "Gross Margin Declining",
                        body = "Gross margin dropped ${Stage5Formatters.formatDouble(marginDrop, 1)} pts to ${Stage5Formatters.formatPercentPlain(grossMarginPct)}.",
                        metricValue = Stage5Formatters.formatPercentPlain(grossMarginPct),
                        thresholdValue = "${prefs.marginDropThresholdPct} pts",
                        severity = "WARNING",
                        createdAtMillis = nowMillis
                    )
                )
            }
        }
        if (customerOutstandingPaise >= prefs.highReceivablePaise && prefs.highReceivablePaise > 0L) {
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "HIGH_REC_${ReportDateRangeCalculator.dayKey(nowMillis)}",
                    alertType = "HIGH_RECEIVABLE",
                    title = "High Customer Receivables",
                    body = "Total customer credit due is ${GstEngine.formatPaise(customerOutstandingPaise)}.",
                    metricValue = GstEngine.formatPaise(customerOutstandingPaise),
                    thresholdValue = GstEngine.formatPaise(prefs.highReceivablePaise),
                    severity = "WARNING",
                    createdAtMillis = nowMillis
                )
            )
        }
        val overdueCutoff = nowMillis - (prefs.overdueSupplierDays.coerceAtLeast(1) * DAY_MS)
        val overdueSupInvoices = allPurchases.filter { it.balanceDuePaise > 0L && it.purchaseDateMillis <= overdueCutoff }
        if (overdueSupInvoices.isNotEmpty()) {
            val dueSum = overdueSupInvoices.sumOf { it.balanceDuePaise }
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "OVERDUE_SUP_${ReportDateRangeCalculator.dayKey(nowMillis)}",
                    alertType = "OVERDUE_SUPPLIER",
                    title = "Overdue Supplier Payments",
                    body = "${overdueSupInvoices.size} purchase invoice(s) unpaid beyond ${prefs.overdueSupplierDays} days (${GstEngine.formatPaise(dueSum)}).",
                    metricValue = GstEngine.formatPaise(dueSum),
                    thresholdValue = ">${prefs.overdueSupplierDays} days",
                    severity = "CRITICAL",
                    createdAtMillis = nowMillis
                )
            )
        }
        if (expiredVal >= prefs.expiredAlertValuePaise && prefs.expiredAlertValuePaise > 0L) {
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "EXPIRED_VAL_${ReportDateRangeCalculator.dayKey(nowMillis)}",
                    alertType = "EXPIRED_VALUE",
                    title = "High-Value Expired Stock",
                    body = "Expired inventory cost valuation reached ${GstEngine.formatPaise(expiredVal)}.",
                    metricValue = GstEngine.formatPaise(expiredVal),
                    thresholdValue = GstEngine.formatPaise(prefs.expiredAlertValuePaise),
                    severity = "CRITICAL",
                    createdAtMillis = nowMillis
                )
            )
        }
        if (outOfStockCount > 0 || lowStockCount >= 5) {
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "STOCK_SHORT_${ReportDateRangeCalculator.dayKey(nowMillis)}",
                    alertType = "STOCK_SHORTAGE",
                    title = "Repeated Stock Shortages",
                    body = "$outOfStockCount out-of-stock and $lowStockCount low-stock medicine(s) need replenishment.",
                    metricValue = "$outOfStockCount OOS / $lowStockCount Low",
                    thresholdValue = "≥1 OOS or ≥5 Low",
                    severity = if (outOfStockCount > 0) "WARNING" else "INFO",
                    createdAtMillis = nowMillis
                )
            )
        }
        val slowCount = medProfits.count { it.velocityTag == "NON_MOVING" && it.currentStock > 0 }
        if (slowCount >= 3) {
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "SLOW_MOV_${ReportDateRangeCalculator.monthKey(nowMillis)}",
                    alertType = "SLOW_MOVING",
                    title = "Slow / Non-Moving Stock Accumulation",
                    body = "$slowCount stocked medicine(s) have had zero sales in the last ${prefs.slowMovingDays} days.",
                    metricValue = "$slowCount items",
                    thresholdValue = "${prefs.slowMovingDays}d idle",
                    severity = "INFO",
                    createdAtMillis = nowMillis
                )
            )
        }
        val largeAdj = adjustments.filter { it.timestamp >= nowMillis - (7L * DAY_MS) && kotlin.math.abs(it.qtyDelta) >= 20 }
        if (largeAdj.isNotEmpty()) {
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "UNUSUAL_ADJ_${ReportDateRangeCalculator.dayKey(nowMillis)}",
                    alertType = "UNUSUAL_ADJUSTMENT",
                    title = "Unusual Stock Adjustment Detected",
                    body = "${largeAdj.size} stock adjustment(s) of ≥20 units recorded in the last 7 days.",
                    metricValue = "${largeAdj.size} events",
                    thresholdValue = "≥20 units",
                    severity = "WARNING",
                    createdAtMillis = nowMillis
                )
            )
        }
        val priceSpikes = priceHistory.filter { (it.changePctFromPrev ?: 0.0) >= prefs.priceIncreaseThresholdPct }
        if (priceSpikes.isNotEmpty()) {
            val top = priceSpikes.first()
            alerts.add(
                BusinessAlertEntity(
                    dedupeKey = "PRICE_INC_${top.medicineId}_${ReportDateRangeCalculator.monthKey(nowMillis)}",
                    alertType = "PRICE_INCREASE",
                    title = "Purchase Price Increase: ${top.medicineName}",
                    body = "${priceSpikes.size} medicine(s) increased ≥${prefs.priceIncreaseThresholdPct}%. Top jump: ${Stage5Formatters.formatPercent(top.changePctFromPrev)}.",
                    metricValue = Stage5Formatters.formatPercent(top.changePctFromPrev),
                    thresholdValue = "+${prefs.priceIncreaseThresholdPct}%",
                    severity = "WARNING",
                    createdAtMillis = nowMillis
                )
            )
        }
        return alerts
    }

    private fun makeComparison(label: String, current: Long, previous: Long): PeriodComparison {
        val delta = current - previous
        val growth = if (previous > 0L) Stage5Formatters.safeDividePct(delta, previous) else null
        return PeriodComparison(label, current, previous, delta, growth)
    }

    private fun bucketKey(millis: Long, monthly: Boolean, tz: TimeZone): String =
        if (monthly) ReportDateRangeCalculator.monthKey(millis, tz) else ReportDateRangeCalculator.dayKey(millis, tz)

    private fun buildTrendSeries(
        dateRange: DateRangeBounds,
        monthly: Boolean,
        tz: TimeZone,
        primaryByBucket: Map<String, Pair<Long, Int>>,
        secondaryByBucket: Map<String, Long>
    ): List<ChartPoint> {
        val keys = linkedSetOf<String>()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = dateRange.startMillis }
        val limit = if (monthly) 24 else 62
        var added = 0
        while (cal.timeInMillis <= dateRange.endMillis && added < limit) {
            keys.add(bucketKey(cal.timeInMillis, monthly, tz))
            if (monthly) cal.add(Calendar.MONTH, 1) else cal.add(Calendar.DAY_OF_YEAR, 1)
            added++
        }
        keys.addAll(primaryByBucket.keys)
        keys.addAll(secondaryByBucket.keys)
        return keys.sorted().map { key ->
            val p = primaryByBucket[key] ?: (0L to 0)
            val s = secondaryByBucket[key] ?: 0L
            val lbl = if (monthly) ReportDateRangeCalculator.shortMonthLabel(key) else formatShortIsoDay(key)
            ChartPoint(lbl, p.first, s, p.second)
        }
    }

    private fun buildProfitTrendSeries(
        dateRange: DateRangeBounds,
        monthly: Boolean,
        tz: TimeZone,
        invoices: List<SalesInvoiceEntity>,
        returns: List<SalesReturnEntity>,
        items: List<SalesInvoiceItemEntity>,
        batchCostMap: Map<Long, BatchCostBasis>,
        nonSalaryExpenses: List<ExpenseEntity>,
        salaryPayments: List<EmployeeSalaryPaymentEntity>
    ): List<ChartPoint> {
        val invBucket = invoices.associate { it.id to bucketKey(it.createdAt, monthly, tz) }
        val revByB = invoices.groupBy { bucketKey(it.createdAt, monthly, tz) }
            .mapValues { (_, list) -> list.sumOf { it.grandTotalPaise } }
        val retByB = returns.groupBy { bucketKey(it.createdAt, monthly, tz) }
            .mapValues { (_, list) -> list.sumOf { it.totalRefundPaise } }
        val cogsByB = items.groupBy { invBucket[it.invoiceId] ?: "" }
            .mapValues { (_, list) ->
                list.sumOf { si -> (batchCostMap[si.batchId]?.effectiveUnitPaise ?: 0L) * (si.quantity - si.returnedQty).coerceAtLeast(0) }
            }
        val expByB = nonSalaryExpenses.groupBy { bucketKey(it.expenseDateMillis, monthly, tz) }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }
        val salByB = salaryPayments.groupBy { bucketKey(it.paymentDateMillis, monthly, tz) }
            .mapValues { (_, list) -> list.sumOf { it.amountPaise } }

        val keys = linkedSetOf<String>()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = dateRange.startMillis }
        val limit = if (monthly) 24 else 62
        var added = 0
        while (cal.timeInMillis <= dateRange.endMillis && added < limit) {
            keys.add(bucketKey(cal.timeInMillis, monthly, tz))
            if (monthly) cal.add(Calendar.MONTH, 1) else cal.add(Calendar.DAY_OF_YEAR, 1)
            added++
        }
        return keys.sorted().map { k ->
            val netRev = ((revByB[k] ?: 0L) - (retByB[k] ?: 0L)).coerceAtLeast(0L)
            val grossProfit = netRev - (cogsByB[k] ?: 0L)
            val opProfit = grossProfit - (expByB[k] ?: 0L) - (salByB[k] ?: 0L)
            val lbl = if (monthly) ReportDateRangeCalculator.shortMonthLabel(k) else formatShortIsoDay(k)
            ChartPoint(lbl, grossProfit, opProfit)
        }
    }

    private fun formatShortIsoDay(iso: String): String = runCatching {
        val d = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH).parse(iso) ?: return iso
        SimpleDateFormat("dd MMM", Locale.ENGLISH).format(d)
    }.getOrDefault(iso)

    fun normalizePaymentMode(raw: String): String = when (raw.uppercase()) {
        "CASH" -> "CASH"
        "UPI" -> "UPI"
        "DEBIT_CARD", "CREDIT_CARD", "CARD" -> "CARD"
        "BANK_TRANSFER", "BANK", "CHEQUE", "NEFT", "RTGS" -> "BANK"
        "CREDIT" -> "CREDIT"
        else -> raw.uppercase().ifBlank { "OTHER" }
    }

    fun normalizeGstRate(raw: String): String {
        val bd = raw.trim().toBigDecimalOrNull() ?: return "0"
        return bd.stripTrailingZeros().toPlainString()
    }
}
