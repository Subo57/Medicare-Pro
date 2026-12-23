package com.example

import android.content.Context
import android.os.Looper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.BillingAuthManager
import com.example.data.repository.SubscriptionRepository
import com.example.viewmodel.SubscriptionViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [24])
class AppLaunchCrashApi24Test {

    @Test
    fun mainActivity_launchesCleanlyOnAndroid7() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
            }
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [30])
class AppLaunchCrashApi30Test {

    @Test
    fun mainActivity_launchesCleanlyOnAndroid11() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
            }
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun cloudSync_failsGracefullyWhenSignedOutOrCloudUnavailable() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<MediCareApplication>()
        val result = app.cloudSyncRepository.syncNow()
        assertTrue("Sync must return Result.failure instead of crashing offline", result.isFailure)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLaunchCrashApi34Test {

    @Test
    fun mainActivity_launchesCleanlyOnAndroid14() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
            }
            shadowOf(Looper.getMainLooper()).idle()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AppLaunchCrashApi36Test {

    @Test
    fun mainActivity_launchesCleanlyOnAndroid16() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertNotNull(activity)
            }
            shadowOf(Looper.getMainLooper()).idle()
        }
    }

    @Test
    fun appDatabase_freshOpenAndSeed_works() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.databaseBuilder(context, AppDatabase::class.java, "test_fresh_v6_db")
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10
            )
            .build()
        try {
            db.stage7Dao().ensureDefaultOrgAndBranchSeeded(db.settingsDao().getSettingsOnce())
            assertNotNull(db.stage7Dao().getPrimaryOrganization())
            assertEquals(1, db.stage7Dao().countBranches(1L))
        } finally {
            db.close()
            context.deleteDatabase("test_fresh_v6_db")
        }
    }

    @Test
    fun migration5To6_withPopulatedSettingsAndStage1To5Rows_validatesSchemaAndPreservesData() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "migration_5_6_regression.db").apply { delete() }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(5) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val support = helper.writableDatabase
        // Base v1/v2 Stage 1 schema
        support.execSQL(
            """
            CREATE TABLE `medicines` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL, `genericName` TEXT NOT NULL, `brandName` TEXT NOT NULL,
                `manufacturer` TEXT NOT NULL, `category` TEXT NOT NULL, `composition` TEXT NOT NULL,
                `strength` TEXT NOT NULL, `dosageForm` TEXT NOT NULL, `packSize` TEXT NOT NULL,
                `hsnCode` TEXT NOT NULL, `defaultGstPercent` REAL NOT NULL, `barcode` TEXT NOT NULL,
                `minStockLevel` INTEGER NOT NULL, `rackNumber` TEXT NOT NULL,
                `prescriptionRequired` INTEGER NOT NULL, `scheduleType` TEXT NOT NULL,
                `unitsSoldMonth` INTEGER NOT NULL, `notes` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicines_name` ON `medicines` (`name`)")
        support.execSQL("CREATE INDEX `index_medicines_genericName` ON `medicines` (`genericName`)")
        support.execSQL("CREATE INDEX `index_medicines_barcode` ON `medicines` (`barcode`)")
        support.execSQL("CREATE INDEX `index_medicines_category` ON `medicines` (`category`)")
        support.execSQL(
            """
            CREATE TABLE `medicine_batches` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `medicineId` INTEGER NOT NULL, `batchNumber` TEXT NOT NULL,
                `manufacturingDateMillis` INTEGER NOT NULL, `expiryDateMillis` INTEGER NOT NULL,
                `purchasePrice` REAL NOT NULL, `mrp` REAL NOT NULL, `sellingPrice` REAL NOT NULL,
                `gstPercent` REAL NOT NULL, `supplierName` TEXT NOT NULL,
                `availableStock` INTEGER NOT NULL, `isDisposedOrReturned` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                FOREIGN KEY(`medicineId`) REFERENCES `medicines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicine_batches_medicineId` ON `medicine_batches` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_batchNumber` ON `medicine_batches` (`batchNumber`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_expiryDateMillis` ON `medicine_batches` (`expiryDateMillis`)")
        support.execSQL(
            """
            CREATE TABLE `stock_audit_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `medicineId` INTEGER,
                `medicineName` TEXT NOT NULL, `batchId` INTEGER, `batchNumber` TEXT NOT NULL,
                `actionType` TEXT NOT NULL, `previousQty` INTEGER NOT NULL, `newQty` INTEGER NOT NULL,
                `deltaQty` INTEGER NOT NULL, `reason` TEXT NOT NULL, `performedBy` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_stock_audit_logs_medicineId` ON `stock_audit_logs` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_stock_audit_logs_timestamp` ON `stock_audit_logs` (`timestamp`)")
        support.execSQL(
            """
            CREATE TABLE `daily_metrics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayLabel` TEXT NOT NULL,
                `periodType` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL,
                `salesAmount` REAL NOT NULL, `purchaseAmount` REAL NOT NULL,
                `grossProfitEstimate` REAL NOT NULL, `billCount` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `recent_transactions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceRef` TEXT NOT NULL,
                `partyName` TEXT NOT NULL, `txnType` TEXT NOT NULL,
                `amount` REAL NOT NULL, `paymentMode` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `pharmacy_settings` (
                `id` INTEGER PRIMARY KEY NOT NULL, `pharmacyName` TEXT NOT NULL,
                `tagline` TEXT NOT NULL, `address` TEXT NOT NULL,
                `stateName` TEXT NOT NULL, `contactNumber` TEXT NOT NULL,
                `email` TEXT NOT NULL, `gstin` TEXT NOT NULL,
                `drugLicense20B` TEXT NOT NULL, `drugLicense21B` TEXT NOT NULL,
                `invoicePrefix` TEXT NOT NULL, `languageCode` TEXT NOT NULL,
                `themeMode` TEXT NOT NULL, `nearExpiryAlertDays` INTEGER NOT NULL,
                `defaultLowStockThreshold` INTEGER NOT NULL, `customerCount` INTEGER NOT NULL,
                `customerOutstandingDue` REAL NOT NULL, `supplierOutstandingDue` REAL NOT NULL
            )
            """.trimIndent()
        )

        // Advance genuinely through every Stage migration to reach exact v5 shape
        AppDatabase.MIGRATION_1_2.migrate(support)
        AppDatabase.MIGRATION_2_3.migrate(support)
        AppDatabase.MIGRATION_3_4.migrate(support)
        AppDatabase.MIGRATION_4_5.migrate(support)

        // Populate pharmacy_settings & Stage 1 rows BEFORE v5 -> v6 migration
        support.execSQL(
            """
            INSERT INTO pharmacy_settings (id, pharmacyName, tagline, address, stateName, contactNumber, email, gstin, drugLicense20B, drugLicense21B, invoicePrefix, languageCode, themeMode, nearExpiryAlertDays, defaultLowStockThreshold, customerCount, customerOutstandingDue, supplierOutstandingDue)
            VALUES (1, 'Shree Sai Medical', 'Licensed Chemist', 'MG Road, Pune', 'Maharashtra', '9876543210', 'sai@med.in', '27AABCU9603R1ZM', 'DL20B-1', 'DL21B-1', 'SSM-', 'EN', 'SYSTEM', 60, 15, 10, 0.0, 0.0)
            """.trimIndent()
        )
        support.execSQL(
            "INSERT INTO medicines (id, name, genericName, brandName, manufacturer, category, composition, strength, dosageForm, packSize, hsnCode, defaultGstPercent, barcode, minStockLevel, preferredMaxStock, rackNumber, prescriptionRequired, scheduleType, unitsSoldMonth, notes, createdAt, updatedAt) VALUES (1, 'Paracetamol 500', 'Paracetamol', 'Crocin', 'GSK', 'Tablets', '500mg', '500mg', 'Tab', '15', '3004', 12.0, '890111', 10, 200, 'B2', 0, 'OTC', 50, '', 1000, 1000)"
        )
        support.execSQL(
            "INSERT INTO medicine_batches (id, medicineId, batchNumber, manufacturingDateMillis, expiryDateMillis, purchasePrice, mrp, sellingPrice, gstPercent, supplierName, availableStock, freeQuantity, reservedQty, supplierId, batchStatus, isDisposedOrReturned, updatedAt) VALUES (1, 1, 'PCM-V5', 1000, 9999999999999, 10.0, 20.0, 18.0, 12.0, 'Dist A', 25, 0, 0, NULL, 'AVAILABLE', 0, 1000)"
        )
        helper.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10
            )
            .allowMainThreadQueries()
            .build()
        try {
            val org = migratedDb.stage7Dao().getPrimaryOrganization()
            assertNotNull("Organization must be seeded during MIGRATION_5_6", org)
            assertEquals("Shree Sai Medical", org!!.name)
            assertEquals("27AABCU9603R1ZM", org.gstin)

            val branch = migratedDb.stage7Dao().getBranchById(1L)
            assertNotNull("Main Branch must be seeded during MIGRATION_5_6", branch)
            assertEquals("MAIN", branch!!.branchCode)

            val bs = migratedDb.stage7Dao().getBranchSettings(1L)
            assertNotNull("Main branch settings must be seeded during MIGRATION_5_6", bs)
            assertEquals("SSM-", bs!!.invoicePrefix)
            assertEquals(60, bs.nearExpiryAlertDays)
            assertEquals(15, bs.lowStockThreshold)

            val batch = migratedDb.batchDao().getBatchById(1L)
            assertNotNull("Existing v5 batch must survive MIGRATION_5_6", batch)
            assertEquals(1L, batch!!.branchId)
            assertEquals("legacy-batch-1", batch.syncUuid)
            assertEquals(25, batch.availableStock)

            val billingCfg = migratedDb.subscriptionDao().getConfigOnce()
            assertNotNull("Billing config must be seeded during MIGRATION_6_7", billingCfg)
            assertEquals("9096333822-1@okbizaxis", billingCfg!!.upiId)
            assertEquals("Trendy Mobiles", billingCfg.payeeName)
            assertEquals(6, migratedDb.subscriptionDao().getAllPlansOnce().size)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }

    @Test
    fun subscriptionViewModel_marksInitializedImmediatelyWithoutNetwork() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val repo = SubscriptionRepository(
                context = context,
                db = db,
                cloudUserProvider = { null },
                onlineChecker = { false }
            )
            val vm = SubscriptionViewModel(repo, BillingAuthManager(context))
            val initialized = withTimeout(2_000L) {
                while (!vm.isInitialized.value) {
                    shadowOf(Looper.getMainLooper()).idle()
                    delay(20L)
                }
                true
            }
            assertTrue("SubscriptionViewModel must finish local-first startup immediately", initialized)
        } finally {
            db.close()
        }
    }

    @Test
    fun migration9To10_preservesExistingOrdersWithEmptyCustomerEmail() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbFile = File(context.cacheDir, "migration_9_10_regression.db").apply { delete() }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbFile.absolutePath)
                .callback(object : SupportSQLiteOpenHelper.Callback(9) {
                    override fun onCreate(db: SupportSQLiteDatabase) = Unit
                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        val support = helper.writableDatabase
        support.execSQL(
            """
            CREATE TABLE `medicines` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `name` TEXT NOT NULL, `genericName` TEXT NOT NULL, `brandName` TEXT NOT NULL,
                `manufacturer` TEXT NOT NULL, `category` TEXT NOT NULL, `composition` TEXT NOT NULL,
                `strength` TEXT NOT NULL, `dosageForm` TEXT NOT NULL, `packSize` TEXT NOT NULL,
                `hsnCode` TEXT NOT NULL, `defaultGstPercent` REAL NOT NULL, `barcode` TEXT NOT NULL,
                `minStockLevel` INTEGER NOT NULL, `rackNumber` TEXT NOT NULL,
                `prescriptionRequired` INTEGER NOT NULL, `scheduleType` TEXT NOT NULL,
                `unitsSoldMonth` INTEGER NOT NULL, `notes` TEXT NOT NULL,
                `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicines_name` ON `medicines` (`name`)")
        support.execSQL("CREATE INDEX `index_medicines_genericName` ON `medicines` (`genericName`)")
        support.execSQL("CREATE INDEX `index_medicines_barcode` ON `medicines` (`barcode`)")
        support.execSQL("CREATE INDEX `index_medicines_category` ON `medicines` (`category`)")
        support.execSQL(
            """
            CREATE TABLE `medicine_batches` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                `medicineId` INTEGER NOT NULL, `batchNumber` TEXT NOT NULL,
                `manufacturingDateMillis` INTEGER NOT NULL, `expiryDateMillis` INTEGER NOT NULL,
                `purchasePrice` REAL NOT NULL, `mrp` REAL NOT NULL, `sellingPrice` REAL NOT NULL,
                `gstPercent` REAL NOT NULL, `supplierName` TEXT NOT NULL,
                `availableStock` INTEGER NOT NULL, `isDisposedOrReturned` INTEGER NOT NULL,
                `updatedAt` INTEGER NOT NULL,
                FOREIGN KEY(`medicineId`) REFERENCES `medicines`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_medicine_batches_medicineId` ON `medicine_batches` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_batchNumber` ON `medicine_batches` (`batchNumber`)")
        support.execSQL("CREATE INDEX `index_medicine_batches_expiryDateMillis` ON `medicine_batches` (`expiryDateMillis`)")
        support.execSQL(
            """
            CREATE TABLE `stock_audit_logs` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `medicineId` INTEGER,
                `medicineName` TEXT NOT NULL, `batchId` INTEGER, `batchNumber` TEXT NOT NULL,
                `actionType` TEXT NOT NULL, `previousQty` INTEGER NOT NULL, `newQty` INTEGER NOT NULL,
                `deltaQty` INTEGER NOT NULL, `reason` TEXT NOT NULL, `performedBy` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL("CREATE INDEX `index_stock_audit_logs_medicineId` ON `stock_audit_logs` (`medicineId`)")
        support.execSQL("CREATE INDEX `index_stock_audit_logs_timestamp` ON `stock_audit_logs` (`timestamp`)")
        support.execSQL(
            """
            CREATE TABLE `daily_metrics` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `dayLabel` TEXT NOT NULL,
                `periodType` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL,
                `salesAmount` REAL NOT NULL, `purchaseAmount` REAL NOT NULL,
                `grossProfitEstimate` REAL NOT NULL, `billCount` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `recent_transactions` (
                `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `invoiceRef` TEXT NOT NULL,
                `partyName` TEXT NOT NULL, `txnType` TEXT NOT NULL,
                `amount` REAL NOT NULL, `paymentMode` TEXT NOT NULL,
                `timestamp` INTEGER NOT NULL
            )
            """.trimIndent()
        )
        support.execSQL(
            """
            CREATE TABLE `pharmacy_settings` (
                `id` INTEGER PRIMARY KEY NOT NULL, `pharmacyName` TEXT NOT NULL,
                `tagline` TEXT NOT NULL, `address` TEXT NOT NULL,
                `stateName` TEXT NOT NULL, `contactNumber` TEXT NOT NULL,
                `email` TEXT NOT NULL, `gstin` TEXT NOT NULL,
                `drugLicense20B` TEXT NOT NULL, `drugLicense21B` TEXT NOT NULL,
                `invoicePrefix` TEXT NOT NULL, `languageCode` TEXT NOT NULL,
                `themeMode` TEXT NOT NULL, `nearExpiryAlertDays` INTEGER NOT NULL,
                `defaultLowStockThreshold` INTEGER NOT NULL, `customerCount` INTEGER NOT NULL,
                `customerOutstandingDue` REAL NOT NULL, `supplierOutstandingDue` REAL NOT NULL
            )
            """.trimIndent()
        )
        AppDatabase.MIGRATION_1_2.migrate(support)
        AppDatabase.MIGRATION_2_3.migrate(support)
        AppDatabase.MIGRATION_3_4.migrate(support)
        AppDatabase.MIGRATION_4_5.migrate(support)
        AppDatabase.MIGRATION_5_6.migrate(support)
        AppDatabase.MIGRATION_6_7.migrate(support)
        AppDatabase.MIGRATION_7_8.migrate(support)
        AppDatabase.MIGRATION_8_9.migrate(support)

        support.execSQL(
            """
            INSERT INTO subscription_orders (
                orderRef, planId, planCode, planName, durationDays, isLifetime,
                originalAmountPaise, appliedDiscountPaise, exactAmountPaise, currency,
                upiIdSnapshot, payeeNameSnapshot, upiUriSnapshot, customerName,
                customerPhone, customerAddress, customerDeviceId, utrReference,
                status, autoRenewEnabled, notes, createdAt, updatedAt
            ) VALUES (
                'MCP-V9-LEGACY', 1, 'MONTHLY_30D', '30 Days Plan', 30, 0,
                19900, 0, 19900, 'INR',
                '9096333822-1@okbizaxis', 'Trendy Mobiles', 'upi://pay?pa=test', 'Legacy User',
                '9876543210', 'Sangli', 'dev-v9', '',
                'PENDING_PAYMENT', 1, '', 1000, 1000
            )
            """.trimIndent()
        )
        helper.close()

        val migratedDb = Room.databaseBuilder(context, AppDatabase::class.java, dbFile.absolutePath)
            .addMigrations(AppDatabase.MIGRATION_9_10)
            .allowMainThreadQueries()
            .build()
        try {
            val order = migratedDb.subscriptionDao().getOrderByRef("MCP-V9-LEGACY")
            assertNotNull("Pre-existing v9 order must survive MIGRATION_9_10", order)
            assertEquals("Legacy User", order!!.customerName)
            assertEquals("", order.customerEmail)
        } finally {
            migratedDb.close()
            dbFile.delete()
        }
    }
}
