package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.AppSubscriptionStateEntity
import com.example.data.repository.SubscriptionRepository
import com.example.domain.SubscriptionEngine
import com.example.utils.AppIntegrityGuard
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceResetAndIntegrityTest {
    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repo: SubscriptionRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { null }
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun integrityGuardAllowsNormalPathAndBlocksClonePaths() {
        assertTrue(
            AppIntegrityGuard.checkDataDirectoryPath("/data/user/0/com.aistudio.medicarepro.phrmxk/files").allowed
        )
        assertTrue(
            AppIntegrityGuard.checkDataDirectoryPath("/data/data/com.aistudio.medicarepro.phrmxk/files").allowed
        )
        assertFalse(
            AppIntegrityGuard.checkDataDirectoryPath("/data/user/999/com.aistudio.medicarepro.phrmxk/files").allowed
        )
        assertFalse(
            AppIntegrityGuard.checkDataDirectoryPath("/data/user/0/com.lbe.parallel.intl/parallel_intl/0/com.aistudio.medicarepro.phrmxk/files").allowed
        )
        assertFalse(
            AppIntegrityGuard.checkDataDirectoryPath("/data/user/0/com.ludashi.dualspace/virtual/data/user/0/com.aistudio.medicarepro.phrmxk/files").allowed
        )
    }

    @Test
    fun redeem18DigitCodeRejectsCrossPlanAndDifferentOrderCodes() = runTest {
        val onlineRepo = SubscriptionRepository(
            context = context,
            db = db,
            cloudUserProvider = { null },
            onlineChecker = { true }
        )
        val now = System.currentTimeMillis()
        val monthlyOrder = com.example.data.local.SubscriptionOrderEntity(
            orderRef = "MCP-M-100",
            planId = 1L,
            planCode = "MONTHLY",
            planName = "1 Month Plan",
            durationDays = 30,
            isLifetime = false,
            originalAmountPaise = 49900L,
            appliedDiscountPaise = 0L,
            exactAmountPaise = 49900L,
            currency = "INR",
            upiIdSnapshot = "test@upi",
            payeeNameSnapshot = "Trendy Mobiles",
            upiUriSnapshot = "upi://pay",
            customerDeviceId = "dev-1",
            status = "CONFIRMED_FOR_PAYMENT",
            createdAt = now,
            updatedAt = now
        )
        val monthlyId = db.subscriptionDao().insertOrder(monthlyOrder)
        val issuedMonthly = onlineRepo.approveOrderAndGenerateCode(monthlyId).getOrThrow()

        // Cross-plan redemption must fail
        val wrongPlan = onlineRepo.redeem18DigitCode(
            rawInput = issuedMonthly.rawCodeDigits,
            expectedPlanCode = "YEARLY",
            expectedOrderRef = "MCP-Y-200"
        )
        assertTrue(wrongPlan.isFailure)

        // Matching plan with wrong orderRef must fail
        val wrongOrder = onlineRepo.redeem18DigitCode(
            rawInput = issuedMonthly.rawCodeDigits,
            expectedPlanCode = "MONTHLY",
            expectedOrderRef = "MCP-M-999"
        )
        assertTrue(wrongOrder.isFailure)

        // Exact matching order & plan succeeds
        val rightPlan = onlineRepo.redeem18DigitCode(
            rawInput = issuedMonthly.rawCodeDigits,
            expectedPlanCode = "MONTHLY",
            expectedOrderRef = "MCP-M-100"
        )
        assertTrue(rightPlan.isSuccess)
    }

    @Test
    fun appUpdateManagerHidesButtonAfterClickAndShowsAgainForNewerRelease() {
        val manager = com.example.data.repository.AppUpdateManager(
            context = context
        )
        val release1 = com.example.data.repository.AppUpdateInfo(
            updateId = "upd_100",
            versionLabel = "v1.1",
            fileName = "medicare_v1.1.apk",
            downloadUrl = "https://example.com/v1.1.apk",
            fileSizeBytes = 25_000_000L
        )
        assertTrue(manager.shouldShowUpdateButton(release1))
        manager.markUpdateDownloadStarted(release1.updateId)
        assertFalse(manager.shouldShowUpdateButton(release1))

        val release2 = release1.copy(updateId = "upd_200", versionLabel = "v1.2")
        assertTrue(manager.shouldShowUpdateButton(release2))

        // Verify ReadyToInstall state when 100% downloaded file exists
        val apkFile = java.io.File(context.filesDir, "app_updates/test_update.apk").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        try {
            assertTrue(
                manager.getInitialBuyerState(release2) is com.example.data.repository.AppUpdateDownloadState.Available
            )
            manager.markUpdateDownloadCompleted(release2.updateId, apkFile.absolutePath, System.currentTimeMillis())
            assertTrue(
                manager.getInitialBuyerState(release2) is com.example.data.repository.AppUpdateDownloadState.ReadyToInstall
            )
            val release3 = release2.copy(updateId = "upd_300", versionLabel = "v1.3")
            assertTrue(
                manager.getInitialBuyerState(release3) is com.example.data.repository.AppUpdateDownloadState.Available
            )
        } finally {
            apkFile.delete()
        }
    }

    @Test
    fun confirmedOrderStaysInApprovalQueueAndIssuedCodeSavedPermanentlyInNotes() = runTest {
        assertTrue(SubscriptionEngine.isAwaitingAdminApprovalAction("PENDING_PAYMENT"))
        assertTrue(SubscriptionEngine.isAwaitingAdminApprovalAction("CONFIRMED_FOR_PAYMENT"))
        assertTrue(SubscriptionEngine.isAwaitingAdminApprovalAction("AWAITING_VERIFICATION"))
        assertFalse(SubscriptionEngine.isIncomingOrderStatus("CONFIRMED_FOR_PAYMENT"))
        assertFalse(SubscriptionEngine.isAwaitingAdminApprovalAction("APPROVED"))
        assertFalse(SubscriptionEngine.isAwaitingAdminApprovalAction("DENIED"))
        assertFalse(SubscriptionEngine.isAwaitingAdminApprovalAction("REDEEMED"))

        val now = System.currentTimeMillis()
        val order = com.example.data.local.SubscriptionOrderEntity(
            orderRef = "MCP-PERM-777",
            planId = 1L,
            planCode = "QUARTERLY",
            planName = "3 Months Plan",
            durationDays = 90,
            isLifetime = false,
            originalAmountPaise = 49900L,
            appliedDiscountPaise = 0L,
            exactAmountPaise = 49900L,
            currency = "INR",
            upiIdSnapshot = "test@upi",
            payeeNameSnapshot = "Trendy Mobiles",
            upiUriSnapshot = "upi://pay",
            customerDeviceId = "dev-buyer-7",
            customerName = "Lata",
            customerPhone = "8087490750",
            customerEmail = "snehalataalase@gmail.com",
            customerAddress = "madhavnagar",
            status = "CONFIRMED_FOR_PAYMENT",
            createdAt = now,
            updatedAt = now
        )
        val orderId = db.subscriptionDao().insertOrder(order)
        val issued = repo.approveOrderAndGenerateCode(orderId).getOrThrow()

        val savedOrder = db.subscriptionDao().getOrderByRef("MCP-PERM-777")!!
        assertEquals("APPROVED", savedOrder.status)
        assertEquals("Lata", savedOrder.customerName)
        assertEquals("8087490750", savedOrder.customerPhone)
        assertEquals("snehalataalase@gmail.com", savedOrder.customerEmail)
        assertEquals("madhavnagar", savedOrder.customerAddress)
        assertTrue(savedOrder.notes.contains("Issued Code: ${issued.codeEntity.maskedCode}"))
    }
}
