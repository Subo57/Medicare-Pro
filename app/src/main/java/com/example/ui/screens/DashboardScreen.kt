package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Insights
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.MedicalServices
import androidx.compose.material.icons.rounded.Medication
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PeopleOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.repository.AppUpdateDownloadState
import com.example.data.repository.AppUpdateInfo
import com.example.domain.AppLanguage
import com.example.domain.PharmacyFormatters
import com.example.ui.components.KpiCard
import com.example.ui.components.RevenueProfitBarChart
import com.example.ui.components.ScheduleBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.theme.EmeraldAccent
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors
import com.example.ui.theme.NavyDeep
import com.example.ui.theme.NavyPrimary
import com.example.ui.theme.TealSecondary
import com.example.viewmodel.InventoryFilterMode
import com.example.viewmodel.PharmacyUiState

@Composable
fun DashboardScreen(
    uiState: PharmacyUiState,
    onAddMedicineClick: () -> Unit,
    onOpenInventory: (InventoryFilterMode) -> Unit,
    onOpenMedicineDetail: (Long) -> Unit,
    onOpenExpiry: () -> Unit,
    onOpenAudit: () -> Unit,
    onOpenSettings: () -> Unit,
    onExportCsv: () -> Unit,
    onChartPeriodChange: (String) -> Unit,
    onCycleLanguage: (AppLanguage) -> Unit,
    onOpenPurchases: () -> Unit = {},
    onOpenCustomers: () -> Unit = {},
    onOpenPrescriptions: () -> Unit = {},
    onOpenExpenses: () -> Unit = {},
    onOpenEmployees: () -> Unit = {},
    onOpenBiDashboard: () -> Unit = {},
    unreadNotificationCount: Int = 0,
    onOpenNotifications: () -> Unit = {},
    buyerUpdateState: AppUpdateDownloadState? = null,
    onDownloadAppUpdate: (AppUpdateInfo) -> Unit = {},
    onInstallAppUpdate: (AppUpdateDownloadState.ReadyToInstall) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val s = uiState.strings
    val summary = uiState.summary
    val periodMetrics = remember(uiState.metrics, uiState.selectedChartPeriod) {
        uiState.metrics.filter { it.periodType == uiState.selectedChartPeriod }
    }
    val topMoving = remember(uiState.allMedicines) {
        uiState.allMedicines.sortedByDescending { it.medicine.unitsSoldMonth }.take(5)
    }
    val recentTop5 = remember(uiState.recentTransactions) {
        uiState.recentTransactions.take(5)
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Hero pharmacy banner card
            item(key = "hero_banner", contentType = "hero") {
                DashboardHeroBanner(
                    pharmacyName = uiState.settings.pharmacyName,
                    gstin = uiState.settings.gstin,
                    todaySales = summary.todaySales,
                    todayPurchases = summary.todayPurchases,
                    grossProfit = summary.todayGrossProfit,
                    todaySalesLabel = s.todaySales,
                    todayPurchasesLabel = s.todayPurchases,
                    grossProfitLabel = s.grossProfitEst,
                    activeLanguage = uiState.language,
                    onCycleLanguage = onCycleLanguage,
                    unreadNotificationCount = unreadNotificationCount,
                    onOpenNotifications = onOpenNotifications
                )
            }

            if (buyerUpdateState != null) {
                item(key = "new_update_available_btn", contentType = "update_cta") {
                    val info = buyerUpdateState.info
                    val detail = listOfNotNull(
                        info.versionLabel.takeIf { it.isNotBlank() },
                        info.formattedSize().takeIf { it.isNotBlank() }
                    ).joinToString(" • ").ifBlank { "Latest APK update" }

                    val containerColor = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Failed -> MaterialTheme.colorScheme.errorContainer
                        is AppUpdateDownloadState.ReadyToInstall -> sem.successContainer
                        else -> MaterialTheme.colorScheme.primaryContainer
                    }
                    val contentColor = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Failed -> MaterialTheme.colorScheme.onErrorContainer
                        is AppUpdateDownloadState.ReadyToInstall -> MaterialTheme.colorScheme.onSurface
                        else -> MaterialTheme.colorScheme.onPrimaryContainer
                    }
                    val accentColor = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Failed -> MaterialTheme.colorScheme.error
                        is AppUpdateDownloadState.ReadyToInstall -> sem.success
                        else -> MaterialTheme.colorScheme.primary
                    }
                    val isClickable = buyerUpdateState !is AppUpdateDownloadState.Downloading
                    val onCardClick: () -> Unit = {
                        when (buyerUpdateState) {
                            is AppUpdateDownloadState.Available -> onDownloadAppUpdate(buyerUpdateState.info)
                            is AppUpdateDownloadState.Failed -> onDownloadAppUpdate(buyerUpdateState.info)
                            is AppUpdateDownloadState.ReadyToInstall -> onInstallAppUpdate(buyerUpdateState)
                            is AppUpdateDownloadState.Downloading -> {}
                        }
                    }

                    val titleText = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Available -> "New Update Available"
                        is AppUpdateDownloadState.Downloading -> "Downloading.. ${buyerUpdateState.percent.coerceIn(0, 100)}%"
                        is AppUpdateDownloadState.Failed -> "Retry Download"
                        is AppUpdateDownloadState.ReadyToInstall -> "Install Now"
                    }
                    val subtitleText = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Available -> detail
                        is AppUpdateDownloadState.Downloading -> "$detail • Please wait"
                        is AppUpdateDownloadState.Failed -> buyerUpdateState.errorMessage.ifBlank { "Download failed — tap to retry" }
                        is AppUpdateDownloadState.ReadyToInstall -> "Download complete (100%) • Tap to install ${info.versionLabel.ifBlank { "update" }}"
                    }
                    val iconVector = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Available -> Icons.Rounded.Download
                        is AppUpdateDownloadState.Downloading -> Icons.Rounded.Download
                        is AppUpdateDownloadState.Failed -> Icons.Rounded.Refresh
                        is AppUpdateDownloadState.ReadyToInstall -> Icons.Rounded.SystemUpdate
                    }
                    val tag = when (buyerUpdateState) {
                        is AppUpdateDownloadState.Available -> "dashboard_new_update_btn"
                        is AppUpdateDownloadState.Downloading -> "dashboard_update_downloading_btn"
                        is AppUpdateDownloadState.Failed -> "dashboard_retry_update_btn"
                        is AppUpdateDownloadState.ReadyToInstall -> "dashboard_install_now_btn"
                    }

                    Surface(
                        onClick = onCardClick,
                        enabled = isClickable,
                        shape = RoundedCornerShape(16.dp),
                        color = containerColor,
                        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(tag)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = accentColor,
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = iconVector,
                                            contentDescription = titleText,
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = titleText,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = contentColor
                                    )
                                    Text(
                                        text = subtitleText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = contentColor.copy(alpha = 0.85f),
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                if (isClickable) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        tint = accentColor
                                    )
                                }
                            }

                            if (buyerUpdateState is AppUpdateDownloadState.Downloading) {
                                LinearProgressIndicator(
                                    progress = { buyerUpdateState.percent.coerceIn(0, 100) / 100f },
                                    color = accentColor,
                                    trackColor = accentColor.copy(alpha = 0.2f),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }

            // Critical alert strip when expired or low stock exists
            if (summary.expiredBatchCount > 0 || summary.lowStockCount > 0) {
                item(key = "alert_strip", contentType = "alert") {
                    AlertSummaryStrip(
                        expiredCount = summary.expiredBatchCount,
                        lowStockCount = summary.lowStockCount,
                        expiringSoonCount = summary.expiringSoonCount,
                        onOpenExpiry = onOpenExpiry,
                        onOpenLowStock = { onOpenInventory(InventoryFilterMode.LOW_STOCK) }
                    )
                }
            }

            // Quick Actions (8 working actions)
            item(key = "quick_actions", contentType = "actions") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(title = s.quickActions)
                    val cs = MaterialTheme.colorScheme
                    val actions = remember(s, sem, cs, onAddMedicineClick, onOpenExpiry, onOpenInventory, onOpenAudit, onExportCsv, onOpenSettings) {
                        listOf(
                            QuickActionItem("New Sale", Icons.Rounded.AddCircleOutline, sem.success, sem.successContainer, "qa_new_sale", onAddMedicineClick),
                            QuickActionItem(s.expiryCheck, Icons.Rounded.EventBusy, sem.danger, sem.dangerContainer, "qa_expiry") { onOpenExpiry() },
                            QuickActionItem(s.searchStock, Icons.Rounded.Search, cs.secondary, cs.secondaryContainer, "qa_search") { onOpenInventory(InventoryFilterMode.ALL) },
                            QuickActionItem(s.lowStockView, Icons.Rounded.WarningAmber, sem.warning, sem.warningContainer, "qa_low_stock") { onOpenInventory(InventoryFilterMode.LOW_STOCK) },
                            QuickActionItem(s.stockAudit, Icons.Rounded.History, sem.info, sem.infoContainer, "qa_audit") { onOpenAudit() },
                            QuickActionItem(s.exportCsv, Icons.Rounded.Download, cs.primary, cs.primaryContainer, "qa_export", onExportCsv),
                            QuickActionItem("Rx / H1", Icons.Rounded.Medication, sem.purple, sem.purpleContainer, "qa_rx") { onOpenInventory(InventoryFilterMode.RX_ONLY) },
                            QuickActionItem(s.storeSetup, Icons.Rounded.Settings, cs.onSurfaceVariant, cs.surfaceVariant, "qa_settings") { onOpenSettings() }
                        )
                    }
                    val actionRows = remember(actions) { actions.chunked(4) }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        actionRows.forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowItems.forEach { item ->
                                    QuickActionTile(
                                        item = item,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Stage 3 Operations Hub Launcher
            item(key = "stage3_hub", contentType = "hub_banner") {
                Surface(
                    onClick = onOpenPurchases,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.28f)),
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_open_operations")
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.LocalShipping,
                                    contentDescription = "Purchase & Operations",
                                    tint = MaterialTheme.colorScheme.onSecondary,
                                    modifier = Modifier.size(24.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Purchase, Suppliers & Stock Hub",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            Text(
                                "POs • Returns • Batches • 7-Tier Expiry • Reorder • 18 Reports",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open Operations",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            // Stage 4 Hub: Customers, Prescriptions, Expenses & Staff
            item(key = "stage4_hub", contentType = "hub_grid") {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_stage4_hub")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            "Customers, Rx, Expenses & Staff",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val stage4Items = remember(onOpenCustomers, onOpenPrescriptions, onOpenExpenses, onOpenEmployees) {
                                listOf(
                                    Triple("Customers", Icons.Rounded.PeopleOutline, "s4_hub_customers" to onOpenCustomers),
                                    Triple("Rx Vault", Icons.Rounded.MedicalServices, "s4_hub_rx_vault" to onOpenPrescriptions),
                                    Triple("Expenses", Icons.Rounded.AccountBalanceWallet, "s4_hub_expenses" to onOpenExpenses),
                                    Triple("Staff & P&L", Icons.Rounded.Assessment, "s4_hub_staff_&_p&l" to onOpenEmployees)
                                )
                            }
                            stage4Items.forEach { (label, icon, tagAndClick) ->
                                Surface(
                                    onClick = tagAndClick.second,
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.weight(1f).testTag(tagAndClick.first)
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Stage 5 Hub: Business Intelligence & Advanced Reports
            item(key = "stage5_hub", contentType = "hub_banner") {
                Surface(
                    onClick = onOpenBiDashboard,
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth().testTag("dashboard_stage5_bi_hub")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.Insights,
                                contentDescription = "Business Intelligence",
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "BI & Business Reports",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                "P&L, 20 Sales Reports, GST/HSN, Cash Flow, Alerts, PDF/Excel/CSV",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open BI Dashboard",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Core Inventory & Store KPIs Grid
            item(key = "kpi_pulse", contentType = "kpi_grid") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Store & Inventory Pulse",
                        subtitle = "Live Room database metrics"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = s.totalMedicines,
                            value = "${summary.totalMedicines}",
                            subtext = "${summary.totalActiveBatches} batches",
                            icon = Icons.Rounded.Inventory2,
                            accentColor = MaterialTheme.colorScheme.primary,
                            accentContainer = MaterialTheme.colorScheme.primaryContainer,
                            onClick = { onOpenInventory(InventoryFilterMode.ALL) },
                            modifier = Modifier.weight(1f).testTag("kpi_total_medicines")
                        )
                        KpiCard(
                            label = s.stockValuation,
                            value = PharmacyFormatters.formatInrCompact(summary.stockValuationPurchase),
                            subtext = "Cost basis",
                            icon = Icons.Rounded.AccountBalanceWallet,
                            accentColor = sem.success,
                            accentContainer = sem.successContainer,
                            onClick = { onOpenInventory(InventoryFilterMode.ALL) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = s.lowStock,
                            value = "${summary.lowStockCount}",
                            subtext = "${summary.outOfStockCount} out",
                            icon = Icons.Rounded.WarningAmber,
                            accentColor = sem.warning,
                            accentContainer = sem.warningContainer,
                            onClick = { onOpenInventory(InventoryFilterMode.LOW_STOCK) },
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            label = s.expiringSoon,
                            value = "${summary.expiringSoonCount}",
                            subtext = "≤${uiState.settings.nearExpiryAlertDays}d",
                            icon = Icons.Rounded.ErrorOutline,
                            accentColor = sem.danger,
                            accentContainer = sem.dangerContainer,
                            onClick = onOpenExpiry,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = s.expiredStock,
                            value = "${summary.expiredBatchCount}",
                            subtext = PharmacyFormatters.formatInrCompact(summary.expiredStockValue),
                            icon = Icons.Rounded.EventBusy,
                            accentColor = sem.danger,
                            accentContainer = sem.dangerContainer,
                            onClick = onOpenExpiry,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            label = s.completedBills,
                            value = "${summary.todayBills}",
                            subtext = "Avg ${PharmacyFormatters.formatInr(if (summary.todayBills > 0) summary.todaySales / summary.todayBills else 0.0)}",
                            icon = Icons.AutoMirrored.Rounded.ReceiptLong,
                            accentColor = sem.info,
                            accentContainer = sem.infoContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KpiCard(
                            label = s.customerDue,
                            value = PharmacyFormatters.formatInrCompact(summary.customerDue),
                            subtext = "${summary.customerCount} ${s.totalCustomers.lowercase()}",
                            icon = Icons.Rounded.PeopleOutline,
                            accentColor = sem.purple,
                            accentContainer = sem.purpleContainer,
                            modifier = Modifier.weight(1f)
                        )
                        KpiCard(
                            label = s.supplierDue,
                            value = PharmacyFormatters.formatInrCompact(summary.supplierDue),
                            subtext = "Payables",
                            icon = Icons.Rounded.LocalShipping,
                            accentColor = MaterialTheme.colorScheme.secondary,
                            accentContainer = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            // Revenue & Gross Profit Chart Card
            item(key = "revenue_chart", contentType = "chart") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Rounded.Assessment,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = s.revenueTrend,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf("DAILY" to "Daily", "WEEKLY" to "Weekly", "MONTHLY" to "Monthly").forEach { (key, label) ->
                                FilterChip(
                                    selected = uiState.selectedChartPeriod == key,
                                    onClick = { onChartPeriodChange(key) },
                                    label = { Text(label) }
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        RevenueProfitBarChart(metrics = periodMetrics)
                    }
                }
            }

            // Best-selling medicines
            if (topMoving.isNotEmpty()) {
                item(key = "top_moving_header", contentType = "section_header") {
                    SectionHeader(
                        title = s.bestSelling,
                        actionLabel = "View All",
                        onAction = { onOpenInventory(InventoryFilterMode.ALL) }
                    )
                }
                items(topMoving, key = { "top_${it.medicine.id}" }, contentType = { "top_medicine" }) { mwb ->
                    Surface(
                        onClick = { onOpenMedicineDetail(mwb.medicine.id) },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.secondaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.MedicalServices,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = mwb.medicine.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    ScheduleBadge(mwb.medicine.scheduleType)
                                }
                                Text(
                                    text = "${mwb.medicine.genericName} • ${mwb.medicine.unitsSoldMonth} sold/mo",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = "${mwb.sellableStock}",
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontFamily = JetBrainsMono,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (mwb.sellableStock <= mwb.medicine.minStockLevel) sem.warning else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "units",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            // Recent Transactions
            if (recentTop5.isNotEmpty()) {
                item(key = "recent_txns_header", contentType = "section_header") {
                    SectionHeader(
                        title = s.recentActivity,
                        actionLabel = "Audit Log",
                        onAction = onOpenAudit
                    )
                }
                items(
                    items = recentTop5,
                    key = { "txn_${it.id}" },
                    contentType = { "txn_row" }
                ) { txn ->
                    val (bg, fg, icon) = when (txn.txnType) {
                        "SALE" -> Triple(sem.successContainer, sem.success, Icons.Rounded.TrendingUp)
                        "PURCHASE" -> Triple(sem.infoContainer, sem.info, Icons.Rounded.ShoppingBag)
                        "RETURN" -> Triple(sem.warningContainer, sem.warning, Icons.Rounded.EventBusy)
                        else -> Triple(sem.dangerContainer, sem.danger, Icons.Rounded.History)
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(bg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = txn.partyName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${txn.invoiceRef} • ${txn.paymentMode} • ${PharmacyFormatters.formatDateTime(txn.timestamp)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = PharmacyFormatters.formatInr(txn.amount),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = JetBrainsMono,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (txn.txnType == "SALE") sem.success else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            item(key = "dashboard_bottom_spacer", contentType = "spacer") { Spacer(Modifier.height(72.dp)) }
        }
    }
}

@Composable
private fun DashboardHeroBanner(
    pharmacyName: String,
    gstin: String,
    todaySales: Double,
    todayPurchases: Double,
    grossProfit: Double,
    todaySalesLabel: String,
    todayPurchasesLabel: String,
    grossProfitLabel: String,
    activeLanguage: AppLanguage,
    onCycleLanguage: (AppLanguage) -> Unit,
    unreadNotificationCount: Int = 0,
    onOpenNotifications: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_hero_pharmacy_1797654899958),
            contentDescription = stringResource(R.string.cd_hero_banner),
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize()
        )
        val heroGradient = remember {
            Brush.linearGradient(
                listOf(
                    NavyDeep.copy(alpha = 0.92f),
                    NavyPrimary.copy(alpha = 0.86f),
                    TealSecondary.copy(alpha = 0.78f)
                )
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(heroGradient)
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f).testTag("dashboard_brand_header")
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Image(
                            painter = painterResource(id = R.drawable.app_icon_pharmacy_1797654871926),
                            contentDescription = stringResource(R.string.cd_app_logo),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(2.dp)
                                .clip(CircleShape)
                        )
                    }
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(
                        onClick = onOpenNotifications,
                        modifier = Modifier.testTag("dashboard_notifications_btn")
                    ) {
                        BadgedBox(
                            badge = {
                                if (unreadNotificationCount > 0) {
                                    Badge(
                                        containerColor = Color(0xFFEF4444),
                                        contentColor = Color.White
                                    ) {
                                        Text(
                                            text = if (unreadNotificationCount > 99) "99+" else unreadNotificationCount.toString()
                                        )
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Notifications,
                                contentDescription = "Notification Center",
                                tint = Color.White
                            )
                        }
                    }
                    // Instant EN / MR / HI language switcher chip
                    Surface(
                        onClick = {
                            val next = when (activeLanguage) {
                                AppLanguage.ENGLISH -> AppLanguage.MARATHI
                                AppLanguage.MARATHI -> AppLanguage.HINDI
                                AppLanguage.HINDI -> AppLanguage.ENGLISH
                            }
                            onCycleLanguage(next)
                        },
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.16f),
                        contentColor = Color.White,
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
                        modifier = Modifier.testTag("hero_language_switch")
                    ) {
                        Text(
                            text = "${activeLanguage.shortLabel} ▾",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = pharmacyName,
                style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "GSTIN: $gstin",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                color = Color.White.copy(alpha = 0.82f)
            )
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                HeroStat(
                    label = todaySalesLabel,
                    value = PharmacyFormatters.formatInr(todaySales),
                    valueColor = Color.White,
                    modifier = Modifier.weight(1f)
                )
                HeroStat(
                    label = todayPurchasesLabel,
                    value = PharmacyFormatters.formatInrCompact(todayPurchases),
                    valueColor = Color(0xFFDBEAFE),
                    modifier = Modifier.weight(0.9f)
                )
                HeroStat(
                    label = grossProfitLabel,
                    value = PharmacyFormatters.formatInrCompact(grossProfit),
                    valueColor = EmeraldAccent,
                    modifier = Modifier.weight(0.95f)
                )
            }
        }
    }
}

@Composable
private fun HeroStat(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White.copy(alpha = 0.72f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = JetBrainsMono,
                fontWeight = FontWeight.Bold
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AlertSummaryStrip(
    expiredCount: Int,
    lowStockCount: Int,
    expiringSoonCount: Int,
    onOpenExpiry: () -> Unit,
    onOpenLowStock: () -> Unit
) {
    val sem = LocalSemanticColors.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = if (expiredCount > 0) sem.dangerContainer else sem.warningContainer,
        border = BorderStroke(
            1.dp,
            (if (expiredCount > 0) sem.danger else sem.warning).copy(alpha = 0.35f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (expiredCount > 0) onOpenExpiry() else onOpenLowStock() }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (expiredCount > 0) Icons.Rounded.EventBusy else Icons.Rounded.WarningAmber,
                contentDescription = stringResource(R.string.cd_expiry_warning),
                tint = if (expiredCount > 0) sem.danger else sem.warning,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (expiredCount > 0) {
                        "$expiredCount expired batch${if (expiredCount == 1) "" else "es"} blocked from sale"
                    } else {
                        "$lowStockCount medicines running low on stock"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (expiredCount > 0) sem.onDangerContainer else sem.onWarningContainer
                )
                Text(
                    text = "$expiringSoonCount expiring soon • $lowStockCount low stock",
                    style = MaterialTheme.typography.labelSmall,
                    color = (if (expiredCount > 0) sem.onDangerContainer else sem.onWarningContainer).copy(alpha = 0.85f)
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = null,
                tint = if (expiredCount > 0) sem.onDangerContainer else sem.onWarningContainer,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private data class QuickActionItem(
    val title: String,
    val icon: ImageVector,
    val tint: Color,
    val container: Color,
    val testTag: String,
    val onClick: () -> Unit
)

@Composable
private fun QuickActionTile(item: QuickActionItem, modifier: Modifier = Modifier) {
    Surface(
        onClick = item.onClick,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.testTag(item.testTag)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(item.container),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = item.title,
                    tint = item.tint,
                    modifier = Modifier.size(20.dp)
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = item.title,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    }
}
