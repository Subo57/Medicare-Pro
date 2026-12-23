package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BranchEntity
import com.example.data.local.OrganizationEntity
import com.example.domain.*
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.LocalSemanticColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrganizationDashboardScreen(
    organization: OrganizationEntity?,
    branches: List<BranchEntity>,
    bundle: OrganizationDashboardBundle?,
    isLoading: Boolean,
    selectedBranchFilter: Long,
    selectedPreset: ReportDatePreset,
    syncSummary: SyncStatusSummary,
    onSelectBranchFilter: (Long) -> Unit,
    onSelectPreset: (ReportDatePreset) -> Unit,
    onRefresh: () -> Unit,
    onBack: () -> Unit,
    onOpenBranches: () -> Unit,
    onOpenBranchComparison: () -> Unit,
    onOpenBranchInventory: () -> Unit,
    onOpenTransfers: () -> Unit,
    onOpenCloudSync: () -> Unit,
    onOpenConflicts: () -> Unit,
    onOpenUsers: () -> Unit,
    onOpenOrgSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sem = LocalSemanticColors.current
    val presets = remember {
        listOf(
            ReportDatePreset.TODAY,
            ReportDatePreset.YESTERDAY,
            ReportDatePreset.LAST_7_DAYS,
            ReportDatePreset.LAST_30_DAYS,
            ReportDatePreset.THIS_MONTH,
            ReportDatePreset.LAST_MONTH,
            ReportDatePreset.THIS_YEAR
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = organization?.name ?: "Centralized Control",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Multi-Branch Dashboard",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("org_dash_back_btn")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = onRefresh, modifier = Modifier.testTag("org_dash_refresh_btn")) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh dashboard")
                    }
                }
            )
        },
        modifier = modifier
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().widthIn(max = 880.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Cloud sync status banner
                item {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = when (syncSummary.statusLabel) {
                            "SYNCED" -> MaterialTheme.colorScheme.secondaryContainer
                            "CONFLICT", "FAILED" -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenCloudSync).testTag("org_dash_sync_banner")
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = when (syncSummary.statusLabel) {
                                    "SYNCED" -> Icons.Rounded.CloudDone
                                    "CONFLICT", "FAILED" -> Icons.Rounded.SyncProblem
                                    else -> Icons.Rounded.CloudSync
                                },
                                contentDescription = null
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Cloud Sync: ${syncSummary.statusLabel}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                )
                                Text(
                                    text = "${syncSummary.pendingCount} pending · ${syncSummary.failedCount} failed · ${syncSummary.openConflictsCount} conflicts",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text("Open", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }

                // Branch Filter Chips
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = selectedBranchFilter == Stage7Constants.ALL_BRANCHES_ID,
                            onClick = { onSelectBranchFilter(Stage7Constants.ALL_BRANCHES_ID) },
                            label = { Text("All Branches (${branches.size})") },
                            modifier = Modifier.testTag("filter_all_branches")
                        )
                        branches.forEach { br ->
                            FilterChip(
                                selected = selectedBranchFilter == br.id,
                                onClick = { onSelectBranchFilter(br.id) },
                                label = { Text("${br.branchCode} · ${br.branchName}") },
                                modifier = Modifier.testTag("filter_branch_${br.branchCode}")
                            )
                        }
                    }
                }

                // Date Preset Filter Chips
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = selectedPreset == preset,
                                onClick = { onSelectPreset(preset) },
                                label = { Text(preset.shortLabel) }
                            )
                        }
                    }
                }

                if (isLoading && bundle == null) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                }

                if (bundle != null) {
                    val fin = bundle.combinedBundle.financial
                    val inv = bundle.combinedBundle.inventory

                    // KPI Grid (reusing exact Stage 5 financial metrics!)
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                "Combined Financial Overview",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                "Calculated directly by Stage 5 Accounting Engine · ${bundle.dateRange.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stage7KpiTile("Net Sales", GstEngine.formatPaise(fin.netSalesPaise), Modifier.weight(1f))
                                Stage7KpiTile("Gross Profit", GstEngine.formatPaise(fin.grossProfitPaise), Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stage7KpiTile("Est. Op. Profit", GstEngine.formatPaise(fin.estimatedOperatingProfitPaise), Modifier.weight(1f))
                                Stage7KpiTile("Purchases", GstEngine.formatPaise(fin.totalPurchasesPaise), Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stage7KpiTile("Stock Value (Cost)", GstEngine.formatPaise(fin.inventoryCostValuationPaise), Modifier.weight(1f))
                                Stage7KpiTile("Stock Qty", "${inv.totalAvailableUnits} units", Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stage7KpiTile("Customer Due", GstEngine.formatPaise(fin.customerOutstandingPaise), Modifier.weight(1f))
                                Stage7KpiTile("Supplier Due", GstEngine.formatPaise(fin.supplierOutstandingPaise), Modifier.weight(1f))
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Stage7KpiTile("Expiring / Expired Units", "${inv.nearExpiryStockUnits} / ${inv.expiredStockUnits}", Modifier.weight(1f))
                                Stage7KpiTile("Low Stock / Staff", "${inv.lowStockCount} / ${bundle.totalEmployees}", Modifier.weight(1f))
                            }
                        }
                    }

                    // Best & Lowest performing branch
                    if (bundle.bestBranch != null) {
                        item {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(Modifier.padding(12.dp)) {
                                        Text("Best Branch", style = MaterialTheme.typography.labelSmall)
                                        Text(
                                            bundle.bestBranch.branchName,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            GstEngine.formatPaise(bundle.bestBranch.netSalesPaise),
                                            fontFamily = JetBrainsMono,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = sem.success
                                        )
                                    }
                                }
                                if (bundle.lowestBranch != null) {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Column(Modifier.padding(12.dp)) {
                                            Text("Needs Attention", style = MaterialTheme.typography.labelSmall)
                                            Text(
                                                bundle.lowestBranch.branchName,
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                GstEngine.formatPaise(bundle.lowestBranch.netSalesPaise),
                                                fontFamily = JetBrainsMono,
                                                style = MaterialTheme.typography.bodySmall
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Multi-Branch Control Hubs
                item {
                    Text(
                        "Multi-Branch Modules",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage7HubTile("Branches", "${branches.size} total", Icons.Rounded.Storefront, onOpenBranches, Modifier.weight(1f).testTag("hub_branches"))
                            Stage7HubTile("Transfers", "${bundle?.pendingTransfersCount ?: 0} active", Icons.AutoMirrored.Rounded.CompareArrows, onOpenTransfers, Modifier.weight(1f).testTag("hub_transfers"))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage7HubTile("Branch Stock", "Cross-branch view", Icons.Rounded.Inventory2, onOpenBranchInventory, Modifier.weight(1f).testTag("hub_branch_stock"))
                            Stage7HubTile("Compare", "PDF / XLSX / CSV", Icons.Rounded.Assessment, onOpenBranchComparison, Modifier.weight(1f).testTag("hub_branch_compare"))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage7HubTile("Cloud Sync", syncSummary.statusLabel, Icons.Rounded.CloudSync, onOpenCloudSync, Modifier.weight(1f).testTag("hub_cloud_sync"))
                            Stage7HubTile("Conflicts", "${syncSummary.openConflictsCount} open", Icons.Rounded.MergeType, onOpenConflicts, Modifier.weight(1f).testTag("hub_conflicts"))
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Stage7HubTile("Staff & Roles", "Assign & transfer", Icons.Rounded.Group, onOpenUsers, Modifier.weight(1f).testTag("hub_org_users"))
                            Stage7HubTile("Org Settings", "Dupes, Prices, Logs", Icons.Rounded.AdminPanelSettings, onOpenOrgSettings, Modifier.weight(1f).testTag("hub_org_settings"))
                        }
                    }
                }

                // Branch-wise quick list
                if (bundle != null && bundle.branchRows.isNotEmpty()) {
                    item {
                        Text(
                            "Branch Performance",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                    items(bundle.branchRows, key = { it.branchId }) { row ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        "${row.branchName} (${row.branchCode})",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                    )
                                    Text(
                                        "${row.invoicesCount} bills · ${row.inventoryUnits} units · ${row.employeeCount} staff",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        GstEngine.formatPaise(row.netSalesPaise),
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                    )
                                    Text(
                                        "${row.salesSharePct}% share",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Stage7KpiTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                fontFamily = JetBrainsMono,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun Stage7HubTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.heightIn(min = 76.dp).clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Column {
                Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 1)
                Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
            }
        }
    }
}
