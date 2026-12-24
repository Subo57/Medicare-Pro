package com.example

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withStateAtLeast
import com.example.ui.navigation.MediCareApp
import com.example.ui.theme.MediCareProTheme
import com.example.utils.InventoryAlertWorker
import com.example.utils.ScheduledReportWorker
import com.example.viewmodel.BillingViewModel
import com.example.viewmodel.PharmacyViewModel
import com.example.viewmodel.PurchaseViewModel
import com.example.viewmodel.Stage4ViewModel
import com.example.viewmodel.Stage5ViewModel
import com.example.viewmodel.Stage7ViewModel
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            enableEdgeToEdge()
        } catch (_: Throwable) {
        }
        val app = application as MediCareApplication
        setContent {
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_STOP) {
                        app.localDriveAutoBackupManager.flushPendingBackupAsync(shouldSkip = { false })
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
            }

            val notifPermLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { /* Handled gracefully in WorkManager checks */ }

            LaunchedEffect(lifecycleOwner) {
                runCatching { InventoryAlertWorker.schedulePeriodic(this@MainActivity) }
                runCatching { ScheduledReportWorker.schedulePeriodic(this@MainActivity) }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val permPrefs = runCatching {
                        getSharedPreferences("medicare_perm_prompts", MODE_PRIVATE)
                    }.getOrNull()
                    val alreadyPrompted = runCatching {
                        permPrefs?.getBoolean("prompted_notif_perm", false) ?: true
                    }.getOrDefault(true)
                    if (permPrefs != null && !alreadyPrompted) {
                        lifecycleOwner.lifecycle.withStateAtLeast(Lifecycle.State.RESUMED) {}
                        delay(600L)
                        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            val granted = runCatching {
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED
                            }.getOrDefault(true)
                            if (!granted) {
                                runCatching { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
                            }
                            runCatching { permPrefs.edit().putBoolean("prompted_notif_perm", true).apply() }
                        }
                    }
                }
            }

            val vm: PharmacyViewModel = viewModel(
                factory = PharmacyViewModel.Factory(app.repository)
            )
            val billingVm: BillingViewModel = viewModel(
                factory = BillingViewModel.Factory(
                    app.repository,
                    app.billingRepository,
                    app.authManager
                )
            )
            val purchaseVm: PurchaseViewModel = viewModel(
                factory = PurchaseViewModel.Factory(
                    app.purchaseRepository,
                    app.repository,
                    app.authManager
                )
            )
            val stage4Vm: Stage4ViewModel = viewModel(
                factory = Stage4ViewModel.Factory(
                    app.stage4Repository,
                    app.database,
                    app.authManager,
                    app.secureAttachmentStore,
                    app.encryptedBackupManager
                )
            )
            val stage5Vm: Stage5ViewModel = viewModel()
            val stage7Vm: Stage7ViewModel = viewModel(
                factory = Stage7ViewModel.Factory(
                    app,
                    app.multiBranchRepository,
                    app.cloudSyncRepository,
                    app.stage5Repository
                )
            )

            val uiState by vm.uiState.collectAsStateWithLifecycle()

            MediCareProTheme(themeMode = uiState.settings.themeMode) {
                MediCareApp(
                    viewModel = vm,
                    billingViewModel = billingVm,
                    purchaseViewModel = purchaseVm,
                    stage4ViewModel = stage4Vm,
                    stage5ViewModel = stage5Vm,
                    stage7ViewModel = stage7Vm
                )
            }
        }
    }
}
