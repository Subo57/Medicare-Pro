package com.example.ui.navigation

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import java.io.File
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Inventory2
import androidx.compose.material.icons.outlined.PointOfSale
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PointOfSale
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.local.MedicineBatchEntity
import com.example.data.local.MedicineEntity
import com.example.data.local.MedicineWithBatches
import com.example.data.local.PurchaseInvoiceFull
import com.example.data.local.PurchasePaymentEntity
import com.example.data.local.PurchaseReturnFull
import com.example.data.local.SalesInvoiceFull
import com.example.data.local.SupplierEntity
import com.example.data.local.SupplierLedgerEntity
import com.example.data.repository.ReturnLineRequest
import com.example.domain.BusinessPerformanceEngine
import com.example.domain.CartLineInput
import com.example.domain.GstEngine
import com.example.domain.InvoiceTemplate
import com.example.domain.SubscriptionEngine
import com.example.utils.InstalledUpiAppsHelper
import com.example.ui.theme.JetBrainsMono
import com.example.ui.screens.AddPrescriptionScreen
import com.example.ui.screens.AuditLogScreen
import com.example.ui.screens.BiDashboardScreen
import com.example.ui.screens.BusinessAlertsAndInsightsScreen
import com.example.ui.screens.CashFlowScreen
import com.example.ui.screens.CustomerAnalyticsScreen
import com.example.ui.screens.EmployeeAnalyticsScreen
import com.example.ui.screens.ExpenseAnalyticsScreen
import com.example.ui.screens.GstReportingScreen
import com.example.ui.screens.InventoryAnalyticsScreen
import com.example.ui.screens.MedicineProfitScreen
import com.example.ui.screens.ProfitAndLossScreen
import com.example.ui.screens.PurchaseAnalyticsScreen
import com.example.ui.screens.SalesAnalyticsScreen
import com.example.ui.screens.ScheduledReportsAndHistoryScreen
import com.example.ui.screens.SupplierAnalyticsScreen
import com.example.ui.components.ExportFolderController
import com.example.ui.components.LocalExportFolderController
import com.example.utils.Stage5ExportManager
import com.example.viewmodel.InventoryFilterMode
import com.example.viewmodel.Stage5ViewModel
import com.example.ui.screens.BarcodeScannerScreen
import com.example.ui.screens.BatchManagementScreen
import com.example.ui.screens.BillingScreen
import com.example.ui.screens.CustomerDashboardScreen
import com.example.ui.screens.CustomerProfileScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.EmployeeManagementScreen
import com.example.ui.screens.ExpenseManagementScreen
import com.example.ui.screens.ExpiryIntelligenceScreen
import com.example.ui.screens.ExpiryScreen
import com.example.ui.screens.InventoryScreen
import com.example.ui.screens.InventoryValuationScreen
import com.example.ui.screens.InvoiceDetailScreen
import com.example.ui.screens.MedicineDetailScreen
import com.example.ui.screens.NewPurchaseScreen
import com.example.ui.screens.InboxTarget
import com.example.ui.screens.NotificationCenterScreen
import com.example.ui.screens.resolveInboxTarget
import com.example.ui.screens.OverdueCustomersScreen
import com.example.ui.screens.PrescriptionDashboardScreen
import com.example.ui.screens.PrescriptionViewerScreen
import com.example.ui.screens.PurchaseDashboardScreen
import com.example.ui.screens.PurchaseDetailScreen
import com.example.ui.screens.PurchaseHistoryScreen
import com.example.ui.screens.PurchaseOrdersScreen
import com.example.ui.screens.PurchaseReturnsScreen
import com.example.ui.screens.RefillRemindersScreen
import com.example.ui.screens.ReorderManagementScreen
import com.example.ui.screens.SalesHistoryScreen
import com.example.ui.screens.SalesReturnScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.StockAdjustmentsScreen
import com.example.ui.screens.StockReportsScreen
import com.example.ui.screens.SupplierListScreen
import com.example.ui.screens.SupplierPaymentsScreen
import com.example.ui.screens.SupplierProfileScreen
import com.example.ui.sheets.BatchFormSheet
import com.example.ui.sheets.BatchSelectionSheet
import com.example.ui.sheets.CartItemEditSheet
import com.example.ui.sheets.CheckoutSuccessDialog
import com.example.ui.sheets.CustomerPickerSheet
import com.example.ui.sheets.MedicineFormSheet
import com.example.ui.sheets.PaymentCheckoutSheet
import com.example.ui.sheets.PinAuthDialog
import com.example.ui.sheets.StockAdjustSheet
import com.example.ui.theme.MediCareProTheme
import com.example.utils.InvoicePdfGenerator
import com.example.utils.NotificationCenterPreferences
import com.example.utils.Stage3ReportGenerator
import com.example.utils.ThermalPrinterManager
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.core.graphics.drawable.toBitmap
import com.example.viewmodel.BillingEvent
import com.example.viewmodel.BillingViewModel
import com.example.viewmodel.PharmacyViewModel
import com.example.viewmodel.PurchaseViewModel
import com.example.viewmodel.Stage3Event
import com.example.viewmodel.Stage4Event
import com.example.ui.screens.BranchComparisonScreen
import com.example.ui.screens.BranchInventoryScreen
import com.example.ui.screens.BranchListScreen
import com.example.ui.screens.CloudSyncDashboardScreen
import com.example.ui.screens.OrganizationDashboardScreen
import com.example.ui.screens.OrganizationSettingsAndControlsScreen
import com.example.ui.screens.OrganizationUsersScreen
import com.example.ui.screens.Stage7CloudAuthScreen
import com.example.ui.screens.StockTransferDetailScreen
import com.example.ui.screens.StockTransferListScreen
import com.example.ui.screens.SyncConflictsScreen
import com.example.ui.screens.findActivity
import com.example.viewmodel.Stage4ViewModel
import com.example.viewmodel.Stage7ViewModel
import com.example.viewmodel.SubscriptionViewModel
import androidx.compose.runtime.key
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import java.math.BigDecimal

private object Routes {
    const val DASHBOARD = "dashboard"
    const val BILLING = "billing"
    const val SALES = "sales"
    const val INVENTORY = "inventory"
    const val SETTINGS = "settings"
    const val EXPIRY = "expiry"
    const val AUDIT = "audit"
    const val SCANNER = "barcode_scanner"
    const val MEDICINE_DETAIL = "medicine_detail/{medicineId}"
    const val INVOICE_DETAIL = "invoice_detail/{invoiceId}"
    const val SALES_RETURN = "sales_return/{invoiceId}"

    // Stage 3 routes
    const val PURCHASES = "purchases"
    const val PURCHASE_NEW = "purchase_new?poId={poId}"
    const val PURCHASE_HISTORY = "purchase_history"
    const val PURCHASE_DETAIL = "purchase_detail/{purchaseId}"
    const val PURCHASE_RETURNS = "purchase_returns?purchaseId={purchaseId}"
    const val SUPPLIERS = "suppliers"
    const val SUPPLIER_PROFILE = "supplier_profile/{supplierId}"
    const val SUPPLIER_PAYMENTS = "supplier_payments?supplierId={supplierId}"
    const val PURCHASE_ORDERS = "purchase_orders"
    const val BATCHES = "batches"
    const val EXPIRY_HUB = "expiry_hub"
    const val REORDER = "reorder"
    const val STOCK_ADJUSTMENTS = "stock_adjustments"
    const val STOCK_REPORTS = "stock_reports"
    const val VALUATION = "valuation"

    // Stage 4 routes
    const val CUSTOMERS = "customers"
    const val CUSTOMER_PROFILE = "customer_profile/{customerId}"
    const val CUSTOMERS_OVERDUE = "customers_overdue"
    const val PRESCRIPTIONS = "prescriptions"
    const val PRESCRIPTION_ADD = "prescription_add"
    const val PRESCRIPTION_VIEW = "prescription_view/{rxId}"
    const val REFILL_REMINDERS = "refill_reminders"
    const val EXPENSES = "expenses"
    const val EMPLOYEES = "employees"

    // Stage 5 BI & Analytics routes
    const val BI_DASHBOARD = "bi_dashboard"
    const val SALES_ANALYTICS = "sales_analytics"
    const val PNL_REPORT = "pnl_report"
    const val MEDICINE_PROFIT = "medicine_profit"
    const val PURCHASE_ANALYTICS = "purchase_analytics"
    const val INVENTORY_ANALYTICS = "inventory_analytics"
    const val CUSTOMER_ANALYTICS = "customer_analytics"
    const val SUPPLIER_ANALYTICS = "supplier_analytics"
    const val EXPENSE_ANALYTICS = "expense_analytics"
    const val EMPLOYEE_ANALYTICS = "employee_analytics"
    const val GST_REPORTS = "gst_reports"
    const val CASH_FLOW = "cash_flow"
    const val ALERTS_INSIGHTS = "alerts_insights"
    const val REPORT_SCHEDULER = "report_scheduler"

    // Stage 7 Multi-Branch & Cloud Sync routes
    const val ORG_DASHBOARD = "org_dashboard"
    const val BRANCHES = "branches"
    const val BRANCH_COMPARISON = "branch_comparison"
    const val BRANCH_INVENTORY = "branch_inventory"
    const val TRANSFERS = "transfers"
    const val TRANSFER_DETAIL = "transfer_detail/{transferId}"
    const val CLOUD_SYNC = "cloud_sync"
    const val CLOUD_AUTH = "cloud_auth"
    const val SYNC_CONFLICTS = "sync_conflicts"
    const val ORG_USERS = "org_users"
    const val ORG_SETTINGS = "org_settings"
    const val NOTIFICATION_CENTER = "notification_center"

    fun medicineDetail(id: Long) = "medicine_detail/$id"
    fun invoiceDetail(id: Long) = "invoice_detail/$id"
    fun salesReturn(id: Long) = "sales_return/$id"
    fun purchaseNew(poId: Long = -1L) = "purchase_new?poId=$poId"
    fun purchaseDetail(id: Long) = "purchase_detail/$id"
    fun purchaseReturns(purchaseId: Long = -1L) = "purchase_returns?purchaseId=$purchaseId"
    fun supplierProfile(id: Long) = "supplier_profile/$id"
    fun supplierPayments(supplierId: Long = -1L) = "supplier_payments?supplierId=$supplierId"
    fun customerProfile(id: Long) = "customer_profile/$id"
    fun prescriptionView(id: Long) = "prescription_view/$id"
    fun transferDetail(id: Long) = "transfer_detail/$id"
}

private data class NavTab(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
)

private data class PendingPinAction(
    val title: String,
    val subtitle: String,
    val onAuthorized: () -> Unit
)

@Composable
fun MediCareApp(
    viewModel: PharmacyViewModel,
    billingViewModel: BillingViewModel,
    purchaseViewModel: PurchaseViewModel,
    stage4ViewModel: Stage4ViewModel,
    stage5ViewModel: Stage5ViewModel,
    stage7ViewModel: Stage7ViewModel,
    subscriptionSummaryText: String = "",
    autoRenewEnabled: Boolean = true,
    onToggleAutoRenew: (Boolean) -> Unit = {},
    showCustomerLogout: Boolean = false,
    onLogoutCustomer: () -> Unit = {},
    subscriptionViewModel: SubscriptionViewModel? = null,
    isReadOnly: Boolean = false
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val billingState by billingViewModel.uiState.collectAsStateWithLifecycle()
    val stage3State by purchaseViewModel.uiState.collectAsStateWithLifecycle()
    val stage4State by stage4ViewModel.uiState.collectAsStateWithLifecycle()
    val stage5State by stage5ViewModel.uiState.collectAsStateWithLifecycle()
    val buyerUpdateState = if (subscriptionViewModel != null) {
        subscriptionViewModel.buyerUpdateState.collectAsStateWithLifecycle().value
    } else {
        null
    }
    val subAppState = if (subscriptionViewModel != null) {
        subscriptionViewModel.appState.collectAsStateWithLifecycle().value
    } else {
        null
    }
    val isPlanActivated = subAppState?.isUnlocked == true
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: Routes.DASHBOARD
    var showQuitDialog by remember { mutableStateOf(false) }

    val guardWrite: (() -> Unit) -> Unit = { action ->
        if (isReadOnly) {
            scope.launch {
                snackbarHostState.showSnackbar(
                    "Buyer Read-Only Mode: Record modification is restricted."
                )
            }
        } else {
            action()
        }
    }

    BackHandler(enabled = currentRoute == Routes.DASHBOARD) {
        showQuitDialog = true
    }


    LaunchedEffect(Unit) {
        NotificationCenterPreferences.ensureAllChannels(context)
        subscriptionViewModel?.refreshBuyerUpdateState()
    }

    LaunchedEffect(currentRoute) {
        subscriptionViewModel?.logActivity(
            eventType = "SCREEN_VISIT",
            screenName = currentRoute,
            summary = "Visited $currentRoute screen"
        )
    }

    val unreadNotificationCount = remember(stage3State.notifications, currentRoute) {
        val clearedIds = NotificationCenterPreferences.getClearedNotificationIds(context)
        val readIds = NotificationCenterPreferences.getReadNotificationIds(context)
        stage3State.notifications.count { it.id !in clearedIds && it.id !in readIds }
    }

    // Stage 1 modal sheets
    var showMedicineSheet by remember { mutableStateOf(false) }
    var editingMedicine by remember { mutableStateOf<MedicineEntity?>(null) }
    var batchSheetTarget by remember { mutableStateOf<Pair<MedicineEntity, MedicineBatchEntity?>?>(null) }
    var adjustSheetTarget by remember { mutableStateOf<Triple<String, MedicineBatchEntity, String>?>(null) }

    // Stage 2 modal sheets & dialogs
    var batchPickerTarget by remember { mutableStateOf<MedicineWithBatches?>(null) }
    var showCustomerPicker by remember { mutableStateOf(false) }
    var showPaymentSheet by remember { mutableStateOf(false) }
    var editingCartItem by remember { mutableStateOf<CartLineInput?>(null) }
    var completedInvoiceDialog by remember { mutableStateOf<SalesInvoiceFull?>(null) }
    var pendingPinAction by remember { mutableStateOf<PendingPinAction?>(null) }
    var purchaseScanMode by remember { mutableStateOf(false) }
    var preselectedPurchaseMedId by remember { mutableStateOf<Long?>(null) }

    val exportFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            stage5ViewModel.setExportFolder(treeUri)
        }
    }

    val exportFolderController = remember(
        stage5State.exportFolderPath,
        stage5State.hasCustomExportFolder,
        exportFolderPickerLauncher,
        stage5ViewModel
    ) {
        ExportFolderController(
            folderPath = stage5State.exportFolderPath,
            isCustom = stage5State.hasCustomExportFolder,
            onChooseFolder = { exportFolderPickerLauncher.launch(null) },
            onResetFolder = { stage5ViewModel.resetExportFolder() }
        )
    }

    suspend fun showAppSnackbar(raw: String?) {
        val msg = raw?.trim().orEmpty()
        if (msg.isBlank()) return
        val lower = msg.lowercase()
        val isSpuriousCancel =
            lower.contains("request cancelled") ||
            lower.contains("request canceled") ||
            lower.contains("cancelled from medicare") ||
            lower.contains("canceled from medicare") ||
            lower.contains("cancelled by medicare") ||
            lower.contains("canceled by medicare") ||
            lower.contains("standalonecoroutine was cancelled") ||
            lower.contains("coroutinescope was cancelled") ||
            lower.contains("job was cancelled")
        if (!isSpuriousCancel) {
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(Unit) {
        viewModel.snackbarMessage.collectLatest { message ->
            showAppSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        stage7ViewModel.messages.collectLatest { message ->
            showAppSnackbar(message)
        }
    }

    LaunchedEffect(Unit) {
        billingViewModel.events.collectLatest { event ->
            when (event) {
                is BillingEvent.Toast -> showAppSnackbar(event.message)
                is BillingEvent.CheckoutSuccess -> {
                    showPaymentSheet = false
                    completedInvoiceDialog = event.invoiceFull
                    subscriptionViewModel?.logActivity(
                        eventType = "BILLING_SALE",
                        screenName = Routes.BILLING,
                        summary = "Created GST invoice ${event.invoiceFull.invoice.invoiceNumber} (${GstEngine.formatPaise(event.invoiceFull.invoice.grandTotalPaise)})"
                    )
                }
                is BillingEvent.ReturnSuccess -> {
                    subscriptionViewModel?.logActivity(
                        eventType = "SALES_RETURN",
                        screenName = "sales_return",
                        summary = "Issued credit note ${event.creditNoteNumber} (${GstEngine.formatPaise(event.refundPaise)})"
                    )
                    showAppSnackbar(
                        "Credit Note ${event.creditNoteNumber} issued (${GstEngine.formatPaise(event.refundPaise)})"
                    )
                    navController.popBackStack()
                }
                is BillingEvent.RequireBatchSelection -> {
                    batchPickerTarget = event.medicineWithBatches
                    if (navController.currentBackStackEntry?.destination?.route == Routes.SCANNER) {
                        navController.popBackStack()
                    }
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        purchaseViewModel.events.collectLatest { event ->
            when (event) {
                is Stage3Event.Toast -> showAppSnackbar(event.message)
                is Stage3Event.PurchaseSaved -> {
                    navController.popBackStack()
                    navController.navigate(Routes.purchaseDetail(event.purchase.invoice.id))
                }
                is Stage3Event.PaymentSaved -> {
                    showAppSnackbar(
                        "Payment ${event.payment.paymentNumber} (${GstEngine.formatPaise(event.payment.amountPaise)}) saved"
                    )
                }
                is Stage3Event.ReturnSaved -> {
                    showAppSnackbar(
                        "Debit Note ${event.returnFull.purchaseReturn.debitNoteNumber} created"
                    )
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        stage4ViewModel.events.collectLatest { event ->
            when (event) {
                is Stage4Event.Toast -> showAppSnackbar(event.message)
                is Stage4Event.CustomerPaymentSaved -> Unit
                is Stage4Event.BackupReady -> showAppSnackbar("Encrypted backup saved: ${event.file.name}")
                is Stage4Event.BackupVerified -> Unit
            }
        }
    }

    LaunchedEffect(stage5State.statusMessage, stage5State.errorMessage) {
        val msg = stage5State.errorMessage ?: stage5State.statusMessage
        if (msg != null) {
            showAppSnackbar(msg)
            stage5ViewModel.clearMessages()
        }
    }

    val shareInventoryCsv: () -> Unit = {
        val csv = viewModel.buildInventoryCsv()
        runCatching {
            val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
            val csvFile = File(exportDir, "medicare_inventory_batches_${System.currentTimeMillis()}.csv")
            csvFile.writeText(csv, Charsets.UTF_8)
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                csvFile
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "${uiState.settings.pharmacyName} - Inventory & Batch Export")
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(intent, "Export Inventory & Batch CSV"))
        }.onFailure {
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_SUBJECT, "${uiState.settings.pharmacyName} - Inventory & Batch Export")
                putExtra(Intent.EXTRA_TEXT, csv)
            }
            context.startActivity(Intent.createChooser(intent, "Export Inventory & Batch CSV"))
        }
    }

    val handlePdfPreview: (SalesInvoiceFull) -> Unit = { full ->
        runCatching {
            val tpl = InvoiceTemplate.entries.firstOrNull { it.name == full.invoice.invoiceTemplate } ?: InvoiceTemplate.TAX_INVOICE_A4
            val file = InvoicePdfGenerator.generateInvoicePdf(context, full, uiState.settings, tpl)
            InvoicePdfGenerator.openPdfPreview(context, file)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PDF error: ${it.message}") }
        }
    }

    val handlePdfShare: (SalesInvoiceFull, Boolean) -> Unit = { full, whatsApp ->
        runCatching {
            val tpl = InvoiceTemplate.entries.firstOrNull { it.name == full.invoice.invoiceTemplate } ?: InvoiceTemplate.TAX_INVOICE_A4
            val file = InvoicePdfGenerator.generateInvoicePdf(context, full, uiState.settings, tpl)
            InvoicePdfGenerator.sharePdf(context, file, targetWhatsApp = whatsApp)
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Share error: ${it.message}") }
        }
    }

    val handlePdfPrint: (SalesInvoiceFull) -> Unit = { full ->
        runCatching {
            val tpl = InvoiceTemplate.entries.firstOrNull { it.name == full.invoice.invoiceTemplate } ?: InvoiceTemplate.TAX_INVOICE_A4
            val file = InvoicePdfGenerator.generateInvoicePdf(context, full, uiState.settings, tpl)
            InvoicePdfGenerator.printPdf(context, file, "Invoice_${full.invoice.invoiceNumber}")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Print error: ${it.message}") }
        }
    }

    val handleThermalPrint: (SalesInvoiceFull) -> Unit = { full ->
        scope.launch {
            val bytes = ThermalPrinterManager.buildInvoiceEscPosBytes(
                full = full,
                settings = uiState.settings,
                paperWidthMm = billingViewModel.savedPrinterWidth()
            )
            ThermalPrinterManager.sendBytesToPrinter(context, billingViewModel.savedPrinterAddress(), bytes)
                .onSuccess { snackbarHostState.showSnackbar("Sent to thermal printer!") }
                .onFailure { snackbarHostState.showSnackbar(it.message ?: "Printer unavailable") }
        }
    }

    // Stage 3 PDF / Print helpers
    val handlePurchasePdfShare: (PurchaseInvoiceFull) -> Unit = { full ->
        runCatching {
            val file = Stage3ReportGenerator.generatePurchaseReceiptPdf(context, full, uiState.settings)
            Stage3ReportGenerator.shareFile(context, file, "application/pdf", "Share Purchase Receipt")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PDF error: ${it.message}") }
        }
    }

    val handlePurchasePdfPrint: (PurchaseInvoiceFull) -> Unit = { full ->
        runCatching {
            val file = Stage3ReportGenerator.generatePurchaseReceiptPdf(context, full, uiState.settings)
            InvoicePdfGenerator.printPdf(context, file, "Purchase_${full.invoice.purchaseEntryNumber}")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("Print error: ${it.message}") }
        }
    }

    val handlePaymentPdfShare: (PurchasePaymentEntity, SupplierEntity?) -> Unit = { payment, supplier ->
        runCatching {
            val file = Stage3ReportGenerator.generatePaymentReceiptPdf(context, payment, supplier, uiState.settings)
            Stage3ReportGenerator.shareFile(context, file, "application/pdf", "Share Payment Voucher")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PDF error: ${it.message}") }
        }
    }

    val handleDebitNotePdfShare: (PurchaseReturnFull) -> Unit = { retFull ->
        runCatching {
            val file = Stage3ReportGenerator.generateDebitNotePdf(context, retFull, uiState.settings)
            Stage3ReportGenerator.shareFile(context, file, "application/pdf", "Share Debit Note")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PDF error: ${it.message}") }
        }
    }

    val handleSupplierStatementPdfShare: (SupplierEntity, List<SupplierLedgerEntity>) -> Unit = { sup, ledger ->
        runCatching {
            val file = Stage3ReportGenerator.generateSupplierStatementPdf(context, sup, ledger, uiState.settings)
            Stage3ReportGenerator.shareFile(context, file, "application/pdf", "Share Supplier Statement")
        }.onFailure {
            scope.launch { snackbarHostState.showSnackbar("PDF error: ${it.message}") }
        }
    }

    MediCareProTheme(themeMode = uiState.settings.themeMode) {
        val s = uiState.strings
        val tabs = listOf(
            NavTab(Routes.DASHBOARD, s.navDashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
            NavTab(Routes.BILLING, "Billing", Icons.Rounded.PointOfSale, Icons.Outlined.PointOfSale),
            NavTab(Routes.SALES, "Sales", Icons.AutoMirrored.Rounded.ReceiptLong, Icons.AutoMirrored.Outlined.ReceiptLong),
            NavTab(Routes.INVENTORY, s.navInventory, Icons.Rounded.Inventory2, Icons.Outlined.Inventory2),
            NavTab(Routes.SETTINGS, s.navSettings, Icons.Rounded.Settings, Icons.Outlined.Settings)
        )
        val showChrome = currentRoute in tabs.map { it.route }

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useRail = maxWidth >= 600.dp

            Scaffold(
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(snackbarHostState) },
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    if (showChrome && !useRail) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            HorizontalDivider(
                                thickness = 1.dp,
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            NavigationBar(
                                containerColor = MaterialTheme.colorScheme.surface,
                                tonalElevation = 0.dp
                            ) {
                                val navItemColors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                tabs.forEach { tab ->
                                    val selected = currentRoute == tab.route
                                    NavigationBarItem(
                                        selected = selected,
                                        colors = navItemColors,
                                        onClick = {
                                            if (currentRoute != tab.route) {
                                                navController.navigate(tab.route) {
                                                    popUpTo(Routes.DASHBOARD) { saveState = true }
                                                    launchSingleTop = true
                                                    restoreState = true
                                                }
                                            }
                                        },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = tab.label
                                            )
                                        },
                                        label = { Text(tab.label, maxLines = 1) }
                                    )
                                }
                            }
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (showChrome && useRail) {
                        NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                            val railColors = NavigationRailItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            tabs.forEach { tab ->
                                val selected = currentRoute == tab.route
                                NavigationRailItem(
                                    selected = selected,
                                    colors = railColors,
                                    onClick = {
                                        if (currentRoute != tab.route) {
                                            navController.navigate(tab.route) {
                                                popUpTo(Routes.DASHBOARD) { saveState = true }
                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        }
                                    },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = tab.label
                                        )
                                    },
                                    label = { Text(tab.label, maxLines = 1) }
                                )
                            }
                        }
                    }

                    Column(modifier = Modifier.weight(1f).fillMaxSize()) {
                        if (isReadOnly) {
                            Surface(
                                color = MaterialTheme.colorScheme.tertiaryContainer,
                                contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("buyer_read_only_banner")
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Visibility,
                                        contentDescription = "Read-Only Mode",
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Buyer Read-Only Mode • License Verified Online",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                        CompositionLocalProvider(LocalExportFolderController provides exportFolderController) {
                            NavHost(
                                navController = navController,
                                startDestination = Routes.DASHBOARD,
                                enterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)) },
                                exitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) },
                                popEnterTransition = { androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(160)) },
                                popExitTransition = { androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(120)) }
                            ) {
                            composable(Routes.DASHBOARD) {
                                DashboardScreen(
                                    uiState = uiState,
                                    onAddMedicineClick = {
                                        navController.navigate(Routes.BILLING) {
                                            popUpTo(Routes.DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenInventory = { mode ->
                                        viewModel.onFilterModeSelect(mode)
                                        navController.navigate(Routes.INVENTORY) {
                                            popUpTo(Routes.DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onOpenMedicineDetail = { id -> navController.navigate(Routes.medicineDetail(id)) },
                                    onOpenExpiry = { navController.navigate(Routes.EXPIRY) },
                                    onOpenAudit = { navController.navigate(Routes.AUDIT) },
                                    onOpenSettings = {
                                        navController.navigate(Routes.SETTINGS) {
                                            popUpTo(Routes.DASHBOARD) { saveState = true }
                                            launchSingleTop = true
                                        }
                                    },
                                    onExportCsv = shareInventoryCsv,
                                    onChartPeriodChange = viewModel::onChartPeriodSelect,
                                    onCycleLanguage = viewModel::updateLanguage,
                                    onOpenPurchases = { navController.navigate(Routes.PURCHASES) },
                                    onOpenCustomers = { navController.navigate(Routes.CUSTOMERS) },
                                    onOpenPrescriptions = { navController.navigate(Routes.PRESCRIPTIONS) },
                                    onOpenExpenses = { navController.navigate(Routes.EXPENSES) },
                                    onOpenEmployees = { navController.navigate(Routes.EMPLOYEES) },
                                    onOpenBiDashboard = {
                                        stage5ViewModel.refreshAnalytics()
                                        navController.navigate(Routes.BI_DASHBOARD)
                                    },
                                    unreadNotificationCount = unreadNotificationCount,
                                    onOpenNotifications = { navController.navigate(Routes.NOTIFICATION_CENTER) },
                                    buyerUpdateState = if (isPlanActivated) buyerUpdateState else null,
                                    onDownloadAppUpdate = { info ->
                                        subscriptionViewModel?.downloadAvailableAppUpdate(info)
                                        scope.launch {
                                            snackbarHostState.showSnackbar("Downloading update.. progress shown on button and notifications.")
                                        }
                                    },
                                    onInstallAppUpdate = { readyState ->
                                        val launched = subscriptionViewModel?.installDownloadedUpdate(context, readyState) == true
                                        if (!launched) {
                                            scope.launch {
                                                snackbarHostState.showSnackbar("Allow 'Install unknown apps' for MediCare Pro, then tap Install Now again.")
                                            }
                                        }
                                    }
                                )
                            }

                            composable(Routes.BILLING) {
                                BillingScreen(
                                    uiState = billingState,
                                    onSearchChange = billingViewModel::onSearchQueryChange,
                                    onBarcodeEnterSubmit = { code -> billingViewModel.addOrLookupBarcode(code, isCameraScan = false) },
                                    onOpenScanner = { navController.navigate(Routes.SCANNER) },
                                    onSelectMedicine = { mwb -> batchPickerTarget = mwb },
                                    onOpenCustomerPicker = { showCustomerPicker = true },
                                    onNewSale = { billingViewModel.startNewSale() },
                                    onPricingModeChange = { mode -> billingViewModel.setPricingMode(mode) },
                                    onPlaceOfSupplyChange = { pos -> billingViewModel.setPlaceOfSupply(pos) },
                                    onInvoiceDiscountChange = { disc -> billingViewModel.setInvoiceDiscount(disc) },
                                    onQtyChange = { bid, qty -> billingViewModel.updateCartItemQty(bid, qty) },
                                    onEditCartItem = { item -> editingCartItem = item },
                                    onRemoveCartItem = { bid -> billingViewModel.removeCartItem(bid) },
                                    onProceedToPayment = { guardWrite { showPaymentSheet = true } },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.SALES) {
                                SalesHistoryScreen(
                                    uiState = billingState,
                                    onSearchChange = billingViewModel::onSalesSearchChange,
                                    onStatusFilterChange = billingViewModel::onSalesStatusFilterChange,
                                    onInvoiceClick = { id -> navController.navigate(Routes.invoiceDetail(id)) },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.INVENTORY) {
                                InventoryScreen(
                                    uiState = uiState,
                                    onSearchChange = viewModel::onSearchQueryChange,
                                    onCategorySelect = viewModel::onCategorySelect,
                                    onFilterModeSelect = viewModel::onFilterModeSelect,
                                    onClearFilters = viewModel::clearAllFilters,
                                    onAddMedicineClick = {
                                        guardWrite {
                                            editingMedicine = null
                                            showMedicineSheet = true
                                        }
                                    },

                                    onMedicineClick = { id -> navController.navigate(Routes.medicineDetail(id)) },
                                    onExportCsv = shareInventoryCsv,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.EXPIRY) {
                                ExpiryScreen(
                                    uiState = uiState,
                                    onBucketSelect = viewModel::onExpiryBucketSelect,
                                    onOpenMedicineDetail = { id -> navController.navigate(Routes.medicineDetail(id)) },
                                    onDisposeOrReturn = { item, mode ->
                                        adjustSheetTarget = Triple(item.medicineName, item.batch, mode)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.AUDIT) {
                                AuditLogScreen(
                                    uiState = uiState,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.SCANNER) {
                                BarcodeScannerScreen(
                                    onBack = {
                                        purchaseScanMode = false
                                        navController.popBackStack()
                                    },
                                    onBarcodeDetected = { code, isCam ->
                                        if (purchaseScanMode) {
                                            purchaseScanMode = false
                                            val matched = uiState.allMedicines.firstOrNull {
                                                it.medicine.barcode.equals(code.trim(), ignoreCase = true)
                                            }
                                            navController.popBackStack()
                                            if (matched != null) {
                                                preselectedPurchaseMedId = matched.medicine.id
                                            } else {
                                                scope.launch {
                                                    snackbarHostState.showSnackbar("No medicine found with barcode $code")
                                                }
                                            }
                                        } else {
                                            billingViewModel.addOrLookupBarcode(code, isCam)
                                        }
                                    }
                                )
                            }

                            composable(Routes.SETTINGS) {
                                val (expAlert, lowAlert, payAlert) = remember(stage3State.notifications) {
                                    purchaseViewModel.alertSettings()
                                }
                                var expiryEnabled by remember { mutableStateOf(expAlert) }
                                var lowStockEnabled by remember { mutableStateOf(lowAlert) }
                                var paymentEnabled by remember { mutableStateOf(payAlert) }

                                val localBackupMgr = remember {
                                    (context.applicationContext as? com.example.MediCareApplication)?.localDriveAutoBackupManager
                                }
                                val localBackupStatus = localBackupMgr?.status?.collectAsStateWithLifecycle()?.value
                                val chooseBackupFolderLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.OpenDocumentTree()
                                ) { treeUri ->
                                    if (treeUri != null) {
                                        val seg = treeUri.lastPathSegment?.substringAfter(':')?.substringAfterLast('/').orEmpty()
                                        localBackupMgr?.setCustomMirrorFolder(treeUri, seg.ifBlank { "Selected Folder" })
                                    }
                                }

                                val exportLocalBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.CreateDocument("application/json")
                                ) { uri ->
                                    if (uri != null) {
                                        stage7ViewModel.exportBackupToUri(uri)
                                    }
                                }
                                val importBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.OpenDocument()
                                ) { uri ->
                                    if (uri != null) {
                                        stage7ViewModel.importBackupFromUri(uri)
                                    }
                                }
                                val importDriveBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.StartActivityForResult()
                                ) { result ->
                                    val uri = result.data?.data
                                    if (uri != null) {
                                        stage7ViewModel.importBackupFromUri(uri)
                                    }
                                }

                                val driveDbMgr = remember {
                                    (context.applicationContext as? com.example.MediCareApplication)?.googleDriveDatabaseManager
                                }
                                val driveDbStatus = driveDbMgr?.status?.collectAsStateWithLifecycle()?.value
                                var pendingDriveAction by remember { mutableStateOf<String?>(null) }
                                fun runDriveActionWithToken(action: String, token: String) {
                                    val mgr = driveDbMgr ?: return
                                    scope.launch {
                                        if (action == "BACKUP") {
                                            val email = subscriptionViewModel?.cloudUserEmail?.value.orEmpty()
                                            mgr.backupDatabaseToDrive(token, email)
                                                .onSuccess { st ->
                                                    snackbarHostState.showSnackbar("Backed up ${st.totalRecords} records to Google Drive/Medicare Pro.")
                                                }
                                                .onFailure { err ->
                                                    snackbarHostState.showSnackbar(err.message ?: "Google Drive backup failed.")
                                                }
                                        } else {
                                            mgr.restoreLatestFromDrive(token)
                                                .onSuccess { res ->
                                                    snackbarHostState.showSnackbar("Restored ${res.totalRestored} records from Google Drive.")
                                                }
                                                .onFailure { err ->
                                                    snackbarHostState.showSnackbar(err.message ?: "Google Drive restore failed.")
                                                }
                                        }
                                    }
                                }
                                val driveConsentLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.StartIntentSenderForResult()
                                ) { result ->
                                    val mgr = driveDbMgr ?: return@rememberLauncherForActivityResult
                                    val act = context.findActivity() ?: return@rememberLauncherForActivityResult
                                    val action = pendingDriveAction ?: "BACKUP"
                                    pendingDriveAction = null
                                    mgr.extractAccessTokenFromIntent(act, result.data)
                                        .onSuccess { token -> runDriveActionWithToken(action, token) }
                                        .onFailure { err ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(err.message ?: "Google Drive authorization cancelled.")
                                            }
                                        }
                                }
                                fun startDriveDbAction(action: String) {
                                    val mgr = driveDbMgr ?: return
                                    val act = context.findActivity()
                                    if (act == null) {
                                        scope.launch { snackbarHostState.showSnackbar("Unable to open Google Drive authorization screen.") }
                                        return
                                    }
                                    scope.launch {
                                        when (val auth = mgr.authorize(act)) {
                                            is com.example.utils.DriveAuthOutcome.Authorized -> {
                                                runDriveActionWithToken(action, auth.accessToken)
                                            }
                                            is com.example.utils.DriveAuthOutcome.NeedsConsent -> {
                                                pendingDriveAction = action
                                                driveConsentLauncher.launch(
                                                    androidx.activity.result.IntentSenderRequest.Builder(auth.pendingIntent).build()
                                                )
                                            }
                                            is com.example.utils.DriveAuthOutcome.Failed -> {
                                                snackbarHostState.showSnackbar(auth.message)
                                            }
                                        }
                                    }
                                }

                                SettingsScreen(
                                    uiState = uiState,
                                    onSaveSettings = viewModel::saveSettings,
                                    onLanguageSelect = viewModel::updateLanguage,
                                    onThemeSelect = viewModel::updateThemeMode,
                                    onExportCsv = shareInventoryCsv,
                                    activeRole = billingState.activeRole,
                                    onRoleChangeWithPassword = { role, password ->
                                        billingViewModel.setActiveRoleWithAdminPassword(role, password).onSuccess {
                                            stage4ViewModel.refreshRole()
                                        }
                                    },
                                    onUpdateAdminPassword = { loginId, curPass, newPass ->
                                        subscriptionViewModel?.changeAdminPasswordWithCredentials(loginId, curPass, newPass)
                                            ?: Result.failure(IllegalStateException("Subscription system unavailable"))
                                    },
                                    onExportLocalBackup = {
                                        exportLocalBackupLauncher.launch("medicare_pro_backup_${System.currentTimeMillis()}.json")
                                    },
                                    onExportDriveBackup = {
                                        stage7ViewModel.exportBackupToGoogleDrive(context)
                                    },
                                    onImportLocalBackup = {
                                        importBackupLauncher.launch(
                                            arrayOf(
                                                "application/json",
                                                "text/csv",
                                                "text/comma-separated-values",
                                                "application/octet-stream",
                                                "*/*"
                                            )
                                        )
                                    },
                                    onImportDriveBackup = {
                                        val driveIntent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                            type = "*/*"
                                            putExtra(
                                                Intent.EXTRA_MIME_TYPES,
                                                arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/*", "*/*")
                                            )
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                            setPackage("com.google.android.apps.docs")
                                        }
                                        val pm = context.packageManager
                                        if (driveIntent.resolveActivity(pm) != null) {
                                            importDriveBackupLauncher.launch(driveIntent)
                                        } else {
                                            val chooser = Intent.createChooser(
                                                Intent(Intent.ACTION_GET_CONTENT).apply {
                                                    type = "*/*"
                                                    putExtra(
                                                        Intent.EXTRA_MIME_TYPES,
                                                        arrayOf("application/json", "text/csv", "text/comma-separated-values", "text/*", "*/*")
                                                    )
                                                    addCategory(Intent.CATEGORY_OPENABLE)
                                                },
                                                "Select .json or .csv Backup from Google Drive"
                                            )
                                            importDriveBackupLauncher.launch(chooser)
                                        }
                                    },
                                    localBackupFolderLabel = localBackupStatus?.folderLabel ?: "Documents/Medicare Pro",
                                    localBackupLastSavedMillis = localBackupStatus?.lastSavedAtMillis ?: 0L,
                                    localBackupRecordCount = localBackupStatus?.totalRecords ?: 0,
                                    localBackupIsSaving = localBackupStatus?.isSaving ?: false,
                                    onSaveLocalDriveBackupNow = {
                                        if (localBackupMgr != null) {
                                            stage7ViewModel.saveLocalDriveBackupNow(localBackupMgr)
                                        }
                                    },
                                    onChooseLocalBackupFolder = {
                                        chooseBackupFolderLauncher.launch(null)
                                    },
                                    registeredOwnerEmail = subscriptionViewModel?.registeredOwnerEmail().orEmpty(),
                                    lastVerifiedAdminEmail = billingViewModel.lastAdminVerifiedByEmail(),
                                    savedPrinterName = billingViewModel.savedPrinterName(),
                                    savedPrinterAddress = billingViewModel.savedPrinterAddress(),
                                    savedPrinterWidth = billingViewModel.savedPrinterWidth(),
                                    onSavePrinter = billingViewModel::savePrinter,
                                    expiryAlertsEnabled = expiryEnabled,
                                    lowStockAlertsEnabled = lowStockEnabled,
                                    paymentAlertsEnabled = paymentEnabled,
                                    onSaveAlertSettings = { e, l, p ->
                                        expiryEnabled = e
                                        lowStockEnabled = l
                                        paymentEnabled = p
                                        purchaseViewModel.saveAlertSettings(e, l, p)
                                    },
                                    onOpenOrgDashboard = { navController.navigate(Routes.ORG_DASHBOARD) },
                                    onOpenBranches = { navController.navigate(Routes.BRANCHES) },
                                    onOpenTransfers = { navController.navigate(Routes.TRANSFERS) },
                                    onOpenCloudSync = { navController.navigate(Routes.CLOUD_SYNC) },
                                    subscriptionSummaryText = subscriptionSummaryText,
                                    autoRenewEnabled = autoRenewEnabled,
                                    onToggleAutoRenew = onToggleAutoRenew,
                                    showCustomerLogout = showCustomerLogout,
                                    onLogoutCustomer = onLogoutCustomer,
                                    onOpenNotificationCenter = { navController.navigate(Routes.NOTIFICATION_CENTER) },
                                    onBack = { navController.popBackStack() },
                                    subscriptionViewModel = subscriptionViewModel,
                                    googleDriveConnected = driveDbStatus?.isConnected ?: false,
                                    googleDriveLastBackupMillis = driveDbStatus?.lastBackupAtMillis ?: 0L,
                                    googleDriveRecordCount = driveDbStatus?.totalRecords ?: 0,
                                    googleDriveIsWorking = driveDbStatus?.isWorking ?: false,
                                    googleDriveStatusMessage = driveDbStatus?.statusMessage.orEmpty(),
                                    googleDriveLastError = driveDbStatus?.lastError,
                                    onBackupToGoogleDrive = { startDriveDbAction("BACKUP") },
                                    onRestoreFromGoogleDrive = { startDriveDbAction("RESTORE") }
                                )
                            }

                            composable(
                                route = Routes.MEDICINE_DETAIL,
                                arguments = listOf(navArgument("medicineId") { type = NavType.LongType })
                            ) { entry ->
                                val medId = entry.arguments?.getLong("medicineId") ?: return@composable
                                val mwbFlow = remember(medId) { viewModel.observeMedicine(medId) }
                                val medLogsFlow = remember(medId) { viewModel.observeMedicineAudit(medId) }
                                val mwb by mwbFlow.collectAsStateWithLifecycle()
                                val medLogs by medLogsFlow.collectAsStateWithLifecycle()
                                MedicineDetailScreen(
                                    mwb = mwb,
                                    auditLogs = medLogs,
                                    onBack = { navController.popBackStack() },
                                    onEditMedicine = { med -> editingMedicine = med; showMedicineSheet = true },
                                    onDeleteMedicine = { target -> viewModel.deleteMedicine(target); navController.popBackStack() },
                                    onAddBatch = { med -> batchSheetTarget = med to null },
                                    onEditBatch = { med, batch -> batchSheetTarget = med to batch },
                                    onAdjustBatch = { med, batch, mode -> adjustSheetTarget = Triple(med.name, batch, mode) },
                                    onDeleteBatch = { name, batch -> viewModel.deleteBatch(name, batch) }
                                )
                            }

                            composable(
                                route = Routes.INVOICE_DETAIL,
                                arguments = listOf(navArgument("invoiceId") { type = NavType.LongType })
                            ) { entry ->
                                val invoiceId = entry.arguments?.getLong("invoiceId") ?: return@composable
                                val fullFlow = remember(invoiceId) { billingViewModel.observeInvoice(invoiceId) }
                                val retsFlow = remember(invoiceId) { billingViewModel.observeReturnsForInvoice(invoiceId) }
                                val full by fullFlow.collectAsStateWithLifecycle()
                                val rets by retsFlow.collectAsStateWithLifecycle()
                                InvoiceDetailScreen(
                                    invoiceFull = full,
                                    returns = rets,
                                    onBack = { navController.popBackStack() },
                                    onPreviewPdf = handlePdfPreview,
                                    onShareWhatsApp = { handlePdfShare(it, true) },
                                    onPrintPdf = handlePdfPrint,
                                    onThermalPrint = handleThermalPrint,
                                    onOpenReturn = { id -> navController.navigate(Routes.salesReturn(id)) },
                                    onRecordPayment = billingViewModel::recordPayment,
                                    onRequestCancel = { id, reason ->
                                        pendingPinAction = PendingPinAction(
                                            title = "Authorize Bill Cancellation",
                                            subtitle = "Enter Admin PIN to cancel this invoice and log reversal.",
                                            onAuthorized = { billingViewModel.cancelInvoice(id, reason) }
                                        )
                                    }
                                )
                            }

                            composable(
                                route = Routes.SALES_RETURN,
                                arguments = listOf(navArgument("invoiceId") { type = NavType.LongType })
                            ) { entry ->
                                val invoiceId = entry.arguments?.getLong("invoiceId") ?: return@composable
                                val fullFlow = remember(invoiceId) { billingViewModel.observeInvoice(invoiceId) }
                                val full by fullFlow.collectAsStateWithLifecycle()
                                SalesReturnScreen(
                                    invoiceFull = full,
                                    onBack = { navController.popBackStack() },
                                    onRequestSubmitReturn = { reqs: List<ReturnLineRequest>, reason: String, mode: String ->
                                        pendingPinAction = PendingPinAction(
                                            title = "Authorize Sales Return",
                                            subtitle = "Enter Admin PIN to issue Credit Note & process refund.",
                                            onAuthorized = { billingViewModel.processReturn(invoiceId, reqs, reason, mode) }
                                        )
                                    }
                                )
                            }

                            // Stage 3 Destinations
                            composable(Routes.PURCHASES) {
                                PurchaseDashboardScreen(
                                    state = stage3State,
                                    onBack = { navController.popBackStack() },
                                    onNewPurchase = { navController.navigate(Routes.purchaseNew()) },
                                    onOpenHistory = { navController.navigate(Routes.PURCHASE_HISTORY) },
                                    onOpenSuppliers = { navController.navigate(Routes.SUPPLIERS) },
                                    onOpenPayments = { navController.navigate(Routes.supplierPayments()) },
                                    onOpenReturns = { navController.navigate(Routes.purchaseReturns()) },
                                    onOpenPurchaseOrders = { navController.navigate(Routes.PURCHASE_ORDERS) },
                                    onOpenBatches = { navController.navigate(Routes.BATCHES) },
                                    onOpenExpiry = { navController.navigate(Routes.EXPIRY_HUB) },
                                    onOpenReorder = { navController.navigate(Routes.REORDER) },
                                    onOpenAdjustments = { navController.navigate(Routes.STOCK_ADJUSTMENTS) },
                                    onOpenReports = { navController.navigate(Routes.STOCK_REPORTS) },
                                    onOpenValuation = { navController.navigate(Routes.VALUATION) },
                                    onPurchaseClick = { id -> navController.navigate(Routes.purchaseDetail(id)) }
                                )
                            }

                            composable(
                                route = Routes.PURCHASE_NEW,
                                arguments = listOf(navArgument("poId") { type = NavType.LongType; defaultValue = -1L })
                            ) { entry ->
                                val poId = entry.arguments?.getLong("poId") ?: -1L
                                val linkedPo = remember(stage3State.purchaseOrders, poId) {
                                    if (poId > 0L) stage3State.purchaseOrders.firstOrNull { it.order.id == poId } else null
                                }
                                NewPurchaseScreen(
                                    suppliers = stage3State.activeSuppliers,
                                    medicines = uiState.allMedicines,
                                    pharmacyState = uiState.settings.stateName,
                                    linkedPo = linkedPo,
                                    preselectedMedicineId = preselectedPurchaseMedId,
                                    onConsumePreselection = { preselectedPurchaseMedId = null },
                                    onBack = { navController.popBackStack() },
                                    onScanBarcode = {
                                        purchaseScanMode = true
                                        navController.navigate(Routes.SCANNER)
                                    },
                                    onSavePurchase = purchaseViewModel::savePurchase
                                )
                            }

                            composable(Routes.PURCHASE_HISTORY) {
                                PurchaseHistoryScreen(
                                    purchases = stage3State.purchases,
                                    onBack = { navController.popBackStack() },
                                    onNewPurchase = { navController.navigate(Routes.purchaseNew()) },
                                    onPurchaseClick = { id -> navController.navigate(Routes.purchaseDetail(id)) }
                                )
                            }

                            composable(
                                route = Routes.PURCHASE_DETAIL,
                                arguments = listOf(navArgument("purchaseId") { type = NavType.LongType })
                            ) { entry ->
                                val purchaseId = entry.arguments?.getLong("purchaseId") ?: return@composable
                                val pFlow = remember(purchaseId) { purchaseViewModel.observePurchase(purchaseId) }
                                val rFlow = remember(purchaseId) { purchaseViewModel.observeReturnsForPurchase(purchaseId) }
                                val pFull by pFlow.collectAsStateWithLifecycle()
                                val pRets by rFlow.collectAsStateWithLifecycle()
                                PurchaseDetailScreen(
                                    purchase = pFull,
                                    returns = pRets,
                                    onBack = { navController.popBackStack() },
                                    onExportPdf = handlePurchasePdfShare,
                                    onPrintPdf = handlePurchasePdfPrint,
                                    onOpenReturn = { id -> navController.navigate(Routes.purchaseReturns(id)) },
                                    onOpenPayments = { supId -> navController.navigate(Routes.supplierPayments(supId)) }
                                )
                            }

                            composable(
                                route = Routes.PURCHASE_RETURNS,
                                arguments = listOf(navArgument("purchaseId") { type = NavType.LongType; defaultValue = -1L })
                            ) { entry ->
                                val pId = entry.arguments?.getLong("purchaseId")?.takeIf { it > 0L }
                                PurchaseReturnsScreen(
                                    purchases = stage3State.purchases,
                                    returns = stage3State.purchaseReturns,
                                    initialPurchaseId = pId,
                                    onBack = { navController.popBackStack() },
                                    onCreateReturn = purchaseViewModel::createPurchaseReturn,
                                    onUpdateReturnStatus = purchaseViewModel::updatePurchaseReturnStatus,
                                    onExportDebitNotePdf = handleDebitNotePdfShare
                                )
                            }

                            composable(Routes.SUPPLIERS) {
                                SupplierListScreen(
                                    suppliers = stage3State.suppliers,
                                    onBack = { navController.popBackStack() },
                                    onSupplierClick = { id -> navController.navigate(Routes.supplierProfile(id)) },
                                    onSaveSupplier = purchaseViewModel::saveSupplier
                                )
                            }

                            composable(
                                route = Routes.SUPPLIER_PROFILE,
                                arguments = listOf(navArgument("supplierId") { type = NavType.LongType })
                            ) { entry ->
                                val supId = entry.arguments?.getLong("supplierId") ?: return@composable
                                val supFlow = remember(supId) { purchaseViewModel.observeSupplier(supId) }
                                val ledFlow = remember(supId) { purchaseViewModel.observeSupplierLedger(supId) }
                                val purFlow = remember(supId) { purchaseViewModel.observePurchasesForSupplier(supId) }
                                val payFlow = remember(supId) { purchaseViewModel.observePaymentsForSupplier(supId) }
                                val sup by supFlow.collectAsStateWithLifecycle()
                                val ledger by ledFlow.collectAsStateWithLifecycle()
                                val supPurchases by purFlow.collectAsStateWithLifecycle()
                                val supPayments by payFlow.collectAsStateWithLifecycle()
                                SupplierProfileScreen(
                                    supplier = sup,
                                    ledger = ledger,
                                    purchases = supPurchases,
                                    payments = supPayments,
                                    onBack = { navController.popBackStack() },
                                    onEdit = purchaseViewModel::saveSupplier,
                                    onDeleteOrDeactivate = purchaseViewModel::deleteOrDeactivateSupplier,
                                    onReactivate = purchaseViewModel::reactivateSupplier,
                                    onRecordPayment = { id -> navController.navigate(Routes.supplierPayments(id)) },
                                    onShareStatementPdf = handleSupplierStatementPdfShare
                                )
                            }

                            composable(
                                route = Routes.SUPPLIER_PAYMENTS,
                                arguments = listOf(navArgument("supplierId") { type = NavType.LongType; defaultValue = -1L })
                            ) { entry ->
                                val supId = entry.arguments?.getLong("supplierId")?.takeIf { it > 0L }
                                SupplierPaymentsScreen(
                                    suppliers = stage3State.activeSuppliers,
                                    purchases = stage3State.purchases,
                                    payments = stage3State.payments,
                                    initialSupplierId = supId,
                                    onBack = { navController.popBackStack() },
                                    onRecordPayment = purchaseViewModel::recordPayment,
                                    onExportReceiptPdf = handlePaymentPdfShare
                                )
                            }

                            composable(Routes.PURCHASE_ORDERS) {
                                PurchaseOrdersScreen(
                                    orders = stage3State.purchaseOrders,
                                    suppliers = stage3State.activeSuppliers,
                                    medicines = uiState.allMedicines,
                                    onBack = { navController.popBackStack() },
                                    onCreatePo = purchaseViewModel::createPo,
                                    onUpdatePoStatus = purchaseViewModel::updatePoStatus,
                                    onReceiveIntoPurchase = { poId -> navController.navigate(Routes.purchaseNew(poId)) }
                                )
                            }

                            composable(Routes.BATCHES) {
                                BatchManagementScreen(
                                    medicines = uiState.allMedicines,
                                    allBatches = stage3State.allBatches,
                                    movements = stage3State.stockMovements,
                                    onBack = { navController.popBackStack() },
                                    onUpdateBatchStatus = purchaseViewModel::updateBatchStatus,
                                    onOpenAdjustments = { navController.navigate(Routes.STOCK_ADJUSTMENTS) }
                                )
                            }

                            composable(Routes.EXPIRY_HUB) {
                                ExpiryIntelligenceScreen(
                                    medicines = uiState.allMedicines,
                                    onBack = { navController.popBackStack() },
                                    onDisposeOrQuarantine = purchaseViewModel::recordExpiryDisposal
                                )
                            }

                            composable(Routes.REORDER) {
                                ReorderManagementScreen(
                                    medicines = uiState.allMedicines,
                                    suggestions = stage3State.reorderSuggestions,
                                    onBack = { navController.popBackStack() },
                                    onRefreshSuggestions = { purchaseViewModel.refreshReorderSuggestions(uiState.allMedicines) },
                                    onCreateDraftPo = purchaseViewModel::createPo,
                                    onDismissSuggestion = purchaseViewModel::dismissSuggestion
                                )
                            }

                            composable(Routes.STOCK_ADJUSTMENTS) {
                                StockAdjustmentsScreen(
                                    medicines = uiState.allMedicines,
                                    adjustments = stage3State.adjustments,
                                    onBack = { navController.popBackStack() },
                                    onRecordAdjustment = purchaseViewModel::recordStockAdjustment
                                )
                            }

                            composable(Routes.STOCK_REPORTS) {
                                StockReportsScreen(
                                    medicines = uiState.allMedicines,
                                    stage3 = stage3State,
                                    settings = uiState.settings,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.VALUATION) {
                                InventoryValuationScreen(
                                    medicines = uiState.allMedicines,
                                    method = stage3State.valuationMethod,
                                    onMethodChange = purchaseViewModel::setValuationMethod,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            // Stage 4 Destinations
                            composable(Routes.CUSTOMERS) {
                                CustomerDashboardScreen(
                                    state = stage4State,
                                    activeRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onOpenCustomer = { id -> navController.navigate(Routes.customerProfile(id)) },
                                    onOpenOverdue = { navController.navigate(Routes.CUSTOMERS_OVERDUE) },
                                    onSaveCustomer = stage4ViewModel::saveCustomer
                                )
                            }

                            composable(
                                route = Routes.CUSTOMER_PROFILE,
                                arguments = listOf(navArgument("customerId") { type = NavType.LongType })
                            ) { entry ->
                                val cid = entry.arguments?.getLong("customerId") ?: return@composable
                                val cFlow = remember(cid) { stage4ViewModel.observeCustomer(cid) }
                                val iFlow = remember(cid) { stage4ViewModel.observeCustomerInvoices(cid) }
                                val pFlow = remember(cid) { stage4ViewModel.observeCustomerPayments(cid) }
                                val lFlow = remember(cid) { stage4ViewModel.observeCustomerLedger(cid) }
                                val rFlow = remember(cid) { stage4ViewModel.observeCustomerReminders(cid) }
                                val cust by cFlow.collectAsStateWithLifecycle()
                                val invs by iFlow.collectAsStateWithLifecycle()
                                val pays by pFlow.collectAsStateWithLifecycle()
                                val ledg by lFlow.collectAsStateWithLifecycle()
                                val rems by rFlow.collectAsStateWithLifecycle()
                                CustomerProfileScreen(
                                    customer = cust,
                                    invoices = invs,
                                    payments = pays,
                                    ledger = ledg,
                                    reminders = rems,
                                    settings = uiState.settings,
                                    activeRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onSaveCustomer = stage4ViewModel::saveCustomer,
                                    onDeleteOrDeactivate = { id -> stage4ViewModel.deleteOrDeactivateCustomer(id) { navController.popBackStack() } },
                                    onUpdateCreditLimit = stage4ViewModel::updateCreditLimit,
                                    onRecordPayment = stage4ViewModel::recordCustomerPayment,
                                    onOpenInvoice = { invId -> navController.navigate(Routes.invoiceDetail(invId)) }
                                )
                            }

                            composable(Routes.CUSTOMERS_OVERDUE) {
                                OverdueCustomersScreen(
                                    state = stage4State,
                                    settings = uiState.settings,
                                    onBack = { navController.popBackStack() },
                                    onOpenCustomer = { id -> navController.navigate(Routes.customerProfile(id)) }
                                )
                            }

                            composable(Routes.PRESCRIPTIONS) {
                                PrescriptionDashboardScreen(
                                    state = stage4State,
                                    activeRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onOpenPrescription = { id -> navController.navigate(Routes.prescriptionView(id)) },
                                    onOpenAdd = { navController.navigate(Routes.PRESCRIPTION_ADD) },
                                    onOpenRefills = { navController.navigate(Routes.REFILL_REMINDERS) }
                                )
                            }

                            composable(Routes.PRESCRIPTION_ADD) {
                                AddPrescriptionScreen(
                                    customers = stage4State.customers,
                                    onBack = { navController.popBackStack() },
                                    onSave = { rx, uri, bmp, rot ->
                                        stage4ViewModel.createPrescription(rx, uri, bmp, rot) { navController.popBackStack() }
                                    }
                                )
                            }

                            composable(
                                route = Routes.PRESCRIPTION_VIEW,
                                arguments = listOf(navArgument("rxId") { type = NavType.LongType })
                            ) { entry ->
                                val rxId = entry.arguments?.getLong("rxId") ?: return@composable
                                val rxFlow = remember(rxId) { stage4ViewModel.observePrescription(rxId) }
                                val rxFull by rxFlow.collectAsStateWithLifecycle()
                                PrescriptionViewerScreen(
                                    rxFull = rxFull,
                                    medicines = uiState.allMedicines,
                                    secureStore = stage4ViewModel.secureStore,
                                    activeRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onLogView = stage4ViewModel::logPrescriptionView,
                                    onRotate = stage4ViewModel::rotateAttachment,
                                    onCrop = stage4ViewModel::cropAttachment,
                                    onUpdateStatus = stage4ViewModel::updatePrescriptionStatus,
                                    onDelete = { id -> stage4ViewModel.deletePrescription(id) { navController.popBackStack() } },
                                    onDispense = { id, medId, medName, batchId, batchNo, qty, notes ->
                                        stage4ViewModel.recordDispensing(id, null, "", medId, medName, batchId, batchNo, qty, notes)
                                    }
                                )
                            }

                            composable(Routes.REFILL_REMINDERS) {
                                RefillRemindersScreen(
                                    state = stage4State,
                                    medicines = uiState.allMedicines,
                                    onBack = { navController.popBackStack() },
                                    onSaveReminder = stage4ViewModel::saveRefillReminder,
                                    onUpdateStatus = stage4ViewModel::updateReminderStatus
                                )
                            }

                            composable(Routes.EXPENSES) {
                                ExpenseManagementScreen(
                                    state = stage4State,
                                    settings = uiState.settings,
                                    activeRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onSaveExpense = stage4ViewModel::saveExpense,
                                    onApproveOrReject = stage4ViewModel::approveOrRejectExpense,
                                    onDeleteExpense = stage4ViewModel::deleteExpense,
                                    onSaveRecurring = stage4ViewModel::saveRecurringExpense,
                                    onToggleRecurring = stage4ViewModel::toggleRecurringActive,
                                    onGenerateDueRecurring = stage4ViewModel::generateDueRecurring
                                )
                            }

                            composable(Routes.EMPLOYEES) {
                                val salesRevPaise = remember(billingState.invoices) {
                                    billingState.invoices.filter { it.invoice.status != "CANCELLED" }.sumOf { it.invoice.grandTotalPaise }
                                }
                                val returnsPaise = remember(billingState.returns) {
                                    billingState.returns.sumOf { it.salesReturn.totalRefundPaise }
                                }
                                val approvedExSalariesPaise = remember(stage4State.expenses) {
                                    stage4State.expenses.filter { it.approvalStatus == "APPROVED" && it.categoryName != "Staff Salaries" }.sumOf { it.amountPaise }
                                }
                                val salaryPaidPaise = remember(stage4State.salaryPayments) {
                                    stage4State.salaryPayments.sumOf { it.amountPaise }
                                }
                                val perf = remember(salesRevPaise, returnsPaise, approvedExSalariesPaise, salaryPaidPaise, stage4State.totalReceivablePaise, stage3State.totalPayablePaise) {
                                    // Estimated COGS ~72% of net sales if batch cost matching isn't linked per historical line
                                    val netRev = (salesRevPaise - returnsPaise).coerceAtLeast(0L)
                                    val estCogs = (netRev * 72L) / 100L
                                    BusinessPerformanceEngine.compute(
                                        salesRevenuePaise = salesRevPaise,
                                        salesReturnPaise = returnsPaise,
                                        estimatedCogsPaise = estCogs,
                                        approvedExpensesExcludingSalariesPaise = approvedExSalariesPaise,
                                        salaryExpensesPaise = salaryPaidPaise,
                                        customerReceivablesPaise = stage4State.totalReceivablePaise,
                                        supplierPayablesPaise = stage3State.totalPayablePaise
                                    )
                                }
                                EmployeeManagementScreen(
                                    state = stage4State,
                                    settings = uiState.settings,
                                    activeRole = billingState.activeRole,
                                    performance = perf,
                                    onBack = { navController.popBackStack() },
                                    onSaveEmployee = stage4ViewModel::saveEmployee,
                                    onSetEmployeeStatus = stage4ViewModel::setEmployeeStatus,
                                    onMarkAttendance = stage4ViewModel::markAttendance,
                                    onGenerateSalary = stage4ViewModel::generateSalary,
                                    onPaySalary = stage4ViewModel::paySalary,
                                    onExportBackup = stage4ViewModel::exportBackup,
                                    onVerifyBackup = stage4ViewModel::verifyLatestBackup
                                )
                            }

                            // Stage 5 BI & Advanced Reporting Destinations
                            composable(Routes.BI_DASHBOARD) {
                                BiDashboardScreen(
                                    uiState = stage5State,
                                    userRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onSelectCustomRange = stage5ViewModel::setCustomDateRange,
                                    onSelectValuation = stage5ViewModel::setValuationMethod,
                                    onSelectStore = stage5ViewModel::selectActiveStore,
                                    onRefresh = stage5ViewModel::refreshAnalytics,
                                    onExportChartPng = { title, pts, l1, l2 -> stage5ViewModel.exportChartPng(title, pts, l1, l2) },
                                    onOpenSalesReports = { navController.navigate(Routes.SALES_ANALYTICS) },
                                    onOpenPnl = { navController.navigate(Routes.PNL_REPORT) },
                                    onOpenMedicineProfit = { navController.navigate(Routes.MEDICINE_PROFIT) },
                                    onOpenPurchaseAnalytics = { navController.navigate(Routes.PURCHASE_ANALYTICS) },
                                    onOpenInventoryAnalytics = { navController.navigate(Routes.INVENTORY_ANALYTICS) },
                                    onOpenCustomerAnalytics = { navController.navigate(Routes.CUSTOMER_ANALYTICS) },
                                    onOpenSupplierAnalytics = { navController.navigate(Routes.SUPPLIER_ANALYTICS) },
                                    onOpenExpenseAnalytics = { navController.navigate(Routes.EXPENSE_ANALYTICS) },
                                    onOpenEmployeeAnalytics = { navController.navigate(Routes.EMPLOYEE_ANALYTICS) },
                                    onOpenGstReports = { navController.navigate(Routes.GST_REPORTS) },
                                    onOpenCashFlow = { navController.navigate(Routes.CASH_FLOW) },
                                    onOpenAlertsInsights = { navController.navigate(Routes.ALERTS_INSIGHTS) },
                                    onOpenScheduler = { navController.navigate(Routes.REPORT_SCHEDULER) }
                                )
                            }
                            composable(Routes.SALES_ANALYTICS) {
                                SalesAnalyticsScreen(
                                    uiState = stage5State,
                                    userRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onSelectReportType = stage5ViewModel::selectSalesReport,
                                    onSearchChange = stage5ViewModel::updateSalesSearch,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.PNL_REPORT) {
                                ProfitAndLossScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onSelectValuation = stage5ViewModel::setValuationMethod,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.MEDICINE_PROFIT) {
                                MedicineProfitScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.PURCHASE_ANALYTICS) {
                                PurchaseAnalyticsScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.INVENTORY_ANALYTICS) {
                                InventoryAnalyticsScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectValuation = stage5ViewModel::setValuationMethod,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.CUSTOMER_ANALYTICS) {
                                CustomerAnalyticsScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onTogglePrivacySafe = stage5ViewModel::togglePrivacySafeExports,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.SUPPLIER_ANALYTICS) {
                                SupplierAnalyticsScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.EXPENSE_ANALYTICS) {
                                ExpenseAnalyticsScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.EMPLOYEE_ANALYTICS) {
                                EmployeeAnalyticsScreen(
                                    uiState = stage5State,
                                    userRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.GST_REPORTS) {
                                GstReportingScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onSelectRateFilter = stage5ViewModel::setGstRateFilter,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.CASH_FLOW) {
                                CashFlowScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSelectPreset = stage5ViewModel::selectDatePreset,
                                    onUpdateOpeningCash = stage5ViewModel::updateOpeningCash,
                                    onExport = { spec, fmt -> stage5ViewModel.exportTable(spec, fmt, shareAfter = true) }
                                )
                            }
                            composable(Routes.ALERTS_INSIGHTS) {
                                BusinessAlertsAndInsightsScreen(
                                    uiState = stage5State,
                                    userRole = billingState.activeRole,
                                    onBack = { navController.popBackStack() },
                                    onMarkAlertRead = stage5ViewModel::markAlertRead,
                                    onDismissAlert = stage5ViewModel::dismissAlert,
                                    onDismissInsight = stage5ViewModel::dismissInsight,
                                    onSaveThresholds = stage5ViewModel::saveThresholdsAndOpeningCash
                                )
                            }
                            composable(Routes.REPORT_SCHEDULER) {
                                ScheduledReportsAndHistoryScreen(
                                    uiState = stage5State,
                                    onBack = { navController.popBackStack() },
                                    onSaveSchedule = { type, title, freq, hr, min, fmt, notif ->
                                        stage5ViewModel.saveScheduledReport(0L, type, title, freq, hr, min, fmt, notif, true)
                                    },
                                    onToggleSchedule = stage5ViewModel::toggleScheduledReport,
                                    onRunNow = stage5ViewModel::runScheduledReportNow,
                                    onDeleteSchedule = stage5ViewModel::deleteScheduledReport,
                                    onDeleteHistory = stage5ViewModel::deleteHistoryEntry,
                                    onPreviewFile = { f, m -> Stage5ExportManager.previewFile(context, f, m) },
                                    onShareFile = { f, m, t -> Stage5ExportManager.shareFile(context, f, m, t) },
                                    onPrintPdf = { f, t -> Stage5ExportManager.printPdf(context, f, t) },
                                    onAddStore = stage5ViewModel::saveStore,
                                    onDeleteStore = stage5ViewModel::deleteStore
                                )
                            }

                            // Stage 7: Multi-Branch Management & Cloud Sync
                            // Flows are scoped per route so root NavHost stays silky-smooth.
                            composable(Routes.ORG_DASHBOARD) {
                                val stage7Orgs by stage7ViewModel.organizations.collectAsStateWithLifecycle()
                                val stage7Branches by stage7ViewModel.branches.collectAsStateWithLifecycle()
                                val stage7Bundle by stage7ViewModel.dashboardBundle.collectAsStateWithLifecycle()
                                val stage7DashLoading by stage7ViewModel.isDashboardLoading.collectAsStateWithLifecycle()
                                val stage7DashFilter by stage7ViewModel.dashboardBranchFilter.collectAsStateWithLifecycle()
                                val stage7DashPreset by stage7ViewModel.dashboardPreset.collectAsStateWithLifecycle()
                                val stage7SyncSummary by stage7ViewModel.syncSummary.collectAsStateWithLifecycle()
                                val stage7CloudUid by stage7ViewModel.cloudUid.collectAsStateWithLifecycle()
                                LaunchedEffect(Unit) {
                                    if (stage7Bundle == null) stage7ViewModel.refreshDashboard()
                                }
                                key(stage7CloudUid) {
                                    OrganizationDashboardScreen(
                                        organization = stage7Orgs.firstOrNull(),
                                        branches = stage7Branches,
                                        bundle = stage7Bundle,
                                        isLoading = stage7DashLoading,
                                        selectedBranchFilter = stage7DashFilter,
                                        selectedPreset = stage7DashPreset,
                                        syncSummary = stage7SyncSummary,
                                        onSelectBranchFilter = stage7ViewModel::setDashboardBranchFilter,
                                        onSelectPreset = stage7ViewModel::setDashboardPreset,
                                        onRefresh = { stage7ViewModel.refreshDashboard() },
                                        onBack = { navController.popBackStack() },
                                        onOpenBranches = { navController.navigate(Routes.BRANCHES) },
                                        onOpenBranchComparison = { navController.navigate(Routes.BRANCH_COMPARISON) },
                                        onOpenBranchInventory = { navController.navigate(Routes.BRANCH_INVENTORY) },
                                        onOpenTransfers = { navController.navigate(Routes.TRANSFERS) },
                                        onOpenCloudSync = { navController.navigate(Routes.CLOUD_SYNC) },
                                        onOpenConflicts = { navController.navigate(Routes.SYNC_CONFLICTS) },
                                        onOpenUsers = { navController.navigate(Routes.ORG_USERS) },
                                        onOpenOrgSettings = { navController.navigate(Routes.ORG_SETTINGS) }
                                    )
                                }
                            }

                            composable(Routes.BRANCHES) {
                                val stage7Branches by stage7ViewModel.branches.collectAsStateWithLifecycle()
                                val stage7BranchSettings by stage7ViewModel.branchSettings.collectAsStateWithLifecycle()
                                val stage7ActiveBranchId by stage7ViewModel.activeBranchId.collectAsStateWithLifecycle()
                                BranchListScreen(
                                    branches = stage7Branches,
                                    branchSettings = stage7BranchSettings,
                                    activeBranchId = stage7ActiveBranchId,
                                    onSetActiveBranch = stage7ViewModel::setActiveBranch,
                                    onSaveBranch = { entity, prefix ->
                                        stage7ViewModel.saveBranch(entity, prefix, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onToggleStatus = { id, status ->
                                        stage7ViewModel.setBranchStatus(id, status, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onSaveBranchSettings = { bs ->
                                        stage7ViewModel.saveBranchSettings(bs, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.BRANCH_COMPARISON) {
                                val stage7Bundle by stage7ViewModel.dashboardBundle.collectAsStateWithLifecycle()
                                LaunchedEffect(Unit) {
                                    if (stage7Bundle == null) stage7ViewModel.refreshDashboard()
                                }
                                BranchComparisonScreen(
                                    rows = stage7Bundle?.branchRows ?: emptyList(),
                                    dateRangeLabel = stage7Bundle?.dateRange?.label ?: "This Month",
                                    onExport = { fmt ->
                                        stage7ViewModel.exportBranchComparison(fmt) { file ->
                                            val mime = when (fmt.uppercase()) {
                                                "CSV" -> "text/csv"
                                                "XLSX" -> "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
                                                else -> "application/pdf"
                                            }
                                            Stage5ExportManager.shareFile(context, file, mime, "Branch Comparison ($fmt)")
                                        }
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.BRANCH_INVENTORY) {
                                val stage7CrossStock by stage7ViewModel.crossBranchStock.collectAsStateWithLifecycle()
                                val stage7Branches by stage7ViewModel.branches.collectAsStateWithLifecycle()
                                LaunchedEffect(Unit) { stage7ViewModel.refreshCrossBranchStock() }
                                BranchInventoryScreen(
                                    items = stage7CrossStock,
                                    branches = stage7Branches,
                                    onRefresh = stage7ViewModel::refreshCrossBranchStock,
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.TRANSFERS) {
                                val stage7Transfers by stage7ViewModel.transfers.collectAsStateWithLifecycle()
                                val stage7Branches by stage7ViewModel.branches.collectAsStateWithLifecycle()
                                StockTransferListScreen(
                                    transfers = stage7Transfers,
                                    branches = stage7Branches,
                                    loadSellableBatches = stage7ViewModel::getSellableBatchesForBranch,
                                    onCreateTransfer = { src, dst, items, notes, submit ->
                                        stage7ViewModel.createTransfer(
                                            src, dst, items, notes,
                                            uiState.settings.pharmacyName, billingState.activeRole, submit
                                        ) { created ->
                                            navController.navigate(Routes.transferDetail(created.id))
                                        }
                                    },
                                    onOpenTransfer = { id -> navController.navigate(Routes.transferDetail(id)) },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(
                                route = Routes.TRANSFER_DETAIL,
                                arguments = listOf(navArgument("transferId") { type = NavType.LongType })
                            ) { entry ->
                                val trfId = entry.arguments?.getLong("transferId") ?: return@composable
                                val stage7Transfers by stage7ViewModel.transfers.collectAsStateWithLifecycle()
                                val trf = remember(stage7Transfers, trfId) { stage7Transfers.firstOrNull { it.id == trfId } }
                                val items by remember(trfId) { stage7ViewModel.observeTransferItems(trfId) }
                                    .collectAsStateWithLifecycle(initialValue = emptyList())
                                val approvals by remember(trfId) { stage7ViewModel.observeTransferApprovals(trfId) }
                                    .collectAsStateWithLifecycle(initialValue = emptyList())
                                StockTransferDetailScreen(
                                    transfer = trf,
                                    items = items,
                                    approvals = approvals,
                                    onSubmit = { stage7ViewModel.submitTransfer(trfId, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onApprove = { stage7ViewModel.approveTransfer(trfId, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onReject = { r -> stage7ViewModel.rejectTransfer(trfId, r, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onCancel = { r -> stage7ViewModel.cancelTransfer(trfId, r, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onDispatch = { stage7ViewModel.dispatchTransfer(trfId, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onReceive = { inputs -> stage7ViewModel.receiveTransfer(trfId, inputs, uiState.settings.pharmacyName, billingState.activeRole) },
                                    onExportPdf = {
                                        if (trf != null) {
                                            stage7ViewModel.exportTransferPdf(trf, items) { f ->
                                                Stage5ExportManager.shareFile(context, f, "application/pdf", "Transfer ${trf.transferNumber}")
                                            }
                                        }
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.CLOUD_SYNC) {
                                val stage7CloudUid by stage7ViewModel.cloudUid.collectAsStateWithLifecycle()
                                val stage7SyncSummary by stage7ViewModel.syncSummary.collectAsStateWithLifecycle()
                                val stage7IsSyncing by stage7ViewModel.isSyncing.collectAsStateWithLifecycle()
                                val stage7SyncRecords by stage7ViewModel.syncRecords.collectAsStateWithLifecycle()
                                val stage7Devices by stage7ViewModel.devices.collectAsStateWithLifecycle()
                                val stage7DeviceBackups by stage7ViewModel.deviceBackupFiles.collectAsStateWithLifecycle()
                                val saveBackupLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.CreateDocument("application/json")
                                ) { uri ->
                                    if (uri != null) {
                                        stage7ViewModel.exportBackupToUri(uri)
                                    }
                                }
                                val driveDbMgr = remember {
                                    (context.applicationContext as? com.example.MediCareApplication)?.googleDriveDatabaseManager
                                }
                                val driveDbStatus = driveDbMgr?.status?.collectAsStateWithLifecycle()?.value
                                var pendingSyncDriveAction by remember { mutableStateOf<String?>(null) }
                                fun runSyncDriveAction(action: String, token: String) {
                                    val mgr = driveDbMgr ?: return
                                    scope.launch {
                                        if (action == "BACKUP") {
                                            val email = subscriptionViewModel?.cloudUserEmail?.value.orEmpty()
                                            mgr.backupDatabaseToDrive(token, email)
                                                .onSuccess { st ->
                                                    snackbarHostState.showSnackbar("Backed up ${st.totalRecords} records to Google Drive/Medicare Pro.")
                                                }
                                                .onFailure { err ->
                                                    snackbarHostState.showSnackbar(err.message ?: "Google Drive backup failed.")
                                                }
                                        } else {
                                            mgr.restoreLatestFromDrive(token)
                                                .onSuccess { res ->
                                                    snackbarHostState.showSnackbar("Restored ${res.totalRestored} records from Google Drive.")
                                                }
                                                .onFailure { err ->
                                                    snackbarHostState.showSnackbar(err.message ?: "Google Drive restore failed.")
                                                }
                                        }
                                    }
                                }
                                val syncDriveConsentLauncher = rememberLauncherForActivityResult(
                                    contract = ActivityResultContracts.StartIntentSenderForResult()
                                ) { result ->
                                    val mgr = driveDbMgr ?: return@rememberLauncherForActivityResult
                                    val act = context.findActivity() ?: return@rememberLauncherForActivityResult
                                    val action = pendingSyncDriveAction ?: "BACKUP"
                                    pendingSyncDriveAction = null
                                    mgr.extractAccessTokenFromIntent(act, result.data)
                                        .onSuccess { token -> runSyncDriveAction(action, token) }
                                        .onFailure { err ->
                                            scope.launch {
                                                snackbarHostState.showSnackbar(err.message ?: "Google Drive authorization cancelled.")
                                            }
                                        }
                                }
                                fun startSyncDriveAction(action: String) {
                                    val mgr = driveDbMgr ?: return
                                    val act = context.findActivity() ?: return
                                    scope.launch {
                                        when (val auth = mgr.authorize(act)) {
                                            is com.example.utils.DriveAuthOutcome.Authorized -> {
                                                runSyncDriveAction(action, auth.accessToken)
                                            }
                                            is com.example.utils.DriveAuthOutcome.NeedsConsent -> {
                                                pendingSyncDriveAction = action
                                                syncDriveConsentLauncher.launch(
                                                    androidx.activity.result.IntentSenderRequest.Builder(auth.pendingIntent).build()
                                                )
                                            }
                                            is com.example.utils.DriveAuthOutcome.Failed -> {
                                                snackbarHostState.showSnackbar(auth.message)
                                            }
                                        }
                                    }
                                }
                                key(stage7CloudUid) {
                                    CloudSyncDashboardScreen(
                                        summary = stage7SyncSummary,
                                        isSyncing = stage7IsSyncing,
                                        records = stage7SyncRecords,
                                        devices = stage7Devices,
                                        onSyncNow = stage7ViewModel::syncNow,
                                        onRetryFailed = stage7ViewModel::retryFailedAndSync,
                                        onOpenAuth = { navController.navigate(Routes.CLOUD_AUTH) },
                                        onOpenConflicts = { navController.navigate(Routes.SYNC_CONFLICTS) },
                                        onBack = { navController.popBackStack() },
                                        deviceBackups = stage7DeviceBackups,
                                        onSaveToDeviceFolder = {
                                            saveBackupLauncher.launch("medicare_pro_backup_${System.currentTimeMillis()}.json")
                                        },
                                        googleDriveConnected = driveDbStatus?.isConnected ?: false,
                                        googleDriveLastBackupMillis = driveDbStatus?.lastBackupAtMillis ?: 0L,
                                        googleDriveRecordCount = driveDbStatus?.totalRecords ?: 0,
                                        googleDriveIsWorking = driveDbStatus?.isWorking ?: false,
                                        googleDriveStatusMessage = driveDbStatus?.statusMessage.orEmpty(),
                                        googleDriveLastError = driveDbStatus?.lastError,
                                        onBackupToGoogleDrive = { startSyncDriveAction("BACKUP") },
                                        onRestoreFromGoogleDrive = { startSyncDriveAction("RESTORE") }
                                    )
                                }
                            }

                            composable(Routes.CLOUD_AUTH) {
                                Stage7CloudAuthScreen(
                                    onBack = { navController.popBackStack() },
                                    onAuthChanged = {
                                        stage7ViewModel.refreshCloudAuthState()
                                        subscriptionViewModel?.onCloudAuthChanged()
                                    },
                                    onBeforeSignOut = {
                                        runCatching {
                                            (context.applicationContext as? com.example.MediCareApplication)
                                                ?.googleDriveDatabaseManager
                                                ?.disconnect()
                                        }
                                        subscriptionViewModel?.prepareForCloudSignOut()
                                    }
                                )
                            }

                            composable(Routes.NOTIFICATION_CENTER) {
                                NotificationCenterScreen(
                                    notifications = stage3State.notifications,
                                    onNotificationClick = { ev ->
                                        when (resolveInboxTarget(ev)) {
                                            InboxTarget.INVENTORY_LOW_STOCK -> {
                                                viewModel.onFilterModeSelect(InventoryFilterMode.LOW_STOCK)
                                                navController.navigate(Routes.INVENTORY)
                                            }
                                            InboxTarget.INVENTORY_OUT_OF_STOCK -> {
                                                viewModel.onFilterModeSelect(InventoryFilterMode.OUT_OF_STOCK)
                                                navController.navigate(Routes.INVENTORY)
                                            }
                                            InboxTarget.INVENTORY -> {
                                                viewModel.onFilterModeSelect(InventoryFilterMode.ALL)
                                                navController.navigate(Routes.INVENTORY)
                                            }
                                            InboxTarget.EXPIRY -> navController.navigate(Routes.EXPIRY)
                                            InboxTarget.ALERTS_INSIGHTS -> {
                                                stage5ViewModel.refreshAnalytics()
                                                navController.navigate(Routes.ALERTS_INSIGHTS)
                                            }
                                            InboxTarget.SUPPLIER_PAYMENTS -> navController.navigate(Routes.supplierPayments())
                                            InboxTarget.PURCHASE_ORDERS -> navController.navigate(Routes.PURCHASE_ORDERS)
                                            InboxTarget.PURCHASE_RETURNS -> navController.navigate(Routes.purchaseReturns())
                                            InboxTarget.CUSTOMERS_OVERDUE -> navController.navigate(Routes.CUSTOMERS_OVERDUE)
                                            InboxTarget.CUSTOMERS -> navController.navigate(Routes.CUSTOMERS)
                                            InboxTarget.PRESCRIPTIONS -> navController.navigate(Routes.PRESCRIPTIONS)
                                            InboxTarget.REFILL_REMINDERS -> navController.navigate(Routes.REFILL_REMINDERS)
                                            InboxTarget.EXPENSES -> navController.navigate(Routes.EXPENSES)
                                            InboxTarget.EMPLOYEES -> navController.navigate(Routes.EMPLOYEES)
                                            InboxTarget.TRANSFERS -> navController.navigate(Routes.TRANSFERS)
                                            InboxTarget.BI_DASHBOARD -> {
                                                stage5ViewModel.refreshAnalytics()
                                                navController.navigate(Routes.BI_DASHBOARD)
                                            }
                                            InboxTarget.SETTINGS -> navController.navigate(Routes.SETTINGS)
                                        }
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.SYNC_CONFLICTS) {
                                val stage7Conflicts by stage7ViewModel.syncConflicts.collectAsStateWithLifecycle()
                                SyncConflictsScreen(
                                    conflicts = stage7Conflicts,
                                    onResolve = { id, res, note ->
                                        stage7ViewModel.resolveConflict(id, res, note, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.ORG_USERS) {
                                val stage7Employees by stage7ViewModel.employees.collectAsStateWithLifecycle()
                                val stage7Branches by stage7ViewModel.branches.collectAsStateWithLifecycle()
                                val stage7Assignments by stage7ViewModel.assignments.collectAsStateWithLifecycle()
                                OrganizationUsersScreen(
                                    employees = stage7Employees,
                                    branches = stage7Branches,
                                    assignments = stage7Assignments,
                                    onAssign = { empId, brId, role, allBr ->
                                        stage7ViewModel.assignEmployee(empId, brId, role, allBr, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onTransferEmployee = { empId, newBrId ->
                                        stage7ViewModel.transferEmployee(empId, newBrId, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }

                            composable(Routes.ORG_SETTINGS) {
                                val stage7Orgs by stage7ViewModel.organizations.collectAsStateWithLifecycle()
                                val stage7Duplicates by stage7ViewModel.duplicateCustomers.collectAsStateWithLifecycle()
                                val stage7PriceCompare by stage7ViewModel.priceComparisons.collectAsStateWithLifecycle()
                                val stage7CatalogHistory by stage7ViewModel.catalogHistory.collectAsStateWithLifecycle()
                                val stage7AuditLogs by stage7ViewModel.auditLogs.collectAsStateWithLifecycle()
                                OrganizationSettingsAndControlsScreen(
                                    organization = stage7Orgs.firstOrNull(),
                                    duplicates = stage7Duplicates,
                                    priceComparisons = stage7PriceCompare,
                                    catalogHistory = stage7CatalogHistory,
                                    auditLogs = stage7AuditLogs,
                                    onUpdateOrg = { org ->
                                        stage7ViewModel.updateOrganization(org, uiState.settings.pharmacyName, billingState.activeRole)
                                    },
                                    onRefreshInsights = {
                                        stage7ViewModel.refreshDuplicateCustomers()
                                        stage7ViewModel.refreshPriceComparisons()
                                    },
                                    onBack = { navController.popBackStack() }
                                )
                            }
                        }
                        }
                        }
                    }
                }
            }
        }

        // Stage 1 Modal Sheets
        if (showMedicineSheet) {
            MedicineFormSheet(
                existing = editingMedicine,
                onDismiss = { showMedicineSheet = false },
                onSave = { med, initialBatch ->
                    viewModel.saveMedicine(med, initialBatch)
                    subscriptionViewModel?.logActivity("INVENTORY_SAVE", Routes.INVENTORY, "Saved medicine ${med.name}")
                    showMedicineSheet = false
                }
            )
        }

        batchSheetTarget?.let { (med, existingBatch) ->
            BatchFormSheet(
                medicine = med,
                existing = existingBatch,
                onDismiss = { batchSheetTarget = null },
                onSave = { batch ->
                    viewModel.saveBatch(med.name, batch)
                    subscriptionViewModel?.logActivity("BATCH_SAVE", Routes.INVENTORY, "Saved batch ${batch.batchNumber} for ${med.name}")
                    batchSheetTarget = null
                }
            )
        }

        adjustSheetTarget?.let { (medName, batch, initialMode) ->
            StockAdjustSheet(
                medicineName = medName,
                batch = batch,
                initialMode = initialMode,
                onDismiss = { adjustSheetTarget = null },
                onConfirm = { newQty, actionType, reason, markClosed ->
                    viewModel.adjustStock(medName, batch, newQty, actionType, reason, markClosed)
                    subscriptionViewModel?.logActivity("STOCK_ADJUST", Routes.INVENTORY, "Adjusted $medName (${batch.batchNumber}) to $newQty")
                    adjustSheetTarget = null
                }
            )
        }

        // Stage 2 Modal Sheets
        batchPickerTarget?.let { mwb ->
            BatchSelectionSheet(
                mwb = mwb,
                onDismiss = { batchPickerTarget = null },
                onSelectBatch = { batch ->
                    billingViewModel.addBatchToCart(mwb.medicine, batch)
                    billingViewModel.onSearchQueryChange("")
                    batchPickerTarget = null
                }
            )
        }

        if (showCustomerPicker) {
            CustomerPickerSheet(
                customers = billingState.customers,
                selectedId = billingState.cart.selectedCustomer?.id,
                defaultState = uiState.settings.stateName,
                onDismiss = { showCustomerPicker = false },
                onSelect = billingViewModel::selectCustomer,
                onAddCustomer = { cust -> billingViewModel.saveCustomer(cust, selectAfterSave = true) }
            )
        }

        if (showPaymentSheet) {
            PaymentCheckoutSheet(
                grandTotalPaise = billingState.calculation.grandTotalPaise,
                isWalkIn = billingState.cart.selectedCustomer?.isWalkIn ?: true,
                selectedTemplate = billingState.cart.invoiceTemplate,
                onTemplateChange = billingViewModel::setInvoiceTemplate,
                onDismiss = { showPaymentSheet = false },
                onConfirm = billingViewModel::completeCheckout
            )
        }

        editingCartItem?.let { item ->
            CartItemEditSheet(
                item = item,
                onDismiss = { editingCartItem = null },
                onApplyDiscount = { disc: BigDecimal ->
                    if (disc > BigDecimal("15")) {
                        editingCartItem = null
                        pendingPinAction = PendingPinAction(
                            title = "Authorize High Discount",
                            subtitle = "Discounts above 15% require Admin PIN.",
                            onAuthorized = { billingViewModel.updateCartItemDiscount(item.batchId, disc) }
                        )
                    } else {
                        billingViewModel.updateCartItemDiscount(item.batchId, disc)
                    }
                },
                onRequestPriceOverride = { newPrice: BigDecimal, reason: String ->
                    editingCartItem = null
                    pendingPinAction = PendingPinAction(
                        title = "Authorize Price Modification",
                        subtitle = "Enter Admin PIN to override selling price to ₹$newPrice.",
                        onAuthorized = { billingViewModel.overrideCartItemPrice(item.batchId, newPrice, reason) }
                    )
                }
            )
        }

        pendingPinAction?.let { action ->
            PinAuthDialog(
                title = action.title,
                subtitle = action.subtitle,
                onVerify = billingViewModel::verifyPin,
                onSuccess = {
                    val cb = action.onAuthorized
                    pendingPinAction = null
                    cb()
                },
                onDismiss = { pendingPinAction = null }
            )
        }

        completedInvoiceDialog?.let { full ->
            CheckoutSuccessDialog(
                invoiceFull = full,
                onPreviewPdf = { handlePdfPreview(full) },
                onShareWhatsApp = { handlePdfShare(full, true) },
                onPrintPdf = { handlePdfPrint(full) },
                onThermalPrint = { handleThermalPrint(full) },
                onViewDetails = {
                    completedInvoiceDialog = null
                    navController.navigate(Routes.invoiceDetail(full.invoice.id))
                },
                onDone = { completedInvoiceDialog = null }
            )
        }

        if (showQuitDialog) {
            AlertDialog(
                onDismissRequest = { showQuitDialog = false },
                title = {
                    Text(
                        text = "Quit MediCare Pro?",
                        modifier = Modifier.testTag("quit_app_dialog_title")
                    )
                },
                text = {
                    Text("Are you sure you want to quit the app?")
                },
                confirmButton = {
                    Button(
                        onClick = {
                            showQuitDialog = false
                            subscriptionViewModel?.logActivity("APP_QUIT", Routes.DASHBOARD, "User quit app from Dashboard")
                            context.findActivity()?.finish()
                        },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("quit_app_yes_btn")
                    ) {
                        Text("Yes")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showQuitDialog = false },
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("quit_app_no_btn")
                    ) {
                        Text("No")
                    }
                }
            )
        }

        val subActiveOrder = subscriptionViewModel?.activeOrder?.collectAsStateWithLifecycle()?.value
        val showSubOrderConfirm = subscriptionViewModel?.orderConfirmationDialogVisible?.collectAsStateWithLifecycle()?.value == true
        if (subscriptionViewModel != null && showSubOrderConfirm && subActiveOrder != null &&
            subActiveOrder.status in listOf("CONFIRMED_FOR_PAYMENT", "REJECTED")
        ) {
            if (subActiveOrder.status == "CONFIRMED_FOR_PAYMENT") {
                AlertDialog(
                    onDismissRequest = { subscriptionViewModel.dismissOrderConfirmationDialog() },
                    icon = { Icon(Icons.Rounded.Verified, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                    title = { Text("Your Order is Confirmed!", modifier = Modifier.testTag("inapp_order_confirmed_title")) },
                    text = {
                        val orderUpiId = InstalledUpiAppsHelper.extractUpiParam(subActiveOrder.upiUriSnapshot, "pa")
                        val orderAmountPlain = SubscriptionEngine.formatPaisePlainForUpi(subActiveOrder.exactAmountPaise)
                        val orderAmountDisplay = SubscriptionEngine.formatPaiseAsInr(subActiveOrder.exactAmountPaise)
                        val copyToClipboard = { label: String, value: String ->
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cb?.setPrimaryClip(ClipData.newPlainText(label, value))
                            Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = "Order ID: ${subActiveOrder.orderRef}",
                                        style = MaterialTheme.typography.titleSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = JetBrainsMono
                                        ),
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.testTag("inapp_order_confirmed_id_text")
                                    )
                                    Text(
                                        text = "${subActiveOrder.planName} • $orderAmountDisplay",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { copyToClipboard("UPI ID", orderUpiId) },
                                    enabled = orderUpiId.isNotBlank(),
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy UPI ID", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = { copyToClipboard("Amount", orderAmountPlain) },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy Amount", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                OutlinedButton(
                                    onClick = {
                                        val saved = InstalledUpiAppsHelper.saveQrBitmapToGallery(
                                            context = context,
                                            upiUri = subActiveOrder.upiUriSnapshot,
                                            amountLabel = orderAmountDisplay,
                                            fileSuffix = subActiveOrder.orderRef
                                        )
                                        Toast.makeText(
                                            context,
                                            if (saved) "QR saved to Pictures/MediCarePro." else "Unable to save QR.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Save QR", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                                OutlinedButton(
                                    onClick = {
                                        InstalledUpiAppsHelper.shareQrBitmap(
                                            context = context,
                                            upiUri = subActiveOrder.upiUriSnapshot,
                                            amountLabel = orderAmountDisplay,
                                            fileSuffix = subActiveOrder.orderRef
                                        )
                                    },
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    modifier = Modifier.weight(1f).height(48.dp)
                                ) {
                                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share", style = MaterialTheme.typography.labelMedium, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { subscriptionViewModel.dismissOrderConfirmationDialog() },
                            modifier = Modifier.height(48.dp)
                        ) { Text("Close") }
                    }
                )
            } else {
                AlertDialog(
                    onDismissRequest = { subscriptionViewModel.clearActiveOrder() },
                    icon = { Icon(Icons.Rounded.Cancel, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    title = { Text("Order Denied") },
                    text = { Text("Your order has been denied.") },
                    confirmButton = {
                        Button(
                            onClick = { subscriptionViewModel.clearActiveOrder() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.height(48.dp)
                        ) { Text("OK") }
                    }
                )
            }
        }
    }
}
