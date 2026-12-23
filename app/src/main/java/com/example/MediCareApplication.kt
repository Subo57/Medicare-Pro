package com.example

import android.app.Application
import com.example.data.local.AppDatabase
import com.example.data.local.BillingAuthManager
import com.example.data.repository.BillingRepository
import com.example.data.repository.PharmacyRepository
import com.example.data.repository.PurchaseRepository
import com.example.data.repository.CloudSyncRepository
import com.example.data.repository.MultiBranchRepository
import com.example.data.repository.Stage4Repository
import com.example.data.repository.Stage5Repository
import com.example.data.repository.SubscriptionRepository
import com.example.utils.AdminOrderWatcherWorker
import com.example.utils.CloudSyncWorker
import com.example.utils.EncryptedBackupManager
import com.example.utils.InventoryAlertWorker
import com.example.utils.ScheduledReportWorker
import com.example.utils.SecureAttachmentStore
import com.example.utils.SubscriptionReminderWorker
import com.example.license.data.LicenseCryptoStore
import com.example.license.data.LicenseDeviceIdProvider
import com.example.license.data.LicenseRepository
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MediCareApplication : Application() {
    private val appScope = CoroutineScope(
        SupervisorJob() +
            Dispatchers.IO +
            CoroutineExceptionHandler { _, _ -> /* Guard non-critical background init from aborting startup */ }
    )

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val repository: PharmacyRepository by lazy { PharmacyRepository(database) }
    val billingRepository: BillingRepository by lazy { BillingRepository(database) }
    val purchaseRepository: PurchaseRepository by lazy { PurchaseRepository(database) }
    val secureAttachmentStore: SecureAttachmentStore by lazy { SecureAttachmentStore(this) }
    val encryptedBackupManager: EncryptedBackupManager by lazy { EncryptedBackupManager(this) }
    val localDriveAutoBackupManager: com.example.utils.LocalDriveAutoBackupManager by lazy {
        com.example.utils.LocalDriveAutoBackupManager(this) { database }
    }
    val googleDriveDatabaseManager: com.example.utils.GoogleDriveDatabaseManager by lazy {
        com.example.utils.GoogleDriveDatabaseManager(this) { database }
    }
    val stage4Repository: Stage4Repository by lazy { Stage4Repository(database, secureAttachmentStore) }
    val stage5Repository: Stage5Repository by lazy { Stage5Repository(database) }
    val authManager: BillingAuthManager by lazy { BillingAuthManager(this) }

    val licenseStore: LicenseCryptoStore by lazy { LicenseCryptoStore(this) }
    val licenseRepository: LicenseRepository by lazy {
        LicenseRepository(
            store = licenseStore,
            deviceHashProvider = { LicenseDeviceIdProvider.computeDeviceHash(this) }
        )
    }
    val multiBranchRepository: MultiBranchRepository by lazy { MultiBranchRepository(database) }
    val cloudSyncRepository: CloudSyncRepository by lazy {
        CloudSyncRepository(this, database)
    }
    val subscriptionRepository: SubscriptionRepository by lazy {
        SubscriptionRepository(this, database)
    }

    override fun onCreate() {
        super.onCreate()
        // Move channel & periodic WorkManager setup off the critical cold-start frame.
        appScope.launch {
            try { InventoryAlertWorker.ensureChannels(this@MediCareApplication) } catch (_: Throwable) {}
            val isAdmin = try {
                com.example.utils.AdminOrderNotificationHelper.isCurrentlyAdminSession(this@MediCareApplication)
            } catch (_: Throwable) {
                false
            }
            if (isAdmin) {
                try { InventoryAlertWorker.cancel(this@MediCareApplication) } catch (_: Throwable) {}
                try { ScheduledReportWorker.cancel(this@MediCareApplication) } catch (_: Throwable) {}
                try { SubscriptionReminderWorker.cancel(this@MediCareApplication) } catch (_: Throwable) {}
                try { com.example.utils.BuyerOrderWatcherWorker.cancelWatcher(this@MediCareApplication) } catch (_: Throwable) {}
                try { com.example.utils.NotificationCenterPreferences.cancelAllUserNotifications(this@MediCareApplication) } catch (_: Throwable) {}
                try { AdminOrderWatcherWorker.schedulePeriodic(this@MediCareApplication) } catch (_: Throwable) {}
            } else {
                try { AdminOrderWatcherWorker.cancel(this@MediCareApplication) } catch (_: Throwable) {}
                try { CloudSyncWorker.schedulePeriodic(this@MediCareApplication) } catch (_: Throwable) {}
                try {
                    localDriveAutoBackupManager.startContinuousBackgroundWatching {
                        try {
                            com.example.utils.AdminOrderNotificationHelper.isCurrentlyAdminSession()
                        } catch (_: Throwable) {
                            false
                        }
                    }
                } catch (_: Throwable) {}
            }
        }
    }
}
