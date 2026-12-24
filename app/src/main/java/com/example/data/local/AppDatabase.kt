package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        MedicineEntity::class,
        MedicineBatchEntity::class,
        StockAuditLogEntity::class,
        DailyMetricEntity::class,
        RecentTransactionEntity::class,
        PharmacySettingsEntity::class,
        // Stage 2 entities
        CustomerEntity::class,
        InvoiceSequenceEntity::class,
        SalesInvoiceEntity::class,
        SalesInvoiceItemEntity::class,
        SalesPaymentEntity::class,
        TaxBreakdownEntity::class,
        SalesReturnEntity::class,
        SalesReturnItemEntity::class,
        StockMovementEntity::class,
        // Stage 3 entities
        SupplierEntity::class,
        SupplierLedgerEntity::class,
        PurchaseInvoiceEntity::class,
        PurchaseInvoiceItemEntity::class,
        PurchasePaymentEntity::class,
        SupplierPaymentAllocationEntity::class,
        PurchaseReturnEntity::class,
        PurchaseReturnItemEntity::class,
        PurchaseOrderEntity::class,
        PurchaseOrderItemEntity::class,
        StockAdjustmentEntity::class,
        ExpiryDisposalEntity::class,
        ReorderSuggestionEntity::class,
        NotificationEventEntity::class,
        // Stage 4 entities
        CustomerPaymentEntity::class,
        CustomerPaymentAllocationEntity::class,
        CustomerLedgerEntryEntity::class,
        PrescriptionEntity::class,
        PrescriptionAttachmentEntity::class,
        PrescriptionDispensingRecordEntity::class,
        RefillReminderEntity::class,
        ExpenseCategoryEntity::class,
        ExpenseEntity::class,
        RecurringExpenseEntity::class,
        EmployeeEntity::class,
        EmployeeAttendanceEntity::class,
        EmployeeSalaryEntity::class,
        EmployeeSalaryPaymentEntity::class,
        EmployeeActivityLogEntity::class,
        // Stage 5 entities
        ReportingFilterPreferencesEntity::class,
        ScheduledReportEntity::class,
        ReportGenerationHistoryEntity::class,
        BusinessInsightEntity::class,
        BusinessAlertEntity::class,
        StoreReportConfigurationEntity::class,
        // Stage 7 entities
        OrganizationEntity::class,
        BranchEntity::class,
        BranchUserAssignmentEntity::class,
        BranchSettingsEntity::class,
        BranchInventoryConfigEntity::class,
        StockTransferEntity::class,
        StockTransferItemEntity::class,
        StockTransferApprovalEntity::class,
        CloudSyncRecordEntity::class,
        SyncConflictEntity::class,
        SyncCheckpointEntity::class,
        DeviceRegistrationEntity::class,
        OrganizationAuditLogEntity::class,
        MedicineCatalogHistoryEntity::class
    ],
    version = 11,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun medicineDao(): MedicineDao
    abstract fun batchDao(): BatchDao
    abstract fun auditLogDao(): AuditLogDao
    abstract fun metricsDao(): MetricsDao
    abstract fun settingsDao(): SettingsDao
    abstract fun customerDao(): CustomerDao
    abstract fun invoiceSequenceDao(): InvoiceSequenceDao
    abstract fun salesDao(): SalesDao
    abstract fun supplierDao(): SupplierDao
    abstract fun purchaseDao(): PurchaseDao
    abstract fun inventoryControlDao(): InventoryControlDao
    abstract fun customerStage4Dao(): CustomerStage4Dao
    abstract fun prescriptionDao(): PrescriptionDao
    abstract fun expenseDao(): ExpenseDao
    abstract fun employeeDao(): EmployeeDao
    abstract fun stage5Dao(): Stage5Dao
    abstract fun analyticsQueryDao(): AnalyticsQueryDao
    abstract fun stage7Dao(): Stage7Dao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `mobile` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `stateName` TEXT NOT NULL,
                        `gstin` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `outstandingBalancePaise` INTEGER NOT NULL,
                        `totalPurchasesPaise` INTEGER NOT NULL,
                        `isWalkIn` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_mobile` ON `customers` (`mobile`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customers_name` ON `customers` (`name`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `invoice_sequences` (
                        `prefixKey` TEXT PRIMARY KEY NOT NULL,
                        `lastNumber` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_invoices` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `customerId` INTEGER,
                        `customerName` TEXT NOT NULL,
                        `customerMobile` TEXT NOT NULL,
                        `customerAddress` TEXT NOT NULL,
                        `customerGstin` TEXT NOT NULL,
                        `placeOfSupply` TEXT NOT NULL,
                        `isInterState` INTEGER NOT NULL,
                        `pricingMode` TEXT NOT NULL,
                        `totalItems` INTEGER NOT NULL,
                        `totalQuantity` INTEGER NOT NULL,
                        `subtotalTaxablePaise` INTEGER NOT NULL,
                        `itemDiscountTotalPaise` INTEGER NOT NULL,
                        `invoiceDiscountPercent` TEXT NOT NULL,
                        `invoiceDiscountPaise` INTEGER NOT NULL,
                        `cgstTotalPaise` INTEGER NOT NULL,
                        `sgstTotalPaise` INTEGER NOT NULL,
                        `igstTotalPaise` INTEGER NOT NULL,
                        `taxTotalPaise` INTEGER NOT NULL,
                        `preRoundTotalPaise` INTEGER NOT NULL,
                        `roundOffPaise` INTEGER NOT NULL,
                        `grandTotalPaise` INTEGER NOT NULL,
                        `amountPaidPaise` INTEGER NOT NULL,
                        `balanceDuePaise` INTEGER NOT NULL,
                        `paymentStatus` TEXT NOT NULL,
                        `primaryPaymentMode` TEXT NOT NULL,
                        `invoiceTemplate` TEXT NOT NULL,
                        `cashierName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `cancelReason` TEXT,
                        `cancelledBy` TEXT,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sales_invoices_invoiceNumber` ON `sales_invoices` (`invoiceNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoices_customerId` ON `sales_invoices` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoices_createdAt` ON `sales_invoices` (`createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoices_paymentStatus` ON `sales_invoices` (`paymentStatus`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_invoice_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `genericName` TEXT NOT NULL,
                        `hsnCode` TEXT NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `expiryDateMillis` INTEGER NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `returnedQty` INTEGER NOT NULL,
                        `mrpPaise` INTEGER NOT NULL,
                        `originalPricePaise` INTEGER NOT NULL,
                        `sellingPricePaise` INTEGER NOT NULL,
                        `priceOverrideReason` TEXT,
                        `discountPercent` TEXT NOT NULL,
                        `discountPaise` INTEGER NOT NULL,
                        `gstPercent` TEXT NOT NULL,
                        `taxableValuePaise` INTEGER NOT NULL,
                        `cgstPaise` INTEGER NOT NULL,
                        `sgstPaise` INTEGER NOT NULL,
                        `igstPaise` INTEGER NOT NULL,
                        `lineTotalPaise` INTEGER NOT NULL,
                        `pricingMode` TEXT NOT NULL,
                        FOREIGN KEY(`invoiceId`) REFERENCES `sales_invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoice_items_invoiceId` ON `sales_invoice_items` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoice_items_medicineId` ON `sales_invoice_items` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_invoice_items_batchId` ON `sales_invoice_items` (`batchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `receivedAmountPaise` INTEGER NOT NULL,
                        `changeReturnedPaise` INTEGER NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `recordedBy` TEXT NOT NULL,
                        `paidAt` INTEGER NOT NULL,
                        FOREIGN KEY(`invoiceId`) REFERENCES `sales_invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_payments_invoiceId` ON `sales_payments` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_payments_paidAt` ON `sales_payments` (`paidAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `tax_breakdowns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `hsnCode` TEXT NOT NULL,
                        `gstPercent` TEXT NOT NULL,
                        `taxableAmountPaise` INTEGER NOT NULL,
                        `cgstAmountPaise` INTEGER NOT NULL,
                        `sgstAmountPaise` INTEGER NOT NULL,
                        `igstAmountPaise` INTEGER NOT NULL,
                        `totalTaxPaise` INTEGER NOT NULL,
                        FOREIGN KEY(`invoiceId`) REFERENCES `sales_invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_tax_breakdowns_invoiceId` ON `tax_breakdowns` (`invoiceId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_returns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `creditNoteNumber` TEXT NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `customerId` INTEGER,
                        `customerName` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `refundMode` TEXT NOT NULL,
                        `totalRefundPaise` INTEGER NOT NULL,
                        `restoredUnits` INTEGER NOT NULL,
                        `damagedOrExpiredUnits` INTEGER NOT NULL,
                        `processedBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`invoiceId`) REFERENCES `sales_invoices`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sales_returns_creditNoteNumber` ON `sales_returns` (`creditNoteNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_returns_invoiceId` ON `sales_returns` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_returns_createdAt` ON `sales_returns` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sales_return_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `returnId` INTEGER NOT NULL,
                        `invoiceItemId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `returnQty` INTEGER NOT NULL,
                        `refundPaise` INTEGER NOT NULL,
                        `condition` TEXT NOT NULL,
                        `restoredToStock` INTEGER NOT NULL,
                        FOREIGN KEY(`returnId`) REFERENCES `sales_returns`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_return_items_returnId` ON `sales_return_items` (`returnId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sales_return_items_invoiceItemId` ON `sales_return_items` (`invoiceItemId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_movements` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `movementType` TEXT NOT NULL,
                        `qtyChange` INTEGER NOT NULL,
                        `beforeQty` INTEGER NOT NULL,
                        `afterQty` INTEGER NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `performedBy` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_medicineId` ON `stock_movements` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_batchId` ON `stock_movements` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_movements_timestamp` ON `stock_movements` (`timestamp`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Additive columns on existing Stage 1/2 tables (preserves all data)
                db.execSQL("ALTER TABLE `medicines` ADD COLUMN `preferredMaxStock` INTEGER NOT NULL DEFAULT 200")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `freeQuantity` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `reservedQty` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `supplierId` INTEGER DEFAULT NULL")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `batchStatus` TEXT NOT NULL DEFAULT 'AVAILABLE'")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `suppliers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `companyName` TEXT NOT NULL,
                        `contactPerson` TEXT NOT NULL,
                        `mobile` TEXT NOT NULL,
                        `altMobile` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `stateName` TEXT NOT NULL,
                        `pinCode` TEXT NOT NULL,
                        `gstin` TEXT NOT NULL,
                        `drugLicenseNo` TEXT NOT NULL,
                        `supplierType` TEXT NOT NULL,
                        `openingBalancePaise` INTEGER NOT NULL,
                        `currentBalancePaise` INTEGER NOT NULL,
                        `paymentTermsDays` INTEGER NOT NULL,
                        `leadTimeDays` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_name` ON `suppliers` (`name`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_mobile` ON `suppliers` (`mobile`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_suppliers_isActive` ON `suppliers` (`isActive`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `supplier_ledger` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `supplierId` INTEGER NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `debitPaise` INTEGER NOT NULL,
                        `creditPaise` INTEGER NOT NULL,
                        `balanceAfterPaise` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        FOREIGN KEY(`supplierId`) REFERENCES `suppliers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_ledger_supplierId` ON `supplier_ledger` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_ledger_timestamp` ON `supplier_ledger` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_ledger_referenceNumber` ON `supplier_ledger` (`referenceNumber`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_invoices` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `purchaseEntryNumber` TEXT NOT NULL,
                        `supplierInvoiceNumber` TEXT NOT NULL,
                        `supplierId` INTEGER NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `supplierGstin` TEXT NOT NULL,
                        `supplierState` TEXT NOT NULL,
                        `isInterState` INTEGER NOT NULL,
                        `purchaseDateMillis` INTEGER NOT NULL,
                        `invoiceDateMillis` INTEGER NOT NULL,
                        `totalItems` INTEGER NOT NULL,
                        `totalQuantity` INTEGER NOT NULL,
                        `totalFreeQty` INTEGER NOT NULL,
                        `subtotalTaxablePaise` INTEGER NOT NULL,
                        `discountTotalPaise` INTEGER NOT NULL,
                        `cgstTotalPaise` INTEGER NOT NULL,
                        `sgstTotalPaise` INTEGER NOT NULL,
                        `igstTotalPaise` INTEGER NOT NULL,
                        `taxTotalPaise` INTEGER NOT NULL,
                        `preRoundTotalPaise` INTEGER NOT NULL,
                        `roundOffPaise` INTEGER NOT NULL,
                        `grandTotalPaise` INTEGER NOT NULL,
                        `amountPaidPaise` INTEGER NOT NULL,
                        `balanceDuePaise` INTEGER NOT NULL,
                        `paymentStatus` TEXT NOT NULL,
                        `primaryPaymentMode` TEXT NOT NULL,
                        `linkedPoId` INTEGER,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`supplierId`) REFERENCES `suppliers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_invoices_purchaseEntryNumber` ON `purchase_invoices` (`purchaseEntryNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoices_supplierId` ON `purchase_invoices` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoices_supplierInvoiceNumber` ON `purchase_invoices` (`supplierInvoiceNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoices_purchaseDateMillis` ON `purchase_invoices` (`purchaseDateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoices_paymentStatus` ON `purchase_invoices` (`paymentStatus`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_invoice_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `purchaseId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `manufacturer` TEXT NOT NULL,
                        `hsnCode` TEXT NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `mfgDateMillis` INTEGER NOT NULL,
                        `expiryDateMillis` INTEGER NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `freeQuantity` INTEGER NOT NULL,
                        `returnedQty` INTEGER NOT NULL,
                        `purchasePricePaise` INTEGER NOT NULL,
                        `mrpPaise` INTEGER NOT NULL,
                        `sellingPricePaise` INTEGER NOT NULL,
                        `discountPercent` TEXT NOT NULL,
                        `discountPaise` INTEGER NOT NULL,
                        `gstPercent` TEXT NOT NULL,
                        `taxableValuePaise` INTEGER NOT NULL,
                        `cgstPaise` INTEGER NOT NULL,
                        `sgstPaise` INTEGER NOT NULL,
                        `igstPaise` INTEGER NOT NULL,
                        `lineTotalPaise` INTEGER NOT NULL,
                        FOREIGN KEY(`purchaseId`) REFERENCES `purchase_invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoice_items_purchaseId` ON `purchase_invoice_items` (`purchaseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoice_items_medicineId` ON `purchase_invoice_items` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_invoice_items_batchId` ON `purchase_invoice_items` (`batchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paymentNumber` TEXT NOT NULL,
                        `supplierId` INTEGER NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `unallocatedPaise` INTEGER NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `paymentDateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `recordedBy` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`supplierId`) REFERENCES `suppliers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_payments_paymentNumber` ON `purchase_payments` (`paymentNumber`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_payments_idempotencyKey` ON `purchase_payments` (`idempotencyKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_payments_supplierId` ON `purchase_payments` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_payments_paymentDateMillis` ON `purchase_payments` (`paymentDateMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `supplier_payment_allocations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paymentId` INTEGER NOT NULL,
                        `purchaseId` INTEGER NOT NULL,
                        `allocatedAmountPaise` INTEGER NOT NULL,
                        `allocatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`paymentId`) REFERENCES `purchase_payments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`purchaseId`) REFERENCES `purchase_invoices`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_payment_allocations_paymentId` ON `supplier_payment_allocations` (`paymentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_supplier_payment_allocations_purchaseId` ON `supplier_payment_allocations` (`purchaseId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_returns` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `debitNoteNumber` TEXT NOT NULL,
                        `purchaseId` INTEGER NOT NULL,
                        `purchaseEntryNumber` TEXT NOT NULL,
                        `supplierId` INTEGER NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `supplierCreditNoteRef` TEXT NOT NULL,
                        `refundStatus` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `totalTaxablePaise` INTEGER NOT NULL,
                        `totalCgstPaise` INTEGER NOT NULL,
                        `totalSgstPaise` INTEGER NOT NULL,
                        `totalIgstPaise` INTEGER NOT NULL,
                        `totalReturnPaise` INTEGER NOT NULL,
                        `totalReturnedUnits` INTEGER NOT NULL,
                        `processedBy` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`purchaseId`) REFERENCES `purchase_invoices`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT,
                        FOREIGN KEY(`supplierId`) REFERENCES `suppliers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_returns_debitNoteNumber` ON `purchase_returns` (`debitNoteNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_returns_purchaseId` ON `purchase_returns` (`purchaseId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_returns_supplierId` ON `purchase_returns` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_returns_createdAt` ON `purchase_returns` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_return_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `returnId` INTEGER NOT NULL,
                        `purchaseItemId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `returnQty` INTEGER NOT NULL,
                        `unitPurchasePricePaise` INTEGER NOT NULL,
                        `gstPercent` TEXT NOT NULL,
                        `taxablePaise` INTEGER NOT NULL,
                        `cgstPaise` INTEGER NOT NULL,
                        `sgstPaise` INTEGER NOT NULL,
                        `igstPaise` INTEGER NOT NULL,
                        `lineTotalPaise` INTEGER NOT NULL,
                        `reason` TEXT NOT NULL,
                        FOREIGN KEY(`returnId`) REFERENCES `purchase_returns`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_return_items_returnId` ON `purchase_return_items` (`returnId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_return_items_purchaseItemId` ON `purchase_return_items` (`purchaseItemId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_return_items_batchId` ON `purchase_return_items` (`batchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_orders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `poNumber` TEXT NOT NULL,
                        `supplierId` INTEGER NOT NULL,
                        `supplierName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `expectedDeliveryMillis` INTEGER NOT NULL,
                        `estimatedTotalPaise` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `cancelReason` TEXT,
                        `createdBy` TEXT NOT NULL,
                        `approvedBy` TEXT,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`supplierId`) REFERENCES `suppliers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_purchase_orders_poNumber` ON `purchase_orders` (`poNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_orders_supplierId` ON `purchase_orders` (`supplierId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_orders_status` ON `purchase_orders` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `purchase_order_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `poId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `requestedQty` INTEGER NOT NULL,
                        `receivedQty` INTEGER NOT NULL,
                        `expectedPricePaise` INTEGER NOT NULL,
                        `gstPercent` TEXT NOT NULL,
                        `lineTotalPaise` INTEGER NOT NULL,
                        FOREIGN KEY(`poId`) REFERENCES `purchase_orders`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_order_items_poId` ON `purchase_order_items` (`poId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_purchase_order_items_medicineId` ON `purchase_order_items` (`medicineId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_adjustments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `adjustmentType` TEXT NOT NULL,
                        `previousQty` INTEGER NOT NULL,
                        `adjustedQty` INTEGER NOT NULL,
                        `qtyDelta` INTEGER NOT NULL,
                        `reason` TEXT NOT NULL,
                        `authorizedBy` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_adjustments_medicineId` ON `stock_adjustments` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_adjustments_batchId` ON `stock_adjustments` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_adjustments_timestamp` ON `stock_adjustments` (`timestamp`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expiry_disposals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `expiryDateMillis` INTEGER NOT NULL,
                        `disposedQty` INTEGER NOT NULL,
                        `purchaseValuePaise` INTEGER NOT NULL,
                        `disposition` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `authorizedBy` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expiry_disposals_medicineId` ON `expiry_disposals` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expiry_disposals_batchId` ON `expiry_disposals` (`batchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expiry_disposals_timestamp` ON `expiry_disposals` (`timestamp`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reorder_suggestions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `currentStock` INTEGER NOT NULL,
                        `minStock` INTEGER NOT NULL,
                        `maxStock` INTEGER NOT NULL,
                        `avgDailySales` TEXT NOT NULL,
                        `pendingPoQty` INTEGER NOT NULL,
                        `suggestedQty` INTEGER NOT NULL,
                        `suggestedSupplierId` INTEGER,
                        `suggestedSupplierName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_reorder_suggestions_medicineId` ON `reorder_suggestions` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_reorder_suggestions_status` ON `reorder_suggestions` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notification_events` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dedupeKey` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `referenceId` INTEGER,
                        `notifiedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_notification_events_dedupeKey` ON `notification_events` (`dedupeKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_notification_events_category` ON `notification_events` (`category`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Additive columns on existing customers table (preserves all Stage 2/3 records)
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `altMobile` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `city` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `pinCode` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `customerType` TEXT NOT NULL DEFAULT 'REGULAR'")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `creditLimitPaise` INTEGER NOT NULL DEFAULT 500000")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `notes` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `isActive` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `customers` ADD COLUMN `updatedAt` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE `customers` SET `customerType` = 'WALK_IN' WHERE `isWalkIn` = 1")
                db.execSQL("UPDATE `customers` SET `updatedAt` = `createdAt` WHERE `updatedAt` = 0")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customer_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paymentNumber` TEXT NOT NULL,
                        `customerId` INTEGER NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `unallocatedPaise` INTEGER NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `paymentDateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `recordedBy` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_customer_payments_paymentNumber` ON `customer_payments` (`paymentNumber`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_customer_payments_idempotencyKey` ON `customer_payments` (`idempotencyKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_customerId` ON `customer_payments` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payments_paymentDateMillis` ON `customer_payments` (`paymentDateMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customer_payment_allocations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paymentId` INTEGER NOT NULL,
                        `invoiceId` INTEGER NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `allocatedPaise` INTEGER NOT NULL,
                        FOREIGN KEY(`paymentId`) REFERENCES `customer_payments`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payment_allocations_paymentId` ON `customer_payment_allocations` (`paymentId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_payment_allocations_invoiceId` ON `customer_payment_allocations` (`invoiceId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `customer_ledger_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `customerId` INTEGER NOT NULL,
                        `entryType` TEXT NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `debitPaise` INTEGER NOT NULL,
                        `creditPaise` INTEGER NOT NULL,
                        `balanceAfterPaise` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        FOREIGN KEY(`customerId`) REFERENCES `customers`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_ledger_entries_customerId` ON `customer_ledger_entries` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_ledger_entries_timestamp` ON `customer_ledger_entries` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_customer_ledger_entries_referenceNumber` ON `customer_ledger_entries` (`referenceNumber`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prescriptions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `prescriptionNumber` TEXT NOT NULL,
                        `customerId` INTEGER,
                        `customerName` TEXT NOT NULL,
                        `patientName` TEXT NOT NULL,
                        `patientAge` TEXT NOT NULL,
                        `doctorName` TEXT NOT NULL,
                        `doctorRegNo` TEXT NOT NULL,
                        `prescriptionDateMillis` INTEGER NOT NULL,
                        `validUntilMillis` INTEGER,
                        `category` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `verifiedBy` TEXT,
                        `verifiedAtMillis` INTEGER,
                        `notes` TEXT NOT NULL,
                        `isArchived` INTEGER NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_prescriptions_prescriptionNumber` ON `prescriptions` (`prescriptionNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescriptions_customerId` ON `prescriptions` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescriptions_status` ON `prescriptions` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescriptions_category` ON `prescriptions` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescriptions_prescriptionDateMillis` ON `prescriptions` (`prescriptionDateMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prescription_attachments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `prescriptionId` INTEGER NOT NULL,
                        `encryptedFileName` TEXT NOT NULL,
                        `mimeType` TEXT NOT NULL,
                        `originalSizeBytes` INTEGER NOT NULL,
                        `rotationDegrees` INTEGER NOT NULL,
                        `sha256Checksum` TEXT NOT NULL,
                        `uploadedBy` TEXT NOT NULL,
                        `uploadedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`prescriptionId`) REFERENCES `prescriptions`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescription_attachments_prescriptionId` ON `prescription_attachments` (`prescriptionId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `prescription_dispensing_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `prescriptionId` INTEGER NOT NULL,
                        `prescriptionNumber` TEXT NOT NULL,
                        `invoiceId` INTEGER,
                        `invoiceNumber` TEXT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `batchId` INTEGER NOT NULL,
                        `batchNumber` TEXT NOT NULL,
                        `quantity` INTEGER NOT NULL,
                        `verifiedBy` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `dispensedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`prescriptionId`) REFERENCES `prescriptions`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescription_dispensing_records_prescriptionId` ON `prescription_dispensing_records` (`prescriptionId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescription_dispensing_records_invoiceId` ON `prescription_dispensing_records` (`invoiceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_prescription_dispensing_records_medicineId` ON `prescription_dispensing_records` (`medicineId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `refill_reminders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `customerId` INTEGER,
                        `customerName` TEXT NOT NULL,
                        `customerMobile` TEXT NOT NULL,
                        `prescriptionId` INTEGER,
                        `medicineId` INTEGER,
                        `medicineName` TEXT NOT NULL,
                        `reminderDateMillis` INTEGER NOT NULL,
                        `frequencyDays` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `approvedBy` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_refill_reminders_customerId` ON `refill_reminders` (`customerId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_refill_reminders_reminderDateMillis` ON `refill_reminders` (`reminderDateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_refill_reminders_status` ON `refill_reminders` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expense_categories` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `isSystem` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expense_categories_name` ON `expense_categories` (`name`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `expenses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `expenseNumber` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `expenseDateMillis` INTEGER NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `vendorName` TEXT NOT NULL,
                        `invoiceNumber` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `receiptFileName` TEXT,
                        `notes` TEXT NOT NULL,
                        `approvalStatus` TEXT NOT NULL,
                        `createdBy` TEXT NOT NULL,
                        `approvedBy` TEXT,
                        `approvedAt` INTEGER,
                        `recurringId` INTEGER,
                        `recurringPeriodKey` TEXT,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_expenses_expenseNumber` ON `expenses` (`expenseNumber`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_categoryName` ON `expenses` (`categoryName`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_expenseDateMillis` ON `expenses` (`expenseDateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_approvalStatus` ON `expenses` (`approvalStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_expenses_recurringId` ON `expenses` (`recurringId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `recurring_expenses` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `title` TEXT NOT NULL,
                        `categoryName` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `vendorName` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `startDateMillis` INTEGER NOT NULL,
                        `endDateMillis` INTEGER,
                        `nextDueDateMillis` INTEGER NOT NULL,
                        `lastGeneratedPeriodKey` TEXT,
                        `isActive` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_expenses_nextDueDateMillis` ON `recurring_expenses` (`nextDueDateMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recurring_expenses_isActive` ON `recurring_expenses` (`isActive`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employees` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `employeeCode` TEXT NOT NULL,
                        `fullName` TEXT NOT NULL,
                        `mobile` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `joiningDateMillis` INTEGER NOT NULL,
                        `designation` TEXT NOT NULL,
                        `monthlySalaryPaise` INTEGER NOT NULL,
                        `shiftName` TEXT NOT NULL,
                        `emergencyContact` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employees_employeeCode` ON `employees` (`employeeCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employees_mobile` ON `employees` (`mobile`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employees_status` ON `employees` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employee_attendance` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `employeeId` INTEGER NOT NULL,
                        `employeeName` TEXT NOT NULL,
                        `dateKey` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `shiftName` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `markedBy` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`employeeId`) REFERENCES `employees`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_attendance_employeeId_dateKey` ON `employee_attendance` (`employeeId`, `dateKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_attendance_dateKey` ON `employee_attendance` (`dateKey`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employee_salaries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `employeeId` INTEGER NOT NULL,
                        `employeeName` TEXT NOT NULL,
                        `monthKey` TEXT NOT NULL,
                        `baseSalaryPaise` INTEGER NOT NULL,
                        `workingDaysBasis` INTEGER NOT NULL,
                        `presentDays` INTEGER NOT NULL,
                        `halfDays` INTEGER NOT NULL,
                        `leaveDays` INTEGER NOT NULL,
                        `absentDays` INTEGER NOT NULL,
                        `weeklyOffDays` INTEGER NOT NULL,
                        `calculatedSalaryPaise` INTEGER NOT NULL,
                        `bonusPaise` INTEGER NOT NULL,
                        `allowancePaise` INTEGER NOT NULL,
                        `deductionPaise` INTEGER NOT NULL,
                        `advanceAdjustedPaise` INTEGER NOT NULL,
                        `netPayablePaise` INTEGER NOT NULL,
                        `paidPaise` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `generatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`employeeId`) REFERENCES `employees`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_salaries_employeeId_monthKey` ON `employee_salaries` (`employeeId`, `monthKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_salaries_monthKey` ON `employee_salaries` (`monthKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_salaries_status` ON `employee_salaries` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employee_salary_payments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `paymentNumber` TEXT NOT NULL,
                        `salaryId` INTEGER NOT NULL,
                        `employeeId` INTEGER NOT NULL,
                        `employeeName` TEXT NOT NULL,
                        `monthKey` TEXT NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `paymentMode` TEXT NOT NULL,
                        `referenceNumber` TEXT NOT NULL,
                        `paymentDateMillis` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `paidBy` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        FOREIGN KEY(`salaryId`) REFERENCES `employee_salaries`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_salary_payments_paymentNumber` ON `employee_salary_payments` (`paymentNumber`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_employee_salary_payments_idempotencyKey` ON `employee_salary_payments` (`idempotencyKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_salary_payments_salaryId` ON `employee_salary_payments` (`salaryId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_salary_payments_employeeId` ON `employee_salary_payments` (`employeeId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `employee_activity_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `actorName` TEXT NOT NULL,
                        `actorRole` TEXT NOT NULL,
                        `module` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `targetType` TEXT NOT NULL,
                        `targetId` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_activity_logs_module` ON `employee_activity_logs` (`module`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_activity_logs_timestamp` ON `employee_activity_logs` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_employee_activity_logs_actorRole` ON `employee_activity_logs` (`actorRole`)")
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `reporting_filter_preferences` (
                        `id` INTEGER NOT NULL PRIMARY KEY,
                        `defaultDateRangePreset` TEXT NOT NULL,
                        `defaultValuationMethod` TEXT NOT NULL,
                        `activeStoreId` INTEGER NOT NULL,
                        `privacySafeExports` INTEGER NOT NULL,
                        `openingCashPaise` INTEGER NOT NULL,
                        `salesDropThresholdPct` INTEGER NOT NULL,
                        `expenseSpikeThresholdPct` INTEGER NOT NULL,
                        `marginDropThresholdPct` INTEGER NOT NULL,
                        `highReceivablePaise` INTEGER NOT NULL,
                        `overdueSupplierDays` INTEGER NOT NULL,
                        `slowMovingDays` INTEGER NOT NULL,
                        `expiredAlertValuePaise` INTEGER NOT NULL,
                        `priceIncreaseThresholdPct` INTEGER NOT NULL,
                        `updatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `scheduled_reports` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `reportType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `frequency` TEXT NOT NULL,
                        `preferredHour` INTEGER NOT NULL,
                        `preferredMinute` INTEGER NOT NULL,
                        `outputFormat` TEXT NOT NULL,
                        `notifyEnabled` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `lastRunAtMillis` INTEGER,
                        `nextRunAtMillis` INTEGER NOT NULL,
                        `lastFilePath` TEXT,
                        `createdBy` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_reports_reportType` ON `scheduled_reports` (`reportType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_reports_isActive` ON `scheduled_reports` (`isActive`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_scheduled_reports_nextRunAtMillis` ON `scheduled_reports` (`nextRunAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `report_generation_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `reportType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `dateRangeLabel` TEXT NOT NULL,
                        `filePath` TEXT NOT NULL,
                        `rowCount` INTEGER NOT NULL,
                        `generatedBy` TEXT NOT NULL,
                        `isScheduled` INTEGER NOT NULL,
                        `storeId` INTEGER NOT NULL,
                        `generatedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_report_generation_history_reportType` ON `report_generation_history` (`reportType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_report_generation_history_generatedAtMillis` ON `report_generation_history` (`generatedAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_report_generation_history_storeId` ON `report_generation_history` (`storeId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_insights` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `insightKey` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `detail` TEXT NOT NULL,
                        `calculationNote` TEXT NOT NULL,
                        `comparisonPeriod` TEXT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `isDismissed` INTEGER NOT NULL,
                        `detectedAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_business_insights_insightKey` ON `business_insights` (`insightKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_business_insights_category` ON `business_insights` (`category`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_business_insights_isDismissed` ON `business_insights` (`isDismissed`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `business_alerts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `dedupeKey` TEXT NOT NULL,
                        `alertType` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `body` TEXT NOT NULL,
                        `metricValue` TEXT NOT NULL,
                        `thresholdValue` TEXT NOT NULL,
                        `severity` TEXT NOT NULL,
                        `isRead` INTEGER NOT NULL,
                        `isDismissed` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_business_alerts_dedupeKey` ON `business_alerts` (`dedupeKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_business_alerts_alertType` ON `business_alerts` (`alertType`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_business_alerts_isDismissed` ON `business_alerts` (`isDismissed`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `store_report_configurations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `storeCode` TEXT NOT NULL,
                        `storeName` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `stateName` TEXT NOT NULL,
                        `gstin` TEXT NOT NULL,
                        `isPrimary` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_store_report_configurations_storeCode` ON `store_report_configurations` (`storeCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_store_report_configurations_isActive` ON `store_report_configurations` (`isActive`)")
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // 1. Additive branch/sync columns on existing Stage 1–5 tables (zero data loss)
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `rackLocation` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `medicine_batches` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `medicine_batches` SET `syncUuid` = 'legacy-batch-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `sales_invoices` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `sales_invoices` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `sales_invoices` SET `syncUuid` = 'legacy-sale-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `sales_returns` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `sales_returns` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `sales_returns` SET `syncUuid` = 'legacy-sret-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `stock_movements` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `stock_movements` SET `syncUuid` = 'legacy-smov-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `purchase_invoices` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `purchase_invoices` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `purchase_invoices` SET `syncUuid` = 'legacy-pur-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `purchase_returns` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `purchase_returns` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `purchase_returns` SET `syncUuid` = 'legacy-pret-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `purchase_orders` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `purchase_orders` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `purchase_orders` SET `syncUuid` = 'legacy-po-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `stock_adjustments` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `expiry_disposals` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `prescriptions` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")

                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `syncUuid` TEXT NOT NULL DEFAULT ''")
                db.execSQL("UPDATE `expenses` SET `syncUuid` = 'legacy-exp-' || `id` WHERE `syncUuid` = ''")

                db.execSQL("ALTER TABLE `employees` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `employees` ADD COLUMN `allBranchesAccess` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `employee_attendance` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `employee_salaries` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 1")
                db.execSQL("ALTER TABLE `business_alerts` ADD COLUMN `branchId` INTEGER NOT NULL DEFAULT 0")

                // 2. Stage 7 Multi-Branch & Cloud Synchronization tables
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `organizations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgCode` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `cloudOrgId` TEXT NOT NULL,
                        `ownerUid` TEXT NOT NULL,
                        `ownerName` TEXT NOT NULL,
                        `contactEmail` TEXT NOT NULL,
                        `contactPhone` TEXT NOT NULL,
                        `gstin` TEXT NOT NULL,
                        `headOfficeAddress` TEXT NOT NULL,
                        `stateName` TEXT NOT NULL,
                        `defaultCurrency` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_organizations_orgCode` ON `organizations` (`orgCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_organizations_cloudOrgId` ON `organizations` (`cloudOrgId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `branches` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `cloudBranchId` TEXT NOT NULL,
                        `branchCode` TEXT NOT NULL,
                        `branchName` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `city` TEXT NOT NULL,
                        `stateName` TEXT NOT NULL,
                        `pincode` TEXT NOT NULL,
                        `contactNumber` TEXT NOT NULL,
                        `email` TEXT NOT NULL,
                        `gstin` TEXT NOT NULL,
                        `drugLicense20B` TEXT NOT NULL,
                        `drugLicense21B` TEXT NOT NULL,
                        `managerName` TEXT NOT NULL,
                        `managerEmployeeId` INTEGER,
                        `operatingHours` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `isPrimary` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_branches_orgId_branchCode` ON `branches` (`orgId`, `branchCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branches_orgId` ON `branches` (`orgId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branches_status` ON `branches` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branches_cloudBranchId` ON `branches` (`cloudBranchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `branch_user_assignments` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `employeeId` INTEGER NOT NULL,
                        `userUid` TEXT NOT NULL,
                        `userName` TEXT NOT NULL,
                        `userEmail` TEXT NOT NULL,
                        `role` TEXT NOT NULL,
                        `allBranches` INTEGER NOT NULL,
                        `isPrimaryBranch` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `assignedBy` TEXT NOT NULL,
                        `assignedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branch_user_assignments_orgId` ON `branch_user_assignments` (`orgId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branch_user_assignments_branchId` ON `branch_user_assignments` (`branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branch_user_assignments_employeeId` ON `branch_user_assignments` (`employeeId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branch_user_assignments_userUid` ON `branch_user_assignments` (`userUid`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_branch_user_assignments_branchId_employeeId` ON `branch_user_assignments` (`branchId`, `employeeId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `branch_settings` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `invoicePrefix` TEXT NOT NULL,
                        `invoiceNumberPadding` INTEGER NOT NULL,
                        `resetYearly` INTEGER NOT NULL,
                        `gstEnabled` INTEGER NOT NULL,
                        `receiptLayout` TEXT NOT NULL,
                        `thermalPrinterName` TEXT NOT NULL,
                        `thermalPrinterAddress` TEXT NOT NULL,
                        `thermalPaperWidthMm` INTEGER NOT NULL,
                        `defaultPaymentModes` TEXT NOT NULL,
                        `lowStockThreshold` INTEGER NOT NULL,
                        `nearExpiryAlertDays` INTEGER NOT NULL,
                        `stockAlertsEnabled` INTEGER NOT NULL,
                        `expiryAlertsEnabled` INTEGER NOT NULL,
                        `transferApprovalRequired` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_branch_settings_branchId` ON `branch_settings` (`branchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `branch_inventory_configs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `minStockLevel` INTEGER NOT NULL,
                        `maxStockLevel` INTEGER NOT NULL,
                        `rackLocation` TEXT NOT NULL,
                        `customSellingPricePaise` INTEGER,
                        `isActiveForBranch` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        FOREIGN KEY(`branchId`) REFERENCES `branches`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`medicineId`) REFERENCES `medicines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_branch_inventory_configs_branchId_medicineId` ON `branch_inventory_configs` (`branchId`, `medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_branch_inventory_configs_medicineId` ON `branch_inventory_configs` (`medicineId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_transfers` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `transferNumber` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `sourceBranchId` INTEGER NOT NULL,
                        `sourceBranchName` TEXT NOT NULL,
                        `sourceBranchCode` TEXT NOT NULL,
                        `destinationBranchId` INTEGER NOT NULL,
                        `destinationBranchName` TEXT NOT NULL,
                        `destinationBranchCode` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `totalItems` INTEGER NOT NULL,
                        `totalRequestedQty` INTEGER NOT NULL,
                        `totalDispatchedQty` INTEGER NOT NULL,
                        `totalReceivedQty` INTEGER NOT NULL,
                        `totalDamagedOrMissingQty` INTEGER NOT NULL,
                        `estimatedValuePaise` INTEGER NOT NULL,
                        `stockDeductedFromSource` INTEGER NOT NULL,
                        `stockAddedToDest` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `rejectionOrCancelReason` TEXT,
                        `requestedBy` TEXT NOT NULL,
                        `approvedBy` TEXT,
                        `dispatchedBy` TEXT,
                        `receivedBy` TEXT,
                        `requestedAtMillis` INTEGER,
                        `approvedAtMillis` INTEGER,
                        `dispatchedAtMillis` INTEGER,
                        `receivedAtMillis` INTEGER,
                        `syncVersion` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_stock_transfers_transferNumber` ON `stock_transfers` (`transferNumber`)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_stock_transfers_idempotencyKey` ON `stock_transfers` (`idempotencyKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfers_sourceBranchId` ON `stock_transfers` (`sourceBranchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfers_destinationBranchId` ON `stock_transfers` (`destinationBranchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfers_status` ON `stock_transfers` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfers_createdAt` ON `stock_transfers` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_transfer_items` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transferId` INTEGER NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `genericName` TEXT NOT NULL,
                        `sourceBatchId` INTEGER NOT NULL,
                        `destinationBatchId` INTEGER,
                        `batchNumber` TEXT NOT NULL,
                        `manufacturingDateMillis` INTEGER NOT NULL,
                        `expiryDateMillis` INTEGER NOT NULL,
                        `purchasePricePaise` INTEGER NOT NULL,
                        `mrpPaise` INTEGER NOT NULL,
                        `sellingPricePaise` INTEGER NOT NULL,
                        `gstPercent` REAL NOT NULL,
                        `requestedQty` INTEGER NOT NULL,
                        `dispatchedQty` INTEGER NOT NULL,
                        `receivedQty` INTEGER NOT NULL,
                        `damagedOrMissingQty` INTEGER NOT NULL,
                        `discrepancyNotes` TEXT NOT NULL,
                        FOREIGN KEY(`transferId`) REFERENCES `stock_transfers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfer_items_transferId` ON `stock_transfer_items` (`transferId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfer_items_medicineId` ON `stock_transfer_items` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfer_items_sourceBatchId` ON `stock_transfer_items` (`sourceBatchId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `stock_transfer_approvals` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `transferId` INTEGER NOT NULL,
                        `action` TEXT NOT NULL,
                        `actorName` TEXT NOT NULL,
                        `actorRole` TEXT NOT NULL,
                        `comment` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        FOREIGN KEY(`transferId`) REFERENCES `stock_transfers`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfer_approvals_transferId` ON `stock_transfer_approvals` (`transferId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_stock_transfer_approvals_timestamp` ON `stock_transfer_approvals` (`timestamp`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `cloud_sync_records` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `branchCode` TEXT NOT NULL,
                        `entityType` TEXT NOT NULL,
                        `entityKey` TEXT NOT NULL,
                        `idempotencyKey` TEXT NOT NULL,
                        `operation` TEXT NOT NULL,
                        `payloadJson` TEXT NOT NULL,
                        `payloadHash` TEXT NOT NULL,
                        `clientVersion` INTEGER NOT NULL,
                        `syncStatus` TEXT NOT NULL,
                        `retryCount` INTEGER NOT NULL,
                        `lastError` TEXT,
                        `lastAttemptAtMillis` INTEGER,
                        `syncedAtMillis` INTEGER,
                        `cloudDocId` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_cloud_sync_records_idempotencyKey` ON `cloud_sync_records` (`idempotencyKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_sync_records_syncStatus` ON `cloud_sync_records` (`syncStatus`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_sync_records_entityType_entityKey` ON `cloud_sync_records` (`entityType`, `entityKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_sync_records_branchId` ON `cloud_sync_records` (`branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_cloud_sync_records_createdAt` ON `cloud_sync_records` (`createdAt`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_conflicts` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `branchId` INTEGER NOT NULL,
                        `branchCode` TEXT NOT NULL,
                        `cloudConflictId` TEXT NOT NULL,
                        `syncRecordId` INTEGER,
                        `entityType` TEXT NOT NULL,
                        `entityKey` TEXT NOT NULL,
                        `localVersion` INTEGER NOT NULL,
                        `cloudVersion` INTEGER NOT NULL,
                        `localSummary` TEXT NOT NULL,
                        `cloudSummary` TEXT NOT NULL,
                        `localPayloadJson` TEXT NOT NULL,
                        `cloudPayloadJson` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `resolvedBy` TEXT,
                        `resolutionNote` TEXT,
                        `detectedAtMillis` INTEGER NOT NULL,
                        `resolvedAtMillis` INTEGER
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_conflicts_status` ON `sync_conflicts` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_conflicts_entityType_entityKey` ON `sync_conflicts` (`entityType`, `entityKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_conflicts_branchId` ON `sync_conflicts` (`branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_sync_conflicts_detectedAtMillis` ON `sync_conflicts` (`detectedAtMillis`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `sync_checkpoints` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `scopeKey` TEXT NOT NULL,
                        `lastPulledAtMillis` INTEGER NOT NULL,
                        `lastPushedAtMillis` INTEGER NOT NULL,
                        `lastSuccessfulSyncAtMillis` INTEGER NOT NULL,
                        `lastSyncedDocCount` INTEGER NOT NULL,
                        `lastSyncStatus` TEXT NOT NULL,
                        `lastError` TEXT,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_sync_checkpoints_orgId_scopeKey` ON `sync_checkpoints` (`orgId`, `scopeKey`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `device_registrations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `userUid` TEXT NOT NULL,
                        `userEmail` TEXT NOT NULL,
                        `activeBranchId` INTEGER NOT NULL,
                        `activeBranchCode` TEXT NOT NULL,
                        `appVersion` TEXT NOT NULL,
                        `isCurrentDevice` INTEGER NOT NULL,
                        `isActive` INTEGER NOT NULL,
                        `lastSeenAtMillis` INTEGER NOT NULL,
                        `registeredAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_device_registrations_deviceId` ON `device_registrations` (`deviceId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_device_registrations_orgId` ON `device_registrations` (`orgId`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `organization_audit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orgId` INTEGER NOT NULL,
                        `branchId` INTEGER,
                        `branchCode` TEXT NOT NULL,
                        `actorUid` TEXT NOT NULL,
                        `actorName` TEXT NOT NULL,
                        `actorRole` TEXT NOT NULL,
                        `module` TEXT NOT NULL,
                        `action` TEXT NOT NULL,
                        `targetRef` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `syncedToCloud` INTEGER NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_organization_audit_logs_orgId` ON `organization_audit_logs` (`orgId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_organization_audit_logs_branchId` ON `organization_audit_logs` (`branchId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_organization_audit_logs_module` ON `organization_audit_logs` (`module`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_organization_audit_logs_timestamp` ON `organization_audit_logs` (`timestamp`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `medicine_catalog_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `medicineId` INTEGER NOT NULL,
                        `medicineName` TEXT NOT NULL,
                        `versionNumber` INTEGER NOT NULL,
                        `changedFieldsSummary` TEXT NOT NULL,
                        `previousSnapshotJson` TEXT NOT NULL,
                        `updatedSnapshotJson` TEXT NOT NULL,
                        `updatedBy` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medicine_catalog_history_medicineId` ON `medicine_catalog_history` (`medicineId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_medicine_catalog_history_timestamp` ON `medicine_catalog_history` (`timestamp`)")

                // 3. Seed default organization & Main Branch from existing single-branch settings (preserves all records)
                val now = System.currentTimeMillis()
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `organizations` (`id`, `orgCode`, `name`, `cloudOrgId`, `ownerUid`, `ownerName`, `contactEmail`, `contactPhone`, `gstin`, `headOfficeAddress`, `stateName`, `defaultCurrency`, `status`, `createdAt`, `updatedAt`)
                    VALUES (1, 'ORG-DEFAULT-001', COALESCE((SELECT pharmacyName FROM pharmacy_settings WHERE id = 1), 'MediCare Pro Pharmacy Group'), '', '', 'Owner / Admin', COALESCE((SELECT email FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT contactNumber FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT gstin FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT address FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT stateName FROM pharmacy_settings WHERE id = 1), 'Maharashtra'), 'INR', 'ACTIVE', $now, $now)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `branches` (`id`, `orgId`, `cloudBranchId`, `branchCode`, `branchName`, `address`, `city`, `stateName`, `pincode`, `contactNumber`, `email`, `gstin`, `drugLicense20B`, `drugLicense21B`, `managerName`, `managerEmployeeId`, `operatingHours`, `status`, `isPrimary`, `createdAt`, `updatedAt`)
                    VALUES (1, 1, '', 'MAIN', 'Main Branch', COALESCE((SELECT address FROM pharmacy_settings WHERE id = 1), ''), 'Pune', COALESCE((SELECT stateName FROM pharmacy_settings WHERE id = 1), 'Maharashtra'), '', COALESCE((SELECT contactNumber FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT email FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT gstin FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT drugLicense20B FROM pharmacy_settings WHERE id = 1), ''), COALESCE((SELECT drugLicense21B FROM pharmacy_settings WHERE id = 1), ''), 'Owner / Admin', NULL, '09:00 AM – 10:00 PM', 'ACTIVE', 1, $now, $now)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `branch_settings` (`branchId`, `invoicePrefix`, `invoiceNumberPadding`, `resetYearly`, `gstEnabled`, `receiptLayout`, `thermalPrinterName`, `thermalPrinterAddress`, `thermalPaperWidthMm`, `defaultPaymentModes`, `lowStockThreshold`, `nearExpiryAlertDays`, `stockAlertsEnabled`, `expiryAlertsEnabled`, `transferApprovalRequired`, `updatedAt`)
                    VALUES (1, COALESCE((SELECT invoicePrefix FROM pharmacy_settings WHERE id = 1), 'MCP-MAIN-'), 4, 0, 1, 'TAX_INVOICE_A4', '', '', 58, 'CASH,UPI,DEBIT_CARD,CREDIT_CARD,CREDIT', COALESCE((SELECT defaultLowStockThreshold FROM pharmacy_settings WHERE id = 1), 20), COALESCE((SELECT nearExpiryAlertDays FROM pharmacy_settings WHERE id = 1), 90), 1, 1, 1, $now)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `sync_checkpoints` (`orgId`, `scopeKey`, `lastPulledAtMillis`, `lastPushedAtMillis`, `lastSuccessfulSyncAtMillis`, `lastSyncedDocCount`, `lastSyncStatus`, `lastError`, `updatedAt`)
                    VALUES (1, 'GLOBAL', 0, 0, 0, 0, 'NEVER', NULL, $now)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `billing_config` (
                        `id` INTEGER NOT NULL,
                        `upiId` TEXT NOT NULL,
                        `payeeName` TEXT NOT NULL,
                        `contactPhone` TEXT NOT NULL,
                        `currency` TEXT NOT NULL,
                        `minAmountPaise` INTEGER NOT NULL,
                        `lifetimeEnabled` INTEGER NOT NULL,
                        `recurringEnabled` INTEGER NOT NULL,
                        `autoRenewRemindersEnabled` INTEGER NOT NULL,
                        `promoEnabled` INTEGER NOT NULL,
                        `freeTrialEnabled` INTEGER NOT NULL,
                        `freeTrialDays` INTEGER NOT NULL,
                        `reminderDaysBefore` INTEGER NOT NULL,
                        `requireManualRenewal` INTEGER NOT NULL,
                        `appLockEnabled` INTEGER NOT NULL,
                        `configVersion` INTEGER NOT NULL,
                        `updatedBy` TEXT NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subscription_plans` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `planCode` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `description` TEXT NOT NULL,
                        `durationDays` INTEGER NOT NULL,
                        `isLifetime` INTEGER NOT NULL,
                        `basePricePaise` INTEGER NOT NULL,
                        `promoPricePaise` INTEGER,
                        `discountPercent` REAL NOT NULL,
                        `discountAmountPaise` INTEGER NOT NULL,
                        `isPromoActive` INTEGER NOT NULL,
                        `isEnabled` INTEGER NOT NULL,
                        `isRecurringAllowed` INTEGER NOT NULL,
                        `sortOrder` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subscription_plans_planCode` ON `subscription_plans` (`planCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subscription_plans_isEnabled_sortOrder` ON `subscription_plans` (`isEnabled`, `sortOrder`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `subscription_orders` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orderRef` TEXT NOT NULL,
                        `planId` INTEGER NOT NULL,
                        `planCode` TEXT NOT NULL,
                        `planName` TEXT NOT NULL,
                        `durationDays` INTEGER NOT NULL,
                        `isLifetime` INTEGER NOT NULL,
                        `originalAmountPaise` INTEGER NOT NULL,
                        `appliedDiscountPaise` INTEGER NOT NULL,
                        `exactAmountPaise` INTEGER NOT NULL,
                        `currency` TEXT NOT NULL,
                        `upiIdSnapshot` TEXT NOT NULL,
                        `payeeNameSnapshot` TEXT NOT NULL,
                        `upiUriSnapshot` TEXT NOT NULL,
                        `customerName` TEXT NOT NULL,
                        `customerPhone` TEXT NOT NULL,
                        `customerDeviceId` TEXT NOT NULL,
                        `utrReference` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `autoRenewEnabled` INTEGER NOT NULL,
                        `notes` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_subscription_orders_orderRef` ON `subscription_orders` (`orderRef`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subscription_orders_status_createdAt` ON `subscription_orders` (`status`, `createdAt`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_subscription_orders_planCode` ON `subscription_orders` (`planCode`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `activation_codes` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `orderId` INTEGER NOT NULL,
                        `orderRef` TEXT NOT NULL,
                        `codeHash` TEXT NOT NULL,
                        `maskedCode` TEXT NOT NULL,
                        `planName` TEXT NOT NULL,
                        `durationDays` INTEGER NOT NULL,
                        `isLifetime` INTEGER NOT NULL,
                        `amountPaise` INTEGER NOT NULL,
                        `status` TEXT NOT NULL,
                        `issuedBy` TEXT NOT NULL,
                        `issuedAt` INTEGER NOT NULL,
                        `redeemedByDeviceId` TEXT NOT NULL,
                        `redeemedAt` INTEGER,
                        `expiresAt` INTEGER,
                        FOREIGN KEY(`orderId`) REFERENCES `subscription_orders`(`id`) ON UPDATE NO ACTION ON DELETE RESTRICT
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_activation_codes_codeHash` ON `activation_codes` (`codeHash`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_activation_codes_orderId` ON `activation_codes` (`orderId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_activation_codes_status` ON `activation_codes` (`status`)")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `app_subscription_state` (
                        `id` INTEGER NOT NULL,
                        `isUnlocked` INTEGER NOT NULL,
                        `activePlanCode` TEXT NOT NULL,
                        `activePlanName` TEXT NOT NULL,
                        `isLifetime` INTEGER NOT NULL,
                        `activeOrderRef` TEXT NOT NULL,
                        `isFreeTrial` INTEGER NOT NULL,
                        `trialUsed` INTEGER NOT NULL,
                        `activatedAtMillis` INTEGER NOT NULL,
                        `expiresAtMillis` INTEGER NOT NULL,
                        `autoRenewEnabled` INTEGER NOT NULL,
                        `renewalCount` INTEGER NOT NULL,
                        `lastReminderAtMillis` INTEGER NOT NULL,
                        `boundDeviceId` TEXT NOT NULL,
                        `integrityHash` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                    """.trimIndent()
                )

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `billing_audit_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `action` TEXT NOT NULL,
                        `actorName` TEXT NOT NULL,
                        `actorRole` TEXT NOT NULL,
                        `targetRef` TEXT NOT NULL,
                        `oldValueSummary` TEXT NOT NULL,
                        `newValueSummary` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_billing_audit_logs_timestamp` ON `billing_audit_logs` (`timestamp`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_billing_audit_logs_action` ON `billing_audit_logs` (`action`)")

                // Seed owner-specified billing configuration (Trendy Mobiles) & plans
                val now = System.currentTimeMillis()
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `billing_config`
                    (`id`, `upiId`, `payeeName`, `contactPhone`, `currency`, `minAmountPaise`, `lifetimeEnabled`, `recurringEnabled`, `autoRenewRemindersEnabled`, `promoEnabled`, `freeTrialEnabled`, `freeTrialDays`, `reminderDaysBefore`, `requireManualRenewal`, `appLockEnabled`, `configVersion`, `updatedBy`, `updatedAt`)
                    VALUES (1, '9096333822-1@okbizaxis', 'Trendy Mobiles', '+91 90963 33822', 'INR', 100, 1, 1, 1, 0, 1, 1, 3, 1, 1, 1, 'Owner Setup', $now)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `subscription_plans` (`planCode`, `name`, `description`, `durationDays`, `isLifetime`, `basePricePaise`, `promoPricePaise`, `discountPercent`, `discountAmountPaise`, `isPromoActive`, `isEnabled`, `isRecurringAllowed`, `sortOrder`, `createdAt`, `updatedAt`)
                    VALUES
                    ('MONTHLY_30D', '30 Days Plan', 'Full access to MediCare Pro for 30 days with auto-renew reminders', 30, 0, 19900, NULL, 0.0, 0, 0, 1, 1, 1, $now, $now),
                    ('QUARTERLY_3M', '3 Months Plan', 'Full access for 90 days — save compared to monthly billing', 90, 0, 49900, NULL, 0.0, 0, 0, 1, 1, 2, $now, $now),
                    ('HALF_YEARLY_6M', '6 Months Plan', 'Full access for 180 days with recurring renewal tracking', 180, 0, 129900, NULL, 0.0, 0, 0, 1, 1, 3, $now, $now),
                    ('YEARLY_1Y', '1 Year Plan', 'Best recurring value — 365 days full pharmacy & multi-branch suite', 365, 0, 199900, NULL, 0.0, 0, 0, 1, 1, 4, $now, $now),
                    ('LIFETIME', 'Lifetime App Unlock', 'One-time payment for permanent unlimited app unlock', 0, 1, 1999900, NULL, 0.0, 0, 0, 1, 0, 5, $now, $now),
                    ('WEEKLY_7D', 'Weekly Plan (Disabled)', 'Optional 7-day plan — set a valid price >= ₹1 before enabling', 7, 0, 0, NULL, 0.0, 0, 0, 0, 1, 6, $now, $now)
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT OR IGNORE INTO `app_subscription_state`
                    (`id`, `isUnlocked`, `activePlanCode`, `activePlanName`, `isLifetime`, `activeOrderRef`, `isFreeTrial`, `trialUsed`, `activatedAtMillis`, `expiresAtMillis`, `autoRenewEnabled`, `renewalCount`, `lastReminderAtMillis`, `boundDeviceId`, `integrityHash`)
                    VALUES (1, 0, '', '', 0, '', 0, 0, 0, 0, 1, 0, 0, '', '')
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    INSERT INTO `billing_audit_logs` (`action`, `actorName`, `actorRole`, `targetRef`, `oldValueSummary`, `newValueSummary`, `timestamp`)
                    VALUES ('INITIAL_BILLING_SETUP', 'Owner Setup', 'OWNER', 'CONFIG-v1', '', 'UPI=9096333822-1@okbizaxis; Payee=Trendy Mobiles; Plans=30d ₹199, 3m ₹499, 6m ₹1299, 1y ₹1999, Lifetime ₹19999', $now)
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subscription_orders` ADD COLUMN `customerAddress` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `user_activity_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `activityId` TEXT NOT NULL,
                        `actorUid` TEXT NOT NULL,
                        `actorEmail` TEXT NOT NULL,
                        `loginId` TEXT NOT NULL,
                        `userType` TEXT NOT NULL,
                        `eventType` TEXT NOT NULL,
                        `screenName` TEXT NOT NULL,
                        `summary` TEXT NOT NULL,
                        `deviceId` TEXT NOT NULL,
                        `deviceName` TEXT NOT NULL,
                        `locationLabel` TEXT NOT NULL,
                        `createdAtMillis` INTEGER NOT NULL,
                        `expiresAtMillis` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_activity_logs_expiresAtMillis` ON `user_activity_logs` (`expiresAtMillis`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_user_activity_logs_createdAtMillis` ON `user_activity_logs` (`createdAtMillis`)")
            }
        }

        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `subscription_orders` ADD COLUMN `customerEmail` TEXT NOT NULL DEFAULT ''")
            }
        }

        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `activation_codes`")
                db.execSQL("DROP TABLE IF EXISTS `subscription_orders`")
                db.execSQL("DROP TABLE IF EXISTS `subscription_plans`")
                db.execSQL("DROP TABLE IF EXISTS `billing_config`")
                db.execSQL("DROP TABLE IF EXISTS `app_subscription_state`")
                db.execSQL("DROP TABLE IF EXISTS `billing_audit_logs`")
                db.execSQL("DROP TABLE IF EXISTS `user_activity_logs`")
            }
        }

        private const val DATABASE_NAME = "medicare_pro_db"
        private val SQLITE_MAGIC_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        internal fun removeCorruptedDatabaseIfNeeded(context: Context, dbName: String = DATABASE_NAME): Boolean {
            return try {
                val dbFile = context.getDatabasePath(dbName)
                if (!dbFile.exists() || dbFile.length() == 0L) return false
                val header = ByteArray(16)
                val readCount = dbFile.inputStream().use { it.read(header) }
                val isValid = readCount == 16 && header.contentEquals(SQLITE_MAGIC_HEADER)
                if (!isValid) {
                    dbFile.delete()
                    java.io.File(dbFile.path + "-wal").delete()
                    java.io.File(dbFile.path + "-shm").delete()
                    java.io.File(dbFile.path + "-journal").delete()
                    true
                } else {
                    false
                }
            } catch (_: Throwable) {
                false
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                removeCorruptedDatabaseIfNeeded(appContext, DATABASE_NAME)
                val instance = Room.databaseBuilder(
                    appContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .addMigrations(
                        MIGRATION_1_2,
                        MIGRATION_2_3,
                        MIGRATION_3_4,
                        MIGRATION_4_5,
                        MIGRATION_5_6,
                        MIGRATION_6_7,
                        MIGRATION_7_8,
                        MIGRATION_8_9,
                        MIGRATION_9_10,
                        MIGRATION_10_11
                    )
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}
